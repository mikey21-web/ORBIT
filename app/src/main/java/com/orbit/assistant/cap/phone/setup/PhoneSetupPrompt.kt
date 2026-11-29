package com.orbit.assistant.cap.phone.setup

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * \u4efb\u52a1\u8981\u7528\u624b\u673a\u3001\u5185\u7f6e\u52a9\u624b\u5374\u6ca1\u5728\u8fd0\u884c\u65f6\u4e3e\u4e00\u4e0b\u624b:\u5bf9\u8bdd\u9875\u5728\u90a3\u8f6e\u95ee\u7b54\u4e0b\u9762\u653e\u4e00\u884c\u300c\u53bb\u8bbe\u7f6e\u300d\u3002
 * \u7f51\u9875\u3001\u6587\u4ef6\u7c7b\u4efb\u52a1\u4e0d\u4f1a\u78b0\u5230\u8fd9\u91cc\u3002\u7531 [com.orbit.assistant.cap.phone.PhoneServices] \u5efa\u4e00\u4efd,\u4efb\u52a1\u4e0e\u5bf9\u8bdd\u9875\u5171\u7528\u3002
 */
class PhoneSetupPrompt(context: Context) {
    /** \u53d1\u73b0\u624b\u673a\u6ca1\u5c31\u7eea\u7684\u90a3\u6b21\u8fd0\u884c:\u5b83\u6240\u5728\u7684\u5bf9\u8bdd,\u548c(\u8fd0\u884c\u8bb0\u5f55\u5f00\u5f97\u51fa\u6765\u65f6)\u5b83\u7684\u7f16\u53f7;\u5bf9\u8bdd\u9875\u636e\u6b64\u628a\u63d0\u793a\u6302\u5728\u90a3\u8f6e\u4e0b\u9762\u3002 */
    data class Need(val conversationId: String?, val runId: String?)

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _needed = MutableStateFlow<Need?>(null)
    val needed: StateFlow<Need?> = _needed.asStateFlow()

    fun request(conversationId: String?, runId: String?) {
        _needed.value = Need(conversationId, runId)
    }

    fun clear() {
        _needed.value = null
    }

    /** \u9996\u6b21\u6253\u5f00\u65f6\u81ea\u52a8\u8fdb\u5f15\u5bfc;\u770b\u8fc7(\u5b8c\u6210\u6216\u70b9\u4e86\u300c\u7a0d\u540e\u300d)\u5c31\u4e0d\u518d\u81ea\u52a8\u8fdb\u3002 */
    fun guideSeen(): Boolean = prefs.getBoolean(SEEN, false)

    fun markGuideSeen() {
        prefs.edit().putBoolean(SEEN, true).apply()
    }

    private companion object {
        const val PREFS = "phone_setup"
        const val SEEN = "guide_seen"
    }
}
