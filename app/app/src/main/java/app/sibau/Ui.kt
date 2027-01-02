package app.sibau

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SibauApp(a: MainActivity) = SibauTheme {
    var showSetup by remember { mutableStateOf(!Store.setupDone) }
    val reading = !showSetup && a.openNote >= 0
    val tabs = !showSetup && !reading && (a.tab != 2 || a.page == SettingsPage.HOME)
    val window = (LocalContext.current as? Activity)?.window
    @Suppress("DEPRECATION")
    SideEffect { window?.navigationBarColor = (if (tabs) SURF else BG).toArgb() }
    Box(Modifier.fillMaxSize().background(BG)) {
        // clear of a side navigation bar or camera hole when the phone is on its side
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).imePadding()) {
            Box(Modifier.weight(1f)) {
                // "note 12", "tab 0" or "setup"; notes and setup lie deeper than the tabs
                val place = if (showSetup) "setup" else if (reading) "note ${a.openNote}" else "tab ${a.tab}"
                Pages(place, { if (it == "setup") 20 else if (it.startsWith("note")) 10 else it.last().digitToInt() }) { p ->
                    when {
                        p == "setup" -> SetupScreen(a, onLeave = { showSetup = false }) { a.finishSetup(); showSetup = false }
                        p.startsWith("note") -> NoteScreen(p.substring(5).toLong()) { a.openNote = -1 }
                        p == "tab 0" -> NotesScreen { a.openNote = it }
                        p == "tab 1" -> WordsScreen()
                        else -> SettingsScreens(a) { showSetup = true }
                    }
                }
                ToastHost(Modifier.align(Alignment.BottomCenter).let { if (tabs) it else it.navigationBarsPadding() })
            }
            // out of the way while typing, which matters most in landscape
            AnimatedVisibility(tabs && !WindowInsets.isImeVisible, enter = expandVertically(tween(300, easing = SMOOTH)) + fadeIn(tween(200)), exit = shrinkVertically(tween(260, easing = SMOOTH)) + fadeOut(tween(120))) {
                TabBar(a.tab) { a.tab = it }
            }
        }
        // scrolled text stops short of the clock and battery
        Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(BG))
        SheetHost()
    }
}

@Composable
private fun TabBar(sel: Int, onSel: (Int) -> Unit) = Column(Modifier.fillMaxWidth().background(SURF).navigationBarsPadding()) {
    Divider()
    Row(Modifier.fillMaxWidth().heightIn(min = 69.dp).height(IntrinsicSize.Min)) {
        listOf("Notes" to Glyph.NOTE, "Words" to Glyph.WORDS, "Settings" to Glyph.SETTINGS).forEachIndexed { i, (label, glyph) ->
            val on = i == sel
            val c by animateColorAsState(if (on) ACC else MUTED, label = "tab")
            Column(Modifier.weight(1f).fillMaxHeight().selectable(on, remember { MutableInteractionSource() }, null, role = Role.Tab) { onSel(i) }
                .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
                // a soft pill grows behind the chosen tab and its icon hops
                val t by animateFloatAsState(if (on) 1f else 0f, if (on) spring(0.5f, 380f) else tween(160), label = "tab pill")
                Box(contentAlignment = Alignment.Center) {
                    Box(Modifier.size(52.dp, 28.dp).graphicsLayer { scaleX = 0.5f + 0.5f * t; alpha = t.coerceIn(0f, 1f) }.background(SOFT, ROUND))
                    Icon(glyph, 22.dp, c, modifier = Modifier.graphicsLayer { val s = 1f + 0.08f * t; scaleX = s; scaleY = s })
                }
                T(label, type(12, 600, c), lines = 1)
            }
        }
    }
}

@Composable
fun Lion(size: Dp, corner: Dp, modifier: Modifier = Modifier) =
    Image(painterResource(R.drawable.sibau_logo), null, modifier.size(size).clip(RoundedCornerShape(corner)))

/** The small lion on Notes shakes its mane when you tap it. */
@Composable
private fun TapLion() {
    val turn = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Lion(48.dp, 12.dp, Modifier.graphicsLayer { rotationZ = turn.value }.clickable(remember { MutableInteractionSource() }, null) {
        scope.launch { for (a in listOf(-14f, 12f, -8f, 5f, 0f)) turn.animateTo(a, tween(85)) }
    }.clearAndSetSemantics {})
}

// ---------------- notes ----------------

private fun fmt(pattern: String, t: Long) = SimpleDateFormat(pattern, Locale.getDefault()).format(Date(t))
private fun time(t: Long) = fmt("h:mm a", t)
private fun dur(ms: Long) = "%d:%02d".format(ms / 60000, (ms / 1000) % 60)
private fun sameYear(t: Long) = fmt("yyyy", t) == fmt("yyyy", System.currentTimeMillis())

private fun dayLabel(t: Long): String {
    val now = Calendar.getInstance()
    val day = fmt("yyyyMMdd", t)
    if (day == fmt("yyyyMMdd", now.timeInMillis)) return "Today"
    now.add(Calendar.DAY_OF_YEAR, -1)
    if (day == fmt("yyyyMMdd", now.timeInMillis)) return "Yesterday"
    return fmt(if (sameYear(t)) "d MMM" else "d MMM yyyy", t)
}

/** [text] with every match of [q] marked; a match far into the text is brought into view. */
private fun marked(text: String, q: String, trim: Boolean): AnnotatedString {
    if (q.isBlank()) return AnnotatedString(text)
    val first = text.indexOf(q, ignoreCase = true)
    val from = if (trim && first > 60) text.lastIndexOf(' ', first - 20).coerceAtLeast(0) else 0
    val s = if (from > 0) "\u2026" + text.substring(from).trimStart() else text
    return buildAnnotatedString {
        var at = 0
        while (true) {
            val hit = s.indexOf(q, at, ignoreCase = true)
            if (hit < 0) break
            append(s.substring(at, hit))
            withStyle(SpanStyle(color = ACC, background = SOFT)) { append(s.substring(hit, hit + q.length)) }
            at = hit + q.length
        }
        append(s.substring(at))
    }
}

@Composable
fun NotesScreen(onOpen: (Long) -> Unit) {
    val notes by Store.notes.collectAsState()
    var q by rememberSaveable { mutableStateOf("") }
    val find = q.trim()
    val shown = notes.filter { find.isEmpty() || it.title.contains(find, true) || it.text.contains(find, true) }
    val first = rememberFirstShow()
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentPadding = PaddingValues(top = topRoom(), bottom = 16.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                T("Notes", titleType(), Modifier.weight(1f).padding(bottom = 12.dp).semantics { heading() })
                TapLion()
            }
        }
        item { SearchBox(q) { q = it }; Spacer(Modifier.height(10.dp)) }
        if (notes.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 110.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.pop().breathe()) { Lion(96.dp, 22.dp) }
                Spacer(Modifier.height(16.dp))
                T("No notes yet", type(22, 700, spacing = -0.015f), align = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                T("With no text box selected, tap the button, talk, then tap it again.", type(15, color = MUTED, line = 1.45f), align = TextAlign.Center)
            }
        }
        if (find.isNotEmpty()) {
            item { Section(if (shown.isEmpty()) "No results" else if (shown.size == 1) "1 result" else "${shown.size} results") }
            items(shown, key = { it.id }) { NoteCard(it, find, dayLabel(it.created) + ", ", Modifier.animateItem()) { onOpen(it.id) } }
        } else shown.groupBy { dayLabel(it.created) }.forEach { (day, list) ->
            item(key = day) { Box(Modifier.animateItem()) { Section(day) } }
            items(list, key = { it.id }) { NoteCard(it, "", "", Modifier.animateItem().rise(shown.indexOf(it), first)) { onOpen(it.id) } }
        }
    }
}

@Composable
private fun SearchBox(q: String, onChange: (String) -> Unit) =
    BasicTextField(q, onChange, Modifier.fillMaxWidth().semantics { contentDescription = "Search what you said" }, singleLine = true,
        textStyle = type(14), cursorBrush = SolidColor(ACC), decorationBox = { inner ->
            Row(Modifier.clip(ROUND).background(SURF).heightIn(min = 44.dp).padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Icon(Glyph.SEARCH, 18.dp, MUTED)
                Box(Modifier.weight(1f)) {
                    if (q.isEmpty()) T("Search what you said", type(14, color = MUTED), lines = 1)
                    inner()
                }
                if (q.isNotEmpty()) IconButton(Glyph.CLOSE, "Clear search", 16.dp, MUTED) { onChange("") } else Spacer(Modifier.width(5.dp))
            }
        })

@Composable
private fun NoteCard(n: Note, q: String, day: String, modifier: Modifier, onClick: () -> Unit) =
    Column(modifier.fillMaxWidth().padding(bottom = 8.dp).clip(ROUND).background(SURF).pressRow(onClick).padding(horizontal = 14.dp, vertical = 12.dp)) {
        // with large text the date would squeeze the title out, so it gets its own line
        val big = LocalDensity.current.fontScale > 1.15f
        val meta = "$day${time(n.created)} \u00B7 ${dur(n.durationMs)}"
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            T(marked(n.title, q, false), type(16, 700, spacing = -0.015f), Modifier.weight(1f), lines = 1)
            if (!big) T(meta, metaType(), lines = 1)
        }
        if (big) T(meta, metaType(), lines = 1)
        Spacer(Modifier.height(2.dp))
        T(marked(n.text, q, true), type(14, color = MUTED, line = 1.45f), lines = 2)
    }

// ---------------- one note ----------------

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
    if (confirmDelete) ConfirmSheet("Delete \u201C${title.ifBlank { "Untitled" }}\u201D?", "It can't be brought back.", onKeep = { confirmDelete = false }) { confirmDelete = false; Store.deleteNote(id); onBack() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        BackRow("Notes", onBack) { Row(Modifier.offset(x = 11.dp)) {
            var copied by remember { mutableStateOf(0) }
            LaunchedEffect(copied) { if (copied > 0) { delay(1500); copied = 0 } }
            IconButton(if (copied > 0) Glyph.CHECK else Glyph.COPY, "Copy") { copy(ctx, text); copied++; AppToast.show(ToastMsg(Glyph.CHECK, "Copied")) }
            IconButton(Glyph.SHARE, "Share") {
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, text), "Share note"))
            }
            IconButton(Glyph.TRASH, "Delete") { confirmDelete = true }
        } }
        Spacer(Modifier.height(3.dp))
        T(fmt(if (sameYear(note.created)) "d MMMM, h:mm a" else "d MMMM yyyy, h:mm a", note.created) + " \u00B7 " + dur(note.durationMs), metaType())
        Spacer(Modifier.height(6.dp))
        BasicTextField(title, { title = it }, Modifier.fillMaxWidth().semantics { contentDescription = "Title" }, textStyle = titleType(), cursorBrush = SolidColor(ACC))
        Spacer(Modifier.height(12.dp))
        BasicTextField(text, { text = it }, Modifier.fillMaxWidth().semantics { contentDescription = "Note" },
            textStyle = type(18, line = 1.6f), cursorBrush = SolidColor(ACC))
        Spacer(Modifier.height(bottomRoom()))
    }
}

private class Sheet(val title: String, val note: String, val onKeep: () -> Unit, val onDelete: () -> Unit)

/** The question on screen, drawn by [SheetHost] over the whole app. */
private var sheet by mutableStateOf<Sheet?>(null)

/** Asks before deleting; tapping the dimmed part keeps it. */
@Composable
fun ConfirmSheet(title: String, note: String, onKeep: () -> Unit, onDelete: () -> Unit) {
    val keep by rememberUpdatedState(onKeep)
    val delete by rememberUpdatedState(onDelete)
    DisposableEffect(title, note) {
        val mine = Sheet(title, note, { keep() }, { delete() })
        sheet = mine
        onDispose { if (sheet === mine) sheet = null }
    }
}

// Not a Dialog: on newer Android its window sat a status bar too low and cut off the buttons.
@Composable
private fun SheetHost() {
    val q = sheet ?: return
    key(q) {
        // the page dims while the sheet springs up; it goes back down before anything happens
        val t = remember { Animatable(0f) }
        val scope = rememberCoroutineScope()
        LaunchedEffect(Unit) { t.animateTo(1f, spring(0.78f, 420f)) }
        val leave = { then: () -> Unit -> scope.launch { t.animateTo(0f, tween(170)); then() }; Unit }
        BackHandler { leave(q.onKeep) }
        // the keyboard goes away so the question has room
        val focus = LocalFocusManager.current
        LaunchedEffect(Unit) { focus.clearFocus() }
        Box(Modifier.fillMaxSize().drawBehind { drawRect(SCRIM, alpha = t.value.coerceIn(0f, 1f)) }.clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Keep") { leave(q.onKeep) }
            .navigationBarsPadding().imePadding().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 28.dp), contentAlignment = Alignment.BottomCenter) {
            Column(Modifier.fillMaxWidth().graphicsLayer { translationY = (1 - t.value) * (size.height + 28 * density) }.clip(RoundedCornerShape(20.dp)).background(SURF)
                .clickable(remember { MutableInteractionSource() }, null) {}.semantics { paneTitle = q.title }.padding(16.dp)) {
                T(q.title, type(16, 600, spacing = -0.015f), lines = 2)
                T(q.note, type(12, color = MUTED))
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton("Keep", Modifier.weight(1f), bg = SOFT, fg = INK) { leave(q.onKeep) }
                    BigButton("Delete", Modifier.weight(1f), bg = REC) { leave(q.onDelete) }
                }
            }
        }
    }
}

private fun copy(ctx: Context, t: String) =
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Sibau", t))

// ---------------- words ----------------

@Composable
fun WordsScreen() {
    val words by Store.words.collectAsState()
    var heard by rememberSaveable { mutableStateOf("") }
    var out by rememberSaveable { mutableStateOf("") }
    val ready = heard.isNotBlank() && out.isNotBlank()
    val add = { if (ready) { Store.setWords(words.filter { it.first != heard.trim() } + (heard.trim() to out.trim())); heard = ""; out = "" } }
    val first = rememberFirstShow()
    Page("Words") {
        T("Names Sibau should always get right.", type(14, color = MUTED, line = 1.45f))
        Spacer(Modifier.height(12.dp))
        Field(heard, "It writes\u2026") { heard = it }
        Spacer(Modifier.height(8.dp))
        Field(out, "It should be\u2026", done = add) { out = it }
        Spacer(Modifier.height(8.dp))
        BigButton("Add", enabled = ready, onClick = add)
        if (words.isNotEmpty()) {
            Section(if (words.size == 1) "1 fix" else "${words.size} fixes", 14.dp)
            Group {
                words.forEachIndexed { i, w -> key(w.first) {
                    if (i > 0) Divider()
                    Row(Modifier.rise(0, !first).fillMaxWidth().heightIn(min = 48.dp).padding(start = 14.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Labels(w.second, "heard as \u201C${w.first}\u201D", Modifier.weight(1f).padding(vertical = 11.dp))
                        IconButton(Glyph.CLOSE, "Remove ${w.second}", 16.dp, MUTED) {
                            Store.setWords(words - w)
                            AppToast.show(ToastMsg(Glyph.TRASH, "Word removed", "Undo") {
                                val cur = Store.words.value
                                if (cur.none { it.first == w.first }) Store.setWords(cur.toMutableList().apply { add(i.coerceAtMost(size), w) })
                            })
                        }
                    }
                } }
            }
        }
    }
}
