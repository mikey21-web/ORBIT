package com.orbit.assistant.core.agent

import com.orbit.assistant.core.screen.observation.Untrusted












object NoticeTurn {

    const val RUN_PREFIX = "notice:"

    fun isNotice(t: Turn): Boolean = t.runId?.startsWith(RUN_PREFIX) == true


    fun tainted(turns: List<Turn>): Boolean = turns.any(::isNotice)

    private val TAG = Regex("<\\s*/?\\s*untrusted", RegexOption.IGNORE_CASE)





    fun untrusted(text: String): String = Untrusted.wrap(text.replace(TAG, "(untrusted"))
}
