package com.orbit.assistant.core.learn.teach

import com.orbit.assistant.core.learn.skills.PersonalSkill
import com.orbit.assistant.core.learn.skills.SkillStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TeachSummaryTest {
    private fun skill(name: String = "a") = PersonalSkill(
        name = name,
        markdown = "---\nname: $name\n---\n\u6b63\u6587",
        status = SkillStatus.pending,
        learnedFrom = "teach:t-1",
        replacesDraftOf = null,
        createdAt = 0L,
        outcomes = emptyList(),
        source = TeachSkill.SOURCE,
    )

    @Test fun aDiscardedSessionIsNeverStoredAfterTheModelWrites() = runBlocking {
        var live = true
        var stored = false
        val outcome = TeachSummary.run(
            current = { live },
            build = { live = false; TeachDraft.Result(skill(), byModel = true) },
            store = { _, _ -> stored = true; true },
            newId = { "d1" },
        )
        assertEquals(TeachSummary.Outcome.Abandoned, outcome)
        assertFalse("\u4e22\u5f03\u4ee5\u540e\u4e0d\u80fd\u518d\u5199\u51fa\u4e00\u4efd\u6ca1\u4eba\u8ba4\u9886\u7684\u8349\u7a3f", stored)
    }

    @Test fun aFailToBuildIsReportedNotThrown() = runBlocking {
        val outcome = TeachSummary.run(
            current = { true },
            build = { error("\u6a21\u578b\u670d\u52a1\u6302\u4e86") },
            store = { _, _ -> error("\u4e0d\u8be5\u5199\u76d8") },
            newId = { "d1" },
        )
        assertEquals(TeachSummary.Outcome.Failed, outcome)
    }

    @Test fun aFailureAfterTheSessionWasDiscardedIsNotReportedAsAFailedDraft() = runBlocking {
        var live = true
        val outcome = TeachSummary.run(
            current = { live },
            build = { live = false; error("\u6a21\u578b\u670d\u52a1\u6302\u4e86") },
            store = { _, _ -> error("\u4e0d\u8be5\u5199\u76d8") },
            newId = { "d1" },
        )
        assertEquals(TeachSummary.Outcome.Abandoned, outcome)
    }

    @Test fun theDraftIdAndModelUseReachTheCaller() = runBlocking {
        val outcome = TeachSummary.run(
            current = { true },
            build = { TeachDraft.Result(skill(), byModel = false) },
            store = { id, _ -> id == "d1" },
            newId = { "d1" },
        )
        val drafted = outcome as TeachSummary.Outcome.Drafted
        assertEquals("d1", drafted.draftId)
        assertFalse("\u672c\u673a\u6574\u7406\u7684\u7a3f\u4e0d\u80fd\u88ab\u6807\u6210\u6a21\u578b\u5199\u7684", drafted.byModel)
    }

    @Test fun theStoreSeesTheWholeDraft() = runBlocking {
        var got: TeachDraft.Result? = null
        TeachSummary.run(
            current = { true },
            build = { TeachDraft.Result(skill("x"), byModel = true) },
            store = { _, result -> got = result; true },
            newId = { "d1" },
        )
        assertEquals("x", got?.skill?.name)
        assertTrue(got?.byModel == true)
    }

    @Test fun aStoreThatRefusesBecauseTheSessionWasDiscardedAbandonsTheDraft() = runBlocking {
        var live = true
        val outcome = TeachSummary.run(
            current = { live },
            build = { TeachDraft.Result(skill(), byModel = true) },
            store = { _, _ -> live = false; false },
            newId = { "d1" },
        )
        assertEquals(TeachSummary.Outcome.Abandoned, outcome)
    }

    @Test fun aStoreThatFailsWhileTheSessionIsAliveReportsAFailedDraft() = runBlocking {
        val outcome = TeachSummary.run(
            current = { true },
            build = { TeachDraft.Result(skill(), byModel = true) },
            store = { _, _ -> false },
            newId = { "d1" },
        )
        assertEquals(TeachSummary.Outcome.Failed, outcome)
    }
}
