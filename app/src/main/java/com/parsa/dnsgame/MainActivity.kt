package com.parsa.dnsgame

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.VpnService
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.*
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

@Volatile var LANG = 0
fun T(fa: String, en: String, zh: String) = when (LANG) { 1 -> en; 2 -> zh; else -> fa }
@Volatile var MAX_PING = 150L
@Volatile var DNS_COUNT = 50
@Volatile var USE_PUBLIC = true
@Volatile var COUNTRY = "ir"
@Volatile var IP_MODE = 0
val COUNTRIES = listOf(
    Triple("ir", "🇮🇷", listOf("ایران", "Iran", "伊朗")),
)
val OPENDNS = listOf(
    "208.67.222.222" to "OpenDNS", "208.67.220.220" to "OpenDNS",
    "208.67.222.220" to "OpenDNS", "208.67.220.222" to "OpenDNS",
    "208.67.222.123" to "OpenDNS FamilyShield", "208.67.220.123" to "OpenDNS FamilyShield",
    "208.67.222.2" to "OpenDNS Sandbox", "208.67.220.2" to "OpenDNS Sandbox",
)
val GLOBAL = setOf("Cloudflare", "Google", "Quad9", "OpenDNS", "AdGuard", "Control D", "CleanBrowsing", "Yandex", "Level3", "UltraDNS")

data class Game(val fa: String, val en: String, val zh: String, val domains: List<String>, val pkgs: List<String> = emptyList()) { val name get() = T(fa, en, zh) }

val GAMES = listOf(
    Game("پابجی موبایل", "PUBG Mobile", "和平精英/PUBG M", listOf("pubgmobile.com", "www.pubgmobile.com", "pubgmobile.proximabeta.com"), listOf("com.tencent.ig", "com.pubg.krmobile", "com.vng.pubgmobile", "com.rekoo.pubgm", "com.pubg.imobile", "com.tencent.iglite")),
    Game("کالاف دیوتی موبایل", "COD Mobile", "使命召唤手游", listOf("callofduty.com", "profile.callofduty.com", "s.activision.com"), listOf("com.activision.callofduty.shooter", "com.garena.game.codm", "com.tencent.tmgp.kr.codm", "com.vng.codmvn")),
    Game("کلش", "Clash of Clans", "部落冲突", listOf("supercell.com", "clashofclans.com", "gamea.clashofclans.com"), listOf("com.supercell.clashofclans")),
    Game("ماینکرافت", "Minecraft", "我的世界", listOf("minecraft.net", "mojang.com", "xboxlive.com"), listOf("com.mojang.minecraftpe")),
    Game("روبلاکس", "Roblox", "罗布乐思", listOf("roblox.com", "setup.rbxcdn.com", "apis.roblox.com"), listOf("com.roblox.client")),
    Game("ای‌فوتبال", "eFootball", "eFootball", listOf("www.konami.com", "konami.com"), listOf("jp.konami.pesam")),
    Game("فری فایر", "Free Fire", "我要活下去", listOf("ff.garena.com", "www.freefiremobile.com", "version.ggwhitehawk.com"), listOf("com.dts.freefireth", "com.dts.freefiremax")),
)

val BUILTIN = listOf(
    "178.22.122.100" to "Shecan", "185.51.200.2" to "Shecan",
    "78.157.42.100" to "Electro", "78.157.42.101" to "Electro",
    "10.202.10.10" to "Radar Game", "10.202.10.11" to "Radar Game",
    "10.202.10.202" to "403", "10.202.10.102" to "403",
    "185.55.226.26" to "Begzar", "185.55.225.25" to "Begzar",
    "5.202.100.100" to "Pishgaman", "5.202.100.101" to "Pishgaman",
    "85.15.1.14" to "Shatel", "85.15.1.15" to "Shatel",
    "1.1.1.1" to "Cloudflare", "1.0.0.1" to "Cloudflare",
    "8.8.8.8" to "Google", "8.8.4.4" to "Google",
    "9.9.9.9" to "Quad9", "149.112.112.112" to "Quad9",
    "208.67.222.222" to "OpenDNS", "208.67.220.220" to "OpenDNS",
    "94.140.14.14" to "AdGuard", "94.140.15.15" to "AdGuard",
    "76.76.2.0" to "Control D", "76.76.10.0" to "Control D",
    "185.228.168.9" to "CleanBrowsing", "77.88.8.8" to "Yandex", "77.88.8.1" to "Yandex",
    "4.2.2.4" to "Level3", "4.2.2.2" to "Level3", "156.154.70.1" to "UltraDNS",
)

data class DomainRes(val domain: String, val dnsMs: Long, val ip: String?, val ping: Long, val pingJit: Long = 0)
data class Report(val dns: String, val label: String, val doms: List<DomainRes>, val loss: Int, val jitter: Double) {
    val okCount get() = doms.count { it.ip != null }
    val strong get() = okCount == doms.size && loss <= 17
    val dnsAvg get() = doms.filter { it.dnsMs >= 0 }.map { it.dnsMs }.average().takeIf { !it.isNaN() } ?: -1.0
    val bestPing get() = doms.filter { it.ping >= 0 }.minOfOrNull { it.ping } ?: -1L
    val pingJit get() = doms.filter { it.ping >= 0 }.minByOrNull { it.ping }?.pingJit ?: 999L
    val stable get() = strong && bestPing in 0 until MAX_PING && pingJit <= 60 && jitter <= 80
    val score get() = if (okCount == 0) 1e9 else (if (bestPing < 0) 900.0 else bestPing.toDouble()) + dnsAvg / 4 + jitter + pingJit * 1.5 + loss * 5 + (doms.size - okCount) * 100
}

object Net {
    private val IPV4 = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")
    fun isIp6(s: String) = s.contains(':') && s.length <= 39 && Regex("^[0-9a-fA-F:]+$").matches(s)
    fun okMode(s: String) = isIp(s)
    fun isIp(s: String) = IPV4.matchEntire(s)?.groupValues?.drop(1)?.all { it.toInt() in 0..255 } == true

    /** UDP A query through [server]. Returns (ms, first IPv4) or (-1, null). */
    fun resolve(server: String, domain: String, timeoutMs: Int = 1500): Pair<Long, String?> {
        return try {
            val id = Random.nextInt(0, 65535)
            val q = ArrayList<Byte>()
            fun b(v: Int) = q.add(v.toByte())
            b(id shr 8); b(id and 0xff); b(0x01); b(0x00); b(0); b(1); b(0); b(0); b(0); b(0); b(0); b(0)
            for (p in domain.split(".")) { b(p.length); p.forEach { b(it.code) } }
            b(0); b(0); b(1); b(0); b(1)
            val data = q.toByteArray()
            DatagramSocket().use { s ->
                s.soTimeout = timeoutMs
                val t0 = System.nanoTime()
                s.send(DatagramPacket(data, data.size, InetAddress.getByName(server), 53))
                val buf = ByteArray(1024)
                repeat(4) {
                    val p = DatagramPacket(buf, buf.size); s.receive(p)
                    val rid = ((buf[0].toInt() and 0xff) shl 8) or (buf[1].toInt() and 0xff)
                    if (rid != id) return@repeat
                    val ms = (System.nanoTime() - t0) / 1_000_000
                    val rcode = buf[3].toInt() and 0x0f
                    val an = ((buf[6].toInt() and 0xff) shl 8) or (buf[7].toInt() and 0xff)
                    if (rcode != 0 || an == 0) return Pair(-1L, null)
                    // skip question
                    var i = 12
                    while (buf[i].toInt() != 0) i += (buf[i].toInt() and 0xff) + 1
                    i += 5
                    repeat(an) {
                        if ((buf[i].toInt() and 0xc0) == 0xc0) i += 2 else { while (buf[i].toInt() != 0) i += (buf[i].toInt() and 0xff) + 1; i++ }
                        val type = ((buf[i].toInt() and 0xff) shl 8) or (buf[i + 1].toInt() and 0xff)
                        val len = ((buf[i + 8].toInt() and 0xff) shl 8) or (buf[i + 9].toInt() and 0xff)
                        i += 10
                        if (type == 1 && len == 4) {
                            val ip = (0 until 4).joinToString(".") { k -> (buf[i + k].toInt() and 0xff).toString() }
                            return Pair(ms, ip)
                        }
                        i += len
                    }
                    return Pair(ms, null)
                }
                Pair(-1L, null)
            }
        } catch (e: Exception) { Pair(-1L, null) }
    }

    /** Approximate ping: fastest of 3 TCP connects to port 443 (ICMP needs root). */
    fun ping(ip: String): Long = pingStats(ip).first

    /** 7 TCP connects (first one is a warm-up and is dropped): median time and spread (p80 - min) to judge stability. */
    fun pingStats(ip: String): Pair<Long, Long> {
        val xs = ArrayList<Long>()
        repeat(7) { k ->
            try {
                Socket().use { s ->
                    s.tcpNoDelay = true
                    val t0 = System.nanoTime()
                    s.connect(InetSocketAddress(ip, 443), 1200)
                    val ms = (System.nanoTime() - t0) / 1_000_000
                    if (k > 0) xs.add(ms)
                }
            } catch (_: Exception) { if (k == 1 && xs.isEmpty()) return -1L to 999L }
        }
        if (xs.size < 4) return -1L to 999L
        xs.sort()
        val med = xs[xs.size / 2]; val p80 = xs[((xs.size - 1) * 0.8).toInt()]
        return med to (p80 - xs.first())
    }

    /** Game-server pings are shared by every DNS that returns the same IP, so each IP is measured once per search. */
    val pingCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Long>>()
    private val pingLocks = java.util.concurrent.ConcurrentHashMap<String, Any>()
    private fun cachedPing(ip: String): Pair<Long, Long> {
        pingCache[ip]?.let { return it }
        val lk = pingLocks.putIfAbsent(ip, Any()) ?: pingLocks[ip]!!
        synchronized(lk) { return pingCache[ip] ?: pingStats(ip).also { pingCache[ip] = it } }
    }

    /** Quick check: does this DNS answer at all? Dead resolvers are skipped in under a second. */
    fun alive(dns: String, domain: String): Boolean = resolve(dns, domain, 900).second != null || resolve(dns, domain, 900).second != null

    fun pingOld(ip: String): Long {
        var best = -1L
        repeat(3) {
            try {
                Socket().use { s ->
                    val t0 = System.nanoTime()
                    s.connect(InetSocketAddress(ip, 443), 2000)
                    val ms = (System.nanoTime() - t0) / 1_000_000
                    if (best < 0 || ms < best) best = ms
                }
            } catch (_: Exception) {}
        }
        return best
    }

    private fun usable(ip: String) = !ip.startsWith("0.") && !ip.startsWith("127.") && !ip.startsWith("10.10.34.")

    /** Three rounds per domain (first warms the cache, median of the rest), all domains in parallel; then pings the game server. */
    fun test(dns: String, label: String, game: Game): Report {
        val times = java.util.Collections.synchronizedList(ArrayList<Long>())
        val lost = java.util.concurrent.atomic.AtomicInteger(0); val total = java.util.concurrent.atomic.AtomicInteger(0)
        val futs = game.domains.map { d ->
            testPool.submit(java.util.concurrent.Callable {
                val rs = (0 until 3).map { resolve(dns, d, 1200) }
                total.addAndGet(3)
                rs.forEach { if (it.second == null) lost.incrementAndGet() }
                rs.drop(1).filter { it.second != null }.forEach { times.add(it.first) }
                val ip = rs.firstNotNullOfOrNull { it.second?.takeIf { x -> usable(x) } }
                val ok = rs.drop(1).filter { it.first >= 0 && it.second != null }.map { it.first }.sorted()
                val ms = if (ok.isNotEmpty()) ok[ok.size / 2] else rs.filter { it.first >= 0 }.minOfOrNull { it.first } ?: -1L
                val ps = if (ip != null) cachedPing(ip) else (-1L to 999L)
                DomainRes(d, ms, ip, ps.first, ps.second)
            })
        }
        val doms = futs.map { try { it.get(20, java.util.concurrent.TimeUnit.SECONDS) } catch (_: Throwable) { DomainRes("", -1, null, -1, 999) } }
            .mapIndexed { i, r -> if (r.domain.isEmpty()) r.copy(domain = game.domains[i]) else r }
        val ts = synchronized(times) { times.toList() }
        val jit = if (ts.size < 2) 0.0 else ts.zipWithNext { x, y -> kotlin.math.abs(x - y).toDouble() }.average()
        return Report(dns, label, doms, if (total.get() == 0) 100 else 100 * lost.get() / total.get(), jit)
    }
    private val testPool: java.util.concurrent.ExecutorService = java.util.concurrent.Executors.newCachedThreadPool()

    @Volatile private var csv: List<Array<String>>? = null

    private fun splitCsv(l: String): List<String> {
        val out = ArrayList<String>(); val sb = StringBuilder(); var q = false
        for (ch in l) { when { ch == '"' -> q = !q; ch == ',' && !q -> { out.add(sb.toString()); sb.clear() } else -> sb.append(ch) } }
        out.add(sb.toString()); return out
    }

    /** Most reliable IPv4 resolvers for a country, from public-dns.info's full list (reliability >= 90%). */
    fun servers(cc: String): List<Pair<String, String>> =
        fetch("https://public-dns.info/nameserver/$cc.txt")?.lines()?.map { it.trim() }?.filter { isIp(it) }?.distinct()?.map { it to "Public " + cc.uppercase() } ?: emptyList()

    fun fetch(url: String): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 20000
        val t = c.inputStream.bufferedReader().readText(); c.disconnect(); t
    } catch (e: Exception) { null }
}

class MainActivity : Activity() {
    private var DARK = true
    private var R1 = 0; private var BG = 0; private var CARD = 0; private var GREY = 0; private var FG = 0; private var ON_ACC = 0
    private var GOOD = 0; private var MID = 0; private var BAD = 0
    private var G1 = 0; private var G2 = 0; private var G3 = 0; private var CH = 0; private var ST1 = 0; private var ST2 = 0
    private var AC_L = 0; private var AC_D = 0; private var AC_S = 0; private var CG1 = 0; private var CG2 = 0
    private fun c(h: String) = Color.parseColor(h)
    private var RAISE = 0
    private var ACCENT = 0
    private fun palette() {
        val t = Theme.get(ACCENT, DARK)
        R1 = c(t.r1); AC_L = c(t.acL); AC_D = c(t.acD); AC_S = c(t.acS)
        ON_ACC = c(t.onAcc)
        BG = c(t.bg); FG = c(t.fg); GREY = c(t.grey)
        CARD = c(t.card); CH = c(t.ch)
        ST1 = c(t.st1); ST2 = c(t.st2)
        G1 = c(t.g1); G2 = c(t.g2); G3 = c(t.g3)
        CG1 = c(t.cg1); CG2 = c(t.cg2); RAISE = c(t.raise)
        GOOD = c(t.good); MID = c(t.mid); BAD = c(t.bad)
    }
    companion object {
        const val ACTION_TOGGLE = "com.parsa.dnsgame.TOGGLE"
        val WHATS_NEW: String get() = T(
            "• بهبود ظاهر\n• بهبود پایداری\n• آیکن ذخیرهٔ DNS مثل بوکمارک اینستا؛ کنار هر DNS پیداشده هم هست\n• نوار پینگ زیر DNSهای پیداشده حذف شد\n• دکمهٔ کانال تلگرام توی تنظیمات\n• گوشه‌های کادرها کم‌انحناتر شد\n• تم غروب حذف شد\n• تم گیم بوستر با رنگ‌های دقیق آیکونش (سرمه‌ای، نیلی، آبی، فیروزه‌ای)؛ آیکون‌ها و دکمهٔ اتصال هم گرادیان همون رنگ‌ها رو گرفتن\n• تم جدید «گیم بوستر» (سرمه‌ای با آبی و بنفش نئونی) و پیش‌فرض شد؛ شکل برنامه همونه\n• بنفش پررنگ‌تر و قرمز تیره‌تر شد\n• آیکون‌ها برجسته‌تر شدن\n• بعد از پیدا شدن DNS، کادر توضیح پایین DNS حذف می‌شه\n• تست سرعت وقتی از تبش بیرون بری و برگردی، به حالت عادی برمی‌گرده\n• دیگه موقع بازی DNS باعث لگ و قطعی نمی‌شه: جواب‌ها کش می‌شن، اگه DNS دیر جواب بده DNS دوم و پشتیبان همزمان امتحان می‌شن، و پینگ پس‌زمینه سبک‌تر شده\n• دایرهٔ اتصال DNS حالا شبیه عقربه‌شمار تست سرعته و دکمه‌اش علامت روشن/خاموش (⏻) داره\n• رنگ‌های طلایی و سرخابی حذف شدن\n• تست DNS دستی با جزئیات کامل: تعداد پاسخ، افت، کمترین/میانه/بیشترین زمان، نوسان، آی‌پی و پینگ سرور بازی و کیفیت\n• پیام «بازی نصب نیست» هم‌رنگ تم شد\n• پوسته‌ها: ۳ رنگ برتر + ۵ تم ترکیبی (غروب، اقیانوس، نئون، کهکشان، آتش)\n• طراحی کاملاً جدید کل برنامه: کارت‌های شیشه‌ای با گرادیان و نور ملایم، نوار تب قرصی با نشانگر متحرک، دکمهٔ اتصال درخشان با رادار جدید و حلقهٔ پیشرفت، کاورهای بازی، کارت‌های نتیجهٔ DNS با برچسب کیفیت پینگ، و تنظیمات، دیالوگ‌ها و اعلان‌های تازه\n• جستجوی DNS به روش قبلی برگشت\n• حالت تیره کمی تیره‌تر شد\n• کادر «شبکهٔ فعلی» از تب DNS حذف شد",
            "• Visual improvements\n• Stability improvements\n• Instagram-style bookmark to save a DNS, now also on every found DNS\n• Removed the ping bar under found DNS\n• Telegram channel button in Settings\n• Less rounded corners on cards\n• Sunset theme removed\n• Game Booster theme now uses the exact colors of its icon (navy, indigo, blue, cyan); icons and the connect button use the same gradient\n• New \"Game Booster\" theme (navy with neon blue and purple), now the default; layout unchanged\n• Deeper purple and darker red\n• Bolder icons\n• The info box under DNS hides once DNS are found\n• Speed test resets when you leave its tab and come back\n• DNS no longer causes lag or drops in-game: answers are cached, a slow DNS is raced against the second and a backup, and background pinging is lighter\n• The DNS connect dial now looks like the speed test gauge, with an on/off (⏻) button\n• Gold and magenta removed\n• Detailed manual DNS test: answers, loss, min/median/max time, jitter, game server IP and ping, and quality\n• The game-not-installed message now matches the theme\n• Themes: 3 best colors plus 5 two-color themes (Sunset, Ocean, Neon, Galaxy, Fire)\n• A completely new design for the whole app: glass cards with soft gradients and glow, a pill tab bar with a sliding indicator, a glowing connect button with a new radar and progress ring, game covers, DNS result cards with ping-quality chips, and fresh settings, dialogs and toasts\n• DNS search is back to the previous method\n• Dark mode is a bit darker\n• The Network box was removed from the DNS tab",
            "• 界面改进\n• 稳定性改进\n• Instagram 风格的书签按钮保存 DNS，找到的 DNS 旁也有\n• 移除找到的 DNS 下方的延迟条\n• 设置中新增 Telegram 频道按钮\n• 卡片圆角更小\n• 移除日落主题\n• 游戏加速主题采用其图标的精确配色（深蓝、靛蓝、蓝、青）；图标与连接按钮使用同款渐变\n• 新增“游戏加速”主题（深蓝配霓虹蓝紫），设为默认；布局不变\n• 紫色更深，红色更暗\n• 图标更醒目\n• 找到 DNS 后隐藏底部说明框\n• 离开测速页再回来时自动重置\n• 游戏中 DNS 不再造成卡顿或断线：缓存应答，慢 DNS 时同时尝试备用，后台测速更轻\n• DNS 连接表盘改为测速仪表样式，按钮为开关 (⏻) 图标\n• 移除金色和洋红\n• 手动 DNS 详细测试：响应数、丢失、最低/中位/最高时间、抖动、游戏服务器 IP 与延迟及质量\n• “未安装游戏”提示与主题一致\n• 主题：3 种最佳颜色 + 5 个双色主题（日落、海洋、霓虹、银河、火焰）\n• 全新设计整个应用：带柔和渐变与光晕的玻璃卡片、带滑动指示器的胶囊标签栏、带新雷达和进度环的发光连接按钮、游戏封面、带延迟质量标签的 DNS 结果卡片，以及全新的设置、对话框和提示\n• DNS 搜索恢复为之前的方式\n• 深色模式更深一些\n• 已从 DNS 页移除“当前网络”框") + if (LANG == 0) WHATS_NEW_OLD else ""
        const val WHATS_NEW_OLD = "• بازی جدید: فری فایر (با کاور اصلی)\n• زیر دکمهٔ اتصال وایرگارد و کانفیگ، نمودار زندهٔ پینگ اتصال (هر ۵ ثانیه)\n• کارت شبکه: قدرت سیگنال وای‌فای/آنتن، پینگ مودم و پینگ اینترنت، و اینکه لگ از کجاست\n• اسکن آی‌پی تمیز کلادفلر در تب کانفیگ، با ساخت کانفیگ با همون آی‌پی\n• حالت بازی در تنظیمات: موقع بازی «مزاحم نشوید» روشن می‌شه\n• نوتیفیکیشن فقط وقتی وصلی نشون داده می‌شه\n• کادر «درباره برنامه» در تنظیمات\n• تست DNS سریع‌تر: DNSهای مرده زیر یک ثانیه رد می‌شن، دامنه‌ها هم‌زمان تست می‌شن و پینگ هر سرور بازی یک بار گرفته می‌شه\n• تست دقیق‌تر: ۳ بار پرسش برای هر دامنه و ۷ بار پینگ (اولی گرم‌کردنه)، با میانه به‌جای بهترین عدد\n• بالای صفحه نشون می‌ده الان روی وای‌فایی یا اینترنت همراه (و کدوم اپراتور)\n• دکمهٔ «حذف همهٔ خراب‌ها» بعد از تست همه در وایرگارد و کانفیگ\n• ۱۳ رنگ جدید: مشکی، سفید پررنگ، مشکی‌قرمز، مشکی‌طلایی، مشکی‌آبی، مشکی‌سبز، مشکی‌بنفش، مشکی‌فیروزه‌ای، قهوه‌ای، شرابی، یاسی، زیتونی، هلویی\n• سرورهای DNS برگشت به حالت قبل (همون لیست و تنظیمات نسخهٔ ۱۱.۴)\n• با زدن روی آیکن بازی، اگه بازی روی گوشی نصب باشه مستقیم باز می‌شه\n• تست سرعت: دکمهٔ رفرش کنار شروع حذف شد؛ با زدن «توقف» تست کامل متوقف می‌شه و همه‌چیز (عددها، گیج، نمودار و نتیجه) به حالت اول برمی‌گرده\n• صفحهٔ وایرگارد و کانفیگ از نو: کارت وضعیت بالا (وصل/نه، اسم سرور، پینگ)، دکمهٔ بزرگ اتصال، بخش «افزودن» و بخش «سرورها» جدا، و هر سرور با دایرهٔ رنگی پینگ\n• با قطع اتصال، نوتیفیکیشن «وصل» کامل بسته می‌شه\n• DNSهای بیشتر: شکن پرو، مخابرات، سرور.آی‌آر، هاست‌ایران و چند DNS گیمینگ ایرانی دیگه، به‌علاوهٔ تا ۱۴۰ DNS از لیست آنلاین ایران\n• تست سریع‌تر با ۱۶ تست هم‌زمان\n• بهترین DNSها برای هر بازی، جدا برای وای‌فای و اینترنت گوشی (هر اپراتور) یادش می‌مونه؛ دفعهٔ بعد اول اونا تست می‌شن و با ★ نشون داده می‌شن"
    }
    private lateinit var font: Typeface
    private var fontR: Typeface? = null
    private lateinit var digi: Typeface
    private lateinit var results: LinearLayout
    private lateinit var status: TextView
    private lateinit var infoBox: LinearLayout
    private lateinit var infoText: TextView
    private lateinit var offBtn: Button
    private val gameCards = ArrayList<Triple<LinearLayout, TextView, View>>()
    private var game = 0
    @Volatile private var running = false
    private val ui = Handler(Looper.getMainLooper())
    private var pending: Triple<String, String?, String>? = null
    @Volatile private var gamePing = -1L
    @Volatile private var dnsPing = -1L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { th, e ->
            try { getSharedPreferences("crash", MODE_PRIVATE).edit().putString("t", android.util.Log.getStackTraceString(e)).commit() } catch (_: Throwable) {}
            prev?.uncaughtException(th, e) }
        hadData = try { getSharedPreferences("s", MODE_PRIVATE).all.isNotEmpty() } catch (_: Throwable) { false }
        try { buildUi(savedInstanceState) } catch (e: Throwable) { crashScreen(android.util.Log.getStackTraceString(e)); return }
        if (savedInstanceState == null) { splash(); ui.postDelayed({ whatsNew() }, 2900); ui.postDelayed({ handleIntent(intent) }, 300) }
        val last = getSharedPreferences("crash", MODE_PRIVATE).getString("t", null)
        if (last != null) { getSharedPreferences("crash", MODE_PRIVATE).edit().clear().apply()
            try { UiKit.themedDialog(this, T("گزارش خطای قبلی", "Previous crash report", "上次崩溃报告"), last.take(1500), "info",
                T("کپی", "Copy", "复制"), { try { (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("crash", last)) } catch (_: Throwable) {} },
                T("بستن", "Close", "关闭"), null, selectable = true) } catch (_: Throwable) {} }
    }
    private fun crashScreen(t: String) {
        try { getSharedPreferences("crash", MODE_PRIVATE).edit().putString("t", t).commit() } catch (_: Throwable) {}
        try {
            val k = UiKit.colors(this)
            try { window.statusBarColor = k.bg; window.navigationBarColor = k.bg } catch (_: Throwable) {}
            val l = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(36), dp(18), dp(24)); setBackgroundColor(k.bg); layoutDirection = View.LAYOUT_DIRECTION_RTL }
            val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = UiKit.cardBg(this@MainActivity, k); setPadding(dp(22), dp(20), dp(22), dp(20)) }
            val hdr = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            hdr.addView(ImageView(this).apply { setImageDrawable(IconDrawable("info", Color.WHITE)); setPadding(dp(9), dp(9), dp(9), dp(9))
                background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(k.acL, k.r1, k.acD)).apply { shape = GradientDrawable.OVAL } }, LinearLayout.LayoutParams(dp(42), dp(42)))
            hdr.addView(TextView(this).apply { text = "خطا موقع باز شدن"; typeface = UiKit.bold(this@MainActivity); textSize = 17f; setTextColor(k.fg); setPadding(dp(12), 0, dp(12), 0) }, LinearLayout.LayoutParams(0, -2, 1f))
            card.addView(hdr)
            card.addView(TextView(this).apply { text = "برنامه موقع باز شدن به خطا خورد. متن زیر رو کپی کن و بفرست:"; typeface = UiKit.reg(this@MainActivity); setTextColor(k.fg); textSize = 14f; setPadding(0, dp(12), 0, dp(12)) })
            card.addView(UiKit.primaryBtn(this, "کپی متن خطا", k).apply { setOnClickListener { try { (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("crash", t)); UiKit.toastMake(this@MainActivity, "کپی شد", Toast.LENGTH_SHORT).show() } catch (_: Throwable) {} } }, LinearLayout.LayoutParams(-1, dp(46)))
            card.addView(UiKit.secondaryBtn(this, "پاک کردن تنظیمات و باز کردن دوباره", k).apply { setOnClickListener {
                getSharedPreferences("s", MODE_PRIVATE).edit().clear().commit(); getSharedPreferences("crash", MODE_PRIVATE).edit().clear().commit(); recreate() } }, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(10) })
            card.addView(TextView(this).apply { text = t; setTextColor(k.grey); textSize = 11f; setTextIsSelectable(true); textDirection = View.TEXT_DIRECTION_LTR; setPadding(0, dp(14), 0, 0) })
            l.addView(card)
            setContentView(ScrollView(this).apply { setBackgroundColor(k.bg); addView(l) })
        } catch (_: Throwable) {
            setContentView(ScrollView(this).apply { addView(TextView(this@MainActivity).apply { text = t; setTextIsSelectable(true); setPadding(40, 80, 40, 40) }) })
        }
    }
    private fun buildUi(savedInstanceState: Bundle?) {
        val p = getSharedPreferences("s", MODE_PRIVATE)
        if (!p.getBoolean("gb126", false)) p.edit().putBoolean("gb126", true).putInt("accent", Theme.GB).apply()
        ACCENT = Theme.fix(p.getInt("accent", Theme.GB))
        LANG = p.getInt("lang", 0); MAX_PING = p.getLong("max", 150L); DNS_COUNT = p.getInt("count", 50); USE_PUBLIC = p.getBoolean("pub", true); DARK = p.getBoolean("dark", true); ACCENT = Theme.fix(p.getInt("accent", Theme.GB)); Theme.forced(ACCENT)?.let { DARK = it }; palette(); IconDrawable.grad = if (ACCENT == Theme.GB) intArrayOf(Color.parseColor("#3253F7"), Color.parseColor("#179BFC"), Color.parseColor("#12F3F4")) else null; IconDrawable.gradKey = R1; COUNTRY = (p.getString("cc", "ir") ?: "ir").takeIf { c -> COUNTRIES.any { it.first == c } } ?: "ir"; IP_MODE = p.getInt("ipm", 0)
        val vazir = try { Typeface.createFromAsset(assets, "fonts/Vazirmatn-Bold.ttf") } catch (_: Throwable) { Typeface.createFromAsset(assets, "vazir_bold.ttf") }
        fontR = try { Typeface.createFromAsset(assets, "fonts/Vazirmatn-Regular.ttf") } catch (_: Throwable) { null }
        font = vazir
        // numbers / Latin titles: Rajdhani Bold, with Vazirmatn Bold as the fallback for Persian glyphs (API 29+); older phones keep Vazirmatn
        digi = try { if (android.os.Build.VERSION.SDK_INT >= 29)
            Typeface.CustomFallbackBuilder(android.graphics.fonts.FontFamily.Builder(android.graphics.fonts.Font.Builder(assets, "fonts/Rajdhani-Bold.ttf").build()).build())
                .addCustomFallback(android.graphics.fonts.FontFamily.Builder(android.graphics.fonts.Font.Builder(assets, "fonts/Vazirmatn-Bold.ttf").build()).build())
                .build() else vazir } catch (_: Throwable) { vazir }
        if (false) font = if (android.os.Build.VERSION.SDK_INT >= 29) try {
            Typeface.CustomFallbackBuilder(android.graphics.fonts.FontFamily.Builder(android.graphics.fonts.Font.Builder(assets, "digital.ttf").build()).build())
                .addCustomFallback(android.graphics.fonts.FontFamily.Builder(android.graphics.fonts.Font.Builder(assets, "vazir_bold.ttf").build()).build())
                .build()
        } catch (e: Exception) { vazir } else vazir
        try { getSharedPreferences("s", MODE_PRIVATE).let { if (it.contains("subs")) it.edit().remove("subs").apply() } } catch (_: Throwable) {}
        window.statusBarColor = BG; window.navigationBarColor = BG
        if (!DARK) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        val scroll = ScrollView(this).apply { background = appBg(); isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(32)); layoutDirection = if (LANG == 0) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR }
        scroll.addView(root)
        // header (forced LTR): top-left = [refresh][gear] adjacent; top-right = brand ("DNS" + version chip)
        val hdr = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_LTR; textDirection = View.TEXT_DIRECTION_LTR }
        val hdrTitle = text("DNS", 30f, R1, true).apply { typeface = UiKit.display(this@MainActivity); setShadowLayer(dp(14).toFloat(), 0f, 0f, al(R1, 200)); letterSpacing = 0.14f; maxLines = 1; includeFontPadding = false
            gravity = Gravity.END or Gravity.CENTER_VERTICAL; textDirection = View.TEXT_DIRECTION_LTR; ellipsize = null
            addOnLayoutChangeListener { v, l, _, r, _, _, _, _, _ -> try { (v as TextView).paint.shader = android.graphics.LinearGradient(0f, 0f, (r - l).toFloat(), 0f, intArrayOf(AC_L, R1, AC_D), null, android.graphics.Shader.TileMode.CLAMP); v.invalidate() } catch (_: Throwable) {} } }
        // 14.0: settings and refresh swapped
        hdr.addView(iconBtn("gear") { settings() }, LinearLayout.LayoutParams(dp(44), dp(44)))
        hdr.addView(iconBtn("refresh", always = true) { resetAll() }, LinearLayout.LayoutParams(dp(44), dp(44)).apply { leftMargin = dp(8) })
        // flexible spacer pushes the brand to the right edge; it wraps its content so nothing overlaps on narrow screens
        hdr.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { leftMargin = dp(8) })
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
        brand.addView(hdrTitle, LinearLayout.LayoutParams(-2, -2))
        val verName = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "" } catch (_: Throwable) { "" }
        var ownTaps = 0; var ownLast = 0L
        brand.addView(chip("v$verName · GAMING", R1, 9.5f).apply { letterSpacing = 0.08f; setPadding(dp(8), dp(2), dp(8), dp(2))
            // 12.9: 7 quick taps on the version chip open the owner panel (password protected)
            setOnClickListener { val now = System.currentTimeMillis(); ownTaps = if (now - ownLast < 1500) ownTaps + 1 else 1; ownLast = now
                if (ownTaps >= 7) { ownTaps = 0; ownerGate() } } }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4); gravity = Gravity.END })
        hdr.addView(brand, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(2) })
        root.addView(hdr)
        // 13.0: owner-only ad strip under the header (ads.json in the owner's GitHub repo)
        root.addView(AdStrip(this, R1, AC_L, CG1, CG2, FG, GREY, font, fontR), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        root.addView(text(T("پیدا کردن قوی‌ترین DNS برای بازی · فقط IPv4", "Find the strongest DNS for gaming · IPv4 only", "为游戏寻找最强 DNS · 仅 IPv4"), 12f, GREY).apply { setPadding(dp(2), dp(10), dp(2), 0) })
        // segmented pill tab bar with a sliding accent indicator
        val tabBar = android.widget.FrameLayout(this).apply { layoutDirection = View.LAYOUT_DIRECTION_LTR; setPadding(dp(5), dp(5), dp(5), dp(5)); elevation = dp(2).toFloat()
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(CH, CG2)).apply { cornerRadius = dp(14).toFloat(); setStroke(dp(1), al(R1, if (DARK) 55 else 70)) } }
        val tabInd = View(this).apply { background = accent(22).apply { setStroke(dp(1), al(AC_S, 160)) } }
        tabBar.addView(tabInd, android.widget.FrameLayout.LayoutParams(0, -1, Gravity.LEFT or Gravity.TOP))
        val tabRow = LinearLayout(this).apply { layoutDirection = if (LANG == 0) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR }
        tabBar.addView(tabRow, android.widget.FrameLayout.LayoutParams(-1, -1))
        root.addView(tabBar, LinearLayout.LayoutParams(-1, dp(64)).apply { topMargin = dp(14) })
        val tabStart = root.childCount

        infoBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = card(); setPadding(dp(16), dp(14), dp(16), dp(16)); elevation = dp(2).toFloat() }
        infoBox.addView(cardTitle("dns", T("DNS چنجر", "DNS changer", "DNS 切换"), 8))
        infoText = text("", 13f, FG).apply { setLineSpacing(0f, 1.3f) }
        infoBox.addView(infoText)
        offBtn = btn(T("لغو DNS", "Cancel DNS", "取消 DNS")) {
            buzz()
            DnsVpnService.stop(this); DnsVpnService.active = null; DnsVpnService.label = ""
            DnsVpnService.queries.set(0); DnsVpnService.fails.set(0); DnsVpnService.totalMs.set(0)
            gamePing = -1; dnsPing = -1
            UiKit.toastMake(this, T("DNS قطع شد", "DNS disconnected", "DNS 已断开"), Toast.LENGTH_SHORT).show()
            recreate()
        }.apply { background = dangerPill(); setTextColor(Color.WHITE); text = ico("power", T("لغو DNS", "Cancel DNS", "取消 DNS"), Color.WHITE, 14f); glow(this, BAD); elevation = dp(6).toFloat() }
        infoBox.addView(offBtn, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(12) })
        root.addView(infoBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })

        // 12.1: "current network" box removed from the DNS tab (user asked)
        watchNet()
        gamesHead = sectionHead("apps", T("بازی", "Game", "游戏")); root.addView(gamesHead)
        val gs = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; clipToPadding = false }
        val gl = LinearLayout(this).apply { isBaselineAligned = false; setPadding(dp(2), dp(4), dp(2), dp(10)); clipToPadding = false; clipChildren = false }
        gs.addView(gl)
        GAMES.forEachIndexed { i, g ->
            val cardV = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(8), dp(10), dp(8), dp(10)); minimumHeight = dp(128) }
            val fr = android.widget.FrameLayout(this).apply { clipChildren = false; clipToPadding = false }
            val cover = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true
                background = GradientDrawable().apply { setColor(CH); cornerRadius = dp(10).toFloat() } }
            try { cover.setImageBitmap(android.graphics.BitmapFactory.decodeStream(assets.open("games/$i.png"))) } catch (_: Exception) {}
            fr.addView(cover, android.widget.FrameLayout.LayoutParams(dp(62), dp(62), Gravity.CENTER))
            val tick = badge("check", 22, ON_ACC, GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(AC_L, R1)).apply { shape = GradientDrawable.OVAL; setStroke(dp(2), CARD) }).apply { elevation = dp(4).toFloat() }
            fr.addView(tick, android.widget.FrameLayout.LayoutParams(dp(22), dp(22), Gravity.TOP or Gravity.END))
            cardV.addView(fr, LinearLayout.LayoutParams(dp(68), dp(68)))
            val nm = text(g.name, 11.5f, FG).apply { gravity = Gravity.CENTER; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END; setLineSpacing(0f, 1.05f) }
            cardV.addView(nm, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            // tap on the cover = select + open the game (if installed); tap anywhere else = select only
            cover.setOnClickListener { buzz(); game = i; paint(); launchGame(g) }
            cardV.setOnClickListener { buzz(); game = i; paint() }
            fx(cardV, 20)
            gameCards.add(Triple(cardV, nm, tick)); gl.addView(cardV, LinearLayout.LayoutParams(dp(96), -2).apply { marginEnd = dp(8) })
        }
        gamesBox = gs
        root.addView(gs, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })

        val cs = HorizontalScrollView(this); val cl = LinearLayout(this); cs.addView(cl)
        val cBtns = ArrayList<Pair<Button, String>>()
        fun paintC() = cBtns.forEach { (b, c) -> b.background = if (c == COUNTRY) accent(12) else outline(); b.setTextColor(if (c == COUNTRY) ON_ACC else FG) }
        COUNTRIES.forEach { (code, flag, nm) ->
            val b = Button(this).apply { text = "$flag " + T(nm[0], nm[1], nm[2]); typeface = font; isAllCaps = false }
            b.setOnClickListener { COUNTRY = code; getSharedPreferences("s", MODE_PRIVATE).edit().putString("cc", code).apply(); if (!running) { results.removeAllViews(); status.text = "" }; paintC() }
            b.apply { textSize = 12f; setPadding(dp(12), 0, dp(12), 0) }
            cBtns.add(b to code); cl.addView(b, LinearLayout.LayoutParams(-2, dp(40)).apply { marginEnd = dp(6) })
        }
        paintC()

        // country row removed: Iran only
        root.addView(manualBox())
        val vc = vpnCards(); val wgCard = vc[0]; val cfgCard = vc[1]

        go = Button(this).apply { typeface = font; isAllCaps = false; textSize = 15f; elevation = dp(14).toFloat(); stateListAnimator = null; minWidth = 0; minHeight = 0; minimumWidth = 0; minimumHeight = 0
            setLineSpacing(0f, 1.05f); setOnClickListener { if (running) stopSearch() else if (DnsVpnService.active != null || ProxyVpnService.active != null) quickOff() else start() } }
        glow(go); fx(go, 90)
        radar = RadarView(this).apply { color = R1; acL = AC_L; acD = AC_D; good = GOOD; track = GREY; fg = FG; dark = DARK; tf = digi }
        val orb = android.widget.FrameLayout(this)
        orb.addView(radar, android.widget.FrameLayout.LayoutParams(-1, dp(280), Gravity.CENTER))
        pulse = PulseRing(this).apply { color = R1; baseR = dp(82).toFloat() }
        orb.addView(pulse, android.widget.FrameLayout.LayoutParams(-1, dp(280), Gravity.CENTER))
        orb.addView(go, android.widget.FrameLayout.LayoutParams(dp(164), dp(164), Gravity.CENTER))
        root.addView(orb, LinearLayout.LayoutParams(-1, dp(280)).apply { topMargin = dp(4) })
        // status card under the orb: state chip + details + sleek progress bar
        val stCard = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; background = card(); setPadding(dp(16), dp(14), dp(16), dp(14)); elevation = dp(2).toFloat() }
        orbChip = chip("", GREY, 11.5f)
        stCard.addView(orbChip, LinearLayout.LayoutParams(-2, -2))
        orbStatus = text("", 13.5f, FG).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.35f); setPadding(dp(4), dp(10), dp(4), 0) }
        stCard.addView(orbStatus, LinearLayout.LayoutParams(-1, -2))
        orbBar = try { UiKit.Bar(this, UiKit.colors(this)).apply { value = 0f; visibility = View.GONE } } catch (_: Throwable) { null }
        orbBar?.let { stCard.addView(it, LinearLayout.LayoutParams(-1, dp(6)).apply { topMargin = dp(12) }) }
        root.addView(stCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        setGo(false)
        spark = Sparkline(this).apply { line = R1; bad = BAD; label = GREY; visibility = View.GONE
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(CG1, CG2)).apply { cornerRadius = dp(10).toFloat(); setStroke(dp(1), al(R1, 60)) }; setPadding(dp(10), dp(8), dp(10), dp(8)) }
        root.addView(spark, LinearLayout.LayoutParams(-1, dp(80)).apply { topMargin = dp(10) })
        status = text("", 12.5f, GREY).apply { setPadding(dp(4), dp(14), dp(4), dp(8)); setLineSpacing(0f, 1.25f) }
        root.addView(status)
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(results)
        val note = LinearLayout(this).apply { setPadding(dp(14), dp(12), dp(14), dp(12)); background = outline(18) }
        dnsNote = note
        note.addView(badge("info", 22, R1, GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(al(R1, 40)) }), LinearLayout.LayoutParams(dp(22), dp(22)))
        note.addView(text(T("DNSهای ایرانی، لیست عمومی ایران و DNSهای جهانی تست می‌شن؛ اونایی که جواب نمی‌دن، پینگ بالای $MAX_PING دارن یا پینگشون بیشتر از ۴۰ میلی‌ثانیه بالا پایین می‌ره حذف می‌شن. پینگ حدودیه (اتصال TCP به سرور بازی)، نه پینگ داخل مسابقه.",
            "Iranian, public Iran list and global DNS are tested; any that don't answer, ping above $MAX_PING ms or swing more than 40 ms are removed. Ping is approximate (TCP connect to the game server), not in-match ping.",
            "将测试伊朗、伊朗公共列表和全球 DNS；无响应、延迟高于 $MAX_PING ms 或波动超过 40 ms 的会被移除。延迟为近似值（TCP 连接游戏服务器），并非对局内延迟。"), 11f, GREY).apply { setLineSpacing(0f, 1.3f); setPadding(dp(10), 0, 0, 0) }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(note, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
        val dnsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val moved = (tabStart until root.childCount).map { root.getChildAt(it) }
        moved.forEach { v -> val lp = v.layoutParams; root.removeView(v); dnsBox.addView(v, lp) }
        root.addView(dnsBox, LinearLayout.LayoutParams(-1, -2))
        root.addView(wgCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        root.addView(cfgCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        val speedBox: View = try { speedPage() } catch (_: Throwable) { text(T("تست سرعت در دسترس نیست", "Speed test unavailable", "测速不可用"), 13f, GREY) }
        root.addView(speedBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        val pages = listOf(dnsBox, wgCard, cfgCard, speedBox)
        val tabDefs = listOf("dns" to "DNS", "wg" to T("وایرگارد", "WireGuard", "WireGuard"), "cfg" to T("کانفیگ", "Config", "配置"), "bolt" to T("تست سرعت", "Speed", "测速"))
        val tabs = ArrayList<TextView>()
        var curTab = -1
        fun moveInd(i: Int, anim: Boolean) {
            val t = tabs.getOrNull(i) ?: return
            if (t.width == 0) { tabRow.post { moveInd(i, false) }; return }
            val lp = tabInd.layoutParams
            if (lp.width != t.width) { lp.width = t.width; tabInd.layoutParams = lp }
            val x = t.left.toFloat()
            tabInd.animate().cancel()
            if (anim) tabInd.animate().translationX(x).setDuration(320).setInterpolator(android.view.animation.OvershootInterpolator(0.9f)).start() else tabInd.translationX = x
        }
        tabRow.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> if (curTab >= 0) tabRow.post { moveInd(curTab, false) } }
        fun showTab(i: Int) {
            getSharedPreferences("s", MODE_PRIVATE).edit().putInt("tab", i).apply()
            try { if (i != 3) { if (curTab == 3) speedRestart() else speedCancel(false); spPulse(false) } else spPulse(true) } catch (_: Throwable) {}
            val prev = curTab; curTab = i
            pages.forEachIndexed { k, v -> v.visibility = if (k == i) View.VISIBLE else View.GONE }
            // smooth fade + slide toward the side of the newly picked tab
            if (prev >= 0 && prev != i) try { val v = pages[i]; val dir = (if (i > prev) 1 else -1) * (if (LANG == 0) -1 else 1)
                v.alpha = 0f; v.translationX = dp(28).toFloat() * dir
                v.animate().alpha(1f).translationX(0f).setDuration(260).setInterpolator(android.view.animation.DecelerateInterpolator()).start() } catch (_: Throwable) {}
            tabs.forEachIndexed { k, t -> t.setTextColor(if (k == i) ON_ACC else GREY)
                t.text = tabLabel(tabDefs[k].first, tabDefs[k].second, if (k == i) ON_ACC else R1) }
            moveInd(i, prev >= 0)
        }
        tabDefs.forEachIndexed { i, (_, t) ->
            val b = text(t, 12f).apply { gravity = Gravity.CENTER; maxLines = 2; setLineSpacing(0f, 1.0f); setPadding(dp(2), 0, dp(2), 0); typeface = font; setOnClickListener { if (curTab != i) { buzz(); showTab(i) } } }
            fx(b, 22, scale = false)
            tabs.add(b); tabRow.addView(b, LinearLayout.LayoutParams(0, -1, 1f))
        }
        // fresh launch always opens on the DNS tab; an in-session recreate (settings change) keeps the current tab
        val startTab = try { if (savedInstanceState == null) 0 else getSharedPreferences("s", MODE_PRIVATE).getInt("tab", 0).coerceIn(0, tabDefs.size - 1) } catch (_: Throwable) { 0 }
        showTab(startTab)
        setContentView(scroll)
        if (savedInstanceState == null) Updater.check(this, LANG == 0)
        paint()
        connUi()
        tick()
    }

    private lateinit var go: Button
    private var pulse: PulseRing? = null
    private var spark: Sparkline? = null
    private var gamesHead: View? = null; private var gamesBox: View? = null
    /** 14.0: any DNS / Config / WireGuard connection is up (or coming up). */
    private fun anyConn() = DnsVpnService.active != null || ProxyVpnService.active != null
    /** 14.0: while connected, the ping charts and the games box are hidden; they come back on disconnect. Read from live state, so it is right after recreate() too. */
    private fun connUi() { try {
        val on = anyConn()
        val vis = if (on) View.GONE else View.VISIBLE
        gamesHead?.let { if (it.visibility != vis) it.visibility = vis }
        gamesBox?.let { if (it.visibility != vis) it.visibility = vis }
        listOf(spark, wgChart, cfgChart).forEach { v -> v ?: return@forEach; if (v.visibility != View.GONE) v.visibility = View.GONE }  // 14.0: ping charts removed
    } catch (_: Throwable) {} }
    private var pulseAnim: android.animation.ValueAnimator? = null
    @Volatile private var connectingSince = 0L
    private var lastGoState = -1
    private var lastProxyName: String? = null
    private fun isConnected() = DnsVpnService.active != null || (ProxyVpnService.active != null && ProxyVpnService.ready)
    private fun isConnecting() = !isConnected() && ((connectingSince > 0 && System.currentTimeMillis() - connectingSince < 15000) || (ProxyVpnService.active != null && !ProxyVpnService.ready && ProxyVpnService.error == null))
    private fun goState() = if (running) 1 else if (isConnecting()) 3 else if (isConnected()) 2 else 0
    private fun setPulse(on: Boolean) {
        try {
            if (on) {
                if (pulseAnim?.isRunning == true) return
                pulseAnim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 1400; repeatCount = android.animation.ValueAnimator.INFINITE; interpolator = android.view.animation.LinearInterpolator()
                    addUpdateListener { a -> val f = a.animatedValue as Float; pulse?.progress = f
                        if (::go.isInitialized) { val s = 1f + 0.035f * Math.sin(f * 2 * Math.PI).toFloat(); go.scaleX = s; go.scaleY = s } }
                    start()
                }
            } else { pulseAnim?.cancel(); pulseAnim = null; pulse?.progress = -1f; if (::go.isInitialized) { go.scaleX = 1f; go.scaleY = 1f } }
        } catch (_: Throwable) {}
    }
    private lateinit var radar: RadarView
    private var profBox: LinearLayout? = null
    private var wgBox: LinearLayout? = null
    private var wgHead: TextView? = null; private var cfgHead: TextView? = null
    private fun isOpen(wg: Boolean) = getSharedPreferences("s", MODE_PRIVATE).getBoolean(if (wg) "openwg" else "opencfg", true)
    private fun paintHeads() {
        val all = Profiles.all(this)
        listOf(wgHead to true, cfgHead to false).forEach { (h, wg) -> h ?: return@forEach
            val n = all.count { (it.kind == "WireGuard") == wg }
            h.text = (if (isOpen(wg)) "▾  " else "◂  ") + (if (wg) T("لیست وایرگاردها", "WireGuard list", "WireGuard 列表") else T("لیست کانفیگ‌ها", "Config list", "配置列表")) + "  ($n)"
            (if (wg) wgBox else profBox)?.visibility = if (isOpen(wg)) View.VISIBLE else View.GONE
        }
    }
    private fun drawer(wg: Boolean) = text("", 13.5f, FG).apply { setPadding(dp(4), dp(10), dp(4), dp(10))
        setOnClickListener { getSharedPreferences("s", MODE_PRIVATE).edit().putBoolean(if (wg) "openwg" else "opencfg", !isOpen(wg)).apply(); paintHeads() } }
    private var wgSpd: TextView? = null; private var cfgSpd: TextView? = null
    private var tLast = 0L; private var rxLast = -1L; private var txLast = -1L
    private var rxBase = -1L; private var txBase = -1L; private var baseSince = 0L
    private var dnSpeed = 0L; private var upSpeed = 0L

    private fun fmtB(b: Long, rate: Boolean = false): String {
        val u = if (rate) "/s" else ""
        return when { b < 1024 -> "$b B$u"; b < 1024 * 1024 -> "%.1f KB$u".format(b / 1024.0); b < 1024L * 1024 * 1024 -> "%.2f MB$u".format(b / 1048576.0); else -> "%.2f GB$u".format(b / 1073741824.0) }
    }

    /** Device traffic speed from TrafficStats, sampled about once a second. */
    private fun sampleSpeed() {
        val rx = android.net.TrafficStats.getTotalRxBytes(); val tx = android.net.TrafficStats.getTotalTxBytes()
        if (rx < 0 || tx < 0) return
        val now = System.currentTimeMillis()
        val since = if (ProxyVpnService.active != null) ProxyVpnService.since else if (DnsVpnService.active != null) DnsVpnService.since else 0L
        if (since != baseSince) { baseSince = since; rxBase = rx; txBase = tx }
        if (rxLast >= 0 && now - tLast >= 900) {
            val dt = (now - tLast) / 1000.0
            dnSpeed = ((rx - rxLast) / dt).toLong().coerceAtLeast(0); upSpeed = ((tx - txLast) / dt).toLong().coerceAtLeast(0)
            rxLast = rx; txLast = tx; tLast = now
        } else if (rxLast < 0) { rxLast = rx; txLast = tx; tLast = now }
    }
    private fun speedLine(): String = "⬇ " + fmtB(dnSpeed, true) + "   ⬆ " + fmtB(upSpeed, true)
    private fun totalLine(): String = if (baseSince == 0L) "" else T("مصرف: ", "Used: ", "已用：") + "⬇ " + fmtB((android.net.TrafficStats.getTotalRxBytes() - rxBase).coerceAtLeast(0)) + "  ⬆ " + fmtB((android.net.TrafficStats.getTotalTxBytes() - txBase).coerceAtLeast(0))
    private var wgBtn: TextView? = null; private var cfgBtn: TextView? = null

    private fun selKey(wg: Boolean) = if (wg) "selwg" else "selcfg"
    private fun selected(wg: Boolean): Profile? {
        val l = Profiles.all(this).filter { (it.kind == "WireGuard") == wg }
        val k = getSharedPreferences("s", MODE_PRIVATE).getString(selKey(wg), "")
        return l.firstOrNull { it.config.hashCode().toString() == k } ?: l.firstOrNull()
    }
    private fun select(p: Profile) = getSharedPreferences("s", MODE_PRIVATE).edit().putString(selKey(p.kind == "WireGuard"), p.config.hashCode().toString()).apply()

    private fun bigToggle(wg: Boolean) = text("", 15f, ON_ACC).apply { gravity = Gravity.CENTER; elevation = dp(10).toFloat(); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(dp(16), 0, dp(16), 0); fx(this, 28)
        setOnClickListener {
            val a = ProxyVpnService.active
            val mine = a != null && (ProxyVpnService.kind == "WireGuard") == wg
            if (mine) { buzz(); ProxyVpnService.stop(this@MainActivity); ui.postDelayed({ drawProfiles(); paint() }, 300) }
            else { val p = selected(wg); if (p == null) UiKit.toastMake(this@MainActivity, T("اول یه مورد وارد کن", "Import one first", "请先导入"), Toast.LENGTH_SHORT).show() else connectProfile(p) }
        } }

    private fun paintToggles() {
        paintHeroes()
        listOf(wgBtn to true, cfgBtn to false).forEach { (b, wg) ->
            b ?: return@forEach
            val on = ProxyVpnService.active != null && (ProxyVpnService.kind == "WireGuard") == wg
            b.text = if (on) ico("stop", T("قطع", "Disconnect", "断开"), Color.WHITE, 15f) else ico(if (wg) "wg" else "cfg", T("اتصال", "Connect", "连接") + (selected(wg)?.let { " · " + it.name.take(22) } ?: ""), ON_ACC, 15f)
            b.setTextColor(if (on) Color.WHITE else ON_ACC)
            b.background = if (on) dangerPill() else accent(28).apply { setStroke(dp(1), al(AC_S, 160)) }
            glow(b, if (on) BAD else R1)
        }
    }

    private fun raisedBg(r: Int = 16) = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(RAISE, CH)).apply { cornerRadius = dp(r + 4).toFloat(); setStroke(dp(1), al(R1, if (DARK) 80 else 90)) }
    private fun chipV(t: CharSequence, click: () -> Unit) = text(t, 12.5f).apply { gravity = Gravity.CENTER; background = raisedBg(); elevation = dp(3).toFloat(); stateListAnimator = null
        maxLines = 2; setPadding(dp(10), 0, dp(10), 0); glow(this)
        setOnTouchListener { v, e -> when (e.action) { android.view.MotionEvent.ACTION_DOWN -> { v.elevation = dp(1).toFloat(); v.animate().scaleX(.96f).scaleY(.96f).setDuration(90).start() }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> { v.elevation = dp(3).toFloat(); v.animate().scaleX(1f).scaleY(1f).setDuration(160).start() } }; false }
        try { if (android.os.Build.VERSION.SDK_INT >= 23) foreground = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(al(R1, 60)), null, GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(11).toFloat() }) } catch (_: Throwable) {}
        setOnClickListener { click() } }

    private val testing = HashSet<Boolean>()
    private fun testAllBtn(wg: Boolean) = chipV(ico("flask", T("تست همه", "Test all", "全部测试"), R1, 12.5f)) {
        if (wg in testing) { UiKit.toastMake(this, T("تست در جریانه…", "Already testing…", "测试中…"), Toast.LENGTH_SHORT).show(); return@chipV }
        val l = Profiles.all(this).filter { (it.kind == "WireGuard") == wg }
        if (l.isEmpty()) { UiKit.toastMake(this, T("اول یه مورد وارد کن", "Import one first", "请先导入"), Toast.LENGTH_SHORT).show(); return@chipV }
        testing.add(wg); l.forEach { pingOf[it.config] = -2 }; drawProfiles()
        if (!isOpen(wg)) { getSharedPreferences("s", MODE_PRIVATE).edit().putBoolean(if (wg) "openwg" else "opencfg", true).apply(); paintHeads() }
        val q = java.util.concurrent.ConcurrentLinkedQueue(l); val left = java.util.concurrent.atomic.AtomicInteger(l.size)
        repeat(minOf(4, l.size)) { Thread {
            while (true) { val p = q.poll() ?: break
                var d = ProxyVpnService.delay(this@MainActivity, p); if (d <= 0) d = -1
                ui.post { pingOf[p.config] = d; drawProfiles()
                    if (left.decrementAndGet() == 0) { testing.remove(wg); sortByDelay(wg); paintDelBad()
                        val bad = l.count { pingOf[it.config] == -1L }
                        UiKit.toastMake(this@MainActivity, T("تست تموم شد: ${l.size - bad} سالم، $bad خراب", "Done: ${l.size - bad} ok, $bad dead", "完成：${l.size - bad} 可用，$bad 不可用"), Toast.LENGTH_LONG).show() } } }
        }.start() }
    }
    /** Working first, fastest first; other tab's profiles keep their places. */
    private fun sortByDelay(wg: Boolean) {
        try {
            val all = Profiles.all(this)
            val idx = all.indices.filter { (all[it].kind == "WireGuard") == wg }
            val sorted = idx.map { all[it] }.sortedBy { val d = pingOf[it.config]; if (d == null || d <= 0) Long.MAX_VALUE else d }
            idx.forEachIndexed { k, i -> all[i] = sorted[k] }
            Profiles.save(this, all); drawProfiles()
        } catch (_: Throwable) {}
    }
    private val heroes = HashMap<Boolean, Triple<TextView, TextView, TextView>>()
    private fun secTitle(k: String, t: String): View = sectionHead(k, t)
    private val heroBadges = HashMap<Boolean, ImageView>()
    private fun hero(wg: Boolean): View {
        val h = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; background = card(24); setPadding(dp(16), dp(18), dp(16), dp(18)); elevation = dp(3).toFloat() }
        val bdg = badge(if (wg) "wg" else "cfg", 60).apply { elevation = dp(6).toFloat(); glow(this) }
        heroBadges[wg] = bdg
        h.addView(bdg, LinearLayout.LayoutParams(dp(60), dp(60)))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0) }
        val pill = text("", 11.5f, ON_ACC, true).apply { gravity = Gravity.CENTER; setPadding(dp(10), dp(3), dp(10), dp(3)); maxLines = 1 }
        val name = text("", 18f, FG, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(0, dp(8), 0, dp(2)) }
        val sub = text("", 11.5f, GREY).apply { maxLines = 2 }
        col.addView(pill, LinearLayout.LayoutParams(-2, -2)); col.addView(name, LinearLayout.LayoutParams(-1, -2)); col.addView(sub, LinearLayout.LayoutParams(-1, -2))
        h.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        heroes[wg] = Triple(pill, name, sub)
        return h
    }
    private fun paintHeroes() {
        heroes.forEach { (wg, v) -> try {
            val (pill, name, sub) = v
            val on = ProxyVpnService.active != null && (ProxyVpnService.kind == "WireGuard") == wg
            val ready = on && ProxyVpnService.ready
            val sel = selected(wg)
            val cnt = Profiles.all(this).count { (it.kind == "WireGuard") == wg }
            pill.text = ico(if (ready) "check" else if (on) "bolt" else "power", if (ready) T("وصل", "Connected", "已连接") else if (on) T("در حال اتصال…", "Connecting…", "连接中…") else T("وصل نیستی", "Not connected", "未连接"), if (ready || on) ON_ACC else GREY, 12f)
            pill.setTextColor(if (ready || on) ON_ACC else GREY)
            pill.background = if (ready) GradientDrawable().apply { setColor(GOOD); cornerRadius = dp(11).toFloat() } else if (on) accent(20) else GradientDrawable().apply { setColor(CH); cornerRadius = dp(11).toFloat(); setStroke(dp(1), al(GREY, 90)) }
            heroBadges[wg]?.let { bd -> bd.setImageDrawable(IconDrawable(if (wg) "wg" else "cfg", if (ready) Color.WHITE else if (on) ON_ACC else R1))
                bd.background = if (ready) GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(lighten(GOOD), GOOD, darken(GOOD))).apply { cornerRadius = dp(11).toFloat() }
                    else if (on) GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(AC_L, R1, AC_D)).apply { cornerRadius = dp(11).toFloat() }
                    else GradientDrawable().apply { setColor(al(R1, 30)); cornerRadius = dp(11).toFloat(); setStroke(dp(1), al(R1, 110)) }
                glow(bd, if (ready) GOOD else R1) }
            name.text = if (on) (ProxyVpnService.active ?: "") else sel?.name ?: T("سروری انتخاب نشده", "No server selected", "未选择服务器")
            val pg = (if (on) Profiles.all(this).firstOrNull { it.name == ProxyVpnService.active } else sel)?.let { pingOf[it.config] }
            sub.text = (if (wg) "WireGuard" else (sel?.kind ?: "vless · vmess · trojan · ss")) + "  ·  " + T("$cnt سرور", "$cnt servers", "$cnt 个服务器") + (if (pg != null && pg >= 0) "  ·  $pg ms" else "")
        } catch (_: Throwable) {} }
    }

    private var wgChart: Sparkline? = null; private var cfgChart: Sparkline? = null
    private fun proxyChart() = Sparkline(this).apply { line = R1; bad = BAD; label = GREY; visibility = View.GONE; src = { ProxyVpnService.historySnapshot() }
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(CG1, CG2)).apply { cornerRadius = dp(10).toFloat(); setStroke(dp(1), al(R1, 60)) }; setPadding(dp(10), dp(8), dp(10), dp(8)) }

    private fun vpnCards(): List<View> {
        val w = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(4), 0, dp(4), dp(12)) }
        w.addView(hero(true), LinearLayout.LayoutParams(-1, -2))
        wgBtn = bigToggle(true); w.addView(wgBtn, LinearLayout.LayoutParams(-1, dp(56)).apply { topMargin = dp(14) })
        wgSpd = text("", 13f, FG, true).apply { gravity = Gravity.CENTER; visibility = View.GONE; setLineSpacing(0f, 1.25f); background = outline(18); setPadding(dp(12), dp(10), dp(12), dp(10)) }
        w.addView(wgSpd, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        wgChart = proxyChart(); w.addView(wgChart, LinearLayout.LayoutParams(-1, dp(80)).apply { topMargin = dp(8) })
        w.addView(secTitle("download", T("افزودن", "Add", "添加")))
        w.addView(chipV(ico("file", T("وارد کردن فایل وایرگارد (.conf)", "Import WireGuard file (.conf)", "导入 WireGuard 文件 (.conf)"), R1, 13f)) { pickFile(41) }, LinearLayout.LayoutParams(-1, dp(50)))
        val wrow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        wgHead = drawer(true); wrow.addView(wgHead, LinearLayout.LayoutParams(0, -2, 1f))
        wrow.addView(testAllBtn(true), LinearLayout.LayoutParams(dp(124), dp(40)))
        w.addView(secTitle("apps", T("سرورها", "Servers", "服务器")))
        w.addView(wrow, LinearLayout.LayoutParams(-1, -2))
        w.addView(delBadBtn(true), LinearLayout.LayoutParams(-1, dp(40)).apply { topMargin = dp(6) })
        wgBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        w.addView(wgBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })

        val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(4), 0, dp(4), dp(12)) }
        c.addView(hero(false), LinearLayout.LayoutParams(-1, -2))
        cfgBtn = bigToggle(false); c.addView(cfgBtn, LinearLayout.LayoutParams(-1, dp(56)).apply { topMargin = dp(14) })
        cfgSpd = text("", 13f, FG, true).apply { gravity = Gravity.CENTER; visibility = View.GONE; setLineSpacing(0f, 1.25f); background = outline(18); setPadding(dp(12), dp(10), dp(12), dp(10)) }
        c.addView(cfgSpd, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        cfgChart = proxyChart(); c.addView(cfgChart, LinearLayout.LayoutParams(-1, dp(80)).apply { topMargin = dp(8) })
        c.addView(secTitle("download", T("افزودن کانفیگ", "Add config", "添加配置")))
        val crow = LinearLayout(this)
        listOf(ico("clip", T("کلیپ‌بورد", "Clipboard", "剪贴板"), R1, 12.5f) to { importText((getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() ?: "") },
            ico("camera", T("اسکن QR", "Scan QR", "扫描"), R1, 12.5f) to { scanQr() },
            ico("file", T("فایل", "File", "文件"), R1, 12.5f) to { pickFile(42) }).forEachIndexed { i, (t, cl) ->
            crow.addView(chipV(t, cl), LinearLayout.LayoutParams(0, dp(50), 1f).apply { marginEnd = if (i < 2) dp(8) else 0 })
        }
        c.addView(crow)
        c.addView(text("vless · vmess · trojan · ss · JSON", 11f, GREY).apply { gravity = Gravity.CENTER; setPadding(0, dp(6), 0, 0) })
        c.addView(secTitle("apps", T("سرورها", "Servers", "服务器")))
        val cr = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        cfgHead = drawer(false); cr.addView(cfgHead, LinearLayout.LayoutParams(0, -2, 1f))
        cr.addView(testAllBtn(false), LinearLayout.LayoutParams(dp(124), dp(40)))
        c.addView(cr, LinearLayout.LayoutParams(-1, -2))
        c.addView(delBadBtn(false), LinearLayout.LayoutParams(-1, dp(40)).apply { topMargin = dp(6) })
        profBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        c.addView(profBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        drawProfiles()
        return listOf(w, c)
    }
    private var pendingProfile: Profile? = null
    private val pingOf = HashMap<String, Long>()

    private fun pickFile(code: Int) {
        try { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), code) }
        catch (e: Exception) { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("*/*"), code) }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 12 && grantResults.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED) startActivityForResult(Intent(this, ScanActivity::class.java), 45)
    }

    private fun fileName(u: android.net.Uri): String = try {
        contentResolver.query(u, null, null, null, null)?.use { c -> val i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME); if (c.moveToFirst() && i >= 0) c.getString(i) else "" } ?: ""
    } catch (e: Exception) { "" }

    private fun importText(t: String, name: String = "", wgOnly: Boolean = false) {
        val l = if (wgOnly) listOfNotNull(Links.wireguard(t, name)) else Links.parse(t, name)
        if (l.isEmpty()) { UiKit.toastMake(this, if (wgOnly) T("فایل وایرگارد معتبر نیست", "Not a valid WireGuard file", "不是有效的 WireGuard 文件") else T("کانفیگ معتبری پیدا نشد", "No valid config found", "未找到有效配置"), Toast.LENGTH_LONG).show(); return }
        Profiles.add(this, l); drawProfiles()
        UiKit.toastMake(this, T("${l.size} مورد اضافه شد", "${l.size} added", "已添加 ${l.size} 个"), Toast.LENGTH_SHORT).show()
    }

    private fun drawProfiles() {
        drawList(wgBox, true); drawList(profBox, false); paintToggles(); paintHeads(); paintDelBad()
    }

    private val delBad = HashMap<Boolean, TextView>()
    private fun badOf(wg: Boolean) = Profiles.all(this).filter { (it.kind == "WireGuard") == wg && pingOf[it.config] == -1L }
    private fun paintDelBad() {
        delBad.forEach { (wg, v) -> try { val n = badOf(wg).size
            v.visibility = if (n > 0 && wg !in testing) View.VISIBLE else View.GONE
            v.text = ico("close", T("حذف همهٔ خراب‌ها ($n)", "Remove all dead ($n)", "删除全部不可用 ($n)"), BAD, 12.5f) } catch (_: Throwable) {} }
    }
    private fun delBadBtn(wg: Boolean): TextView = chipV(ico("close", "", BAD, 12.5f)) {
        val bad = badOf(wg); if (bad.isEmpty()) return@chipV
        UiKit.themedDialog(this, T("حذف همهٔ خراب‌ها", "Remove all dead", "删除全部不可用"), T("${bad.size} مورد خراب حذف بشه؟", "Remove ${bad.size} dead servers?", "删除 ${bad.size} 个不可用的服务器？"), "close",
            T("حذف", "Remove", "删除"), {
                try {
                    val act = ProxyVpnService.active
                    val keys = bad.filter { it.name != act }.map { it.config }.toSet()
                    Profiles.save(this, Profiles.all(this).filter { it.config !in keys })
                    keys.forEach { pingOf.remove(it) }
                    drawProfiles()
                    UiKit.toastMake(this, T("${keys.size} مورد خراب حذف شد", "${keys.size} removed", "已删除 ${keys.size} 个"), Toast.LENGTH_SHORT).show()
                } catch (_: Throwable) {}
            }, T("نه", "Cancel", "取消"), null)
    }.also { it.visibility = View.GONE; delBad[wg] = it }

    private fun drawList(box: LinearLayout?, wg: Boolean) {
        val b = box ?: return
        b.removeAllViews()
        val all = Profiles.all(this)
        if (all.none { (it.kind == "WireGuard") == wg }) { b.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; background = outline(20); setPadding(dp(16), dp(20), dp(16), dp(20))
            addView(badge(if (wg) "wg" else "cfg", 48, R1, GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(al(R1, 34)); setStroke(dp(1), al(R1, 110)) }), LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(text(T("هنوز چیزی وارد نکردی", "Nothing imported yet", "尚未导入"), 13f, GREY).apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0) }) }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }); return }
        all.forEachIndexed { idx, p -> try {
            if ((p.kind == "WireGuard") != wg) return@forEachIndexed
            val on = ProxyVpnService.active == p.name
            val sel = selected(wg)?.config == p.config
            val dead = pingOf[p.config]?.let { it == -1L } == true
            val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(12), dp(8), dp(12))
                background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, if (dead) intArrayOf(Color.argb(if (DARK) 70 else 40, 255, 40, 40), Color.argb(if (DARK) 40 else 20, 255, 40, 40)) else if (on || sel) intArrayOf(al(R1, if (DARK) 40 else 26), CG2) else intArrayOf(CG1, CG2)).apply {
                    cornerRadius = dp(10).toFloat(); setStroke(dp(if (on || sel || dead) 2 else 1), if (dead) BAD else if (on) R1 else if (sel) al(R1, 170) else al(R1, if (DARK) 40 else 55)) }
                elevation = if (on || sel) dp(4).toFloat() else dp(1).toFloat(); glow(this)
                setOnClickListener { select(p); drawProfiles() } }
            fx(r, 18, scale = false)
            val pg0 = pingOf[p.config]
            val pcol0 = if (pg0 != null && pg0 >= 0) pingColor(pg0) else if (pg0 == -1L) BAD else GREY
            r.addView(text(if (pg0 != null && pg0 >= 0) "$pg0" else if (pg0 == -2L) "…" else if (pg0 == -1L) "✕" else "—", 13f, pcol0, true).apply { gravity = Gravity.CENTER; includeFontPadding = false
                background = GradientDrawable().apply { cornerRadius = dp(8).toFloat(); setColor(al(pcol0, if (DARK) 40 else 30)); setStroke(dp(1), al(pcol0, 150)) } },
                LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(12) })
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(text(p.name, 14f, if (dead) BAD else 0, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            val pg = pingOf[p.config]
            col.addView(text(p.kind + (if (pg != null) "  ·  " + (if (pg == -2L) T("در حال تست…", "testing…", "测试中…") else if (pg < 0) "✖ " + T("کار نمی‌کنه / تموم شده", "dead / expired", "不可用/已过期") else "✔ $pg ms") else "") + (if (on) "  ·  " + T("وصل", "on", "已连接") else ""), 11f,
                if (pg != null && pg >= 0) pingColor(pg) else if (pg == -1L) BAD else if (on) R1 else GREY))
            r.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            r.addView(text(ico("timer", "", R1, 16f), 16f).apply { gravity = Gravity.CENTER; setOnClickListener {
                pingOf[p.config] = -2; Thread { val d = ProxyVpnService.delay(this@MainActivity, p).let { if (it <= 0) -1L else it }; ui.post { pingOf[p.config] = d; drawProfiles() } }.start()
                UiKit.toastMake(this@MainActivity, T("تست پینگ…", "Testing…", "测试中…"), Toast.LENGTH_SHORT).show() } }, LinearLayout.LayoutParams(dp(34), dp(34)))
            r.addView(text(if (on) T("قطع", "Off", "断开") else T("اتصال", "Connect", "连接"), 12.5f, if (on) Color.WHITE else ON_ACC).apply { gravity = Gravity.CENTER; maxLines = 1
                background = if (on) dangerPill() else accent(12); elevation = dp(4).toFloat(); glow(this, if (on) BAD else R1); fx(this, 20)
                setOnClickListener { if (on) { buzz(); ProxyVpnService.stop(this@MainActivity); ui.postDelayed({ drawProfiles(); paint() }, 300) } else connectProfile(p) } },
                LinearLayout.LayoutParams(dp(66), dp(36)).apply { marginStart = dp(4) })
            r.addView(text(ico("close", "", BAD, 15f), 15f, BAD).apply { gravity = Gravity.CENTER; setOnClickListener {
                if (on) ProxyVpnService.stop(this@MainActivity)
                Profiles.save(this@MainActivity, Profiles.all(this@MainActivity).filterIndexed { i, _ -> i != idx }); drawProfiles() } }, LinearLayout.LayoutParams(dp(32), dp(32)))
            b.addView(r, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        } catch (_: Throwable) {} }
    }

    private fun connectProfile(p: Profile) {
        val i = VpnService.prepare(this)
        if (i != null) { pendingProfile = p; startActivityForResult(i, 44); return }
        if (running) stopSearch()
        if (DnsVpnService.active != null) { DnsVpnService.stop(this); DnsVpnService.active = null }
        ProxyVpnService.start(this, p)
        connectingSince = System.currentTimeMillis(); buzz(); try { setGo(false) } catch (_: Throwable) {}
        UiKit.toastMake(this, T("در حال اتصال به ${p.name}…", "Connecting to ${p.name}…", "正在连接 ${p.name}…"), Toast.LENGTH_SHORT).show()
        ui.postDelayed({
            val e = ProxyVpnService.error
            if (e != null) UiKit.toastMake(this, T("اتصال نشد: ", "Failed: ", "失败：") + e.take(120), Toast.LENGTH_LONG).show()
            drawProfiles(); paint()
        }, 2500)
    }
    private var orbStatus: TextView? = null
    private var orbChip: TextView? = null
    private var orbBar: UiKit.Bar? = null
    @Volatile private var progDone = 0; @Volatile private var progTotal = 0

    private fun paintOrbChip(t: String, col: Int, k: String) {
        orbChip?.let { c -> c.text = ico(k, t, col, 11.5f); c.setTextColor(col)
            c.background = GradientDrawable().apply { setColor(al(col, if (DARK) 38 else 30)); cornerRadius = dp(11).toFloat(); setStroke(dp(1), al(col, 120)) } }
    }
    private fun paintOrbStatus() {
        val o = orbStatus ?: return
        val a = DnsVpnService.active
        try {
            val pct = if (running && progTotal > 0) progDone.toFloat() / progTotal else -1f
            orbBar?.let { b -> b.visibility = if (running) View.VISIBLE else View.GONE; b.value = if (running && progTotal == 0) -1f else pct.coerceAtLeast(0f) }
            if (::radar.isInitialized) radar.progress = pct
            when {
                running -> paintOrbChip(T("در حال جستجو", "Searching", "搜索中"), R1, "globe")
                a == null && ProxyVpnService.active != null -> paintOrbChip(if (ProxyVpnService.ready) T("متصل", "Connected", "已连接") else T("در حال اتصال…", "Connecting…", "连接中…"), if (ProxyVpnService.ready) GOOD else MID, "shield")
                a != null -> paintOrbChip(T("متصل", "Connected", "已连接"), GOOD, "check")
                else -> paintOrbChip(T("وصل نیستی", "Not connected", "未连接"), GREY, "power")
            }
        } catch (_: Throwable) {}
        when {
            running -> {
                val pct = if (progTotal > 0) progDone * 100 / progTotal else 0
                o.setTextColor(R1)
                o.text = T("در حال پیدا کردن بهترین DNS برای ", "Finding the best DNS for ", "正在为 ") + GAMES[game].name + T("…", "…", " 查找最佳 DNS…") +
                    "\n" + (if (progTotal > 0) T("تست شده: ", "Tested: ", "已测试：") + "$progDone / $progTotal  ·  $pct%" else T("گرفتن لیست DNS…", "Loading DNS list…", "正在获取 DNS 列表…"))
            }
            a == null && ProxyVpnService.active != null -> {
                val sec = (System.currentTimeMillis() - ProxyVpnService.since) / 1000
                o.setTextColor(FG)
                o.text = "🛡 " + T("وصل به ", "Connected to ", "已连接 ") + ProxyVpnService.active + " · " + ProxyVpnService.kind +
                    "\n" + T("مدت اتصال: ", "Uptime: ", "时长：") + "%02d:%02d:%02d".format(sec / 3600, sec / 60 % 60, sec % 60) +
                    "\n" + speedLine() + "\n" + totalLine()
            }
            a != null -> {
                val sec = (System.currentTimeMillis() - DnsVpnService.since) / 1000
                val lp = DnsVpnService.livePing
                o.setTextColor(FG)
                o.text = T("متصل به ", "Connected to ", "已连接 ") + a + (if (DnsVpnService.label.isNotEmpty()) " · ${DnsVpnService.label}" else "") +
                    "\n" + T("پینگ: ", "Ping: ", "延迟：") + (if (lp >= 0) "$lp ms" else if (gamePing >= 0) "$gamePing ms" else "—") +
                    "  ·  " + T("مدت اتصال: ", "Uptime: ", "时长：") + "%02d:%02d:%02d".format(sec / 3600, sec / 60 % 60, sec % 60) +
                    "\n" + speedLine() + "\n" + totalLine()
            }
            else -> { o.setTextColor(GREY); o.text = T("بازی رو انتخاب کن و دکمه رو بزن تا بهترین DNS پیدا بشه", "Pick a game and tap the button to find the best DNS", "选择游戏并点击按钮查找最佳 DNS") }
        }
    }
    /** Orb: translucent halo ring, gradient core with a bright rim, and a glossy highlight on top. */
    private fun orbBg(c1: Int, c2: Int): android.graphics.drawable.Drawable {
        val halo = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(al(c1, if (DARK) 34 else 46)); setStroke(dp(1), al(c1, 120)) }
        val core = GradientDrawable(GradientDrawable.Orientation.BL_TR, if (ACCENT == Theme.GB && c1 == AC_L) intArrayOf(Color.parseColor("#3253F7"), Color.parseColor("#179BFC"), Color.parseColor("#12F3F4")) else intArrayOf(c2, c1)).apply { shape = GradientDrawable.OVAL; setStroke(dp(2), Color.argb(110, 255, 255, 255)) }
        val gloss = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.argb(70, 255, 255, 255), Color.argb(0, 255, 255, 255))).apply { shape = GradientDrawable.OVAL }
        return try { android.graphics.drawable.LayerDrawable(arrayOf(halo, core, gloss)).apply {
            setLayerInset(1, dp(9), dp(9), dp(9), dp(9)); setLayerInset(2, dp(30), dp(14), dp(30), dp(78)) } } catch (_: Throwable) { core }
    }
    private lateinit var countryHint: TextView
    @Volatile private var cancel = false
    @Volatile private var curPool: java.util.concurrent.ExecutorService? = null

    private fun setGo(searching: Boolean) {
        val connecting = !searching && isConnecting()
        val on = !connecting && isConnected()
        lastGoState = if (searching) 1 else if (connecting) 3 else if (on) 2 else 0
        try {
            val lbl: CharSequence = if (searching) T("لغو", "Cancel", "取消") else if (connecting) T("در حال\nاتصال…", "Connecting…", "连接中…") else if (on) T("متصل", "Connected", "已连接") else T("پیدا کردن\nDNS", "Find\nDNS", "查找\nDNS")
            val k = if (searching) "close" else "power"
            go.text = android.text.SpannableStringBuilder().append("o", IconSpan(IconDrawable(k, if (searching) Color.WHITE else ON_ACC), dp(if (searching) 34 else 46)), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE).append("\n").append(lbl)
        } catch (_: Throwable) { go.text = if (searching) "✕\n" + T("لغو", "Cancel", "取消") else if (on) "✓\n" + T("متصل", "Connected", "已连接") else "▶\n" + T("پیدا کردن\nDNS", "Find\nDNS", "查找\nDNS") }
        go.background = if (searching) orbBg(Color.argb(255, 70, 74, 84), Color.argb(255, 16, 18, 24)) else if (on) orbBg(lighten(GOOD), darken(GOOD)) else orbBg(AC_L, AC_D)
        glow(go, if (on) GOOD else R1)
        go.setTextColor(if (searching) Color.WHITE else ON_ACC)
        radar.color = if (on) GOOD else R1
        pulse?.color = if (searching) GREY else R1
        radar.mode = if (searching || connecting) 1 else if (on) 2 else 0
        setPulse(searching || connecting)
        paintOrbStatus()
    }
    private fun lighten(c0: Int) = Color.rgb(minOf(255, Color.red(c0) + 50), minOf(255, Color.green(c0) + 50), minOf(255, Color.blue(c0) + 50))
    private fun darken(c0: Int) = Color.rgb(Color.red(c0) * 5 / 10, Color.green(c0) * 5 / 10, Color.blue(c0) * 5 / 10)

    @Volatile private var gen = 0
    private val live = java.util.Collections.synchronizedList(ArrayList<Report>())

    private fun stopSearch() {
        cancel = true; gen++; curPool?.shutdownNow(); curPool = null
        running = false; setGo(false)
        val reps = synchronized(live) { live.toList() }.filter { it.stable }.sortedBy { it.score }
        showResults(reps)
        status.text = T("لغو شد · ${reps.size} DNS خوب تا اینجا", "Cancelled · ${reps.size} good DNS so far", "已取消 · 目前 ${reps.size} 个优质 DNS")
    }

    private fun quickOff() {
        buzz(); connectingSince = 0
        if (ProxyVpnService.active != null) ProxyVpnService.stop(this)
        DnsVpnService.stop(this); DnsVpnService.active = null; DnsVpnService.label = ""
        gamePing = -1; dnsPing = -1
        radar.mode = 0; setGo(false)
        status.text = T("قطع شد", "Disconnected", "已断开")
    }

    private fun resetAll() {
        if (ProxyVpnService.active != null) ProxyVpnService.stop(this)
        saveCustom(emptyList())
        cancel = true; gen++; curPool?.shutdownNow(); curPool = null; running = false
        if (DnsVpnService.active != null) {
            DnsVpnService.stop(this); DnsVpnService.active = null; DnsVpnService.label = ""
            DnsVpnService.queries.set(0); DnsVpnService.fails.set(0); DnsVpnService.totalMs.set(0)
        }
        gamePing = -1; dnsPing = -1; game = 0
        recreate()
    }

    private var dnsNote: View? = null
    private fun showResults(reps: List<Report>) {
        results.removeAllViews()
        if (reps.isNotEmpty()) dnsNote?.visibility = View.GONE
        var n = 0; var lastCat = ""
        if (reps.isEmpty()) { results.addView(emptyState()); return }
        reps.forEachIndexed { idx, r ->
            val (cat, cc) = verdict(r)
            if (cat != lastCat) { lastCat = cat; results.addView(catHeader(cat, cc)) }
            val v = rowCard(++n, r)
            results.addView(v)
            try { v.alpha = 0f; v.translationY = dp(14).toFloat(); v.animate().alpha(1f).translationY(0f).setStartDelay(minOf(idx, 12) * 45L).setDuration(260).start() } catch (_: Throwable) { v.alpha = 1f }
        }
    }

    private fun refresh() {
        results.removeAllViews(); status.text = ""
        paint(); start()
    }

    private fun settings() {
        val p = getSharedPreferences("s", MODE_PRIVATE)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
            layoutDirection = if (LANG == 0) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR }
        var changed = false
        var dlg: android.app.Dialog? = null
        fun group(icon: String, title: String, opts: List<String>, sel: Int, onPick: (Int) -> Unit): () -> Int {
            var cur = sel
            val card = sBox()
            card.addView(cardTitle(icon, title))
            // segmented control: a rounded track with the picked option as an accent pill
            val row = LinearLayout(this).apply { setPadding(dp(4), dp(4), dp(4), dp(4)); background = GradientDrawable().apply { setColor(al(GREY, if (DARK) 34 else 26)); cornerRadius = dp(13).toFloat() } }
            val bs = ArrayList<TextView>()
            fun paintG() = bs.forEachIndexed { i, t ->
                t.background = if (i == cur) GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(AC_L, R1, AC_D)).apply { cornerRadius = dp(11).toFloat() }
                    else GradientDrawable().apply { setColor(Color.TRANSPARENT); cornerRadius = dp(11).toFloat() }
                t.setTextColor(if (i == cur) ON_ACC else FG); t.elevation = if (i == cur) dp(4).toFloat() else 0f; glow(t)
            }
            opts.forEachIndexed { i, o ->
                val t = text(o, 13f).apply { gravity = Gravity.CENTER; maxLines = 2; setPadding(dp(4), 0, dp(4), 0); setOnClickListener { if (cur != i) { buzz(); cur = i; paintG(); onPick(i); changed = true } } }
                fx(t, 20, scale = false)
                bs.add(t); row.addView(t, LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginEnd = if (i < opts.size - 1) dp(4) else 0 })
            }
            paintG(); card.addView(row)
            box.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
            return { cur }
        }
        val langs = group("globe", T("زبان", "Language", "语言"), listOf("فارسی", "English", "中文"), LANG) { p.edit().putInt("lang", it).apply(); LANG = it; dlg?.dismiss() }
        val themeG = group("moon", T("حالت نمایش", "Appearance", "显示模式"), listOf(T("تیره", "Dark", "深色"), T("روشن", "Light", "浅色")), if (DARK) 0 else 1) { DARK = it == 0; p.edit().putBoolean("dark", DARK).apply(); dlg?.dismiss() }
        val maxOpts = listOf(100L, 150L, 200L)
        val maxG = group("chart", T("حداکثر پینگ قابل قبول", "Max acceptable ping", "最大可接受延迟"), maxOpts.map { "$it ms" }, maxOpts.indexOf(MAX_PING).coerceAtLeast(0)) { MAX_PING = maxOpts[it]; p.edit().putLong("max", MAX_PING).apply() }
        // ---- accent color ----
        try {
            val ccard = sBox()
            ccard.addView(cardTitle("palette", T("رنگ پوسته", "Theme color", "主题颜色")))
            // wrapping grid of round swatches; column count from the dialog width so it fits narrow screens
            val wdp = (resources.displayMetrics.widthPixels / resources.displayMetrics.density).toInt()
            val cols = ((wdp - 110) / 62).coerceIn(4, 7)
            val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            var row: LinearLayout? = null
            Theme.VISIBLE.forEachIndexed { pos, i -> val hex = Theme.SWATCH[i]
                if (pos % cols == 0) { row = LinearLayout(this); grid.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = if (pos == 0) 0 else dp(8) }) }
                val sw = try { Color.parseColor(hex) } catch (_: Throwable) { R1 }
                val sel = i == ACCENT
                val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                    setOnClickListener { if (ACCENT != i) { ACCENT = i; p.edit().putInt("accent", i).apply(); changed = true; dlg?.dismiss() } } }
                val fr = android.widget.FrameLayout(this)
                fr.addView(View(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.TRANSPARENT); if (sel) setStroke(dp(2), FG) } },
                    android.widget.FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER))
                fr.addView(View(this).apply { background = GradientDrawable(GradientDrawable.Orientation.TL_BR, Theme.SWATCH2[i]?.let { intArrayOf(sw, Color.parseColor(it)) } ?: intArrayOf(lighten(sw), sw, darken(sw))).apply { shape = GradientDrawable.OVAL; setStroke(dp(1), Color.argb(70, 255, 255, 255)) }
                    elevation = if (sel) dp(6).toFloat() else dp(2).toFloat() }, android.widget.FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER))
                if (sel) fr.addView(ImageView(this).apply { setImageDrawable(IconDrawable("check", if (hex == "#FFFFFF") Color.BLACK else Color.WHITE)); elevation = dp(7).toFloat(); setPadding(dp(7), dp(7), dp(7), dp(7)) },
                    android.widget.FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER))
                col.addView(fr, LinearLayout.LayoutParams(dp(44), dp(44)))
                col.addView(text(Theme.NAMES.getOrNull(i)?.getOrNull(LANG.coerceIn(0, 2)) ?: "", 10f, if (sel) FG else GREY).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(0, dp(2), 0, 0) })
                row?.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            }
            val rem = Theme.VISIBLE.size % cols
            if (rem != 0) repeat(cols - rem) { row?.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f)) }
            ccard.addView(grid)
            box.addView(ccard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        } catch (_: Throwable) {}
        group("power", T("حالت بازی (مزاحم نشو وقتی بازی می‌کنی)", "Game mode (Do Not Disturb while playing)", "游戏模式（勿扰）"), listOf(T("روشن", "On", "开"), T("خاموش", "Off", "关")), if (GameMode.enabled(this)) 0 else 1) {
            p.edit().putBoolean("gmode", it == 0).apply()
            if (it == 0 && !GameMode.granted(this)) try { UiKit.toastMake(this, T("اجازهٔ «مزاحم نشوید» رو به برنامه بده", "Allow Do Not Disturb access for the app", "请允许勿扰权限"), Toast.LENGTH_LONG).show()
                startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) } catch (_: Throwable) {}
            if (it == 1) GameMode.off(this)
        }
        group("swap", T("تعویض خودکار سرور (وقتی کانفیگ از کار بیفته)", "Auto failover (switch when a config dies)", "自动切换（配置失效时）"), listOf(T("روشن", "On", "开"), T("خاموش", "Off", "关")), if (p.getBoolean("failover", true)) 0 else 1) { p.edit().putBoolean("failover", it == 0).apply() }
        // ---- saved DNS ----
        val scard = sBox()
        scard.addView(cardTitle("disk", T("DNSهای ذخیره‌شده", "Saved DNS", "已保存的 DNS")))
        val slist = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun drawSaved() {
            slist.removeAllViews()
            val l = savedList()
            if (l.isEmpty()) slist.addView(text(T("هنوز چیزی ذخیره نکردی. توی «افزودن DNS دستی» دکمهٔ 💾 رو بزن.", "Nothing saved yet. Tap 💾 under manual DNS.", "尚未保存。请在手动 DNS 中点击 💾。"), 12f, GREY).apply { setPadding(0, dp(4), 0, 0) })
            l.forEach { ip ->
                val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; background = outline(16); setPadding(dp(12), dp(6), dp(6), dp(6)) }
                r.addView(text(ip, 15f, FG, true).apply { textDirection = View.TEXT_DIRECTION_LTR; maxLines = 1 }, LinearLayout.LayoutParams(0, -2, 1f))
                r.addView(text(T("اتصال", "Connect", "连接"), 12.5f, ON_ACC).apply { gravity = Gravity.CENTER; background = accent(10); elevation = dp(4).toFloat(); glow(this); fx(this, 20); maxLines = 1
                    setOnClickListener { dlg?.dismiss(); setDns(ip, null, T("ذخیره‌شده", "Saved", "已保存")) } }, LinearLayout.LayoutParams(dp(70), dp(36)).apply { marginEnd = dp(6) })
                r.addView(text("✕", 14f, BAD).apply { gravity = Gravity.CENTER; background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(al(BAD, 30)); setStroke(dp(1), al(BAD, 110)) }
                    setOnClickListener { saveSaved(savedList().apply { remove(ip) }); drawSaved() } }, LinearLayout.LayoutParams(dp(34), dp(34)))
                slist.addView(r, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            }
        }
        drawSaved(); scard.addView(slist)
        box.addView(scard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        try { extraSettings(box) } catch (_: Throwable) {}
        box.addView(text(T("تغییرات خودکار ذخیره می‌شن", "Changes save automatically", "更改会自动保存"), 11f, GREY).apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0) })
        // ---- update ----
        fun uChip(t: CharSequence, click: () -> Unit) = chipV(t, click)
        val ucard = sBox()
        val cur = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { "" }
        ucard.addView(cardTitle("download", T("بروزرسانی", "Updates", "更新")))
        val vrow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(12)) }
        vrow.addView(text(T("نسخهٔ نصب‌شده: ", "Installed version: ", "已安装版本："), 12.5f, GREY), LinearLayout.LayoutParams(-2, -2))
        vrow.addView(chip("v" + (cur ?: ""), R1, 11.5f), LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
        ucard.addView(vrow)
        ucard.addView(uChip(ico("refresh", T("بررسی بروزرسانی", "Check for update", "检查更新"), ON_ACC, 14f)) { UiKit.toastMake(this, T("در حال بررسی…", "Checking…", "检查中…"), Toast.LENGTH_SHORT).show(); Updater.check(this, LANG == 0, true) }.apply {
            background = accent(24); setTextColor(ON_ACC); textSize = 14f; elevation = dp(8).toFloat() },
            LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(2) })
        box.addView(ucard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        // ---- telegram channel ----
        val tgCard = sBox()
        tgCard.addView(cardTitle("info", T("کانال تلگرام", "Telegram channel", "Telegram 频道")))
        tgCard.addView(uChip(ico("info", T("کانال تلگرام", "Telegram channel", "Telegram 频道"), ON_ACC, 14f)) {
            try { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://t.me/DNS_parsa"))) } catch (_: Throwable) { UiKit.toastMake(this, "t.me/DNS_parsa", Toast.LENGTH_LONG).show() } }.apply {
            background = accent(24); setTextColor(ON_ACC); textSize = 14f; elevation = dp(8).toFloat() },
            LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(2) })
        box.addView(tgCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        // ---- about ----
        val acard = sBox()
        acard.addView(cardTitle("info", T("درباره برنامه", "About", "关于")))
        val vc = try { if (android.os.Build.VERSION.SDK_INT >= 28) packageManager.getPackageInfo(packageName, 0).longVersionCode.toString() else @Suppress("DEPRECATION") packageManager.getPackageInfo(packageName, 0).versionCode.toString() } catch (_: Throwable) { "" }
        val aboutTxt = T(
            "برنامهٔ DNS برای پیدا کردن کم‌پینگ‌ترین DNS برای بازی‌ها، اتصال وایرگارد و کانفیگ، و تست سرعت اینترنت ساخته شده.\n\n" +
                "نسخه: $cur ($vc)\nبازی‌ها: ${GAMES.size}\nپوسته‌ها: ${Theme.VISIBLE.size} تم\nزبان‌ها: فارسی، English، 中文\nاندروید ۶ به بالا\n\nهمهٔ تست‌ها روی خود گوشی انجام می‌شه و برنامه هیچ اطلاعات شخصی‌ای جمع نمی‌کنه.\n\nسازنده: پارسا مسعودی",
            "DNS finds the lowest-ping DNS for your games, connects WireGuard and configs, and tests your internet speed.\n\n" +
                "Version: $cur ($vc)\nGames: ${GAMES.size}\nThemes: ${Theme.VISIBLE.size}\nLanguages: فارسی, English, 中文\nAndroid 6.0+\n\nAll tests run on your phone, and the app collects no personal data.\n\nDeveloper: Parsa Masoudi",
            "DNS 为游戏寻找延迟最低的 DNS，支持 WireGuard 和配置连接，并可测试网速。\n\n" +
                "版本：$cur ($vc)\n游戏：${GAMES.size}\n主题：${Theme.VISIBLE.size} 种\n语言：فارسی、English、中文\nAndroid 6.0 及以上\n\n所有测试都在手机上完成，应用不收集任何个人信息。\n\n开发者：帕尔萨·马苏迪 (Parsa Masoudi)")
        val logo = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(12), dp(12), dp(12)); layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(al(R1, if (DARK) 60 else 40), al(R1, 8))).apply { cornerRadius = dp(10).toFloat(); setStroke(dp(1), al(R1, 120)) } }
        logo.addView(text("DNS", 15f, ON_ACC).apply { typeface = UiKit.display(this@MainActivity); gravity = Gravity.CENTER; includeFontPadding = false; letterSpacing = 0.05f
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(AC_L, R1, AC_D)).apply { cornerRadius = dp(9).toFloat() }; elevation = dp(6).toFloat(); glow(this) }, LinearLayout.LayoutParams(dp(56), dp(56)))
        val lcol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0) }
        lcol.addView(text("DNS", 20f, FG).apply { typeface = UiKit.display(this@MainActivity); letterSpacing = 0.12f; includeFontPadding = false })
        lcol.addView(text("v$cur · build $vc", 12f, GREY, true).apply { setPadding(0, dp(4), 0, 0) })
        logo.addView(lcol, LinearLayout.LayoutParams(0, -2, 1f))
        acard.addView(logo, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        acard.addView(text(aboutTxt, 12.5f, FG).apply { setLineSpacing(0f, 1.35f) })
        box.addView(acard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        box.addView(View(this), LinearLayout.LayoutParams(-1, dp(4)))
        val h = UiKit.themedDialog(this, T("تنظیمات", "Settings", "设置"), null, "gear", T("بستن", "Close", "关闭"), null, content = box,
            onDismiss = { if (changed && !running) recreate() })
        dlg = h?.dialog
    }

    /** Settings section card. */
    private fun sBox(): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(14), dp(14), dp(14))
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(RAISE, CH)).apply { cornerRadius = dp(11).toFloat(); setStroke(dp(1), al(R1, if (DARK) 50 else 65)) } }
    private fun sCard(kind: String, title: String): LinearLayout = sBox().apply {
        addView(cardTitle(kind, title)) }

    private fun extraSettings(box: LinearLayout) {
        val lp = { LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) } }
        // usage
        val us = sCard("chart", T("مصرف روزانه (۷ روز اخیر، وقتی وصل بودی)", "Daily usage (last 7 days, while connected)", "每日用量（近 7 天，连接期间）"))
        Usage.sample(this, true)
        val wk = Usage.week(this)
        us.addView(BarChart(this, wk, R1, GREY), LinearLayout.LayoutParams(-1, dp(130)))
        us.addView(text(T("مجموع هفته: ", "Week total: ", "本周合计：") + fmtB(wk.sumOf { it.second }) + "   ·   " + T("امروز: ", "Today: ", "今天：") + fmtB(wk.last().second), 12f, GREY).apply { gravity = Gravity.CENTER; setPadding(0, dp(6), 0, 0) })
        box.addView(us, lp())
    }

    // ================= Speed test tab =================
    private var spEngine: SpeedEngine? = null
    private var spGauge: SpeedGauge? = null
    private var spGraph: SpeedGraph? = null
    private var spBtn: TextView? = null
    private var spRing: PulseRing? = null
    private var spPulseAnim: android.animation.ValueAnimator? = null
    private var spPhaseTv: TextView? = null
    private var spRoute: TextView? = null
    private var spResult: LinearLayout? = null
    private val spTiles = ArrayList<LinearLayout>()
    private val spVals = ArrayList<TextView>()
    private val spSubs = ArrayList<TextView>()
    private var spPing = -1.0; private var spJit = -1.0; private var spDown = -1.0; private var spUp = -1.0

    private fun tabLabel(kind: String, label: CharSequence, color: Int): CharSequence = try {
        val px = (12f * 1.55f * resources.displayMetrics.scaledDensity).toInt()
        android.text.SpannableStringBuilder().append("o", IconSpan(IconDrawable(kind, color), px), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE).append("\n").append(label)
    } catch (_: Throwable) { label }

    private fun routeText() = if (ProxyVpnService.active != null && ProxyVpnService.ready) T("مسیر: از طریق ", "Route: via ", "路线：经由 ") + (ProxyVpnService.kind.ifEmpty { "Proxy" }) + " (SOCKS 127.0.0.1:10808)"
        else T("مسیر: اینترنت مستقیم", "Route: direct internet", "路线：直连")

    private fun speedPage(): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = card(24); setPadding(dp(16), dp(16), dp(16), dp(16)); elevation = dp(2).toFloat() }
        val hdr = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        hdr.addView(badge("bolt", 34).apply { elevation = dp(4).toFloat(); glow(this) }, LinearLayout.LayoutParams(dp(34), dp(34)))
        hdr.addView(text(T("تست سرعت", "Speed test", "测速"), 17f, FG).apply { setPadding(dp(10), 0, dp(8), 0) }, LinearLayout.LayoutParams(0, -2, 1f))
        hdr.addView(text("Cloudflare", 11f, ON_ACC, true).apply { gravity = Gravity.CENTER; background = accent(10); setPadding(dp(12), dp(4), dp(12), dp(4)) })
        box.addView(hdr)
        spRoute = text(routeText(), 11f, GREY).apply { setPadding(0, dp(10), 0, 0) }
        box.addView(spRoute)
        // gauge
        val g = SpeedGauge(this, AC_D, R1, AC_L, ST1, FG, GREY, font, try { UiKit.num(this) } catch (_: Throwable) { font }, DARK).apply { unit = "Mbps"; caption = "READY" }
        spGauge = g
        box.addView(g, LinearLayout.LayoutParams(-1, dp(290)).apply { topMargin = dp(4) })
        spPhaseTv = text(T("دکمهٔ شروع رو بزن", "Tap START", "点击开始"), 13f, GREY).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(6)) }
        box.addView(spPhaseTv, LinearLayout.LayoutParams(-1, -2))
        // big pulsing START button
        val fr = android.widget.FrameLayout(this)
        val ring = PulseRing(this).apply { color = R1; baseR = dp(56).toFloat() }
        spRing = ring
        fr.addView(ring, android.widget.FrameLayout.LayoutParams(-1, dp(170), Gravity.CENTER))
        val b = text("", 18f, ON_ACC).apply { gravity = Gravity.CENTER; elevation = dp(14).toFloat(); letterSpacing = 0.08f; glow(this); fx(this, 70, scale = false)
            background = orbBg(AC_L, AC_D)
            setOnClickListener { buzz(); if (spEngine != null) { speedRestart(); spPhaseTv?.text = T("تست متوقف شد", "Test stopped", "测试已停止") } else speedStart() } }
        spBtn = b
        fr.addView(b, android.widget.FrameLayout.LayoutParams(dp(124), dp(124), Gravity.CENTER))
        box.addView(fr, LinearLayout.LayoutParams(-1, dp(170)))
        // three stat tiles
        val row = LinearLayout(this)
        val defs = listOf(Triple("timer", T("پینگ", "Ping", "延迟"), "ms"), Triple("download", T("دانلود", "Download", "下载"), "Mbps"), Triple("upload", T("آپلود", "Upload", "上传"), "Mbps"))
        spTiles.clear(); spVals.clear(); spSubs.clear()
        defs.forEachIndexed { i, (ic, lab, u) ->
            val t = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(4), dp(10), dp(4), dp(10))
                background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(RAISE, CH)).apply { cornerRadius = dp(10).toFloat(); setStroke(dp(1), al(R1, if (DARK) 46 else 60)) } }
            t.addView(text(ico(ic, lab, R1, 12f), 12f, GREY).apply { gravity = Gravity.CENTER; maxLines = 1 })
            val v = text("—", 24f, FG, true).apply { gravity = Gravity.CENTER; maxLines = 1; setPadding(0, dp(2), 0, 0); setShadowLayer(dp(8).toFloat(), 0f, 0f, Color.argb(140, Color.red(R1), Color.green(R1), Color.blue(R1))) }
            t.addView(v)
            val sub = text(u, 10.5f, GREY).apply { gravity = Gravity.CENTER; maxLines = 1 }
            t.addView(sub)
            spTiles.add(t); spVals.add(v); spSubs.add(sub)
            row.addView(t, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = if (i < 2) dp(8) else 0 })
        }
        box.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        // live graph
        val gc = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = outline(18); setPadding(dp(12), dp(10), dp(12), dp(10)) }
        gc.addView(text(ico("chart", T("نمودار زندهٔ سرعت", "Live speed graph", "实时速度曲线"), R1, 12f), 12f, GREY))
        val gr = SpeedGraph(this, R1, AC_L, Color.argb(if (DARK) 46 else 60, Color.red(GREY), Color.green(GREY), Color.blue(GREY)), GREY, try { UiKit.num(this) } catch (_: Throwable) { font })
        spGraph = gr
        gc.addView(gr, LinearLayout.LayoutParams(-1, dp(110)))
        box.addView(gc, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        // result summary
        val res = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; setPadding(dp(14), dp(12), dp(14), dp(12)) }
        spResult = res
        box.addView(res, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        box.addView(text(T("پینگ: میانهٔ ۲۰ درخواست روی یک اتصال باز (بدون ۲ درخواست اول)، جیتر: میانگین اختلاف نمونه‌های پشت‌سرهم. دانلود: اول یه تست کوتاه، بعد ۶ اتصال موازی (~۱۰ ثانیه) و آپلود با ۴ اتصال (~۸ ثانیه)؛ ثانیه‌های اول حذف و نتیجه با میانگین مقاوم پنجره‌های ۱ ثانیه‌ای حساب می‌شه. اگه وایرگارد یا کانفیگ وصل باشه، تست از همون مسیر انجام می‌شه.",
            "Ping: median of 20 requests on one kept-alive connection (first 2 dropped); jitter: mean difference of consecutive samples. Download: short probe, then 6 parallel streams (~10 s); upload: 4 streams (~8 s). Warm-up is ignored and the result is a robust average of 1 s windows. When WireGuard or a config is connected, the test goes through it.",
            "延迟：同一长连接上 20 次请求的中位数（去掉前 2 次）；抖动：相邻样本差的平均值。下载先短测，再 6 路并行（约 10 秒）；上传 4 路（约 8 秒）。忽略预热阶段，结果为 1 秒窗口的稳健平均。连接 WireGuard 或配置时将经由其测试。"), 11f, GREY).apply { setPadding(0, dp(10), 0, 0); setLineSpacing(0f, 1.2f) })
        speedIdle()
        return box
    }

    private fun spTileActive(k: Int) {
        spTiles.forEachIndexed { i, t -> (t.background as? GradientDrawable)?.setStroke(dp(if (i == k) 2 else 1), if (i == k) R1 else al(R1, if (DARK) 46 else 60)); t.elevation = if (i == k) dp(6).toFloat() else 0f; glow(t)
            t.animate().scaleX(if (i == k) 1.04f else 1f).scaleY(if (i == k) 1.04f else 1f).setDuration(220).start() }
    }

    private fun spButton(running: Boolean) {
        spBtn?.text = if (running) ico("stop", T("توقف", "STOP", "停止"), ON_ACC, 17f) else ico("play", if (spDown >= 0) T("دوباره", "AGAIN", "再测") else T("شروع", "START", "开始"), ON_ACC, 18f)
    }

    /** Pulsing START button: slow while idle, fast while testing. Only runs while the tab is shown. */
    private fun spPulse(on: Boolean) {
        try {
            spPulseAnim?.cancel(); spPulseAnim = null
            if (!on) { spRing?.progress = -1f; spBtn?.scaleX = 1f; spBtn?.scaleY = 1f; return }
            spPulseAnim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                duration = if (spEngine != null) 900 else 1700; repeatCount = android.animation.ValueAnimator.INFINITE; interpolator = android.view.animation.LinearInterpolator()
                addUpdateListener { a -> val f = a.animatedValue as Float; spRing?.progress = f
                    val s = 1f + 0.05f * Math.sin(f * 2 * Math.PI).toFloat(); spBtn?.scaleX = s; spBtn?.scaleY = s }
                start()
            }
        } catch (_: Throwable) {}
    }

    private fun speedIdle() {
        spButton(false); spTileActive(-1)
        spGauge?.apply { active = false; upload = false; target = 0f; number = ""; unit = "Mbps"; caption = "READY"; invalidate() }
    }

    private fun speedCancel(byUser: Boolean) {
        val e = spEngine ?: return
        spEngine = null
        try { e.cancel() } catch (_: Throwable) {}
        speedIdle()
        spPhaseTv?.setTextColor(GREY); spPhaseTv?.text = if (byUser) T("تست متوقف شد", "Test stopped", "测试已停止") else T("دکمهٔ شروع رو بزن", "Tap START", "点击开始")
        if (byUser) spPulse(true)
    }

    /** Cancels any running test and resets everything to the idle state (no new test). */
    private fun speedRestart() {
        try {
            spEngine?.let { e -> spEngine = null; try { e.cancel() } catch (_: Throwable) {} }
            spPing = -1.0; spJit = -1.0; spDown = -1.0; spUp = -1.0
            spVals.forEach { it.text = "—"; it.setTextColor(FG) }; spSubs.getOrNull(0)?.text = "ms"; spSubs.getOrNull(1)?.text = "Mbps"; spSubs.getOrNull(2)?.text = "Mbps"
            spGraph?.clear(); spResult?.removeAllViews(); spResult?.visibility = View.GONE
            speedIdle()
            spRoute?.text = routeText()
            spPhaseTv?.setTextColor(GREY); spPhaseTv?.text = T("دکمهٔ شروع رو بزن", "Tap START", "点击开始")
            spPulse(true)
        } catch (_: Throwable) { try { spEngine = null; speedIdle() } catch (_: Throwable) {} }
    }

    private fun fmtMbps(v: Double) = if (v < 0) "✖" else if (v >= 100) "%.0f".format(v) else "%.1f".format(v)

    private fun speedStart() {
        if (spEngine != null) return
        spPing = -1.0; spJit = -1.0; spDown = -1.0; spUp = -1.0
        spVals.forEach { it.text = "—" }; spSubs.getOrNull(0)?.text = "ms"; spSubs.getOrNull(1)?.text = "Mbps"; spSubs.getOrNull(2)?.text = "Mbps"
        spGraph?.clear(); spResult?.visibility = View.GONE; spRoute?.text = routeText()
        val gauge = spGauge
        val eng = SpeedEngine(object : SpeedEngine.Listener {
            override fun onPhase(phase: Int) {
                spTileActive(phase)
                spPhaseTv?.setTextColor(R1)
                spPhaseTv?.text = when (phase) { 0 -> T("در حال اندازه‌گیری پینگ و جیتر…", "Measuring ping & jitter…", "正在测量延迟与抖动…")
                    1 -> T("در حال تست دانلود (چند اتصال موازی)…", "Testing download (parallel streams)…", "正在测试下载（多路并行）…")
                    else -> T("در حال تست آپلود (۴ اتصال موازی)…", "Testing upload (4 streams)…", "正在测试上传（4 路）…") }
                gauge?.apply { active = true; when (phase) {
                    0 -> { upload = false; unit = "ms"; number = "…"; caption = "PING"; target = 0f }
                    1 -> { upload = false; unit = "Mbps"; number = ""; caption = "DOWNLOAD"; target = 0f }
                    else -> { upload = true; unit = "Mbps"; number = ""; caption = "UPLOAD"; target = 0f } }; invalidate() }
            }
            override fun onPing(ms: Double, jitter: Double, done: Boolean) {
                spPing = ms; spJit = jitter
                spVals.getOrNull(0)?.apply { text = "%.0f".format(ms); setTextColor(pingColor(ms.toLong())) }
                spSubs.getOrNull(0)?.text = "ms · " + T("جیتر ", "jitter ", "抖动 ") + "%.0f".format(jitter)
                gauge?.apply { number = "%.0f".format(ms); target = ms.toFloat().coerceIn(0f, 500f); invalidate() }
            }
            override fun onSample(phase: Int, mbps: Double, tSec: Double) {
                gauge?.target = mbps.toFloat(); gauge?.invalidate()
                spVals.getOrNull(phase)?.text = fmtMbps(mbps)
                spGraph?.add(phase == 2, tSec.toFloat(), mbps.toFloat())
            }
            override fun onDone(ping: Double, jitter: Double, down: Double, up: Double, viaProxy: Boolean) {
                spEngine = null
                spDown = down; spUp = up
                spVals.getOrNull(1)?.text = fmtMbps(down); spVals.getOrNull(2)?.text = fmtMbps(up)
                spTileActive(-1); spButton(false)
                gauge?.apply { active = false; upload = false; target = maxOf(0.0, down).toFloat(); number = ""; unit = "Mbps"; caption = "DOWNLOAD"; invalidate() }
                spPhaseTv?.setTextColor(GOOD); spPhaseTv?.text = T("تست تموم شد", "Test complete", "测试完成")
                showSpeedResult(ping, jitter, down, up, viaProxy)
                spPulse(true); buzz()
            }
            override fun onError(msg: String) {
                spEngine = null; speedIdle(); spPulse(true)
                spPhaseTv?.setTextColor(BAD); spPhaseTv?.text = msg
            }
        })
        spEngine = eng
        spButton(true); spPulse(true)
        try { eng.start() } catch (_: Throwable) { spEngine = null; speedIdle() }
    }

    private fun showSpeedResult(ping: Double, jitter: Double, down: Double, up: Double, viaProxy: Boolean) {
        val r = spResult ?: return
        r.removeAllViews()
        val (grade, col, desc) = when {
            ping in 0.0..60.0 && jitter <= 15 && down >= 10 -> Triple(T("عالی برای گیم", "Excellent for gaming", "非常适合游戏"), GOOD,
                T("پینگ پایین و پایدار؛ مناسب بازی‌های رقابتی مثل پابجی و کالاف.", "Low, stable ping; great for competitive games like PUBG and COD.", "延迟低且稳定，适合 PUBG、COD 等竞技游戏。"))
            ping in 0.0..120.0 && jitter <= 40 && down >= 3 -> Triple(T("خوب", "Good", "良好"), MID,
                T("برای بیشتر بازی‌ها قابل قبوله؛ ممکنه گاهی لگ حس کنی.", "Fine for most games; you may feel occasional lag.", "大多数游戏可用，偶尔可能卡顿。"))
            else -> Triple(T("ضعیف", "Poor", "较差"), BAD,
                T("پینگ یا نوسان بالاست؛ یه DNS یا سرور دیگه رو امتحان کن.", "High ping or jitter; try another DNS or server.", "延迟或抖动较高，请尝试其他 DNS 或服务器。"))
        }
        r.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.argb(if (DARK) 60 else 30, Color.red(col), Color.green(col), Color.blue(col)), CARD)).apply { cornerRadius = dp(11).toFloat(); setStroke(dp(2), col) }
        r.elevation = dp(4).toFloat(); glow(r, col)
        r.addView(text(T("نتیجه", "Result", "结果"), 12f, GREY).apply { gravity = Gravity.CENTER })
        r.addView(text(grade, 24f, col).apply { gravity = Gravity.CENTER; setShadowLayer(dp(10).toFloat(), 0f, 0f, col) })
        r.addView(text(desc, 12.5f, FG).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, dp(8)); setLineSpacing(0f, 1.2f) })
        val line = T("پینگ ", "Ping ", "延迟 ") + "%.0f ms".format(ping) + "  ·  " + T("جیتر ", "Jitter ", "抖动 ") + "%.0f ms".format(jitter) +
            "\n⬇ " + fmtMbps(down) + " Mbps   ·   ⬆ " + fmtMbps(up) + " Mbps"
        r.addView(text(line, 13f, FG, true).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.25f) })
        r.addView(text(if (viaProxy) T("از طریق اتصال وایرگارد/کانفیگ", "Through the WireGuard/config connection", "经由 WireGuard/配置连接") else T("اینترنت مستقیم", "Direct internet", "直连"), 11f, GREY).apply { gravity = Gravity.CENTER; setPadding(0, dp(6), 0, 0) })
        r.visibility = View.VISIBLE
    }

    // ================= Config scan chooser (app-styled) =================
    private fun scanQr() {
        try {
            val d = android.app.Dialog(this)
            d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(16))
                background = UiKit.cardBg(this@MainActivity); setPadding(dp(22), dp(20), dp(22), dp(20))
                layoutDirection = if (LANG == 0) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR }
            val hdr = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            hdr.addView(text(ico("camera", T("اسکن QR کانفیگ", "Scan config QR", "扫描配置二维码"), R1, 16f), 16f, R1), LinearLayout.LayoutParams(0, -2, 1f))
            hdr.addView(ImageButton(this).apply { setImageDrawable(IconDrawable("close", GREY)); background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(CH); setStroke(dp(1), ST1) }
                setPadding(dp(8), dp(8), dp(8), dp(8)); scaleType = ImageView.ScaleType.FIT_CENTER; setOnClickListener { d.dismiss() } }, LinearLayout.LayoutParams(dp(34), dp(34)))
            box.addView(hdr)
            box.addView(View(this).apply { background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.TRANSPARENT, R1, Color.TRANSPARENT)) }, LinearLayout.LayoutParams(-1, dp(2)).apply { topMargin = dp(8); bottomMargin = dp(4) })
            box.addView(text(T("کد QR کانفیگ (vless / vmess / trojan / ss) رو با دوربین اسکن کن یا از یه عکس / اسکرین‌شات بخون.", "Scan a config QR (vless / vmess / trojan / ss) with the camera or read it from an image / screenshot.", "用相机扫描配置二维码，或从图片/截图读取。"), 12f, GREY).apply { setLineSpacing(0f, 1.2f); setPadding(0, dp(4), 0, dp(6)) })
            fun option(icon: String, title: String, sub: String, click: () -> Unit): View {
                val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(10), dp(12), dp(10)); elevation = dp(4).toFloat()
                    background = raisedBg(16)
                    setOnTouchListener { v, e -> when (e.action) { android.view.MotionEvent.ACTION_DOWN -> { v.scaleX = .97f; v.scaleY = .97f }
                        android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> { v.scaleX = 1f; v.scaleY = 1f } }; false }
                    setOnClickListener { d.dismiss(); click() } }
                r.addView(ImageView(this).apply { setImageDrawable(IconDrawable(icon, ON_ACC)); setPadding(dp(10), dp(10), dp(10), dp(10)); elevation = dp(6).toFloat()
                    background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(AC_L, R1, AC_D)).apply { shape = GradientDrawable.OVAL; setStroke(dp(1), AC_S) } }, LinearLayout.LayoutParams(dp(46), dp(46)))
                val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(12), 0) }
                col.addView(text(title, 15f, FG)); col.addView(text(sub, 11.5f, GREY))
                r.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
                r.addView(text(if (LANG == 0) "‹" else "›", 22f, R1))
                return r
            }
            box.addView(option("camera", T("دوربین", "Camera", "相机"), T("اسکن زنده با دوربین گوشی", "Live scan with the phone camera", "使用相机实时扫描")) {
                if (android.os.Build.VERSION.SDK_INT >= 23 && checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                    requestPermissions(arrayOf(android.Manifest.permission.CAMERA), 12)
                else startActivityForResult(Intent(this, ScanActivity::class.java), 45)
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            box.addView(option("image", T("از عکس / اسکرین‌شات", "From image / screenshot", "从图片 / 截图"), T("انتخاب عکسی که کد QR داره", "Pick a picture that contains the QR", "选择包含二维码的图片")) {
                try { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 43) } catch (_: Throwable) { UiKit.toastMake(this, T("باز نشد", "Couldn't open", "无法打开"), Toast.LENGTH_SHORT).show() }
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            box.addView(UiKit.secondaryBtn(this, T("بستن", "Close", "关闭")).apply { setOnClickListener { d.dismiss() } }, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(12) })
            d.setContentView(box)
            d.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            d.show()
            d.window?.setLayout((resources.displayMetrics.widthPixels * 0.9f).toInt(), android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
        } catch (_: Throwable) {
            try { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 43) } catch (_: Throwable) {}
        }
    }

    private var hadData = false
    private fun whatsNew(force: Boolean = false) {
        try {
            val p = getSharedPreferences("s", MODE_PRIVATE)
            val cur = packageManager.getPackageInfo(packageName, 0).versionName ?: ""
            val seen = p.getString("seenver", null)
            if (!force) {
                if (seen == cur) return
                p.edit().putString("seenver", cur).apply()
                // fresh install (no older data): don't show
                if (seen == null && !hadData) return
            }
            UiKit.themedDialog(this, T("تازه‌های نسخهٔ ", "What's new in ", "新版本 ") + cur, WHATS_NEW, "bolt", T("عالیه", "Great", "好的"), null)
        } catch (_: Throwable) {}
    }

    /** Gaming intro on every launch (~2.4 s), drawn over the already-built UI; tap to skip. */
    private fun splash() {
        try {
            val sv = SplashView(this, R1, AC_L, AC_D, try { UiKit.display(this) } catch (_: Throwable) { font }, T("قوی‌ترین DNS برای بازی", "THE STRONGEST DNS FOR GAMING", "游戏最强 DNS"),
                BG, FG, fontR ?: font, DARK)
            val f = android.widget.FrameLayout(this).apply { setBackgroundColor(BG); isClickable = true }
            f.addView(sv, android.widget.FrameLayout.LayoutParams(-1, -1))
            addContentView(f, android.view.ViewGroup.LayoutParams(-1, -1))
            try { window.statusBarColor = BG; window.navigationBarColor = BG } catch (_: Throwable) {}
            var gone = false
            fun finish(fast: Boolean) {
                if (gone) return; gone = true
                try { window.statusBarColor = BG; window.navigationBarColor = BG } catch (_: Throwable) {}
                try { f.animate().alpha(0f).scaleX(1.04f).scaleY(1.04f).setDuration(if (fast) 160 else 280).withEndAction { try { (f.parent as? android.view.ViewGroup)?.removeView(f) } catch (_: Throwable) {} }.start() }
                catch (_: Throwable) { try { (f.parent as? android.view.ViewGroup)?.removeView(f) } catch (_: Throwable) {} }
            }
            f.setOnClickListener { finish(true) }
            ui.postDelayed({ finish(false) }, sv.total)
        } catch (_: Throwable) {}
    }

    private fun handleIntent(i: Intent?) {
        try {
            if (i?.action != ACTION_TOGGLE) return
            i.action = null
            if (DnsVpnService.active != null || ProxyVpnService.active != null) { quickOff(); paint(); return }
            val p = getSharedPreferences("s", MODE_PRIVATE)
            val d = p.getString("lastdns", null)
            if (d == null) { UiKit.toastMake(this, T("اول یه بار یه DNS وصل کن", "Connect a DNS once first", "请先连接一次 DNS"), Toast.LENGTH_LONG).show(); return }
            setDns(d, null, p.getString("lastlabel", "") ?: "")
        } catch (_: Throwable) {}
    }
    override fun onNewIntent(intent: Intent?) { super.onNewIntent(intent); handleIntent(intent) }
    override fun onDestroy() { try { netCb?.let { (getSystemService(CONNECTIVITY_SERVICE) as android.net.ConnectivityManager).unregisterNetworkCallback(it) }; netCb = null } catch (_: Throwable) {}; try { speedCancel(false) } catch (_: Throwable) {}; try { ui.removeCallbacksAndMessages(null); pulseAnim?.cancel(); spPulseAnim?.cancel() } catch (_: Throwable) {}; super.onDestroy() }

    private var tickN = 0
    private fun tick() {
        sampleSpeed()
        listOf(wgSpd to true, cfgSpd to false).forEach { (v, wg) -> v ?: return@forEach
            val on = ProxyVpnService.active != null && (ProxyVpnService.kind == "WireGuard") == wg
            v.visibility = if (on) View.VISIBLE else View.GONE
            if (on) v.text = speedLine() + "\n" + totalLine() }
        if (DnsVpnService.active != null) paintInfo()
        try { val nm = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
            if (DnsVpnService.active == null) nm.cancel(7); if (ProxyVpnService.active == null) nm.cancel(8) } catch (_: Throwable) {}
        paintOrbStatus()
        try {
            if (connectingSince > 0 && (isConnected() || ProxyVpnService.error != null || System.currentTimeMillis() - connectingSince > 15000)) connectingSince = 0
            if (::radar.isInitialized && !running && goState() != lastGoState) setGo(false)
            connUi()
            val pn = ProxyVpnService.active
            if (pn != lastProxyName) { val prev = lastProxyName; lastProxyName = pn; if (prev != null && pn != null) drawProfiles() }
            tickN++
            if (tickN % 6 == 0) { DnsWidget.update(this); Usage.sample(this) }
        } catch (_: Throwable) {}
        ui.postDelayed({ tick() }, 500)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun round(c: Int, r: Int) = GradientDrawable().apply { setColor(c); cornerRadius = dp(if (r >= 12) maxOf(8, r * 11 / 20) else r).toFloat() }
    // ===== 12.0 design system: glass surfaces, pills, glows (all from the theme palette) =====
    private fun al(c: Int, a: Int) = Color.argb(a.coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))
    /** Inner surface (inputs, rows, chips): soft fill + hairline accent border. */
    private fun outline(r: Int = 14) = GradientDrawable().apply { setColor(CH); cornerRadius = dp(r).toFloat(); setStroke(dp(1), al(R1, if (DARK) 46 else 60)) }
    /** Accent gradient; small radii are promoted to pills. */
    private fun accent(r: Int) = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(AC_L, R1, AC_D)).apply { cornerRadius = dp(maxOf(8, r * 11 / 20, 12)).toFloat() }
    /** Glass card: vertical gradient body, accent hairline and a light sheen across the top. */
    private fun card(r: Int = 22): android.graphics.drawable.Drawable {
        val body = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(CG1, CG2)).apply { cornerRadius = dp(r).toFloat(); setStroke(dp(1), al(R1, if (DARK) 60 else 70)) }
        val sheen = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(al(if (DARK) Color.WHITE else R1, if (DARK) 14 else 10), al(Color.WHITE, 0))).apply { cornerRadius = dp(r).toFloat() }
        return try { android.graphics.drawable.LayerDrawable(arrayOf(body, sheen)).apply { setLayerInset(1, dp(1), dp(1), dp(1), dp(40)) } } catch (_: Throwable) { body }
    }
    private fun border() = card()
    /** App background: palette gradient with a soft accent glow at the top. */
    private fun appBg(): android.graphics.drawable.Drawable {
        val base = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(G1, G2, G3))
        return try {
            val glow = GradientDrawable().apply { gradientType = GradientDrawable.RADIAL_GRADIENT; colors = intArrayOf(al(R1, if (DARK) 52 else 34), al(R1, 0))
                gradientRadius = dp(380).toFloat(); setGradientCenter(0.5f, 0f) }
            android.graphics.drawable.LayerDrawable(arrayOf(base, glow))
        } catch (_: Throwable) { base }
    }
    /** Colored shadow (API 28+) so raised accent elements glow in the theme color. */
    private fun glow(v: View, c: Int = R1) { try { if (android.os.Build.VERSION.SDK_INT >= 28) { v.outlineSpotShadowColor = c; v.outlineAmbientShadowColor = c } } catch (_: Throwable) {} }
    /** Ripple + press-scale feedback. */
    private fun fx(v: View, r: Int = 16, scale: Boolean = true) {
        try { if (android.os.Build.VERSION.SDK_INT >= 23) v.foreground = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(al(R1, 60)), null,
            GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(r).toFloat() }) } catch (_: Throwable) {}
        if (scale) v.setOnTouchListener { x, e -> when (e.action) {
            android.view.MotionEvent.ACTION_DOWN -> x.animate().scaleX(.96f).scaleY(.96f).setDuration(90).start()
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> x.animate().scaleX(1f).scaleY(1f).setDuration(160).start() }; false }
    }
    /** Small rounded-square gradient badge holding an icon. */
    private fun badge(kind: String, size: Int = 28, col: Int = ON_ACC, bg: android.graphics.drawable.Drawable? = null) = ImageView(this).apply {
        try { setImageDrawable(IconDrawable(kind, col)) } catch (_: Throwable) {}
        val pd = dp(size) / 5; setPadding(pd, pd, pd, pd); scaleType = ImageView.ScaleType.FIT_CENTER
        background = bg ?: GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(AC_L, R1, AC_D)).apply { cornerRadius = dp(size).toFloat() * 0.32f }
    }
    /** Colored pill chip (status, quality). */
    private fun chip(t: CharSequence, col: Int, size: Float = 11f) = text(t, size, col, true).apply { gravity = Gravity.CENTER; maxLines = 1; includeFontPadding = false
        setPadding(dp(10), dp(4), dp(10), dp(4)); background = GradientDrawable().apply { setColor(al(col, if (DARK) 38 else 30)); cornerRadius = dp(11).toFloat(); setStroke(dp(1), al(col, 110)) } }
    /** Section header: icon badge, title and a fading rule. */
    private fun sectionHead(k: String, t: String, top: Int = 18): View = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL; setPadding(dp(2), dp(top), dp(2), dp(8))
        addView(badge(k, 26), LinearLayout.LayoutParams(dp(26), dp(26)))
        addView(text(t, 14.5f, FG).apply { setPadding(dp(10), 0, dp(10), 0); maxLines = 2 }, LinearLayout.LayoutParams(-2, -2))
        addView(View(this@MainActivity).apply { background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, if (layoutDirectionRtl()) intArrayOf(al(R1, 0), al(R1, 90)) else intArrayOf(al(R1, 90), al(R1, 0))) },
            LinearLayout.LayoutParams(0, dp(1), 1f))
    }
    private fun layoutDirectionRtl() = LANG == 0
    /** Title row used at the top of settings / dialog cards. */
    private fun cardTitle(k: String, t: String, bottom: Int = 10): View = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(bottom))
        addView(badge(k, 30), LinearLayout.LayoutParams(dp(30), dp(30)))
        addView(text(t, 14.5f, FG).apply { setPadding(dp(10), 0, dp(4), 0) }, LinearLayout.LayoutParams(0, -2, 1f))
    }
    /** Pill gradient for "danger" actions (disconnect). */
    private fun dangerPill() = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(lighten(BAD), BAD, darken(BAD))).apply { cornerRadius = dp(15).toFloat() }
    private fun text(s: CharSequence, size: Float = 14f, color: Int = 0, digital: Boolean = false) =
        TextView(this).apply { text = s; textSize = size; setTextColor(if (color == 0) FG else color); typeface = if (digital) digi else if (size <= 12.5f) (fontR ?: font) else font }
    /** Icon + label as one CharSequence (icon drawn inline, centered). */
    private fun ico(kind: String, label: CharSequence, color: Int, sizeSp: Float = 14f): CharSequence = try {
        val px = (sizeSp * 1.3f * resources.displayMetrics.scaledDensity).toInt()
        android.text.SpannableStringBuilder().append("o", IconSpan(IconDrawable(kind, color), px), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE).append("  ").append(label)
    } catch (_: Throwable) { label }
    private fun buzz() { try { val v = window.decorView; v.performHapticFeedback(if (android.os.Build.VERSION.SDK_INT >= 30) android.view.HapticFeedbackConstants.CONFIRM else android.view.HapticFeedbackConstants.LONG_PRESS, android.view.HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING) } catch (_: Throwable) {} }
    private fun btn(t: String, click: () -> Unit) = Button(this).apply {
        text = t; typeface = font; isAllCaps = false; textSize = 14f; setTextColor(FG); background = raisedBg(); elevation = dp(3).toFloat(); stateListAnimator = null
        minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0; setPadding(dp(12), 0, dp(12), 0); glow(this); fx(this, 20)
        setOnClickListener { if (!running) click() }
    }
    private fun pingColor(ms: Long) = if (ms < 0) BAD else if (ms < 80) GOOD else if (ms < 160) MID else BAD
    private fun say(s: String) = ui.post { status.text = s }

    private fun paint() {
        if (::radar.isInitialized && !running) setGo(false)
        gameCards.forEachIndexed { i, (cv, nm, tk) -> val sel = i == game
            cv.background = if (sel) GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(al(R1, if (DARK) 70 else 45), CG2)).apply { cornerRadius = dp(12).toFloat(); setStroke(dp(2), R1) }
                else GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(CG1, CG2)).apply { cornerRadius = dp(12).toFloat(); setStroke(dp(1), al(R1, if (DARK) 40 else 55)) }
            cv.elevation = if (sel) dp(8).toFloat() else dp(1).toFloat(); glow(cv)
            nm.setTextColor(if (sel) FG else GREY); tk.visibility = if (sel) View.VISIBLE else View.INVISIBLE }
        paintInfo(); paintNet()
    }

    private fun paintInfo() {
        val a = DnsVpnService.active
        if (a == null) {
            infoText.text = T("DNS چنجر: خاموش\nاز نتیجه‌ها «اتصال» رو بزن", "DNS changer: off\nTap \"Connect\" on a result", "DNS 切换：关闭\n在结果中点击“连接”")
            infoText.setTextColor(GREY); offBtn.visibility = View.GONE; return
        }
        offBtn.visibility = View.VISIBLE; infoText.setTextColor(FG)
        val sec = (System.currentTimeMillis() - DnsVpnService.since) / 1000
        val q = DnsVpnService.queries.get(); val f = DnsVpnService.fails.get()
        val ok = q - f
        val avg = if (ok > 0) DnsVpnService.totalMs.get() / ok else -1
        infoText.text = buildString {
            append(T("● وصل · ", "● Connected · ", "● 已连接 · ") + "$a\n")
            if (DnsVpnService.label.isNotEmpty()) append(T("سرویس: ", "Provider: ", "服务商：") + "${DnsVpnService.label}\n")
            append(T("زمان اتصال: ", "Uptime: ", "连接时长：") + "%02d:%02d:%02d\n".format(sec / 3600, sec / 60 % 60, sec % 60))
            append(T("درخواست‌ها: ", "Queries: ", "请求：") + "$q   " + T("ناموفق: ", "Failed: ", "失败：") + "$f\n")
            append(T("میانگین جواب: ", "Avg response: ", "平均响应：") + (if (avg < 0) "—" else "$avg ms") + "\n")
            append(speedLine() + "   ·   " + totalLine() + "\n")
            append(T("پینگ DNS: ", "DNS ping: ", "DNS 延迟：") + (if (dnsPing < 0) "—" else "$dnsPing ms") + T("   پینگ بازی: ", "   Game ping: ", "   游戏延迟：") + (if (gamePing < 0) "—" else "$gamePing ms"))
        }
    }

    private fun customList(): MutableList<String> = (getSharedPreferences("s", MODE_PRIVATE).getString("custom", "") ?: "").split(",").filter { Net.isIp(it) }.toMutableList()
    /** 13.6: Instagram-style bookmark toggle: outline when not saved, filled accent when saved. */
    private fun bookmarkBtn(ip: String, onChange: () -> Unit): View = android.widget.ImageView(this).apply {
        val saved = ip in savedList()
        setImageDrawable(IconDrawable(if (saved) "bookmarkf" else "bookmark", if (saved) R1 else FG))
        setPadding(dp(8), dp(7), dp(8), dp(7)); background = raisedBg(10); isClickable = true
        contentDescription = T("ذخیره", "Save", "保存")
        setOnClickListener {
            val l = savedList()
            if (ip in l) { l.remove(ip); saveSaved(l); UiKit.toastMake(this@MainActivity, T("از ذخیره‌ها برداشته شد", "Removed from saved", "已取消保存"), Toast.LENGTH_SHORT).show() }
            else { l.add(0, ip); saveSaved(l); UiKit.toastMake(this@MainActivity, T("ذخیره شد؛ توی تنظیمات هست", "Saved — find it in Settings", "已保存，可在设置中查看"), Toast.LENGTH_SHORT).show() }
            try { animate().scaleX(1.2f).scaleY(1.2f).setDuration(110).withEndAction { animate().scaleX(1f).scaleY(1f).setDuration(110).start() }.start() } catch (_: Throwable) {}
            onChange()
        }
    }
    private fun savedList(): MutableList<String> = (getSharedPreferences("s", MODE_PRIVATE).getString("saved", "") ?: "").split(",").filter { Net.isIp(it) }.toMutableList()
    private fun saveSaved(l: List<String>) = getSharedPreferences("s", MODE_PRIVATE).edit().putString("saved", l.joinToString(",")).apply()
    private fun saveCustom(l: List<String>) = getSharedPreferences("s", MODE_PRIVATE).edit().putString("custom", l.joinToString(",")).apply()

    private fun iconBtn(name: String, always: Boolean = false, click: () -> Unit) = ImageButton(this).apply {
        try { setImageDrawable(IconDrawable(name, R1)) } catch (_: Throwable) { try { setImageBitmap(android.graphics.BitmapFactory.decodeStream(assets.open("ui/$name.png"))); setColorFilter(R1) } catch (_: Exception) {} }
        scaleType = android.widget.ImageView.ScaleType.FIT_CENTER; setPadding(dp(11), dp(11), dp(11), dp(11))
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(RAISE, CH)).apply { cornerRadius = dp(8).toFloat(); setStroke(dp(1), al(R1, 110)) }
        elevation = dp(4).toFloat(); glow(this); fx(this, 15)
        setOnClickListener { click() }
    }

    /** 12.3: detailed manual DNS test results, shown under each manual DNS row. */
    private val manualRes = HashMap<String, CharSequence>()
    private val manualBusy = HashSet<String>()
    private fun testManual(ip: String, redraw: () -> Unit) {
        if (ip in manualBusy) return
        val g = GAMES.getOrNull(game)
        val doms = (g?.domains ?: emptyList()).ifEmpty { listOf("www.google.com") }
        manualBusy.add(ip); manualRes[ip] = T("در حال تست…", "Testing…", "正在测试…"); redraw()
        Thread {
            val times = ArrayList<Long>(); var ok = 0; var gameIp: String? = null; val n = 8
            for (k in 0 until n) {
                val r = try { Net.resolve(ip, doms[k % doms.size], 1500) } catch (_: Throwable) { -1L to null }
                if (r.second != null) { ok++; times.add(r.first); if (gameIp == null) gameIp = r.second }
            }
            var jit = 0L
            if (times.size > 1) jit = (1 until times.size).map { kotlin.math.abs(times[it] - times[it - 1]) }.average().toLong()
            val sorted = times.sorted()
            val med = if (sorted.isEmpty()) -1L else sorted[sorted.size / 2]
            val gp = gameIp?.let { try { Net.pingStats(it) } catch (_: Throwable) { -1L to 999L } }
            val loss = (n - ok) * 100 / n
            val sb = android.text.SpannableStringBuilder()
            fun line(t: String, col: Int, bold: Boolean = false) {
                if (sb.isNotEmpty()) sb.append("\n")
                val st = sb.length; sb.append(t)
                sb.setSpan(android.text.style.ForegroundColorSpan(col), st, sb.length, 0)
                if (bold) sb.setSpan(android.text.style.StyleSpan(Typeface.BOLD), st, sb.length, 0)
            }
            if (ok == 0) {
                line(T("✕ کار نمی‌کنه — به هیچ درخواستی جواب نداد", "✕ Not working — no answer to any query", "✕ 不可用 — 所有查询均无响应"), BAD, true)
                line(T("پاسخ: ۰ از $n · افت ۱۰۰٪", "Answers: 0/$n · loss 100%", "响应：0/$n · 丢失 100%"), GREY)
            } else {
                val gpm = gp?.first ?: -1L
                val score = maxOf(med, if (gpm > 0) gpm else med)
                val (q, qc) = when {
                    loss > 25 -> T("ناپایدار", "Unstable", "不稳定") to BAD
                    score < 60 && jit < 20 -> T("عالی", "Excellent", "极佳") to GOOD
                    score < 120 -> T("خوب", "Good", "良好") to GOOD
                    score < 200 -> T("متوسط", "Fair", "一般") to MID
                    else -> T("ضعیف", "Weak", "较弱") to BAD
                }
                line(T("✔ کار می‌کنه · کیفیت: $q", "✔ Working · quality: $q", "✔ 可用 · 质量：$q"), qc, true)
                line(T("پاسخ DNS: $ok از $n · افت $loss٪", "DNS answers: $ok/$n · loss $loss%", "DNS 响应：$ok/$n · 丢失 $loss%"), if (loss == 0) FG else MID)
                line(T("زمان پاسخ: میانه ${med}ms · کمترین ${sorted.first()} · بیشترین ${sorted.last()} · نوسان ${jit}ms",
                    "Response: median ${med}ms · min ${sorted.first()} · max ${sorted.last()} · jitter ${jit}ms",
                    "响应：中位 ${med}ms · 最低 ${sorted.first()} · 最高 ${sorted.last()} · 抖动 ${jit}ms"), FG)
                if (gameIp != null) {
                    val gpt = if (gpm > 0) T("پینگ ${gpm}ms · نوسان ${gp!!.second}ms", "ping ${gpm}ms · spread ${gp!!.second}ms", "延迟 ${gpm}ms · 波动 ${gp!!.second}ms") else T("پینگ نگرفت", "no ping", "无法 ping")
                    line(T("سرور بازی: ", "Game server: ", "游戏服务器：") + gameIp + " · " + gpt, if (gpm in 1..119) FG else MID)
                }
            }
            val now = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date())
            line(T("بازی: ", "Game: ", "游戏：") + (g?.name ?: "-") + " · " + T("ساعت تست: ", "tested at ", "测试时间：") + now, GREY)
            ui.post { try { manualBusy.remove(ip); manualRes[ip] = sb; redraw() } catch (_: Throwable) {} }
        }.start()
    }

    private var ownPick: ((android.net.Uri) -> Unit)? = null
    /** Reads the picked file: photos are shrunk to JPEG (max 1280 px); videos are sent as-is up to 20 MB. Returns bytes+ext or an error text. */
    private fun ownMedia(u: android.net.Uri): Pair<ByteArray, String>? {
        val type = contentResolver.getType(u) ?: ""
        return if (type.startsWith("video")) {
            val b = contentResolver.openInputStream(u)!!.use { it.readBytes() }
            if (b.size > 20 * 1024 * 1024) null else b to (if (type.contains("webm")) "webm" else "mp4")
        } else {
            val src = contentResolver.openInputStream(u)!!.use { android.graphics.BitmapFactory.decodeStream(it) } ?: return null
            val sc = minOf(1f, 1280f / maxOf(src.width, src.height))
            val bm = if (sc < 1f) android.graphics.Bitmap.createScaledBitmap(src, (src.width * sc).toInt(), (src.height * sc).toInt(), true) else src
            val o = java.io.ByteArrayOutputStream(); bm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, o); o.toByteArray() to "jpg"
        }
    }

    // ===== 12.9: owner panel (stories / ads), password protected =====
    private fun ownField(hint: String, pw: Boolean = false, ltr: Boolean = false, multi: Boolean = false) = EditText(this).apply {
        this.hint = hint; setHintTextColor(GREY); setTextColor(FG); textSize = 14f; typeface = fontR ?: font
        inputType = if (pw) android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            else if (multi) android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            else android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
        if (!multi) isSingleLine = true else { minLines = 2; maxLines = 4 }
        if (ltr || pw) textDirection = View.TEXT_DIRECTION_LTR
        background = outline(14); setPadding(dp(12), dp(10), dp(12), dp(10))
    }
    private fun ownToast(s: String) { try { UiKit.toastMake(this, s, Toast.LENGTH_LONG).show() } catch (_: Throwable) {} }
    private fun ownErr(e: String?) = when (e) {
        "bad" -> T("کلید گیت‌هاب درست نیست", "The GitHub key is wrong", "GitHub 密钥错误")
        "perm" -> T("این کلید اجازهٔ نوشتن توی مخزن Dns رو نداره", "This key can't write to the Dns repo", "该密钥无权写入 Dns 仓库")
        else -> T("اینترنت یا گیت‌هاب در دسترس نیست", "No internet or GitHub unreachable", "无法连接网络或 GitHub") }

    private fun ownerGate() {
        if (Owner.token(this) != null) { ownerPanel(); return }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (!Owner.isSetup(this)) {
            box.addView(text(T("فقط یک بار: کلید گیت‌هاب (با اجازهٔ نوشتن روی مخزن Dns) و یه رمز برای خودت. از این به بعد فقط رمز می‌خواد.",
                "One time only: a GitHub key (with write access to the Dns repo) and a password of your own. After this, only the password.",
                "仅需一次：GitHub 密钥（需有 Dns 仓库写权限）和你自己的密码。之后只需密码。"), 12.5f, GREY))
            val tok = ownField(T("کلید گیت‌هاب", "GitHub key", "GitHub 密钥"), pw = true)
            val p1 = ownField(T("رمز مدیر", "Owner password", "管理员密码"), pw = true)
            val p2 = ownField(T("تکرار رمز", "Repeat password", "重复密码"), pw = true)
            listOf(tok, p1, p2).forEach { box.addView(it, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }) }
            UiKit.themedDialog(this, T("حالت مدیر", "Owner mode", "管理员模式"), null, "lock", T("ثبت", "Save", "保存"), {
                val t = tok.text.toString().trim(); val a = p1.text.toString(); val b = p2.text.toString()
                when {
                    t.isEmpty() -> ownToast(T("کلید گیت‌هاب رو وارد کن", "Enter the GitHub key", "请输入 GitHub 密钥"))
                    a.length < 4 -> ownToast(T("رمز حداقل ۴ حرف باشه", "Password needs at least 4 characters", "密码至少 4 位"))
                    a != b -> ownToast(T("رمزها یکی نیستن", "Passwords don't match", "两次密码不一致"))
                    else -> Thread { val e = Owner.setup(this, t, a); ui.post { if (e == null) ownerPanel() else ownToast(ownErr(e)) } }.start()
                } }, T("بستن", "Close", "关闭"), null, content = box)
        } else {
            val pw = ownField(T("رمز مدیر", "Owner password", "管理员密码"), pw = true)
            box.addView(pw, LinearLayout.LayoutParams(-1, -2))
            UiKit.themedDialog(this, T("حالت مدیر", "Owner mode", "管理员模式"), null, "lock", T("ورود", "Enter", "进入"), {
                val v = pw.text.toString()
                Thread { val ok = Owner.unlock(this, v); ui.post { if (ok) ownerPanel() else ownToast(T("رمز اشتباهه", "Wrong password", "密码错误")) } }.start()
            }, T("بستن", "Close", "关闭"), null, content = box)
        }
    }

    private fun ownerPanel() {
        var h: UiKit.Handle? = null
        val wait = UiKit.themedDialog(this, T("حالت مدیر", "Owner mode", "管理员模式"), T("در حال خوندن تبلیغ‌ها…", "Loading ads…", "正在读取广告…"), "lock", progress = true)
        Thread {
            val r = Owner.load(this)
            ui.post {
                wait?.dismiss()
                // 13.9: never fail to open: if GitHub can't be read, use this phone's copy (saving re-reads the sha itself)
                val ads = r?.first ?: (try { org.json.JSONArray(getSharedPreferences("s", MODE_PRIVATE).getString("ads", "[]") ?: "[]") } catch (_: Throwable) { org.json.JSONArray() })
                val sha = r?.second
                try {
                val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                fun publish(arr: org.json.JSONArray, done: String) {
                    val w = UiKit.themedDialog(this, T("انتشار", "Publishing", "发布中"), T("صبر کن…", "Please wait…", "请稍候…"), "upload", progress = true)
                    Thread { val ok = Owner.save(this, arr, sha); ui.post { w?.dismiss(); h?.dismiss()
                        if (ok) { ownToast(done); recreate() } else ownToast(T("انتشار نشد؛ دوباره امتحان کن", "Couldn't publish; try again", "发布失败，请重试")) } }.start()
                }
                box.addView(cardTitle("image", T("تبلیغ‌ها و استوری‌های فعلی", "Current ads and stories", "当前广告与快讯")))
                if (ads.length() == 0) list.addView(text(T("هنوز چیزی نیست", "Nothing yet", "暂无"), 13f, GREY))
                for (i in 0 until ads.length()) { val o = ads.optJSONObject(i) ?: continue
                    val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; background = outline(14); setPadding(dp(12), dp(8), dp(6), dp(8)) }
                    val off = o.optBoolean("off", false)
                    row.setOnClickListener { ownerEdit(ads, i) { arr, msg -> publish(arr, msg) } }
                    row.addView(text((o.optString("title").ifBlank { o.optString("text").ifBlank { if (o.optString("video").isNotBlank()) T("(ویدیو)", "(video)", "(视频)") else T("(عکس)", "(image)", "(图片)") } }) + if (off) T(" · مخفی", " · hidden", " · 已隐藏") else "", 13.5f, if (off) GREY else FG).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f))
                    row.addView(btn(if (off) T("نمایش", "Show", "显示") else T("مخفی", "Hide", "隐藏")) {
                        val arr = org.json.JSONArray(ads.toString()); arr.optJSONObject(i)?.put("off", !off); publish(arr, T("ذخیره شد", "Saved", "已保存")) }.apply { textSize = 12f; background = raisedBg(10); setTextColor(FG) },
                        LinearLayout.LayoutParams(-2, dp(34)).apply { marginStart = dp(6) })
                    row.addView(btn(T("حذف", "Delete", "删除")) {
                        val arr = org.json.JSONArray(); for (k in 0 until ads.length()) if (k != i) arr.put(ads.opt(k))
                        val gone = listOf(o.optString("image"), o.optString("video")).filter { it.isNotBlank() }
                        Thread { gone.forEach { Owner.deleteMedia(this, it) } }.start()
                        publish(arr, T("از گیت‌هاب حذف شد", "Deleted from GitHub", "已从 GitHub 删除")) }.apply { textSize = 12f; background = raisedBg(10); setTextColor(BAD) },
                        LinearLayout.LayoutParams(-2, dp(34)).apply { marginStart = dp(6) })
                    list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
                }
                box.addView(list)
                if (ads.length() > 0) box.addView(btn(T("حذف همهٔ تبلیغ‌ها از گیت‌هاب", "Delete all ads from GitHub", "从 GitHub 删除所有广告")) {
                    UiKit.themedDialog(this, T("حذف همه", "Delete all", "全部删除"), T("همهٔ تبلیغ‌ها و عکس و ویدیوهاشون از گیت‌هاب پاک می‌شن. مطمئنی؟", "All ads and their photos and videos will be removed from GitHub. Sure?", "所有广告及其图片和视频都将从 GitHub 删除。确定吗？"), "lock", T("حذف همه", "Delete all", "全部删除"), {
                        val gone = (0 until ads.length()).mapNotNull { ads.optJSONObject(it) }.flatMap { listOf(it.optString("image"), it.optString("video")) }.filter { it.isNotBlank() }
                        Thread { gone.forEach { Owner.deleteMedia(this, it) } }.start()
                        publish(org.json.JSONArray(), T("همه از گیت‌هاب حذف شدن", "All deleted from GitHub", "已全部从 GitHub 删除")) }, T("بستن", "Close", "关闭"), null)
                }.apply { textSize = 12.5f; background = raisedBg(12); setTextColor(BAD) }, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(10) })
                box.addView(cardTitle("upload", T("تبلیغ یا استوری جدید", "New ad or story", "新广告或快讯")).apply { setPadding(0, dp(18), 0, 0) })
                val ti = ownField(T("عنوان", "Title", "标题"))
                val tx = ownField(T("متن کوتاه", "Short text", "简短文字"), multi = true)
                var media: android.net.Uri? = null
                var pickV: TextView? = null
                val pick = btn(T("انتخاب عکس یا ویدیو از گوشی", "Pick a photo or video", "选择图片或视频")) {
                    ownPick = { u -> media = u; pickV?.text = T("✓ انتخاب شد: ", "✓ Picked: ", "✓ 已选择：") + fileName(u) }
                    try { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*")).addCategory(Intent.CATEGORY_OPENABLE), 47) }
                    catch (_: Throwable) { ownToast(T("گالری باز نشد", "Couldn't open gallery", "无法打开相册")) }
                }.apply { textSize = 13f; background = outline(14); setTextColor(FG) }
                pickV = pick
                val ln = ownField(T("لینکی که با زدن روی تبلیغ باز بشه (https)", "Link opened when tapped (https)", "点击后打开的链接（https）"), ltr = true)
                box.addView(pick, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
                listOf(ln, ti, tx).forEach { box.addView(it, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }) }
                box.addView(btn(T("انتشار برای همه", "Publish to everyone", "发布给所有人")) {
                    val t = ti.text.toString().trim(); val x = tx.text.toString().trim(); val l = ln.text.toString().trim().let { if (it.isNotEmpty() && !it.contains("://") && !it.startsWith("tg:") && !it.startsWith("mailto:")) "https://$it" else it }; val m = media
                    fun putAd(field: String?, url: String?) { val arr = org.json.JSONArray()
                        arr.put(org.json.JSONObject().also { j -> if (t.isNotEmpty()) j.put("title", t); if (x.isNotEmpty()) j.put("text", x); if (field != null) j.put(field, url); if (l.isNotEmpty()) j.put("link", l) })
                        for (k in 0 until ads.length()) arr.put(ads.opt(k))
                        publish(arr, T("منتشر شد؛ برای بقیه تا ۳۰ ثانیه دیگه نشون داده می‌شه", "Published; others see it within 30 seconds", "已发布；其他人 30 秒内可见")) }
                    when {
                        t.isEmpty() && x.isEmpty() && m == null && l.isEmpty() -> ownToast(T("حداقل یکی رو پر کن: عکس/ویدیو، لینک، عنوان یا متن", "Fill at least one: photo/video, link, title or text", "至少填写一项：图片/视频、链接、标题或文字"))
                        m == null -> putAd(null, null)
                        else -> {
                            val w = UiKit.themedDialog(this, T("آپلود", "Uploading", "上传中"), T("در حال آپلود عکس یا ویدیو…", "Uploading photo or video…", "正在上传…"), "upload", progress = true)
                            Thread {
                                val md = try { ownMedia(m) } catch (_: Throwable) { null }
                                val url = md?.let { Owner.upload(this, it.first, it.second) }
                                ui.post { w?.dismiss()
                                    when { md == null -> ownToast(T("فایل خونده نشد یا ویدیو بیشتر از ۲۰ مگه", "Couldn't read the file, or the video is over 20 MB", "无法读取文件，或视频超过 20 MB"))
                                        url == null -> ownToast(T("آپلود نشد؛ اینترنت رو چک کن", "Upload failed; check the internet", "上传失败，请检查网络"))
                                        else -> putAd(if (md.second == "jpg") "image" else "video", url) } }
                            }.start()
                        }
                    } }.apply { background = accent(14); setTextColor(ON_ACC) }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(12) })
                box.addView(btn(T("پاک کردن رمز و کلید از این گوشی", "Remove password and key from this phone", "从此手机移除密码和密钥")) {
                    Owner.reset(this); h?.dismiss(); ownToast(T("پاک شد", "Removed", "已移除")) }.apply { textSize = 12f; background = raisedBg(12); setTextColor(GREY) }, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(10) })
                val sc = ScrollView(this).apply { addView(box) }
                sc.layoutParams = android.view.ViewGroup.LayoutParams(-1, (resources.displayMetrics.heightPixels * 0.6f).toInt())
                h = UiKit.themedDialog(this, T("حالت مدیر", "Owner mode", "管理员模式"), null, "lock", T("قفل و بستن", "Lock and close", "锁定并关闭"), { Owner.lock() }, content = sc, onDismiss = { Owner.lock() })
                } catch (_: Throwable) { ownToast(T("یه لحظه بعد دوباره باز کن", "Open it again in a moment", "请稍后再打开")) }
            }
        }.start()
    }

    /** 13.1: details of one ad; edit text, link and media, then save over the same item. */
    private fun ownerEdit(ads: org.json.JSONArray, i: Int, publish: (org.json.JSONArray, String) -> Unit) {
        val o = ads.optJSONObject(i) ?: return
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val img = o.optString("image"); val vid = o.optString("video")
        if (img.startsWith("https://")) {
            val iv = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true; background = outline(14) }
            box.addView(iv, LinearLayout.LayoutParams(-1, dp(150)))
            Thread { try { val b = (java.net.URL(img).openConnection() as java.net.HttpURLConnection).run { connectTimeout = 6000; readTimeout = 8000; inputStream.use { android.graphics.BitmapFactory.decodeStream(it) } }
                if (b != null) ui.post { iv.setImageBitmap(b) } } catch (_: Throwable) {} }.start()
        } else if (vid.startsWith("https://")) {
            val vv = android.widget.VideoView(this)
            vv.setOnPreparedListener { mp -> try { mp.isLooping = true; mp.setVolume(0f, 0f) } catch (_: Throwable) {}; vv.start() }
            vv.setOnErrorListener { _, _, _ -> true }
            try { vv.setVideoURI(android.net.Uri.parse(vid)) } catch (_: Throwable) {}
            box.addView(vv, LinearLayout.LayoutParams(-1, dp(150)))
        }
        var media: android.net.Uri? = null
        var pickV: TextView? = null
        val pick = btn(if (img.isBlank() && vid.isBlank()) T("افزودن عکس یا ویدیو", "Add a photo or video", "添加图片或视频") else T("عوض کردن عکس یا ویدیو", "Replace photo or video", "更换图片或视频")) {
            ownPick = { u -> media = u; pickV?.text = T("✓ انتخاب شد: ", "✓ Picked: ", "✓ 已选择：") + fileName(u) }
            try { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*")).addCategory(Intent.CATEGORY_OPENABLE), 47) }
            catch (_: Throwable) { ownToast(T("گالری باز نشد", "Couldn't open gallery", "无法打开相册")) }
        }.apply { textSize = 13f; background = outline(14); setTextColor(FG) }
        pickV = pick
        box.addView(pick, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(10) })
        var dropMedia = false
        if (img.isNotBlank() || vid.isNotBlank()) {
            val rm = android.widget.CheckBox(this).apply { text = T("حذف عکس/ویدیو", "Remove photo/video", "移除图片/视频"); setTextColor(GREY); typeface = fontR ?: font
                setOnCheckedChangeListener { _, c -> dropMedia = c } }
            box.addView(rm)
        }
        val ln = ownField(T("لینک (https)", "Link (https)", "链接（https）"), ltr = true).apply { setText(o.optString("link")) }
        val ti = ownField(T("عنوان", "Title", "标题")).apply { setText(o.optString("title")) }
        val tx = ownField(T("متن کوتاه", "Short text", "简短文字"), multi = true).apply { setText(o.optString("text")) }
        val hide = android.widget.CheckBox(this).apply { text = T("مخفی باشه", "Hidden", "隐藏"); isChecked = o.optBoolean("off", false); setTextColor(FG); typeface = fontR ?: font }
        listOf(ln, ti, tx).forEach { box.addView(it, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }) }
        box.addView(hide, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6) })
        val sc = ScrollView(this).apply { addView(box) }
        sc.layoutParams = android.view.ViewGroup.LayoutParams(-1, (resources.displayMetrics.heightPixels * 0.6f).toInt())
        UiKit.themedDialog(this, T("جزئیات تبلیغ", "Ad details", "广告详情"), null, "image", T("ذخیره", "Save", "保存"), {
            val t = ti.text.toString().trim(); val x = tx.text.toString().trim(); val l = ln.text.toString().trim().let { if (it.isNotEmpty() && !it.contains("://") && !it.startsWith("tg:") && !it.startsWith("mailto:")) "https://$it" else it }; val m = media
            fun done(field: String?, url: String?) {
                val n = org.json.JSONObject(o.toString())
                listOf("title", "text", "link").forEach { n.remove(it) }
                if (t.isNotEmpty()) n.put("title", t); if (x.isNotEmpty()) n.put("text", x); if (l.isNotEmpty()) n.put("link", l)
                if (field != null || dropMedia) { n.remove("image"); n.remove("video") }
                if (field != null) n.put(field, url)
                if (hide.isChecked) n.put("off", true) else n.remove("off")
                val arr = org.json.JSONArray(ads.toString()); arr.put(i, n)
                publish(arr, T("ذخیره شد", "Saved", "已保存"))
            }
            when {
                m == null -> done(null, null)
                else -> {
                    val w = UiKit.themedDialog(this, T("آپلود", "Uploading", "上传中"), T("در حال آپلود عکس یا ویدیو…", "Uploading photo or video…", "正在上传…"), "upload", progress = true)
                    Thread { val md = try { ownMedia(m) } catch (_: Throwable) { null }
                        val url = md?.let { Owner.upload(this, it.first, it.second) }
                        ui.post { w?.dismiss()
                            when { md == null -> ownToast(T("فایل خونده نشد یا ویدیو بیشتر از ۲۰ مگه", "Couldn't read the file, or the video is over 20 MB", "无法读取文件，或视频超过 20 MB"))
                                url == null -> ownToast(T("آپلود نشد؛ اینترنت رو چک کن", "Upload failed; check the internet", "上传失败，请检查网络"))
                                else -> done(if (md.second == "jpg") "image" else "video", url) } } }.start()
                }
            }
        }, T("بستن", "Close", "关闭"), null, content = sc)
    }

    private fun manualBox(): LinearLayout {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = card(); setPadding(dp(16), dp(14), dp(16), dp(16)); elevation = dp(2).toFloat() }
        box.addView(cardTitle("link", T("افزودن DNS دستی", "Add DNS manually", "手动添加 DNS")))
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val et = EditText(this).apply {
            hint = T("مثلاً 1.1.1.1", "e.g. 1.1.1.1", "例如 1.1.1.1"); setHintTextColor(GREY); setTextColor(FG); textSize = 15f; typeface = font
            inputType = android.text.InputType.TYPE_CLASS_TEXT; isSingleLine = true; textDirection = View.TEXT_DIRECTION_LTR
            background = outline(16); setPadding(dp(14), 0, dp(14), 0)
            setOnFocusChangeListener { v, f -> v.background = if (f) GradientDrawable().apply { setColor(CH); cornerRadius = dp(9).toFloat(); setStroke(dp(2), R1) } else outline(16) }
        }
        row.addView(et, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(8) })
        val chips = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun draw() {
            chips.removeAllViews()
            customList().forEach { ip ->
                val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; background = outline(16); setPadding(dp(12), dp(6), dp(6), dp(6)) }
                r.addView(text(ip, 15f, FG, true).apply { textDirection = View.TEXT_DIRECTION_LTR; maxLines = 1 }, LinearLayout.LayoutParams(0, -2, 1f))
                r.addView(btn(if (ip in manualBusy) "…" else T("تست", "Test", "测试")) { testManual(ip) { draw() } }.apply { textSize = 12f; background = raisedBg(10); setTextColor(FG) }, LinearLayout.LayoutParams(-2, dp(36)).apply { marginEnd = dp(6) })
                r.addView(btn(T("اتصال", "Connect", "连接")) { setDns(ip, null, T("دستی", "Manual", "手动")) }.apply { textSize = 12f; background = accent(10); setTextColor(ON_ACC) }, LinearLayout.LayoutParams(-2, dp(36)).apply { marginEnd = dp(6) })
                r.addView(bookmarkBtn(ip) { draw() }, LinearLayout.LayoutParams(dp(40), dp(36)).apply { marginEnd = dp(6) })
                r.addView(btn("✕") { saveCustom(customList().apply { remove(ip) }); draw() }.apply { textSize = 13f; setTextColor(BAD); setPadding(0, 0, 0, 0); background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(al(BAD, 30)); setStroke(dp(1), al(BAD, 110)) } }, LinearLayout.LayoutParams(dp(36), dp(36)))
                chips.addView(r, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
                manualRes[ip]?.let { res ->
                    chips.addView(text("", 12f, FG).apply { text = res; setLineSpacing(0f, 1.35f); background = GradientDrawable().apply { setColor(CH); cornerRadius = dp(8).toFloat(); setStroke(dp(1), al(R1, 70)) }
                        setPadding(dp(12), dp(9), dp(12), dp(9)) }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
                }
            }
        }
        row.addView(btn(T("افزودن", "Add", "添加")) {
            val ip = et.text.toString().trim()
            if (!Net.isIp(ip)) { UiKit.toastMake(this, T("آی‌پی درست نیست", "Invalid IP", "IP 无效"), Toast.LENGTH_SHORT).show(); return@btn }
            val l = customList(); if (ip !in l) { l.add(0, ip); saveCustom(l) }; et.setText(""); draw()
        }.apply { textSize = 13.5f; background = accent(12); setTextColor(ON_ACC); elevation = dp(6).toFloat(); setPadding(dp(18), 0, dp(18), 0) }, LinearLayout.LayoutParams(-2, dp(48)))
        box.addView(row); box.addView(chips)
        draw()
        return box.also { it.layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8); bottomMargin = dp(8) } }
    }

    private fun start() {
        val g = GAMES[game]
        results.removeAllViews()
        progDone = 0; progTotal = 0
        cancel = false; running = true; val my = ++gen; live.clear(); setGo(true); say(T("گرفتن لیست DNS…", "Loading DNS list…", "正在获取 DNS 列表…"))
        fun say2(t: String) = ui.post { if (gen == my) status.text = t }
        Thread {
            val list = LinkedHashMap<String, String>()
            val nk = netKey() + ":" + game
            val prefs = getSharedPreferences("s", MODE_PRIVATE)
            val remembered = (prefs.getString("best_" + nk, "") ?: "").split(";").mapNotNull { e -> e.split("|").takeIf { it.size == 2 && Net.isIp(it[0]) }?.let { it[0] to it[1] } }
            remembered.forEach { list[it.first] = it.second }
            BUILTIN.filter { it.second !in GLOBAL }.forEach { list.putIfAbsent(it.first, it.second) }
            Net.servers("ir").forEach { if (list.size < 60) list.putIfAbsent(it.first, it.second) }
            BUILTIN.filter { it.second in GLOBAL }.forEach { list.putIfAbsent(it.first, it.second) }
            if (cancel || gen != my) return@Thread
            val done = AtomicInteger(0); progDone = 0; progTotal = list.size
            Net.pingCache.clear()
            val pool = Executors.newFixedThreadPool(14); curPool = pool
            val all = live
            list.forEach { (ip, label) ->
                pool.execute {
                    if (cancel || gen != my) return@execute
                    say2(T("در حال تست: ", "Testing: ", "正在测试：") + "$ip · $label")
                    val r = if (Net.alive(ip, g.domains.first())) Net.test(ip, label, g) else Report(ip, label, g.domains.map { DomainRes(it, -1, null, -1, 999) }, 100, 0.0)
                    if (!cancel && gen == my) { if (r.okCount > 0) all.add(r); progDone = done.get() + 1; say2("${done.incrementAndGet()} / ${list.size} · $ip · $label") }
                }
            }
            pool.shutdown()
            try { pool.awaitTermination(10, java.util.concurrent.TimeUnit.MINUTES) } catch (_: InterruptedException) {}
            val wasCancelled = cancel
            val good = synchronized(all) { all.toList() }.filter { it.stable }.sortedBy { it.score }
            val reps = if (good.isNotEmpty()) good else synchronized(all) { all.toList() }.filter { it.okCount == it.doms.size && it.bestPing >= 0 }.sortedBy { it.score }.take(10)
            if (gen != my) return@Thread
            if (!wasCancelled && reps.isNotEmpty()) try { prefs.edit().putString("best_" + nk, reps.take(6).joinToString(";") { it.dns + "|" + it.label }).apply() } catch (_: Throwable) {}
            val remSet = remembered.map { it.first }.toSet()
            ui.post {
                if (gen != my) return@post
                running = false; setGo(false)
                status.text = if (wasCancelled) T("لغو شد · ${reps.size} DNS خوب تا اینجا", "Cancelled · ${reps.size} good DNS so far", "已取消 · 目前 ${reps.size} 个优质 DNS") else if (reps.isEmpty()) T("از ${list.size} DNS هیچ‌کدوم پینگ خوب و ثابت نداشت؛ دوباره امتحان کن", "None of ${list.size} DNS had a good, stable ping. Try again.", "${list.size} 个 DNS 中没有延迟稳定的，请重试。") else T("${list.size} DNS تست شد، ${list.size - reps.size} تا حذف شد، ${reps.size} تا موند:", "${list.size} tested, ${list.size - reps.size} removed, ${reps.size} left:", "已测试 ${list.size} 个，移除 ${list.size - reps.size} 个，剩余 ${reps.size} 个：")
                showResults(reps.map { if (it.dns in remSet) it.copy(label = it.label + " ★") else it })
            }
        }.start()
    }

    /** Wi-Fi vs mobile data (with operator), so the best DNS is remembered separately for each. */
    @Volatile private var scanStop = false
    private fun cleanScan() {
        scanStop = false
        val h = UiKit.themedDialog(this, T("اسکن آی‌پی تمیز", "Clean IP scan", "优选 IP"), T("در حال تست آی‌پی‌های کلادفلر…", "Testing Cloudflare IPs…", "正在测试…"), "bolt",
            null, null, T("توقف", "Stop", "停止"), { scanStop = true }, cancelable = false, progress = true)
        Thread {
            val res = CleanIp.scan(cancel = { scanStop }) { d, f -> ui.post { h?.setMessage(T("تست‌شده: $d · تمیز: $f", "Tested: $d · clean: $f", "已测：$d · 可用：$f")); h?.setProgress((d / 400f).coerceIn(0f, 1f)) } }
            ui.post { h?.dismiss(); showCleanResults(res) }
        }.start()
    }
    private fun showCleanResults(res: List<CleanIp.Hit>) {
        if (res.isEmpty()) { UiKit.themedDialog(this, T("اسکن آی‌پی تمیز", "Clean IP scan", "优选 IP"), T("آی‌پی تمیزی پیدا نشد. یه بار دیگه اسکن کن یا شبکه رو عوض کن.", "No clean IP found. Scan again or switch network.", "未找到可用 IP"), "bolt", T("باشه", "OK", "好"), null); return }
        val sel = selected(false)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var hd: UiKit.Handle? = null
        res.take(15).forEach { hit ->
            val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; background = outline(16); setPadding(dp(12), dp(6), dp(6), dp(6)) }
            val col = if (hit.ms < 150) GOOD else if (hit.ms < 300) MID else BAD
            r.addView(text(hit.ip + (if (hit.colo.isNotEmpty()) "  " + hit.colo else ""), 14f, FG).apply { textDirection = View.TEXT_DIRECTION_LTR }, LinearLayout.LayoutParams(0, -2, 1f))
            r.addView(text("${hit.ms} ms", 12.5f, col), LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) })
            r.addView(text(T("کپی", "Copy", "复制"), 12f, FG).apply { gravity = Gravity.CENTER; background = outline()
                setOnClickListener { (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("ip", hit.ip)); UiKit.toastMake(this@MainActivity, T("کپی شد", "Copied", "已复制"), Toast.LENGTH_SHORT).show() } },
                LinearLayout.LayoutParams(dp(48), dp(32)).apply { marginEnd = dp(4) })
            if (sel != null) r.addView(text(T("روی کانفیگ", "Use", "使用"), 12f, ON_ACC).apply { gravity = Gravity.CENTER; background = accent(10)
                setOnClickListener {
                    val nc = CleanIp.withIp(sel.config, hit.ip)
                    if (nc == null) UiKit.toastMake(this@MainActivity, T("این نوع کانفیگ پشتیبانی نمی‌شه", "This config type isn't supported", "不支持此类型"), Toast.LENGTH_SHORT).show()
                    else { Profiles.add(this@MainActivity, listOf(Profile(sel.name + " · " + hit.ip, sel.kind, nc))); drawProfiles(); hd?.dismiss()
                        UiKit.toastMake(this@MainActivity, T("کانفیگ جدید با این آی‌پی ساخته شد", "New config created with this IP", "已创建新配置"), Toast.LENGTH_SHORT).show() }
                } }, LinearLayout.LayoutParams(dp(78), dp(32)))
            box.addView(r, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        }
        hd = UiKit.themedDialog(this, T("آی‌پی‌های تمیز", "Clean IPs", "可用 IP"),
            if (sel != null) T("«روی کانفیگ» یه نسخه از «${sel.name.take(24)}» با این آی‌پی می‌سازه.", "\"Use\" makes a copy of \"${sel.name.take(24)}\" with this IP.", "“使用”会用此 IP 复制所选配置。") else T("برای ساخت کانفیگ با آی‌پی، اول یه کانفیگ انتخاب کن.", "Select a config first to apply an IP.", "请先选择配置。"),
            "bolt", T("بستن", "Close", "关闭"), null, content = box)
    }

    private fun launchGame(g: Game) {
        try {
            val it = g.pkgs.firstNotNullOfOrNull { p -> try { packageManager.getLaunchIntentForPackage(p) } catch (_: Throwable) { null } }
            if (it != null) { GameMode.on(this); it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(it) }
            else UiKit.toastMake(this, T("این بازی روی گوشی نصب نیست", "This game isn't installed", "未安装此游戏"), Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {}
    }

    /** The real network under any VPN: Wi-Fi, or mobile data with its operator. */
    private fun underlying(): android.net.NetworkCapabilities? = try {
        val cm = getSystemService(CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val nets = cm.allNetworks.mapNotNull { cm.getNetworkCapabilities(it) }.filter { !it.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) && it.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) }
        nets.firstOrNull { it.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) } ?: nets.firstOrNull { it.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) } ?: nets.firstOrNull()
    } catch (_: Throwable) { null }
    private fun operator(): String = try { ((getSystemService(TELEPHONY_SERVICE) as android.telephony.TelephonyManager).networkOperatorName ?: "").trim() } catch (_: Throwable) { "" }
    private fun opFa(op: String): String { val o = op.lowercase(); return when {
        "irancell" in o || "mtn" in o -> "ایرانسل"; "mci" in o || "hamrah" in o || "ir-mci" in o -> "همراه اول"; "rightel" in o -> "رایتل"; "shatel" in o -> "شاتل موبایل"; else -> op } }
    private fun netKey(): String = try {
        val caps = underlying()
        when {
            caps == null -> "none"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile_" + operator()
            else -> "other"
        }
    } catch (_: Throwable) { "other" }
    private fun netLabel(): CharSequence {
        val caps = underlying()
        val (k, t) = when {
            caps == null -> "globe" to T("بدون اینترنت", "No internet", "无网络")
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "globe" to T("وای‌فای", "Wi-Fi", "Wi-Fi")
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "globe" to (T("اینترنت همراه", "Mobile data", "移动数据") + operator().takeIf { it.isNotEmpty() }?.let { " · " + (if (LANG == 0) opFa(it) else it) }.orEmpty())
            else -> "globe" to T("شبکهٔ دیگه", "Other network", "其他网络")
        }
        return ico(k, T("شبکهٔ فعلی: ", "Network: ", "当前网络：") + t, R1, 12.5f)
    }
    private var netTv: TextView? = null
    private var netCb: android.net.ConnectivityManager.NetworkCallback? = null
    @Volatile private var netExtra: CharSequence = ""
    private fun paintNet() { try { netTv?.text = if (netExtra.isEmpty()) netLabel() else android.text.SpannableStringBuilder(netLabel()).append("\n").append(netExtra) } catch (_: Throwable) {} }
    private var netThread: Thread? = null
    /** Every 5 s while the app is open: signal strength, router ping and internet ping. */
    private fun startNetInfo() {
        if (netTv == null) return
        if (netThread?.isAlive == true) return
        netThread = Thread {
            try {
                while (!isFinishing && !isDestroyed) {
                    if (!hasWindowFocus() && netExtra.isNotEmpty()) { Thread.sleep(2000); continue }
                    val caps = underlying()
                    val wifi = caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
                    val cell = caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) == true
                    val sig: String = if (wifi) NetTools.wifiSignal(this)?.let { (d, band) ->
                            val q = if (d >= -60) T("عالی", "excellent", "极好") else if (d >= -70) T("خوب", "good", "良好") else if (d >= -80) T("متوسط", "fair", "一般") else T("ضعیف", "weak", "弱")
                            T("سیگنال: ", "Signal: ", "信号：") + "$d dBm · $q" + (if (band.isNotEmpty()) " · $band" else "") } ?: ""
                        else if (cell) NetTools.cellSignal(this)?.let { (d, lv) ->
                            T("سیگنال: ", "Signal: ", "信号：") + (d?.let { "$it dBm · " } ?: "") + "▮".repeat(lv.coerceIn(0, 4)) + "▯".repeat(4 - lv.coerceIn(0, 4)) } ?: ""
                        else ""
                    val gw = if (wifi) NetTools.gateway(this) else null
                    val rp = gw?.let { NetTools.routerPing(it) }
                    val ip = if (caps != null) NetTools.internetPing() else -1L
                    fun f(v: Long?) = if (v == null) "" else if (v < 0) "✖" else "$v ms"
                    val pingLine = (if (gw != null) T("مودم: ", "Router: ", "路由器：") + f(rp) + "   ·   " else "") + T("اینترنت: ", "Internet: ", "互联网：") + f(ip)
                    val hint = if (rp != null && rp >= 0 && ip >= 0) {
                        if (rp > 40) T("لگ از وای‌فای خونه‌ست (به مودم نزدیک‌تر شو)", "Lag is your Wi-Fi (move closer to the router)", "延迟来自 Wi-Fi")
                        else if (ip > 150) T("مودم خوبه، لگ از اینترنت/اپراتوره", "Router is fine, lag is the internet", "延迟来自互联网") else ""
                    } else ""
                    val sb = StringBuilder(); if (sig.isNotEmpty()) sb.append(sig).append("\n"); sb.append(pingLine); if (hint.isNotEmpty()) sb.append("\n").append(hint)
                    netExtra = sb.toString()
                    ui.post { paintNet() }
                    Thread.sleep(5000)
                }
            } catch (_: InterruptedException) {} catch (_: Throwable) {}
        }.also { it.isDaemon = true; it.start() }
    }
    private fun watchNet() {
        try {
            if (netCb != null) return
            val cm = getSystemService(CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            val cb = object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(n: android.net.Network) { ui.postDelayed({ paintNet() }, 300) }
                override fun onLost(n: android.net.Network) { ui.postDelayed({ paintNet() }, 300) }
                override fun onCapabilitiesChanged(n: android.net.Network, c: android.net.NetworkCapabilities) { ui.post { paintNet() } }
            }
            cm.registerNetworkCallback(android.net.NetworkRequest.Builder().build(), cb); netCb = cb
        } catch (_: Throwable) {}
    }

    private fun verdict(r: Report): Pair<String, Int> = when {
        r.bestPing < 70 && r.pingJit <= 15 -> T("خیلی قوی", "Very strong", "非常强") to GOOD
        r.bestPing < 110 && r.pingJit <= 30 -> T("قوی", "Strong", "强") to MID
        else -> T("متوسط", "Medium", "一般") to R1
    }

    private fun catHeader(cat: String, col: Int): View = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(14), dp(4), dp(8))
        addView(View(this@MainActivity).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(col) }; elevation = dp(3).toFloat(); glow(this, col) }, LinearLayout.LayoutParams(dp(10), dp(10)))
        addView(text(cat, 14f, col).apply { setPadding(dp(10), 0, dp(10), 0) }, LinearLayout.LayoutParams(-2, -2))
        addView(View(this@MainActivity).apply { background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, if (LANG == 0) intArrayOf(al(col, 0), al(col, 110)) else intArrayOf(al(col, 110), al(col, 0))) }, LinearLayout.LayoutParams(0, dp(1), 1f))
    }

    private fun emptyState(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; background = card(); setPadding(dp(20), dp(24), dp(20), dp(24))
        addView(badge("globe", 56, R1, GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(al(R1, 36)); setStroke(dp(1), al(R1, 120)) }), LinearLayout.LayoutParams(dp(56), dp(56)))
        addView(text(T("DNS مناسبی پیدا نشد", "No suitable DNS found", "未找到合适的 DNS"), 15f, FG).apply { gravity = Gravity.CENTER; setPadding(0, dp(12), 0, dp(4)) })
        addView(text(T("شبکه رو چک کن یا دوباره جستجو کن", "Check your network or search again", "请检查网络或重新搜索"), 12f, GREY).apply { gravity = Gravity.CENTER })
    }

    private fun rowCard(n: Int, r: Report): View {
        val (vt, vc) = verdict(r)
        val pc = pingColor(r.bestPing)
        val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = card(20); setPadding(dp(14), dp(14), dp(14), dp(14)); elevation = dp(2).toFloat() }
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(text("$n", 15f, ON_ACC, true).apply { gravity = Gravity.CENTER; includeFontPadding = false
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(AC_L, R1, AC_D)).apply { cornerRadius = dp(8).toFloat() }; elevation = dp(4).toFloat(); glow(this) },
            LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(12) })
        val mid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        mid.addView(text(r.dns, 18f, FG, true).apply { textDirection = View.TEXT_DIRECTION_LTR; gravity = Gravity.START; maxLines = 1; letterSpacing = 0.02f })
        val tags = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        tags.addView(text(r.label, 11.5f, GREY).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        tags.addView(chip(vt, vc, 10.5f))
        mid.addView(tags, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        top.addView(mid, LinearLayout.LayoutParams(0, -2, 1f))
        val pcol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(12), dp(4), dp(4), dp(4)) }
        pcol.addView(text("${r.bestPing}", 26f, pc, true).apply { gravity = Gravity.CENTER; includeFontPadding = false; setShadowLayer(dp(8).toFloat(), 0f, 0f, al(pc, 150)) })
        pcol.addView(text("ms", 10.5f, GREY, true).apply { gravity = Gravity.CENTER; includeFontPadding = false })
        top.addView(pcol, LinearLayout.LayoutParams(-2, -2))
        c.addView(top)
        // metric tiles
        val met = LinearLayout(this)
        listOf("DNS" to "${r.dnsAvg.toInt()} ms", T("نوسان", "Jitter", "波动") to "±${r.pingJit} ms", T("خطا", "Loss", "丢失") to "${r.loss}%").forEachIndexed { i, (k, v) ->
            val tile = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = outline(12); setPadding(dp(4), dp(6), dp(4), dp(6)) }
            tile.addView(text(k, 10.5f, GREY).apply { gravity = Gravity.CENTER; maxLines = 1 })
            tile.addView(text(v, 13.5f, FG, true).apply { gravity = Gravity.CENTER; maxLines = 1; textDirection = View.TEXT_DIRECTION_LTR })
            met.addView(tile, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = if (i < 2) dp(8) else 0 })
        }
        c.addView(met, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        val br = LinearLayout(this)
        br.addView(btn(T("اتصال", "Connect", "连接")) { connect(r) }.apply { textSize = 13.5f; background = accent(22); setTextColor(ON_ACC); text = ico("play", T("اتصال", "Connect", "连接"), ON_ACC, 13.5f); elevation = dp(6).toFloat() },
            LinearLayout.LayoutParams(0, dp(44), 1.5f).apply { marginEnd = dp(8) })
        br.addView(btn(T("کپی", "Copy", "复制")) { copy(r.dns) }.apply { textSize = 13.5f; text = ico("clip", T("کپی", "Copy", "复制"), R1, 13.5f) }, LinearLayout.LayoutParams(0, dp(44), 1f))
        lateinit var bm: View
        fun bmk(): View = bookmarkBtn(r.dns) { val i = br.indexOfChild(bm); if (i >= 0) { br.removeViewAt(i); bm = bmk(); br.addView(bm, i, LinearLayout.LayoutParams(dp(48), dp(44)).apply { marginStart = dp(8) }) } }
        bm = bmk(); br.addView(bm, LinearLayout.LayoutParams(dp(48), dp(44)).apply { marginStart = dp(8) })
        c.addView(br, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        return c.also { it.layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) } }
    }

    private var pendPing: String? = null

    private fun connect(r: Report) {
        gamePing = r.bestPing
        dnsPing = r.dnsAvg.toLong()
        pendPing = r.doms.filter { it.ping >= 0 && it.ip != null }.minByOrNull { it.ping }?.ip
        setDns(r.dns, null, r.label)
    }

    private fun setDns(d1: String, d2: String?, label: String) {
        if (ProxyVpnService.active != null) ProxyVpnService.stop(this)
        val i = VpnService.prepare(this)
        if (i != null) { pending = Triple(d1, d2, label); startActivityForResult(i, 9); return }
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 11)
        DnsVpnService.start(this, d1, d2, label, pendPing, GAMES[game].name)
        try { getSharedPreferences("s", MODE_PRIVATE).edit().putString("lastdns", d1).putString("lastlabel", label).apply() } catch (_: Throwable) {}
        connectingSince = System.currentTimeMillis(); buzz()
        pendPing = null
        UiKit.toastMake(this, T("DNS روی $d1 تنظیم شد", "DNS set to $d1", "DNS 已设为 $d1"), Toast.LENGTH_SHORT).show()
        ui.postDelayed({ paint() }, 400)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 47) { val cb = ownPick; ownPick = null; if (resultCode == RESULT_OK) data?.data?.let { u -> cb?.invoke(u) }; return }
        val p = pending; pending = null
        if (requestCode == 9 && resultCode == RESULT_OK && p != null) setDns(p.first, p.second, p.third)
        if (resultCode != RESULT_OK) return
        when (requestCode) {
            44 -> pendingProfile?.let { pendingProfile = null; connectProfile(it) }
            41, 42 -> data?.data?.let { u -> try {
                val t = contentResolver.openInputStream(u)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                importText(t, fileName(u), requestCode == 41)
            } catch (e: Exception) { UiKit.toastMake(this, T("خواندن فایل نشد", "Couldn't read file", "无法读取文件"), Toast.LENGTH_SHORT).show() } }
            43 -> data?.data?.let { u -> try {
                val bmp = contentResolver.openInputStream(u)!!.use { android.graphics.BitmapFactory.decodeStream(it) }
                val q = Qr.decode(bmp)
                if (q == null) UiKit.toastMake(this, T("کد QR پیدا نشد", "No QR code found", "未找到二维码"), Toast.LENGTH_SHORT).show() else importText(q)
            } catch (e: Exception) { UiKit.toastMake(this, T("خواندن عکس نشد", "Couldn't read image", "无法读取图片"), Toast.LENGTH_SHORT).show() } }
            45 -> data?.getStringExtra("qr")?.let { importText(it) }
        }
    }

    override fun onResume() { super.onResume(); try { if (DnsVpnService.active == null) GameMode.off(this) } catch (_: Throwable) {}; try { paint() } catch (_: Throwable) {}; startNetInfo(); Updater.resumeInstall(this, LANG == 0) }

    private fun copy(s: String) {
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("dns", s))
        UiKit.toastMake(this, T("$s کپی شد", "$s copied", "已复制 $s"), Toast.LENGTH_SHORT).show()
    }
}
