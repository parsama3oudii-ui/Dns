package com.parsa.dnsgame

import android.content.Context
import android.graphics.*
import android.view.View

/**
 * 12.4: speedometer-style dial behind the big power button (same look as the speed test gauge).
 * mode 0 idle, 1 searching, 2 connected. [progress] 0..1 fills the arc while searching.
 */
class RadarView(ctx: Context) : View(ctx) {
    var mode = 0; set(v) { field = v; invalidate() }
    var color = Color.parseColor("#22D3EE")
    var acL = Color.parseColor("#67E8F9")
    var acD = Color.parseColor("#0E7490")
    var good = Color.GREEN
    var track = Color.GRAY
    var fg = Color.WHITE
    var dark = true
    var tf: Typeface? = null
    var progress = -1f; set(v) { if (field != v) { field = v; invalidate() } }
    var target: View? = null
    private var shown = 0f
    private var vel = 0f
    private var lastFrame = 0L
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val t0 = System.currentTimeMillis()
    private val rf = RectF()
    init { setLayerType(LAYER_TYPE_SOFTWARE, null) }
    private fun a(c0: Int, al: Int) = Color.argb(al.coerceIn(0, 255), Color.red(c0), Color.green(c0), Color.blue(c0))
    override fun onDraw(c: Canvas) {
        try {
            val cx = width / 2f; val cy = height / 2f; val r = minOf(cx, cy) * 0.80f
            if (r <= 0) return
            val now = System.currentTimeMillis()
            val t = (now - t0) / 1000f
            val dt = if (lastFrame == 0L) 0.016f else ((now - lastFrame) / 1000f).coerceIn(0.001f, 0.05f); lastFrame = now
            val goal = when (mode) { 2 -> 1f; 1 -> if (progress >= 0f) progress.coerceIn(0f, 1f) else 0f; else -> 0f }
            // spring toward the goal, like the speed gauge needle
            val k = 60f; val damp = 2f * Math.sqrt(k.toDouble()).toFloat()
            vel += (k * (goal - shown) - damp * vel) * dt
            shown = (shown + vel * dt).coerceIn(0f, 1f)
            if (Math.abs(goal - shown) < 0.001f && Math.abs(vel) < 0.001f) { shown = goal; vel = 0f }
            val f = shown
            val main = if (mode == 2) good else color
            val sw = r * 0.12f
            val start = 135f; val sweep = 270f
            val oval = RectF(cx - r, cy - r, cx + r, cy + r)
            p.reset(); p.isAntiAlias = true
            // halo
            p.style = Paint.Style.FILL
            val br = if (mode == 0) 0f else 0.5f + 0.5f * Math.sin(t * 2.4).toFloat()
            p.shader = RadialGradient(cx, cy, r * 1.25f, intArrayOf(a(main, (if (mode == 0) (if (dark) 34 else 22) else (if (dark) 60 else 40)) + (20 * br).toInt()), a(main, 0)), floatArrayOf(0.5f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, r * 1.25f, p); p.shader = null
            // track + thin outer ring
            p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = sw; p.color = a(track, if (dark) 90 else 70)
            c.drawArc(oval, start, sweep, false, p)
            p.strokeWidth = sw * 0.12f; p.color = a(track, 60); p.strokeCap = Paint.Cap.BUTT
            val oo = r + sw * 0.75f
            rf.set(cx - oo, cy - oo, cx + oo, cy + oo); c.drawArc(rf, start, sweep, false, p)
            // ticks: 5 majors (0..100%), 4 minors between
            val segs = 4; val sub = 5
            val tickOut = r - sw * 0.85f
            for (kk in 0..segs * sub) {
                val ff = kk / (segs * sub).toFloat()
                val ang = Math.toRadians((start + sweep * ff).toDouble())
                val major = kk % sub == 0
                val len = if (major) sw * 0.62f else sw * 0.30f
                val rin = tickOut - len
                p.strokeWidth = if (major) r * 0.018f else r * 0.009f; p.strokeCap = Paint.Cap.ROUND
                val litT = ff <= f + 0.0005f && f > 0f
                p.color = if (litT) a(if (major) fg else main, if (major) 240 else 200) else a(track, if (major) 170 else 100)
                val ca = Math.cos(ang).toFloat(); val sa = Math.sin(ang).toFloat()
                c.drawLine(cx + rin * ca, cy + rin * sa, cx + tickOut * ca, cy + tickOut * sa, p)
            }
            // value arc: glow + gradient + gloss + tip
            if (f > 0.002f) {
                val cols = if (mode == 2) intArrayOf(a(good, 255), good, good, good) else intArrayOf(acD, color, acL, acL)
                val sg = SweepGradient(cx, cy, cols, floatArrayOf(0f, 0.38f, 0.75f, 1f))
                val m = Matrix(); m.postRotate(start - 4f, cx, cy); sg.setLocalMatrix(m)
                p.strokeCap = Paint.Cap.ROUND
                try { p.maskFilter = BlurMaskFilter(sw * 0.9f, BlurMaskFilter.Blur.NORMAL) } catch (_: Throwable) {}
                p.shader = sg; p.alpha = 200; p.strokeWidth = sw * 1.35f
                c.drawArc(oval, start, sweep * f, false, p)
                p.maskFilter = null; p.alpha = 255
                p.strokeWidth = sw; c.drawArc(oval, start, sweep * f, false, p); p.shader = null
                p.strokeWidth = sw * 0.22f; p.color = Color.argb(70, 255, 255, 255)
                val hi = r + sw * 0.22f
                rf.set(cx - hi, cy - hi, cx + hi, cy + hi); c.drawArc(rf, start, sweep * f, false, p)
                val ta = Math.toRadians((start + sweep * f).toDouble())
                p.style = Paint.Style.FILL
                p.color = a(main, 120); c.drawCircle(cx + r * Math.cos(ta).toFloat(), cy + r * Math.sin(ta).toFloat(), sw * 0.62f, p)
                p.color = Color.WHITE; c.drawCircle(cx + r * Math.cos(ta).toFloat(), cy + r * Math.sin(ta).toFloat(), sw * 0.30f, p)
                p.style = Paint.Style.STROKE
            }
            // scanning arcs while searching (inside the ticks)
            if (mode == 1) {
                val sa = (t * 240f) % 360f
                p.strokeWidth = r * 0.016f; p.color = a(main, 160); p.strokeCap = Paint.Cap.ROUND
                val rr = r * 0.66f
                rf.set(cx - rr, cy - rr, cx + rr, cy + rr)
                c.drawArc(rf, sa, 70f, false, p); c.drawArc(rf, sa + 180f, 70f, false, p)
            }
            // percent label in the gap at the bottom
            val lab = when (mode) { 1 -> if (progress >= 0f) "${(f * 100).toInt()}%" else ""; 2 -> "ON"; else -> "OFF" }
            if (lab.isNotEmpty()) {
                p.style = Paint.Style.FILL; p.typeface = tf; p.textSize = r * 0.13f; p.letterSpacing = 0.15f
                p.color = if (mode == 0) a(fg, 150) else main
                p.setShadowLayer(r * 0.05f, 0f, 0f, a(main, if (mode == 0) 0 else 200))
                c.drawText(lab, cx - p.measureText(lab) / 2, cy + r * 0.98f, p)
                p.clearShadowLayer(); p.letterSpacing = 0f
            }
            if (mode != 0 || Math.abs(goal - shown) > 0.001f || Math.abs(vel) > 0.001f) postInvalidateOnAnimation() else lastFrame = 0L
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
