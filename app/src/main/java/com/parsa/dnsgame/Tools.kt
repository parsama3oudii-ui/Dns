package com.parsa.dnsgame

import android.app.NotificationManager
import android.content.Context
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket

/** Router vs internet latency and signal strength. All calls block: run them off the UI thread. */
object NetTools {
    /** Wi-Fi gateway (router) address, or null when not on Wi-Fi. */
    @Suppress("DEPRECATION")
    fun gateway(ctx: Context): String? = try {
        val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager
        val g = wm.dhcpInfo?.gateway ?: 0
        if (g == 0) null else "${g and 0xff}.${(g shr 8) and 0xff}.${(g shr 16) and 0xff}.${(g shr 24) and 0xff}"
    } catch (_: Throwable) { null }

    /** One TCP probe. A refused connection still proves the host answered, so it counts as a reply. */
    private fun probe(ip: String, port: Int, timeout: Int): Long {
        val t0 = System.nanoTime()
        return try {
            Socket().use { it.tcpNoDelay = true; it.connect(InetSocketAddress(ip, port), timeout) }
            (System.nanoTime() - t0) / 1_000_000
        } catch (e: ConnectException) {
            val ms = (System.nanoTime() - t0) / 1_000_000
            if (ms < timeout - 50) ms else -1L
        } catch (_: Throwable) { -1L }
    }

    /** Median of 3 probes to the router (ports 80, 53, 443 tried in turn), or -1. */
    fun routerPing(ip: String): Long {
        val port = listOf(80, 53, 443).firstOrNull { probe(ip, it, 800) >= 0 } ?: return -1L
        val xs = (0 until 3).map { probe(ip, port, 800) }.filter { it >= 0 }.sorted()
        return if (xs.isEmpty()) -1L else xs[xs.size / 2]
    }

    /** Median of 3 probes to the first reachable public host, or -1. */
    fun internetPing(): Long {
        val host = listOf("1.1.1.1", "8.8.8.8", "178.22.122.100").firstOrNull { probe(it, 443, 1500) >= 0 } ?: return -1L
        val xs = (0 until 3).map { probe(host, 443, 1500) }.filter { it >= 0 }.sorted()
        return if (xs.isEmpty()) -1L else xs[xs.size / 2]
    }

    /** Wi-Fi: dBm and band. */
    @Suppress("DEPRECATION")
    fun wifiSignal(ctx: Context): Pair<Int, String>? = try {
        val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager
        val i = wm.connectionInfo
        val rssi = i?.rssi ?: -127
        if (i == null || rssi <= -127 || rssi >= 0) null else {
            val f = if (android.os.Build.VERSION.SDK_INT >= 21) i.frequency else 0
            rssi to when { f in 5000..5999 -> "5GHz"; f in 5925..7125 -> "6GHz"; f in 2400..2500 -> "2.4GHz"; else -> "" }
        }
    } catch (_: Throwable) { null }

    /** Mobile: dBm (or null) and level 0..4. */
    fun cellSignal(ctx: Context): Pair<Int?, Int>? = try {
        if (android.os.Build.VERSION.SDK_INT < 28) null else {
            val tm = ctx.getSystemService(Context.TELEPHONY_SERVICE) as android.telephony.TelephonyManager
            val s = tm.signalStrength
            if (s == null) null else {
                val dbm = if (android.os.Build.VERSION.SDK_INT >= 29) s.cellSignalStrengths.firstOrNull()?.dbm?.takeIf { it in -150..-20 } else null
                dbm to s.level
            }
        }
    } catch (_: Throwable) { null }
}

/** Finds Cloudflare edge IPs that complete a real TLS + HTTP request from this network. */
object CleanIp {
    data class Hit(val ip: String, val ms: Long, val colo: String)

    // Cloudflare's published IPv4 ranges (cloudflare.com/ips-v4)
    private val RANGES = listOf("173.245.48.0/20", "103.21.244.0/22", "103.22.200.0/22", "103.31.4.0/22", "141.101.64.0/18",
        "108.162.192.0/18", "190.93.240.0/20", "188.114.96.0/20", "197.234.240.0/22", "198.41.128.0/17", "162.158.0.0/15",
        "104.16.0.0/13", "104.24.0.0/14", "172.64.0.0/13", "131.0.72.0/22")

    private fun randomIp(r: java.util.Random): String {
        val (base, bits) = RANGES[r.nextInt(RANGES.size)].split("/").let { it[0] to it[1].toInt() }
        val b = base.split(".").map { it.toInt() }
        val start = (b[0].toLong() shl 24) or (b[1].toLong() shl 16) or (b[2].toLong() shl 8) or b[3].toLong()
        val size = 1L shl (32 - bits)
        val v = start + 1 + (r.nextDouble() * (size - 2)).toLong()
        return "${(v shr 24) and 0xff}.${(v shr 16) and 0xff}.${(v shr 8) and 0xff}.${v and 0xff}"
    }

    /** TLS handshake + GET /cdn-cgi/trace through [ip]; returns time of the handshake and the edge location, or null. */
    fun check(ip: String): Hit? = try {
        val host = "speed.cloudflare.com"
        Socket().use { raw ->
            raw.tcpNoDelay = true
            raw.connect(InetSocketAddress(ip, 443), 1500)
            raw.soTimeout = 2500
            val t0 = System.nanoTime()
            val f = javax.net.ssl.SSLSocketFactory.getDefault() as javax.net.ssl.SSLSocketFactory
            (f.createSocket(raw, host, 443, true) as javax.net.ssl.SSLSocket).use { s ->
                s.startHandshake()
                val ms = (System.nanoTime() - t0) / 1_000_000
                s.outputStream.write("GET /cdn-cgi/trace HTTP/1.1\r\nHost: $host\r\nConnection: close\r\n\r\n".toByteArray())
                s.outputStream.flush()
                val body = s.inputStream.readBytes().toString(Charsets.UTF_8)
                if (!body.contains("h=$host")) null
                else Hit(ip, ms, Regex("colo=([A-Z]{3})").find(body)?.groupValues?.get(1) ?: "")
            }
        }
    } catch (_: Throwable) { null }

    /** Tests [count] random IPs with [threads] in parallel; stops early after [want] good ones. */
    fun scan(count: Int = 400, want: Int = 15, threads: Int = 32, cancel: () -> Boolean, progress: (done: Int, found: Int) -> Unit): List<Hit> {
        val r = java.util.Random()
        val ips = java.util.concurrent.ConcurrentLinkedQueue((0 until count).map { randomIp(r) }.distinct())
        val hits = java.util.Collections.synchronizedList(ArrayList<Hit>())
        val done = java.util.concurrent.atomic.AtomicInteger(0)
        val ths = (0 until threads).map {
            Thread {
                while (!cancel() && hits.size < want) {
                    val ip = ips.poll() ?: break
                    check(ip)?.let { hits.add(it) }
                    progress(done.incrementAndGet(), hits.size)
                }
            }.also { it.isDaemon = true; it.start() }
        }
        ths.forEach { try { it.join() } catch (_: Throwable) {} }
        return synchronized(hits) { hits.sortedBy { it.ms } }
    }

    /** Puts [ip] in place of the server address of a vless / vmess / trojan / ss link, keeping the old host as SNI. Null if not possible. */
    fun withIp(cfg: String, ip: String): String? = try {
        val c = cfg.trim()
        when {
            c.startsWith("vmess://") -> {
                val raw = c.removePrefix("vmess://").substringBefore("#")
                val j = org.json.JSONObject(String(android.util.Base64.decode(raw, android.util.Base64.DEFAULT)))
                val old = j.optString("add")
                j.put("add", ip)
                if (j.optString("host").isEmpty() && !old.isIpLike()) j.put("host", old)
                if (j.optString("sni").isEmpty() && j.optString("tls") == "tls" && !old.isIpLike()) j.put("sni", old)
                j.put("ps", j.optString("ps") + " · " + ip)
                "vmess://" + android.util.Base64.encodeToString(j.toString().toByteArray(), android.util.Base64.NO_WRAP)
            }
            Regex("^(vless|trojan|ss)://").containsMatchIn(c) && c.contains("@") -> {
                val m = Regex("^([a-z]+://[^@]+@)(\\[[^\\]]+\\]|[^:/?#]+)(.*)$", RegexOption.DOT_MATCHES_ALL).find(c) ?: return null
                val (pre, old, rest0) = m.destructured
                var rest = rest0
                if (!old.isIpLike()) {
                    val q = rest.substringAfter("?", "").substringBefore("#")
                    val add = ArrayList<String>()
                    if (!Regex("(^|&)sni=").containsMatchIn(q) && !Regex("(^|&)security=none").containsMatchIn(q)) add.add("sni=$old")
                    if (!Regex("(^|&)host=").containsMatchIn(q)) add.add("host=$old")
                    if (add.isNotEmpty()) {
                        rest = if (rest.contains("?")) rest.replaceFirst("?", "?" + add.joinToString("&") + "&")
                        else { val hash = rest.indexOf("#"); if (hash >= 0) rest.substring(0, hash) + "?" + add.joinToString("&") + rest.substring(hash) else rest + "?" + add.joinToString("&") }
                    }
                }
                pre + ip + rest
            }
            else -> null
        }
    } catch (_: Throwable) { null }

    private fun String.isIpLike() = Regex("^[0-9.]+$|^\\[?[0-9a-fA-F:]+\\]?$").matches(this)
}

/** Game mode: Do Not Disturb (priority only) while playing; restores the old setting afterwards. */
object GameMode {
    private fun p(c: Context) = c.getSharedPreferences("s", Context.MODE_PRIVATE)
    fun enabled(c: Context) = p(c).getBoolean("gmode", false)
    fun granted(c: Context): Boolean = try {
        android.os.Build.VERSION.SDK_INT >= 23 && (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).isNotificationPolicyAccessGranted
    } catch (_: Throwable) { false }
    fun on(c: Context) {
        try {
            if (!enabled(c) || !granted(c) || p(c).getBoolean("gm_on", false)) return
            val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            p(c).edit().putInt("gm_prev", nm.currentInterruptionFilter).putBoolean("gm_on", true).apply()
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        } catch (_: Throwable) {}
    }
    fun off(c: Context) {
        try {
            if (!p(c).getBoolean("gm_on", false)) return
            val prev = p(c).getInt("gm_prev", NotificationManager.INTERRUPTION_FILTER_ALL)
            p(c).edit().putBoolean("gm_on", false).apply()
            if (granted(c)) (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .setInterruptionFilter(if (prev == NotificationManager.INTERRUPTION_FILTER_UNKNOWN) NotificationManager.INTERRUPTION_FILTER_ALL else prev)
        } catch (_: Throwable) {}
    }
}
