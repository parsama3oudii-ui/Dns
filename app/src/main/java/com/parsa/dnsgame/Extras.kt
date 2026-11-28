package com.parsa.dnsgame

import android.annotation.TargetApi
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.net.VpnService
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL

/** Live ping line for the last 60 seconds. */
class Sparkline(ctx: Context) : View(ctx) {
    var line = Color.parseColor("#22D3EE"); var bad = Color.RED; var grid = Color.argb(40, 128, 128, 128); var label = Color.GRAY
    var src: () -> List<Pair<Long, Long>> = { DnsVpnService.historySnapshot() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        try {
            val w = width.toFloat(); val h = height.toFloat(); if (w <= 0 || h <= 0) return
            val now = System.currentTimeMillis()
            val pts = src().filter { now - it.first <= 60_000 }
            p.style = Paint.Style.STROKE; p.strokeWidth = 1f; p.color = grid; p.shader = null
            for (k in 1..3) c.drawLine(0f, h * k / 4, w, h * k / 4, p)
            val good = pts.filter { it.second >= 0 }
            val mx = maxOf(150L, good.maxOfOrNull { it.second } ?: 0L).toFloat() * 1.1f
            val padT = h * 0.12f
            fun x(t: Long) = w - (now - t) / 60_000f * w
            fun y(v: Long) = h - (v / mx) * (h - padT)
            if (good.size >= 2) {
                val path = Path(); val fill = Path()
                good.forEachIndexed { i, (t, v) -> if (i == 0) { path.moveTo(x(t), y(v)); fill.moveTo(x(t), h); fill.lineTo(x(t), y(v)) } else { path.lineTo(x(t), y(v)); fill.lineTo(x(t), y(v)) } }
                fill.lineTo(x(good.last().first), h); fill.close()
                p.style = Paint.Style.FILL
                p.shader = LinearGradient(0f, 0f, 0f, h, Color.argb(110, Color.red(line), Color.green(line), Color.blue(line)), Color.argb(0, Color.red(line), Color.green(line), Color.blue(line)), Shader.TileMode.CLAMP)
                c.drawPath(fill, p); p.shader = null
                p.style = Paint.Style.STROKE; p.strokeWidth = h / 28f; p.strokeJoin = Paint.Join.ROUND; p.color = line
                c.drawPath(path, p)
                val l = good.last(); p.style = Paint.Style.FILL; c.drawCircle(x(l.first), y(l.second), h / 18f, p)
            }
            p.style = Paint.Style.FILL; p.color = bad
            pts.filter { it.second < 0 }.forEach { c.drawCircle(x(it.first), h - h / 14f, h / 22f, p) }
            p.color = label; p.textSize = h / 6.5f
            val last = pts.lastOrNull()?.second
            c.drawText("60s", 4f, h / 6f, p)
            val s = if (last == null) "—" else if (last < 0) "✖" else "$last ms"
            c.drawText(s, w - p.measureText(s) - 4f, h / 6f, p)
        } catch (_: Throwable) {}
    }
}

/** Expanding ring that pulses while connecting / searching. progress < 0 hides it. */
class PulseRing(ctx: Context) : View(ctx) {
    var color = Color.parseColor("#22D3EE")
    var progress = -1f; set(v) { field = v; invalidate() }
    var baseR = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    override fun onDraw(c: Canvas) {
        if (progress < 0 || baseR <= 0) return
        val cx = width / 2f; val cy = height / 2f
        for (k in 0..1) {
            val f = (progress + k * 0.5f) % 1f
            p.strokeWidth = baseR * 0.08f * (1 - f) + 2f
            p.color = Color.argb((220 * (1 - f)).toInt(), Color.red(color), Color.green(color), Color.blue(color))
            c.drawCircle(cx, cy, baseR * (1f + 0.45f * f), p)
        }
    }
}

/** 7-day bar chart of bytes per day. */
class BarChart(ctx: Context, private val days: List<Pair<String, Long>>, private val col: Int, private val txt: Int) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        try {
            val w = width.toFloat(); val h = height.toFloat(); val n = days.size; if (n == 0) return
            val mx = maxOf(1L, days.maxOf { it.second }).toFloat()
            val lab = h * 0.16f; val top = h * 0.16f; val slot = w / n
            p.textSize = h * 0.09f
            days.forEachIndexed { i, (d, v) ->
                val bh = (h - lab - top) * (v / mx)
                val l = i * slot + slot * 0.22f; val r = (i + 1) * slot - slot * 0.22f
                p.color = Color.argb(35, 128, 128, 128); c.drawRoundRect(l, top, r, h - lab, 8f, 8f, p)
                p.shader = LinearGradient(0f, h - lab - bh, 0f, h - lab, col, Color.argb(150, Color.red(col), Color.green(col), Color.blue(col)), Shader.TileMode.CLAMP)
                if (bh > 1) c.drawRoundRect(l, h - lab - bh, r, h - lab, 8f, 8f, p)
                p.shader = null; p.color = txt
                c.drawText(d, (l + r) / 2 - p.measureText(d) / 2, h - lab * 0.25f, p)
                if (v > 0) { val s = Usage.short(v); c.drawText(s, (l + r) / 2 - p.measureText(s) / 2, maxOf(p.textSize, h - lab - bh - 6f), p) }
            }
        } catch (_: Throwable) {}
    }
}

/** Daily usage: device bytes counted while a VPN of this app is on. */
object Usage {
    private var lastSample = 0L
    private fun day(offset: Int = 0): String { val c = java.util.Calendar.getInstance(); c.add(java.util.Calendar.DAY_OF_YEAR, -offset)
        return "%04d%02d%02d".format(c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH)) }
    @Synchronized fun sample(ctx: Context, force: Boolean = false) {
        try {
            val now = System.currentTimeMillis(); if (!force && now - lastSample < 5000) return; lastSample = now
            val rx = android.net.TrafficStats.getTotalRxBytes(); val tx = android.net.TrafficStats.getTotalTxBytes()
            if (rx < 0 || tx < 0) return
            val tot = rx + tx
            val p = ctx.getSharedPreferences("usage", Context.MODE_PRIVATE)
            val last = p.getLong("last", -1L)
            val on = DnsVpnService.active != null || ProxyVpnService.active != null
            val e = p.edit().putLong("last", tot)
            if (on && last >= 0 && tot >= last) { val k = "d" + day(); e.putLong(k, p.getLong(k, 0L) + (tot - last)) }
            e.apply()
        } catch (_: Throwable) {}
    }
    fun week(ctx: Context): List<Pair<String, Long>> {
        val p = ctx.getSharedPreferences("usage", Context.MODE_PRIVATE)
        return (6 downTo 0).map { o -> val d = day(o); d.substring(6).trimStart('0') to p.getLong("d$d", 0L) }
    }
    fun short(b: Long) = when { b < 1024 * 1024 -> "${b / 1024}K"; b < 1024L * 1024 * 1024 -> "${b / 1048576}M"; else -> "%.1fG".format(b / 1073741824.0) }
}

/** Starts / stops the DNS VPN with the last-used DNS. Returns false when the app must be opened. */
object QuickToggle {
    fun toggle(ctx: Context): Boolean {
        if (DnsVpnService.active != null || ProxyVpnService.active != null) {
            try { if (ProxyVpnService.active != null) ProxyVpnService.stop(ctx); if (DnsVpnService.active != null) { DnsVpnService.stop(ctx); DnsVpnService.active = null } } catch (_: Throwable) { return false }
            return true
        }
        val p = ctx.getSharedPreferences("s", Context.MODE_PRIVATE)
        val d = p.getString("lastdns", null) ?: return false
        if (VpnService.prepare(ctx) != null) return false
        return try { DnsVpnService.start(ctx, d, null, p.getString("lastlabel", "") ?: ""); true } catch (_: Throwable) { false }
    }
    fun openIntent(ctx: Context, toggle: Boolean) = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .apply { if (toggle) action = MainActivity.ACTION_TOGGLE }
}

/** Home-screen widget: status, ping, toggle. */
class DnsWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, m: AppWidgetManager, ids: IntArray) { update(ctx) }
    companion object {
        private var lastKey = ""
        fun update(ctx: Context) {
            try {
                val m = AppWidgetManager.getInstance(ctx) ?: return
                val ids = m.getAppWidgetIds(ComponentName(ctx, DnsWidget::class.java)); if (ids == null || ids.isEmpty()) return
                val fa = ctx.getSharedPreferences("s", Context.MODE_PRIVATE).getInt("lang", 0) == 0
                val dns = DnsVpnService.active; val px = ProxyVpnService.active
                val on = dns != null || px != null
                val status = when {
                    dns != null -> (if (fa) "وصل · " else "On · ") + dns
                    px != null -> (if (fa) "وصل · " else "On · ") + px.take(18)
                    else -> if (fa) "قطع" else "Off"
                }
                val pg = if (dns != null) DnsVpnService.livePing else if (px != null) ProxyVpnService.lastDelay else -1L
                val ping = if (!on) (ctx.getSharedPreferences("s", Context.MODE_PRIVATE).getString("lastdns", null)?.let { (if (fa) "آخرین: " else "Last: ") + it } ?: "—")
                    else (if (fa) "پینگ: " else "Ping: ") + (if (pg > 0) "$pg ms" else "—")
                val key = "$status|$ping|${Theme.index(ctx)}"
                if (key == lastKey) return; lastKey = key
                val rv = RemoteViews(ctx.packageName, R.layout.widget)
                rv.setTextViewText(R.id.w_status, status); rv.setTextViewText(R.id.w_ping, ping)
                rv.setTextColor(R.id.w_status, if (on) Color.parseColor("#4ADE80") else Color.parseColor("#94A3B8"))
                rv.setTextColor(R.id.w_title, Theme.accent(ctx))
                rv.setTextViewText(R.id.w_btn, if (on) (if (fa) "قطع" else "Off") else (if (fa) "اتصال" else "Connect"))
                val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                rv.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(ctx, 90, QuickToggle.openIntent(ctx, false), flags))
                rv.setOnClickPendingIntent(R.id.w_btn, PendingIntent.getActivity(ctx, 91, QuickToggle.openIntent(ctx, true), flags))
                m.updateAppWidget(ids, rv)
            } catch (_: Throwable) {}
        }
    }
}

/** Quick Settings tile (API 24+). */
@TargetApi(24)
class DnsTile : android.service.quicksettings.TileService() {
    override fun onStartListening() { super.onStartListening(); paint() }
    private fun paint() {
        try {
            val t = qsTile ?: return
            val on = DnsVpnService.active != null || ProxyVpnService.active != null
            t.state = if (on) android.service.quicksettings.Tile.STATE_ACTIVE else android.service.quicksettings.Tile.STATE_INACTIVE
            t.label = "DNS"
            if (Build.VERSION.SDK_INT >= 29) t.subtitle = DnsVpnService.active ?: ProxyVpnService.active ?: getSharedPreferences("s", MODE_PRIVATE).getString("lastdns", "") ?: ""
            t.updateTile()
        } catch (_: Throwable) {}
    }
    override fun onClick() {
        super.onClick()
        val ok = try { QuickToggle.toggle(this) } catch (_: Throwable) { false }
        if (!ok) openApp() else { android.os.Handler(mainLooper).postDelayed({ paint(); DnsWidget.update(this) }, 700) }
        paint()
    }
    @Suppress("DEPRECATION")
    private fun openApp() {
        try {
            val i = QuickToggle.openIntent(this, true)
            if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 92, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            else startActivityAndCollapse(i)
        } catch (_: Throwable) { try { startActivity(QuickToggle.openIntent(this, false)) } catch (_: Throwable) {} }
    }
}
