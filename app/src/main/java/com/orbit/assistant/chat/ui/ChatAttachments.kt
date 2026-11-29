package com.orbit.assistant.chat.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import android.app.Activity
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.orbit.assistant.core.chat.GeneratedPhoto
import com.orbit.assistant.ui.components.cardSurface
import com.orbit.assistant.ui.theme.OrbitColors
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.ui.theme.OrbitShapes
import kotlinx.coroutines.launch
import com.orbit.assistant.browser.ui.findActivity
import com.orbit.assistant.settings.ui.models.refresh

/** \u5bf9\u8bdd\u9875\u9644\u4ef6\u7684\u8bf4\u6cd5\u3002 */
object AttachCopy {
    val ADD: String get() = tr(R.string.attach_add)
    val CAMERA: String get() = tr(R.string.attach_camera)
    val ALBUM: String get() = tr(R.string.attach_album)
    val FILES: String get() = tr(R.string.attach_files)
    val RECENT: String get() = tr(R.string.attach_recent)
    val RECENT_PARTIAL: String get() = tr(R.string.attach_recent_partial)
    val ALL: String get() = tr(R.string.attach_all)
    val MORE: String get() = tr(R.string.attach_more)
    val CHANGE: String get() = tr(R.string.attach_change)
    val NO_PHOTOS: String get() = tr(R.string.attach_no_photos)
    val NEED_ACCESS: String get() = tr(R.string.attach_need_access)
    val GRANT: String get() = tr(R.string.attach_grant)
    val GRANT_HINT: String get() = tr(R.string.attach_grant_hint)
    val FULL: String get() = tr(R.string.attach_full, AttachTray.LIMIT)
    val NO_CAMERA: String get() = tr(R.string.attach_no_camera)
    val GONE: String get() = tr(R.string.attach_gone)
    val IMPORTING: String get() = tr(R.string.attach_importing)

    fun remove(name: String) = tr(R.string.attach_remove, name)
    fun overLimit(n: Int) = tr(R.string.attach_over_limit, AttachTray.LIMIT, n)
}

// ---------- \uff0b \u91cc\u8981\u7cfb\u7edf\u754c\u9762\u7684\u6d3b ----------

/**
 * \u300c\uff0b\u300d\u9762\u677f\u91cc\u8981\u7cfb\u7edf\u754c\u9762\u6216\u7167\u7247\u7684\u90a3\u51e0\u4ef6\u6d3b:\u76f8\u673a\u3001\u76f8\u518c\u3001\u6587\u4ef6\u3001\u7167\u7247\u6743\u9650(\u7b2c\u4e00\u6b21\u6253\u5f00\u65f6\u95ee\u4e00\u6b21)\u548c\u6700\u8fd1\u7684\u7167\u7247\u3002
 * \u6311\u5b8c\u3001\u62cd\u5b8c\u7684\u7ed3\u679c\u4ea4\u7ed9 [onPicked];\u6700\u8fd1\u7684\u7167\u7247\u70b9\u4e00\u4e0b\u4ea4\u7ed9 [onToggle],\u6ee1\u4e86(\u8fd4\u56de false)\u65f6 [onFull]\u3002
 */
internal class AttachLaunchers(
    val camera: () -> Unit,
    val album: () -> Unit,
    val files: () -> Unit,
    val deviceFiles: (() -> Unit)?,
    val access: PhotoAccess,
    val recent: List<PendingAttachment>?,
    val grant: () -> Unit,
    val toggle: (PendingAttachment) -> Unit,
)

@Composable
internal fun rememberAttachLaunchers(
    onPicked: (List<String>) -> Unit,
    onToggle: (PendingAttachment) -> Boolean,
    onFull: () -> Unit,
    onDeviceFiles: (() -> Unit)? = null,
): AttachLaunchers {
    val context = LocalContext.current
    var access by remember { mutableStateOf(RecentPhotos.access(context)) }
    var refresh by remember { mutableIntStateOf(0) }
    val recent by produceState<List<PendingAttachment>?>(null, access, refresh) {
        value = if (access == PhotoAccess.None) emptyList() else RecentPhotos.query(context)
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        access = RecentPhotos.access(context)
        refresh++
    }
    // \u56de\u5230 App \u65f6(\u53ef\u80fd\u521a\u5728\u7cfb\u7edf\u8bbe\u7f6e\u91cc\u6539\u8fc7\u7167\u7247\u6743\u9650\u3001\u521a\u62cd\u4e86\u7167)\u91cd\u65b0\u770b\u4e00\u773c;\u9762\u677f\u521a\u6253\u5f00\u90a3\u4e00\u6b21\u4e0a\u9762\u5df2\u7ecf\u5728\u8bfb
    var resumedOnce by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        val now = RecentPhotos.access(context)
        if (now != access) access = now else if (resumedOnce) refresh++
        resumedOnce = true
        onPauseOrDispose { }
    }
    LaunchedEffect(Unit) {
        if (access == PhotoAccess.None && !RecentPhotos.asked(context)) {
            RecentPhotos.markAsked(context)
            permissions.launch(RecentPhotos.permissions())
        }
    }
    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = cameraUri ?: return@rememberLauncherForActivityResult
        cameraUri = null
        if (ok) onPicked(listOf(uri)) else AttachFiles.discardCamera(context, Uri.parse(uri))
    }
    // \u58f0\u660e\u4e86 CAMERA \u6743\u9650\u540e,\u7cfb\u7edf\u76f8\u673a\u8981\u6c42\u5e94\u7528\u5148\u62ff\u5230\u6388\u6743;\u6ca1\u6388\u6743\u65f6 ACTION_IMAGE_CAPTURE \u4f1a\u629b SecurityException
    fun startCamera() {
        val uri = AttachFiles.newCameraUri(context)
        cameraUri = uri.toString()
        try {
            camera.launch(uri)
        } catch (e: ActivityNotFoundException) {
            cameraUri = null
            AttachFiles.discardCamera(context, uri)
            Toast.makeText(context, AttachCopy.NO_CAMERA, Toast.LENGTH_SHORT).show()
        } catch (e: SecurityException) {
            cameraUri = null
            AttachFiles.discardCamera(context, uri)
            Toast.makeText(context, AttachCopy.NO_CAMERA, Toast.LENGTH_SHORT).show()
        }
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCamera()
    }
    val album = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(AttachTray.LIMIT)) { uris ->
        onPicked(uris.map { it.toString() })
    }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        onPicked(uris.map { it.toString() })
    }
    val openAlbum = { album.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    return AttachLaunchers(
        camera = {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera()
            else cameraPermission.launch(Manifest.permission.CAMERA)
        },
        album = openAlbum,
        files = { files.launch(arrayOf("*/*")) },
        deviceFiles = onDeviceFiles,
        access = access,
        recent = recent,
        grant = {
            val activity = context.findActivity()
            val blocked = access == PhotoAccess.None && RecentPhotos.asked(context) && activity != null &&
                RecentPhotos.permissions().none { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }
            RecentPhotos.markAsked(context)
            // \u7528\u6237\u9009\u8fc7\u300c\u4e0d\u518d\u8be2\u95ee\u300d:\u7cfb\u7edf\u4e0d\u4f1a\u518d\u5f39\u7a97,\u53ea\u80fd\u53bb App \u4fe1\u606f\u91cc\u5f00
            if (blocked) context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            else permissions.launch(RecentPhotos.permissions())
        },
        toggle = { if (!onToggle(it)) onFull() },
    )
}

/**
 * \u6700\u8fd1\u7684\u4e00\u5f20\u7167\u7247:\u65b9\u5757\u7f29\u7565\u56fe;\u9009\u4e2d\u65f6\u84dd\u6846\u3001\u6de1\u84dd\u7f69\u3001\u53f3\u4e0a\u89d2\u84dd\u5e95\u5e8f\u53f7,\u6ca1\u9009\u65f6\u53f3\u4e0a\u89d2\u4e00\u4e2a\u7a7a\u5fc3\u5708\u3002
 * \u70b9\u4e00\u4e0b\u4ea4\u7ed9 [onClick](\u9009\u4e0a\u6216\u53d6\u6d88);\u7ed9\u4e86 [onPreview] \u65f6\u957f\u6309\u770b\u5927\u56fe,\u9009\u4e2d\u72b6\u6001\u4e0d\u53d8\u3002
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RecentCell(photo: PendingAttachment, order: Int?, onClick: () -> Unit, onPreview: (() -> Unit)? = null) {
    val c = OrbitTheme.colors
    val thumb = rememberAttachImage(AttachImage.Picked(photo.uri), RECENT_PX)
    val selectLabel = stringResource(if (order != null) R.string.attach_deselect else R.string.attach_select)
    val previewLabel = stringResource(R.string.attach_view_large)
    val press = if (onPreview == null) {
        Modifier.clickable(onClickLabel = selectLabel, onClick = onClick)
    } else {
        Modifier.combinedClickable(onClickLabel = selectLabel, onLongClickLabel = previewLabel, onLongClick = onPreview, onClick = onClick)
    }
    Box(
        Modifier.testTag("recent-photo").aspectRatio(1f).clip(CellShape).background(c.fill)
            .semantics { selected = order != null }
            .then(press),
    ) {
        thumb?.let { Image(it, photo.name, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
        if (order != null) Box(Modifier.matchParentSize().background(c.accent.copy(alpha = 0.12f)).border(2.5.dp, c.accent, CellShape))
        Box(
            Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp)
                .background(if (order != null) c.accent else Color.Black.copy(alpha = 0.18f), CircleShape)
                .border(1.5.dp, if (order != null) c.accent else Color.White, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (order != null) Text("$order", style = BadgeText, color = c.onAccent)
        }
    }
}

/** \u9884\u89c8\u4e00\u5f20\u8fd8\u6ca1\u53d1\u51fa\u7684\u7167\u7247:\u5728 App \u7684\u67e5\u770b\u9875\u770b\u5927\u56fe;\u8bfb\u4e0d\u5230\u65f6\u63d0\u793a\u4e00\u58f0\u3002 */
@Composable
internal fun rememberPhotoPreview(): (PendingAttachment) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember(context, scope) {
        { photo ->
            scope.launch {
                if (!AttachFiles.openPending(context, photo.uri, photo.name)) {
                    Toast.makeText(context, AttachCopy.GONE, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}

// ---------- \u5f85\u53d1 ----------

/** \u8f93\u5165\u6846\u4e0a\u65b9\u4e00\u6392\u5f85\u53d1\u7684\u9644\u4ef6:\u7167\u7247\u662f\u65b9\u5757\u7f29\u7565\u56fe,\u6587\u4ef6\u662f\u5c0f\u5361\u7247(\u7c7b\u578b\u3001\u540d\u5b57\u3001\u5927\u5c0f),\u70b9\u4e00\u4e0b\u9884\u89c8\u6216\u6253\u5f00,\u53f3\u4e0a\u89d2 × \u53bb\u6389\u3002 */
@Composable
internal fun PendingTray(
    items: List<PendingAttachment>,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpen: ((PendingAttachment) -> Unit)? = null,
) {
    val c = OrbitTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Row(
        modifier.fillMaxWidth().testTag("attach-tray").horizontalScroll(rememberScrollState()).padding(start = 4.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        for (a in items) {
            val conversationId = a.workspaceConversationId
            val path = a.workspacePath
            val workspaceImage = if (conversationId != null && path != null) AttachImage.Sent(conversationId, path) else null
            val openModifier = Modifier.clickable(
                role = if (a.photo) Role.Image else Role.Button,
                onClickLabel = stringResource(if (a.photo) R.string.attach_view_large else R.string.chat_open),
            ) {
                if (onOpen != null) {
                    onOpen(a)
                } else {
                    scope.launch {
                        val opened = if (workspaceImage != null) {
                            AttachFiles.openSent(context, workspaceImage.conversationId, workspaceImage.path)
                        } else {
                            AttachFiles.openPending(context, a.uri, a.name)
                        }
                        if (!opened) Toast.makeText(context, AttachCopy.GONE, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            Box {
                if (a.photo) {
                    val thumb = rememberAttachImage(workspaceImage ?: AttachImage.Picked(a.uri), TRAY_PX)
                    Box(Modifier.testTag("tray-photo").size(58.dp).clip(ChipShape).background(c.fill).then(openModifier)) {
                        thumb?.let { Image(it, a.name, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
                    }
                } else {
                    Row(
                        Modifier.testTag("tray-file").height(58.dp).widthIn(max = 200.dp).cardSurface(c, ChipShape)
                            .clip(ChipShape).then(openModifier).padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TypeBadge(a.name, Modifier.size(28.dp, 34.dp), small = true)
                        Column(Modifier.widthIn(max = 130.dp)) {
                            Text(a.name, style = ChipName, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(ChatViewModel.sizeLabel(a.size), style = ChipMeta, color = c.ink3, maxLines = 1)
                        }
                    }
                }
                Box(
                    Modifier.align(Alignment.TopEnd).offset(6.dp, (-6).dp).size(20.dp).clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .clickable(role = Role.Button, onClickLabel = AttachCopy.remove(a.name)) { onRemove(a.uri) }
                        .semantics { contentDescription = AttachCopy.remove(a.name) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(OrbitIcons.Close, null, Modifier.size(12.dp), tint = Color.White)
                }
            }
        }
    }
}

// ---------- \u53d1\u51fa\u53bb\u7684 ----------

/**
 * \u7528\u6237\u6d88\u606f\u91cc\u5e26\u7684\u9644\u4ef6:\u7167\u7247\u6392\u6210\u683c\u5b50(\u89c1 [PhotoGrid];1 \u5f20\u4fdd\u6301\u6bd4\u4f8b,2 \u5f20\u5e76\u6392,3 \u5f20\u8d77\u4e09\u5217),\u6587\u4ef6\u662f\u5361\u7247(\u7c7b\u578b\u3001\u540d\u5b57\u3001\u5927\u5c0f);
 * \u70b9\u7167\u7247\u6216\u5361\u7247\u4ea4\u7ed9 [onOpen](\u5728 App \u91cc\u7684\u67e5\u770b\u9875\u6253\u5f00)\u3002\u6700\u5bbd [maxWidth]\u3002
 */
@Composable
internal fun SentAttachments(parsed: AttachmentMessage.Parsed, conversationId: String?, maxWidth: Dp, onOpen: (AttachmentMessage.Item) -> Unit) {
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (parsed.photos.isNotEmpty()) SentPhotos(parsed.photos, conversationId, maxWidth, onOpen)
        for (f in parsed.files) SentFileCard(f, maxWidth) { onOpen(f) }
    }
}

/** \u56de\u7b54\u91cc\u6a21\u578b\u4ea7\u51fa\u7684 `/workspace/...` \u5f15\u7528:\u7167\u7247\u6392\u683c\u5b50\u3001\u6587\u4ef6\u753b\u5361\u7247,\u548c\u56de\u7b54\u4e00\u8d77\u5de6\u5bf9\u9f50\u3002 */
@Composable
internal fun OutputRefs(answer: String, conversationId: String?, onOpen: (AttachmentMessage.Item) -> Unit) {
    val parsed = remember(answer) { outputRefsParsed(answer) }
    if (!parsed.hasAttachments) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (parsed.photos.isNotEmpty()) SentPhotos(parsed.photos, conversationId, OutputRefMaxWidth, onOpen)
        for (f in parsed.files) SentFileCard(f, OutputRefMaxWidth) { onOpen(f) }
    }
}

private val OutputRefMaxWidth = 320.dp

@Composable
private fun SentPhotos(photos: List<AttachmentMessage.Item>, conversationId: String?, maxWidth: Dp, onOpen: (AttachmentMessage.Item) -> Unit) {
    val c = OrbitTheme.colors
    val cols = PhotoGrid.columns(photos.size)
    if (cols == 1) {
        val p = photos.single()
        val thumb = conversationId?.let { rememberAttachImage(AttachImage.Sent(it, p.path), SINGLE_PX) }
        val ratio = thumb?.let { (it.width.toFloat() / it.height.coerceAtLeast(1)).coerceIn(0.56f, 1.8f) } ?: 0.75f
        Box(
            Modifier.testTag("sent-photo").width(minOf(SingleWidth, maxWidth)).aspectRatio(ratio).clip(GridPhotoShape).background(c.fill)
                .clickable(role = Role.Image, onClickLabel = stringResource(R.string.attach_view_large)) { onOpen(p) },
        ) {
            thumb?.let { Image(it, p.name, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
        }
        return
    }
    val gap = 4.dp
    val cell = minOf(if (cols == 2) 118.dp else 96.dp, (maxWidth - gap * (cols - 1)) / cols)
    val px = with(LocalDensity.current) { cell.roundToPx() }.coerceAtLeast(64)
    Column(Modifier.clip(GridPhotoShape), verticalArrangement = Arrangement.spacedBy(gap)) {
        photos.chunked(cols).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEach { p ->
                    val thumb = conversationId?.let { rememberAttachImage(AttachImage.Sent(it, p.path), px) }
                    Box(
                        Modifier.testTag("sent-photo").size(cell).background(c.fill)
                            .clickable(role = Role.Image, onClickLabel = stringResource(R.string.attach_view_large)) { onOpen(p) },
                    ) {
                        thumb?.let { Image(it, p.name, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
                    }
                }
            }
        }
    }
}

/**
 * Orbit \u751f\u6210\u7684\u7167\u7247:\u548c\u7528\u6237\u9644\u4ef6\u4e00\u6837\u7684\u683c\u5b50(1 \u5f20\u4e00\u5927\u5f20,2 \u5f20\u5e76\u6392,3 \u5f20\u8d77\u4e09\u5217),\u70b9\u5f00\u5728 App \u7684\u67e5\u770b\u9875\u770b\u3002
 * \u8def\u5f84\u6765\u81ea\u5de5\u5177\u7ed3\u679c,\u4e0d\u89e3\u6790\u56de\u7b54\u6587\u5b57;conversationId \u4e3a null(\u65e7\u8bb0\u5f55\u6ca1\u6709\u5bf9\u8bdd)\u65f6\u4e0d\u89e3\u7801\u3002
 */
@Composable
internal fun GeneratedPhotos(photos: List<GeneratedPhoto>, conversationId: String?, maxWidth: Dp) {
    if (conversationId == null || photos.isEmpty()) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val c = OrbitTheme.colors
    val cols = PhotoGrid.columns(photos.size)
    val gap = 4.dp
    val cell = minOf(if (cols == 1) SingleWidth else if (cols == 2) 118.dp else 96.dp, maxWidth)
    val px = with(LocalDensity.current) { cell.roundToPx() }.coerceAtLeast(64)
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(gap)) {
        photos.chunked(cols).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEach { p ->
                    val thumb = rememberAttachImage(AttachImage.Sent(conversationId, p.path), px)
                    Box(
                        Modifier.testTag("generated-photo").size(cell).clip(GridPhotoShape).background(c.fill)
                            .clickable(role = Role.Image, onClickLabel = stringResource(R.string.attach_view_large)) {
                                scope.launch {
                                    if (!AttachFiles.openSent(context, conversationId, p.path)) {
                                        Toast.makeText(context, AttachCopy.GONE, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                    ) {
                        thumb?.let { Image(it, p.path.substringAfterLast('/'), Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SentFileCard(f: AttachmentMessage.Item, maxWidth: Dp, onClick: () -> Unit) {    val c = OrbitTheme.colors
    Row(
        Modifier.testTag("sent-file").widthIn(min = minOf(220.dp, maxWidth), max = maxWidth).cardSurface(c, FileCardShape).clip(FileCardShape)
            .clickable(onClickLabel = stringResource(R.string.chat_open), role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TypeBadge(f.name, Modifier.size(38.dp, 44.dp), small = false)
        Column(Modifier.weight(1f, fill = false)) {
            Text(f.name, style = FileCardName, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(f.size, style = ChipMeta, color = c.ink3, maxLines = 1)
        }
    }
}

/** \u6587\u4ef6\u7c7b\u578b\u89d2\u6807:\u6309\u6269\u5c55\u540d\u914d\u8272,\u4e0a\u9762\u5199\u6269\u5c55\u540d\u3002 */
@Composable
private fun TypeBadge(name: String, modifier: Modifier, small: Boolean) {
    val shape = RoundedCornerShape(if (small) OrbitRadius.Micro else OrbitRadius.Tile)
    Box(modifier.background(badgeColor(FileBadge.kind(name), OrbitTheme.colors), shape), contentAlignment = Alignment.Center) {
        Text(FileBadge.text(name), style = if (small) BadgeSmall else BadgeLarge, color = Color.White, maxLines = 1)
    }
}

private fun badgeColor(kind: FileBadge.Kind, c: OrbitColors): Color = when (kind) {
    FileBadge.Kind.Pdf -> c.bad
    FileBadge.Kind.Sheet -> c.ok
    FileBadge.Kind.Doc -> c.accent
    FileBadge.Kind.Slides -> c.warnSolid
    FileBadge.Kind.Archive, FileBadge.Kind.Other -> NeutralBadge
}

/** \u7f29\u7565\u56fe\u89e3\u5230\u8fd9\u4e48\u5927(\u50cf\u7d20):\u9762\u677f\u683c\u5b50\u3001\u5f85\u53d1\u7684\u5c0f\u65b9\u5757\u3001\u5355\u5f20\u5927\u56fe\u3002 */
private const val RECENT_PX = 256
private const val TRAY_PX = 180
private const val SINGLE_PX = 640

private val SingleWidth = 200.dp
private val NeutralBadge = Color(0xFF8E8E93)
private val CellShape = RoundedCornerShape(OrbitRadius.BubbleTail)
private val ChipShape = OrbitShapes.Chip
private val GridPhotoShape = OrbitShapes.Button
private val FileCardShape = OrbitShapes.Button
private val BadgeText = OrbitType.Hint.copy(fontWeight = FontWeight.SemiBold)
private val BadgeSmall = OrbitType.Micro.copy(fontWeight = FontWeight.Bold)
private val BadgeLarge = OrbitType.Micro.copy(fontWeight = FontWeight.Bold)
private val ChipName = OrbitType.Hint.copy(fontWeight = FontWeight.Medium)
private val ChipMeta = OrbitType.Micro
private val FileCardName = OrbitType.Body.copy(fontWeight = FontWeight.Medium)
