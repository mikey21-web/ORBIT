package com.orbit.assistant.settings

import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ListedModel
import com.orbit.assistant.core.model.ModelEndpoint
import com.orbit.assistant.core.model.ModelProtocol
import com.orbit.assistant.core.model.PromptCaching
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelOptionsTest {
    private val base = Capabilities(toolCalls = true, vision = false, contextTokens = 64_000, reasoning = false, promptCaching = PromptCaching.Explicit)

    @Test fun unknownCapabilitiesKeepPresetValues() {
        val o = ModelOptions.merge(listOf(ListedModel("m")), base).single()
        assertEquals(base, o.capabilities)
        assertFalse(o.toolCallsKnown)
        assertFalse(o.visionKnown)
        assertFalse(o.contextKnown)
    }

    @Test fun knownCapabilitiesOverridePresetButKeepCaching() {
        val o = ModelOptions.merge(listOf(ListedModel("m", toolCalls = false, vision = true, contextTokens = 1_000_000, reasoning = true)), base).single()
        assertEquals(Capabilities(false, true, 1_000_000, true, promptCaching = PromptCaching.Explicit), o.capabilities)
        assertTrue(o.toolCallsKnown && o.visionKnown && o.contextKnown)
        assertFalse(o.canBeMain)
    }

    @Test fun userSaidVisionWinsOverListingAndPreset() {
        assertTrue("\u6ca1\u5199 + \u7528\u6237\u8bf4\u80fd\u770b", ModelOptions.seesImages(stored = false, userSaid = true, usedForVision = false))
        assertTrue("\u770b\u56fe\u4e5f\u7528\u5b83", ModelOptions.seesImages(stored = false, userSaid = null, usedForVision = true))
        assertFalse("\u7528\u6237\u8bf4\u4e0d\u80fd\u770b", ModelOptions.seesImages(stored = true, userSaid = false, usedForVision = true))
        assertFalse("\u5217\u8868\u8bf4\u4e0d\u80fd\u770b,\u7528\u6237\u6ca1\u6539", ModelOptions.seesImages(stored = false, userSaid = null, usedForVision = false))
        val p = Provider("p", "P", ProviderConfig.Kind.OpenAiCompat, "https://relay.test/v1",
            models = listOf(ListedModel("a"), ListedModel("b", vision = false)), visionOverrides = mapOf("a" to true))
        val (a, b) = ModelOptions.ofProvider(p, emptyList())
        assertTrue(a.canSee)
        assertEquals(true, a.visionByUser)
        assertFalse(b.canSee)
        assertEquals(null, b.visionByUser)
    }

    @Test fun toolCapableFirstAndDefaultMainPrefersConfirmed() {
        val listed = listOf(ListedModel("embed", toolCalls = false), ListedModel("guess"), ListedModel("sure", toolCalls = true))
        val options = ModelOptions.merge(listed, base)
        assertEquals(listOf("guess", "sure", "embed"), options.map { it.id })
        assertEquals("sure", ModelOptions.defaultMain(options))
        assertEquals("guess", ModelOptions.defaultMain(ModelOptions.merge(listOf(ListedModel("guess")), base)))
        assertEquals(null, ModelOptions.defaultMain(ModelOptions.merge(listOf(ListedModel("embed", toolCalls = false)), base)))
    }

    /** \u5148\u81ea\u5bb6\u7684(\u9884\u8bbe\u7684\u6a21\u578b\u8bcd),\u518d\u63a5\u53e3\u660e\u8bf4\u80fd\u8c03\u7528\u5de5\u5177\u7684,\u5176\u4f59\u7167\u5217\u8868\u987a\u5e8f;\u660e\u8bf4\u4e0d\u4f1a\u8c03\u7528\u5de5\u5177\u7684\u3001\u50cf\u5411\u91cf / \u8bed\u97f3 / \u753b\u56fe\u7684\u4e0d\u8bd5\u3002 */
    @Test fun candidatesPreferTheProvidersOwnFamily() {
        val listed = listOf(
            ListedModel("antdigital/Ling-3.1-flash", toolCalls = true),
            ListedModel("text-embedding-v4"),
            ListedModel("gte-rerank-v2"),
            ListedModel("qwen3-tts-flash"),
            ListedModel("wanx-image", chat = false),
            ListedModel("qwen-max"),
            ListedModel("qwen-plus", toolCalls = true),
            ListedModel("Other/Chat", displayName = "Qwen inside"),
            ListedModel("qwen-coder", toolCalls = false),
            ListedModel("moonshot-v1"),
        )
        val options = ModelOptions.merge(listed, base)
        val qwen = ProviderPresets.all.single { it.label == "\u901a\u4e49\u5343\u95ee" }.familyTokens
        assertEquals(listOf("qwen"), qwen)
        assertEquals(
            listOf("qwen-plus", "qwen-max", "Other/Chat", "antdigital/Ling-3.1-flash", "moonshot-v1"),
            ModelOptions.candidates(options, qwen),
        )
        assertEquals("qwen-plus", ModelOptions.defaultMain(options, qwen))
        // \u8ba4\u4e0d\u51fa\u662f\u54ea\u5bb6:\u63a5\u53e3\u660e\u8bf4\u80fd\u8c03\u7528\u5de5\u5177\u7684\u5728\u524d,\u5176\u4f59\u7167\u5217\u8868\u987a\u5e8f
        assertEquals(listOf("antdigital/Ling-3.1-flash", "qwen-plus", "qwen-max", "Other/Chat", "moonshot-v1"), ModelOptions.candidates(options))
        assertEquals(qwen, ModelOptions.familyOf("https://dashscope.aliyuncs.com/compatible-mode/v1/"))
        assertEquals(emptyList<String>(), ModelOptions.familyOf("https://openrouter.ai/api/v1"))
    }

    private fun ids(listed: List<ListedModel>, tokens: List<String>) = ModelOptions.candidates(ModelOptions.merge(listed, base), tokens)

    /** \u81ea\u5bb6\u7684\u6a21\u578b\u6309\u7248\u672c\u65b0\u7684\u5728\u524d,\u4e0d\u7ba1\u63a5\u53e3\u7ed9\u7684\u987a\u5e8f;\u540c\u7248\u672c\u7684\u7167\u5217\u8868\u987a\u5e8f,\u4e0d\u8bc4 flash\u3001pro\u3001lite \u54ea\u4e2a\u597d\u3002 */
    @Test fun ownModelsNewestVersionFirst() {
        assertEquals(
            listOf("x4", "x-3.1-pro", "x-3-flash", "x-3-pro", "x-2.5-flash", "x-2.0-flash-001"),
            ids(listOf("x-2.5-flash", "x-3-flash", "x-2.0-flash-001", "x-3.1-pro", "x4", "x-3-pro").map { ListedModel(it) }, listOf("x")),
        )
        // \u6a2a\u7ebf\u5206\u5f00\u7684\u5c0f\u7248\u672c\u3001\u5e26\u5b57\u6bcd\u7684\u7248\u672c\u53f7;b / k \u7ed3\u5c3e\u7684\u662f\u53c2\u6570\u91cf\u3001\u4e0a\u4e0b\u6587\u957f\u5ea6,\u4e0d\u7b97\u7248\u672c
        assertEquals(
            listOf("claude-haiku-4-5-20251001", "claude-opus-4-1-20250805", "claude-3-5-haiku-20241022"),
            ids(listOf("claude-3-5-haiku-20241022", "claude-opus-4-1-20250805", "claude-haiku-4-5-20251001").map { ListedModel(it) }, listOf("claude")),
        )
        assertEquals(listOf("qwen3-max", "qwen2.5-72b-instruct"), ids(listOf(ListedModel("qwen2.5-72b-instruct"), ListedModel("qwen3-max")), listOf("qwen")))
    }

    /** \u540c\u4e00\u4e2a\u7248\u672c:\u6b63\u5f0f\u7248\u5728\u524d,\u518d\u662f latest \u522b\u540d,\u9884\u89c8\u3001\u8bd5\u9a8c\u7684\u5728\u540e;\u540c\u4e00\u6863\u91cc\u6ca1\u5199\u65e5\u671f\u7684\u5728\u524d,\u518d\u6309\u65e5\u671f\u65b0\u7684\u5728\u524d\u3002 */
    @Test fun stableBeforePreviewAtTheSameVersion() {
        assertEquals(
            listOf("x-2.5-flash", "x-2.5-flash-2025-08-07", "x-2.5-flash-latest", "x-2.5-flash-preview-09-2025", "x-2.5-flash-exp-0827", "x-2.5-flash-preview-05-20"),
            ids(
                listOf("x-2.5-flash-exp-0827", "x-2.5-flash-preview-05-20", "x-2.5-flash-latest", "x-2.5-flash-preview-09-2025", "x-2.5-flash-2025-08-07", "x-2.5-flash")
                    .map { ListedModel(it) },
                listOf("x"),
            ),
        )
        // \u66f4\u65b0\u7684\u7248\u672c\u54ea\u6015\u53ea\u662f\u9884\u89c8,\u4e5f\u6392\u5728\u8001\u7248\u672c\u7684\u6b63\u5f0f\u7248\u524d\u9762
        assertEquals(listOf("x-3-pro-preview", "x-2.5-pro"), ids(listOf(ListedModel("x-2.5-pro"), ListedModel("x-3-pro-preview")), listOf("x")))
    }

    /** \u8bfb\u4e0d\u51fa\u7248\u672c\u7684(\u522b\u540d\u4e4b\u7c7b)\u5728\u8bfb\u5f97\u51fa\u7684\u540e\u9762,\u5f7c\u6b64\u7167\u5217\u8868\u987a\u5e8f\u3002 */
    @Test fun unparsableVersionsAfterParsedOnes() {
        assertEquals(
            listOf("x-2-mini", "x-1.5", "x-flash-latest", "x-chat", "x-pro"),
            ids(listOf("x-flash-latest", "x-chat", "x-1.5", "x-pro", "x-2-mini").map { ListedModel(it) }, listOf("x")),
        )
    }

    /** \u5916\u5c42\u5148\u540e\u4e0d\u53d8:\u81ea\u5bb6\u7684\u5728\u524d,\u518d\u662f\u63a5\u53e3\u660e\u8bf4\u80fd\u8c03\u7528\u5de5\u5177\u7684;\u7248\u672c\u53ea\u5728\u81ea\u5bb6\u540c\u4e00\u6863\u91cc\u6bd4,\u522b\u5bb6\u7684\u7167\u5217\u8868\u987a\u5e8f\u3002 */
    @Test fun versionOrderStaysInsideTheOuterOrder() {
        val listed = listOf(
            ListedModel("other-9"),
            ListedModel("x-1", toolCalls = true),
            ListedModel("x-3"),
            ListedModel("x-2", toolCalls = true),
            ListedModel("other-1", toolCalls = true),
            ListedModel("other-5"),
        )
        assertEquals(listOf("x-2", "x-1", "x-3", "other-1", "other-9", "other-5"), ids(listed, listOf("x")))
        // \u6ca1\u6709\u81ea\u5bb6\u7684\u8bcd:\u7167\u65e7,\u4e0d\u6309\u7248\u672c\u6392
        assertEquals(listOf("x-1", "x-2", "other-1", "other-9", "x-3", "other-5"), ids(listed, emptyList()))
    }

    /** \u63a5\u53e3\u5217\u51fa\u6765\u8001\u7684 2.5 \u5728\u524d:\u5148\u8bd5\u7684\u662f\u6700\u65b0\u7684,\u5411\u91cf\u6a21\u578b\u3001\u522b\u5bb6\u7684 gemma \u4e0d\u5148\u8bd5\u3002 */
    @Test fun realisticGeminiListTriesTheNewestFirst() {
        val listed = listOf(
            ListedModel("gemini-2.5-flash", displayName = "Gemini 2.5 Flash"),
            ListedModel("gemini-2.5-pro", displayName = "Gemini 2.5 Pro"),
            ListedModel("gemini-2.0-flash", displayName = "Gemini 2.0 Flash"),
            ListedModel("gemini-2.0-flash-001", displayName = "Gemini 2.0 Flash 001"),
            ListedModel("gemini-2.0-flash-lite", displayName = "Gemini 2.0 Flash-Lite"),
            ListedModel("gemini-2.5-flash-preview-09-2025", displayName = "Gemini 2.5 Flash Preview Sep 2025"),
            ListedModel("gemini-flash-latest", displayName = "Gemini Flash Latest"),
            ListedModel("gemini-3-pro-preview", displayName = "Gemini 3 Pro Preview"),
            ListedModel("gemma-3-27b-it", displayName = "Gemma 3 27B"),
            ListedModel("gemini-3.1-pro", displayName = "Gemini 3.1 Pro"),
            ListedModel("gemini-3-flash", displayName = "Gemini 3 Flash"),
            ListedModel("gemini-embedding-001", displayName = "Gemini Embedding 001"),
        )
        val gemini = ProviderPresets.all.single { it.label == "Gemini" }.familyTokens
        assertEquals(
            listOf(
                "gemini-3.1-pro", "gemini-3-flash", "gemini-3-pro-preview", "gemini-2.5-flash", "gemini-2.5-pro",
                "gemini-2.5-flash-preview-09-2025", "gemini-2.0-flash", "gemini-2.0-flash-lite", "gemini-2.0-flash-001",
                "gemini-flash-latest", "gemma-3-27b-it",
            ),
            ids(listed, gemini),
        )
        assertEquals("gemini-3.1-pro", ModelOptions.defaultMain(ModelOptions.merge(listed, base), gemini))
    }

    @Test fun nonChatModelsAreRecognised() {
        fun opt(id: String, chat: Boolean? = null) = ModelOptions.merge(listOf(ListedModel(id, chat = chat)), base).single()
        for (id in listOf("text-embedding-3-small", "bge-reranker", "whisper-1", "gpt-4o-mini-tts", "gpt-4o-transcribe", "dall-e-3",
            "gpt-image-1", "qwen-vl-ocr", "paraformer-realtime-v2", "omni-moderation-latest", "qwen3-asr-flash")) {
            assertTrue(id, ModelOptions.looksNonChat(opt(id)))
        }
        for (id in listOf("qwen-plus", "deepseek-chat", "gpt-5-mini", "claude-sonnet-4-5", "qwen-vl-max", "step-2-16k")) {
            assertFalse(id, ModelOptions.looksNonChat(opt(id)))
        }
        assertFalse("\u63a5\u53e3\u8bf4\u662f\u5bf9\u8bdd\u6a21\u578b\u5c31\u7167\u63a5\u53e3", ModelOptions.looksNonChat(opt("my-embed-chat", chat = true)))
        assertTrue(ModelOptions.looksNonChat(opt("x", chat = false)))
        // \u5168\u90fd\u50cf\u522b\u7684\u7528\u9014:\u6ca1\u6709\u5019\u9009,\u9ed8\u8ba4\u4e3b\u6a21\u578b\u9000\u56de\u7b2c\u4e00\u4e2a\u53ef\u5f53\u4e3b\u6a21\u578b\u7684
        val only = ModelOptions.merge(listOf(ListedModel("text-embedding-v4")), base)
        assertEquals(emptyList<String>(), ModelOptions.candidates(only))
        assertEquals("text-embedding-v4", ModelOptions.defaultMain(only))
    }

    @Test fun modelsOnlyReachableByUnsupportedProtocolsAreNotOffered() {
        val chat = ModelEndpoint(ModelProtocol.ChatCompletions, "https://gw.test/openai/v1")
        val listed = listOf(
            ListedModel("realtime-only", toolCalls = true, unsupportedApis = listOf("realtime")),
            ListedModel("chat", toolCalls = true, endpoint = chat),
            ListedModel("responses", toolCalls = true, endpoint = ModelEndpoint(ModelProtocol.Responses, "https://gw.test/openai/v1")),
            ListedModel("plain"),
        )
        val options = ModelOptions.merge(listed, base)
        assertEquals(listOf("chat", "responses", "plain"), options.map { it.id })
        assertEquals("chat", ModelOptions.defaultMain(options))
    }

    @Test fun openCodeGoPresetListsFromItsCatalogAddress() {
        val p = ProviderPresets.all.single { it.label == "OpenCode Go" }
        assertEquals(ProviderConfig.Kind.OpenAiCompat, p.kind)
        assertEquals("https://opencode.ai/zen/go/v1", p.baseUrl)
        assertEquals(p, ProviderPresets.forBaseUrl("https://opencode.ai/zen/go/v1/"))
    }

    @Test fun contextLabels() {
        assertEquals("64K", ModelOptions.contextLabel(64_000))
        assertEquals("128K", ModelOptions.contextLabel(131_072))
        assertEquals("200K", ModelOptions.contextLabel(200_000))
        assertEquals("1M", ModelOptions.contextLabel(1_048_576))
        assertEquals("2M", ModelOptions.contextLabel(2_000_000))
    }

    @Test fun sameProviderKeyIgnoresTrailingSlash() {
        assertEquals(
            ProviderConnection.keyOf(ProviderConfig.Kind.OpenAiCompat, "https://api.deepseek.com", "DeepSeek"),
            ProviderConnection.keyOf(ProviderConfig.Kind.OpenAiCompat, "https://api.deepseek.com/", "DeepSeek "),
        )
        val local = ProviderConfig("3", ProviderConfig.Kind.OpenAiCompat, "http://192.168.1.5:8000/v1", "local", base)
        assertEquals("192.168.1.5", ProviderConnection.displayName(local))
    }

    @Test fun providerOptionsAreRememberedListPlusSavedConfigs() {
        val p = Provider("p", "DeepSeek", ProviderConfig.Kind.OpenAiCompat, "https://api.deepseek.com", listOf(ListedModel("a"), ListedModel("b")))
        val savedCaps = base.copy(vision = true)
        val configs = listOf(
            ProviderConfig("1", p.kind, p.baseUrl, "b", savedCaps, p.name, "p"),
            ProviderConfig("2", p.kind, p.baseUrl, "typed", base, p.name, "p"),
            ProviderConfig("3", p.kind, p.baseUrl, "other", base, p.name, "q"),
        )
        val options = ModelOptions.ofProvider(p, configs)
        assertEquals(listOf("a", "b", "typed"), options.map { it.id })
        assertTrue("\u5df2\u6709\u914d\u7f6e\u7684\u7528\u914d\u7f6e\u91cc\u7684\u80fd\u529b", options.first { it.id == "b" }.capabilities.vision)
        assertEquals(emptyList<String>(), ModelOptions.ofProvider(p.copy(models = null), emptyList()).map { it.id })
    }

    @Test fun ttsMarksDoNotFilterThePicker() {
        val ids = listOf("fishaudio/drama-3-int4", "renamed-model", "vendor/chat-tts", "speech-endpoint")
        val catalog = ids.map { ListedModel(it, chat = false) }
        val p = Provider("p", "Local", ProviderConfig.Kind.OpenAiCompat, "https://local.test/v1", models = catalog)
        assertEquals(ids.toSet(), ModelOptions.ofProvider(p, emptyList()).map { it.id }.toSet())
        for (id in ids) {
            val marked = p.copy(ttsModels = setOf(id))
            assertEquals(ids.toSet(), ModelOptions.ofProvider(marked, emptyList()).map { it.id }.toSet())
            assertEquals(ids.toSet(), ModelOptions.ofProvider(marked, emptyList(), includeTts = true).map { it.id }.toSet())
        }
    }

    /** \u53ea\u5199\u4e86 Orbit \u4e0d\u4f1a\u8bf4\u7684\u534f\u8bae\u7684\u6a21\u578b:\u5bf9\u8bdd\u7528\u9014\u7684\u9009\u62e9\u5668\u4e0d\u5217(\u8c03\u7528\u5fc5\u7136\u5931\u8d25),\u670d\u52a1\u5546\u8be6\u60c5\u548c\u58f0\u97f3\u6a21\u578b\u7167\u6837\u5217\u51fa\u3002 */
    @Test fun unusableModelsAreHiddenFromRolePickersButShownInTheFullCatalog() {
        val p = Provider("p", "Local", ProviderConfig.Kind.OpenAiCompat, "https://local.test/v1", models = listOf(
            ListedModel("chat-model"),
            ListedModel("speech-only", unsupportedApis = listOf("/v1/audio/speech")),
            ListedModel("routed", unsupportedApis = listOf("/v1/audio/speech"), endpoint = ModelEndpoint(ModelProtocol.ChatCompletions, "https://local.test/v1")),
        ))
        assertEquals(listOf("chat-model", "routed"), ModelOptions.ofProvider(p, emptyList()).map { it.id })
        assertEquals(setOf("chat-model", "speech-only", "routed"), ModelOptions.ofProvider(p, emptyList(), includeTts = true).map { it.id }.toSet())
    }
}
