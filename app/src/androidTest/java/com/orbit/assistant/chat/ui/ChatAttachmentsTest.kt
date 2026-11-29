package com.orbit.assistant.chat.ui

import com.orbit.assistant.ChineseUi
import com.orbit.assistant.cap.sandbox.AttachmentFailure
import com.orbit.assistant.cap.sandbox.AttachmentFailureReason
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import androidx.core.content.FileProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.chat.AttachFilesProvider
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

/** \u5bf9\u8bdd\u9875\u7684\u9644\u4ef6:\u300c\uff0b\u300d\u7684\u56de\u8c03\u3001\u76f8\u518c\u9875\u3001\u8f93\u5165\u6846\u4e0a\u65b9\u5f85\u53d1\u7684\u90a3\u4e00\u6392\u3001\u53d1\u51fa\u53bb\u7684\u6d88\u606f\u600e\u4e48\u753b\u3002 */
@RunWith(AndroidJUnit4::class)
class ChatAttachmentsTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    /** \u5047\u7684\u56fe:\u6bcf\u5f20\u90fd\u662f\u4e00\u5757 40×30 \u7684\u7a7a\u56fe,\u4e0d\u8bfb\u624b\u673a\u3002 */
    private val images = AttachImages { _, _ -> ImageBitmap(40, 30) }

    private fun composer(
        attachments: List<PendingAttachment> = emptyList(),
        text: String = "",
        mode: ComposerMode = ComposerMode.Idle,
        rejected: List<AttachmentFailure> = emptyList(),
        onSend: () -> Unit = {},
        onPlus: (() -> Unit)? = null,
        attachBlocked: Boolean = false,
    ) = compose.setContent {
        OrbitTheme {
            CompositionLocalProvider(LocalAttachImages provides images) {
                var t by remember { mutableStateOf(text) }
                Box(Modifier.fillMaxSize()) {
                    Composer(
                        Modifier, t, { t = it }, mode, hasHistory = false, onSend = onSend, onStop = {},
                        onPlus = onPlus,
                        attachBlocked = attachBlocked,
                        attachments = attachments,
                        rejected = rejected,
                    )
                }
            }
        }
    }

    @Test fun rejectedAttachmentsShowTheirIndividualReasons() {
        composer(rejected = listOf(
            AttachmentFailure("big.zip", AttachmentFailureReason.TOO_LARGE),
            AttachmentFailure("photo.jpg", AttachmentFailureReason.LOW_DEVICE_SPACE),
            AttachmentFailure("notes.txt", AttachmentFailureReason.IO_ERROR),
        ))
        compose.onNodeWithText("big.zip\uff1a\u8d85\u8fc7", substring = true).assertIsDisplayed()
        compose.onNodeWithText("photo.jpg\uff1a\u624b\u673a\u5b58\u50a8\u7a7a\u95f4\u4e0d\u8db3", substring = true).assertIsDisplayed()
        compose.onNodeWithText("notes.txt\uff1a\u65e0\u6cd5\u8bfb\u53d6\u6216\u590d\u5236", substring = true).assertIsDisplayed()
    }

    @Test fun plusOpensTheSheetThroughCallback() {
        var opened = 0
        composer(onPlus = { opened++ })
        compose.onNodeWithContentDescription(AttachCopy.ADD).performClick()
        assertEquals(1, opened)
    }

    @Test fun waitingForAnAnswerCanStillOpenTheSheet() {
        var opened = 0
        composer(mode = ComposerMode.Answer, onPlus = { opened++ })
        compose.onNodeWithContentDescription(AttachCopy.ADD).assertIsDisplayed().performClick()
        assertEquals(1, opened)
    }

    @Test fun blockedAttachmentsKeepThePlusButOnlyExplain() {
        var opened = 0
        composer(onPlus = { opened++ }, attachBlocked = true)
        compose.onNodeWithContentDescription(AttachCopy.ADD).performClick()
        assertEquals(0, opened)
    }

    @Test fun noPlusWhenAttachmentsAreOff() {
        composer()
        compose.onAllNodesWithContentDescription(AttachCopy.ADD).assertCountEquals(0)
    }

    @Test fun trayShowsPhotosAndFileCardsAndAttachmentsAloneCanBeSent() {
        var sent = 0
        composer(
            listOf(
                PendingAttachment("content://m/1", "a.jpg", 1000),
                PendingAttachment("content://m/2", "b.png", 1000),
                PendingAttachment("content://f/1", "\u79df\u623f\u5408\u540c.pdf", 1200 * 1024),
            ),
            onSend = { sent++ },
        )
        compose.onAllNodesWithTag("tray-photo").assertCountEquals(2)
        compose.onAllNodesWithTag("tray-file").assertCountEquals(1)
        compose.onNodeWithText("\u79df\u623f\u5408\u540c.pdf").assertIsDisplayed()
        compose.onNodeWithText("1.2 MB").assertIsDisplayed()
        compose.onNodeWithContentDescription(AttachCopy.remove("a.jpg")).assertIsDisplayed()
        compose.onNodeWithContentDescription("\u53d1\u9001").assertIsEnabled().performClick()
        assertEquals(1, sent)
    }

    @Test fun sendIsOffWithNothingToSend() {
        composer()
        compose.onNodeWithContentDescription("\u53d1\u9001").assertIsNotEnabled()
    }

    @Test fun removingFromTheTrayCallsBack() {
        val removed = mutableListOf<String>()
        compose.setContent {
            OrbitTheme {
                CompositionLocalProvider(LocalAttachImages provides images) {
                    PendingTray(listOf(PendingAttachment("content://f/9", "a.pdf", 10)), { removed += it })
                }
            }
        }
        compose.onNodeWithContentDescription(AttachCopy.remove("a.pdf")).performClick()
        assertEquals(listOf("content://f/9"), removed)
    }

    @Test fun clickingLocalTrayItemsOpensThem() {
        val opened = mutableListOf<String>()
        val removed = mutableListOf<String>()
        compose.setContent {
            OrbitTheme {
                CompositionLocalProvider(LocalAttachImages provides images) {
                    PendingTray(
                        items = listOf(
                            PendingAttachment("content://m/1", "a.jpg", 1000),
                            PendingAttachment("content://f/9", "a.pdf", 10),
                        ),
                        onRemove = { removed += it },
                        onOpen = { opened += it.uri },
                    )
                }
            }
        }
        compose.onNodeWithTag("tray-photo").assertHasClickAction().performClick()
        compose.onNodeWithTag("tray-file").assertHasClickAction().performClick()
        assertEquals(listOf("content://m/1", "content://f/9"), opened)
        assertEquals(emptyList<String>(), removed)
    }

    @Test fun localPendingAttachmentOpensInFileViewerAndMissingReturnsFalse() {
        val context = compose.activity
        assertFalse(runBlocking { AttachFiles.openPending(context, "content://nonexistent.invalid/missing.txt", "missing.txt") })
        val dir = File(context.cacheDir, "attach/viewing").apply { mkdirs() }
        val file = File(dir, "pending-preview.txt").apply { writeText("pending preview body") }
        try {
            val uri = FileProvider.getUriForFile(context, AttachFilesProvider.authority(context.packageName), file).toString()
            compose.setContent {
                OrbitTheme {
                    CompositionLocalProvider(LocalAttachImages provides images) {
                        PendingTray(listOf(PendingAttachment(uri, "pending-preview.txt", file.length())), onRemove = {})
                    }
                }
            }
            compose.onNodeWithTag("tray-file").performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("viewer.text").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("pending preview body", substring = true).assertIsDisplayed()
            Espresso.pressBack()
        } finally {
            file.delete()
        }
    }

    @Test fun externalUriPendingAttachmentCopiesToViewingAndOpensInFileViewer() {
        val context = compose.activity
        val file = File(context.cacheDir, "external-pending.txt").apply { writeText("copied external body") }
        try {
            val uri = Uri.fromFile(file).toString()
            compose.setContent {
                OrbitTheme {
                    CompositionLocalProvider(LocalAttachImages provides images) {
                        PendingTray(listOf(PendingAttachment(uri, "external-pending.txt", file.length())), onRemove = {})
                    }
                }
            }
            compose.onNodeWithTag("tray-file").performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("viewer.text").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("copied external body", substring = true).assertIsDisplayed()
            Espresso.pressBack()
        } finally {
            file.delete()
        }
    }

    private fun photosPage(access: PhotoAccess, recent: List<PendingAttachment>?, selected: List<PendingAttachment> = emptyList(), onGrant: () -> Unit = {}) =
        compose.setContent {
            OrbitTheme {
                CompositionLocalProvider(LocalAttachImages provides images) {
                    PlusPhotosPage(access, recent, selected, {}, onGrant, {}, {})
                }
            }
        }

    @Test fun photosPageWithoutPhotoAccessExplainsAndOffersToAllow() {
        var granted = 0
        photosPage(PhotoAccess.None, emptyList(), onGrant = { granted++ })
        compose.onNodeWithText(AttachCopy.NEED_ACCESS).assertIsDisplayed()
        compose.onNodeWithText(AttachCopy.GRANT).performClick()
        assertEquals(1, granted)
        compose.onAllNodesWithTag("recent-photo").assertCountEquals(0)
    }

    @Test fun photosPageListsRecentPhotosWithNumberedSelection() {
        val recent = (1..6).map { PendingAttachment("content://m/$it", "p$it.jpg", 1, photo = true) }
        photosPage(PhotoAccess.Full, recent, selected = listOf(recent[4], recent[1]))
        compose.onNodeWithText(AttachCopy.RECENT).assertIsDisplayed()
        compose.onNodeWithText(AttachCopy.ALL).assertIsDisplayed()
        compose.onAllNodesWithTag("recent-photo").assertCountEquals(6)
        compose.onAllNodes(hasTestTag("recent-photo") and isSelected()).assertCountEquals(2)
        compose.onNodeWithText("1").assertIsDisplayed()
        compose.onNodeWithText("2").assertIsDisplayed()
    }

    @Test fun partialAccessOffersToChangeTheSelection() {
        photosPage(PhotoAccess.Partial, listOf(PendingAttachment("content://m/1", "p.jpg", 1, photo = true)))
        compose.onNodeWithText(AttachCopy.RECENT_PARTIAL).assertIsDisplayed()
        compose.onNodeWithText(AttachCopy.CHANGE).assertIsDisplayed()
    }

    /** \u7167\u7247\u6761:\u51e0\u5f20\u5047\u7167\u7247\u52a0\u672b\u5c3e\u7684\u300c\u66f4\u591a\u300d\u3002[fontScale] \u53e0\u5728\u7cfb\u7edf\u5b57\u53f7\u4e0a,[width] \u662f\u7a84\u5c4f,[extra] \u753b\u5728\u7167\u7247\u6761\u4e0b\u9762\u3002 */
    private fun recentRow(
        recent: List<PendingAttachment> = (1..4).map { PendingAttachment("content://m/$it", "p$it.jpg", 1, photo = true) },
        selected: List<PendingAttachment> = emptyList(),
        onToggle: (PendingAttachment) -> Unit = {},
        onPreview: ((PendingAttachment) -> Unit)? = null,
        onMore: () -> Unit = {},
        fontScale: Float = 1f,
        width: Dp = 320.dp,
        extra: @Composable () -> Unit = {},
    ) = compose.setContent {
        val density = LocalDensity.current
        OrbitTheme {
            CompositionLocalProvider(
                LocalAttachImages provides images,
                LocalDensity provides Density(density.density, density.fontScale * fontScale),
            ) {
                Column {
                    Box(Modifier.width(width)) { PlusRecentRow(recent, selected, onToggle, onMore, onPreview = onPreview) }
                    extra()
                }
            }
        }
    }

    /** \u4e00\u5f20 40×30 \u7684\u771f PNG,\u7ed9\u67e5\u770b\u9875\u89e3\u7801\u3002 */
    private fun png(): ByteArray = ByteArrayOutputStream().also { out ->
        Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, out)
    }.toByteArray()

    /** \u4e00\u5f20\u653e\u5728 FileProvider \u91cc\u7684\u771f\u7167\u7247,\u67e5\u770b\u9875\u80fd\u8bfb\u3002 */
    private fun viewablePhoto(): Pair<File, PendingAttachment> {
        val context = compose.activity
        val file = File(context.cacheDir, "attach/viewing/recent-preview.png").apply { parentFile?.mkdirs(); writeBytes(png()) }
        val uri = FileProvider.getUriForFile(context, AttachFilesProvider.authority(context.packageName), file).toString()
        return file to PendingAttachment(uri, "recent-preview.png", file.length(), photo = true)
    }

    /** \u7b49\u67d0\u4e2a\u6807\u7b7e\u51fa\u73b0\u3002\u67e5\u770b\u9875\u521a\u8d77\u6b65\u3001\u4e24\u4e2a\u754c\u9762\u90fd\u8fd8\u6ca1\u6ce8\u518c\u7684\u4e00\u77ac\u95f4\u67e5\u4e0d\u5230\u4efb\u4f55\u754c\u9762,\u8fd9\u65f6\u63a5\u7740\u7b49\u3002 */
    private fun waitForKey(tag: String) = compose.waitUntil(5_000) {
        try {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        } catch (e: IllegalStateException) {
            false
        }
    }

    @Test fun moreTileKeepsItsLabelOnOneLineWithLargeFonts() {
        // 320dp \u7684\u7a84\u5c4f\u52a0 1.3 \u500d\u5b57\u53f7:\u4e00\u53e5\u56db\u4e2a\u5b57\u7684\u6807\u7b7e\u5728\u8fd9\u91cc\u653e\u4e0d\u4e0b,\u4fee\u590d\u524d\u6298\u6210\u300c\u5168\u90e8\u7167/\u7247\u300d
        recentRow(fontScale = 1.3f) {
            // \u540c\u6837\u7684\u5b57\u4e0d\u9650\u5bbd\u5ea6\u518d\u753b\u4e00\u904d,\u7528\u6765\u6bd4\u5bbd\u5ea6:\u6ca1\u88ab\u7701\u7565\u65f6\u4e24\u5904\u4e00\u6837\u5bbd
            Text(AttachCopy.MORE, Modifier.testTag("unconstrained-label"), style = OrbitType.Caption)
        }
        val label = compose.onNodeWithTag("plus-more-photos-label", useUnmergedTree = true)
        val layout = mutableListOf<TextLayoutResult>()
        label.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
        assertEquals(1, layout.single().lineCount)
        val inTile = label.getBoundsInRoot()
        val full = compose.onNodeWithTag("unconstrained-label", useUnmergedTree = true).getBoundsInRoot()
        assertTrue("label was cut down: $inTile vs $full", inTile.right - inTile.left >= full.right - full.left - 1.dp)
        assertTrue("label was clipped: $inTile vs $full", inTile.bottom - inTile.top >= full.bottom - full.top - 1.dp)
        val tile = compose.onNodeWithTag("plus-more-photos").getBoundsInRoot()
        assertTrue("label leaves its tile: $inTile vs $tile", inTile.left >= tile.left && inTile.right <= tile.right && inTile.top >= tile.top && inTile.bottom <= tile.bottom)
    }

    @Test fun moreTileOpensTheRecentPhotosPage() {
        var opened = 0
        recentRow(onMore = { opened++ })
        compose.onNodeWithTag("plus-more-photos").assertHasClickAction().performClick()
        assertEquals(1, opened)
    }

    @Test fun longPressPreviewsAResentPhotoWithoutChangingTheSelection() {
        val recent = (1..4).map { PendingAttachment("content://m/$it", "p$it.jpg", 1, photo = true) }
        val toggled = mutableListOf<String>()
        val previewed = mutableListOf<String>()
        recentRow(recent, selected = listOf(recent[0]), onToggle = { toggled += it.uri }, onPreview = { previewed += it.uri })
        val cells = compose.onAllNodesWithTag("recent-photo")
        // \u957f\u6309\u5df2\u9009\u4e2d\u7684\u7b2c 1 \u5f20:\u53ea\u9884\u89c8,\u8fd8\u662f\u9009\u4e2d\u7684\u3001\u5e8f\u53f7\u4e0d\u53d8
        cells[0].performTouchInput { longClick() }
        assertEquals(listOf("content://m/1"), previewed)
        cells[0].assertIsSelected()
        compose.onNodeWithText("1").assertIsDisplayed()
        // \u957f\u6309\u6ca1\u9009\u7684\u7b2c 3 \u5f20:\u53ea\u9884\u89c8,\u4e0d\u4f1a\u88ab\u9009\u4e0a
        cells[2].performTouchInput { longClick() }
        assertEquals(listOf("content://m/1", "content://m/3"), previewed)
        compose.onAllNodes(hasTestTag("recent-photo") and isSelected()).assertCountEquals(1)
        assertEquals(emptyList<String>(), toggled)
        // \u70b9\u4e00\u4e0b\u4ecd\u7136\u662f\u9009\u4e0a\u6216\u53d6\u6d88,\u4e0d\u9884\u89c8
        cells[1].performClick()
        assertEquals(listOf("content://m/2"), toggled)
        assertEquals(2, previewed.size)
    }

    @Test fun longPressOpensTheFullSizeViewerFromTheStrip() {
        val (file, photo) = viewablePhoto()
        try {
            recentRow(listOf(photo))
            compose.onAllNodesWithTag("recent-photo")[0].performTouchInput { longClick() }
            waitForKey("viewer.image")
            compose.onNodeWithTag("viewer.image").assertIsDisplayed()
        } finally {
            file.delete()
        }
    }

    @Test fun longPressOpensTheFullSizeViewerFromTheGrid() {
        val (file, photo) = viewablePhoto()
        try {
            photosPage(PhotoAccess.Full, listOf(photo))
            compose.onAllNodesWithTag("recent-photo")[0].performTouchInput { longClick() }
            waitForKey("viewer.image")
            compose.onNodeWithTag("viewer.image").assertIsDisplayed()
        } finally {
            file.delete()
        }
    }

    @Test fun plusSheetGroupsIntoAttachTurnAndReuse() {
        // \u907f\u514d\u300c\u9996\u6b21\u6253\u5f00\u5f39\u7167\u7247\u6743\u9650\u300d\u6253\u65ad\u65ad\u8a00
        RecentPhotos.markAsked(compose.activity)
        compose.setContent {
            OrbitTheme {
                ChatPlusSheet(
                    selected = emptyList(),
                    onDismiss = {},
                    onPicked = {},
                    onToggle = { false },
                    onFull = {},
                    onDeviceFiles = null,
                    onPaste = {},
                    onTeach = {},
                    onChecklists = {},
                    onWorkflows = {},
                    tasks = emptyList(),
                    onPickTask = {},
                    onPickSkill = {},
                )
            }
        }
        // \u7b2c\u4e00\u6392\u56db\u4e2a\u6309\u94ae,\u4e2d\u95f4\u6559 Orbit \u548c\u6280\u80fd,\u4e0b\u9762\u4e00\u884c\u300c\u5e38\u7528\u300d
        listOf("plus-camera", "plus-album", "plus-files", "plus-clipboard", "plus-teach", "plus-skills")
            .forEach { compose.onNodeWithTag(it).assertExists() }
        compose.onNodeWithText("\u5e38\u7528").assertExists()
        // \u6d4f\u89c8\u5668\u3001\u6e05\u5355\u3001\u6d41\u7a0b\u4e0d\u518d\u76f4\u63a5\u5217\u5728\u9762\u677f\u4e0a
        compose.onAllNodesWithText("\u6d4f\u89c8\u5668").assertCountEquals(0)
        compose.onAllNodesWithText("\u5df2\u5b58\u6e05\u5355").assertCountEquals(0)
        // \u300c\u5e38\u7528\u300d\u91cc\u662f\u5e38\u7528\u8bf4\u6cd5,\u518d\u5f80\u4e0b\u662f\u5df2\u5b58\u6e05\u5355\u548c\u6d41\u7a0b
        compose.onNodeWithText("\u5e38\u7528").performClick()
        compose.onNodeWithText("\u5e38\u7528\u8bf4\u6cd5").assertExists()
        compose.onNodeWithText("\u5df2\u5b58\u6e05\u5355").assertExists()
        compose.onNodeWithText("\u6d41\u7a0b").assertExists()
    }

    private fun bubble(text: String) = compose.setContent {
        OrbitTheme {
            CompositionLocalProvider(LocalAttachImages provides images) {
                Box(Modifier.width(360.dp)) { UserBubble(text, "c-test") }
            }
        }
    }

    @Test fun sentMessageShowsPhotosFilesAndWordsButNoPaths() {
        bubble(
            "\u5e2e\u6211\u770b\u770b\u8fd9\u4e9b\n\u9644\u4ef6:/workspace/inbox/a.jpg(1 KB)\n\u9644\u4ef6:/workspace/inbox/b.jpg(1 KB)\n" +
                "\u9644\u4ef6:/workspace/inbox/c.webp(1 KB)\n\u9644\u4ef6:/workspace/inbox/\u79df\u623f\u5408\u540c (1).pdf(48 KB)",
        )
        compose.onAllNodesWithTag("sent-photo").assertCountEquals(3)
        compose.onAllNodesWithTag("sent-file").assertCountEquals(1)
        compose.onNodeWithText("\u79df\u623f\u5408\u540c (1).pdf").assertIsDisplayed()
        compose.onNodeWithText("48 KB").assertIsDisplayed()
        compose.onNodeWithText("\u5e2e\u6211\u770b\u770b\u8fd9\u4e9b").assertIsDisplayed()
        compose.onAllNodesWithText("/workspace", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("\u9644\u4ef6:", substring = true).assertCountEquals(0)
    }

    @Test fun singlePhotoAloneHasNoWordsBubble() {
        bubble("\u9644\u4ef6:/workspace/inbox/a.jpg(1 KB)")
        compose.onAllNodesWithTag("sent-photo").assertCountEquals(1)
        compose.onAllNodesWithText("\u9644\u4ef6", substring = true).assertCountEquals(0)
    }

    @Test fun plainMessageIsUnchanged() {
        bubble("\u660e\u5929\u65e9\u4e0a 8 \u70b9\u63d0\u9192\u6211\u5e26\u4f1e")
        compose.onNodeWithText("\u660e\u5929\u65e9\u4e0a 8 \u70b9\u63d0\u9192\u6211\u5e26\u4f1e").assertIsDisplayed()
        compose.onAllNodesWithTag("sent-photo").assertCountEquals(0)
        compose.onAllNodesWithTag("sent-file").assertCountEquals(0)
    }
}
