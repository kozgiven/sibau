package app.sibau

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import java.io.File

/** The two AI models: Parakeet (speech to text) and Gemma 3 270M (titles), downloaded once from Hugging Face. */
object Models {
    data class Part(val key: String, val url: String, val path: String, val size: Long)

    val parts = listOf(
        Part("enc", "https://huggingface.co/istupakov/parakeet-tdt-0.6b-v3-onnx/resolve/main/encoder-model.int8.onnx",
            "parakeet/encoder-model.int8.onnx", 652_183_999),
        Part("dec", "https://huggingface.co/istupakov/parakeet-tdt-0.6b-v3-onnx/resolve/main/decoder_joint-model.int8.onnx",
            "parakeet/decoder_joint-model.int8.onnx", 18_202_004),
        Part("gm", "https://huggingface.co/onnx-community/gemma-3-270m-it-ONNX/resolve/main/onnx/model_q4.onnx",
            "gemma/model_q4.onnx", 242_522),
        Part("gd", "https://huggingface.co/onnx-community/gemma-3-270m-it-ONNX/resolve/main/onnx/model_q4.onnx_data",
            "gemma/model_q4.onnx_data", 322_933_248),
    )
    val totalBytes = parts.sumOf { it.size }

    fun dir(ctx: Context): File = File(ctx.getExternalFilesDir(null), "models")
    fun file(ctx: Context, p: Part) = File(dir(ctx), p.path)
    fun encoder(ctx: Context) = file(ctx, parts[0])
    fun decoder(ctx: Context) = file(ctx, parts[1])
    fun gemma(ctx: Context) = file(ctx, parts[2])

    fun partReady(ctx: Context, p: Part) = file(ctx, p).let { it.exists() && it.length() == p.size }
    fun parakeetReady(ctx: Context) = partReady(ctx, parts[0]) && partReady(ctx, parts[1])
    fun gemmaReady(ctx: Context) = partReady(ctx, parts[2]) && partReady(ctx, parts[3])
    fun allReady(ctx: Context) = parts.all { partReady(ctx, it) }

    /** Starts (or resumes) downloads through Android's download manager, so they continue in the background. */
    fun download(ctx: Context) {
        val dm = ctx.getSystemService(DownloadManager::class.java)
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
        for (p in parts) {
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
        return Progress(done, totalBytes, running, failed)
    }
}
