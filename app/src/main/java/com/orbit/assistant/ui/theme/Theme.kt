package com.orbit.assistant.ui.theme

import android.content.Context
import android.provider.Settings
import android.view.View
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.settings.ThemeAccent
import com.orbit.assistant.settings.ThemeMode

/** \u52a8\u6548:\u65f6\u957f\u548c\u66f2\u7ebf\u3002\u7cfb\u7edf\u5173\u4e86\u52a8\u753b\u65f6([OrbitTheme.reduceMotion])\u76f4\u63a5\u5230\u4f4d\u3002 */
object OrbitMotion {
    const val PAGE_MS = 220
    const val SWITCH_MS = 200
    /** \u51cf\u901f\u66f2\u7ebf:\u8d77\u6b65\u5feb\u3001\u843d\u5730\u6162\u3002 */
    val Decelerate: Easing = CubicBezierEasing(0f, 0f, 0.2f, 1f)

    fun <T> page(reduceMotion: Boolean): AnimationSpec<T> = if (reduceMotion) snap() else tween(PAGE_MS, easing = Decelerate)
    fun <T> switch(reduceMotion: Boolean): AnimationSpec<T> = if (reduceMotion) snap() else tween(SWITCH_MS, easing = Decelerate)
}

/** \u7cfb\u7edf\u300c\u79fb\u9664\u52a8\u753b\u300d(\u52a8\u753b\u65f6\u957f\u7f29\u653e\u4e3a 0)\u65f6\u4e3a\u771f\u3002 */
fun animationsOff(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

val LocalReduceMotion = staticCompositionLocalOf { false }

object OrbitTheme {
    val colors: OrbitColors
        @Composable @ReadOnlyComposable get() = LocalOrbitColors.current

    val reduceMotion: Boolean
        @Composable @ReadOnlyComposable get() = LocalReduceMotion.current
}

/**
 * \u8bbe\u7f6e\u91cc\u7684\u5916\u89c2:\u8ddf\u968f\u7cfb\u7edf\u65f6\u770b\u7cfb\u7edf,\u4e00\u76f4\u6d45\u8272/\u6df1\u8272\u65f6\u7167\u8bbe\u7f6e\u3002\u8bbe\u7f6e\u4e00\u6539(\u8bbe\u7f6e\u9875\u6216\u4efb\u52a1\u91cc\u6539\u7684)\u5f53\u573a\u6362,\u4e0d\u91cd\u5efa\u754c\u9762,
 * \u6240\u4ee5\u9875\u9762\u3001\u8f93\u5165\u3001\u6eda\u52a8\u4f4d\u7f6e\u90fd\u4e0d\u4e22\u3002
 */
@Composable
fun appearanceDark(): Boolean {
    val context = LocalContext.current
    val flags = remember(context) { FeatureFlags.get(context) }
    val mode by remember(flags) { flags.themeModeChanges() }.collectAsState(flags.themeMode())
    return when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
}

/** \u8bbe\u7f6e\u91cc\u7684\u5f3a\u8c03\u8272(\u89c1 [ThemeAccent]);\u548c\u5916\u89c2\u4e00\u6837,\u6539\u4e86\u5f53\u573a\u6362\u3001\u4e0d\u91cd\u5efa\u754c\u9762\u3002 */
@Composable
fun appearanceAccent(): ThemeAccent {
    val context = LocalContext.current
    val flags = remember(context) { FeatureFlags.get(context) }
    val accent by remember(flags) { flags.themeAccentChanges() }.collectAsState(flags.themeAccent())
    return accent
}

/** \u72b6\u6001\u680f\u3001\u5bfc\u822a\u680f\u7684\u56fe\u6807\u6df1\u6d45\u8ddf\u754c\u9762\u4e00\u81f4:\u754c\u9762\u5f3a\u5236\u6d45\u8272\u800c\u7cfb\u7edf\u662f\u6df1\u8272\u65f6,\u56fe\u6807\u4e5f\u5f97\u662f\u6df1\u8272\u7684\u624d\u770b\u5f97\u89c1\u3002 */
fun ComponentActivity.systemBarsFor(dark: Boolean) {
    val transparent = android.graphics.Color.TRANSPARENT
    // \u65e7\u7cfb\u7edf\u4e0a\u5bfc\u822a\u680f\u4e0d\u80fd\u5168\u900f\u660e,\u57ab\u4e00\u5c42\u534a\u900f\u660e\u7684\u5e95;\u53d6\u503c\u4e0e enableEdgeToEdge \u9ed8\u8ba4\u7684\u4e00\u81f4
    val lightScrim = android.graphics.Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
    val darkScrim = android.graphics.Color.argb(0x80, 0x1b, 0x1b, 0x1b)
    enableEdgeToEdge(
        statusBarStyle = if (dark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent),
        navigationBarStyle = if (dark) SystemBarStyle.dark(darkScrim) else SystemBarStyle.light(lightScrim, darkScrim),
    )
}

/**
 * \u6df1\u6d45\u8272\u6309\u8bbe\u7f6e\u91cc\u7684\u5916\u89c2([appearanceDark]),\u5f3a\u8c03\u8272\u6309\u8bbe\u7f6e\u91cc\u7684\u5f3a\u8c03\u8272([appearanceAccent],\u80cc\u666f\u56fe\u7247\u8981\u6c42\u8ddf\u968f\u56fe\u7247\u65f6\u7528\u56fe\u4e0a\u7684\u4e3b\u8272);
 * \u540c\u65f6\u628a Material \u7ec4\u4ef6(\u5f39\u7a97\u3001\u8f93\u5165\u6846\u3001\u5e95\u90e8\u9762\u677f)\u7684\u989c\u8272\u5bf9\u4e0a\u3002
 */
@Composable
fun OrbitTheme(
    dark: Boolean = appearanceDark(),
    accent: ThemeAccent = appearanceAccent(),
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    // \u80cc\u666f\u56fe\u7247\u8bbe\u4e86\u300c\u5f3a\u8c03\u8272\u8ddf\u968f\u56fe\u7247\u300d\u65f6,\u7528\u56fe\u4e0a\u7684\u4e3b\u8272\u4ee3\u66ff\u8bbe\u7f6e\u91cc\u9009\u7684\u5f3a\u8c03\u8272
    val imageHue = appearanceSkin().accentHue
    val colors = remember(dark, accent, imageHue) {
        val base = palette(dark, accent)
        if (imageHue == null) base else SkinAccent.tone(imageHue, dark).let { (color, on) -> base.withAccent(color, on) }
    }
    val materialColors = remember(colors) { scheme(colors) }
    val layoutDirection = if (LocalContext.current.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
        LayoutDirection.Rtl
    } else {
        LayoutDirection.Ltr
    }
    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDirection,
        LocalOrbitColors provides colors,
        LocalReduceMotion provides reduceMotion,
    ) {
        MaterialTheme(colorScheme = materialColors) {
            CompositionLocalProvider(LocalContentColor provides colors.ink, content = content)
        }
    }
}

private fun scheme(c: OrbitColors): ColorScheme {
    val base = if (c.isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = c.accent, onPrimary = c.onAccent, primaryContainer = c.accentSoft, onPrimaryContainer = c.accent,
        secondary = c.accent, onSecondary = c.onAccent,
        background = c.bg, onBackground = c.ink,
        surface = c.surface, onSurface = c.ink, surfaceVariant = c.fill, onSurfaceVariant = c.ink2,
        surfaceContainerLowest = c.surface, surfaceContainerLow = c.surface, surfaceContainer = c.surface,
        surfaceContainerHigh = c.surface, surfaceContainerHighest = c.surface, surfaceTint = c.surface,
        outline = c.ink3, outlineVariant = c.hair,
        // \u51fa\u9519\u8272\u4e0a\u7684\u5b57\u4e0d\u8ddf\u7740\u5f3a\u8c03\u8272\u53d8(\u6df1\u8272\u77f3\u58a8\u7684\u5f3a\u8c03\u8272\u4e0a\u662f\u6df1\u8272\u5b57)
        error = c.bad, onError = Color.White,
    )
}
