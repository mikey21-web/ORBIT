package com.orbit.assistant.calls.briefing

import kotlinx.coroutines.CancellationException

/** A deliberate media stop is child cancellation, not a failure of the owner conversation.
 * stopImmediately sets its flag before acquiring the device lock/cancelling workers; a worker
 * already in a read/write may observe that flag first. It must not poison the parent's close
 * path and revoke an otherwise valid authorization, or obscure an earlier real failure.
 */
internal fun requireVoiceBriefingAudioActive(stopped: Boolean, allowed: () -> Boolean) {
    if (stopped) throw CancellationException("Voice briefing media stopped")
    if (!allowed()) throw VoiceBriefingFailure("\u8bed\u97f3\u4ea4\u4ee3\u5df2\u505c\u6b62\uff0c\u672a\u62e8\u53f7")
}
