package com.orbit.assistant.settings.ui

import com.orbit.assistant.core.model.usage.UsageLedger
import com.orbit.assistant.core.model.usage.UsageSnapshot

data class UsageCostSummary(
    val tokens: Long,
    val usd: Double,
    val priced: Boolean,
)

private data class Price(
    val input: Double,
    val output: Double,
    val cached: Double? = null,
)

fun usageCostLast7Days(
    snapshot: UsageSnapshot,
    nowMs: Long = System.currentTimeMillis(),
): UsageCostSummary {
    val cutoff = nowMs - 7L * 24L * UsageLedger.HOUR_MS
    var tokens = 0L
    var usd = 0.0
    var priced = false
    for (row in snapshot.rows) {
        if (row.hour * UsageLedger.HOUR_MS < cutoff) continue
        val input = row.counts.input.coerceAtLeast(0L)
        val cached = row.counts.cached.coerceIn(0L, input)
        val output = row.counts.output.coerceAtLeast(0L)
        tokens += input + output
        val provider = snapshot.providerNames[row.key.providerId].orEmpty()
        val price = priceFor(provider, row.key.model) ?: continue
        priced = true
        usd += ((input - cached) * price.input + cached * (price.cached ?: price.input) + output * price.output) / 1_000_000.0
    }
    return UsageCostSummary(tokens, usd, priced)
}

private fun priceFor(provider: String, model: String): Price? {
    val p = provider.lowercase()
    val m = model.lowercase()
    return when {
        "deepseek" in p || "deepseek" in m -> when {
            "reasoner" in m -> Price(0.55, 2.19, 0.14)
            else -> Price(0.27, 1.10, 0.027)
        }
        "gpt-4o-mini" in m -> Price(0.15, 0.60, 0.075)
        "gpt-4.1-mini" in m -> Price(0.40, 1.60, 0.10)
        "gpt-4.1" in m -> Price(2.00, 8.00, 0.50)
        "gpt-4o" in m -> Price(2.50, 10.00, 1.25)
        "gpt-3.5" in m -> Price(0.50, 1.50)
        "o3-mini" in m -> Price(1.10, 4.40, 0.55)
        "o3" in m || "o4" in m -> Price(2.00, 8.00, 0.50)
        "claude-3-5-haiku" in m || "claude-3.5-haiku" in m -> Price(0.80, 4.00, 0.08)
        "claude" in m -> Price(3.00, 15.00, 0.30)
        "gemini-2.0-flash" in m -> Price(0.10, 0.40)
        "gemini" in m -> Price(1.25, 5.00)
        else -> null
    }
}
