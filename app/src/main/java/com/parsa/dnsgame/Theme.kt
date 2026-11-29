package com.parsa.dnsgame

import android.content.Context
import android.graphics.Color

/** A full color set for one accent + dark/light. All values are "#RRGGBB" strings. */
data class Pal(
    val r1: String, val acL: String, val acD: String, val acS: String,
    val bg: String, val fg: String, val grey: String, val card: String, val ch: String,
    val st1: String, val st2: String, val g1: String, val g2: String, val g3: String,
    val cg1: String, val cg2: String, val raise: String,
    val good: String, val mid: String, val bad: String,
    val onAcc: String = "#FFFFFF",
)

object Theme {
    /** 0 Cyan (default), 1 Purple (old), 2 Blue, 3 Green, 4 Red, then the extra accents (5+). Order must never change (saved by index). */
    val NAMES = listOf(
        listOf("فیروزه‌ای", "Cyan", "青色"), listOf("بنفش", "Purple", "紫色"), listOf("آبی", "Blue", "蓝色"), listOf("سبز", "Green", "绿色"), listOf("قرمز", "Red", "红色"),
        listOf("صورتی", "Pink", "粉色"), listOf("نارنجی", "Orange", "橙色"), listOf("طلایی", "Gold", "金色"), listOf("سبزآبی", "Teal", "蓝绿"),
        listOf("لیمویی", "Lime", "青柠"), listOf("نیلی", "Indigo", "靛蓝"), listOf("رز", "Rose", "玫瑰"), listOf("زمردی", "Emerald", "翡翠"),
        listOf("آسمانی", "Sky", "天蓝"), listOf("ارغوانی", "Violet", "紫罗兰"), listOf("زرشکی", "Crimson", "深红"), listOf("نعنایی", "Mint", "薄荷"),
        listOf("سرخابی", "Magenta", "洋红"), listOf("مرجانی", "Coral", "珊瑚"), listOf("نقره‌ای", "Silver", "银色"),
        listOf("مشکی", "Black", "黑色"), listOf("سفید پررنگ", "Pure white", "纯白"),
        listOf("مشکی‌قرمز", "Black red", "黑红"), listOf("مشکی‌طلایی", "Black gold", "黑金"), listOf("مشکی‌آبی", "Black blue", "黑蓝"),
        listOf("مشکی‌سبز", "Black green", "黑绿"), listOf("مشکی‌بنفش", "Black purple", "黑紫"), listOf("مشکی‌فیروزه‌ای", "Black cyan", "黑青"),
        listOf("قهوه‌ای", "Brown", "棕色"), listOf("شرابی", "Wine", "酒红"), listOf("یاسی", "Lilac", "淡紫"), listOf("زیتونی", "Olive", "橄榄"), listOf("هلویی", "Peach", "桃色"),
        listOf("غروب", "Sunset", "日落"), listOf("اقیانوس", "Ocean", "海洋"), listOf("نئون", "Neon", "霓虹"), listOf("کهکشان", "Galaxy", "银河"), listOf("آتش", "Fire", "火焰"),
        listOf("گیم بوستر", "Game Booster", "游戏加速"),
    )
    /** 12.2: only these show in the picker: 5 best single colors, then 5 two-color combo themes. */
    val VISIBLE = listOf(38, 0, 1, 22, 33, 34, 35, 36, 37)
    /** Second color of a combo theme (for its swatch gradient). */
    val SWATCH2: Map<Int, String> = mapOf(33 to "#EC4899", 34 to "#6366F1", 35 to "#A3E635", 36 to "#22D3EE", 37 to "#FACC15", 38 to "#12F3F4")
    /** A saved theme that is no longer shown falls back to the default. */
    fun fix(i: Int) = if (i in VISIBLE) i else GB
    /** 12.6: Game Booster colors (navy surfaces, electric blue to neon purple), the default theme. */
    const val GB = 38
    val SWATCH = listOf("#22D3EE", "#9333EA", "#3B82F6", "#22C55E", "#EF4444",
        "#EC4899", "#F97316", "#EAB308", "#14B8A6", "#84CC16", "#6366F1", "#F43F5E", "#10B981",
        "#0EA5E9", "#8B5CF6", "#DC143C", "#3EE6B0", "#D946EF", "#FF7F6E", "#A1A1AA",
        "#000000", "#FFFFFF", "#C81E1E", "#EAB308", "#3B82F6", "#22C55E", "#A855F7", "#22D3EE",
        "#A0522D", "#9F1239", "#C084FC", "#84A12B", "#FB9B6B",
        "#F97316", "#06B6D4", "#22D3EE", "#A855F7", "#C81E1E", "#3253F7")
    val COUNT get() = SWATCH.size

    // Accent parts: dark r1, acL, acD, acS / light r1, acL, acD, acS
    private val ACC = listOf(
        listOf("#22D3EE", "#67E8F9", "#0E7490", "#A5F3FC", "#0891B2", "#22D3EE", "#0E7490", "#0E7490"),
        listOf("#9333EA", "#C084FC", "#581C87", "#E9D5FF", "#6D28D9", "#8B5CF6", "#4C1D95", "#5B21B6"),
        listOf("#3B82F6", "#93C5FD", "#1E40AF", "#BFDBFE", "#2563EB", "#60A5FA", "#1E40AF", "#1D4ED8"),
        listOf("#22C55E", "#86EFAC", "#15803D", "#BBF7D0", "#16A34A", "#4ADE80", "#166534", "#15803D"),
        listOf("#C81E1E", "#E04848", "#7A1010", "#F3A5A5", "#B91C1C", "#DC2626", "#7F1D1D", "#991B1B"),
        // extras
        listOf("#EC4899", "#F9A8D4", "#9D174D", "#FBCFE8", "#DB2777", "#F472B6", "#9D174D", "#BE185D"), // pink
        listOf("#F97316", "#FDBA74", "#9A3412", "#FED7AA", "#EA580C", "#FB923C", "#9A3412", "#C2410C"), // orange
        listOf("#EAB308", "#FDE047", "#854D0E", "#FEF08A", "#CA8A04", "#FACC15", "#854D0E", "#A16207"), // gold
        listOf("#14B8A6", "#5EEAD4", "#115E59", "#99F6E4", "#0D9488", "#2DD4BF", "#115E59", "#0F766E"), // teal
        listOf("#84CC16", "#BEF264", "#3F6212", "#D9F99D", "#65A30D", "#A3E635", "#3F6212", "#4D7C0F"), // lime
        listOf("#6366F1", "#A5B4FC", "#3730A3", "#C7D2FE", "#4F46E5", "#818CF8", "#3730A3", "#4338CA"), // indigo
        listOf("#F43F5E", "#FDA4AF", "#9F1239", "#FECDD3", "#E11D48", "#FB7185", "#9F1239", "#BE123C"), // rose
        listOf("#10B981", "#6EE7B7", "#065F46", "#A7F3D0", "#059669", "#34D399", "#065F46", "#047857"), // emerald
        listOf("#0EA5E9", "#7DD3FC", "#075985", "#BAE6FD", "#0284C7", "#38BDF8", "#075985", "#0369A1"), // sky
        listOf("#8B5CF6", "#C4B5FD", "#5B21B6", "#DDD6FE", "#7C3AED", "#A78BFA", "#4C1D95", "#6D28D9"), // violet
        listOf("#DC143C", "#F87189", "#8B0A24", "#FBC4CF", "#C0102F", "#EF4F6B", "#7F0920", "#A00D29"), // crimson
        listOf("#3EE6B0", "#9AF5D6", "#0F7A5A", "#C9FBEA", "#14A97F", "#4FE3B4", "#0B6B4E", "#0F8A66"), // mint
        listOf("#D946EF", "#F0ABFC", "#86198F", "#F5D0FE", "#C026D3", "#E879F9", "#86198F", "#A21CAF"), // magenta
        listOf("#FF7F6E", "#FFB4A8", "#B23A2B", "#FFD9D3", "#F0604D", "#FF8E7F", "#9E2F21", "#C4402F"), // coral
        listOf("#A1A1AA", "#E4E4E7", "#52525B", "#D4D4D8", "#71717A", "#A1A1AA", "#3F3F46", "#52525B"), // silver
        listOf("#F5F5F5", "#FFFFFF", "#A3A3A3", "#D4D4D4", "#F5F5F5", "#FFFFFF", "#A3A3A3", "#D4D4D4"), // 20 black (white accent on pure black)
        listOf("#111111", "#404040", "#000000", "#000000", "#111111", "#404040", "#000000", "#000000"), // 21 pure white (black accent)
        listOf("#C81E1E", "#E04848", "#7A1010", "#F3A5A5", "#C81E1E", "#E04848", "#7A1010", "#F3A5A5"), // 22 black red (12.6: darker)
        listOf("#EAB308", "#FDE047", "#854D0E", "#FEF08A", "#EAB308", "#FDE047", "#854D0E", "#FEF08A"), // 23 black gold
        listOf("#3B82F6", "#93C5FD", "#1E40AF", "#BFDBFE", "#3B82F6", "#93C5FD", "#1E40AF", "#BFDBFE"), // 24 black blue
        listOf("#22C55E", "#86EFAC", "#15803D", "#BBF7D0", "#22C55E", "#86EFAC", "#15803D", "#BBF7D0"), // 25 black green
        listOf("#A855F7", "#D8B4FE", "#6B21A8", "#E9D5FF", "#A855F7", "#D8B4FE", "#6B21A8", "#E9D5FF"), // 26 black purple
        listOf("#22D3EE", "#67E8F9", "#0E7490", "#A5F3FC", "#22D3EE", "#67E8F9", "#0E7490", "#A5F3FC"), // 27 black cyan
        listOf("#C2703D", "#E5A87A", "#7A3E17", "#F1CDAF", "#A0522D", "#C98250", "#6B3410", "#8B4513"), // 28 brown
        listOf("#E11D48", "#FB7185", "#881337", "#FECDD3", "#9F1239", "#E11D48", "#4C0519", "#881337"), // 29 wine
        listOf("#C084FC", "#E9D5FF", "#7E22CE", "#F3E8FF", "#A855F7", "#C084FC", "#6B21A8", "#9333EA"), // 30 lilac
        listOf("#A3B83A", "#D4E27A", "#5A6B12", "#E6EEB0", "#6B7F1A", "#94A82B", "#3F4D0A", "#556B2F"), // 31 olive
        listOf("#FB9B6B", "#FDC9A8", "#C2541F", "#FEE1CF", "#EA7A45", "#FB9B6B", "#9A3D12", "#C2541F"), // 32 peach
        // 12.2 combo themes: r1 = first color, acL = second color, so every gradient runs between the two
        listOf("#F97316", "#EC4899", "#7C2D12", "#FBCFE8", "#EA580C", "#DB2777", "#7C2D12", "#9D174D"), // 33 sunset (orange + pink)
        listOf("#06B6D4", "#6366F1", "#1E3A8A", "#C7D2FE", "#0891B2", "#4F46E5", "#1E3A8A", "#3730A3"), // 34 ocean (cyan + indigo)
        listOf("#22D3EE", "#A3E635", "#0E7490", "#D9F99D", "#0891B2", "#65A30D", "#155E75", "#3F6212"), // 35 neon (cyan + lime)
        listOf("#A855F7", "#22D3EE", "#4C1D95", "#E9D5FF", "#7C3AED", "#0891B2", "#4C1D95", "#5B21B6"), // 36 galaxy (purple + cyan)
        listOf("#EF4444", "#FACC15", "#7F1D1D", "#FEF08A", "#DC2626", "#CA8A04", "#7F1D1D", "#991B1B"), // 37 fire (red + yellow)
        listOf("#179BFC", "#12F3F4", "#3253F7", "#A5F3FC", "#179BFC", "#12F3F4", "#3253F7", "#A5F3FC"), // 38 game booster (12.7: colors from its icon)
    )
    /** Themes that always use one mode: black ones are always dark, pure white always light. */
    fun forced(i: Int): Boolean? = when (i) { 38, 20, 22, 23, 24, 25, 26, 27 -> true; 21 -> false; else -> null }

    fun index(ctx: Context) = try { ctx.getSharedPreferences("s", Context.MODE_PRIVATE).getInt("accent", GB).let { fix(it) } } catch (_: Throwable) { GB }
    fun dark(ctx: Context) = forced(index(ctx)) ?: try { ctx.getSharedPreferences("s", Context.MODE_PRIVATE).getBoolean("dark", true) } catch (_: Throwable) { true }

    /** Accent color for notifications, radar, etc. */
    fun accent(ctx: Context): Int = try { Color.parseColor(get(index(ctx), dark(ctx)).r1) } catch (_: Throwable) { Color.parseColor("#22D3EE") }

    private fun hex(c: Int) = String.format("#%06X", 0xFFFFFF and c)
    /** Mix [a] toward [b] by f (0..1). */
    private fun mix(a: String, b: String, f: Float): String {
        val x = Color.parseColor(a); val y = Color.parseColor(b)
        fun ch(s: Int) = (((x shr s) and 0xff) * (1 - f) + ((y shr s) and 0xff) * f).toInt().coerceIn(0, 255)
        return hex((ch(16) shl 16) or (ch(8) shl 8) or ch(0))
    }

    /** Palette tinted by the accent: base surfaces mixed with a little of the accent hue. */
    private fun tinted(a: List<String>, dark: Boolean): Pal {
        return if (dark) {
            val h = a[0]
            Pal(a[0], a[1], a[2], a[3],
                mix("#05060A", h, 0.03f), "#F1F5F9", "#9CA3AF", mix("#0B0D14", h, 0.07f), mix("#11131C", h, 0.10f),
                mix("#151824", h, 0.28f), mix("#0E1018", h, 0.14f),
                mix("#0A0C14", h, 0.14f), mix("#06070C", h, 0.05f), "#05060A",
                mix("#0E1018", h, 0.09f), mix("#06070C", h, 0.04f), mix("#141724", h, 0.16f),
                "#4ADE80", "#FACC15", "#F87171")
        } else {
            val h = a[4]
            Pal(a[4], a[5], a[6], a[7],
                mix("#F6F7FA", h, 0.04f), "#0B1220", "#475569", "#FFFFFF", mix("#F1F3F7", h, 0.08f),
                mix("#D7DCE4", h, 0.25f), mix("#E6E9EF", h, 0.12f),
                mix("#E8ECF2", h, 0.14f), mix("#F6F7FA", h, 0.04f), "#FFFFFF",
                "#FFFFFF", mix("#F4F6F9", h, 0.05f), "#FFFFFF",
                "#15803D", "#A16207", "#DC2626")
        }
    }

    /** Dark mode a bit deeper (12.1): surfaces pulled ~30% toward black; accents and text unchanged. */
    fun get(i0: Int, dark: Boolean): Pal {
        val p = raw(i0, dark)
        if (!dark || i0 == GB) return p
        fun d(c: String) = mix(c, "#000000", 0.30f)
        return p.copy(bg = d(p.bg), card = d(p.card), ch = d(p.ch), st1 = d(p.st1), st2 = d(p.st2),
            g1 = d(p.g1), g2 = d(p.g2), g3 = d(p.g3), cg1 = d(p.cg1), cg2 = d(p.cg2), raise = d(p.raise))
    }

    private fun raw(i0: Int, dark: Boolean): Pal {
        val i = i0.coerceIn(0, ACC.size - 1)
        val a = ACC[i]
        if (i == GB) return Pal(a[0], a[1], a[2], a[3], "#091226", "#EAF4FF", "#8A9BBF", "#0F1A33", "#142142", "#22336A", "#18264D",
            "#0F1C3D", "#0A1429", "#091226", "#102045", "#0B1630", "#172650", "#12F3B0", "#FFC83D", "#FF4D6D")
        if (i in 20..27 && i != 21) return Pal(a[0], a[1], a[2], a[3], "#000000", "#FFFFFF", "#A3A3A3", "#0A0A0A", "#141414", "#2E2E2E", "#1A1A1A",
            "#0F0F0F", "#000000", "#000000", "#0C0C0C", "#030303", "#1C1C1C", "#4ADE80", "#FACC15", "#F87171", if (i == 20) "#000000" else "#FFFFFF")
        if (i == 21) return Pal(a[4], a[5], a[6], a[7], "#FFFFFF", "#000000", "#525252", "#FFFFFF", "#F2F2F2", "#BDBDBD", "#E0E0E0",
            "#F5F5F5", "#FFFFFF", "#FFFFFF", "#FFFFFF", "#FAFAFA", "#FFFFFF", "#15803D", "#A16207", "#DC2626", "#FFFFFF")
        if (i == 1) { // the old purple palette, unchanged
            return if (dark) Pal(a[0], a[1], a[2], a[3], "#000000", "#FFFFFF", "#B3A3C2", "#0D0714", "#1A0F26", "#3B1F57", "#24132F",
                "#1E0B2E", "#08030C", "#000000", "#170C22", "#07030B", "#26123A", "#7CFFB2", "#FFD27A", "#FF4D4D")
            else Pal(a[4], a[5], a[6], a[7], "#F8F4FD", "#160A22", "#66587A", "#FFFFFF", "#EFE6FB", "#DCC9F5", "#E9DDF8",
                "#EADCFB", "#F8F4FD", "#FFFFFF", "#FFFFFF", "#F4ECFD", "#FFFFFF", "#13945A", "#B57D00", "#D92B2B")
        }
        if (i >= 5) return try { tinted(a, dark) } catch (_: Throwable) { raw(0, dark) }
        return if (dark) Pal(a[0], a[1], a[2], a[3], "#05070D", "#F1F5F9", "#94A3B8", "#0B1220", "#111A2E", "#12324A", "#0C1A2B",
            "#0B1E33", "#060A14", "#05070D", "#0E1828", "#060A14", "#13243D", "#4ADE80", "#FACC15", "#F87171")
        else if (i == 0) Pal(a[4], a[5], a[6], a[7], "#F1F7FB", "#0B1220", "#475569", "#FFFFFF", "#E6F4F8", "#BAE6F0", "#DDF1F6",
            "#D5F1F8", "#F1F7FB", "#FFFFFF", "#FFFFFF", "#EEF8FB", "#FFFFFF", "#15803D", "#A16207", "#DC2626")
        else Pal(a[4], a[5], a[6], a[7], "#F5F7FA", "#0B1220", "#475569", "#FFFFFF", "#EEF2F7", "#CBD5E1", "#E2E8F0",
            "#E2E8F0", "#F5F7FA", "#FFFFFF", "#FFFFFF", "#F1F5F9", "#FFFFFF", "#15803D", "#A16207", "#DC2626")
    }
}
