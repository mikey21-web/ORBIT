package com.orbit.assistant.task

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.core.cap.phone.AppPacePlan
import com.orbit.assistant.core.device.shell.AccessibilityRepair
import com.orbit.assistant.core.device.shell.HelperRestart
import com.orbit.assistant.settings.ui.StatusCopy
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.DeadObjectException
import android.os.IBinder
import android.util.DisplayMetrics
import android.os.RemoteException
import android.util.Log
import com.orbit.assistant.cap.phone.a11y.AndroidScreen
import com.orbit.assistant.cap.phone.a11y.AppCopyReader
import com.orbit.assistant.cap.phone.a11y.CalendarBulkWriter
import com.orbit.assistant.cap.phone.a11y.LazyPhoneScreen
import com.orbit.assistant.cap.phone.a11y.ScreenAccessibility
import com.orbit.assistant.cap.phone.a11y.PhoneUnavailable
import com.orbit.assistant.cap.phone.a11y.launchableApps
import com.orbit.assistant.task.ConfirmationNotifier
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.core.agent.GateReason
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.device.access.AppAccessDenied
import com.orbit.assistant.core.run.RunOrigin
import com.orbit.assistant.core.safety.gate.TargetAppRestoreFailed
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.cap.phone.display.AgentDisplay
import com.orbit.assistant.cap.phone.display.LazyAgentDisplay
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.settings.Prerequisites
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import com.orbit.assistant.core.cap.web.WEB
import com.orbit.assistant.task.TaskRun.Companion.SHELL_WAIT_MS
import com.orbit.assistant.task.TaskRun.Companion.DISPLAY_RETRY_MS
import com.orbit.assistant.task.TaskRun.Companion.WAITING_DISPLAY
import com.orbit.assistant.task.TaskRun.Companion.A11Y_WAIT_MS
import com.orbit.assistant.task.TaskRun.Companion.NO_PHONE_HELPER
import com.orbit.assistant.task.TaskRun.Companion.NO_PHONE_HELPER_USB
import com.orbit.assistant.task.TaskRun.Companion.NO_PHONE_HELPER_SHIZUKU
import com.orbit.assistant.task.TaskRun.Companion.TAG

// \u8fd0\u884c\u88c5\u914d:\u63a5\u624b\u673a\u3001\u51c6\u5907\u624b\u673a\u7aef\u53e3\u3001\u9501\u5c4f\u5173\u5361
internal suspend fun TaskRun.assemblePhone(a: RunAssembly): RunPhone {
    var watcher by a::watcher
    var afterTask by a::afterTask
    var accessGuard by a::accessGuard
    var smsPrivacy by a::smsPrivacy
    val appAccess = (service.application as OrbitApp).appAccess
    val metrics = phoneRuntime.mainScreenMetrics()
    // \u5728 App \u91cc\u64cd\u4f5c\u7684\u8282\u594f(\u8bbe\u7f6e › \u4efb\u52a1\u8fd0\u884c,\u672a\u8986\u76d6\u7684 App \u8ddf\u968f\u5168\u5c40;\u8bc4\u6d4b\u3001\u771f\u673a\u9a8c\u6536\u6309\u94a9\u5b50\u8986\u76d6,
    // \u94a9\u5b50\u8bbe\u4e86\u6863\u4f4d\u65f6\u6309\u5e94\u7528\u8986\u76d6\u4e0d\u53c2\u4e0e——\u8bc4\u6d4b\u8981\u7684\u662f\u786e\u5b9a)
    val hooked = env.evalHooks.operatingPace
    val pace = AppPacePlan(hooked ?: FeatureFlags.get(service).operatingPace(), if (hooked == null) FeatureFlags.get(service).appPaceOverrides() else emptyMap())
    // \u52a9\u624b\u662f\u5426\u8fde\u7740;\u6ca1\u63a5\u4e0a\u624b\u673a\u4e4b\u524d\u5f53\u4f5c\u8fde\u7740(\u7f51\u9875\u3001\u6c99\u7bb1\u7684\u6b65\u9aa4\u4e0d\u770b\u5b83)
    val shellUp = MutableStateFlow(true)
    val states = DeviceStateWatcher(service) { id -> phone?.shell?.topTaskId(id) ?: -1 }.also { watcher = it }

    val phoneScreen = LazyPhoneScreen(metrics.widthPixels, metrics.heightPixels,
        listApps = { withContext(Dispatchers.IO) { launchableApps(service.packageManager, service.packageName) } },
        // \u53e6\u4e00\u4efd\u7528\u6237\u91cc\u7684 App \u8981\u95ee\u5185\u7f6e\u52a9\u624b:\u52a9\u624b\u5df2\u7ecf\u8fde\u7740\u624d\u95ee,\u4e0d\u4e3a\u5b83\u53bb\u63a5
        appCopies = {
            phoneServices.hub.shell.value?.let { s ->
                withContext(Dispatchers.IO) { runCatching { AppCopyReader.read(s, launchableApps(service.packageManager, service.packageName)) }.getOrNull() }
            }.orEmpty()
        },
        // shareWorkspaceAudio is always supplied to AndroidScreen above, so this capability check stays lazy.
        canShareAudio = true,
        calendarBulkWriter = { events ->
            withContext(Dispatchers.IO) { CalendarBulkWriter.insert(service, events) }
        },
    ) { connectPhone(a, appAccess, metrics, pace, shellUp, states) }
    val accessedPhone = com.orbit.assistant.core.screen.uistate.AppAccessScreenPort(
        phoneScreen, appAccess,
        packages = { phone?.screen?.accessPackages().orEmpty() },
        protectedUi = { appAccess.sensitiveUi }, ownPackage = service.packageName,
        windowToken = { ScreenAccessibility.windowGeneration() },
    ).also { accessGuard = it }
    val privatePhone = com.orbit.assistant.core.cap.phone.sms.SmsPrivateScreen(accessedPhone).also { smsPrivacy = it }
    afterTask = phoneScreen.afterTask
    return RunPhone(appAccess, metrics, pace, shellUp, states, phoneScreen, accessedPhone, privatePhone)
}

/** \u63a5\u4e0a\u624b\u673a:\u8fde\u5185\u7f6e\u52a9\u624b\u3001\u7b49\u65e0\u969c\u788d\u3001\u5907\u597d(\u5230\u7b2c\u4e00\u6b21 launch_app \u624d\u5efa\u7684)\u865a\u62df\u5c4f;\u7f3a\u4e00\u6837\u5c31\u62a5 phone_unavailable\u3002 */
internal suspend fun TaskRun.connectPhone(a: RunAssembly, appAccess: com.orbit.assistant.settings.AppAccessStore, metrics: DisplayMetrics, pace: AppPacePlan, shellUp: MutableStateFlow<Boolean>, states: DeviceStateWatcher): AndroidScreen {
    var connection by a::connection
    var mute by a::mute
    var shellDeath by a::shellDeath
    var shellBinder by a::shellBinder
    var dispatcher by a::dispatcher
    val resources = a.resources
    val side = a.side
    // \u7248\u672c\u8981\u6c42\u53ea\u5c5e\u4e8e\u624b\u673a\u64cd\u4f5c;\u65e7\u7cfb\u7edf\u4ecd\u53ef\u804a\u5929\u3001\u4f7f\u7528\u7f51\u9875\u548c\u6c99\u7bb1,\u4e5f\u4e0d\u5e94\u88ab\u5f15\u5bfc\u53bb\u914d\u5bf9\u4e0d\u652f\u6301\u7684\u52a9\u624b\u3002
    if (Build.VERSION.SDK_INT < Prerequisites.MIN_SDK) throw PhoneUnavailable(TaskService.TOO_OLD)
    val conn = connection ?: phoneServices.sharedShell.acquire().also { connection = it }
    val shell = withTimeoutOrNull(SHELL_WAIT_MS) { conn.shell.filterNotNull().first() }
        ?: run {
            phoneServices.setupPrompt.request(conversationId, runState.runId.value)
            // \u53ea\u7528 USB \u547d\u4ee4\u8d77\u8fc7\u7684\u52a9\u624b\u505c\u4e86:\u7167\u5b9e\u8bf4\u8981\u518d\u8fd0\u884c\u547d\u4ee4,\u4e0d\u8ba9\u4eba\u53bb\u627e\u65e0\u7ebf\u8c03\u8bd5
            throw PhoneUnavailable(
                when (phoneServices.shellControl.restart) {
                    HelperRestart.UsbCommand -> NO_PHONE_HELPER_USB
                    HelperRestart.Shizuku -> NO_PHONE_HELPER_SHIZUKU
                    HelperRestart.Wireless, HelperRestart.None -> NO_PHONE_HELPER
                },
            )
        }
    // \u670d\u52a1\u5361\u5728\u300c\u5f00\u7740\u5374\u6ca1\u8fd0\u884c\u300d\u3001\u6b63\u5728\u81ea\u52a8\u91cd\u542f\u65f6\u591a\u7b49\u4e00\u4f1a\u513f,\u4fee\u597d\u4e86\u63a5\u7740\u505a,\u653e\u5f03\u4e86\u7167\u5e38\u62a5\u9519
    val a11y = AccessibilityRepair.awaitService(ScreenAccessibility.instance, phoneServices.recovery.accessibilityRepair.phase, A11Y_WAIT_MS)
        ?: throw PhoneUnavailable(StatusCopy.accessibilityUnavailable(phoneServices.recovery.accessibility.value.enabled))
    recovery.beginRun(shell, key)
    // \u53ea\u6709\u7528\u8fc7\u624b\u673a\u7684\u4efb\u52a1\u624d\u8ddf\u7740 shell \u7684\u6b7b\u6d3b:shell \u6ca1\u4e86,\u865a\u62df\u5c4f\u548c\u4e0a\u9762\u7684 App \u4e00\u8d77\u6ca1\u4e86
    shellDeath = IBinder.DeathRecipient {
        shellDied = true
        val running = loop
        if (running != null) running.cancel() else job?.cancel()
    }.also { shell.asBinder().linkToDeath(it, 0) }
    shellBinder = shell.asBinder()
    side.launch { conn.shell.map { it != null }.collect { shellUp.value = it } }
    val agentDisplay = LazyAgentDisplay(metrics.widthPixels, metrics.heightPixels, sizeOf = { it.width to it.height }) {
        suspend fun create() = resources.acquire(Dispatchers.IO, AgentDisplay::release) { AgentDisplay(shell, metrics.widthPixels, metrics.heightPixels, metrics.densityDpi, service.getSystemService(DisplayManager::class.java)) }
        try {
            create()
        } catch (e: Exception) {
            if (e is CancellationException || e !is IllegalStateException && e !is RemoteException) throw e
            if (!parallel || !service.otherRunHasDisplay(this@connectPhone)) throw e
            // \u5916\u58f3\u5efa\u4e0d\u51fa\u7b2c\u4e8c\u5757\u5c4f:\u8fd9\u6b21\u8fd0\u884c\u671f\u95f4\u4e0d\u518d\u5e76\u884c;\u672c\u4efb\u52a1\u6392\u5728\u540e\u9762,\u7b49\u522b\u7684\u4efb\u52a1\u7684\u5c4f\u90fd\u653e\u6389\u518d\u5efa
            service.taskState.markSecondDisplayFailed()
            publish(TaskState.Held(GateReason.queued(WAITING_DISPLAY)))
            while (service.otherRunHasDisplay(this@connectPhone)) delay(DISPLAY_RETRY_MS)
            create()
        }.also { d ->
            activePhoneDisplay = d
            runState._displayId.value = d.displayId
            runState._pipInput.value = PipInputImpl(shell, d)
            side.launch {
                combine(d.frames, runState._appShown.flow) { frame, shown -> frame to shown }.collect { (frame, shown) ->
                    if (dispatcher?.surface != WEB) {
                        val allowed = frame.takeIf { a.previewAllowed() }
                        if (dispatcher?.surface != WEB) {
                            runState._frames.value = allowed
                            runState._phoneFrames.value = allowed.takeIf { shown }
                        }
                    }
                }
            }
            side.launch {
                appAccess.state.collect {
                    if (dispatcher?.surface != WEB && !a.previewAllowed()) {
                        runState._frames.value = null
                        runState._phoneFrames.value = null
                    }
                }
            }
        }
    }
    val audio = recovery.audioMute(shell, key).also { mute = it }
    val muter = phoneRuntime.appMuter(shell, audio)
    // \u5360\u7528\u767b\u8bb0\u91cc\u7684\u540d\u5b57:\u53e6\u4e00\u4efd\u7528\u6237\u91cc\u7684\u90a3\u4efd\u5355\u72ec\u5360,\u548c\u672c\u6765\u90a3\u4efd\u4e92\u4e0d\u6321;\u5360\u7740\u7684\u4efb\u52a1\u8fd8\u5728\u4e0d\u5728\u7528\u5b83,\u95ee\u5185\u7f6e\u52a9\u624b
    fun claimKey(pkg: String, user: Int?) = if (user == null) pkg else "$pkg@$user"
    fun stillUsed(pkg: String, user: Int?): () -> Boolean = {
        runCatching { if (user == null) shell.displayOfPackage(pkg) else shell.displayOfPackageInUser(pkg, user) }.getOrDefault(-1) >= 0
    }
    val screen = AndroidScreen(
        a11y, shell, agentDisplay, { recovery.markClipHeld(it) },
        clipLock = service.clipLock, checkOtherTasks = parallel,
        reserve = { pkg -> service.reservePackage(pkg, key, stillUsed(pkg, null)) },
        reserveCopy = { pkg, user -> service.reservePackage(claimKey(pkg, user), key, stillUsed(pkg, user)) },
        appFree = { pkg, user -> service.packageFree(claimKey(pkg, user), key, stillUsed(pkg, user)) },
        // \u6a21\u578b\u8981\u4e86\u7b49:\u7b49\u7684\u65f6\u5019\u754c\u9762\u5199\u300c\u7b49\u53e6\u4e00\u4e2a\u4efb\u52a1\u7528\u5b8c\u67d0 App\u300d(\u4ecd\u662f\u5728\u5e72\u6d3b,\u4e0d\u7b97\u8981\u4f60\u5904\u7406),\u7b49\u5b8c\u653e\u56de\u539f\u6765\u90a3\u53e5
        awaitApp = { pkg, user, timeoutMs, free ->
            phoneRuntime.waitingForApp(ConfirmationNotifier.appLabel(service, pkg)) { service.awaitPackage(claimKey(pkg, user), key, timeoutMs, free) }
        },
        clipSaved = { original, ours -> recovery.saveClip(original, ours) },
        handedOver = { handoverRef?.handedOver == true },
        // \u6253\u5b57\u4e00\u6bb5\u4e00\u6bb5\u51fa\u6765;\u9650\u5236\u6d4f\u89c8\u5feb\u6162\u7684 App(\u8bbe\u7f6e\u91cc\u50cf\u4eba/\u8986\u76d6)\u6253\u5f97\u66f4\u6162
        typing = { pkg -> pace.of(pkg).typing() },
        // \u542f\u52a8\u524d\u5c31\u9759\u4e0a,\u5f00\u5934\u51e0\u79d2\u4e5f\u6ca1\u58f0;\u542f\u52a8\u88ab\u62d2\u5c31\u8fd8\u539f
        beforeOpen = muter::beforeOpen,
        notOpened = muter::notOpened,
        appAccess = appAccess,
        shareAudioFile = { path -> phoneRuntime.shareWorkspaceAudio(path) },
        shareImageFile = { path -> shareWorkspaceImage(path) },
        shareVideoFile = { path -> shareWorkspaceVideo(path) },
    )
    val side0 = PhoneSide(shell, a11y, screen, agentDisplay, muter)
    phone = side0
    phoneRuntime.watchTarget(side0, states)
    return screen
}

    // \u632a\u56de\u865a\u62df\u5c4f\u540e\u7b49\u7a97\u53e3\u51fa\u73b0,Agent \u63a5\u4e0b\u6765\u8bfb\u5c4f\u624d\u8bfb\u5f97\u5230
    internal suspend fun TaskRun.moveTask(taskId: Int, to: Int): Boolean {
        val p = phone ?: return false
        val moved = withContext(Dispatchers.IO) { runCatching { p.shell.moveTask(taskId, to) }.getOrDefault(false) }
        if (moved && to == p.display.current?.displayId) p.screen.awaitContent()
        return moved
    }
    // \u632a\u56de\u53bb\u7684 App \u539f\u672c\u5c31\u5728\u865a\u62df\u5c4f\u4e0a,\u5c4f\u4e00\u5b9a\u5df2\u7ecf\u5efa\u597d;\u6ca1\u6709\u5c4f\u5c31\u6ca1\u6709\u53ef\u632a\u56de\u7684
    internal suspend fun TaskRun.moveBackToAgent(taskId: Int): Boolean {
        val id = phone?.display?.current?.displayId ?: return false
        return moveTask(taskId, id)
    }

internal suspend fun TaskRun.moveBackTarget(ph: RunPhone, fromMainOnly: Boolean = false): Boolean {
    val p = phone ?: return false
    val displayId = p.display.current?.displayId ?: return false
    val target = p.screen.target.value ?: return true
    return try {
        withContext(Dispatchers.IO) {
            restoreTargetApp(p.screen._target, p.shell, displayId, fromMainOnly, ::moveBackToAgent) { app ->
                try {
                    if (app.userId >= 0) ph.accessedPhone.openAppCopy(app.packageName, app.userId, cold = false)
                    else ph.accessedPhone.openApp(app.packageName, cold = false)
                } catch (e: AppAccessDenied) {
                    ActionResult.Failed(e.code)
                }
            }
        }
    } catch (_: DeadObjectException) {
        false
    } catch (_: RemoteException) {
        throw TargetAppRestoreFailed(target.packageName, "Couldn't check the current task for ${target.packageName}.")
    }
}

internal suspend fun TaskRun.assembleGate(ph: RunPhone): TaskGate {
    val shellUp = ph.shellUp
    val states = ph.states
    val app = service.application as OrbitApp
    // \u5fae\u4fe1\u53ea\u4f7f\u7528\u5f53\u524d\u7ed1\u5b9a\u4f1a\u8bdd\u7684\u72ec\u7acb\u6388\u6743\uff1b\u4ecd\u4fdd\u7559 Channel \u6765\u6e90\u53ca\u539f\u6709\u786e\u8ba4/\u63a5\u7ba1\u89c4\u5219\u3002
    // \u754c\u9762\u4efb\u52a1\u8ddf\u7740\u672c\u673a\u5f00\u5173\u8d70(\u5224\u5b9a\u6bcf\u6b21\u91cd\u67e5);\u5b9a\u65f6\u4efb\u52a1\u8fdc\u7a0b/\u672c\u673a\u4e24\u4e2a\u5f00\u5173\u4efb\u4e00\u5373\u53ef\u3002
    val unlockAuthorized = taskUnlockAuthorization(provenance.origin, channelPeer,
        localUnlockEnabled = { app.deviceAccess.settings.localEnabled }) { peer ->
        app.wechat.store.canUnlock(peer)
    }
    // \u672c\u673a\u4efb\u52a1(\u754c\u9762/\u5b9a\u65f6)\u5728\u672c\u673a\u5f00\u5173\u5f00\u7740\u65f6\u8d70\u672c\u673a\u5206\u6d41;\u8fdc\u7a0b\u6765\u6e90\u6c38\u8fdc\u8d70\u8fdc\u7a0b\u5206\u6d41
    fun useLocalUnlock() = (provenance.origin == RunOrigin.Ui || provenance.origin == RunOrigin.Trigger) &&
        app.deviceAccess.settings.localEnabled
    var unlockWasLocal = false
    val taskGate = TaskGate(states.locked, shellUp,
        refreshLocked = states::refresh,
        unattendedUnlock = unlockAuthorized?.let { authorized ->
            {
                // \u56de\u9501\u8d70\u65e0\u969c\u788d\u7684\u5168\u5c40\u52a8\u4f5c\u3001\u5b88\u536b\u8d70\u901a\u77e5;\u4e24\u6837\u90fd\u4e0d\u5728\u5c31\u7acb\u4e0d\u4f4f\u300c\u9501\u56de\u53bb\u300d\u7684\u4e49\u52a1,\u4e0d\u53bb\u89e3\u9501\u3002
                // \u7184\u5c4f\u4e00\u591c\u540e\u65e0\u969c\u788d\u670d\u52a1\u53ef\u80fd\u6b63\u65ad\u5f00\u91cd\u8fde\u6216\u5728\u81ea\u52a8\u4fee\u590d:\u548c\u63a5\u624b\u673a\u65f6\u540c\u4e00\u4e2a\u6709\u754c\u7b49\u5f85,\u7b49\u4e0d\u5230\u7167\u65e7\u4e0d\u89e3\u9501
                if (AccessibilityRepair.awaitService(ScreenAccessibility.instance,
                        phoneServices.recovery.accessibilityRepair.phase, A11Y_WAIT_MS) == null) {
                    states.refresh()
                    "accessibility_unavailable"
                } else if (!service.startUnlockGuard()) {
                    states.refresh()
                    "notification_unavailable"
                } else {
                    unlockWasLocal = useLocalUnlock()
                    val result = try {
                        if (unlockWasLocal) app.deviceAccess.access.unlockLocal(authorized)
                        else app.deviceAccess.access.unlock(authorized)
                    } catch (e: CancellationException) {
                        // \u53d6\u6d88\u540e\u7cfb\u7edf\u4ecd\u53ef\u80fd\u5b8c\u6210\u5df2\u6ce8\u5165\u7684\u8f93\u5165:\u6362\u5e38\u9a7b\u8b66\u544a,\u63d0\u9192\u7528\u6237\u68c0\u67e5\u9501\u5c4f
                        service.notifyRelockFailed()
                        throw e
                    } catch (e: Exception) {
                        service.notifyRelockFailed()
                        throw e
                    }
                    // \u771f\u7684\u89e3\u5f00\u4e86\u624d\u6302\u4e0a\u56de\u9501\u4e49\u52a1;\u672c\u6765\u5c31\u6ca1\u9501(\u7528\u6237\u5728\u7528)\u7684,\u6458\u6389\u521a\u6302\u7684\u5b88\u536b
                    if (result.performedUnlock) service.noteTaskUnlock() else service.clearUnlockGuardIfSafe()
                    states.refresh()
                    Log.i(TAG, "${provenance.origin} unlock finished: ${result.status}")
                    result.status
                }
            }
        },
        // \u672c\u5730\u6388\u6743(\u672c\u673a\u5b58\u7740\u7684\u6388\u6743)\u7684\u4efb\u52a1\u89e3\u9501\u5931\u8d25\u540e\u4e0d\u6740:\u8f6c\u4e3a\u7b49\u7528\u6237\u624b\u52a8\u89e3\u9501
        recoverUnlockFailure = { unlockAuthorized != null },
        onRecoveryFailure = { status -> service.notifyUnlockRecoveryNeeded(conversationId, status) },
        unlockFailureMessage = {
            tr(when {
                provenance.origin == RunOrigin.Channel -> R.string.wechat_unlock_failed
                // \u754c\u9762\u4efb\u52a1\u53ea\u6709\u672c\u673a\u5206\u6d41;\u5b9a\u65f6\u4efb\u52a1\u6309\u8fd9\u6b21\u5b9e\u9645\u8d70\u7684\u5206\u6d41\u7ed9\u6307\u5f15
                provenance.origin == RunOrigin.Ui || unlockWasLocal -> R.string.device_local_unlock_failed
                else -> R.string.trigger_unlock_failed
            })
        },
    ) {
        moveBackTarget(ph)
    }
    gate = taskGate
    return taskGate
}
