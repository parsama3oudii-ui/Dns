package com.parsa.dnsgame

import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.Settings
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class ApkProvider : ContentProvider() {
    override fun onCreate() = true
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(File(context!!.cacheDir, "update.apk"), ParcelFileDescriptor.MODE_READ_ONLY)
    override fun getType(uri: Uri) = "application/vnd.android.package-archive"
    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun delete(u: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}

object Updater {
    private const val API = "https://api.github.com/repos/parsama3oudii-ui/Dns/releases/latest"
    private const val WEB = "https://github.com/parsama3oudii-ui/Dns/releases/latest"
    @Volatile var pendingInstall = false
    private val ui = Handler(Looper.getMainLooper())

    private fun newer(a: String, b: String): Boolean {
        val x = a.trim().trimStart('v', 'V').split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val y = b.trim().trimStart('v', 'V').split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) { val p = x.getOrElse(i) { 0 }; val q = y.getOrElse(i) { 0 }; if (p != q) return p > q }
        return false
    }

    fun check(a: Activity, fa: Boolean, manual: Boolean = false): Unit = Thread {
        try {
            if (!online(a)) {
                errorDialog(a, fa, if (fa) "اینترنت وصل نیست" else "No internet connection",
                    if (fa) "برای بررسی بروزرسانی به اینترنت نیاز است. وای‌فای یا دیتا رو روشن کن و دوباره امتحان کن." else "An internet connection is needed to check for updates. Turn on Wi-Fi or mobile data and try again.") { check(a, fa, true) }
                return@Thread
            }
            val cur = a.packageManager.getPackageInfo(a.packageName, 0).versionName ?: "0"
            var tag = ""; var notes = ""; var url = ""
            try {
                val c = URL(API).openConnection() as HttpURLConnection
                c.connectTimeout = 8000; c.readTimeout = 10000; c.setRequestProperty("Accept", "application/vnd.github+json"); c.setRequestProperty("User-Agent", "DNS-app")
                if (c.responseCode == 200) {
                    val j = JSONObject(c.inputStream.bufferedReader().readText())
                    tag = j.optString("tag_name"); notes = j.optString("body")
                    val assets = j.optJSONArray("assets")
                    if (assets != null) for (i in 0 until assets.length()) { val o = assets.getJSONObject(i); if (o.optString("name").endsWith(".apk", true)) { url = o.optString("browser_download_url"); break } }
                }
            } catch (_: Exception) {}
            if (tag.isEmpty() || url.isEmpty()) {
                // fallback: github.com redirect (works when the API is blocked or rate-limited)
                val c2 = URL(WEB).openConnection() as HttpURLConnection
                c2.instanceFollowRedirects = false; c2.connectTimeout = 8000; c2.readTimeout = 10000; c2.setRequestProperty("User-Agent", "DNS-app")
                val loc = c2.getHeaderField("Location") ?: ""
                val t = loc.substringAfterLast("/tag/", "")
                if (t.isNotEmpty()) { tag = t; url = "https://github.com/parsama3oudii-ui/Dns/releases/download/$t/DNS-$t.apk" }
            }
            if (tag.isEmpty()) {
                if (manual) errorDialog(a, fa, if (fa) "سرور بروزرسانی در دسترس نیست" else "Update server unreachable",
                    if (fa) "اتصال به سرور بروزرسانی برقرار نشد. اینترنت یا VPN رو چک کن و دوباره امتحان کن." else "Couldn't reach the update server. Check your connection and try again.") { check(a, fa, true) }
                return@Thread
            }
            if (url.isEmpty() || !newer(tag, cur)) { if (manual) ui.post { toast(a, if (fa) "آخرین نسخه رو داری ($cur)" else "You're up to date ($cur)") }; return@Thread }
            ui.post {
                if (a.isFinishing) return@post
                UiKit.themedDialog(a, if (fa) "نسخهٔ جدید $tag آماده‌ست" else "Version $tag available",
                    (if (fa) "نسخهٔ فعلی: $cur" else "Current: $cur") + if (notes.isNotBlank()) "\n\n$notes" else "", "download",
                    if (fa) "بروزرسانی" else "Update", { download(a, url, fa) },
                    if (fa) "بعداً" else "Later", null)
            }
        } catch (e: Exception) { if (manual) errorDialog(a, fa, if (fa) "خطا در بررسی بروزرسانی" else "Update check failed",
            if (fa) "اتصال به سرور بروزرسانی برقرار نشد. اینترنت یا VPN رو چک کن و دوباره امتحان کن." else "Couldn't reach the update server. Try again.") { check(a, fa, true) } }
    }.start()

    private fun online(a: Activity): Boolean = try {
        val cm = a.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        if (Build.VERSION.SDK_INT >= 23) {
            val n = cm.activeNetwork; val cap = if (n != null) cm.getNetworkCapabilities(n) else null
            cap != null && cap.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } else @Suppress("DEPRECATION") (cm.activeNetworkInfo?.isConnected == true)
    } catch (_: Throwable) { true }

    private fun errorDialog(a: Activity, fa: Boolean, title: String, msg: String, retry: () -> Unit) {
        ui.post {
            if (a.isFinishing) return@post
            UiKit.themedDialog(a, title, msg, "close",
                if (fa) "تلاش مجدد" else "Retry", { retry() },
                if (fa) "بستن" else "Close", null)
        }
    }

    private fun toast(a: Activity, s: String) { try { UiKit.toastMake(a, s, android.widget.Toast.LENGTH_SHORT).show() } catch (_: Throwable) {} }

    private fun download(a: Activity, url: String, fa: Boolean) {
        if (!online(a)) {
            errorDialog(a, fa, if (fa) "اینترنت وصل نیست" else "No internet connection",
                if (fa) "برای دانلود نسخهٔ جدید به اینترنت نیاز است. اینترنت رو وصل کن و دوباره امتحان کن." else "Connect to the internet and try again.") { download(a, url, fa) }
            return
        }
        val pd = UiKit.themedDialog(a, if (fa) "در حال دانلود…" else "Downloading…", "0%", "download", cancelable = false, progress = true)
        Thread {
            val f = File(a.cacheDir, "update.apk")
            var ok = false
            try { f.delete() } catch (_: Throwable) {}
            var err = ""
            for (attempt in 1..5) {
                if (!online(a)) { err = "offline"; break }
                try {
                    var u = url; var c: HttpURLConnection
                    var hops = 0
                    while (true) {
                        c = URL(u).openConnection() as HttpURLConnection
                        c.instanceFollowRedirects = false; c.connectTimeout = 15000; c.readTimeout = 30000; c.setRequestProperty("User-Agent", "DNS-app")
                        val have = if (f.exists()) f.length() else 0L
                        if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
                        val code = c.responseCode
                        if (code in 300..399 && hops++ < 8) { u = URL(URL(u), c.getHeaderField("Location")).toString(); continue }
                        if (code != 200 && code != 206) throw java.io.IOException("HTTP $code")
                        break
                    }
                    val resume = c.responseCode == 206
                    var got = if (resume) f.length() else 0L
                    val total = if (c.contentLengthLong > 0) c.contentLengthLong + got else -1L
                    c.inputStream.use { inp -> java.io.FileOutputStream(f, resume).use { out ->
                        val buf = ByteArray(65536); var n: Int; var last = -1
                        while (inp.read(buf).also { n = it } > 0) { out.write(buf, 0, n); got += n
                            val pct = if (total > 0) (got * 100 / total).toInt() else -1
                            if (pct != last) { last = pct; ui.post { pd?.setMessage(if (pct >= 0) "$pct%" else "${got / 1024} KB"); if (pct >= 0) pd?.setProgress(pct / 100f) } } }
                    } }
                    if (total > 0 && got != total) throw java.io.IOException("incomplete")
                    if (got < 1_000_000) throw java.io.IOException("too small")
                    // verify it is a valid APK for this app
                    val info = a.packageManager.getPackageArchiveInfo(f.absolutePath, 0)
                    if (info != null && info.packageName != a.packageName) throw java.io.IOException("bad apk")
                    ok = true; break
                } catch (e: Exception) {
                    err = e.message ?: ""
                    // keep partial file for resume, except when it's invalid
                    if (err == "bad apk" || err == "too small" || err.startsWith("HTTP 416")) try { f.delete() } catch (_: Throwable) {}
                    if (attempt < 5) { ui.post { pd?.setMessage(if (fa) "تلاش دوباره ($attempt/5)…" else "Retrying ($attempt/5)…") }; try { Thread.sleep(1500L * attempt) } catch (_: Throwable) {} }
                }
            }
            ui.post {
                pd?.dismiss()
                if (ok) install(a, fa)
                else if (err == "offline") errorDialog(a, fa, if (fa) "اینترنت قطع شد" else "Connection lost",
                    if (fa) "اینترنت وسط دانلود قطع شد. وصلش کن و «تلاش مجدد» رو بزن؛ دانلود از همون‌جا ادامه پیدا می‌کنه." else "The connection dropped. Reconnect and tap Retry; the download resumes.") { download(a, url, fa) }
                else errorDialog(a, fa, if (fa) "دانلود ناموفق بود" else "Download failed",
                    if (fa) "فایل بروزرسانی کامل دانلود نشد. اینترنت رو چک کن و دوباره امتحان کن." else "The update didn't download completely. Try again.") { download(a, url, fa) }
            }
        }.start()
    }

    fun resumeInstall(a: Activity, fa: Boolean) {
        try { if (pendingInstall && (Build.VERSION.SDK_INT < 26 || a.packageManager.canRequestPackageInstalls())) install(a, fa) } catch (_: Throwable) {}
    }

    fun install(a: Activity, fa: Boolean) {
        if (Build.VERSION.SDK_INT >= 26 && !a.packageManager.canRequestPackageInstalls()) {
            pendingInstall = true
            toast(a, if (fa) "اجازهٔ نصب رو بده و برگرد؛ نصب خودکار شروع می‌شه" else "Allow installs and come back; install starts automatically")
            a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.packageName)))
            return
        }
        pendingInstall = false
        if (!File(a.cacheDir, "update.apk").exists()) return
        val uri = Uri.parse("content://${a.packageName}.apk/update.apk")
        a.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
