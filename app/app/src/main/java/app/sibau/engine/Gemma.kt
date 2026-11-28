package app.sibau.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OnnxTensorLike
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer

/** Gemma 3 BPE tokenizer from the compact gemma_tok.bin (vocab + merges by id). */
class GemmaTokenizer(stream: InputStream) {
    val pieces: Array<String>
    private val ids = HashMap<String, Int>(300_000)
    // open addressing: key = (a shl 18) or b, value = (rank shl 18) or merged
    private val cap = 1 shl 21
    private val keys = LongArray(cap) { -1L }
    private val vals = LongArray(cap)

    init {
        val bytes = stream.readBytes()
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val n = bb.int
        pieces = Array(n) {
            val len = bb.short.toInt() and 0xFFFF
            val s = String(bytes, bb.position(), len, Charsets.UTF_8)
            bb.position(bb.position() + len)
            s
        }
        for (i in pieces.indices) if (pieces[i].isNotEmpty()) ids.putIfAbsent(pieces[i], i)
        val m = bb.int
        for (r in 0 until m) {
            val a = bb.int; val b = bb.int; val merged = bb.int
            put((a.toLong() shl 18) or b.toLong(), (r.toLong() shl 18) or merged.toLong())
        }
    }

    private fun slot(k: Long): Int {
        var h = (k * -0x61c8864680b583ebL ushr 43).toInt() and (cap - 1)
        while (keys[h] != -1L && keys[h] != k) h = (h + 1) and (cap - 1)
        return h
    }
    private fun put(k: Long, v: Long) { val h = slot(k); if (keys[h] == -1L) { keys[h] = k; vals[h] = v } }
    private fun get(k: Long): Long { val h = slot(k); return if (keys[h] == k) vals[h] else -1L }

    /** Plain text (no special tokens) -> ids. Matches HF tokenizers for Gemma 3. */
    fun encode(text: String): IntArray {
        val s = text.replace(' ', '▁')
        val syms = ArrayList<Int>()
        val out = ArrayList<Int>()
        var i = 0
        // symbols: one per code point; unknown code points become byte-fallback ids (never merge)
        val unknown = HashSet<Int>()
        while (i < s.length) {
            val cp = s.codePointAt(i); val ch = String(Character.toChars(cp)); i += ch.length
            val id = ids[ch]
            if (id != null) syms.add(id) else {
                for (b in ch.toByteArray(Charsets.UTF_8)) {
                    val bid = ids["<0x%02X>".format(b.toInt() and 0xFF)]!!
                    syms.add(-1 - bid); unknown.add(bid)
                }
            }
        }
        while (syms.size > 1) {
            var bestRank = Long.MAX_VALUE; var bestI = -1; var bestMerged = 0
            for (j in 0 until syms.size - 1) {
                val a = syms[j]; val b = syms[j + 1]
                if (a < 0 || b < 0) continue
                val v = get((a.toLong() shl 18) or b.toLong())
                if (v >= 0) {
                    val rank = v ushr 18
                    if (rank < bestRank) { bestRank = rank; bestI = j; bestMerged = (v and 0x3FFFF).toInt() }
                }
            }
            if (bestI < 0) break
            syms[bestI] = bestMerged; syms.removeAt(bestI + 1)
        }
        for (x in syms) out.add(if (x < 0) -1 - x else x)
        return out.toIntArray()
    }

    fun decode(tokens: List<Int>): String {
        val sb = StringBuilder(); val bytes = java.io.ByteArrayOutputStream()
        for (t in tokens) {
            val p = pieces[t]
            if (p.length == 6 && p.startsWith("<0x") && p.endsWith(">")) { bytes.write(p.substring(3, 5).toInt(16)); continue }
            if (bytes.size() > 0) { sb.append(bytes.toString("UTF-8")); bytes.reset() }
            sb.append(p.replace('▁', ' '))
        }
        if (bytes.size() > 0) sb.append(bytes.toString("UTF-8"))
        return sb.toString()
    }

    companion object {
        const val BOS = 2; const val EOS = 1; const val START = 105; const val END = 106
    }
}

/** Gemma 3 270M (onnx-community q4) writing short note titles. */
class GemmaTitler(modelFile: File, private val tok: GemmaTokenizer, threads: Int = 4) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val opts = OrtSession.SessionOptions().apply { setIntraOpNumThreads(threads) }
    private val sess = env.createSession(modelFile.absolutePath, opts)
    private val pastNames = sess.inputNames.filter { it.startsWith("past_key_values") }
    private val kvHeads: Long
    private val headDim: Long

    init {
        val info = sess.inputInfo[pastNames.first()]!!.info as ai.onnxruntime.TensorInfo
        kvHeads = info.shape[1]; headDim = info.shape[3]
    }

    private fun turn(role: String, text: String): List<Int> =
        listOf(GemmaTokenizer.START) + tok.encode("$role\n").toList() + tok.encode(text).toList() +
            listOf(GemmaTokenizer.END) + tok.encode("\n").toList()

    fun title(note: String, maxNew: Int = 12): String {
        val q = "Summarize this note as a 3-5 word title.\n\nNote: "
        val ids = ArrayList<Int>()
        ids.add(GemmaTokenizer.BOS)
        for ((n, t) in EXAMPLES) { ids += turn("user", q + n); ids += turn("model", t) }
        ids += turn("user", q + note.trim().take(1500))
        ids.add(GemmaTokenizer.START); ids += tok.encode("model\n").toList()

        val gen = ArrayList<Int>()
        var past: Map<String, OnnxTensorLike> = pastNames.associateWith {
            OnnxTensor.createTensor(env, FloatBuffer.allocate(0), longArrayOf(1, kvHeads, 0, headDim))
        }
        var lastResult: OrtSession.Result? = null
        var total = 0
        var pending: List<Int> = ids
        try {
            while (gen.size < maxNew) {
                var next = -1
                // chunked prefill keeps the logits tensor small (chunk x 262144 floats)
                var p = 0
                while (p < pending.size) {
                    val chunk = pending.subList(p, minOf(p + 32, pending.size)); p += chunk.size
                    total += chunk.size
                    val inIds = OnnxTensor.createTensor(env, LongBuffer.wrap(chunk.map { it.toLong() }.toLongArray()), longArrayOf(1, chunk.size.toLong()))
                    val mask = OnnxTensor.createTensor(env, LongBuffer.wrap(LongArray(total) { 1 }), longArrayOf(1, total.toLong()))
                    val feeds = HashMap<String, OnnxTensorLike>(past); feeds["input_ids"] = inIds; feeds["attention_mask"] = mask
                    val r = sess.run(feeds)
                    inIds.close(); mask.close()
                    if (lastResult == null) past.values.forEach { it.close() } else lastResult.close()
                    lastResult = r
                    past = pastNames.associateWith { r.get(it.replace("past_key_values", "present")).get() as OnnxTensor }
                    if (p >= pending.size) {
                        val logits = (r.get("logits").get() as OnnxTensor)
                        val v = logits.info.shape[2].toInt()
                        val buf = logits.floatBuffer
                        val off = (chunk.size - 1) * v
                        var best = 0; var bv = Float.NEGATIVE_INFINITY
                        for (k in 0 until v) { val x = buf.get(off + k); if (x > bv) { bv = x; best = k } }
                        next = best
                    }
                }
                if (next == GemmaTokenizer.EOS || next == GemmaTokenizer.END) break
                gen.add(next); pending = listOf(next)
                if (tok.decode(listOf(next)).contains('\n')) break
            }
        } finally {
            lastResult?.close() ?: past.values.forEach { it.close() }
        }
        return clean(tok.decode(gen))
    }

    override fun close() { sess.close(); opts.close() }

    companion object {
        val EXAMPLES = listOf(
            "Call the dentist tomorrow morning to move my appointment to Friday." to "Move dentist appointment",
            "So for the trip we need to book the bus to Bangkok, pack the camera gear and ask Sam to feed the cat." to "Bangkok trip checklist",
        )
        private val PREFIX = Regex("^(title|reminder|note)\\s*:\\s*", RegexOption.IGNORE_CASE)
        private val TRAIL = setOf("on", "and", "the", "a", "an", "of", "to", "for", "with", "in", "at", "or")
        fun clean(t: String): String {
            var s = t.lineSequence().firstOrNull()?.trim()?.trim('"', '*', '\'', ' ') ?: ""
            s = PREFIX.replace(s, "")
            val w = s.split(Regex("\\s+")).filter { it.isNotBlank() }.take(7).toMutableList()
            while (w.size > 1 && w.last().lowercase().trimEnd('.', ',') in TRAIL) w.removeAt(w.size - 1)
            return w.joinToString(" ").trimEnd('.', ',', ';', ':', '!', '-').trim()
        }
        /** Fallback when the model isn't available: first words of the note. */
        fun fallback(note: String): String {
            val w = note.split(Regex("\\s+")).filter { it.isNotBlank() }.take(5)
            return w.joinToString(" ").trimEnd('.', ',', ';', ':', '!', '?').ifBlank { "Voice note" }
        }
    }
}
