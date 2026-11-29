package com.orbit.assistant.task

import android.os.IBinder
import android.util.DisplayMetrics
import com.orbit.assistant.browser.PageLoans
import com.orbit.assistant.cap.phone.a11y.LazyPhoneScreen
import com.orbit.assistant.cap.web.WebStack
import com.orbit.assistant.cap.web.WebTab
import com.orbit.assistant.core.device.access.AppAccessDenied
import com.orbit.assistant.core.agent.SpeedFlags
import com.orbit.assistant.core.cap.phone.AppPacePlan
import com.orbit.assistant.core.model.decision.DecisionModel
import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import com.orbit.assistant.core.learn.knowledge.KnowledgeStore
import com.orbit.assistant.core.learn.memory.MemoryStore
import com.orbit.assistant.core.learn.memory.ProfileEntry
import com.orbit.assistant.core.learn.memory.TaskMemoryStore
import com.orbit.assistant.core.learn.memory.UserUtterances
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.run.ResourceScope
import com.orbit.assistant.core.run.trace.RunTrace
import com.orbit.assistant.core.model.usage.RunUsageTally
import com.orbit.assistant.core.model.usage.DeepSeekRunCost
import com.orbit.assistant.core.run.RunSpec
import com.orbit.assistant.core.tool.ToolDispatcher
import com.orbit.assistant.core.screen.user.UserScreenSource
import com.orbit.assistant.record.DetailedTraces
import com.orbit.assistant.record.RunHandle
import com.orbit.assistant.record.RunStore
import com.orbit.assistant.settings.RunApproval
import com.orbit.assistant.settings.MemorySwitches
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * \u4e00\u6b21\u8fd0\u884c\u88c5\u914d\u8fc7\u7a0b\u4e2d\u5404\u9636\u6bb5\u5171\u7528\u3001\u6536\u5c3e\u65f6\u8981\u653e\u6389\u7684\u72b6\u6001\u3002
 * \u5404\u9636\u6bb5([assembleModels]\u3001[assemblePhone]…)\u628a\u5efa\u597d\u7684\u4e1c\u897f\u8bb0\u5728\u8fd9\u91cc;\u4e0d\u7ecf\u300c\u5efa\u5b8c\u518d\u8bb0\u5230\u53d8\u91cf\u300d,\u53d6\u6d88\u843d\u5728\u4e2d\u95f4\u4e5f\u4e0d\u4f1a\u6f0f\u3002
 */
internal class RunAssembly(
    val traces: DetailedTraces,
    // \u6574\u4e2a\u8fd0\u884c\u5171\u7528\u4e00\u4efd\u5df2\u62a5\u544a Token \u9884\u7b97\uff1b\u5b50\u4efb\u52a1\u6cbf\u7528\u534f\u7a0b\u4e0a\u4e0b\u6587\u91cc\u7684\u8fd9\u4efd\uff0c\u4e0d\u53e6\u5f00\u989d\u5ea6\u3002
    val tokenBudget: Long?,
    showCost: Boolean,
    // \u8be2\u95ee / \u81ea\u4e3b:\u5f00\u5de5\u65f6\u53d6\u4e00\u4efd,\u5f00\u53d1\u8005\u9009\u9879\u91cc\u6362\u5f00\u5173\u65f6\u8ddf\u7740\u53d8;\u6536\u5c3e\u65f6\u4ea4\u8fd8
    val approvalControl: com.orbit.assistant.settings.ApprovalControl,
    // \u4efb\u52a1\u671f\u95f4\u7684\u65c1\u8def\u534f\u7a0b(\u52a9\u624b\u8fde\u63a5\u72b6\u6001\u3001\u9759\u97f3\u4e0e\u632a\u8d70\u76d1\u89c6\u3001\u72b6\u6001\u53d1\u5e03),\u4efb\u52a1\u7ed3\u675f\u4e00\u5e76\u53d6\u6d88
    val side: CoroutineScope,
) {
    // \u865a\u62df\u5c4f\u3001\u7f51\u9875\u663e\u793a\u7b49:\u5efa\u597d\u5f53\u573a\u5f52\u5b83,\u6536\u5c3e\u65f6\u4e00\u8d77\u653e\u6389
    val resources = ResourceScope()
    val traceTicket = traces.ticket()
    // \u8fd9\u6b21\u8fd0\u884c\u91cc\u7ecf\u8ba1\u91cf\u7684\u6a21\u578b\u8bf7\u6c42(\u542b\u65c1\u8def\u8c03\u7528),\u6536\u5c3e\u65f6\u8bb0\u8fdb\u8fd0\u884c\u8bb0\u5f55
    val tally = RunUsageTally(tokenBudget, if (showCost) DeepSeekRunCost() else null)
    // \u624b\u673a\u4e00\u4fa7(\u5185\u7f6e\u52a9\u624b\u3001\u65e0\u969c\u788d\u3001\u865a\u62df\u5c4f)\u7b2c\u4e00\u6b21 launch_app \u65f6\u624d\u63a5\u4e0a:\u53ea\u7528\u7f51\u9875\u3001\u6c99\u7bb1\u7684\u4efb\u52a1\u4e0d\u9700\u8981\u5b83\u4eec
    var connection: com.orbit.assistant.cap.phone.shell.ShellBinding? = null
    var smsLogin: com.orbit.assistant.cap.phone.sms.AndroidSmsLogin? = null
    var watcher: DeviceStateWatcher? = null
    var mute: AudioMute? = null
    // \u6a21\u578b\u6807\u4e0b\u7684\u4efb\u52a1\u7ed3\u675f\u65f6\u5404 App \u7684\u53bb\u7559(\u5728\u624b\u673a\u7aef\u53e3\u4e0a);\u6536\u5c3e\u65f6\u4ea4\u7ed9\u5185\u7f6e\u52a9\u624b
    var afterTask: com.orbit.assistant.core.screen.uistate.AfterTaskMarks? = null
    var shellDeath: IBinder.DeathRecipient? = null
    var shellBinder: IBinder? = null
    var record: RunHandle? = null
    var runStore: RunStore? = null
    // \u7b2c\u4e00\u6b21\u6253\u5f00\u7f51\u5740\u65f6\u624d\u5efa;\u6ca1\u5efa\u8fc7\u5c31\u4e0d\u7528\u5173
    var webStack: WebStack? = null
    // \u5f53\u524d\u754c\u9762(\u624b\u673a/\u7f51\u9875)\u8981\u770b\u5206\u53d1\u5668;\u753b\u4e2d\u753b\u7684\u753b\u9762\u6765\u6e90\u968f\u5b83\u5207\u6362
    var dispatcher: ToolDispatcher? = null
    var mcpEvents: AutoCloseable? = null
    var liveFeed: AutoCloseable? = null
    var approval: RunApproval? = null
    // \u5e94\u7528\u8bbf\u95ee\u8fb9\u754c:\u5de5\u5177\u548c\u9884\u89c8\u753b\u9762\u5171\u7528\u4e00\u4efd(\u63a5\u624b\u673a\u7aef\u53e3\u65f6\u5efa),\u7a97\u53e3\u6ca1\u53d8\u65f6\u6838\u5bf9\u7ed3\u679c\u76f4\u63a5\u6cbf\u7528,\u9884\u89c8\u4e0d\u5fc5\u6bcf\u4e00\u5e27\u90fd\u95ee\u7a97\u53e3
    var accessGuard: com.orbit.assistant.core.screen.uistate.AppAccessScreenPort? = null
    var smsPrivacy: com.orbit.assistant.core.cap.phone.sms.SmsPrivateScreen? = null

    suspend fun previewAllowed(): Boolean {
        if (smsPrivacy?.imagesPrivate == true) return false
        val guard = accessGuard ?: return false
        return try {
            guard.checkAppAccess()
            true
        } catch (e: CancellationException) { throw e }
        catch (_: AppAccessDenied) { false }
    }
}

internal class RunModels(
    val model: ChatModel,
    // \u7528\u6237\u5728\u6d4f\u89c8\u5668\u9875\u4e0a\u5bf9\u7740\u4e00\u9875\u95ee\u7684:\u90a3\u4e00\u9875\u501f\u7ed9\u8fd9\u4e2a\u4efb\u52a1\u5f53\u5f53\u524d\u7f51\u9875\u6807\u7b7e
    val pageLoan: PageLoans.Loan<WebTab>?,
    val light: ChatModel?,
    val decision: DecisionModel?,
    val routedLight: ChatModel?,
    val vision: ChatModel?,
    val visionFallbacks: List<ChatModel>,
    val lightFallbacks: List<ChatModel>,
    val mainFallbacks: List<ChatModel>,
    val mainProviderIds: List<String?>,
    val knowledge: KnowledgeStore,
    val skills: GuideCatalog,
)

internal class RunPhone(
    val appAccess: com.orbit.assistant.settings.AppAccessStore,
    val metrics: DisplayMetrics,
    val pace: AppPacePlan,
    val shellUp: MutableStateFlow<Boolean>,
    val states: DeviceStateWatcher,
    val phoneScreen: LazyPhoneScreen,
    val accessedPhone: com.orbit.assistant.core.screen.uistate.AppAccessScreenPort,
    val privatePhone: com.orbit.assistant.core.cap.phone.sms.SmsPrivateScreen,
)

internal class RunRecord(val sink: RunSink, val trace: RunTrace?)

internal class RunMemory(
    val apps: List<Pair<String, String>>,
    val speed: SpeedFlags,
    val switches: MemorySwitches,
    val memory: MemoryStore?,
    val taskMemory: TaskMemoryStore?,
    val profileSnapshot: List<ProfileEntry>,
    val utterances: UserUtterances,
    val catalog: GuideCatalog,
)

internal class RunPrompt(val userScreens: UserScreenSource, val basePrompt: String, val personaLabel: String?, val runSpec: RunSpec)

internal class RunTools(val runApproval: RunApproval, val promptHook: com.orbit.assistant.plugin.PluginPromptHook, val tools: ToolDispatcher)
