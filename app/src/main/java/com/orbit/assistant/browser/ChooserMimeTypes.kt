package com.orbit.assistant.browser

/** \u7f51\u9875\u6587\u4ef6\u9009\u62e9\u6846\u7ed9\u7684\u7c7b\u578b → \u7cfb\u7edf\u9009\u62e9\u5668\u7684 MIME \u7c7b\u578b\u3002 */
object ChooserMimeTypes {
    /**
     * \u6269\u5c55\u540d(\u4ee5 `.` \u5f00\u5934)\u4ea4\u7ed9 [mimeOf] \u6362\u6210 MIME,\u5176\u4ed6\u539f\u6837;\u7a7a\u7684\u4e22\u6389;\u4e00\u4e2a\u90fd\u6ca1\u6709\u65f6\u7528\u5168\u90e8\u7c7b\u578b\u3002
     */
    fun of(acceptTypes: List<String>, mimeOf: (String) -> String?): List<String> {
        val types = acceptTypes.mapNotNull { raw ->
            val t = raw.trim()
            when {
                t.isEmpty() -> null
                t.startsWith(".") -> mimeOf(t.removePrefix(".").lowercase())
                else -> t
            }
        }.distinct()
        return types.ifEmpty { listOf("*/*") }
    }
}
