package com.orbit.assistant.core.screen.uistate


object LimitNotice {
    
    val WORDS = listOf(
        "\u6B21\u6570\u5DF2\u7528\u5B8C", "\u6B21\u6570\u7528\u5B8C", "\u673A\u4F1A\u5DF2\u7528\u5B8C", "\u989D\u5EA6\u5DF2\u7528\u5B8C", "\u5DF2\u8FBE\u4E0A\u9650", "\u5DF2\u8FBE\u5230\u4E0A\u9650", "\u8FBE\u5230\u4E0A\u9650", "\u8D85\u8FC7\u4E0A\u9650", "\u8D85\u51FA\u4E0A\u9650",
        "\u660E\u5929\u518D\u6765", "\u660E\u65E5\u518D\u6765", "\u660E\u5929\u518D\u8BD5", "\u660E\u65E5\u518D\u8BD5", "\u64CD\u4F5C\u8FC7\u4E8E\u9891\u7E41", "\u64CD\u4F5C\u592A\u9891\u7E41", "\u64CD\u4F5C\u9891\u7E41", "\u8BF7\u6C42\u8FC7\u4E8E\u9891\u7E41", "\u8BBF\u95EE\u8FC7\u4E8E\u9891\u7E41",
        "limitreached", "reachedthelimit", "reachedyourlimit", "reachedthedailylimit", "reachedyourdailylimit", "dailylimit",
        "tryagaintomorrow", "comebacktomorrow", "toomanyrequests", "doingthattoooften",
    )

    
    private val REACHED = Regex("(\u5DF2\u8FBE|\u8FBE\u5230|\u8D85\u8FC7|\u8D85\u51FA)[^\uff0c,\u3002.!\uff01?\uff1f]{0,6}\u4E0A\u9650")

    
    private const val MAX_CHARS = 120

    
    fun find(before: ScreenSnapshot?, after: ScreenSnapshot?): String? {
        after ?: return null
        val earlier = before?.let(::texts).orEmpty().map(::compact).toSet()
        return texts(after).firstOrNull { t ->
            val c = compact(t)
            c.length <= MAX_CHARS && c !in earlier && (WORDS.any { it in c } || REACHED.containsMatchIn(c))
        }?.trim()
    }

    private fun texts(s: ScreenSnapshot): List<String> =
        s.elements.filter { !it.editable && !it.hint && it.name.isNotBlank() }.map { it.name } + listOfNotNull(s.web?.dialog?.message)

    private fun compact(t: String) = t.filterNot(Char::isWhitespace).lowercase()
}
