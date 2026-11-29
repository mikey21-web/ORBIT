package com.orbit.assistant.capsule

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.voice.ui.VoiceCopy
import com.orbit.assistant.voice.HoldToTalk
import com.orbit.assistant.voice.SpeechChoice
import com.orbit.assistant.voice.SpeechFailure
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.orbit.assistant.capsule.CapsuleController.Companion.NOTE_SENT_MS
import com.orbit.assistant.capsule.CapsuleController.Companion.NOTE_SHORT_MS
import com.orbit.assistant.capsule.CapsuleController.Companion.NOTE_LONG_MS

// \u80f6\u56ca:\u6309\u4f4f\u8bf4\u8bdd\u4e0e\u8bf4\u8bdd\u7ed3\u679c\u3001\u63d0\u793a\u6761
/** \u6b64\u523b\u80fd\u4e0d\u80fd\u5728\u80f6\u56ca\u4e0a\u8bf4\u8bdd:\u6709\u9762\u677f\u7a97\u53e3\u3001\u4e0d\u662f\u300c\u4f60\u6765\u5904\u7406\u300d\u90a3\u4e00\u6761\u3001\u8bed\u97f3\u8f93\u5165\u6ca1\u8bbe\u6210\u4e0d\u7528\u3002 */
internal fun CapsuleController.canTalk(): Boolean = panelWindow != null && !isBar() && !edgeHidden &&
    (context.applicationContext as OrbitApp).speech.choice.value != SpeechChoice.Off

/** \u8bfb\u5c4f\u7684\u300c\u8bf4\u8bdd\u300d:\u6ca1\u5728\u8bf4\u5c31\u5f00\u59cb(\u6ca1\u6709\u624b\u6307,\u53ea\u80fd\u53d1\u51fa),\u5728\u8bf4\u5c31\u53d1\u51fa\u3002 */
internal fun CapsuleController.toggleTalk() {
    if (talk.active && !talk.byTouch && !talk.released) talk.finish(CapsuleVoice.Drop.Send)
    else beginTalk(byTouch = false)
}

/**
 * \u5f00\u59cb\u8bf4:\u5148\u7b49\u7740\u7684\u5355\u51fb\u3001\u53cc\u51fb\u4e0d\u7b97\u4e86\u3002\u8bf4\u7ed9\u8c01\u6309\u5355\u51fb\u4f1a\u5c55\u5f00\u7684\u90a3\u5f20\u5361\u7247(\u7a7a\u95f2\u56fe\u6807\u4e0a\u5148\u53bb\u8bfb\u6700\u8fd1\u90a3\u6bb5\u5bf9\u8bdd,\u8bfb\u5230\u540e\u9762\u677f\u9876\u4e0a\u90a3\u53e5\u8ddf\u7740\u6362)\u3002
 * \u6ca1\u6709\u5f55\u97f3\u6743\u9650(\u80f6\u56ca\u5f39\u4e0d\u4e86\u6743\u9650\u6846)\u3001\u8bed\u97f3\u8f93\u5165\u7528\u4e0d\u4e86\u65f6\u4e0d\u5f55,\u80f6\u56ca\u4e0a\u8bf4\u4e00\u53e5,\u70b9\u4e00\u4e0b\u6253\u5f00 Orbit\u3002
 */
internal fun CapsuleController.beginTalk(byTouch: Boolean) {
    val v = view ?: return
    // \u677e\u5f00\u540e\u8fd8\u5728\u8f6c\u65f6\u53ef\u4ee5\u91cd\u65b0\u6309:\u4e0a\u4e00\u6bb5\u7531 talk.begin \u4e22\u6389
    if (capturing || (talk.active && !talk.released) || !canTalk()) return
    resetTaps()
    wake()
    clearNote()
    val loading = if (v.kind == CapsuleKind.Idle || v.kind == CapsuleKind.Notice) scope.async { loadIdle() } else null
    when (val b = talk.begin(CapsuleVoice.title(CapsuleCards.of(model.cardRuns(), follow, idle)), byTouch)) {
        CapsuleTalk.Begin.Started -> {
            talkIdle?.cancel()
            talkIdle = loading
            loading?.let {
                scope.launch {
                    val chat = it.await()
                    if (talk.active && talkIdle === it) talk.title = CapsuleVoice.title(CapsuleCards.of(model.cardRuns(), follow, chat))
                }
            }
        }
        CapsuleTalk.Begin.NoPermission -> {
            loading?.cancel()
            showNote(tr(R.string.capsule_voice_need_mic), CapsuleKind.Failed, opensOrbit = true, NOTE_LONG_MS)
        }
        is CapsuleTalk.Begin.Unavailable -> {
            loading?.cancel()
            showNote(tr(R.string.capsule_voice_not_ready), CapsuleKind.Failed, opensOrbit = true, NOTE_LONG_MS)
        }
    }
}

/** \u8bf4\u5b8c\u4e86:\u6309\u677e\u5f00\u65f6\u7684\u843d\u70b9\u53d1\u51fa\u6216\u6253\u5f00\u5361\u7247;\u6ca1\u542c\u6e05\u3001\u51fa\u9519\u65f6\u80f6\u56ca\u4e0a\u8bf4\u4e00\u53e5(\u8bf4\u6cd5\u548c\u8f93\u5165\u680f\u4e00\u6837)\u3002 */
internal fun CapsuleController.spoken(drop: CapsuleVoice.Drop, state: HoldToTalk.State) {
    val idleJob = talkIdle
    talkIdle = null
    when (state) {
        is HoldToTalk.State.Done -> scope.launch {
            idleJob?.let { idle = it.await() }
            if (drop == CapsuleVoice.Drop.Edit) editSpoken(state.text) else sendSpoken(state.text)
        }
        is HoldToTalk.State.Problem -> {
            idleJob?.cancel()
            when (val why = state.why) {
                null -> showNote(VoiceCopy.NO_MATCH, CapsuleKind.Failed, opensOrbit = false, NOTE_SHORT_MS)
                SpeechFailure.NoPermission -> showNote(tr(R.string.capsule_voice_need_mic), CapsuleKind.Failed, opensOrbit = true, NOTE_LONG_MS)
                // \u7f3a\u6743\u9650\u7684\u662f\u8bc6\u522b\u670d\u52a1:\u80f6\u56ca\u4e0a\u8bf4\u4e0d\u6e05,\u5e26\u5230 Orbit \u91cc(\u5728\u90a3\u91cc\u6309\u4f4f\u8bf4\u8bdd\u4f1a\u6709\u8bf4\u660e\u548c\u53bb\u5b83\u8bbe\u7f6e\u9875\u7684\u6309\u94ae)
                is SpeechFailure.ServiceNoPermission ->
                    showNote(tr(R.string.capsule_voice_service_need_mic), CapsuleKind.Failed, opensOrbit = true, NOTE_LONG_MS)
                is SpeechFailure.Unavailable -> showNote(tr(R.string.capsule_voice_not_ready), CapsuleKind.Failed, opensOrbit = true, NOTE_LONG_MS)
                else -> showNote(VoiceCopy.failure(why), CapsuleKind.Failed, opensOrbit = false, NOTE_LONG_MS)
            }
        }
        else -> idleJob?.cancel()
    }
}

/**
 * \u677e\u5f00\u76f4\u63a5\u53d1\u51fa:\u53d1\u7ed9\u5355\u51fb\u4f1a\u5c55\u5f00\u7684\u90a3\u5f20\u5361\u7247\u91cc\u7684\u5bf9\u8bdd(\u548c\u53cc\u51fb\u53d1\u5c4f\u5e55\u540c\u4e00\u5957),\u80f6\u56ca\u4e0a\u95ea\u300c\u5df2\u63d2\u8bdd / \u5df2\u56de\u7b54 / \u5df2\u53d1\u51fa:…\u300d\u3002
 * \u90a3\u5f20\u5361\u7247\u6ca1\u6709\u8f93\u5165\u6846(\u8981\u4f60\u63a5\u7ba1\u3001\u540c\u610f)\u65f6\u4e0d\u53d1,\u5c55\u5f00\u5361\u7247,\u5b57\u5148\u653e\u8fdb\u8f93\u5165\u6846\u3002
 */
internal fun CapsuleController.sendSpoken(text: String) {
    val target = CapsuleCards.of(model.cardRuns(), follow, idle)
    val kind = target?.let(CapsuleCards::input)?.kind
    if (target == null || kind == null) {
        open()
        inputUi = inputUi.withSpoken(text)
        refresh()
        return
    }
    submit(target, kind, text, CapsuleCards.conversationOf(target), inputUi.followUpMode)
    showNote(CapsuleVoice.sent(kind, text), CapsuleKind.Done, opensOrbit = false, NOTE_SENT_MS)
    refresh()
}

/** \u62d6\u5230\u300c\u6539\u4e00\u6539\u300d\u677e\u5f00:\u5c55\u5f00\u5361\u7247,\u5b57\u5728\u8f93\u5165\u6846\u91cc\u3001\u952e\u76d8\u5f39\u51fa,\u6539\u5b8c\u81ea\u5df1\u53d1\u3002 */
internal fun CapsuleController.editSpoken(text: String) {
    open()
    inputUi = inputUi.withSpoken(text)
    refresh()
    if (card?.let(CapsuleCards::input) != null) openInput()
}

internal fun CapsuleController.showNote(text: String, kind: CapsuleKind, opensOrbit: Boolean, ms: Long) {
    resetTaps()
    note = CapsuleNote(text, kind, opensOrbit, ++noteCount)
    wake()
    noteJob?.cancel()
    noteJob = scope.launch {
        delay(ms)
        note = null
        fade()
    }
}

internal fun CapsuleController.clearNote() {
    noteJob?.cancel()
    note = null
}
