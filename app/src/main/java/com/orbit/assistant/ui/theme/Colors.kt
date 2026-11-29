package com.orbit.assistant.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.orbit.assistant.settings.ThemeAccent

/**
 * \u754c\u9762\u7528\u5230\u7684\u5168\u90e8\u989c\u8272\u3002\u9875\u9762\u4e00\u5f8b\u4ece [OrbitTheme.colors] \u53d6,\u4e0d\u5199\u6b7b\u8272\u503c\u3002
 * \u5b9e\u8272\u53ea\u7528\u5728\u5f3a\u8c03(\u4e3b\u6309\u94ae\u3001\u9009\u4e2d\u3001\u5f00\u5173\u3001\u7528\u6237\u6d88\u606f)\u548c\u72b6\u6001(\u6210\u529f\u3001\u9700\u8981\u4f60\u3001\u51fa\u9519);\u56fe\u6807\u5757\u4e00\u5f8b\u4e2d\u6027\u3002
 */
@Immutable
class OrbitColors(
    /** \u9875\u9762\u80cc\u666f\u3002 */
    val bg: Color,
    /** \u5361\u7247\u3001\u5206\u7ec4\u3002 */
    val surface: Color,
    /** \u6d45\u586b\u5145:\u6b21\u6309\u94ae\u3001\u5206\u6bb5\u63a7\u4ef6\u5e95\u3001\u4ee3\u7801\u5757\u5e95\u3002 */
    val fill: Color,
    /** \u6587\u5b57\u4e09\u7ea7:\u6b63\u6587\u3001\u6b21\u8981\u3001\u8f85\u52a9\u3002 */
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    /** \u6b63\u6587\u4e0e\u8f85\u52a9\u4e4b\u95f4:\u6bd4\u6b63\u6587\u6de1\u4e00\u70b9\u70b9\u7684\u5b57(\u63d2\u8bdd\u6536\u6210\u5c0f\u5b57\u540e\u7528\u5b83)\u3002 */
    val inkSoft: Color,
    /** \u5206\u9694\u7ebf\u3002 */
    val hair: Color,
    /** \u5361\u7247\u63cf\u8fb9\u3002 */
    val edge: Color,
    val accent: Color,
    val accentSoft: Color,
    /** \u5f3a\u8c03\u8272\u4e0a\u7684\u6587\u5b57\u548c\u56fe\u6807\u3002 */
    val onAccent: Color,
    val ok: Color,
    val okSoft: Color,
    /** \u300c\u9700\u8981\u4f60\u300d:[warn] \u7528\u4e8e\u6587\u5b57,[warnSolid] \u7528\u4e8e\u5706\u70b9\u3001\u63cf\u8fb9\u3002 */
    val warn: Color,
    val warnSolid: Color,
    val warnSoft: Color,
    val bad: Color,
    val badSoft: Color,
    /** \u56fe\u6807\u5757\u7684\u5e95\u3002 */
    val neutralSoft: Color,
    /** Orbit \u56de\u7b54\u7684\u5e95:\u6bd4\u9875\u9762\u80cc\u666f\u6df1\u4e00\u70b9\u70b9\u7684\u7070,\u548c\u7528\u6237\u7684\u84dd\u8272\u6c14\u6ce1\u533a\u5206\u5f00\u3002 */
    val answer: Color,
    /** \u7070\u8272\u80f6\u56ca\u3001\u5173\u7740\u7684\u5f00\u5173\u3002 */
    val greySoft: Color,
    /** \u60ac\u6d6e\u73bb\u7483(\u8f93\u5165\u680f\u3001\u6d6e\u5728\u5185\u5bb9\u4e0a\u7684\u6309\u94ae)\u7684\u5e95\u548c\u63cf\u8fb9\u3002 */
    val glass: Color,
    val glassEdge: Color,
    /** \u5361\u7247\u9634\u5f71;\u6df1\u8272\u4e0b\u5361\u7247\u53ea\u9760\u63cf\u8fb9,\u4e3a\u900f\u660e\u3002 */
    val cardShadow: Color,
    /** \u60ac\u6d6e\u5143\u7d20\u7684\u9634\u5f71\u3002 */
    val floatShadow: Color,
    /** \u5f00\u5173\u7684\u5706\u94ae\u3002 */
    val thumb: Color,
    /**
     * \u56fe\u8868\u91cc\u5206\u7c7b\u7684\u989c\u8272(\u4f8b\u5982\u6bcf\u5bb6\u670d\u52a1\u5546\u4e00\u79cd),\u6309\u56fa\u5b9a\u7684\u5148\u540e\u53d6;\u8d85\u51fa\u7684\u5f52\u5230 [seriesOther]\u3002
     * \u53ea\u7ed9\u56fe\u5f62\u4e0a\u8272,\u6587\u5b57\u4e00\u5f8b\u7528 ink \u4e09\u7ea7\u3002
     */
    val series: List<Color>,
    val seriesOther: Color,
    /** \u56fe\u8868\u7684\u7f51\u683c\u7ebf\u3002 */
    val grid: Color,
    val isDark: Boolean,
) {
    /** \u6362\u4e00\u79cd\u5f3a\u8c03\u8272,\u5176\u4f59\u4e0d\u53d8;\u6de1\u5e95\u7684\u900f\u660e\u5ea6\u548c\u539f\u6765\u4e00\u6837(\u6d45\u8272 10%\u3001\u6df1\u8272 16%)\u3002 */
    fun withAccent(accent: Color, onAccent: Color) = OrbitColors(
        bg = bg, surface = surface, fill = fill, ink = ink, ink2 = ink2, ink3 = ink3, inkSoft = inkSoft, hair = hair, edge = edge,
        accent = accent, accentSoft = accent.copy(alpha = if (isDark) 0x29 / 255f else 0x1A / 255f), onAccent = onAccent,
        ok = ok, okSoft = okSoft, warn = warn, warnSolid = warnSolid, warnSoft = warnSoft, bad = bad, badSoft = badSoft,
        neutralSoft = neutralSoft, answer = answer, greySoft = greySoft, glass = glass, glassEdge = glassEdge,
        cardShadow = cardShadow, floatShadow = floatShadow, thumb = thumb, series = series, seriesOther = seriesOther,
        grid = grid, isDark = isDark,
    )

    /**
     * \u804a\u5929\u9875\u7528\u7684\u989c\u8272:\u6d45\u8272\u4e0b\u9875\u9762\u662f\u7eaf\u767d,Orbit \u7684\u56de\u7b54\u662f\u6d45\u7070\u5b9e\u8272\u6c14\u6ce1,\u7528\u6237\u6c14\u6ce1\u662f\u5b9e\u8272\u6de1\u5f3a\u8c03\u8272;
     * \u6df1\u8272\u4e0b\u56de\u7b54\u662f\u6bd4\u9875\u9762\u4eae\u4e00\u7ea7\u7684\u5b9e\u8272\u3002\u5b9e\u8272\u4e0d\u53e0\u900f\u660e\u9ed1,\u907f\u514d\u53d1\u7070\u53d1\u810f\u3002
     */
    fun forChat(): OrbitColors {
        val page = if (isDark) bg else surface
        return OrbitColors(
            bg = page, surface = surface, fill = fill, ink = ink, ink2 = ink2, ink3 = ink3, inkSoft = inkSoft, hair = hair, edge = edge,
            accent = accent, accentSoft = accentSoft, onAccent = onAccent,
            ok = ok, okSoft = okSoft, warn = warn, warnSolid = warnSolid, warnSoft = warnSoft, bad = bad, badSoft = badSoft,
            neutralSoft = neutralSoft, answer = if (isDark) Color(0xFF1C1C1F) else Color(0xFFF4F5F7), greySoft = greySoft,
            glass = if (isDark) glass else Color(0xF5FFFFFF), glassEdge = glassEdge,
            cardShadow = cardShadow, floatShadow = floatShadow, thumb = thumb, series = series, seriesOther = seriesOther,
            grid = grid, isDark = isDark,
        )
    }

    /**
     * \u7b80\u7ea6\u5217\u8868\u9875(\u8bbe\u7f6e\u3001AI \u7535\u8bdd)\u7684\u914d\u8272:\u6d45\u7070\u9875\u9762\u4e0a\u653e\u7eaf\u767d\u5206\u7ec4,\u5206\u7ec4\u4e0d\u63cf\u8fb9\u4e0d\u6295\u5f71\u3002
     * \u6df1\u8272\u4e0b\u9875\u9762\u7eaf\u9ed1,\u5206\u7ec4\u6df1\u7070\u3002
     */
    fun forPlainList(): OrbitColors = OrbitColors(
        bg = if (isDark) Color(0xFF000000) else Color(0xFFF2F2F4),
        surface = if (isDark) Color(0xFF1C1C1E) else Color(0xFFFFFFFF),
        fill = fill, ink = ink, ink2 = ink2, ink3 = ink3, inkSoft = inkSoft, hair = hair,
        edge = Color.Transparent,
        accent = accent, accentSoft = accentSoft, onAccent = onAccent,
        ok = ok, okSoft = okSoft, warn = warn, warnSolid = warnSolid, warnSoft = warnSoft, bad = bad, badSoft = badSoft,
        neutralSoft = neutralSoft, answer = answer, greySoft = greySoft, glass = glass, glassEdge = glassEdge,
        cardShadow = Color.Transparent, floatShadow = floatShadow, thumb = thumb, series = series, seriesOther = seriesOther,
        grid = grid, isDark = isDark,
    )

    /** \u7528\u6237\u6c14\u6ce1\u7684\u5e95:\u6de1\u5f3a\u8c03\u8272\u538b\u6210\u5b9e\u8272\u3002 */
    val userBubble: Color
        get() = accent.copy(alpha = if (isDark) 0.24f else 0.09f).compositeOver(if (isDark) bg else surface)
}

val LightColors = OrbitColors(
    bg = Color(0xFFF7F7F8),
    surface = Color(0xFFFFFFFF),
    fill = Color(0x0A000000),
    ink = Color(0xFF1C1C1E),
    ink2 = Color(0xFF5F6068),
    ink3 = Color(0xFF9A9BA3),
    inkSoft = Color(0xFF4A4A50),
    hair = Color(0x12000000),
    edge = Color(0x0D000000),
    accent = Color(0xFF0A7CFF),
    accentSoft = Color(0x1A0A7CFF),
    onAccent = Color(0xFFFFFFFF),
    ok = Color(0xFF1F9D55),
    okSoft = Color(0x1F1F9D55),
    warn = Color(0xFFB86E00),
    warnSolid = Color(0xFFFF9F0A),
    warnSoft = Color(0x1FFF9F0A),
    bad = Color(0xFFE5483D),
    badSoft = Color(0x1AE5483D),
    neutralSoft = Color(0x0B000000),
    answer = Color(0x09000000),
    greySoft = Color(0x1F767680),
    glass = Color(0xB8FFFFFF),
    glassEdge = Color(0x0F000000),
    cardShadow = Color(0xFF000000),
    floatShadow = Color(0xFF000000),
    thumb = Color(0xFFFFFFFF),
    series = listOf(Color(0xFF2A78D6), Color(0xFFEB6834), Color(0xFF1BAF7A)),
    seriesOther = Color(0xFFB4B5BC),
    grid = Color(0x0F000000),
    isDark = false,
)

val DarkColors = OrbitColors(
    bg = Color(0xFF0E0E10),
    surface = Color(0xFF1A1A1D),
    fill = Color(0x0FFFFFFF),
    ink = Color(0xFFF2F2F4),
    ink2 = Color(0xFFA4A5AD),
    ink3 = Color(0xFF6C6D75),
    inkSoft = Color(0xFFC6C6CD),
    hair = Color(0x14FFFFFF),
    edge = Color(0x0FFFFFFF),
    accent = Color(0xFF3D97FF),
    accentSoft = Color(0x293D97FF),
    onAccent = Color(0xFFFFFFFF),
    ok = Color(0xFF3CCF7A),
    okSoft = Color(0x243CCF7A),
    warn = Color(0xFFFFB340),
    warnSolid = Color(0xFFFF9F0A),
    warnSoft = Color(0x29FF9F0A),
    bad = Color(0xFFFF6961),
    badSoft = Color(0x24FF6961),
    neutralSoft = Color(0x12FFFFFF),
    answer = Color(0x0DFFFFFF),
    greySoft = Color(0x38767680),
    glass = Color(0xB81A1A1D),
    glassEdge = Color(0x14FFFFFF),
    cardShadow = Color.Transparent,
    floatShadow = Color(0xFF000000),
    thumb = Color(0xFFFFFFFF),
    series = listOf(Color(0xFF3987E5), Color(0xFFD95926), Color(0xFF199E70)),
    seriesOther = Color(0xFF5A5B62),
    grid = Color(0x12FFFFFF),
    isDark = true,
)

/** \u6309\u6df1\u6d45\u8272\u548c\u5f3a\u8c03\u8272\u53d6\u6574\u5957\u989c\u8272\u3002\u84dd\u8272\u5c31\u662f [LightColors] / [DarkColors] \u672c\u8eab;\u522b\u7684\u989c\u8272\u53ea\u6362\u5f3a\u8c03\u8272\u90a3\u4e09\u9879\u3002 */
fun palette(dark: Boolean, accent: ThemeAccent): OrbitColors {
    val base = if (dark) DarkColors else LightColors
    if (accent == ThemeAccent.Blue) return base
    val (color, on) = accentTone(accent, dark)
    return base.withAccent(color, on)
}

/**
 * \u5f3a\u8c03\u8272\u5728\u6d45\u8272 / \u6df1\u8272\u4e0b\u7684\u53d6\u503c,\u548c\u5b83\u4e0a\u9762\u7684\u6587\u5b57\u3001\u56fe\u6807\u8272\u3002
 * \u6587\u5b57\u7684\u5bf9\u6bd4\u5ea6\u4e0d\u4f4e\u4e8e\u9ed8\u8ba4\u84dd\u8272,\u548c\u9875\u9762\u80cc\u666f\u7684\u5bf9\u6bd4\u5ea6\u4e0d\u4f4e\u4e8e 3:1(\u89c1 `AccentPaletteTest`)\u3002
 */
fun accentTone(accent: ThemeAccent, dark: Boolean): Pair<Color, Color> = when (accent) {
    ThemeAccent.Blue -> (if (dark) DarkColors else LightColors).let { it.accent to it.onAccent }
    ThemeAccent.Indigo -> Color(if (dark) 0xFF7D7AFF else 0xFF5856D6) to Color.White
    ThemeAccent.Purple -> Color(if (dark) 0xFFBF5AF2 else 0xFF9B3FD9) to Color.White
    ThemeAccent.Pink -> Color(if (dark) 0xFFFF4F80 else 0xFFE0306A) to Color.White
    ThemeAccent.Teal -> Color(if (dark) 0xFF1E9E97 else 0xFF0A8F8A) to Color.White
    // \u6df1\u8272\u4e0b\u7684\u77f3\u58a8\u662f\u6d45\u7070,\u4e0a\u9762\u914d\u6df1\u8272\u5b57
    ThemeAccent.Graphite -> if (dark) Color(0xFFE5E5EA) to Color(0xFF1C1C1E) else Color(0xFF3A3A3C) to Color.White
}

/** \u6ca1\u6709\u5305\u5728 [OrbitTheme] \u91cc\u65f6(\u6bd4\u5982\u754c\u9762\u6d4b\u8bd5)\u6309\u6d45\u8272\u3002 */
val LocalOrbitColors = staticCompositionLocalOf { LightColors }
