package app.sibau

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import java.io.File
import java.io.InputStream

/**
 * TinyASR does speech to text (English, Spanish, Italian and Portuguese ship inside the app, other languages are
 * downloaded when picked) and Gemma 3 270M writes titles (downloaded once). All from Hugging Face.
 */
object Models {
    data class Part(val key: String, val url: String, val path: String, val size: Long)
    data class Language(val code: String, val name: String, val pack: String, val size: Long)

    private const val BUNDLED = "en-es-it-pt"
    private const val ASR_URL = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/"

    val languages = listOf(
        Language("en", "English", "en-es-it-pt", 32_201_841),
        Language("es", "Spanish", "en-es-it-pt", 32_201_841),
        Language("it", "Italian", "en-es-it-pt", 32_201_841),
        Language("pt", "Portuguese", "en-es-it-pt", 32_201_841),
        Language("fr", "French", "fr-de", 32_274_593),
        Language("de", "German", "fr-de", 32_274_593),
        Language("nl", "Dutch", "nl-sv-no-da-is-af", 38_278_216),
        Language("sv", "Swedish", "nl-sv-no-da-is-af", 38_278_216),
        Language("da", "Danish", "nl-sv-no-da-is-af", 38_278_216),
        Language("no", "Norwegian", "nl-sv-no-da-is-af", 38_278_216),
        Language("pl", "Polish", "pl-cs-sk", 31_813_763),
        Language("cs", "Czech", "pl-cs-sk", 31_813_763),
        Language("sk", "Slovak", "pl-cs-sk", 31_813_763),
        Language("ru", "Russian", "en-ru-uk", 33_400_935),
        Language("uk", "Ukrainian", "en-ru-uk", 33_400_935),
        Language("ro", "Romanian", "ro-sq", 36_809_390),
        Language("el", "Greek", "el", 35_845_004),
        Language("hu", "Hungarian", "hu-fi-et", 37_774_766),
        Language("fi", "Finnish", "hu-fi-et", 37_774_766),
        Language("et", "Estonian", "hu-fi-et", 37_774_766),
        Language("lt", "Lithuanian", "lt-lv", 36_807_639),
        Language("lv", "Latvian", "lt-lv", 36_807_639),
        Language("bg", "Bulgarian", "bg-sr-hr-bs-sl-mk", 36_792_910),
        Language("hr", "Croatian", "bg-sr-hr-bs-sl-mk", 36_792_910),
        Language("sr", "Serbian", "bg-sr-hr-bs-sl-mk", 36_792_910),
        Language("sl", "Slovenian", "bg-sr-hr-bs-sl-mk", 36_792_910),
        Language("tr", "Turkish", "tr-az", 31_313_496),
        Language("ar", "Arabic", "ar", 31_288_180),
        Language("fa", "Persian", "fa", 35_815_690),
        Language("he", "Hebrew", "he", 37_799_563),
        Language("hi", "Hindi", "hi-mr-ur", 31_845_582),
        Language("ur", "Urdu", "hi-mr-ur", 31_845_582),
        Language("bn", "Bengali", "bn", 35_834_382),
        Language("ta", "Tamil", "ta-te-kn-ml", 38_749_394),
        Language("te", "Telugu", "ta-te-kn-ml", 38_749_394),
        Language("th", "Thai", "th-lo", 36_804_870),
        Language("lo", "Lao", "th-lo", 36_804_870),
        Language("km", "Khmer", "en-km", 30_127_841),
        Language("my", "Burmese", "my", 35_838_550),
        Language("vi", "Vietnamese", "vi", 36_794_068),
        Language("id", "Indonesian", "id-ms", 31_307_736),
        Language("ms", "Malay", "id-ms", 31_307_736),
        Language("zh", "Chinese", "zh", 37_248_428),
        Language("yue", "Cantonese", "yue", 39_728_127),
        Language("ja", "Japanese", "ja", 38_764_152),
        Language("ko", "Korean", "ko", 37_771_646),
    )

    fun language(): Language = languages.firstOrNull { it.code == Store.language } ?: languages[0]

    private val titleParts = listOf(
        Part("gm", "https://huggingface.co/onnx-community/gemma-3-270m-it-ONNX/resolve/main/onnx/model_q4.onnx",
            "gemma/model_q4.onnx", 242_522),
        Part("gd", "https://huggingface.co/onnx-community/gemma-3-270m-it-ONNX/resolve/main/onnx/model_q4.onnx_data",
            "gemma/model_q4.onnx_data", 322_933_248),
    )

    private fun speechPart(l: Language): Part? = if (l.pack == BUNDLED) null else
        Part("asr_" + l.pack, ASR_URL + l.pack + ".tzf.gz", "tinyasr/" + l.pack + ".tzf.gz", l.size)

    /** Everything that has to be downloaded for the current settings. */
    private fun parts() = listOfNotNull(speechPart(language())) + titleParts
    fun totalBytes() = parts().sumOf { it.size }

    /** The gzipped speech model for [l]; only call when [speechReady]. */
    fun speechModel(ctx: Context, l: Language): InputStream =
        speechPart(l)?.let { file(ctx, it).inputStream() } ?: ctx.assets.open("asr/$BUNDLED.tzfz")
    fun voiceDetector(ctx: Context): InputStream = ctx.assets.open("asr/silero_vad.onnxz")

    fun dir(ctx: Context): File = File(ctx.getExternalFilesDir(null), "models")
    fun file(ctx: Context, p: Part) = File(dir(ctx), p.path)
    fun gemma(ctx: Context) = file(ctx, titleParts[0])

    fun partReady(ctx: Context, p: Part) = file(ctx, p).let { it.exists() && it.length() == p.size }
    fun speechReady(ctx: Context) = speechPart(language())?.let { partReady(ctx, it) } ?: true
    fun gemmaReady(ctx: Context) = titleParts.all { partReady(ctx, it) }
    fun allReady(ctx: Context) = parts().all { partReady(ctx, it) }

    /** Sibau 1.x kept a 670 MB speech model on the phone that nothing reads any more. */
    fun deleteOldModel(ctx: Context) { File(dir(ctx), "parakeet").deleteRecursively() }

    /** Starts (or resumes) downloads through Android's download manager, so they continue in the background. */
    fun download(ctx: Context) {
        val dm = ctx.getSystemService(DownloadManager::class.java)
        val parts = parts()
        for (p in parts) {
            if (partReady(ctx, p)) continue
            val id = Store.getLong("dl_" + p.key)
            if (id >= 0 && status(dm, id) in listOf(DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PENDING, DownloadManager.STATUS_PAUSED)) continue
            if (id >= 0) dm.remove(id)
            val f = file(ctx, p); f.parentFile?.mkdirs(); if (f.exists()) f.delete()
            val req = DownloadManager.Request(Uri.parse(p.url))
                .setTitle("Sibau model " + (parts.indexOf(p) + 1) + " of " + parts.size)
                .setDescription(p.path.substringAfterLast('/'))
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationInExternalFilesDir(ctx, null, "models/" + p.path)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(false)
            Store.putLong("dl_" + p.key, dm.enqueue(req))
        }
    }

    private fun status(dm: DownloadManager, id: Long): Int =
        dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (c.moveToFirst()) c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) else -1
        } ?: -1

    data class Progress(val done: Long, val total: Long, val running: Boolean, val failed: Boolean)

    fun progress(ctx: Context): Progress {
        val dm = ctx.getSystemService(DownloadManager::class.java)
        var done = 0L; var running = false; var failed = false
        for (p in parts()) {
            if (partReady(ctx, p)) { done += p.size; continue }
            val id = Store.getLong("dl_" + p.key)
            if (id < 0) continue
            dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
                if (c.moveToFirst()) {
                    val st = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                    done += c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)).coerceAtLeast(0)
                    if (st == DownloadManager.STATUS_FAILED) failed = true
                    if (st == DownloadManager.STATUS_RUNNING || st == DownloadManager.STATUS_PENDING || st == DownloadManager.STATUS_PAUSED) running = true
                }
            }
        }
        return Progress(done, totalBytes(), running, failed)
    }
}
