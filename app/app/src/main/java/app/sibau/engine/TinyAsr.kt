package app.sibau.engine

import java.io.InputStream
import java.util.zip.GZIPInputStream

internal object TinyAsrNative {
    init { System.loadLibrary("sibau_asr") }
    external fun load(asr: ByteArray, vad: ByteArray, threads: Int): Long
    external fun transcribe(handle: Long, pcm: FloatArray, lang: String): ByteArray
    external fun free(handle: Long)
}

/** Speech to text with Telegram's TinyASR. Both inputs are the gzipped model files as published. */
class TinyAsr(model: InputStream, vad: InputStream, threads: Int = 2) : AutoCloseable {
    private var handle = TinyAsrNative.load(gunzip(model), gunzip(vad), threads)

    /** 16 kHz mono float samples in [-1, 1]. [lang] is one language the model has, e.g. "en". */
    fun transcribe(samples: FloatArray, lang: String): String {
        if (samples.size < 1600) return ""
        check(handle != 0L) { "speech model is closed" }
        return join(String(TinyAsrNative.transcribe(handle, samples, lang), Charsets.UTF_8))
    }

    override fun close() {
        if (handle != 0L) TinyAsrNative.free(handle)
        handle = 0L
    }

    private fun gunzip(s: InputStream): ByteArray = GZIPInputStream(s).use { it.readBytes() }

    companion object {
        private val WORD = Regex("""\{"text":"((?:\\.|[^"\\])*)","start":[^,}]*,"end":[^,}]*(,"join":true)?\}""")
        private val ESCAPE = Regex("""\\(u[0-9a-fA-F]{4}|.)""")

        /** Words are separated by a space unless marked "join"; "\n" words are paragraph breaks. */
        fun join(json: String): String {
            val out = StringBuilder()
            for (m in WORD.findAll(json)) {
                val word = ESCAPE.replace(m.groupValues[1]) { e ->
                    val c = e.groupValues[1]
                    when {
                        c.length == 5 -> c.substring(1).toInt(16).toChar().toString()
                        c == "n" -> "\n"
                        c == "t" -> "\t"
                        else -> c
                    }
                }
                if (out.isNotEmpty() && m.groupValues[2].isEmpty() && !out.endsWith("\n") && !word.startsWith("\n")) out.append(' ')
                out.append(word)
            }
            return out.toString().trim()
        }
    }
}
