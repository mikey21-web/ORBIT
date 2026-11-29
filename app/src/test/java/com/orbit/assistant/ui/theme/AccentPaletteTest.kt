package com.orbit.assistant.ui.theme

import androidx.compose.ui.graphics.Color
import com.orbit.assistant.settings.ThemeAccent
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u5f3a\u8c03\u8272\u53ea\u6362\u5f3a\u8c03\u8272\u90a3\u4e09\u9879;\u6bcf\u79cd\u989c\u8272\u4e0a\u7684\u5b57\u4e0d\u6bd4\u9ed8\u8ba4\u84dd\u8272\u96be\u8ba4,\u653e\u5728\u9875\u9762\u4e0a\u4e5f\u770b\u5f97\u6e05\u3002 */
class AccentPaletteTest {
    @Test fun blueIsTheExistingPalette() {
        assertSame(LightColors, palette(dark = false, accent = ThemeAccent.Blue))
        assertSame(DarkColors, palette(dark = true, accent = ThemeAccent.Blue))
    }

    @Test fun otherAccentsOnlyReplaceAccentColors() {
        for (dark in listOf(false, true)) {
            val base = if (dark) DarkColors else LightColors
            for (accent in ThemeAccent.entries) {
                val c = palette(dark, accent)
                val (color, on) = accentTone(accent, dark)
                assertEquals(color, c.accent)
                assertEquals(on, c.onAccent)
                // \u6de1\u5e95\u548c\u539f\u6765\u540c\u6837\u7684\u900f\u660e\u5ea6,\u989c\u8272\u8ddf\u7740\u6362
                assertEquals(base.accentSoft.alpha, c.accentSoft.alpha, 0.002f)
                assertEquals(color.copy(alpha = 1f), c.accentSoft.copy(alpha = 1f))
                assertEquals(base.bg, c.bg)
                assertEquals(base.surface, c.surface)
                assertEquals(base.ink, c.ink)
                assertEquals(base.ok, c.ok)
                assertEquals(base.warn, c.warn)
                assertEquals(base.bad, c.bad)
                assertEquals(base.series, c.series)
                assertEquals(dark, c.isDark)
            }
        }
    }

    @Test fun textOnEveryAccentIsAtLeastAsLegibleAsOnDefaultBlue() {
        for (dark in listOf(false, true)) {
            val blue = palette(dark, ThemeAccent.Blue)
            val floor = contrast(blue.accent, blue.onAccent)
            for (accent in ThemeAccent.entries) {
                val c = palette(dark, accent)
                val ratio = contrast(c.accent, c.onAccent)
                assertTrue("$accent dark=$dark: ${"%.2f".format(ratio)} < ${"%.2f".format(floor)}", ratio >= floor - 0.01)
            }
        }
    }

    @Test fun everyAccentStandsOutFromThePage() {
        for (dark in listOf(false, true)) {
            for (accent in ThemeAccent.entries) {
                val c = palette(dark, accent)
                // WCAG \u5bf9\u56fe\u5f62\u5143\u7d20\u548c\u5927\u5b57\u7684\u6700\u4f4e\u8981\u6c42;\u94fe\u63a5\u3001\u9009\u4e2d\u6807\u8bb0\u90fd\u662f\u5f3a\u8c03\u8272\u753b\u5728\u9875\u9762\u80cc\u666f\u4e0a
                val ratio = contrast(c.accent, c.bg)
                assertTrue("$accent dark=$dark: ${"%.2f".format(ratio)}", ratio >= 3.0)
            }
        }
    }

    private fun contrast(a: Color, b: Color): Double {
        val (hi, lo) = listOf(luminance(a), luminance(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    /** WCAG 2 \u76f8\u5bf9\u4eae\u5ea6(sRGB)\u3002 */
    private fun luminance(c: Color): Double {
        fun channel(v: Float): Double = if (v <= 0.03928f) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        return 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
    }
}
