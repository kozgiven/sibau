@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalTextApi::class)
package app.sibau

import androidx.compose.ui.platform.LocalDensity
import android.graphics.Paint
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

// ---------------- colours and type ----------------

val BG = Color(0xFFF1F6FA); val SURF = Color.White; val SOFT = Color(0xFFDFEDFC)
val INK = Color(0xFF051C3D); val MUTED = Color(0xFF4C5C71); val LINE = Color(0xFFD1DCE8)
val ACC = Color(0xFF1256D8); val REC = Color(0xFFDF2225); val OK = Color(0xFF1F7A45)
val SCRIM = Color(0x660B1F4A)

val ROUND = RoundedCornerShape(14.dp)

val INTER = FontFamily(listOf(400, 600, 700).map {
    Font(R.font.inter, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
})

fun type(size: Int, weight: Int = 400, color: Color = INK, line: Float = 1.35f, spacing: Float = -0.011f) = TextStyle(
    fontFamily = INTER, fontSize = size.sp, fontWeight = FontWeight(weight), color = color,
    lineHeight = (size * line).sp, letterSpacing = spacing.em)

fun titleType(size: Int = 34) = type(size, 700, line = if (size > 30) 1.1f else 1.2f, spacing = -0.022f)
/** Times and lengths: every digit takes the same room. */
fun metaType(color: Color = MUTED) = type(12, color = color, spacing = 0f).copy(fontFeatureSettings = "tnum")

@Composable
fun T(t: String, style: TextStyle, modifier: Modifier = Modifier, lines: Int = Int.MAX_VALUE, align: TextAlign? = null) =
    Text(t, modifier, style = style, maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = align)

@Composable
fun T(t: AnnotatedString, style: TextStyle, modifier: Modifier = Modifier, lines: Int = Int.MAX_VALUE) =
    Text(t, modifier, style = style, maxLines = lines, overflow = TextOverflow.Ellipsis)

@Composable
fun SibauTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = lightColorScheme(primary = ACC, background = BG, surface = SURF, onSurface = INK)) {
        // rows tint and buttons shrink when pressed, so no ripple
        CompositionLocalProvider(LocalRippleConfiguration provides null, LocalTextStyle provides type(14), content = content)
    }

// ---------------- icons ----------------

/** Line icons on a 24 x 24 grid, shared by the app and the floating button. */
enum class Glyph(lines: String, filled: String = "") {
    SEARCH("M16 10a6 6 0 1 1-12 0a6 6 0 1 1 12 0M15 15l5 5"),
    NOTE("M6 3h9l4 4v14H6zM9 11h7M9 15h5"),
    WORDS("M3 18l5-12 5 12M5 14h6M15 18h6M18 10v8"),
    SETTINGS("M4 7h10M18 7h2M4 17h4M12 17h8M18 7a2 2 0 1 1-4 0a2 2 0 1 1 4 0M12 17a2 2 0 1 1-4 0a2 2 0 1 1 4 0"),
    CLOSE("M6 6l12 12M18 6L6 18"),
    BACK("M15 5l-7 7 7 7"),
    CHEVRON("M9 5l7 7-7 7"),
    COPY("M9 9h11v12H9zM5 15V3h11"),
    SHARE("M12 15V3m-4 4l4-4 4 4M6 11v10h12V11"),
    TRASH("M4 6h16M9 6V3h6v3m-9 0l1 15h10l1-15"),
    MIC("M5 11a7 7 0 0 0 14 0M12 18v3", "M12 2a4 4 0 0 1 4 4v5a4 4 0 0 1-8 0V6a4 4 0 0 1 4-4z"),
    BUTTON("M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0", "M16.5 12a4.5 4.5 0 1 1-9 0a4.5 4.5 0 1 1 9 0"),
    VOICE("M4 10v4M8 6v12M12 3v18M16 7v10M20 10v4"),
    BACKUP("M4 7l8-4 8 4v10l-8 4-8-4zM4 7l8 4 8-4M12 11v10"),
    CHECK("M5 12l5 5 9-10"),
    DOWNLOAD("M12 3v12m-5-4l5 5 5-5M5 21h14");

    private val stroke by lazy { PathParser().parsePathString(lines).toPath().asAndroidPath() }
    private val fill by lazy { if (filled.isEmpty()) null else PathParser().parsePathString(filled).toPath().asAndroidPath() }

    fun draw(c: android.graphics.Canvas, cx: Float, cy: Float, size: Float, color: Int, width: Float, p: Paint = Paint(Paint.ANTI_ALIAS_FLAG)) {
        c.save(); c.translate(cx - size / 2, cy - size / 2); c.scale(size / 24, size / 24)
        p.color = color; p.strokeWidth = width; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
        fill?.let { p.style = Paint.Style.FILL; c.drawPath(it, p) }
        p.style = Paint.Style.STROKE; c.drawPath(stroke, p)
        c.restore()
    }
}

@Composable
fun Icon(g: Glyph, size: Dp, color: Color = ACC, width: Float = 2f, modifier: Modifier = Modifier) {
    val p = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    Canvas(modifier.size(size)) {
        drawIntoCanvas { g.draw(it.nativeCanvas, this.size.width / 2, this.size.height / 2, this.size.width, color.toArgb(), width, p) }
    }
}

// ---------------- pressing ----------------

/** Buttons shrink a little while pressed. */
@Composable
fun Modifier.press(enabled: Boolean = true, label: String? = null, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (down) 0.95f else 1f, if (down) tween(90) else spring(0.45f, 500f), label = "press")
    return graphicsLayer { scaleX = s; scaleY = s }.clickable(source, null, enabled, role = Role.Button, onClick = onClick)
        .let { if (label != null) it.semantics { contentDescription = label } else it }
}

/** Rows tint while pressed. */
@Composable
fun Modifier.pressRow(onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val tint by animateColorAsState(if (down) SOFT else SOFT.copy(alpha = 0f), tween(if (down) 60 else 260), label = "row")
    return background(tint).clickable(source, null, role = Role.Button, onClick = onClick)
}

// ---------------- pages ----------------

/** Room above a page: clear of the status bar. */
@Composable
fun topRoom(): Dp = maxOf(WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 8.dp, 32.dp)
@Composable
fun bottomRoom(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp

/** A scrolling page with a title, and a way back when [from] is set. Inline, so a page's rows refresh when it does. */
@Composable
inline fun Page(title: String, from: String? = null, noinline onBack: () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        if (from != null) { BackRow(from, onBack) } else Spacer(Modifier.height(topRoom()))
        T(title, titleType(), Modifier.semantics { heading() })
        Spacer(Modifier.height(12.dp))
        content()
        Spacer(Modifier.height(bottomRoom()))
    }

@Composable
fun BackRow(from: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) =
    Row(Modifier.fillMaxWidth().padding(top = topRoom() - 11.dp).heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.press(label = "Back to $from", onClick = onBack).heightIn(min = 44.dp).padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Icon(Glyph.BACK, 20.dp, width = 2.4f)
            T(from, type(16, 700, ACC), Modifier.clearAndSetSemantics {})
        }
        Spacer(Modifier.weight(1f))
        actions()
    }

@Composable
fun IconButton(g: Glyph, label: String, size: Dp = 22.dp, color: Color = ACC, onClick: () -> Unit) =
    Box(Modifier.size(44.dp).press(label = label, onClick = onClick), contentAlignment = Alignment.Center) {
        // one icon turns into the next, like copy into a tick
        AnimatedContent(g, label = "icon", transitionSpec = { (scaleIn(tween(260, easing = SPRINGY), 0.4f) + fadeIn(tween(120))) togetherWith (scaleOut(tween(120), 0.6f) + fadeOut(tween(120))) }) { Icon(it, size, color) }
    }

/** [top] comes on top of the space the thing above already leaves. */
@Composable
fun Section(t: String, top: Dp = 4.dp) = T(t, type(13, 600, MUTED, spacing = 0f), Modifier.padding(start = 2.dp, top = top, bottom = 7.dp).semantics { heading() })

/** Rows on one card. Inline for the same reason as [Page]. */
@Composable
inline fun Group(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(ROUND).background(SURF).animateContentSize(tween(300, easing = SMOOTH)), content = content)

@Composable
fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(LINE))

// ---------------- controls ----------------

@Composable
fun BigButton(t: String, modifier: Modifier = Modifier, enabled: Boolean = true, bg: Color = ACC, fg: Color = Color.White, onClick: () -> Unit) {
    val back by animateColorAsState(if (enabled) bg else SOFT, tween(220), label = "button")
    val front by animateColorAsState(if (enabled) fg else MUTED, tween(220), label = "button text")
    Box(modifier.fillMaxWidth().press(enabled, onClick = onClick).clip(ROUND).background(back)
        .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
        AnimatedContent(t, label = "label", contentAlignment = Alignment.Center, transitionSpec = {
            (slideInVertically(tween(260, easing = SMOOTH)) { it / 2 } + fadeIn(tween(200))) togetherWith (slideOutVertically(tween(160)) { -it / 2 } + fadeOut(tween(110)))
        }) { T(it, type(15, 600, front), align = TextAlign.Center) }
    }
}

@Composable
fun Link(t: String, onClick: () -> Unit) =
    Box(Modifier.press(onClick = onClick).heightIn(min = 44.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        T(t, type(14, 600, ACC), align = TextAlign.Center)
    }

@Composable
fun Field(value: String, hint: String, modifier: Modifier = Modifier, done: (() -> Unit)? = null, onChange: (String) -> Unit) =
    BasicTextField(value, onChange, modifier.fillMaxWidth().semantics { contentDescription = hint }, singleLine = true, textStyle = type(14),
        cursorBrush = SolidColor(ACC),
        keyboardOptions = if (done != null) KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done) else KeyboardOptions.Default,
        keyboardActions = KeyboardActions(onDone = { done?.invoke() }),
        decorationBox = { inner ->
            Box(Modifier.clip(ROUND).background(SOFT).heightIn(min = 46.dp).padding(horizontal = 14.dp, vertical = 13.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) T(hint, type(14, color = MUTED), lines = 1)
                inner()
            }
        })

@Composable
fun SettingRow(label: String, sub: String = "", value: String = "", glyph: Glyph? = null, valueColor: Color = MUTED,
               end: Glyph? = Glyph.CHEVRON, endColor: Color = MUTED, labelColor: Color = INK, onClick: () -> Unit) {
    // with large text the value goes under the label instead of squeezing it
    val big = LocalDensity.current.fontScale >= 1.3f
    val valueType = type(13, if (valueColor == MUTED) 400 else 700, valueColor)
    Row(Modifier.fillMaxWidth().pressRow(onClick).heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (glyph != null) Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(SOFT), contentAlignment = Alignment.Center) { Icon(glyph, 20.dp) }
        Column(Modifier.weight(1f)) {
            Labels(label, sub, Modifier, labelColor)
            if (big && value.isNotEmpty()) T(value, valueType)
        }
        if ((!big && value.isNotEmpty()) || end != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (!big && value.isNotEmpty()) T(value, valueType, Modifier.widthIn(max = 150.dp), lines = 1)
            if (end != null) Icon(end, if (end == Glyph.CHEVRON) 16.dp else 20.dp, endColor, if (end == Glyph.CHEVRON) 2.4f else 2f)
        }
    }
}

@Composable
fun Labels(label: String, sub: String, modifier: Modifier, color: Color = INK) = Column(modifier) {
    T(label, type(15, 600, color))
    if (sub.isNotEmpty()) T(sub, type(12, color = MUTED))
}

@Composable
fun ToggleRow(label: String, sub: String = "", value: Boolean, onChange: (Boolean) -> Unit) {
    val source = remember { MutableInteractionSource() }
    Row(Modifier.fillMaxWidth().clickable(source, null, role = Role.Switch) { onChange(!value) }
        .semantics { toggleableState = ToggleableState(value) }
        .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Labels(label, sub, Modifier.weight(1f))
        Toggle(value, source)
    }
}

val SPRINGY = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)
val SMOOTH = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/** The knob stretches while you press, then slides across with a small bounce. */
@Composable
private fun Toggle(on: Boolean, source: MutableInteractionSource) {
    var stretched by remember { mutableStateOf(false) }
    LaunchedEffect(source) {
        source.interactions.collectLatest {
            if (it is PressInteraction.Press) stretched = true
            else { delay(90); stretched = false }   // a quick tap still shows the stretch
        }
    }
    val track by animateColorAsState(if (on) ACC else LINE, tween(180), label = "track")
    val width by animateDpAsState(if (stretched) 28.dp else 22.dp, tween(300, easing = SPRINGY), label = "knob width")
    val x by animateDpAsState(if (!on) 3.dp else if (stretched) 15.dp else 21.dp, tween(300, easing = SPRINGY), label = "knob")
    Box(Modifier.size(46.dp, 28.dp).clip(CircleShape).background(track), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.offset { IntOffset(x.roundToPx(), 0) }.size(width, 22.dp).background(Color.White, CircleShape))
    }
}

/** One of a few. The cells are 44 high to touch; the track is drawn slimmer inside them. */
@Composable
fun Segmented(options: List<String>, sel: Int, onSel: (Int) -> Unit) {
    val pos by animateFloatAsState(sel.coerceIn(0, options.lastIndex).toFloat(), tween(200, easing = SMOOTH), label = "segment")
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().drawBehind {
        val gap = 6.dp.toPx(); val pad = 3.dp.toPx()
        drawRoundRect(SOFT, Offset(0f, gap), Size(size.width, size.height - 2 * gap), CornerRadius(10.dp.toPx()))
        val w = (size.width - 2 * pad) / options.size
        drawRoundRect(ACC, Offset(pad + w * pos, gap + pad), Size(w, size.height - 2 * (gap + pad)), CornerRadius(8.dp.toPx()))
    }) {
        options.forEachIndexed { i, o ->
            val on = i == sel
            val color by animateColorAsState(if (on) Color.White else INK, tween(200), label = "segment text")
            Box(Modifier.weight(1f).heightIn(min = 44.dp).clickable(remember { MutableInteractionSource() }, null, role = Role.RadioButton) { onSel(i) }
                .semantics { selected = on }.padding(horizontal = 4.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
                T(o, type(13, if (on) 700 else 400, color), lines = 2, align = TextAlign.Center)
            }
        }
    }
}

@Composable
fun ChoiceRow(label: String, options: List<String>, sel: Int, onSel: (Int) -> Unit) =
    Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 11.dp, bottom = 5.dp)) {
        T(label, type(15, 600))
        Segmented(options, sel, onSel)
    }

// ---------------- toast ----------------

class ToastMsg(val glyph: Glyph, val text: String, val action: String? = null, val onAction: () -> Unit = {})

/** One short message at the bottom of the app; stays longer when it offers an Undo. */
object AppToast {
    var now by mutableStateOf<ToastMsg?>(null)
    fun show(m: ToastMsg) { now = m }
}

@Composable
fun ToastHost(modifier: Modifier) {
    var last by remember { mutableStateOf<ToastMsg?>(null) }
    val now = AppToast.now
    LaunchedEffect(now) { if (now != null) { last = now; delay(if (now.action != null) 5000 else 2000); if (AppToast.now === now) AppToast.now = null } }
    AnimatedVisibility(now != null, modifier, enter = slideInVertically(tween(380, easing = SPRINGY)) { it } + fadeIn(tween(150)),
        exit = slideOutVertically(tween(200)) { it / 2 } + fadeOut(tween(160))) { (now ?: last)?.let { ToastPill(it) } }
}

@Composable
private fun ToastPill(m: ToastMsg) =
    Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp).fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(INK)
        .semantics { liveRegion = LiveRegionMode.Polite }.padding(start = 18.dp, end = 6.dp).heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(m.glyph, 18.dp, BG)
        T(m.text, type(14, 600, BG), Modifier.weight(1f).padding(vertical = 8.dp))
        if (m.action != null) Box(Modifier.press { AppToast.now = null; m.onAction() }.heightIn(min = 44.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            T(m.action, type(14, 700, BG).copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline))
        }
    }
