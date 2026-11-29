package com.orbit.assistant.capsule

import com.orbit.assistant.chat.CurrentChat

/**
 * \u70b9\u5f00\u7a7a\u95f2\u56fe\u6807\u65f6\u5361\u7247\u63a5\u7740\u54ea\u4e2a\u5bf9\u8bdd(\u7eaf\u903b\u8f91):\u7528\u6237\u5728 App \u91cc\u6240\u5728\u7684\u90a3\u4e2a([current],\u89c1 [CurrentChat]);\u6ca1\u6709\u8bb0\u5f55\u65f6\u63a5\u7740
 * \u8c03\u7528\u65b9\u8bfb\u51fa\u6765\u7684\u6700\u8fd1\u90a3\u4e2a([recent],\u8fdb\u7a0b\u521a\u8d77\u6765\u3001\u65e7\u7248\u672c\u6ca1\u6709\u8bb0\u5f55\u65f6\u624d\u6709);\u4e24\u4e2a\u90fd\u6ca1\u6709\u5c31\u662f\u4e00\u5f20\u65b0\u5bf9\u8bdd\u5361\u7247\u3002
 *
 * [title] \u7ed9\u51fa\u5bf9\u8bdd [CurrentChat.Open.id] \u7684\u6807\u9898(\u7528\u6237\u8d77\u7684\u6216\u7b2c\u4e00\u53e5\u8bdd),\u8fd8\u6ca1\u6709\u65f6\u8fd4\u56de null\u3002
 */
object CapsuleIdle {
    fun chat(current: CurrentChat?, recent: CardView.Chat?, title: (String) -> String? = { null }): CardView.Chat = when (current) {
        null -> recent ?: CardView.Chat(null)
        CurrentChat.Fresh -> CardView.Chat(null, fresh = true)
        // \u8bb0\u7740\u5b83\u662f\u300c\u7528\u6237\u6b64\u523b\u5728\u7684\u90a3\u4e2a\u300d:\u522b\u7684\u5bf9\u8bdd\u91cc\u5df2\u7ed3\u675f\u3001\u8fd8\u6302\u7740\u7684\u7ed3\u679c\u4e0d\u628a\u5361\u7247\u62a2\u8fc7\u53bb(\u89c1 [CapsuleCards.of])
        is CurrentChat.Open -> CardView.Chat(current.id, title = title(current.id), current = true)
    }
}
