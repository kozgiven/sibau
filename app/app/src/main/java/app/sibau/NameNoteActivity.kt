package app.sibau

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp

/** The small naming box shown after a note is saved. Tap the Sibau button and say a name, or type it. */
class NameNoteActivity : ComponentActivity() {
    private var noteId by mutableLongStateOf(-1L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        noteId = intent.getLongExtra("note", -1L)
        window.setGravity(Gravity.BOTTOM)
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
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

    /** Say it or type it. Skip, or tapping outside, keeps the first words as the name. */
    @Composable
    private fun NameCard() {
        var name by rememberSaveable { mutableStateOf("") }
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        val save = { rename(name); finish() }
        SibauTheme {
            Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp).clip(RoundedCornerShape(22.dp)).background(BG)
                .verticalScroll(rememberScrollState()).padding(18.dp)) {
                T("Name this note", type(20, 700, spacing = -0.015f))
                Spacer(Modifier.height(12.dp))
                Field(name, "Say or type a name", Modifier.focusRequester(focus), done = save) { name = it }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton("Skip", Modifier.weight(1f), bg = SOFT, fg = INK) { finish() }
                    BigButton("Save", Modifier.weight(1f), onClick = save)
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
