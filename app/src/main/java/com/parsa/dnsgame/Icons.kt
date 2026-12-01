package com.parsa.dnsgame

import android.graphics.*
import android.graphics.drawable.Drawable
import android.text.style.ReplacementSpan

/** Simple line icons drawn on a 24x24 grid, scaled to the bounds. */
class IconDrawable(private val kind: String, private val color: Int) : Drawable() {
    companion object {
        /** 12.7: when set (Main theme), icons drawn in [gradKey] get this indigo -> sky -> cyan gradient. */
        @JvmStatic var grad: IntArray? = null
        @JvmStatic var gradKey: Int = 0
    }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.6f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; this.color = this@IconDrawable.color }
    private val f = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; this.color = this@IconDrawable.color }

    override fun draw(c: Canvas) {
        val b = bounds; if (b.width() <= 0) return
        c.save()
        c.translate(b.left.toFloat(), b.top.toFloat()); c.scale(b.width() / 24f, b.height() / 24f)
        val g = grad
        if (g != null && color == gradKey) { val sh = LinearGradient(3f, 21f, 21f, 3f, g, null, Shader.TileMode.CLAMP); p.shader = sh; f.shader = sh } else { p.shader = null; f.shader = null }
        try { paint(c) } catch (_: Throwable) {}
        c.restore()
    }

    private fun path(vararg pts: Float, close: Boolean = false) = Path().apply {
        moveTo(pts[0], pts[1]); var i = 2; while (i + 1 < pts.size) { lineTo(pts[i], pts[i + 1]); i += 2 }; if (close) close()
    }
    private fun rr(c: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float, fill: Boolean = false) = c.drawRoundRect(RectF(l, t, r, b), rad, rad, if (fill) f else p)

    private fun paint(c: Canvas) {
        when (kind) {
            "globe" -> { c.drawCircle(12f, 12f, 9f, p); c.drawOval(RectF(8f, 3f, 16f, 21f), p); c.drawLine(3f, 12f, 21f, 12f, p); c.drawLine(5f, 7.5f, 19f, 7.5f, p); c.drawLine(5f, 16.5f, 19f, 16.5f, p) }
            "lock" -> { rr(c, 5f, 11f, 19f, 21f, 2.5f); c.drawArc(RectF(8f, 4f, 16f, 12f), 180f, 180f, false, p); c.drawLine(8f, 8f, 8f, 11f, p); c.drawLine(16f, 8f, 16f, 11f, p); c.drawCircle(12f, 16f, 1.4f, f) }
            "shield" -> { c.drawPath(Path().apply { moveTo(12f, 3f); lineTo(19f, 6f); lineTo(19f, 11f); cubicTo(19f, 15.5f, 16f, 19f, 12f, 21f); cubicTo(8f, 19f, 5f, 15.5f, 5f, 11f); lineTo(5f, 6f); close() }, p)
                c.drawPath(path(9f, 12f, 11f, 14f, 15f, 10f), p) }
            "gear" -> { c.drawCircle(12f, 12f, 3f, p); c.drawCircle(12f, 12f, 6.8f, p)
                val q = Paint(p).apply { strokeWidth = 3.2f; strokeCap = Paint.Cap.BUTT }
                for (k in 0 until 8) { val a = Math.toRadians(k * 45.0); c.drawLine(12f + 6.8f * Math.cos(a).toFloat(), 12f + 6.8f * Math.sin(a).toFloat(), 12f + 9.6f * Math.cos(a).toFloat(), 12f + 9.6f * Math.sin(a).toFloat(), q) } }
            "refresh" -> { c.drawArc(RectF(4.5f, 4.5f, 19.5f, 19.5f), -50f, 290f, false, p); c.drawPath(path(14.5f, 2.5f, 19.8f, 5.2f, 15.5f, 9.3f, close = true), f) }
            "play" -> { val q = path(8f, 5f, 19f, 12f, 8f, 19f, close = true); c.drawPath(q, f); c.drawPath(q, p) }
            "stop" -> rr(c, 6f, 6f, 18f, 18f, 2.5f, true)
            "flask" -> { c.drawLine(8.5f, 3f, 15.5f, 3f, p); c.drawPath(path(10f, 3f, 10f, 9f, 4.8f, 18.5f, 5.5f, 21f, 18.5f, 21f, 19.2f, 18.5f, 14f, 9f, 14f, 3f), p); c.drawLine(7f, 15f, 17f, 15f, p) }
            "clip" -> { rr(c, 5.5f, 4.5f, 18.5f, 21f, 2f); rr(c, 9f, 2.5f, 15f, 6.5f, 1.2f); c.drawLine(9f, 11f, 15f, 11f, p); c.drawLine(9f, 15f, 13.5f, 15f, p) }
            "camera" -> { rr(c, 3f, 7f, 21f, 19.5f, 2.5f); c.drawPath(path(8f, 7f, 9.5f, 4.5f, 14.5f, 4.5f, 16f, 7f), p); c.drawCircle(12f, 13f, 3.5f, p) }
            "image" -> { rr(c, 3f, 4.5f, 21f, 19.5f, 2.5f); c.drawCircle(8.5f, 9.5f, 1.8f, f); c.drawPath(path(3.5f, 17.5f, 9f, 12f, 13f, 15.5f, 15.5f, 13f, 20.5f, 17.5f), p) }
            "file" -> { c.drawPath(path(6f, 3f, 14f, 3f, 19f, 8f, 19f, 21f, 6f, 21f, close = true), p); c.drawPath(path(14f, 3f, 14f, 8f, 19f, 8f), p) }
            "check" -> c.drawPath(path(5f, 12.5f, 10f, 17.5f, 19f, 7f), Paint(p).apply { strokeWidth = 2.6f })
            "close" -> { c.drawLine(6f, 6f, 18f, 18f, p); c.drawLine(18f, 6f, 6f, 18f, p) }
            "link" -> { c.save(); c.rotate(-45f, 12f, 12f); rr(c, 2.5f, 8.5f, 13f, 15.5f, 3.5f); rr(c, 11f, 8.5f, 21.5f, 15.5f, 3.5f); c.restore() }
            "bolt" -> { val q = path(13f, 2f, 5f, 13.5f, 11f, 13.5f, 10f, 22f, 19f, 10f, 13f, 10f, close = true); c.drawPath(q, f) }
            "download" -> { c.drawLine(12f, 4f, 12f, 15f, p); c.drawPath(path(7f, 10f, 12f, 15f, 17f, 10f), p); c.drawLine(5f, 20f, 19f, 20f, p) }
            "upload" -> { c.drawLine(12f, 15f, 12f, 4f, p); c.drawPath(path(7f, 9f, 12f, 4f, 17f, 9f), p); c.drawLine(5f, 20f, 19f, 20f, p) }
            "bookmark" -> { c.drawPath(path(6.5f, 3.5f, 17.5f, 3.5f, 17.5f, 20.5f, 12f, 15.5f, 6.5f, 20.5f, close = true), p) }
            "bookmarkf" -> { val q = path(6.5f, 3.5f, 17.5f, 3.5f, 17.5f, 20.5f, 12f, 15.5f, 6.5f, 20.5f, close = true); c.drawPath(q, f); c.drawPath(q, p) }
            "info" -> { c.drawCircle(12f, 12f, 9f, p); c.drawLine(12f, 11f, 12f, 16.5f, p); c.drawCircle(12f, 7.6f, 1.3f, f) }
            "palette" -> { c.drawCircle(12f, 12f, 9f, p); c.drawCircle(8.5f, 9f, 1.5f, f); c.drawCircle(13f, 7.5f, 1.5f, f); c.drawCircle(16.5f, 11f, 1.5f, f); c.drawCircle(9f, 14.5f, 1.5f, f) }
            "apps" -> { rr(c, 4f, 4f, 10.5f, 10.5f, 1.8f); rr(c, 13.5f, 4f, 20f, 10.5f, 1.8f); rr(c, 4f, 13.5f, 10.5f, 20f, 1.8f); rr(c, 13.5f, 13.5f, 20f, 20f, 1.8f) }
            "chart" -> { c.drawLine(4f, 20f, 20f, 20f, p); rr(c, 5.5f, 12f, 8.5f, 18f, 1f, true); rr(c, 10.5f, 7f, 13.5f, 18f, 1f, true); rr(c, 15.5f, 10f, 18.5f, 18f, 1f, true) }
            "disk" -> { rr(c, 4f, 4f, 20f, 20f, 2.5f); c.drawPath(path(8f, 4f, 8f, 9f, 15f, 9f, 15f, 4f), p); rr(c, 7.5f, 13f, 16.5f, 20f, 1f) }
            "moon" -> { val a = Path().apply { addCircle(12f, 12f, 8.5f, Path.Direction.CW) }; val b2 = Path().apply { addCircle(17f, 7.5f, 7f, Path.Direction.CW) }; a.op(b2, Path.Op.DIFFERENCE); c.drawPath(a, f) }
            "timer" -> { c.drawCircle(12f, 13.5f, 7.5f, p); c.drawLine(12f, 13.5f, 12f, 9.5f, p); c.drawLine(10f, 3f, 14f, 3f, p); c.drawLine(18.5f, 6.5f, 19.8f, 5.2f, p) }
            "speed" -> { c.drawArc(RectF(3f, 5f, 21f, 23f), 180f, 180f, false, p); c.drawLine(12f, 14f, 16.5f, 9f, p); c.drawCircle(12f, 14f, 1.6f, f) }
            "swap" -> { c.drawPath(path(4f, 8f, 18f, 8f), p); c.drawPath(path(14f, 4f, 18f, 8f, 14f, 12f), p); c.drawPath(path(20f, 16f, 6f, 16f), p); c.drawPath(path(10f, 12f, 6f, 16f, 10f, 20f), p) }
            // 14.0: WireGuard: a curled serpent/dragon head inside a ring (own simple drawing)
            "wg" -> { c.drawCircle(12f, 12f, 9.8f, Paint(p).apply { strokeWidth = 1.8f })
                val head = Path().apply { moveTo(10.2f, 9.4f); cubicTo(11.6f, 6.0f, 16.6f, 5.6f, 19.0f, 8.8f); lineTo(16.2f, 10.3f); lineTo(18.4f, 11.9f)
                    cubicTo(15.6f, 13.6f, 12.4f, 13.2f, 10.6f, 11.8f); close() }
                head.op(Path().apply { addCircle(14.3f, 8.7f, 0.95f, Path.Direction.CW) }, Path.Op.DIFFERENCE)
                c.drawPath(head, f)
                c.drawPath(Path().apply { moveTo(11.2f, 11.0f); cubicTo(7.0f, 10.8f, 5.0f, 14.8f, 8.4f, 16.6f); cubicTo(11.2f, 18.0f, 13.6f, 15.2f, 16.8f, 16.4f) }, Paint(p).apply { strokeWidth = 2.4f }) }
            // 14.0: DNS: a globe on top of a little network (three linked nodes)
            "dns" -> { val q = Paint(p).apply { strokeWidth = 2.0f }
                c.drawCircle(12f, 9.5f, 6.8f, q); c.drawOval(RectF(9.2f, 2.7f, 14.8f, 16.3f), q); c.drawLine(5.2f, 9.5f, 18.8f, 9.5f, q)
                c.drawLine(12f, 16.3f, 12f, 20f, q); c.drawLine(4.5f, 20f, 19.5f, 20f, q)
                c.drawCircle(4.5f, 20f, 1.9f, f); c.drawCircle(12f, 20f, 1.9f, f); c.drawCircle(19.5f, 20f, 1.9f, f) }
            // 14.0: Config: a shield with a key inside
            "cfg" -> { c.drawPath(Path().apply { moveTo(12f, 2.8f); lineTo(19.2f, 5.8f); lineTo(19.2f, 11f); cubicTo(19.2f, 15.6f, 16f, 19.2f, 12f, 21.2f); cubicTo(8f, 19.2f, 4.8f, 15.6f, 4.8f, 11f); lineTo(4.8f, 5.8f); close() }, p)
                val q = Paint(p).apply { strokeWidth = 2.0f }
                c.drawCircle(12f, 9.6f, 2.3f, q); c.drawLine(12f, 11.9f, 12f, 16.6f, q); c.drawLine(12f, 14.2f, 14.1f, 14.2f, q); c.drawLine(12f, 16.4f, 13.6f, 16.4f, q) }
            "power" -> { c.drawArc(RectF(4.5f, 4.5f, 19.5f, 19.5f), -60f, 300f, false, p); c.drawLine(12f, 3f, 12f, 11f, p) }
            else -> c.drawCircle(12f, 12f, 4f, f)
        }
    }

    override fun setAlpha(alpha: Int) { p.alpha = alpha; f.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { p.colorFilter = cf; f.colorFilter = cf }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
    override fun getIntrinsicWidth() = 48
    override fun getIntrinsicHeight() = 48
}

/** Draws an icon inline, vertically centered on the text line. */
class IconSpan(private val d: Drawable, private val sizePx: Int) : ReplacementSpan() {
    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int = sizePx
    override fun draw(c: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val fm = paint.fontMetricsInt
        val mid = y + (fm.ascent + fm.descent) / 2f
        c.save(); c.translate(x, mid - sizePx / 2f)
        d.setBounds(0, 0, sizePx, sizePx); d.draw(c)
        c.restore()
    }
}
