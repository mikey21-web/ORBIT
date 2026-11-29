package com.orbit.assistant.acceptance

import android.app.UiAutomation
import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.DeviceTaskState
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.R
import com.orbit.assistant.browser.PageAskModel
import com.orbit.assistant.browser.PageConversations
import com.orbit.assistant.browser.UserBrowser
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.cap.phone.a11y.DeviceSupport.sh
import com.orbit.assistant.core.agent.AttachedPage
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.cap.phone.OperatingPace
import com.orbit.assistant.core.frontdesk.DeskTaskPhase
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.memory.MemoryRuntime
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.settings.ProviderConfig
import com.orbit.assistant.settings.ProviderPresets
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.RoleChoice
import com.orbit.assistant.settings.apiKey
import com.orbit.assistant.settings.choose
import com.orbit.assistant.settings.configFor
import com.orbit.assistant.settings.save
import com.orbit.assistant.task.TaskEnvironment
import com.orbit.assistant.task.TaskRun
import com.orbit.assistant.task.TaskService
import com.orbit.assistant.task.testTasks
import com.orbit.assistant.ui.MainActivity
import com.orbit.assistant.ui.appString
import com.orbit.assistant.ui.awaitOne
import com.orbit.assistant.ui.typeAndSend
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * \u771f\u673a\u9a8c\u6536:\u7528\u8bbe\u7f6e\u91cc\u914d\u597d\u7684\u771f\u5b9e\u6a21\u578b\u8dd1\u4e00\u4e2a\u4efb\u52a1,\u53ea\u5728\u663e\u5f0f\u4f20\u53c2\u65f6\u8fd0\u884c,\u5e73\u65f6\u6574\u5957\u6d4b\u8bd5\u91cc\u4f1a\u88ab\u8df3\u8fc7\u3002
 *
 * - \u914d\u6a21\u578b(Key \u53ea\u7ecf\u53c2\u6570\u4f20\u5165,\u5199\u8fdb App \u81ea\u5df1\u7684\u52a0\u5bc6\u5b58\u50a8,\u4e0d\u843d\u522b\u5904):
 *   `-e liveKey <key> -e liveBaseUrl <url> -e liveModel <model> [-e liveId <id>]`,\u8fd0\u884c [configureProvider]\u3002
 * - \u5207\u4e3b\u6a21\u578b:`-e liveMain <id>`,\u540c\u6837\u8fd0\u884c [configureProvider]\u3002
 * - \u8dd1\u4efb\u52a1:`-e liveGoal <\u76ee\u6807> -e liveRun <\u8bb0\u5f55\u76ee\u5f55\u540d> [-e liveTimeoutSec 600] [-e liveOnTakeover cancel|handback]
 *   [-e livePace fast|standard|human] [-e liveMoveAwayAtStep N] [-e liveCancelAtStep N]`,\u8fd0\u884c [runGoal]\u3002\u7ecf\u7531\u771f\u5b9e\u754c\u9762:\u5728\u8f93\u5165\u6846\u91cc\u5199\u76ee\u6807\u3001\u70b9\u53d1\u9001\u3002
 *   liveCancelAtStep:\u5230\u7b2c N \u6b65\u65f6\u50cf\u70b9\u505c\u6b62\u952e\u4e00\u6837\u505c\u6389\u4efb\u52a1,\u518d\u7b49\u505c\u6b62\u540e\u7684\u4ea4\u4ee3\u8bb0\u8fdb\u5bf9\u8bdd(\u5199\u8fdb result.txt \u7684 summary)\u3002
 *   `-e liveKeepCheckSec N`:\u4efb\u52a1\u7ed3\u675f\u540e\u770b\u6709\u6ca1\u6709\u7559\u5728\u540e\u53f0\u8fd0\u884c\u7684\u90a3\u4e00\u9875(web_keep_open),\u6709\u5c31\u9694 N \u79d2\u8bfb\u4e24\u6b21\u9875\u9762\u91cc\u7684\u5a92\u4f53\u64ad\u653e\u8fdb\u5ea6
 *   (video/audio \u7684 currentTime,\u540c\u6e90\u7684\u624d\u8bfb\u5f97\u5230)\u548c\u4e00\u4e2a\u53ea\u8ba1\u6570\u7684\u8ba1\u65f6\u5668,\u5199\u8fdb result.txt \u7684 kept*(keptPage\u3001keptMediaAdvanced\u3001
 *   keptTimerAdvanced\u3001keptNotification),\u518d\u5b58\u4e00\u5f20\u5b83\u7684\u753b\u9762 kept-frame.png;\u90a3\u4e00\u9875\u4e0d\u5173,\u7559\u7740\u7ed9\u4eba\u770b\u3002
 *   livePace:\u5728 App \u91cc\u64cd\u4f5c\u7684\u8282\u594f fast / standard / human(\u7f3a\u7701 fast,\u8dd1\u5f97\u5feb;\u4e0d\u6539\u8bbe\u7f6e\u91cc\u7684),\u6bd4\u8f83\u5feb\u6162\u65f6\u4f20 standard\u3002
 *   liveMoveAwayAtStep:\u5230\u7b2c N \u6b65\u65f6\u628a\u865a\u62df\u5c4f\u4e0a\u7684 App \u632a\u5230\u4e3b\u5c4f(\u6a21\u62df\u7528\u6237\u5728\u4e3b\u5c4f\u6253\u5f00\u4e86\u540c\u4e00\u4e2a App),
 *   \u8bb0\u4e0b\u6682\u505c\u72b6\u6001\u548c\u901a\u77e5,\u51e0\u79d2\u540e\u50cf\u70b9\u901a\u77e5\u4e0a\u7684\u300c\u7ee7\u7eed\u300d\u4e00\u6837\u6062\u590d\u3002
 *
 * - \u5728\u6d4f\u89c8\u5668\u9875\u4e0a\u95ee:`-e liveUrl <\u7f51\u5740> -e liveGoal <\u95ee\u9898> -e liveRun <\u8bb0\u5f55\u76ee\u5f55\u540d> [-e liveTimeoutSec 600] [-e liveDesktop true]
 *   [-e liveNew true] [-e liveTouchAtStep N -e liveResumeAfterSec S] [-e liveOnTakeover cancel|handback]`,\u8fd0\u884c [runPageAsk]\u3002
 *   \u7ecf\u7531\u771f\u5b9e\u754c\u9762:\u4fa7\u680f\u8fdb\u6d4f\u89c8\u5668,\u6253\u5f00\u7f51\u5740(liveDesktop \u65f6\u6362\u6210\u7535\u8111\u7248),\u7b49\u9875\u9762\u52a0\u8f7d\u5b8c,\u5728\u7f51\u9875\u5e95\u4e0b\u300c\u95ee\u95ee Orbit\u300d\u91cc\u5199\u95ee\u9898\u3001\u70b9\u53d1\u9001
 *   (liveNew \u65f6\u5148\u70b9\u300c\u65b0\u5bf9\u8bdd\u300d),\u8fd9\u4e00\u9875\u501f\u7ed9\u90a3\u4e2a\u4efb\u52a1\u3002liveTouchAtStep:\u5230\u7b2c N \u6b65\u65f6\u7ecf\u7a97\u53e3\u5728\u7f51\u9875\u4e0a\u7528\u624b\u6307\u5f80\u4e0a\u5212\u4e00\u4e0b
 *   (\u548c\u771f\u4eba\u4e00\u6837\u7ecf PageFrame,\u4e0d\u70b9\u5230\u94fe\u63a5),\u8bb0\u4e0b\u6709\u6ca1\u6709\u6682\u505c\u3001\u6a2a\u5e45\u548c\u5c0f\u5361\u7247\u51fa\u6ca1\u51fa\u6765,\u7b49 S \u79d2(\u7f3a\u7701 5)\u540e\u70b9\u6a2a\u5e45\u4e0a\u7684\u300c\u7ee7\u7eed\u300d,\u8bb0\u4e0b\u6062\u590d\u3002
 *   \u4e0d\u7ed9 liveTouchAtStep \u65f6,\u4efb\u52a1\u91cc\u56e0\u300c\u4f60\u5728\u64cd\u4f5c\u300d\u800c\u6682\u505c\u7b97\u5931\u8d25(Orbit \u81ea\u5df1\u7684\u70b9\u6309\u3001\u6eda\u52a8\u4e0d\u8be5\u8ba9\u4efb\u52a1\u6682\u505c),\u8bb0\u5f55\u7167\u5199\u3002
 *   result.txt \u5728 runGoal \u90a3\u4e9b\u4e4b\u5916\u8fd8\u6709:borrowed(\u9875\u9762\u501f\u7ed9\u4e86\u4efb\u52a1)\u3001firstToolCalls\u3001urlsOpened(web_navigate \u6253\u5f00\u8fc7\u7684\u7f51\u5740)\u3001
 *   reopenedSameUrl(\u53c8\u6253\u5f00\u4e86\u8fd9\u4e00\u9875,\u4e0d\u8be5\u6709)\u3001userTabUrlAtEnd\u3001pausedByTouch\u3001resumed\u3001pauses(\u5404\u79cd\u6682\u505c\u7684\u6b21\u6570)\u3001userPauses\u3001
 *   conversationId\u3001pageOrigin\u3001listedAsWeb(\u4fa7\u680f\u91cc\u8fd9\u6761\u5bf9\u8bdd\u5e26\u300c\u7f51\u9875\u300d\u5c0f\u6807\u7b7e)\u3002\u6bcf\u4e00\u6b65\u3001\u6682\u505c\u3001\u6062\u590d\u3001\u7ed3\u675f\u3001\u4fa7\u680f\u5404\u622a\u4e00\u5f20\u4e3b\u5c4f(step-NN.png \u7b49)\u3002
 *
 * - \u804a\u5929\u8d70\u524d\u53f0\u7684\u591a\u8f6e:`-e deskScript "<\u6b65>||<\u6b65>…" -e deskRun <\u8bb0\u5f55\u76ee\u5f55\u540d> [-e deskWaitSec 300] [-e deskParallelMax N] [-e deskNew false]`,
 *   \u8fd0\u884c [runDesk]\u3002\u6b65\u6709:`say:<\u4e00\u53e5>`(\u7ecf\u8f93\u5165\u6846\u53d1\u51fa,\u7b49\u524d\u53f0\u8fd9\u4e00\u8f6e\u56de\u5b8c)\u3001`wait:running|queued|needsyou|idle|report|tasks=N`
 *   (\u7b49\u4efb\u52a1\u677f/\u6c47\u62a5\u5230\u90a3\u4e00\u6b65)\u3001`sleep:<\u79d2>`\u3001`home`(\u9000\u5230\u684c\u9762,\u4e4b\u540e\u7684\u6c47\u62a5\u8d70\u515c\u5e95)\u3001`notifications`(\u8bb0\u4e0b\u6b64\u523b Orbit \u7684\u901a\u77e5)\u3002
 *   deskParallelMax \u53ea\u5728\u8fd9\u6b21\u8fd0\u884c\u91cc\u4e34\u65f6\u6539\u5e76\u884c\u4e0a\u9650,\u7ed3\u675f\u65f6\u6539\u56de\u3002result.txt \u91cc\u6bcf\u4e00\u53e5\u4e00\u884c turnN(\u7b2c\u4e00\u4e2a\u5b57/\u7b2c\u4e00\u4ef6\u4efb\u52a1/\u8bf4\u5b8c\u7684\u6beb\u79d2\u3001\u6d3e\u51fa\u7684\u4efb\u52a1\u3001\u5de5\u5177\u5c0f\u6807\u7b7e\u3001\u56de\u8bdd),
 *   \u524d\u53f0\u8bf4\u7684\u6c47\u62a5\u4e00\u884c reportN,\u6700\u540e\u7684\u4efb\u52a1\u677f\u3001\u540e\u53f0\u8c03\u8fc7\u7684\u5de5\u5177\u548c\u901a\u77e5\u3002
 *
 * \u8bb0\u5f55\u5199\u5230 App \u5916\u90e8\u6587\u4ef6\u76ee\u5f55 acceptance/<liveRun>/:log.txt(\u6bcf\u6b65\u6a21\u578b\u8bf4\u7684\u8bdd\u3001\u5de5\u5177\u8c03\u7528\u4e0e\u7ed3\u679c\u6458\u8981)\u3001
 * result.txt(\u6a21\u578b\u3001\u76ee\u6807\u3001\u7ed3\u679c\u3001\u6b65\u6570\u3001\u7528\u65f6\u3001\u6700\u7ec8\u56de\u7b54)\u3001\u865a\u62df\u5c4f\u6bcf\u6b65\u753b\u9762\u4e0e\u4e3b\u5c4f\u622a\u56fe;
 * \u4f20\u4e86 `-e liveSettleSec N` \u65f6\u7b49\u81f3\u591a N \u79d2\u8ba9\u7ed3\u5c40\u5224\u5b9a\u548c\u5b66\u4e60\u505a\u5b8c,\u5b66\u5230\u7684\u5199\u8fdb learned.txt\u3002
 */
@RunWith(AndroidJUnit4::class)
class LiveRunTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val args: Bundle = InstrumentationRegistry.getArguments()

    @After
    fun tearDown() {
        testTasks.modelFactory = TaskEnvironment.defaultModelFactory
        testTasks.evalHooks.operatingPace = null
    }

    @Test
    fun configureProvider() {
        val key = args.getString("liveKey")
        val main = args.getString("liveMain")
        assumeTrue(key != null || main != null)
        val store = ProviderStore.get(context)
        var saved: String? = null
        if (key != null) {
            val model = args.getString("liveModel") ?: error("liveModel missing")
            val id = args.getString("liveId") ?: model
            val baseUrl = args.getString("liveBaseUrl") ?: ProviderPresets.all.first().baseUrl
            // \u80fd\u529b\u6309\u5730\u5740\u5bf9\u5f97\u4e0a\u7684\u6a21\u677f\u53d6(\u548c\u5728\u8bbe\u7f6e\u91cc\u9009\u6a21\u677f\u4e00\u6837,\u542b\u63d0\u793a\u8bcd\u7f13\u5b58\u7684\u65b9\u5f0f)
            val preset = ProviderPresets.forBaseUrl(baseUrl) ?: ProviderPresets.all.first()
            store.save(
                ProviderConfig(
                    id, ProviderConfig.Kind.OpenAiCompat, baseUrl,
                    // \u770b\u56fe\u4e3b\u6a21\u578b\u3001\u770b\u56fe\u5b9a\u4f4d\u5df2\u9a8c\u8bc1:\u6309\u53c2\u6570\u6253\u5f00(\u5b9a\u4f4d\u9a8c\u8bc1\u53ea\u5728\u6709\u5b9e\u6d4b\u8bc1\u636e\u65f6\u7ed9)
                    model, preset.capabilities.copy(vision = args.getString("liveVision") == "true",
                        groundingVerified = args.getString("liveGroundingVerified") == "true"), name = id,
                ),
                key,
            )
            check(store.apiKey(id) == key) { "key not stored" }
            saved = id
        }
        // \u914d\u7f6e\u8981\u6709\u7528\u9014\u5728\u7528,\u5426\u5219\u4f1a\u88ab\u5f53\u4f5c\u6ca1\u4eba\u7528\u6e05\u6389:\u6ca1\u6307\u5b9a\u4e3b\u6a21\u578b\u65f6\u5c31\u7528\u521a\u5b58\u7684\u8fd9\u6761
        (main ?: saved)?.let { check(store.choose(ModelRole.Main, RoleChoice.Model(it))) { "cannot assign $it" } }
        // \u770b\u56fe\u4e3b\u6a21\u578b:\u770b\u56fe\u7528\u4e3b\u6a21\u578b
        if (args.getString("liveVision") == "true") store.choose(ModelRole.Vision, RoleChoice.SameAsMain)
    }

    @Test
    fun runGoal() {
        val goal = args.getString("liveGoal")
        assumeTrue(goal != null)
        // \u6d4b\u8bd5\u62c9\u8d77\u7684\u8fdb\u7a0b\u6ca1\u5957\u4e0a App \u8bed\u8a00,\u7167\u6b63\u5e38\u542f\u52a8\u628a\u9ed8\u8ba4\u8bed\u8a00\u6362\u6210\u5b83:\u5185\u7f6e\u6d4f\u89c8\u5668\u6309\u5b83\u5411\u7f51\u7ad9\u8981\u9875\u9762\u8bed\u8a00
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            val ctx = InstrumentationRegistry.getInstrumentation().targetContext
            ctx.getSystemService(android.app.LocaleManager::class.java).applicationLocales
                .takeUnless { it.isEmpty }?.let { android.os.LocaleList.setDefault(it) }
        }
        val run = args.getString("liveRun") ?: "run"
        val timeoutMs = (args.getString("liveTimeoutSec")?.toLong() ?: 600) * 1000
        val onTakeover = args.getString("liveOnTakeover") ?: "cancel"
        val moveAwayAt = args.getString("liveMoveAwayAtStep")?.toInt() ?: -1
        val cancelAt = args.getString("liveCancelAtStep")?.toInt() ?: -1
        val pace = OperatingPace.parse(args.getString("livePace")) ?: OperatingPace.FAST
        testTasks.evalHooks.operatingPace = pace
        var cancelled = false
        val dir = File(context.getExternalFilesDir(null), "acceptance/$run").apply { deleteRecursively(); mkdirs() }
        val log = File(dir, "log.txt")
        fun note(s: String) = log.appendText("[${System.currentTimeMillis()}] $s\n")

        DeviceSupport.shell()
        DeviceSupport.service()
        val store = ProviderStore.get(context)
        val cfg = store.configFor(ModelRole.Main) ?: error("no main model configured")
        val recorder = Recorder(::note)
        testTasks.modelFactory = { ctx, s -> TaskEnvironment.defaultModelFactory(ctx, s)?.let { recorder.wrap(it) } }
        note("model=${cfg.model} pace=${pace.name.lowercase()} goal=$goal")
        // \u5b66\u4e60\u5728\u4efb\u52a1\u7ed3\u675f\u540e\u7684\u8fdb\u7a0b\u7ea7\u4f5c\u7528\u57df\u91cc\u8dd1;\u5f00\u5c40\u8bb0\u4e0b\u90a3\u91cc\u5df2\u6709\u51e0\u4ef6\u5e38\u9a7b\u7684\u4e8b,\u6536\u5c3e\u65f6\u7b49\u5b83\u56de\u5230\u8fd9\u4e2a\u6570
        val memory = MemoryRuntime.of(context)
        val learningJob = memory.scope.coroutineContext[Job]!!
        val resident = learningJob.children.count { it.isActive }

        val before = DeviceTaskState.runs.value.toSet()
        compose.typeAndSend(goal!!)
        // \u53d1\u51fa\u53bb\u5c31\u6536\u8d77\u952e\u76d8:\u5bf9\u8bdd\u9875\u4e0b\u9762\u7684\u540e\u53f0\u5c4f\u5c0f\u753b\u9762\u624d\u9732\u5f97\u51fa\u6765,\u548c\u771f\u4eba\u53d1\u5b8c\u5c31\u6536\u952e\u76d8\u4e00\u6837
        compose.runOnUiThread {
            val w = compose.activity.window
            compose.activity.currentFocus?.clearFocus()
            WindowCompat.getInsetsController(w, w.decorView).hide(WindowInsetsCompat.Type.ime())
        }
        val chat = (context.applicationContext as OrbitApp).chat
        chat.ui.value.blocked?.let { error("blocked by prerequisites: $it") }
        // \u53d1\u51fa\u53bb\u4e86,\u5bf9\u8bdd\u91cc\u5c31\u6709\u8fd9\u4e00\u95ee;\u6ca1\u6709\u5c31\u7acb\u523b\u62a5,\u4e0d\u767d\u7b49\u5230\u8d85\u65f6
        check(chat.ui.value.exchanges.any { it.goal == goal.trim() }) {
            "send did not go out: composer=${chat.ui.value.composer} exchanges=${chat.ui.value.exchanges.size} task=${DeviceTaskState.state.value}"
        }
        val t0 = System.currentTimeMillis()
        // \u804a\u5929\u8d70\u524d\u53f0:\u8fd9\u53e5\u5148\u5230\u524d\u53f0,\u7531\u5b83\u6d3e\u6210\u4e00\u4ef6\u540e\u53f0\u4efb\u52a1(\u8dd1\u5728\u81ea\u5df1\u7684\u5b50\u4f1a\u8bdd\u91cc),\u8ddf\u7740\u6d3e\u51fa\u6765\u7684\u90a3\u4ef6;
        // \u524d\u53f0\u53ea\u56de\u8bdd\u3001\u6ca1\u6d3e\u5355\u65f6,\u524d\u53f0\u7684\u56de\u8bdd\u5c31\u662f\u8fd9\u4e00\u8f6e\u7684\u56de\u7b54
        val dispatched: Any? = DeviceSupport.pollUntil(timeoutMs) {
            compose.mainClock.advanceTimeBy(250)
            DeviceTaskState.runs.value.firstOrNull { it !in before }
                ?: chat.ui.value.exchanges.lastOrNull { it.goal == goal.trim() }
                    ?.takeIf { it.status != com.orbit.assistant.chat.ui.ExchangeStatus.Working && it.deskTasks.isEmpty() }
                    ?.let { it.deskReply.orEmpty() }
        }
        val task = dispatched as? TaskRun
        val deskOnly = dispatched as? String
        note("desk dispatched=${task?.key} child=${task?.conversationId} deskOnlyReply=${deskOnly?.take(300)}")

        var lastStep = -1
        var takeovers = 0
        var movedAway = false
        var pausesHandled = 0
        var end: TaskState? = null
        var last: TaskState? = null
        while (task != null && System.currentTimeMillis() - t0 < timeoutMs) {
            val s = task.state.value
            if (s != last) {
                note("state $s")
                last = s
            }
            if (s is TaskState.Running && s.step != lastStep) {
                lastStep = s.step
                frame(dir, "step-%02d".format(s.step))
            }
            if (moveAwayAt > 0 && !movedAway && s is TaskState.Running && s.step >= moveAwayAt) {
                val shell = DeviceSupport.shell()
                val task = shell.topTaskId(testTasks.agentDisplayId.value)
                movedAway = true
                note("moving task $task (${shell.packageOfTask(task)}) to the main screen: ${task >= 0 && shell.moveTask(task, 0)}")
            }
            if (cancelAt > 0 && !cancelled && s is TaskState.Running && s.step >= cancelAt) {
                cancelled = true
                note("stopping at step ${s.step}")
                TaskService.cancel(context, task.key)
            }
            if (s is TaskState.Held && s.reason.resumable && pausesHandled == 0) {
                pausesHandled++
                Thread.sleep(3000)
                val shell = DeviceSupport.shell()
                note("paused; still paused after 3s: ${task.state.value}; main top task=${shell.topTaskId(0)} pkg=${shell.packageOfTask(shell.topTaskId(0))}")
                note("notifications: " + orbitNotifications())
                mainShot(dir, "paused-main")
                TaskService.resume(context, task.key)
                note("resume requested")
            }
            if (s is TaskState.WaitingTakeover && takeovers == 0) {
                takeovers++
                Thread.sleep(800)
                frame(dir, "takeover-agent")
                mainShot(dir, "takeover-main")
                note("takeover requested; action=$onTakeover")
                if (onTakeover == "handback") TaskService.handBack(context, runKey = task.key) else TaskService.cancel(context, task.key)
            }
            if (s is TaskState.Succeeded || s is TaskState.Failed || s == TaskState.Cancelled) {
                end = s
                note("desk board at end: ${chat.ui.value.deskTasks.joinToString { "${it.taskId} ${it.state}" }}")
                break
            }
            // \u754c\u9762\u6d4b\u8bd5\u7684\u65f6\u949f\u53ea\u5728\u6d4b\u8bd5\u63a8\u5b83\u65f6\u624d\u8d70:\u7b49\u7684\u65f6\u5019\u4e00\u8d77\u5f80\u524d\u63a8,\u5bf9\u8bdd\u9875\u7684\u6b65\u9aa4\u3001\u8ba1\u65f6\u3001\u5c0f\u753b\u9762\u624d\u4f1a\u7167\u5e38\u5237\u65b0(\u5f55\u6f14\u793a\u8981\u7528)
            compose.mainClock.advanceTimeBy(250)
            Thread.sleep(250)
        }
        val wall = (System.currentTimeMillis() - t0) / 1000.0
        if (end == null && task != null) {
            note("timeout, cancelling")
            TaskService.cancel(context, task.key)
        }
        Thread.sleep(1500)
        compose.waitForIdle()
        mainShot(dir, "end-main")
        // \u505c\u6b62\u540e\u7684\u4ea4\u4ee3:\u4efb\u52a1\u8dd1\u5728\u524d\u53f0\u6d3e\u51fa\u7684\u5b50\u4f1a\u8bdd\u91cc,\u7b49\u5b83\u5f53\u4f5c\u90a3\u4e00\u8f6e\u7684\u56de\u7b54\u8bb0\u8fdb\u5b50\u4f1a\u8bdd
        val app = context.applicationContext as OrbitApp
        val summary = if (end == TaskState.Cancelled) DeviceSupport.pollUntil(30_000) {
            app.conversations.turns(task!!.conversationId).lastOrNull()?.let(com.orbit.assistant.core.agent.Conversation::stopSummary)
        }.also {
            note("stop summary: $it")
            compose.waitForIdle()
            mainShot(dir, "stopped-summary")
        } else null
        val outcome = when (end) {
            is TaskState.Succeeded -> "succeeded"
            is TaskState.Failed -> "failed"
            TaskState.Cancelled -> if (takeovers > 0) "takeover(cancelled)" else "cancelled"
            else -> if (deskOnly != null) "desk_reply" else "timeout"
        }
        val answer = when (end) {
            is TaskState.Succeeded -> end.answer
            is TaskState.Failed -> end.reason
            else -> deskOnly.orEmpty()
        }
        // liveSettleSec:\u7b49\u4ea4\u51fa\u4e4b\u540e\u7684\u7ed3\u5c40\u5224\u5b9a\u548c\u5b66\u4e60\u505a\u5b8c,\u628a\u5b66\u5230\u7684\u5199\u8fdb learned.txt
        val settleMs = (args.getString("liveSettleSec")?.toLong() ?: 0) * 1000
        if (settleMs > 0) {
            val settled = DeviceSupport.pollUntil(settleMs) { true.takeIf { learningJob.children.count { it.isActive } <= resident } } != null
            note("learning settled=$settled")
            File(dir, "learned.txt").writeText(learned(memory))
        }
        val keepSec = args.getString("liveKeepCheckSec")?.toLongOrNull() ?: 0
        val kept = if (keepSec > 0) keptPageCheck(keepSec, dir, ::note) else ""
        File(dir, "result.txt").writeText(
            "model=${cfg.model}\ngoal=$goal\noutcome=$outcome\nsteps=${recorder.calls}\nmaxStep=$lastStep\n" +
                "takeovers=$takeovers\npauses=$pausesHandled\nwallSec=$wall\ninputTokens=${recorder.inTokens}\noutputTokens=${recorder.outTokens}\n" +
                "answer=$answer\n" + (summary?.let { "summary=$it\n" } ?: "") + kept,
        )
    }

    /**
     * \u804a\u5929\u9875\u8d70\u524d\u53f0\u7684\u591a\u8f6e\u9a8c\u6536:\u6309 [deskScript] \u4e00\u6b65\u4e00\u6b65\u6765,\u7ecf\u771f\u5b9e\u754c\u9762\u5728\u8f93\u5165\u6846\u91cc\u5199\u5b57\u3001\u70b9\u53d1\u9001,\u65c1\u8fb9\u53ea\u8bfb\u5730\u770b\u524d\u53f0\u6bcf\u4e00\u8f6e
     * ([DeskWatch]):\u7b2c\u4e00\u4e2a\u5b57\u3001\u7b2c\u4e00\u4ef6\u4efb\u52a1\u3001\u8bf4\u5b8c\u5404\u7528\u4e86\u591a\u4e45,\u6d3e\u4e86\u4ec0\u4e48\u3001\u9876\u4e0a\u7684\u5de5\u5177\u5c0f\u6807\u7b7e,\u4efb\u52a1\u677f\u6bcf\u6b21\u7684\u53d8\u5316\u3002
     * \u6bcf\u4e00\u6b65\u622a\u4e00\u5f20\u4e3b\u5c4f,\u7ed3\u675f\u65f6\u628a\u5404\u8f6e\u548c\u4efb\u52a1\u677f\u5199\u8fdb result.txt\u3002
     */
    @Test
    fun runDesk() {
        val script = args.getString("deskScript")
        assumeTrue(script != null)
        val run = args.getString("deskRun") ?: "desk"
        val waitMs = (args.getString("deskWaitSec")?.toLong() ?: 300) * 1000
        testTasks.evalHooks.operatingPace = OperatingPace.parse(args.getString("livePace")) ?: OperatingPace.FAST
        val dir = File(context.getExternalFilesDir(null), "acceptance/$run").apply { deleteRecursively(); mkdirs() }
        val log = File(dir, "log.txt")
        fun note(s: String) = log.appendText("[${System.currentTimeMillis()}] $s\n")
        DeviceSupport.shell()
        DeviceSupport.service()
        val app = context.applicationContext as OrbitApp
        val chat = app.chat
        val flags = FeatureFlags.get(context)
        val parallelBefore = flags.parallelMax()
        // \u5e76\u884c\u4e0a\u9650\u53ea\u5728\u8fd9\u6b21\u9a8c\u6536\u91cc\u4e34\u65f6\u6539(Orbit \u81ea\u5df1\u7684\u8bbe\u7f6e),\u7ed3\u675f\u65f6\u6539\u56de\u53bb
        args.getString("deskParallelMax")?.toInt()?.let { flags.setParallelMax(it) }
        val recorder = Recorder(::note)
        testTasks.modelFactory = { ctx, s -> TaskEnvironment.defaultModelFactory(ctx, s)?.let { recorder.wrap(it) } }
        if (args.getString("deskNew") != "false") compose.runOnUiThread { chat.newConversation() }
        compose.waitForIdle()
        note("parallelMax=${flags.parallelMax()} (was $parallelBefore) limit=${app.taskState.parallelLimit.value} script=$script")
        val watch = DeskWatch(chat.ui, ::note, System::currentTimeMillis).apply { start() }
        val sent = mutableListOf<Pair<String, Long>>()
        val results = StringBuilder()
        fun board() = chat.ui.value.deskTasks
        fun waitUntil(what: String, cond: () -> Boolean): Boolean {
            val ok = DeviceSupport.pollUntil(waitMs) {
                compose.mainClock.advanceTimeBy(250)
                true.takeIf { cond() }
            } != null
            note("wait $what: ${if (ok) "ok" else "TIMEOUT"} board=${board().joinToString { "${it.taskId} ${it.state}${it.position?.let { p -> "#$p" } ?: ""}" }}")
            return ok
        }
        val ended = setOf(DeskTaskPhase.Done, DeskTaskPhase.Failed, DeskTaskPhase.Cancelled)
        try {
            script!!.split("||").map { it.trim() }.filter { it.isNotEmpty() }.forEachIndexed { i, step ->
                val (kind, value) = step.substringBefore(':') to step.substringAfter(':', "")
                note("step $i: $step")
                val ok = when (kind) {
                    "say" -> {
                        val seen = watch.turns().map { it.runId }.toSet()
                        val at = System.currentTimeMillis()
                        compose.typeAndSend(value)
                        compose.runOnUiThread {
                            val w = compose.activity.window
                            compose.activity.currentFocus?.clearFocus()
                            WindowCompat.getInsetsController(w, w.decorView).hide(WindowInsetsCompat.Type.ime())
                        }
                        chat.ui.value.blocked?.let { error("blocked by prerequisites: $it") }
                        sent += value.trim() to at
                        // \u8fd9\u4e00\u8f6e\u524d\u53f0\u56de\u5b8c(\u8bf4\u5b8c\u6216\u53ea\u6d3e\u4e86\u5355)\u624d\u5f80\u4e0b\u8d70
                        waitUntil("reply to \"$value\"") { watch.turnFor(value.trim(), seen)?.doneAt != null }
                    }
                    "wait" -> when {
                        value == "running" -> waitUntil(value) { board().any { it.state == DeskTaskPhase.Running } }
                        value == "needsyou" -> waitUntil(value) { board().any { it.state == DeskTaskPhase.NeedsYou } }
                        value == "queued" -> waitUntil(value) { board().any { it.state == DeskTaskPhase.Queued } }
                        value == "idle" -> waitUntil(value) {
                            board().isNotEmpty() && board().all { it.state in ended } && watch.turns().none { it.doneAt == null }
                        }
                        value.startsWith("tasks=") -> value.removePrefix("tasks=").toInt().let { n -> waitUntil(value) { board().size >= n } }
                        value == "report" -> watch.turns().count { it.isReport }.let { n -> waitUntil(value) { watch.turns().count { it.isReport && it.doneAt != null } > n } }
                        else -> error("unknown wait $value")
                    }
                    "sleep" -> { Thread.sleep(value.toLong() * 1000); true }
                    // \u9875\u9762\u9000\u5230\u540e\u53f0:\u4e4b\u540e\u7684\u6c47\u62a5\u8be5\u8d70\u515c\u5e95(\u5199\u56de\u4f1a\u8bdd\u3001\u53d1\u901a\u77e5);\u56de\u6765\u65f6\u4ece\u684c\u9762\u4e0a\u7684\u5165\u53e3\u91cd\u65b0\u6253\u5f00
                    "home" -> { sh("input keyevent KEYCODE_HOME"); Thread.sleep(1500); true }
                    "notifications" -> { note("notifications: " + orbitNotifications()); true }
                    else -> error("unknown step $step")
                }
                compose.mainClock.advanceTimeBy(500)
                runCatching { compose.waitForIdle() }
                mainShot(dir, "step-%02d".format(i))
                results.append("step$i=$step ok=$ok\n")
            }
        } finally {
            watch.stop()
            flags.setParallelMax(parallelBefore)
            val turns = watch.turns()
            sent.forEachIndexed { i, (text, at) ->
                val turn = turns.firstOrNull { it.goal == text && it.seenAt >= at }
                results.append("turn$i.text=$text\nturn$i.${turn?.describe(at) ?: "missing"}\n")
            }
            turns.filter { it.isReport }.forEachIndexed { i, t -> results.append("report$i.${t.describe()}\n") }
            results.append("board=" + board().joinToString(" ; ") { "${it.taskId} ${it.state}${it.position?.let { p -> "#$p" } ?: ""} ${it.title}" } + "\n")
            results.append("conversationId=${chat.ui.value.conversationId}\n")
            // \u5b58\u4e0b\u6765\u7684\u8f6e\u6b21:\u9875\u9762\u4e0d\u5728\u65f6\u7684\u6c47\u62a5\u7531\u515c\u5e95\u5199\u56de\u4f1a\u8bdd(status = desk_report),\u8fd9\u91cc\u770b\u5f97\u5230
            chat.ui.value.conversationId?.let { id ->
                app.conversations.turns(id).forEachIndexed { i, t ->
                    results.append("saved$i=${t.status} user=${t.userText.take(40)} said=${t.outcome.replace('\n', ' ').take(160)}\n")
                }
            }
            results.append("backendSteps=${recorder.calls} backendTools=${recorder.toolCalls.map { it.first }.distinct().joinToString(",")}\n")
            results.append("notifications=${orbitNotifications()}\n")
            File(dir, "result.txt").writeText(results.toString())
            // \u8fd8\u5728\u8dd1\u7684\u505c\u6389,\u4e0d\u7559\u5728\u624b\u673a\u4e0a
            board().filter { it.state !in ended }.forEach { v ->
                DeviceTaskState.runs.value.firstOrNull { it.conversationId == v.taskId }?.let { TaskService.cancel(context, it.key) }
            }
        }
    }

    /**
     * \u4efb\u52a1\u7ed3\u675f\u540e\u7559\u5728\u540e\u53f0\u7684\u90a3\u4e00\u9875\u8fd8\u5728\u4e0d\u5728\u8dd1:\u9694 [seconds] \u79d2\u8bfb\u4e24\u6b21\u9875\u9762\u91cc\u5a92\u4f53\u7684\u64ad\u653e\u8fdb\u5ea6\u548c\u4e00\u4e2a\u53ea\u8ba1\u6570\u7684\u8ba1\u65f6\u5668(\u53ea\u4e3a\u8fd9\u6b21\u9a8c\u6536\u653e\u8fdb\u9875\u9762,
     * \u4e0d\u78b0\u9875\u9762\u81ea\u5df1\u7684\u4e1c\u897f),\u5b58\u4e00\u5f20\u5b83\u90a3\u5757\u663e\u793a\u7684\u753b\u9762\u3002\u8fd4\u56de\u5199\u8fdb result.txt \u7684\u51e0\u884c\u3002
     */
    private fun keptPageCheck(seconds: Long, dir: File, note: (String) -> Unit): String {
        val keeper = (context.applicationContext as OrbitApp).pageKeeper
        val page = keeper.page.value
        val tab = keeper.keptTab()
        if (page == null || tab == null) {
            note("no kept page after the run")
            return "keptPage=none\n"
        }
        val probe = "(function(){if(!window.__keepCheck){window.__keepCheck=0;setInterval(function(){window.__keepCheck++},200);}" +
            "return JSON.stringify({timer:window.__keepCheck,media:Array.from(document.querySelectorAll('video,audio')).map(function(m){return {t:m.currentTime,paused:m.paused}})});})()"
        fun read(): org.json.JSONObject? {
            val latch = java.util.concurrent.CountDownLatch(1)
            var raw: String? = null
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                if (tab.destroyed) latch.countDown() else tab.view.evaluateJavascript(probe) { raw = it; latch.countDown() }
            }
            latch.await(5, java.util.concurrent.TimeUnit.SECONDS)
            return raw?.let { r -> runCatching { org.json.JSONObject(org.json.JSONTokener(r).nextValue() as String) }.getOrNull() }
        }
        val first = read()
        Thread.sleep(seconds * 1000)
        val second = read()
        note("kept page ${page.host}: before=$first after=$second")
        fun times(o: org.json.JSONObject?) = o?.optJSONArray("media")?.let { a -> (0 until a.length()).map { a.getJSONObject(it).optDouble("t") } }.orEmpty()
        val before = times(first)
        val after = times(second)
        val mediaAdvanced = after.indices.any { i -> before.getOrNull(i)?.let { after[i] > it } == true }
        val timerAdvanced = (second?.optInt("timer") ?: 0) > (first?.optInt("timer") ?: 0)
        kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeoutOrNull(5_000) { keeper.frames().filterNotNull().first() } }?.let { bmp ->
            File(dir, "kept-frame.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        val notified = orbitNotifications().contains(appString(R.string.kept_notif_title))
        // WebView \u53ea\u80fd\u5728\u4e3b\u7ebf\u7a0b\u4e0a\u95ee
        var keptUrl: String? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync { keptUrl = if (tab.destroyed) null else tab.view.url }
        return "keptPage=${page.host}\nkeptUrl=$keptUrl\nkeptMedia=${before.size}\nkeptMediaAdvanced=$mediaAdvanced\n" +
            "keptTimerAdvanced=$timerAdvanced\nkeptPageAlive=${!tab.destroyed && keeper.page.value?.id == page.id}\nkeptNotification=$notified\n"
    }

    @Test
    fun runPageAsk() {
        val url = args.getString("liveUrl")
        val goal = args.getString("liveGoal")
        assumeTrue(url != null && goal != null)
        val run = args.getString("liveRun") ?: "page"
        val timeoutMs = (args.getString("liveTimeoutSec")?.toLong() ?: 600) * 1000
        val onTakeover = args.getString("liveOnTakeover") ?: "cancel"
        val touchAt = args.getString("liveTouchAtStep")?.toInt() ?: -1
        val resumeAfterMs = (args.getString("liveResumeAfterSec")?.toLong() ?: 5) * 1000
        testTasks.evalHooks.operatingPace = OperatingPace.parse(args.getString("livePace")) ?: OperatingPace.FAST
        val dir = File(context.getExternalFilesDir(null), "acceptance/$run").apply { deleteRecursively(); mkdirs() }
        val log = File(dir, "log.txt")
        fun note(s: String) = log.appendText("[${System.currentTimeMillis()}] $s\n")
        val instr = InstrumentationRegistry.getInstrumentation()
        val app = context.applicationContext as OrbitApp
        val store = ProviderStore.get(context)
        val cfg = store.configFor(ModelRole.Main) ?: error("no main model configured")
        val recorder = Recorder(::note)
        testTasks.modelFactory = { ctx, s -> TaskEnvironment.defaultModelFactory(ctx, s)?.let { recorder.wrap(it) } }
        note("model=${cfg.model} url=$url goal=$goal")

        // \u4fa7\u680f\u8fdb\u6d4f\u89c8\u5668,\u6253\u5f00\u7f51\u5740,\u7b49\u9875\u9762\u52a0\u8f7d\u5b8c
        compose.onNodeWithContentDescription(appString(R.string.chat_menu)).performClick()
        compose.awaitOne(appString(R.string.drawer_browser)).performClick()
        compose.waitForIdle()
        val browser = UserBrowser.of(context)
        compose.runOnUiThread { browser.open(url!!)?.let { error("cannot open $url: $it") } }
        fun loaded() = DeviceSupport.pollUntil(30_000) { browser.page.value?.takeIf { !it.loading && it.progress >= 100 } } != null
        note("page loaded=${loaded()}")
        if (args.getString("liveDesktop") == "true") {
            compose.runOnUiThread { browser.setDesktop(true) }
            Thread.sleep(1000)
            note("desktop page loaded=${loaded()}")
        }
        Thread.sleep(1500)
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("page-ask-bar").fetchSemanticsNodes().isNotEmpty() }
        if (args.getString("liveNew") == "true" && compose.onAllNodesWithTag("page-ask-fresh").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithTag("page-ask-fresh").performClick()
        }
        mainShot(dir, "step-00")
        val before = DeviceTaskState.runs.value.toSet()
        compose.onNodeWithTag("page-ask-field").performTextInput(goal!!)
        compose.onNodeWithTag("page-ask-send").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        val task = DeviceSupport.pollUntil(15_000) {
            DeviceTaskState.runs.value.firstOrNull { it !in before && AttachedPage.parse(it.goal).words == goal.trim() }
        } ?: error("the page question did not start a task: runs=${DeviceTaskState.runs.value.map { it.goal.take(60) }}")
        val conversationId = task.conversationId
        note("task ${task.key} conversation=$conversationId")
        val t0 = System.currentTimeMillis()

        var lastStep = -1
        var last: TaskState? = null
        var borrowed = false
        var pauses = 0
        var userPauses = 0
        var takeovers = 0
        var asked = false
        var touched = false
        var pausedByTouch = false
        var resumed = false
        var end: TaskState? = null
        // \u6682\u505c\u6309\u72b6\u6001\u6d41\u91cc\u51fa\u73b0\u8fc7\u7684\u6bcf\u4e00\u4e2a\u7b97(\u8f6e\u8be2\u4f1a\u6f0f\u6389\u77ed\u6682\u7684\u6682\u505c,\u4e5f\u4f1a\u6f0f\u6389\u89e6\u6478\u540e\u5230\u6062\u590d\u524d\u6d4b\u8bd5\u81ea\u5df1\u7b49\u7740\u7684\u90a3\u6bb5)
        val seen = java.util.Collections.synchronizedList(mutableListOf<TaskState>())
        val watch = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
            var prev: TaskState? = null
            task.state.collect { st ->
                if (st is TaskState.Held && prev !is TaskState.Held) seen += st
                prev = st
            }
        }
        while (System.currentTimeMillis() - t0 < timeoutMs) {
            val s = task.state.value
            if (browser.loans.lentTo.value == conversationId) borrowed = true
            if (s != last) {
                note("state $s")
                if (s is TaskState.WaitingInput) asked = true
                last = s
            }
            if (s is TaskState.Running && s.step != lastStep) {
                lastStep = s.step
                compose.mainClock.advanceTimeBy(250)
                mainShot(dir, "step-%02d".format(s.step))
            }
            if (touchAt > 0 && !touched && s is TaskState.Running && s.step >= touchAt) {
                touched = true
                note("finger swipe on the page at step ${s.step}: ${swipeOnPage()}")
                pausedByTouch = DeviceSupport.pollUntil(3_000) { true.takeIf { PageAskModel.pausedForUser(task.state.value) } } != null
                compose.mainClock.advanceTimeBy(500)
                compose.waitForIdle()
                val banner = compose.onAllNodesWithTag("page-paused-banner").fetchSemanticsNodes().isNotEmpty()
                val card = compose.onAllNodesWithTag("page-card").fetchSemanticsNodes().isNotEmpty()
                note("paused by touch=$pausedByTouch banner=$banner card=$card state=${task.state.value}")
                mainShot(dir, "paused")
                Thread.sleep(resumeAfterMs)
                note("still paused after ${resumeAfterMs / 1000}s: ${PageAskModel.pausedForUser(task.state.value)}")
                if (banner) compose.onNodeWithTag("page-paused-resume").performClick() else TaskService.resume(context, task.key)
                resumed = DeviceSupport.pollUntil(5_000) { true.takeIf { !PageAskModel.pausedForUser(task.state.value) } } != null
                note("resumed=$resumed state=${task.state.value}")
                compose.waitForIdle()
                mainShot(dir, "resumed")
            }
            if (s is TaskState.WaitingTakeover && takeovers == 0) {
                takeovers++
                Thread.sleep(800)
                mainShot(dir, "takeover")
                note("takeover requested; action=$onTakeover")
                if (onTakeover == "handback") TaskService.handBack(context, runKey = task.key) else TaskService.cancel(context, task.key)
            }
            if (s is TaskState.Succeeded || s is TaskState.Failed || s == TaskState.Cancelled) {
                end = s
                break
            }
            compose.mainClock.advanceTimeBy(250)
            Thread.sleep(250)
        }
        val wall = (System.currentTimeMillis() - t0) / 1000.0
        if (end == null) {
            note("timeout, cancelling")
            TaskService.cancel(context, task.key)
        }
        Thread.sleep(1500)
        watch.cancel()
        synchronized(seen) {
            pauses = seen.size
            userPauses = seen.count(PageAskModel::pausedForUser)
            note("pauses: ${seen.joinToString { (it as TaskState.Held).reason.why }}")
        }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        mainShot(dir, "end")
        val userTabUrl = browser.page.value?.url
        val origin = app.conversations.pageOrigin(conversationId)
        val urls = recorder.toolCalls.filter { it.first == "web_navigate" }.mapNotNull { Regex("\"url\"\\s*:\\s*\"([^\"]+)\"").find(it.second)?.groupValues?.get(1) }
        val reopened = urls.any { PageConversations.pageKey(it) == PageConversations.pageKey(url!!) }
        // \u56de\u5230\u5bf9\u8bdd\u9875\u3001\u6253\u5f00\u4fa7\u680f:\u8fd9\u6761\u5bf9\u8bdd\u5e26\u300c\u7f51\u9875\u300d\u5c0f\u6807\u7b7e\u3002\u5148\u6536\u8d77\u901a\u77e5\u680f\u548c\u60ac\u6d6e\u901a\u77e5(\u76d6\u5728\u4e0a\u9762\u622a\u4e0d\u5230\u4fa7\u680f);
        // \u754c\u9762\u6d4b\u8bd5\u7684\u65f6\u949f\u8981\u63a8\u7740\u8d70,\u4fa7\u680f\u6ed1\u51fa\u6765\u7684\u52a8\u753b\u624d\u4f1a\u8d70\u5b8c
        fun menuShown() = compose.onAllNodesWithContentDescription(appString(R.string.chat_menu)).fetchSemanticsNodes().isNotEmpty()
        for (i in 0 until 8) {
            if (menuShown()) break
            compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
            compose.mainClock.advanceTimeBy(600)
            compose.waitForIdle()
        }
        var listedAsWeb = false
        for (attempt in 1..3) {
            sh("cmd statusbar collapse")
            Thread.sleep(1500)
            runCatching { compose.onNodeWithContentDescription(appString(R.string.chat_menu)).performSemanticsAction(SemanticsActions.OnClick) }
                .onFailure { note("menu not clickable: $it") }
            repeat(8) {
                compose.mainClock.advanceTimeBy(250)
                Thread.sleep(150)
            }
            compose.waitForIdle()
            listedAsWeb = DeviceSupport.pollUntil(5_000) {
                compose.mainClock.advanceTimeBy(250)
                true.takeIf { compose.onAllNodesWithTag("conversation-web", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            } != null
            val drawerOpen = compose.onAllNodesWithTag("drawer").fetchSemanticsNodes().isNotEmpty()
            note("drawer attempt $attempt: open=$drawerOpen webTag=$listedAsWeb")
            if (drawerOpen) break
        }
        mainShot(dir, "drawer")
        val outcome = when (end) {
            is TaskState.Succeeded -> "succeeded"
            is TaskState.Failed -> "failed"
            TaskState.Cancelled -> if (takeovers > 0) "takeover(cancelled)" else "cancelled"
            else -> "timeout"
        }
        val answer = when (end) {
            is TaskState.Succeeded -> end.answer
            is TaskState.Failed -> end.reason
            else -> ""
        }
        File(dir, "result.txt").writeText(
            "model=${cfg.model}\nurl=$url\ngoal=$goal\noutcome=$outcome\nsteps=${recorder.calls}\nmaxStep=$lastStep\n" +
                "takeovers=$takeovers\nasked=$asked\npauses=$pauses\nuserPauses=$userPauses\nwallSec=$wall\n" +
                "inputTokens=${recorder.inTokens}\noutputTokens=${recorder.outTokens}\n" +
                "borrowed=$borrowed\nfirstToolCalls=${recorder.toolCalls.take(5).joinToString(" ; ") { "${it.first} ${it.second.take(120)}" }}\n" +
                "urlsOpened=${urls.joinToString(" ")}\nreopenedSameUrl=$reopened\nuserTabUrlAtEnd=$userTabUrl\n" +
                "touchAtStep=$touchAt\npausedByTouch=$pausedByTouch\nresumed=$resumed\n" +
                "conversationId=$conversationId\npageOrigin=${origin?.let { "${it.host} ${it.url} ${it.title}" }}\nlistedAsWeb=$listedAsWeb\n" +
                "answer=$answer\n",
        )
        // Orbit \u81ea\u5df1\u7684\u70b9\u6309\u3001\u6eda\u52a8\u4e0d\u8be5\u8ba9\u4efb\u52a1\u4ee5\u4e3a\u7528\u6237\u5728\u64cd\u4f5c
        if (touchAt <= 0) check(userPauses == 0) { "the run paused as if the user touched the page ($userPauses times) though nobody did" }
        else check(pausedByTouch && resumed) { "touch at step $touchAt: paused=$pausedByTouch resumed=$resumed" }
    }

    /** \u5728\u6d4f\u89c8\u5668\u9875\u7684\u7f51\u9875\u4e0a\u7ecf\u7a97\u53e3\u7528\u624b\u6307\u5f80\u4e0a\u5212\u4e00\u5c0f\u6bb5(\u7f51\u9875\u4e0a\u534a\u622a,\u9762\u677f\u76d6\u4e0d\u5230;\u5212\u52a8\u4e0d\u4f1a\u70b9\u5230\u94fe\u63a5);\u8fd4\u56de\u5212\u5728\u54ea\u3002 */
    private fun swipeOnPage(): String {
        val instr = InstrumentationRegistry.getInstrumentation()
        var at: IntArray? = null
        var size = 0 to 0
        instr.runOnMainSync {
            fun find(v: android.view.View): android.webkit.WebView? = when (v) {
                is android.webkit.WebView -> v.takeIf { it.isShown }
                is android.view.ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) }
                else -> null
            }
            find(compose.activity.window.decorView)?.let { w ->
                at = IntArray(2).also(w::getLocationOnScreen)
                size = w.width to w.height
            }
        }
        val o = at ?: return "no page view"
        val x = o[0] + size.first / 2f
        val y0 = o[1] + size.second * 0.3f
        val down = android.os.SystemClock.uptimeMillis()
        fun send(action: Int, y: Float, t: Long) {
            val e = android.view.MotionEvent.obtain(down, t, action, x, y, 0).apply { source = android.view.InputDevice.SOURCE_TOUCHSCREEN }
            instr.sendPointerSync(e)
            e.recycle()
        }
        send(android.view.MotionEvent.ACTION_DOWN, y0, down)
        for (i in 1..5) send(android.view.MotionEvent.ACTION_MOVE, y0 - i * 12f, down + i * 16L)
        send(android.view.MotionEvent.ACTION_UP, y0 - 60f, down + 100)
        return "x=$x y=$y0"
    }

    /** \u6b64\u523b\u5b66\u5230\u7684\u5168\u90e8:\u4e2a\u4eba\u6280\u80fd(\u5728\u7528\u4e0e\u8349\u7a3f)\u3001App \u77e5\u8bc6\u7684\u5404\u4efd\u8865\u5145\u3001\u8bb0\u4f4f\u7684\u8def\u7ebf\u6761\u6570\u3002 */
    private fun learned(memory: MemoryRuntime): String = buildString {
        val skills = memory.skills()
        skills.list().forEach { appendLine("skill ${it.name} status=${it.status} outcomes=${it.outcomes}\n${it.markdown}\n") }
        skills.drafts().forEach { (id, s) -> appendLine("skill-draft $id ${s.name}\n${s.markdown}\n") }
        memory.appKnowledge().all().forEach { appendLine("app ${it.appName} stage=${it.stage} lesson=${it.lesson} revises=${it.revises} trials=${it.trialOutcomes}\n${it.markdown}\n") }
        appendLine("routes=${(context.applicationContext as OrbitApp).routes.count()}")
    }

    /** Orbit \u5f53\u524d\u901a\u77e5\u7684\u6807\u9898\u3001\u6b63\u6587\u548c\u6309\u94ae(\u4ece dumpsys notification \u91cc\u6458)\u3002 */
    private fun orbitNotifications(): String = sh("dumpsys notification --noredact")
        .split("NotificationRecord(").drop(1).filter { "pkg=com.orbit.assistant " in it }
        .joinToString(" || ") { rec ->
            rec.lines().map { it.trim() }
                .filter { it.startsWith("android.title=") || it.startsWith("android.text=") || it.startsWith("[") && "\"" in it }
                .joinToString(" | ")
        }.take(1500)

    private fun frame(dir: File, name: String) {
        val bmp = DeviceTaskState.frames.value ?: return
        runCatching { File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    private fun mainShot(dir: File, name: String) {
        val bmp = InstrumentationRegistry.getInstrumentation()
            .getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).takeScreenshot() ?: return
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 80, it) }
    }

    /** \u53ea\u8bb0\u5f55,\u4e0d\u6539\u52a8:\u771f\u5b9e\u6a21\u578b\u7684\u6bcf\u6b21\u56de\u590d\u548c\u4e0a\u4e00\u6b65\u7684\u5de5\u5177\u7ed3\u679c\u5199\u8fdb\u65e5\u5fd7\u3002 */
    private class Recorder(private val note: (String) -> Unit) {
        @Volatile var calls = 0
        @Volatile var inTokens = 0
        @Volatile var outTokens = 0
        /** \u6a21\u578b\u8c03\u8fc7\u7684\u5de5\u5177(\u540d\u5b57, \u53c2\u6570),\u6309\u5148\u540e\u3002 */
        val toolCalls: MutableList<Pair<String, String>> = java.util.Collections.synchronizedList(mutableListOf())

        fun wrap(inner: ChatModel) = object : ChatModel {
            override val capabilities = inner.capabilities
            override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
                messages.lastOrNull()?.parts?.filterIsInstance<Part.ToolResult>()?.forEach {
                    note("  result${if (it.isError) " ERROR" else ""}: ${it.content.take(400).replace('\n', ' ')}")
                }
                messages.lastOrNull()?.parts?.filterIsInstance<Part.Text>()?.forEach {
                    note("  user/tool text: ${it.text.take(300).replace('\n', ' ')}")
                }
                val t = System.currentTimeMillis()
                val reply = try {
                    inner.complete(system, messages, tools)
                } catch (e: Exception) {
                    note("model error: $e")
                    throw e
                }
                calls++
                reply.usage?.let { inTokens += it.inputTokens; outTokens += it.outputTokens }
                note("call#$calls ${System.currentTimeMillis() - t}ms stop=${reply.stopReason}")
                reply.parts.forEach { p ->
                    when (p) {
                        is Part.Text -> note("  say: ${p.text.take(500).replace('\n', ' ')}")
                        is Part.ToolCall -> {
                            toolCalls += p.name to p.argsJson
                            note("  tool: ${p.name} ${p.argsJson.take(300)}")
                        }
                        is Part.Thinking -> note("  think: ${p.text.take(200).replace('\n', ' ')}")
                        else -> Unit
                    }
                }
                return reply
            }
        }
    }
}
