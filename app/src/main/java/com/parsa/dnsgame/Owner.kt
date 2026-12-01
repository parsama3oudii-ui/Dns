package com.parsa.dnsgame

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 12.9: owner mode. Ownership is proven with the owner's own GitHub token: it must have write (push) access to the
 * app's repo. The token is kept only on the owner's phone. Ads/stories are written to ads.json in the repo, which
 * every copy of the app reads, so only someone who can push to the repo can publish.
 */
object Owner {
    private const val REPO = "https://api.github.com/repos/parsama3oudii-ui/Dns"
    private fun sp(c: Context) = c.getSharedPreferences("own", Context.MODE_PRIVATE)
    /** Unlocked key for this app session only; never written in plain text. */
    @Volatile private var session: String? = null
    fun token(@Suppress("UNUSED_PARAMETER") c: Context): String? = session
    fun isSetup(c: Context) = sp(c).contains("ct")
    fun reset(c: Context) { session = null; sp(c).edit().clear().apply() }
    fun lock() { session = null }

    private fun key(pw: String, salt: ByteArray): javax.crypto.spec.SecretKeySpec {
        val f = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
        val k = f.generateSecret(javax.crypto.spec.PBEKeySpec(pw.toCharArray(), salt, 20000, 256)).encoded
        return javax.crypto.spec.SecretKeySpec(k, "AES")
    }
    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)

    /** Blocking. First-time setup on the owner's phone: checks the GitHub key can write to the repo, then stores it
     *  encrypted (AES-GCM) with a key derived from the owner's password. Returns null on success or an error code. */
    fun setup(c: Context, tok: String, pw: String): String? {
        val err = login(c, tok); if (err != null) return err
        return try {
            val r = java.security.SecureRandom(); val salt = ByteArray(16).also { r.nextBytes(it) }; val iv = ByteArray(12).also { r.nextBytes(it) }
            val ci = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding"); ci.init(javax.crypto.Cipher.ENCRYPT_MODE, key(pw, salt), javax.crypto.spec.GCMParameterSpec(128, iv))
            val ct = ci.doFinal(tok.trim().toByteArray())
            sp(c).edit().putString("salt", b64(salt)).putString("iv", b64(iv)).putString("ct", b64(ct)).apply()
            session = tok.trim(); null
        } catch (_: Throwable) { "net" }
    }

    /** Blocking (key derivation). True when the password is right. */
    fun unlock(c: Context, pw: String): Boolean = try {
        val p = sp(c)
        val ci = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        ci.init(javax.crypto.Cipher.DECRYPT_MODE, key(pw, unb64(p.getString("salt", "")!!)), javax.crypto.spec.GCMParameterSpec(128, unb64(p.getString("iv", "")!!)))
        session = String(ci.doFinal(unb64(p.getString("ct", "")!!))); true
    } catch (_: Throwable) { false }

    private fun call(method: String, url: String, tok: String, body: String? = null): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method; c.connectTimeout = 15000; c.readTimeout = 120000; c.useCaches = false
            c.setRequestProperty("Authorization", "Bearer $tok")
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "DNS-app")
            if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write(body.toByteArray()) } }
            val code = c.responseCode
            val txt = try { (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: "" } catch (_: Throwable) { "" }
            return code to txt
        } finally { c.disconnect() }
    }

    /** Blocking. Returns null on success, or an error string. Saves the token only when it can push to the repo. */
    private fun login(@Suppress("UNUSED_PARAMETER") c: Context, tok: String): String? = try {
        val (code, txt) = call("GET", REPO, tok.trim())
        when {
            code == 401 -> "bad"
            code != 200 -> "net"
            JSONObject(txt).optJSONObject("permissions")?.optBoolean("push", false) == true -> null
            else -> "perm"
        }
    } catch (_: Throwable) { "net" }

    /** 13.9: removes an uploaded photo/video (ads/...) from the repo. Best effort. */
    fun deleteMedia(c: Context, url: String) { try {
        val tok = token(c) ?: return
        val pre = "https://raw.githubusercontent.com/parsama3oudii-ui/Dns/main/"
        if (!url.startsWith(pre + "ads/")) return
        val path = url.removePrefix(pre)
        val (gc, gt) = call("GET", "$REPO/contents/$path?ref=main", tok)
        if (gc != 200) return
        val sha = JSONObject(gt).optString("sha", ""); if (sha.isBlank()) return
        call("DELETE", "$REPO/contents/$path", tok, JSONObject().apply { put("message", "ads: remove media"); put("branch", "main"); put("sha", sha) }.toString())
    } catch (_: Throwable) {} }

    /** Blocking. Current ads and the file sha (null sha when the file does not exist yet). */
    fun load(c: Context): Pair<JSONArray, String?>? {
        for (i in 0 until 3) { load0(c)?.let { return it }; try { Thread.sleep(1200L) } catch (_: Throwable) {} }
        return null
    }
    private fun load0(c: Context): Pair<JSONArray, String?>? = try {
        val tok = token(c) ?: throw IllegalStateException()
        val (code, txt) = call("GET", "$REPO/contents/ads.json?ref=main&t=" + System.currentTimeMillis(), tok)
        when (code) {
            404 -> JSONArray() to null
            200 -> { val o = JSONObject(txt)
                val raw = String(Base64.decode(o.optString("content", "").replace("\n", ""), Base64.DEFAULT))
                (try { JSONArray(raw) } catch (_: Throwable) { JSONArray() }) to o.optString("sha", "").ifBlank { null } }
            else -> null
        }
    } catch (_: Throwable) { null }

    /** Blocking. Uploads a photo or video to ads/ in the repo; returns its public raw address, or null. */
    fun upload(c: Context, data: ByteArray, ext: String): String? = try {
        val tok = token(c) ?: throw IllegalStateException()
        val name = "ad-" + System.currentTimeMillis() + "." + ext
        val body = JSONObject().apply { put("message", "ads: media from app"); put("branch", "main"); put("content", Base64.encodeToString(data, Base64.NO_WRAP)) }.toString()
        if (call("PUT", "$REPO/contents/ads/$name", tok, body).first in 200..299) "https://raw.githubusercontent.com/parsama3oudii-ui/Dns/main/ads/$name" else null
    } catch (_: Throwable) { null }

    /** Blocking. Writes ads.json; returns true on success. Also refreshes the local copy so the strip updates at once. */
    fun save(c: Context, ads: JSONArray, sha: String?): Boolean = try {
        val tok = token(c) ?: throw IllegalStateException()
        val pretty = ads.toString(2)
        val body = JSONObject().apply {
            put("message", "ads: update from app"); put("branch", "main")
            put("content", Base64.encodeToString(pretty.toByteArray(), Base64.NO_WRAP))
            if (sha != null) put("sha", sha)
        }.toString()
        var ok = call("PUT", "$REPO/contents/ads.json", tok, body).first in 200..299
        // 13.2: right after a media upload GitHub can reject the write (409/422, stale sha). Re-read the current sha and retry.
        var tries = 0
        while (!ok && tries < 4) {
            tries++; Thread.sleep(1500L * tries)
            val (gc, gt) = call("GET", "$REPO/contents/ads.json?ref=main&t=" + System.currentTimeMillis(), tok)
            val cur = if (gc == 200) JSONObject(gt).optString("sha", "").ifBlank { null } else null
            val b2 = JSONObject(body).apply { if (cur != null) put("sha", cur) else remove("sha") }.toString()
            ok = call("PUT", "$REPO/contents/ads.json", tok, b2).first in 200..299
        }
        if (ok) { c.getSharedPreferences("s", Context.MODE_PRIVATE).edit().putString("ads", pretty).commit(); try { AdStrip.refreshNow() } catch (_: Throwable) {} }
        ok
    } catch (_: Throwable) { false }
}
