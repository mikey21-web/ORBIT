package com.orbit.assistant.ui

/** \u9875\u5185\u67e5\u627e\u4e00\u6b21\u6700\u591a\u6570\u8fd9\u4e48\u591a\u5904,\u663e\u793a\u65f6\u4e5f\u53ea\u6807\u8fd9\u4e48\u591a\u5904:\u518d\u591a\u4e5f\u6ca1\u6cd5\u4e00\u4e2a\u4e2a\u770b\u3002 */
internal const val FIND_LIMIT = 1000

/**
 * \u9875\u5185\u67e5\u627e:\u5728 [text] \u91cc\u4e0d\u533a\u5206\u5927\u5c0f\u5199\u5730\u627e [query] \u7684\u6bcf\u4e00\u5904,\u6700\u591a [limit] \u5904\u3002
 * \u8fd4\u56de\u7684\u4f4d\u7f6e\u6309\u51fa\u73b0\u5148\u540e\u6392\u5217,\u7d27\u6328\u7740\u7684\u4e24\u5904\u4e0d\u5408\u5e76(\u4f8b\u5982\u5728 "aaaa" \u91cc\u627e "aa" \u5f97\u5230\u4e24\u5904)\u3002
 * \u7a7a\u8bcd\u4e0d\u627e —— \u5426\u5219\u6bcf\u4e2a\u5b57\u524d\u9762\u90fd\u7b97\u4e00\u5904,\u6ca1\u6709\u610f\u4e49\u3002
 */
internal fun findRanges(text: CharSequence, query: String, limit: Int = Int.MAX_VALUE): List<IntRange> {
    if (query.isEmpty() || limit <= 0) return emptyList()
    val found = ArrayList<IntRange>()
    var from = 0
    while (found.size < limit) {
        val at = text.indexOf(query, from, ignoreCase = true)
        if (at < 0) break
        found += at until at + query.length
        from = at + query.length
    }
    return found
}
