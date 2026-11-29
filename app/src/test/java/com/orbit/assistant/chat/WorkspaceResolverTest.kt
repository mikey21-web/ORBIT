package com.orbit.assistant.chat

import com.orbit.assistant.cap.sandbox.WorkspaceKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WorkspaceResolverTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun resolvesConversationProjectAndDraftBindings() {
        val conversations = ConversationStore(tmp.newFolder("chats"))
        val projects = ProjectStore(tmp.newFolder("projects"))
        val drafts = mutableMapOf<String, String>()
        val resolver = WorkspaceResolver(conversations, projects) { drafts[it] }

        val project = projects.create("\u79d1\u7814").getOrThrow()

        // \u72ec\u7acb\u5bf9\u8bdd -> Conversation(id)
        assertEquals(WorkspaceKey.Conversation("c1"), resolver.resolve("c1"))
        assertNull(resolver.projectIdOf("c1"))
        assertFalse(resolver.isShared("c1"))

        // \u672a\u843d\u76d8\u8349\u7a3f\u9009\u4e2d\u6709\u6548\u9879\u76ee -> Project(id)
        drafts["draft-1"] = project.id
        assertEquals(WorkspaceKey.Project(project.id), resolver.resolve("draft-1"))
        assertEquals(project.id, resolver.projectIdOf("draft-1"))
        assertTrue(resolver.isShared("draft-1"))

        // \u843d\u76d8\u65c1\u6587\u4ef6\u4f18\u5148\u4e8e\u8349\u7a3f\u7f13\u5b58
        assertTrue(conversations.setProject("c2", project.id))
        assertEquals(WorkspaceKey.Project(project.id), resolver.resolve("c2"))
        assertTrue(resolver.isShared("c2"))

        // \u9879\u76ee\u4e0d\u5b58\u5728\u6216\u5df2\u5220\u65f6\u5b89\u5168\u56de\u843d\u4e3a\u72ec\u7acb\u5bf9\u8bdd\u5de5\u4f5c\u533a
        assertTrue(conversations.setProject("c3", "missing-project"))
        assertEquals(WorkspaceKey.Conversation("c3"), resolver.resolve("c3"))
        assertNull(resolver.projectIdOf("c3"))
        assertFalse(resolver.isShared("c3"))

        projects.delete(project.id)
        assertEquals(WorkspaceKey.Conversation("c2"), resolver.resolve("c2"))
        assertEquals(WorkspaceKey.Conversation("draft-1"), resolver.resolve("draft-1"))
    }

    @Test fun wireEncodingRoundTripsAndRejectsUnsafeProjectPrefix() {
        val conv = WorkspaceKey.Conversation("chat-1")
        assertEquals("chat-1", conv.wire)
        assertEquals(conv, WorkspaceKey.parse(conv.wire))

        val proj = WorkspaceKey.Project("proj_1")
        assertEquals("p:proj_1", proj.wire)
        assertEquals(proj, WorkspaceKey.parse(proj.wire))

        val malicious = WorkspaceKey.parse("p:../escape")
        assertEquals(WorkspaceKey.Conversation("p:../escape"), malicious)
    }

    @Test fun setDraftProjectTracksAndClearsPendingDraft() {
        val conversations = ConversationStore(tmp.newFolder("chats2"))
        val projects = ProjectStore(tmp.newFolder("projects2"))
        val project = projects.create("\u5de5\u7a0b").getOrThrow()
        val resolver = WorkspaceResolver(conversations, projects)

        resolver.setDraftProject("draft-1", project.id)
        assertEquals(WorkspaceKey.Project(project.id), resolver.resolve("draft-1"))
        assertTrue(resolver.isShared("draft-1"))

        resolver.setDraftProject("draft-1", null)
        assertEquals(WorkspaceKey.Conversation("draft-1"), resolver.resolve("draft-1"))
        assertFalse(resolver.isShared("draft-1"))
    }
}
