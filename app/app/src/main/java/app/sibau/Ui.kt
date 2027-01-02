package app.sibau

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import app.sibau.engine.NoteFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

val BG = Color(0xFFF2F8FE); val SURF = Color.White; val INK = Color(0xFF0A1F33); val MUTED = Color(0xFF5A6B7D)
val LINE = Color(0xFFDAE6F1); val ACC = Color(0xFF0B6BCB); val ACC_SOFT = Color(0xFFDFF1FF)
val OK = Color(0xFF1F9D63); val OK_SOFT = Color(0xFFDDF3E7); val GOLD = Color(0xFFB87512)

@Composable
fun SibauApp(a: MainActivity) {
    MaterialTheme(colorScheme = lightColorScheme(primary = INK, background = BG, surface = SURF)) {
        Surface(color = BG, modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            var showSetup by remember { mutableStateOf(!Store.setupDone) }
            if (showSetup) SetupScreen(a) { a.finishSetup(); showSetup = false }
            else if (a.openNote >= 0) key(a.openNote) { NoteScreen(a.openNote) { a.openNote = -1 } }
            else Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    when (a.tab) {
                        0 -> NotesScreen { a.openNote = it }
                        1 -> WordsScreen()
                        else -> SettingsScreen(a) { showSetup = true }
                    }
                }
                NavBar(a.tab) { a.tab = it }
            }
        }
    }
}

// ---------------- building blocks ----------------

@Composable fun H1(t: String, sub: String? = null) = Column(Modifier.padding(top = 8.dp, bottom = 4.dp)) {
    Text(t, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = INK, letterSpacing = (-0.5).sp)
    if (sub != null) Text(sub, fontSize = 13.sp, color = MUTED)
}

@Composable fun Card(modifier: Modifier = Modifier, pad: Int = 16, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(SURF).border(1.dp, LINE, RoundedCornerShape(18.dp)).padding(pad.dp), content = content)

@Composable fun Chip(t: String, bg: Color = BG, fg: Color = INK, onClick: (() -> Unit)? = null) =
    Text(t, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = fg,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(bg).let { if (onClick != null) it.clickable { onClick() } else it }
            .padding(horizontal = 12.dp, vertical = 7.dp))

@Composable fun BigButton(t: String, enabled: Boolean = true, onClick: () -> Unit) =
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (enabled) INK else LINE)
        .clickable(enabled = enabled) { onClick() }.padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
        Text(t, color = if (enabled) Color.White else MUTED, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }

@Composable fun SectionLabel(t: String) =
    Text(t.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MUTED, letterSpacing = 0.6.sp,
        modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 6.dp))

@Composable fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(LINE))

@Composable
fun NavBar(sel: Int, onSel: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().background(SURF).border(1.dp, LINE).padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceAround) {
        listOf("Notes" to "▤", "Words" to "Aa", "Settings" to "⚙").forEachIndexed { i, (label, glyph) ->
            val on = i == sel
            Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable { onSel(i) }.padding(horizontal = 14.dp, vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.clip(RoundedCornerShape(50)).background(if (on) ACC_SOFT else Color.Transparent).padding(horizontal = 18.dp, vertical = 3.dp)) {
                    Text(glyph, fontSize = 17.sp, color = if (on) ACC else MUTED, fontWeight = FontWeight.Bold)
                }
                Text(label, fontSize = 11.sp, color = if (on) INK else MUTED, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

// ---------------- setup ----------------

@Composable
fun SetupScreen(a: MainActivity, brand: PhoneBrand = phoneBrand(), onDone: () -> Unit) {
    val tick by a.resumeTick
    val mic = remember(tick) { a.micGranted() }
    var a11y by remember { mutableStateOf(SibauAccessibility.isEnabled(a)) }
    LaunchedEffect(tick) { while (true) { a11y = SibauAccessibility.isEnabled(a); delay(1500) } }
    val battery = remember(tick) { a.batteryOk() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.sibau_logo), contentDescription = null,
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(11.dp)))
            Text("sibau", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = INK)
        }
        Text("One button.\nTalk anywhere.", fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, color = INK)
        Text("Typing in a box? Sibau types what you say into it. Nothing selected? It saves a note you can name.",
            fontSize = 14.sp, color = MUTED, lineHeight = 20.sp)

        Step(1, "Microphone", "So Sibau can hear you", mic) { a.askMic() }

        Card(pad = 14) {
            StepRow(2, "Turn on the Sibau button", "Tap Open, find \"Sibau button\" and switch it on. It may be in a list of downloaded or installed apps.", a11y,
                if (a11y) null else "Open") { a.openAccessibility() }
            // Android 13+ blocks accessibility for apps installed outside an app store until this is allowed
            if (!a11y && Build.VERSION.SDK_INT >= 33) {
                Spacer(Modifier.height(8.dp))
                Text("Greyed out or \"Restricted setting\"? Try switching it on once. Then tap below, ⋮ (top right) › Allow restricted settings, and try again.",
                    fontSize = 12.sp, color = MUTED, lineHeight = 17.sp)
                Spacer(Modifier.height(6.dp))
                Chip("Open App info", onClick = { a.openAppInfo() })
            }
        }

        Card(pad = 14) {
            StepRow(3, "Keep it running",
                "Phones close background apps to save battery. " +
                    if (brand == PhoneBrand.XIAOMI) "Set battery to \"No restrictions\" and turn on Autostart."
                    else "Tap Battery and allow it. If you see choices, pick \"Unrestricted\" or \"Don't optimise\".",
                battery, if (battery) null else "Battery") { a.askBattery() }
            if (brand == PhoneBrand.XIAOMI) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Autostart", onClick = { a.openAutostart() })
                    Chip("Lock screen permission", onClick = { a.openXiaomiPermissions() })
                }
                Spacer(Modifier.height(6.dp))
                Text("For the lock screen: Other permissions › Show on Lock screen › Allow.", fontSize = 12.sp, color = MUTED, lineHeight = 17.sp)
            }
            if (brand == PhoneBrand.SAMSUNG) {
                Spacer(Modifier.height(8.dp))
                Text("Also add Sibau to \"Never sleeping apps\" (search for it in Settings).", fontSize = 12.sp, color = MUTED, lineHeight = 17.sp)
            }
        }

        Spacer(Modifier.height(4.dp))
        BigButton(if (mic && a11y) "Start Sibau" else "Finish the steps above", enabled = mic && a11y) { onDone() }
        Text("Everything runs on your phone. The internet is only used to download extra languages.",
            fontSize = 12.sp, color = MUTED, modifier = Modifier.padding(bottom = 12.dp))
    }
}

@Composable
fun Step(n: Int, title: String, sub: String, done: Boolean, onClick: () -> Unit) =
    Card(pad = 14) { StepRow(n, title, sub, done, if (done) null else "Allow", onClick) }

@Composable
fun StepRow(n: Int, title: String, sub: String, done: Boolean, action: String?, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(if (done) OK_SOFT else ACC_SOFT), contentAlignment = Alignment.Center) {
            Text(if (done) "✓" else "$n", color = if (done) OK else ACC, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = INK)
            Text(sub, fontSize = 12.sp, color = MUTED, lineHeight = 16.sp)
        }
        if (action != null) Chip(action, INK, Color.White, onClick)
    }
}

// ---------------- notes ----------------

private fun dayLabel(t: Long): String {
    val c = Calendar.getInstance(); val n = Calendar.getInstance(); c.timeInMillis = t
    val sameDay = { a: Calendar, b: Calendar -> a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR) }
    val d = SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date(t))
    if (sameDay(c, n)) return "Today · $d"
    n.add(Calendar.DAY_OF_YEAR, -1)
    if (sameDay(c, n)) return "Yesterday · $d"
    return SimpleDateFormat("EEEE d MMM yyyy", Locale.getDefault()).format(Date(t))
}
private fun time(t: Long) = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(t))
private fun dur(ms: Long) = "%d:%02d".format(ms / 60000, (ms / 1000) % 60)

@Composable
fun NotesScreen(onOpen: (Long) -> Unit) {
    val notes by Store.notes.collectAsState()
    var q by remember { mutableStateOf("") }
    val shown = notes.filter { q.isBlank() || it.title.contains(q, true) || it.text.contains(q, true) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(vertical = 12.dp)) {
        item { H1("Notes", "${notes.size} note${if (notes.size == 1) "" else "s"} · all on this phone") }
        item {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SURF).border(1.dp, LINE, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("⌕  ", color = MUTED, fontSize = 16.sp)
                Box(Modifier.weight(1f)) {
                    if (q.isEmpty()) Text("Search what you said", color = MUTED, fontSize = 14.sp)
                    BasicTextField(q, { q = it }, singleLine = true, textStyle = TextStyle(fontSize = 14.sp, color = INK),
                        cursorBrush = SolidColor(ACC), modifier = Modifier.fillMaxWidth())
                }
            }
        }
        if (notes.isEmpty()) item {
            Card {
                Text("No notes yet", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = INK)
                Spacer(Modifier.height(6.dp))
                Text("Tap the floating Sibau button when no text box is selected, talk, then tap it again. Your note shows up here with a title and the date.\n\nIf a text box is selected (like YouTube search), Sibau types into it instead.",
                    fontSize = 14.sp, color = MUTED, lineHeight = 20.sp)
            }
        }
        var lastDay = ""
        shown.forEach { n ->
            val day = dayLabel(n.created)
            if (day != lastDay) { lastDay = day; item(key = "d$day") { Text(day, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MUTED, modifier = Modifier.padding(top = 6.dp)) } }
            item(key = n.id) {
                Card(Modifier.clickable { onOpen(n.id) }, pad = 14) {
                    Text(n.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = INK)
                    Spacer(Modifier.height(3.dp))
                    Text("${time(n.created)} · ${dur(n.durationMs)}", fontSize = 12.sp, color = MUTED)
                    Spacer(Modifier.height(5.dp))
                    Text(n.text, fontSize = 14.sp, color = Color(0xFF3F3E45), maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 19.sp)
                }
            }
        }
    }
}

@Composable
fun NoteScreen(id: Long, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val note = remember(id) { Store.note(id) }
    if (note == null) { LaunchedEffect(Unit) { onBack() }; return }
    var title by remember { mutableStateOf(note.title) }
    var text by remember { mutableStateOf(note.text) }
    var confirmDelete by remember { mutableStateOf(false) }
    // only what you changed here is written, so a name given in the pop-up isn't put back to the old one
    var savedTitle by remember { mutableStateOf(note.title) }
    var savedText by remember { mutableStateOf(note.text) }
    val save = {
        val cur = Store.note(id)
        if (cur != null && (title != savedTitle || text != savedText)) {
            Store.updateNote(cur.copy(
                title = if (title != savedTitle) title.ifBlank { "Untitled" } else cur.title,
                text = if (text != savedText) text else cur.text))
            savedTitle = title; savedText = text
        }
    }
    // the careful transcript can arrive while the note is open: show it unless you have started editing
    val notes by Store.notes.collectAsState()
    LaunchedEffect(notes) {
        val cur = Store.note(id) ?: return@LaunchedEffect
        if (title == savedTitle) { title = cur.title; savedTitle = cur.title }
        if (text == savedText) { text = cur.text; savedText = cur.text }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { save() }
    DisposableEffect(Unit) { onDispose { save() } }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete this note?") },
        text = { Text("It can't be brought back.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; Store.deleteNote(id); onBack() }) { Text("Delete", color = ACC) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Keep") } },
    )
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RoundBtn("←") { onBack() }
            Spacer(Modifier.weight(1f))
            RoundBtn("⧉") { copy(ctx, text); Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show() }
            Spacer(Modifier.width(8.dp))
            RoundBtn("↗") {
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, text), "Share note"))
            }
            Spacer(Modifier.width(8.dp))
            RoundBtn("🗑") { confirmDelete = true }
        }
        BasicTextField(title, { title = it }, textStyle = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, color = INK, lineHeight = 32.sp),
            cursorBrush = SolidColor(ACC), modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Chip(SimpleDateFormat("EEE d MMM · h:mm a", Locale.getDefault()).format(Date(note.created)), SURF)
            Chip(dur(note.durationMs), SURF)
        }
        Card(pad = 18) {
            BasicTextField(text, { text = it }, textStyle = TextStyle(fontSize = 16.sp, color = INK, lineHeight = 24.sp),
                cursorBrush = SolidColor(ACC), modifier = Modifier.fillMaxWidth())
        }
        BigButton("Copy text") { copy(ctx, text); Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show() }
    }
}

private fun copy(ctx: android.content.Context, t: String) =
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Sibau", t))

@Composable fun RoundBtn(g: String, onClick: () -> Unit) =
    Box(Modifier.size(40.dp).clip(CircleShape).background(SURF).border(1.dp, LINE, CircleShape).clickable { onClick() }, contentAlignment = Alignment.Center) {
        Text(g, fontSize = 17.sp, color = INK)
    }

// ---------------- words ----------------

@Composable
fun WordsScreen() {
    val words by Store.words.collectAsState()
    var heard by remember { mutableStateOf("") }
    var out by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(vertical = 12.dp)) {
        item { H1("Words", "Names Sibau should always get right") }
        item {
            Card(pad = 14) {
                Text("Add a fix", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = INK)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(heard, { heard = it }, label = { Text("What it writes (e.g. jon doe)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(out, { out = it }, label = { Text("What it should be (e.g. John Doe)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                BigButton("Add", enabled = heard.isNotBlank() && out.isNotBlank()) {
                    Store.setWords(words.filter { it.first != heard.trim() } + (heard.trim() to out.trim())); heard = ""; out = ""
                }
            }
        }
        if (words.isNotEmpty()) item {
            Card(pad = 4) {
                words.forEachIndexed { i, (h, o) ->
                    if (i > 0) Divider()
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(h, fontSize = 14.sp, color = MUTED, modifier = Modifier.width(110.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("›  ", color = MUTED)
                        Text(o, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = INK, modifier = Modifier.weight(1f))
                        Text("✕", color = MUTED, modifier = Modifier.clip(CircleShape).clickable { Store.setWords(words.filterIndexed { j, _ -> j != i }) }.padding(6.dp))
                    }
                }
            }
        }
        item { Text("Fixes apply to typed text and to notes.", fontSize = 12.sp, color = MUTED) }
    }
}

// ---------------- settings ----------------

@Composable
fun SettingsScreen(a: MainActivity, onSetup: () -> Unit) {
    val v by Store.settingsVersion.collectAsState()
    val tick by a.resumeTick
    var ready by remember(tick, v) { mutableStateOf(Models.speechReady(a)) }
    LaunchedEffect(v, ready) { while (!ready) { delay(1000); ready = Models.speechReady(a) } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
        H1("Settings")
        key(v) {
            SectionLabel("Button")
            Card(pad = 4) {
                ToggleRow("Show the button", null, Store.showButton) { Store.showButton = it }
                Divider()
                ChoiceRow("Style", ButtonStyle.names, Store.buttonStyle) { Store.buttonStyle = it }
                Divider()
                ChoiceRow("Size", listOf("Small", "Medium", "Large"), Store.buttonSize) { Store.buttonSize = it }
                Divider()
                ChoiceRow("See-through when idle", listOf("50%", "70%", "90%"), listOf(50, 70, 90).indexOf(Store.idleOpacity).coerceAtLeast(0)) {
                    Store.idleOpacity = listOf(50, 70, 90)[it]
                }
                Divider()
                ToggleRow("Haptic tap", null, Store.haptics) { Store.haptics = it }
            }
            SectionLabel("Speech")
            Card(pad = 4) {
                LanguageRows()
                if (!ready) { Divider(); DownloadRow(a) }
            }
            SectionLabel("Notes")
            Card(pad = 4) {
                ToggleRow("Ask for a name", "A pop-up after each new note", Store.askName) { Store.askName = it }
            }
            SectionLabel("Export")
            Card(pad = 4) {
                ChoiceRow("Format", NoteFormat.names, Store.exportFormat) { Store.exportFormat = it }
                Divider()
                InfoRow("Save to a folder", if (Store.exportFormat == NoteFormat.CSV) "One spreadsheet" else "One file per note. Pick your Obsidian vault here", "›") { a.export() }
                Store.exportFolder?.let {
                    Divider()
                    InfoRow("Change folder", Uri.decode(it).substringAfterLast(':'), "›") { a.pickExportFolder() }
                }
                Divider()
                InfoRow("Share", "All notes in one file: Drive, email, chat apps", "›") { a.shareNotes() }
            }
            SectionLabel("Backup")
            Card(pad = 4) {
                InfoRow("Back up notes", "Notes and Words, to move to another phone", "›") { a.backUp() }
                Divider()
                InfoRow("Restore from a backup", "Adds what's missing, replaces nothing", "›") { a.restoreBackup() }
            }
            SectionLabel("Typing")
            Card(pad = 4) {
                ToggleRow("Type into the selected box", "Off = always save as a note", Store.typeIntoBox) { Store.typeIntoBox = it }
                Divider()
                ToggleRow("Tidy the text", "Remove um, uh and repeats", Store.tidy) { Store.tidy = it }
            }
        }
        SectionLabel("Help")
        Card(pad = 4) {
            InfoRow("Run setup again", if (phoneBrand() == PhoneBrand.XIAOMI) "Microphone, button, battery and lock screen" else "Microphone, button and battery", "›", onClick = onSetup)
        }
        Text("Sibau 2.7 · open source · audio is never saved and nothing leaves this phone.",
            fontSize = 12.sp, color = MUTED, modifier = Modifier.padding(vertical = 16.dp))
    }
}

@Composable
fun DownloadRow(a: MainActivity) {
    var progress by remember { mutableStateOf(Models.progress(a)) }
    LaunchedEffect(Store.language) { while (true) { progress = Models.progress(a); delay(1000) } }
    if (progress.running) InfoRow("Downloading " + Models.language().name, "%d / %d MB".format(progress.done / 1_000_000, progress.total / 1_000_000), "")
    else InfoRow("Download " + Models.language().name, "%d MB, once".format(Models.totalBytes() / 1_000_000) + if (progress.failed) " · failed, tap to retry" else "", "↓") {
        Models.download(a); progress = Models.progress(a)
    }
}

@Composable
fun LanguageRows() {
    var open by remember { mutableStateOf(false) }
    InfoRow("Language you speak", "One at a time", Models.language().name + if (open) "  ▴" else "  ▾") { open = !open }
    if (open) Models.languages.forEach { l ->
        Divider()
        InfoRow(l.name, if (l.code == Store.language) "Selected" else "", if (l.code == Store.language) "✓" else "") {
            Store.language = l.code; open = false
        }
    }
}

@Composable
fun ToggleRow(label: String, sub: String?, value: Boolean, onChange: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = INK)
            if (sub != null) Text(sub, fontSize = 12.sp, color = MUTED)
        }
        Switch(value, onChange, colors = SwitchDefaults.colors(checkedTrackColor = INK, checkedThumbColor = Color.White, uncheckedTrackColor = LINE, uncheckedBorderColor = LINE))
    }

@Composable
fun ChoiceRow(label: String, options: List<String>, sel: Int, onSel: (Int) -> Unit) =
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = INK)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFFE4EEF8)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            options.forEachIndexed { i, o ->
                Box(Modifier.weight(1f).clip(RoundedCornerShape(9.dp)).background(if (i == sel) SURF else Color.Transparent).clickable { onSel(i) }.padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center) {
                    Text(o, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (i == sel) INK else MUTED)
                }
            }
        }
    }

@Composable
fun InfoRow(label: String, sub: String, value: String, onClick: (() -> Unit)? = null) =
    Row(Modifier.fillMaxWidth().let { if (onClick != null) it.clickable { onClick() } else it }.padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = INK)
            if (sub.isNotEmpty()) Text(sub, fontSize = 12.sp, color = MUTED)
        }
        Text(value, fontSize = 13.sp, color = if (value == "Missing") ACC else MUTED)
    }
