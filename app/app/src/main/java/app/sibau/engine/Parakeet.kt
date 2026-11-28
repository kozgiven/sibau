package app.sibau.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.nio.LongBuffer

/**
 * Parakeet TDT 0.6B v3 (istupakov ONNX export), greedy TDT decoding.
 * Port of onnx-asr's NemoConformerTdt: nemo128 preprocessor -> encoder -> decoder_joint loop.
 */
class Parakeet(
    preprocessor: ByteArray,
    encoderFile: File,
    decoderFile: File,
    vocabLines: List<String>,
    threads: Int = 4,
) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val opts = OrtSession.SessionOptions().apply {
        setIntraOpNumThreads(threads)
        setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
    }
    private val pre = env.createSession(preprocessor, opts)
    private val enc = env.createSession(encoderFile.absolutePath, opts)
    private val dec = env.createSession(decoderFile.absolutePath, opts)

    private val vocab: Array<String>
    private val blank: Int
    private val vocabSize: Int

    init {
        val map = HashMap<Int, String>()
        for (line in vocabLines) {
            if (line.isBlank()) continue
            val sp = line.lastIndexOf(' ')
            map[line.substring(sp + 1).trim().toInt()] = line.substring(0, sp).replace('▁', ' ')
        }
        vocabSize = map.size
        vocab = Array(vocabSize) { map[it] ?: "" }
        blank = vocab.indexOf("<blk>")
    }

    /** 16 kHz mono float samples in [-1, 1]. */
    fun transcribe(samples: FloatArray): String {
        if (samples.size < 1600) return ""
        // 1) features
        val (feats, featLen, T) = OnnxTensor.createTensor(env, FloatBuffer.wrap(samples), longArrayOf(1, samples.size.toLong())).use { w ->
            OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(samples.size.toLong())), longArrayOf(1)).use { wl ->
                pre.run(mapOf("waveforms" to w, "waveforms_lens" to wl)).use { r ->
                    val f = r.get("features").get() as OnnxTensor
                    val shape = f.info.shape
                    val buf = f.floatBuffer
                    val arr = FloatArray(buf.remaining()); buf.get(arr)
                    val l = (r.get("features_lens").get() as OnnxTensor).longBuffer.get(0)
                    Triple(arr, l, shape[2])
                }
            }
        }
        // 2) encoder -> [1, 1024, T']
        val (encOut, D, Tp, encLen) = OnnxTensor.createTensor(env, FloatBuffer.wrap(feats), longArrayOf(1, 128, T)).use { a ->
            OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(featLen)), longArrayOf(1)).use { l ->
                enc.run(mapOf("audio_signal" to a, "length" to l)).use { r ->
                    val o = r.get("outputs").get() as OnnxTensor
                    val s = o.info.shape
                    val buf = o.floatBuffer
                    val arr = FloatArray(buf.remaining()); buf.get(arr)
                    val el = (r.get("encoded_lengths").get() as OnnxTensor).longBuffer.get(0)
                    Quad(arr, s[1].toInt(), s[2].toInt(), el.toInt())
                }
            }
        }
        // 3) greedy TDT decoding
        val tokens = ArrayList<Int>()
        var s1 = FloatArray(2 * 640)
        var s2 = FloatArray(2 * 640)
        val frame = FloatArray(D)
        var t = 0
        var emitted = 0
        val maxPerStep = 10
        val n = minOf(encLen, Tp)
        while (t < n) {
            for (d in 0 until D) frame[d] = encOut[d * Tp + t]
            val prev = if (tokens.isEmpty()) blank else tokens.last()
            var token: Int
            var step: Int
            var ns1: FloatArray
            var ns2: FloatArray
            OnnxTensor.createTensor(env, FloatBuffer.wrap(frame), longArrayOf(1, D.toLong(), 1)).use { e ->
                OnnxTensor.createTensor(env, IntBuffer.wrap(intArrayOf(prev)), longArrayOf(1, 1)).use { tg ->
                    OnnxTensor.createTensor(env, IntBuffer.wrap(intArrayOf(1)), longArrayOf(1)).use { tl ->
                        OnnxTensor.createTensor(env, FloatBuffer.wrap(s1), longArrayOf(2, 1, 640)).use { i1 ->
                            OnnxTensor.createTensor(env, FloatBuffer.wrap(s2), longArrayOf(2, 1, 640)).use { i2 ->
                                dec.run(mapOf("encoder_outputs" to e, "targets" to tg, "target_length" to tl,
                                    "input_states_1" to i1, "input_states_2" to i2)).use { r ->
                                    val out = (r.get("outputs").get() as OnnxTensor).floatBuffer
                                    var best = 0; var bv = Float.NEGATIVE_INFINITY
                                    for (k in 0 until vocabSize) { val v = out.get(k); if (v > bv) { bv = v; best = k } }
                                    var bd = 0; var dv = Float.NEGATIVE_INFINITY
                                    for (k in vocabSize until out.limit()) { val v = out.get(k); if (v > dv) { dv = v; bd = k - vocabSize } }
                                    token = best; step = bd
                                    ns1 = FloatArray(2 * 640).also { (r.get("output_states_1").get() as OnnxTensor).floatBuffer.get(it) }
                                    ns2 = FloatArray(2 * 640).also { (r.get("output_states_2").get() as OnnxTensor).floatBuffer.get(it) }
                                }
                            }
                        }
                    }
                }
            }
            if (token != blank) {
                s1 = ns1; s2 = ns2
                tokens.add(token)
                emitted++
            }
            if (step > 0) { t += step; emitted = 0 }
            else if (token == blank || emitted == maxPerStep) { t += 1; emitted = 0 }
        }
        val raw = tokens.joinToString("") { vocab[it] }
        // onnx-asr DECODE_SPACE_PATTERN: r"\A\s|\s\B|(\s)\b"
        return SPACE.replace(raw) { m -> if (m.groups[1] != null) " " else "" }.trim()
    }

    override fun close() { dec.close(); enc.close(); pre.close(); opts.close() }

    private data class Quad(val a: FloatArray, val b: Int, val c: Int, val d: Int)

    companion object {
        private val SPACE = Regex("""\A\s|\s\B|(\s)\b""")

        /** Split long audio into <= maxSec chunks, cutting at the quietest 100 ms near each boundary. */
        fun chunks(x: FloatArray, sr: Int = 16000, maxSec: Int = 20): List<FloatArray> {
            val max = maxSec * sr
            if (x.size <= max) return listOf(x)
            val out = ArrayList<FloatArray>()
            var start = 0
            val win = sr / 10
            while (x.size - start > max) {
                val lo = start + max - 4 * sr
                var bestPos = start + max; var bestE = Double.MAX_VALUE
                var p = lo
                while (p + win <= start + max) {
                    var e = 0.0
                    for (i in p until p + win) e += (x[i] * x[i]).toDouble()
                    if (e < bestE) { bestE = e; bestPos = p + win / 2 }
                    p += win / 2
                }
                out.add(x.copyOfRange(start, bestPos)); start = bestPos
            }
            out.add(x.copyOfRange(start, x.size))
            return out
        }
    }
}
