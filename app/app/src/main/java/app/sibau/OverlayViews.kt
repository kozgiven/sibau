package app.sibau

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.SweepGradient
import android.graphics.Shader
import android.graphics.RadialGradient
import android.graphics.Matrix
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.View

private const val REC = 0xFFFF3B30.toInt()
private const val AMBER = 0xFFFFB547.toInt()
private const val INKC = 0xFF0A1F33.toInt()
private const val BLUE = 0xFF0B6BCB.toInt()
private const val SKY = 0xFF6CB8FF.toInt()
private const val GREEN = 0xFF1F9D63.toInt()

/** The three button styles in Settings. */
object ButtonStyle {
    const val PEARL = 0
    const val GLASS = 1
    const val DARK = 2
    val names = listOf("Pearl", "Clear glass", "Dark")

    /** The button's outline; the bar is cut to it so nothing shows through the button. */
    fun outline(style: Int, r: RectF): Path = Path().apply {
        if (style == GLASS) addRoundRect(r, r.width() * 0.32f, r.width() * 0.32f, Path.Direction.CW)
        else addOval(r, Path.Direction.CW)
    }

    /** Room round the button for its shadow. */
    fun pad(density: Float) = (8f * density).toInt()
}

/** The floating button: a pearl, a clear glass tile or a dark glass circle. */
class ButtonView(ctx: Context) : View(ctx) {
    var state: BState = BState.Idle
    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val path = Path()

    override fun onDraw(c: Canvas) {
        val style = Store.buttonStyle
        val pad = ButtonStyle.pad(d).toFloat()
        val w = width - 2 * pad
        val cx = width / 2f; val cy = height / 2f
        val body = RectF(pad, pad, pad + w, pad + w)
        val shape = ButtonStyle.outline(style, body)
        val dark = style == ButtonStyle.DARK

        // shadow, drawn only outside the shape so it doesn't muddy the glass
        c.save(); c.clipOutPath(shape)
        p.style = Paint.Style.FILL; p.color = Color.WHITE
        p.setShadowLayer(6f * d, 0f, 3f * d, 0x55101C30)
        c.drawPath(shape, p); p.clearShadowLayer(); c.restore()

        c.save(); c.clipPath(shape)
        when (style) {
            ButtonStyle.PEARL -> {
                val sweep = SweepGradient(cx, cy, intArrayOf(0xF2CFE6FF.toInt(), 0xF2E9D8FF.toInt(), 0xF2FFD9EC.toInt(),
                    0xF2FFEFD2.toInt(), 0xF2D5F7EC.toInt(), 0xF2CFE6FF.toInt()), null)
                sweep.setLocalMatrix(Matrix().apply { setRotate(120f, cx, cy) })
                fill(c, body, sweep)
                fill(c, body, RadialGradient(body.left + w * 0.3f, body.top + w * 0.24f, w * 0.52f,
                    intArrayOf(Color.WHITE, 0xBFFFFFFF.toInt(), 0x00FFFFFF), floatArrayOf(0f, 0.38f, 1f), Shader.TileMode.CLAMP))
                fill(c, body, LinearGradient(0f, cy, 0f, body.bottom, 0x00786EC8, 0x40786EC8, Shader.TileMode.CLAMP))
            }
            ButtonStyle.GLASS -> {
                fill(c, body, LinearGradient(body.left, body.top, body.right, body.bottom, 0xD1FFFFFF.toInt(), 0x6BFFFFFF, Shader.TileMode.CLAMP))
                fill(c, body, LinearGradient(0f, cy, 0f, body.bottom, 0x007896BE, 0x387896BE, Shader.TileMode.CLAMP))
                // a soft light behind the icon keeps it readable over dark apps
                fill(c, body, RadialGradient(cx, cy, w * 0.38f, 0x99FFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP))
            }
            else -> {
                fill(c, body, LinearGradient(body.left, body.top, body.right, body.bottom, 0xF21E2F4C.toInt(), 0xF2070D18.toInt(), Shader.TileMode.CLAMP))
                fill(c, body, RadialGradient(body.left + w * 0.32f, body.top + w * 0.2f, w * 0.5f, 0x38FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP))
            }
        }
        c.restore()
        // rim
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.6f * d
        p.color = if (dark) 0x59FFFFFF else 0xF2FFFFFF.toInt()
        r.set(body); r.inset(0.8f * d, 0.8f * d)
        c.drawPath(ButtonStyle.outline(style, r), p)
        p.strokeWidth = 0.7f * d; p.color = 0x220A1F33; c.drawPath(shape, p)

        val ink = if (dark) Color.WHITE else INKC
        val accent = if (dark) SKY else BLUE
        val u = w / 52f   // design units
        p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
        when (state) {
            is BState.Idle -> { // mic
                p.style = Paint.Style.STROKE; p.color = ink; p.strokeWidth = 2.3f * u
                r.set(cx - 3.6f * u, cy - 9f * u, cx + 3.6f * u, cy + 3f * u); c.drawRoundRect(r, 3.6f * u, 3.6f * u, p)
                r.set(cx - 7.5f * u, cy - 6f * u, cx + 7.5f * u, cy + 6.5f * u); c.drawArc(r, 0f, 180f, false, p)
                c.drawLine(cx, cy + 6.5f * u, cx, cy + 10f * u, p)
            }
            is BState.Listening -> {
                p.style = Paint.Style.FILL; p.color = REC
                r.set(cx - 7f * u, cy - 7f * u, cx + 7f * u, cy + 7f * u); c.drawRoundRect(r, 3f * u, 3f * u, p)
            }
            is BState.Working -> {
                p.style = Paint.Style.FILL; p.color = ink
                for (i in -1..1) c.drawCircle(cx + i * 6f * u, cy, 2f * u, p)
            }
            is BState.Typed -> {
                p.style = Paint.Style.STROKE; p.color = GREEN; p.strokeWidth = 2.8f * u
                path.reset(); path.moveTo(cx - 7f * u, cy + 0.5f * u); path.lineTo(cx - 2f * u, cy + 5.5f * u); path.lineTo(cx + 7.5f * u, cy - 5f * u)
                c.drawPath(path, p)
            }
            is BState.Saved -> { // note page
                p.style = Paint.Style.STROKE; p.color = accent; p.strokeWidth = 2.3f * u
                path.reset()
                path.moveTo(cx - 6f * u, cy - 9f * u); path.lineTo(cx + 3f * u, cy - 9f * u); path.lineTo(cx + 7f * u, cy - 5f * u)
                path.lineTo(cx + 7f * u, cy + 9f * u); path.lineTo(cx - 6f * u, cy + 9f * u); path.close()
                c.drawPath(path, p)
                c.drawLine(cx - 2.5f * u, cy, cx + 3.5f * u, cy, p); c.drawLine(cx - 2.5f * u, cy + 4f * u, cx + 1.5f * u, cy + 4f * u, p)
            }
            is BState.Error -> {
                p.style = Paint.Style.FILL; p.color = if (dark) AMBER else 0xFFB87512.toInt()
                p.textSize = 22f * u; p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER
                c.drawText("!", cx, cy + 8f * u, p)
            }
        }
    }

    private fun fill(c: Canvas, area: RectF, shader: Shader) {
        p.style = Paint.Style.FILL; p.color = Color.BLACK; p.shader = shader
        c.drawRect(area, p)
        p.shader = null
    }
}

/** The bar that slides out from the button. It runs under the button and is cut to the button's shape. */
class CapsuleView(ctx: Context) : View(ctx) {
    var state: BState = BState.Idle
    var levels = FloatArray(18)
    var rightSide = true
    /** Where the button sits, in this view's own coordinates. */
    val hole = RectF()
    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val small = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f * d }
    private val main = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13.5f * d; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    private val action = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13f * d; typeface = Typeface.DEFAULT_BOLD }
    private val r = RectF()

    override fun onDraw(c: Canvas) {
        val style = Store.buttonStyle
        val dark = style == ButtonStyle.DARK
        val ink = if (dark) Color.WHITE else INKC
        small.color = if (dark) 0xFF9AA8BC.toInt() else 0xFF6F7F92.toInt()
        main.color = ink
        action.color = if (dark) SKY else BLUE

        val edge = ButtonStyle.pad(d).toFloat()
        val h = height.toFloat()
        r.set(edge, edge, width - edge, h - edge)
        val radius = r.height() / 2
        c.save()
        c.clipOutPath(ButtonStyle.outline(style, hole))
        p.style = Paint.Style.FILL; p.color = if (dark) 0xF5101826.toInt() else 0xF5FAF9FF.toInt()
        p.setShadowLayer(6f * d, 0f, 3f * d, 0x50101C30)
        c.drawRoundRect(r, radius, radius, p); p.clearShadowLayer()
        p.style = Paint.Style.STROKE; p.strokeWidth = 1f * d; p.color = if (dark) 0x40FFFFFF else 0x220A1F33
        c.drawRoundRect(r, radius, radius, p)
        p.style = Paint.Style.FILL
        c.restore()

        // lay the content out in the part the button doesn't cover
        val covered = if (rightSide) width - hole.left else hole.right
        val w = width - edge - covered
        c.save()
        c.translate(if (rightSide) edge else covered, 0f)
        val pad = 15f * d
        when (val s = state) {
            is BState.Listening -> if (s.text.isNotEmpty()) {
                // your words, as you say them; the newest stay in view
                p.color = REC; c.drawCircle(pad + 4f * d, h / 2, 4.5f * d, p)
                val maxW = w - pad * 2 - 14f * d
                c.drawText(TextUtils.ellipsize(s.text, main, maxW, TextUtils.TruncateAt.START).toString(), pad + 14f * d, h / 2 + main.textSize * 0.36f, main)
            } else {
                p.color = REC; c.drawCircle(pad + 4f * d, h / 2, 4.5f * d, p)
                val secs = ((System.currentTimeMillis() - s.since) / 1000).toInt()
                val t = "%d:%02d".format(secs / 60, secs % 60)
                c.drawText(t, pad + 14f * d, h / 2 + main.textSize * 0.36f, main)
                val x0 = pad + 14f * d + main.measureText("00:00") + 6f * d
                val bw = 3f * d; val gap = 3.2f * d
                // measured once: r is reused for each stick below
                val room = r.height()
                for (i in levels.indices) {
                    val bh = (5f * d + levels[i] * (room - 22f * d)).coerceIn(3f * d, room - 16f * d)
                    val x = x0 + i * (bw + gap)
                    if (x + bw > w - pad) break
                    r.set(x, h / 2 - bh / 2, x + bw, h / 2 + bh / 2); c.drawRoundRect(r, bw / 2, bw / 2, p)
                }
                postInvalidateDelayed(250)
            }
            is BState.Working -> {
                p.color = ink
                for (i in 0..2) c.drawCircle(pad + 3f * d + i * 7f * d, h / 2, 2.4f * d, p)
                c.drawText(s.message, pad + 26f * d, h / 2 + main.textSize * 0.36f, main)
            }
            is BState.Typed -> twoLine(c, "Typed into", s.label, "Undo", w, h, pad)
            is BState.Saved -> twoLine(c, if (s.copied) "Saved as a note · copied" else "Saved as a note", s.title, "Open", w, h, pad)
            is BState.Error -> {
                val tp = TextPaint(main).apply { textSize = 12f * d; typeface = Typeface.DEFAULT }
                val lay = StaticLayout.Builder.obtain(s.message, 0, s.message.length, tp, (w - 2 * pad).toInt())
                    .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
                c.save(); c.translate(pad, (h - lay.height) / 2); lay.draw(c); c.restore()
            }
            BState.Idle -> Unit
        }
        c.restore()
    }

    private fun twoLine(c: Canvas, top: String, title: String, act: String, w: Float, h: Float, pad: Float) {
        val aw = action.measureText(act)
        c.drawText(act, w - pad - aw, h / 2 + action.textSize * 0.36f, action)
        val maxW = w - pad * 2 - aw - 10f * d
        c.drawText(TextUtils.ellipsize(top, small, maxW, TextUtils.TruncateAt.END).toString(), pad, h / 2 - 3f * d, small)
        c.drawText(TextUtils.ellipsize(title, main, maxW, TextUtils.TruncateAt.END).toString(), pad, h / 2 + 13f * d, main)
    }
}
