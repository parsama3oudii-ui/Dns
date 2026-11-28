package com.parsa.dnsgame

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.hardware.Camera
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.Base64
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLDecoder

/** A saved VPN profile: name, kind (wg, vless, vmess, trojan, ss, json) and a full Xray config. */
data class Profile(val name: String, val kind: String, val config: String)

object Profiles {
    private fun p(c: Context) = c.getSharedPreferences("s", Context.MODE_PRIVATE)
    fun all(c: Context): MutableList<Profile> {
        val a = try { JSONArray(p(c).getString("profiles", "[]")) } catch (e: Exception) { JSONArray() }
        return (0 until a.length()).map { val o = a.getJSONObject(it); Profile(o.optString("n"), o.optString("k"), o.optString("c")) }.toMutableList()
    }
    fun save(c: Context, l: List<Profile>) {
        val a = JSONArray(); l.forEach { a.put(JSONObject().put("n", it.name).put("k", it.kind).put("c", it.config)) }
        p(c).edit().putString("profiles", a.toString()).apply()
    }
    fun add(c: Context, n: List<Profile>) { val l = all(c); n.forEach { x -> if (l.none { it.config == x.config }) l.add(0, x) }; save(c, l) }
}

object Links {
    private fun dec(s: String) = try { URLDecoder.decode(s, "UTF-8") } catch (e: Exception) { s }
    private fun b64(s: String): String {
        val t = s.trim().replace('-', '+').replace('_', '/').replace("\n", "").replace("\r", "")
        val pad = t + "=".repeat((4 - t.length % 4) % 4)
        return String(Base64.decode(pad, Base64.DEFAULT), Charsets.UTF_8)
    }
    private fun query(q: String): Map<String, String> = q.split('&').filter { '=' in it }.associate { dec(it.substringBefore('=')).lowercase() to dec(it.substringAfter('=')) }

    fun wrap(out: JSONObject): String = JSONObject()
        .put("log", JSONObject().put("loglevel", "warning"))
        .put("dns", JSONObject().put("servers", JSONArray().put("1.1.1.1").put("8.8.8.8")))
        .put("inbounds", JSONArray().put(inbound()))
        .put("outbounds", JSONArray().put(out.put("tag", "proxy")).put(JSONObject().put("protocol", "freedom").put("tag", "direct")))
        .toString()

    fun inbound(): JSONObject = JSONObject().put("tag", "socks").put("listen", "127.0.0.1").put("port", 10808).put("protocol", "socks")
        .put("settings", JSONObject().put("udp", true).put("auth", "noauth"))
        .put("sniffing", JSONObject().put("enabled", true).put("destOverride", JSONArray().put("http").put("tls")))

    /** Stream settings shared by vless, vmess and trojan. */
    private fun stream(net0: String, sec: String, q: Map<String, String>): JSONObject {
        val net = when (net0.lowercase()) { "", "raw" -> "tcp"; "splithttp" -> "xhttp"; else -> net0.lowercase() }
        val host = q["host"] ?: ""; val path = q["path"] ?: ""
        val st = JSONObject().put("network", net).put("security", if (sec.isEmpty()) "none" else sec)
        val sni = q["sni"] ?: q["peer"] ?: host
        val fp = q["fp"] ?: ""
        when (sec) {
            "tls" -> st.put("tlsSettings", JSONObject().apply {
                if (sni.isNotEmpty()) put("serverName", sni)
                if (fp.isNotEmpty()) put("fingerprint", fp)
                q["alpn"]?.takeIf { it.isNotEmpty() }?.let { put("alpn", JSONArray(it.split(','))) }
                if (q["allowinsecure"] == "1" || q["insecure"] == "1") put("allowInsecure", true)
            })
            "reality" -> st.put("realitySettings", JSONObject().apply {
                put("serverName", sni); put("fingerprint", fp.ifEmpty { "chrome" })
                put("publicKey", q["pbk"] ?: ""); put("shortId", q["sid"] ?: "")
                q["spx"]?.let { put("spiderX", it) }
            })
        }
        when (net) {
            "ws" -> st.put("wsSettings", JSONObject().put("path", path.ifEmpty { "/" }).put("host", host))
            "grpc" -> st.put("grpcSettings", JSONObject().put("serviceName", q["servicename"] ?: path).put("multiMode", q["mode"] == "multi"))
            "httpupgrade" -> st.put("httpupgradeSettings", JSONObject().put("path", path.ifEmpty { "/" }).put("host", host))
            "xhttp" -> st.put("xhttpSettings", JSONObject().put("path", path.ifEmpty { "/" }).put("host", host).put("mode", q["mode"] ?: "auto"))
            "tcp" -> if ((q["headertype"] ?: q["type_header"]) == "http") st.put("tcpSettings", JSONObject().put("header", JSONObject().put("type", "http")
                .put("request", JSONObject().put("path", JSONArray().put(path.ifEmpty { "/" })).put("headers", JSONObject().put("Host", JSONArray(host.split(',').filter { it.isNotEmpty() }))))))
        }
        return st
    }

    private fun hostPort(hp: String): Pair<String, Int> {
        val h = hp.trim()
        return if (h.startsWith("[")) h.substring(1, h.indexOf(']')) to h.substringAfterLast(':').toInt()
        else h.substringBeforeLast(':') to h.substringAfterLast(':').toInt()
    }

    private fun one(line: String): Profile? = try {
        val s = line.trim()
        val name0 = if ('#' in s) dec(s.substringAfter('#')) else ""
        val body = s.substringBefore('#')
        when {
            s.startsWith("vless://", true) || s.startsWith("trojan://", true) -> {
                val vless = s.startsWith("vless", true)
                val rest = body.substringAfter("://")
                val user = dec(rest.substringBefore('@'))
                val (host, port) = hostPort(rest.substringAfter('@').substringBefore('?').substringBefore('/'))
                val q = if ('?' in rest) query(rest.substringAfter('?')) else emptyMap()
                val sec = q["security"] ?: if (vless) "none" else "tls"
                val out = if (vless) JSONObject().put("protocol", "vless").put("settings", JSONObject().put("vnext", JSONArray().put(JSONObject()
                        .put("address", host).put("port", port).put("users", JSONArray().put(JSONObject().put("id", user).put("encryption", q["encryption"] ?: "none")
                            .apply { q["flow"]?.takeIf { it.isNotEmpty() }?.let { put("flow", it) } })))))
                    else JSONObject().put("protocol", "trojan").put("settings", JSONObject().put("servers", JSONArray().put(JSONObject().put("address", host).put("port", port).put("password", user))))
                out.put("streamSettings", stream(q["type"] ?: "tcp", sec, q))
                Profile(name0.ifEmpty { "$host:$port" }, if (vless) "VLESS" else "Trojan", wrap(out))
            }
            s.startsWith("vmess://", true) -> {
                val j = JSONObject(b64(s.substring(8).substringBefore('#')))
                val host = j.optString("add"); val port = j.optString("port").toInt()
                val q = mutableMapOf("host" to j.optString("host"), "path" to j.optString("path"), "sni" to j.optString("sni"), "alpn" to j.optString("alpn"),
                    "fp" to j.optString("fp"), "headertype" to j.optString("type"), "servicename" to j.optString("path")).filterValues { it.isNotEmpty() }
                val out = JSONObject().put("protocol", "vmess").put("settings", JSONObject().put("vnext", JSONArray().put(JSONObject().put("address", host).put("port", port)
                    .put("users", JSONArray().put(JSONObject().put("id", j.optString("id")).put("alterId", j.optString("aid", "0").toIntOrNull() ?: 0).put("security", j.optString("scy").ifEmpty { "auto" }))))))
                out.put("streamSettings", stream(j.optString("net"), if (j.optString("tls") == "tls") "tls" else "", q))
                Profile(j.optString("ps").ifEmpty { "$host:$port" }, "VMess", wrap(out))
            }
            s.startsWith("ss://", true) -> {
                var rest = body.substring(5).substringBefore('?').trimEnd('/')
                if ('@' !in rest) rest = b64(rest)
                val ui = rest.substringBeforeLast('@'); val cred = if (':' in ui) dec(ui) else b64(ui)
                val (host, port) = hostPort(rest.substringAfterLast('@'))
                val out = JSONObject().put("protocol", "shadowsocks").put("settings", JSONObject().put("servers", JSONArray().put(JSONObject()
                    .put("address", host).put("port", port).put("method", cred.substringBefore(':')).put("password", cred.substringAfter(':')))))
                Profile(name0.ifEmpty { "$host:$port" }, "SS", wrap(out))
            }
            else -> null
        }
    } catch (e: Exception) { null }

    /** Reads links, a subscription (base64 list), or a full Xray JSON config. */
    fun parse(text: String, fileName: String = ""): List<Profile> {
        val t = text.trim()
        if (t.startsWith("{")) return try {
            val j = JSONObject(t)
            if (!j.has("outbounds")) emptyList() else {
                j.put("inbounds", JSONArray().put(inbound()))
                listOf(Profile(j.optString("remarks").ifEmpty { fileName.ifEmpty { "JSON" } }, "JSON", j.toString()))
            }
        } catch (e: Exception) { emptyList() }
        if ("[Interface]" in t) return listOfNotNull(wireguard(t, fileName))
        var lines = t.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.none { "://" in it }) lines = try { b64(t).lines().map { it.trim() }.filter { it.isNotEmpty() } } catch (e: Exception) { emptyList() }
        return lines.mapNotNull { one(it) }
    }

    fun wireguard(text: String, fileName: String = ""): Profile? = try {
        val iface = HashMap<String, String>(); val peer = HashMap<String, String>(); var sec = ""
        text.lines().forEach { l0 ->
            val l = l0.substringBefore('#').trim()
            if (l.startsWith("[")) sec = l.lowercase()
            else if ('=' in l) { val k = l.substringBefore('=').trim().lowercase(); val v = l.substringAfter('=').trim()
                if (sec == "[interface]") iface[k] = v else if (sec == "[peer]" && k !in peer) peer[k] = v }
        }
        val addr = JSONArray((iface["address"] ?: "").split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { if ('/' in it) it else if (':' in it) "$it/128" else "$it/32" })
        val p = JSONObject().put("publicKey", peer["publickey"]).put("endpoint", peer["endpoint"])
            .put("allowedIPs", JSONArray().put("0.0.0.0/0").put("::/0"))
        peer["presharedkey"]?.let { p.put("preSharedKey", it) }
        peer["persistentkeepalive"]?.toIntOrNull()?.let { p.put("keepAlive", it) }
        val st = JSONObject().put("secretKey", iface["privatekey"]).put("address", addr).put("peers", JSONArray().put(p))
            .put("mtu", iface["mtu"]?.toIntOrNull() ?: 1280).put("noKernelTun", true)
        (iface["reserved"] ?: peer["reserved"])?.let { r -> st.put("reserved", JSONArray(r.split(',').map { it.trim().toInt() })) }
        if (iface["privatekey"].isNullOrEmpty() || peer["publickey"].isNullOrEmpty() || peer["endpoint"].isNullOrEmpty()) null
        else Profile(fileName.substringBeforeLast('.').ifEmpty { peer["endpoint"]!! }, "WireGuard", wrap(JSONObject().put("protocol", "wireguard").put("settings", st)))
    } catch (e: Exception) { null }
}

object Qr {
    fun decode(bmp: Bitmap): String? {
        var b = bmp
        if (b.width > 1600 || b.height > 1600) { val k = 1600f / maxOf(b.width, b.height); b = Bitmap.createScaledBitmap(b, (b.width * k).toInt(), (b.height * k).toInt(), true) }
        val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        val src = com.google.zxing.RGBLuminanceSource(b.width, b.height, px)
        val hints = mapOf(com.google.zxing.DecodeHintType.TRY_HARDER to true)
        return try { com.google.zxing.qrcode.QRCodeReader().decode(com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(src)), hints).text }
        catch (e: Exception) { try { com.google.zxing.qrcode.QRCodeReader().decode(com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(com.google.zxing.InvertedLuminanceSource(src))), hints).text } catch (e2: Exception) { null } }
    }
}

/** Live camera QR scanner; returns the text as extra "qr". */
@Suppress("DEPRECATION")
class ScanActivity : Activity(), SurfaceHolder.Callback, Camera.PreviewCallback {
    private var cam: Camera? = null
    @Volatile private var busy = false
    private val reader = com.google.zxing.qrcode.QRCodeReader()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val sv = SurfaceView(this); sv.holder.addCallback(this)
        val root = FrameLayout(this); root.addView(sv)
        try { root.addView(scanOverlay(), FrameLayout.LayoutParams(-1, -1)) } catch (_: Throwable) {
            root.addView(TextView(this).apply {
                text = if (getSharedPreferences("s", MODE_PRIVATE).getInt("lang", 0) == 0) "کد QR کانفیگ رو جلوی دوربین بگیر" else "Point the camera at the config QR code"
                setTextColor(-1); textSize = 16f; gravity = Gravity.CENTER; setBackgroundColor(0x99000000.toInt()); setPadding(0, 40, 0, 40)
            }, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM)) }
        setContentView(root)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    /** App-styled overlay: dimmed frame with accent viewfinder corners + scan line, and a card with Vazirmatn text and a cancel button. */
    private fun scanOverlay(): android.view.View {
        val lang = getSharedPreferences("s", MODE_PRIVATE).getInt("lang", 0)
        fun t(fa: String, en: String, zh: String) = when (lang) { 1 -> en; 2 -> zh; else -> fa }
        val pal = Theme.get(Theme.index(this), Theme.dark(this))
        val r1 = android.graphics.Color.parseColor(pal.r1); val acL = android.graphics.Color.parseColor(pal.acL); val acD = android.graphics.Color.parseColor(pal.acD)
        val card = android.graphics.Color.parseColor(pal.card); val fg = android.graphics.Color.parseColor(pal.fg); val grey = android.graphics.Color.parseColor(pal.grey)
        val fb = try { android.graphics.Typeface.createFromAsset(assets, "fonts/Vazirmatn-Bold.ttf") } catch (_: Throwable) { null }
        val fr = try { android.graphics.Typeface.createFromAsset(assets, "fonts/Vazirmatn-Regular.ttf") } catch (_: Throwable) { fb }
        try { window.statusBarColor = android.graphics.Color.BLACK } catch (_: Throwable) {}
        val f = FrameLayout(this)
        f.addView(object : android.view.View(this) {
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG); val t0 = System.currentTimeMillis()
            override fun onDraw(c: android.graphics.Canvas) {
                try {
                    val w = width.toFloat(); val h = height.toFloat(); val s = minOf(w, h) * 0.68f
                    val l = (w - s) / 2; val tp = h * 0.40f - s / 2
                    val hole = android.graphics.RectF(l, tp, l + s, tp + s)
                    p.style = android.graphics.Paint.Style.FILL; p.color = 0x99000000.toInt()
                    c.drawRect(0f, 0f, w, hole.top, p); c.drawRect(0f, hole.bottom, w, h, p); c.drawRect(0f, hole.top, hole.left, hole.bottom, p); c.drawRect(hole.right, hole.top, w, hole.bottom, p)
                    p.style = android.graphics.Paint.Style.STROKE; p.strokeCap = android.graphics.Paint.Cap.ROUND
                    p.color = android.graphics.Color.argb(70, 255, 255, 255); p.strokeWidth = 2f; c.drawRoundRect(hole, s * 0.06f, s * 0.06f, p)
                    val k = s * 0.16f; p.strokeWidth = dp(4).toFloat(); p.color = r1
                    p.setShadowLayer(dp(8).toFloat(), 0f, 0f, r1)
                    c.drawLine(hole.left, hole.top + k, hole.left, hole.top, p); c.drawLine(hole.left, hole.top, hole.left + k, hole.top, p)
                    c.drawLine(hole.right - k, hole.top, hole.right, hole.top, p); c.drawLine(hole.right, hole.top, hole.right, hole.top + k, p)
                    c.drawLine(hole.left, hole.bottom - k, hole.left, hole.bottom, p); c.drawLine(hole.left, hole.bottom, hole.left + k, hole.bottom, p)
                    c.drawLine(hole.right - k, hole.bottom, hole.right, hole.bottom, p); c.drawLine(hole.right, hole.bottom - k, hole.right, hole.bottom, p)
                    p.clearShadowLayer()
                    val ph = ((System.currentTimeMillis() - t0) % 2000L) / 2000f
                    val y = hole.top + s * (if (ph < 0.5f) ph * 2 else 2 - ph * 2)
                    p.style = android.graphics.Paint.Style.FILL
                    p.shader = android.graphics.LinearGradient(hole.left, 0f, hole.right, 0f, intArrayOf(android.graphics.Color.TRANSPARENT, acL, android.graphics.Color.TRANSPARENT), null, android.graphics.Shader.TileMode.CLAMP)
                    c.drawRect(hole.left + s * 0.04f, y - 1.5f, hole.right - s * 0.04f, y + 1.5f, p); p.shader = null
                    postInvalidateOnAnimation()
                } catch (_: Throwable) {}
            }
        }, FrameLayout.LayoutParams(-1, -1))
        val box = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(dp(18), dp(14), dp(18), dp(16))
            background = android.graphics.drawable.GradientDrawable().apply { setColor(card); cornerRadius = dp(22).toFloat(); setStroke(dp(1), r1) }
            layoutDirection = if (lang == 0) android.view.View.LAYOUT_DIRECTION_RTL else android.view.View.LAYOUT_DIRECTION_LTR }
        val title = android.text.SpannableStringBuilder()
        try { val px = dp(22); title.append("o", IconSpan(IconDrawable("camera", r1), px), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE).append("  ") } catch (_: Throwable) {}
        title.append(t("اسکن QR کانفیگ", "Scan config QR", "扫描配置二维码"))
        box.addView(TextView(this).apply { text = title; typeface = fb; textSize = 16f; setTextColor(r1) })
        box.addView(TextView(this).apply { text = t("کد QR کانفیگ رو داخل کادر نگه دار؛ خودکار خونده می‌شه.", "Keep the config QR inside the frame; it is read automatically.", "将配置二维码置于框内，将自动识别。")
            typeface = fr; textSize = 12.5f; setTextColor(grey); setPadding(0, dp(4), 0, dp(10)) })
        box.addView(TextView(this).apply { text = t("لغو", "Cancel", "取消"); typeface = fb; textSize = 15f; setTextColor(android.graphics.Color.WHITE); gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(acL, r1, acD)).apply { cornerRadius = dp(14).toFloat() }
            setOnClickListener { setResult(RESULT_CANCELED); release(); finish() } }, android.widget.LinearLayout.LayoutParams(-1, dp(46)))
        f.addView(box, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(dp(14), 0, dp(14), dp(22)) })
        return f
    }

    override fun surfaceCreated(h: SurfaceHolder) {
        try {
            val c = Camera.open(); cam = c
            c.setDisplayOrientation(90)
            val ps = c.parameters
            if (ps.supportedFocusModes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) ps.focusMode = Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE
            val sz = ps.supportedPreviewSizes.filter { it.width <= 1920 }.maxByOrNull { it.width * it.height }
            if (sz != null) ps.setPreviewSize(sz.width, sz.height)
            c.parameters = ps
            c.setPreviewDisplay(h); c.setPreviewCallback(this); c.startPreview()
        } catch (e: Exception) { setResult(RESULT_CANCELED); finish() }
    }
    override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) {}
    override fun surfaceDestroyed(h: SurfaceHolder) { release() }

    override fun onPreviewFrame(data: ByteArray, camera: Camera) {
        if (busy) return; busy = true
        val s = camera.parameters.previewSize; val w = s.width; val h = s.height
        Thread {
            val txt = try {
                val src = com.google.zxing.PlanarYUVLuminanceSource(data, w, h, 0, 0, w, h, false)
                reader.decode(com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(src))).text
            } catch (e: Exception) { null } finally { reader.reset() }
            runOnUiThread {
                if (txt != null && !isFinishing) { setResult(RESULT_OK, Intent().putExtra("qr", txt)); release(); finish() }
                else busy = false
            }
        }.start()
    }

    private fun release() { try { cam?.setPreviewCallback(null); cam?.stopPreview(); cam?.release() } catch (_: Exception) {}; cam = null }
    override fun onPause() { super.onPause(); release(); finish() }
}

/** Runs Xray (socks on 10808) and routes the phone through it with hev-socks5-tunnel. */
class ProxyVpnService : VpnService() {
    companion object {
        @Volatile var active: String? = null
        @Volatile var kind = ""
        @Volatile var since = 0L
        @Volatile var error: String? = null
        @Volatile var ready = false
        @Volatile var lastDelay = -1L
        private val history = ArrayList<Pair<Long, Long>>()
        fun addHistory(v: Long) { synchronized(history) { history.add(System.currentTimeMillis() to v); val cut = System.currentTimeMillis() - 65_000; while (history.isNotEmpty() && history[0].first < cut) history.removeAt(0) } }
        fun historySnapshot(): List<Pair<Long, Long>> = synchronized(history) { history.toList() }
        @Volatile var current: Profile? = null
        @Volatile var switched: String? = null
        @Volatile private var core: libv2ray.CoreController? = null
        fun start(ctx: Context, p: Profile) {
            File(ctx.filesDir, "xray.json").writeText(p.config)
            current = p; ready = false
            ctx.startService(Intent(ctx, ProxyVpnService::class.java).putExtra("n", p.name).putExtra("k", p.kind))
        }
        fun stop(ctx: Context) { active = null; ready = false; ctx.startService(Intent(ctx, ProxyVpnService::class.java).setAction("stop")) }
        private val cb = object : libv2ray.CoreCallbackHandler {
            override fun startup(): Long = 0
            override fun shutdown(): Long = 0
            override fun onEmitStatus(p0: Long, p1: String?): Long = 0
        }
        @Volatile private var envReady = false
        fun env(ctx: Context) { if (!envReady) { libv2ray.Libv2ray.initCoreEnv(ctx.filesDir.absolutePath, ""); envReady = true } }
        /** Real delay through the profile, in ms, or -1. Runs on the caller's thread. */
        fun delay(ctx: Context, p: Profile): Long = try { env(ctx); libv2ray.Libv2ray.measureOutboundDelay(p.config, "https://www.gstatic.com/generate_204") } catch (e: Throwable) { -1L }
    }

    private var tun: ParcelFileDescriptor? = null
    @Volatile private var monitor: Thread? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "stop") { Thread { shutdown(); stopSelf() }.start(); return START_NOT_STICKY }
        val name = intent?.getStringExtra("n") ?: return START_NOT_STICKY
        val k = intent.getStringExtra("k") ?: ""
        if (DnsVpnService.active != null) { DnsVpnService.stop(this); DnsVpnService.active = null }
        launch(name, k)
        return START_STICKY
    }

    private fun launch(name: String, k: String) {
        error = null; active = name; kind = k; since = System.currentTimeMillis(); ready = false; lastDelay = -1L; synchronized(history) { history.clear() }
        Thread {
            try {
                shutdown(keepState = true)
                env(this)
                val c = libv2ray.Libv2ray.newCoreController(cb); core = c
                c.startLoop(File(filesDir, "xray.json").readText(), 0)
                val bld = Builder().setSession("DNS").setMtu(8500)
                    .addAddress("198.18.0.1", 32).addRoute("0.0.0.0", 0)
                    .addDnsServer("198.18.0.2")
                    .addDisallowedApplication(packageName)
                val t = bld.establish() ?: throw IllegalStateException("VPN permission")
                tun = t
                val conf = File(filesDir, "hev.yml")
                conf.writeText("tunnel:\n  mtu: 8500\n  ipv4: 198.18.0.1\nsocks5:\n  port: 10808\n  address: 127.0.0.1\n  udp: 'udp'\nmapdns:\n  address: 198.18.0.2\n  port: 53\n  network: 100.64.0.0\n  netmask: 255.192.0.0\n  cache-size: 10000\nmisc:\n  task-stack-size: 81920\n  log-level: error\n")
                hev.htproxy.TProxyService.TProxyStartService(conf.absolutePath, t.fd)
                ready = true
                notifyOn(name, k)
                try { DnsWidget.update(this) } catch (_: Throwable) {}
                startMonitor()
            } catch (e: Throwable) {
                error = e.message ?: e.toString(); active = null; ready = false
                shutdown(); stopSelf()
            }
        }.start()
    }

    /** Real delay through the running tunnel (socks 10808), ms or -1. */
    private fun tunnelDelay(): Long = try {
        val c = java.net.URL("https://www.gstatic.com/generate_204").openConnection(java.net.Proxy(java.net.Proxy.Type.SOCKS, java.net.InetSocketAddress("127.0.0.1", 10808))) as java.net.HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000; c.useCaches = false
        val t0 = System.nanoTime(); val code = c.responseCode; c.disconnect()
        if (code in 200..399) (System.nanoTime() - t0) / 1_000_000 else -1L
    } catch (_: Throwable) { -1L }

    /** Checks the tunnel every 30s; after 2 failures in a row switches to the healthiest other profile of the same tab. */
    private fun startMonitor() {
        if (monitor?.isAlive == true) return
        monitor = Thread {
            var fails = 0
            try {
                var n = 0
                while (!Thread.currentThread().isInterrupted) {
                    Thread.sleep(if (n == 0) 1500 else 5_000)
                    if (active == null) break
                    if (!ready) continue
                    n++
                    val d = tunnelDelay(); lastDelay = d; addHistory(d)
                    // refresh the notification so it times out by itself if the app dies
                    if (n % 2 == 0) { val a = active; if (a != null) notifyOn(a, kind) }
                    if (n % 6 == 0) try { DnsWidget.update(this); Usage.sample(this) } catch (_: Throwable) {}
                    if (d > 0) { fails = 0; continue }
                    fails++
                    val on = getSharedPreferences("s", MODE_PRIVATE).getBoolean("failover", true)
                    if (fails < 6 || !on) continue
                    fails = 0
                    val cur = current ?: continue
                    val wg = cur.kind == "WireGuard"
                    val cands = Profiles.all(this).filter { (it.kind == "WireGuard") == wg && it.config != cur.config }.take(12)
                    if (cands.isEmpty()) continue
                    val res = java.util.concurrent.ConcurrentHashMap<Profile, Long>()
                    val q = java.util.concurrent.ConcurrentLinkedQueue(cands)
                    val ths = (0 until minOf(4, cands.size)).map { Thread { while (true) { val p = q.poll() ?: break; val x = delay(this, p); if (x > 0) res[p] = x } }.also { it.start() } }
                    ths.forEach { it.join(60_000) }
                    if (active == null) break
                    val best = res.entries.minByOrNull { it.value }?.key ?: continue
                    switchTo(best)
                }
            } catch (_: InterruptedException) {} catch (_: Throwable) {}
        }.also { it.isDaemon = true; it.start() }
    }

    private fun switchTo(p: Profile) {
        try {
            File(filesDir, "xray.json").writeText(p.config)
            current = p; switched = p.name
            getSharedPreferences("s", MODE_PRIVATE).edit().putString(if (p.kind == "WireGuard") "selwg" else "selcfg", p.config.hashCode().toString()).apply()
            val fa = getSharedPreferences("s", MODE_PRIVATE).getInt("lang", 0) == 0
            android.os.Handler(mainLooper).post { try { android.widget.Toast.makeText(this, (if (fa) "اتصال قطع شد؛ خودکار رفتم روی " else "Connection failed; switched to ") + p.name, android.widget.Toast.LENGTH_LONG).show() } catch (_: Throwable) {} }
            launch(p.name, p.kind)
        } catch (_: Throwable) {}
    }

    private fun notifyOn(name: String, k: String) {
        if (active == null) return
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel("ping") == null)
            nm.createNotificationChannel(NotificationChannel("ping", "Ping", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        @Suppress("DEPRECATION")
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "ping") else Notification.Builder(this)
        val fa = getSharedPreferences("s", MODE_PRIVATE).getInt("lang", 0) == 0
        val stopPi = PendingIntent.getService(this, 81, Intent(this, ProxyVpnService::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val icon = if (k == "WireGuard") "🔐" else "🛡"
        val big = "$icon  " + (if (fa) "نوع: " else "Type: ") + k + "\n📄  " + (if (fa) "نام: " else "Name: ") + name + "\n🟢  " + (if (fa) "وضعیت: وصل" else "Status: connected") + (if (switched == name) "\n🔁  " + (if (fa) "تعویض خودکار (سرور قبلی از کار افتاد)" else "Auto-switched (previous server failed)") else "")
        val lg = try { android.graphics.BitmapFactory.decodeResource(resources, R.drawable.ic_launcher) } catch (_: Throwable) { null }
        @Suppress("DEPRECATION")
        try { nm.notify(8, b.setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("🟢  " + (if (fa) "$k وصل" else "$k connected"))
            .setContentText("$icon  " + name)
            .setStyle(Notification.BigTextStyle().bigText(big).setSummaryText(k))
            .setLargeIcon(lg).setColor(Theme.accent(this))
            .setWhen(since).setShowWhen(true).setUsesChronometer(true)
            .addAction(Notification.Action.Builder(null, if (fa) "⏹  قطع اتصال" else "⏹  Disconnect", stopPi).build())
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(pi).also { if (Build.VERSION.SDK_INT >= 26) it.setTimeoutAfter(25_000) }.build()) } catch (_: Exception) {}
        if (active == null) try { nm.cancel(8) } catch (_: Exception) {}
    }

    @Synchronized private fun shutdown(keepState: Boolean = false) {
        try { hev.htproxy.TProxyService.TProxyStopService() } catch (_: Throwable) {}
        try { core?.stopLoop() } catch (_: Throwable) {}
        core = null
        try { tun?.close() } catch (_: Exception) {}
        tun = null
        if (!keepState) { active = null; ready = false; monitor?.interrupt(); monitor = null; try { DnsWidget.update(this) } catch (_: Throwable) {}; try { (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(8) } catch (_: Exception) {}
            try { val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager; val h = android.os.Handler(android.os.Looper.getMainLooper())
                longArrayOf(400, 1500, 4000).forEach { d -> h.postDelayed({ try { if (active == null) nm.cancel(8) } catch (_: Throwable) {} }, d) } } catch (_: Throwable) {} }
    }

    override fun onRevoke() { shutdown(); stopSelf() }
    override fun onDestroy() { shutdown(); super.onDestroy() }
}
