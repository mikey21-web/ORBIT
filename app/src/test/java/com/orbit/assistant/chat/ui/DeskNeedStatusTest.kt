package com.orbit.assistant.chat.ui

import com.orbit.assistant.core.agent.GateReason
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.task.TaskGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** \u4e3b\u804a\u5929\u7684\u95ee\u9898\u5361\u6309\u6b63\u5728\u529e\u7684\u90a3\u4ef6\u4e8b\u6b64\u523b\u7684\u72b6\u6001\u753b\u6309\u94ae:\u63a5\u7ba1\u3001\u8981\u4f60\u5148\u529e\u597d\u4e00\u4ef6\u4e8b\u753b\u51fa\u6765,\u6392\u961f\u3001\u9501\u5c4f\u3001\u5728\u8dd1\u4e0d\u753b\u3002 */
class DeskNeedStatusTest {
    @Test fun takeoverKeepsReasonMessageAndPaymentLines() {
        val status = ChatReduce.needStatus(TaskState.WaitingTakeover("payment", "\u786e\u8ba4\u4ed8\u6b3e", "\u7535\u5f71\u7968", "¥45", "\u4e07\u8fbe\u5f71\u57ce"), { it })
        assertEquals(ExchangeStatus.NeedsTakeover("payment", "\u786e\u8ba4\u4ed8\u6b3e", "\u7535\u5f71\u7968", "¥45", "\u4e07\u8fbe\u5f71\u57ce"), status)
    }

    @Test fun heldThatNeedsYouIsAPausedCard() {
        val status = ChatReduce.needStatus(TaskState.Held(GateReason("x", "\u5148\u6253\u5f00\u65e0\u969c\u788d", resumable = true, needsYou = true)), { it })
        assertEquals(ExchangeStatus.Paused("\u5148\u6253\u5f00\u65e0\u969c\u788d", true), status)
    }

    @Test fun queuedLockedAndRunningDrawNothing() {
        assertNull(ChatReduce.needStatus(TaskState.Held(GateReason(GateReason.QUEUED, "\u6392\u7b2c 2")), { it }))
        assertNull(ChatReduce.needStatus(TaskState.Held(TaskGate.LOCKED), { it }))
        assertNull(ChatReduce.needStatus(TaskState.Idle, { it }))
    }
}
