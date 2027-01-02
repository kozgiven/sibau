package app.sibau.engine

import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import java.io.File

/** Speech to text with the bigger models (Parakeet, Whisper), run by sherpa-onnx. Reads a whole recording at once. */
class SherpaAsr(folder: File, private val lang: String, threads: Int = 4) : AutoCloseable {
    private val whisper = File(folder, "small-encoder.int8.onnx").exists()
    private var recognizer: OfflineRecognizer? = OfflineRecognizer(null, OfflineRecognizerConfig(modelConfig = config(folder, lang, threads)))

    /** 16 kHz mono float samples in [-1, 1]. */
    fun transcribe(samples: FloatArray): String {
        val r = checkNotNull(recognizer) { "speech model is closed" }
        return pieces(samples).map { piece ->
            val s = r.createStream()
            try {
                if (whisper) s.setOption("max_tokens_per_second", "25")   // the default, 6, cuts Thai, Hindi and Japanese short
                s.acceptWaveform(piece, RATE)
                r.decode(s)
                r.getResult(s).text.trim()
            } finally { s.release() }
        }.filter { it.isNotEmpty() }.joinToString(if (lang == "ja" || lang == "th") "" else " ")
    }

    override fun close() { recognizer?.release(); recognizer = null }

    companion object {
        private const val RATE = 16000

        private fun config(f: File, lang: String, threads: Int): OfflineModelConfig {
            fun at(name: String) = File(f, name).path
            return when {
                File(f, "small-encoder.int8.onnx").exists() -> OfflineModelConfig(
                    whisper = OfflineWhisperModelConfig(encoder = at("small-encoder.int8.onnx"), decoder = at("small-decoder.int8.onnx"), language = lang),
                    tokens = at("small-tokens.txt"), numThreads = threads, modelType = "whisper")
                File(f, "model.int8.onnx").exists() -> OfflineModelConfig(
                    nemo = OfflineNemoEncDecCtcModelConfig(model = at("model.int8.onnx")), tokens = at("tokens.txt"), numThreads = threads)
                else -> OfflineModelConfig(
                    transducer = OfflineTransducerModelConfig(encoder = at("encoder.int8.onnx"), decoder = at("decoder.int8.onnx"), joiner = at("joiner.int8.onnx")),
                    tokens = at("tokens.txt"), numThreads = threads, modelType = "nemo_transducer")
            }
        }

        /** Whisper hears 30 seconds at most, and long pieces need a lot of memory: cut at the quietest spot before that. */
        fun pieces(s: FloatArray, max: Int = 28 * RATE, search: Int = 10 * RATE): List<FloatArray> {
            val out = ArrayList<FloatArray>()
            val win = RATE / 5
            var from = 0
            while (s.size - from > max) {
                var best = from + max; var low = Double.MAX_VALUE
                var at = from + max - search
                while (at + win <= from + max) {
                    var e = 0.0
                    for (i in at until at + win) e += s[i] * s[i].toDouble()
                    if (e < low) { low = e; best = at + win / 2 }
                    at += win / 2
                }
                out += s.copyOfRange(from, best)
                from = best
            }
            out += s.copyOfRange(from, s.size)
            return out
        }
    }
}
