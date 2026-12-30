import app.sibau.engine.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

fun readWav16k(f: File): FloatArray {
    val b = f.readBytes(); var p = 12
    var data = 0; var len = 0
    while (p < b.size - 8) {
        val id = String(b, p, 4); val sz = ByteBuffer.wrap(b, p + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
        if (id == "data") { data = p + 8; len = sz; break }; p += 8 + sz
    }
    val bb = ByteBuffer.wrap(b, data, len).order(ByteOrder.LITTLE_ENDIAN)
    return FloatArray(len / 2) { bb.short / 32768f }
}

fun main() {
    val assets = File("../app/src/main/assets")
    val t0 = System.currentTimeMillis()
    val asr = TinyAsr(File(System.getenv("ASR") ?: "$assets/asr/en-es-it-pt.tzfz").inputStream(), File(assets, "asr/silero_vad.onnxz").inputStream())
    println("speech model load ${System.currentTimeMillis() - t0} ms")
    val wav = readWav16k(File(System.getenv("WAV")))
    val t1 = System.currentTimeMillis()
    val text = asr.transcribe(wav, System.getenv("LANG_CODE") ?: "en")
    println("transcribe ${wav.size / 16000.0}s audio in ${System.currentTimeMillis() - t1} ms")
    println("RAW: $text")
    val tidy = Tidy.apply(text, true, listOf("jon" to "John"))
    println("TIDY: $tidy")
    // live: the same audio in 200 ms pieces, as the phone feeds it
    asr.stream(System.getenv("LANG_CODE") ?: "en").use { live ->
        var last = ""; var updates = 0; val t2 = System.currentTimeMillis()
        for (from in wav.indices step 3200) {
            val now = live.push(wav.copyOfRange(from, minOf(from + 3200, wav.size)))
            if (now != last) { last = now; updates++; println("  at %.1fs: %s".format((from + 3200) / 16000.0, now)) }
        }
        println("LIVE: $updates updates, ${System.currentTimeMillis() - t2} ms of work")
    }
    asr.close()
    println("TITLE: " + Tidy.title(tidy))
    val items = listOf(NoteFormat.Item("Buy: milk/eggs?", "He said \"two\", then left.\nSecond line", 0), NoteFormat.Item("=1+1", "- a dash", 86_400_000))
    println("FILE: " + NoteFormat.fileName(items[0], 0))
    NoteFormat.names.forEachIndexed { i, n -> println("--- $n\n" + NoteFormat.all(items, i)) }
    check(Tidy.apply("um so call 0 8 8 1 1 and measure 5 mm, I had had very very bad luck", true, emptyList()) ==
        "So call 0 8 8 1 1 and measure 5 mm, I had had very very bad luck")
    check(Tidy.apply("Eu quero um café", true, emptyList(), "pt") == "Eu quero um café")
    check(Tidy.apply("Er kommt um acht", true, emptyList(), "de") == "Er kommt um acht")
    println("TIDY CHECKS PASSED")
    println("TIDY TEST: " + Tidy.apply("um so yeah the the clips are uh ready, can you check them with jon", true, listOf("jon" to "John")))
}
