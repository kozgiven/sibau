package app.sibau

import androidx.compose.ui.platform.LocalConfiguration
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private const val LANGUAGE = 3
private const val MODEL = 4
private const val DOWNLOAD = 5
private const val LAST = 6

/** One thing at a time: allow it, tap Next step, and the bar fills up. */
@Composable
fun SetupScreen(a: MainActivity, brand: PhoneBrand = phoneBrand(), onLeave: () -> Unit, onDone: () -> Unit) {
    val tick by a.resumeTick
    val mic = remember(tick) { a.micGranted() }
    var a11y by remember { mutableStateOf(SibauAccessibility.isEnabled(a)) }
    LaunchedEffect(tick) { while (true) { a11y = SibauAccessibility.isEnabled(a); delay(1000) } }
    val battery = remember(tick) { a.batteryOk() }
    var step by rememberSaveable { mutableStateOf(0) }
    var askedMic by rememberSaveable { mutableStateOf(false) }
    // opened again from Settings: you can leave without going through it
    val canGoBack = step > 0 || Store.setupDone
    var comparing by rememberSaveable { mutableStateOf(false) }
    val back: () -> Unit = {
        when {
            comparing -> comparing = false
            step == LAST -> step = MODEL
            step > 0 -> step -= 1
            else -> onLeave()
        }
    }
    val version = Store.settingsVersion.collectAsState().value
    val l = Models.language()
    var pick by remember(l) { mutableStateOf(Models.picked(l)) }
    val model = Models.picked(l)
    val load = if (step >= MODEL) rememberProgress(model, l) else null
    val missing = remember(version, pick, l, step) { Models.toDownload(a, pick, l) }
    val arrived = remember(version, model, l, step) { Models.toDownload(a, model, l) == 0L }
    BackHandler(enabled = canGoBack) { back() }
    if (comparing) { ComparePage(l, "Models", back); return }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Box(Modifier.padding(top = topRoom() - 11.dp).height(44.dp)) {
            if (canGoBack) Box(Modifier.offset(x = (-11).dp)) { IconButton(Glyph.BACK, "Back", onClick = back) }
        }
        Spacer(Modifier.height(7.dp))
        StepBar(step)
        AnimatedContent(step, Modifier.weight(1f).fillMaxWidth(), label = "step", transitionSpec = {
            slide(if (targetState > initialState) 1 else -1, 3)
        }) { s ->
            when (s) {
                0 -> StepPage(null, mic, "Turn on your microphone", "So Sibau can hear you. Your voice never leaves this phone.") {
                    if (askedMic && !mic) {
                        Hint("Nothing popped up? Open App info \u203A Permissions \u203A Microphone, and allow it.")
                        Link("Open App info") { a.openAppInfo() }
                    }
                }
                1 -> StepPage(Glyph.BUTTON, a11y, "Turn on the Sibau button",
                    "Find \u201CSibau button\u201D and switch it on. It may be in a list of downloaded or installed apps.") {
                    // Android 13+ blocks accessibility for apps installed outside an app store until this is allowed
                    if (!a11y && Build.VERSION.SDK_INT >= 33) {
                        Hint("Greyed out or \u201CRestricted setting\u201D? Try switching it on once. Then open App info, tap \u22EE \u203A Allow restricted settings, and try again.")
                        Link("Open App info") { a.openAppInfo() }
                    }
                }
                2 -> StepPage(Glyph.VOICE, battery, "Keep it running", "Phones close background apps to save battery. " +
                    if (brand == PhoneBrand.XIAOMI) "Set battery to \u201CNo restrictions\u201D and turn on Autostart."
                    else "Allow Sibau to stay on.") {
                    when (brand) {
                        PhoneBrand.XIAOMI -> {
                            Spacer(Modifier.height(8.dp))
                            Link("Autostart") { a.openAutostart() }
                            Link("Lock screen permission") { a.openXiaomiPermissions() }
                            Hint("For the lock screen: Other permissions \u203A Show on Lock screen \u203A Allow.", 0)
                        }
                        PhoneBrand.SAMSUNG -> Hint("Also add Sibau to \u201CNever sleeping apps\u201D (search for it in Settings).")
                        PhoneBrand.OTHER -> if (!battery) Hint("If you see choices, pick \u201CUnrestricted\u201D or \u201CDon't optimise\u201D.")
                    }
                }
                LANGUAGE -> ListPage("What do you speak?", "We show the models that can hear it.") {
                    LanguageList(l.code) { Store.language = it.code }
                }
                MODEL -> ListPage("Because you speak ${l.name}", "Here's what we found for you.", "Change language", { step = LANGUAGE }) {
                    ModelList(l, pick) { pick = it }
                }
                DOWNLOAD -> when {
                    arrived -> StepPage(null, true, "${model.name} is here", "It stays on this phone and works offline.") {}
                    load?.failed == true -> StepPage(null, false, "Download stopped", "Check your internet and free space, then try again.") {}
                    else -> StepPage(null, false, "Downloading ${model.name}", "You can leave this screen. It carries on in the background.") {
                        Spacer(Modifier.height(24.dp))
                        Bar(load?.share ?: 0f, 10)
                        Spacer(Modifier.height(10.dp))
                        T(if (load?.waiting == true) "Waiting for the internet" else "${(load?.done ?: 0) / 1_000_000} of ${mb(load?.total ?: 0)}", type(14, color = MUTED).copy(fontFeatureSettings = "tnum"))
                    }
                }
                else -> StepPage(null, false, "You're all set", "${model.name} is ready. Tap the floating button and talk.") {}
            }
        }
        val stopped = step == DOWNLOAD && !arrived && load?.failed == true
        val ok = when (step) { 0 -> mic; 1 -> a11y; 2 -> battery; LANGUAGE -> true; MODEL -> missing == 0L; DOWNLOAD -> arrived; else -> mic && a11y && Models.speechReady(a) }
        if (step == 2 && !battery) Box(Modifier.fillMaxWidth().padding(bottom = 4.dp), contentAlignment = Alignment.Center) { Link("Skip for now") { step += 1 } }
        BigButton(when {
            step == LAST -> "Start Sibau"
            step == LANGUAGE -> "Next"
            step == MODEL -> if (ok) "Continue" else "Download ${mb(missing)}"
            step == DOWNLOAD -> if (stopped) "Try again" else "Next"
            ok -> "Next step"
            step == 0 -> "Allow microphone"
            step == 1 -> "Open Accessibility"
            else -> "Open battery settings"
        }, enabled = step != DOWNLOAD || ok || stopped) {
            when {
                step == LAST -> if (ok) onDone() else step = if (!mic) 0 else if (!a11y) 1 else MODEL   // something was switched off again
                step == MODEL -> {
                    Models.forgive(pick); Store.model = pick.id
                    if (ok) step = LAST else { Models.download(a, pick, l); Store.touch(); step = DOWNLOAD }
                }
                stopped -> { Models.download(a, model, l); Store.touch() }
                ok -> step += 1
                step == 0 -> { askedMic = true; a.askMic() }
                step == 1 -> a.openAccessibility()
                else -> a.askBattery()
            }
        }
        // what else you can do on this page; the room stays, so the button doesn't jump
        if (step == MODEL || step == DOWNLOAD) Box(Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
            when {
                step == MODEL -> Link("Compare these models") { comparing = true }
                stopped && model !== Models.TINY && Models.onPhone(a, l) -> Link("Use TinyASR for now") { stopDownload(a, model, l); step = LAST }
                stopped -> Link("Pick another model") { stopDownload(a, model, l); step = MODEL }
                !arrived -> Link("Cancel download") { stopDownload(a, model, l); step = MODEL }
            }
        }
        Spacer(Modifier.height(if (step == MODEL || step == DOWNLOAD) bottomRoom() - 12.dp else bottomRoom()))
    }
}

/** A page with a list to choose from. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ListPage(title: String, sub: String, link: String = "", onLink: () -> Unit = {}, list: @Composable () -> Unit) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Spacer(Modifier.height(20.dp))
        T(title, titleType(26))
        // the link drops to its own line when there isn't room beside the text
        FlowRow(Modifier.heightIn(min = 44.dp), verticalArrangement = Arrangement.Center) {
            T(sub, type(14, color = MUTED), Modifier.align(Alignment.CenterVertically))
            if (link.isNotEmpty()) Link(link, onLink)
        }
        list()
        Spacer(Modifier.height(16.dp))
    }

/** One piece per step; each fills from the left. */
@Composable
private fun StepBar(step: Int) {
    val seg = if (step >= DOWNLOAD) step - 1 else step   // choosing a model and downloading it are one step
    Row(Modifier.fillMaxWidth().semantics { contentDescription = "Step ${seg + 1} of 6" }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (i in 0..5) {
            val fill by animateFloatAsState(if (i <= seg) 1f else 0f, tween(600, easing = SMOOTH), label = "bar")
            Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(SOFT)) {
                Box(Modifier.fillMaxWidth(fill).fillMaxHeight().background(ACC, CircleShape))
            }
        }
    }
}

@Composable
private fun Hint(t: String, top: Int = 20) = T(t, type(13, color = MUTED, line = 1.45f), Modifier.padding(start = 8.dp, end = 8.dp, top = top.dp), align = TextAlign.Center)

@Composable
private fun StepPage(glyph: Glyph?, done: Boolean, title: String, sub: String, extra: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(28.dp))
        // no picture on a short screen (landscape), so the instructions show without scrolling
        if (done || LocalConfiguration.current.screenHeightDp >= 500) Box(Modifier.pop(80).breathe()) {
            if (glyph == null) Lion(120.dp, 28.dp)
            else Box(Modifier.size(120.dp).clip(RoundedCornerShape(28.dp)).background(SOFT), contentAlignment = Alignment.Center) { Icon(glyph, 54.dp, width = 1.8f) }
            // a green tick pops in as soon as the step is allowed
            val pop = remember { Animatable(if (done) 1f else 0f) }
            LaunchedEffect(done) { if (done) pop.animateTo(1f, tween(500, easing = SPRINGY)) else pop.snapTo(0f) }
            if (done) Box(Modifier.align(Alignment.BottomEnd).offset(10.dp, 10.dp).scale(pop.value).size(44.dp).background(BG, CircleShape).padding(4.dp)
                .background(OK, CircleShape).semantics { contentDescription = "Allowed" }, contentAlignment = Alignment.Center) {
                Icon(Glyph.CHECK, 22.dp, Color.White, 3f)
            }
        }
        Spacer(Modifier.height(24.dp))
        T(title, titleType(28), Modifier.rise(2), align = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        T(sub, type(16, color = MUTED, line = 1.45f), Modifier.rise(3).padding(horizontal = 8.dp), align = TextAlign.Center)
        extra()
        Spacer(Modifier.height(16.dp))
    }
