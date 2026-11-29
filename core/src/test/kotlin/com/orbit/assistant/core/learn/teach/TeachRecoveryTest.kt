package com.orbit.assistant.core.learn.teach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TeachRecoveryTest {
    private val id = "c".repeat(32)

    private fun session(phase: TeachPhase, draftId: String? = null) =
        TeachSession(id = id, goal = "\u5728\u5c0f\u7ea2\u4e66\u641c\u7d22\u88c5\u4fee", phase = phase, draftId = draftId)

    @Test fun reviewWithoutAStoredDraftGoesBackToDrafting() {
        val next = TeachRecovery.afterLoad(session(TeachPhase.Reviewing))
        assertEquals(TeachPhase.Drafting, next.phase)
        assertNull(next.draftId)
    }

    @Test fun reviewWithAStoredDraftStaysInReview() {
        val next = TeachRecovery.afterLoad(session(TeachPhase.Reviewing, draftId = "d1"))
        assertEquals(TeachPhase.Reviewing, next.phase)
        assertEquals("d1", next.draftId)
    }

    @Test fun collectingAfterRestartBecomesInterrupted() {
        assertEquals(TeachPhase.Interrupted, TeachRecovery.afterLoad(session(TeachPhase.Recording)).phase)
        assertEquals(TeachPhase.Interrupted, TeachRecovery.afterLoad(session(TeachPhase.Paused)).phase)
    }

    @Test fun savedAndIdleAreLeftAlone() {
        assertEquals(TeachPhase.Saved, TeachRecovery.afterLoad(session(TeachPhase.Saved)).phase)
        assertEquals(TeachPhase.Idle, TeachRecovery.afterLoad(session(TeachPhase.Idle)).phase)
    }

    /** \u91cd\u542f\u4ee5\u540e\u4ecd\u7136\u77e5\u9053\u6b63\u6587\u662f\u4e0d\u662f\u6a21\u578b\u5199\u7684\uff1a\u300c\u8fd9\u6b21\u6ca1\u63a5\u6a21\u578b\u300d\u7684\u8bf4\u660e\u4e0d\u80fd\u9760\u91cd\u542f\u540e\u7684\u914d\u7f6e\u53bb\u731c\u3002 */
    @Test fun theModelUseFlagSurvivesASaveAndLoad() {
        val session = session(TeachPhase.Reviewing, draftId = "d1").copy(byModel = true)
        assertEquals(true, TeachCodec.decode(TeachCodec.encode(session)).byModel)
        assertEquals(false, TeachCodec.decode(TeachCodec.encode(session.copy(byModel = false))).byModel)
    }
}
