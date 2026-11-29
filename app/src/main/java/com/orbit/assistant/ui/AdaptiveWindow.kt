package com.orbit.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.browser.ui.findActivity

internal val LocalAdaptiveLayout = staticCompositionLocalOf { AdaptiveLayout(PaneBounds(0f, 0f, 0f, 0f)) }

/** \u8ddf\u968f\u7a97\u53e3\u548c\u59ff\u6001\u53d8\u5316\uff1b\u6309\u751f\u547d\u5468\u671f\u6536\u96c6\uff0c\u540e\u53f0\u65f6\u53d6\u6d88\u76d1\u542c\u3002\u7cfb\u7edf\u680f\u548c\u94f0\u94fe\u90fd\u662f\u7a97\u53e3\u5750\u6807\u3002 */
@Composable
internal fun AdaptiveWindow(navigation: Boolean = false, content: @Composable () -> Unit) {
    val activity = LocalContext.current.findActivity()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var folds by remember(activity, lifecycle) { mutableStateOf<List<FoldingFeature>>(emptyList()) }
    LaunchedEffect(activity, lifecycle) {
        if (activity != null) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).collect { info ->
                folds = info.displayFeatures.filterIsInstance<FoldingFeature>().filter {
                    it.isSeparating || it.occlusionType == FoldingFeature.OcclusionType.FULL
                }
            }
        }
    }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() }) {
        val left = bars.getLeft(density, direction)
        val top = bars.getTop(density)
        val width = (constraints.maxWidth - left - bars.getRight(density, direction)).coerceAtLeast(0)
        val height = (constraints.maxHeight - top - bars.getBottom(density)).coerceAtLeast(0)
        val scale = density.density
        val obstacles = folds.map {
            val b = it.bounds
            FoldObstacle(
                PaneBounds((b.left - origin.x - left) / scale, (b.top - origin.y - top) / scale,
                    (b.right - origin.x - left) / scale, (b.bottom - origin.y - top) / scale),
                it.orientation == FoldingFeature.Orientation.VERTICAL,
            )
        }
        val layout = adaptiveLayout(width / scale, height / scale, obstacles, navigation)
        val pane = layout.content
        val right = (width / scale - pane.right).coerceAtLeast(0f).dp
        val bottom = (height / scale - pane.bottom).coerceAtLeast(0f).dp
        // \u5355\u680f\u6ca1\u6709\u6298\u75d5\u65f6\uff0c\u7ee7\u7eed\u7531\u539f\u9875\u9762\u81ea\u884c\u5904\u7406\u7cfb\u7edf\u680f\u4e0e\u952e\u76d8\u3002
        val protection = if (layout.hasNavigation || pane != PaneBounds(0f, 0f, width / scale, height / scale)) {
            Modifier.background(OrbitTheme.colors.bg).windowInsetsPadding(bars)
                .absolutePadding(left = pane.left.dp, top = pane.top.dp, right = right, bottom = bottom)
                .consumeWindowInsets(PaddingValues(top = pane.top.dp, bottom = bottom)).clipToBounds()
        } else Modifier
        Box(Modifier.fillMaxSize().then(protection)) {
            CompositionLocalProvider(LocalAdaptiveLayout provides layout) { content() }
        }
    }
}
