package com.parsa.dnsgame

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

/**
 * 13.0: owner-only ad strip under the header. Ads live in ads.json in the owner's GitHub repo, so only the
 * repo owner can add or change them. Slides every 4 s, can be swiped, and hides itself when there are no ads.
 * ads.json: [{"title":"..","text":"..","image":"https://..","link":"https://..","color":"#179BFC"}]
 */
class AdStrip(ctx: Context, private val accent: Int, private val accent2: Int, private val bg1: Int, private val bg2: Int,
              private val fg: Int, private val grey: Int, private val font: Typeface?, private val fontR: Typeface?) : FrameLayout(ctx) {
    data class Ad(val title: String, val text: String, val image: String, val link: String, val color: Int?, val video: String = "")
    companion object {
        private const val RAW = "https://raw.githubusercontent.com/parsama3oudii-ui/Dns/main/ads.json"
        private const val API = "https://api.github.com/repos/parsama3oudii-ui/Dns/contents/ads.json?ref=main"
        private val imgCache = HashMap<String, Bitmap>()
        private var live: java.lang.ref.WeakReference<AdStrip>? = null
        /** 13.7: called after the owner publishes, so the strip shows the new ads right away. */
        @JvmStatic fun refreshNow() { val v = live?.get() ?: return; v.h.post { v.parse(v.context.getSharedPreferences("s", Context.MODE_PRIVATE).getString("ads", null))?.let { v.show(it) } } }
    }
    /** 13.9: one fixed size for every card (ads, photos, videos, the Telegram card) so the slot never jumps. */
    private val SIZE = 140
    private val h = Handler(Looper.getMainLooper())
    private var ads: List<Ad> = emptyList()
    private var idx = 0
    private val pager = FrameLayout(ctx)
    private val dots = LinearLayout(ctx).apply { gravity = Gravity.CENTER }
    private var cur: View? = null
    private var downX = 0f
    private var moved = false
    private fun delay() = if (ads.getOrNull(idx)?.video?.isNotBlank() == true) 12000L else 4000L
    private val tick = object : Runnable { override fun run() { if (ads.size > 1) go(1); h.postDelayed(this, delay()) } }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun al(c: Int, a: Int) = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))

    init {
        visibility = VISIBLE
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        pager.clipChildren = true
        pager.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(bg1, bg2)).apply { cornerRadius = dp(10).toFloat(); setStroke(dp(1), al(accent, 90)) }
        pager.clipToOutline = true
        box.addView(pager, LinearLayout.LayoutParams(-1, dp(SIZE)))
        box.addView(dots, LinearLayout.LayoutParams(-1, dp(14)).apply { topMargin = dp(4) })
        addView(box, LayoutParams(-1, -2))
        val sp = context.getSharedPreferences("s", Context.MODE_PRIVATE)
        show(parse(sp.getString("ads", null)) ?: emptyList())  // 13.9: always visible; Telegram card until ads load
        live = java.lang.ref.WeakReference(this)
        Thread {
            // 13.7: GitHub API first (always fresh); raw.githubusercontent can serve a copy up to ~5 min old
            val body = fetch(API + "&t=" + System.currentTimeMillis(), true) ?: fetch(RAW + "?t=" + System.currentTimeMillis(), false)
            val list = parse(body)
            if (list != null) { sp.edit().putString("ads", body).apply(); h.post { show(list) } }
        }.apply { isDaemon = true }.start()
    }

    /** 13.7: live updates. Every 30 s while the app is open, ask GitHub if ads.json changed (ETag; an unchanged answer costs no rate limit). */
    private var etag: String? = null
    private val poll = object : Runnable { override fun run() {
        Thread { try {
            val c = URL(API + "&p=1").openConnection() as HttpURLConnection
            c.connectTimeout = 6000; c.readTimeout = 6000; c.useCaches = false
            c.setRequestProperty("Accept", "application/vnd.github.raw"); c.setRequestProperty("User-Agent", "DNS-app")
            etag?.let { c.setRequestProperty("If-None-Match", it) }
            if (c.responseCode == 200) {
                etag = c.getHeaderField("ETag")
                val body = c.inputStream.bufferedReader().readText()
                parse(body)?.let { l -> context.getSharedPreferences("s", Context.MODE_PRIVATE).edit().putString("ads", body).apply(); h.post { show(l) } }
            }
            c.disconnect()
        } catch (_: Throwable) {} }.apply { isDaemon = true }.start()
        h.postDelayed(this, 30000L)
    } }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); h.removeCallbacks(poll); h.postDelayed(poll, 30000L) }

    private fun fetch(u: String, api: Boolean): String? = try {
        val c = URL(u).openConnection() as HttpURLConnection
        c.connectTimeout = 6000; c.readTimeout = 6000; c.useCaches = false
        if (api) c.setRequestProperty("Accept", "application/vnd.github.raw")
        c.setRequestProperty("User-Agent", "DNS-app")
        if (c.responseCode == 200) c.inputStream.bufferedReader().readText().also { c.disconnect() } else { c.disconnect(); null }
    } catch (_: Throwable) { null }

    private fun parse(s: String?): List<Ad>? = try {
        if (s == null) null else {
            val a = JSONArray(s.trim())
            (0 until a.length()).mapNotNull { i -> val o = a.optJSONObject(i) ?: return@mapNotNull null
                if (o.optBoolean("off", false)) return@mapNotNull null
                val t = o.optString("title", ""); val x = o.optString("text", ""); val im = o.optString("image", ""); val vd = o.optString("video", "").takeIf { it.startsWith("https://") } ?: ""
                if (t.isBlank() && x.isBlank() && im.isBlank() && vd.isBlank() && o.optString("link", "").isBlank()) null
                else Ad(t, x, im, o.optString("link", ""), try { o.optString("color", "").takeIf { it.isNotBlank() }?.let { Color.parseColor(it) } } catch (_: Throwable) { null }, vd) }
        }
    } catch (_: Throwable) { null }

    private var empty = false
    private var shownOnce = false
    private fun show(list: List<Ad>) {
        try { show0(list) } catch (_: Throwable) { try { pager.removeAllViews(); cur = null; ads = emptyList(); empty = false; shownOnce = false; show0(emptyList()) } catch (_: Throwable) {} }
        visibility = VISIBLE
    }
    private fun show0(list: List<Ad>) {
        if (shownOnce && (list == ads || (list.isEmpty() && empty))) return
        shownOnce = true
        ads = list; idx = 0
        h.removeCallbacks(tick)
        pager.removeAllViews(); cur = null
        visibility = VISIBLE
        if (list.isEmpty()) {
            // 13.8: no ads -> a small card that opens the Telegram channel (link not shown)
            val l = try { context.getSharedPreferences("s", Context.MODE_PRIVATE).getInt("lang", 0) } catch (_: Throwable) { 0 }
            val tg = Ad(arrayOf("کانال تلگرام ما", "Our Telegram channel", "我们的 Telegram 频道")[l.coerceIn(0, 2)],
                arrayOf("برای خبرها و آپدیت‌ها عضو شو", "Join for news and updates", "加入获取新闻和更新")[l.coerceIn(0, 2)],
                "", "https://t.me/DNS_parsa", Color.parseColor("#229ED9"))
            ads = listOf(tg); empty = true
            pager.layoutParams = pager.layoutParams.apply { height = dp(SIZE) }
            cur = page(tg).also { pager.addView(it, LayoutParams(-1, -1)) }
            drawDots(); return
        }
        empty = false
        // photo/video-only ads get a taller card
        pager.layoutParams = pager.layoutParams.apply { height = dp(SIZE) }
        cur = page(list[0]).also { pager.addView(it, LayoutParams(-1, -1)) }
        drawDots()
        h.postDelayed(tick, delay())
    }

    /** 13.7: photo-only ad: the card takes the photo's own shape so the whole photo shows, never cropped. */
    private fun fitTo(@Suppress("UNUSED_PARAMETER") b: Bitmap) { return }
    private fun fitToOld(b: Bitmap) { try {
        if (b.width <= 0) return
        val w = pager.width.takeIf { it > 0 } ?: (resources.displayMetrics.widthPixels - dp(32))
        val nh = (w.toLong() * b.height / b.width).toInt().coerceIn(dp(110), dp(300))
        if (pager.layoutParams.height != nh) pager.layoutParams = pager.layoutParams.apply { height = nh }
    } catch (_: Throwable) {} }

    private fun drawDots() {
        dots.removeAllViews()
        if (ads.size < 2) return
        for (i in ads.indices) dots.addView(View(context).apply { background = GradientDrawable().apply { cornerRadius = dp(4).toFloat(); setColor(if (i == idx) accent2 else al(grey, 110)) } },
            LinearLayout.LayoutParams(if (i == idx) dp(16) else dp(6), dp(6)).apply { leftMargin = dp(3); rightMargin = dp(3) })
    }

    private fun page(a: Ad): View {
        val c = a.color ?: accent
        val row = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(al(c, 70), al(c, 10))).apply { cornerRadius = dp(10).toFloat() } }
        if (a.video.isNotBlank()) {
            // video ad: muted, looping, fills the card; the whole card opens the ad's link
            val fr = FrameLayout(context)
            val vv = android.widget.VideoView(context)
            fr.addView(vv, LayoutParams(-1, -1, Gravity.CENTER))
            vv.setOnPreparedListener { mp -> try { mp.isLooping = true; mp.setVolume(0f, 0f) } catch (_: Throwable) {}; vv.start() }
            vv.setOnErrorListener { _, _, _ -> true }
            try { vv.setVideoURI(Uri.parse(a.video)) } catch (_: Throwable) {}
            if (a.title.isNotBlank()) fr.addView(TextView(context).apply { text = a.title; textSize = 14f; setTextColor(Color.WHITE); typeface = font; setShadowLayer(6f, 0f, 1f, Color.BLACK); setPadding(dp(12), dp(8), dp(12), dp(8)) },
                LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START))
            return fr
        }
        val onlyImg = a.title.isBlank() && a.text.isBlank() && a.image.isNotBlank()
        if (a.image.isNotBlank()) {
            val iv = ImageView(context).apply { scaleType = if (onlyImg) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP; clipToOutline = true
                background = GradientDrawable().apply { cornerRadius = dp(8).toFloat(); setColor(al(c, 40)) } }
            row.addView(iv, if (onlyImg) LinearLayout.LayoutParams(-1, -1) else LinearLayout.LayoutParams(dp(84), dp(84)).apply { marginEnd = dp(12) })
            if (onlyImg) row.setPadding(0, 0, 0, 0)
            val cached = imgCache[a.image]
            if (cached != null) { iv.setImageBitmap(cached); if (onlyImg) h.post { if (cur === row) fitTo(cached) } } else Thread { try {
                val b = (URL(a.image).openConnection() as HttpURLConnection).run { connectTimeout = 6000; readTimeout = 8000; inputStream.use { BitmapFactory.decodeStream(it) } }
                if (b != null) { imgCache[a.image] = b; h.post { iv.setImageBitmap(b); if (onlyImg && cur === row) fitTo(b) } }
            } catch (_: Throwable) {} }.apply { isDaemon = true }.start()
        }
        if (!onlyImg) {
            val linkOnly = a.title.isBlank() && a.text.isBlank() && a.image.isBlank()
            val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            if (linkOnly) col.addView(TextView(context).apply { text = a.link.substringAfter("://").trimEnd('/'); textSize = 14f; setTextColor(fg); typeface = font; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END; textDirection = TEXT_DIRECTION_LTR })
            if (a.title.isNotBlank()) col.addView(TextView(context).apply { text = a.title; textSize = 15f; setTextColor(fg); typeface = font; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            if (a.text.isNotBlank()) col.addView(TextView(context).apply { text = a.text; textSize = 12f; setTextColor(grey); typeface = fontR ?: font; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END })
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            if (a.link.isNotBlank()) row.addView(TextView(context).apply { text = "›"; textSize = 24f; setTextColor(c); typeface = font; scaleX = if (layoutDirection == LAYOUT_DIRECTION_RTL) -1f else 1f },
                LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) })
        }
        return row
    }

    /** dir = 1 next, -1 previous; slides the new card in from the side. */
    private fun go(dir: Int) {
        if (ads.size < 2) return
        val old = cur ?: return
        idx = (idx + dir + ads.size) % ads.size
        val nv = page(ads[idx]); pager.addView(nv, LayoutParams(-1, -1)); cur = nv
        ads[idx].let { ad -> if (ad.title.isBlank() && ad.text.isBlank() && ad.video.isBlank() && ad.image.isNotBlank()) imgCache[ad.image]?.let { fitTo(it) } }
        val w = pager.width.toFloat().takeIf { it > 0 } ?: dp(300).toFloat()
        val s = if (layoutDirection == LAYOUT_DIRECTION_RTL) -dir else dir
        nv.translationX = s * w
        ValueAnimator.ofFloat(0f, 1f).apply { duration = 420; interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { val f = it.animatedValue as Float; nv.translationX = s * w * (1 - f); old.translationX = -s * w * f }
            addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(an: android.animation.Animator) { pager.removeView(old) } })
            start() }
        drawDots()
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean = true

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; moved = false; h.removeCallbacks(tick) }
            MotionEvent.ACTION_MOVE -> if (abs(e.x - downX) > dp(12)) { moved = true; parent?.requestDisallowInterceptTouchEvent(true) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                val dx = e.x - downX
                if (e.actionMasked == MotionEvent.ACTION_UP) {
                    if (abs(dx) > dp(40)) { val rtl = layoutDirection == LAYOUT_DIRECTION_RTL; go(if ((dx < 0) != rtl) 1 else -1) }
                    else if (!moved) ads.getOrNull(idx)?.link?.takeIf { it.isNotBlank() }?.let { try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Throwable) {} }
                }
                h.postDelayed(tick, delay())
            }
        }
        return true
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); h.removeCallbacks(tick); h.removeCallbacks(poll) }
}
