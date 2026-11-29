package com.orbit.assistant.frontdesk

import com.orbit.assistant.core.frontdesk.DeskWords

/** \u6d4b\u8bd5\u7528:\u4ec0\u4e48\u539f\u8bdd\u90fd\u8ba4,\u539f\u6837\u4ea4\u51fa(\u6d4b\u7684\u4e0d\u662f\u6838\u5bf9\u7684\u65f6\u5019\u7528)\u3002 */
object AnyWords : DeskWords {
    override fun said(fragment: String): String = fragment
    override fun saidNow(fragment: String): String = fragment
}
