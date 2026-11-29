package com.orbit.assistant.chat

import com.orbit.assistant.settings.ModelChoice

/**
 * \u4e00\u4e2a\u5bf9\u8bdd\u81ea\u5df1\u7684\u8fd0\u884c\u8bbe\u7f6e\uff0c\u5b58\u5728\u5bf9\u8bdd\u76ee\u5f55\u7684 `<id>.settings.json` \u91cc\u3002
 * [main] \u4e3a null \u8868\u793a\u8ddf\u968f\u5168\u5c40\u4e3b\u6a21\u578b\uff1b\u5bf9\u8bdd\u8bbe\u7f6e\u53ea\u5f71\u54cd\u4e0b\u4e00\u6b21\u4efb\u52a1\u3002
 */
data class ConversationSettings(
    val main: ModelChoice? = null,
)
