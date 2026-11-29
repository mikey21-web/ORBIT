package com.orbit.assistant.chat.ui

import com.orbit.assistant.core.agent.QuoteMessage
import com.orbit.assistant.core.agent.AttachedPage
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.uiLocale
import com.orbit.assistant.i18n.trPlural

/** \u5bf9\u8bdd\u9875\u4e0a\u6309\u72b6\u6001\u7b97\u51fa\u6765\u7684\u6587\u5b57;\u4e0d\u78b0\u754c\u9762,\u5355\u6d4b\u76f4\u63a5\u6d4b\u3002 */
object ChatCopy {
    /** \u7a7a\u5bf9\u8bdd\u7684\u95ee\u5019,\u6309\u65f6\u6bb5\u3002 */
    fun greeting(hour: Int): String = when (hour) {
        in 5..10 -> tr(R.string.chat_greeting_morning)
        in 11..12 -> tr(R.string.chat_greeting_noon)
        in 13..17 -> tr(R.string.chat_greeting_afternoon)
        in 18..22 -> tr(R.string.chat_greeting_evening)
        else -> tr(R.string.chat_greeting_night)
    }

    val EMPTY_PROMPT get() = tr(R.string.chat_empty_prompt)
    /** \u7a7a\u5bf9\u8bdd\u91cc\u7684\u4e00\u53e5\u4ef7\u503c\u4e3b\u5f20:\u8bf4\u660e Orbit \u80fd\u5e72\u561b\u3002 */
    val EMPTY_VALUE get() = tr(R.string.chat_empty_value)

    /** \u5185\u7f6e\u793a\u4f8b\u7684\u7c7b\u578b,\u51b3\u5b9a\u5361\u7247\u4e0a\u7528\u54ea\u4e2a App \u7684\u56fe\u6807\u3002 */
    enum class ExampleKind { Web, Follow, GroupChat, Share, Alarm, Schedule }
    data class Example(val kind: ExampleKind, val title: String, val prompt: String, val blurb: String? = null)

    /** \u754c\u9762\u662f\u4e0d\u662f\u4e2d\u6587\u3002\u4e2d\u6587\u754c\u9762\u7684\u63a8\u5e7f\u5361\u7528\u56fd\u5185 App(\u5c0f\u7ea2\u4e66\u3001\u5fae\u4fe1),\u5176\u4ed6\u8bed\u8a00\u7528\u6d77\u5916\u7684\u3002 */
    private fun chineseUi(): Boolean = uiLocale().language == "zh"

    /**
     * \u7a7a\u5bf9\u8bdd\u9876\u90e8\u7684\u63a8\u5e7f\u5361,\u5199\u6b7b\u5728\u8fd9\u91cc,\u6bcf\u6b21\u6309\u5f53\u524d\u754c\u9762\u8bed\u8a00\u53d6,\u70b9\u4e86\u586b\u8fdb\u53bb\u7684\u4e5f\u662f\u5f53\u524d\u8bed\u8a00\u3002
     * \u4e2d\u6587:GitHub star\u3001\u5c0f\u7ea2\u4e66\u5173\u6ce8\u3001\u5fae\u4fe1\u7fa4\u603b\u7ed3;\u5176\u4ed6\u8bed\u8a00:GitHub star\u3001X \u5173\u6ce8\u3001\u628a Orbit \u5206\u4eab\u7ed9\u670b\u53cb\u3002
     * \u7528\u6237\u81ea\u5df1\u52a0\u7684\u4efb\u52a1\u4e0d\u5728\u8fd9\u91cc,\u5728\u8f93\u5165\u6846\u52a0\u53f7\u9762\u677f\u91cc\u3002
     */
    val promos get() = listOf(
        Example(ExampleKind.Web, tr(R.string.chat_example_github_star_title), tr(R.string.chat_example_github_star), tr(R.string.chat_example_github_star_blurb)),
        Example(ExampleKind.Follow, tr(R.string.chat_example_follow_title), tr(R.string.chat_example_follow), tr(R.string.chat_example_follow_blurb)),
        if (chineseUi()) Example(ExampleKind.GroupChat, tr(R.string.chat_example_group_summary_title), tr(R.string.chat_example_group_summary), tr(R.string.chat_example_group_summary_blurb))
        else Example(ExampleKind.Share, tr(R.string.chat_example_share_title), tr(R.string.chat_example_share), tr(R.string.chat_example_share_blurb)),
    )

    /**
     * \u63a8\u8350\u4efb\u52a1(\u52a0\u53f7\u9762\u677f\u91cc\u90a3\u4efd)\u7b2c\u4e00\u6b21\u521d\u59cb\u5316\u7528\u7684\u5185\u5bb9\u3002\u53ea\u5728\u672c\u673a\u8fd8\u6ca1\u6709\u4fdd\u5b58\u8fc7\u65f6\u7528\u4e00\u6b21,
     * \u4e4b\u540e\u5c31\u662f\u7528\u6237\u81ea\u5df1\u7684\u5217\u8868,\u4e0d\u4f1a\u56e0\u4e3a\u6362\u8bed\u8a00\u6216\u5347\u7ea7\u88ab\u52a0\u56de\u6765\u3002
     */
    val examples get() = listOf(
        Example(ExampleKind.Alarm, tr(R.string.chat_example_alarms_title), tr(R.string.chat_example_alarms)),
        Example(ExampleKind.Schedule, tr(R.string.chat_example_schedule_title), tr(R.string.chat_example_schedule)),
    )

    fun recommendationSeeds(): List<Pair<String, String>> = examples.map { it.title to it.prompt }

    /**
     * \u66fe\u7ecf\u653e\u8fdb\u63a8\u8350\u4efb\u52a1\u3001\u73b0\u5728\u4e0d\u653e\u4e86\u7684\u793a\u4f8b:PDF \u603b\u7ed3,\u8fd8\u6709\u632a\u5230\u9876\u90e8\u63a8\u5e7f\u5361\u5199\u6b7b\u7684\u90a3\u4e09\u6761\u3002
     * \u5347\u7ea7\u65f6\u628a\u7528\u6237\u6ca1\u52a8\u8fc7\u7684\u4ece\u63a8\u8350\u5217\u8868\u91cc\u6e05\u6389;\u6539\u8fc7\u7684\u7559\u7740——\u90a3\u5df2\u7ecf\u662f\u7528\u6237\u81ea\u5df1\u7684\u4efb\u52a1\u4e86\u3002
     * \u5f53\u521d\u662f\u6309\u90a3\u65f6\u7684\u754c\u9762\u8bed\u8a00\u5b58\u7684,\u6240\u4ee5\u6bcf\u79cd\u8bed\u8a00\u7684\u539f\u6587\u90fd\u6bd4\u4e00\u904d\u3002
     */
    fun retiredRecommendationSeeds(context: android.content.Context): List<Pair<String, String>> {
        val ids = listOf(
            R.string.chat_example_pdf_title to R.string.chat_example_pdf,
            R.string.chat_example_github_star_title to R.string.chat_example_github_star,
            R.string.chat_example_follow_title to R.string.chat_example_follow,
            R.string.chat_example_group_summary_title to R.string.chat_example_group_summary,
        )
        return com.orbit.assistant.i18n.AppLanguage.entries.mapNotNull { it.tag }.flatMap { tag ->
            val config = android.content.res.Configuration(context.resources.configuration)
            config.setLocale(java.util.Locale.forLanguageTag(tag))
            val res = context.createConfigurationContext(config).resources
            ids.mapNotNull { (t, p) -> runCatching { res.getString(t) to res.getString(p) }.getOrNull() }
        }.distinct()
    }

    /** \u5bf9\u8bdd\u9875\u9876\u680f\u7684\u6807\u9898:\u56fa\u5b9a\u662f App \u540d;\u526f\u6807\u9898\u8bf4\u6b64\u523b\u5728\u505a\u4ec0\u4e48\u3002 */
    const val APP_TITLE = "Orbit"

    /** \u5bf9\u8bdd\u7684\u540d\u5b57:\u7b2c\u4e00\u53e5\u8bdd(\u53ea\u53d6\u7b2c\u4e00\u884c,\u9644\u4ef6\u90a3\u51e0\u884c\u4e0d\u7b97;\u53ea\u53d1\u4e86\u5c4f\u5e55\u65f6\u662f\u300c\u4f60\u6b64\u523b\u7684\u5c4f\u5e55\u300d);\u7a7a\u5bf9\u8bdd\u4e3a\u7a7a\u3002\u4fa7\u680f\u91cc\u7528\u5b83\u79f0\u547c\u5bf9\u8bdd\u3002 */
    fun title(exchanges: List<Exchange>): String =
        exchanges.firstOrNull { it.goal.isNotBlank() }?.goal?.let(::plainTitle).orEmpty()

    /**
     * \u4e00\u53e5\u7528\u6237\u7684\u8bdd\u5f53\u6807\u9898\u600e\u4e48\u5199:\u53bb\u6389\u7f51\u9875\u8bf4\u660e([AttachedPage])\u3001\u5f15\u7528([QuoteMessage])\u3001\u9644\u4ef6\u90a3\u51e0\u884c(\u53ea\u53d1\u4e86\u9644\u4ef6\u65f6\u662f\u300c\u7167\u7247\u300d\u300c\u5408\u540c.pdf\u300d\u4e4b\u7c7b)\u548c\u5c4f\u5e55\u90a3\u4e00\u884c(\u53ea\u53d1\u4e86\u5c4f\u5e55\u65f6\u662f\u300c\u4f60\u6b64\u523b\u7684\u5c4f\u5e55\u300d),
     * \u53ea\u53d6\u7b2c\u4e00\u884c\u3002
     */
    fun plainTitle(text: String): String =
        ScreenCopy.plain(AttachmentMessage.plain(QuoteMessage.words(AttachedPage.words(text)))).lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()

    /**
     * \u5206\u652f\u7684\u6807\u9898:\u6e90\u6807\u9898(\u6216\u7b2c\u4e00\u53e5\u8bdd)\u540e\u9762\u52a0\u672c\u5730\u5316\u540e\u7f00,\u603b\u957f\u4e0d\u8d85\u8fc7 [max] \u5b57\u3002
     * \u622a\u7684\u662f\u6e90\u6807\u9898,\u540e\u7f00\u7559\u7740;\u6309\u7801\u70b9\u622a,\u4e0d\u4f1a\u628a emoji \u622a\u6210\u534a\u4e2a\u3002
     */
    fun branchTitle(base: String, suffix: String, max: Int = 24): String {
        val room = (max - suffix.length).coerceAtLeast(0)
        var end = 0
        var taken = 0
        while (end < base.length && taken < room) {
            end += Character.charCount(base.codePointAt(end))
            taken++
        }
        return base.substring(0, end).trimEnd() + suffix
    }

    enum class Tone { Accent, Warn, Ok }

    /** \u9876\u680f\u526f\u6807\u9898:\u8fd9\u4e2a\u5bf9\u8bdd\u7559\u7740\u4e00\u9875\u5728\u540e\u53f0\u8fd0\u884c(\u6ca1\u6709\u4efb\u52a1\u5728\u8dd1\u65f6)\u3002 */
    val KEPT_PAGE: String get() = tr(R.string.kept_chat_sub)

    /** \u9876\u680f\u526f\u6807\u9898:\u6b63\u5728\u505a\u4ec0\u4e48(\u5f3a\u8c03\u8272)\u6216\u7b49\u4f60(\u6a59\u8272);\u6ca1\u6709\u4efb\u52a1\u5728\u8dd1\u65f6\u4e3a null\u3002[place] \u662f\u6b63\u5728\u64cd\u4f5c\u7684 App \u6216\u7f51\u7ad9\u3002 */
    fun subtitle(ex: Exchange?, place: String?): Pair<String, Tone>? = when (ex?.status) {
        null -> null
        ExchangeStatus.Working -> (if (place.isNullOrBlank()) tr(R.string.chat_working) else tr(R.string.chat_working_on, place)) to Tone.Accent
        ExchangeStatus.WaitingUnlock -> tr(R.string.chat_wait_unlock) to Tone.Warn
        is ExchangeStatus.Queued -> tr(R.string.chat_queued) to Tone.Accent
        is ExchangeStatus.NeedsTakeover, is ExchangeStatus.NeedsInput,
        is ExchangeStatus.NeedsConfirmation, is ExchangeStatus.Paused -> tr(R.string.chat_waiting_for_you) to Tone.Warn
        else -> null
    }

    /** \u8fdb\u5ea6\u90a3\u4e00\u884c:\u5728\u8dd1\u65f6\u662f\u6b64\u523b\u7684\u8fdb\u5c55,\u505c\u4e0b\u6765\u7b49\u4f60\u65f6\u662f\u300c\u5df2\u6682\u505c\u300d\u3002 */
    fun progressLine(ex: Exchange): String =
        if (paused(ex.status)) tr(R.string.chat_paused) else liveLine(ex) ?: tr(R.string.chat_working)

    /** \u4efb\u52a1\u505c\u4e0b\u6765\u7b49\u4f60(\u8981\u4f60\u5904\u7406\u3001\u56de\u7b54\u3001\u540c\u610f\u3001\u89e3\u9501\u3001\u70b9\u7ee7\u7eed)\u3002 */
    fun paused(status: ExchangeStatus): Boolean =
        status is ExchangeStatus.NeedsTakeover || status is ExchangeStatus.NeedsInput ||
            status is ExchangeStatus.NeedsConfirmation || status is ExchangeStatus.Paused || status == ExchangeStatus.WaitingUnlock

    /** \u8fdb\u5ea6\u884c\u53f3\u8fb9\u7684\u7528\u65f6:\u300c0:24\u300d\u300c12:05\u300d\u300c1:02:03\u300d\u3002 */
    fun clock(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        val h = s / 3600
        val m = s % 3600 / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }

    /** \u5728\u8dd1\u65f6\u6b65\u9aa4\u53ea\u5217\u6700\u8fd1\u8fd9\u51e0\u6b65,\u524d\u9762\u7684\u6536\u6210\u4e00\u884c\u300c\u524d\u9762\u8fd8\u6709 n \u6b65\u300d,\u70b9\u5f00\u770b\u5168\u90e8\u3002 */
    const val VISIBLE_STEPS = 5

    fun earlierSteps(n: Int) = trPlural(R.plurals.chat_earlier_steps, n)

    /** \u5728\u540e\u53f0\u64cd\u4f5c\u624b\u673a\u65f6\u6b65\u9aa4\u4e0b\u9762\u90a3\u884c\u5c0f\u5b57\u3002 */
    val BACKGROUND_NOTE get() = tr(R.string.chat_background_note)

    /**
     * \u4e00\u4e2a\u52a8\u4f5c\u7684\u7ed3\u679c(\u8bb0\u5f55\u91cc\u7684 effect \u4ee3\u53f7 → \u7ed9\u4eba\u770b\u7684\u4e00\u53e5\u8bdd)\u3002\u9519\u8bef\u7801\u53ea\u5bf9\u5f00\u53d1\u6709\u610f\u4e49,
     * \u7ed9\u4eba\u770b\u7684\u4e00\u5f8b\u8bf4\u300c\u6ca1\u6210\u529f\u300d;\u6309\u89c4\u77e9\u6ca1\u6536\u7684\u90a3\u51e0\u79cd\u9664\u5916([declinedLabel])\u3002\u8fd0\u884c\u8fc7\u7a0b\u9875\u7528\u7684\u662f\u540c\u4e00\u4efd\u8bf4\u6cd5\u3002
     */
    fun effectLabel(effect: String?): String = when (effect) {
        "changed", "done", "place_changed" -> tr(R.string.result_effective)
        "small_change" -> tr(R.string.effect_small_change)
        "unchanged", "no_effect" -> tr(R.string.result_unchanged)
        "completed" -> tr(R.string.result_completed)
        null, "" -> ""
        else -> declinedLabel(effect) ?: tr(R.string.step_failed)
    }

    /**
     * \u5199\u8bb0\u5fc6\u3001\u5b58\u6280\u80fd\u3001\u6539\u8d44\u6599\u65f6\u6309\u89c4\u77e9\u6ca1\u6536(\u4e0d\u662f\u7528\u6237\u4eb2\u53e3\u8bf4\u7684\u3001\u654f\u611f\u3001\u6ca1\u660e\u786e\u8981\u6539\u5220):\u8fd9\u4e0d\u662f\u51fa\u4e86\u6545\u969c,
     * \u5199\u300c\u6ca1\u6210\u529f\u300d\u4f1a\u8ba9\u4eba\u4ee5\u4e3a\u574f\u4e86\u3002\u8bf4\u6e05\u6ca1\u6536\u548c\u539f\u56e0;\u522b\u7684\u9519\u8bef\u7801\u8fd4\u56de null\u3002
     */
    fun declinedLabel(code: String?): String? = when (code) {
        "quote_not_from_user", "content_not_from_user" -> tr(R.string.step_declined_not_said)
        "inference_not_requested" -> tr(R.string.step_declined_not_requested)
        "sensitive" -> tr(R.string.step_declined_sensitive)
        "edit_not_requested" -> tr(R.string.step_declined_not_asked)
        else -> null
    }

    /** \u70b9\u5f00\u4e00\u6b65\u540e\u6bcf\u4ef6\u4e8b\u4e00\u884c:\u505a\u4e86\u4ec0\u4e48 · \u5bf9\u4ec0\u4e48 · \u7ed3\u679c(\u7ed3\u679c\u4e3a\u7a7a\u65f6\u4e0d\u5199)\u3002 */
    fun actionLine(a: StepAction): String =
        listOfNotNull(a.label, a.target?.takeIf(String::isNotBlank), effectLabel(a.effect).takeIf(String::isNotBlank)).joinToString(" · ")

    fun placeholder(mode: ComposerMode, hasHistory: Boolean): String = when (mode) {
        ComposerMode.Busy -> tr(R.string.chat_placeholder_busy)
        ComposerMode.Answer -> tr(R.string.chat_placeholder_answer)
        ComposerMode.Idle -> if (hasHistory) tr(R.string.chat_placeholder_more) else EMPTY_PROMPT
    }

    /** \u80fd\u6309\u4f4f\u8bf4\u8bdd\u65f6\u7684\u5c45\u4e2d\u7070\u5b57:\u544a\u8bc9\u4eba\u80fd\u6309\u4f4f\u8bf4\u3001\u70b9\u4e00\u4e0b\u6253\u5b57;\u4efb\u52a1\u5728\u8dd1\u65f6\u8bf4\u7684\u5c31\u662f\u8865\u5145\u6d88\u606f\u3002 */
    fun voicePlaceholder(mode: ComposerMode): String = when (mode) {
        ComposerMode.Busy -> tr(R.string.voice_placeholder_busy)
        ComposerMode.Answer -> tr(R.string.voice_placeholder_answer)
        ComposerMode.Idle -> tr(R.string.voice_placeholder_idle)
    }
}
