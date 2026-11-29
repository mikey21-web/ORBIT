package com.orbit.assistant.calls

import com.orbit.assistant.R

/** The phone app supplies the label. Exact aliases avoid treating names or button text as a category. */
enum class IncomingCallType(val title: Int, private vararg val labels: String) {
    TAKEOUT(R.string.calls_type_takeout, "\u5916\u5356", "\u5916\u5356\u914d\u9001", "\u5916\u5356\u9001\u9910", "\u5916\u5356\u9a91\u624b", "\u9910\u996e\u5916\u5356", "\u9001\u9910\u670d\u52a1", "\u9001\u9910"),
    PARCEL(R.string.calls_type_parcel, "\u5feb\u9012", "\u5feb\u9012\u7269\u6d41", "\u7269\u6d41\u5feb\u9012", "\u5feb\u9012\u914d\u9001", "\u5feb\u9012\u670d\u52a1", "\u5feb\u9012\u5458"),
    DELIVERY(R.string.calls_type_delivery, "\u914d\u9001", "\u7269\u6d41", "\u7269\u6d41\u7535\u8bdd", "\u5feb\u9012\u9001\u9910", "\u5feb\u9012\u5916\u5356", "\u5feb\u9012/\u5916\u5356", "\u5feb\u9012\uff0f\u5916\u5356", "\u5feb\u9012/\u9001\u9910", "\u5feb\u9012\u3001\u5916\u5356", "\u5feb\u9012\u6216\u5916\u5356", "Delivery"),
    SALES(R.string.calls_type_sales, "\u5e7f\u544a", "\u5e7f\u544a\u63a8\u9500", "\u5e7f\u544a\u63a8\u9500\u7535\u8bdd", "\u7535\u8bdd\u63a8\u9500", "\u8425\u9500\u7535\u8bdd", "\u63a8\u9500\u7535\u8bdd", "\u5e7f\u544a\u8425\u9500", "\u63a8\u9500"),
    BROKER(R.string.calls_type_broker, "\u623f\u4ea7\u4e2d\u4ecb", "\u623f\u4ea7\u4e2d\u4ecb\u7535\u8bdd", "\u623f\u5730\u4ea7\u4e2d\u4ecb", "\u4e2d\u4ecb", "\u4e2d\u4ecb\u7535\u8bdd"),
    FINANCIAL_SALES(R.string.calls_type_financial_sales, "\u4fdd\u9669\u7406\u8d22", "\u4fdd\u9669\u63a8\u9500", "\u7406\u8d22\u63a8\u9500"),
    SPAM(R.string.calls_type_spam, "\u9a9a\u6270", "\u9a9a\u6270\u7535\u8bdd", "Spam", "Suspected spam"),
    FRAUD(R.string.calls_type_fraud, "\u8bc8\u9a97", "\u8bc8\u9a97\u7535\u8bdd", "\u6b3a\u8bc8\u7535\u8bdd", "\u9493\u9c7c", "\u9493\u9c7c\u7535\u8bdd"),
    HIGH_RISK(R.string.calls_type_high_risk, "\u9ad8\u98ce\u9669", "\u9ad8\u98ce\u9669\u7535\u8bdd", "\u9ad8\u98ce\u9669\u6765\u7535"),
    BUSINESS(R.string.calls_type_business, "\u94f6\u884c", "\u94f6\u884c\u5ba2\u670d", "\u94f6\u884c\u670d\u52a1", "\u8fd0\u8425\u5546", "\u8fd0\u8425\u5546\u5ba2\u670d", "\u8fd0\u8425\u5546\u670d\u52a1", "\u5ba2\u670d\u70ed\u7ebf", "\u5ba2\u670d\u7535\u8bdd", "\u5ba2\u670d\u6765\u7535", "\u4f01\u4e1a\u6765\u7535", "\u5546\u5bb6\u6765\u7535", "\u4f01\u4e1a\u53f7\u7801"),
    TRANSPORT(R.string.calls_type_transport, "\u51fa\u79df\u8f66", "\u7f51\u7ea6\u8f66");

    companion object {
        private val byLabel = entries.flatMap { type -> type.labels.map { it.lowercase() to type } }.toMap()
        private const val count = "[0-9]{1,5}(?:\u4f4d\u7528\u6237|\u4e2a\u7528\u6237|\u4eba|\u6b21)"
        private val prefix = Regex("^(?:(?:\u8be5\u53f7\u7801|\u6b64\u53f7\u7801)?(?:\u5df2\u88ab|\u88ab|\u5df2\u6709|\u5df2)?$count(?:\u6807\u8bb0|\u6807\u6ce8)(?:\u4e3a|\u6210)?|(?:\u53f7\u7801\u6807\u8bb0|\u6765\u7535\u6807\u8bb0)[\uff1a:])\\s*[\uff1a:]?\\s*")
        private val suffix = Regex("\\s*(?:[\uff08(]\\s*(?:$count(?:\u6807\u8bb0|\u6807\u6ce8)|[^\uff08\uff09()]{1,10}(?:\u6807\u8bb0|\u6807\u6ce8))\\s*[\uff09)]|$count(?:\u6807\u8bb0|\u6807\u6ce8))$")
        private val bareSource = Regex("\\s*[\uff08(][^\uff08\uff09()]{1,10}[\uff09)]$")

        internal fun fromLabel(text: String, requireMark: Boolean = false): IncomingCallType? {
            if (text.length !in 2..80) return null
            val raw = text.trim()
            var word = raw.replaceFirst(prefix, "")
            repeat(2) {
                word = word.replaceFirst(suffix, "").trim()
                // \u5df2\u786e\u8ba4\u662f\u6807\u8bb0\u8bed\u5883\u65f6\uff0c\u672b\u5c3e\u62ec\u53f7\u89c6\u4e3a\u6765\u6e90\u7f72\u540d\u4e00\u5e76\u5265\u6389\uff08\u4e0d\u70b9\u540d\u5177\u4f53\u6765\u6e90\uff09
                if (word.contains(Regex("\u6807\u8bb0|\u6807\u6ce8"))) word = word.replaceFirst(bareSource, "").trim()
            }
            if (requireMark && word == raw) return null
            word = word.removeSurrounding("“", "”").removeSurrounding("\u300c", "\u300d").removeSurrounding("\u3010", "\u3011")
                .removeSurrounding("\"").trim().removePrefix("\u7591\u4f3c").removePrefix("\u6d89\u5acc")
            return byLabel[word.lowercase()]
        }
    }
}

/** Evidence belongs to one Telecom Call. Disagreement for that call is sticky until it ends. */
internal class IncomingTypeEvidence {
    private var key: String? = null
    private val types = mutableSetOf<IncomingCallType>()

    fun accept(number: String?, displayedNumbers: Set<String>, labels: Set<IncomingCallType>): Boolean {
        val current = CallPolicy.incomingMatchKey(number) ?: return false
        if (displayedNumbers.singleOrNull() != current || labels.isEmpty()) return false
        if (key != null && key != current) return false
        key = current
        return types.addAll(labels)
    }

    fun typeFor(number: String?): IncomingCallType? =
        types.singleOrNull()?.takeIf { key == CallPolicy.incomingMatchKey(number) }
}
