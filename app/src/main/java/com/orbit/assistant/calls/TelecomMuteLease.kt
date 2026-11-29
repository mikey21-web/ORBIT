package com.orbit.assistant.calls

import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** Main-thread policy only. Runtime binds the lease to a single Call and its InCallService. */
internal class TelecomMuteLease private constructor(private val originalMuted: Boolean) {
    enum class Release {
        PRESERVE, VERIFY_OVERRIDE, REQUEST_UNMUTE, VERIFY_UNMUTED;

        fun confirmed(sameCall: Boolean, telecomMuted: Boolean?, hardwareMuted: Boolean?): Boolean = when (this) {
            PRESERVE, VERIFY_OVERRIDE -> !sameCall || telecomMuted != null && telecomMuted == hardwareMuted
            REQUEST_UNMUTE, VERIFY_UNMUTED -> hardwareMuted == false && (!sameCall || telecomMuted == false)
        }
    }

    val needsMuteRequest: Boolean get() = !originalMuted
    private var muteRequested = false
    private var telecomAcknowledged = originalMuted
    private var relinquished = false
    private var releasing = false

    fun markMuteRequested() {
        check(needsMuteRequest && !muteRequested && !releasing)
        muteRequested = true
    }

    /** False after an acknowledged mute means Telecom or the user took back control. */
    fun observeTelecomMute(muted: Boolean): Boolean {
        if (releasing || relinquished) return false
        if (muted) {
            telecomAcknowledged = true
        } else if (telecomAcknowledged) {
            relinquished = true
            return true
        }
        return false
    }

    fun isConfirmed(telecomMuted: Boolean?, hardwareMuted: Boolean?): Boolean =
        !releasing && !relinquished && telecomAcknowledged && telecomMuted == true && hardwareMuted == true

    fun beginRelease(sameCall: Boolean): Release {
        val alreadyReleasing = releasing
        releasing = true
        return when {
            relinquished -> Release.VERIFY_OVERRIDE
            !muteRequested -> Release.PRESERVE
            sameCall && !alreadyReleasing -> Release.REQUEST_UNMUTE
            else -> Release.VERIFY_UNMUTED
        }
    }

    companion object {
        fun fromBaseline(telecomMuted: Boolean?, hardwareMuted: Boolean?): TelecomMuteLease? =
            telecomMuted?.takeIf { it == hardwareMuted }?.let(::TelecomMuteLease)
    }
}

/** Android 14+ sends the legacy audio state on bind, then has a dedicated mute callback. */
internal class TelecomMuteState(private val dedicatedMuteCallback: Boolean) {
    enum class Source { LEGACY_AUDIO, MUTE_CALLBACK }
    enum class Update { CHANGED, DUPLICATE, IGNORED_LEGACY }

    var value: Boolean? = null
        private set

    fun update(source: Source, muted: Boolean): Update {
        // A later route/audio snapshot is not authoritative for mute on Android 14+.
        if (dedicatedMuteCallback && source == Source.LEGACY_AUDIO && value != null) return Update.IGNORED_LEGACY
        if (value == muted) return Update.DUPLICATE
        value = muted
        return Update.CHANGED
    }

    fun reset() {
        value = null
    }
}

/** An allowlist maps known shell outcomes to fixed diagnostics; no raw shell string leaves here. */
internal fun shellAudioStopDiagnostic(reason: String?): String? = when (val code = reason?.trim()) {
    "Handset microphone was unmuted." -> "\u8bbe\u5907\u9ea6\u514b\u98ce\u9759\u97f3\u5df2\u89e3\u9664\uff0cAI \u5df2\u4ea4\u8fd8\u901a\u8bdd"
    "Cellular audio mode ended.", "Cellular audio ended." -> "\u8fd0\u8425\u5546\u901a\u8bdd\u97f3\u9891\u6a21\u5f0f\u5df2\u7ed3\u675f\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406"
    "Downlink consumer stopped draining audio." -> "\u8fd0\u8425\u5546\u4e0b\u884c\u97f3\u9891\u4f20\u8f93\u963b\u585e\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406"
    "Android silenced the cellular audio capture." -> "\u5b89\u5353\u505c\u6b62\u5411 AI \u63d0\u4f9b\u901a\u8bdd\u58f0\u97f3\uff0c\u5df2\u4ea4\u8fd8\u7cfb\u7edf"
    "Uplink playback stopped accepting audio." -> "\u8fd0\u8425\u5546\u4e0a\u884c\u97f3\u9891\u64ad\u653e\u65e0\u8fdb\u5c55\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406"
    "Helper released.", "Call audio owner died." -> "\u5185\u7f6e\u52a9\u624b\u5df2\u91ca\u653e\u7535\u8bdd\u97f3\u9891\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406"
    else -> when {
        code == null -> null
        code.startsWith("Downlink read failed (") -> "\u8bbe\u5907\u65e0\u6cd5\u8bfb\u53d6\u8fd0\u8425\u5546\u4e0b\u884c\u97f3\u9891\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406"
        code.startsWith("Uplink write failed (") -> "\u8bbe\u5907\u65e0\u6cd5\u5199\u5165\u8fd0\u8425\u5546\u4e0a\u884c\u97f3\u9891\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406"
        code.startsWith("Uplink flush failed:") -> "\u8bbe\u5907\u65e0\u6cd5\u6e05\u7a7a\u8fd0\u8425\u5546\u4e0a\u884c\u97f3\u9891\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406"
        code.startsWith("Uplink did not route to the telephony device (") ||
            code.startsWith("Uplink unexpectedly routed to device type ") -> "\u8bbe\u5907\u4e0a\u884c\u672a\u8def\u7531\u81f3\u8fd0\u8425\u5546\u901a\u8bdd\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406"
        code.startsWith("Downlink unexpectedly routed to device type ") -> "\u8bbe\u5907\u4e0b\u884c\u672a\u8def\u7531\u81f3\u8fd0\u8425\u5546\u901a\u8bdd\uff0c\u7535\u8bdd\u7531\u7cfb\u7edf\u5904\u7406"
        else -> null
    }
}

internal data class TelecomMuteBaseline(
    val cellularModeReady: Boolean,
    val telecomMuted: Boolean?,
    val hardwareMuted: Boolean?,
    val observationRevision: Long,
)

/**
 * Before owning mute, wait for a settled cellular route and an authoritative baseline.
 * Equal false callbacks still indicate initialization activity and restart the stable interval.
 * This never suppresses an unmute after a lease has acknowledged mute, and never retries setMuted.
 */
internal suspend fun awaitTelecomMuteBaseline(
    isCurrent: () -> Boolean,
    nowMs: () -> Long,
    sample: () -> TelecomMuteBaseline,
): TelecomMuteLease {
    var stableSince: Long? = null
    var previous: TelecomMuteBaseline? = null
    var observedMutedBaseline = false
    return withTimeoutOrNull(1_500L) {
        while (true) {
            if (!isCurrent()) throw CallMediaFailure("\u901a\u8bdd\u8eab\u4efd\u6216\u97f3\u9891\u52a9\u624b\u5df2\u53d8\u5316\uff0cAI \u672a\u63a5\u5165\u97f3\u9891")
            val state = sample()
            // An already-muted handset remains the owner's decision. If it is unmuted
            // while we are still waiting, do not claim the new false baseline and remute it.
            if (observedMutedBaseline && (state.telecomMuted == false || state.hardwareMuted == false)) {
                throw CallMediaFailure("\u63a5\u7ba1\u524d\u901a\u8bdd\u9759\u97f3\u5df2\u89e3\u9664\uff0cAI \u672a\u63a5\u5165\u97f3\u9891")
            }
            if (state.telecomMuted == true && state.hardwareMuted == true) observedMutedBaseline = true
            val baseline = TelecomMuteLease.fromBaseline(state.telecomMuted, state.hardwareMuted)
            if (!state.cellularModeReady || baseline == null) {
                stableSince = null
                previous = null
            } else {
                val now = nowMs()
                if (previous != state || stableSince == null) stableSince = now
                previous = state
                if (now - (stableSince ?: now) >= 250L) return@withTimeoutOrNull baseline
            }
            delay(25L)
        }
        @Suppress("UNREACHABLE_CODE") null
    } ?: throw CallMediaFailure("Android \u901a\u8bdd\u97f3\u9891\u6216\u539f\u6709\u9759\u97f3\u72b6\u6001\u672a\u7a33\u5b9a\uff0cAI \u672a\u63a5\u5165\u97f3\u9891")
}
