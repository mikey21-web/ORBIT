package com.orbit.assistant.settings

import com.orbit.assistant.core.proactive.ProactiveCall
import com.orbit.assistant.core.model.ListedModel

/**
 * \u601d\u8003\u6863\u4f4d\u3002\u670d\u52a1\u5546\u5217\u8868\u5199\u660e\u6863\u4f4d\u7684\u6a21\u578b,\u56db\u79cd\u534f\u8bae(Chat Completions\u3001Messages\u3001generateContent\u3001Responses)\u90fd\u7167\u5b83\u7ed9
 * (Anthropic \u5217\u8868\u9010\u9879\u5199\u660e\u6bcf\u4e2a\u6a21\u578b\u652f\u6301\u7684\u6863\u4f4d\u548c\u601d\u8003\u65b9\u5f0f,\u89c1 ModelCatalog;OpenAI \u517c\u5bb9\u534f\u8bae\u53e6\u8865\u5b98\u65b9\u6587\u6863\u5199\u660e\u7684 `none`,\u89c1 [withDocumentedOff]);
 * \u6ca1\u5199\u660e\u65f6:Responses \u4e00\u65cf\u7ed9\u901a\u7528\u624b\u52a8\u6863\u4f4d,OpenAI \u517c\u5bb9\u534f\u8bae\u5148\u6309\u9884\u8bbe\u91cc\u5b98\u65b9\u6587\u6863\u5199\u660e\u7684\u6863\u4f4d\u7ed9(\u89c1 [ProviderPreset.reasoningLevels]),
 * \u5bf9\u4e0d\u4e0a\u9884\u8bbe\u7684\u7b2c\u4e09\u65b9\u7f51\u5173\u4e5f\u7ed9\u901a\u7528\u624b\u52a8\u6863\u4f4d——\u4e24\u8005\u90fd\u5e26\u63d0\u793a,\u5b9e\u9645\u652f\u6301\u60c5\u51b5\u4ee5\u670d\u52a1\u7aef\u4e3a\u51c6\u3001\u9ed8\u8ba4\u4e0d\u53d1\u5b57\u6bb5;\u5176\u4f59\u534f\u8bae\u4e0d\u731c:
 * \u5404\u6a21\u578b\u8ba4\u7684\u6863\u4f4d\u548c\u5199\u6cd5\u4e0d\u4e00\u6837,\u731c\u9519\u4e86\u6bcf\u6b21\u8bf7\u6c42\u90fd\u88ab\u62d2\u3002
 */
data class ReasoningOptions(val levels: List<String>, val fromProvider: Boolean) {
    companion object {
        // \u5217\u8868\u6ca1\u8bf4\u660e\u6863\u4f4d\u65f6\u4f9b\u624b\u52a8\u9009\u62e9,\u4e0d\u58f0\u79f0\u6bcf\u4e2a\u6a21\u578b\u90fd\u652f\u6301;\u754c\u9762\u4f1a\u8bf4\u660e,\u9ed8\u8ba4\u59cb\u7ec8\u4e0d\u6307\u5b9a\u3002
        private val manualLevels = listOf("none", "minimal", "low", "medium", "high", "xhigh", "max")

        fun of(config: ProviderConfig, listed: ListedModel?): ReasoningOptions? {
            listed?.reasoningEfforts?.let { declared ->
                // \u5957\u9910\u63a5\u53e3\u7684\u6a21\u578b\u76ee\u5f55\u66fe\u628a\u670d\u52a1\u7aef\u4e0d\u63a5\u53d7\u7684 ultra \u5217\u4e3a\u53ef\u9009\u3002\u76ee\u5f55\u4e5f\u662f\u5916\u90e8\u8f93\u5165:
                // \u8fd9\u4e00\u6761\u63a5\u5165\u53ea\u5c55\u793a\u8bf7\u6c42\u5c42\u771f\u6b63\u8ba4\u8bc6\u7684\u6863\u4f4d,\u4e0d\u80fd\u8ba9\u574f\u5143\u6570\u636e\u628a\u6bcf\u6b21\u8c03\u7528\u90fd\u53d8\u6210 HTTP 400\u3002
                val levels = if (config.kind == ProviderConfig.Kind.ChatGpt) declared.filter(manualLevels::contains) else declared
                return ReasoningOptions(withDocumentedOff(config, listed, levels), fromProvider = true)
            }
            // \u4ecd\u8fd4\u56de\u7a7a\u9009\u9879,\u4f7f\u5df2\u4fdd\u5b58\u7684\u65e7\u6863\u4f4d\u80fd\u5728\u754c\u9762\u6062\u590d\u9ed8\u8ba4\u3002
            if (listed?.reasoning == false) return ReasoningOptions(emptyList(), fromProvider = true)
            return when (ProviderStore.adapterFor(config, listed?.endpoint).first) {
                ProviderConfig.Kind.OpenAiResponses, ProviderConfig.Kind.ChatGpt, ProviderConfig.Kind.Xai ->
                    ReasoningOptions(manualLevels, fromProvider = false)
                // \u9884\u8bbe\u91cc\u8fd9\u5bb6\u5b98\u65b9\u6587\u6863\u5199\u660e\u4e86\u51e0\u6863\u5c31\u7ed9\u51e0\u6863;\u5bf9\u4e0d\u4e0a\u9884\u8bbe\u7684 OpenAI \u517c\u5bb9\u5730\u5740(\u7b2c\u4e09\u65b9\u7f51\u5173)
                // \u4e5f\u7167\u7ed9\u901a\u7528\u6863\u4f4d\u5e76\u6807\u300c\u6765\u6e90\u4e0d\u662f\u670d\u52a1\u5546\u300d,\u8ba9\u5165\u53e3\u80fd\u6e32\u67d3\u3001\u7531\u7528\u6237\u663e\u5f0f\u627f\u62c5\u98ce\u9669;\u9ed8\u8ba4\u4ecd\u662f\u300c\u9ed8\u8ba4\u300d\u4e0d\u53d1\u5b57\u6bb5\u3002
                ProviderConfig.Kind.OpenAiCompat ->
                    ProviderPresets.forBaseUrl(config.baseUrl)?.reasoningLevels
                        ?.takeIf { it.isNotEmpty() }?.let { ReasoningOptions(it, fromProvider = false) }
                        ?: ReasoningOptions(manualLevels, fromProvider = false)
                ProviderConfig.Kind.Anthropic, ProviderConfig.Kind.Gemini -> null
            }
        }

        /**
         * \u5217\u8868\u5199\u7684\u662f\u5f00\u7740\u601d\u8003\u65f6\u53ef\u9009\u7684\u5f3a\u5ea6(DeepSeek \u7684 `effort.supported_levels` \u662f low / high / max),
         * \u5b98\u65b9\u6587\u6863\u53e6\u5199\u4e86 `none` \u5173\u6389\u601d\u8003\u65f6\u8865\u5728\u6700\u524d\u9762,\u514d\u5f97\u5217\u8868\u4e00\u8bfb\u5230\u5c31\u5173\u4e0d\u6389\u601d\u8003\u3002\u53ea\u8865\u9884\u8bbe\u91cc\u5199\u660e\u7684 `none`,\u4e0d\u8865\u522b\u7684\u6863\u4f4d\u3002
         */
        private fun withDocumentedOff(config: ProviderConfig, listed: ListedModel, levels: List<String>): List<String> {
            if (levels.isEmpty() || OFF in levels) return levels
            // \u6309\u8fd9\u4e2a\u6a21\u578b\u5b9e\u9645\u8d70\u7684\u63a5\u53e3\u7b97:\u5217\u8868\u7ed9\u5b83\u5199\u4e86\u522b\u7684\u534f\u8bae\u65f6\u4e0d\u8865
            if (ProviderStore.adapterFor(config, listed.endpoint).first != ProviderConfig.Kind.OpenAiCompat) return levels
            val documented = ProviderPresets.forBaseUrl(config.baseUrl)?.reasoningLevels.orEmpty()
            return if (OFF in documented) listOf(OFF) + levels else levels
        }

        private const val OFF = "none"
    }
}

/**
 * \u4e3b\u52a8\u80fd\u529b(\u540e\u53f0\u7684\u4fbf\u5b9c\u8c03\u7528)\u5efa\u6a21\u578b\u65f6\u7684\u56de\u590d\u4e0a\u9650\u548c\u601d\u8003\u6863\u4f4d\u3002
 *
 * \u6863\u4f4d:\u53ea\u5728\u670d\u52a1\u5546\u5217\u8868\u5199\u660e\u4e86\u8fd9\u4e2a\u6a21\u578b\u7684\u6863\u4f4d([ReasoningOptions.fromProvider])\u65f6,\u53d6\u5176\u4e2d\u6700\u4f4e\u7684\u4e00\u6863(\u6309 [RANK] \u6392,
 * \u5217\u8868\u672c\u8eab\u53ef\u80fd\u6ca1\u6392\u5e8f;\u4e0d\u8ba4\u8bc6\u7684\u6863\u4f4d\u4e0d\u53d6);\u5217\u8868\u6ca1\u5199\u660e\u7684(\u624b\u52a8\u6863\u4f4d\u3001\u9884\u8bbe\u6863\u4f4d)\u4e0d\u731c,\u7167\u7528\u8fd9\u4e2a\u7528\u9014\u9009\u7684\u6863\u4f4d\u3002
 * \u56de\u590d\u4e0a\u9650\u53ea\u6709 Messages \u548c generateContent \u4e24\u79cd\u534f\u8bae\u4f1a\u5e26\u4e0a(\u89c1 ProviderStore.buildModel),\u800c\u4e14\u53ea\u7ed9\u56de\u590d\u77ed\u7684\u90a3\u4e24\u79cd\u8bf7\u6c42
 * (\u5224\u5b9a\u3001\u5f52\u7eb3\u8bdd\u9898,\u89c1 [ProactiveCall.long]):\u601d\u8003 token \u4e5f\u7b97\u5728\u4e0a\u9650\u91cc,\u80fd\u786e\u5b9a\u4e0d\u601d\u8003\u65f6(\u6863\u4f4d\u662f none,\u6216 Messages \u534f\u8bae\u6ca1\u9009\u6863\u4f4d\u3001
 * \u672c\u6765\u5c31\u4e0d\u5f00\u601d\u8003)\u7ed9 [CAP],\u5426\u5219\u7ed9\u5bbd\u4e00\u4e9b\u7684 [CAP_THINKING],\u514d\u5f97\u601d\u8003\u628a\u4e0a\u9650\u5403\u5149\u3001\u56de\u590d\u662f\u7a7a\u7684\u3002
 * \u5206\u6bb5\u3001\u5f53\u65e5\u3001\u5468\u3001\u6708\u5f52\u7eb3\u4e0d\u53e6\u8bbe\u4e0a\u9650(null,\u548c\u666e\u901a\u4efb\u52a1\u4e00\u6837\u7528\u9002\u914d\u5668\u7684\u9ed8\u8ba4):\u4e00\u4efd\u6709\u5341\u51e0\u53e5\u3001\u6bcf\u53e5\u4e0a\u767e\u5b57,\u51e0\u767e token \u653e\u4e0d\u4e0b,
 * \u88ab\u622a\u65ad\u7684\u56de\u590d\u8bfb\u4e0d\u51fa\u6765,\u90a3\u4e00\u4efd\u5c31\u4e00\u76f4\u505a\u4e0d\u6210\u3002
 */
internal object ProactiveModelSetup {
    /** \u5224\u5b9a\u4e00\u6279\u6700\u591a 8 \u6761\u3001\u6bcf\u6761\u4e00\u53e5\u7406\u7531;\u5f52\u7eb3\u8bdd\u9898\u6700\u591a\u5341\u51e0\u4e2a\u77ed\u6807\u8bb0\u3002\u6309\u7406\u7531\u90fd\u5199\u6ee1\u7b97(\u4e00\u4e2a\u5b57\u4e00\u4e2a\u534a token)\u4e5f\u653e\u5f97\u4e0b\u3002 */
    const val CAP = 2_400
    const val CAP_THINKING = 4_096
    private val RANK = listOf("none", "minimal", "low", "medium", "high", "xhigh", "max")

    /** \u670d\u52a1\u5546\u5199\u660e\u7684\u6863\u4f4d\u91cc\u6700\u4f4e\u7684\u4e00\u6863;\u6ca1\u5199\u660e\u3001\u6216\u4e00\u6863\u90fd\u4e0d\u8ba4\u8bc6\u65f6\u4e3a null\u3002 */
    fun lowestDeclared(options: ReasoningOptions?): String? =
        options?.takeIf { it.fromProvider }?.levels?.filter { it in RANK }?.minByOrNull(RANK::indexOf)

    /** \u5b9e\u9645\u7528\u7684\u6863\u4f4d\u548c\u56de\u590d\u4e0a\u9650(null \u662f\u4e0d\u53e6\u8bbe)\u3002[adapter] \u662f\u5b9e\u9645\u8d70\u7684\u534f\u8bae,[roleEffort] \u662f\u8fd9\u4e2a\u7528\u9014\u9009\u7684\u6863\u4f4d,[call] \u662f\u54ea\u4e00\u79cd\u8bf7\u6c42\u3002 */
    fun of(adapter: ProviderConfig.Kind, options: ReasoningOptions?, roleEffort: String?, call: ProactiveCall): Pair<String?, Int?> {
        val effort = lowestDeclared(options) ?: roleEffort
        val noThinking = effort == "none" || (adapter == ProviderConfig.Kind.Anthropic && effort == null)
        return effort to when {
            call.long -> null
            noThinking -> CAP
            else -> CAP_THINKING
        }
    }
}
