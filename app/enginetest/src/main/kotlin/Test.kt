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
    val m = File(System.getenv("PARAKEET_DIR"))
    val tok = GemmaTokenizer(File(assets, "gemma_tok.bin").inputStream())
    println("tok: " + tok.encode("Hello world, café 🙂").joinToString(","))
    val t0 = System.currentTimeMillis()
    val p = Parakeet(File(assets, "nemo128.onnx").readBytes(), File(m, "encoder-model.int8.onnx"), File(m, "decoder_joint-model.int8.onnx"), File(assets, "vocab.txt").readLines())
    println("parakeet load ${System.currentTimeMillis() - t0} ms")
    val wav = readWav16k(File(System.getenv("WAV")))
    val t1 = System.currentTimeMillis()
    val text = Parakeet.chunks(wav).joinToString(" ") { p.transcribe(it) }
    println("transcribe ${wav.size / 16000.0}s audio in ${System.currentTimeMillis() - t1} ms")
    println("RAW: $text")
    val tidy = Tidy.apply(text, true, listOf("jon" to "John"))
    println("TIDY: $tidy")
    p.close()
    val g = GemmaTitler(File(System.getenv("GEMMA")), tok)
    for (n in listOf(tidy, "Um so remind me to buy milk, eggs and bread on the way home and call mum about Sunday lunch.")) {
        val t2 = System.currentTimeMillis(); println("TITLE: ${g.title(n)}  (${System.currentTimeMillis() - t2} ms)")
    }
    println("TIDY TEST: " + Tidy.apply("um so yeah the the clips are uh ready, can you check them with jon", true, listOf("jon" to "John")))
}
