package com.orbit.assistant.settings

import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ListedModel
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * \u5217\u8868\u91cc\u7684\u4e00\u4e2a\u53ef\u9009\u6a21\u578b\u3002[capabilities] \u662f\u5408\u5e76\u540e\u7684\u80fd\u529b:\u63a5\u53e3\u7ed9\u4e86\u7684\u7167\u7528,\u6ca1\u7ed9\u7684\u6cbf\u7528\u9884\u8bbe\u7684\u521d\u503c;
 * [toolCallsKnown]\u3001[visionKnown] \u8bb0\u4e0b\u54ea\u4e9b\u662f\u63a5\u53e3\u660e\u786e\u8bf4\u7684(\u754c\u9762\u4e0a\u636e\u6b64\u6807\u300c\u672a\u786e\u8ba4\u300d)\u3002
 * [chat] \u662f\u63a5\u53e3\u8bf4\u6ca1\u8bf4\u5b83\u662f\u5bf9\u8bdd\u6a21\u578b(\u89c1 [ListedModel.chat]),\u6ca1\u8bf4\u4e3a null\u3002
 * [typed] \u4e3a\u771f\u662f\u4e0d\u5728\u5217\u51fa\u7684\u6a21\u578b\u91cc\u3001\u7528\u6237\u624b\u586b\u7684(\u754c\u9762\u4e0a\u6807\u300c\u624b\u586b\u300d)\u3002
 * [visionByUser] \u662f\u7528\u6237\u8bf4\u7684\u80fd\u4e0d\u80fd\u770b\u56fe(\u89c1 [Provider.visionOverrides]),\u6ca1\u8bf4\u4e3a null;\u8bf4\u4e86\u7684\u5df2\u7b97\u8fdb [capabilities]\u3002
 */
data class ModelOption(
    val id: String,
    val capabilities: Capabilities,
    val toolCallsKnown: Boolean,
    val visionKnown: Boolean,
    val contextKnown: Boolean,
    val displayName: String = "",
    val chat: Boolean? = null,
    val typed: Boolean = false,
    val visionByUser: Boolean? = null,
) {
    /** \u4f9b\u53c2\u8003\u7684\u80fd\u529b\u6807\u8bb0;\u7528\u6237\u9009\u6a21\u578b\u65f6\u4e0d\u6309\u5b83\u4eec\u8fc7\u6ee4\u3002 */
    val canBeMain: Boolean get() = capabilities.toolCalls
    val canSee: Boolean get() = capabilities.vision
}

object ModelOptions {
    /**
     * \u628a\u5217\u51fa\u7684\u6a21\u578b\u548c\u9884\u8bbe\u80fd\u529b\u5408\u5e76\u3002\u53ef\u5f53\u4e3b\u6a21\u578b\u7684\u6392\u524d\u9762,\u5176\u4f59\u4fdd\u6301\u670d\u52a1\u5546\u7ed9\u7684\u987a\u5e8f\u3002
     * \u53ea\u5199\u4e86 Orbit \u4e0d\u4f1a\u8bf4\u7684\u63a5\u53e3\u534f\u8bae\u7684\u6a21\u578b(\u89c1 [ListedModel.usable])\u5bf9\u8bdd\u8c03\u7528\u5fc5\u7136\u5931\u8d25,\u9ed8\u8ba4\u4e0d\u5217;
     * [includeUnsupported] \u4e3a\u771f\u65f6\u4e5f\u5217(\u670d\u52a1\u5546\u8be6\u60c5\u3001\u58f0\u97f3\u6a21\u578b\u8981\u770b\u5b8c\u6574\u76ee\u5f55)\u3002
     */
    fun merge(listed: List<ListedModel>, base: Capabilities, includeUnsupported: Boolean = false): List<ModelOption> =
        listed.filter { includeUnsupported || it.usable }.map { m ->
            ModelOption(
                id = m.id,
                capabilities = base.copy(
                    toolCalls = m.toolCalls ?: base.toolCalls,
                    vision = m.vision ?: base.vision,
                    contextTokens = m.contextTokens ?: base.contextTokens,
                    reasoning = m.reasoning ?: base.reasoning,
                    // \u770b\u56fe\u5b9a\u4f4d\u51c6\u4e0d\u51c6\u8981\u5b9e\u6d4b\u8fc7\u624d\u7b97,\u65b0\u8fde\u7684\u4e00\u5f8b\u672a\u9a8c\u8bc1
                    groundingVerified = false,
                ),
                toolCallsKnown = m.toolCalls != null,
                visionKnown = m.vision != null,
                contextKnown = m.contextTokens != null,
                displayName = m.displayName,
                chat = m.chat,
            )
        }.sortedBy { if (it.canBeMain) 0 else 1 }

    /**
     * \u62ff\u6765\u5f53\u4e3b\u6a21\u578b\u3001\u8bd5\u8c03\u7528\u7684\u5148\u540e:\u53ea\u8981\u53ef\u5f53\u4e3b\u6a21\u578b\u3001\u53c8\u4e0d\u50cf\u522b\u7684\u7528\u9014\u7684(\u89c1 [looksNonChat]);
     * \u5148\u81ea\u5bb6\u7684(\u6a21\u578b\u540d\u6216\u663e\u793a\u540d\u91cc\u6709 [familyTokens] \u91cc\u7684\u8bcd,\u89c1 [ProviderPreset.familyTokens]),
     * \u518d\u63a5\u53e3\u660e\u786e\u8bf4\u80fd\u8c03\u7528\u5de5\u5177\u7684;\u81ea\u5bb6\u7684\u540c\u4e00\u6863\u91cc\u6309\u6a21\u578b\u540d\u91cc\u7684\u7248\u672c\u65b0\u7684\u5728\u524d(\u89c1 [ModelVersion]:
     * \u540c\u7248\u672c\u6b63\u5f0f\u7248\u5728\u524d,\u8bfb\u4e0d\u51fa\u7248\u672c\u7684\u6392\u5728\u8bfb\u5f97\u51fa\u7684\u540e\u9762),\u5176\u4f59\u7167\u5217\u8868\u7684\u987a\u5e8f\u3002
     * \u670d\u52a1\u5546\u5217\u8868\u7684\u987a\u5e8f\u5e38\u5e38\u662f\u8001\u6a21\u578b\u5728\u524d,\u8001\u6a21\u578b\u53ef\u80fd\u5df2\u4e0b\u7ebf;\u522b\u5bb6\u7684\u6a21\u578b\u5404\u6709\u5404\u7684\u7248\u672c\u53f7,\u4e0d\u653e\u5728\u4e00\u8d77\u6bd4\u3002
     */
    fun candidates(options: List<ModelOption>, familyTokens: List<String> = emptyList()): List<String> =
        options.filter { it.canBeMain && !looksNonChat(it) }
            .map { Triple(it, inFamily(it, familyTokens), ModelVersion.of(it.id)) }
            .sortedWith(
                compareBy<Triple<ModelOption, Boolean, ModelVersion>>({ if (it.second) 0 else 1 }, { if (it.first.toolCallsKnown) 0 else 1 })
                    .thenComparator { a, b -> if (a.second) ModelVersion.NEWEST_FIRST.compare(a.third, b.third) else 0 },
            )
            .map { it.first.id }

    /** \u9ed8\u8ba4\u9009\u7684\u4e3b\u6a21\u578b:[candidates] \u7684\u7b2c\u4e00\u4e2a;\u4e00\u4e2a\u90fd\u6ca1\u6709\u5c31\u6311\u7b2c\u4e00\u4e2a\u53ef\u5f53\u4e3b\u6a21\u578b\u7684\u3002 */
    fun defaultMain(options: List<ModelOption>, familyTokens: List<String> = emptyList()): String? =
        candidates(options, familyTokens).firstOrNull() ?: options.firstOrNull { it.canBeMain }?.id

    /** \u5730\u5740\u5bf9\u5f97\u4e0a\u7684\u9884\u8bbe\u7684\u81ea\u5bb6\u6a21\u578b\u8bcd;\u8ba4\u4e0d\u51fa\u5730\u5740\u4e3a\u7a7a\u3002 */
    fun familyOf(baseUrl: String): List<String> = ProviderPresets.forBaseUrl(baseUrl.trim())?.familyTokens.orEmpty()

    private fun inFamily(o: ModelOption, tokens: List<String>): Boolean =
        tokens.any { t -> o.id.contains(t, ignoreCase = true) || o.displayName.contains(t, ignoreCase = true) }

    /**
     * \u770b\u7740\u4e0d\u662f\u5bf9\u8bdd\u6a21\u578b(\u5411\u91cf\u3001\u91cd\u6392\u3001\u8bed\u97f3\u3001\u753b\u56fe\u3001\u5ba1\u6838…):\u63a5\u53e3\u8bf4\u4e86\u7684\u7167\u63a5\u53e3,\u6ca1\u8bf4\u770b\u6a21\u578b\u540d\u6309\u6807\u70b9\u3001\u659c\u6760\u5207\u5f00\u7684\u5404\u6bb5,
     * \u6709\u4e00\u6bb5\u4ee5 [NON_CHAT_WORDS] \u91cc\u7684\u8bcd\u5f00\u5934\u5c31\u7b97\u3002
     */
    fun looksNonChat(o: ModelOption): Boolean =
        o.chat?.not() ?: o.id.lowercase().split(Regex("[^a-z0-9]+")).any { part -> NON_CHAT_WORDS.any { part.startsWith(it) } }

    private val NON_CHAT_WORDS = listOf(
        "embed", "rerank", "tts", "whisper", "transcribe", "speech", "audio", "realtime", "image", "dall", "moderation", "ocr", "asr",
    )

    /** \u4e0a\u4e0b\u6587\u957f\u5ea6\u7684\u77ed\u5199:64K\u30011M\u3002 */
    fun contextLabel(tokens: Int): String = when {
        tokens >= 1_000_000 && tokens % 1_000_000 < 50_000 -> "${tokens / 1_000_000}M"
        tokens >= 1_000_000 -> String.format("%.1fM", tokens / 1_000_000.0)
        tokens >= 1000 -> if (tokens % 1024 == 0) "${tokens / 1024}K" else "${(tokens + 500) / 1000}K"
        else -> "$tokens"
    }

    /**
     * \u4e00\u4e2a\u6a21\u578b\u529e\u4e8b\u65f6\u7b97\u4e0d\u7b97\u80fd\u770b\u56fe:\u7528\u6237\u5728\u8fd9\u4e2a\u6a21\u578b\u4e0a\u8bf4\u8fc7\u7684([userSaid])\u4e3a\u51c6;\u6ca1\u8bf4\u8fc7\u7684,\u770b\u56fe\u4e5f\u7528\u5b83([usedForVision]:
     * \u9009\u5b83\u5f53\u770b\u56fe\u6a21\u578b,\u6216\u770b\u56fe\u300c\u7528\u4e3b\u6a21\u578b\u300d)\u5c31\u662f\u7528\u6237\u8bf4\u4e86\u5b83\u80fd\u770b;\u90fd\u6ca1\u6709\u624d\u6309 [stored](\u5217\u8868\u5199\u660e\u7684,\u6ca1\u5199\u7684\u662f\u9884\u8bbe\u521d\u503c)\u3002
     */
    fun seesImages(stored: Boolean, userSaid: Boolean?, usedForVision: Boolean): Boolean = userSaid ?: (usedForVision || stored)

    /** \u670d\u52a1\u5546\u7684\u80fd\u529b\u521d\u503c:\u5730\u5740\u5bf9\u5f97\u4e0a\u9884\u8bbe\u7684\u7528\u9884\u8bbe\u7684,\u5426\u5219\u7528\u300c\u81ea\u5b9a\u4e49\u300d\u7684\u3002 */
    fun baseOf(p: Provider): Capabilities = (ProviderPresets.forBaseUrl(p.baseUrl) ?: ProviderPresets.custom).capabilities

    /**
     * \u4e00\u4e2a\u670d\u52a1\u5546\u53ef\u9009\u7684\u5168\u90e8\u6a21\u578b:\u8bb0\u4f4f\u7684\u5217\u8868(\u5408\u5e76\u80fd\u529b\u521d\u503c;\u5df2\u6709\u914d\u7f6e\u7684\u7528\u914d\u7f6e\u91cc\u7684\u80fd\u529b),
     * \u518d\u52a0\u4e0a\u5df2\u6709\u914d\u7f6e\u3001\u4f46\u5217\u8868\u91cc\u6ca1\u6709\u7684\u6a21\u578b(\u4f8b\u5982\u624b\u52a8\u586b\u7684),\u548c\u624b\u586b\u8fc7\u3001\u8fd8\u6ca1\u6709\u914d\u7f6e\u7684([Provider.typedModels])\u3002
     * [includeTts] \u4e3a\u771f\u65f6\u4e5f\u5217\u5217\u8868\u91cc\u5199\u660e Orbit \u4e0d\u4f1a\u8bf4\u7684\u63a5\u53e3\u534f\u8bae\u7684\u6a21\u578b(\u670d\u52a1\u5546\u8be6\u60c5\u8981\u770b\u5b8c\u6574\u76ee\u5f55)\u3002
     * \u7528\u6237\u8bf4\u8fc7\u80fd\u4e0d\u80fd\u770b\u56fe\u7684([Provider.visionOverrides])\u6309\u7528\u6237\u8bf4\u7684\u3002
     */
    fun ofProvider(p: Provider, configs: List<ProviderConfig>, includeTts: Boolean = false): List<ModelOption> =
        listedOf(p, configs, includeTts).mapNotNull { o ->
            val said = p.visionOverrides[o.id] ?: return@mapNotNull o
            o.copy(capabilities = o.capabilities.copy(vision = said), visionByUser = said)
        }

    private fun listedOf(p: Provider, configs: List<ProviderConfig>, includeTts: Boolean): List<ModelOption> {
        val saved = configs.filter { it.providerId == p.id }
        val byModel = saved.associateBy { it.model }
        val base = baseOf(p)
        val listed = merge(p.models.orEmpty(), base, includeUnsupported = includeTts).map { o -> byModel[o.id]?.let { o.copy(capabilities = it.capabilities) } ?: o }
        val rest = saved.filter { c -> listed.none { it.id == c.model } }.map {
            // \u5217\u4e0d\u51fa\u6a21\u578b\u7684\u90a3\u5bb6,\u6a21\u578b\u90fd\u662f\u624b\u586b\u7684;\u6709\u5217\u8868\u7684,\u5217\u8868\u540e\u6765\u6ca1\u4e86\u7684\u90a3\u4e2a\u4e0d\u7b97\u624b\u586b
            val typed = it.model in p.typedModels || p.models?.isEmpty() == true
            ModelOption(it.model, it.capabilities, toolCallsKnown = false, visionKnown = false, contextKnown = false, typed = typed)
        }
        val options = listed + rest
        val knownIds = options.mapTo(mutableSetOf()) { it.id }
        // \u624b\u586b\u8fc7\u3001\u8fd8\u6ca1\u7528\u5728\u54ea\u4e2a\u7528\u9014\u4e0a\u7684(\u6ca1\u6709\u914d\u7f6e):\u7167\u6837\u5217\u51fa\u6765,\u80fd\u529b\u6309\u8fd9\u5bb6\u7684\u521d\u503c
        val typed = p.typedModels.filter { it !in knownIds }.sorted().map {
            ModelOption(it, base, toolCallsKnown = false, visionKnown = false, contextKnown = false, typed = true)
        }
        return options + typed
    }
}

/**
 * \u4ece\u6a21\u578b\u540d\u91cc\u8bfb\u51fa\u7684\u7248\u672c,\u53ea\u7528\u6765\u7ed9\u540c\u4e00\u5bb6\u7684\u6a21\u578b\u6392\u5148\u540e,\u4e0d\u8bc4\u54ea\u4e00\u6863(flash\u3001pro\u3001lite…)\u66f4\u597d\u3002
 * \u6a21\u578b\u540d\u6309 `-` `_` `:` `/` \u7b49\u5207\u6210\u6bb5(\u5c0f\u5199,\u4fdd\u7559\u5c0f\u6570\u70b9):
 * - [numbers] \u662f\u7b2c\u4e00\u4e2a\u50cf\u7248\u672c\u53f7\u7684\u6bb5:1–2 \u4f4d\u6570\u5b57,\u53ef\u5e26\u5c0f\u6570(`2.5`\u3001`3.1`)\u3001\u524d\u9762\u53ef\u5e26\u5b57\u6bcd(`qwen3`\u3001`v3.2`\u3001`k2`\u3001`x4`)\u3001
 *   \u540e\u9762\u53ef\u5e26\u4e00\u4e2a\u5b57\u6bcd(`4o`\u3001`1v`);\u4ee5 b / k / m \u7ed3\u5c3e\u7684\u662f\u53c2\u6570\u91cf\u6216\u4e0a\u4e0b\u6587\u957f\u5ea6(`72b`\u3001`8k`),\u4e0d\u7b97\u3002
 *   \u7d27\u8ddf\u7740\u7684 1–2 \u4f4d\u7eaf\u6570\u5b57\u6bb5\u63a5\u6210\u5c0f\u7248\u672c(`claude-3-5` → 3.5\u3001`seed-1-6` → 1.6)\u3002
 * - [date] \u662f\u5176\u4f59\u7684\u7eaf\u6570\u5b57\u6bb5\u62fc\u6210\u7684\u65e5\u671f\u6216\u5feb\u7167\u53f7:\u6709 4 \u4f4d\u5e74\u4efd\u7684\u6309\u5e74\u6708\u65e5(`-2025-08-07`\u3001`-09-2025`),
 *   \u5426\u5219\u7167\u5199\u7684\u6570(`-0827`\u3001`-20241022`\u3001`-001`;6 \u4f4d\u7684\u5f53\u4f5c\u5e74\u4efd\u4e24\u4f4d\u7684\u65e5\u671f);\u6ca1\u6709\u4e3a null\u3002
 * - [stage]:0 \u6b63\u5f0f\u7248;1 `latest` \u8fd9\u7c7b\u4f1a\u53d8\u7684\u522b\u540d;2 \u9884\u89c8\u3001\u8bd5\u9a8c(`preview`\u3001`exp`\u3001`beta`\u3001`alpha`\u3001`rc`…)\u3002
 * \u7248\u672c\u53f7\u548c\u65e5\u671f\u90fd\u6ca1\u6709\u7684\u8bfb\u4e0d\u51fa([parsed] \u4e3a\u5047)\u3002
 */
internal data class ModelVersion(val numbers: List<Int>, val stage: Int, val date: Long?) {
    val parsed: Boolean get() = numbers.isNotEmpty() || date != null

    companion object {
        /** \u8bfb\u5f97\u51fa\u7684\u5728\u524d;\u7248\u672c\u5927\u7684\u5728\u524d;\u540c\u7248\u672c\u6b63\u5f0f\u7248\u3001\u522b\u540d\u3001\u9884\u89c8\u4f9d\u6b21;\u6ca1\u5199\u65e5\u671f\u7684(\u591a\u534a\u6307\u5411\u6700\u65b0\u7684\u5feb\u7167)\u5728\u524d,\u518d\u6309\u65e5\u671f\u65b0\u7684\u5728\u524d\u3002 */
        val NEWEST_FIRST: Comparator<ModelVersion> = Comparator { a, b ->
            when {
                a.parsed != b.parsed -> if (a.parsed) -1 else 1
                !a.parsed -> 0
                else -> compareNumbers(b.numbers, a.numbers).takeIf { it != 0 }
                    ?: a.stage.compareTo(b.stage).takeIf { it != 0 }
                    ?: compareValues(b.date ?: Long.MAX_VALUE, a.date ?: Long.MAX_VALUE)
            }
        }

        fun of(id: String): ModelVersion {
            val parts = id.lowercase().split(Regex("[^a-z0-9.]+")).filter { it.isNotEmpty() }
            var numbers = emptyList<Int>()
            var at = -1
            for ((i, p) in parts.withIndex()) {
                val m = VERSION.matchEntire(p) ?: continue
                if (m.groupValues[3] in SIZE_SUFFIXES) continue
                numbers = m.groupValues[2].split('.').map { it.toInt() }
                at = i
                break
            }
            var end = at + 1
            if (at >= 0 && numbers.size == 1) {
                // \u7528\u6a2a\u7ebf\u5206\u5f00\u7684\u5c0f\u7248\u672c:claude-3-5\u3001seed-1-6
                while (end < parts.size && numbers.size < 3 && MINOR.matches(parts[end])) numbers = numbers + parts[end++].toInt()
            }
            val rest = parts.filterIndexed { i, _ -> i < at || i >= end }
            val stage = when {
                rest.any { p -> PRE_RELEASE.any { p.startsWith(it) } } -> 2
                "latest" in rest -> 1
                else -> 0
            }
            return ModelVersion(numbers, stage, dateOf(rest.filter { p -> p.all { it.isDigit() } }))
        }

        private fun dateOf(digits: List<String>): Long? {
            if (digits.isEmpty()) return null
            val year = digits.firstOrNull { it.length == 4 && it.toInt() in 1990..2099 }
            if (year != null) {
                val md = (digits - year).take(2).map { it.take(2).toLong() }
                return year.toLong() * 10_000 + (md.getOrNull(0) ?: 0) * 100 + (md.getOrNull(1) ?: 0)
            }
            val joined = digits.joinToString("").take(14)
            return if (digits.size == 1 && joined.length == 6) 20_000_000 + joined.toLong() else joined.toLong()
        }

        private fun compareNumbers(a: List<Int>, b: List<Int>): Int {
            for (i in 0 until maxOf(a.size, b.size)) {
                val c = (a.getOrNull(i) ?: 0).compareTo(b.getOrNull(i) ?: 0)
                if (c != 0) return c
            }
            return 0
        }

        private val VERSION = Regex("([a-z]*)((?:0|[1-9]\\d?)(?:\\.\\d{1,3})*)([a-z]?)")
        private val MINOR = Regex("[1-9]?\\d")
        private val SIZE_SUFFIXES = setOf("b", "k", "m")
        private val PRE_RELEASE = listOf("preview", "exp", "beta", "alpha", "rc", "dev", "test")
    }
}

/** \u670d\u52a1\u5546\u7684\u5f52\u7ec4\u89c4\u5219\u548c\u663e\u793a\u540d:\u540c\u4e00\u63a5\u53e3\u7c7b\u578b\u3001\u540c\u4e00\u5730\u5740\u3001\u540c\u4e00\u540d\u5b57\u7b97\u540c\u4e00\u4e2a\u670d\u52a1\u5546\u3002 */
object ProviderConnection {
    fun keyOf(kind: ProviderConfig.Kind, baseUrl: String, name: String) = "${kind.name}|${normalizeUrl(baseUrl)}|${name.trim()}"

    /** \u6ca1\u8d77\u540d\u5b57\u7684\u7528\u5730\u5740\u7684\u4e3b\u673a\u540d\u3002 */
    fun displayName(c: ProviderConfig): String = c.name.ifBlank { nameForUrl(c.baseUrl) }

    fun nameForUrl(baseUrl: String): String =
        ProviderPresets.forBaseUrl(baseUrl)?.label ?: baseUrl.trim().toHttpUrlOrNull()?.host ?: baseUrl.trim()

    fun normalizeUrl(url: String) = url.trim().trimEnd('/')
}
