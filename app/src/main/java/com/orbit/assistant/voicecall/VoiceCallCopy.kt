package com.orbit.assistant.voicecall

import com.orbit.assistant.R
import com.orbit.assistant.core.frontdesk.DESK_RESULT_MAX_CHARS
import com.orbit.assistant.core.frontdesk.DeskReport
import com.orbit.assistant.frontdesk.DeskNotifier
import com.orbit.assistant.i18n.tr
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * \u901a\u8bdd\u9875\u7684\u6587\u6848\u6620\u5c04:\u6bcf\u7c7b\u9519\u8bef\u3001\u6bcf\u79cd\u7ed3\u675f\u539f\u56e0\u5404\u5360\u4e00\u6761\u72ec\u7acb\u8bf4\u6cd5;RESUMED \u8d85\u65f6\u843d\u7684
 * Ended(Background) \u5728\u8fd9\u91cc\u7ffb\u6210\u300c\u8bf7\u56de\u5230\u524d\u53f0\u300d\u3002\u524d\u53f0\u7684\u6c47\u62a5\u3001\u6253\u5b57\u76f4\u63a5\u6d3e\u5355\u7684\u7ed3\u679c\u4e5f\u5728\u8fd9\u91cc\u53d8\u6210\u672c\u5730\u8bf4\u6cd5\u3002
 */

fun voiceCallErrorText(error: VoiceCallError): String = tr(
    when (error) {
        VoiceCallError.Auth -> R.string.voicecall_error_auth
        VoiceCallError.ConnectTimeout -> R.string.voicecall_error_timeout
        VoiceCallError.Disconnected -> R.string.voicecall_error_disconnected
        VoiceCallError.RateLimited -> R.string.voicecall_error_rate_limited
        VoiceCallError.Provider -> R.string.voicecall_error_provider
        VoiceCallError.MicSilent -> R.string.voicecall_error_mic_silent
        VoiceCallError.AudioFocus -> R.string.voicecall_error_audio_focus
        VoiceCallError.Playback -> R.string.voicecall_error_playback
        VoiceCallError.Busy -> R.string.voicecall_error_busy
    },
)

/** [idleMinutes] \u662f\u9759\u9ed8\u6302\u65ad\u8bbe\u7684\u5206\u949f\u6570,\u53ea\u5728 [EndReason.Idle] \u65f6\u7528\u3002 */
fun voiceCallEndText(reason: EndReason, idleMinutes: Int = 0): String = when (reason) {
    EndReason.Hangup -> tr(R.string.voicecall_ended_hangup)
    EndReason.Notification -> tr(R.string.voicecall_ended_notification)
    EndReason.IncomingCall -> tr(R.string.voicecall_ended_incoming)
    EndReason.Idle -> tr(R.string.voicecall_ended_idle, idleMinutes)
    EndReason.Background -> tr(R.string.voicecall_ended_background)
}

/**
 * \u9759\u9ed8\u6302\u65ad\u524d\u7ed9\u6a21\u578b\u7684\u63d0\u793a(\u4e0d\u662f\u7ed9\u7528\u6237\u770b\u7684\u754c\u9762\u6587\u5b57):\u80fd\u63a5\u7740\u56de\u8bdd\u7684\u4f1a\u8bdd\u7531\u6a21\u578b\u7528\u901a\u8bdd\u7684\u8bed\u8a00\u8f6c\u8ff0;
 * \u4e0d\u80fd\u7684\u7167\u5ff5 [R.string.voicecall_idle_line]\u3002
 */
const val VOICECALL_IDLE_CUE =
    "The call has been quiet for a while. In one short sentence, ask whether the user is still there " +
        "and say you will hang up soon if you hear nothing. Do not call any tool."


/** \u9876\u90e8\u72b6\u6001\u70b9\u65c1\u8fb9\u90a3\u53e5:\u8fdb\u884c\u4e2d\u662f\u72b6\u6001\u8bcd,\u7ec8\u6001\u5c31\u662f\u7ed3\u675f/\u9519\u8bef\u6587\u6848\u3002 */
fun voiceCallStatusText(state: VoiceCallState): String = when (state) {
    VoiceCallState.Connecting -> tr(R.string.voicecall_status_connecting)
    VoiceCallState.MicCheck -> tr(R.string.voicecall_status_mic_check)
    is VoiceCallState.Active -> tr(R.string.voicecall_status_active)
    is VoiceCallState.Ended -> voiceCallEndText(state.reason, state.idleMinutes)
    is VoiceCallState.Failed -> voiceCallErrorText(state.error)
}

/** \u524d\u53f0\u6c47\u62a5\u5728\u901a\u8bdd\u91cc\u8bf4\u7684\u90a3\u53e5:\u300c\u67d0\u67d0\u90a3\u4ef6,\u529e\u597d\u4e86:……\u300d;\u6b63\u6587\u6700\u591a [DESK_RESULT_MAX_CHARS] \u5b57\u3002 */
fun deskReportSpeech(report: DeskReport): String =
    tr(R.string.voicecall_desk_report, report.title, DeskNotifier.line(report.event).take(DESK_RESULT_MAX_CHARS))

/** \u6253\u5b57\u76f4\u63a5\u6d3e\u5355\u7684\u7ed3\u679c\u56de\u5230\u672c\u5730:\u6d3e\u51fa\u53bb\u4e86\u8bf4\u300c\u6b63\u5728\u5904\u7406\u300d(\u4e4b\u540e\u7684\u8fdb\u5c55\u7167\u5e38\u7531\u524d\u53f0\u6c47\u62a5),\u6ca1\u6d3e\u6210\u8bf4\u300c\u6ca1\u529e\u6210\u300d\u3002 */
fun typedDeskResult(result: JsonObject): String =
    when ((result["status"] as? JsonPrimitive)?.content) {
        "started", "queued", "already_dispatched" -> tr(R.string.voicecall_task_running)
        else -> tr(R.string.voicecall_task_failed)
    }
