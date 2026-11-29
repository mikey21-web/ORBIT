package com.orbit.assistant.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import com.orbit.assistant.ui.theme.OrbitTheme

/** App \u91cc\u7684\u9875\u9762\u3002\u5bf9\u8bdd\u662f\u6839\u9875\u9762,\u5176\u4f59\u90fd\u4ece\u5b83(\u6216\u4ece\u8bbe\u7f6e)\u8fdb\u53bb,\u8fd4\u56de\u65f6\u56de\u5230\u8fdb\u6765\u7684\u90a3\u4e00\u9875\u3002 */
enum class Route { Chat, Personal, Settings, Memory, Plans, Browser, Files, Run, Source, PhoneSetup, Models, Usage, SpeechModel, VoiceModel, ImageModel, Welcome, ModelSetup, About, UpdateMirrors, Screens, Teach, Calls, Report, Playback, Persona, VoiceCatalog, RealtimeVoice, VoiceServices, CallMode, VoiceCall, VideoModel, OrbitSystems }

/**
 * \u9875\u9762\u6808:\u6700\u5e95\u4e0b\u6c38\u8fdc\u662f\u5bf9\u8bdd\u9875\u3002[push] \u8fdb\u4e00\u9875,[back] \u56de\u4e0a\u4e00\u9875(\u5df2\u5728\u5bf9\u8bdd\u9875\u65f6\u8fd4\u56de false,\u4ea4\u7ed9\u7cfb\u7edf\u9000\u51fa)\u3002
 * \u8fd4\u56de\u952e\u548c\u9875\u9762\u4e0a\u7684\u8fd4\u56de\u6309\u94ae\u8d70\u540c\u4e00\u4e2a [back],\u6240\u4ee5\u4e24\u8005\u603b\u662f\u4e00\u81f4\u3002
 */
@Stable
class NavStack(initial: List<Route> = listOf(Route.Chat), fromDrawer: Boolean = false) {
    var stack: List<Route> by mutableStateOf(normalize(initial))
        private set

    /** \u8fd9\u4e00\u4e32\u9875\u9762\u662f\u4ece\u4fa7\u680f\u8fdb\u53bb\u7684:\u9000\u56de\u5bf9\u8bdd\u9875\u65f6\u8981\u56de\u5230\u6253\u5f00\u7684\u4fa7\u680f\u3002 */
    private var fromDrawer = fromDrawer && stack.size > 1

    /** \u521a\u4ece\u4fa7\u680f\u8fdb\u53bb\u7684\u9875\u9762\u9000\u56de\u5230\u4e86\u5bf9\u8bdd\u9875,\u4fa7\u680f\u8be5\u91cd\u65b0\u6253\u5f00;\u6253\u5f00\u540e\u8c03 [drawerReopened]\u3002 */
    var reopenDrawer: Boolean by mutableStateOf(false)
        private set

    /** \u6bcf\u6b21\u5916\u90e8\u8df3\u8f6c\u6216\u7cfb\u7edf\u5206\u4eab\u56de\u5230\u5bf9\u8bdd\u9875\u65f6\u9012\u589e,\u8ba9\u5df2\u5c55\u5f00\u7684\u4fa7\u680f\u4e00\u5e76\u6536\u8d77\u3002 */
    var resetSerial: Int by mutableStateOf(0)
        private set

    val current: Route get() = stack.last()
    val canGoBack: Boolean get() = stack.size > 1

    /** \u8fdb\u4e00\u9875;\u5df2\u7ecf\u5728\u8fd9\u4e00\u9875\u65f6\u4e0d\u91cd\u590d\u538b\u6808\u3002 */
    fun push(route: Route) {
        if (route == Route.Chat) return reset()
        if (current != route) stack = stack + route
    }

    /** \u4ece\u4fa7\u680f\u8fdb\u4e00\u9875:\u4e4b\u540e\u4e00\u8def\u9000\u56de\u5bf9\u8bdd\u9875\u65f6,\u4fa7\u680f\u662f\u6253\u5f00\u7684\u3002 */
    fun pushFromDrawer(route: Route) {
        fromDrawer = true
        push(route)
    }

    fun back(): Boolean {
        if (!canGoBack) return false
        stack = stack.dropLast(1)
        if (!canGoBack && fromDrawer) {
            fromDrawer = false
            reopenDrawer = true
        }
        return true
    }

    /** \u628a [route] \u6446\u5230\u6700\u4e0a\u9762:\u5b83\u5df2\u5728\u6808\u91cc\u5c31\u9000\u56de\u5230\u5b83(\u4e0a\u9762\u7684\u9875\u9762\u5173\u6389),\u4e0d\u5728\u5c31\u538b\u8fdb\u53bb\u3002 */
    fun bringToTop(route: Route) {
        if (route == Route.Chat) return reset()
        val at = stack.indexOf(route)
        stack = if (at < 0) stack + route else stack.take(at + 1)
    }

    /** [route] \u79bb\u5f00\u9875\u9762\u6808:\u5728\u6700\u4e0a\u9762\u65f6\u5c31\u662f\u9000\u4e00\u9875,\u538b\u5728\u4e0b\u9762\u65f6\u628a\u5b83\u62bd\u6389;\u4e0d\u5728\u6808\u91cc\u4e0d\u52a8\u3002 */
    fun leave(route: Route) {
        if (route == Route.Chat || route !in stack) return
        if (current == route) back() else stack = stack - route
    }

    fun drawerReopened() {
        reopenDrawer = false
    }

    /** \u53ea\u7559\u5bf9\u8bdd\u9875\u548c [route] \u4e24\u5c42(\u9996\u6b21\u4e0a\u624b\u7684\u6bcf\u4e00\u6b65\u7528)\u3002 */
    fun show(route: Route) {
        fromDrawer = false
        stack = normalize(listOf(route))
    }

    /** \u56de\u5230\u5bf9\u8bdd\u9875(\u6253\u5f00\u67d0\u4e2a\u5bf9\u8bdd\u65f6)\u3002 */
    fun reset() {
        fromDrawer = false
        reopenDrawer = false
        stack = listOf(Route.Chat)
        resetSerial++
    }

    companion object {
        private const val DRAWER_MARK = "fromDrawer"

        private fun normalize(list: List<Route>): List<Route> =
            listOf(Route.Chat) + list.filter { it != Route.Chat }

        val Saver: Saver<NavStack, ArrayList<String>> = Saver(
            save = { ArrayList(it.stack.map(Route::name) + listOfNotNull(DRAWER_MARK.takeIf { _ -> it.fromDrawer })) },
            restore = { names ->
                NavStack(names.mapNotNull { n -> Route.entries.firstOrNull { it.name == n } }, fromDrawer = DRAWER_MARK in names)
            },
        )
    }
}

@Composable
fun rememberNavStack(first: Route = Route.Chat): NavStack =
    rememberSaveable(saver = NavStack.Saver) { NavStack(listOf(first)) }

/** \u9875\u9762\u5207\u6362\u7684\u52a8\u6548\u53c2\u6570:\u65f6\u957f\u3001\u89c6\u5dee\u6bd4\u4f8b(\u65e7\u9875\u632a\u56db\u5206\u4e4b\u4e00)\u3001\u66f2\u7ebf\u3002 */
private object NavAnim {
    const val MS = 280
    const val PARALLAX = 4
    val EASE = FastOutSlowInEasing
}

/**
 * \u6362\u9875\u65f6\u5404\u9875\u7684\u754c\u9762\u72b6\u6001(\u6eda\u52a8\u4f4d\u7f6e\u3001\u8f93\u5165\u6846\u3001\u5c55\u5f00\u7684\u5b50\u9875……)\u3002\u89c4\u5219\u8ddf\u8fd4\u56de\u6808\u4e00\u81f4:
 * \u9875\u9762\u8fd8\u538b\u5728\u6808\u91cc(\u6bd4\u5f53\u524d\u9875\u6d45)\u65f6\u7559\u7740,\u6309\u8fd4\u56de\u56de\u53bb\u539f\u6837\u6062\u590d;\u9000\u51fa\u6808(\u8fd4\u56de\u5230\u66f4\u6d45\u7684\u9875\u3001\u540c\u5c42\u6362\u6210\u522b\u7684\u9875)\u5c31\u4e22\u6389,
 * \u4e0b\u6b21\u4ece\u5165\u53e3\u91cd\u65b0\u8fdb\u6765\u662f\u65b0\u7684\u4e00\u9875\u3002[keep] \u4e3a\u771f\u7684\u9875\u9762\u4e00\u76f4\u7559\u7740(\u5bf9\u8bdd\u9875\u3001\u4e2a\u4eba\u52a9\u7406\u8fd9\u7c7b\u6839\u9875\u9762\u6765\u56de\u5207)\u3002
 *
 * \u7531\u8c03\u7528\u65b9 remember \u5728\u6362\u9875\u52a8\u6548\u5916\u9762:\u9875\u9762\u6846\u67b6(\u4fa7\u680f\u5e38\u9a7b/\u62bd\u5c49)\u6362\u5f62\u6001\u65f6 [NavSlide] \u4f1a\u91cd\u65b0\u7ec4\u5408,\u72b6\u6001\u4e0d\u80fd\u8ddf\u7740\u4e22\u3002
 */
@Stable
class PageStates internal constructor(
    internal val holder: SaveableStateHolder,
    private val depths: HashMap<String, Int>,
    private val keep: (String) -> Boolean,
) {
    /** \u8fdb\u5165 [key] \u8fd9\u4e00\u9875(\u5c42\u7ea7 [depth]):\u540c\u5c42\u53ca\u66f4\u6df1\u7684\u5176\u4ed6\u9875\u5df2\u51fa\u6808,\u6254\u6389\u5b83\u4eec\u5b58\u7740\u7684\u72b6\u6001\u3002 */
    internal fun enter(key: String, depth: Int) {
        for (gone in stalePages(depths, key, depth, keep)) {
            depths -= gone
            holder.removeState(gone)
        }
        depths[key] = depth
    }

    internal companion object {
        /** \u8fdb\u5165 [key]/[depth] \u65f6\u8be5\u4e22\u6389\u7684\u9875\u9762:\u5c42\u7ea7\u4e0d\u6bd4\u5b83\u6d45\u3001\u4e0d\u662f\u5b83\u81ea\u5df1\u3001\u4e5f\u4e0d\u662f\u5e38\u9a7b\u9875\u3002 */
        fun stalePages(known: Map<String, Int>, key: String, depth: Int, keep: (String) -> Boolean): List<String> =
            known.filter { (k, d) -> k != key && d >= depth && !keep(k) }.keys.toList()

        val DepthsSaver: Saver<HashMap<String, Int>, ArrayList<String>> = Saver(
            save = { m -> ArrayList(m.map { (k, d) -> "$d:$k" }) },
            restore = { list -> HashMap(list.associate { it.substringAfter(':') to it.substringBefore(':').toInt() }) },
        )
    }
}

@Composable
fun rememberPageStates(keep: (String) -> Boolean = { false }): PageStates {
    val holder = rememberSaveableStateHolder()
    val depths = rememberSaveable(saver = PageStates.DepthsSaver) { HashMap() }
    return remember(holder, depths) { PageStates(holder, depths, keep) }
}

/**
 * \u9875\u9762\u5207\u6362\u7684\u6ed1\u52a8\u63a8\u5165\u8fc7\u6e21:[depth] \u53d8\u6df1\u65f6\u65b0\u9875\u4ece\u53f3\u6ed1\u5165\u3001\u65e7\u9875\u5c0f\u5e45\u5de6\u79fb(\u89c6\u5dee),\u53d8\u6d45\u65f6\u53cd\u5411\u3002
 * \u540c\u7ea7\u66ff\u6362\u6309\u63a8\u5165\u5904\u7406;\u7cfb\u7edf\u5173\u4e86\u52a8\u753b([OrbitTheme.reduceMotion])\u65f6\u76f4\u63a5\u66ff\u6362\u3002
 * \u5185\u5bb9\u91cc\u8981\u7528 [targetState] \u7684\u503c(\u52a8\u753b\u671f\u95f4\u65e7\u9875\u8fd8\u5728),\u522b\u8bfb\u5bfc\u822a\u7684\u5b9e\u65f6\u72b6\u6001\u3002
 *
 * \u7ed9\u4e86 [states] \u65f6\u6bcf\u9875\u7684\u754c\u9762\u72b6\u6001\u6309 [pageKey] \u5b58\u8fdb\u53bb(\u89c4\u5219\u89c1 [PageStates]),[pageKey] \u76f8\u540c\u89c6\u4e3a\u540c\u4e00\u9875:
 * \u53ea\u662f\u9875\u9762\u6570\u636e\u53d8\u4e86\u4e0d\u91cd\u6f14\u6362\u9875\u52a8\u6548,\u4e5f\u4e0d\u4f1a\u4e24\u4efd\u540c\u540d\u9875\u540c\u65f6\u5728\u7ec4\u5408\u6811\u91cc\u3002
 */
@Composable
fun <T> NavSlide(
    targetState: T,
    depth: (T) -> Int,
    modifier: Modifier = Modifier,
    states: PageStates? = null,
    pageKey: (T) -> String = { it.toString() },
    content: @Composable AnimatedContentScope.(T) -> Unit,
) {
    val reduce = OrbitTheme.reduceMotion
    if (states != null) {
        val key = pageKey(targetState)
        val level = depth(targetState)
        SideEffect { states.enter(key, level) }
    }
    AnimatedContent(
        targetState = targetState,
        modifier = modifier,
        transitionSpec = {
            if (reduce) {
                fadeIn(snap()) togetherWith fadeOut(snap())
            } else {
                val slide = tween<IntOffset>(NavAnim.MS, easing = NavAnim.EASE)
                if (depth(targetState) >= depth(initialState)) {
                    slideInHorizontally(slide) { it } togetherWith slideOutHorizontally(slide) { -it / NavAnim.PARALLAX }
                } else {
                    slideInHorizontally(slide) { -it / NavAnim.PARALLAX } togetherWith slideOutHorizontally(slide) { it }
                }
            }
        },
        label = "nav-slide",
        contentKey = { if (states != null) pageKey(it) else it },
    ) { page ->
        if (states != null) states.holder.SaveableStateProvider(pageKey(page)) { content(page) }
        else content(page)
    }
}
