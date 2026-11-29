package com.orbit.assistant.ui.theme

import androidx.compose.ui.graphics.Color
import com.orbit.assistant.settings.SkinSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u80cc\u666f\u56fe\u7247:\u53d6\u8272\u8ba4\u5f97\u51fa\u4e3b\u8272\u3001\u8ba4\u5f97\u51fa\u7070\u56fe;\u53d6\u51fa\u7684\u5f3a\u8c03\u8272\u548c\u906e\u7f69\u4e0b\u7684\u6587\u5b57\u90fd\u770b\u5f97\u6e05\u3002 */
class SkinAccentTest {
    private fun argb(r: Int, g: Int, b: Int, a: Int = 255) = (a shl 24) or (r shl 16) or (g shl 8) or b
    private fun fill(n: Int, color: Int) = IntArray(n) { color }

    /** \u8272\u76f8\u5728\u5706\u4e0a\u7684\u8ddd\u79bb\u3002 */
    private fun hueDistance(a: Float, b: Float): Float = minOf(Math.floorMod((a - b).toInt(), 360), Math.floorMod((b - a).toInt(), 360)).toFloat()

    @Test fun findsTheMainColor() {
        assertTrue(hueDistance(SkinAccent.hue(fill(100, argb(220, 30, 30)))!!, 0f) <= 6f)
        assertTrue(hueDistance(SkinAccent.hue(fill(100, argb(30, 60, 220)))!!, 230f) <= 8f)
        // \u4e5d\u6210\u662f\u7070\u7684,\u4e00\u6210\u662f\u7eff\u7684:\u4e3b\u8272\u662f\u7eff
        val mostlyGray = fill(90, argb(128, 128, 128)) + fill(10, argb(40, 200, 60))
        assertTrue(hueDistance(SkinAccent.hue(mostlyGray)!!, 128f) <= 8f)
    }

    @Test fun grayOrTransparentImagesHaveNoMainColor() {
        assertNull(SkinAccent.hue(fill(100, argb(128, 128, 128))))
        assertNull(SkinAccent.hue(fill(100, argb(250, 250, 250))))
        assertNull(SkinAccent.hue(fill(100, argb(220, 30, 30, a = 0))))
        // \u9c9c\u8273\u7684\u50cf\u7d20\u592a\u5c11(\u4e0d\u5230 5%)\u4e5f\u4e0d\u7b97
        assertNull(SkinAccent.hue(fill(98, argb(20, 20, 20)) + fill(2, argb(220, 30, 30))))
        assertNull(SkinAccent.hue(IntArray(0)))
    }

    @Test fun redsOnBothSidesOfZeroStayRed() {
        val reds = fill(50, argb(230, 20, 40)) + fill(50, argb(230, 40, 20))
        assertTrue(hueDistance(SkinAccent.hue(reds)!!, 0f) <= 8f)
    }

    @Test fun everyHueGivesALegibleAccent() {
        for (dark in listOf(false, true)) {
            val base = if (dark) DarkColors else LightColors
            val floor = contrast(base.accent, base.onAccent)
            for (h in 0 until 360 step 10) {
                val (color, on) = SkinAccent.tone(h.toFloat(), dark)
                assertTrue("hue $h dark=$dark on-accent", contrast(color, on) >= floor - 0.01)
                assertTrue("hue $h dark=$dark vs page", contrast(color, base.bg) >= 3.0)
            }
        }
    }

    @Test fun textStaysReadableOverAnyImageAtTheLightestScrim() {
        // \u6700\u574f\u7684\u56fe:\u7eaf\u767d\u6216\u7eaf\u9ed1\u3002\u906e\u7f69\u6700\u6de1\u65f6,\u6b63\u6587\u5bf9\u6bd4\u5ea6 ≥ 4.5,\u6b21\u8981\u6587\u5b57 ≥ 3
        val alpha = SkinSpec.MIN_SCRIM / 100f
        for (c in listOf(LightColors, DarkColors)) {
            for (image in listOf(Color.White, Color.Black)) {
                val page = over(c.bg, alpha, image)
                assertTrue("ink dark=${c.isDark} image=$image", contrast(c.ink, page) >= 4.5)
                assertTrue("ink2 dark=${c.isDark} image=$image", contrast(c.ink2, page) >= 3.0)
            }
        }
    }

    @Test fun scrimRangeIsSane() {
        assertTrue(SkinSpec.MIN_SCRIM < SkinSpec.DEFAULT_SCRIM && SkinSpec.DEFAULT_SCRIM < SkinSpec.MAX_SCRIM)
        assertNotNull(SkinSpec().blur)
        assertEquals(0f, SkinSpec().focus)
    }

    /** [top] \u4ee5\u900f\u660e\u5ea6 [alpha] \u76d6\u5728 [under] \u4e0a(\u6309 sRGB \u5206\u91cf\u6df7\u5408,\u548c\u5b89\u5353\u753b\u51fa\u6765\u7684\u4e00\u6837)\u3002 */
    private fun over(top: Color, alpha: Float, under: Color) = Color(
        red = top.red * alpha + under.red * (1 - alpha),
        green = top.green * alpha + under.green * (1 - alpha),
        blue = top.blue * alpha + under.blue * (1 - alpha),
    )
}
