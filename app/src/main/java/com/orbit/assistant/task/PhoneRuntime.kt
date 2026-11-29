package com.orbit.assistant.task

import android.content.pm.ApplicationInfo
import android.hardware.display.DisplayManager
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.webkit.MimeTypeMap
import com.orbit.assistant.cap.phone.a11y.AndroidScreen
import com.orbit.assistant.cap.phone.a11y.AppCopyReader
import com.orbit.assistant.cap.phone.a11y.ScreenAccessibility
import com.orbit.assistant.cap.phone.display.AgentDisplay
import com.orbit.assistant.cap.phone.display.LazyAgentDisplay
import com.orbit.assistant.cap.phone.display.PipInput
import com.orbit.assistant.cap.phone.shell.AppAudioKey
import com.orbit.assistant.cap.sandbox.AndroidSandbox
import com.orbit.assistant.cap.sandbox.SandboxDirs
import com.orbit.assistant.cap.sandbox.WorkspaceKey
import com.orbit.assistant.core.agent.RunProgress
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import com.orbit.assistant.core.workspace.SandboxPaths
import com.orbit.assistant.media.AudioShareExporter
import com.orbit.assistant.media.ShareableFile
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.shell.IOrbitShell
import com.orbit.assistant.takeover.Takeover
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** \u5df2\u63a5\u4e0a\u7684\u624b\u673a\u4fa7:shell\u3001\u65e0\u969c\u788d\u3001\u865a\u62df\u5c4f\u3001\u9759\u97f3\u3002 */
internal class PhoneSide(
    val shell: IOrbitShell, val a11y: ScreenAccessibility, val screen: AndroidScreen,
    val display: LazyAgentDisplay, val audio: AppMuter,
)

/**
 * \u5c0f\u7a97\u76f4\u63a5\u64cd\u4f5c\u7684\u53e3\u5b50:\u628a\u9884\u89c8\u753b\u9762\u4e0a\u7684\u5f52\u4e00\u5316\u5750\u6807\u6362\u7b97\u6210\u865a\u62df\u5c4f\u903b\u8f91\u5750\u6807,\u4ea4\u7ed9\u5185\u7f6e\u52a9\u624b\u6ce8\u5165\u3002
 * \u6ce8\u5165\u8d70\u540e\u53f0\u7ebf\u7a0b:injectStroke \u4f1a\u6309\u7b14\u8ff9\u65f6\u957f\u9010\u70b9 sleep,\u4e0d\u80fd\u5360\u7740\u754c\u9762\u7ebf\u7a0b\u3002
 */
internal class PipInputImpl(
    private val shell: IOrbitShell,
    private val display: AgentDisplay,
) : PipInput {
    override suspend fun tap(fx: Float, fy: Float) {
        withContext(Dispatchers.IO) {
            runCatching { shell.injectTap(display.displayId, (fx * display.width).toInt(), (fy * display.height).toInt()) }
        }
    }

    override suspend fun swipe(points: List<Pair<Float, Float>>, durationMs: Long) {
        if (points.size < 2) {
            if (points.size == 1) tap(points[0].first, points[0].second)
            return
        }
        withContext(Dispatchers.IO) {
            val n = points.size
            runCatching {
                shell.injectStroke(
                    display.displayId,
                    IntArray(n) { (points[it].first * display.width).toInt() },
                    IntArray(n) { (points[it].second * display.height).toInt() },
                    LongArray(n) { durationMs * it / (n - 1) },
                )
            }
        }
    }

    override suspend fun back() {
        withContext(Dispatchers.IO) {
            runCatching { shell.injectKey(display.displayId, KeyEvent.KEYCODE_BACK) }
        }
    }
}

/**
 * \u624b\u673a\u4fa7\u8fd0\u884c\u65f6:\u6d6e\u5c42\u58f0\u97f3\u3001\u9759\u97f3\u89c4\u5219\u3001\u76ee\u6807 App \u76d1\u89c6\u3001\u6d4f\u89c8\u5668\u9875\u89e6\u6478\u6682\u505c\u3001\u4ee5\u53ca\u82e5\u5e72\u624b\u673a\u4fa7\u5c0f\u52a9\u624b\u3002
 * \u539f TaskRun \u91cc\u7684\u5bf9\u5e94\u51fd\u6570\u6574\u4f53\u642c\u5230\u8fd9\u91cc;\u9700\u8981\u8bfb/\u5199\u7684 TaskRun \u77ac\u65f6\u5b57\u6bb5\u7ecf lambda \u6ce8\u5165\u3002
 */
internal class PhoneRuntime(
    private val service: TaskService,
    private val conversationId: String,
    private val scope: CoroutineScope,
    private val state: TaskRunState,
    private val publish: (TaskState) -> Unit,
    private val phone: () -> PhoneSide?,
    private val takeover: () -> Takeover?,
    private val gate: () -> TaskGate?,
    private val handoverRef: () -> Takeover?,
    private val sideScope: () -> CoroutineScope?,
    private val sandbox: () -> AndroidSandbox,
    private val setMuteFailedFor: (String?) -> Unit,
    private val workspaceKey: () -> WorkspaceKey = { WorkspaceKey.Conversation(conversationId) },
) {
    /** \u6d6e\u5c42\u4e0a\u7684\u58f0\u97f3\u5f00\u5173:\u6062\u590d\u8fc7\u58f0\u97f3\u7684\u518d\u6309\u4e00\u6b21\u9759\u56de\u53bb,\u6ca1\u6062\u590d\u7684\u6309\u4e00\u6b21\u6062\u590d(\u91cd\u590d\u70b9\u51fb\u91cd\u8bd5\u771f\u5b9e\u52a8\u4f5c);\u6ca1\u6709\u624b\u673a\u4fa7\u6216\u76ee\u6807 App \u65f6\u4e0d\u52a8\u3002 */
    fun togglePipSound() {
        scope.launch(Dispatchers.IO) {
            val restored = pipSoundRestored()
            val targetPkg = phone()?.screen?.target?.value?.packageName
            val handed = takeover()?.handedOverPackage
            Log.i(TAG, "togglePipSound restored=$restored target=$targetPkg handed=$handed unmuted=${phone()?.audio?.userUnmuted?.value}")
            if (restored) mutePipSound(takeover()) {
                val p = phone() ?: return@mutePipSound
                val target = p.screen.target.value ?: return@mutePipSound
                if (!p.audio.muteAgain(target.packageName, copyUser(target.userId))) {
                    Log.w(TAG, "could not mute again ${target.packageName} from pip")
                }
            } else restorePipSound(takeover()) {
                val p = phone() ?: return@restorePipSound
                val target = p.screen.target.value ?: return@restorePipSound
                if (!p.audio.unmute(target.packageName, copyUser(target.userId))) {
                    Log.w(TAG, "could not restore sound of ${target.packageName} from pip")
                }
            }
        }
    }

    /** \u5c0f\u7a97\u5f53\u524d\u76ee\u6807\u7684\u58f0\u97f3\u662f\u5426\u5df2\u88ab\u7528\u6237\u6062\u590d\u8fc7:\u63a5\u7ba1\u4e2d\u770b\u4ea4\u51fa\u53bb\u7684\u5305,\u5426\u5219\u770b\u865a\u62df\u5c4f\u76ee\u6807;\u952e\u7684\u53d6\u6cd5\u4e0e unmute/muteAgain \u4e00\u81f4\u3002 */
    fun pipSoundRestored(): Boolean {
        val p = phone() ?: return false
        val target = p.screen.target.value
        val pkg = takeover()?.handedOverPackage ?: target?.packageName ?: return false
        val user = target?.takeIf { it.packageName == pkg }?.let { copyUser(it.userId) }
        return AppAudioKey.of(pkg, user) in p.audio.userUnmuted.value
    }

    internal suspend fun shareWorkspaceAudio(path: String): ShareableFile? = withContext(Dispatchers.IO) {
        val trimmed = path.trim()
        val prefix = SandboxPaths.WORKSPACE + "/"
        if (!trimmed.startsWith(prefix)) return@withContext null
        val rel = trimmed.removePrefix(prefix)
        if (rel.isEmpty() || rel.split('/').any { it.isEmpty() || it == "." || it == ".." }) return@withContext null
        val dirs = SandboxDirs(service)
        val bytes = dirs.tree.shared {
            dirs.gate.openRead(dirs.workspace(workspaceKey()), rel).use { g ->
                if (g.size > 20L * 1024 * 1024) null else g.read(0, g.size.toInt())
            }
        } ?: return@withContext null
        val mime = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(trimmed.substringAfterLast('.', "").lowercase())
            ?.takeIf { it.startsWith("audio/") } ?: "audio/wav"
        AudioShareExporter(service).save(bytes, mime, trimmed.substringAfterLast('/'))
    }

    /**
     * \u8fd9\u6b21\u4efb\u52a1\u7684\u9759\u97f3\u89c4\u5219(\u89c1 [AppMuter]):Orbit \u81ea\u5df1\u4e0d\u9759;\u6ca1\u6709\u684c\u9762\u5165\u53e3\u7684\u7cfb\u7edf\u5305\u4e0d\u9759(\u7cfb\u7edf\u754c\u9762\u3001\u9009\u62e9\u6846\u4e00\u7c7b);
     * \u7528\u6237\u5728\u4e3b\u5c4f\u4e0a\u770b\u5f97\u89c1\u7684\u4e0d\u9759;\u6ca1\u9759\u6210\u7684\u8bb0\u4e0b,\u4efb\u52a1\u8fdb\u5ea6\u4e0a\u63d0\u793a\u53ef\u80fd\u51fa\u58f0\u3002
     */
    fun appMuter(shell: IOrbitShell, audio: AudioMute): AppMuter {
        val pm = service.packageManager
        val own = service.packageName
        fun system(pkg: String) = runCatching {
            pm.getApplicationInfo(pkg, 0).flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        }.getOrElse { runCatching { shell.isSystemPackage(pkg) }.getOrDefault(false) }
        return AppMuter(
            audio,
            enabled = { FeatureFlags.get(service).muteTarget() },
            mutable = { pkg -> pkg != own && (runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull() != null || !system(pkg)) },
            onMainScreen = { pkg, user -> runCatching { shell.visibleOnMainScreen(pkg, user ?: AppCopyReader.myUser) }.getOrDefault(true) },
            failed = { pkg ->
                setMuteFailedFor(pkg)
                publish(state._state.value)
            },
        )
    }

    /** \u4efb\u52a1\u6240\u5c5e\u7684\u7528\u6237 → \u9759\u97f3\u6309\u54ea\u4e00\u4efd:\u672c\u6765\u90a3\u4efd(\u6216\u8bfb\u4e0d\u5230)\u4e3a null,\u53e6\u4e00\u4efd\u7528\u6237\u91cc\u7684\u4e3a\u90a3\u4e2a\u7528\u6237\u7f16\u53f7\u3002 */
    fun copyUser(userId: Int): Int? = userId.takeIf { it >= 0 && it != AppCopyReader.myUser }

    /**
     * \u7cfb\u7edf\u5728\u7528\u6237\u4e3b\u5c4f\u4e0a\u95ee\u6253\u5f00\u54ea\u4e00\u4e2a(\u89c1 [AndroidScreen.userPick]):\u505c\u5728\u8fd9\u91cc,\u80f6\u56ca\u4e0a\u8bf7\u7528\u6237\u5728\u5c4f\u5e55\u4e0a\u9009\u4e00\u4e0b,\u9009\u597d\u81ea\u52a8\u63a5\u7740\u505a;
     * \u9009\u51fa\u6765\u7684 App \u8981\u7528\u6237\u4eb2\u624b\u5904\u7406\u7684,\u7559\u5728\u4e3b\u5c4f,\u8bf7\u7528\u6237\u5904\u7406\u597d\u4e86\u70b9\u7ee7\u7eed\u3002\u4e0d\u5728\u7b49\u65f6\u76f4\u63a5\u8fd4\u56de\u3002
     */
    suspend fun awaitUserPick(screen: AndroidScreen, gate: TaskGate, setWaiting: (TaskState?) -> Unit) {
        val pick = screen.userPick.value ?: return
        setWaiting(TaskState.Held(TaskGate.userStep(TaskGate.pickCopy(pick.app))))
        val r = screen.awaitUserPick() as? AndroidScreen.PickResult.NeedsUser ?: return
        gate.pauseForUser(TaskGate.finishCopy(r.app), setWaiting)
        screen.afterUserStep(r)
    }

    /**
     * \u76ee\u6807 App \u6362\u4e86\u5c31\u9759\u97f3(\u542f\u52a8\u524d\u591a\u534a\u5df2\u9759\u4e0a,\u8fd9\u91cc\u8865\u4e0a\u6ca1\u9759\u6210\u7684),\u5e76\u76ef\u7740\u5b83\u6709\u6ca1\u6709\u88ab\u7528\u6237\u632a\u5230\u4e3b\u5c4f\u3002
     */
    fun watchTarget(p: PhoneSide, states: DeviceStateWatcher) {
        val side = sideScope() ?: return
        side.launch(Dispatchers.IO) {
            p.screen.foregroundApps().collect { t ->
                if (handoverRef()?.handedOver != true) p.audio.opened(t.packageName, copyUser(t.userId))
                delay(FOREGROUND_GAP_MS)
            }
        }
        side.launch(Dispatchers.IO) {
            val stage = takeover()?.stage ?: MutableStateFlow(Takeover.Stage.None)
            combine(p.screen.target, p.audio.userUnmuted, stage) { _, _, _ -> }.collect {
                state._pipSoundOn.value = pipSoundRestored()
            }
        }
        side.launch(Dispatchers.IO) {
            p.screen.target.filterNotNull().collectLatest { t ->
                state._appShown.value = true
                if (handoverRef()?.handedOver != true) p.audio.opened(t.packageName, copyUser(t.userId))
                val displayId = p.display.current?.displayId
                if (t.taskId >= 0 && displayId != null) {
                    states.taskMovedAway(displayId, t.taskId).collect {
                        if (handoverRef()?.handedOver == true) return@collect
                        gate()?.onTaskMovedAway()
                        publish(state._state.value)
                    }
                }
            }
        }
    }

    /**
     * \u7528\u6237\u5728\u6d4f\u89c8\u5668\u9875\u4e0a\u4eb2\u624b\u6478\u4e86\u501f\u7ed9\u8fd9\u4e2a\u4efb\u52a1\u7684\u9875\u9762:\u6b63\u5728\u5e72\u6d3b\u65f6\u9a6c\u4e0a\u663e\u793a\u6682\u505c,\u4e0b\u4e00\u4e2a\u4f1a\u6539\u52a8\u5c4f\u5e55\u7684\u5de5\u5177\u4e4b\u524d\u505c\u4e0b,
     * \u7528\u6237\u70b9\u300c\u7ee7\u7eed\u300d\u518d\u63a5\u7740\u505a(\u89c1 [TaskGate.onUserOnPage])\u3002\u7b49\u7528\u6237\u56de\u7b54\u3001\u63a5\u7ba1\u4e2d\u7b49\u522b\u7684\u72b6\u6001\u4e0d\u52a8\u3002\u4e3b\u7ebf\u7a0b\u3002
     */
    fun userOnPage() {
        if (state._state.value !is TaskState.Running) return
        val g = gate() ?: return
        g.onUserOnPage()
        publish(state._state.value)
    }

    /** \u4e3b\u5c4f\u4e0a\u8be5\u5305\u6700\u4e0a\u9762\u90a3\u4e2a\u7a97\u53e3\u7684\u6807\u9898;\u7a97\u53e3\u6309\u4ece\u4e0a\u5230\u4e0b\u6392\u5217\u3002 */
    fun mainWindowTitle(a11y: ScreenAccessibility, packageName: String): String? = runCatching {
        a11y.windowsOn(Display.DEFAULT_DISPLAY).firstNotNullOfOrNull { w ->
            w.title?.toString()?.takeIf { it.isNotBlank() && w.root?.packageName?.toString() == packageName }
        }
    }.getOrNull()

    /** \u6c99\u7bb1\u8fd9\u4e00\u6b65\u7684\u8bf4\u660e\u5199\u5230\u4efb\u52a1\u5361\u7247\u4e0a(\u5f53\u524d\u8fd9\u4e00\u6b65\u7684 note)\u3002 */
    fun sandboxNote(text: String) {
        val s = state._state.value as? TaskState.Running ?: return
        publish(s.copy(note = text))
    }

    fun sandboxOnline() = (sandbox().status() as? SandboxStatus.Ready)?.network == true

    /**
     * \u7b49\u53e6\u4e00\u4e2a\u4efb\u52a1\u653e\u5f00 [app] \u7684\u8fd9\u6bb5\u65f6\u95f4:\u5bf9\u5916\u7684\u8fdb\u5c55\u5199\u300c\u7b49\u53e6\u4e00\u4e2a\u4efb\u52a1\u7528\u5b8c [app]\u300d,\u4ecd\u662f Running,\u4e0d\u662f\u6682\u505c\u3001\u4e5f\u4e0d\u8981\u4f60\u5904\u7406;
     * \u7b49\u5b8c(\u653e\u5f00\u4e86\u3001\u7b49\u4e0d\u5230\u3001\u88ab\u505c\u6389)\u628a\u7b49\u4e4b\u524d\u90a3\u4e00\u53e5\u653e\u56de\u53bb\u3002\u7b49\u4e4b\u524d\u4e0d\u5728\u5e72\u6d3b(\u6bd4\u5982\u5df2\u7ecf\u505c\u4e0b\u6765\u8981\u4f60\u5904\u7406)\u5c31\u4e0d\u6539\u3002
     */
    suspend fun <T> waitingForApp(app: String, wait: suspend () -> T): T {
        val before = state._state.value as? TaskState.Running ?: return wait()
        val waiting = before.copy(progress = RunProgress.WaitingForApp(app))
        publish(waiting)
        try {
            return wait()
        } finally {
            if (state._state.value == waiting) publish(before)
        }
    }

    @Suppress("DEPRECATION")
    fun mainScreenMetrics(): DisplayMetrics = DisplayMetrics().also {
        service.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(it)
    }

    private companion object {
        const val TAG = "OrbitTask"
        /** Orbit \u5c4f\u4e0a\u7684\u524d\u53f0 App \u4e24\u6b21\u91cd\u8bfb\u4e4b\u95f4\u81f3\u5c11\u9694\u8fd9\u4e48\u4e45\u3002 */
        const val FOREGROUND_GAP_MS = 300L
    }
}
