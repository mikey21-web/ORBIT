package com.orbit.assistant.voice

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * \u4e00\u6b21\u6309\u4f4f\u8bf4\u8bdd\u7684\u4f1a\u8bdd,\u4e24\u79cd\u5f15\u64ce(\u624b\u673a\u81ea\u5e26\u8bc6\u522b\u3001\u670d\u52a1\u5546\u8f6c\u5199)\u5bf9\u754c\u9762\u957f\u4e00\u4e2a\u6837:
 * \u754c\u9762\u53ea\u6536 [events]\u3001\u5728\u677e\u5f00\u65f6\u8c03 [release]\u3001\u5728\u53d6\u6d88\u65f6\u8c03 [cancel],\u4e0d\u7528\u7ba1\u80cc\u540e\u662f\u54ea\u79cd\u5f15\u64ce\u3002
 */
sealed interface SpeechEvent {
    /** 0..1,\u753b\u6ce2\u5f62\u3002 */
    data class Level(val value: Float) : SpeechEvent

    /** \u5230\u6b64\u523b\u542c\u5230\u7684\u5168\u6587:[tail] \u662f\u672b\u5c3e\u8fd8\u53ef\u80fd\u53d8\u7684\u51e0\u4e2a\u5b57,\u5176\u4f59\u662f [stable]\u3002 */
    data class Partial(val stable: String, val tail: String) : SpeechEvent

    /** \u670d\u52a1\u5546:\u677e\u5f00\u540e\u5728\u8f6c\u3002 */
    data object Converting : SpeechEvent

    /** \u6700\u7ec8\u6587\u5b57;\u7a7a\u4e32 = \u6ca1\u542c\u6e05\u3002 */
    data class Final(val text: String) : SpeechEvent

    data class Failed(val why: SpeechFailure) : SpeechEvent
}

sealed interface SpeechFailure {
    data object NoPermission : SpeechFailure
    data object Busy : SpeechFailure
    data object Network : SpeechFailure
    /** \u672c\u673a\u5f55\u97f3\u5668\u8d77\u4e0d\u6765(\u670d\u52a1\u5546\u8f6c\u5199\u7528\u7684\u5f55\u97f3):\u53ef\u80fd\u88ab\u522b\u7684\u5e94\u7528\u5360\u7740;\u8bc6\u522b\u670d\u52a1\u521d\u59cb\u5316\u5931\u8d25\u53e6\u884c\u8bf4\u660e\u3002 */
    data object MicUnavailable : SpeechFailure
    /**
     * \u8bc6\u522b\u670d\u52a1\u62a5\u5f55\u97f3\u51fa\u9519(ERROR_AUDIO):\u5f55\u97f3\u6743\u9650\u7ed9\u4e86\u4e5f\u53ef\u80fd\u5f55\u4e0d\u5230,\u4f8b\u5982\u7cfb\u7edf\u7684\u9ea6\u514b\u98ce\u4f7f\u7528\u603b\u5f00\u5173\u5173\u7740,
     * \u6216\u7cfb\u7edf\u6743\u9650\u7ba1\u7406\u91cc\u5355\u72ec\u5173\u6389\u4e86\u9ea6\u514b\u98ce\u3002\u754c\u9762\u636e\u6b64\u8bf4\u660e\u8be5\u53bb\u54ea\u91cc\u770b\u3002
     */
    data object AudioError : SpeechFailure
    /**
     * \u8bc6\u522b\u670d\u52a1\u8bf4\u6ca1\u6709\u6743\u9650,\u800c\u4e14\u67e5\u5f97\u51fa\u6765\u662f\u5b83\u81ea\u5df1(\u53e6\u4e00\u4e2a\u5e94\u7528)\u6ca1\u6709\u5f55\u97f3\u6743\u9650,\u4e0d\u662f Orbit \u6ca1\u6709(\u89c1 [SpeechServiceMic])\u3002
     * \u754c\u9762\u636e\u6b64\u8bf4\u660e,\u5e76\u5e26\u7528\u6237\u53bb\u90a3\u4e2a\u5e94\u7528\u7684\u8bbe\u7f6e\u9875\u3002
     */
    data class ServiceNoPermission(val service: SpeechServiceTarget) : SpeechFailure
    data class Provider(val error: Exception) : SpeechFailure
    data class Unavailable(val why: SpeechEngineSpec.Why) : SpeechFailure
}

interface SpeechSession {
    /** \u53ea\u7ed9\u4e00\u4e2a\u6536\u96c6\u8005;\u6bcf\u4e2a\u4e8b\u4ef6\u53ea\u9001\u4e00\u6b21,[SpeechEvent.Final]/[SpeechEvent.Failed] \u4e4b\u540e\u6216 [cancel] \u4e4b\u540e\u6d41\u5c31\u7ed3\u675f\u3002 */
    val events: Flow<SpeechEvent>

    /** \u80fd\u8fb9\u8bf4\u8fb9\u51fa\u5b57(\u7cfb\u7edf\u3001\u539f\u751f\u6d41\u5f0f ASR \u4e3a true,\u6574\u6bb5\u6587\u4ef6\u8f6c\u5199\u4e3a false)\u3002 */
    val live: Boolean

    /**
     * \u6309\u4f4f\u591a\u4e45\u90fd\u884c:\u8fb9\u8bf4\u8fb9\u4f20\u3001\u4e0d\u6512\u6574\u6bb5\u5f55\u97f3\u7684\u6d41\u5f0f\u8bc6\u522b,\u4e0d\u53d7\u6309\u4f4f\u8bf4\u8bdd\u7684 60 \u79d2\u5c01\u9876,\u4e5f\u4e0d\u5012\u6570\u3002
     * \u9ed8\u8ba4 false(\u624b\u673a\u81ea\u5e26\u8bc6\u522b\u3001\u6574\u6bb5\u8f6c\u5199\u548c\u5176\u4f59\u5f15\u64ce\u7167\u65e7\u5c01\u9876)\u3002
     */
    val unlimited: Boolean get() = false

    /** \u677e\u5f00:\u6536\u5c3e\u5e76\u7ed9 Final\u3002 */
    fun release()

    /** \u4e22\u6389;\u5e42\u7b49\u3002 */
    fun cancel()
}

/**
 * \u4f1a\u8bdd\u7684\u4e8b\u4ef6\u51fa\u53e3:\u65e0\u754c\u7f13\u51b2,\u754c\u9762\u665a\u4e00\u70b9\u5f00\u59cb\u6536\u4e5f\u4e0d\u4e22;\u7ed3\u675f\u4e8b\u4ef6\u53d1\u51fa\u540e\u5173\u4e0a\u3002
 * \u53d6\u6d88\u65f6\u8fde\u540c\u8fd8\u6ca1\u88ab\u6536\u8d70\u7684\u4e00\u8d77\u4e22\u6389——\u7528\u6237\u5df2\u7ecf\u4e0d\u8981\u8fd9\u6b21\u4e86,\u8fdf\u5230\u7684\u7ed3\u679c\u4e0d\u8be5\u518d\u5192\u51fa\u6765\u3002
 */
internal class SessionEvents {
    private val channel = Channel<SpeechEvent>(Channel.UNLIMITED)

    @Volatile
    var cancelled = false
        private set

    @Volatile
    var finished = false
        private set

    val flow: Flow<SpeechEvent> = channel.receiveAsFlow().filter { !cancelled }

    fun send(e: SpeechEvent) {
        if (!finished && !cancelled) channel.trySend(e)
    }

    /** \u53d1\u6700\u540e\u4e00\u4e2a\u4e8b\u4ef6\u5e76\u5173\u4e0a;\u5df2\u7ecf\u7ed3\u675f\u6216\u53d6\u6d88\u4e86\u5c31\u4ec0\u4e48\u90fd\u4e0d\u505a\u3002\u8fd4\u56de\u8fd9\u6b21\u662f\u4e0d\u662f\u771f\u7684\u53d1\u4e86\u3002 */
    @Synchronized
    fun finish(e: SpeechEvent): Boolean {
        if (finished || cancelled) return false
        finished = true
        channel.trySend(e)
        channel.close()
        return true
    }

    /** \u8fd4\u56de\u8fd9\u6b21\u662f\u4e0d\u662f\u7b2c\u4e00\u6b21\u53d6\u6d88\u3002 */
    @Synchronized
    fun cancel(): Boolean {
        if (cancelled) return false
        cancelled = true
        channel.close()
        return true
    }
}

/** \u4e00\u5f00\u59cb\u5c31\u7528\u4e0d\u4e86\u7684\u4f1a\u8bdd(\u6ca1\u6743\u9650\u3001\u5f15\u64ce\u4e0d\u53ef\u7528):\u53ea\u53d1\u4e00\u4e2a Failed\u3002 */
internal class FailedSession(why: SpeechFailure) : SpeechSession {
    private val out = SessionEvents().also { it.finish(SpeechEvent.Failed(why)) }
    override val events: Flow<SpeechEvent> = out.flow
    override val live = false
    override fun release() {}
    override fun cancel() { out.cancel() }
}
