package com.orbit.assistant.capsule




import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.ui.components.ButtonKind
import com.orbit.assistant.ui.components.ButtonSize
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.StepItem
import com.orbit.assistant.ui.components.StepState
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitTheme
import kotlinx.coroutines.flow.first

/**
 * \u5e72\u6d3b\u4e2d\u7684\u6b65\u9aa4(\u65e7\u7684\u5728\u4e0a):\u6309\u5185\u5bb9\u9ad8\u3001\u6700\u591a [max] \u9ad8\u3002\u653e\u4e0d\u4e0b\u65f6\u6700\u65b0\u4e00\u6b65\u7559\u5728\u5e95\u4e0b,\u65e7\u7684\u5728\u4e0a\u9762\u622a\u6389\u3001\u9876\u4e0a\u6de1\u51fa,\u5f80\u4e0a\u6eda\u770b\u66f4\u65e9\u7684;
 * \u6765\u4e86\u65b0\u7684\u4e00\u6b65\u65f6,\u672c\u6765\u5c31\u5728\u5e95\u90e8\u624d\u8ddf\u7740\u5f80\u4e0b,\u5f80\u4e0a\u7ffb\u7740\u770b\u65f6\u4e0d\u62fd\u56de\u53bb(\u540c [ThreadList])\u3002
 * [tags] \u548c [steps] \u4e00\u4e00\u5bf9\u5e94:\u90a3\u4e00\u6b65\u5728\u54ea(\u300c\u7f51\u9875\u300d\u300cApp\u300d),\u5199\u6210\u6b65\u9aa4\u524d\u9762\u7684\u5c0f\u6807\u7b7e;\u6ca1\u6709\u4e3a null\u3002
 */
@Composable
internal fun Steps(steps: List<String>, max: Dp, tags: List<String?> = emptyList()) {
    val c = OrbitTheme.colors
    // \u5012\u7740\u6392:\u7b2c 0 \u9879\u662f\u6700\u65b0\u4e00\u6b65,\u8d34\u5728\u5e95\u4e0b
    val state = rememberLazyListState()
    var following by remember { mutableStateOf(true) }
    LaunchedEffect(state) {
        var wasScrolling = false
        snapshotFlow { state.isScrollInProgress to !state.canScrollBackward }.collect { (scrolling, atEnd) ->
            if (scrolling || wasScrolling) following = atEnd
            wasScrolling = scrolling
        }
    }
    LaunchedEffect(steps.size) {
        if (following && !state.isScrollInProgress) state.scrollToItem(0)
    }
    val fade = with(LocalDensity.current) { FadeEdge.toPx() }
    LazyColumn(
        Modifier.testTag("capsule-steps").fillMaxWidth().heightIn(max = max)
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                // \u4e0a\u9762\u8fd8\u6709\u66f4\u65e9\u7684\u6b65\u9aa4:\u9876\u4e0a\u6de1\u51fa
                if (state.canScrollForward) drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, endY = fade), blendMode = BlendMode.DstIn)
            },
        state = state,
        reverseLayout = true,
    ) {
        // \u6309\u4ece\u65e7\u5230\u65b0\u7684\u5e8f\u53f7\u4f5c key:\u5f80\u4e0a\u7ffb\u7740\u770b\u65f6\u6765\u4e86\u65b0\u7684\u4e00\u6b65,\u770b\u7740\u7684\u90a3\u51e0\u6b65\u7559\u5728\u539f\u5904
        items(steps.size, key = { steps.lastIndex - it }) { j ->
            val i = steps.lastIndex - j
            val current = j == 0
            StepItem(if (current) StepState.Current else StepState.Done, first = i == 0, last = current, dotY = 11.dp) {
                Row(verticalAlignment = Alignment.Top) {
                    tags.getOrNull(i)?.let { t ->
                        Text(
                            t, Modifier.padding(top = 3.dp, end = 5.dp).background(c.accentSoft, RoundedCornerShape(6.dp)).padding(horizontal = 5.dp),
                            style = TextStyle(fontSize = 10.5.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium), color = c.accent, maxLines = 1,
                        )
                    }
                    Text(
                        steps[i], Modifier.padding(vertical = 2.dp), style = if (current) Step.copy(fontWeight = FontWeight.Medium) else Step,
                        color = if (current) c.ink else c.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private val FadeEdge = 28.dp

@Composable
internal fun Action(text: String, kind: ButtonKind, onClick: () -> Unit) {
    OrbitButton(text, onClick, Modifier.fillMaxWidth(), kind = kind, size = ButtonSize.Medium)
}

@Composable
internal fun TextLink(text: String, color: Color = OrbitTheme.colors.accent, onClick: () -> Unit) {
    Text(
        text, Modifier.clip(OrbitShapes.Pill).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 6.dp, vertical = 8.dp),
        style = Sub.copy(fontSize = 13.sp), color = color, textAlign = TextAlign.Center,
    )
}

/** \u865a\u62df\u5c4f\u5c0f\u753b\u9762,\u70b9\u4e00\u4e0b\u653e\u5927\u3002 */
@Composable
internal fun MiniScreen(frame: Bitmap, onZoom: () -> Unit) {
    val c = OrbitTheme.colors
    val image = remember(frame) { frame.asImageBitmap() }
    Box(
        Modifier.testTag("capsule-screen").width(ScreenWidth).aspectRatio(ratio(frame)).clip(ScreenShape)
            .border(1.dp, c.glassEdge, ScreenShape).background(c.surface)
            .clickable(role = Role.Image, onClickLabel = CardCopy.SCREEN, onClick = onZoom)
            .semantics { contentDescription = CardCopy.SCREEN },
    ) {
        Image(image, null, Modifier.matchParentSize(), contentScale = ContentScale.Fit)
        Text(
            CardCopy.SCREEN_LABEL, Modifier.align(Alignment.BottomStart).padding(6.dp)
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
            style = TextStyle(fontSize = 10.sp, lineHeight = 14.sp), color = Color.White,
        )
    }
}

/** \u653e\u5927\u7684\u753b\u9762:\u70b9\u4e00\u4e0b\u56de\u5230\u5361\u7247\u3002 */
@Composable
internal fun Zoomed(frame: Bitmap, actions: CardActions) {
    val image = remember(frame) { frame.asImageBitmap() }
    val width = minOf(ZoomWidth, (LocalConfiguration.current.screenWidthDp * 0.72f).dp)
    Box(
        Modifier.testTag("capsule-zoom").width(width).aspectRatio(ratio(frame)).glass(OrbitTheme.colors, CardShape, need = false)
            .clickable(role = Role.Image, onClickLabel = CardCopy.ZOOMED) { actions.zoom(false) }
            .semantics { contentDescription = CardCopy.ZOOMED },
    ) {
        Image(image, null, Modifier.matchParentSize(), contentScale = ContentScale.Fit)
        Text(
            CardCopy.ZOOM_HINT, Modifier.align(Alignment.BottomCenter).padding(10.dp)
                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
            style = Sub, color = Color.White,
        )
    }
}

/** \u753b\u9762\u7684\u5bbd\u9ad8\u6bd4,\u5939\u5728\u5408\u7406\u8303\u56f4\u91cc(\u9632\u6b62\u5f02\u5e38\u5c3a\u5bf8\u6491\u574f\u5361\u7247)\u3002 */
internal fun ratio(b: Bitmap): Float = ratio(b.width, b.height)

internal fun ratio(width: Int, height: Int): Float = if (height <= 0) 0.45f else (width.toFloat() / height).coerceIn(0.3f, 1.8f)
