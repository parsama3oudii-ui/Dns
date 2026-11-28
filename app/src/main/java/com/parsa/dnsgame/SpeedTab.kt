package com.parsa.dnsgame

import android.content.Context
import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.view.View
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Cloudflare speed test engine (ping + jitter, multi-stream download, multi-stream upload).
 * Goes through the local socks proxy when a proxy VPN (WireGuard / config) is on,
 * since this app is excluded from its own VPN (same logic the old SpeedTest used).
 */
class SpeedEngine(private val l: Listener) {
    interface Listener {
        fun onPhase(phase: Int)                       // 0 ping, 1 download, 2 upload
        fun onPing(ms: Double, jitter: Double, done: Boolean)
        fun onSample(phase: Int, mbps: Double, tSec: Double)
        fun onDone(ping: Double, jitter: Double, down: Double, up: Double, viaProxy: Boolean)
        fun onError(msg: String)
    }
    private val ui = Handler(Looper.getMainLooper())
    private val cancelled = AtomicBoolean(false)
    private val conns = Collections.synchronizedSet(HashSet<HttpURLConnection>())
    private var viaProxy = false
    val isCancelled get() = cancelled.get()

    companion object {
        const val DOWN_URL = "https://speed.cloudflare.com/__down?bytes=50000000"
        const val PROBE_URL = "https://speed.cloudflare.com/__down?bytes=2000000"
        const val SMALL_DOWN_URL = "https://speed.cloudflare.com/__down?bytes=10000000"
        const val UP_URL = "https://speed.cloudflare.com/__up"
        const val PING_URL = "https://speed.cloudflare.com/__down?bytes=0"
        const val UP_SIZE = 12 * 1024 * 1024
        fun proxy(): Proxy = if (ProxyVpnService.active != null && ProxyVpnService.ready) Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", 10808)) else Proxy.NO_PROXY
        /** Random upload payload, generated once per process. */
        @Volatile private var payload: ByteArray? = null
        fun payload(): ByteArray = payload ?: ByteArray(UP_SIZE).also { java.util.Random().nextBytes(it); payload = it }

        /** Robust throughput: drop the slowest 25% and the fastest 5% of 1 s windows, average the rest. */
        fun robust(ws: List<Double>): Double {
            if (ws.isEmpty()) return -1.0
            val s = ws.sorted()
            if (s.size < 4) return s.average()
            val lo = (s.size * 0.25).toInt(); val hi = s.size - (s.size * 0.05).toInt().coerceAtLeast(if (s.size >= 10) 1 else 0)
            val mid = s.subList(lo, maxOf(lo + 1, hi))
            return mid.average()
        }
        fun median(xs: List<Double>): Double { val s = xs.sorted(); val n = s.size; return if (n == 0) 0.0 else if (n % 2 == 1) s[n / 2] else (s[n / 2 - 1] + s[n / 2]) / 2 }
    }

    private fun post(r: () -> Unit) { if (!cancelled.get()) ui.post { if (!cancelled.get()) try { r() } catch (_: Throwable) {} } }

    fun cancel() {
        cancelled.set(true)
        try { synchronized(conns) { conns.toList() }.forEach { try { it.disconnect() } catch (_: Throwable) {} } } catch (_: Throwable) {}
    }

    private fun open(url: String, px: Proxy): HttpURLConnection {
        val c = URL(url).openConnection(px) as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 10000; c.useCaches = false
        c.setRequestProperty("User-Agent", "Mozilla/5.0"); c.setRequestProperty("Cache-Control", "no-cache")
        conns.add(c); return c
    }

    fun start() {
        Thread {
            try {
                val px = proxy(); viaProxy = px != Proxy.NO_PROXY
                // ---- ping / jitter: ~20 requests on one kept-alive connection, first 2 are warm-up ----
                post { l.onPhase(0) }
                val xs = ArrayList<Double>()
                var fails = 0
                for (k in 0 until 22) {
                    if (cancelled.get()) return@Thread
                    try {
                        val c = open(PING_URL + "&r=" + System.nanoTime(), px)
                        c.setRequestProperty("Connection", "keep-alive")
                        val t0 = System.nanoTime()
                        c.responseCode; c.inputStream.use { it.readBytes() }   // fully read, no disconnect -> socket returns to the keep-alive pool
                        val ms = (System.nanoTime() - t0) / 1e6
                        conns.remove(c)
                        if (k >= 2) { xs.add(ms)
                            val med = median(xs); val jit = if (xs.size < 2) 0.0 else xs.zipWithNext { a, b -> Math.abs(a - b) }.average()
                            post { l.onPing(med, jit, false) } }
                    } catch (_: Throwable) { fails++; if (fails >= 6) break }
                    try { Thread.sleep(40) } catch (_: Throwable) {}
                }
                if (cancelled.get()) return@Thread
                if (xs.isEmpty()) { post { l.onError(T("سرور تست در دسترس نیست", "Test server unreachable", "测速服务器不可达")) }; return@Thread }
                val ping = median(xs)
                val jitter = if (xs.size < 2) 0.0 else xs.zipWithNext { a, b -> Math.abs(a - b) }.average()
                post { l.onPing(ping, jitter, true) }
                // ---- download: short probe, then adaptive parallel streams ----
                post { l.onPhase(1) }
                val probe = probe(px)
                if (cancelled.get()) return@Thread
                val slow = probe in 0.0..3.0
                val down = transfer(px, true, if (slow) 3 else 6, 10_000, 2_000, if (slow) SMALL_DOWN_URL else DOWN_URL)
                if (cancelled.get()) return@Thread
                // ---- upload ----
                post { l.onPhase(2) }
                val up = transfer(px, false, 4, 8_000, 1_500, UP_URL)
                if (cancelled.get()) return@Thread
                post { l.onDone(ping, jitter, down, up, viaProxy) }
            } catch (t: Throwable) {
                post { l.onError(T("خطا در تست سرعت", "Speed test error", "测速出错")) }
            }
        }.apply { isDaemon = true }.start()
    }

    /** One short download (2 MB, max ~3 s) to estimate the line; returns Mbps or -1. */
    private fun probe(px: Proxy): Double {
        var c: HttpURLConnection? = null
        return try {
            c = open(PROBE_URL + "&r=" + System.nanoTime(), px)
            val buf = ByteArray(65536); var n = 0L
            val t0 = System.nanoTime(); val end = t0 + 3_000_000_000L
            c.inputStream.use { ins -> while (!cancelled.get() && System.nanoTime() < end) { val r = ins.read(buf); if (r < 0) break; n += r } }
            val dt = (System.nanoTime() - t0) / 1e9
            if (n <= 0 || dt <= 0) -1.0 else n * 8 / dt / 1e6
        } catch (_: Throwable) { -1.0 } finally { try { c?.disconnect() } catch (_: Throwable) {}; if (c != null) conns.remove(c) }
    }

    /** Output stream that counts the bytes actually handed to the socket (after each flush). */
    private class CountingOut(private val o: java.io.OutputStream, private val ctr: AtomicLong) : java.io.OutputStream() {
        override fun write(b: Int) { o.write(b); ctr.incrementAndGet() }
        override fun write(b: ByteArray, off: Int, len: Int) { o.write(b, off, len); o.flush(); ctr.addAndGet(len.toLong()) }
        override fun flush() = o.flush()
        override fun close() = o.close()
    }

    /**
     * Runs [streams] parallel streams for [ms] milliseconds, reporting live Mbps.
     * Ignores the first [warmMs] (TCP slow start); final value = robust average of 1 s windows. Returns Mbps or -1.
     */
    private fun transfer(px: Proxy, download: Boolean, streams: Int, ms: Long, warmMs: Long, url: String): Double {
        val bytes = AtomicLong(0)
        val t0 = System.nanoTime()
        val deadline = t0 + ms * 1_000_000L
        val stop = AtomicBoolean(false)
        val data = if (download) null else try { payload() } catch (_: Throwable) { ByteArray(4 * 1024 * 1024) }
        val workers = (0 until streams).map { idx ->
            Thread {
                val buf = ByteArray(65536)
                while (!stop.get() && !cancelled.get() && System.nanoTime() < deadline) {
                    var c: HttpURLConnection? = null
                    try {
                        if (download) {
                            c = open(url + "&r=" + System.nanoTime() + idx, px)
                            c.inputStream.use { ins -> while (true) {
                                if (stop.get() || cancelled.get() || System.nanoTime() >= deadline) break
                                val n = ins.read(buf); if (n < 0) break; bytes.addAndGet(n.toLong()) } }
                        } else {
                            val d = data!!; val size = d.size
                            c = open(url + "?r=" + System.nanoTime() + idx, px)
                            c.doOutput = true; c.requestMethod = "POST"
                            c.setRequestProperty("Content-Type", "application/octet-stream"); c.setFixedLengthStreamingMode(size)
                            var aborted = false
                            CountingOut(c.outputStream, bytes).use { o -> var off = 0; while (off < size) {
                                if (stop.get() || cancelled.get() || System.nanoTime() >= deadline) { aborted = true; break }
                                val n = minOf(size - off, 65536); o.write(d, off, n); off += n } }
                            if (!aborted) { c.responseCode; try { c.inputStream.use { it.readBytes() } } catch (_: Throwable) {} }
                        }
                    } catch (_: Throwable) {
                        try { Thread.sleep(150) } catch (_: Throwable) {}
                    } finally { try { c?.disconnect() } catch (_: Throwable) {}; if (c != null) conns.remove(c) }
                }
            }.apply { isDaemon = true; start() }
        }
        // sampler every 125 ms; live value + 1 s windows after warm-up
        val hist = ArrayList<Pair<Long, Long>>()
        val windows = ArrayList<Double>()
        val warm = t0 + warmMs * 1_000_000L
        var lastWinEnd = -1
        while (!cancelled.get()) {
            val now = System.nanoTime(); val b = bytes.get()
            hist.add(now to b)
            // live: last ~1 s
            var j = hist.size - 1; while (j > 0 && now - hist[j - 1].first <= 1_000_000_000L) j--
            val f = hist[maxOf(0, j - 1)]
            val dt = (now - f.first) / 1e9
            val mbps = if (dt > 0.05) (b - f.second) * 8 / dt / 1e6 else 0.0
            // sliding 1 s windows ending at each sample after warm-up (step = sample interval)
            if (now >= warm + 1_000_000_000L && hist.size - 1 > lastWinEnd) {
                var k = hist.size - 1; while (k > 0 && now - hist[k - 1].first <= 1_000_000_000L) k--
                val s = hist[maxOf(0, k - 1)]
                if (s.first >= warm - 150_000_000L) { val wdt = (now - s.first) / 1e9; if (wdt > 0.5) windows.add((b - s.second) * 8 / wdt / 1e6) }
                lastWinEnd = hist.size - 1
            }
            val ph = if (download) 1 else 2
            val ts = (now - t0) / 1e9
            post { l.onSample(ph, mbps, ts) }
            if (now >= deadline) break
            try { Thread.sleep(125) } catch (_: Throwable) {}
        }
        stop.set(true)
        // unblock any stream stuck in read()/write(), then let the workers finish
        try { synchronized(conns) { conns.toList() }.forEach { try { it.disconnect() } catch (_: Throwable) {} } } catch (_: Throwable) {}
        workers.forEach { try { it.join(1500) } catch (_: Throwable) {} }
        if (cancelled.get()) return -1.0
        val total = bytes.get()
        if (total <= 0) return -1.0
        if (windows.size >= 2) return robust(windows)
        // fallback: plain average after warm-up (or over the whole run)
        val wi = hist.indexOfFirst { it.first >= warm }
        val end = hist.last()
        return if (wi >= 0 && end.first - hist[wi].first > 500_000_000L) (end.second - hist[wi].second) * 8 / ((end.first - hist[wi].first) / 1e9) / 1e6
        else total * 8 / ((end.first - t0) / 1e9) / 1e6
    }
}

/**
 * Pro speedometer: non-linear scale (0 5 10 25 50 100 250 500) with major/minor ticks and numeric labels,
 * thick gradient arc with glow in the accent palette, spring-interpolated needle, big center number + unit + phase label.
 */
class SpeedGauge(ctx: Context, private val acD: Int, private val r1: Int, private val acL: Int, private val track: Int,
                 private val fg: Int, private val grey: Int, private val tf: Typeface?, private val num: Typeface? = tf, private val dark: Boolean = true) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val marks = floatArrayOf(0f, 5f, 10f, 25f, 50f, 100f, 250f, 500f)
    /** target value on the scale (Mbps, or ms during ping) */
    @Volatile var target = 0f
    var shown = 0f; private set
    private var vel = 0f
    var number = ""        // overrides the middle number when set (e.g. ping ms)
    var unit = "Mbps"
    var caption = ""       // phase label: PING / DOWNLOAD / UPLOAD / READY
    var upload = false     // upload phase draws in the light accent
    var active = false; set(v) { field = v; invalidate() }
    private val t0 = System.currentTimeMillis()
    private var lastFrame = 0L
    private val arcPath = Path()

    init { try { setLayerType(LAYER_TYPE_SOFTWARE, null) } catch (_: Throwable) {} } // needed for blur glow + shadow layers

    private fun frac(v: Float): Float {
        if (v <= 0f) return 0f
        for (i in 1 until marks.size) if (v <= marks[i]) {
            val a = marks[i - 1]; val b = marks[i]
            return ((i - 1) + (v - a) / (b - a)) / (marks.size - 1)
        }
        return 1f
    }
    private fun a(c: Int, al: Int) = Color.argb(al.coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))
    private fun lbl(v: Float) = v.toInt().toString()

    override fun onDraw(c: Canvas) {
        try {
            val w = width.toFloat(); val h = height.toFloat(); if (w <= 0 || h <= 0) return
            val now = System.currentTimeMillis()
            val dt = if (lastFrame == 0L) 0.016f else ((now - lastFrame) / 1000f).coerceIn(0.001f, 0.05f)
            lastFrame = now
            // critically-damped spring toward the target, in scale space (so jumps feel even across the non-linear scale)
            val ft = frac(target); var fs = frac(shown)
            val k = 70f; val damp = 2f * Math.sqrt(k.toDouble()).toFloat()
            vel += (k * (ft - fs) - damp * vel) * dt
            fs = (fs + vel * dt).coerceIn(0f, 1f)
            if (Math.abs(ft - fs) < 0.0005f && Math.abs(vel) < 0.001f) { fs = ft; vel = 0f }
            // back to value space
            run { val seg = fs * (marks.size - 1); val i = seg.toInt().coerceIn(0, marks.size - 2); val r = seg - i; shown = marks[i] + (marks[i + 1] - marks[i]) * r }
            if (fs == ft) shown = target
            val f = fs
            val main = if (upload) acL else r1
            val cx = w / 2f; val cy = h * 0.53f
            val r = minOf(w * 0.40f, h * 0.44f)
            val sw = r * 0.13f
            val start = 135f; val sweep = 270f
            val t = (now - t0) / 1000f
            val oval = RectF(cx - r, cy - r, cx + r, cy + r)
            // soft halo behind the dial
            p.reset(); p.isAntiAlias = true
            p.style = Paint.Style.FILL
            p.shader = RadialGradient(cx, cy, r * 1.3f, intArrayOf(a(main, if (active) (if (dark) 60 else 40) else (if (dark) 34 else 22)), a(main, 0)), floatArrayOf(0.5f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, r * 1.3f, p); p.shader = null
            // inner disc
            p.shader = RadialGradient(cx, cy, r * 0.78f, intArrayOf(a(main, if (dark) 26 else 14), a(main, 0)), null, Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, r * 0.78f, p); p.shader = null
            // track
            p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = sw; p.color = a(track, if (dark) 255 else 200)
            c.drawArc(oval, start, sweep, false, p)
            p.strokeWidth = sw * 0.12f; p.color = a(grey, 50); p.strokeCap = Paint.Cap.BUTT
            val oo = r + sw * 0.75f
            c.drawArc(RectF(cx - oo, cy - oo, cx + oo, cy + oo), start, sweep, false, p)
            // ticks: majors at the scale marks, 4 minors between
            val segs = marks.size - 1; val sub = 5
            val tickOut = r - sw * 0.85f
            for (kk in 0..segs * sub) {
                val ff = kk / (segs * sub).toFloat()
                val ang = Math.toRadians((start + sweep * ff).toDouble())
                val major = kk % sub == 0
                val len = if (major) sw * 0.62f else sw * 0.30f
                val rin = tickOut - len
                p.strokeWidth = if (major) r * 0.016f else r * 0.008f
                p.strokeCap = Paint.Cap.ROUND
                p.color = if (ff <= f + 0.0005f && f > 0f) a(if (major) fg else main, if (major) 240 else 200) else a(grey, if (major) 190 else 110)
                val ca = Math.cos(ang).toFloat(); val sa = Math.sin(ang).toFloat()
                c.drawLine(cx + rin * ca, cy + rin * sa, cx + tickOut * ca, cy + tickOut * sa, p)
                if (major) {
                    val lab = lbl(marks[kk / sub])
                    p.style = Paint.Style.FILL; p.typeface = num; p.textSize = r * 0.105f
                    p.color = if (ff <= f + 0.0005f && f > 0f) a(fg, 245) else a(grey, 230)
                    val rl = rin - r * 0.11f
                    val fm = p.fontMetrics
                    c.drawText(lab, cx + rl * ca - p.measureText(lab) / 2, cy + rl * sa - (fm.ascent + fm.descent) / 2, p)
                    p.style = Paint.Style.STROKE
                }
            }
            // value arc: glow (blurred) + gradient stroke
            if (f > 0.001f) {
                val cols = if (upload) intArrayOf(r1, acL, acL, acL) else intArrayOf(acD, r1, acL, acL)
                val sg = SweepGradient(cx, cy, cols, floatArrayOf(0f, 0.38f, 0.75f, 1f))
                val m = Matrix(); m.postRotate(start - 4f, cx, cy); sg.setLocalMatrix(m)
                p.strokeCap = Paint.Cap.ROUND
                try { p.maskFilter = BlurMaskFilter(sw * 0.9f, BlurMaskFilter.Blur.NORMAL) } catch (_: Throwable) {}
                p.shader = sg; p.alpha = 200; p.strokeWidth = sw * 1.35f
                c.drawArc(oval, start, sweep * f, false, p)
                p.maskFilter = null; p.alpha = 255
                p.strokeWidth = sw; c.drawArc(oval, start, sweep * f, false, p); p.shader = null
                // glossy highlight along the arc
                p.strokeWidth = sw * 0.22f; p.color = Color.argb(70, 255, 255, 255)
                val hi = r + sw * 0.22f
                c.drawArc(RectF(cx - hi, cy - hi, cx + hi, cy + hi), start, sweep * f, false, p)
                // bright tip
                val ta = Math.toRadians((start + sweep * f).toDouble())
                p.style = Paint.Style.FILL
                p.color = a(main, 120); c.drawCircle(cx + r * Math.cos(ta).toFloat(), cy + r * Math.sin(ta).toFloat(), sw * 0.62f, p)
                p.color = Color.WHITE; c.drawCircle(cx + r * Math.cos(ta).toFloat(), cy + r * Math.sin(ta).toFloat(), sw * 0.30f, p)
                p.style = Paint.Style.STROKE
            }
            // scanning arc while waiting for the first value
            if (active && target <= 0f) {
                val sa = (t * 240f) % 360f
                p.strokeWidth = r * 0.014f; p.color = a(main, 150); p.strokeCap = Paint.Cap.ROUND
                val rr = r * 0.66f
                c.drawArc(RectF(cx - rr, cy - rr, cx + rr, cy + rr), sa, 70f, false, p)
                c.drawArc(RectF(cx - rr, cy - rr, cx + rr, cy + rr), sa + 180f, 70f, false, p)
            }
            // needle: tapered, with glow and a hub
            val na = Math.toRadians((start + sweep * f).toDouble())
            val ca = Math.cos(na).toFloat(); val sa2 = Math.sin(na).toFloat()
            val nl = r * 0.80f; val nb = r * 0.045f
            val nx = cx + nl * ca; val ny = cy + nl * sa2
            val px = -sa2; val py = ca
            val needle = Path().apply { moveTo(nx, ny); lineTo(cx + px * nb - ca * r * 0.12f, cy + py * nb - sa2 * r * 0.12f); lineTo(cx - px * nb - ca * r * 0.12f, cy - py * nb - sa2 * r * 0.12f); close() }
            p.style = Paint.Style.FILL
            try { p.maskFilter = BlurMaskFilter(r * 0.05f, BlurMaskFilter.Blur.NORMAL) } catch (_: Throwable) {}
            p.color = a(main, 160); c.drawPath(needle, p); p.maskFilter = null
            p.shader = LinearGradient(cx, cy, nx, ny, a(main, 255), if (dark) Color.WHITE else a(acL, 255), Shader.TileMode.CLAMP); c.drawPath(needle, p); p.shader = null
            p.shader = RadialGradient(cx, cy, r * 0.11f, intArrayOf(Color.WHITE, main, acD), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, r * 0.085f, p); p.shader = null
            p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.012f; p.color = a(main, 200); c.drawCircle(cx, cy, r * 0.11f, p)
            // center readout
            p.style = Paint.Style.FILL
            val numS = if (number.isNotEmpty()) number else if (shown >= 100) "%.0f".format(shown) else "%.1f".format(shown)
            p.typeface = num; p.textSize = r * 0.36f; p.color = fg
            p.setShadowLayer(r * 0.07f, 0f, 0f, a(main, 200))
            c.drawText(numS, cx - p.measureText(numS) / 2, cy + r * 0.50f, p)
            p.clearShadowLayer()
            p.typeface = num; p.textSize = r * 0.115f; p.color = main; p.letterSpacing = 0.08f
            c.drawText(unit, cx - p.measureText(unit) / 2, cy + r * 0.66f, p)
            if (caption.isNotEmpty()) {
                p.typeface = if (caption.any { it.code > 0x7f }) tf else num
                p.textSize = r * 0.10f; p.letterSpacing = 0.18f
                val cw = p.measureText(caption); val cy2 = cy + r * 0.90f
                // pill behind the phase label
                val padX = r * 0.09f; val fm = p.fontMetrics
                val pill = RectF(cx - cw / 2 - padX, cy2 + fm.ascent - r * 0.03f, cx + cw / 2 + padX, cy2 + fm.descent + r * 0.03f)
                p.color = a(main, if (active) 60 else 30); c.drawRoundRect(pill, pill.height() / 2, pill.height() / 2, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.008f; p.color = a(main, 160); c.drawRoundRect(pill, pill.height() / 2, pill.height() / 2, p)
                p.style = Paint.Style.FILL; p.color = if (active) fg else grey
                c.drawText(caption, cx - cw / 2, cy2, p)
            }
            p.letterSpacing = 0f
            if (active || Math.abs(ft - fs) > 0.0005f || Math.abs(vel) > 0.001f) postInvalidateOnAnimation() else lastFrame = 0L
        } catch (_: Throwable) {}
    }
}

/** Live speed graph: smooth bezier lines with gradient fill, grid, axis max label; download = R1, upload = AC_L. */
class SpeedGraph(ctx: Context, private val dl: Int, private val ul: Int, private val grid: Int, private val label: Int, private val tf: Typeface?) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val down = ArrayList<Pair<Float, Float>>()
    private val up = ArrayList<Pair<Float, Float>>()
    private var shownMax = 10f
    fun clear() { down.clear(); up.clear(); shownMax = 10f; invalidate() }
    fun add(upload: Boolean, t: Float, v: Float) { (if (upload) up else down).add(t to maxOf(0f, v)); invalidate() }
    private fun a(c: Int, al: Int) = Color.argb(al.coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))
    private fun nice(v: Float): Float { val steps = floatArrayOf(5f, 10f, 20f, 25f, 50f, 100f, 200f, 250f, 500f, 1000f, 2000f); for (s in steps) if (v <= s) return s; return v }

    /** Catmull-Rom spline through the points as cubic beziers. */
    private fun smooth(pts: List<PointF>): Path {
        val path = Path(); if (pts.isEmpty()) return path
        path.moveTo(pts[0].x, pts[0].y)
        for (i in 0 until pts.size - 1) {
            val p0 = pts[maxOf(0, i - 1)]; val p1 = pts[i]; val p2 = pts[i + 1]; val p3 = pts[minOf(pts.size - 1, i + 2)]
            val c1x = p1.x + (p2.x - p0.x) / 6f; val c1y = p1.y + (p2.y - p0.y) / 6f
            val c2x = p2.x - (p3.x - p1.x) / 6f; val c2y = p2.y - (p3.y - p1.y) / 6f
            path.cubicTo(c1x, c1y, c2x, c2y, p2.x, p2.y)
        }
        return path
    }

    override fun onDraw(c: Canvas) {
        try {
            val w = width.toFloat(); val h = height.toFloat(); if (w <= 0 || h <= 0) return
            val d = resources.displayMetrics.density
            p.reset(); p.isAntiAlias = true; p.typeface = tf
            val lblSize = 10.5f * d
            p.textSize = lblSize
            val padL = p.measureText("0000") + 6 * d; val padR = 4 * d; val padT = lblSize + 10 * d; val padB = 6 * d
            val gw = w - padL - padR; val gh = h - padT - padB
            val raw = (down + up).maxOfOrNull { it.second } ?: 0f
            val targetMax = nice(maxOf(5f, raw * 1.15f))
            shownMax += (targetMax - shownMax) * 0.25f
            if (Math.abs(shownMax - targetMax) < 0.05f) shownMax = targetMax
            val mx = shownMax
            // grid: 4 horizontal lines with labels, vertical every second
            p.style = Paint.Style.STROKE; p.strokeWidth = maxOf(1f, d * 0.7f)
            for (k in 0..4) {
                val y = padT + gh * k / 4f
                p.color = if (k == 4) a(grid, 255) else grid
                if (k == 4) p.pathEffect = null else p.pathEffect = DashPathEffect(floatArrayOf(4 * d, 4 * d), 0f)
                c.drawLine(padL, y, w - padR, y, p)
            }
            p.pathEffect = null
            for (k in 1..7) { val x = padL + gw * k / 8f; p.color = a(grid, Color.alpha(grid) / 2); c.drawLine(x, padT, x, padT + gh, p) }
            p.style = Paint.Style.FILL; p.color = label; p.textSize = lblSize
            for (k in 0..4) {
                val v = mx * (4 - k) / 4f
                val s = if (mx >= 20) "%.0f".format(v) else "%.1f".format(v)
                val y = padT + gh * k / 4f
                c.drawText(s, padL - 4 * d - p.measureText(s), y + lblSize / 3f, p)
            }
            fun draw(pts0: List<Pair<Float, Float>>, col: Int, span: Float) {
                if (pts0.size < 2) return
                val pts = pts0.map { (t, v) -> PointF(padL + (t / span).coerceIn(0f, 1f) * gw, padT + gh - (v / mx).coerceIn(0f, 1.05f) * gh) }
                val line = smooth(pts)
                val fill = Path(line).apply { lineTo(pts.last().x, padT + gh); lineTo(pts.first().x, padT + gh); close() }
                p.style = Paint.Style.FILL
                p.shader = LinearGradient(0f, padT, 0f, padT + gh, intArrayOf(a(col, 130), a(col, 40), a(col, 0)), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
                c.drawPath(fill, p); p.shader = null
                p.style = Paint.Style.STROKE; p.strokeJoin = Paint.Join.ROUND; p.strokeCap = Paint.Cap.ROUND
                p.color = a(col, 60); p.strokeWidth = 6f * d; c.drawPath(line, p)
                p.color = col; p.strokeWidth = 2.2f * d; c.drawPath(line, p)
                val l = pts.last(); p.style = Paint.Style.FILL
                p.color = a(col, 70); c.drawCircle(l.x, l.y, 6f * d, p)
                p.color = col; c.drawCircle(l.x, l.y, 3.4f * d, p)
                p.color = Color.WHITE; c.drawCircle(l.x, l.y, 1.5f * d, p)
            }
            draw(down, dl, 8f); draw(up, ul, 6f)
            // axis max label + legend
            p.style = Paint.Style.FILL; p.textSize = lblSize; p.color = label
            val ms = "max %s Mbps".format(if (mx >= 20) "%.0f".format(mx) else "%.1f".format(mx))
            c.drawText(ms, padL, lblSize + 2 * d, p)
            var x = w - padR
            for ((name, col) in listOf("UL" to ul, "DL" to dl)) {
                val tw = p.measureText(name); x -= tw; p.color = label; c.drawText(name, x, lblSize + 2 * d, p)
                x -= 4 * d + 7 * d; p.color = col; c.drawRoundRect(RectF(x, lblSize / 2 - 1.5f * d, x + 7 * d, lblSize / 2 + 1.5f * d + 2 * d), 2 * d, 2 * d, p)
                x -= 10 * d
            }
            if (Math.abs(shownMax - targetMax) > 0.05f) postInvalidateOnAnimation()
        } catch (_: Throwable) {}
    }
}

/**
 * Classic splash: theme background, centered logo with a smooth scale + fade-in and a soft accent glow,
 * a thin circular progress ring around it, "DNS" in the display font with the accent gradient, subtitle, ~2.3 s.
 * Every color comes from the selected theme (r1 / acL / acD on bg).
 */
class SplashView(ctx: Context, private val r1: Int, private val acL: Int, private val acD: Int, private val tf: Typeface?, private val sub: String,
                 private val bg: Int = Color.BLACK, private val fg: Int = Color.WHITE, private val subTf: Typeface? = tf, private val dark: Boolean = true) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val logo: Bitmap? = try { BitmapFactory.decodeResource(ctx.resources, R.drawable.ic_launcher) } catch (_: Throwable) { null }
    private val t0 = System.currentTimeMillis()
    val total = 2300L
    init { try { setLayerType(LAYER_TYPE_SOFTWARE, null) } catch (_: Throwable) {} }
    private fun a(c: Int, al: Int) = Color.argb(al.coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))
    private fun cl(x: Float) = x.coerceIn(0f, 1f)
    private fun easeOut(x: Float) = 1f - Math.pow((1 - cl(x)).toDouble(), 3.0).toFloat()
    private fun smooth(x: Float): Float { val v = cl(x); return v * v * (3 - 2 * v) }
    private fun back(x: Float): Float { val v = cl(x); val s = 1.4f; val u = v - 1; return 1 + u * u * ((s + 1) * u + s) }
    private fun mixC(x: Int, y: Int, f: Float): Int = Color.rgb((Color.red(x) * (1 - f) + Color.red(y) * f).toInt(), (Color.green(x) * (1 - f) + Color.green(y) * f).toInt(), (Color.blue(x) * (1 - f) + Color.blue(y) * f).toInt())

    override fun onDraw(c: Canvas) {
        try {
            val w = width.toFloat(); val h = height.toFloat(); if (w <= 0 || h <= 0) return
            val ms = (System.currentTimeMillis() - t0).toFloat()
            // backdrop: theme background with a faint accent wash toward the center
            p.reset(); p.isAntiAlias = true; p.style = Paint.Style.FILL
            p.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(mixC(bg, r1, if (dark) 0.06f else 0.05f), bg, bg), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p); p.shader = null
            val cx = w / 2f; val cy = h * 0.42f
            val lr = minOf(w, h) * 0.15f
            // glow
            val gIn = smooth(ms / 900f)
            val breathe = 0.92f + 0.08f * Math.sin(ms / 1000.0 * Math.PI * 1.2).toFloat()
            p.shader = RadialGradient(cx, cy, lr * 2.6f, intArrayOf(a(r1, ((if (dark) 110 else 70) * gIn * breathe).toInt()), a(acD, (30 * gIn).toInt()), a(r1, 0)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, lr * 2.6f, p); p.shader = null
            // progress ring around the logo
            val ringR = lr * 1.42f; val rw = maxOf(2f, lr * 0.045f)
            val ringIn = smooth((ms - 150f) / 400f)
            p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = rw
            p.color = a(r1, (45 * ringIn).toInt()); c.drawCircle(cx, cy, ringR, p)
            val prog = smooth((ms - 250f) / 1850f)
            if (prog > 0f) {
                val sg = SweepGradient(cx, cy, intArrayOf(acD, r1, acL, acL), floatArrayOf(0f, 0.45f, 0.9f, 1f))
                val m = Matrix(); m.postRotate(-92f, cx, cy); sg.setLocalMatrix(m)
                p.shader = sg; p.alpha = (255 * ringIn).toInt()
                try { p.maskFilter = BlurMaskFilter(rw * 2.2f, BlurMaskFilter.Blur.NORMAL) } catch (_: Throwable) {}
                c.drawArc(RectF(cx - ringR, cy - ringR, cx + ringR, cy + ringR), -90f, 360f * prog, false, p)
                p.maskFilter = null
                c.drawArc(RectF(cx - ringR, cy - ringR, cx + ringR, cy + ringR), -90f, 360f * prog, false, p)
                p.shader = null; p.alpha = 255
                val ea = Math.toRadians((-90f + 360f * prog).toDouble())
                p.style = Paint.Style.FILL; p.color = a(acL, (255 * ringIn).toInt())
                c.drawCircle(cx + ringR * Math.cos(ea).toFloat(), cy + ringR * Math.sin(ea).toFloat(), rw * 1.5f, p)
            }
            // logo: smooth scale + fade, clipped to a rounded square with a thin accent frame
            val lt = ms / 700f
            val sc = 0.78f + 0.22f * back(lt)
            val al = smooth(lt * 1.3f)
            logo?.let { bm ->
                val half = lr * sc
                val dst = RectF(cx - half, cy - half, cx + half, cy + half)
                c.save()
                val clip = Path().apply { addRoundRect(dst, half * 0.46f, half * 0.46f, Path.Direction.CW) }
                p.style = Paint.Style.FILL; p.color = a(Color.BLACK, (60 * al).toInt())
                try { p.maskFilter = BlurMaskFilter(lr * 0.18f, BlurMaskFilter.Blur.NORMAL) } catch (_: Throwable) {}
                c.drawRoundRect(RectF(dst.left, dst.top + lr * 0.06f, dst.right, dst.bottom + lr * 0.08f), half * 0.46f, half * 0.46f, p); p.maskFilter = null
                c.clipPath(clip)
                p.alpha = (255 * al).toInt(); p.isFilterBitmap = true
                c.drawBitmap(bm, null, dst, p)
                c.restore(); p.alpha = 255
                p.style = Paint.Style.STROKE; p.strokeWidth = maxOf(1.5f, lr * 0.022f); p.color = a(r1, (200 * al).toInt())
                c.drawRoundRect(dst, half * 0.46f, half * 0.46f, p)
            }
            // title "DNS"
            val ta = smooth((ms - 420f) / 600f)
            if (ta > 0f) {
                p.style = Paint.Style.FILL; p.typeface = tf; p.textSize = lr * 0.78f; p.letterSpacing = 0.22f
                val title = "DNS"; val tw = p.measureText(title)
                val ty = cy + ringR + lr * 1.05f + (1 - ta) * lr * 0.25f
                p.shader = LinearGradient(cx - tw / 2, 0f, cx + tw / 2, 0f, intArrayOf(acL, r1, if (dark) acL else acD), null, Shader.TileMode.CLAMP)
                p.alpha = (255 * ta).toInt()
                p.setShadowLayer(lr * 0.22f, 0f, 0f, a(r1, (170 * ta).toInt()))
                c.drawText(title, cx - tw / 2, ty, p)
                p.clearShadowLayer(); p.shader = null; p.alpha = 255; p.letterSpacing = 0f
                // hairline under the title
                val lw = tw * 0.55f * smooth((ms - 650f) / 500f)
                if (lw > 0f) { p.shader = LinearGradient(cx - lw, 0f, cx + lw, 0f, intArrayOf(a(r1, 0), a(r1, 220), a(r1, 0)), null, Shader.TileMode.CLAMP)
                    c.drawRect(cx - lw, ty + lr * 0.20f, cx + lw, ty + lr * 0.20f + maxOf(1.5f, lr * 0.016f), p); p.shader = null }
                // subtitle
                val sa = smooth((ms - 700f) / 600f)
                if (sa > 0f) {
                    p.typeface = subTf; p.textSize = lr * 0.19f; p.letterSpacing = if (sub.any { it.code > 0x7f }) 0f else 0.12f
                    p.color = a(fg, (190 * sa).toInt())
                    c.drawText(sub, cx - p.measureText(sub) / 2, ty + lr * 0.58f, p)
                    p.letterSpacing = 0f
                }
            }
            // percentage under everything, subtle
            val pa = smooth((ms - 300f) / 400f)
            if (pa > 0f) {
                p.typeface = tf; p.textSize = maxOf(10f, lr * 0.14f); p.letterSpacing = 0.2f; p.color = a(r1, (170 * pa).toInt())
                val pct = "${(prog * 100).toInt()}%"
                c.drawText(pct, cx - p.measureText(pct) / 2, h * 0.88f, p); p.letterSpacing = 0f
            }
            postInvalidateOnAnimation()
        } catch (_: Throwable) {}
    }
}
