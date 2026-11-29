package com.orbit.assistant.chat.ui

/** \u804a\u5929\u9875\u91cc\u4e00\u4e2a\u53ef\u5b9a\u4f4d\u7684\u6d88\u606f\u4f4d\u7f6e\u3002\u8f6e\u6b21\u4ece 0 \u5f00\u59cb;steerIndex \u662f\u8fd9\u4e00\u8f6e\u63d2\u8bdd\u7684\u5e8f\u53f7\u3002 */
sealed interface ChatTarget {
    /** \u7528\u6237\u6c14\u6ce1;steerIndex \u4e3a null \u8868\u793a\u8fd9\u4e00\u8f6e\u7684\u7b2c\u4e00\u6761\u7528\u6237\u6d88\u606f\u3002 */
    data class Message(val turnIndex: Int, val steerIndex: Int?) : ChatTarget

    /** \u63d2\u8bdd\u4e4b\u540e\u5b8c\u6210\u6216\u88ab\u6253\u65ad\u7684\u56de\u7b54\u3002 */
    data class Reply(val turnIndex: Int, val steerIndex: Int, val interrupted: Boolean) : ChatTarget

    /** \u8fd9\u4e00\u8f6e\u7684\u6587\u4ef6\u5361\u7247\u3002 */
    data class Files(val turnIndex: Int) : ChatTarget

    /** \u8fd9\u4e00\u8f6e\u7684\u7ed3\u679c\u5361\u7247\u3002 */
    data class Status(val turnIndex: Int) : ChatTarget

    /** \u4e00\u901a\u8bed\u97f3\u901a\u8bdd\u5f00\u5934\u90a3\u884c(\u4ece\u901a\u8bdd\u9875\u7684\u300c\u901a\u8bdd\u8bb0\u5f55\u300d\u8df3\u8fc7\u6765)\u3002 */
    data class Call(val callId: String) : ChatTarget
}

/** \u4e00\u6b21\u6027\u7684\u8df3\u8f6c\u8bf7\u6c42\u3002serial \u8ba9\u8fde\u7eed\u4e24\u6b21\u8df3\u5230\u540c\u4e00\u5904\u4e5f\u7b97\u65b0\u8bf7\u6c42\u3002 */
data class ChatJump(val conversationId: String, val target: ChatTarget, val serial: Long)
