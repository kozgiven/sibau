package app.sibau

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import app.sibau.engine.NoteFormat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Gets notes out of Sibau: into a folder you pick (such as an Obsidian vault) or through the share menu. */
object Export {
    private fun items(notes: List<Note>) = notes.map { NoteFormat.Item(it.title, it.text, it.created) }
    private fun stamp() = SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(Date())

    /**
     * Markdown and text write one file per note and leave files that are already there alone, so your edits
     * are safe. CSV writes one new spreadsheet. Returns how many notes were written.
     */
    fun toFolder(ctx: Context, tree: Uri, notes: List<Note>, format: Int): Int {
        val resolver = ctx.contentResolver
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val root = DocumentsContract.buildDocumentUriUsingTree(tree, rootId)
        fun create(name: String, content: String) {
            // a generic type keeps the file ending exactly as written
            val doc = DocumentsContract.createDocument(resolver, root, "application/octet-stream", name)
                ?: error("Couldn't create a file in that folder")
            resolver.openOutputStream(doc)?.use { it.write(content.toByteArray()) } ?: error("Couldn't write to that folder")
        }
        if (format == NoteFormat.CSV) {
            create("Sibau notes ${stamp()}.csv", NoteFormat.all(items(notes), format))
            return notes.size
        }
        val existing = HashSet<String>()
        resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, rootId),
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            while (c.moveToNext()) existing.add(c.getString(0))
        }
        var written = 0
        for (n in items(notes)) {
            val name = NoteFormat.fileName(n, format)
            if (name in existing) continue
            create(name, NoteFormat.single(n, format))
            written++
        }
        return written
    }

    /** One file with every note, handed to whichever app you choose. */
    fun shareIntent(ctx: Context, notes: List<Note>, format: Int): Intent {
        val dir = File(ctx.cacheDir, "share").apply { deleteRecursively(); mkdirs() }
        val file = File(dir, "Sibau notes ${stamp()}.${NoteFormat.extension(format)}")
        file.writeText(NoteFormat.all(items(notes), format))
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
        val send = Intent(Intent.ACTION_SEND).setType(NoteFormat.mime(format))
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = android.content.ClipData.newRawUri("Sibau notes", uri)
        return Intent.createChooser(send, "Share notes")
    }
}
