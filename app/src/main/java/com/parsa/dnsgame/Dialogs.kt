package com.parsa.dnsgame

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.*

/**
 * One place for every app-styled popup: dialogs (info, confirm, update, progress, crash report)
 * and toasts. Colors come from the currently selected theme accent + dark/light,
 * fonts are the bundled Vazirmatn (Persian) and Orbitron / Rajdhani (Latin display / numbers).
 */
object UiKit {
    private var fB: Typeface? = null; private var fR: Typeface? = null; private var fD: Typeface? = null; private var fN: Typeface? = null
    private fun load(ctx: Context, path: String): Typeface? = try { Typeface.createFromAsset(ctx.assets, path) } catch (_: Throwable) { null }
    fun bold(ctx: Context): Typeface = fB ?: (load(ctx, "fonts/Vazirmatn-Bold.ttf") ?: Typeface.DEFAULT_BOLD).also { fB = it }
    fun reg(ctx: Context): Typeface = fR ?: (load(ctx, "fonts/Vazirmatn-Regular.ttf") ?: bold(ctx)).also { fR = it }
    /** Latin display face for titles like "DNS" (Orbitron Bold), falls back to Vazirmatn Bold. */
    fun display(ctx: Context): Typeface = fD ?: (load(ctx, "fonts/Orbitron-Bold.ttf") ?: bold(ctx)).also { fD = it }
    /** Latin face for big numbers (Rajdhani Bold), falls back to Vazirmatn Bold. */
    fun num(ctx: Context): Typeface = fN ?: (load(ctx, "fonts/Rajdhani-Bold.ttf") ?: bold(ctx)).also { fN = it }

    class Colors(val r1: Int, val acL: Int, val acD: Int, val acS: Int, val bg: Int, val fg: Int, val grey: Int, val card: Int, val ch: Int, val st1: Int, val dark: Boolean, val onAcc: Int = Color.WHITE)
    fun colors(ctx: Context): Colors = try {
        val d = Theme.dark(ctx); val t = Theme.get(Theme.index(ctx), d)
        fun c(h: String) = Color.parseColor(h)
        Colors(c(t.r1), c(t.acL), c(t.acD), c(t.acS), c(t.bg), c(t.fg), c(t.grey), c(t.card), c(t.ch), c(t.st1), d, c(t.onAcc))
    } catch (_: Throwable) {
        Colors(Color.parseColor("#22D3EE"), Color.parseColor("#67E8F9"), Color.parseColor("#0E7490"), Color.parseColor("#A5F3FC"),
            Color.parseColor("#05070D"), Color.WHITE, Color.GRAY, Color.parseColor("#0B1220"), Color.parseColor("#111A2E"), Color.parseColor("#12324A"), true)
    }
    private fun rtl(ctx: Context) = try { ctx.getSharedPreferences("s", Context.MODE_PRIVATE).getInt("lang", 0) == 0 } catch (_: Throwable) { true }
    private fun dp(ctx: Context, v: Float) = (v * ctx.resources.displayMetrics.density).toInt()
    private fun a(c: Int, al: Int) = Color.argb(al.coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))

    /** Glass card: gradient body, accent hairline, a soft outer glow ring and a bright accent line along the top. */
    fun cardBg(ctx: Context, k: Colors = colors(ctx), radiusDp: Float = 28f): android.graphics.drawable.Drawable {
        val r = dp(ctx, radiusDp).toFloat()
        val glow = GradientDrawable().apply { cornerRadius = r + dp(ctx, 4f); setColor(Color.TRANSPARENT); setStroke(dp(ctx, 4f), a(k.r1, 26)) }
        val body = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(k.ch, k.card)).apply { cornerRadius = r; setStroke(dp(ctx, 1f), a(k.r1, 110)) }
        val sheen = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(a(if (k.dark) Color.WHITE else k.r1, if (k.dark) 16 else 10), a(Color.WHITE, 0))).apply { cornerRadius = r }
        val line = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(a(k.r1, 0), k.r1, a(k.r1, 0))).apply { cornerRadius = dp(ctx, 2f).toFloat() }
        return LayerDrawable(arrayOf(glow, body, sheen, line)).apply {
            setLayerInset(1, dp(ctx, 4f), dp(ctx, 4f), dp(ctx, 4f), dp(ctx, 4f))
            setLayerInset(2, dp(ctx, 5f), dp(ctx, 5f), dp(ctx, 5f), dp(ctx, 60f))
            try { setLayerGravity(3, Gravity.TOP or Gravity.CENTER_HORIZONTAL); setLayerHeight(3, dp(ctx, 2f)); setLayerWidth(3, dp(ctx, 140f)); setLayerInsetTop(3, dp(ctx, 4f)) }
            catch (_: Throwable) { line.alpha = 0 }
        }
    }

    /** ScrollView that never grows past [maxH] pixels. */
    private class MaxScroll(ctx: Context, val maxH: Int) : ScrollView(ctx) {
        override fun onMeasure(w: Int, h: Int) { super.onMeasure(w, MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST)) }
    }

    /** Thin rounded accent progress bar. value 0..1, or <0 for an indeterminate shimmer. */
    class Bar(ctx: Context, private val k: Colors) : View(ctx) {
        var value = 0f; set(v) { field = v; invalidate() }
        private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val t0 = System.currentTimeMillis()
        override fun onDraw(c: Canvas) {
            try {
                val w = width.toFloat(); val h = height.toFloat(); if (w <= 0) return
                p.shader = null; p.color = a(k.r1, 45); c.drawRoundRect(0f, 0f, w, h, h / 2, h / 2, p)
                val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
                val (x0, x1) = if (value < 0) { val f = ((System.currentTimeMillis() - t0) % 1200L) / 1200f; (w * (f * 1.4f - 0.4f)).coerceAtLeast(0f) to (w * (f * 1.4f)).coerceAtMost(w) }
                    else 0f to w * value.coerceIn(0f, 1f)
                if (x1 > x0) {
                    val l = if (rtl) w - x1 else x0; val r = if (rtl) w - x0 else x1
                    p.shader = LinearGradient(l, 0f, r, 0f, intArrayOf(k.acD, k.r1, k.acL), null, Shader.TileMode.CLAMP)
                    c.drawRoundRect(l, 0f, r, h, h / 2, h / 2, p); p.shader = null
                }
                if (value < 0) postInvalidateOnAnimation()
            } catch (_: Throwable) {}
        }
    }

    class Handle(val dialog: Dialog, val message: TextView?, val bar: Bar?) {
        fun setMessage(s: CharSequence) { try { message?.text = s } catch (_: Throwable) {} }
        fun setProgress(f: Float) { try { bar?.value = f } catch (_: Throwable) {} }
        fun dismiss() { try { if (dialog.isShowing) dialog.dismiss() } catch (_: Throwable) {} }
    }

    fun primaryBtn(ctx: Context, label: CharSequence, k: Colors = colors(ctx)) = TextView(ctx).apply {
        text = label; typeface = bold(ctx); textSize = 15f; setTextColor(k.onAcc); gravity = Gravity.CENTER; maxLines = 1
        setPadding(dp(ctx, 14f), 0, dp(ctx, 14f), 0); isClickable = true; isFocusable = true
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(k.acL, k.r1, k.acD)).apply { cornerRadius = dp(ctx, 26f).toFloat(); setStroke(dp(ctx, 1f), a(Color.WHITE, 60)) }
        elevation = dp(ctx, 6f).toFloat(); shadow(this, k.r1); ripple(this, k); press(this)
    }
    fun secondaryBtn(ctx: Context, label: CharSequence, k: Colors = colors(ctx)) = TextView(ctx).apply {
        text = label; typeface = bold(ctx); textSize = 15f; setTextColor(k.r1); gravity = Gravity.CENTER; maxLines = 1
        setPadding(dp(ctx, 14f), 0, dp(ctx, 14f), 0); isClickable = true; isFocusable = true
        background = GradientDrawable().apply { setColor(a(k.r1, 20)); cornerRadius = dp(ctx, 26f).toFloat(); setStroke(dp(ctx, 1.2f), a(k.r1, 170)) }
        ripple(this, k); press(this)
    }
    private fun press(v: View) = v.setOnTouchListener { x, e ->
        when (e.action) { android.view.MotionEvent.ACTION_DOWN -> x.animate().scaleX(.96f).scaleY(.96f).setDuration(90).start()
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> x.animate().scaleX(1f).scaleY(1f).setDuration(160).start() }; false }
    private fun shadow(v: View, c: Int) { try { if (android.os.Build.VERSION.SDK_INT >= 28) { v.outlineSpotShadowColor = c; v.outlineAmbientShadowColor = c } } catch (_: Throwable) {} }
    private fun ripple(v: View, k: Colors) { try { if (android.os.Build.VERSION.SDK_INT >= 23) v.foreground = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(a(k.r1, 70)), null,
        GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(v.context, 26f).toFloat() }) } catch (_: Throwable) {} }

    /**
     * The app's themed dialog. Use everywhere instead of AlertDialog.
     * [content] is an optional custom view shown under the message (scrolls with it).
     * Returns null only if the dialog could not be shown at all.
     */
    fun themedDialog(a: Activity, title: CharSequence, message: CharSequence? = null, icon: String = "info",
                     positive: CharSequence? = null, onPositive: (() -> Unit)? = null,
                     negative: CharSequence? = null, onNegative: (() -> Unit)? = null,
                     content: View? = null, cancelable: Boolean = true, progress: Boolean = false,
                     selectable: Boolean = false, onDismiss: (() -> Unit)? = null): Handle? {
        try {
            if (a.isFinishing) return null
            val k = colors(a)
            val d = Dialog(a)
            d.requestWindowFeature(Window.FEATURE_NO_TITLE)
            val card = LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL; background = cardBg(a, k)
                setPadding(dp(a, 24f), dp(a, 24f), dp(a, 24f), dp(a, 22f))
                layoutDirection = if (rtl(a)) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            }
            // header: icon badge + title
            val hdr = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
            hdr.addView(ImageView(a).apply {
                setImageDrawable(IconDrawable(icon, k.onAcc)); setPadding(dp(a, 10f), dp(a, 10f), dp(a, 10f), dp(a, 10f))
                background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(k.acL, k.r1, k.acD)).apply { cornerRadius = dp(a, 15f).toFloat() }
                elevation = dp(a, 6f).toFloat(); shadow(this, k.r1)
            }, LinearLayout.LayoutParams(dp(a, 46f), dp(a, 46f)))
            hdr.addView(TextView(a).apply { text = title; typeface = bold(a); textSize = 18f; setTextColor(k.fg); setPadding(dp(a, 14f), 0, dp(a, 12f), 0) },
                LinearLayout.LayoutParams(0, -2, 1f))
            card.addView(hdr)
            card.addView(View(a).apply { background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.argb(0, Color.red(k.r1), Color.green(k.r1), Color.blue(k.r1)), Color.argb(90, Color.red(k.r1), Color.green(k.r1), Color.blue(k.r1)), Color.argb(0, Color.red(k.r1), Color.green(k.r1), Color.blue(k.r1)))) },
                LinearLayout.LayoutParams(-1, dp(a, 1f)).apply { topMargin = dp(a, 14f); bottomMargin = dp(a, 12f) })
            // body
            val body = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
            var msgTv: TextView? = null
            if (message != null) {
                msgTv = TextView(a).apply { text = message; typeface = reg(a); textSize = 13.5f; setTextColor(k.fg); setLineSpacing(0f, 1.35f); setTextIsSelectable(selectable) }
                body.addView(msgTv)
            }
            var bar: Bar? = null
            if (progress) { bar = Bar(a, k).apply { value = -1f }; body.addView(bar, LinearLayout.LayoutParams(-1, dp(a, 8f)).apply { topMargin = dp(a, 12f) }) }
            if (content != null) { (content.parent as? ViewGroup)?.removeView(content); body.addView(content, LinearLayout.LayoutParams(-1, -2).apply { if (message != null) topMargin = dp(a, 8f) }) }
            val sc = MaxScroll(a, (a.resources.displayMetrics.heightPixels * 0.62f).toInt()).apply { isVerticalScrollBarEnabled = false; isFillViewport = false; addView(body) }
            card.addView(sc, LinearLayout.LayoutParams(-1, -2))
            // buttons
            if (positive != null || negative != null) {
                val row = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
                if (positive != null) row.addView(primaryBtn(a, positive, k).apply { setOnClickListener { try { d.dismiss() } catch (_: Throwable) {}; try { onPositive?.invoke() } catch (_: Throwable) {} } },
                    LinearLayout.LayoutParams(0, dp(a, 48f), 1f))
                if (negative != null) row.addView(secondaryBtn(a, negative, k).apply { setOnClickListener { try { d.dismiss() } catch (_: Throwable) {}; try { onNegative?.invoke() } catch (_: Throwable) {} } },
                    LinearLayout.LayoutParams(0, dp(a, 48f), 1f).apply { if (positive != null) marginStart = dp(a, 10f) })
                card.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(a, 20f) })
            }
            val wrap = FrameLayout(a).apply { setPadding(dp(a, 4f), dp(a, 4f), dp(a, 4f), dp(a, 4f)); addView(card, FrameLayout.LayoutParams(-1, -2)) }
            d.setContentView(wrap)
            d.setCancelable(cancelable); d.setCanceledOnTouchOutside(cancelable)
            if (onDismiss != null) d.setOnDismissListener { try { onDismiss() } catch (_: Throwable) {} }
            d.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            try { d.window?.setWindowAnimations(android.R.style.Animation_Dialog) } catch (_: Throwable) {}
            d.show()
            try {
                val dm = a.resources.displayMetrics
                d.window?.setLayout(minOf((dm.widthPixels * 0.92f).toInt(), dp(a, 440f)), ViewGroup.LayoutParams.WRAP_CONTENT)
                d.window?.setDimAmount(if (k.dark) 0.72f else 0.45f)
            } catch (_: Throwable) {}
            // entrance: subtle scale + fade
            try { card.alpha = 0f; card.scaleX = 0.9f; card.scaleY = 0.9f; card.translationY = dp(a, 24f).toFloat()
                card.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f).setDuration(260).setInterpolator(android.view.animation.DecelerateInterpolator()).start() } catch (_: Throwable) { card.alpha = 1f }
            return Handle(d, msgTv, bar)
        } catch (_: Throwable) { return null }
    }

    /** Themed toast (card + accent border + icon). Drop-in for Toast.makeText(...): call .show() on it. */
    @Suppress("DEPRECATION")
    fun toastMake(ctx: Context, msg: CharSequence, dur: Int): Toast {
        try {
            if (ctx !is Activity) return Toast.makeText(ctx, msg, dur)
            val k = colors(ctx)
            val row = LinearLayout(ctx).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(ctx, 8f), dp(ctx, 8f), dp(ctx, 18f), dp(ctx, 8f))
                background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(k.ch, k.card)).apply { cornerRadius = dp(ctx, 30f).toFloat(); setStroke(dp(ctx, 1f), a(k.r1, 150)) }
                elevation = dp(ctx, 10f).toFloat(); shadow(this, k.r1)
                layoutDirection = if (rtl(ctx)) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            }
            row.addView(ImageView(ctx).apply { setImageDrawable(IconDrawable("info", k.onAcc)); setPadding(dp(ctx, 6f), dp(ctx, 6f), dp(ctx, 6f), dp(ctx, 6f))
                background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(k.acL, k.r1, k.acD)).apply { shape = GradientDrawable.OVAL } }, LinearLayout.LayoutParams(dp(ctx, 32f), dp(ctx, 32f)))
            row.addView(TextView(ctx).apply { text = msg; typeface = bold(ctx); textSize = 13.5f; setTextColor(k.fg); setPadding(dp(ctx, 10f), 0, 0, 0); maxWidth = (ctx.resources.displayMetrics.widthPixels * 0.72f).toInt() })
            val outer = FrameLayout(ctx).apply { setPadding(dp(ctx, 10f), dp(ctx, 10f), dp(ctx, 10f), dp(ctx, 14f)); clipToPadding = false; addView(row) }
            return Toast(ctx.applicationContext).apply { duration = dur; view = outer; setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, 0, dp(ctx, 72f)) }
        } catch (_: Throwable) { return Toast.makeText(ctx, msg, dur) }
    }
}
