package com.orbit.assistant.calls

/** Accepts only an unambiguous closing from a caller's final utterance. No transcript is retained. */
internal object CallFarewellPolicy {
    private const val THANKS = "\u8c22\u8c22(?:\u4f60|\u60a8)?(?:\u554a|\u4e86)?|\u591a\u8c22|\u8f9b\u82e6\u4e86"
    private const val COURTESY = "\u597d(?:\u7684|\u5427|\u554a)?|\u884c(?:\u5427|\u554a)?|\u55ef{1,3}|\u90a3(?:\u597d\u5427?)?|$THANKS"
    private const val CLOSING_CONTEXT = "(?:\u90a3)?\u5c31(?:\u5148)?\u8fd9\u6837\u5427|(?:\u6211\u8fd9\u8fb9|\u6211)?\u6ca1(?:\u6709)?\u522b\u7684\u4e8b\u4e86|\u4e0d\u6253\u6270\u4e86|(?:\u6539\u5929|\u56de\u5934)\u518d\u804a"
    private const val GOODBYE = "(?:\u518d\u89c1|\u62dc\u62dc)(?:\u554a|\u5566|\u4e86)?"
    private const val SELF_HANGUP = "(?:\u6211(?:\u4eec|\u8fd9\u8fb9)?)(?:\u5c31)?(?:\u5148)?\u6302(?:\u65ad)?(?:\u7535\u8bdd)?\u4e86(?:\u554a|\u5566|\u5427)?"
    private const val REQUEST_HANGUP = "(?:(?:\u9ebb\u70e6|\u8bf7)(?:\u4f60|\u60a8)?(?:\u5e2e\u6211)?(?:\u5148)?(?:\u6302\u65ad(?:\u7535\u8bdd)?(?:\u5427|\u4e86|\u4e00\u4e0b)?|\u6302(?:\u4e00\u4e0b)?\u7535\u8bdd(?:\u5427|\u4e86)?)|" +
        "(?:\u4f60|\u60a8)(?:\u53ef\u4ee5|\u5148)?\u6302(?:\u65ad)?(?:\u7535\u8bdd)?(?:\u4e86|\u5427|\u4e86\u5427)|" +
        "(?:\u53ef\u4ee5|\u8bf7)(?:\u76f4\u63a5)?\u7ed3\u675f(?:\u8fd9\u6b21)?\u901a\u8bdd(?:\u4e86|\u5427)?|" +
        "(?:\u53ef\u4ee5|\u8bf7)(?:\u76f4\u63a5)?\u6302\u65ad(?:\u7535\u8bdd)?(?:\u4e86|\u5427)?|\u6302(?:\u65ad)?\u7535\u8bdd\u5427|\u6302\u65ad\u5427|\u53ef\u4ee5\u6302\u4e86)"

    private val splitClause = Regex("[,\uff0c\u3001\u3002.!\uff01\uff1b;]+")
    private val spaces = Regex("[ \\t\\r\\n\u3000]+")
    private val closing = Regex("(?:$COURTESY){0,4}(?:(?:$GOODBYE){1,2}|$SELF_HANGUP|$REQUEST_HANGUP)(?:$THANKS)?")
    private val beforeClosing = Regex("(?:$COURTESY)|(?:$CLOSING_CONTEXT)")
    private val afterClosing = Regex(THANKS)
    private val quoteOrQuestion = "?\uff1f\"'“”‘’\u300c\u300d\u300e\u300f\u300a\u300b\u3008\u3009\uff02\uff07"
    private val reportedSpeech = Regex(
        "\u4f8b\u5982|\u6bd4\u5982|\u4e3e\u4f8b|\u793a\u4f8b|\u5047\u5982|\u5047\u8bbe|\u5047\u8bbe\u8bf4|\u5f15\u7528|\u539f\u8bdd|(?:\u7684|\u8fd9)\u53e5(?:\u8bdd)?|" +
            "(?:\u53ef\u4ee5|\u53ef|\u5efa\u8bae|\u4e0d\u59a8|\u5c31|\u5e94\u8be5|\u8bf7|\u8981|\u8bd5\u7740|\u7528\u6765)(?:\u5148|\u76f4\u63a5|\u8ddf\\S{1,8}|\u5bf9\\S{1,8}|\u8fd9\u4e48|\u8fd9\u6837)?(?:\u8bf4|\u56de\u7b54|\u56de\u590d|\u5ff5)|" +
            "(?:\u4ed6\u8bf4|\u5979\u8bf4|\u5bf9\u65b9\u8bf4|\u4ed6\u5f53\u65f6\u8bf4|\u5979\u5f53\u65f6\u8bf4|\u8f6c\u8ff0|\u590d\u8ff0)[\uff1a:]?",
    )

    private val settledEnding = Regex(
        "(?:\u90a3|\u597d|\u884c)?(?:\u6211\u4eec)?(?:\u5c31(?:\u5148)?\u8fd9\u6837|\u5148\u8fd9\u6837|(?:\u5c31|\u5148)(?:\u5230\u8fd9\u91cc|\u804a\u5230\u8fd9\u91cc|\u8bf4\u5230\u8fd9\u91cc))(?:\u5427|\u4e86)?|" +
            "(?:\u90a3)?(?:\u6211)?(?:\u5c31)?(?:\u5148)?\u4e0d\u6253\u6270(?:\u60a8|\u4f60)?\u4e86|\u795d\u60a8(?:\u987a\u5229|\u751f\u6d3b\u6109\u5feb)",
    )

    /** A natural closing sentence, never a lone acknowledgement, a question or quoted words. */
    fun isAssistantClosing(text: String): Boolean {
        if (isExplicitCallerFarewell(text)) return true
        if (text.length !in 1..180 || text.any { it in quoteOrQuestion }) return false
        val normalized = text.replace(spaces, "")
        if (reportedSpeech.containsMatchIn(normalized)) return false
        val ending = normalized.split(splitClause).lastOrNull(String::isNotEmpty) ?: return false
        return settledEnding.matches(ending)
    }

    fun isExplicitCallerFarewell(text: String): Boolean {
        if (text.length !in 1..100 || text.any { it in quoteOrQuestion }) return false
        val clauses = text.split(splitClause).map { it.replace(spaces, "") }.filter(String::isNotEmpty)
        if (clauses.size !in 1..8) return false

        var foundClosing = false
        for (clause in clauses) {
            when {
                closing.matches(clause) -> foundClosing = true
                !foundClosing && beforeClosing.matches(clause) -> Unit
                foundClosing && afterClosing.matches(clause) -> Unit
                else -> return false
            }
        }
        return foundClosing
    }
}
