package app.sibau

import android.app.ActivityManager
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File
import java.io.InputStream

/** One file to download. An archive lists the files it [holds] (name to size) and is thrown away once unpacked. */
class Part(val key: String, val url: String, val path: String, val size: Long, val holds: Map<String, Long> = emptyMap())

enum class Speed(val label: String, val bar: Float) { FASTEST("Fastest", 1f), FAST("Fast", 0.7f), SLOWER("Slower", 0.45f), SLOWEST("Slowest", 0.2f) }

/** A speech model you can pick. [bytes] is the room it takes on the phone. */
class Model(val id: String, val name: String, val languages: List<String>, val bytes: Long, val speed: Speed, val parts: List<Part> = emptyList())

/**
 * The speech models. TinyASR always writes the live words; a bigger model can be picked to write the finished text.
 * English and Spanish TinyASR ship inside the app, everything else is downloaded when picked.
 */
object Models {
    data class Language(val code: String, val name: String, val pack: String, val size: Long)

    private const val BUNDLED = "en-es-it-pt"
    private const val HF = "https://huggingface.co/"
    private const val ASR_URL = HF + "TelegramMessenger/TinyASR/resolve/0b8ad96c026b90e3d47e20fa2b3d7b0c87a68239/models/"

    val languages = listOf(
        Language("en", "English", BUNDLED, 32_201_841),
        Language("es", "Spanish", BUNDLED, 32_201_841),
        Language("fr", "French", "fr-de", 32_274_593),
        Language("de", "German", "fr-de", 32_274_593),
        Language("th", "Thai", "th-lo", 36_804_870),
        Language("ja", "Japanese", "ja", 38_764_152),
        Language("ko", "Korean", "ko", 37_771_646),
        Language("hi", "Hindi", "hi-mr-ur", 31_845_582),
    )
    private val all = languages.map { it.code }

    private fun parts(id: String, repo: String, vararg files: Pair<String, Long>) =
        files.map { (name, size) -> Part("${id}_$name", "$HF$repo/$name", "speech/$id/$name", size) }

    val TINY = Model("tiny", "TinyASR", all, 32_201_841, Speed.FASTEST)
    private val europe = listOf("en", "es", "fr", "de")
    val models = listOf(
        TINY,
        Model("110m", "Parakeet 110M", listOf("en"), 131_662_124, Speed.FAST, listOf(
            Part("110m", "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-nemo-parakeet_tdt_ctc_110m-en-36000-int8.tar.bz2",
                "speech/110m/model.tar.bz2", 104_337_827, mapOf("model.int8.onnx" to 131_652_171L, "tokens.txt" to 9_953L)))),
        Model("v2", "Parakeet v2", listOf("en"), 661_288_526, Speed.SLOWER, parts("v2",
            "csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8/resolve/c71fb9dd741f3f98f5149db796c59affd29341f3",
            "tokens.txt" to 9_384, "decoder.int8.onnx" to 7_257_753, "joiner.int8.onnx" to 1_739_080, "encoder.int8.onnx" to 652_282_309)),
        Model("v3", "Parakeet v3", europe, 671_607_391, Speed.SLOWER, parts("v3",
            "csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/1b9656b62082e659d631466eedad15e7fa75b2e0",
            "tokens.txt" to 93_939, "decoder.int8.onnx" to 11_845_274, "joiner.int8.onnx" to 6_355_277, "encoder.int8.onnx" to 653_312_901)),
        Model("ultra", "Parakeet Ultra", europe, 671_607_441, Speed.SLOWER, parts("ultra",
            "csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-ultra-int8/resolve/4b0343cafa24552cee726dedd0c36d7aaf97d87d",
            "tokens.txt" to 93_939, "decoder.int8.onnx" to 11_845_274, "joiner.int8.onnx" to 6_355_277, "encoder.int8.onnx" to 653_312_951)),
        Model("whisper", "Whisper Small", all, 375_485_327, Speed.SLOWEST, parts("whisper",
            "csukuangfj/sherpa-onnx-whisper-small/resolve/8f3c18b358db4d1f2fc1eae49d75cd20989e4309",
            "small-tokens.txt" to 816_730, "small-encoder.int8.onnx" to 112_442_483, "small-decoder.int8.onnx" to 262_226_114)),
    )

    /**
     * 100 minus the published error rate, in percent. Only compare models within one language: each language has its own test.
     * English: LibriSpeech test-clean. German: Open ASR Leaderboard. Spanish, French: FLEURS (TinyASR and Moondream model cards).
     * Thai, Japanese, Korean (by letter) and Hindi: FLEURS, TinyASR model card.
     */
    private val accuracy = mapOf(
        "en" to mapOf("tiny" to 94.5, "110m" to 97.6, "v2" to 98.3, "v3" to 98.1, "ultra" to 98.5, "whisper" to 96.6),
        "de" to mapOf("tiny" to 93.3, "v3" to 95.9, "ultra" to 96.2),
        "es" to mapOf("tiny" to 94.3, "v3" to 96.9, "ultra" to 97.3),
        "fr" to mapOf("tiny" to 91.2, "v3" to 95.2, "ultra" to 95.7),
        "th" to mapOf("tiny" to 91.3), "ja" to mapOf("tiny" to 92.3), "ko" to mapOf("tiny" to 94.5), "hi" to mapOf("tiny" to 89.6),
    )
    fun accuracy(m: Model, l: Language): Double? = accuracy[l.code]?.get(m.id)
    fun accuracySource(l: Language) = when (l.code) {
        "en" -> "LibriSpeech, clear read-aloud English"
        "de" -> "Open ASR Leaderboard, German tests"
        "th", "ja", "ko" -> "FLEURS, ${l.name}, counted by letter"
        else -> "FLEURS, ${l.name}"
    }

    fun language(): Language = languages.firstOrNull { it.code == Store.language } ?: languages[0]
    fun modelsFor(l: Language) = models.filter { l.code in it.languages }
    fun model(id: String) = models.firstOrNull { it.id == id } ?: TINY
    fun size(m: Model, l: Language) = if (m === TINY) l.size else m.bytes

    /** The model you picked, when it knows the language. It may still be downloading. */
    fun picked(l: Language = language()) = model(Store.model).takeIf { l.code in it.languages } ?: TINY
    /** The model that writes the finished text right now: the picked one once it's here and runs, else TinyASR. */
    fun active(ctx: Context, l: Language = language()) = picked(l).takeIf { it === TINY || (ready(ctx, it, l) && !broken(it)) } ?: TINY

    // ---- files ----

    fun dir(ctx: Context): File = File(ctx.getExternalFilesDir(null), "models")
    fun folder(ctx: Context, m: Model) = File(dir(ctx), "speech/${m.id}")
    private fun file(ctx: Context, p: Part) = File(dir(ctx), p.path)
    /** Downloads land here first, so a half-finished file is never taken for a model. */
    private fun landing(ctx: Context, p: Part) = File(dir(ctx), p.path + ".part")
    private fun tinyPart(l: Language): Part? = if (l.pack == BUNDLED) null else
        Part("asr_" + l.pack, ASR_URL + l.pack + ".tzf.gz", "tinyasr/" + l.pack + ".tzf.gz", l.size)

    private fun partReady(ctx: Context, p: Part) = file(ctx, p).let { f ->
        if (p.holds.isEmpty()) f.length() == p.size else p.holds.all { (name, size) -> File(f.parentFile, name).length() == size }
    }
    /** Everything [m] needs for [l]. TinyASR comes along for the live words. */
    private fun needs(m: Model, l: Language) = listOfNotNull(tinyPart(l)) + m.parts
    fun onPhone(ctx: Context, l: Language) = tinyPart(l)?.let { partReady(ctx, it) } ?: true
    fun ready(ctx: Context, m: Model, l: Language) = if (m === TINY) onPhone(ctx, l) else m.parts.all { partReady(ctx, it) }
    /** True when Sibau can write [l] down, with either model. */
    fun speechReady(ctx: Context, l: Language = language()) = onPhone(ctx, l) || active(ctx, l) !== TINY
    fun toDownload(ctx: Context, m: Model, l: Language) = needs(m, l).filter { !partReady(ctx, it) }.sumOf { it.size }

    /** The gzipped TinyASR model for [l]; only call when [onPhone]. */
    fun speechModel(ctx: Context, l: Language): InputStream =
        tinyPart(l)?.let { file(ctx, it).inputStream() } ?: ctx.assets.open("asr/$BUNDLED.tzfz")
    fun voiceDetector(ctx: Context): InputStream = ctx.assets.open("asr/silero_vad.onnxz")

    /** Removes what older versions left behind: retired models, and packs for languages Sibau no longer lists. */
    fun deleteOldModels(ctx: Context) {
        listOf("parakeet", "gemma").forEach { File(dir(ctx), it).deleteRecursively() }
        val keep = languages.map { it.pack + ".tzf.gz" }
        File(dir(ctx), "tinyasr").listFiles()?.forEach { f -> if (keep.none { f.name.startsWith(it) }) f.delete() }
    }

    fun delete(ctx: Context, m: Model) {
        if (m === TINY) return
        cancel(ctx, m.parts)
        folder(ctx, m).deleteRecursively()
        forgive(m)
        if (Store.model == m.id) Store.model = TINY.id else Store.touch()
    }

    // ---- can this phone run it? ----

    /** A model that took Sibau down twice while loading is left alone until you pick it again. */
    fun broken(m: Model) = Store.getLong("loads_" + m.id) >= 2
    fun loading(m: Model) = Store.putNow("loads_" + m.id, maxOf(0, Store.getLong("loads_" + m.id)) + 1)
    fun loaded(m: Model) = Store.putNow("loads_" + m.id, 0)
    fun forgive(m: Model) = Store.putNow("loads_" + m.id, 0)
    fun memoryFor(ctx: Context, m: Model): Boolean {
        val i = ActivityManager.MemoryInfo()
        ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(i)
        return i.availMem > m.bytes * 5 / 4
    }

    // ---- downloads ----

    private val BUSY = listOf(DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PENDING, DownloadManager.STATUS_PAUSED)
    private const val NONE = -1L
    private const val FAILED = -2L
    @Volatile private var unpacking = false

    private fun key(p: Part) = "dl_" + p.key
    private fun row(dm: DownloadManager, id: Long): Pair<Int, Long>? = dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
        if (!c.moveToFirst()) null else c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) to
            c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)).coerceAtLeast(0)
    }

    /** Starts what's missing through Android's download manager, which carries on in the background. False when there's no room. */
    fun download(ctx: Context, m: Model, l: Language): Boolean {
        val dm = ctx.getSystemService(DownloadManager::class.java)
        settle(ctx)
        val missing = needs(m, l).filter { !partReady(ctx, it) }
        dir(ctx).mkdirs()
        if (dir(ctx).usableSpace < missing.sumOf { it.size + it.holds.values.sum() } + 100_000_000) {
            missing.forEach { if (Store.getLong(key(it)) < 0) Store.putLong(key(it), FAILED) }
            return false
        }
        for (p in missing) {
            val id = Store.getLong(key(p))
            if (id >= 0 && row(dm, id)?.first in BUSY + DownloadManager.STATUS_SUCCESSFUL) continue
            if (id >= 0) dm.remove(id)
            val f = landing(ctx, p); f.parentFile?.mkdirs(); f.delete()
            Store.putLong(key(p), dm.enqueue(DownloadManager.Request(Uri.parse(p.url))
                .setTitle("Sibau: ${if (p in m.parts) m.name else "${l.name} live words"}")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationInExternalFilesDir(ctx, null, "models/${p.path}.part")
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(false)))
        }
        return true
    }

    fun cancel(ctx: Context, m: Model, l: Language) = cancel(ctx, needs(m, l))
    private fun cancel(ctx: Context, parts: List<Part>) {
        val dm = ctx.getSystemService(DownloadManager::class.java)
        for (p in parts) {
            val id = Store.getLong(key(p))
            if (id >= 0 && !partReady(ctx, p)) { dm.remove(id); landing(ctx, p).delete() }
            Store.putLong(key(p), NONE)
        }
    }

    /** Moves finished downloads into place. Cheap when there are none. */
    @Synchronized fun settle(ctx: Context) {
        val dm = ctx.getSystemService(DownloadManager::class.java)
        for (p in languages.mapNotNull { tinyPart(it) }.distinctBy { it.key } + models.flatMap { it.parts }) {
            val id = Store.getLong(key(p))
            if (id < 0) continue
            if (partReady(ctx, p)) { Store.putLong(key(p), NONE); continue }
            if (row(dm, id)?.first != DownloadManager.STATUS_SUCCESSFUL) continue
            val from = landing(ctx, p)
            if (from.length() != p.size) { dm.remove(id); from.delete(); Store.putLong(key(p), FAILED); continue }
            if (p.holds.isNotEmpty()) { unpack(ctx, dm, id, p, from); continue }
            val ok = from.renameTo(file(ctx, p))
            dm.remove(id)
            Store.putLong(key(p), if (ok) NONE else FAILED)
            Store.touch()
        }
    }

    private fun unpack(ctx: Context, dm: DownloadManager, id: Long, p: Part, from: File) {
        if (unpacking) return
        unpacking = true
        Thread {
            val ok = try { unpack(from.inputStream(), from.parentFile!!, p.holds.keys); partReady(ctx, p) } catch (_: Exception) { false }
            dm.remove(id); from.delete()
            Store.putLong(key(p), if (ok) NONE else FAILED)
            unpacking = false
            Store.touch()
        }.start()
    }

    /** Takes the files called [names] out of a .tar.bz2, whatever folder they are in. */
    fun unpack(from: InputStream, to: File, names: Set<String>) =
        TarArchiveInputStream(BZip2CompressorInputStream(from.buffered(1 shl 16))).use { tar ->
            while (true) {
                val e = tar.nextEntry ?: break
                val name = e.name.substringAfterLast('/')
                if (!e.isFile || name !in names) continue
                val tmp = File(to, "$name.tmp")
                tmp.outputStream().use { tar.copyTo(it, 1 shl 16) }
                check(tmp.renameTo(File(to, name)))
            }
        }

    class Progress(val done: Long, val total: Long, val running: Boolean, val waiting: Boolean, val failed: Boolean) {
        val share get() = (done.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f)
    }

    /** How far the download of [m] is. Also puts finished files in place, so keep asking while one runs. */
    fun progress(ctx: Context, m: Model, l: Language): Progress {
        settle(ctx)
        val dm = ctx.getSystemService(DownloadManager::class.java)
        var done = 0L; var running = false; var moving = false; var failed = false
        val parts = needs(m, l)
        for (p in parts) {
            if (partReady(ctx, p)) { done += p.size; continue }
            val id = Store.getLong(key(p))
            if (id == FAILED) failed = true
            if (id < 0) continue
            val row = row(dm, id)
            if (row == null) { failed = true; continue }   // taken off the list in Android's own downloads screen
            done += row.second
            if (row.first == DownloadManager.STATUS_FAILED) failed = true else running = true
            if (row.first == DownloadManager.STATUS_RUNNING || row.first == DownloadManager.STATUS_SUCCESSFUL) moving = true
        }
        return Progress(done, parts.sumOf { it.size }, running && !failed, running && !moving, failed)
    }
}
