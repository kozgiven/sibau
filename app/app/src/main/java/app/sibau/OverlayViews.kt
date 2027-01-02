package app.sibau

import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import kotlin.math.abs
import kotlin.math.sin

private const val REC_C = 0xFFDF2225.toInt()
private const val INK_C = 0xFF1C1C1E.toInt()
private const val SHADOW = 0x2E0B1F4A

/** The bar's colours: light, or dark to go with the dark button. */
private class BarColors(val bg: Int, val fg: Int, val muted: Int, val accent: Int, val record: Int)
private val LIGHT = BarColors(Color.WHITE, 0xFF051C3D.toInt(), 0xFF4C5C71.toInt(), 0xFF1256D8.toInt(), REC_C)
private val DARK_BAR = BarColors(0xFF19202E.toInt(), 0xFFEAF0F8.toInt(), 0xFF9DABC0.toInt(), 0xFF6A9BFF.toInt(), 0xFFFF5A5C.toInt())

private fun moving() = ValueAnimator.areAnimatorsEnabled()
/** Dots that hop one after the other, 0 to 1. */
private fun hop(i: Int) = if (!moving()) 0f else maxOf(0f, sin((SystemClock.uptimeMillis() % 900) / 900f * 6.2832f - i * 0.9f))

private var interFont: Typeface? = null
private fun TextPaint.inter(ctx: Context, size: Float, weight: Int) = apply {
    typeface = interFont ?: try { ctx.resources.getFont(R.font.inter).also { interFont = it } } catch (_: Exception) { Typeface.DEFAULT }
    fontVariationSettings = "'wght' $weight"
    textSize = size; letterSpacing = -0.011f
}

/** The three button styles in Settings. */
object ButtonStyle {
    const val PEARL = 0
    const val GLASS = 1
    const val DARK = 2
    val names = listOf("Pearl", "Glass", "Dark")

    /** The button's outline; the bar is cut to it so nothing shows through the button. */
    fun outline(style: Int, r: RectF): Path = Path().apply {
        if (style == GLASS) addRoundRect(r, r.width() * 0.32f, r.width() * 0.32f, Path.Direction.CW)
        else addOval(r, Path.Direction.CW)
    }

    /** Room round the button for its shadow. Small, because this room also catches touches. */
    fun pad(density: Float) = (8f * density).toInt()
    /** Button width in dp for each size setting. */
    fun dp(size: Int) = listOf(48f, 58f, 68f)[size.coerceIn(0, 2)]
    /** The bar's height, shadow room not counted. */
    const val BAR = 50f
}

/** The floating button: pearl, clear glass or dark. */
class ButtonView(ctx: Context) : View(ctx) {
    /** Set directly for a still picture; use [show] to move to it. */
    var state: BState = BState.Idle
        set(v) { field = v; red = if (v is BState.Listening) 1f else 0f }
    /** How loud you are right now, 0 to 1. */
    var level = 0f
    private var before: BState? = null
    private var turn = 1f    // 0 the old icon, 1 the new one
    private var red = 0f     // 0 the button's own colour, 1 recording
    private var squeeze = 1f // smaller while pressed
    private var halo = 0f
    private var change: ValueAnimator? = null
    private var press: ValueAnimator? = null
    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    /** Turns the old icon into the new one, with a small bounce. */
    fun show(s: BState) {
        if (s::class == state::class) { state = s; invalidate(); return }
        val old = state; val from = red; val to = if (s is BState.Listening) 1f else 0f
        state = s; before = old; red = from; turn = 0f
        change?.cancel()
        change = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 320
            addUpdateListener { turn = it.animatedValue as Float; red = from + (to - from) * turn; invalidate() }
            start()
        }
        invalidate()
    }

    fun press(down: Boolean) {
        press?.cancel()
        press = ValueAnimator.ofFloat(squeeze, if (down) 0.9f else 1f).apply {
            duration = if (down) 90 else 280
            interpolator = if (down) DecelerateInterpolator() else OvershootInterpolator(3f)
            addUpdateListener { squeeze = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(c: Canvas) {
        val style = Store.buttonStyle
        if (squeeze != 1f) c.scale(squeeze, squeeze, width / 2f, height / 2f)
        val pad = ButtonStyle.pad(d).toFloat()
        val w = width - 2 * pad
        val cx = width / 2f; val cy = height / 2f
        val body = RectF(pad, pad, pad + w, pad + w)
        val shape = ButtonStyle.outline(style, body)

        // a ring that follows your voice; it stays inside the room kept for the shadow
        if (state is BState.Listening) {
            halo += (level.coerceIn(0f, 1f) - halo) * 0.25f
            val out = (1.5f + 5.5f * minOf(1f, halo * 1.6f)) * d * red
            p.style = Paint.Style.FILL; p.color = REC_C; p.alpha = 60
            r.set(body); r.inset(-out, -out)
            c.save(); c.clipOutPath(shape); c.drawPath(ButtonStyle.outline(style, r), p); c.restore(); p.alpha = 255
        } else halo = 0f

        // shadow, drawn only outside the shape so it doesn't muddy the glass
        c.save(); c.clipOutPath(shape)
        p.style = Paint.Style.FILL; p.color = Color.WHITE
        p.setShadowLayer(6f * d, 0f, 2.5f * d, SHADOW)
        c.drawPath(shape, p); p.clearShadowLayer(); c.restore()

        p.style = Paint.Style.FILL
        if (red < 1f) when (style) {
            ButtonStyle.PEARL -> {
                p.color = Color.BLACK
                p.shader = SweepGradient(cx, cy, intArrayOf(0xFFE3F0FF.toInt(), 0xFFF1E8FF.toInt(), 0xFFFFEAF3.toInt(),
                    0xFFFFF5E4.toInt(), 0xFFE6F9F2.toInt(), 0xFFE3F0FF.toInt()), null).apply {
                    setLocalMatrix(Matrix().apply { setRotate(30f, cx, cy) })
                }
            }
            ButtonStyle.GLASS -> p.color = 0xB0FFFFFF.toInt()
            else -> p.color = 0xFF2C2C2E.toInt()
        }
        if (red < 1f) c.drawPath(shape, p)
        p.shader = null
        if (red > 0f) { p.color = REC_C; p.alpha = (255 * red).toInt(); c.drawPath(shape, p); p.alpha = 255 }
        if (style == ButtonStyle.GLASS && red < 0.5f) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = Color.WHITE
            r.set(body); r.inset(0.75f * d, 0.75f * d)
            c.drawPath(ButtonStyle.outline(style, r), p)
        }

        val ink = if (style == ButtonStyle.DARK) Color.WHITE else INK_C
        val u = w / 62f   // the design draws the button 62 wide
        val old = before
        if (turn < 0.45f && old != null) icon(c, old, 1f - turn / 0.45f, cx, cy, u, ink)
        else { val t = if (turn >= 1f) 1f else (turn - 0.45f) / 0.55f; icon(c, state, 1f + 2.2f * (t - 1) * (t - 1) * (t - 1) + 1.2f * (t - 1) * (t - 1), cx, cy, u, ink) }
    }

    private fun icon(c: Canvas, s: BState, scale: Float, cx: Float, cy: Float, u: Float, ink: Int) {
        if (scale <= 0.01f) return
        c.save(); c.scale(scale, scale, cx, cy)
        when (s) {
            is BState.Idle -> Glyph.MIC.draw(c, cx, cy, 28f * u, ink, 2.4f, p)
            is BState.Listening -> {
                p.style = Paint.Style.FILL; p.color = Color.WHITE
                r.set(cx - 10f * u, cy - 10f * u, cx + 10f * u, cy + 10f * u); c.drawRoundRect(r, 5f * u, 5f * u, p)
            }
            is BState.Working -> {
                p.style = Paint.Style.FILL; p.color = ink
                for (i in -1..1) c.drawCircle(cx + i * 10.5f * u, cy - hop(i + 1) * 5f * u, 3.9f * u, p)
                if (moving()) postInvalidateOnAnimation()
            }
            is BState.Typed -> Glyph.CHECK.draw(c, cx, cy, 28f * u, ink, 3f, p)
            is BState.Saved -> Glyph.NOTE.draw(c, cx, cy, 26f * u, ink, 2.4f, p)
            is BState.Error -> {
                p.style = Paint.Style.FILL; p.color = ink
                r.set(cx - 2f * u, cy - 9f * u, cx + 2f * u, cy + 3.5f * u); c.drawRoundRect(r, 1.5f * u, 1.5f * u, p)
                c.drawCircle(cx, cy + 7.5f * u, 2.3f * u, p)
            }
        }
        c.restore()
    }
}

/** The bar that slides out from the button. It runs under the button and is cut to the button's shape. */
class CapsuleView(ctx: Context) : View(ctx) {
    var state: BState = BState.Idle
    var levels = FloatArray(18)
    var rightSide = true
    /** Where the button sits, in this view's own coordinates. */
    val hole = RectF()
    /** A timer that stands still, for the preview in Settings. */
    var fixedSeconds: Int? = null
    private var out = 1f     // 0 hidden under the button, 1 all the way out
    private var slide: ValueAnimator? = null
    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val small = TextPaint(Paint.ANTI_ALIAS_FLAG).inter(ctx, 12f * d, 400)
    private val words = TextPaint(Paint.ANTI_ALIAS_FLAG).inter(ctx, 14f * d, 400)
    private val bold = TextPaint(Paint.ANTI_ALIAS_FLAG).inter(ctx, 14f * d, 600).apply { fontFeatureSettings = "tnum" }
    private val action = TextPaint(Paint.ANTI_ALIAS_FLAG).inter(ctx, 14f * d, 700)
    private val r = RectF()

    /** Comes out from under the button. Instant when the phone has animations turned off. */
    fun slideOut() { if (visibility == VISIBLE && !leaving) return; leaving = false; if (visibility != VISIBLE) { out = 0f; fresh = 1f }; visibility = VISIBLE; move(1f, 300, OvershootInterpolator(0.7f)) }

    /** Goes back under the button, then hides. */
    fun slideBack() {
        if (visibility != VISIBLE || leaving) return
        leaving = true
        move(0f, 200, AccelerateInterpolator(1.3f))
    }

    private var leaving = false
    private fun move(to: Float, ms: Long, ease: TimeInterpolator) {
        slide?.cancel()
        slide = ValueAnimator.ofFloat(out, to).apply {
            duration = ms; interpolator = ease
            addUpdateListener {
                out = (it.animatedValue as Float).coerceIn(0f, 1f); invalidate()
                if (leaving && it.animatedFraction >= 1f) { leaving = false; visibility = GONE }
            }
            start()
        }
    }

    private var fresh = 1f   // new words fade in when the bar changes what it says
    private var fade: ValueAnimator? = null
    fun show(s: BState) {
        val swap = visibility == VISIBLE && !leaving && s::class != state::class
        state = s
        if (!swap) return
        fade?.cancel()
        fade = ValueAnimator.ofFloat(0f, 1f).apply { duration = 240; addUpdateListener { fresh = it.animatedValue as Float; invalidate() }; start() }
    }

    override fun onDraw(c: Canvas) {
        val style = Store.buttonStyle
        val k = if (style == ButtonStyle.DARK) DARK_BAR else LIGHT
        small.color = k.muted; words.color = k.fg; bold.color = k.fg; action.color = k.accent

        val edge = ButtonStyle.pad(d).toFloat()
        val h = height.toFloat()
        r.set(edge, edge, width - edge, h - edge)
        val radius = r.height() / 2
        // while sliding, the far end starts at the button's middle
        if (rightSide) r.left += (1 - out) * (hole.centerX() - radius - r.left) else r.right -= (1 - out) * (r.right - hole.centerX() - radius)
        c.save()
        c.clipOutPath(ButtonStyle.outline(style, hole))
        p.style = Paint.Style.FILL; p.color = k.bg
        p.setShadowLayer(6f * d, 0f, 2.5f * d, SHADOW)
        c.drawRoundRect(r, radius, radius, p); p.clearShadowLayer()
        c.clipRect(r)

        // lay the content out in the part the button doesn't cover
        val covered = if (rightSide) width - hole.left else hole.right
        val w = width - edge - covered
        c.translate(if (rightSide) edge else covered, 0f)
        val left = if (rightSide) 18f * d else 12f * d
        val right = w - if (rightSide) 12f * d else 18f * d
        val mid = h / 2 + words.textSize * 0.36f
        val layer = if (fresh < 1f) { c.translate(0f, (1 - fresh) * 7f * d); c.saveLayerAlpha(0f, 0f, width.toFloat(), h, (255 * fresh).toInt()) } else -1
        when (val s = state) {
            is BState.Listening -> {
                p.color = k.record; c.drawCircle(left + 5f * d, h / 2, 5f * d, p)
                val from = left + 20f * d
                if (s.text.isNotEmpty()) {
                    // your words, as you say them; the newest stay in view
                    c.drawText(TextUtils.ellipsize(s.text, words, right - from, TextUtils.TruncateAt.START).toString(), from, mid, words)
                } else {
                    val secs = fixedSeconds ?: ((System.currentTimeMillis() - s.since) / 1000).toInt()
                    val t = "%d:%02d".format(secs / 60, secs % 60)
                    val tw = bold.measureText(t)
                    c.drawText(t, right - tw, mid, bold)
                    val bw = 3f * d; val gap = 2f * d
                    val room = right - tw - 10f * d - from
                    val n = minOf(levels.size, ((room + gap) / (bw + gap)).toInt())
                    var x = from + (room - n * (bw + gap) + gap) / 2
                    p.color = k.accent
                    for (i in levels.size - n until levels.size) {
                        val bh = (4f + 26f * levels[i].coerceIn(0f, 1f)) * d
                        c.drawRoundRect(x, h / 2 - bh / 2, x + bw, h / 2 + bh / 2, bw / 2, bw / 2, p)
                        x += bw + gap
                    }
                    if (fixedSeconds == null) postInvalidateDelayed(250)
                }
            }
            is BState.Working -> {
                p.color = k.fg
                for (i in 0..2) c.drawCircle(left + 3f * d + i * 7f * d, h / 2 - hop(i) * 3f * d, 2.4f * d, p)
                if (moving()) postInvalidateOnAnimation()
                c.drawText(s.message, left + 30f * d, mid, words)
            }
            is BState.Typed -> twoLine(c, "Typed into", s.label, "Undo", left, right, h)
            is BState.Saved -> twoLine(c, if (s.copied) "Saved as a note \u00B7 copied" else "Saved as a note", s.title, "Open", left, right, h)
            is BState.Error -> {
                val room = (right - left).toInt()
                val tp = if (words.measureText(s.message) <= room) words else TextPaint(words).apply { textSize = 12.5f * d }
                val lay = StaticLayout.Builder.obtain(s.message, 0, s.message.length, tp, room)
                    .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
                c.translate(left, (h - lay.height) / 2); lay.draw(c)
            }
            BState.Idle -> Unit
        }
        if (layer >= 0) c.restoreToCount(layer)
        c.restore()
    }

    private fun twoLine(c: Canvas, top: String, title: String, act: String, left: Float, right: Float, h: Float) {
        val aw = action.measureText(act)
        c.drawText(act, right - aw, h / 2 + action.textSize * 0.36f, action)
        val room = right - left - aw - 10f * d
        c.drawText(TextUtils.ellipsize(top, small, room, TextUtils.TruncateAt.END).toString(), left, h / 2 - 4f * d, small)
        c.drawText(TextUtils.ellipsize(title, bold, room, TextUtils.TruncateAt.END).toString(), left, h / 2 + 13f * d, bold)
    }
}

/** The real button and bar, drawn together for Settings. */
class PreviewView(ctx: Context) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val bar = CapsuleView(ctx).apply { state = BState.Listening(0); fixedSeconds = 7 }
    private val button = ButtonView(ctx).apply { state = BState.Listening(0) }
    private val idle = ButtonView(ctx)
    private var withIdle = false

    fun show(withIdle: Boolean, phase: Float) {
        this.withIdle = withIdle
        bar.levels = FloatArray(14) { 0.12f + 0.5f * abs(sin(it * 1.9f + phase)) * (0.6f + 0.4f * sin(it * 0.7f - phase)) }
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val s = ButtonStyle.dp(Store.buttonSize) * d
        val pad = ButtonStyle.pad(d)
        val cy = height / 2f
        val cx = width - 20f * d - s / 2
        val bw = 155f * d + s / 2 + pad; val bh = ButtonStyle.BAR * d + 2 * pad
        val x = cx + pad - bw; val y = cy - bh / 2
        bar.hole.set(cx - s / 2 - x, cy - s / 2 - y, cx + s / 2 - x, cy + s / 2 - y)
        put(c, bar, x, y, bw, bh)
        val box = s + 2 * pad
        put(c, button, cx - box / 2, cy - box / 2, box, box)
        // at rest, in the chosen style and see-through: while recording every style turns red
        if (withIdle && x >= 20f * d + s) {   // left out when the card is too narrow for both
            val layer = c.saveLayerAlpha(null, Store.idleOpacity * 255 / 100)
            put(c, idle, 20f * d - pad, cy - box / 2, box, box)
            c.restoreToCount(layer)
        }
    }

    private fun put(c: Canvas, v: View, x: Float, y: Float, w: Float, h: Float) {
        v.layout(0, 0, w.toInt(), h.toInt())
        c.save(); c.translate(x, y); v.draw(c); c.restore()
    }
}
