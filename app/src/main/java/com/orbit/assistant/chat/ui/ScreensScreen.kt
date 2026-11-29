package com.orbit.assistant.chat.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.orbit.assistant.R
import com.orbit.assistant.cap.phone.PhoneServices
import com.orbit.assistant.capsule.previewFrames
import com.orbit.assistant.capsule.sameFrame
import com.orbit.assistant.task.ConfirmationNotifier
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.task.TaskCenterState
import com.orbit.assistant.ui.components.EmptyNote
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.PageScaffold
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.ui.theme.OrbitShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withContext

/**
 * \u8fd9\u4e00\u9875\u5217\u7684\u4e00\u4e2a\u4efb\u52a1\u548c\u5b83\u7684\u865a\u62df\u5c4f:[displayId] \u4e3a -1 \u662f\u8fd8\u6ca1\u5efa\u5c4f(\u6392\u961f\u4e2d,\u6216\u8005\u7eaf\u5bf9\u8bdd\u3001\u8fd8\u6ca1\u6253\u5f00\u8fc7 App)\u3002
 * [foreground] \u662f\u90a3\u5757\u5c4f\u6700\u4e0a\u9762\u90a3\u4e2a App \u7684\u663e\u793a\u540d;\u8fd8\u6ca1\u67e5\u5230\u3001\u6216\u624b\u673a\u64cd\u4f5c\u6ca1\u8fde\u7740\u65f6\u4e3a null\u3002[web] \u4e3a true \u65f6\u5728\u7528\u5185\u7f6e\u6d4f\u89c8\u5668\u3002
 * \u5c4f\u53f7\u53ea\u7528\u6765\u6392\u5e8f\u548c\u53d6\u753b\u9762,\u4e0d\u7ed9\u7528\u6237\u770b\u3002
 */
data class ScreenRow(
    val key: String,
    val conversationId: String,
    val goal: String,
    val displayId: Int,
    val state: TaskState,
    val foreground: String? = null,
    val web: Boolean = false,
    /** \u8fd9\u4e2a\u4efb\u52a1\u5230\u6b64\u523b\u505a\u8fc7\u51e0\u4ef6\u4e8b;\u53d8\u4e86\u5c31\u91cd\u67e5\u4e00\u6b21\u6700\u4e0a\u9762\u7684 App\u3002 */
    val acted: Int = 0,
)

/** \u5217\u8868\u7684\u987a\u5e8f:\u5efa\u4e86\u5c4f\u7684\u5728\u524d(\u6309\u5efa\u5c4f\u5148\u540e),\u8fd8\u6ca1\u5efa\u5c4f\u7684\u6392\u5728\u540e\u9762(\u4fdd\u6301\u539f\u6765\u7684\u5148\u540e)\u3002 */
fun orderedScreens(rows: List<ScreenRow>): List<ScreenRow> =
    rows.filter { it.displayId >= 0 }.sortedBy { it.displayId } + rows.filter { it.displayId < 0 }

/**
 * \u4fa7\u680f\u300c\u8fdb\u884c\u4e2d\u300d\u65c1\u8fb9\u8fdb\u6765\u7684\u300c\u540e\u53f0\u5c4f\u300d\u9875:\u6bcf\u4e2a\u5728\u8dd1\u7684\u4efb\u52a1\u4e00\u5f20\u5361,\u5199\u5b83\u5728\u505a\u4ec0\u4e48\u3001\u6b63\u5728\u7528\u54ea\u4e2a App\u3001\u72b6\u6001,\u80fd\u5c55\u5f00\u770b\u5b9e\u65f6\u753b\u9762\u3002
 * \u53ea\u8bfb——\u505c\u4efb\u52a1\u3001\u56de\u5bf9\u8bdd\u8fd8\u662f\u5728\u5bf9\u8bdd\u9875\u548c\u80f6\u56ca\u91cc\u505a;\u70b9\u5361\u7247\u56de\u5230\u4efb\u52a1\u6240\u5728\u7684\u5bf9\u8bdd\u3002
 *
 * \u6570\u636e\u53d6\u81ea\u5404\u4efb\u52a1\u81ea\u5df1\u7684\u6d41(\u72b6\u6001\u3001\u5c4f\u3001\u753b\u9762\u3001\u505a\u8fc7\u7684\u4e8b),\u4e0d\u662f\u670d\u52a1\u5bf9\u5916\u7684\u300c\u663e\u793a\u4e2d\u7684\u4efb\u52a1\u300d\u90a3\u4e00\u4efd:
 * \u5e76\u884c\u65f6\u6ca1\u5728\u663e\u793a\u7684\u90a3\u51e0\u5757\u5c4f\u7167\u6837\u662f\u5b9e\u7684\u3002\u6700\u4e0a\u9762\u7684 App \u53ea\u5728\u4efb\u52a1\u53c8\u505a\u4e86\u4e00\u4ef6\u4e8b\u65f6\u91cd\u67e5,\u4e0d\u8f6e\u8be2\u3002
 */
@Composable
fun ScreensScreen(taskState: TaskCenterState, onBack: () -> Unit, onOpenConversation: (String) -> Unit) {
    val context = LocalContext.current
    val runs by taskState.runs.collectAsState()
    var rows by remember { mutableStateOf<List<ScreenRow>>(emptyList()) }
    LaunchedEffect(runs) {
        val list = runs
        if (list.isEmpty()) {
            rows = emptyList()
            return@LaunchedEffect
        }
        // \u6bcf\u4e2a\u4efb\u52a1\u7684\u72b6\u6001\u3001\u5c4f\u3001\u6d4f\u89c8\u5668\u3001\u505a\u8fc7\u7684\u4e8b\u5404\u6709\u81ea\u5df1\u7684\u6d41:\u5408\u8d77\u6765,\u54ea\u4e00\u4e2a\u53d8\u4e86\u90fd\u8ddf\u7740\u91cd\u6392
        combine(list.map { run ->
            combine(run.state, run.displayId, run.webOpen, run.activities) { s, id, web, acts ->
                ScreenRow(run.key, run.conversationId, run.goal, id, s, web = web, acted = acts.size)
            }
        }) { it.toList() }.collect { rows = it }
    }

    // \u6709\u5c4f\u7684\u4efb\u52a1\u548c\u5b83\u4eec\u505a\u8fc7\u51e0\u4ef6\u4e8b:\u4efb\u4f55\u4e00\u4e2a\u53c8\u505a\u4e86\u4e00\u4ef6\u4e8b,\u624d\u91cd\u95ee\u4e00\u6b21\u5404\u5757\u5c4f\u6700\u4e0a\u9762\u7684 App
    val probe = remember(rows) { rows.filter { it.displayId >= 0 }.map { it.displayId to it.acted } }
    var foreground by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    LaunchedEffect(probe) { foreground = foregroundOf(context, probe.map { it.first }) }

    ScreensContent(
        rows = orderedScreens(rows).map { r -> r.copy(foreground = foreground[r.displayId]) },
        onBack = onBack,
        onOpenConversation = onOpenConversation,
        frames = { key -> runs.firstOrNull { it.key == key }?.frames },
    )
}

/**
 * \u4e0d\u5e26\u72b6\u6001\u7684\u90a3\u4e00\u9875,\u4fbf\u4e8e\u6d4b\u8bd5:[rows] \u5df2\u7ecf\u6392\u597d\u5e8f\u3001\u5df2\u7ecf\u586b\u597d\u6700\u4e0a\u9762\u7684 App\u3002
 * [frames] \u6309\u4efb\u52a1\u7f16\u53f7\u7ed9\u51fa\u90a3\u5757\u5c4f\u7684\u753b\u9762;\u7ed9\u4e86\u624d\u5728\u5c55\u5f00\u65f6\u8ba2\u9605\u3002
 */
@Composable
fun ScreensContent(
    rows: List<ScreenRow>,
    onBack: () -> Unit,
    onOpenConversation: (String) -> Unit,
    frames: (String) -> StateFlow<Bitmap?>? = { null },
) {
    PageScaffold(ScreensCopy.TITLE, onBack) {
        if (rows.isEmpty()) {
            EmptyNote(ScreensCopy.EMPTY)
            return@PageScaffold
        }
        rows.forEach { row -> ScreenCard(row, frames(row.key), onOpenConversation) }
        FooterNote(ScreensCopy.NOTE)
    }
}

/** \u4e00\u4e2a\u4efb\u52a1:\u5728\u505a\u4ec0\u4e48\u3001\u6b63\u5728\u7528\u54ea\u4e2a App\u3001\u72b6\u6001;\u70b9\u8fd9\u4e00\u884c\u56de\u5230\u5b83\u7684\u5bf9\u8bdd,\u70b9\u300c\u770b\u753b\u9762\u300d\u5c55\u5f00\u5b9e\u65f6\u753b\u9762\u3002 */
@Composable
private fun ScreenCard(row: ScreenRow, frames: StateFlow<Bitmap?>?, onOpenConversation: (String) -> Unit) {
    val c = OrbitTheme.colors
    var open by rememberSaveable(row.key) { mutableStateOf(false) }
    GroupCard(Modifier.padding(top = 8.dp)) {
        ListRow(
            OrbitIcons.Screens, row.goal.oneLine(), ScreensCopy.place(row),
            first = true, onClick = { onOpenConversation(row.conversationId) },
        ) { RowValue(ScreensCopy.state(row.state)) }
        if (row.displayId >= 0 || row.web) {
            Text(
                if (open) ScreensCopy.HIDE_PREVIEW else ScreensCopy.PREVIEW,
                Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp)
                    .clickable { open = !open }.testTag("screens-preview-${row.key}"),
                style = OrbitType.Caption, color = c.accent,
            )
            if (open && frames != null) LiveFrame(frames)
        }
    }
}

/**
 * \u8fd9\u5757\u5c4f\u7684\u5b9e\u65f6\u753b\u9762:\u6bcf\u79d2\u6700\u591a 5 \u5f20,\u548c\u4e0a\u4e00\u5f20\u4e00\u6837\u5c31\u4e0d\u6362(\u89c1 [previewFrames])\u3002\u6536\u8d77\u65f6\u4e0d\u8ba2\u9605\u3002
 * \u70b9\u4e00\u4e0b\u653e\u5927\u5230\u6574\u5c4f,\u53ef\u4ee5\u634f\u5408\u7f29\u653e\u3001\u62d6\u52a8——\u5b57\u5c0f\u7684\u754c\u9762\u5728\u8fd9\u4e00\u5c0f\u5757\u91cc\u770b\u4e0d\u6e05\u3002
 */
@Composable
private fun LiveFrame(source: StateFlow<Bitmap?>) {
    val frames = remember(source) { source.filterNotNull().previewFrames(same = ::sameFrame) }
    val frame by frames.collectAsState(initial = null)
    val bmp = frame ?: return
    var zoom by remember { mutableStateOf(false) }
    Image(
        bmp.asImageBitmap(), stringResource(R.string.screens_zoom),
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
            .height(260.dp).clip(OrbitShapes.Tile)
            .clickable { zoom = true }.testTag("screens-zoom"),
        contentScale = ContentScale.Fit,
    )
    if (zoom) FrameZoom(bmp) { zoom = false }
}

/** \u653e\u5927\u7684\u90a3\u5757\u5c4f:\u6574\u5c4f\u3001\u634f\u5408\u7f29\u653e(1–6 \u500d)\u3001\u62d6\u52a8\u770b\u8fb9\u89d2;\u70b9\u5916\u9762\u6216\u6309\u8fd4\u56de\u5173\u6389\u3002 */
@Composable
private fun FrameZoom(frame: Bitmap, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().background(OrbitTheme.colors.bg.copy(alpha = 0.96f)).clickable { onDismiss() }
                .testTag("screens-zoom-dialog"),
            contentAlignment = Alignment.Center,
        ) {
            ZoomableFrame(frame, null, Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(8.dp))
        }
    }
}

@Composable
internal fun ZoomableFrame(frame: Bitmap, description: String?, modifier: Modifier = Modifier) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val state = rememberTransformableState { zoomChange, panChange, _ ->
        scale = (scale * zoomChange).coerceIn(1f, 6f)
        offset = if (scale <= 1f) Offset.Zero else offset + panChange
    }
    Image(
        remember(frame) { frame.asImageBitmap() }, description,
        modifier.transformable(state)
            .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
        contentScale = ContentScale.Fit,
    )
}

/** \u95ee\u5185\u7f6e\u52a9\u624b\u6bcf\u5757\u5c4f\u6700\u4e0a\u9762\u662f\u54ea\u4e2a App,\u518d\u6362\u6210\u663e\u793a\u540d\u3002\u52a9\u624b\u6ca1\u8fde\u7740\u5c31\u90fd\u4e0d\u67e5(\u8fd9\u53ea\u5f71\u54cd\u524d\u666f\u90a3\u4e00\u884c)\u3002 */
private suspend fun foregroundOf(context: Context, ids: List<Int>): Map<Int, String> {
    if (ids.isEmpty()) return emptyMap()
    val hub = runCatching { PhoneServices.of(context).hub }.getOrNull() ?: return emptyMap()
    return withContext(Dispatchers.IO) {
        ids.mapNotNull { id ->
            val pkg = runCatching {
                val shell = hub.shell.value ?: return@runCatching null
                val task = shell.topTaskId(id)
                if (task < 0) null else shell.packageOfTask(task)
            }.getOrNull()
            pkg?.let { id to ConfirmationNotifier.appLabel(context, it) }
        }.toMap()
    }
}

/** \u76ee\u6807\u5728\u5217\u8868\u91cc\u53ea\u5360\u4e00\u884c:\u6362\u884c\u548c\u8fde\u7eed\u7a7a\u767d\u5e76\u6210\u4e00\u4e2a\u7a7a\u683c\u3002 */
private fun String.oneLine(): String = replace(Regex("\\s+"), " ").trim()

/** \u9875\u9762\u4e0a\u7684\u5168\u90e8\u6587\u5b57:\u4e0d\u5199\u5c4f\u53f7\u3001\u50cf\u7d20\u3001\u5bc6\u5ea6\u8fd9\u4e9b\u5f00\u53d1\u7528\u7684\u4e1c\u897f,\u53ea\u8bf4\u4efb\u52a1\u5728\u505a\u4ec0\u4e48\u3001\u5728\u7528\u4ec0\u4e48\u3001\u5230\u54ea\u4e00\u6b65\u4e86\u3002 */
object ScreensCopy {
    val TITLE: String get() = tr(R.string.screens_title)
    val EMPTY: String get() = tr(R.string.screens_empty)
    val NOTE: String get() = tr(R.string.screens_note)
    val PREVIEW: String get() = tr(R.string.screens_preview)
    val HIDE_PREVIEW: String get() = tr(R.string.screens_hide_preview)

    /** \u5361\u7247\u7b2c\u4e8c\u884c:\u6b63\u5728\u7528\u54ea\u4e2a App(\u6216\u6d4f\u89c8\u5668);\u8fd8\u6ca1\u6253\u5f00 App\u3001\u6216\u6682\u65f6\u770b\u4e0d\u5230\u65f6\u5404\u6709\u4e00\u53e5\u3002 */
    fun place(row: ScreenRow): String = when {
        row.web -> tr(R.string.screens_using_browser)
        row.displayId < 0 -> tr(R.string.screens_no_app)
        row.foreground != null -> tr(R.string.screens_using_app, row.foreground)
        else -> tr(R.string.screens_app_unknown)
    }

    fun state(state: TaskState): String = when (state) {
        TaskState.Idle -> tr(R.string.screens_waiting)
        is TaskState.Running -> tr(R.string.task_running)
        // \u53ea\u662f\u7b49\u6761\u4ef6(\u9501\u5c4f\u3001\u52a9\u624b\u91cd\u8fde)\u7684\u4e0d\u7b97\u8981\u4f60\u5904\u7406;\u8981\u4f60\u5728\u624b\u673a\u4e0a\u52a8\u4e00\u4e0b\u624b\u7684\u624d\u7b97
        is TaskState.Held -> if (state.reason.needsYou) tr(R.string.screens_needs_you) else tr(R.string.screens_waiting)
        is TaskState.WaitingTakeover, is TaskState.WaitingInput, is TaskState.WaitingConfirmation -> tr(R.string.screens_needs_you)
        is TaskState.Succeeded -> tr(R.string.task_done)
        is TaskState.Failed -> tr(R.string.task_not_done)
        TaskState.Cancelled -> tr(R.string.task_stopped)
    }
}
