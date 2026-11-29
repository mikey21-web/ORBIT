package com.orbit.assistant.core.selfcheck

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** \u4e00\u6b21\u81ea\u68c0\u6b64\u523b\u7684\u6837\u5b50:[results] \u6309 [SelfCheck] \u7684\u987a\u5e8f,\u6bcf\u9879\u4e00\u6761\u3002 */
data class SelfCheckState(
    val phase: Phase = Phase.Idle,
    val results: List<CheckResult> = SelfCheck.entries.map { CheckResult(it) },
    val facts: DeviceFacts? = null,
    val elapsedMs: Long = 0,
) {
    enum class Phase { Idle, Running, Done, Cancelled }

    fun of(check: SelfCheck): CheckResult = results[check.ordinal]

    /** \u8dd1\u5b8c\u6216\u53d6\u6d88\u4e86:\u53ef\u4ee5\u51fa\u62a5\u544a\u3002 */
    val ended: Boolean get() = phase == Phase.Done || phase == Phase.Cancelled
}

/**
 * \u6309\u987a\u5e8f\u8dd1\u5b8c [SelfCheck] \u7684\u6bcf\u4e00\u9879:\u5148\u8981\u8fc7\u7684\u6ca1\u8fc7\u5c31\u8df3\u8fc7\u5e76\u5199\u660e\u7f3a\u54ea\u4e00\u9879;\u6bcf\u9879\u6709\u81ea\u5df1\u7684\u65f6\u9650,\u6574\u6b21\u8fd8\u6709\u603b\u65f6\u9650 [budgetMs],
 * \u65f6\u95f4\u7528\u5b8c\u4e86\u4f59\u4e0b\u7684\u90fd\u8bb0\u4e3a\u8df3\u8fc7\u3002\u51fa\u9519\u6309\u5931\u8d25\u8bb0,\u4e0d\u4e2d\u65ad\u540e\u9762\u7684\u9879\u3002\u4e0d\u8bba\u8dd1\u5b8c\u3001\u51fa\u9519\u8fd8\u662f\u88ab\u53d6\u6d88,\u6700\u540e\u90fd\u8c03 [SelfCheckPort.release]\u3002
 * [state] \u968f\u65f6\u7ed9\u51fa\u8fdb\u5ea6,\u754c\u9762\u7167\u7740\u753b\u3002\u4e00\u4e2a\u5b9e\u4f8b\u53ea\u8dd1\u4e00\u6b21\u3002
 */
class SelfCheckRunner(
    private val port: SelfCheckPort,
    private val now: () -> Long = System::currentTimeMillis,
    private val budgetMs: Long = TOTAL_BUDGET_MS,
) {
    private val _state = MutableStateFlow(SelfCheckState())
    val state: StateFlow<SelfCheckState> = _state.asStateFlow()

    suspend fun run(): SelfCheckState {
        val start = now()
        _state.value = SelfCheckState(SelfCheckState.Phase.Running)
        try {
            for (c in SelfCheck.entries) step(c, start)
            finish(SelfCheckState.Phase.Done, start)
        } catch (e: CancellationException) {
            finish(SelfCheckState.Phase.Cancelled, start)
            throw e
        } finally {
            withContext(NonCancellable) { runCatching { port.release() } }
        }
        return _state.value
    }

    private suspend fun step(c: SelfCheck, start: Long) {
        val results = _state.value.results
        c.needs.firstOrNull { !results[it.ordinal].status.passed }?.let { blocker ->
            set(CheckResult(c, CheckStatus.Skipped, "needs ${blocker.key} (${results[blocker.ordinal].status.name.lowercase()})", blockedBy = blocker))
            return
        }
        val left = budgetMs - (now() - start)
        if (left <= 0) {
            set(CheckResult(c, CheckStatus.Skipped, "out of time", Advice.OutOfTime))
            return
        }
        set(CheckResult(c, CheckStatus.Running))
        val t0 = now()
        val limit = minOf(c.timeoutMs, left)
        val outcome = try {
            withTimeoutOrNull(limit) { if (c == SelfCheck.DEVICE) device() else port.check(c) }
                ?: CheckOutcome.fail("timed out after ${seconds(limit)} s", Advice.TimedOut)
        } catch (e: TimeoutCancellationException) {
            // \u7aef\u53e3\u91cc\u81ea\u5df1\u7684\u65f6\u9650\u5230\u4e86(\u4e0d\u662f\u8fd9\u6b21\u81ea\u68c0\u88ab\u53d6\u6d88)
            CheckOutcome.fail("timed out inside the check", Advice.TimedOut)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CheckOutcome.fail("error: ${e.javaClass.simpleName}", Advice.Error)
        }
        set(CheckResult(c, outcome.status, outcome.detail, outcome.advice, durationMs = now() - t0))
        _state.value = _state.value.copy(elapsedMs = now() - start)
    }

    private suspend fun device(): CheckOutcome {
        val f = port.facts()
        _state.value = _state.value.copy(facts = f)
        return judgeDevice(f)
    }

    private fun set(r: CheckResult) {
        val s = _state.value
        _state.value = s.copy(results = s.results.map { if (it.check == r.check) r else it })
    }

    /** \u7ed3\u675f:\u8fd8\u6ca1\u7ed3\u8bba\u7684(\u53d6\u6d88\u65f6\u6b63\u5728\u8dd1\u7684\u548c\u540e\u9762\u7684)\u90fd\u8bb0\u4e3a\u8df3\u8fc7\u3002 */
    private fun finish(phase: SelfCheckState.Phase, start: Long) {
        val s = _state.value
        _state.value = s.copy(
            phase = phase,
            elapsedMs = now() - start,
            results = s.results.map { if (it.status.final) it else CheckResult(it.check, CheckStatus.Skipped, "cancelled", Advice.Cancelled) },
        )
    }

    companion object {
        /** \u6574\u6b21\u81ea\u68c0\u7684\u603b\u65f6\u9650:\u5404\u9879\u7684\u65f6\u9650\u52a0\u8d77\u6765\u6bd4\u8fd9\u957f,\u6b63\u5e38\u60c5\u51b5\u4e0b\u8fdc\u7528\u4e0d\u5b8c\u3002 */
        const val TOTAL_BUDGET_MS = 90_000L

        private fun seconds(ms: Long) = (ms + 999) / 1000

        /**
         * \u300c\u8bbe\u5907\u300d\u8fd9\u4e00\u9879:\u5b89\u5353 12 \u4ee5\u4e0b\u624b\u673a\u64cd\u4f5c\u7528\u4e0d\u4e86;\u8fd9\u4e2a\u73af\u5883\u6ca1\u6709\u80fd\u8d77\u52a9\u624b\u7684\u8def\u4e5f\u7528\u4e0d\u4e86;
         * \u6ca1\u6709\u65e0\u7ebf\u8c03\u8bd5\u53ea\u80fd\u7528\u7535\u8111\u542f\u52a8,\u7b97\u90e8\u5206\u53ef\u7528\u3002
         */
        fun judgeDevice(f: DeviceFacts): CheckOutcome {
            val detail = "Android ${f.androidRelease} (SDK ${f.sdk}), ${f.abis.firstOrNull() ?: "unknown ABI"}" +
                ", wireless debugging ${when (f.wirelessDebugging) { true -> "present"; false -> "missing"; null -> "unknown" }}"
            return when {
                f.sdk < DeviceFacts.MIN_PHONE_SDK -> CheckOutcome.fail("$detail; phone control needs Android 12+", Advice.PhoneTooOld)
                f.phoneControlUnavailable -> CheckOutcome.fail(
                    "$detail, developer options page missing; phone control unavailable in this environment", Advice.PhoneControlUnavailable,
                )
                f.wirelessDebugging == false -> CheckOutcome.partial(detail, Advice.NoWirelessDebugging)
                else -> CheckOutcome.pass(detail)
            }
        }
    }
}
