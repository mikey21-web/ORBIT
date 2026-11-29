package com.orbit.assistant.settings

import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.PromptCaching
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * \u6dfb\u52a0\u6a21\u578b\u65f6\u7684\u5e38\u7528\u670d\u52a1\u5546\u6a21\u677f:\u53ea\u9884\u586b\u63a5\u53e3\u7c7b\u578b\u3001Base URL \u548c\u80fd\u529b\u7684\u521d\u59cb\u52fe\u9009,
 * \u6a21\u578b\u540d\u548c Key \u7531\u7528\u6237\u586b,\u80fd\u529b\u4e5f\u53ef\u4ee5\u6539\u3002
 * [sessionHeader] \u662f\u670d\u52a1\u5546\u8981\u6c42\u653e\u5bf9\u8bdd\u4f1a\u8bdd\u53f7\u7684\u8bf7\u6c42\u5934\u540d(\u89c1 [com.orbit.assistant.core.model.ModelSession]);\u4e0d\u8981\u7684\u4e3a null\u3002
 * [selfHosted] \u662f\u7528\u6237\u81ea\u5df1\u673a\u5668\u4e0a\u8dd1\u7684\u670d\u52a1:[baseUrl] \u53ea\u662f\u672c\u673a\u7684\u9ed8\u8ba4\u7aef\u53e3,\u8868\u5355\u91cc\u8ba9\u7528\u6237\u6539\u6210\u90a3\u53f0\u673a\u5668\u7684\u5730\u5740,Key \u53ef\u4ee5\u4e0d\u586b\u3002
 * [familyTokens] \u662f\u8fd9\u5bb6\u81ea\u5df1\u7684\u6a21\u578b\u540d\u91cc\u90fd\u6709\u7684\u8bcd(\u5c0f\u5199):Key \u4e0b\u5217\u51fa\u7684\u8fd8\u6709\u522b\u5bb6\u7684\u6a21\u578b\u65f6,\u9ed8\u8ba4\u5148\u8bd5\u81ea\u5bb6\u7684(\u89c1 [ModelOptions.candidates]);
 * \u6258\u7ba1\u591a\u5bb6\u6a21\u578b\u7684\u3001\u81ea\u5df1\u8dd1\u7684\u4e0d\u7ed9\u3002
 */
data class ProviderPreset(
    val label: String,
    val kind: ProviderConfig.Kind,
    val baseUrl: String,
    val capabilities: Capabilities,
    val sessionHeader: String? = null,
    val selfHosted: Boolean = false,
    val familyTokens: List<String> = emptyList(),
    /**
     * \u8fd9\u5bb6\u5b98\u65b9\u6587\u6863\u5199\u660e\u7684\u601d\u8003\u6863\u4f4d:\u5217\u8868\u63a5\u53e3\u4e0d\u56de\u6863\u4f4d\u65f6(OpenAI \u517c\u5bb9\u534f\u8bae\u5927\u591a\u5982\u6b64),\u754c\u9762\u4e0a\u6309\u5b83\u7ed9\u53ef\u9009\u6863\u3002
     * \u53ea\u586b\u5b98\u65b9\u6587\u6863\u786e\u8ba4\u8fc7\u7684\u503c,\u4e0d\u731c;\u7167\u670d\u52a1\u5546\u5199\u660e\u7684\u987a\u5e8f\u3002
     */
    val reasoningLevels: List<String> = emptyList(),
    /** \u5730\u5740\u4e2d\u542b\u6709\u9700\u8981\u7528\u6237\u66ff\u6362\u7684\u53c2\u6570(\u5982 {account_id})\u6216\u670d\u52a1\u5546\u8981\u6c42\u586b\u5165\u4e2a\u6027\u5316\u7aef\u70b9:\u754c\u9762\u4e0a\u5141\u8bb8\u7f16\u8f91\u5730\u5740\u3002 */
    val urlEditable: Boolean = false,
)

object ProviderPresets {
    private fun caps(vision: Boolean = false, context: Int = 64_000, caching: PromptCaching = PromptCaching.Implicit) =
        Capabilities(toolCalls = true, vision = vision, contextTokens = context, reasoning = false, promptCaching = caching)

    /** Base URL \u5bf9\u5f97\u4e0a\u7684\u6a21\u677f(\u6dfb\u52a0\u65f6\u9009\u4e86\u522b\u7684\u6a21\u677f\u3001\u6216\u6d4b\u8bd5\u91cc\u76f4\u63a5\u7ed9\u5730\u5740\u65f6,\u6309\u5730\u5740\u8865\u4e0a\u80fd\u529b\u7684\u521d\u59cb\u503c);\u6ca1\u6709\u4e3a null\u3002 */
    fun forBaseUrl(url: String): ProviderPreset? = all.firstOrNull { preset ->
        preset.baseUrl.isNotEmpty() && (
            url.trimEnd('/') == preset.baseUrl.trimEnd('/') ||
            (preset.baseUrl.contains('{') && matchesTemplate(preset.baseUrl, url))
        )
    }

    private fun matchesTemplate(template: String, url: String): Boolean {
        val parts = template.split("{account_id}")
        if (parts.size != 2) return false
        val prefix = parts[0]
        val suffix = parts[1].trimEnd('/')
        val trimmed = url.trim().trimEnd('/')
        if (!trimmed.startsWith(prefix) || !trimmed.endsWith(suffix)) return false
        val middle = trimmed.substring(prefix.length, trimmed.length - suffix.length)
        return middle.isNotEmpty() && !middle.contains('/')
    }

    /**
     * \u4e3b\u673a\u540d\u548c\u54ea\u4e2a\u670d\u52a1\u5546\u6a21\u677f\u7684\u5730\u5740\u4e00\u6837(\u8def\u5f84\u53ef\u4ee5\u4e0d\u540c):\u81ea\u5b9a\u4e49\u586b\u4e86\u67d0\u5bb6\u7684\u5b98\u65b9\u5730\u5740\u65f6,\u5efa\u8bae\u6539\u7528\u90a3\u4e2a\u6a21\u677f\u3002
     * \u81ea\u5df1\u8dd1\u7684\u670d\u52a1(\u672c\u673a\u5730\u5740)\u4e0d\u7b97\u3002\u8ba4\u4e0d\u51fa\u5730\u5740\u6216\u6ca1\u6709\u5bf9\u5f97\u4e0a\u7684\u4e3a null\u3002
     */
    fun forHost(url: String): ProviderPreset? {
        val host = url.trim().toHttpUrlOrNull()?.host ?: return null
        // \u667a\u8c31\u7684\u6807\u51c6 API \u548c Coding Plan \u540c\u4e3b\u673a\u4e0d\u540c\u8def\u5f84\uff1b\u5171\u540c\u8def\u5f84\u66f4\u591a\u7684\u662f\u66f4\u5177\u4f53\u7684\u9884\u8bbe\u3002
        return all.filter { !it.selfHosted && it.baseUrl.isNotEmpty() && it.baseUrl.toHttpUrlOrNull()?.host == host }
            .maxByOrNull { pathOverlap(it.baseUrl, url) }
    }

    val all: List<ProviderPreset> = listOf(
        // V4 \u8d77\u4e24\u4e2a\u6a21\u578b(deepseek-flash / deepseek-v4-pro)\u4e0a\u4e0b\u6587\u90fd\u662f 1M:\u7a97\u53e3\u8fd8\u6309\u65e7\u9ed8\u8ba4 64k \u65f6,
        // \u538b\u7f29\u4f1a\u9891\u7e41\u6539\u5199\u8bf7\u6c42\u524d\u7f00,\u670d\u52a1\u5546\u7684\u524d\u7f00\u7f13\u5b58\u6574\u6bb5\u5931\u6548,\u540c\u4e00\u4efb\u52a1\u7684\u82b1\u8d39\u80fd\u5dee\u597d\u51e0\u500d
        // \u601d\u8003\u6863\u4f4d\u6309\u5b98\u65b9\u6587\u6863(create-chat-completion):reasoning_effort \u53ef\u80fd\u7684\u503c\u662f none/low/high/max,
        // none \u5173\u6389\u601d\u8003,\u5176\u4f59\u5f00;\u7701\u7565\u65f6\u670d\u52a1\u7aef\u9ed8\u8ba4 thinking \u5f00\u3002\u4e0d\u586b minimal/medium/xhigh:\u5b98\u65b9\u8bf4\u5b83\u4eec\u53ea\u662f\u522b\u540d
        ProviderPreset("DeepSeek", ProviderConfig.Kind.OpenAiCompat, "https://api.deepseek.com", caps(context = 1_000_000),
            familyTokens = listOf("deepseek"), reasoningLevels = listOf("none", "low", "high", "max")),
        // \u8fd9\u5bb6\u7684 OpenAI \u517c\u5bb9\u63a5\u53e3\u4e0a,\u4e0d\u5c11\u6a21\u578b(\u5982 qwen3.5 \u7cfb\u5217)\u53ea\u6709\u663e\u5f0f\u7f13\u5b58:\u4e0d\u6807\u5c31\u4ece\u4e0d\u590d\u7528
        ProviderPreset("\u901a\u4e49\u5343\u95ee", ProviderConfig.Kind.OpenAiCompat, "https://dashscope.aliyuncs.com/compatible-mode/v1", caps(caching = PromptCaching.Explicit), familyTokens = listOf("qwen")),
        ProviderPreset("Kimi", ProviderConfig.Kind.OpenAiCompat, "https://api.moonshot.cn/v1", caps(), familyTokens = listOf("kimi", "moonshot")),
        ProviderPreset("\u667a\u8c31", ProviderConfig.Kind.OpenAiCompat, "https://open.bigmodel.cn/api/paas/v4", caps(), familyTokens = listOf("glm")),
        // Coding Plan \u7684 Key \u548c\u6807\u51c6 API \u5206\u5f00\uff1bOpenAI Chat Completion \u4e13\u7528\u5730\u5740\u89c1\u667a\u8c31\u7684 Coding Plan \u63a5\u5165\u6307\u5357\u3002
        ProviderPreset("\u667a\u8c31 Coding Plan", ProviderConfig.Kind.OpenAiCompat, "https://open.bigmodel.cn/api/coding/paas/v4", caps(), familyTokens = listOf("glm")),
        // \u6258\u7ba1\u591a\u5bb6\u5f00\u6e90\u6a21\u578b,\u80fd\u4e0d\u80fd\u770b\u56fe\u6309\u6a21\u578b\u5b9a
        ProviderPreset("\u7845\u57fa\u6d41\u52a8", ProviderConfig.Kind.OpenAiCompat, "https://api.siliconflow.cn/v1", caps()),
        // \u8c46\u5305:\u6a21\u578b\u540d\u586b\u6a21\u578b ID \u6216\u63a8\u7406\u63a5\u5165\u70b9 ID(ep-…);\u8fd9\u5bb6\u4e0d\u4e00\u5b9a\u63d0\u4f9b\u5217\u6a21\u578b\u63a5\u53e3,\u5217\u4e0d\u51fa\u65f6\u624b\u586b
        ProviderPreset("\u706b\u5c71\u65b9\u821f", ProviderConfig.Kind.OpenAiCompat, "https://ark.cn-beijing.volces.com/api/v3", caps(vision = true, context = 128_000), familyTokens = listOf("doubao")),
        // \u56fd\u5185\u7ad9;\u601d\u8003\u9ed8\u8ba4\u5199\u5728\u56de\u590d\u6b63\u6587\u7684 <think> \u91cc,\u539f\u6837\u7559\u5728\u5386\u53f2\u4e2d
        ProviderPreset("MiniMax", ProviderConfig.Kind.OpenAiCompat, "https://api.minimax.cn/v1", caps(vision = true, context = 200_000), familyTokens = listOf("minimax")),
        ProviderPreset("\u9636\u8dc3\u661f\u8fb0", ProviderConfig.Kind.OpenAiCompat, "https://api.stepfun.com/v1", caps(), familyTokens = listOf("step")),
        // \u6df7\u5143\u7684\u65b0\u6a21\u578b\u5728 TokenHub \u4e0a(\u65e7\u7684 api.hunyuan.cloud.tencent.com \u4e0d\u518d\u4e0a\u65b0\u6a21\u578b)
        ProviderPreset("\u817e\u8baf\u6df7\u5143", ProviderConfig.Kind.OpenAiCompat, "https://tokenhub.tencentmaas.com/v1", caps(context = 256_000), familyTokens = listOf("hunyuan")),
        // Key \u662f\u63a7\u5236\u53f0\u751f\u6210\u7684 bce-v3/… \u90a3\u4e00\u4e32,\u7167 Bearer \u53d1
        ProviderPreset("\u767e\u5ea6\u5343\u5e06", ProviderConfig.Kind.OpenAiCompat, "https://qianfan.baidubce.com/v2", caps(), familyTokens = listOf("ernie")),
        ProviderPreset("OpenRouter", ProviderConfig.Kind.OpenAiCompat, "https://openrouter.ai/api/v1", caps()),
        ProviderPreset("OpenDesign Go", ProviderConfig.Kind.OpenAiCompat, "https://amr-link.open-design.ai/v1", caps()),
        // \u8ba2\u9605\u5236,\u4e00\u4e2a Key \u7528\u591a\u5bb6\u6a21\u578b;\u5404\u6a21\u578b\u8d70\u54ea\u79cd\u534f\u8bae\u3001\u54ea\u4e2a\u5730\u5740\u7531\u6a21\u578b\u5217\u8868\u9010\u4e2a\u5199\u660e,\u8fd9\u91cc\u7684\u63a5\u53e3\u7c7b\u578b\u53ea\u662f\u6ca1\u5199\u660e\u65f6\u7684\u9000\u8def\u3002
        // \u6bcf\u4e2a\u8bf7\u6c42\u90fd\u8981\u5e26\u5bf9\u8bdd\u7684\u4f1a\u8bdd\u53f7,\u4e0d\u5e26\u5c31\u62d2\u7edd(HTTP 400)
        ProviderPreset("OpenCode Go", ProviderConfig.Kind.OpenAiCompat, "https://opencode.ai/zen/go/v1", caps(), sessionHeader = "x-opencode-session"),
        ProviderPreset("Anthropic", ProviderConfig.Kind.Anthropic, "https://api.anthropic.com", caps(vision = true, context = 200_000), familyTokens = listOf("claude")),
        ProviderPreset("Gemini", ProviderConfig.Kind.Gemini, "https://generativelanguage.googleapis.com", caps(vision = true, context = 128_000), familyTokens = listOf("gemini")),
        // \u5b98\u65b9 API \u8d70 Responses:\u65b0\u7684\u4e3b\u529b\u6a21\u578b\u8c03\u7528\u5de5\u5177\u5fc5\u987b\u7528 Responses,Chat Completions \u5e26\u5de5\u5177\u4f1a\u88ab\u62d2\u3002\u5217\u6a21\u578b\u540c\u6837\u662f GET /models
        ProviderPreset("OpenAI", ProviderConfig.Kind.OpenAiResponses, "https://api.openai.com/v1", caps(vision = true, context = 400_000), familyTokens = listOf("gpt")),
        ProviderPreset("xAI", ProviderConfig.Kind.OpenAiCompat, "https://api.x.ai/v1", caps(vision = true, context = 256_000), familyTokens = listOf("grok")),
        // \u5217\u6a21\u578b\u63a5\u53e3\u5199\u660e\u6bcf\u4e2a\u6a21\u578b\u80fd\u4e0d\u80fd\u8c03\u7528\u5de5\u5177\u3001\u770b\u56fe\u548c\u4e0a\u4e0b\u6587\u957f\u5ea6
        ProviderPreset("Mistral", ProviderConfig.Kind.OpenAiCompat, "https://api.mistral.ai/v1", caps(vision = true, context = 128_000), familyTokens = listOf("mistral")),
        ProviderPreset("Groq", ProviderConfig.Kind.OpenAiCompat, "https://api.groq.com/openai/v1", caps(context = 128_000)),
        // Cloudflare Workers AI: OpenAI \u517c\u5bb9\u7aef\u70b9,\u5730\u5740\u4e2d\u7684 {account_id} \u9700\u66ff\u6362\u4e3a\u7528\u6237\u7684 Cloudflare \u8d26\u6237 ID
        ProviderPreset("Cloudflare Workers AI", ProviderConfig.Kind.OpenAiCompat, "https://api.cloudflare.com/client/v4/accounts/{account_id}/ai/v1", caps(vision = true, context = 128_000), familyTokens = listOf("llama-3.3", "gpt-oss", "llama-4", "llama", "gemma", "mistral"), urlEditable = true),
        // \u81ea\u5df1\u673a\u5668\u4e0a\u8dd1\u7684:\u5730\u5740\u662f\u672c\u673a\u7684\u9ed8\u8ba4\u7aef\u53e3,\u8dd1\u5728\u7535\u8111\u4e0a\u65f6\u6539\u6210\u7535\u8111\u7684\u5c40\u57df\u7f51\u5730\u5740;\u4e0d\u8981 Key
        ProviderPreset("Ollama", ProviderConfig.Kind.OpenAiCompat, "http://127.0.0.1:11434/v1", caps(), selfHosted = true),
        ProviderPreset("LM Studio", ProviderConfig.Kind.OpenAiCompat, "http://127.0.0.1:1234/v1", caps(), selfHosted = true),
        ProviderPreset("\u81ea\u5b9a\u4e49", ProviderConfig.Kind.OpenAiCompat, "", caps()),
    )

    val custom: ProviderPreset get() = all.last()

    /** \u540c\u4e3b\u673a\u6709\u591a\u5bb6\u9884\u8bbe\u65f6\uff0c\u6309\u9010\u6bb5\u8def\u5f84\u76f8\u540c\u7684\u957f\u5ea6\u6311\u66f4\u8d34\u8fd1\u7684\u4e00\u4e2a\uff1b\u6839\u5730\u5740\u5e76\u5217\u65f6\u4fdd\u6301\u9884\u8bbe\u987a\u5e8f\u3002 */
    private fun pathOverlap(presetUrl: String, inputUrl: String): Int {
        val preset = presetUrl.trimEnd('/').toHttpUrlOrNull()?.pathSegments?.filter { it.isNotBlank() } ?: return 0
        val input = inputUrl.trim().toHttpUrlOrNull()?.pathSegments?.filter { it.isNotBlank() } ?: return 0
        return preset.indices.count { preset[it] == input.getOrNull(it) }
    }
}
