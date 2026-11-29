package com.orbit.assistant.calls

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/** Only null authorizes another attempt: it must mean the helper allocated no audio resources.
 * The caller adopts any successful descriptors before returning, including across cancellation.
 * This bounds retry starts; it cannot impose a hard timeout on an already running Binder call.
 */
internal suspend fun <T : Any> awaitCallAudioOpen(
    isCurrent: () -> Boolean,
    nowMs: () -> Long,
    attempt: suspend () -> T?,
): T {
    val startedAt = nowMs()
    while (true) {
        currentCoroutineContext().ensureActive()
        if (!isCurrent()) throw CallMediaFailure("\u901a\u8bdd\u72b6\u6001\u6216\u9759\u97f3\u5df2\u53d8\u66f4\uff0c\u672a\u63a5\u5165\u7535\u8bdd\u97f3\u9891")
        val beforeAttempt = nowMs() - startedAt
        if (beforeAttempt !in 0L until AUDIO_OPEN_WINDOW_MS) {
            throw CallMediaFailure("\u8fd0\u8425\u5546\u901a\u8bdd\u97f3\u9891\u672a\u80fd\u53ca\u65f6\u5c31\u7eea\uff0c\u5df2\u4ea4\u8fd8\u7cfb\u7edf")
        }
        // Deliberately do not catch: permission, routing, IPC and allocation faults are not retryable.
        val opened = attempt()
        currentCoroutineContext().ensureActive()
        if (!isCurrent()) throw CallMediaFailure("\u901a\u8bdd\u72b6\u6001\u6216\u9759\u97f3\u5df2\u53d8\u66f4\uff0c\u672a\u63a5\u5165\u7535\u8bdd\u97f3\u9891")
        if (opened != null) return opened
        val elapsed = nowMs() - startedAt
        if (elapsed !in 0L until AUDIO_OPEN_WINDOW_MS) {
            throw CallMediaFailure("\u8fd0\u8425\u5546\u901a\u8bdd\u97f3\u9891\u672a\u80fd\u53ca\u65f6\u5c31\u7eea\uff0c\u5df2\u4ea4\u8fd8\u7cfb\u7edf")
        }
        delay(minOf(AUDIO_OPEN_RETRY_MS, AUDIO_OPEN_WINDOW_MS - elapsed))
    }
}

private const val AUDIO_OPEN_WINDOW_MS = 1_500L
private const val AUDIO_OPEN_RETRY_MS = 50L
