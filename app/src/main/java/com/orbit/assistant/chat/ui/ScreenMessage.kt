package com.orbit.assistant.chat.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.core.agent.QuoteMessage
import com.orbit.assistant.core.agent.AttachedPage
import com.orbit.assistant.core.screen.user.UserScreen
import com.orbit.assistant.core.screen.user.UserScreenMessage
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.ui.theme.OrbitShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** \u7528\u6237\u53d1\u6765\u7684\u5c4f\u5e55\u5728\u754c\u9762\u4e0a\u7684\u8bf4\u6cd5(\u5bf9\u8bdd\u9875\u3001\u5361\u7247\u3001\u622a\u5c4f\u6309\u94ae\u5171\u7528)\u3002 */
object ScreenCopy {
    val TAG: String get() = tr(R.string.screen_tag)
    val BLOCKED: String get() = tr(R.string.screen_blocked)
    val CAMERA: String get() = tr(R.string.screen_camera)
    val REMOVE: String get() = tr(R.string.screen_remove)
    val SEND_SCREEN: String get() = tr(R.string.screen_send)

    private val CLOCK = DateTimeFormatter.ofPattern("HH:mm")

    fun clock(at: Long, zone: ZoneId = ZoneId.systemDefault()): String = CLOCK.format(Instant.ofEpochMilli(at).atZone(zone))

    /** \u622a\u56fe\u4e0b\u9762\u90a3\u4e00\u884c:\u300c\u4f60\u6b64\u523b\u7684\u5c4f\u5e55 · \u8bbe\u7f6e · 19:42\u300d\u3002 */
    fun tag(screen: UserScreen): String = "$TAG · ${screen.app} · ${clock(screen.takenAt)}"

    /** \u9644\u4ef6\u6761\u4e0a\u7684\u7b2c\u4e8c\u884c:\u300c\u8bbe\u7f6e · 19:42\u300d\u3002 */
    fun detail(screen: UserScreen): String = "${screen.app} · ${clock(screen.takenAt)}"

    /**
     * \u7528\u8fd9\u53e5\u8bdd\u79f0\u547c\u5bf9\u8bdd\u3001\u5199\u5728\u5217\u8868\u91cc:\u9644\u8a00;\u53ea\u53d1\u4e86\u5c4f\u5e55\u65f6\u662f\u300c\u4f60\u6b64\u523b\u7684\u5c4f\u5e55\u300d\u3002\u5f15\u7528\u7684\u90a3\u51e0\u884c([QuoteMessage])\u548c\u7f51\u9875\u8bf4\u660e([AttachedPage])\u4e0d\u7b97\u3002
     * \u4e0d\u5e26\u5c4f\u5e55\u7684\u539f\u6837\u8fd4\u56de\u3002
     */
    fun plain(raw: String): String {
        val text = QuoteMessage.words(AttachedPage.words(raw))
        val p = UserScreenMessage.parse(text)
        return if (!p.hasScreen) text else p.words.ifEmpty { TAG }
    }
}

/** \u754c\u9762\u4e0a\u8981\u753b\u7684\u4e00\u5c4f:\u8bf4\u660e\u548c\u7f29\u7565\u56fe(\u8bfb\u4e0d\u5230\u56fe\u65f6\u4e3a null)\u3002 */
class ShownScreen(val screen: UserScreen, val thumb: ImageBitmap?)

/** \u6309\u5bf9\u8bdd\u548c\u7f16\u53f7\u8bfb\u4e00\u5c4f;\u8bfb\u4e0d\u5230\u4e3a null\u3002\u754c\u9762\u6d4b\u8bd5\u6362\u6210\u5047\u7684\u3002 */
fun interface ScreenShots {
    suspend fun load(conversationId: String, id: String): ShownScreen?
}

/** \u7ed9\u4e86\u5c31\u7528\u5b83\u8bfb\u5c4f\u5e55(\u6d4b\u8bd5);\u6ca1\u7ed9\u65f6\u8bfb App \u91cc\u5b58\u4e0b\u7684\u90a3\u4efd\u3002 */
val LocalScreenShots = staticCompositionLocalOf<ScreenShots?> { null }

/** App \u91cc\u5b58\u4e0b\u7684\u5c4f\u5e55:\u8bf4\u660e\u4ece\u5bf9\u8bdd\u7684\u5de5\u4f5c\u533a\u8bfb,\u7f29\u7565\u56fe\u6309\u8981\u7684\u5bbd\u5ea6\u7f29\u5c0f\u540e\u89e3\u7801,\u89e3\u8fc7\u7684\u8bb0\u7740\u3002 */
private class StoredScreenShots(private val context: Context) : ScreenShots {
    override suspend fun load(conversationId: String, id: String): ShownScreen? = withContext(Dispatchers.IO) {
        val key = "$conversationId/$id"
        cache.get(key)?.let { return@withContext it }
        val files = (context.applicationContext as OrbitApp).userScreens
        val screen = files.screen(conversationId, id) ?: return@withContext null
        val thumb = if (screen.blocked) null else files.image(conversationId, id)?.let(::screenThumbnail)
        ShownScreen(screen, thumb).also { cache.put(key, it) }
    }

    companion object {
        val cache = LruCache<String, ShownScreen>(24)
    }
}

/** \u7f29\u7565\u56fe\u89e3\u5230\u8fd9\u4e48\u5bbd(\u50cf\u7d20)\u5c31\u591f:\u5bf9\u8bdd\u9875\u91cc\u6700\u5bbd 110dp\u3002 */
private const val THUMB_PX = 360

/** \u622a\u56fe\u89e3\u6210\u7f29\u7565\u56fe(\u6309 [THUMB_PX] \u7f29\u5c0f\u7740\u89e3,\u4e0d\u89e3\u6574\u5f20);\u89e3\u4e0d\u5f00\u4e3a null\u3002\u5728\u540e\u53f0\u7ebf\u7a0b\u8c03\u3002 */
fun screenThumbnail(bytes: ByteArray): ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= THUMB_PX) sample *= 2
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}.getOrNull()

/** \u8bfb\u4e00\u5c4f(\u5728\u540e\u53f0);\u8fd8\u6ca1\u8bfb\u5230\u3001\u8bfb\u4e0d\u5230\u65f6\u4e3a null\u3002 */
@Composable
fun rememberShownScreen(conversationId: String?, id: String): ShownScreen? {
    val context = LocalContext.current
    val shots = LocalScreenShots.current ?: StoredScreenShots(context)
    val shown by produceState<ShownScreen?>(null, conversationId, id) {
        value = conversationId?.let { runCatching { shots.load(it, id) }.getOrNull() }
    }
    return shown
}

/**
 * \u7528\u6237\u7684\u4e00\u53e5\u8bdd:\u5e26\u7740\u5c4f\u5e55\u65f6\u662f\u622a\u56fe\u7f29\u7565\u56fe([thumbWidth] \u5bbd)\u548c\u4e0b\u9762\u4e00\u884c\u300c\u4f60\u6b64\u523b\u7684\u5c4f\u5e55 · App · \u65f6\u523b\u300d,\u9644\u8a00\u5728\u4e0b\u9762\u53e6\u8d77\u4e00\u4e2a\u6c14\u6ce1([bubble]);
 * \u4e0d\u8ba9\u622a\u56fe\u7684\u9875\u9762\u662f\u4e00\u884c\u300c\u6ca1\u622a\u5230\u300d;\u622a\u56fe\u5df2\u7ecf\u4e0d\u5728\u65f6\u53ea\u6709\u90a3\u4e00\u884c\u5b57\u3002\u4e0d\u5e26\u5c4f\u5e55\u65f6\u5c31\u662f [bubble]\u3002
 */
@Composable
fun UserMessage(conversationId: String?, raw: String, thumbWidth: Dp, modifier: Modifier = Modifier, bubble: @Composable (String) -> Unit) {
    // \u5728\u6d4f\u89c8\u5668\u9875\u4e0a\u5bf9\u7740\u4e00\u9875\u95ee\u7684:\u9875\u9762\u8bf4\u660e\u90a3\u51e0\u884c\u4e0d\u663e\u793a(\u5bf9\u8bdd\u9875\u5728\u4e0a\u9762\u53e6\u753b\u300c\u7f51\u9875 · \u7f51\u7ad9\u300d);\u53ea\u5e26\u7740\u9009\u4e2d\u7684\u5b57\u65f6\u663e\u793a\u90a3\u6bb5\u5b57
    val text = AttachedPage.parse(raw).let { pg -> pg.words.ifEmpty { pg.page?.selection?.let { "“$it”" }.orEmpty() } }
    val p = UserScreenMessage.parse(text)
    if (!p.hasScreen) {
        bubble(text)
        return
    }
    Column(modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        p.screens.forEach { id -> ScreenItem(rememberShownScreen(conversationId, id), thumbWidth) }
        if (p.words.isNotEmpty()) bubble(p.words)
    }
}

private val ThumbShape = OrbitShapes.Tile
private val TagText = OrbitType.Micro

/** \u4e00\u5c4f:\u7f29\u7565\u56fe\u548c\u4e0b\u9762\u90a3\u4e00\u884c;\u8fd8\u6ca1\u8bfb\u5230\u65f6\u5148\u5360\u7740\u4f4d\u7f6e\u3002 */
@Composable
private fun ScreenItem(shown: ShownScreen?, width: Dp) {
    val c = OrbitTheme.colors
    val screen = shown?.screen
    if (screen?.blocked == true) {
        Row(
            Modifier.testTag("screen-blocked").background(c.ink.copy(alpha = 0.05f), ThumbShape).padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(OrbitIcons.Lock, null, Modifier.size(15.dp), tint = c.ink2)
            Text(ScreenCopy.BLOCKED, style = OrbitType.Hint, color = c.ink2)
        }
        return
    }
    val tag = screen?.let(ScreenCopy::tag) ?: ScreenCopy.TAG
    Column(Modifier.semantics(mergeDescendants = true) { contentDescription = tag }, horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ScreenThumb(shown?.thumb, width, Modifier.testTag("screen-thumb"))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(OrbitIcons.Phone, null, Modifier.size(13.dp), tint = c.ink3)
            Text(tag, Modifier.testTag("screen-tag"), style = TagText, color = c.ink3)
        }
    }
}

/** \u622a\u56fe\u7f29\u7565\u56fe:\u6309\u56fe\u7684\u5bbd\u9ad8\u6bd4,\u5706\u89d2\u7ec6\u8fb9;\u6ca1\u6709\u56fe\u65f6\u662f\u540c\u6837\u5927\u5c0f\u7684\u4e00\u5757\u6de1\u7070\u3002 */
@Composable
fun ScreenThumb(thumb: ImageBitmap?, width: Dp, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    val ratio = thumb?.let { (it.width.toFloat() / it.height.coerceAtLeast(1)).coerceIn(0.3f, 1.8f) } ?: DEFAULT_RATIO
    Box(modifier.width(width).aspectRatio(ratio).clip(ThumbShape).border(1.dp, c.glassEdge, ThumbShape).background(c.ink.copy(alpha = 0.05f))) {
        thumb?.let { Image(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
    }
}

/** \u8fd8\u6ca1\u8bfb\u5230\u56fe\u65f6\u6309\u5e38\u89c1\u624b\u673a\u5c4f\u7684\u5bbd\u9ad8\u6bd4\u5360\u4f4d\u3002 */
private const val DEFAULT_RATIO = 0.46f
