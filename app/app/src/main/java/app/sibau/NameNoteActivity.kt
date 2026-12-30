package app.sibau

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The small naming box shown after a note is saved. Tap the Sibau button and say a name, or type it. */
class NameNoteActivity : ComponentActivity() {
    private var noteId by mutableLongStateOf(-1L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        noteId = intent.getLongExtra("note", -1L)
        setContent {
            val note = remember(noteId) { Store.note(noteId) }
            if (note == null) LaunchedEffect(noteId) { finish() } else key(noteId) { NameCard() }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); noteId = intent.getLongExtra("note", -1L) }

    // while the pop-up is on screen, the next thing you say into the Sibau button is the name
    override fun onStart() { super.onStart(); spoken = ::saveSpoken }
    override fun onStop() { spoken = null; super.onStop() }

    private fun saveSpoken(said: String): Note? {
        val note = rename(said.trim().trimEnd('.', ',', '!', '?')) ?: return null
        finish()
        return note
    }

    private fun rename(name: String): Note? {
        val current = Store.note(noteId) ?: return null
        if (name.isBlank()) return current
        return current.copy(title = name.trim()).also { Store.updateNote(it) }
    }

    /** One line: say it or type it. Tapping outside keeps the first words as the name. */
    @Composable
    private fun NameCard() {
        var name by rememberSaveable { mutableStateOf("") }
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        val save = { rename(name); finish() }
        MaterialTheme(colorScheme = lightColorScheme(primary = INK, background = BG, surface = SURF)) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(SURF).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, placeholder = { Text("Say or type a name", color = MUTED) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { save() }),
                    modifier = Modifier.weight(1f).focusRequester(focus))
                Box(Modifier.size(48.dp).clip(CircleShape).background(INK).clickable(onClickLabel = "Save name") { save() },
                    contentAlignment = Alignment.Center) {
                    Text("✓", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    companion object {
        /** Set while the pop-up is showing: takes dictated text as the name. */
        var spoken: ((String) -> Note?)? = null
            private set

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
