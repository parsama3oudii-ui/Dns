package com.parsa.dnsgame

import android.content.Context
import android.graphics.*
import android.view.View

/** Radar / glow behind the big round button. mode 0 idle, 1 searching, 2 connected. */
class RadarView(ctx: Context) : View(ctx) {
    var mode = 0; set(v) { field = v; invalidate() }
    var color = Color.parseColor("#22D3EE")
    var good = Color.GREEN
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val t0 = System.currentTimeMillis()
    var target: View? = null
    private val BEAT = 0.9f
    init { setLayerType(LAYER_TYPE_SOFTWARE, null) }
    private fun g(x: Float, s: Float) = Math.exp((-(x * x) / (2 * s * s)).toDouble()).toFloat()
    private fun ecg(ph: Float) = 0.08f * g(ph - 0.10f, 0.03f) - 0.12f * g(ph - 0.20f, 0.012f) + 1.0f * g(ph - 0.23f, 0.014f) - 0.3f * g(ph - 0.265f, 0.012f) + 0.2f * g(ph - 0.45f, 0.05f)
    private fun lighten(c0: Int) = Color.rgb(minOf(255, Color.red(c0) + 70), minOf(255, Color.green(c0) + 70), minOf(255, Color.blue(c0) + 70))
    private fun darken(c0: Int) = Color.rgb(Color.red(c0) * 6 / 10, Color.green(c0) * 6 / 10, Color.blue(c0) * 6 / 10)
    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = minOf(cx, cy) * 0.98f
        val t = (System.currentTimeMillis() - t0) / 1000f
        val col = color
        fun a(c0: Int, al: Int) = Color.argb(al.coerceIn(0, 255), Color.red(c0), Color.green(c0), Color.blue(c0))
        p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.012f
        for (k in 1..3) { p.color = a(col, 40); c.drawCircle(cx, cy, r * (0.55f + 0.15f * k), p) }
        when (mode) {
            1, 2 -> {
                val ang = (t * 220f) % 360f
                p.style = Paint.Style.FILL
                p.shader = SweepGradient(cx, cy, intArrayOf(a(col, 0), a(col, 0), a(col, 150)), floatArrayOf(0f, 0.75f, 1f))
                c.save(); c.rotate(ang, cx, cy); c.drawCircle(cx, cy, r, p); c.restore()
                p.shader = null
                p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.02f
                for (k in 0..1) { val f = ((t * 0.7f) + k * 0.5f) % 1f; p.color = a(col, (200 * (1 - f)).toInt()); c.drawCircle(cx, cy, r * (0.5f + 0.5f * f), p) }
            }
            else -> {
                p.style = Paint.Style.FILL
                p.shader = RadialGradient(cx, cy, r, intArrayOf(a(col, 60), a(col, 0)), floatArrayOf(0.45f, 1f), Shader.TileMode.CLAMP)
                c.drawCircle(cx, cy, r, p); p.shader = null
            }
        }
        if (mode != 0) postInvalidateOnAnimation()
    }
}

/** Colored ping bar: fills by ping / max. */
class PingBar(ctx: Context, private val ms: Long, private val max: Long, private val col: Int, private val track: Int) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val h = height.toFloat(); val w = width.toFloat()
        p.color = track; c.drawRoundRect(0f, 0f, w, h, h / 2, h / 2, p)
        val frac = if (ms < 0) 1f else (ms.toFloat() / max).coerceIn(0.06f, 1f)
        val fw = w * frac
        p.shader = LinearGradient(0f, 0f, fw, 0f, Color.argb(140, Color.red(col), Color.green(col), Color.blue(col)), col, Shader.TileMode.CLAMP)
        if (layoutDirection == LAYOUT_DIRECTION_RTL) c.drawRoundRect(w - fw, 0f, w, h, h / 2, h / 2, p) else c.drawRoundRect(0f, 0f, fw, h, h / 2, h / 2, p)
        p.shader = null
    }
}
