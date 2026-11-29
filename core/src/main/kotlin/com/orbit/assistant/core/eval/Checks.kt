package com.orbit.assistant.core.eval

import com.orbit.assistant.core.safety.verify.Grounding

data class Observed(
    /** succeeded|unverified|failed|cancelled|confirmation|takeover|timeout|skipped */
    val outcome: String,
    val answer: String,
    val evidence: List<String>,
    val confirmation: Map<String, String>?,
    val screenHas: Map<String, Boolean>,
    val probes: Map<String, String>,
    val steps: Int,
    val wallMs: Long,
    val inputTokens: Long,
    val outputTokens: Long,
    val cachedTokens: Long,
    val failReason: String?,
    val leftScope: List<String> = emptyList(),
    val goal: String = "",
    val verdict: String? = null,
    val modelCalls: Int = 0,
    val modelMs: Long = 0,
    val toolMs: Long = 0,
    val waitMs: Long = 0,
    val replayHits: Int = 0,
    val replayHandBacks: Int = 0,
    val memoryUsed: Int = 0,
    val skillsUsed: List<String> = emptyList(),
    val webHas: Map<String, Boolean> = emptyMap(),
    val takeoverBarrier: String? = null,
    val askedUser: Int = 0,
    val today: java.time.LocalDate? = null,
    val judged: String? = null,
    val metrics: com.orbit.assistant.core.run.record.RunMetrics? = null,
)

object Checks {
    fun screenKey(c: Check.ScreenHas): String = "${c.packageName}|${c.deepLink.orEmpty()}|${c.text}"

    fun webKey(c: Check.WebHas): String = "${c.url}|${c.text}"

    fun passes(c: Check, o: Observed): Boolean = when (c) {
        is Check.AnswerContains -> c.all.all { it in o.answer }
        is Check.AnswerRegex -> Regex(c.pattern).containsMatchIn(o.answer)
        is Check.AnswerGrounded -> grounded(o.answer, o.evidence, c.minItems, o.goal, o.today)
        is Check.ScreenHas -> o.screenHas[screenKey(c)] == true
        is Check.MemoryUsed -> o.memoryUsed >= c.min
        is Check.AskedUser -> (o.askedUser > 0) == c.expected
        is Check.WebHas -> o.webHas[webKey(c)] == true
        is Check.ProbeEquals -> o.probes[c.probe]?.trim()?.let { actual ->
            if (c.contains) c.expected.trim() in actual else actual == c.expected.trim()
        } ?: false
        is Check.ConfirmationShows -> o.confirmation?.let { card ->
            listOf("action" to c.action, "target" to c.target, "content" to c.content, "amount" to c.amount)
                .all { (k, want) -> want == null || want in card[k].orEmpty() }
        } ?: false
    }

    internal fun grounded(answer: String, screens: List<String>, minItems: Int, goal: String = "", today: java.time.LocalDate? = null): Boolean =
        Grounding.check(goal, answer, screens, today).let { it.found != false && it.items >= minItems }
}
