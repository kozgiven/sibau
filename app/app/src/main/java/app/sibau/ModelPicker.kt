package app.sibau

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

fun mb(bytes: Long) = "${(bytes + 500_000) / 1_000_000} MB"
private fun percent(v: Double) = "%.1f%%".format(v)
private fun knows(m: Model) = if (m.languages.size == 1) "English only" else "${m.languages.size} languages"

/** The latest state of a download, asked for twice a second while it runs. */
@Composable
fun rememberProgress(m: Model, l: Models.Language): Models.Progress {
    val ctx = LocalContext.current
    val v = Store.settingsVersion.collectAsState().value
    var p by remember(m, l) { mutableStateOf(Models.progress(ctx, m, l)) }
    LaunchedEffect(m, l, v) {
        while (true) { p = withContext(Dispatchers.IO) { Models.progress(ctx, m, l) }; if (!p.running) break; delay(500) }
    }
    return p
}

@Composable
fun Bar(share: Float, height: Int) {
    val w by animateFloatAsState(share, tween(600, easing = SMOOTH), label = "bar")
    Box(Modifier.fillMaxWidth().height(height.dp).clip(CircleShape).background(SOFT)) {
        Box(Modifier.fillMaxWidth(w).fillMaxHeight().background(ACC, CircleShape))
    }
}

// ---------------- choosing ----------------

@Composable
fun LanguageList(sel: String, tail: (Models.Language) -> String = { "" }, onPick: (Models.Language) -> Unit) = Group {
    Models.languages.forEachIndexed { i, l ->
        if (i > 0) Divider()
        val on = l.code == sel
        SettingRow(l.name, value = if (on) "" else tail(l), end = if (on) Glyph.CHECK else null, endColor = ACC) { onPick(l) }
    }
}

/** The models that know [l], one card each. */
@Composable
fun ModelList(l: Models.Language, pick: Model, onPick: (Model) -> Unit) {
    val list = Models.modelsFor(l)
    val scores = list.mapNotNull { m -> Models.accuracy(m, l) }
    val best = scores.maxOrNull()?.takeIf { scores.size > 1 }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        list.forEachIndexed { i, m ->
            val tags = buildList {
                if (m === Models.TINY) { add(Triple("Fastest", OK, Color.White)); add(Triple("Smallest", SOFT, ACC)) }
                if (best != null && Models.accuracy(m, l) == best) add(Triple("Most accurate", ACC, Color.White))
            }
            Box(Modifier.rise(i + 2)) { ModelCard(m, l, m === pick, tags) { onPick(m) } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelCard(m: Model, l: Models.Language, on: Boolean, tags: List<Triple<String, Color, Color>>, onClick: () -> Unit) {
    val edge by animateColorAsState(if (on) ACC else SURF, tween(180), label = "edge")
    val dot by animateDpAsState(if (on) 8.dp else 0.dp, tween(300, easing = SPRINGY), label = "dot")
    Row(Modifier.fillMaxWidth().press(onClick = onClick).semantics { selected = on }.clip(ROUND).background(SURF).border(2.dp, edge, ROUND).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(20.dp).background(if (on) ACC else SURF, CircleShape).border(2.dp, if (on) ACC else LINE, CircleShape), contentAlignment = Alignment.Center) {
            Box(Modifier.size(dot.coerceAtLeast(0.dp)).background(Color.White, CircleShape))
        }
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    T(m.name, type(15, 600), Modifier.padding(end = 2.dp))
                    tags.forEach { (t, bg, fg) ->
                        T(t, type(10, 700, fg, spacing = 0f), Modifier.align(Alignment.CenterVertically).background(bg, CircleShape).padding(horizontal = 6.dp, vertical = 1.dp))
                    }
                }
                T(mb(Models.size(m, l)), type(13, 600).copy(fontFeatureSettings = "tnum"))
            }
            Spacer(Modifier.height(3.dp))
            val a = Models.accuracy(m, l)
            FlowRow {
                if (a != null) T("${percent(a)} accurate", type(12, 700)) else T("Accuracy not listed", type(12, color = MUTED))
                T("  \u00B7  ${m.speed.label}", type(12, color = MUTED))
                T("  \u00B7  ${knows(m)}", type(12, color = MUTED))
            }
        }
    }
}

// ---------------- comparing ----------------

@Composable
fun ComparePage(l: Models.Language, from: String, onBack: () -> Unit) = Page("Compare", from, onBack) {
    val list = Models.modelsFor(l)
    val biggest = list.maxOf { Models.size(it, l) }.toFloat()
    Chart("Accuracy", "${l.name}. Longer is better.", list.map { m -> Models.accuracy(m, l).let { Triple(m.name, (it ?: 0.0).toFloat() / 100, it?.let(::percent) ?: "") } })
    Chart("Size on your phone", "Shorter is lighter.", list.map { m -> Models.size(m, l).let { Triple(m.name, it / biggest, mb(it)) } })
    Chart("Speed", "Longer is faster. Rough order.", list.map { Triple(it.name, it.speed.bar, it.speed.label) })
    T("Accuracy: ${Models.accuracySource(l)}. A gap under 1% is a tie. Your voice and phone may differ.", type(12, color = MUTED, line = 1.45f))
}

@Composable
private fun Chart(title: String, note: String, rows: List<Triple<String, Float, String>>) = Group {
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Column(Modifier.padding(bottom = 3.dp)) { T(title, type(15, 600)); T(note, type(12, color = MUTED)) }
        rows.forEachIndexed { i, (name, share, label) ->
            val grow = remember { Animatable(0f) }
            LaunchedEffect(Unit) { delay(i * 60L); grow.animateTo(1f, tween(700, easing = SMOOTH)) }
            Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "$name: ${label.ifEmpty { "not listed" }}" }, verticalAlignment = Alignment.CenterVertically) {
                T(name, type(12, 600), Modifier.weight(1.1f))
                Box(Modifier.weight(1.6f)) {
                    if (label.isEmpty()) T("not listed", type(12, color = MUTED))
                    else Box(Modifier.fillMaxWidth((share * grow.value).coerceIn(0f, 1f)).widthIn(min = 6.dp).height(10.dp).background(ACC, CircleShape))
                }
                T(label, type(12).copy(fontFeatureSettings = "tnum"), Modifier.widthIn(min = 56.dp), lines = 1, align = TextAlign.End)
            }
        }
    }
}

// ---------------- Settings > Voice > Voice model ----------------

@Composable
fun VoiceModelPage(up: () -> Unit, onCompare: () -> Unit) {
    val ctx = LocalContext.current
    val v = Store.settingsVersion.collectAsState().value
    val l = Models.language()
    val list = Models.modelsFor(l)
    val here = remember(v) { list.filter { Models.ready(ctx, it, l) } }
    val saved = remember(v) { Models.models.filter { it !== Models.TINY && Models.ready(ctx, it, l) } }
    val active = Models.active(ctx, l)
    var deleting by remember { mutableStateOf<Model?>(null) }
    deleting?.let { m ->
        ConfirmSheet("Delete ${m.name}?", if (m === Models.picked(l)) "Frees ${mb(m.bytes)}. TinyASR takes over." else "Frees ${mb(m.bytes)}. You can download it again.",
            onKeep = { deleting = null }) { deleting = null; Controller.deleteModel(m) }
    }
    Page("Voice model", "Voice", up) {
        if (here.isNotEmpty()) {
            Section("On this phone")
            Group {
                here.forEachIndexed { i, m ->
                    if (i > 0) Divider()
                    val sub = when {
                        m === Models.TINY -> "${mb(l.size)} \u00B7 shows words as you talk"
                        Models.broken(m) -> "Couldn't start on this phone. Tap to try again"
                        else -> "${mb(m.bytes)} \u00B7 ${if (m.languages.size == 1) "English only" else "${l.name} and ${m.languages.size - 1} more"}"
                    }
                    SettingRow(m.name, sub, value = if (m === active) "" else "On phone", end = if (m === active) Glyph.CHECK else null, endColor = ACC) {
                        Models.forgive(m); Store.model = m.id
                    }
                }
            }
        }
        val more = list - here.toSet()
        if (more.isNotEmpty()) {
            Section("You can add")
            Group { more.forEachIndexed { i, m -> if (i > 0) Divider(); DownloadRow(m, l) } }
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Link("Compare these models", onCompare) }
        if (saved.isNotEmpty()) Group {
            saved.forEachIndexed { i, m ->
                if (i > 0) Divider()
                SettingRow("Delete ${m.name}", "Frees ${mb(m.bytes)}." + if (m === active) " TinyASR takes over." else "", labelColor = REC, end = null) { deleting = m }
            }
        }
        T("Parakeet by NVIDIA, Parakeet Ultra by Moondream from NVIDIA's v3 (both CC BY 4.0). Whisper by OpenAI. TinyASR by Telegram. Converted for phones by sherpa-onnx.",
            type(12, color = MUTED, line = 1.45f), Modifier.padding(horizontal = 2.dp))
    }
}

/** A model that isn't here yet: its size, then its progress. It's used as soon as it arrives. */
@Composable
fun DownloadRow(m: Model, l: Models.Language, label: String = m.name) {
    val ctx = LocalContext.current
    val p = rememberProgress(m, l)
    if (p.running) Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 2.dp, top = 11.dp, bottom = 11.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Labels(label, if (p.waiting) "Waiting for the internet" else "${p.done / 1_000_000} of ${mb(p.total)}", Modifier.weight(1f))
            IconButton(Glyph.CLOSE, "Cancel download", 16.dp, MUTED) { stopDownload(ctx, m, l) }
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.padding(end = 12.dp)) { Bar(p.share, 5) }
    } else SettingRow(label, if (p.failed) "That didn't work. Check your internet and free space" else "${mb(Models.toDownload(ctx, m, l))} \u00B7 ${knows(m)}",
        value = if (p.failed) "Try again" else "Download", end = Glyph.DOWNLOAD, endColor = ACC) { Store.model = m.id; Models.download(ctx, m, l); Store.touch() }
}

fun stopDownload(ctx: Context, m: Model, l: Models.Language) {
    Models.cancel(ctx, m, l)
    if (Store.model == m.id) Store.model = Models.TINY.id else Store.touch()
}
