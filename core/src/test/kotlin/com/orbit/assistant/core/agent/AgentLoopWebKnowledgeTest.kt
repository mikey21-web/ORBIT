package com.orbit.assistant.core.agent

import com.orbit.assistant.core.learn.knowledge.ChannelFacts
import com.orbit.assistant.core.learn.knowledge.KnowledgeStore
import com.orbit.assistant.core.learn.knowledge.entry
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.cap.web.FakeWebPort
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.assembly.toolDispatcher

class AgentLoopWebKnowledgeTest {
    private var n = 0
    private fun call(name: String, args: String = "{}") = Part.ToolCall("w${++n}", name, args)
    private fun reply(vararg c: Part.ToolCall) = ModelReply(c.toList(), StopReason.ToolUse, null)
    private fun go(url: String) = reply(call("web_navigate", """{"url":"$url"}"""))
    private val observe get() = reply(call("phone_observe"))
    private val finish get() = com.orbit.assistant.core.testing.answerReply("ok")

    private fun List<Message>.userTexts() = filter { it.role == Role.User }.map { it.plainText() }
    private fun List<Message>.refs() = contextBodies(ContextKind.AppKnowledge, ContextKind.SiteKnowledge)

    private val shop = entry("shop", "\u597d\u5e97", domains = listOf("shop.example.com"))
    private val news = entry("news", "\u65b0\u95fb", domains = listOf("news.example.org"))

    private suspend fun run(task: String, store: KnowledgeStore, vararg script: ModelReply, web: FakeWebPort? = FakeWebPort(),
                            facts: (suspend () -> ChannelFacts)? = null): FakeModel {
        val m = FakeModel(*script)
        AgentLoop(m, toolDispatcher(FakeScreen(), web = web), "BASE", knowledge = store, channelFacts = facts).run(task)
        return m
    }

    @Test fun domainKnowledgeInjectedOnFirstVisit() = runTest {
        val m = run("\u770b\u770b", KnowledgeStore(listOf(shop)), go("https://shop.example.com/a"), observe, finish)
        assertTrue(m.requests[0].refs().isEmpty())
        // \u6253\u5f00\u7f51\u9875\u7684\u7ed3\u679c\u5c31\u5e26\u7ad9\u70b9,\u7d27\u63a5\u7740\u6ce8\u5165;\u4e4b\u540e observe \u540c\u4e00\u7ad9\u70b9\u4e0d\u518d\u91cd\u590d
        assertEquals(1, m.requests[1].refs().size)
        assertEquals(1, m.requests[2].refs().size)
        assertTrue(m.requests[2].refs()[0].contains("\u6b63\u6587shop"))
    }

    @Test fun injectedFromNavigateAndReadPageResults() = runTest {
        // \u6253\u5f00\u7f51\u9875\u7684\u7ed3\u679c\u91cc\u5c31\u6709\u7ad9\u70b9:\u4e0d\u7528\u7b49 observe
        val nav = run("\u770b\u770b", KnowledgeStore(listOf(shop)), go("https://shop.example.com/a"), finish)
        assertEquals(1, nav.requests[1].refs().size)
        // \u8bfb\u9875\u7684\u7ed3\u679c\u5e26 url:\u5207\u4e86\u6807\u7b7e\u4e4b\u540e\u8bfb\u9875\u4e5f\u80fd\u8ba4\u51fa\u65b0\u7ad9\u70b9
        val web = FakeWebPort().apply { page = page.copy(url = "https://news.example.org/today") }
        val read = run("\u770b\u770b", KnowledgeStore(listOf(shop, news)), go("https://shop.example.com/a"), reply(call("web_read_page")), finish, web = web)
        assertTrue(read.requests[2].refs().any { "\u6b63\u6587news" in it })
    }

    @Test fun sameSiteNotInjectedTwice() = runTest {
        val web = FakeWebPort()
        val m = run("\u770b\u770b", KnowledgeStore(listOf(shop)), go("https://shop.example.com/a"), observe,
            go("https://m.shop.example.com/b"), observe, finish, web = web)
        assertEquals(1, m.requests.last().refs().size)
    }

    @Test fun sharesQuotaWithPackages() = runTest {
        // \u4efb\u52a1\u6587\u5b57\u547d\u4e2d\u4e24\u4efd(\u624b\u673a),\u7f51\u9875\u4e0a\u518d\u6765\u4e24\u4e2a\u7ad9\u70b9:\u6bcf\u4efb\u52a1\u81f3\u591a 3 \u4efd
        val a = entry("a", "\u7532App", packages = listOf("com.a")); val b = entry("b", "\u4e59App", packages = listOf("com.b"))
        val m = run("\u7528\u7532App\u548c\u4e59App", KnowledgeStore(listOf(a, b, shop, news)),
            go("https://shop.example.com/"), observe, go("https://news.example.org/"), observe, finish)
        val refs = m.requests.last().refs()
        assertEquals(3, refs.size)
        assertFalse(refs.any { "\u6b63\u6587news" in it })
    }

    @Test fun channelLineBeforeTask() = runTest {
        val xhs = entry("xhs", "\u5c0f\u7ea2\u4e66", listOf("com.xingin.xhs"), listOf("xiaohongshu.com"))
        val m = run("\u641c\u5c0f\u7ea2\u4e66\u4e0a\u7684\u9732\u8425\u653b\u7565", KnowledgeStore(listOf(xhs)), finish,
            facts = { ChannelFacts(setOf("com.xingin.xhs"), emptySet(), true) })
        val texts = m.requests[0].userTexts()
        val line = texts.single { it.startsWith("Available channels: ") }
        assertEquals("Available channels: \u5c0f\u7ea2\u4e66 — app: installed (com.xingin.xhs); web: xiaohongshu.com", line)
        // \u6e20\u9053\u884c\u5728\u7b2c\u4e00\u6b21\u8c03\u7528\u6a21\u578b\u65f6\u5c31\u5728,\u4e14\u6392\u5728\u53c2\u8003\u8d44\u6599\u524d\u9762
        val kinds = m.requests[0].map { ContextBuilder.kindOf(it) }
        assertTrue(kinds.indexOf(ContextKind.Channel) in 0 until kinds.indexOf(ContextKind.AppKnowledge))
        val none = run("\u641c\u5c0f\u7ea2\u4e66\u4e0a\u7684\u9732\u8425\u653b\u7565", KnowledgeStore(listOf(xhs)), finish)
        assertTrue(none.requests[0].userTexts().none { it.startsWith("Available channels: ") })
    }

    @Test fun webPromptOnlyWhenWebAvailable() = runTest {
        val groups = { offered: Set<String> -> com.orbit.assistant.core.capability.PromptEnv(offered, false).gate(SystemPrompt.read("groups")) }
        val phone = SystemPrompt.read("phone").lines().filterNot { "<!-- needs: phone_open_link -->" in it || "<!-- needs: phone_find_visually -->" in it || "<!-- needs: phone_sms_login -->" in it }.joinToString("\n")
        val web = SystemPrompt.read("web").lines().filterNot { "<!-- needs: share_file -->" in it || "<!-- needs: web_run_site_command -->" in it }.joinToString("\n")
        // \u4e24\u7ec4\u90fd\u6536\u7740:\u53ea\u6709\u5165\u53e3\u4e00\u6bb5\u548c\u9009\u6e20\u9053\u4e00\u6bb5
        val collapsed = run("t", KnowledgeStore(emptyList()), finish)
        val entries = groups(setOf("phone_launch_app", "phone_set_alarm", "web_read_page", "web_navigate"))
        assertEquals("BASE\n\n$entries\n\n" + SystemPrompt.read("channels"), collapsed.system)
        // \u6253\u5f00\u7f51\u9875\u3001\u518d\u6253\u5f00 App:\u4e24\u7ec4\u90fd\u5c55\u5f00,\u6bb5\u843d\u6309\u56fa\u5b9a\u7684\u5148\u540e
        val withWeb = run("t", KnowledgeStore(emptyList()), go("https://shop.example.com/a"), reply(call("phone_launch_app", """{"package":"com.x"}""")), finish)
        assertEquals("BASE\n\n$entries\n\n" + SystemPrompt.read("channels") + "\n\n" + SystemPrompt.read("handover") + "\n\n" + phone + "\n\n" + web, withWeb.system)
        val phoneOnly = run("t", KnowledgeStore(emptyList()), reply(call("phone_launch_app", """{"package":"com.x"}""")), finish, web = null)
        assertEquals("BASE\n\n" + groups(setOf("phone_launch_app", "phone_set_alarm")) + "\n\n" + SystemPrompt.read("handover") + "\n\n" + phone, phoneOnly.system)
    }
}
