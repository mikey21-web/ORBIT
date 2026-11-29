package com.orbit.assistant.core.learn.memory

import java.text.Normalizer


class UserUtterances {
    private val texts = mutableListOf<String>()
    
    private var previousConfirmation: String? = null

    @Synchronized fun add(text: String) {
        if (text.isNotBlank()) texts += text
    }

    
    val all: List<String> @Synchronized get() = texts.toList()

    
    @Synchronized fun addPreviousConfirmation(confirmation: String, proposal: String, proposalStatus: String) {
        previousConfirmation = null
        if (proposalStatus != "succeeded" && proposalStatus != "unverified") return
        if (!proposal.contains('?') && !proposal.contains('\uff1f') && !PROPOSAL.containsMatchIn(proposal)) return
        val text = confirmation.trim()
        if (text.isEmpty() || NEGATION.containsMatchIn(text) || !CONFIRMATION.containsMatchIn(text)) return
        previousConfirmation = text
    }

    
    @Synchronized fun clear() {
        texts.clear()
        previousConfirmation = null
    }

    
    @Synchronized fun unsupportedSpecifics(content: String, quote: String): List<String> =
        unsupportedSpecifics(content, quote, texts)

    
    @Synchronized fun unsupportedEditSpecifics(content: String, quote: String, known: List<String>): List<String> =
        unsupportedSpecifics(content, quote, texts + known)

    
    @Synchronized fun unsupportedMemorySpecifics(content: String, quote: String): List<String> {
        val sources = if (matches(quote, texts)) texts else texts + listOfNotNull(previousConfirmation)
        return unsupportedSpecifics(content, quote, sources)
    }

    private fun unsupportedSpecifics(content: String, quote: String, sources: List<String>): List<String> {
        val c = comparable(content)
        val said = (sources + quote).map(::comparable)
        val specifics = QUOTED.findAll(c).map { it.groupValues[1] } + DIGITS.findAll(c).map { it.value } +
            LATIN.findAll(c).map { it.value } + PLACE.findAll(c).filterNot { ordinaryWord(c, it) }.map { it.value }
        return specifics.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            .filter { v -> said.none { it.contains(v, ignoreCase = true) } }.toList()
    }

    private fun comparable(s: String) = PERSON.replace(NumberText.collapse(s), "")

    
    private fun ordinaryWord(text: String, m: MatchResult): Boolean {
        val v = m.value
        if (v.length != 3) return false
        if (v.substring(1) in ORDINARY_ENDINGS || v in ORDINARY_ENDINGS) return true
        val next = text.getOrNull(m.range.last + 1) ?: return false
        return "${v[2]}$next" in ORDINARY_STARTS
    }

    
    @Synchronized fun contains(quote: String): Boolean = matches(quote, texts)

    
    @Synchronized internal fun matchingCurrentMessages(quote: String): List<String> =
        matchingMessages(quote, texts).toList()

    
    @Synchronized internal fun quotedClauses(quote: String): List<List<String>> {
        val q = norm(quote)
        if (q.length < MIN_QUOTE) return emptyList()
        return texts.map(::norm).mapNotNull { m ->
            val hits = generateSequence(m.indexOf(q)) { at -> m.indexOf(q, at + 1) }.takeWhile { it >= 0 }.toList()
            if (hits.isEmpty()) null
            else clauses(m).filter { c -> hits.any { at -> c.first < at + q.length && at <= c.last } }.map { m.substring(it.first, it.last + 1) }
        }
    }

    private fun clauses(m: String): List<IntRange> {
        val out = mutableListOf<IntRange>()
        var start = 0
        for (end in CLAUSE_END.findAll(m)) {
            if (end.range.first > start) out += start until end.range.first
            start = end.range.last + 1
        }
        if (start < m.length) out += start until m.length
        return out
    }

    
    @Synchronized fun containsMemoryQuote(quote: String): Boolean =
        matches(quote, texts + listOfNotNull(previousConfirmation))

    private fun matches(quote: String, sources: List<String>): Boolean = matchingMessages(quote, sources).any()

    private fun matchingMessages(quote: String, sources: List<String>): Sequence<String> {
        val q = norm(quote)
        if (q.length < MIN_QUOTE) return emptySequence()
        return sources.asSequence().map(::norm).filter { it.contains(q) }
    }

    private fun norm(s: String) = Normalizer.normalize(s, Normalizer.Form.NFKC).trim()

    private companion object {
        const val MIN_QUOTE = 2
        
        val CLAUSE_END = Regex("[,،\u3001\u3002;\uff1b!\uff01?\uff1f؟\\n]|\\.(?=\\s|$)")
        val CONFIRMATION = Regex("""^(?:(?:${'\u55EF'}+|${'\u6069'}+|${'\u5443'}|${'\u54E6'}|${'\u5662'}|${'\u554A'})[\s,\uff0c\u3002.!\uff01~\uff5e]*)?(?:${'\u597D'}${'\u7684'}?|${'\u597D'}${'\u5440'}|${'\u597D'}${'\u561E'}|${'\u884C'}|${'\u53EF'}${'\u4EE5'}|${'\u5BF9'}${'\u7684'}?|${'\u662F'}${'\u7684'}?|${'\u6CA1'}${'\u9519'}|${'\u540C'}${'\u610F'}|${'\u5C31'}${'\u8FD9'}${'\u6837'}|${'\u5C31'}${'\u8FD9'}${'\u4E48'}|ok(?:ay)?|yes|yeah|yep|sure|correct|exactly|agreed|sounds\s+good|go\s+ahead)(?=$|[\s,\uff0c\u3002.!\uff01:\uff1a;\uff1b~\uff5e])""", RegexOption.IGNORE_CASE)
        val NEGATION = Regex("""${'\u4E0D'}|${'\u522B'}|${'\u7B97'}${'\u4E86'}|${'\u53D6'}${'\u6D88'}|${'\u4F46'}${'\u662F'}|${'\u4E0D'}${'\u8FC7'}|\b(?:no|not|don't|do\s+not|stop|cancel|wrong|but)\b""", RegexOption.IGNORE_CASE)
        val PROPOSAL = Regex("""${'\u5EFA'}${'\u8BAE'}|${'\u63A8'}${'\u8350'}|${'\u53EF'}${'\u4EE5'}${'\u53EB'}|${'\u53EB'}${'\u6211'}|${'\u547D'}${'\u540D'}${'\u4E3A'}|${'\u8D77'}${'\u540D'}|${'\u540D'}${'\u5B57'}|${'\u8981'}${'\u4E0D'}${'\u8981'}|${'\u4E0D'}${'\u5982'}|${'\u6211'}${'\u53EF'}${'\u4EE5'}|${'\u4F60'}${'\u89C9'}${'\u5F97'}|${'\u600E'}${'\u4E48'}${'\u6837'}|suggest|recommend|how\s+about|would\s+you\s+like|shall\s+(?:i|we)|you\s+can\s+call|i\s+(?:can|could)|let['’]s""", RegexOption.IGNORE_CASE)
        val QUOTED = Regex("[\u300c\u300e“\"]([^\u300c\u300d\u300e\u300f“”\"\n]+)[\u300d\u300f”\"]")
        val DIGITS = Regex("\\d+")
        val LATIN = Regex("[A-Za-z][A-Za-z0-9._-]{2,}")
        val PLACE = Regex("\\p{IsHan}{2}(?:\u5C0F\u533A|\u5927\u53A6|\u5E7F\u573A|\u516C\u5BD3|\u82B1\u56ED|\u5355\u5143|\u8DEF|\u8857|\u5DF7|\u5F04|\u9547|\u6751|\u53F7|\u697C|\u680B|\u5BA4|\u533A|\u53BF|\u5E02|\u7701|\u56ED|\u82D1|\u57CE|\u9053|\u91CC|\u6E7E)")
        val PERSON = Regex("\u7528\u6237\u7684|\u7528\u6237|\u6211\u7684|\u6211")
        
        
        
        val ORDINARY_ENDINGS = setOf(
            "\u77E5\u9053", "\u5473\u9053", "\u9891\u9053", "\u6E20\u9053", "\u901A\u9053", "\u5730\u9053", "\u62A5\u9053", "\u96BE\u9053", "\u9053\u8DEF", "\u601D\u8DEF", "\u5957\u8DEF", "\u51FA\u8DEF", "\u9500\u8DEF",
            "\u8FD9\u91CC", "\u90A3\u91CC", "\u54EA\u91CC", "\u5BB6\u91CC", "\u5FC3\u91CC", "\u624B\u91CC", "\u591C\u91CC", "\u5C4B\u91CC", "\u57CE\u91CC", "\u516C\u91CC",
            "\u57CE\u5E02", "\u8D85\u5E02", "\u90FD\u5E02", "\u4E0A\u5E02", "\u95E8\u5E02", "\u591C\u5E02", "\u516C\u56ED", "\u6821\u56ED", "\u4E50\u56ED", "\u679C\u56ED",
            "\u8D26\u53F7", "\u5E10\u53F7", "\u578B\u53F7", "\u7F16\u53F7", "\u4FE1\u53F7", "\u7B26\u53F7", "\u79F0\u53F7", "\u95EE\u53F7", "\u5916\u53F7", "\u53E3\u53F7", "\u624B\u673A\u53F7", "\u5FAE\u4FE1\u53F7", "\u516C\u4F17\u53F7", "\u8BA2\u5355\u53F7",
            "\u5730\u533A", "\u5E02\u533A", "\u90CA\u533A", "\u4E0A\u697C", "\u4E0B\u697C", "\u8282\u7701", "\u53CD\u7701",
            "\u6559\u5BA4", "\u5367\u5BA4", "\u6D74\u5BA4", "\u529E\u516C\u5BA4", "\u4F1A\u8BAE\u5BA4", "\u5B9E\u9A8C\u5BA4", "\u4F11\u606F\u5BA4", "\u4E0A\u8857", "\u901B\u8857", "\u4E61\u6751", "\u519C\u6751", "\u57CE\u9547", "\u4E61\u9547",
        )
        
        
        
        
        val ORDINARY_STARTS = setOf(
            "\u57CE\u5E02", "\u9053\u7406", "\u9053\u6B49", "\u9053\u5177", "\u9053\u5FB7", "\u91CC\u9762", "\u91CC\u8FB9", "\u91CC\u5934",
            "\u53F7\u7801", "\u53F7\u79F0", "\u53F7\u53EC", "\u697C\u68AF", "\u5BA4\u5185", "\u5BA4\u5916", "\u680B\u6881",
        )
    }
}
