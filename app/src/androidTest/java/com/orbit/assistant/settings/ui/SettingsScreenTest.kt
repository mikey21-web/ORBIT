package com.orbit.assistant.settings.ui

import com.orbit.assistant.core.device.shell.HelperRestart
import com.orbit.assistant.ChineseUi
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.capsule.CapsuleMode
import com.orbit.assistant.core.agent.SpeedFlags
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.core.device.shell.ShellTransport
import com.orbit.assistant.core.device.shell.ShizukuPlatformState
import com.orbit.assistant.settings.AccessibilityState
import com.orbit.assistant.settings.Problem
import com.orbit.assistant.settings.SystemStatus
import com.orbit.assistant.settings.WebSearchConfig
import com.orbit.assistant.task.ParallelCapability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import androidx.compose.ui.Modifier
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import org.junit.runner.RunWith
import com.orbit.assistant.core.cap.phone.OperatingPace
import com.orbit.assistant.capsule.ui.CapsuleScreen
import com.orbit.assistant.ui.awaitOne
import com.orbit.assistant.ui.clickInDialog

@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createComposeRule()

    private val ready = SystemStatus(34, BuiltinShellStatus.Running, AccessibilityState.On, notificationsAllowed = true)

    private fun home(
        status: SystemStatus = ready,
        mainModel: String? = "DeepSeek",
        onProblem: (Problem) -> Unit = {},
        opened: MutableList<String> = mutableListOf(),
    ) {
        compose.setContent {
            SettingsContent(
                status = status, androidRelease = "14", mainModel = mainModel, onBack = {}, onProblem = onProblem,
                onOpenModels = { opened += "models" }, onOpenPhoneOps = { opened += "phone" }, onOpenDuringWork = { opened += "work" },
                onOpenWechat = { opened += "wechat" }, onOpenProactive = { opened += "proactive" },
                capsuleMode = CapsuleMode.DuringTasks, onOpenCapsule = { opened += "capsule" }, onOpenNotifications = { opened += "notifications" },
                onOpenLanguage = { opened += "language" }, onOpenAppAccess = { opened += "access" },
                onOpenMemory = { opened += "memory" }, onOpenAdvanced = { opened += "advanced" },
                versionName = "0.1.0", onOpenAbout = { opened += "about" },
            )
        }
    }

    /** \u9875\u9762\u662f\u4e00\u6574\u5217\u6eda\u52a8\u5185\u5bb9:\u5148\u628a\u8fd9\u4e00\u884c\u6eda\u8fdb\u89c6\u53e3\u518d\u65ad\u8a00\u6216\u70b9\u51fb\u3002 */
    private fun scrollTo(text: String) {
        compose.awaitOne(text).performScrollTo()
        compose.waitForIdle()
    }

    @Test
    fun homeShowsGroupsStatusAndValues() {
        home()
        compose.onNodeWithText("\u4e00\u5207\u5c31\u7eea").assertIsDisplayed()
        compose.onNodeWithText("\u5e38\u7528").assertIsDisplayed()
        // \u9996\u9875\u53ea\u663e\u793a\u6a21\u578b\u3001\u624b\u673a\u64cd\u4f5c\u3001\u901a\u77e5\u548c\u7248\u672c\u7b49\u5e38\u7528\u72b6\u6001\u3002
        for (v in listOf("DeepSeek", "\u53ef\u7528", "\u6b63\u5e38", "0.1.0")) {
            scrollTo(v)
            compose.onNodeWithText(v).assertIsDisplayed()
        }
    }

    @Test
    fun homeOmitsStaticEntrySubtitles() {
        compose.setContent {
            SettingsContent(
                status = ready, androidRelease = "14", mainModel = "DeepSeek", onBack = {}, onProblem = {}, onOpenModels = {},
                onOpenCalls = {}, onOpenWechat = {}, onOpenProactive = {}, onOpenAppAccess = {}, onOpenSmsLogin = {},
                onOpenDuringWork = {}, capsuleMode = CapsuleMode.Always, onOpenCapsule = {}, onOpenNotifications = {},
                onOpenMemory = {}, onOpenBackup = {}, onOpenRecommendations = {}, onOpenPersonas = {}, onOpenAdvanced = {},
                versionName = "0.1.0", onOpenAbout = {}, onPersonalStart = {}, autoArchiveDays = 7, onOpenAutoArchive = {},
            )
        }
        val staticCopy = listOf(
            "\u6a21\u578b\u5df2\u914d\u7f6e · \u624b\u673a\u64cd\u4f5c\u53ef\u7528",
            "\u6a21\u578b\u3001\u670d\u52a1\u5546\u4e0e Token \u7528\u91cf",
            "\u5b9e\u65f6\u8bed\u97f3 · \u8fd0\u8425\u5546\u7535\u8bdd",
            "\u5728\u5fae\u4fe1\u91cc\u7ed9 Orbit \u5b89\u6392\u4efb\u52a1",
            "\u8bfb\u53d6\u6240\u9009 App \u7684\u901a\u77e5",
            "\u81ea\u4e3b\u6a21\u5f0f\u3001\u64cd\u4f5c\u8282\u594f\u3001\u6b65\u6570\u4e0a\u9650\u4e0e\u58f0\u97f3",
            "\u7528\u522b\u7684 App \u65f6\uff0c\u5728\u5c4f\u5e55\u4e0a\u770b\u4efb\u52a1\u8fdb\u5c55",
            "\u9009\u62e9 Orbit \u548c\u4f60\u8bf4\u8bdd\u7684\u65b9\u5f0f",
            "\u4ec0\u4e48\u65f6\u5019\u5f39\u51fa\u3001\u53bb\u7cfb\u7edf\u91cc\u6539",
            "\u628a\u4e2a\u4eba\u52a9\u624b\u8bbe\u4e3a Orbit \u9996\u5c4f",
            "\u8bb0\u5fc6\u3001\u6280\u80fd\u3001\u64cd\u4f5c\u8def\u7ebf\u4e0e\u7f51\u7ad9\u767b\u5f55",
            "\u628a\u5168\u90e8\u6570\u636e\u5bfc\u51fa\u6210\u4e00\u4e2a ZIP \u6587\u4ef6\uff0c\u6216\u4ece ZIP \u6062\u590d",
            "\u592a\u4e45\u6ca1\u6709\u65b0\u6d88\u606f\u7684\u5bf9\u8bdd\u81ea\u52a8\u6536\u8fdb\u5f52\u6863",
            "\u7ba1\u7406\u5e38\u7528\u4efb\u52a1\u7684\u540d\u79f0\u548c\u5185\u5bb9",
            "\u6309\u5e94\u7528\u8bbe\u7f6e\u7981\u7528\u548c\u5c4f\u5e55\u5206\u4eab\u8bb8\u53ef",
            "\u9ed8\u8ba4\u5173\u95ed · \u672c\u673a\u53ef\u4fe1\u914d\u7f6e",
            "\u6269\u5c55\u3001\u7f51\u7edc\u3001\u8fd0\u884c\u73af\u5883\u4e0e\u7ef4\u62a4",
        )
        for (text in staticCopy) compose.onAllNodesWithText(text).assertCountEquals(0)
        for (value in listOf("DeepSeek", "\u53ef\u7528", "\u6b63\u5e38", "7 \u5929", "0.1.0")) {
            scrollTo(value)
            compose.onNodeWithText(value).assertIsDisplayed()
        }
    }

    @Test
    fun homeRowsOpenTheirPages() {
        val opened = mutableListOf<String>()
        home(opened = opened)
        // \u300c\u4e3b\u52a8\u80fd\u529b\u300d\u5728\u300c\u5fae\u4fe1\u300d\u548c\u300c\u4efb\u52a1\u8fd0\u884c\u300d\u4e4b\u95f4
        for (t in listOf("\u6a21\u578b", "\u624b\u673a\u64cd\u4f5c", "\u5fae\u4fe1", "\u4e3b\u52a8\u80fd\u529b", "\u4efb\u52a1\u8fd0\u884c", "\u60ac\u6d6e\u80f6\u56ca", "\u8bed\u8a00\u4e0e\u5916\u89c2", "\u901a\u77e5", "\u8bb0\u5fc6\u4e0e\u6570\u636e", "\u5e94\u7528\u8bbf\u95ee", "\u9ad8\u7ea7\u4e0e\u5176\u4ed6", "\u5173\u4e8e Orbit")) {
            scrollTo(t)
            compose.onNodeWithText(t).performClick()
        }
        assertEquals(listOf("models", "phone", "wechat", "proactive", "work", "capsule", "language", "notifications", "memory", "access", "advanced", "about"), opened)
    }

    /** \u9ad8\u7ea7\u4e0e\u5176\u4ed6\u96c6\u4e2d\u653e\u8fde\u63a5\u3001\u7ef4\u62a4\u548c\u5de5\u7a0b\u5165\u53e3,\u5404\u884c\u4ecd\u6253\u5f00\u539f\u6765\u7684\u5b50\u9875\u3002 */
    @Test
    fun advancedRowsOpenTheirPages() {
        val opened = mutableListOf<String>()
        compose.setContent {
            AdvancedSettingsContent(
                onBack = {}, proxy = "", onOpenProxy = { opened += "proxy" },
                sandbox = SandboxStatus.Ready(network = false), onOpenSandbox = { opened += "sandbox" },
                onOpenRecovery = { opened += "recovery" },
                computerAccess = false, onOpenComputerAccess = { opened += "computer" },
                mcpServersCount = 0, onOpenMcpServers = { opened += "mcp" },
                showDeveloper = true, onOpenDeveloper = { opened += "dev" },
                onQuit = { opened += "quit" },
            )
        }
        for (t in listOf("\u7f51\u7edc\u4ee3\u7406", "\u6587\u4ef6\u4e0e\u8ba1\u7b97\u73af\u5883", "\u8fde\u63a5\u7535\u8111", "MCP \u670d\u52a1\u5668", "\u6062\u590d\u4e0e\u4fee\u590d")) {
            scrollTo(t)
            compose.onNodeWithText(t).performClick()
        }
        compose.onNodeWithText("\u5f00\u53d1\u8005\u9009\u9879").performScrollTo().performClick()
        scrollTo("\u5b8c\u5168\u9000\u51fa Orbit")
        compose.onNodeWithText("\u5b8c\u5168\u9000\u51fa Orbit").performClick()
        assertEquals(listOf("proxy", "sandbox", "computer", "mcp", "recovery", "dev", "quit"), opened)
    }

    /** \u53d1\u5e03\u7248\u7684\u9ad8\u7ea7\u4e0e\u5176\u4ed6\u91cc\u6ca1\u6709\u5f00\u53d1\u8005\u9009\u9879\u3002 */
    @Test
    fun developerRowHiddenInRelease() {
        compose.setContent { AdvancedSettingsContent(onBack = {}, showDeveloper = false) }
        compose.onAllNodesWithText("\u5f00\u53d1\u8005\u9009\u9879").assertCountEquals(0)
    }

    /** \u6709\u95ee\u9898\u65f6\u72b6\u6001\u5361\u53d8\u6210\u63d0\u793a,\u6309\u94ae\u628a\u95ee\u9898\u4ea4\u7ed9 onProblem\u3002 */
    @Test
    fun statusCardTurnsIntoFixPrompt() {
        val clicked = mutableListOf<Problem>()
        home(
            SystemStatus(34, BuiltinShellStatus.WirelessDebuggingOff, AccessibilityState.On, notificationsAllowed = true),
            onProblem = { clicked += it },
        )
        compose.onNodeWithText("\u65e0\u7ebf\u8c03\u8bd5\u5173\u7740").assertIsDisplayed()
        compose.onAllNodesWithText("\u4e00\u5207\u5c31\u7eea").assertCountEquals(0)
        compose.onNodeWithText("\u9700\u8981\u5904\u7406").assertIsDisplayed()
        compose.awaitOne("\u53bb\u6253\u5f00").performClick()
        assertEquals(listOf<Problem>(Problem.PhoneHelper(BuiltinShellStatus.WirelessDebuggingOff)), clicked)
    }

    @Test
    fun noModelAndOldSystem() {
        home(SystemStatus(30, BuiltinShellStatus.Running, AccessibilityState.EnabledNotRunning, notificationsAllowed = false), mainModel = null)
        compose.onNodeWithText("\u624b\u673a\u64cd\u4f5c\u4e0d\u53ef\u7528").assertIsDisplayed()
        compose.onNodeWithText("\u672a\u8bbe\u7f6e").assertIsDisplayed()
        compose.onNodeWithText("\u4e0d\u652f\u6301").assertIsDisplayed()
    }

    @Test
    fun phoneOpsPageShowsPermissionRowsAndPairing() {
        var repaired = 0
        compose.setContent {
            PhoneOpsScreen(
                SystemStatus(34, BuiltinShellStatus.WirelessDebuggingOff, AccessibilityState.On, notificationsAllowed = true),
                "14", onProblem = {}, onRepair = { repaired++ }, onUnpair = {}, onBack = {},
            )
        }
        compose.onNodeWithText("\u65e0\u969c\u788d\u670d\u52a1").assertIsDisplayed()
        compose.onNodeWithText("\u5df2\u5f00\u542f").assertIsDisplayed()
        compose.onNodeWithText("\u65e0\u7ebf\u8c03\u8bd5\u5df2\u5173").assertIsDisplayed()
        compose.onNodeWithText("\u5b89\u5353 14").assertIsDisplayed()
        compose.onNodeWithText(PhoneSetupCopy.usageNote(HelperRestart.None)).performScrollTo().assertExists()
        compose.onNodeWithText(PhoneSetupCopy.REPAIR).performScrollTo().performClick()
        assertEquals(1, repaired)
    }

    /** \u901a\u77e5\u9875:\u603b\u5f00\u5173\u5141\u8bb8\u3001\u4e00\u4e2a\u9891\u9053\u88ab\u8c03\u4f4e\u3001\u8fdb\u5ea6\u88ab\u5173\u65f6,\u5404\u884c\u663e\u793a\u72b6\u6001,\u70b9\u5404\u884c\u4ea4\u7ed9 onFix\u3002 */
    @Test
    fun notificationsPageShowsChannelsAndOpensThem() {
        val fixes = mutableListOf<Fix>()
        compose.setContent {
            NotificationsScreen(
                ready.copy(attentionImportance = 4, resultImportance = 2, progressImportance = 0), onFix = { fixes += it }, onBack = {},
            )
        }
        compose.onNodeWithText("\u5df2\u5141\u8bb8").assertIsDisplayed()
        compose.onNodeWithText("\u9700\u8981\u4f60\u63a5\u7ba1\u3001\u786e\u8ba4\u3001\u56de\u7b54\u65f6").assertIsDisplayed()
        compose.onNodeWithText("\u4f1a\u5f39\u51fa").assertIsDisplayed()
        compose.onNodeWithText("\u53ea\u8fdb\u901a\u77e5\u680f").assertIsDisplayed()
        compose.onNodeWithText("\u5df2\u5173\u95ed").assertIsDisplayed()
        compose.onNodeWithText(StatusCopy.NOTIF_FOOTER).assertExists()
        compose.onNodeWithText("\u5b9e\u65f6\u4efb\u52a1\u901a\u77e5").assertDoesNotExist()
        compose.onNodeWithText("\u9700\u8981\u4f60\u5904\u7406").performClick()
        compose.onNodeWithText("\u4efb\u52a1\u7ed3\u679c").performClick()
        compose.onNodeWithText("\u4efb\u52a1\u8fdb\u5ea6").performClick()
        assertEquals(listOf(Fix.OpenAttentionChannel, Fix.OpenResultChannel, Fix.OpenProgressChannel), fixes)
    }

    @Test
    fun notificationsPageOpensLiveUpdatesOnAndroid16() {
        val fixes = mutableListOf<Fix>()
        compose.setContent { NotificationsScreen(ready.copy(sdkInt = 36), onFix = { fixes += it }, onBack = {}) }
        compose.onNodeWithText("\u5b9e\u65f6\u4efb\u52a1\u901a\u77e5").performScrollTo().performClick()
        assertEquals(listOf(Fix.OpenLiveTaskSettings), fixes)
    }

    /** \u603b\u5f00\u5173\u5173\u7740:\u7ed9\u300c\u53bb\u6253\u5f00\u300d,\u4e09\u4e2a\u9891\u9053\u90fd\u663e\u793a\u5df2\u5173\u95ed\u3002 */
    @Test
    fun notificationsPageWhenAppOff() {
        val fixes = mutableListOf<Fix>()
        compose.setContent { NotificationsScreen(ready.copy(notificationsAllowed = false), onFix = { fixes += it }, onBack = {}) }
        compose.onAllNodesWithText("\u5df2\u5173\u95ed").assertCountEquals(3)
        compose.onNodeWithText("\u53bb\u6253\u5f00").performClick()
        assertEquals(listOf(Fix.AllowNotifications), fixes)
    }

    @Test
    fun unpairAsksFirst() {
        var unpaired = 0
        compose.setContent { PhoneOpsScreen(ready, "14", onProblem = {}, onRepair = {}, onUnpair = { unpaired++ }, onBack = {}) }
        compose.onNodeWithText(PhoneSetupCopy.UNPAIR).performScrollTo().performClick()
        assertEquals(0, unpaired)
        compose.clickInDialog(PhoneSetupCopy.UNPAIR_CONFIRM)
        assertEquals(1, unpaired)
    }

    /** \u5e76\u884c\u5f00\u5173\u6253\u5f00\u3001\u4f46\u8bbe\u5907\u4e0d\u652f\u6301\u65f6:\u8fd9\u4e00\u884c\u7070\u6389,\u5199\u660e\u539f\u56e0,\u4e0d\u7ed9\u52a0\u51cf\u3002 */
    @Test
    fun parallelDisabledShowsReason() {
        compose.setContent {
            DuringWorkScreen(
                keepScreenOn = true, onKeepScreenOn = {}, muteTarget = true, onMuteTarget = {},
                parallel = ParallelSetting(2, ParallelCapability.detect(33, lowRam = false, userMax = 2, secondDisplayFailed = false)),
                onParallelMax = {}, onBack = {},
            )
        }
        compose.onNodeWithText("\u540c\u65f6\u8fdb\u884c\u7684\u4efb\u52a1").assertIsDisplayed()
        compose.onNodeWithText("\u5b89\u5353 14 \u4ee5\u4e0a\u624d\u652f\u6301\u540c\u65f6\u8fdb\u884c\u591a\u4e2a\u4efb\u52a1").assertIsDisplayed()
        compose.onNodeWithText("1 \u4e2a").assertIsDisplayed()
        compose.onNodeWithText("+").assertDoesNotExist()
    }

    @Test
    fun parallelMaxAdjustable() {
        val picked = mutableListOf<Int>()
        var max by mutableStateOf(2)
        compose.setContent {
            DuringWorkScreen(
                keepScreenOn = true, onKeepScreenOn = {}, muteTarget = true, onMuteTarget = {},
                parallel = ParallelSetting(max, ParallelCapability.detect(34, lowRam = false, userMax = max, secondDisplayFailed = false)),
                onParallelMax = { max = it; picked += it }, onBack = {},
            )
        }
        compose.onNodeWithText("\u5c4f\u5e55\u4fdd\u6301\u5e38\u4eae").assertIsDisplayed()
        compose.onNodeWithText("2 \u4e2a").assertIsDisplayed()
        compose.onNodeWithText("+").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("3 \u4e2a").assertIsDisplayed()
        compose.onNodeWithText("−").performClick()
        assertEquals(listOf(3, 2), picked)
    }

    @Test
    fun duringWorkWithoutParallelHasNoParallelRow() {
        compose.setContent {
            DuringWorkScreen(true, {}, true, {}, parallel = null, onParallelMax = {}, onBack = {})
        }
        compose.onNodeWithText("\u88ab\u64cd\u4f5c\u7684 App \u9759\u97f3").assertIsDisplayed()
        compose.onAllNodesWithText("\u540c\u65f6\u8fdb\u884c\u7684\u4efb\u52a1").assertCountEquals(0)
    }

    /** \u300c\u5e72\u6d3b\u65f6\u300d\u4e24\u9879\u9ed8\u8ba4\u5f00\u7740,\u7528\u6237\u53ef\u4ee5\u5173:\u70b9\u4e86\u5f00\u5173\u56de\u8c03\u65b0\u503c\u3002 */
    @Test
    fun duringWorkTogglesCanBeTurnedOff() {
        val changes = mutableListOf<String>()
        compose.setContent {
            DuringWorkScreen(
                keepScreenOn = true, onKeepScreenOn = { changes += "screen:$it" },
                muteTarget = true, onMuteTarget = { changes += "mute:$it" },
                parallel = null, onParallelMax = {}, onBack = {},
            )
        }
        compose.onNodeWithTag("work-keep-screen-on").performClick()
        compose.onNodeWithTag("work-mute-target").performClick()
        assertEquals(listOf("screen:false", "mute:false"), changes)
    }

    /** \u5e72\u6d3b\u65f6 › \u64cd\u4f5c\u8282\u594f:\u5feb\u3001\u6807\u51c6(\u9ed8\u8ba4)\u3001\u50cf\u4eba\u4e09\u9009\u4e00,\u70b9\u4e86\u56de\u8c03\u65b0\u503c\u3002 */
    @Test
    fun operatingPaceIsOneChoiceOfThree() {
        val picked = mutableListOf<OperatingPace>()
        compose.setContent {
            DuringWorkScreen(true, {}, true, {}, parallel = null, onParallelMax = {}, onBack = {}, onOperatingPace = { picked += it })
        }
        compose.onNodeWithText("\u64cd\u4f5c\u8282\u594f").assertIsDisplayed()
        compose.onNodeWithText("\u5feb").assertIsDisplayed()
        compose.onNodeWithText("\u6807\u51c6\uff08\u9ed8\u8ba4\uff09").assertIsDisplayed()
        compose.onNodeWithText("\u50cf\u4eba").performClick()
        compose.onNodeWithText("\u5feb").performClick()
        assertEquals(listOf(OperatingPace.HUMAN, OperatingPace.FAST), picked)
    }

    /** \u9996\u9875\u300c\u60ac\u6d6e\u80f6\u56ca\u300d\u4e00\u884c\u5199\u7740\u5f53\u524d\u7684\u9009\u62e9\u3002 */
    @Test
    fun capsuleRowShowsCurrentChoice() {
        compose.setContent {
            SettingsContent(status = ready, androidRelease = "14", mainModel = "m", onBack = {}, onProblem = {}, onOpenModels = {}, capsuleMode = CapsuleMode.Always)
        }
        compose.awaitOne("\u4e00\u76f4\u663e\u793a").assertIsDisplayed()
    }

    /** \u60ac\u6d6e\u80f6\u56ca\u5b50\u9875\u4e09\u9009\u4e00,\u9009\u4e86\u56de\u8c03\u65b0\u503c;\u9875\u811a\u8bf4\u660e\u7528\u7684\u662f\u65e0\u969c\u788d\u670d\u52a1\u3002 */
    @Test
    fun capsulePageOffersThreeChoices() {
        var mode by mutableStateOf(CapsuleMode.DuringTasks)
        val picked = mutableListOf<CapsuleMode>()
        compose.setContent { CapsuleScreen(mode, onMode = { picked += it; mode = it }, onBack = {}) }
        compose.awaitOne("\u6709\u4efb\u52a1\u65f6\u663e\u793a").assertIsDisplayed()
        compose.onNodeWithText("\u5173\u95ed").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("\u8d34\u8fb9\u81ea\u52a8\u9690\u85cf").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("\u5168\u5c4f\u65f6\u9690\u85cf\u80f6\u56ca").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("\u5141\u8bb8\u6dfb\u52a0\u5230\u5feb\u6377\u8bbe\u7f6e").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("\u51e0\u79d2\u6ca1\u78b0\u540e\u7684\u663e\u793a\u7a0b\u5ea6", substring = true).assertDoesNotExist()
        compose.onNodeWithText("\u524d\u53f0\u5e94\u7528\u94fa\u6ee1\u5c4f\u5e55", substring = true).assertDoesNotExist()
        // \u811a\u6ce8\u5728\u4e09\u4e2a\u9009\u9879\u4e0b\u9762,\u77ee\u5c4f\u6216\u5927\u5b57\u53f7\u65f6\u8981\u6eda\u4e00\u4e0b\u624d\u770b\u5f97\u5230
        compose.onNodeWithText("\u65e0\u969c\u788d\u670d\u52a1", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("\u4e00\u76f4\u663e\u793a").performScrollTo().performClick()
        compose.onNodeWithText("\u5173\u95ed").performScrollTo().performClick()
        assertEquals(listOf(CapsuleMode.Always, CapsuleMode.Off), picked)
    }

    /** \u300c\u5168\u90e8\u6e05\u9664\u300d\u5148\u95ee\u4e00\u53e5;\u786e\u8ba4\u540e\u6e05\u7a7a,\u6761\u6570\u53d8\u6210 0\u3001\u6309\u94ae\u6d88\u5931;\u53d6\u6d88\u5219\u4e0d\u52a8\u3002 */
    @Test
    fun clearRoutesAsksThenEmpties() {
        var routes by mutableStateOf(3)
        var cleared = 0
        compose.setContent { RoutesScreen(routes, onClear = { cleared++; routes = 0 }, onBack = {}) }
        compose.onNodeWithText("\u5df2\u8bb0\u4f4f\u7684\u64cd\u4f5c\u8def\u7ebf").assertIsDisplayed()
        compose.onNodeWithText("3 \u6761", substring = true).assertIsDisplayed()
        compose.onNodeWithText("\u5168\u90e8\u6e05\u9664").performClick()
        compose.clickInDialog("\u53d6\u6d88")
        assertEquals(0, cleared)
        compose.onNodeWithText("\u5168\u90e8\u6e05\u9664").performClick()
        compose.awaitOne("\u6e05\u9664\u5168\u90e8\u5df2\u8bb0\u4f4f\u7684\u64cd\u4f5c\u8def\u7ebf?", inDialog = true).assertIsDisplayed()
        compose.clickInDialog("\u6e05\u9664")
        assertEquals(1, cleared)
        compose.onNodeWithText("0 \u6761", substring = true).assertIsDisplayed()
        compose.onNodeWithText("\u5168\u90e8\u6e05\u9664").assertDoesNotExist()
    }

    /** \u5f00\u53d1\u8005\u9009\u9879:\u516b\u4e2a\u5f00\u5173\u5206\u901f\u5ea6\u3001\u5b9e\u9a8c\u4e24\u7ec4,\u70b9\u4e00\u4e0b\u6253\u5f00\u5bf9\u5e94\u90a3\u4e00\u9879\u3002 */
    @Test
    fun developerOptionsHasTwoGroupsAndToggles() {
        val changed = mutableListOf<SpeedFlags>()
        var flags by mutableStateOf(SpeedFlags.OFF)
        compose.setContent { DeveloperOptionsScreen(flags, onSpeed = { flags = it; changed += it }, onBack = {}) }
        compose.onNodeWithText("\u901f\u5ea6").assertIsDisplayed()
        for (t in listOf("\u5148\u8bfb\u5143\u7d20\uff0c\u5fc5\u8981\u65f6\u770b\u56fe", "\u64cd\u4f5c\u540e\u5e26\u56de\u5c4f\u5e55\u53d8\u5316", "\u6709\u628a\u63e1\u65f6\u8fde\u505a\u51e0\u6b65", "\u76f4\u63a5\u6253\u5f00\u8981\u53bb\u7684\u9875\u9762", "\u7b80\u5355\u6b65\u9aa4\u4ea4\u7ed9\u8f7b\u91cf\u6a21\u578b")) {
            scrollTo(t)
            compose.onNodeWithText(t).assertIsDisplayed()
        }
        scrollTo("\u5b9e\u9a8c")
        compose.onNodeWithText("\u5b9e\u9a8c").assertIsDisplayed()
        scrollTo("\u7167\u7740\u4e0a\u6b21\u7684\u505a\u6cd5\u505a")
        compose.onNodeWithText("\u7167\u7740\u4e0a\u6b21\u7684\u505a\u6cd5\u505a").performClick()
        assertEquals(listOf(SpeedFlags(replay = true)), changed)
        scrollTo("\u4e0d\u540c\u5bf9\u8bdd\u540c\u65f6\u8fdb\u884c")
        scrollTo("\u957f\u4efb\u52a1\u7684\u6458\u8981\u5206\u6761\u5199")
        compose.onNodeWithText("\u957f\u4efb\u52a1\u7684\u6458\u8981\u5206\u6761\u5199").assertIsDisplayed()
    }

    @Test
    fun deviceFilesExperimentalSwitchToggles() {
        val toggled = mutableListOf<Boolean>()
        var enabled by mutableStateOf(false)
        compose.setContent {
            DeveloperOptionsScreen(SpeedFlags.OFF, onSpeed = {}, onBack = {}, deviceFiles = enabled,
                onDeviceFiles = { enabled = it; toggled += it })
        }
        scrollTo("\u5bfc\u5165\u624b\u673a\u6587\u4ef6")
        compose.onNodeWithTag("dev-device-files").assertIsOff().performClick()
        compose.onNodeWithTag("dev-device-files").assertIsOn()
        compose.onNodeWithText("\u5bfc\u5165\u624b\u673a\u6587\u4ef6").performClick()
        compose.onNodeWithTag("dev-device-files").assertIsOff()
        assertEquals(listOf(true, false), toggled)
    }

    /** \u300c\u81ea\u4e3b\u6a21\u5f0f\u300d\u5728\u4efb\u52a1\u8fd0\u884c\u6700\u524d\u9762,\u9ed8\u8ba4\u5173;\u70b9\u5f00\u5173\u6216\u6574\u884c\u90fd\u5207\u6362\u3002 */
    @Test
    fun autonomousSwitchComesFirstAndToggles() {
        val toggled = mutableListOf<Boolean>()
        var on by mutableStateOf(false)
        compose.setContent {
            DuringWorkScreen(
                keepScreenOn = true, onKeepScreenOn = {}, muteTarget = true, onMuteTarget = {},
                parallel = null, onParallelMax = {}, onBack = {}, autonomous = on, onAutonomous = { toggled += it; on = it },
            )
        }
        compose.onNodeWithText(AutonomyCopy.GROUP).assertIsDisplayed()
        compose.onNodeWithText(AutonomyCopy.TITLE).assertIsDisplayed()
        compose.onNodeWithTag("work-autonomous").assertIsOff().performClick()
        compose.onNodeWithTag("work-autonomous").assertIsOn()
        compose.onNodeWithText(AutonomyCopy.TITLE).performClick()
        compose.onNodeWithTag("work-autonomous").assertIsOff()
        assertEquals(listOf(true, false), toggled)
    }

    /** \u300c\u770b\u56fe\u5b9a\u4f4d\u5df2\u9a8c\u8bc1\u300d\u632a\u5230\u5f00\u53d1\u8005\u9009\u9879:\u6709\u770b\u56fe\u6a21\u578b\u624d\u51fa\u73b0,\u70b9\u4e86\u5207\u6362\u3002 */
    @Test
    fun groundingSwitchShowsOnlyWithVisionModel() {
        val toggled = mutableListOf<Boolean>()
        var grounding by mutableStateOf<GroundingSetting?>(null)
        compose.setContent {
            DeveloperOptionsScreen(SpeedFlags.OFF, onSpeed = {}, onBack = {}, grounding = grounding, onGrounding = { toggled += it })
        }
        compose.onNodeWithText(GroundingCopy.TITLE).assertDoesNotExist()
        grounding = GroundingSetting("qwen-vl-max", verified = false)
        scrollTo(GroundingCopy.TITLE)
        compose.onNodeWithText(GroundingCopy.TITLE).performClick()
        assertEquals(listOf(true), toggled)
    }

    private class Calls { var reset = 0; val network = mutableListOf<Boolean>() }

    private fun advanced(status: SandboxStatus, network: Boolean = false, isolationIssue: Boolean = false): Calls {
        val c = Calls()
        compose.setContent {
            Column {
                AdvancedSection(
                    status = status, networkAllowed = network, isolationIssue = isolationIssue,
                    onNetworkChange = { c.network += it }, onReset = { c.reset++ },
                )
            }
        }
        return c
    }

    @Test
    fun unsupportedHidesAdvanced() {
        advanced(SandboxStatus.Unsupported("\u6b64\u8bbe\u5907\u4e0d\u652f\u6301(\u9700\u8981 arm64)"))
        compose.onAllNodesWithText(SandboxCopy.NETWORK_TITLE).assertCountEquals(0)
        compose.onAllNodesWithText("\u91cd\u7f6e\u8fd0\u884c\u73af\u5883").assertCountEquals(0)
    }

    @Test
    fun advancedHasNoInstallOrSandboxWording() {
        advanced(SandboxStatus.NotInstalled)
        compose.onNodeWithText(SandboxCopy.NETWORK_TITLE).assertIsDisplayed()
        compose.onNodeWithText("\u91cd\u7f6e\u8fd0\u884c\u73af\u5883").assertIsDisplayed()
        for (t in listOf("\u6c99\u7bb1", "\u5b89\u88c5\u6c99\u7bb1", "\u8f6f\u4ef6\u6e90", "\u6e05\u7a7a\u5de5\u4f5c\u533a")) compose.onAllNodesWithText(t, substring = true).assertCountEquals(0)
    }

    @Test
    fun resetAsksFirst() {
        val c = advanced(SandboxStatus.Ready(network = false))
        compose.onNodeWithText("\u91cd\u7f6e\u8fd0\u884c\u73af\u5883").performClick()
        assertEquals(0, c.reset)
        compose.onNodeWithText(SandboxCopy.RESET_BODY).assertIsDisplayed()
        compose.onNodeWithText("\u53d6\u6d88").performClick()
        assertEquals(0, c.reset)
        compose.onNodeWithText("\u91cd\u7f6e\u8fd0\u884c\u73af\u5883").performClick()
        compose.onNodeWithText("\u91cd\u7f6e").performClick()
        assertEquals(1, c.reset)
    }

    @Test
    fun isolationIssueShown() {
        advanced(SandboxStatus.Ready(network = true), network = true, isolationIssue = true)
        compose.onNodeWithText(SandboxCopy.NETWORK_EXPLAIN).assertIsDisplayed()
        compose.onNodeWithText(SandboxCopy.ISOLATION_UNAVAILABLE).assertIsDisplayed()
    }

    @Test
    fun networkToggleReportsChange() {
        val c = advanced(SandboxStatus.Ready(network = false))
        compose.onNodeWithTag("sandbox-network").performClick()
        assertTrue(c.network == listOf(true))
    }

    /** \u5df2\u7528\u7a7a\u95f4:\u6bcf\u4e2a\u5bf9\u8bdd\u7684\u5de5\u4f5c\u533a\u4e00\u884c;\u6709\u4efb\u52a1\u5728\u8dd1\u7684\u5199\u660e\u4e0d\u80fd\u6e05\u3001\u70b9\u4e0d\u52a8;\u6e05\u7406\u5148\u786e\u8ba4,\u786e\u8ba4\u540e\u624d\u56de\u8c03\u3002 */
    @Test
    fun usageClearsAWorkspaceOnlyAfterConfirming() {
        val usage = com.orbit.assistant.cap.sandbox.SandboxUsage(
            runtime = 300L shl 20, skills = 2L shl 20,
            workspaces = listOf(
                com.orbit.assistant.cap.sandbox.WorkspaceUsage("c-a", "a", "\u67e5\u5feb\u9012", 5L shl 20, busy = true),
                com.orbit.assistant.cap.sandbox.WorkspaceUsage("c-b", "b", "\u6574\u7406\u8868\u683c", 1L shl 20, busy = false),
                com.orbit.assistant.cap.sandbox.WorkspaceUsage("c-gone", null, null, 1024, busy = false),
            ),
        )
        val cleared = mutableListOf<String>()
        var all = 0
        compose.setContent {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                AdvancedSection(
                    status = SandboxStatus.Ready(network = false), networkAllowed = false, isolationIssue = false,
                    onNetworkChange = {}, onReset = {}, usage = usage,
                    onClearWorkspace = { cleared += it.dirName }, onClearAll = { all++ },
                )
            }
        }
        compose.onNodeWithText(SandboxCopy.USAGE_TITLE).assertExists()
        compose.onNodeWithText("\u5df2\u5220\u9664\u7684\u5bf9\u8bdd").assertExists()
        compose.onNodeWithText("\u8fd9\u4e2a\u5bf9\u8bdd\u6709\u4efb\u52a1\u5728\u8dd1\uff0c\u6682\u65f6\u4e0d\u80fd\u6e05\u7406").assertExists()
        compose.onNodeWithText("\u67e5\u5feb\u9012").performScrollTo().performClick()
        compose.onAllNodesWithText(SandboxCopy.CLEAR_TITLE).assertCountEquals(0)
        compose.onNodeWithText("\u6574\u7406\u8868\u683c").performScrollTo().performClick()
        compose.onNodeWithText(SandboxCopy.CLEAR_TITLE).assertIsDisplayed()
        assertEquals(emptyList<String>(), cleared)
        compose.onNodeWithText(SandboxCopy.CLEAR).performClick()
        assertEquals(listOf("c-b"), cleared)
        compose.onNodeWithText(SandboxCopy.CLEAR_ALL).performScrollTo().performClick()
        compose.onNodeWithText(SandboxCopy.CLEAR_ALL_BODY).assertIsDisplayed()
        compose.onNodeWithText(SandboxCopy.CLEAR).performClick()
        assertEquals(1, all)
    }

    @Test
    fun phoneOpsPageShowsShizukuStatusTransportChipsAndGuide() {
        var statusState by mutableStateOf(
            ready.copy(
                shellTransport = ShellTransport.Auto,
                shizuku = ShizukuPlatformState(installed = false, running = false, permissionGranted = false),
                wirelessPaired = false,
            ),
        )
        var selectedTransport: ShellTransport? = null
        var grants = 0
        var guides = 0
        var refreshes = 0
        compose.setContent {
            PhoneOpsScreen(
                status = statusState,
                androidRelease = "14",
                onProblem = {},
                onRepair = {},
                onUnpair = {},
                onBack = {},
                onSelectTransport = { selectedTransport = it; statusState = statusState.copy(shellTransport = it) },
                onGrantShizuku = { grants++ },
                onOpenShizukuGuide = { guides++ },
                onRefreshShizuku = { refreshes++ },
            )
        }
        compose.onNodeWithTag("phone-shizuku-status").assertExists()
        compose.onNodeWithText("Not installed").assertExists()
        compose.onNodeWithTag("phone-shizuku-guide").performScrollTo().performClick()
        assertEquals(1, guides)

        compose.onNodeWithTag("phone-transport-Shizuku").performScrollTo().performClick()
        assertEquals(ShellTransport.Shizuku, selectedTransport)

        statusState = statusState.copy(
            shizuku = ShizukuPlatformState(installed = true, running = false, permissionGranted = false),
        )
        compose.onNodeWithText("Installed · Not running").assertExists()
        compose.onNodeWithTag("phone-shizuku-guide").performScrollTo().assertExists()

        statusState = statusState.copy(
            shizuku = ShizukuPlatformState(installed = true, running = true, permissionGranted = false),
        )
        compose.onNodeWithText("Running · Permission needed").assertExists()
        compose.onNodeWithTag("phone-shizuku-guide").assertDoesNotExist()
        compose.onNodeWithTag("phone-shizuku-action").performScrollTo().performClick()
        assertEquals(1, grants)

        statusState = statusState.copy(
            shizuku = ShizukuPlatformState(installed = true, running = true, permissionGranted = true),
        )
        compose.onNodeWithText("Running · Permission granted").assertExists()
        assertTrue(refreshes >= 1)
    }

    /** \u624b\u673a\u64cd\u4f5c:\u672f\u8bed\u526f\u6807\u9898\u3001\u4fee\u590d\u8fde\u63a5\u7684\u76ee\u5f55\u8bf4\u660e\u5220\u6389,\u7cfb\u7edf\u7248\u672c\u7528\u7248\u672c\u53f7\u66ff\u4ee3\u300c\u6ee1\u8db3\u300d,\u5371\u9669\u540e\u679c\u8bf4\u660e\u4fdd\u7559\u3002 */
    @Test
    fun phoneOpsOmitsRedundantSubtitles() {
        compose.setContent { PhoneOpsScreen(ready, "14", onProblem = {}, onRepair = {}, onUnpair = {}, onBack = {}) }
        compose.onAllNodesWithText("\u8bfb\u53d6\u548c\u64cd\u4f5c", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("\u6362\u4e86\u624b\u673a\u8bbe\u7f6e", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("\u6ee1\u8db3").assertCountEquals(0)
        compose.onNodeWithText("\u5b89\u5353 14").assertIsDisplayed()
    }

    /** Shizuku \u5c31\u7eea\u65f6\u8bca\u65ad\u8bfb\u76d8\u9690\u85cf,\u672a\u5c31\u7eea\u65f6\u4ecd\u51fa\u73b0\u3002 */
    @Test
    fun phoneOpsShizukuReadyHidesDiagnostic() {
        var status by mutableStateOf(ready.copy(shizuku = ShizukuPlatformState(installed = true, running = true, permissionGranted = true)))
        compose.setContent { PhoneOpsScreen(status, "14", onProblem = {}, onRepair = {}, onUnpair = {}, onBack = {}) }
        compose.onAllNodesWithText("\u5df2\u5b89\u88c5", substring = true).assertCountEquals(0)
        status = status.copy(shizuku = ShizukuPlatformState(installed = false, running = false, permissionGranted = false))
        compose.onAllNodesWithText("\u5df2\u5b89\u88c5", substring = true).assertCountEquals(1)
    }

    /** \u4efb\u52a1\u8fd0\u884c:\u76f4\u767d\u5f00\u5173\u4e0e\u8d39\u7528\u8bf4\u660e\u7684\u526f\u6807\u9898\u5220\u6389;4 \u4e2a\u4e0a\u9650\u503c\u4ecd\u663e\u793a(\u79fb\u5230\u884c\u5c3e)\u3002 */
    @Test
    fun duringWorkOmitsRedundantSubtitles() {
        compose.setContent {
            DuringWorkScreen(true, {}, true, {}, parallel = null, onParallelMax = {}, onBack = {},
                stepLimit = null, triggerRunMinutes = null, sandboxBudgetMinutes = 30, tokenBudget = null)
        }
        for (t in listOf("\u5c4f\u5e55\u4e0d\u7184\u706d", "\u4e0d\u51fa\u58f0", "\u6309\u4eba\u6c11\u5e01\u4f30\u7b97", "\u5728\u5c0f\u7a97\u91cc\u70b9")) {
            compose.onAllNodesWithText(t, substring = true).assertCountEquals(0)
        }
        // 4 \u4e2a\u4e0a\u9650\u503c\u4ecd\u663e\u793a:\u6b65\u6570/\u5b9a\u65f6/Token \u662f\u300c\u4e0d\u9650\u5236\u300d,\u6c99\u7bb1\u662f\u300c30 \u5206\u949f\u300d
        compose.onAllNodesWithText("\u4e0d\u9650\u5236").assertCountEquals(3)
        compose.onNodeWithText("30 \u5206\u949f").performScrollTo().assertIsDisplayed()
    }

    /** \u901a\u77e5:\u603b\u5f00\u5173\u4e0e\u514d\u6253\u6270\u7684\u590d\u8ff0\u8bf4\u660e\u5220\u6389,\u9891\u9053\u89e6\u53d1\u65f6\u673a\u4fdd\u7559\u3002 */
    @Test
    fun notificationsOmitsRedundantSubtitles() {
        compose.setContent { NotificationsScreen(ready, onFix = {}, onBack = {}) }
        compose.onAllNodesWithText("\u5141\u8bb8 Orbit \u53d1\u901a\u77e5").assertCountEquals(0)
        compose.onAllNodesWithText("\u9759\u9ed8\u663e\u793a\u5728\u901a\u77e5\u680f", substring = true).assertCountEquals(0)
        compose.onNodeWithText("\u9700\u8981\u4f60\u63a5\u7ba1\u3001\u786e\u8ba4\u3001\u56de\u7b54\u65f6").assertIsDisplayed()
    }

    /** \u60ac\u6d6e\u80f6\u56ca:\u4e24\u6761\u6ed1\u6746\u8bf4\u660e\u5220\u6389,\u4e09\u6a21\u5f0f\u5dee\u5f02\u8bf4\u660e\u4fdd\u7559\u3002 */
    @Test
    fun capsuleOmitsSliderDetails() {
        compose.setContent { CapsuleScreen(CapsuleMode.DuringTasks, onMode = {}, onBack = {}) }
        compose.onAllNodesWithText("\u51e0\u79d2\u6ca1\u78b0\u540e", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("\u6574\u4f53\u7f29\u653e", substring = true).assertCountEquals(0)
        compose.onNodeWithText("\u6709\u4efb\u52a1\u65f6\u663e\u793a").assertIsDisplayed()
    }

    /** \u9ad8\u7ea7:\u7f51\u9875\u641c\u7d22\u7684\u76ee\u5f55\u8bf4\u660e\u5220\u6389(\u884c\u5c3e\u503c\u4ecd\u663e\u793a)\u3002 */
    @Test
    fun advancedOmitsWebSearchSubtitle() {
        compose.setContent { AdvancedSettingsContent(onBack = {}, webSearch = WebSearchConfig(), onOpenWebSearch = {}) }
        compose.onAllNodesWithText("\u53ef\u9009\u641c\u7d22\u670d\u52a1", substring = true).assertCountEquals(0)
        compose.onNodeWithText("\u7f51\u9875\u641c\u7d22").assertExists()
    }
}

