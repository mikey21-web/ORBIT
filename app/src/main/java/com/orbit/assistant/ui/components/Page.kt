package com.orbit.assistant.ui.components

import com.orbit.assistant.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onPlaced
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitSpace
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * \u5b50\u9875\u9762\u7684\u9aa8\u67b6:\u9875\u9762\u5e95 + \u5e26\u8fd4\u56de\u7684\u9876\u680f + \u4e00\u5217\u53ef\u6eda\u52a8\u7684\u5185\u5bb9(\u5de6\u53f3\u7559 [OrbitSpace.Page],\u907f\u5f00\u5bfc\u822a\u680f)\u3002
 * \u5185\u5bb9\u91cc\u76f4\u63a5\u653e [GroupLabel] / [GroupCard] / [FooterNote]\u3002
 * [scrollState] \u4e0d\u7ed9\u65f6\u7528\u672c\u9875\u81ea\u5df1\u7ec4\u5408\u91cc\u8bb0\u7684,\u672c\u9875\u4e00\u79bb\u5f00\u7ec4\u5408\u5c31\u4e22;\u5728\u4e00\u5904\u5207\u9875\u663e\u793a\u3001\u7ffb\u56de\u6765\u8981\u505c\u5728\u539f\u4f4d\u7684\u9875\u9762,
 * \u7531\u5207\u9875\u7684\u4e00\u65b9\u7ecf [PageScrolls] \u7ed9\u8fdb\u6765\u3002
 */
@Composable
fun PageScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    scrollState: ScrollState? = null,
    viewportModifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = scrollState ?: rememberScrollState()
    // \u5e26\u7740\u4f4d\u7f6e\u91cd\u65b0\u8fdb\u5165\u7ec4\u5408(\u5207\u9875\u56de\u6765)\u65f6,\u9996\u5e27\u5e03\u5c40\u91cc\u665a\u4e00\u5e27\u624d\u51fa\u6765\u7684\u5185\u5bb9(\u7b80\u7ea6\u5217\u8868\u7684\u5361\u7247\u811a\u6ce8,\u89c1 rememberCardNote)\u8fd8\u6ca1\u5360\u4f4d,
    // \u53ef\u6eda\u52a8\u4e0a\u9650\u504f\u5c0f,\u5e26\u7740\u7684\u4f4d\u7f6e\u4f1a\u88ab\u622a\u77ed:\u7b49\u4e0a\u9650\u957f\u56de\u6765\u3001\u8fd9\u671f\u95f4\u6ca1\u4eba\u52a8\u8fc7,\u518d\u653e\u56de\u539f\u6765\u7684\u4f4d\u7f6e\u3002
    // \u5e26\u8fdb\u6765\u7684\u4f4d\u7f6e\u8981\u5728\u7ec4\u5408\u91cc\u8bfb:LaunchedEffect \u7684\u534f\u7a0b\u662f\u6d3e\u53d1\u540e\u624d\u8dd1\u7684,\u90a3\u65f6\u9996\u5e27\u5e03\u5c40\u53ef\u80fd\u5df2\u7ecf\u628a\u5b83\u622a\u77ed\u4e86
    val wanted = remember(scroll) { scroll.value }
    val placed = remember(scroll) { CompletableDeferred<Unit>() }
    if (scrollState != null) LaunchedEffect(scroll) {
        placed.await()
        val clippedTo = scroll.value
        if (wanted > clippedTo && clippedTo == scroll.maxValue) {
            withTimeoutOrNull(CLIPPED_RESTORE_MS) { snapshotFlow { scroll.maxValue }.first { it >= wanted } }
            if (scroll.value == clippedTo && scroll.maxValue >= wanted) scroll.scrollTo(wanted)
        }
    }
    PageBackground(modifier) {
        Column(Modifier.fillMaxSize()) {
            TopBar(title, OrbitIcons.Back, onBack, stringResource(R.string.back))
            Column(
                Modifier.weight(1f).fillMaxWidth().then(viewportModifier)
                    .onPlaced { placed.complete(Unit) }
                    .verticalScroll(scroll)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = OrbitSpace.Page),
            ) {
                Spacer(Modifier.height(OrbitSpace.S4))
                content()
                Spacer(Modifier.height(OrbitSpace.S24))
            }
        }
    }
}

/** \u5e26\u7740\u7684\u4f4d\u7f6e\u88ab\u9996\u5e27\u622a\u77ed\u540e,\u6700\u591a\u7b49\u8fd9\u4e48\u4e45\u8ba9\u665a\u4e00\u5e27\u7684\u5185\u5bb9\u51fa\u6765;\u518d\u4e45\u5c31\u5f53\u5185\u5bb9\u786e\u5b9e\u53d8\u77ed\u4e86\u3002 */
private const val CLIPPED_RESTORE_MS = 500L

/**
 * \u6309\u9875\u8bb0\u7740\u7684\u6eda\u52a8\u4f4d\u7f6e,\u7ed9\u5728\u4e00\u5904\u5207\u9875\u663e\u793a\u7684 [PageScaffold] \u9875\u9762\u7528:\u5207\u5230\u522b\u7684\u9875\u65f6\u5f53\u524d\u9875\u79bb\u5f00\u7ec4\u5408,
 * \u5b83\u81ea\u5df1 [rememberScrollState] \u8bb0\u7684\u4f4d\u7f6e\u968f\u4e4b\u4e22\u6389,\u5207\u56de\u6765\u5c31\u56de\u5230\u9876\u90e8\u3002\u4f4d\u7f6e\u653e\u5728\u5207\u9875\u7684\u90a3\u4e00\u4f4d
 * (\u7ffb\u9875\u671f\u95f4\u4e00\u76f4\u5728\u7ec4\u5408\u91cc),\u5404\u9875\u7528 [of] \u53d6\u81ea\u5df1\u7684\u4ea4\u7ed9 [PageScaffold] \u7684 `scrollState`;
 * \u9875\u9762\u91cd\u5efa(\u6362\u754c\u9762\u8bed\u8a00\u3001\u8fdb\u7a0b\u88ab\u56de\u6536\u540e\u6062\u590d)\u65f6\u7ecf [Saver] \u5e26\u56de\u6765\u3002\u5b58\u4e0b\u6765\u7684\u4f4d\u7f6e\u6309\u679a\u4e3e\u540d\u8bb0,\u4e00\u5904\u7ffb\u9875\u7684\u9875\u9762\u8981\u5728\u540c\u4e00\u4e2a\u679a\u4e3e\u91cc\u3002
 */
class PageScrolls(saved: Map<String, Any?> = emptyMap()) {
    /** \u91cd\u5efa\u524d\u5404\u9875\u5b58\u4e0b\u6765\u7684\u4f4d\u7f6e,\u90a3\u4e00\u9875\u7b2c\u4e00\u6b21\u88ab\u53d6\u5230\u65f6\u9876\u4e0a\u3002 */
    private val pending = saved.mapValues { (_, position) -> (position as? Number)?.toInt() ?: 0 }.toMutableMap()
    private val states = HashMap<Enum<*>, ScrollState>()

    /** [page] \u8fd9\u4e00\u9875\u7684\u6eda\u52a8\u72b6\u6001,\u7b2c\u4e00\u6b21\u53d6\u65f6\u65b0\u5efa\u3002 */
    fun of(page: Enum<*>): ScrollState = states.getOrPut(page) {
        ScrollState(0).also { it.dispatchRawDelta((pending.remove(page.name) ?: 0).toFloat()) }
    }

    companion object {
        val Saver: Saver<PageScrolls, Any> = mapSaver(
            save = { scrolls -> scrolls.states.mapKeys { (page, _) -> page.name }.mapValues { (_, state) -> state.value } },
            restore = { PageScrolls(it) },
        )
    }
}
