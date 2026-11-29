package com.orbit.assistant.knowledge

import com.orbit.assistant.core.learn.knowledge.AppKnowledgeDraft
import com.orbit.assistant.core.learn.knowledge.AppKnowledgeStage
import com.orbit.assistant.core.learn.knowledge.LearnedNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AppKnowledgeFilesTest {
    @get:Rule val tmp = TemporaryFolder()
    private val facts = "- \u9996\u9875\u9876\u90e8\u6709\u641c\u7d22\u5165\u53e3\u3002\n- \u300c\u6211\u7684\u300d\u9875\u91cc\u6709\u8bbe\u7f6e\u3002"
    private fun draft(id: String, md: String = facts, lesson: Boolean = false, revises: String? = null) =
        AppKnowledgeDraft(id, "qq", "com.tencent.mobileqq", md, "run-$id", AppKnowledgeStage.Draft, 1, lesson = lesson, revises = revises)

    @Test fun draftTrialVerifiedAndArchive() {
        val files = AppKnowledgeFiles(tmp.root)
        assertTrue(files.putPending(draft("d1")))
        // \u540c\u4e00\u4e2a App \u81f3\u591a\u4e00\u4efd\u5f85\u786e\u8ba4\u7684
        assertFalse(files.putPending(draft("d2")))
        assertTrue(files.notes().isEmpty())
        assertTrue(File(tmp.root, "knowledge/app-drafts/d1/APP.md").isFile)
        assertTrue(files.approve("d1"))
        assertTrue(files.notes().getValue("qq").trial)
        assertEquals(facts, files.notes().getValue("qq").text)
        assertEquals(AppKnowledgeStage.Verified, files.recordTrial("qq", true)?.stage)
        assertFalse(files.notes().getValue("qq").trial)
        assertTrue(File(tmp.root, "knowledge/app-drafts/archive").listFiles().orEmpty().isNotEmpty())
    }

    private fun verifiedD1(): AppKnowledgeFiles {
        val files = AppKnowledgeFiles(tmp.root)
        files.putPending(draft("d1")); files.approve("d1"); files.recordTrial("qq", true)
        return files
    }

    @Test fun revisionReplacesTheOneInUseOnceItWorks() {
        val files = verifiedD1()
        // \u5728\u7528\u7684\u90a3\u4efd\u4e0d\u6321\u65b0\u7684\u4fee\u8ba2
        assertTrue(files.putPending(draft("d2", "$facts\n- \u6d88\u606f\u9875\u53f3\u4e0a\u89d2\u7684\u52a0\u53f7\u80fd\u5efa\u7fa4\u3002", revises = "d1")))
        assertEquals(facts, files.notes().getValue("qq").text)
        assertTrue(files.approve("d2"))
        // \u8bd5\u7528\u671f\u95f4\u6ce8\u5165\u4fee\u8ba2,\u65e7\u7684\u90a3\u4efd\u7559\u7740
        assertEquals("d2", files.inUse("qq")?.id)
        assertTrue(files.notes().getValue("qq").let { it.trial && it.text.contains("\u52a0\u53f7") })
        assertEquals(AppKnowledgeStage.Verified, files.all().single { it.id == "d1" }.stage)
        assertEquals(AppKnowledgeStage.Verified, files.recordTrial("qq", true)?.stage)
        assertEquals(AppKnowledgeStage.Archived, files.all().single { it.id == "d1" }.stage)
        assertEquals("d2", files.inUse("qq")?.id)
    }

    @Test fun badTrialOfRevisionRestoresThePreviousNotes() {
        val files = verifiedD1()
        files.putPending(draft("d2", "$facts\n- \u6d88\u606f\u9875\u53f3\u4e0a\u89d2\u7684\u52a0\u53f7\u80fd\u5efa\u7fa4\u3002", revises = "d1")); files.approve("d2")
        assertEquals(AppKnowledgeStage.Archived, files.recordTrial("qq", false)?.stage)
        assertEquals("d1", files.inUse("qq")?.id)
        assertEquals(LearnedNote(facts, trial = false), AppKnowledgeFiles(tmp.root).notes().getValue("qq"))
        // \u7528\u6237\u628a\u8bd5\u7528\u4e2d\u7684\u4fee\u8ba2\u5f52\u6863\u4e5f\u4e00\u6837
        files.putPending(draft("d3", "- \u522b\u7684\u3002", revises = "d1")); files.approve("d3"); files.reject("d3")
        assertEquals("d1", files.inUse("qq")?.id)
    }

    @Test fun staleRevisionIsRefused() {
        val files = verifiedD1()
        // \u4e24\u6b21\u8fd0\u884c\u90fd\u5bf9\u7740 d1 \u8d77\u8349;\u5148\u6536\u4e0b\u7684\u90a3\u4efd\u5728\u7528\u4e4b\u540e,\u53e6\u4e00\u4efd\u8fc7\u65f6\u4e86
        assertTrue(files.putPending(draft("r1", "- \u4e00\u3002", revises = "d1"))); assertTrue(files.approve("r1"))
        assertFalse(files.putPending(draft("r2", "- \u4e8c\u3002", revises = "d1")))
        // \u5df2\u7ecf\u5b58\u4e0b\u7684\u4fee\u8ba2\u8fc7\u65f6\u4e86(\u5b83\u4fee\u8ba2\u7684\u90a3\u4efd\u88ab\u5f52\u6863):\u6536\u4e0d\u4e0b,\u5f53\u573a\u5f52\u6863,\u4e0d\u518d\u6321\u8fd9\u4e2a App \u7684\u65b0\u8349\u7a3f
        assertTrue(files.putPending(draft("r3", "- \u4e09\u3002", revises = "r1")))
        files.reject("r1")
        assertEquals(AppKnowledgeStage.Archived, files.all().single { it.id == "r3" }.stage)
        assertFalse(files.approve("r3"))
        assertEquals("d1", files.inUse("qq")?.id)
        assertTrue(files.putPending(draft("r4", "- \u56db\u3002", revises = "d1")))
    }

    @Test fun badTrialArchivesDraftsThatRevisedIt() {
        val files = verifiedD1()
        files.putPending(draft("r1", "- \u4e00\u3002", revises = "d1")); files.approve("r1")
        assertTrue(files.putPending(draft("r2", "- \u4e8c\u3002", revises = "r1")))
        // \u8bd5\u7528\u4e0d\u7075,r1 \u5f52\u6863\u3001\u6362\u56de d1:\u5bf9\u7740 r1 \u8d77\u8349\u7684 r2 \u8fc7\u65f6\u4e86
        assertEquals(AppKnowledgeStage.Archived, files.recordTrial("qq", false)?.stage)
        assertEquals(AppKnowledgeStage.Archived, files.all().single { it.id == "r2" }.stage)
        assertFalse(files.approve("r2"))
        assertTrue(files.putPending(draft("r3", "- \u4e09\u3002", revises = "d1")))
        assertTrue(files.approve("r3"))
        assertEquals("r3", files.inUse("qq")?.id)
    }

    @Test fun goodTrialKeepsDraftsThatStillMatch() {
        val files = AppKnowledgeFiles(tmp.root)
        files.putPending(draft("a1")); files.approve("a1")
        assertTrue(files.putPending(draft("a2", revises = "a1")))
        // \u8f6c\u6b63\u5f0f\u4e0d\u6362\u5728\u7528\u7684\u90a3\u4efd:a2 \u7167\u65e7\u5f85\u786e\u8ba4\u3001\u6536\u5f97\u4e0b
        assertEquals(AppKnowledgeStage.Verified, files.recordTrial("qq", true)?.stage)
        assertEquals(AppKnowledgeStage.Draft, files.all().single { it.id == "a2" }.stage)
        assertTrue(files.approve("a2"))
    }

    @Test fun failedTrialIsArchivedAndNeverInjected() {
        val files = AppKnowledgeFiles(tmp.root)
        assertTrue(files.putPending(draft("d1")))
        files.approve("d1")
        assertEquals(AppKnowledgeStage.Archived, files.recordTrial("qq", false)?.stage)
        assertTrue(files.notes().isEmpty())
        assertEquals(AppKnowledgeStage.Archived, AppKnowledgeFiles(tmp.root).all().single().stage)
    }

    @Test fun lessonSurvivesOneBadTrial() {
        val files = AppKnowledgeFiles(tmp.root)
        files.putPending(draft("d1", lesson = true)); files.approve("d1")
        assertEquals(AppKnowledgeStage.Trial, files.recordTrial("qq", false)?.stage)
        assertTrue(AppKnowledgeFiles(tmp.root).all().single().lesson)
        assertEquals(AppKnowledgeStage.Archived, files.recordTrial("qq", false)?.stage)
        assertNull(files.inUse("qq"))
    }

    @Test fun olderFullAppMdDraftsInjectOnlyTheirBody() {
        val files = AppKnowledgeFiles(tmp.root)
        files.putPending(draft("d1", "---\nname: qq\npackages: [com.tencent.mobileqq]\n---\n## \u662f\u4ec0\u4e48\nQQ \u5e94\u7528\u3002")); files.approve("d1")
        assertEquals("## \u662f\u4ec0\u4e48\nQQ \u5e94\u7528\u3002", files.notes().getValue("qq").text)
    }
}
