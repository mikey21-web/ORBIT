package com.orbit.assistant.settings

import com.orbit.assistant.about.Diagnostics
import com.orbit.assistant.core.model.chatgpt.SignInException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** \u6700\u8fd1\u4e00\u6b21\u767b\u5f55\u5931\u8d25,\u53ea\u7ed9\u8bca\u65ad\u4fe1\u606f\u7528:\u65f6\u95f4\u3001\u539f\u56e0\u7684\u7c7b\u522b\u3001\u670d\u52a1\u7aef\u7684\u9519\u8bef\u4ee3\u7801\u3001\u4e00\u5c0f\u6bb5\u8bf4\u660e(\u5df2\u8131\u654f)\u3002 */
data class ChatGptSignInFailureRecord(val atMs: Long, val kind: String, val code: String?, val detail: String)

/** \u8fd9\u6b21\u767b\u5f55\u662f\u54ea\u4e00\u5bb6\u3002\u524d\u53f0\u670d\u52a1\u548c\u754c\u9762\u91cd\u5efa\u65f6\u9760\u5b83\u8ba4,\u907f\u514d\u628a\u522b\u5bb6\u7684\u767b\u5f55\u663e\u793a\u6210 ChatGPT\u3002 */
enum class SignInTarget { None, ChatGpt, Xai, OpenRouter }

/** \u8bbe\u5907\u7801\u767b\u5f55\u7ed9\u7528\u6237\u770b\u7684\u7528\u6237\u7801\u3001\u9a8c\u8bc1\u9875\u548c\u5230\u4ec0\u4e48\u65f6\u5019\u5931\u6548\u3002\u8bbe\u5907\u7801\u672c\u8eab\u4e0d\u5728\u8fd9\u91cc\u3002 */
data class DevicePrompt(val userCode: String, val openUrl: String, val expiresAtMs: Long = 0)

/**
 * \u4e00\u6b21\u8d26\u53f7\u767b\u5f55(xAI\u3001OpenRouter)\u7684\u7ed3\u679c:\u6210\u529f\u662f\u5b58\u4e0b\u7684\u670d\u52a1\u5546 id,\u5931\u8d25\u662f\u7ed9\u7528\u6237\u770b\u7684\u539f\u56e0\u3002
 * \u653e\u5728 [ChatGptSignIns] \u91cc\u800c\u4e0d\u662f\u754c\u9762\u72b6\u6001\u91cc:\u767b\u5f55\u671f\u95f4\u754c\u9762\u53ef\u80fd\u91cd\u5efa,\u7ed3\u679c\u8981\u4ea4\u7ed9\u5f53\u65f6\u5728\u7684\u90a3\u4e00\u4e2a\u754c\u9762\u3002
 */
data class AccountOutcome(val target: SignInTarget, val providerId: String? = null, val failure: String? = null)

/**
 * \u7528\u8d26\u53f7\u767b\u5f55(ChatGPT\u3001xAI\u3001OpenRouter)\u5728\u8fdb\u7a0b\u91cc\u7684\u90a3\u4e00\u4efd\u3002\u767b\u5f55\u8981\u7b49\u7528\u6237\u5728\u5916\u90e8\u6d4f\u89c8\u5668\u91cc\u8f93\u5bc6\u7801\u3001\u8fc7\u4e24\u6b65\u9a8c\u8bc1,\u671f\u95f4 Orbit \u5728\u540e\u53f0:
 * \u8dd1\u5728 App \u7684\u4f5c\u7528\u57df [scope] \u91cc(\u754c\u9762\u91cd\u5efa\u3001\u9000\u5230\u540e\u53f0\u90fd\u4e0d\u65ad),\u5f00\u59cb\u65f6\u8c03 [keepAlive] \u6491\u4f4f\u8fdb\u7a0b(\u524d\u53f0\u670d\u52a1,
 * \u514d\u5f97\u8fdb\u7a0b\u88ab\u51bb\u4f4f\u3001\u672c\u673a\u56de\u8c03\u6ca1\u4eba\u63a5);\u5b83\u8d77\u4e0d\u6765\u53ea\u8bb0\u4e00\u53e5,\u767b\u5f55\u7167\u5e38\u3002\u524d\u53f0\u670d\u52a1\u770b\u7740 [running],\u53d8\u56de\u5047\u5c31\u81ea\u5df1\u505c,
 * \u6240\u4ee5\u6210\u529f\u3001\u5931\u8d25\u3001\u53d6\u6d88\u3001\u8d85\u65f6\u90fd\u4f1a\u505c\u3002\u540c\u4e00\u65f6\u523b\u53ea\u6709\u4e00\u6b21\u767b\u5f55;[cancel] \u653e\u5f03(\u901a\u77e5\u4e0a\u7684\u300c\u53d6\u6d88\u300d\u4e5f\u8d70\u8fd9\u91cc)\u3002
 */
class ChatGptSignIns(
    private val scope: CoroutineScope,
    private val keepAlive: () -> Unit = {},
    private val log: (String, Throwable) -> Unit = { _, _ -> },
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private var job: Job? = null

    /** \u6700\u8fd1\u4e00\u6b21\u5931\u8d25(\u89c1 [recordFailure]);\u53ea\u5728\u5185\u5b58\u91cc\u3002 */
    @Volatile var lastFailure: ChatGptSignInFailureRecord? = null
        private set

    /** \u522b\u7684\u8d26\u53f7\u767b\u5f55(xAI\u3001OpenRouter)\u6700\u8fd1\u4e00\u6b21\u767b\u5f55\u5931\u8d25;\u8bf4\u660e\u540c\u6837\u5df2\u8131\u654f\u3002 */
    @Volatile var lastAccountFailure: ChatGptSignInFailureRecord? = null
        private set

    /** \u6b63\u5728\u8fdb\u884c\u7684\u662f\u54ea\u4e00\u5bb6;\u6ca1\u6709\u5728\u767b\u5f55\u65f6\u662f [SignInTarget.None]\u3002 */
    @Volatile var target: SignInTarget = SignInTarget.None
        private set

    /** \u524d\u53f0\u901a\u77e5\u4e0a\u7684\u6587\u5b57;\u7a7a\u5219\u7528 ChatGPT \u7684\u90a3\u4e24\u53e5\u3002 */
    @Volatile var noticeTitle: String? = null
        private set

    @Volatile var noticeBody: String? = null
        private set

    private val _device = MutableStateFlow<DevicePrompt?>(null)
    /** \u8bbe\u5907\u7801\u767b\u5f55\u6b63\u5728\u663e\u793a\u7684\u7528\u6237\u7801;\u767b\u5f55\u7ed3\u675f\u5c31\u6e05\u6389\u3002\u754c\u9762\u91cd\u5efa\u540e\u9760\u5b83\u63a5\u7740\u663e\u793a\u3002 */
    val device: StateFlow<DevicePrompt?> = _device.asStateFlow()
    val devicePrompt: DevicePrompt? get() = _device.value

    fun showDevice(prompt: DevicePrompt) {
        _device.value = prompt
    }

    private val _outcome = MutableStateFlow<AccountOutcome?>(null)
    /** \u6700\u8fd1\u4e00\u6b21\u8d26\u53f7\u767b\u5f55\u7684\u7ed3\u679c,\u754c\u9762\u62ff\u53bb\u663e\u793a\u540e [consumeOutcome]\u3002 */
    val outcome: StateFlow<AccountOutcome?> = _outcome.asStateFlow()

    fun finishAccount(o: AccountOutcome) {
        _outcome.value = o
    }

    fun consumeOutcome(o: AccountOutcome) {
        _outcome.compareAndSet(o, null)
    }

    /** \u5f00\u59cb\u4e00\u6b21\u767b\u5f55,\u8dd1 [block];\u5df2\u6709\u4e00\u6b21\u5728\u8dd1\u65f6\u4e0d\u5f00,\u8fd4\u56de\u5047\u3002 */
    fun start(
        target: SignInTarget = SignInTarget.ChatGpt,
        noticeTitle: String? = null,
        noticeBody: String? = null,
        block: suspend CoroutineScope.() -> Unit,
    ): Boolean = synchronized(this) {
        if (_running.value) return false
        this.target = target
        this.noticeTitle = noticeTitle
        this.noticeBody = noticeBody
        _device.value = null
        _outcome.value = null
        _running.value = true
        runCatching(keepAlive).onFailure { log("sign-in keep-alive could not start", it) }
        // App \u7684\u4f5c\u7528\u57df\u6ca1\u6709\u5f02\u5e38\u5904\u7406:\u6f0f\u51fa\u6765\u7684\u5f02\u5e38\u53ea\u8bb0\u4e0b,\u4e0d\u8ba9\u8fdb\u7a0b\u5d29
        val j = scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("sign-in ended with an unexpected error", e)
            }
        }
        job = j
        j.invokeOnCompletion {
            synchronized(this) {
                if (job === j) {
                    job = null
                    _running.value = false
                    this.target = SignInTarget.None
                    _device.value = null
                    this.noticeTitle = null
                    this.noticeBody = null
                }
            }
        }
        true
    }

    fun cancel() {
        synchronized(this) { job }?.cancel()
    }

    fun recordFailure(e: SignInException) {
        val detail = Diagnostics.sanitize(e.message.orEmpty()).take(MAX_DETAIL)
        lastFailure = ChatGptSignInFailureRecord(now(), e.reason.name, e.code, detail)
    }

    /** \u8ba2\u9605\u8d26\u53f7\u767b\u5f55\u5931\u8d25\u3002\u53ea\u8bb0\u4e0b\u7c7b\u522b\u548c\u9519\u8bef\u4ee3\u7801,\u8bf4\u660e\u518d\u8fc7\u4e00\u904d\u8131\u654f\u3002 */
    fun recordAccountFailure(provider: String, reason: String, code: String?) {
        val detail = Diagnostics.sanitize(listOfNotNull(reason, code).joinToString(": ")).take(MAX_DETAIL)
        lastAccountFailure = ChatGptSignInFailureRecord(now(), provider, code, detail)
    }

    private companion object {
        const val MAX_DETAIL = 160
    }
}
