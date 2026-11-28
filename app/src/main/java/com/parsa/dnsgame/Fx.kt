package com.parsa.dnsgame

import android.content.Context
import android.graphics.*
import android.view.View

/** HUD dial behind the big round button. mode 0 idle, 1 searching, 2 connected. [progress] 0..1 draws a progress arc (<0 hides it). */
class RadarView(ctx: Context) : View(ctx) {
    var mode = 0; set(v) { field = v; invalidate() }
    var color = Color.parseColor("#22D3EE")
    var good = Color.GREEN
    var track = Color.GRAY
    var progress = -1f; set(v) { if (field != v) { field = v; invalidate() } }
    var target: View? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val t0 = System.currentTimeMillis()
    private val rf = RectF()
    init { setLayerType(LAYER_TYPE_SOFTWARE, null) }
    private fun a(c0: Int, al: Int) = Color.argb(al.coerceIn(0, 255), Color.red(c0), Color.green(c0), Color.blue(c0))
    private fun arc(c: Canvas, cx: Float, cy: Float, r: Float, start: Float, sweep: Float) { rf.set(cx - r, cy - r, cx + r, cy + r); c.drawArc(rf, start, sweep, false, p) }
    override fun onDraw(c: Canvas) {
        try {
            val cx = width / 2f; val cy = height / 2f; val r = minOf(cx, cy) * 0.97f
            if (r <= 0) return
            val t = (System.currentTimeMillis() - t0) / 1000f
            val col = color
            p.reset(); p.isAntiAlias = true
            // soft halo
            p.style = Paint.Style.FILL
            p.shader = RadialGradient(cx, cy, r, intArrayOf(a(col, if (mode == 0) 46 else 70), a(col, 0)), floatArrayOf(0.42f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, r, p); p.shader = null
            // dial ticks (72 ticks, majors every 45 degrees)
            p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
            val tr = r * 0.90f
            val lit = if (mode == 1) ((t * 300f) % 360f) else -999f
            for (k in 0 until 72) {
                val ang = k * 5f
                val major = k % 9 == 0
                var d = Math.abs(((ang - lit + 540f) % 360f) - 180f) // 0..180 distance from the sweep head
                d = 180f - d
                val boost = if (mode == 1) ((60f - d).coerceAtLeast(0f) / 60f) else if (mode == 2) 0.5f else 0f
                p.strokeWidth = if (major) r * 0.014f else r * 0.008f
                p.color = a(if (mode == 2) good else col, (if (major) 120 else 55) + (boost * 135).toInt())
                val len = if (major) r * 0.07f else r * 0.04f
                val rad = Math.toRadians(ang.toDouble())
                val cs = Math.cos(rad).toFloat(); val sn = Math.sin(rad).toFloat()
                c.drawLine(cx + cs * tr, cy + sn * tr, cx + cs * (tr - len), cy + sn * (tr - len), p)
            }
            // outer thin ring + inner ring
            p.strokeWidth = r * 0.006f; p.color = a(col, 70); c.drawCircle(cx, cy, r * 0.97f, p)
            p.color = a(track, 50); c.drawCircle(cx, cy, r * 0.72f, p)
            when (mode) {
                1 -> {
                    // radar sweep
                    val ang = (t * 300f) % 360f
                    p.style = Paint.Style.FILL
                    p.shader = SweepGradient(cx, cy, intArrayOf(a(col, 0), a(col, 0), a(col, 130)), floatArrayOf(0f, 0.72f, 1f))
                    c.save(); c.rotate(ang, cx, cy); c.drawCircle(cx, cy, r * 0.88f, p); c.restore(); p.shader = null
                    // counter-rotating HUD arcs
                    p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
                    p.strokeWidth = r * 0.022f; p.color = a(col, 210)
                    arc(c, cx, cy, r * 0.80f, (t * 160f) % 360f, 58f); arc(c, cx, cy, r * 0.80f, (t * 160f + 180f) % 360f, 58f)
                    p.strokeWidth = r * 0.012f; p.color = a(col, 140)
                    arc(c, cx, cy, r * 0.76f, (-t * 110f) % 360f, 100f)
                    // ripples
                    for (k in 0..1) { val f = ((t * 0.6f) + k * 0.5f) % 1f; p.strokeWidth = r * 0.012f; p.color = a(col, (160 * (1 - f)).toInt()); c.drawCircle(cx, cy, r * (0.6f + 0.37f * f), p) }
                }
                2 -> {
                    p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
                    val br = 0.5f + 0.5f * Math.sin(t * 2.2).toFloat()
                    p.strokeWidth = r * 0.02f; p.color = a(good, 150 + (80 * br).toInt())
                    arc(c, cx, cy, r * 0.80f, (t * 45f) % 360f, 100f); arc(c, cx, cy, r * 0.80f, (t * 45f + 180f) % 360f, 100f)
                    p.strokeWidth = r * 0.008f; p.color = a(good, 90)
                    c.drawCircle(cx, cy, r * 0.80f, p)
                }
                else -> {
                    p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
                    p.strokeWidth = r * 0.014f; p.color = a(col, 110)
                    arc(c, cx, cy, r * 0.80f, -120f, 60f); arc(c, cx, cy, r * 0.80f, 60f, 60f)
                }
            }
            // search progress ring
            if (progress >= 0f && mode == 1) {
                p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = r * 0.03f
                p.color = a(track, 50); c.drawCircle(cx, cy, r * 0.97f, p)
                p.shader = SweepGradient(cx, cy, intArrayOf(a(col, 120), col, col), floatArrayOf(0f, 0.5f, 1f))
                c.save(); c.rotate(-90f, cx, cy); arc(c, cx, cy, r * 0.97f, 0f, 360f * progress.coerceIn(0.005f, 1f)); c.restore(); p.shader = null
            }
            if (mode != 0) postInvalidateOnAnimation()
        } catch (_: Throwable) {}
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
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        if (rtl) c.drawRoundRect(w - fw, 0f, w, h, h / 2, h / 2, p) else c.drawRoundRect(0f, 0f, fw, h, h / 2, h / 2, p)
        p.shader = null
        p.color = Color.argb(200, 255, 255, 255); val ex = if (rtl) w - fw + h / 2 else fw - h / 2
        c.drawCircle(ex, h / 2, h * 0.22f, p)
    }
}
