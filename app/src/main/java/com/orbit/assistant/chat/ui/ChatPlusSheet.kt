package com.orbit.assistant.chat.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.Icon
import androidx.compose.ui.platform.testTag
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.R
import com.orbit.assistant.core.learn.knowledge.FrontMatter
import com.orbit.assistant.core.learn.skills.SkillStatus
import com.orbit.assistant.settings.RecommendedTask
import com.orbit.assistant.ui.components.ButtonKind
import com.orbit.assistant.ui.components.ButtonSize
import com.orbit.assistant.ui.components.DirectionalIcon
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.OrbitCard
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.PlainListTheme
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.orbit.assistant.ui.Route

/** \u6280\u80fd\u5217\u8868\u91cc\u7684\u4e00\u9879:\u754c\u9762\u7528 SKILL.md \u5934\u90e8\u5199\u7684\u663e\u793a\u540d\u548c\u8bf4\u660e\u3002 */
internal data class PlusSkill(val name: String, val display: String, val description: String)

/** \u300c\uff0b\u300d\u9762\u677f\u91cc\u6b63\u5728\u770b\u7684\u90a3\u4e00\u9875\u3002 */
private enum class PlusView { Main, Photos, Skills, Tasks }

/** \u5f39\u7a97\u9876\u90e8\u628a\u624b\u5360\u7684\u9ad8\u5ea6;\u6574\u5c4f\u7684 82% \u91cc\u8981\u628a\u5b83\u6263\u6389\u3002 */
private val PlusHandleHeight = 22.dp
private val PlusInset = 12.dp

/** \u526a\u8d34\u677f\u91cc\u7684\u6587\u5b57;\u6ca1\u6709\u3001\u6216\u8005\u53ea\u6709\u975e\u6587\u5b57\u5185\u5bb9\u65f6\u4e3a null\u3002 */
internal fun readClipboardText(context: Context): String? {
    val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()
}

/**
 * \u300c\uff0b\u300d\u6253\u5f00\u7684\u529f\u80fd\u9762\u677f:\u4ece\u5e95\u90e8\u5347\u8d77,\u5148\u5360\u534a\u5c4f;\u5f80\u4e0a\u62d6(\u6216\u6eda)\u5230 82%,\u5f80\u4e0b\u62d6\u3001\u70b9\u906e\u7f69\u6216\u8fd4\u56de\u5173\u6389\u3002
 * \u5206\u4e09\u5c42:\u6700\u4e0a\u9762\u4e00\u6392\u56db\u4e2a\u6309\u94ae\u548c\u6700\u8fd1\u7167\u7247,\u5f80\u8fd9\u6761\u6d88\u606f\u91cc\u653e\u4e1c\u897f;\u4e2d\u95f4\u4e24\u5f20\u5927\u5361\u7247(\u6559 Orbit\u3001\u6280\u80fd)\u51b3\u5b9a\u8fd9\u4e00\u8f6e\u600e\u4e48\u505a;
 * \u6700\u4e0b\u9762\u300c\u5e38\u7528\u300d\u4e00\u884c,\u8fdb\u53bb\u662f\u5e38\u7528\u8bf4\u6cd5\u3001\u5df2\u5b58\u6e05\u5355\u548c\u6d41\u7a0b\u3002\u76f8\u518c\u3001\u6280\u80fd\u3001\u5e38\u7528\u5728\u9762\u677f\u91cc\u7ffb\u5230\u4e8c\u7ea7\u9875\u3002
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatPlusSheet(
    selected: List<PendingAttachment>,
    onDismiss: () -> Unit,
    onPicked: (List<String>) -> Unit,
    onToggle: (PendingAttachment) -> Boolean,
    onFull: () -> Unit,
    onDeviceFiles: (() -> Unit)?,
    onPaste: () -> Unit,
    /** \u53ea\u6709\u7a7a\u7740\u7684\u65f6\u5019\u624d\u80fd\u5f00\u59cb\u793a\u8303;\u4efb\u52a1\u5728\u8dd1\u65f6\u4e3a null,\u8fd9\u4e00\u884c\u4e0d\u51fa\u73b0\u3002 */
    onTeach: (() -> Unit)?,
    onChecklists: () -> Unit,
    onWorkflows: () -> Unit,
    tasks: List<RecommendedTask>,
    onPickTask: (RecommendedTask) -> Unit,
    onPickSkill: (PlusSkill) -> Unit,
) {
    val context = LocalContext.current
    val attach = rememberAttachLaunchers(onPicked, onToggle, onFull, onDeviceFiles)
    var view by remember { mutableStateOf(PlusView.Main) }
    // \u6280\u80fd\u8981\u8bfb\u76d8;\u771f\u5230\u300c\u6280\u80fd\u300d\u90a3\u4e00\u9875\u624d\u8bfb,\u9762\u677f\u5f00\u5408\u4e0d\u989d\u5916\u8bfb
    val skills by produceState<List<PlusSkill>?>(null, view) {
        if (view == PlusView.Skills && value == null) {
            value = withContext(Dispatchers.IO) { loadSkills(context) }
        }
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    // \u548c\u8bbe\u7f6e\u9875\u4e00\u6837\u7684\u7b80\u7ea6\u5217\u8868\u914d\u8272:\u6d45\u7070\u5e95\u4e0a\u653e\u767d\u5757,\u4e0d\u63cf\u8fb9
    PlainListTheme {
    val c = OrbitTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.bg,
        shape = OrbitShapes.SheetTop,
        dragHandle = { PlusHandle() },
        scrimColor = Color.Black.copy(alpha = 0.28f),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // \u534a\u5c4f→\u5c55\u5f00\u5230\u6574\u5c4f\u7684 82%:\u628a\u624b\u52a0\u4e0a\u5185\u5bb9\u6b63\u597d\u8fd9\u4e48\u9ad8
            val body = (maxHeight * 0.82f - PlusHandleHeight).coerceAtLeast(0.dp)
            Column(Modifier.fillMaxWidth().height(body)) {
                when (view) {
                    PlusView.Main -> Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = PlusInset, vertical = 4.dp),
                    ) {
                        // \u7b2c\u4e00\u5757:\u5f80\u8fd9\u6761\u6d88\u606f\u91cc\u653e\u4e1c\u897f\u3002\u56db\u4e2a\u6309\u94ae\u548c\u6700\u8fd1\u7167\u7247\u653e\u5728\u540c\u4e00\u5f20\u767d\u5361\u7247\u91cc
                        OrbitCard {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp)) {
                                QuickButton(OrbitIcons.PhotoCamera, AttachCopy.CAMERA, "plus-camera", attach.camera)
                                QuickButton(OrbitIcons.Photo, AttachCopy.ALBUM, "plus-album") { view = PlusView.Photos }
                                QuickButton(OrbitIcons.Paperclip, AttachCopy.FILES, "plus-files", attach.files)
                                QuickButton(OrbitIcons.Copy, stringResource(R.string.plus_clipboard), "plus-clipboard", onPaste)
                            }
                            val recent = attach.recent.orEmpty()
                            if (attach.access != PhotoAccess.None && recent.isNotEmpty()) {
                                PlusRecentRow(recent, selected, attach.toggle, onMore = { view = PlusView.Photos })
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        // \u7b2c\u4e8c\u5757:\u8fd9\u4e00\u8f6e\u600e\u4e48\u505a\u3001\u5b58\u4e0b\u6765\u7684\u62ff\u6765\u518d\u7528\u3002\u548c\u8bbe\u7f6e\u9875\u4e00\u6837\u7684\u5217\u8868
                        OrbitCard {
                            var first = true
                            onTeach?.let { teach ->
                                PlusRow(OrbitIcons.Hand, stringResource(R.string.teach_menu), stringResource(R.string.plus_sub_teach), first = true, onClick = teach, tag = "plus-teach")
                                first = false
                            }
                            PlusRow(OrbitIcons.Book, stringResource(R.string.memory_skills), null, first = first, onClick = { view = PlusView.Skills }, tag = "plus-skills", trailing = { RowChevron() })
                            PlusRow(
                                OrbitIcons.Star, stringResource(R.string.plus_reuse), null,
                                onClick = { view = PlusView.Tasks }, tag = "plus-reuse",
                                trailing = {
                                    Text(stringResource(R.string.plus_reuse_hint), style = OrbitType.Caption, color = c.ink3)
                                    RowChevron()
                                },
                            )
                            attach.deviceFiles?.let { open ->
                                PlusRow(OrbitIcons.Folder, stringResource(R.string.device_browser_title), null, onClick = open, trailing = { RowChevron() })
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                    PlusView.Photos -> PlusPhotosPage(
                        access = attach.access,
                        recent = attach.recent,
                        selected = selected,
                        onToggle = attach.toggle,
                        onGrant = attach.grant,
                        onAlbum = attach.album,
                        onBack = { view = PlusView.Main },
                    )
                    PlusView.Skills -> PlusSkillsPage(
                        skills = skills,
                        onPick = onPickSkill,
                        onBack = { view = PlusView.Main },
                    )
                    PlusView.Tasks -> PlusReusePage(
                        tasks = tasks,
                        onPick = onPickTask,
                        onChecklists = onChecklists,
                        onWorkflows = onWorkflows,
                        onBack = { view = PlusView.Main },
                    )
                }
            }
        }
    }
}
}

/** \u9876\u90e8\u628a\u624b:\u4e00\u6761 36×5 \u7684\u77ed\u6a2a\u7ebf;\u62d6\u52a8\u548c\u70b9\u6309\u7684\u8bed\u4e49\u7531 Material \u7684\u5f39\u7a97\u58f3\u5b50\u7ed9\u3002 */
@Composable
private fun PlusHandle() {
    Box(Modifier.fillMaxWidth().height(PlusHandleHeight), contentAlignment = Alignment.Center) {
        Box(Modifier.size(width = 36.dp, height = 5.dp).background(OrbitTheme.colors.ink3.copy(alpha = 0.35f), CircleShape))
    }
}

/**
 * \u9762\u677f\u91cc\u7684\u4e00\u884c:\u56fe\u6807\u5757\u3001\u6807\u9898\u3001\u4e00\u53e5\u8bf4\u660e,\u53f3\u8fb9\u53ef\u4ee5\u5e26\u7bad\u5934\u6216\u522b\u7684\u3002
 * [first] \u4e3a\u5361\u7247\u9996\u884c\u65f6\u4e0d\u753b\u4e0a\u5206\u9694\u7ebf;\u5206\u9694\u7ebf\u4ece\u6587\u5b57\u5904\u5f00\u59cb\u3002
 */
@Composable
private fun PlusRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    first: Boolean = false,
    onClick: () -> Unit,
    tag: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val c = OrbitTheme.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 54.dp).then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .then(if (first) Modifier else Modifier.drawBehind {
                val x = 50.dp.toPx()
                drawLine(c.hair, Offset(x, 0f), Offset(size.width, 0f), strokeWidth = 0.5.dp.toPx())
            })
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 16.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = c.ink2)
        Column(Modifier.weight(1f)) {
            Text(title, style = OrbitType.Body, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrEmpty()) {
                Text(subtitle, style = OrbitType.Caption, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing?.invoke(this)
    }
}

/** \u4e8c\u7ea7\u9875\u9876\u4e0a\u7684\u4e00\u884c:\u8fd4\u56de\u3001\u6807\u9898,\u53f3\u8fb9\u653e\u94fe\u63a5\u3002 */
@Composable
private fun SheetHead(title: String, onBack: () -> Unit, trailing: (@Composable RowScope.() -> Unit)? = null) {
    val c = OrbitTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 6.dp, top = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            Modifier.size(32.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            DirectionalIcon(OrbitIcons.Back, stringResource(R.string.back), Modifier.size(16.dp), tint = c.ink)
        }
        Text(title, Modifier.weight(1f), style = OrbitType.Label, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
        trailing?.invoke(this)
    }
}

/** \u4e8c\u7ea7\u9875\u91cc\u7684\u5c0f\u94fe\u63a5(\u300c\u5168\u90e8\u7167\u7247\u300d\u300c\u66f4\u6539\u8303\u56f4\u300d)\u3002 */
@Composable
private fun SheetLink(text: String, onClick: () -> Unit) {
    Text(
        text,
        Modifier.clip(OrbitShapes.Tile).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 6.dp, vertical = 4.dp),
        style = OrbitType.Hint, color = OrbitTheme.colors.accent,
    )
}

/**
 * \u7b2c\u4e00\u5f20\u5361\u7247\u91cc\u7684\u6700\u8fd1\u7167\u7247:\u6700\u65b0\u7684\u56db\u5f20\u7f29\u7565\u56fe,\u672b\u5c3e\u4e00\u5757\u300c\u66f4\u591a\u300d\u8fdb\u300c\u6700\u8fd1\u7684\u7167\u7247\u300d\u9875\u3002
 * \u70b9\u4e00\u4e0b\u9009\u4e0a\u6216\u53d6\u6d88,\u957f\u6309\u770b\u5927\u56fe(\u9009\u4e2d\u72b6\u6001\u4e0d\u53d8);[onPreview] \u4e3a\u7a7a\u65f6\u7528 App \u81ea\u5e26\u7684\u67e5\u770b\u9875\u3002
 */
@Composable
internal fun PlusRecentRow(
    recent: List<PendingAttachment>,
    selected: List<PendingAttachment>,
    onToggle: (PendingAttachment) -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    onPreview: ((PendingAttachment) -> Unit)? = null,
) {
    val preview = onPreview ?: rememberPhotoPreview()
    Row(
        modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        recent.take(4).forEach { p ->
            Box(Modifier.weight(1f)) {
                RecentCell(p, AttachTray.order(selected, p.uri), onClick = { onToggle(p) }, onPreview = { preview(p) })
            }
        }
        MorePhotosTile(onMore)
    }
}

/** \u6700\u8fd1\u7167\u7247\u672b\u5c3e\u7684\u300c\u66f4\u591a\u300d:\u548c\u7f29\u7565\u56fe\u4e00\u6837\u5927\u7684\u7070\u7816,\u56fe\u6807\u52a0\u4e00\u884c\u5b57\u3002\u5b57\u653e\u4e0d\u4e0b\u65f6\u7701\u7565,\u4e0d\u6298\u884c\u3002 */
@Composable
private fun RowScope.MorePhotosTile(onClick: () -> Unit) {
    val c = OrbitTheme.colors
    Box(
        Modifier.weight(1f).aspectRatio(1f).clip(OrbitShapes.Tile).background(c.fill)
            .clickable(role = Role.Button, onClick = onClick).testTag("plus-more-photos"),
        contentAlignment = Alignment.Center,
    ) {
        // \u56fe\u6807\u5e26\u6743\u91cd\u4f46\u4e0d\u6491\u6ee1:Column \u5148\u91cf\u6587\u5b57,\u683c\u5b50\u77ee\u65f6\u7f29\u7684\u662f\u56fe\u6807,\u5b57\u4e0d\u88ab\u88c1
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Icon(OrbitIcons.Photos, null, Modifier.weight(1f, fill = false).size(22.dp), tint = c.ink2)
            Text(
                AttachCopy.MORE, Modifier.testTag("plus-more-photos-label"),
                style = OrbitType.Caption, color = c.ink2, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** \u76f8\u518c\u7684\u4e8c\u7ea7\u9875:\u56db\u5217\u6700\u8fd1\u7684\u7167\u7247(\u70b9\u4e00\u4e0b\u9009\u4e0a,\u53f3\u4e0a\u89d2\u662f\u5e8f\u53f7;\u518d\u70b9\u53d6\u6d88;\u957f\u6309\u770b\u5927\u56fe,\u9009\u4e2d\u72b6\u6001\u4e0d\u53d8)\u3002[onGrant] \u662f\u6ca1\u7ed9\u7167\u7247\u6743\u9650\u65f6\u3002 */
@Composable
internal fun PlusPhotosPage(
    access: PhotoAccess,
    recent: List<PendingAttachment>?,
    selected: List<PendingAttachment>,
    onToggle: (PendingAttachment) -> Unit,
    onGrant: () -> Unit,
    onAlbum: () -> Unit,
    onBack: () -> Unit,
) {
    val c = OrbitTheme.colors
    val preview = rememberPhotoPreview()
    Column(Modifier.fillMaxSize().padding(horizontal = PlusInset)) {
        SheetHead(
            title = if (access == PhotoAccess.Partial) AttachCopy.RECENT_PARTIAL else AttachCopy.RECENT,
            onBack = onBack,
            trailing = {
                if (access == PhotoAccess.Partial) SheetLink(AttachCopy.CHANGE, onGrant)
                SheetLink(AttachCopy.ALL, onAlbum)
            },
        )
        when {
            access == PhotoAccess.None -> Column(
                Modifier.fillMaxSize().padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
            ) {
                Text(AttachCopy.NEED_ACCESS, style = OrbitType.Caption, color = c.ink2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                OrbitButton(AttachCopy.GRANT, onGrant, kind = ButtonKind.Primary, size = ButtonSize.Medium)
                Text(AttachCopy.GRANT_HINT, style = OrbitType.Hint, color = c.ink3, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            recent == null -> Box(Modifier.fillMaxSize())
            recent.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(AttachCopy.NO_PHOTOS, style = OrbitType.Caption, color = c.ink3)
            }
            else -> LazyVerticalGrid(
                GridCells.Fixed(4),
                Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(top = 2.dp, bottom = 12.dp),
            ) {
                items(recent, key = { it.uri }) { p ->
                    RecentCell(p, AttachTray.order(selected, p.uri), onClick = { onToggle(p) }, onPreview = { preview(p) })
                }
            }
        }
    }
}

/** \u6280\u80fd\u7684\u4e8c\u7ea7\u9875:\u70b9\u4e00\u4e2a\u628a\u300c\u7528\u8fd9\u4e2a\u6280\u80fd\u300d\u5199\u8fdb\u8f93\u5165\u6846,\u56de\u5bf9\u8bdd\u9875\u3002 */
@Composable
private fun PlusSkillsPage(skills: List<PlusSkill>?, onPick: (PlusSkill) -> Unit, onBack: () -> Unit) {
    val c = OrbitTheme.colors
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = PlusInset)) {
        SheetHead(title = stringResource(R.string.memory_skills), onBack = onBack)
        when {
            skills == null -> Box(Modifier.fillMaxWidth())
            skills.isEmpty() -> Text(
                stringResource(R.string.plus_skills_empty),
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp),
                style = OrbitType.Caption, color = c.ink3,
            )
            else -> OrbitCard {
                skills.forEachIndexed { i, skill ->
                    PlusRow(OrbitIcons.Book, skill.display, skill.description, first = i == 0, onClick = { onPick(skill) })
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** \u300c\u5e38\u7528\u300d\u7684\u4e8c\u7ea7\u9875:\u4e0a\u9762\u53bb\u5df2\u5b58\u6e05\u5355\u548c\u6d41\u7a0b,\u4e0b\u9762\u662f\u5e38\u7528\u8bf4\u6cd5(\u70b9\u4e00\u6761\u586b\u8fdb\u8f93\u5165\u6846,\u4e0d\u81ea\u52a8\u53d1)\u3002 */
@Composable
private fun PlusReusePage(
    tasks: List<RecommendedTask>,
    onPick: (RecommendedTask) -> Unit,
    onChecklists: () -> Unit,
    onWorkflows: () -> Unit,
    onBack: () -> Unit,
) {
    val c = OrbitTheme.colors
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = PlusInset)) {
        SheetHead(title = stringResource(R.string.plus_reuse), onBack = onBack)
        OrbitCard {
            PlusRow(OrbitIcons.ListChecks, stringResource(R.string.checklists_title), null, first = true, onClick = onChecklists, trailing = { RowChevron() })
            PlusRow(OrbitIcons.Route, stringResource(R.string.workflows_title), null, onClick = onWorkflows, trailing = { RowChevron() })
        }
        Spacer(Modifier.height(16.dp))
        PlusLabel(stringResource(R.string.plus_reuse_phrases))
        if (tasks.isEmpty()) {
            Text(
                stringResource(R.string.recommendations_empty),
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                style = OrbitType.Caption, color = c.ink3,
            )
        } else {
            OrbitCard {
                tasks.forEachIndexed { i, task ->
                    PlusRow(OrbitIcons.Star, task.title, task.prompt, first = i == 0, onClick = { onPick(task) })
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PlusLabel(text: String) {
    Text(text, Modifier.padding(start = 16.dp, bottom = 6.dp), style = OrbitType.Caption, color = OrbitTheme.colors.ink3)
}

/** \u7b2c\u4e00\u6392\u7684\u6309\u94ae:\u56fe\u6807\u548c\u4e0b\u9762\u4e00\u884c\u5b57,\u6574\u5757\u53ef\u70b9\u3002 */
@Composable
private fun RowScope.QuickButton(icon: ImageVector, label: String, tag: String, onClick: () -> Unit) {
    val c = OrbitTheme.colors
    Column(
        Modifier.weight(1f).clip(OrbitShapes.Tile).clickable(role = Role.Button, onClick = onClick).padding(vertical = 10.dp).testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, Modifier.size(26.dp), tint = c.ink)
        Text(label, style = OrbitType.Caption, color = c.ink2, maxLines = 1)
    }
}

/** \u5df2\u6536\u4e0b\u7684\u4e2a\u4eba\u6280\u80fd;\u505c\u7528\u7684\u4e0d\u5217(\u5b83\u5df2\u7ecf\u4e0d\u7528\u4e86),\u663e\u793a\u540d\u548c\u8bf4\u660e\u53d6 SKILL.md \u5934\u90e8\u3002 */
private fun loadSkills(context: Context): List<PlusSkill> {
    val files = (context.applicationContext as? OrbitApp)?.memory?.skills() ?: return emptyList()
    return files.list()
        .filter { it.status != SkillStatus.suspended }
        .map { s ->
            val meta = FrontMatter.parse(s.markdown).first
            PlusSkill(
                name = s.name,
                display = (meta["display"] as? String)?.takeIf { it.isNotBlank() } ?: s.name,
                description = (meta["description"] as? String).orEmpty(),
            )
        }
}
