package com.orbit.assistant.ui.viewer

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.orbit.assistant.R
import com.orbit.assistant.ui.FindHighlight
import com.orbit.assistant.ui.LocalFindHighlight
import com.orbit.assistant.ui.MarkdownBlock
import com.orbit.assistant.ui.MarkdownDocument
import com.orbit.assistant.ui.components.BarIconButton
import com.orbit.assistant.ui.components.ButtonKind
import com.orbit.assistant.ui.components.ButtonSize
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.PageBackground
import com.orbit.assistant.ui.components.TopBar
import com.orbit.assistant.ui.theme.OrbitColors
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/** \u6587\u672c\u7c7b\u548c Markdown \u6700\u591a\u8bfb\u8fd9\u4e48\u591a\u5b57\u8282,\u518d\u591a\u53ea\u663e\u793a\u524d\u9762\u4e00\u90e8\u5206\u3002 */
private const val TEXT_CAP = 1 shl 20

/** \u56fe\u7247\u89e3\u7801\u7684\u6700\u957f\u8fb9,\u8d85\u8fc7\u5c31\u6309\u6bd4\u4f8b\u7f29\u5c0f,\u514d\u5f97\u5927\u56fe\u5360\u6ee1\u5185\u5b58\u3002 */
private const val IMAGE_MAX_SIDE = 4096

/** \u6bcf\u6bb5\u6587\u672c\u7684\u884c\u6570:\u957f\u6587\u672c\u5206\u6bb5\u653e\u8fdb\u61d2\u52a0\u8f7d\u5217\u8868,\u53ea\u6392\u770b\u5f97\u89c1\u7684\u51e0\u6bb5\u3002 */
private const val LINES_PER_CHUNK = 200

/** \u8df3\u5230\u547d\u4e2d\u5904\u65f6\u4e0a\u9762\u7559\u4e00\u70b9\u7a7a,\u597d\u770b\u89c1\u4e0a\u4e0b\u6587\u3002 */
private val FindTopMargin = 8.dp

private val MonoText = OrbitType.Hint.copy(fontFamily = FontFamily.Monospace)

/** \u8bfb\u8fdb\u6765\u7684\u5185\u5bb9;PDF \u4e0d\u5728\u8fd9\u91cc,\u5b83\u6309\u9875\u73b0\u8bfb\u73b0\u753b\u3002 */
private sealed interface Loaded {
    data class Text(val text: String, val truncated: Boolean) : Loaded
    data class Html(val html: String) : Loaded
    class Picture(val bitmap: Bitmap) : Loaded
}

/**
 * \u6587\u4ef6\u67e5\u770b\u9875:\u9876\u680f\u662f\u8fd4\u56de\u3001\u6587\u4ef6\u540d\u548c\u300c\u5206\u4eab\u300d\u300c\u7528\u5176\u4ed6\u5e94\u7528\u6253\u5f00\u300d;\u4e0b\u9762\u6309 [kind] \u663e\u793a\u5185\u5bb9\u3002
 * \u6587\u672c\u548c Markdown \u8fd8\u80fd\u5728\u9875\u5185\u67e5\u627e\u3001\u4e00\u952e\u590d\u5236\u5168\u6587,\u5165\u53e3\u5728\u9876\u680f\u3002
 * [kind] \u4e3a null(\u8fd9\u91cc\u4e0d\u8ba4\u8bc6\u7684\u7c7b\u578b)\u65f6\u53ea\u8bf4\u4e00\u53e5,\u5e76\u7ed9\u300c\u7528\u5176\u4ed6\u5e94\u7528\u6253\u5f00\u300d\u3002
 */
@Composable
fun FileViewerScreen(uri: Uri, name: String, kind: ViewerKind?, onBack: () -> Unit) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val openElsewhere = { FileViewer.openElsewhere(context, uri, name) }
    val find = remember { FindState() }
    val closeFind = {
        find.close()
        focus.clearFocus()
    }
    // \u67e5\u627e\u5f00\u7740\u65f6,\u8fd4\u56de\u952e\u5148\u6536\u8d77\u67e5\u627e\u6761,\u800c\u4e0d\u662f\u9000\u51fa\u67e5\u770b\u9875
    BackHandler(enabled = find.active, onBack = closeFind)

    // PDF \u8d70\u81ea\u5df1\u7684\u52a0\u8f7d\u5668;\u5176\u4f59\u7c7b\u578b\u5728\u8fd9\u91cc\u8bfb\u597d,\u9876\u680f\u7684\u641c\u7d22\u3001\u590d\u5236\u624d\u77e5\u9053\u6709\u6ca1\u6709\u5185\u5bb9\u53ef\u7528
    val loaded by produceState<Result<Loaded>?>(null, uri, kind) {
        if (kind == null || kind == ViewerKind.Pdf) return@produceState
        value = withContext(Dispatchers.IO) { runCatching { load(context, uri, kind) } }
    }
    val content = loaded?.getOrNull() as? Loaded.Text
    val text = content?.text?.takeIf { it.isNotEmpty() }
    val truncated = content?.truncated == true

    PageBackground {
        Column(Modifier.fillMaxSize().imePadding()) {
            TopBar(name, OrbitIcons.Back, onBack, stringResource(R.string.back), right = {
                if (text != null) {
                    BarIconButton(OrbitIcons.Search, stringResource(R.string.viewer_find), {
                        if (find.active) closeFind() else find.open()
                    })
                    BarIconButton(OrbitIcons.Copy, stringResource(R.string.viewer_copy), { copyText(context, name, text, truncated) })
                }
                BarIconButton(OrbitIcons.Share, stringResource(R.string.share), { FileViewer.share(context, uri, name) })
                BarIconButton(OrbitIcons.External, stringResource(R.string.viewer_open_elsewhere), openElsewhere)
            })
            if (find.active && text != null) {
                ViewerFindBar(find, onQuery = find::updateQuery, onClose = closeFind)
            }
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                val result = loaded
                when (kind) {
                    null -> Failure(stringResource(R.string.viewer_unsupported), openElsewhere, Modifier.testTag("viewer.unsupported"))
                    ViewerKind.Pdf -> PdfView(uri, openElsewhere)
                    else -> when {
                        result == null -> Loading()
                        result.isFailure -> Failure(stringResource(R.string.viewer_read_error), openElsewhere)
                        else -> when (val l = result.getOrThrow()) {
                            is Loaded.Html -> HtmlView(l.html)
                            is Loaded.Picture -> PictureView(l.bitmap)
                            is Loaded.Text -> if (kind == ViewerKind.Markdown) MarkdownView(l, find) else PlainTextView(l, find)
                        }
                    }
                }
            }
        }
    }
}

private fun load(context: Context, uri: Uri, kind: ViewerKind): Loaded = when (kind) {
    ViewerKind.Html -> Loaded.Html(open(context, uri).use { it.readBytes() }.toString(Charsets.UTF_8))
    ViewerKind.Image -> Loaded.Picture(
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > IMAGE_MAX_SIDE) {
                val f = IMAGE_MAX_SIDE.toFloat() / longest
                decoder.setTargetSize((info.size.width * f).roundToInt().coerceAtLeast(1), (info.size.height * f).roundToInt().coerceAtLeast(1))
            }
        },
    )
    else -> {
        // \u591a\u8bfb\u4e00\u4e2a\u5b57\u8282,\u7528\u6765\u5224\u65ad\u662f\u4e0d\u662f\u88ab\u622a\u65ad\u4e86;\u622a\u5728\u591a\u5b57\u8282\u5b57\u7b26\u4e2d\u95f4\u65f6\u89e3\u7801\u4f1a\u6362\u6210\u66ff\u4ee3\u7b26,\u4e0d\u5f71\u54cd\u524d\u9762\u7684\u5185\u5bb9
        val bytes = open(context, uri).use { input ->
            val buf = ByteArray(TEXT_CAP + 1)
            var n = 0
            while (n < buf.size) {
                val r = input.read(buf, n, buf.size - n)
                if (r < 0) break
                n += r
            }
            buf.copyOf(n)
        }
        val truncated = bytes.size > TEXT_CAP
        val text = String(bytes, 0, minOf(bytes.size, TEXT_CAP), Charsets.UTF_8).removePrefix("\uFEFF")
        Loaded.Text(text, truncated)
    }
}

private fun open(context: Context, uri: Uri) =
    context.contentResolver.openInputStream(uri) ?: error("\u6253\u4e0d\u5f00 $uri")

/** \u628a\u6587\u672c\u653e\u8fdb\u526a\u8d34\u677f;\u592a\u957f\u653e\u4e0d\u4e0b\u65f6\u8bf4\u4e00\u58f0,\u522b\u5047\u88c5\u590d\u5236\u6210\u529f;\u6587\u4ef6\u53ea\u8bfb\u5230\u4e00\u90e8\u5206\u65f6\u4e5f\u7167\u5b9e\u8bf4\u3002 */
private fun copyText(context: Context, name: String, text: String, truncated: Boolean) {
    val copied = runCatching {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(name, text))
    }.isSuccess
    val message = when {
        !copied -> R.string.viewer_copy_failed
        truncated -> R.string.viewer_copied_part
        else -> R.string.viewer_copied
    }
    Toast.makeText(context, context.getString(message), Toast.LENGTH_SHORT).show()
}

// ---------- \u67e5\u627e\u6761 ----------

/** \u9875\u5185\u67e5\u627e\u6761:\u8f93\u5165\u540e\u81ea\u52a8\u641c,\u663e\u793a\u7b2c\u51e0\u5904/\u5171\u51e0\u5904,\u4e0a\u4e00\u4e2a\u3001\u4e0b\u4e00\u4e2a\u3001\u5173\u95ed\u3002 */
@Composable
private fun ViewerFindBar(find: FindState, onQuery: (String) -> Unit, onClose: () -> Unit) {
    val c = OrbitTheme.colors
    val focusManager = LocalFocusManager.current
    var text by remember { mutableStateOf(find.query) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(text) {
        delay(200)
        onQuery(text)
    }
    Row(
        Modifier.fillMaxWidth().background(c.surface).padding(horizontal = 8.dp, vertical = 6.dp).testTag("viewer-find"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            Modifier.weight(1f).height(40.dp).background(c.fill, OrbitShapes.Pill).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(OrbitIcons.Search, null, Modifier.size(16.dp), tint = c.ink3)
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) {
                    Text(stringResource(R.string.viewer_find_hint), style = OrbitType.Body, color = c.ink3, maxLines = 1)
                }
                BasicTextField(
                    text, { text = it },
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp).focusRequester(focus).testTag("viewer-find-input"),
                    singleLine = true,
                    textStyle = OrbitType.Body.copy(color = c.ink),
                    cursorBrush = SolidColor(c.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                )
            }
        }
        val count = when {
            find.query.isEmpty() -> ""
            find.count == 0 -> stringResource(R.string.viewer_find_no_matches)
            find.more -> "${find.index + 1}/${find.count}+"
            else -> "${find.index + 1}/${find.count}"
        }
        if (count.isNotEmpty()) {
            Text(
                count, style = OrbitType.Hint, color = c.ink3, maxLines = 1,
                modifier = Modifier.padding(horizontal = 2.dp).testTag("viewer-find-count"),
            )
        }
        FindAction(OrbitIcons.Back, stringResource(R.string.viewer_find_prev), "viewer-find-prev", find::prev)
        FindAction(OrbitIcons.Forward, stringResource(R.string.viewer_find_next), "viewer-find-next", find::next)
        FindAction(OrbitIcons.Close, stringResource(R.string.viewer_find_close), "viewer-find-close", onClose)
    }
}

@Composable
private fun FindAction(icon: ImageVector, label: String, tag: String, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick).testTag(tag),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size(17.dp), tint = OrbitTheme.colors.ink3) }
}

/** \u547d\u4e2d\u5904\u7684\u5e95\u8272:\u5f53\u524d\u90a3\u4e00\u5904\u7528\u5b9e\u8272,\u5176\u4f59\u6de1\u4e00\u70b9\u3002 */
private fun findColors(c: OrbitColors): Pair<Color, Color> =
    c.warnSolid.copy(alpha = if (c.isDark) 0.45f else 0.32f) to c.warnSolid

// ---------- \u5404\u7c7b\u5185\u5bb9 ----------

/**
 * Markdown:\u6309\u5757\u61d2\u52a0\u8f7d(\u5927\u6587\u4ef6\u4e0d\u518d\u4e00\u6b21\u6392\u5b8c),\u7528\u548c\u5bf9\u8bdd\u91cc\u540c\u4e00\u4e2a\u89e3\u6790\u5668\u548c\u5757\u6837\u5f0f\u3002
 * \u67e5\u627e\u65f6\u547d\u4e2d\u5904\u6807\u8272,\u300c\u4e0b\u4e00\u5904\u300d\u6eda\u5230\u547d\u4e2d\u6240\u5728\u7684\u5757\u3002
 */
@Composable
private fun MarkdownView(l: Loaded.Text, find: FindState) {
    val c = OrbitTheme.colors
    val (soft, strong) = findColors(c)
    MarkdownDocument(l.text) { blocks ->
        val finds = remember(blocks, find.query) { findInBlocks(blocks, find.query) }
        LaunchedEffect(finds) { find.report(finds.hits.size, finds.more) }
        val current = finds.hits.getOrNull(find.index)
        val list = rememberLazyListState()
        LaunchedEffect(current, find.active) {
            val hit = current ?: return@LaunchedEffect
            list.scrollToItem(hit.block + if (l.truncated) 1 else 0)
        }
        val highlight = remember(find.query, current, soft, strong) {
            if (find.query.isEmpty()) null
            else FindHighlight(find.query, soft, strong, current?.text, current?.occurrence ?: 0)
        }
        CompositionLocalProvider(LocalFindHighlight provides highlight) {
            LazyColumn(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).testTag("viewer.markdown"),
                state = list,
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (l.truncated) item { TruncatedNote(Modifier.padding(bottom = 4.dp)) }
                itemsIndexed(blocks) { _, block -> MarkdownBlock(block, OrbitType.Body) }
            }
        }
    }
}

/**
 * \u7b49\u5bbd\u3001\u53ef\u9009\u4e2d;\u6309\u884c\u5206\u6bb5\u653e\u8fdb\u61d2\u52a0\u8f7d\u5217\u8868,\u957f\u6587\u4ef6\u4e5f\u53ea\u6392\u770b\u5f97\u89c1\u7684\u90e8\u5206\u3002\u957f\u884c\u81ea\u52a8\u6298\u884c\u3002
 * \u67e5\u627e\u547d\u4e2d\u5904\u6807\u8272;\u8df3\u5230\u67d0\u4e00\u5904\u65f6\u5148\u6eda\u5230\u5b83\u6240\u5728\u7684\u6bb5,\u518d\u6309\u6587\u5b57\u6392\u7248\u7684\u7ed3\u679c\u632a\u5230\u90a3\u4e00\u884c\u3002
 */
@Composable
private fun PlainTextView(l: Loaded.Text, find: FindState) {
    val c = OrbitTheme.colors
    val chunks = remember(l.text) { l.text.lines().chunked(LINES_PER_CHUNK).map { it.joinToString("\n") } }
    val finds = remember(chunks, find.query) { findInChunks(chunks, find.query) }
    LaunchedEffect(finds) { find.report(finds.hits.size, finds.more) }
    val current = finds.hits.getOrNull(find.index)
    val list = rememberLazyListState()
    val layouts = remember { mutableStateMapOf<Int, TextLayoutResult>() }
    // \u6392\u7248\u7ed3\u679c\u53ea\u5728\u67e5\u627e\u65f6\u7528\u6765\u5bf9\u51c6\u547d\u4e2d\u7684\u90a3\u4e00\u884c,\u67e5\u5b8c\u5c31\u653e\u6389,\u522b\u8ba9\u6574\u4efd\u6587\u4ef6\u7684\u6392\u7248\u4e00\u76f4\u7559\u5728\u5185\u5b58\u91cc
    LaunchedEffect(find.active) { if (!find.active) layouts.clear() }
    val density = LocalDensity.current
    val (soft, strong) = findColors(c)
    LaunchedEffect(current, find.active) {
        val hit = current ?: return@LaunchedEffect
        val item = hit.chunk + if (l.truncated) 1 else 0
        list.scrollToItem(item)
        // \u6bb5\u53ef\u80fd\u6bd4\u5c4f\u5e55\u9ad8(\u4e5f\u53ef\u80fd\u5728\u6587\u4ef6\u672b\u5c3e,\u6eda\u4e0d\u5230\u9876):\u7b49\u8fd9\u4e00\u6bb5\u6392\u597d\u7248,\u518d\u6309\u5b83\u5728\u89c6\u53e3\u91cc\u7684\u4f4d\u7f6e\u632a\u5230\u547d\u4e2d\u7684\u90a3\u4e00\u884c
        val layout = withTimeoutOrNull(1_000) { snapshotFlow { layouts[hit.chunk] }.filterNotNull().first() } ?: return@LaunchedEffect
        val box = runCatching { layout.getBoundingBox(hit.range.first) }.getOrNull() ?: return@LaunchedEffect
        val itemTop = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == item }?.offset ?: 0
        list.scrollBy(itemTop + box.top - with(density) { FindTopMargin.toPx() })
    }
    SelectionContainer {
        LazyColumn(
            Modifier.fillMaxSize().testTag("viewer.text"),
            state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        ) {
            if (l.truncated) item { TruncatedNote(Modifier.padding(bottom = 12.dp)) }
            itemsIndexed(chunks) { index, chunk ->
                val focused = current?.takeIf { it.chunk == index }?.range
                val ranges = finds.byChunk[index].orEmpty()
                val shown = remember(chunk, ranges, focused, soft, strong) { chunk.withFind(ranges, focused, soft, strong) }
                Text(shown, style = MonoText, color = c.ink, onTextLayout = { if (find.active) layouts[index] = it })
            }
            item { Box(Modifier.windowInsetsPadding(WindowInsets.navigationBars)) }
        }
    }
}

/** \u7ed9 [ranges] \u6807\u4e0a\u5e95\u8272;[focused] \u90a3\u4e00\u5904\u7528\u6df1\u8272,\u597d\u770b\u51fa\u5f53\u524d\u505c\u5728\u54ea\u513f\u3002 */
private fun String.withFind(ranges: List<IntRange>, focused: IntRange?, soft: Color, strong: Color): AnnotatedString =
    if (ranges.isEmpty()) AnnotatedString(this) else buildAnnotatedString {
        append(this@withFind)
        ranges.forEach { addStyle(SpanStyle(background = if (it == focused) strong else soft), it.first, it.last + 1) }
    }

/** \u7f51\u9875:\u4e00\u4e2a\u65b0\u7684 WebView,\u811a\u672c\u6253\u5f00\u3001\u53ef\u53cc\u6307\u7f29\u653e\u3001\u6309\u5bbd\u89c6\u53e3\u6392\u7248;\u70b9\u94fe\u63a5\u4ea4\u7ed9\u7cfb\u7edf\u5904\u7406\u3002 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun HtmlView(html: String) {
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                setBackgroundColor(android.graphics.Color.WHITE)
                loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
            }
        },
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).testTag("viewer.html"),
        onRelease = { it.destroy() },
    )
}

/** \u56fe\u7247:\u94fa\u6ee1\u53ef\u89c1\u533a\u57df(\u6309\u6bd4\u4f8b),\u53cc\u6307\u7f29\u653e,\u653e\u5927\u540e\u5355\u6307\u62d6\u52a8,\u53cc\u51fb\u653e\u5927\u6216\u8fd8\u539f\u3002 */
@Composable
private fun PictureView(bitmap: Bitmap) {
    val zoom = remember { Zoom() }
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    Image(
        image, null,
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).testTag("viewer.image")
            .pointerInput(zoom) { detectTapGestures(onDoubleTap = { zoom.toggle() }) }
            .zoomable(zoom, panWithOneFinger = true),
        contentScale = ContentScale.Fit,
    )
}

// ---------- PDF ----------

/** \u6253\u5f00\u7684 PDF:\u5404\u9875\u7684\u539f\u59cb\u5c3a\u5bf8\u5148\u8bfb\u597d(\u6392\u7248\u5360\u4f4d\u7528),\u753b\u9875\u65f6\u4e00\u9875\u4e00\u9875\u6765(\u6e32\u67d3\u5668\u540c\u65f6\u53ea\u80fd\u5f00\u4e00\u9875)\u3002 */
private class PdfDoc(private val fd: ParcelFileDescriptor) {
    private val renderer = PdfRenderer(fd)
    private val lock = Mutex()
    val sizes: List<IntSize> = (0 until renderer.pageCount).map { i -> renderer.openPage(i).use { IntSize(it.width, it.height) } }

    suspend fun render(index: Int, widthPx: Int): Bitmap = lock.withLock {
        withContext(Dispatchers.IO) {
            renderer.openPage(index).use { page ->
                val height = (widthPx.toFloat() * page.height / page.width).roundToInt().coerceAtLeast(1)
                Bitmap.createBitmap(widthPx, height, Bitmap.Config.ARGB_8888).also {
                    it.eraseColor(android.graphics.Color.WHITE)
                    page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        }
    }

    /** \u7b49\u624b\u4e0a\u8fd9\u4e00\u9875\u753b\u5b8c\u518d\u5173\u3002 */
    fun close() {
        CoroutineScope(Dispatchers.IO).launch {
            lock.withLock {
                runCatching { renderer.close() }
                runCatching { fd.close() }
            }
        }
    }
}

/** PDF:\u9875\u6309\u5c4f\u5bbd\u4e00\u5217\u6392\u5f00,\u53ea\u753b\u770b\u5f97\u89c1\u7684\u9875(\u6ed1\u8d70\u7684\u9875\u56de\u6536\u4f4d\u56fe);\u53cc\u6307\u7f29\u653e\u6574\u5217;\u5e95\u90e8\u300c3 / 12\u300d\u3002 */
@Composable
private fun PdfView(uri: Uri, openElsewhere: () -> Unit) {
    val context = LocalContext.current
    val doc by produceState<Result<PdfDoc>?>(null, uri) {
        val opened = withContext(Dispatchers.IO) {
            runCatching { PdfDoc(context.contentResolver.openFileDescriptor(uri, "r") ?: error("\u6253\u4e0d\u5f00 $uri")) }
        }
        value = opened
        try { awaitCancellation() } finally { opened.getOrNull()?.close() }
    }
    val d = doc
    when {
        d == null -> Loading()
        d.isFailure -> Failure(stringResource(R.string.viewer_read_error), openElsewhere)
        else -> PdfPages(d.getOrThrow())
    }
}

@Composable
private fun PdfPages(doc: PdfDoc) {
    val c = OrbitTheme.colors
    val list = rememberLazyListState()
    val zoom = remember { Zoom() }
    val current by remember(list) { derivedStateOf { currentPage(list) } }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().testTag("viewer.pdf").zoomable(zoom, panWithOneFinger = false),
            state = list,
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 64.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(doc.sizes) { index, size -> PdfPage(doc, index, size) }
        }
        if (doc.sizes.isNotEmpty()) {
            Text(
                "${current + 1} / ${doc.sizes.size}",
                Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 12.dp)
                    .background(c.ink.copy(alpha = 0.72f), OrbitShapes.Pill).padding(horizontal = 12.dp, vertical = 4.dp),
                style = OrbitType.Label, color = c.bg,
            )
        }
    }
}

/** \u89c6\u53e3\u4e2d\u7ebf\u6240\u5728\u7684\u90a3\u4e00\u9875\u3002 */
private fun currentPage(list: LazyListState): Int {
    val info = list.layoutInfo
    val middle = (info.viewportStartOffset + info.viewportEndOffset) / 2
    return info.visibleItemsInfo.lastOrNull { it.offset <= middle }?.index ?: list.firstVisibleItemIndex
}

@Composable
private fun PdfPage(doc: PdfDoc, index: Int, size: IntSize) {
    val c = OrbitTheme.colors
    BoxWithConstraints(
        Modifier.fillMaxWidth().aspectRatio(size.width.toFloat() / size.height.coerceAtLeast(1))
            .background(Color.White).border(0.5.dp, c.edge),
    ) {
        val widthPx = constraints.maxWidth
        val bitmap by produceState<Bitmap?>(null, doc, index, widthPx) {
            if (widthPx <= 0) return@produceState
            val b = runCatching { doc.render(index, widthPx) }.getOrNull() ?: return@produceState
            value = b
            // \u6ed1\u51fa\u5217\u8868\u6216\u5c3a\u5bf8\u53d8\u4e86:\u5148\u64a4\u4e0b\u518d\u56de\u6536,\u522b\u8ba9\u754c\u9762\u753b\u5230\u5df2\u56de\u6536\u7684\u4f4d\u56fe
            try { awaitCancellation() } finally { value = null; b.recycle() }
        }
        bitmap?.let { b ->
            val image = remember(b) { b.asImageBitmap() }
            Image(image, stringResource(R.string.viewer_page, index + 1), Modifier.fillMaxSize())
        }
    }
}

// ---------- \u7f29\u653e ----------

/** \u7f29\u653e\u548c\u5e73\u79fb\u7684\u72b6\u6001:1 \u5230 5 \u500d,\u5e73\u79fb\u4e0d\u8d85\u51fa\u653e\u5927\u540e\u7684\u8fb9\u3002 */
private class Zoom {
    var scale by mutableFloatStateOf(1f)
    var offset by mutableStateOf(Offset.Zero)

    fun apply(factor: Float, pan: Offset, size: IntSize) {
        scale = (scale * factor).coerceIn(1f, 5f)
        val maxX = (scale - 1f) * size.width / 2f
        val maxY = (scale - 1f) * size.height / 2f
        offset = Offset((offset.x + pan.x).coerceIn(-maxX, maxX), (offset.y + pan.y).coerceIn(-maxY, maxY))
    }

    fun toggle() {
        scale = if (scale > 1f) 1f else 2.5f
        offset = Offset.Zero
    }
}

/**
 * \u53cc\u6307\u7f29\u653e\u3001\u5e73\u79fb;[panWithOneFinger] \u4e3a\u771f\u65f6\u653e\u5927\u540e\u5355\u6307\u4e5f\u80fd\u62d6\u3002
 * \u5728\u4e8b\u4ef6\u7684\u7b2c\u4e00\u8f6e\u91cc\u5148\u62ff\u5230,\u4e24\u6307\u65f6\u6eda\u52a8\u5217\u8868\u5c31\u6536\u4e0d\u5230,\u5355\u6307\u7167\u5e38\u6eda\u3002
 */
private fun Modifier.zoomable(zoom: Zoom, panWithOneFinger: Boolean): Modifier = this
    .pointerInput(zoom) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val fingers = event.changes.count { it.pressed }
                if (fingers >= 2 || (panWithOneFinger && zoom.scale > 1f)) {
                    zoom.apply(event.calculateZoom(), event.calculatePan(), size)
                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            } while (event.changes.any { it.pressed })
        }
    }
    .graphicsLayer {
        scaleX = zoom.scale
        scaleY = zoom.scale
        translationX = zoom.offset.x
        translationY = zoom.offset.y
    }

// ---------- \u72b6\u6001 ----------

@Composable
private fun Loading() {
    Box(Modifier.fillMaxSize().testTag("viewer.loading"), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(28.dp), color = OrbitTheme.colors.accent, strokeWidth = 2.5.dp)
    }
}

@Composable
private fun Failure(message: String, openElsewhere: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, style = OrbitType.Body, color = OrbitTheme.colors.ink2, textAlign = TextAlign.Center)
        OrbitButton(stringResource(R.string.viewer_open_elsewhere), openElsewhere, kind = ButtonKind.Secondary, size = ButtonSize.Medium)
    }
}

@Composable
private fun TruncatedNote(modifier: Modifier = Modifier) {
    Text(stringResource(R.string.viewer_truncated), modifier, style = OrbitType.Caption, color = OrbitTheme.colors.ink3)
}
