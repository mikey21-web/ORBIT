package com.orbit.assistant.about.ui

import com.orbit.assistant.ChineseUi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import android.content.ClipboardManager
import com.orbit.assistant.about.CheckStatus
import com.orbit.assistant.about.OrbitLinks
import com.orbit.assistant.about.ReleaseInfo
import com.orbit.assistant.about.UpdateState
import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.settings.AccessibilityState
import com.orbit.assistant.settings.Prerequisites
import com.orbit.assistant.settings.SystemStatus
import com.orbit.assistant.ui.theme.OrbitTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.orbit.assistant.chat.ui.ChatDrawer
import com.orbit.assistant.chat.ui.DrawerSections
import com.orbit.assistant.settings.ui.SettingsContent
import com.orbit.assistant.ui.awaitOne

@RunWith(AndroidJUnit4::class)
class AboutScreenTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createComposeRule()

    private val r020 = ReleaseInfo(
        "0.2.0", "Orbit 0.2.0", "### \u65b0\u589e\n- \u9644\u4ef6\u9762\u677f", "2026-11-05",
        "https://github.com/mikey21-web/ORBIT/releases/tag/v0.2.0", "https://github.com/x/orbit-0.2.0.apk",
    )

    private class Calls {
        val urls = mutableListOf<String>()
        var checks = 0
        var saves = 0
        var licenses = 0
    }

    private val sampleDiagnostics = "Orbit \u8bca\u65ad\u4fe1\u606f / Orbit diagnostics\n\n[App]\nversion: 0.1.0 (build abc1234)\n"

    private fun about(update: UpdateState = UpdateState()): Calls {
        val calls = Calls()
        compose.setContent {
            OrbitTheme {
                AboutScreen(
                    versionName = "0.1.0", build = "abc1234", beta = true, update = update, issueUrl = "issue://prefilled",
                    onCheck = { calls.checks++ }, onOpenUrl = { calls.urls += it },
                    onSaveQr = { calls.saves++; true }, onOpenLicense = { calls.licenses++ }, onBack = {},
                    diagnostics = { sampleDiagnostics },
                )
            }
        }
        return calls
    }

    private fun scrollTo(text: String) {
        compose.awaitOne(text).performScrollTo()
        compose.waitForIdle()
    }

    @Test
    fun showsHeroRowsNoteAndFooter() {
        about()
        compose.onNodeWithText("Orbit").assertIsDisplayed()
        compose.onNodeWithText(AboutCopy.TAGLINE).assertIsDisplayed()
        compose.onNodeWithText("\u7248\u672c 0.1.0").assertIsDisplayed()
        compose.onNodeWithText("Beta").assertIsDisplayed()
        compose.onNodeWithText("· \u6784\u5efa abc1234").assertIsDisplayed()
        for (t in listOf("\u68c0\u67e5\u66f4\u65b0", "\u66f4\u65b0\u8bb0\u5f55", "\u8054\u7cfb\u4f5c\u8005", "\u5173\u6ce8\u4f5c\u8005", "\u53cd\u9988\u95ee\u9898", "\u5f00\u6e90\u4ed3\u5e93", "\u4f7f\u7528\u8bf4\u660e\u4e0e\u53c2\u4e0e\u65b9\u5f0f", AboutCopy.DATA_NOTE, AboutCopy.AUTHOR)) {
            scrollTo(t)
            compose.onNodeWithText(t).assertIsDisplayed()
        }
        // \u8bb8\u53ef\u8bc1\u53ea\u5728\u9875\u811a,\u4e0d\u518d\u5355\u72ec\u4e00\u884c
        compose.onAllNodesWithText("\u5f00\u6e90\u8bb8\u53ef").assertCountEquals(0)
    }

    @Test
    fun externalRowsOpenLinks() {
        val calls = about()
        for (t in listOf("\u5173\u6ce8\u4f5c\u8005", "\u5f00\u6e90\u4ed3\u5e93", "\u4f7f\u7528\u8bf4\u660e\u4e0e\u53c2\u4e0e\u65b9\u5f0f")) {
            scrollTo(t)
            compose.onNodeWithText(t).performClick()
        }
        assertEquals(listOf(OrbitLinks.X, OrbitLinks.REPO, OrbitLinks.README), calls.urls)
    }

    @Test
    fun footerOpensLicense() {
        val calls = about()
        compose.onNodeWithTag("about-license").performScrollTo().performClick()
        assertEquals(1, calls.licenses)
    }

    @Test
    fun feedbackSheetHasGitHubAndDiagnostics() {
        val calls = about()
        compose.onNodeWithText("\u53cd\u9988\u95ee\u9898").performClick()
        compose.awaitOne(AboutCopy.FEEDBACK_SHEET_SUB)
        compose.onAllNodesWithTag("feedback-option").assertCountEquals(2)
        compose.onNodeWithText("\u590d\u5236\u8bca\u65ad\u4fe1\u606f").assertIsDisplayed()
        compose.onNodeWithText(AboutCopy.FEEDBACK_GITHUB).performClick()
        compose.waitForIdle()
        assertEquals(listOf("issue://prefilled"), calls.urls)
    }

    /** \u300c\u590d\u5236\u8bca\u65ad\u4fe1\u606f\u300d\u5148\u6253\u5f00\u9884\u89c8:\u6574\u6bb5\u6587\u5b57\u770b\u5f97\u89c1,\u70b9\u300c\u590d\u5236\u300d\u624d\u8fdb\u526a\u8d34\u677f\u3002 */
    @Test
    fun feedbackDiagnosticsPreviewsThenCopies() {
        about()
        compose.onNodeWithText("\u53cd\u9988\u95ee\u9898").performClick()
        compose.awaitOne("\u590d\u5236\u8bca\u65ad\u4fe1\u606f").performClick()
        compose.awaitOne("\u4e0d\u5305\u542b API Key\u3001\u804a\u5929\u5185\u5bb9\u548c\u5c4f\u5e55\u5185\u5bb9")
        compose.waitUntil(5_000) { compose.onAllNodesWithText(sampleDiagnostics).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("diagnostics-text").assertIsDisplayed()
        compose.onNodeWithTag("diagnostics-share").assertExists()
        compose.onNodeWithTag("diagnostics-copy").performClick()
        compose.waitForIdle()
        var clip: String? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val cm = InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(ClipboardManager::class.java)
            clip = cm.primaryClip?.getItemAt(0)?.text?.toString()
        }
        assertEquals(sampleDiagnostics, clip)
    }

    /** \u8054\u7cfb\u4f5c\u8005\u9762\u677f:\u4f5c\u8005\u5fae\u4fe1\u7801\u3001\u63d0\u793a\u548c\u4fdd\u5b58\u6309\u94ae\u90fd\u5728,\u70b9\u4fdd\u5b58\u8d70\u4e00\u6b21\u56de\u8c03\u3002 */
    @Test
    fun groupRowOpensGroupSheet() {
        val calls = about()
        scrollTo("\u8054\u7cfb\u4f5c\u8005")
        compose.onNodeWithText("\u8054\u7cfb\u4f5c\u8005").performClick()
        compose.awaitOne(AboutCopy.GROUP_SHEET_SUB).assertIsDisplayed()
        compose.onNodeWithTag("wechat-qr").assertExists()
        compose.onNodeWithText(AboutCopy.GROUP_HINT).assertExists()
        compose.onNodeWithText(AboutCopy.SAVE_QR).performClick()
        compose.waitForIdle()
        assertEquals(1, calls.saves)
    }

    @Test
    fun checkRowStartsCheckWhenNoUpdate() {
        val calls = about(UpdateState(latest = r020.copy(version = "0.1.0")))
        compose.onNodeWithText(AboutCopy.UP_TO_DATE).assertIsDisplayed()
        compose.onNodeWithText("\u68c0\u67e5\u66f4\u65b0").performClick()
        assertEquals(1, calls.checks)
        compose.onAllNodesWithTag("update-dot", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun checkingShowsSpinner() {
        about(UpdateState(status = CheckStatus.Checking))
        compose.onNodeWithTag("update-spinner").assertExists()
    }

    @Test
    fun offlineShowsReason() {
        about(UpdateState(status = CheckStatus.Failed))
        compose.onNodeWithText(AboutCopy.OFFLINE).assertIsDisplayed()
    }

    @Test
    fun updateRowOpensUpdateSheet() {
        val calls = about(UpdateState(latest = r020, update = r020, status = CheckStatus.Done))
        compose.onNodeWithText("0.2.0 \u53ef\u66f4\u65b0").assertIsDisplayed()
        compose.onNodeWithTag("update-dot", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("\u68c0\u67e5\u66f4\u65b0").performClick()
        compose.awaitOne("\u53d1\u73b0\u65b0\u7248\u672c 0.2.0")
        compose.onNodeWithText("\u5f53\u524d 0.1.0 Beta · 2026-11-05 \u53d1\u5e03").assertExists()
        compose.onNodeWithText("\u4ee5\u540e\u518d\u8bf4").assertExists()
        compose.onNodeWithText("\u4e0b\u8f7d\u66f4\u65b0").assertExists()
        compose.waitForIdle()
        assertEquals(0, calls.checks)
        assertTrue(calls.urls.isEmpty())
    }

    @Test
    fun updateWithoutApkStillOpensReleasePage() {
        val r = r020.copy(apkUrl = null)
        val calls = about(UpdateState(latest = r, update = r))
        compose.onNodeWithText("\u68c0\u67e5\u66f4\u65b0").performClick()
        compose.awaitOne("\u4ece GitHub \u4e0b\u8f7d").performClick()
        assertEquals(listOf(r.pageUrl), calls.urls)
    }

    @Test
    fun downloadedUpdateOffersInstallAndDelete() {
        var installs = 0
        var deletes = 0
        compose.setContent {
            OrbitTheme {
                androidx.compose.foundation.layout.Column {
                    UpdateDownloadActions(com.orbit.assistant.about.ApkDownloadState(com.orbit.assistant.about.DownloadPhase.Ready),
                        false, null, {}, { installs++ }, { deletes++ })
                }
            }
        }
        compose.onNodeWithText("\u5b89\u88c5\u66f4\u65b0").performClick()
        compose.onNodeWithText("\u5220\u9664\u4e0b\u8f7d").performClick()
        assertEquals(1, installs)
        assertEquals(1, deletes)
    }

    @Test
    fun downloadingShowsProgressAndCanBeCancelled() {
        var deletes = 0
        compose.setContent {
            OrbitTheme {
                androidx.compose.foundation.layout.Column {
                    UpdateDownloadActions(com.orbit.assistant.about.ApkDownloadState(com.orbit.assistant.about.DownloadPhase.Downloading, 50, 100),
                        false, null, {}, {}, { deletes++ })
                }
            }
        }
        compose.onNodeWithText("\u6b63\u5728\u4e0b\u8f7d 50%").assertIsNotEnabled()
        compose.onNodeWithText("\u5220\u9664\u4e0b\u8f7d").performClick()
        assertEquals(1, deletes)
    }

    @Test
    fun failedDownloadCanBeRetried() {
        var retries = 0
        compose.setContent {
            OrbitTheme {
                androidx.compose.foundation.layout.Column {
                    UpdateDownloadActions(com.orbit.assistant.about.ApkDownloadState(com.orbit.assistant.about.DownloadPhase.Failed),
                        false, null, { retries++ }, {}, {})
                }
            }
        }
        compose.onNodeWithText("\u91cd\u65b0\u4e0b\u8f7d").performClick()
        assertEquals(1, retries)
    }

    @Test
    fun changelogSheetShowsLatestNotes() {
        val calls = about(UpdateState(latest = r020))
        compose.onNodeWithText("\u66f4\u65b0\u8bb0\u5f55").performClick()
        compose.awaitOne(AboutCopy.CHANGELOG_ALL)
        compose.onNodeWithText("0.2.0 · 2026-11-05").assertExists()
        compose.onNodeWithText(AboutCopy.CHANGELOG_ALL).performClick()
        compose.waitForIdle()
        assertEquals(listOf(OrbitLinks.RELEASES), calls.urls)
    }

    /** \u4fa7\u680f\u6700\u5e95\u4e0b\u4e00\u884c:\u8bbe\u7f6e\u9760\u5de6;\u6709\u65b0\u7248\u65f6\u53f3\u8fb9\u624d\u51fa\u73b0\u300c\u66f4\u65b0\u300d\u5e26\u7ea2\u70b9(\u7ea2\u70b9\u5728\u6700\u53f3\u8fb9),\u70b9\u5b83\u8fdb\u300c\u5173\u4e8e Orbit\u300d\u3002 */
    @Test
    fun drawerFooterShowsUpdateOnlyWhenAvailable() {
        val calls = mutableListOf<String>()
        compose.setContent {
            OrbitTheme {
                ChatDrawer(
                    Prerequisites.Check(emptyList()), DrawerSections(emptyList(), emptyList()), canSwitch = true,
                    onNew = {},
                    onSettings = { calls += "settings" }, onOpen = {},
                    onAbout = { calls += "about" }, aboutDot = true,
                )
            }
        }
        compose.onNodeWithText("\u8bbe\u7f6e").assertIsDisplayed()
        compose.onNodeWithText("\u66f4\u65b0").assertIsDisplayed()
        compose.onNodeWithTag("update-dot", useUnmergedTree = true).assertExists()
        val footer = compose.onNodeWithTag("drawer-footer").getUnclippedBoundsInRoot()
        // \u91cf\u6587\u5b57\u672c\u8eab(\u672a\u5408\u5e76\u7684\u6811):\u5408\u5e76\u540e\u7684\u53ef\u70b9\u884c\u8282\u70b9\u6bd4\u6587\u5b57\u5bbd,\u91cf\u5b83\u5224\u65ad\u4e0d\u4e86\u5de6\u53f3\u534a\u8fb9
        val settings = compose.onNodeWithText("\u8bbe\u7f6e", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val update = compose.onNodeWithText("\u66f4\u65b0", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val dot = compose.onNodeWithTag("update-dot", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val mid = (footer.left + footer.right) / 2
        assertTrue(settings.right < mid)
        assertTrue(update.left > mid)
        // \u66f4\u65b0\u90a3\u4e00\u9879\u8d34\u7740\u53f3\u8fb9:\u7ea2\u70b9\u79bb\u884c\u7684\u53f3\u8fb9\u53ea\u9694\u4e24\u5c42\u5185\u8fb9\u8ddd(\u884c 12dp + \u9879 12dp)
        assertTrue(footer.right - dot.right <= 25.dp)
        compose.onNodeWithText("\u8bbe\u7f6e").performClick()
        compose.onNodeWithText("\u66f4\u65b0").performClick()
        assertEquals(listOf("settings", "about"), calls)
    }

    @Test
    fun drawerFooterNoUpdateEntryWithoutUpdate() {
        compose.setContent {
            OrbitTheme {
                ChatDrawer(
                    Prerequisites.Check(emptyList()), DrawerSections(emptyList(), emptyList()), canSwitch = true,
                    onNew = {}, onSettings = {}, onOpen = {},
                )
            }
        }
        compose.onNodeWithText("\u8bbe\u7f6e").assertIsDisplayed()
        compose.onNodeWithText("\u66f4\u65b0").assertDoesNotExist()
        compose.onAllNodesWithTag("update-dot", useUnmergedTree = true).assertCountEquals(0)
    }

    /** \u8bbe\u7f6e\u9996\u9875\u300c\u5173\u4e8e Orbit\u300d\u4e00\u884c:\u6709\u65b0\u7248\u5199\u300cx \u53ef\u66f4\u65b0\u300d\u5e26\u7ea2\u70b9\u3002 */
    @Test
    fun settingsAboutRowShowsUpdate() {
        compose.setContent {
            OrbitTheme {
                SettingsContent(
                    status = SystemStatus(34, BuiltinShellStatus.Running, AccessibilityState.On, notificationsAllowed = true),
                    androidRelease = "14", mainModel = "DeepSeek", onBack = {}, onProblem = {}, onOpenModels = {},
                    versionName = "0.1.0", updateVersion = "0.2.0",
                )
            }
        }
        scrollTo("0.2.0 \u53ef\u66f4\u65b0")
        compose.onNodeWithText("0.2.0 \u53ef\u66f4\u65b0").assertIsDisplayed()
        compose.onNodeWithTag("update-dot", useUnmergedTree = true).assertExists()
    }
}
