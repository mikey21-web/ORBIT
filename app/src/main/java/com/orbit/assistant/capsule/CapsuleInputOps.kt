package com.orbit.assistant.capsule

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.chat.ConversationStore
import java.util.UUID
import kotlinx.coroutines.withContext
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.cap.phone.a11y.MainScreenCapture
import com.orbit.assistant.cap.phone.a11y.OverlayWindow
import com.orbit.assistant.cap.phone.a11y.ScreenAccessibility
import com.orbit.assistant.task.ConfirmationNotifier
import com.orbit.assistant.core.screen.user.CapturedScreen
import com.orbit.assistant.core.screen.user.UserScreenMessage
import com.orbit.assistant.task.TaskService
import com.orbit.assistant.chat.ui.FollowUpMode
import com.orbit.assistant.chat.ui.ScreenCopy
import com.orbit.assistant.chat.ui.screenThumbnail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.orbit.assistant.capsule.CapsuleController.Companion.TAG
import com.orbit.assistant.capsule.CapsuleController.Companion.IME_GONE_MS
import com.orbit.assistant.capsule.CapsuleController.Companion.IME_POLL_MS

// \u80f6\u56ca:\u8f93\u5165\u6846\u3001\u53d1\u9001\u4e0e\u622a\u5c4f\u9644\u56fe
/** \u70b9\u4e86\u8f93\u5165\u6846:\u8fd9\u65f6\u624d\u8ba9\u6d6e\u5c42\u80fd\u63a5\u6536\u952e\u76d8,\u8f93\u5165\u6cd5\u5bf9\u7740\u5b83\u5f39\u51fa\u3002 */
internal fun CapsuleController.openInput() {
    if (inputUi.open) return
    cardWindow?.setFocusable(true)
    inputUi = inputUi.copy(open = true)
}

/** \u6536\u8d77\u8f93\u5165\u6846,\u7acb\u523b\u628a\u7126\u70b9\u8fd8\u7ed9\u4e0b\u9762\u7684 App\u3002 */
internal fun CapsuleController.closeInput() {
    if (!inputUi.open) return
    inputUi = inputUi.copy(open = false)
    cardWindow?.setFocusable(false)
}

/** \u8fd4\u56de\u952e:\u5148\u6536\u8d77\u8f93\u5165\u6846,\u518d\u5173\u653e\u5927\u7684\u753b\u9762,\u6700\u540e\u6536\u8d77\u5361\u7247\u3002 */
internal fun CapsuleController.back() {
    when {
        inputUi.open -> closeInput()
        zoomed -> zoom(false)
        expanded -> collapse()
    }
}

/** \u653e\u5927\u6216\u5173\u6389\u753b\u9762;\u653e\u5927\u65f6\u5361\u7247\u4e0d\u80fd\u62d6(\u6ca1\u6709\u6807\u9898\u680f)\u3002 */
internal fun CapsuleController.zoom(on: Boolean) {
    zoomed = on
    applyDrag()
}

/**
 * \u53d1\u51fa\u8f93\u5165\u6846\u91cc\u7684\u8bdd,\u548c\u5728\u5bf9\u8bdd\u9875\u91cc\u53d1\u7684\u8d70\u540c\u4e00\u6761\u8def(\u90fd\u8bb0\u8fdb\u90a3\u4e2a\u5bf9\u8bdd):\u5728\u8dd1\u3001\u7b49\u6761\u4ef6\u65f6\u63d2\u8bdd\u7ed9\u5b83,
 * Orbit \u95ee\u4f60\u65f6\u4f5c\u4e3a\u56de\u7b54,\u529e\u5b8c\u540e\u5728\u540c\u4e00\u4e2a\u5bf9\u8bdd\u91cc\u63a5\u7740\u8bf4,\u7a7a\u95f2\u65f6\u63a5\u7740\u6700\u8fd1\u7684\u5bf9\u8bdd\u6216\u5f00\u65b0\u5bf9\u8bdd;\u540e\u4e24\u79cd\u4e4b\u540e\u5361\u7247\u8ddf\u7740\u90a3\u4e2a\u5bf9\u8bdd\u7684\u4efb\u52a1\u770b\u56de\u7b54\u3002
 */
internal fun CapsuleController.send() {
    val app = context.applicationContext as? com.orbit.assistant.OrbitApp
    // \u6682\u505c\u4e86 Orbit:\u8f93\u5165\u6846\u91cc\u7684\u8bdd\u539f\u6837\u7559\u7740,\u4e0d\u6e05\u6389\u3001\u4e0d\u53d1,\u6062\u590d\u540e\u8fd8\u80fd\u63a5\u7740\u53d1
    if (com.orbit.assistant.settings.OrbitPause.get(context).paused()) {
        android.widget.Toast.makeText(context, com.orbit.assistant.i18n.tr(com.orbit.assistant.R.string.pause_blocked_task), android.widget.Toast.LENGTH_LONG).show()
        return
    }
    if (app != null && app.teachReady && app.teach.blocksTasks()) {
        android.widget.Toast.makeText(context, com.orbit.assistant.i18n.tr(com.orbit.assistant.R.string.teach_blocked_task), android.widget.Toast.LENGTH_LONG).show()
        return
    }
    val text = inputUi.draft.trim()
    val shot = inputUi.screen?.shot
    val c = card ?: return
    val kind = CapsuleCards.input(c)?.kind ?: return
    if (text.isEmpty() && shot == null) return
    val mode = inputUi.followUpMode
    inputUi = CardInputUi()
    cardWindow?.setFocusable(false)
    if (shot != null) deliver(c, kind, shot, text, mode) else submit(c, kind, text, CapsuleCards.conversationOf(c), mode)
    refresh()
}

/** \u6309\u8f93\u5165\u6846\u6b64\u523b\u4ea4\u7ed9\u8c01([kind])\u53d1\u51fa [text];\u5f00\u59cb\u8bf4\u65f6\u8fdb [conversationId](\u4e3a null \u65f6\u65b0\u5f00\u4e00\u4e2a)\u3002 */
internal fun CapsuleController.submit(c: CardView, kind: CardInputKind, text: String, conversationId: String?, mode: FollowUpMode = FollowUpMode.Steer) {
    val run = when (c) {
        is CardView.Detail -> c.run.run
        is CardView.Chat -> c.run?.run
        is CardView.Kept -> null
    }
    when (kind) {
        CardInputKind.Steer -> run?.let {
            if (mode == FollowUpMode.Queue) {
                TaskService.enqueueFollowUp(context, it.conversationId, UUID.randomUUID().toString(), text)
            } else {
                TaskService.start(context, text, it.conversationId, messageId = UUID.randomUUID().toString())
            }
        }
        CardInputKind.Answer -> run?.let { TaskService.answer(context, text, it.key) }
        CardInputKind.Continue -> run?.let { startIn(it.conversationId, text) }
        CardInputKind.Start -> startIn(conversationId ?: ConversationStore.shared(context).newConversation(), text)
    }
}

/**
 * \u622a\u4e0b\u7684\u5c4f\u5e55\u8fde\u540c\u9644\u8a00 [words] \u53d1\u51fa:\u5148\u5b58\u8fdb\u8fd9\u53e5\u8bdd\u8981\u53bb\u7684\u90a3\u4e2a\u5bf9\u8bdd(\u65b0\u5bf9\u8bdd\u8fd9\u65f6\u5c31\u5b9a\u4e0b\u7f16\u53f7),
 * \u518d\u5199\u6210\u5e26\u5c4f\u5e55\u7684\u4e00\u53e5\u8bdd([UserScreenMessage])\u7167\u5e38\u53d1\u51fa;\u5b58\u4e0d\u4e0b\u5c31\u4e0d\u53d1\u3002
 */
internal fun CapsuleController.deliver(c: CardView, kind: CardInputKind, shot: CapturedScreen, words: String, mode: FollowUpMode = FollowUpMode.Steer) {
    val access = (context.applicationContext as OrbitApp).appAccess.current()
    if (shot.sourcePackages.isEmpty() || shot.sourcePackages.any { !access.canShare(it) }) {
        inputUi = inputUi.copy(screen = null)
        android.widget.Toast.makeText(context, tr(R.string.appaccess_share_expired), android.widget.Toast.LENGTH_SHORT).show()
        return
    }
    val conversationId = CapsuleCards.conversationOf(c) ?: ConversationStore.shared(context).newConversation()
    scope.launch {
        val saved = runCatching { (context.applicationContext as OrbitApp).userScreens.save(conversationId, shot) }
            .onFailure { Log.w(TAG, "could not save the screen", it) }.getOrNull() ?: return@launch
        val latest = (context.applicationContext as OrbitApp).appAccess.current()
        if (shot.sourcePackages.any { !latest.canShare(it) }) {
            inputUi = inputUi.copy(screen = null)
            android.widget.Toast.makeText(context, tr(R.string.appaccess_share_expired), android.widget.Toast.LENGTH_SHORT).show()
            return@launch
        }
        submit(c, kind, UserScreenMessage.compose(saved.id, words), conversationId, mode)
        refresh()
    }
}

/**
 * \u53cc\u51fb\u6216\u8bfb\u5c4f\u7684\u622a\u5c4f\u64cd\u4f5c:\u5c55\u5f00\u5355\u51fb\u4f1a\u6253\u5f00\u7684\u90a3\u5f20\u5361\u7247,\u628a\u6b64\u523b\u7684\u5c4f\u5e55\u6302\u5230\u73b0\u6709\u8f93\u5165\u6846\u7684\u9884\u89c8\u4e0a\u3002
 * \u8fd9\u91cc\u53ea\u622a\u5c4f\u548c\u586b [PendingScreen],\u4e0d\u4fdd\u5b58\u8fdb\u5bf9\u8bdd\u3001\u4e0d\u63d0\u4ea4;\u7528\u6237\u68c0\u67e5\u9884\u89c8\u540e\u6309\u73b0\u6709\u53d1\u9001\u952e,\u624d\u7531 [send] \u8c03 [deliver]\u3002
 * \u90a3\u5f20\u5361\u7247\u6ca1\u6709\u8f93\u5165\u6846(\u8981\u4f60\u63a5\u7ba1\u3001\u540c\u610f)\u65f6\u6ca1\u6709\u5730\u65b9\u9884\u89c8,\u5c31\u548c\u5355\u51fb\u4e00\u6837\u53ea\u5c55\u5f00\u3002
 */
internal fun CapsuleController.previewScreen() {
    val v = view ?: return
    if (capturing) return
    scope.launch {
        if (v.kind == CapsuleKind.Idle || v.kind == CapsuleKind.Notice) idle = loadIdle()
        val target = CapsuleCards.of(model.cardRuns(), follow, idle)
        val kind = target?.let(CapsuleCards::input)?.kind
        if (target == null || kind == null) {
            expand()
            return@launch
        }
        CapsuleCards.conversationOf(target)?.let { follow = it }
        open()
        refresh()
        val shot = captureScreen() ?: return@launch
        val thumb = withContext(Dispatchers.Default) { shot.jpeg?.let(::screenThumbnail) }
        if (expanded) inputUi = inputUi.copy(screen = PendingScreen(shot, thumb))
    }
}

/** \u5361\u7247\u91cc\u7684\u622a\u5c4f\u6309\u94ae:\u622a\u4e0b\u6765\u6302\u5728\u8f93\u5165\u6846\u4e0a\u9762,\u8865\u4e0d\u8865\u4e00\u53e5\u90fd\u884c\u3002 */
internal fun CapsuleController.captureForCard() {
    if (capturing) return
    scope.launch {
        val shot = captureScreen() ?: return@launch
        val thumb = withContext(Dispatchers.Default) { shot.jpeg?.let(::screenThumbnail) }
        if (expanded) inputUi = inputUi.copy(screen = PendingScreen(shot, thumb))
    }
}

/**
 * \u622a\u4e0b\u7528\u6237\u6b64\u523b\u7684\u5c4f\u5e55:\u8f93\u5165\u6846\u5f00\u7740\u5148\u6536\u8d77(\u7b49\u8f93\u5165\u6cd5\u4e0b\u53bb),\u6d6e\u5c42\u85cf\u8d77\u6765\u3001\u771f\u7684\u4ece\u5c4f\u5e55\u4e0a\u4e0b\u53bb\u4e86\u518d\u622a,\u622a\u5b8c\u9a6c\u4e0a\u51fa\u6765\u3001\u4e00\u9897\u4e0a\u95ea\u4e00\u4e0b;
 * \u518d\u5728\u540e\u53f0\u6574\u7406\u5c4f\u4e0a\u7684\u5b57\u3002\u524d\u53f0\u662f Orbit \u81ea\u5df1\u3001\u622a\u4e0d\u5230\u65f6\u4e3a null\u3002
 */
internal suspend fun CapsuleController.captureScreen(): CapturedScreen? {
    val service = windowOn ?: return null
    val w = window ?: return null
    val c = cardWindow ?: return null
    capturing = true
    try {
        if (inputUi.open) {
            closeInput()
            withTimeoutOrNull(IME_GONE_MS) { while (imeTop != null) delay(IME_POLL_MS) }
        }
        // \u7a7a\u7740\u7684\u90a3\u4e2a\u7a97\u53e3(\u5c55\u5f00\u65f6\u4e00\u9897\u90a3\u4e2a\u3001\u6536\u8d77\u65f6\u5361\u7247\u90a3\u4e2a)\u4e0d\u753b\u4e1c\u897f,\u4e0d\u7528\u7b49\u5b83
        suspend fun <T> OverlayWindow.hidden(block: suspend () -> T): T = if (height > 0) hiddenWhile(block) else block()
        val store = (context.applicationContext as OrbitApp).appAccess
        val sources = MainScreenCapture.sourcePackages(service) ?: return null
        if (context.packageName in sources || !store.current().available) return null
        for (pkg in sources) {
            if (!store.current().canShare(pkg) && !com.orbit.assistant.cap.phone.a11y.requestScreenShare(service, store, pkg, appLabel(pkg))) return null
        }
        val capture = w.hidden { c.hidden {
            if (MainScreenCapture.sourcePackages(service) != sources || sources.any { !store.current().canShare(it) }) null
            else MainScreenCapture.shoot(service)
        } } ?: return null
        val (shot, read) = capture
        if (MainScreenCapture.sourcePackages(service) != sources || sources.any { !store.current().canShare(it) }) {
            (shot as? ScreenAccessibility.MainShot.Ok)?.bitmap?.recycle()
            return null
        }
        flash++
        wake()
        val area = service.overlays().area()
        val r = MainScreenCapture.build(service, shot, read, area.insetTop, area.insetBottom) { ConfirmationNotifier.appLabel(context, it) }
        if (sources.any { !store.current().canShare(it) } || MainScreenCapture.sourcePackages(service) != sources) return null
        val captured = (r as? MainScreenCapture.Result.Captured)?.shot ?: return null
        return CapturedScreen(captured.jpeg, captured.screen, sources)
    } finally {
        capturing = false
    }
}

/**
 * \u5728\u5bf9\u8bdd [conversationId] \u91cc\u5f00\u59cb\u8bf4 [text];\u522b\u7684\u4efb\u52a1\u5728\u8dd1\u65f6\u6392\u4e0a,\u4e0d\u4e22\u3002\u5361\u7247\u63a5\u7740\u8ddf\u8fd9\u4e2a\u5bf9\u8bdd;
 * \u7a7a\u95f2\u5361\u7247\u4e5f\u6539\u6210\u63a5\u7740\u8fd9\u4e2a\u5bf9\u8bdd(\u65b0\u5f00\u7684\u5bf9\u8bdd\u6807\u9898\u5c31\u662f\u8fd9\u53e5\u8bdd)\u3002
 */
internal fun CapsuleController.startIn(conversationId: String, text: String) {
    TaskService.start(context, text, conversationId)
    follow = conversationId
    idle = idle?.let { CardView.Chat(conversationId, title = if (it.target == conversationId) it.title else ScreenCopy.plain(text)) }
}
