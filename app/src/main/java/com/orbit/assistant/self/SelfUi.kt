package com.orbit.assistant.self

import com.orbit.assistant.core.self.SelfScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

/** \u8981\u6253\u5f00\u7684 Workspace \u6587\u4ef6:\u5bf9\u8bdd\u7f16\u53f7 + \u6c99\u7bb1\u8def\u5f84\u3002 */
data class SelfFileRequest(val conversationId: String, val path: String, val name: String?)

/** \u4e00\u6b21\u81ea\u8eab UI \u8bf7\u6c42:\u6253\u5f00\u4e00\u9875,\u6216\u6253\u5f00\u4e00\u4e2a\u6587\u4ef6\u3002 */
data class SelfUiRequest(
    val id: Long,
    val screen: SelfScreen? = null,
    val file: SelfFileRequest? = null,
    val url: String? = null,
    val loginHost: String? = null,
    val newTab: Boolean = false,
    val show: Boolean = true,
    val note: String? = null,
    val atMs: Long = System.currentTimeMillis(),
)

/**
 * \u8fdb\u7a0b\u5185\u7684\u81ea\u8eab UI \u8bf7\u6c42\u3002\u4efb\u52a1\u5728\u670d\u52a1\u91cc\u8dd1,\u754c\u9762\u5728 MainActivity \u91cc;\u4e24\u8fb9\u540c\u4e00\u8fdb\u7a0b,
 * \u7528 StateFlow \u7559\u4e00\u4efd\u8bf7\u6c42,\u754c\u9762\u56de\u6765\u65f6\u7167\u6837\u80fd\u5904\u7406\u3002\u4eff [com.orbit.assistant.memory.MemoryRuntime.openRequest]\u3002
 */
class SelfUi {
    private val _request = MutableStateFlow<SelfUiRequest?>(null)
    val request: StateFlow<SelfUiRequest?> = _request.asStateFlow()
    private val serial = AtomicLong()

    fun requestOpen(
        screen: SelfScreen? = null,
        file: SelfFileRequest? = null,
        url: String? = null,
        loginHost: String? = null,
        newTab: Boolean = false,
        show: Boolean = true,
        note: String? = null,
    ): Long {
        val id = serial.incrementAndGet()
        _request.value = SelfUiRequest(id, screen, file, url, loginHost, newTab, show, note)
        return id
    }

    /** \u754c\u9762\u5904\u7406\u5b8c\u4e86;\u53ea\u6e05\u6389\u540c\u4e00\u6761,\u4e0d\u8bef\u5220\u540e\u6765\u7684\u8bf7\u6c42\u3002 */
    fun consumed(id: Long) {
        if (_request.value?.id == id) _request.value = null
    }
}

/** \u540e\u53f0\u901a\u77e5\u70b9\u5f00\u540e\u5e26\u56de\u6765\u7684 extra\u3002 */
internal object SelfIntents {
    const val EXTRA_SCREEN = "orbit_self_screen"
    const val EXTRA_FILE = "orbit_self_file"
    const val EXTRA_FILE_CONVERSATION = "orbit_self_file_conversation"
    const val EXTRA_FILE_NAME = "orbit_self_file_name"
    const val EXTRA_URL = "orbit_self_url"
    const val EXTRA_LOGIN_HOST = "orbit_self_login_host"
    const val EXTRA_NEW_TAB = "orbit_self_new_tab"
    const val EXTRA_SHOW = "orbit_self_show"
}
