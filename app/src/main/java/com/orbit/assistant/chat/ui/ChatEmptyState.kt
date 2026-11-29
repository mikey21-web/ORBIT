package com.orbit.assistant.chat.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.orbit.assistant.settings.RecommendedTask
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.components.OrbitLogo
import com.orbit.assistant.i18n.uiLocale
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalTime

/**
 * \u7a7a\u5bf9\u8bdd:\u95ee\u5019 + \u4e00\u53e5\u4ef7\u503c\u4e3b\u5f20 + \u4e00\u5f20\u53ef\u5de6\u53f3\u6ed1\u7684\u63a8\u5e7f\u793a\u4f8b\u5361,\u5e95\u90e8\u8d34\u7740\u8f93\u5165\u6846\u4e24\u6761\u6162\u6162\u53cd\u5411\u6eda\u52a8\u7684\u793a\u4f8b\u3002
 * \u793a\u4f8b\u5e26\u624b\u673a\u4e0a\u5bf9\u5e94 App \u7684\u56fe\u6807;\u70b9\u4e00\u6761\u628a\u5b8c\u6574\u63d0\u793a\u8bcd\u586b\u8fdb\u8f93\u5165\u6846,\u6539\u597d\u4e86\u518d\u53d1\u3002
 */
@Composable
internal fun EmptyState(
    conversation: String?,
    modifier: Modifier = Modifier,
    reduceMotion: Boolean = false,
    onPick: (RecommendedTask) -> Unit,
    onSend: (RecommendedTask) -> Unit = onPick,
) {
    val c = OrbitTheme.colors
    val context = LocalContext.current
    val hour = remember(conversation) { LocalTime.now().hour }
    // \u6bcf\u6b21\u6253\u5f00\u4e00\u4e2a\u7a7a\u5bf9\u8bdd\u6362\u4e00\u79cd\u6392\u6cd5;\u540c\u4e00\u6b21\u91cc\u4e24\u904d\u52a0\u8f7d\u7528\u540c\u4e00\u4e2a,\u987a\u5e8f\u4e0d\u8df3
    val random = remember(conversation) { kotlin.random.Random(System.nanoTime()) }
    val seed = remember(conversation) { random.nextLong() }
    val ideas by produceState<EmptyIdeas?>(null, seed) {
        value = withContext(Dispatchers.IO) { loadEmptyIdeas(context, kotlin.random.Random(seed)) }
    }
    Column(modifier.fillMaxSize()) {
        // \u95ee\u5019\u653e\u5728\u4e0a\u65b9\u7ea6\u4e09\u5206\u4e4b\u4e00\u5904,\u4e0b\u9762\u7d27\u8ddf\u63a8\u5e7f\u5361;\u5269\u4e0b\u7684\u7a7a\u95f4\u7559\u7ed9\u5e95\u90e8\u4e24\u6761\u6eda\u52a8\u793a\u4f8b
        Spacer(Modifier.weight(0.55f))
        Column(Modifier.fillMaxWidth().padding(horizontal = ComposerInset)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OrbitLogo(26.dp, Modifier.border(0.5.dp, c.edge, RoundedCornerShape(8.dp)), corner = 8.dp)
                Text(remember(conversation) { todayLabel() }, style = OrbitType.Caption, color = c.ink3)
            }
            Text(ChatCopy.greeting(hour), Modifier.padding(top = 14.dp), style = EmptyGreeting, color = c.ink)
            Text(ChatCopy.EMPTY_VALUE, Modifier.padding(top = 6.dp), style = EmptyLead, color = c.ink3)
        }
        ideas?.featured?.takeIf { it.isNotEmpty() }?.let { featured ->
            Spacer(Modifier.height(22.dp))
            FeaturedPager(featured, reduceMotion, onSend)
        }
        Spacer(Modifier.weight(1f))
        ideas?.rows?.forEachIndexed { i, row ->
            MarqueeRow(row, reverse = i % 2 == 1, animate = !reduceMotion, onPick = onPick, modifier = Modifier.padding(top = if (i == 0) 0.dp else 8.dp))
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** \u63a8\u5e7f\u793a\u4f8b:\u4e00\u6b21\u4e00\u5f20,\u5de6\u53f3\u6ed1\u6216\u6bcf\u9694\u51e0\u79d2\u81ea\u52a8\u6362\u4e0b\u4e00\u5f20,\u4e0b\u9762\u51e0\u4e2a\u5c0f\u5706\u70b9\u3002 */
@Composable
private fun FeaturedPager(items: List<Idea>, reduceMotion: Boolean, onPick: (RecommendedTask) -> Unit) {
    val c = OrbitTheme.colors
    val pager = rememberPagerState { items.size }
    if (!reduceMotion && items.size > 1) {
        LaunchedEffect(pager.settledPage, pager.isScrollInProgress) {
            if (pager.isScrollInProgress) return@LaunchedEffect
            delay(5_000)
            pager.animateScrollToPage((pager.currentPage + 1) % items.size)
        }
    }
    Column {
        HorizontalPager(
            pager,
            Modifier.fillMaxWidth().testTag("empty-featured"),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = ComposerInset),
            pageSpacing = 8.dp,
        ) { page -> FeaturedCard(items[page], onPick) }
        if (items.size > 1) {
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
            ) {
                repeat(items.size) { i ->
                    val on = i == pager.currentPage
                    Box(Modifier.height(5.dp).width(if (on) 14.dp else 5.dp).clip(CircleShape).background(if (on) c.ink2 else c.hair))
                }
            }
        }
    }
}

@Composable
private fun FeaturedCard(idea: Idea, onPick: (RecommendedTask) -> Unit) {
    val c = OrbitTheme.colors
    // \u6d45\u7070\u5e95\u3001\u4e0d\u63cf\u8fb9,\u548c\u5e95\u90e8\u7684\u793a\u4f8b\u80f6\u56ca\u540c\u4e00\u79cd\u6750\u8d28;\u526f\u6807\u9898\u662f\u4e00\u53e5\u8bf4\u660e,\u70b9\u4e86\u76f4\u63a5\u628a\u5b8c\u6574\u63d0\u793a\u8bcd\u53d1\u51fa\u53bb
    val blurb = idea.blurb ?: idea.task.prompt.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
    Row(
        Modifier.fillMaxWidth().clip(FeaturedShape).background(c.fill)
            .clickable(role = Role.Button) { onPick(idea.task) }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppMark(idea, 40.dp, tile = c.surface)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(idea.task.title, style = OrbitType.BodyStrong, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (blurb.isNotEmpty()) {
                Text(blurb, Modifier.padding(top = 2.dp), style = OrbitType.Caption, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        // \u70b9\u5361\u7247\u76f4\u63a5\u53d1\u51fa\u53bb,\u6240\u4ee5\u53f3\u8fb9\u662f\u53d1\u9001\u7684\u6837\u5b50(\u548c\u8f93\u5165\u6846\u7684\u53d1\u9001\u952e\u540c\u5f62,\u5c0f\u4e00\u53f7),\u4e0d\u662f\u300c\u8fdb\u4e0b\u4e00\u9875\u300d\u7684\u7bad\u5934
        Box(Modifier.padding(start = 8.dp).size(28.dp).clip(CircleShape).background(c.surface), contentAlignment = Alignment.Center) {
            Icon(OrbitIcons.Up, null, Modifier.size(15.dp), tint = c.ink)
        }
    }
}

/** App \u56fe\u6807;\u624b\u673a\u4e0a\u6ca1\u6709\u5bf9\u5e94 App \u65f6\u662f\u6d45\u7070\u5e95\u4e0a\u7684\u7ebf\u6027\u56fe\u6807\u3002 */
@Composable
private fun AppMark(idea: Idea, size: androidx.compose.ui.unit.Dp, tile: Color = OrbitTheme.colors.fill) {
    val c = OrbitTheme.colors
    val shape = RoundedCornerShape(size * 0.26f)
    val app = idea.app
    if (app != null) {
        Image(app, null, Modifier.size(size).clip(shape))
    } else {
        val site = idea.site
        Box(Modifier.size(size).clip(shape).background(tile), contentAlignment = Alignment.Center) {
            // \u7f51\u7ad9\u6807\u5fd7\u662f\u5355\u8272\u7684,\u8ddf\u7740\u5b57\u8272\u8d70,\u6df1\u8272\u6a21\u5f0f\u4e0b\u81ea\u7136\u53d8\u767d
            if (site != null) Icon(painterResource(site), null, Modifier.size(size * 0.58f), tint = c.ink)
            else Icon(idea.fallback, null, Modifier.size(size * 0.5f), tint = c.ink2)
        }
    }
}

private val FeaturedShape = RoundedCornerShape(18.dp)

/** \u95ee\u5019\u4e0a\u9762\u90a3\u884c\u65e5\u671f:\u6309\u754c\u9762\u8bed\u8a00\u7684\u4e60\u60ef\u5199,\u5982\u300c11\u670825\u65e5 \u5468\u4e8c\u300d\u300cTue, Nov 25\u300d\u3002 */
private fun todayLabel(): String {
    val locale = uiLocale()
    val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "MMMdEEE")
    return java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern(pattern, locale))
}

private const val MARQUEE_DP_PER_SECOND = 22f

/**
 * \u4e00\u6761\u6a2a\u7740\u6162\u6162\u6eda\u7684\u793a\u4f8b\u3002\u5185\u5bb9\u6392\u4e24\u904d\u9996\u5c3e\u76f8\u63a5,\u6eda\u8fc7\u4e00\u904d\u7684\u5bbd\u5ea6\u5c31\u56de\u5230\u5f00\u5934,\u770b\u8d77\u6765\u6ca1\u6709\u5c3d\u5934;
 * \u4e24\u5934\u6de1\u51fa\u3002\u5173\u6389\u52a8\u753b\u65f6\u6539\u6210\u53ef\u4ee5\u624b\u52a8\u5de6\u53f3\u6ed1\u7684\u4e00\u6392\u3002
 */
@Composable
private fun MarqueeRow(items: List<Idea>, reverse: Boolean, animate: Boolean, onPick: (RecommendedTask) -> Unit, modifier: Modifier = Modifier) {
    val fade = Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val edge = 28.dp.toPx() / size.width
        drawRect(
            Brush.horizontalGradient(0f to Color.Transparent, edge to Color.Black, 1f - edge to Color.Black, 1f to Color.Transparent),
            blendMode = BlendMode.DstIn,
        )
    }
    val pills: @Composable () -> Unit = { items.forEach { Pill(it, onPick) } }
    if (!animate) {
        Row(
            modifier.fillMaxWidth().then(fade).horizontalScroll(rememberScrollState()).padding(horizontal = ComposerInset),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) { pills() }
        return
    }
    val speed = with(LocalDensity.current) { MARQUEE_DP_PER_SECOND.dp.toPx() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var cycle by remember { mutableIntStateOf(0) }
    var shift by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(cycle) {
        if (cycle == 0) return@LaunchedEffect
        var last = 0L
        while (true) withFrameNanos { now ->
            if (last != 0L) shift = (shift + speed * (now - last) / 1e9f) % cycle
            last = now
        }
    }
    Box(modifier.fillMaxWidth().clipToBounds().then(fade)) {
        Row(
            Modifier.wrapContentWidth(Alignment.Start, unbounded = true).offset {
                // \u5f80\u5de6\u8d70:0 → -cycle;\u5f80\u53f3\u8d70:-cycle → 0\u3002\u4ece\u53f3\u5f80\u5de6\u6392\u7684\u8bed\u8a00\u91cc\u65b9\u5411\u4e00\u8d77\u955c\u50cf
                val x = if (reverse) shift - cycle else -shift
                IntOffset((if (rtl) -x else x).toInt(), 0)
            },
        ) {
            repeat(3) { copy ->
                Row(
                    Modifier.padding(end = 8.dp).then(if (copy == 0) Modifier.onSizeChanged { cycle = it.width } else Modifier),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) { pills() }
            }
        }
    }
}

/** \u6eda\u52a8\u6761\u91cc\u7684\u4e00\u9897:App \u56fe\u6807 + \u4e00\u53e5\u8bdd\u3002 */
@Composable
private fun Pill(idea: Idea, onPick: (RecommendedTask) -> Unit) {
    val c = OrbitTheme.colors
    Row(
        Modifier.height(40.dp).clip(CircleShape).background(c.fill)
            .clickable(role = Role.Button) { onPick(idea.task) }
            .padding(start = 7.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppMark(idea, 26.dp)
        Spacer(Modifier.width(8.dp))
        Text(idea.task.title, style = OrbitType.Hint, color = c.ink, maxLines = 1)
    }
}

// ---------- \u4e00\u95ee\u4e00\u7b54 ----------
