package com.orbit.assistant.settings

import com.orbit.assistant.core.agent.GroupPool
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.GroupMember
import com.orbit.assistant.core.model.ListedModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.ModelGroup
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.model.ModelSession
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.model.Usage
import com.orbit.assistant.core.model.usage.UsagePurpose
import com.orbit.assistant.core.model.usage.UsageSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.crypto.KeyGenerator

/**
 * \u6a21\u578b\u7ec4\u7684\u5168\u94fe\u8def\u9a8c\u6536\uff08\u4e0d\u4f9d\u8d56\u8bbe\u5907\uff09:ProviderStore \u5efa\u4e24\u4e2a\u670d\u52a1\u5546\u548c\u7ec4 → \u4e3b\u6210\u5458\u9274\u6743\u5931\u8d25 → \u7b2c\u4e8c\u6210\u5458\u63a5\u7ba1 →
 * \u7528\u91cf\u6309\u6210\u5458\u8bb0 → \u574f\u6210\u5458\u8fdb\u5165\u51b7\u5374 → \u540c\u4e00\u5bf9\u8bdd\u7ee7\u7eed\u7528\u63a5\u7ba1\u540e\u7684\u6210\u5458\u3002
 * \u771f\u673a\u4e0a\u7684\u540c\u6837\u6d41\u7a0b\u4ecd\u8981\u8dd1\u4e00\u6b21\uff08\u89c1 MODEL-GROUP-PLAN.md §18\uff09\u3002
 */
class ModelGroupAcceptanceTest {
    @get:Rule val tmp = TemporaryFolder()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private val seen = mutableListOf<Pair<UsageSource, Usage?>>()
    private val calls = mutableMapOf<String, Int>()

    private fun store() = ProviderStore(tmp.root, AesGcmKeyCipher { key }, usage = { src, u -> seen += src to u }, userAgent = "Orbit/test") { cfg, _, _, _ ->
        ScriptedModel(cfg.model, cfg.capabilities) {
            val n = (calls[cfg.model] ?: 0) + 1
            calls[cfg.model] = n
            if (cfg.model == "m1") throw ModelError.Auth()
            ModelReply(listOf(Part.Text("from $n")), StopReason.EndTurn, Usage(10, 5))
        }
    }

    private fun caps() = Capabilities(toolCalls = true, vision = false, contextTokens = 100_000, reasoning = false)

    private fun ProviderStore.twoProviderGroup(): Pair<Provider, Provider> {
        val a = connect("A", ProviderConfig.Kind.OpenAiCompat, "https://a.test/v1", "ka", listOf(ListedModel("m1")))
        val b = connect("B", ProviderConfig.Kind.OpenAiCompat, "https://b.test/v1", "kb", listOf(ListedModel("m2")))
        val a1 = ensureConfig(a.id, "m1", caps())!!
        val b1 = ensureConfig(b.id, "m2", caps())!!
        assertTrue(saveGroup(ModelGroup("g", "\u4e3b\u529b\u515c\u5e95", members = listOf(GroupMember(a1, 0), GroupMember(b1, 1)))))
        assertTrue(choose(ModelRole.Main, RoleChoice.Group("g")))
        return a to b
    }

    @Test
    fun failedPrimaryFailsOverThenSticksAndCoolsDown() = runTest {
        val s = store()
        val (a, b) = s.twoProviderGroup()

        val pool = s.modelFor(ModelRole.Main, ModelSession.of("conv")) as GroupPool
        val first = pool.complete("s", listOf(userMessage("hi")), emptyList())
        assertEquals(listOf(Part.Text("from 1")), first.parts)

        // m1 \u629b\u9274\u6743\u9519\u8bef\u4e5f\u88ab\u8bb0\u4e86\u4e00\u7b14(\u53ea\u6709\u6b21\u6570),m2 \u6b63\u5e38\u8bb0 token
        assertEquals(
            listOf(
                UsageSource(a.id, "A", "m1", UsagePurpose.Main) to null,
                UsageSource(b.id, "B", "m2", UsagePurpose.Main) to Usage(10, 5),
            ),
            seen,
        )
        assertEquals(1, calls["m1"])
        assertEquals(1, calls["m2"])

        // \u540c\u4e00\u4e2a\u6c60\u518d\u6765\u4e00\u6b21:m1 \u5728\u51b7\u5374,\u76f4\u63a5\u8d70 m2;\u7c98\u6027\u4e5f\u4f1a\u628a m2 \u653e\u5728\u6700\u524d
        val second = pool.complete("s", listOf(userMessage("again")), emptyList())
        assertEquals(listOf(Part.Text("from 2")), second.parts)
        assertEquals(1, calls["m1"])
        assertEquals(2, calls["m2"])

        // \u65b0\u4efb\u52a1(\u65b0\u6c60)\u540c\u4e00\u5bf9\u8bdd\u4e5f\u8df3\u8fc7\u51b7\u5374\u4e2d\u7684 m1
        val fresh = s.modelFor(ModelRole.Main, ModelSession.of("conv")) as GroupPool
        fresh.complete("s", listOf(userMessage("third")), emptyList())
        assertEquals(1, calls["m1"])
        assertEquals(3, calls["m2"])
        assertEquals("B · m2", fresh.ordered(com.orbit.assistant.core.model.ModelNeed()).first().label)
    }

    private class ScriptedModel(
        override val name: String,
        override val capabilities: Capabilities,
        private val reply: () -> ModelReply,
    ) : ChatModel {
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply = reply()
    }
}

/** \u6d4b\u8bd5\u91cc\u7684\u7528\u6237\u6d88\u606f\u77ed\u5199\u6cd5;Author \u5fc5\u987b\u5199\u660e,\u8fd9\u91cc\u7edf\u4e00\u7528 User\u3002 */
private fun userMessage(text: String): Message =
    Message(com.orbit.assistant.core.model.Role.User, listOf(Part.Text(text)), com.orbit.assistant.core.model.Author.User)
