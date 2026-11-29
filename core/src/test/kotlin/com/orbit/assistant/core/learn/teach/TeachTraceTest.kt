package com.orbit.assistant.core.learn.teach

import com.orbit.assistant.core.agent.FakeModel
import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import com.orbit.assistant.core.learn.knowledge.GuideView
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.learn.skills.InMemoryPersonalSkills
import com.orbit.assistant.core.learn.skills.PersonalSkill
import com.orbit.assistant.core.learn.skills.SkillDrafter
import com.orbit.assistant.core.learn.skills.SkillStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TeachTraceTest {
    private val own = "com.orbit.assistant"
    private val id = "a".repeat(32)
    private val secret = "\u9a8c\u8bc1\u7801\u662f 123456"
    private val card = "4242424242424242"

    private fun session(phase: TeachPhase = TeachPhase.Recording) =
        TeachSession(id, "\u627e\u5230\u7b5b\u9009\u5165\u53e3", phase)

    private fun obs(
        kind: TeachEventKind,
        pkg: String = "com.example.app",
        at: Long = 1_000,
        text: String? = null,
        description: String? = null,
        viewId: String? = null,
        title: String? = null,
        className: String? = null,
        password: Boolean = false,
        displayId: Int = TEACH_MAIN_DISPLAY,
    ) = TeachObservation(at, kind, pkg, className, title, text, description, viewId, password, displayId)

    @Test fun doesNotCollectBeforeStartOrWhilePaused() {
        listOf(TeachPhase.Idle, TeachPhase.Ready, TeachPhase.Paused, TeachPhase.Interrupted, TeachPhase.Reviewing).forEach { phase ->
            val s = session(phase)
            assertSame(s, TeachTrace.reduce(s, obs(TeachEventKind.Click, description = "\u7b5b\u9009"), own))
        }
        assertFalse(TeachPhase.Ready.collects())
        assertFalse(TeachPhase.Paused.collects())
        assertTrue(TeachPhase.Recording.blocksTasks())
        assertTrue(TeachPhase.Paused.blocksTasks())
        assertFalse(TeachPhase.Interrupted.blocksTasks())
        assertFalse(TeachPhase.Reviewing.blocksTasks())
    }

    @Test fun ignoresOwnUiAndOtherDisplays() {
        val s = session()
        assertSame(s, TeachTrace.reduce(s, obs(TeachEventKind.Click, pkg = own, description = "\u6b63\u5728\u5b66\u4e60"), own))
        assertSame(s, TeachTrace.reduce(s, obs(TeachEventKind.Click, pkg = own, description = "\u6682\u505c"), own))
        assertSame(s, TeachTrace.reduce(s, obs(TeachEventKind.Click, description = "\u7b5b\u9009", displayId = 5), own))
        assertSame(s, TeachTrace.reduce(s, obs(TeachEventKind.Click, pkg = "  "), own))
    }

    @Test fun recordingRequiresAVisibleStopControl() {
        assertFalse(TeachWatch.allowsCollecting(false))
        assertTrue(TeachWatch.allowsCollecting(true))
        val recording = session(TeachPhase.Recording)
        val stopped = recording.copy(phase = TeachWatch.afterControlLost(recording.phase))
        assertEquals(TeachPhase.Interrupted, stopped.phase)
        assertFalse(stopped.phase.collects())
        assertSame(stopped, TeachTrace.reduce(stopped, obs(TeachEventKind.Click, description = "\u7b5b\u9009"), own))
        assertEquals(TeachPhase.Interrupted, TeachWatch.afterControlLost(TeachPhase.Paused))
        assertEquals(TeachPhase.Reviewing, TeachWatch.afterControlLost(TeachPhase.Reviewing))
    }

    @Test fun onlyDemonstratedSkillsRetireTheirTrace() {
        val demo = com.orbit.assistant.core.learn.skills.PersonalSkill(
            "demo-aaaaaaaa", "---\nsource: demonstrated\n---\n\u6b63\u6587", com.orbit.assistant.core.learn.skills.SkillStatus.pending,
            "teach:$id", null, 0L, emptyList(), source = TeachSkill.SOURCE,
        )
        val learned = demo.copy(source = null, learnedFrom = "run-1", markdown = "---\nsource: learned\n---\n\u6b63\u6587")
        assertTrue(TeachSkill.retiresTrace(demo, id))
        assertFalse(TeachSkill.retiresTrace(learned, id))
        assertFalse(TeachSkill.retiresTrace(demo.copy(learnedFrom = "teach:short"), id))
        assertFalse(TeachSkill.retiresTrace(demo.copy(source = "user", markdown = "---\nsource: user\n---\n\u6b63\u6587"), id))
    }

    @Test fun mergesRedundantEventsAndKeepsWindowPackage() {
        var s = session()
        repeat(5) { i ->
            s = TeachTrace.reduce(s, obs(TeachEventKind.Scroll, at = 1_000L + i * 100, title = "\u5217\u8868"), own)
        }
        s = TeachTrace.reduce(s, obs(TeachEventKind.Click, at = 3_000, description = "\u7b5b\u9009", pkg = "com.example.app"), own)
        s = TeachTrace.reduce(s, obs(TeachEventKind.Click, at = 3_100, description = "\u7b5b\u9009"), own)
        s = TeachTrace.reduce(s, obs(TeachEventKind.Text, at = 4_000, description = "\u5173\u952e\u8bcd", text = "\u4e0a\u6d77"), own)
        s = TeachTrace.reduce(s, obs(TeachEventKind.Text, at = 4_400, description = "\u5173\u952e\u8bcd", text = "\u4e0a\u6d77\u5357"), own)
        s = TeachTrace.reduce(s, obs(TeachEventKind.Window, at = 6_000, pkg = "com.other.app", title = "\u7ed3\u679c", className = "com.other.app.ResultActivity"), own)
        assertEquals(listOf(TeachKind.Scroll, TeachKind.Click, TeachKind.Type, TeachKind.Window), s.steps.map { it.kind })
        assertEquals("com.example.app", s.steps[1].packageName)
        assertEquals("com.other.app", s.steps[3].packageName)
        assertEquals("\u7ed3\u679c", s.steps[3].window)
        assertFalse(TeachCodec.encode(s).contains("\u4e0a\u6d77"))
    }

    @Test fun omitsSecretsAndDoesNotInventCoordinates() {
        var s = session()
        s = TeachTrace.reduce(s, obs(TeachEventKind.Text, description = "\u9a8c\u8bc1\u7801", text = secret, password = true, viewId = "com.example.app:id/otp"), own)
        s = TeachTrace.reduce(s, obs(TeachEventKind.Click, at = 5_000, text = card), own)
        s = TeachTrace.reduce(s, obs(TeachEventKind.Click, at = 9_000), own)
        val encoded = TeachCodec.encode(s)
        assertFalse(encoded.contains("123456"))
        assertFalse(encoded.contains(card))
        assertTrue(s.steps[0].sensitiveOmitted)
        assertTrue(s.steps[1].sensitiveOmitted)
        assertTrue(s.steps[2].insufficient)
        assertTrue(s.steps[2].needsClarification)
        assertFalse(s.steps[0].needsClarification && s.steps[0].nodeName == null && s.steps[0].viewId != null)
        val line = teachLine(s.steps[2])
        assertTrue(line.contains("\u6ca1\u6709\u53ef\u9760"))
        assertFalse(Regex("\\d+\\s*,\\s*\\d+").containsMatchIn(line))
        assertFalse(teachGoalAccepted("\u5bc6\u7801\u662f 123456"))
        val edited = TeachTrace.annotate(s, s.steps[0].id, secret, null)
        assertTrue(edited is TeachEdit.Secret)
        assertFalse(TeachCodec.encode(s).contains("123456"))
    }

    @Test fun namedClickNeedsNoClarificationAndRemovalDropsTheStep() {
        var s = TeachTrace.reduce(session(), obs(TeachEventKind.Click, description = "\u7b5b\u9009"), own)
        assertFalse(s.steps.single().needsClarification)
        assertFalse(s.steps.single().insufficient)
        val note = TeachTrace.annotate(s, s.steps.single().id, null, "\u53f3\u4e0a\u89d2\u624d\u662f\u7b5b\u9009\uff0c\u4e0d\u662f\u5e95\u90e8\u6807\u7b7e")
        s = (note as TeachEdit.Ok).session
        assertTrue(teachLine(s.steps.single()).contains("[\u4f60\u8bf4\u660e\u7684]"))
        s = TeachTrace.remove(s, s.steps.single().id)
        assertTrue(s.steps.isEmpty())
    }

    @Test fun allPasswordEventsOmitUnmaskedContent() {
        val raw = "FakePasswordValue79"
        for (kind in TeachEventKind.entries) {
            val captured = TeachTrace.reduce(session(), obs(kind, text = raw,
                description = raw, title = raw, viewId = "app:id/$raw", password = true), own)
            assertTrue(kind.name, captured.steps.single().sensitiveOmitted)
            assertFalse(kind.name, TeachCodec.encode(captured).contains(raw))
            assertFalse(kind.name, teachLine(captured.steps.single()).contains(raw))
        }
    }

    @Test fun legacySensitiveStepsLoseStoredLabelsWithoutChangingOtherSteps() {
        val session = TeachTrace.reduce(session(), obs(TeachEventKind.Click, text = "ordinary label"), own)
        val ordinary = session.steps.single()
        val legacy = ordinary.copy(id = 2, nodeName = "legacy secret", sensitiveOmitted = true)
        val redacted = TeachTrace.redactStored(session.copy(steps = listOf(ordinary, legacy)))
        assertEquals(ordinary, redacted.steps.first())
        assertFalse(TeachCodec.encode(redacted).contains("legacy secret"))
        assertTrue(redacted.steps.last().needsClarification)
    }

    @Test fun draftStaysPendingAndUnverifiedUntilAccepted() = runBlocking {
        val s = TeachTrace.reduce(session(), obs(TeachEventKind.Click, description = "\u7b5b\u9009", title = "\u5217\u8868"), own)
        val model = FakeModel(ModelReply(listOf(Part.Text("\u8bd5\u8dd1\u6210\u529f\u4e86\uff0c\u5165\u53e3\u4e0d\u5b58\u5728\u3002")), StopReason.EndTurn, null))
        val drafted = TeachDraft.draft(s, TeachRoute.fold(s.steps, emptySet(), emptySet()) { it }, model, emptySet(), null, emptySet(), { false }, 10L)
        assertTrue(drafted != null)
        val skill = drafted!!.skill
        assertEquals(SkillStatus.pending, skill.status)
        assertEquals(TeachSkill.SOURCE, skill.source)
        assertTrue(skill.markdown.contains(TeachSkill.NOT_TRIAL_RUN))
        assertTrue(skill.markdown.contains(TeachSkill.NOT_ABSENT))
        assertTrue(skill.markdown.contains(TeachSkill.STOP_IF_UNMATCHED))
        assertTrue(skill.markdown.contains("[\u89c2\u5bdf\u5230]"))
        assertFalse(skill.markdown.contains("\u8bd5\u8dd1\u6210\u529f\u4e86"))
        assertNull(SkillDrafter.validate(skill.markdown, emptySet(), null))
        val request = model.requests.single().joinToString { it.parts.filterIsInstance<Part.Text>().joinToString { p -> p.text } }
        assertTrue(request.contains("\u7b5b\u9009"))
        assertFalse(request.contains(secret))

        val store = InMemoryPersonalSkills()
        TeachPublish.toPending(store, "draft1", skill)
        val pendingCatalog = GuideCatalog.withPersonal(GuideCatalog.loadBundled(), store)
        assertTrue(pendingCatalog.items.none { it.name == skill.name })
        val read = pendingCatalog.view(skill.name)
        assertTrue(read is GuideView.Failed)

        val trial = skill.copy(status = SkillStatus.trial)
        val live = GuideCatalog.withPersonal(GuideCatalog.loadBundled(), InMemoryPersonalSkills(trial))
        val found = live.view(skill.name) as GuideView.Found
        assertTrue(found.content.contains("not trial-run"))
        assertTrue(found.content.contains("stop using this skill"))
        assertTrue(found.info.description.contains("not trial-run"))
        assertFalse(found.content.contains("trial-run succeeded"))
    }

    @Test fun directEnableIsRejected() {
        val skill = PersonalSkill("demo-aaaaaaaa", "x", SkillStatus.active, "teach:$id", null, 0L, emptyList(), source = TeachSkill.SOURCE)
        val failed = runCatching { TeachPublish.toPending(InMemoryPersonalSkills(), "d", skill) }
        assertTrue(failed.isFailure)
    }
}
