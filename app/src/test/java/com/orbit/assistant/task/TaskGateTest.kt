package com.orbit.assistant.task

import org.junit.Rule
import com.orbit.assistant.R
import com.orbit.assistant.i18n.ChineseTexts
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.core.agent.TaskState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TaskGateTest {
    @get:Rule val texts = ChineseTexts()

    private val locked = MutableStateFlow(false)
    private val shellUp = MutableStateFlow(true)
    private var moveBackCalls = 0
    private var moveBackResult = true
    private val gate = TaskGate(locked, shellUp) { moveBackCalls++; moveBackResult }
    private val reported = mutableListOf<TaskState?>()

    @Test
    fun passesImmediatelyWhenNothingBlocks() = runTest {
        gate.pass { reported += it }
        assertEquals(listOf<TaskState?>(null), reported)
    }

    @Test
    fun nonInteractiveWaitsForUnlockThenResumesByItself() = runTest {
        locked.value = LockState.Reading(interactive = false, keyguardLocked = false, deviceLocked = false).locked
        var passed = false
        launch { gate.pass { reported += it }; passed = true }
        runCurrent()
        assertFalse(passed)
        assertEquals(TaskState.Held(TaskGate.LOCKED), reported.last())

        locked.value = LockState.Reading(interactive = true, keyguardLocked = true, deviceLocked = true).locked // \u4eae\u5c4f\u4f46\u8fd8\u5728\u9501\u5c4f\u754c\u9762
        runCurrent()
        assertFalse(passed)
        locked.value = LockState.Reading(interactive = true, keyguardLocked = false, deviceLocked = false).locked
        runCurrent()
        assertTrue(passed)
        assertEquals(null, reported.last())
    }

    @Test
    fun gateRefreshesSystemLockStateBeforeAllowingWrite() = runTest {
        var systemLocked = true
        var unlocks = 0
        val refreshed = TaskGate(locked, shellUp,
            refreshLocked = { locked.value = systemLocked }, // \u7184\u5c4f\u5df2\u53d1\u751f\uff0c\u5e7f\u64ad\u5bf9\u5e94\u7684\u72b6\u6001\u6d41\u8fd8\u6ca1\u66f4\u65b0
            unattendedUnlock = {
                unlocks++
                systemLocked = false
                locked.value = false
                "unlocked"
            }) { true }

        refreshed.pass { reported += it }

        assertEquals(1, unlocks)
        assertEquals(listOf<TaskState?>(TaskState.Held(TaskGate.LOCKED), null), reported)
    }

    @Test
    fun unattendedTaskUnlocksThenContinues() = runTest {
        locked.value = true
        var unlocks = 0
        val unattended = TaskGate(locked, shellUp, unattendedUnlock = {
            unlocks++
            locked.value = false
            "unlocked"
        }) { true }

        unattended.pass { reported += it }

        assertEquals(1, unlocks)
        assertEquals(listOf<TaskState?>(TaskState.Held(TaskGate.LOCKED), null), reported)
    }

    @Test
    fun unattendedTaskFailsWhenUnlockIsUnavailable() = runTest {
        locked.value = true
        val unattended = TaskGate(locked, shellUp, unattendedUnlock = { "unsupported_keyguard" }) { true }

        val result = withTimeoutOrNull(1_000) { runCatching { unattended.pass { reported += it } } }

        val error = result?.exceptionOrNull()
        assertTrue(error is UnattendedLockException)
        assertEquals("unsupported_keyguard", (error as UnattendedLockException).status)
        assertTrue(error.message.orEmpty().endsWith("[unsupported_keyguard]"))
        assertEquals(TaskState.Held(TaskGate.LOCKED), reported.last())
    }

    @Test
    fun channelUnlockFailureUsesItsOwnGuidanceAndDoesNotRetry() = runTest {
        locked.value = true
        var unlocks = 0
        val channel = TaskGate(locked, shellUp,
            unattendedUnlock = { unlocks++; "disabled" },
            unlockFailureMessage = { tr(R.string.wechat_unlock_failed) }) { true }

        val result = withTimeoutOrNull(1_000) { runCatching { channel.pass { reported += it } } }

        val error = result?.exceptionOrNull()
        assertTrue(error is UnattendedLockException)
        assertEquals("${tr(R.string.wechat_unlock_failed)} [disabled]", error?.message)
        assertEquals(1, unlocks)
        assertTrue(locked.value)
        assertEquals(listOf(TaskState.Held(TaskGate.LOCKED)), reported)
    }

    /** \u5df2\u5f00\u59cb\u3001\u672c\u5730\u6388\u6743\u7684\u4efb\u52a1\u89e3\u9501\u5931\u8d25:\u4e0d\u518d\u6740\u4efb\u52a1\u3001\u4e0d\u518d\u91cd\u590d\u6ce8\u5165\u51ed\u636e,\u505c\u5728\u9501\u5c4f\u7b49\u7528\u6237\u624b\u52a8\u89e3\u9501\u3002 */
    @Test
    fun midRunFailedUnlockWaitsForManualUnlockWithoutRetryingCredential() = runTest {
        var attempts = 0
        var failure: String? = null
        val recovering = TaskGate(locked, shellUp,
            unattendedUnlock = { attempts++; "attempt_blocked" },
            recoverUnlockFailure = { true },
            onRecoveryFailure = { failure = it }) { true }
        assertFalse(recovering.pass { reported += it })
        locked.value = true
        var resumed = false
        var needsFreshScreen: Boolean? = null
        launch { needsFreshScreen = recovering.pass { reported += it }; resumed = true }
        runCurrent()
        assertEquals(1, attempts)
        assertEquals("attempt_blocked", failure)
        assertFalse(resumed)
        assertEquals(TaskState.Held(TaskGate.LOCKED), reported.last())
        locked.value = false
        runCurrent()
        assertTrue(resumed)
        assertEquals(true, needsFreshScreen)
        assertEquals(1, attempts)
    }

    /** \u5df2\u5f00\u59cb\u3001\u672c\u5730\u6388\u6743\u7684\u4efb\u52a1\u81ea\u52a8\u89e3\u9501\u6210\u529f:\u5173\u5361\u544a\u8bc9\u8c03\u7528\u65b9\u9501\u5c4f\u5468\u671f\u53d1\u751f\u8fc7,\u51c6\u5907\u597d\u7684\u52a8\u4f5c\u8981\u91cd\u8bfb\u5c4f\u518d\u505a\u3002 */
    @Test
    fun midRunSuccessfulAutoUnlockAlsoRequiresFreshScreen() = runTest {
        val recovering = TaskGate(locked, shellUp,
            unattendedUnlock = { locked.value = false; "unlocked" },
            recoverUnlockFailure = { true }) { true }
        assertFalse(recovering.pass { reported += it })
        locked.value = true
        assertTrue(recovering.pass { reported += it })
        assertFalse(locked.value)
    }

    /** \u89e3\u9501\u52a9\u624b\u4e2d\u9014\u51fa\u9519:\u6309\u5185\u90e8\u9519\u8bef\u5904\u7406,\u8f6c\u6210\u7b49\u5f85\u7528\u6237\u89e3\u9501,\u4e0d\u5411\u5916\u629b\u9519\u4e22\u8fdb\u5ea6\u3002 */
    @Test
    fun midRunUnlockExceptionWaitsForUserInsteadOfLosingProgress() = runTest {
        var reportedStatus: String? = null
        val recovering = TaskGate(locked, shellUp,
            unattendedUnlock = { error("helper disconnected") }, recoverUnlockFailure = { true },
            onRecoveryFailure = { reportedStatus = it }) { true }
        assertFalse(recovering.pass { reported += it })
        locked.value = true
        var resumed = false
        launch { recovering.pass { reported += it }; resumed = true }
        runCurrent()
        assertEquals("internal_error", reportedStatus)
        assertFalse(resumed)
        locked.value = false
        runCurrent()
        assertTrue(resumed)
    }

    /** \u8fd8\u6ca1\u5f00\u59cb\u8fc7\u7684\u4efb\u52a1\u89e3\u9501\u5931\u8d25\u7167\u65e7\u5931\u8d25\u6536\u5c3e:\u6ca1\u6709\u8fdb\u5ea6\u53ef\u4fdd\u3002 */
    @Test
    fun initialFailureStillEndsUnattendedRun() = runTest {
        locked.value = true
        val recovering = TaskGate(locked, shellUp,
            unattendedUnlock = { "unsupported_keyguard" }, recoverUnlockFailure = { true }) { true }
        val outcome = runCatching { recovering.pass { reported += it } }
        assertTrue(outcome.exceptionOrNull() is UnattendedLockException)
    }

    /** \u6ca1\u6709\u89e3\u9501\u6388\u6743\u7684\u4efb\u52a1(\u7528\u6237\u5728\u573a)\u89e3\u9501\u52a9\u624b\u51fa\u9519:\u7167\u65e7\u5931\u8d25\u6536\u5c3e,\u4e0d\u88c5\u4f5c\u80fd\u6062\u590d\u3002 */
    @Test
    fun unauthorizedRunStillFailsWhenUnlockErrors() = runTest {
        locked.value = true
        val recovering = TaskGate(locked, shellUp,
            unattendedUnlock = { error("helper disconnected") }, recoverUnlockFailure = { false }) { true }
        val outcome = runCatching { recovering.pass { reported += it } }
        assertTrue(outcome.exceptionOrNull() is UnattendedLockException)
        assertEquals("internal_error", (outcome.exceptionOrNull() as UnattendedLockException).status)
    }

    /** \u7528\u6237\u5728\u573a\u7684\u4efb\u52a1\u4e2d\u9014\u9501\u5c4f\u3001\u624b\u52a8\u89e3\u9501\u56de\u6765:\u5173\u5361\u540c\u6837\u62a5\u9501\u5c4f\u5468\u671f,\u51c6\u5907\u597d\u7684\u52a8\u4f5c\u5148\u91cd\u8bfb\u5c4f\u3002 */
    @Test
    fun attendedRunResumedFromManualUnlockRequiresFreshScreen() = runTest {
        assertFalse(gate.pass { reported += it })
        locked.value = true
        var passed = false
        var needsFreshScreen: Boolean? = null
        launch { needsFreshScreen = gate.pass { reported += it }; passed = true }
        runCurrent()
        assertFalse(passed)
        assertEquals(TaskState.Held(TaskGate.LOCKED), reported.last())
        locked.value = false
        runCurrent()
        assertTrue(passed)
        assertEquals(true, needsFreshScreen)
    }

    @Test
    fun unattendedTaskTrustsRefreshedSystemStateOverAttemptOutcome() = runTest {
        locked.value = true
        // \u6d41\u7a0b\u56e0\u6743\u9650\u7b49\u539f\u56e0\u8fd4\u56de\u65f6\uff0c\u7528\u6237\u53ef\u80fd\u521a\u597d\u5df2\u7ecf\u624b\u52a8\u89e3\u9501\uff1b\u5b9e\u9645\u7cfb\u7edf\u72b6\u6001\u624d\u662f\u4f9d\u636e\u3002
        val unattended = TaskGate(locked, shellUp, unattendedUnlock = {
            locked.value = false
            "disabled"
        }) { true }

        unattended.pass { reported += it }

        assertEquals(listOf<TaskState?>(TaskState.Held(TaskGate.LOCKED), null), reported)
    }

    @Test
    fun movedAwayPausesUntilUserContinuesThenMovesBack() = runTest {
        gate.resume() // \u6682\u505c\u4e4b\u524d\u7684\u300c\u7ee7\u7eed\u300d\u4e0d\u7b97\u6570
        gate.onTaskMovedAway()
        var passed = false
        launch { gate.pass { reported += it }; passed = true }
        runCurrent()
        assertFalse(passed)
        assertEquals(TaskState.Held(TaskGate.paused(TaskGate.MOVED_AWAY)), reported.last())
        assertEquals(0, moveBackCalls)

        gate.resume()
        runCurrent()
        assertTrue(passed)
        assertEquals(1, moveBackCalls)

        // \u632a\u56de\u6765\u4e4b\u540e\u4e0d\u518d\u6682\u505c
        reported.clear()
        gate.pass { reported += it }
        assertEquals(listOf<TaskState?>(null), reported)
    }

    /** \u7528\u6237\u5728\u501f\u51fa\u7684\u9875\u9762\u4e0a\u52a8\u624b:\u4e0d\u8bba\u54ea\u79cd\u5c4f\u90fd\u505c\u4e0b,\u70b9\u300c\u7ee7\u7eed\u300d\u5f53\u573a\u653e\u884c;\u4e4b\u524d\u7684\u300c\u7ee7\u7eed\u300d\u4e0d\u7b97,\u4e5f\u4e0d\u632a\u4efb\u4f55\u4e1c\u897f\u3002 */
    @Test
    fun userOnPagePausesAnyStepUntilContinue() = runTest {
        gate.onUserOnPage()
        assertTrue(gate.userOnPagePending)
        var passed = false
        launch { gate.pass({ false }) { reported += it }; passed = true }
        runCurrent()
        assertFalse(passed)
        assertEquals(TaskState.Held(TaskGate.paused(TaskGate.USER_ON_PAGE)), reported.last())
        gate.resume()
        runCurrent()
        assertTrue(passed)
        assertFalse(gate.userOnPagePending)
        assertEquals(0, moveBackCalls)
        // \u8fd8\u6ca1\u8d70\u5230\u5173\u5361\u5c31\u70b9\u4e86\u7ee7\u7eed:\u4e0d\u518d\u505c
        gate.onUserOnPage()
        gate.resume()
        reported.clear()
        gate.pass { reported += it }
        assertEquals(listOf<TaskState?>(null), reported)
    }

    @Test
    fun failedMoveBackStaysPaused() = runTest {
        moveBackResult = false
        gate.onTaskMovedAway()
        var passed = false
        launch { gate.pass { reported += it }; passed = true }
        runCurrent()
        gate.resume()
        runCurrent()
        assertFalse(passed)
        assertEquals(TaskState.Held(TaskGate.paused(TaskGate.MOVE_BACK_FAILED)), reported.last())

        moveBackResult = true
        gate.resume()
        runCurrent()
        assertTrue(passed)
    }

    @Test
    fun helperLossPausesUntilBackAndUserContinues() = runTest {
        shellUp.value = false
        var passed = false
        launch { gate.pass { reported += it }; passed = true }
        runCurrent()
        assertEquals(TaskState.Held(TaskGate.paused(TaskGate.SHELL_DOWN)), reported.last())

        gate.resume() // \u52a9\u624b\u8fd8\u6ca1\u6062\u590d:\u7ee7\u7eed\u65e0\u6548
        runCurrent()
        assertFalse(passed)

        shellUp.value = true
        runCurrent()
        assertFalse(passed) // \u6062\u590d\u4e86\u4e5f\u8981\u7b49\u7528\u6237\u70b9\u7ee7\u7eed
        gate.resume()
        runCurrent()
        assertTrue(passed)
    }

    @Test
    fun movedAwayMeansOnMainAndNotOnAgentDisplay() {
        assertTrue(DeviceStateWatcher.isMovedAway(agentTop = 5, mainTop = 7, taskId = 7))
        assertFalse(DeviceStateWatcher.isMovedAway(agentTop = 7, mainTop = 3, taskId = 7))
        // Agent \u81ea\u5df1\u5173\u6389\u4e86 App:\u4e0d\u5728\u4efb\u4f55\u5c4f\u6700\u4e0a\u9762,\u4e0d\u7b97\u88ab\u62ff\u8d70
        assertFalse(DeviceStateWatcher.isMovedAway(agentTop = -1, mainTop = 3, taskId = 7))
        assertFalse(DeviceStateWatcher.isMovedAway(agentTop = -1, mainTop = -1, taskId = -1))
    }

    @Test
    fun continueTappedRightAsPauseIsShownIsNotLost() = runTest {
        gate.onTaskMovedAway()
        var passed = false
        // \u901a\u77e5\u4e00\u663e\u793a\u300c\u5df2\u6682\u505c\u300d\u7528\u6237\u5c31\u70b9\u4e86\u7ee7\u7eed:\u70b9\u51fb\u53d1\u751f\u5728 setWaiting \u56de\u8c03\u671f\u95f4
        launch {
            gate.pass { reported += it; if (it is TaskState.Held && moveBackCalls == 0) gate.resume() }
            passed = true
        }
        runCurrent()
        assertTrue(passed)
        assertEquals(1, moveBackCalls)
    }

    @Test
    fun exposesPendingMoveForImmediateNotice() {
        assertFalse(gate.movedAwayPending)
        gate.onTaskMovedAway()
        assertTrue(gate.movedAwayPending)
    }

    @Test
    fun continueTappedAfterMoveDetectedButBeforeGateCounts() = runTest {
        // \u53d1\u73b0\u88ab\u632a\u8d70\u540e\u901a\u77e5\u7acb\u5373\u663e\u793a\u6682\u505c;\u7528\u6237\u5728 Agent \u8d70\u5230 gate \u4e4b\u524d\u5c31\u70b9\u4e86\u7ee7\u7eed
        gate.onTaskMovedAway()
        gate.resume()
        gate.pass { reported += it }
        assertEquals(1, moveBackCalls)
        assertEquals(null, reported.last())
    }

    /** Web/sandbox steps do not need the shell, virtual display move-back, or phone screen unlock. */
    @Test
    fun shellMovedAwayAndLockedOnlyCheckedForPhoneSteps() = runTest {
        shellUp.value = false
        gate.onTaskMovedAway()
        locked.value = true
        gate.pass({ false }) { reported += it }
        assertEquals(listOf<TaskState?>(null), reported)

        var passed = false
        launch { gate.pass({ true }) { reported += it }; passed = true }
        runCurrent()
        assertFalse(passed)
        assertEquals(TaskState.Held(TaskGate.paused(TaskGate.SHELL_DOWN)), reported.last())
        coroutineContext.cancelChildren()
    }

    /** \u9501\u5c4f\u65f6\u7f51\u9875\u3001\u6c99\u7bb1\u6b65\u9aa4\u7167\u5e38\u8d70,\u4e0d\u53bb\u89e3\u9501;\u8f6e\u5230\u624b\u673a\u6b65\u9aa4\u624d\u6309\u89e3\u9501\u7b56\u7565\u529e(\u65e0\u4eba\u503c\u5b88\u7684\u5148\u8bd5\u89e3\u9501,\u89e3\u4e0d\u5f00\u5c31\u5931\u8d25\u6536\u5c3e,\u4e0d\u76f2\u76ee\u64cd\u4f5c)\u3002 */
    @Test
    fun lockedScreenBlocksOnlyPhoneStepsAndOnlyThoseTryToUnlock() = runTest {
        var unlocks = 0
        val unattended = TaskGate(locked, shellUp, unattendedUnlock = { unlocks++; "credential_required" }) { true }
        locked.value = true
        assertFalse(unattended.pass({ false }) { reported += it })
        assertEquals(0, unlocks)
        assertEquals(listOf<TaskState?>(null), reported)
        val failure = runCatching { unattended.pass({ true }) { reported += it } }.exceptionOrNull()
        assertEquals(1, unlocks)
        assertTrue(failure is UnattendedLockException)
        assertEquals("credential_required", (failure as UnattendedLockException).status)
    }
}
