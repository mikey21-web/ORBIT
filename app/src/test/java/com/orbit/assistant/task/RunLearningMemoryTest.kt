package com.orbit.assistant.task

import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import com.orbit.assistant.core.learn.memory.MemoryExtractor
import com.orbit.assistant.core.learn.memory.MemoryKind
import com.orbit.assistant.core.learn.memory.MemorySource
import com.orbit.assistant.settings.MemorySwitches
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.assembly.knownTools

class RunLearningMemoryTest {
    private val catalog = GuideCatalog.loadBundled()
    private val extractJson = """{"ops":[{"op":"add","kind":"preference","content":"\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc","quote":"\u4ee5\u540e\u90fd\u4e0d\u8981\u9999\u83dc"}]}"""

    private fun aftermath(utterances: List<String>, saved: List<com.orbit.assistant.core.learn.memory.Change> = emptyList()) = RunAftermath(
        "conv-1", "run-1", "\u70b9\u5916\u5356", TaskState.Succeeded("ok"), utterances, saved, listOf("x"), emptySet(), knownTools(), events = { emptyList() },
    )

    @Test fun extractsFromUserWordsWithConversationSource() {
        val store = memoryStore()
        val model = TextModel(extractJson)
        val notes = runBlocking {
            RunLearning(MemorySwitches(), store, MapSkills(), catalog, MemoryExtractor(model), null, { "d" }).learn(aftermath(listOf("\u70b9\u5916\u5356,\u4ee5\u540e\u90fd\u4e0d\u8981\u9999\u83dc")))
        }
        assertEquals(listOf("\u8bb0\u4f4f\u4e86:\u7528\u6237\u70b9\u5916\u5356\u4e0d\u8981\u9999\u83dc"), notes.memoryNotes.map { n -> n.text(store.items.value.find { it.id == n.memoryId }) })
        assertEquals(listOf("x"), notes.usedMemory)
        assertEquals("conv-1", store.items.value.single().source.conversationId)
        assertEquals("Ui", store.items.value.single().source.channel)
        assertEquals("run-1", notes.runId)
    }

    @Test fun autoRememberOffSkipsExtractionButKeepsSavedNotes() {
        val store = memoryStore()
        val saved = store.add(MemoryKind.fact, "\u7528\u6237\u4f4f\u5728\u5f20\u6c5f", emptyList(), MemorySource("user_said", "\u6211\u4f4f\u5728\u5f20\u6c5f", atMs = 1)).getOrThrow()
        val model = TextModel(extractJson)
        val notes = runBlocking {
            RunLearning(MemorySwitches(autoRemember = false), store, MapSkills(), catalog, MemoryExtractor(model), null, { "d" })
                .learn(aftermath(listOf("\u4ee5\u540e\u90fd\u4e0d\u8981\u9999\u83dc"), listOf(saved)))
        }
        assertTrue(model.requests.isEmpty())
        assertEquals(listOf("\u8bb0\u4f4f\u4e86:\u7528\u6237\u4f4f\u5728\u5f20\u6c5f"), notes.memoryNotes.map { n -> n.text(store.items.value.find { it.id == n.memoryId }) })
    }

    @Test fun noUtterancesNoCall() {
        val model = TextModel(extractJson)
        runBlocking { RunLearning(MemorySwitches(), memoryStore(), MapSkills(), catalog, MemoryExtractor(model), null, { "d" }).learn(aftermath(emptyList())) }
        assertTrue(model.requests.isEmpty())
    }

    @Test fun noRunIdNoExtraction() {
        val model = TextModel(extractJson)
        runBlocking {
            RunLearning(MemorySwitches(), memoryStore(), MapSkills(), catalog, MemoryExtractor(model), null, { "d" })
                .learn(aftermath(listOf("\u4ee5\u540e\u90fd\u4e0d\u8981\u9999\u83dc")).copy(runId = null))
        }
        assertTrue(model.requests.isEmpty())
    }

    // \u5bf9\u8bdd\u91cc\u6709\u901a\u77e5\u63d0\u9192(\u522b\u4eba\u5199\u7684\u5b57):\u7528\u6237\u5728\u8fd9\u91cc\u8bf4\u7684\u8bdd\u4e0d\u81ea\u52a8\u63d0\u53d6\u6210\u8bb0\u5fc6;\u4efb\u52a1\u91cc\u660e\u8bf4\u8981\u8bb0\u7684(memory_save \u5199\u4e0b\u7684)\u7167\u5e38
    @Test fun conversationWithNoticesIsNotMinedForMemory() {
        val store = memoryStore()
        val saved = store.add(MemoryKind.fact, "\u7528\u6237\u4f4f\u5728\u5f20\u6c5f", emptyList(), MemorySource("user_said", "\u6211\u4f4f\u5728\u5f20\u6c5f", atMs = 1)).getOrThrow()
        val model = TextModel(extractJson)
        val notes = runBlocking {
            RunLearning(MemorySwitches(), store, MapSkills(), catalog, MemoryExtractor(model), null, { "d" })
                .learn(aftermath(listOf("\u597d,\u5c31\u6309\u4ed6\u8bf4\u7684,\u4ee5\u540e\u90fd\u4e0d\u8981\u9999\u83dc"), listOf(saved)).copy(noticeTainted = true))
        }
        assertTrue(model.requests.isEmpty())
        assertEquals(listOf("\u8bb0\u4f4f\u4e86:\u7528\u6237\u4f4f\u5728\u5f20\u6c5f"), notes.memoryNotes.map { n -> n.text(store.items.value.find { it.id == n.memoryId }) })
    }

    // \u8fd9\u6b21\u4efb\u52a1\u7528\u5de5\u5177\u8bfb\u8fc7\u901a\u77e5:\u548c\u8bfb\u8fc7\u7f51\u9875\u4e00\u6837,\u4e0d\u81ea\u52a8\u4ece\u7528\u6237\u8fd9\u6b21\u8bf4\u7684\u8bdd\u91cc\u63d0\u53d6\u8bb0\u5fc6
    @Test fun aRunThatReadNotificationsIsNotMinedForMemory() {
        val model = TextModel(extractJson)
        val read = com.orbit.assistant.core.run.record.RunEvent.Activity(0, 1, "observe", com.orbit.assistant.core.general.NOTICES_READ)
        runBlocking {
            RunLearning(MemorySwitches(), memoryStore(), MapSkills(), catalog, MemoryExtractor(model), null, { "d" })
                .learn(aftermath(listOf("\u597d,\u5c31\u6309\u4ed6\u8bf4\u7684,\u4ee5\u540e\u90fd\u4e0d\u8981\u9999\u83dc")).copy(events = { listOf(read) }))
        }
        assertTrue(model.requests.isEmpty())
        // \u522b\u7684\u53ea\u8bfb\u5de5\u5177\u4e0d\u53d7\u5f71\u54cd
        val other = com.orbit.assistant.core.run.record.RunEvent.Activity(0, 1, "observe", "history_read")
        runBlocking {
            RunLearning(MemorySwitches(), memoryStore(), MapSkills(), catalog, MemoryExtractor(model), null, { "d" })
                .learn(aftermath(listOf("\u70b9\u5916\u5356,\u4ee5\u540e\u90fd\u4e0d\u8981\u9999\u83dc")).copy(events = { listOf(other) }))
        }
        assertEquals(1, model.requests.size)
    }

    // \u8fd9\u6b21\u4efb\u52a1\u5f00\u5de5\u65f6\u5c31\u5e26\u7740\u4ece\u901a\u77e5\u91cc\u5f97\u6765\u7684\u90a3\u4e00\u6bb5:\u7528\u6237\u8fd9\u6b21\u8bf4\u7684\u8bdd\u591a\u534a\u662f\u5728\u56de\u5e94\u91cc\u9762\u522b\u4eba\u5199\u7684\u4e8b,\u4e0d\u81ea\u52a8\u63d0\u53d6\u8bb0\u5fc6\u3002
    // \u4ece\u771f\u7684\u8dd1\u4e00\u904d\u4efb\u52a1\u5f00\u59cb:AgentLoop \u5e26\u7740\u90a3\u4e00\u6bb5\u8dd1\u5b8c,\u8fd0\u884c\u8bb0\u5f55\u91cc\u6709\u90a3\u4e00\u7b14,\u4efb\u52a1\u7ed3\u675f\u540e\u7684\u5b66\u4e60\u636e\u6b64\u4e0d\u63d0\u53d6
    @Test fun aRunGivenNotificationContextIsNotMinedForMemory() = runBlocking {
        fun run(observed: String?): Int {
            val store = memoryStore()
            val utterances = com.orbit.assistant.core.learn.memory.UserUtterances()
            val events = mutableListOf<com.orbit.assistant.core.run.record.RunEvent>()
            val screen = java.lang.reflect.Proxy.newProxyInstance(
                com.orbit.assistant.core.screen.uistate.ScreenPort::class.java.classLoader, arrayOf(com.orbit.assistant.core.screen.uistate.ScreenPort::class.java),
            ) { _, m, _ ->
                when {
                    m.name == "getAppAccess" -> com.orbit.assistant.core.device.access.AppAccessPolicy.ALLOW
                    m.returnType == Boolean::class.javaPrimitiveType -> false
                    else -> error("Unexpected screen access: ${m.name}")
                }
            } as com.orbit.assistant.core.screen.uistate.ScreenPort
            val dispatcher = com.orbit.assistant.core.assembly.toolDispatcher(screen, memory = store, utterances = utterances)
            val agent = com.orbit.assistant.core.agent.AgentLoop(TextModel("\u597d\u7684"), dispatcher, "base", memory = store, observed = observed,
                sink = object : com.orbit.assistant.core.run.record.RunSink { override fun event(e: com.orbit.assistant.core.run.record.RunEvent) { events += e } })
            val goal = "\u597d,\u5c31\u6309\u4ed6\u8bf4\u7684,\u4ee5\u540e\u90fd\u4e0d\u8981\u9999\u83dc"
            val end = runBlocking { agent.run(goal, emptyList()) }
            assertTrue(end is TaskState.Succeeded)
            assertEquals(observed != null, agent.carriedObserved)
            val extraction = TextModel(extractJson)
            // \u5bf9\u8bdd\u91cc\u6ca1\u6709\u901a\u77e5\u63d0\u9192(noticeTainted \u4e3a\u5047):\u53ea\u9760\u8fd0\u884c\u8bb0\u5f55\u91cc\u7684\u90a3\u4e00\u7b14
            val aftermath = RunAftermath("conv", "run", goal, end, utterances.all, emptyList(), emptyList(),
                dispatcher.definitions().map { it.name }.toSet(), dispatcher.index, events = { events })
            runBlocking { RunLearning(MemorySwitches(), store, MapSkills(), catalog, MemoryExtractor(extraction), null, { "id" }).learn(aftermath) }
            return extraction.requests.size
        }
        val observed = com.orbit.assistant.core.proactive.ObservedContext.render(listOf("\u7fa4\u91cc\u7684\u4eba\u70b9\u9910\u65f6\u8bf4\u4ee5\u540e\u90fd\u4e0d\u8981\u9999\u83dc"), emptyList(), emptyList(), emptyList())!!
        assertEquals(0, run(observed))
        // \u6ca1\u5e26\u90a3\u4e00\u6bb5\u7684\u540c\u4e00\u4e2a\u4efb\u52a1\u7167\u5e38\u63d0\u53d6
        assertEquals(1, run(null))
    }
}
