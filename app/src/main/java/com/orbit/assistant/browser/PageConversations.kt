package com.orbit.assistant.browser

import com.orbit.assistant.chat.ConversationSummary
import com.orbit.assistant.chat.PageOrigin
import com.orbit.assistant.core.cap.web.WebUrlPolicy

/**
 * \u5728\u6d4f\u89c8\u5668\u9875\u4e0a\u5bf9\u7740\u4e00\u9875\u95ee Orbit \u65f6,\u63a5\u7740\u54ea\u4e2a\u5bf9\u8bdd(\u7eaf\u903b\u8f91)\u3002\u89c4\u5219:
 * 1. \u540c\u4e00\u9875(\u7f51\u5740\u76f8\u540c,\u4e0d\u8ba1 `#` \u540e\u9762)\u4e0a\u95ee\u8fc7\u7684,\u63a5\u7740\u6700\u8fd1\u90a3\u4e2a\u5bf9\u8bdd,\u4e0d\u8bba\u9694\u4e86\u591a\u4e45;
 * 2. \u5426\u5219\u540c\u4e00\u4e2a\u7f51\u7ad9(\u4e3b\u673a\u540d\u76f8\u540c)\u4e0a [SAME_SITE_MS] \u5185\u95ee\u8fc7\u7684,\u63a5\u7740\u6700\u8fd1\u90a3\u4e2a——\u5728\u4e00\u4e2a\u7f51\u7ad9\u91cc\u4e00\u8def\u70b9\u4e0b\u53bb(\u641c\u7d22\u7ed3\u679c → \u5546\u54c1\u9875 → \u8d2d\u7269\u8f66)
 *    \u8fd8\u662f\u540c\u4e00\u4ef6\u4e8b;
 * 3. \u90fd\u6ca1\u6709\u5c31\u5f00\u65b0\u5bf9\u8bdd\u3002\u7528\u6237\u968f\u65f6\u53ef\u4ee5\u9009\u300c\u65b0\u5bf9\u8bdd\u300d\u3002
 * \u9694\u4e86\u5f88\u4e45\u518d\u6765\u540c\u4e00\u4e2a\u7f51\u7ad9\u7684\u53e6\u4e00\u9875,\u591a\u534a\u662f\u53e6\u4e00\u4ef6\u4e8b,\u6240\u4ee5\u7b2c 2 \u6761\u6709\u65f6\u9650;\u540c\u4e00\u9875\u6ca1\u6709\u65f6\u9650,\u56de\u5230\u8fd9\u4e00\u9875\u5c31\u662f\u63a5\u7740\u8fd9\u4e00\u9875\u7684\u4e8b\u3002
 */
object PageConversations {
    /** \u540c\u4e00\u4e2a\u7f51\u7ad9\u4e0a\u300c\u63a5\u7740\u95ee\u300d\u7684\u65f6\u9650:\u6700\u8fd1\u4e00\u6b21\u6539\u52a8\u5728\u8fd9\u4e4b\u5185\u3002 */
    const val SAME_SITE_MS = 2 * 60 * 60 * 1000L

    /** [all] \u662f\u5bf9\u8bdd\u5217\u8868(\u6700\u8fd1\u6539\u8fc7\u7684\u5728\u524d,\u89c1 [com.orbit.assistant.chat.ConversationStore.list]);[url] \u662f\u6b64\u523b\u770b\u7740\u7684\u9875\u9762\u3002 */
    fun pick(all: List<ConversationSummary>, url: String, now: Long): ConversationSummary? {
        val page = pageKey(url)
        val host = WebUrlPolicy.host(url)
        val fromPages = all.filter { it.page != null }.sortedByDescending { it.updatedAt }
        return fromPages.firstOrNull { pageKey(it.page!!.url) == page }
            ?: fromPages.firstOrNull { host != null && it.page!!.host == host && now - it.updatedAt in 0..SAME_SITE_MS }
    }

    /** \u8fd9\u4e00\u9875\u8bb0\u6210\u5bf9\u8bdd\u7684\u6765\u5904:\u7f51\u5740\u3001\u4e3b\u673a\u540d\u3001\u6807\u9898;\u4e0d\u662f\u7f51\u9875\u5730\u5740\u4e3a null\u3002 */
    fun origin(url: String, title: String): PageOrigin? {
        val host = WebUrlPolicy.host(url)?.takeIf { url.startsWith("http", ignoreCase = true) } ?: return null
        return PageOrigin(url, host, title.trim())
    }

    /** \u8ba4\u300c\u540c\u4e00\u9875\u300d\u7528\u7684\u7f51\u5740:\u53bb\u6389 `#` \u540e\u9762\u548c\u7ed3\u5c3e\u7684\u659c\u6760\u3002 */
    fun pageKey(url: String): String = url.substringBefore('#').trimEnd('/')
}
