package com.parsa.dnsgame

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.Executors

/** DNS changer: only DNS packets go through this VPN; they are sent to the chosen DNS server. */
class DnsVpnService : VpnService() {
    companion object {
        @Volatile var active: String? = null
        @Volatile var label: String = ""
        @Volatile var since = 0L
        val queries = java.util.concurrent.atomic.AtomicInteger(0)
        val fails = java.util.concurrent.atomic.AtomicInteger(0)
        val totalMs = java.util.concurrent.atomic.AtomicLong(0)
        @Volatile var livePing = -1L
        private val history = ArrayList<Pair<Long, Long>>()
        fun addHistory(v: Long) { synchronized(history) { history.add(System.currentTimeMillis() to v); val cut = System.currentTimeMillis() - 65_000; while (history.isNotEmpty() && history[0].first < cut) history.removeAt(0) } }
        fun historySnapshot(): List<Pair<Long, Long>> = synchronized(history) { history.toList() }
        fun clearHistory() = synchronized(history) { history.clear() }
        fun start(ctx: Context, dns1: String, dns2: String?, label: String = "", pingIp: String? = null, game: String = "") =
            ctx.startService(Intent(ctx, DnsVpnService::class.java).putExtra("d1", dns1).putExtra("d2", dns2).putExtra("label", label).putExtra("pip", pingIp).putExtra("game", game))
        fun stop(ctx: Context) = ctx.startService(Intent(ctx, DnsVpnService::class.java).setAction("stop"))
        private const val FAKE = "10.111.222.2"
    }

    private var tun: ParcelFileDescriptor? = null
    private var worker: Thread? = null
    private val pool = Executors.newFixedThreadPool(16)
    // 12.4: answer cache so the game's repeated lookups are instant (key = query without its 2-byte id)
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Pair<ByteArray, Long>>()
    private var lastNote = ""; private var lastNoteAt = 0L
    @Volatile private var d1 = ""; @Volatile private var d2: String? = null
    @Volatile private var pingIp: String? = null; @Volatile private var game = ""
    private var pinger: Thread? = null

    private fun lang() = getSharedPreferences("s", MODE_PRIVATE).getInt("lang", 0)
    private fun T(fa: String, en: String, zh: String) = when (lang()) { 1 -> en; 2 -> zh; else -> fa }

    private fun tcpPing(ip: String): Long = try {
        java.net.Socket().use { s ->
            protect(s)
            val t0 = System.nanoTime()
            s.connect(java.net.InetSocketAddress(ip, 443), 2000)
            (System.nanoTime() - t0) / 1_000_000
        }
    } catch (e: Exception) { -1L }

    private var largeIcon: android.graphics.Bitmap? = null
    private fun notifyPing() {
        if (tun == null || active == null || Thread.currentThread().isInterrupted) return
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel("ping") == null)
            nm.createNotificationChannel(NotificationChannel("ping", "Ping", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val p = livePing
        val q = queries.get(); val f = fails.get()
        val loss = if (q > 0) 100 * f / q else 0
        val dot = if (p < 0) "⚪" else if (p < 70) "🟢" else if (p < 110) "🟡" else "🔴"
        val pTxt = if (p < 0) T("قطع", "lost", "断开") else "$p ms"
        val title = "$dot  " + T("DNS وصل", "DNS connected", "DNS 已连接") + "  ·  " + T("پینگ ", "Ping ", "延迟 ") + pTxt
        val short = (if (game.isNotEmpty()) "🎮 $game   " else "") + "🌐 $d1"
        val big = (if (game.isNotEmpty()) "🎮  " + T("بازی: ", "Game: ", "游戏：") + game + "\n" else "") +
            "🌐  DNS:  " + d1 + (d2?.let { "  /  $it" } ?: "") + (if (label.isNotEmpty()) "  ($label)" else "") + "\n" +
            "📶  " + T("پینگ: ", "Ping: ", "延迟：") + pTxt + "      ❌  " + T("خطا: ", "Loss: ", "丢失：") + "$loss%"
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stopPi = PendingIntent.getService(this, 71, Intent(this, DnsVpnService::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        @Suppress("DEPRECATION")
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "ping") else Notification.Builder(this)
        if (largeIcon == null) largeIcon = try { android.graphics.BitmapFactory.decodeResource(resources, R.drawable.ic_launcher) } catch (_: Throwable) { null }
        @Suppress("DEPRECATION")
        val n = b.setSmallIcon(android.R.drawable.ic_lock_lock).setContentTitle(title).setContentText(short)
            .setStyle(Notification.BigTextStyle().bigText(big).setSummaryText("DNS"))
            .setLargeIcon(largeIcon).setColor(Theme.accent(this))
            .setWhen(since).setShowWhen(true).setUsesChronometer(true)
            .addAction(Notification.Action.Builder(null, "⏹  " + T("قطع اتصال", "Disconnect", "断开"), stopPi).build())
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(pi).also { if (Build.VERSION.SDK_INT >= 26) it.setTimeoutAfter(40_000) }.build()
        if (active == null || tun == null) return
        val now = System.currentTimeMillis()
        if (title + big == lastNote && now - lastNoteAt < 12_000) return
        lastNote = title + big; lastNoteAt = now
        try { nm.notify(7, n) } catch (_: Exception) {}
        if (active == null) try { nm.cancel(7) } catch (_: Exception) {}
    }

    private fun startPinger() {
        if (pinger != null) return
        pinger = Thread {
            try {
                while (!Thread.currentThread().isInterrupted && tun != null) {
                    val ip = pingIp ?: d1
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
                    livePing = tcpPing(ip)
                    if (tun != null) addHistory(livePing)
                    notifyPing()
                    try { DnsWidget.update(this); Usage.sample(this) } catch (_: Throwable) {}
                    Thread.sleep(4000)
                }
            } catch (_: InterruptedException) {}
        }.also { it.start() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "stop") { shutdown(); stopSelf(); return START_NOT_STICKY }
        d1 = intent?.getStringExtra("d1") ?: return START_NOT_STICKY
        d2 = intent.getStringExtra("d2")
        try { getSharedPreferences("s", MODE_PRIVATE).edit().putString("lastdns", d1).putString("lastlabel", intent.getStringExtra("label") ?: "").apply() } catch (_: Throwable) {}
        if (tun == null) {
            val bld = Builder().setSession("DNS")
                .addAddress("10.111.222.1", 32)
                .addDnsServer(FAKE).addRoute(FAKE, 32)
                .setBlocking(true)
            tun = try { bld.establish() } catch (e: Throwable) { null }
            val t = tun ?: return START_NOT_STICKY
            worker = Thread { loop(t) }.also { it.start() }
        }
        if (active != d1) { since = System.currentTimeMillis(); queries.set(0); fails.set(0); totalMs.set(0); clearHistory() }
        label = intent.getStringExtra("label") ?: ""
        intent.getStringExtra("pip")?.let { pingIp = it } ?: run { if (active != d1) pingIp = null }
        game = intent.getStringExtra("game") ?: game
        active = d1
        try { GameMode.on(this) } catch (_: Throwable) {}
        startPinger()
        return START_STICKY
    }

    private fun loop(t: ParcelFileDescriptor) {
        val inp = FileInputStream(t.fileDescriptor); val out = FileOutputStream(t.fileDescriptor)
        try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY) } catch (_: Throwable) {}
        val buf = ByteArray(32767)
        while (true) {
            val n = try { inp.read(buf) } catch (e: Exception) { break }
            if (n <= 0) { if (n < 0) break else continue }
            val p = buf.copyOf(n)
            if ((p[0].toInt() shr 4) != 4 || p[9].toInt() != 17) continue
            val ihl = (p[0].toInt() and 0x0f) * 4
            val srcIp = p.copyOfRange(12, 16)
            val srcPort = ((p[ihl].toInt() and 0xff) shl 8) or (p[ihl + 1].toInt() and 0xff)
            val dstPort = ((p[ihl + 2].toInt() and 0xff) shl 8) or (p[ihl + 3].toInt() and 0xff)
            if (dstPort != 53) continue
            val query = p.copyOfRange(ihl + 8, n)
            if (query.size < 12) continue
            val key = android.util.Base64.encodeToString(query, 2, query.size - 2, android.util.Base64.NO_WRAP)
            val hit = cache[key]
            if (hit != null) {
                if (hit.second > System.currentTimeMillis()) {
                    val c = hit.first.copyOf(); c[0] = query[0]; c[1] = query[1]
                    queries.incrementAndGet()
                    try { synchronized(out) { out.write(build(srcIp, srcPort, c)) } } catch (_: Exception) {}
                    continue
                } else cache.remove(key)
            }
            pool.execute {
                val t0 = System.nanoTime()
                val ans = resolveFast(query)
                queries.incrementAndGet()
                if (ans != null && ans.size >= 12 && (ans[3].toInt() and 0x0f) == 0) {
                    if (cache.size > 3000) cache.clear()
                    cache[key] = ans to (System.currentTimeMillis() + 90_000)
                }
                if (ans == null) { fails.incrementAndGet(); return@execute }
                totalMs.addAndGet((System.nanoTime() - t0) / 1_000_000)
                val pkt = build(srcIp, srcPort, ans)
                try { synchronized(out) { out.write(pkt) } } catch (_: Exception) {}
            }
        }
    }

    /**
     * 12.4: never stall the game. Ask the chosen DNS first; if it hasn't answered in 350 ms also ask the
     * second DNS, and only if both are silent after 1.2 s ask a public backup. First answer wins.
     */
    private fun resolveFast(q: ByteArray): ByteArray? = try {
        DatagramSocket().use { s ->
            protect(s)
            val servers = ArrayList<String>().apply { add(d1); d2?.takeIf { it.isNotBlank() && it != d1 }?.let { add(it) }; if (d1 != "1.1.1.1" && d2 != "1.1.1.1") add("1.1.1.1"); if (d1 != "8.8.8.8" && d2 != "8.8.8.8") add("8.8.8.8") }
            val at = if (servers.size >= 3 && servers[1] != "1.1.1.1") longArrayOf(0, 350, 1200, 1800) else longArrayOf(0, 1000, 1800, 1800)
            val t0 = System.currentTimeMillis(); var sent = 0; val deadline = t0 + 2600
            val b = ByteArray(4096); var res: ByteArray? = null
            while (res == null) {
                val now = System.currentTimeMillis()
                while (sent < servers.size && now - t0 >= at[minOf(sent, at.size - 1)]) {
                    try { s.send(DatagramPacket(q, q.size, InetAddress.getByName(servers[sent]), 53)) } catch (_: Exception) {}
                    sent++
                }
                if (now >= deadline) break
                val next = if (sent < servers.size) t0 + at[minOf(sent, at.size - 1)] else deadline
                s.soTimeout = maxOf(1L, minOf(next, deadline) - now).toInt()
                try {
                    val r = DatagramPacket(b, b.size); s.receive(r)
                    if (r.length >= 12 && b[0] == q[0] && b[1] == q[1]) res = b.copyOf(r.length)
                } catch (_: java.net.SocketTimeoutException) {}
            }
            res
        }
    } catch (e: Exception) { null }

    private fun forward(q: ByteArray, server: String): ByteArray? = try {
        DatagramSocket().use { s ->
            protect(s); s.soTimeout = 3000
            s.send(DatagramPacket(q, q.size, InetAddress.getByName(server), 53))
            val b = ByteArray(4096); val r = DatagramPacket(b, b.size); s.receive(r)
            b.copyOf(r.length)
        }
    } catch (e: Exception) { null }

    private fun build(dst: ByteArray, dstPort: Int, payload: ByteArray): ByteArray {
        val total = 28 + payload.size
        val p = ByteArray(total)
        p[0] = 0x45; p[2] = (total shr 8).toByte(); p[3] = total.toByte()
        p[6] = 0x40; p[8] = 64; p[9] = 17
        InetAddress.getByName(FAKE).address.copyInto(p, 12); dst.copyInto(p, 16)
        var sum = 0
        for (i in 0 until 20 step 2) sum += ((p[i].toInt() and 0xff) shl 8) or (p[i + 1].toInt() and 0xff)
        while (sum shr 16 != 0) sum = (sum and 0xffff) + (sum shr 16)
        val cs = sum.inv() and 0xffff
        p[10] = (cs shr 8).toByte(); p[11] = cs.toByte()
        p[20] = 0; p[21] = 53; p[22] = (dstPort shr 8).toByte(); p[23] = dstPort.toByte()
        val ul = 8 + payload.size
        p[24] = (ul shr 8).toByte(); p[25] = ul.toByte()
        payload.copyInto(p, 28)
        return p
    }

    private fun shutdown() {
        active = null
        try { GameMode.off(this) } catch (_: Throwable) {}
        try { tun?.close() } catch (_: Exception) {}
        tun = null; worker?.interrupt(); worker = null; cache.clear(); lastNote = ""
        pinger?.let { it.interrupt(); try { if (it !== Thread.currentThread()) it.join(500) } catch (_: Throwable) {} }; pinger = null; livePing = -1L
        try { (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(7) } catch (_: Exception) {}
        // a late ping update can re-post the notification; clear it again shortly after disconnecting
        try { val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager; val h = android.os.Handler(android.os.Looper.getMainLooper())
            longArrayOf(400, 1500, 4000).forEach { d -> h.postDelayed({ try { if (active == null) nm.cancel(7) } catch (_: Throwable) {} }, d) } } catch (_: Throwable) {}
        try { DnsWidget.update(this) } catch (_: Throwable) {}
    }

    override fun onRevoke() { shutdown(); stopSelf() }
    override fun onDestroy() { shutdown(); pool.shutdownNow(); super.onDestroy() }
}
