package app.sibau

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The small "name this note" pop-up shown after a note is saved. Type a name, or tap the Sibau button and say it. */
class NameNoteActivity : ComponentActivity() {
    private var noteId by mutableLongStateOf(-1L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        noteId = intent.getLongExtra("note", -1L)
        setContent {
            val note = remember(noteId) { Store.note(noteId) }
            if (note == null) LaunchedEffect(noteId) { finish() } else key(noteId) { NameCard(note) }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); noteId = intent.getLongExtra("note", -1L) }

    @Composable
    private fun NameCard(note: Note) {
        var name by rememberSaveable { mutableStateOf("") }
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        val save = {
            val current = Store.note(note.id)
            if (current != null && name.isNotBlank()) Store.updateNote(current.copy(title = name.trim()))
            finish()
        }
        MaterialTheme(colorScheme = lightColorScheme(primary = INK, background = BG, surface = SURF)) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(SURF).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Name this note", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = INK)
                Text(note.text, fontSize = 13.sp, color = MUTED, maxLines = 3, overflow = TextOverflow.Ellipsis)
                OutlinedTextField(name, { name = it }, placeholder = { Text(note.title, color = MUTED) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus))
                Text("Type it, or tap the Sibau button and say it.", fontSize = 12.sp, color = MUTED)
                BigButton("Save name", enabled = name.isNotBlank()) { save() }
                TextButton(onClick = { finish() }, modifier = Modifier.fillMaxWidth()) { Text("Skip", color = MUTED) }
            }
        }
    }

    companion object {
        fun launch(ctx: Context, noteId: Long) {
            // not over the lock screen: the pop-up shows what you said
            if (ctx.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
            try {
                ctx.startActivity(Intent(ctx, NameNoteActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("note", noteId))
            } catch (_: Exception) {}   // the note is saved either way
        }
    }
}
