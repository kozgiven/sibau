package app.sibau

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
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
private const val MINT = 0xFF6FE0A8.toInt()

/** The floating button: a dark rounded square with a ring, like AssistiveTouch. */
class ButtonView(ctx: Context) : View(ctx) {
    var state: BState = BState.Idle
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val path = Path()

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val d = resources.displayMetrics.density
        val bg = when (state) {
            is BState.Listening -> REC
            is BState.Idle -> 0xE61C1C21.toInt()
            else -> 0xF21C1C21.toInt()
        }
        p.style = Paint.Style.FILL; p.color = bg
        r.set(0f, 0f, w, h); c.drawRoundRect(r, w * 0.31f, w * 0.31f, p)
        val cx = w / 2; val cy = h / 2; val rr = w * 0.345f
        p.color = Color.argb(if (state is BState.Listening) 60 else 40, 255, 255, 255); c.drawCircle(cx, cy, rr, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = Color.argb(110, 255, 255, 255); c.drawCircle(cx, cy, rr, p)
        val u = w / 58f   // design units
        p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
        when (val s = state) {
            is BState.Idle -> { // mic
                p.color = Color.WHITE; p.strokeWidth = 2.2f * u
                r.set(cx - 3.6f * u, cy - 9f * u, cx + 3.6f * u, cy + 3f * u); c.drawRoundRect(r, 3.6f * u, 3.6f * u, p)
                r.set(cx - 7.5f * u, cy - 6f * u, cx + 7.5f * u, cy + 6.5f * u); c.drawArc(r, 0f, 180f, false, p)
                c.drawLine(cx, cy + 6.5f * u, cx, cy + 10f * u, p)
            }
            is BState.Listening -> {
                p.style = Paint.Style.FILL; p.color = Color.WHITE
                r.set(cx - 6.5f * u, cy - 6.5f * u, cx + 6.5f * u, cy + 6.5f * u); c.drawRoundRect(r, 2.5f * u, 2.5f * u, p)
            }
            is BState.Working -> {
                p.style = Paint.Style.FILL; p.color = Color.WHITE
                for (i in -1..1) c.drawCircle(cx + i * 6f * u, cy, 2f * u, p)
            }
            is BState.Typed -> {
                p.color = MINT; p.strokeWidth = 2.8f * u
                path.reset(); path.moveTo(cx - 7f * u, cy + 0.5f * u); path.lineTo(cx - 2f * u, cy + 5.5f * u); path.lineTo(cx + 7.5f * u, cy - 5f * u)
                c.drawPath(path, p)
            }
            is BState.Saved -> { // note page
                p.color = AMBER; p.strokeWidth = 2.2f * u
                path.reset()
                path.moveTo(cx - 6f * u, cy - 9f * u); path.lineTo(cx + 3f * u, cy - 9f * u); path.lineTo(cx + 7f * u, cy - 5f * u)
                path.lineTo(cx + 7f * u, cy + 9f * u); path.lineTo(cx - 6f * u, cy + 9f * u); path.close()
                c.drawPath(path, p)
                c.drawLine(cx - 2.5f * u, cy, cx + 3.5f * u, cy, p); c.drawLine(cx - 2.5f * u, cy + 4f * u, cx + 1.5f * u, cy + 4f * u, p)
            }
            is BState.Error -> {
                p.style = Paint.Style.FILL; p.color = AMBER
                p.textSize = 22f * u; p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER
                c.drawText("!", cx, cy + 8f * u, p)
                if (s.message.isEmpty()) Unit
            }
        }
    }
}

/** The info bar that slides out beside the button. */
class CapsuleView(ctx: Context) : View(ctx) {
    var state: BState = BState.Idle
    var levels = FloatArray(18)
    var rightSide = true
    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val small = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f * d; color = 0xFF8E8E96.toInt() }
    private val main = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13.5f * d; color = Color.WHITE; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    private val action = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13f * d; color = AMBER; typeface = Typeface.DEFAULT_BOLD }
    private val r = RectF()

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        p.style = Paint.Style.FILL; p.color = 0xF2141417.toInt()
        r.set(0f, 0f, w, h); c.drawRoundRect(r, h / 2, h / 2, p)
        val pad = 16f * d
        when (val s = state) {
            is BState.Listening -> {
                p.color = REC; c.drawCircle(pad + 4f * d, h / 2, 4.5f * d, p)
                val secs = ((System.currentTimeMillis() - s.since) / 1000).toInt()
                val t = "%d:%02d".format(secs / 60, secs % 60)
                c.drawText(t, pad + 14f * d, h / 2 + main.textSize * 0.36f, main)
                val x0 = pad + 14f * d + main.measureText("00:00") + 6f * d
                val bw = 3f * d; val gap = 3.2f * d
                for (i in levels.indices) {
                    val bh = (5f * d + levels[i] * (h - 22f * d)).coerceAtMost(h - 16f * d)
                    val x = x0 + i * (bw + gap)
                    if (x + bw > w - pad) break
                    r.set(x, h / 2 - bh / 2, x + bw, h / 2 + bh / 2); c.drawRoundRect(r, bw / 2, bw / 2, p)
                }
                postInvalidateDelayed(250)
            }
            is BState.Working -> {
                p.color = Color.WHITE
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
    }

    private fun twoLine(c: Canvas, top: String, title: String, act: String, w: Float, h: Float, pad: Float) {
        val aw = action.measureText(act)
        c.drawText(act, w - pad - aw, h / 2 + action.textSize * 0.36f, action)
        val maxW = w - pad * 2 - aw - 10f * d
        c.drawText(TextUtils.ellipsize(top, small, maxW, TextUtils.TruncateAt.END).toString(), pad, h / 2 - 3f * d, small)
        c.drawText(TextUtils.ellipsize(title, main, maxW, TextUtils.TruncateAt.END).toString(), pad, h / 2 + 13f * d, main)
    }
}
