package com.orbit.assistant.settings

import com.orbit.assistant.core.model.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.crypto.KeyGenerator

class ReasoningSettingsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val caps = Capabilities(toolCalls = true, vision = true, contextTokens = 100_000, reasoning = true)
    private val setups = mutableListOf<ClientSetup>()
    private fun store() = ProviderStore(tmp.root, AesGcmKeyCipher { key }, modelFactory = { cfg, _, _, setup ->
        setups += setup
        object : ChatModel {
            override val name = cfg.model
            override val capabilities = cfg.capabilities
            override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply = error("not called")
        }
    })
    private fun connected(s: ProviderStore) = s.connect("Responses", ProviderConfig.Kind.OpenAiResponses, "https://example.test/v1", "k",
        listOf(ListedModel("m", reasoningEfforts = listOf("low", "medium", "high")), ListedModel("other", reasoningEfforts = emptyList())))

    @Test fun sameModelCanHaveDifferentEffortPerRoleAndSurvivesReload() {
        val s = store()
        val p = connected(s)
        ModelRole.entries.forEach { assertTrue(s.use(it, p.id, "m", caps)) }
        assertEquals(1, s.list().size)
        assertTrue(s.setReasoningEffort(ModelRole.Main, "high"))
        assertTrue(s.setReasoningEffort(ModelRole.Vision, "medium"))
        assertTrue(s.setReasoningEffort(ModelRole.Light, "low"))
        val reloaded = store()
        ModelRole.entries.forEach { reloaded.modelFor(it) }
        assertEquals(listOf("high", "medium", "low"), setups.map { it.reasoningEffort })
        assertEquals(listOf("low", "medium", "high"), reloaded.provider(p.id)!!.models!!.first().reasoningEfforts)
        assertEquals(emptyList<String>(), reloaded.provider(p.id)!!.models!![1].reasoningEfforts)
        assertTrue(reloaded.setReasoningEffort(ModelRole.Light, null))
        assertNull(store().roles.value.reasoningEffort(ModelRole.Light))
        assertEquals("high", store().roles.value.reasoningEffort(ModelRole.Main))
    }

    @Test fun followingMainInheritsEffortAndChangingModelClearsOnlyItsOwnChoice() {
        val s = store()
        val p = connected(s)
        s.use(ModelRole.Main, p.id, "m", caps)
        s.setReasoningEffort(ModelRole.Main, "high")
        assertFalse(s.setReasoningEffort(ModelRole.Light, "low"))
        s.modelFor(ModelRole.Light)
        assertEquals("high", setups.last().reasoningEffort)
        s.use(ModelRole.Light, p.id, "m", caps)
        s.setReasoningEffort(ModelRole.Light, "low")
        s.use(ModelRole.Main, p.id, "other", caps)
        assertNull(s.roles.value.reasoningEffort(ModelRole.Main))
        assertEquals("low", s.roles.value.reasoningEffort(ModelRole.Light))
        s.choose(ModelRole.Light, RoleChoice.SameAsMain)
        assertNull(s.roles.value.reasoningEffort(ModelRole.Light))
        assertFalse(s.roles.value.reasoningEfforts.containsKey(ModelRole.Light))
    }

    @Test fun unsupportedLevelsAreRejectedAndOldSettingsKeepServerDefault() {
        val s = store()
        val p = connected(s)
        s.use(ModelRole.Main, p.id, "m", caps)
        assertFalse(s.setReasoningEffort(ModelRole.Main, "max"))
        assertNull(store().roles.value.reasoningEffort(ModelRole.Main))
        val saved = Json.parseToJsonElement(tmp.root.resolve("providers.json").readText()).jsonObject
        assertFalse(saved["uses"]!!.jsonObject["Main"]!!.jsonObject.containsKey("reasoningEffort"))
        store().modelFor(ModelRole.Main)
        assertNull(setups.last().reasoningEffort)
        s.use(ModelRole.Main, p.id, "other", caps)
        assertFalse(s.setReasoningEffort(ModelRole.Main, "low"))
        assertTrue(s.setReasoningEffort(ModelRole.Main, null))
    }

    @Test fun providerReportedLevelsWorkForEveryProtocol() {
        val cfg = ProviderConfig("c", ProviderConfig.Kind.OpenAiCompat, "https://example.test", "m", caps)
        assertFalse(ReasoningOptions.of(cfg, null)!!.fromProvider)
        val chat = ListedModel(
            "m", endpoint = ModelEndpoint(ModelProtocol.ChatCompletions, "https://example.test"),
            reasoningEfforts = listOf("low", "high"),
        )
        listOf(ModelProtocol.ChatCompletions, ModelProtocol.Messages, ModelProtocol.GenerateContent, ModelProtocol.Responses)
            .forEach { protocol ->
                val listed = chat.copy(endpoint = ModelEndpoint(protocol, "https://example.test"))
                assertEquals(listOf("low", "high"), ReasoningOptions.of(cfg, listed)!!.levels)
                assertTrue(ReasoningOptions.of(cfg, listed)!!.fromProvider)
            }
    }

    @Test fun manualLevelsFollowTheProtocolAndNeedReasoningSupport() {
        val direct = ProviderConfig("c", ProviderConfig.Kind.OpenAiResponses, "https://example.test", "m", caps)
        assertFalse(ReasoningOptions.of(direct, null)!!.fromProvider)
        assertEquals(emptyList<String>(), ReasoningOptions.of(direct, ListedModel("m", reasoning = false))!!.levels)
        val xai = ProviderConfig("x", ProviderConfig.Kind.Xai, "https://example.test", "m", caps)
        assertFalse(ReasoningOptions.of(xai, null)!!.fromProvider)
        // \u8ba2\u9605\u767b\u5f55\u4e0d\u8ddf\u5217\u8868\u91cc\u5199\u7684\u522b\u7684\u534f\u8bae\u8d70,\u6863\u4f4d\u4e5f\u6309\u5b83\u5b9e\u9645\u8d70\u7684 Responses \u7ed9(\u548c\u5efa\u6a21\u578b\u540c\u4e00\u4e2a\u5224\u65ad)
        val viaMessages = ListedModel("m", endpoint = ModelEndpoint(ModelProtocol.Messages, "https://example.test"))
        assertFalse(ReasoningOptions.of(xai, viaMessages)!!.fromProvider)
        assertEquals(ProviderConfig.Kind.Xai, ProviderStore.adapterFor(xai, viaMessages.endpoint).first)
        // \u5217\u8868\u8fd8\u6ca1\u52a0\u8f7d\u3001\u6216\u53ea\u8bf4\u4e86\u80fd\u601d\u8003\u6ca1\u7ed9\u6863\u4f4d:OpenAI \u517c\u5bb9\u63a5\u53e3\u7ed9\u901a\u7528\u6863\u4f4d\u5e76\u6807\u6765\u6e90\u4e0d\u662f\u670d\u52a1\u5546,
        // Anthropic / Gemini \u4ecd\u4e0d\u731c(\u5404\u6a21\u578b\u5199\u6cd5\u4e0d\u4e00\u6837,\u731c\u9519\u4e86\u6bcf\u6b21\u90fd\u88ab\u62d2)
        val thinking = ListedModel("m", reasoning = true)
        val generic = listOf("none", "minimal", "low", "medium", "high", "xhigh", "max")
        for (kind in listOf(ProviderConfig.Kind.Anthropic, ProviderConfig.Kind.Gemini)) {
            assertNull(ReasoningOptions.of(direct.copy(kind = kind), null))
            assertNull(ReasoningOptions.of(direct.copy(kind = kind), thinking))
        }
        val compat = direct.copy(kind = ProviderConfig.Kind.OpenAiCompat)
        assertEquals(generic, ReasoningOptions.of(compat, null)!!.levels)
        assertFalse(ReasoningOptions.of(compat, null)!!.fromProvider)
        assertEquals(generic, ReasoningOptions.of(compat, thinking)!!.levels)
        assertFalse(ReasoningOptions.of(compat, thinking)!!.fromProvider)
    }

    // \u9884\u8bbe\u91cc\u5b98\u65b9\u6587\u6863\u5199\u660e\u6863\u4f4d\u7684\u517c\u5bb9\u670d\u52a1\u5546(DeepSeek)\u6309\u9884\u8bbe\u7ed9;\u5217\u8868\u5199\u660e\u8fc7\u7684\u4ecd\u4ee5\u5217\u8868\u4e3a\u51c6,\u81ea\u5b9a\u4e49\u5730\u5740\u7167\u65e7\u4e0d\u731c
    @Test fun presetLevelsFillInWhenTheListingDeclaresNone() {
        val s = store()
        val p = s.connect("DeepSeek", ProviderConfig.Kind.OpenAiCompat, "https://api.deepseek.com", "k", listOf(ListedModel("deepseek-flash")))
        s.use(ModelRole.Main, p.id, "deepseek-flash", caps)
        val options = ReasoningOptions.of(s.configFor(ModelRole.Main)!!, p.models!!.first())!!
        assertEquals(listOf("none", "low", "high", "max"), options.levels)
        assertFalse(options.fromProvider)
        // \u6863\u4f4d\u8fdb\u5f97\u4e86 setReasoningEffort \u7684\u6821\u9a8c,\u4e5f\u5230\u5f97\u4e86\u8bf7\u6c42
        assertTrue(s.setReasoningEffort(ModelRole.Main, "none"))
        s.modelFor(ModelRole.Main)
        assertEquals("none", setups.last().reasoningEffort)
        // \u5217\u8868\u5199\u660e\u6863\u4f4d\u7684\u4ee5\u5217\u8868\u4e3a\u51c6
        val declared = ProviderConfig("c2", ProviderConfig.Kind.OpenAiCompat, "https://agg.example/v1", "m2", caps)
        val listed = ReasoningOptions.of(declared, ListedModel("m2", reasoningEfforts = listOf("low")))!!
        assertEquals(listOf("low"), listed.levels)
        assertTrue(listed.fromProvider)
        // \u5bf9\u4e0d\u4e0a\u9884\u8bbe\u7684\u5730\u5740(\u7b2c\u4e09\u65b9\u7f51\u5173):\u7ed9\u901a\u7528\u6863\u4f4d,\u5165\u53e3\u4e0d\u518d\u6574\u884c\u6d88\u5931
        val custom = ProviderConfig("c3", ProviderConfig.Kind.OpenAiCompat, "https://custom.example/v1", "m3", caps)
        assertFalse(ReasoningOptions.of(custom, ListedModel("m3"))!!.fromProvider)
    }

    // DeepSeek \u5217\u8868\u53ea\u5199\u5f00\u7740\u601d\u8003\u7684\u5f3a\u5ea6(low / high / max),\u5b98\u65b9\u6587\u6863\u53e6\u5199 none \u5173\u6389\u601d\u8003:\u8bfb\u5230\u5217\u8868\u540e\u7167\u6837\u5173\u5f97\u6389(#563)
    @Test fun listedLevelsKeepTheDocumentedOffSwitch() {
        val deepSeek = ListedModel("deepseek-flash", reasoningEfforts = listOf("low", "high", "max"))
        val official = ProviderConfig("d1", ProviderConfig.Kind.OpenAiCompat, "https://api.deepseek.com", "deepseek-flash", caps)
        val options = ReasoningOptions.of(official, deepSeek)!!
        assertEquals(listOf("none", "low", "high", "max"), options.levels)
        assertTrue(options.fromProvider)
        // \u5730\u5740\u5199\u6210 /v1\u3001\u5bf9\u4e0d\u4e0a\u9884\u8bbe\u65f6,\u4ee5\u524d\u6574\u884c\u6ca1\u6709,\u73b0\u5728\u7167\u5217\u8868\u7ed9
        val v1 = official.copy(baseUrl = "https://api.deepseek.com/v1")
        assertEquals(listOf("low", "high", "max"), ReasoningOptions.of(v1, deepSeek)!!.levels)
        // \u5217\u8868\u5df2\u6709 none\u3001\u6216\u8fd9\u5bb6\u6587\u6863\u6ca1\u5199 none\u3001\u6216\u5217\u8868\u8bf4\u6ca1\u6709\u6863\u4f4d:\u90fd\u4e0d\u8865
        assertEquals(listOf("none", "high"), ReasoningOptions.of(official, ListedModel("m", reasoningEfforts = listOf("none", "high")))!!.levels)
        val agg = ProviderConfig("d2", ProviderConfig.Kind.OpenAiCompat, "https://agg.example/v1", "m", caps)
        assertEquals(listOf("low"), ReasoningOptions.of(agg, ListedModel("m", reasoningEfforts = listOf("low")))!!.levels)
        assertEquals(emptyList<String>(), ReasoningOptions.of(official, ListedModel("m", reasoningEfforts = emptyList()))!!.levels)
        // \u5217\u8868\u8ba9\u8fd9\u4e2a\u6a21\u578b\u8d70\u522b\u7684\u534f\u8bae(\u8fd9\u91cc\u662f Messages)\u65f6,OpenAI \u517c\u5bb9\u6587\u6863\u91cc\u7684 none \u4e0d\u9002\u7528
        val viaMessages = deepSeek.copy(endpoint = ModelEndpoint(ModelProtocol.Messages, "https://api.deepseek.com/anthropic", null))
        assertEquals(listOf("low", "high", "max"), ReasoningOptions.of(official, viaMessages)!!.levels)
    }

    // Anthropic \u5217\u8868\u5199\u660e\u7684\u6863\u4f4d\u7167\u7ed9;\u53ea\u63a5\u53d7\u6309\u9884\u7b97\u601d\u8003\u7684\u6a21\u578b\u80fd\u601d\u8003\u4f46\u6ca1\u6709\u53ef\u9009\u6863\u4f4d,\u4e5f\u4e0d\u63a5\u53d7\u6863\u4f4d
    @Test fun anthropicOffersExactlyTheCatalogLevels() {
        val cfg = ProviderConfig("c", ProviderConfig.Kind.Anthropic, "https://api.anthropic.example", "m", caps)
        val adaptive = ListedModel("m", reasoning = true, reasoningEfforts = listOf("low", "medium", "high"),
            thinkingTypes = listOf("adaptive", "enabled"))
        assertEquals(listOf("low", "medium", "high"), ReasoningOptions.of(cfg, adaptive)!!.levels)
        // \u4e0d\u63a5\u53d7 disabled \u7684,\u5217\u8868\u5c31\u6ca1\u6709 none
        assertFalse("none" in ReasoningOptions.of(cfg, adaptive)!!.levels)
        val budgetOnly = ListedModel("m", reasoning = true, reasoningEfforts = emptyList(), thinkingTypes = listOf("enabled", "disabled"))
        assertEquals(emptyList<String>(), ReasoningOptions.of(cfg, budgetOnly)!!.levels)

        val s = store()
        val p = s.connect("A", ProviderConfig.Kind.Anthropic, "https://api.anthropic.example", "k", listOf(budgetOnly))
        s.use(ModelRole.Main, p.id, "m", caps)
        assertFalse(s.setReasoningEffort(ModelRole.Main, "high"))
        assertFalse(s.setReasoningEffort(ModelRole.Main, "none"))
    }

    // \u5217\u8868\u5199\u660e\u7684\u601d\u8003\u65b9\u5f0f\u968f\u5217\u8868\u5b58\u4e0b,\u5efa\u6a21\u578b\u65f6\u4ea4\u7ed9\u9002\u914d\u5668;\u65e7\u7248\u672c\u5b58\u7684\u5217\u8868\u6ca1\u6709\u8fd9\u4e00\u9879,\u4e0d\u7ed9\u6863\u4f4d\u3001\u4e0d\u51fa\u9519
    @Test fun thinkingTypesSurviveReloadAndOldListsGetNoOptions() {
        val s = store()
        val listed = ListedModel("m", reasoning = true, reasoningEfforts = listOf("none", "high"), thinkingTypes = listOf("adaptive", "disabled"))
        val p = s.connect("A", ProviderConfig.Kind.Anthropic, "https://api.anthropic.example", "k", listOf(listed))
        s.use(ModelRole.Main, p.id, "m", caps)
        assertTrue(s.setReasoningEffort(ModelRole.Main, "high"))
        val reloaded = store()
        assertEquals(listed, reloaded.provider(p.id)!!.models!!.single())
        reloaded.modelFor(ModelRole.Main)
        assertEquals(listOf("adaptive", "disabled"), setups.last().thinkingTypes)
        assertEquals("high", setups.last().reasoningEffort)

        // \u53bb\u6389\u65b0\u5b57\u6bb5,\u6a21\u62df\u65e7\u7248\u672c\u5b58\u4e0b\u7684\u5217\u8868
        val file = tmp.root.resolve("providers.json")
        file.writeText(file.readText().replace(Regex(""","reasoningEfforts":\[[^]]*]"""), "")
            .replace(Regex(""","thinkingTypes":\[[^]]*]"""), ""))
        val old = store()
        val oldListed = old.provider(p.id)!!.models!!.single()
        assertNull(oldListed.reasoningEfforts)
        assertNull(oldListed.thinkingTypes)
        assertNull(ReasoningOptions.of(old.configFor(ModelRole.Main)!!, oldListed))
    }

    @Test fun metadataRefreshDropsAnUnavailableChoiceAndUsesServerDefault() {
        val s = store()
        val p = connected(s)
        s.use(ModelRole.Main, p.id, "m", caps)
        s.setReasoningEffort(ModelRole.Main, "high")
        s.connect("Responses", ProviderConfig.Kind.OpenAiResponses, "https://example.test/v1", "k",
            listOf(ListedModel("m", reasoning = false)))
        val reloaded = store()
        assertNull(reloaded.roles.value.reasoningEffort(ModelRole.Main))
        assertFalse(reloaded.setReasoningEffort(ModelRole.Main, "high"))
        assertTrue(reloaded.setReasoningEffort(ModelRole.Main, null))
        reloaded.modelFor(ModelRole.Main)
        assertNull(setups.last().reasoningEffort)
    }

    @Test fun chatGptCatalogCannotIntroduceUltraAndAnOldUltraChoiceFallsBackToDefault() {
        val s = store()
        val p = s.connect("ChatGPT", ProviderConfig.Kind.ChatGpt, "https://example.test/v1", "k",
            listOf(ListedModel("m", reasoningEfforts = listOf("low", "ultra", "max"))))
        s.use(ModelRole.Main, p.id, "m", caps)
        val listed = s.provider(p.id)!!.models!!.single()
        assertEquals(listOf("low", "max"), ReasoningOptions.of(s.configFor(ModelRole.Main)!!, listed)!!.levels)
        assertFalse(s.setReasoningEffort(ModelRole.Main, "ultra"))
        assertTrue(s.setReasoningEffort(ModelRole.Main, "low"))
        // \u6a21\u62df\u65e7\u7248\u672c\u5df2\u7ecf\u843d\u76d8\u7684 ultra:\u8bfb\u5165\u65f6\u6e05\u6389,\u4e0d\u80fd\u7ee7\u7eed\u53d1\u51fa\u53bb\u8ba9\u6bcf\u6b21\u8c03\u7528\u90fd HTTP 400\u3002
        val file = tmp.root.resolve("providers.json")
        file.writeText(file.readText().replace("\"reasoningEffort\":\"low\"", "\"reasoningEffort\":\"ultra\""))
        val reloaded = store()
        assertNull(reloaded.roles.value.reasoningEffort(ModelRole.Main))
        reloaded.modelFor(ModelRole.Main)
        assertNull(setups.last().reasoningEffort)
    }

    @Test fun savedRoleEffortReachesRealResponsesAdapter() = runTest {
        MockWebServer().use { server ->
            server.start()
            val s = ProviderStore(tmp.root, AesGcmKeyCipher { key })
            val p = s.connect("Responses", ProviderConfig.Kind.OpenAiResponses, server.url("/v1").toString(), "k",
                listOf(ListedModel("m", reasoningEfforts = listOf("high"))))
            s.use(ModelRole.Main, p.id, "m", caps)
            s.setReasoningEffort(ModelRole.Main, "high")
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody("data: {\"type\":\"response.completed\",\"response\":{\"status\":\"completed\",\"output\":[]}}\n\n"))
            s.modelFor(ModelRole.Main)!!.complete("", emptyList(), emptyList())
            val body = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
            assertEquals("high", body["reasoning"]!!.jsonObject["effort"]!!.jsonPrimitive.content)
        }
    }

    @Test fun savedRoleEffortReachesEveryAdapter() = runTest {
        MockWebServer().use { server ->
            server.start()
            val base = server.url("/").toString().trimEnd('/')
            for (protocol in listOf(ModelProtocol.ChatCompletions, ModelProtocol.Messages, ModelProtocol.GenerateContent)) {
                val s = ProviderStore(tmp.newFolder("p-${protocol.wire}"), AesGcmKeyCipher { key })
                val p = s.connect("P", ProviderConfig.Kind.of(protocol), base, "k",
                    listOf(ListedModel("m", endpoint = ModelEndpoint(protocol, base), reasoningEfforts = listOf("high"))))
                s.use(ModelRole.Main, p.id, "m", caps)
                assertTrue(s.setReasoningEffort(ModelRole.Main, "high"))
                val reply = when (protocol) {
                    ModelProtocol.ChatCompletions -> """{"choices":[{"finish_reason":"stop","message":{"content":"ok"}}]}"""
                    ModelProtocol.Messages -> """{"content":[],"stop_reason":"end_turn"}"""
                    else -> """{"candidates":[{"content":{"parts":[]},"finishReason":"STOP"}]}"""
                }
                server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(reply))
                s.modelFor(ModelRole.Main)!!.complete("", emptyList(), emptyList())
                val body = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
                val sent = when (protocol) {
                    ModelProtocol.ChatCompletions -> body["reasoning_effort"]
                    ModelProtocol.Messages -> body["output_config"]!!.jsonObject["effort"]
                    else -> body["generationConfig"]!!.jsonObject["thinkingConfig"]!!.jsonObject["thinkingLevel"]
                }
                assertEquals("high", sent!!.jsonPrimitive.content.lowercase())
            }
        }
    }
}
