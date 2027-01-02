package app.sibau

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.sibau.engine.NoteFormat

enum class SettingsPage { HOME, BUTTON, VOICE, LANGUAGE, MODEL, COMPARE, NOTES, BACKUP }

@Composable
fun SettingsScreens(a: MainActivity, onSetup: () -> Unit) {
    val up = {
        a.page = when (a.page) {
            SettingsPage.LANGUAGE, SettingsPage.MODEL -> SettingsPage.VOICE
            SettingsPage.COMPARE -> SettingsPage.MODEL
            else -> SettingsPage.HOME
        }
    }
    BackHandler(enabled = a.page != SettingsPage.HOME) { up() }
    Pages(a.page, { when (it) { SettingsPage.HOME -> 0; SettingsPage.LANGUAGE, SettingsPage.MODEL -> 2; SettingsPage.COMPARE -> 3; else -> 1 } }) { p ->
        when (p) {
            SettingsPage.HOME -> SettingsHome(a, onSetup)
            SettingsPage.BUTTON -> ButtonPage(up)
            SettingsPage.VOICE -> VoicePage(a, up)
            SettingsPage.LANGUAGE -> LanguagePage(a, up)
            SettingsPage.MODEL -> VoiceModelPage(up) { a.page = SettingsPage.COMPARE }
            SettingsPage.COMPARE -> ComparePage(Models.language(), "Voice model", up)
            SettingsPage.NOTES -> NotesPage(up)
            SettingsPage.BACKUP -> BackupPage(a, up)
        }
    }
}

@Composable
private fun SettingsHome(a: MainActivity, onSetup: () -> Unit) {
    Store.settingsVersion.collectAsState().value   // redraw when a setting changes
    val tick by a.resumeTick
    val talks = remember(tick) { a.micGranted() && SibauAccessibility.isEnabled(a) }
    val stays = remember(tick) { a.batteryOk() }
    Page("Settings") {
        Preview(showIdle = false)
        Group {
            SettingRow("Button", "Style, size, see-through", glyph = Glyph.BUTTON) { a.page = SettingsPage.BUTTON }
            Divider()
            SettingRow("Voice", Models.language().name + ", typing, tidy", glyph = Glyph.VOICE) { a.page = SettingsPage.VOICE }
            Divider()
            SettingRow("Notes", "Naming", glyph = Glyph.NOTE) { a.page = SettingsPage.NOTES }
            Divider()
            SettingRow("Backup and export", "Folder, share, restore", glyph = Glyph.BACKUP) { a.page = SettingsPage.BACKUP }
        }
        Group {
            SettingRow("Setup and permissions", glyph = Glyph.CHECK,
                value = if (!talks) "Not finished" else if (!stays) "Battery" else "All good",
                valueColor = if (!talks) REC else if (!stays) MUTED else OK, onClick = onSetup)
        }
        T("Sibau ${BuildConfig.VERSION_NAME} \u00B7 open source \u00B7 audio is never saved", type(12, color = MUTED),
            Modifier.fillMaxWidth(), align = TextAlign.Center)
    }
}

/** The floating button as it looks while you talk, in the chosen style and size. */
@Composable
private fun Preview(showIdle: Boolean) {
    val t by rememberInfiniteTransition(label = "bars").animateFloat(0f, 6.2832f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "bars")
    Box(Modifier.fillMaxWidth().padding(bottom = 12.dp).height(104.dp).clip(ROUND).background(SOFT).clearAndSetSemantics {}) {
        AndroidView({ PreviewView(it) }, Modifier.fillMaxSize()) { it.show(showIdle, t) }
    }
}

@Composable
private fun ButtonPage(up: () -> Unit) {
    Store.settingsVersion.collectAsState().value
    Page("Your button", "Settings", up) {
        Preview(showIdle = true)
        Group { ToggleRow("Show the button", value = Store.showButton) { Store.showButton = it } }
        Group {
            ChoiceRow("Style", ButtonStyle.names, Store.buttonStyle) { Store.buttonStyle = it }
            Divider()
            ChoiceRow("Size", listOf("Small", "Medium", "Large"), Store.buttonSize) { Store.buttonSize = it }
            Divider()
            ChoiceRow("See-through when idle", listOf("50%", "70%", "90%"), listOf(50, 70, 90).indexOf(Store.idleOpacity).coerceAtLeast(0)) {
                Store.idleOpacity = listOf(50, 70, 90)[it]
            }
            Divider()
            ToggleRow("Haptic tap", value = Store.haptics) { Store.haptics = it }
        }
    }
}

@Composable
private fun VoicePage(a: MainActivity, up: () -> Unit) {
    val v = Store.settingsVersion.collectAsState().value
    val tick by a.resumeTick
    val l = Models.language()
    val words = remember(tick, v) { Models.onPhone(a, l) }
    val m = Models.picked(l)
    val here = remember(tick, v) { Models.ready(a, m, l) }
    Page("Voice", "Settings", up) {
        Section("You speak")
        Group {
            SettingRow("Language you speak", value = l.name) { a.page = SettingsPage.LANGUAGE }
            Divider()
            SettingRow("Voice model", if (!here) "Downloading. TinyASR fills in until then".takeIf { m !== Models.TINY } ?: "Not on this phone yet" else "", value = m.name) { a.page = SettingsPage.MODEL }
            // without TinyASR's pack there are no live words, and nothing at all if it's the picked model
            if (!words) { Divider(); DownloadRow(Models.TINY, l, "Download ${l.name}") }
        }
        Section("While talking")
        Group { ToggleRow("Tidy the text", "Removes um, uh and repeats", Store.tidy) { Store.tidy = it } }
        Section("Where it goes")
        Group { ToggleRow("Type into the selected box", "Off: always save as a note", Store.typeIntoBox) { Store.typeIntoBox = it } }
    }
}

@Composable
private fun LanguagePage(a: MainActivity, up: () -> Unit) {
    val onPhone = remember { Models.languages.filter { Models.onPhone(a, it) } }
    Page("Language", "Voice", up) {
        LanguageList(Models.language().code, { if (it in onPhone) "On phone" else mb(it.size) }) { Store.language = it.code; up() }
    }
}

@Composable
private fun NotesPage(up: () -> Unit) {
    Store.settingsVersion.collectAsState().value
    Page("Notes", "Settings", up) {
        Section("After you talk")
        Group { ToggleRow("Ask for a name", "A pop-up after each new note", Store.askName) { Store.askName = it } }
    }
}

@Composable
private fun BackupPage(a: MainActivity, up: () -> Unit) {
    Store.settingsVersion.collectAsState().value
    Page("Backup and export", "Settings", up) {
        Section("Export format")
        Segmented(NoteFormat.names, Store.exportFormat) { Store.exportFormat = it }
        Section("Export", 8.dp)
        Group {
            SettingRow("Save to a folder", if (Store.exportFormat == NoteFormat.CSV) "One spreadsheet" else "One file per note") { a.export() }
            Store.exportFolder?.let {
                Divider()
                SettingRow("Change folder", value = Uri.decode(it).substringAfterLast(':').substringAfterLast('/')) { a.pickExportFolder() }
            }
            Divider()
            SettingRow("Share all notes", "Drive, email, chat apps") { a.shareNotes() }
        }
        Section("Backup")
        Group {
            SettingRow("Back up notes", "Notes and Words, for a new phone") { a.backUp() }
            Divider()
            SettingRow("Restore from a backup", "Adds what's missing, replaces nothing") { a.restoreBackup() }
        }
    }
}
