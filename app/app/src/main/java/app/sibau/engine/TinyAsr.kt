package app.sibau.engine

import java.io.InputStream
import java.util.zip.GZIPInputStream

internal object TinyAsrNative {
    init { System.loadLibrary("sibau_asr") }
    external fun load(asr: ByteArray, vad: ByteArray, threads: Int): Long
    external fun transcribe(handle: Long, pcm: FloatArray, lang: String): ByteArray
    external fun free(handle: Long)
    external fun streamNew(handle: Long, lang: String): Long
    external fun streamPush(stream: Long, pcm: FloatArray): ByteArray
    external fun streamFree(stream: Long)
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

    /** Live recognition: push audio as it arrives and read the words so far. Close it before the model. */
    fun stream(lang: String): Stream {
        check(handle != 0L) { "speech model is closed" }
        return Stream(TinyAsrNative.streamNew(handle, lang))
    }

    class Stream internal constructor(private var stream: Long) : AutoCloseable {
        private val done = StringBuilder()   // words that are final
        private var open = ""                // words that may still change

        fun push(samples: FloatArray): String {
            if (stream == 0L) return ""
            val json = String(TinyAsrNative.streamPush(stream, samples), Charsets.UTF_8)
            for (event in json.split("{\"type\":\"").drop(1)) {
                when (event.substringBefore('"')) {
                    "commit" -> { done.append(event); open = "" }
                    "replace" -> { done.setLength(0); done.append(event); open = "" }
                    "partial" -> open = event
                }
            }
            return join(done.toString() + open)
        }

        override fun close() {
            if (stream != 0L) TinyAsrNative.streamFree(stream)
            stream = 0L
        }
    }

    override fun close() {
        if (handle != 0L) TinyAsrNative.free(handle)
        handle = 0L
    }

    private fun gunzip(s: InputStream): ByteArray = GZIPInputStream(s).use { it.readBytes() }

    companion object {
        private val WORD = Regex("""\{"text":"((?:\\.|[^"\\])*)"(?:,"start":[^,}]*)?(?:,"end":[^,}]*)?(,"join":true)?\}""")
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
