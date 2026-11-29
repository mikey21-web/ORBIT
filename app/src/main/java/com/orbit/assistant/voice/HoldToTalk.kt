package com.orbit.assistant.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * \u6309\u4f4f\u8bf4\u8bdd\u7684\u72b6\u6001\u673a:\u6309\u4e0b\u3001\u4e0a\u6ed1\u53d6\u6d88\u6216\u76f4\u63a5\u53d1\u9001\u3001\u677e\u5f00\u3001\u5230\u70b9\u6536\u5c3e\u3001\u6536\u4f1a\u8bdd\u7684\u4e8b\u4ef6,\u7b97\u51fa\u754c\u9762\u6b64\u523b\u8be5\u663e\u793a\u4ec0\u4e48\u3002
 * \u4e0d\u78b0\u754c\u9762\u4e5f\u4e0d\u78b0\u624b\u52bf,\u5bf9\u8bdd\u8f93\u5165\u680f\u548c\u60ac\u6d6e\u80f6\u56ca\u5171\u7528;\u4f1a\u8bdd\u7531\u8c03\u7528\u65b9\u5f00\u597d\u518d\u4ea4\u8fdb\u6765([press]),
 * \u4e8b\u4ef6\u7531\u8c03\u7528\u65b9\u6536\u4e86\u8f6c\u8fdb\u6765([onEvent]),[tick] \u7531\u8c03\u7528\u65b9\u6309\u4f4f\u65f6\u5b9a\u65f6\u8c03(\u8ba1\u65f6\u3001\u5230 [maxMs] \u6536\u5c3e;\u4f1a\u8bdd\u4e0d\u5c01\u9876\u65f6\u4e0d\u6536\u5c3e)\u3002
 * \u624b\u8fd8\u6309\u7740\u65f6\u4f1a\u8bdd\u81ea\u5df1\u5148\u7ed3\u675f\u4e86(\u624b\u673a\u81ea\u5e26\u8bc6\u522b\u4e00\u6bb5\u8bf4\u5b8c\u4e0d\u518d\u91cd\u5f00\u3001\u4e2d\u9014\u51fa\u9519\u4f46\u5df2\u542c\u5230\u5b57):\u7ed3\u679c\u5148\u7559\u7740,
 * \u7b49\u624b\u6307\u79bb\u5f00\u518d\u6309\u90a3\u65f6\u7684\u843d\u70b9\u5904\u7406——\u505c\u5728\u53d6\u6d88\u4e0a\u5c31\u4e22\u6389,\u5426\u5219\u624d\u4ea4\u51fa\u53bb;\u8fd9\u6837\u4e0d\u4f1a\u5728\u7528\u6237\u60f3\u53d6\u6d88\u65f6\u628a\u5b57\u53d1\u51fa\u53bb\u3002
 * \u53ea\u5728\u4e00\u4e2a\u7ebf\u7a0b(\u4e3b\u7ebf\u7a0b)\u4e0a\u8c03\u3002
 */
class HoldToTalk(private val clock: () -> Long, private val maxMs: Long = 60_000, private val minMs: Long = 500) {
    sealed interface State {
        data object Idle : State

        /**
         * \u6309\u7740(\u6216\u521a\u677e\u5f00\u3001\u624b\u673a\u81ea\u5e26\u8bc6\u522b\u8fd8\u5728\u6536\u5c3e):[stable] \u5df2\u7ecf\u5b9a\u4e0b\u7684\u5b57,[tail] \u672b\u5c3e\u8fd8\u53ef\u80fd\u53d8\u7684\u51e0\u4e2a\u5b57\u3002
         * [ended]:\u624b\u8fd8\u6309\u7740,\u4f1a\u8bdd\u5374\u5df2\u7ecf\u7ed3\u675f\u3001\u7ed3\u679c\u7559\u7740\u7b49\u677e\u5f00\u3002
         * [sendArmed]:\u624b\u6307\u5728\u300c\u677e\u5f00 \u53d1\u9001\u300d\u4e0a(\u8f93\u5165\u6846\u7684\u300c\u5728\u542c\u300d\u5361\u7247\u91cc),\u677e\u5f00\u540e\u5b57\u76f4\u63a5\u53d1\u51fa\u3001\u4e0d\u8fdb\u8f93\u5165\u6846\u3002
         * [unlimited]:\u8fd9\u6b21\u4e0d\u5c01\u9876(\u89c1 [SpeechSession.unlimited]),\u4e0d\u5012\u6570\u3002
         */
        data class Listening(
            val stable: String,
            val tail: String,
            val level: Float,
            val elapsedMs: Long,
            val cancelArmed: Boolean,
            val live: Boolean,
            val ended: Boolean = false,
            val sendArmed: Boolean = false,
            val unlimited: Boolean = false,
        ) : State

        /** \u670d\u52a1\u5546:\u677e\u5f00\u540e\u5728\u8f6c\u6587\u5b57\u3002 */
        data object Converting : State

        /** \u754c\u9762\u62ff\u53bb\u586b\u8f93\u5165\u6846([send] \u65f6\u76f4\u63a5\u53d1\u51fa),\u7136\u540e [reset]\u3002 */
        data class Done(val text: String, val send: Boolean = false) : State

        /** null = \u6ca1\u542c\u6e05(\u4ec0\u4e48\u90fd\u6ca1\u8ba4\u51fa\u6765,\u6216\u6309\u5f97\u592a\u77ed)\u3002 */
        data class Problem(val why: SpeechFailure?) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private var session: SpeechSession? = null
    private var startedAt = 0L
    /** \u5df2\u7ecf\u677e\u5f00(\u6216\u5230\u70b9)\u4ea4\u7ed9\u4f1a\u8bdd\u6536\u5c3e;\u4e4b\u540e\u518d\u677e\u5f00\u3001\u518d\u5230\u70b9\u90fd\u4e0d\u91cd\u590d\u8c03\u3002 */
    private var released = false
    /** \u624b\u8fd8\u6309\u7740\u65f6\u4f1a\u8bdd\u5df2\u7ecf\u7ed9\u51fa\u7684\u7ed3\u679c(Done \u6216 Problem(null)),\u7b49\u677e\u5f00\u518d\u4ea4\u51fa\u53bb\u3002 */
    private var pending: State? = null
    /** \u677e\u5f00\u65f6\u624b\u6307\u5728\u300c\u677e\u5f00 \u53d1\u9001\u300d\u4e0a:\u4e4b\u540e\u5230\u7684\u6700\u7ec8\u7ed3\u679c\u76f4\u63a5\u53d1\u51fa\u3002 */
    private var sendOnFinal = false

    fun press(session: SpeechSession) {
        // \u8fd8\u6709\u4e0a\u4e00\u6bb5\u6ca1\u6536\u5b8c(\u5f88\u5c11\u89c1,\u4f8b\u5982\u4e0a\u4e00\u6bb5\u8fd8\u5728\u8f6c):\u7528\u6237\u8fd9\u6b21\u91cd\u65b0\u6309,\u4e0a\u4e00\u6bb5\u4e0d\u8981\u4e86
        this.session?.cancel()
        this.session = session
        startedAt = clock()
        released = false
        pending = null
        sendOnFinal = false
        _state.value = State.Listening("", "", 0f, 0, cancelArmed = false, live = session.live, unlimited = session.unlimited)
    }

    /** \u624b\u6307\u4ece\u6309\u4e0b\u5904\u5f80\u4e0a\u79fb\u4e86 [upPx];\u8d85\u8fc7 [thresholdPx] \u5c31\u662f\u300c\u677e\u5f00\u53d6\u6d88\u300d,\u79fb\u56de\u6765\u53c8\u6062\u590d\u3002 */
    fun drag(upPx: Float, thresholdPx: Float) = armCancel(upPx > thresholdPx)

    /** \u624b\u6307\u6b64\u523b\u5728\u4e0d\u5728\u300c\u53d6\u6d88\u300d\u4e0a;\u60ac\u6d6e\u80f6\u56ca\u7684\u843d\u70b9\u4e0d\u662f\u4e0a\u6ed1\u8ddd\u79bb,\u7531\u5b83\u76f4\u63a5\u544a\u8bc9\u8fd9\u91cc\u3002 */
    fun armCancel(armed: Boolean) = aim(cancel = armed, send = false)

    /** \u624b\u6307\u6b64\u523b\u7684\u843d\u70b9:\u53d6\u6d88\u3001\u76f4\u63a5\u53d1\u9001,\u6216\u90fd\u4e0d\u662f(\u677e\u5f00\u586b\u8fdb\u8f93\u5165\u6846)\u3002\u4e24\u4e2a\u4e0d\u4f1a\u540c\u65f6\u4e3a\u771f,\u53d6\u6d88\u4f18\u5148\u3002 */
    fun aim(cancel: Boolean, send: Boolean) {
        val s = _state.value as? State.Listening ?: return
        if (released) return
        val sending = send && !cancel
        if (cancel != s.cancelArmed || sending != s.sendArmed) _state.value = s.copy(cancelArmed = cancel, sendArmed = sending)
    }

    fun release() {
        val s = _state.value as? State.Listening ?: return
        if (released) return
        val early = pending
        val current = session
        if (current == null && early == null) return
        when {
            s.cancelArmed -> {
                current?.cancel()
                session = null
                pending = null
                _state.value = State.Idle
            }
            // \u6309\u5f97\u592a\u77ed\u591a\u534a\u662f\u8bef\u89e6:\u4e0d\u53bb\u8f6c(\u670d\u52a1\u5546\u7684\u8fd8\u8981\u82b1\u989d\u5ea6),\u5f53\u6ca1\u542c\u6e05
            clock() - startedAt < minMs -> {
                current?.cancel()
                session = null
                pending = null
                _state.value = State.Problem(null)
            }
            // \u4f1a\u8bdd\u5728\u624b\u8fd8\u6309\u7740\u65f6\u5df2\u7ecf\u7ed3\u675f:\u73b0\u5728\u624d\u628a\u7559\u7740\u7684\u7ed3\u679c\u4ea4\u51fa\u53bb
            early != null -> {
                pending = null
                _state.value = if (early is State.Done) early.copy(send = s.sendArmed) else early
            }
            current != null -> {
                released = true
                sendOnFinal = s.sendArmed
                current.release()
                // \u670d\u52a1\u5546\u7684:\u5f55\u97f3\u5668\u505c\u4e0b\u8981\u4e00\u5c0f\u4f1a\u513f,Converting \u4e8b\u4ef6\u624d\u5230;\u677e\u5f00\u5f53\u4e0b\u5c31\u663e\u793a\u5728\u8f6c,\u514d\u5f97\u8f93\u5165\u6846\u5148\u95ea\u56de\u5360\u4f4d
                if (!s.live) _state.value = State.Converting
            }
        }
    }

    /** \u6309\u7740\u65f6\u5b9a\u65f6\u8c03:\u66f4\u65b0\u7528\u65f6;\u5230 [maxMs] \u5f53\u677e\u5f00\u5904\u7406——\u5f55\u97f3\u5230\u70b9\u4f1a\u81ea\u5df1\u505c\u3001\u4e0d\u53e6\u5916\u901a\u77e5,\u4e0d\u6536\u5c3e\u5b57\u5c31\u4e22\u4e86\u3002 */
    fun tick() {
        val s = _state.value as? State.Listening ?: return
        if (released || (session == null && pending == null)) return
        val elapsed = clock() - startedAt
        if (!s.unlimited && elapsed >= maxMs) {
            _state.value = s.copy(elapsedMs = maxMs)
            release()
        } else if (elapsed != s.elapsedMs) {
            _state.value = s.copy(elapsedMs = elapsed)
        }
    }

    fun onEvent(e: SpeechEvent) {
        if (session == null) return
        val now = _state.value
        when (e) {
            // \u8f6c\u6587\u5b57\u4ee5\u540e\u670d\u52a1\u5546\u7684\u5f15\u64ce\u53ef\u80fd\u665a\u5230\u4e00\u4e2a\u97f3\u91cf:\u53ea\u5728\u542c\u7684\u65f6\u5019\u624d\u8ba4
            is SpeechEvent.Level -> if (now is State.Listening) _state.value = now.copy(level = e.value)
            is SpeechEvent.Partial -> if (now is State.Listening) _state.value = now.copy(stable = e.stable, tail = e.tail)
            SpeechEvent.Converting -> _state.value = State.Converting
            is SpeechEvent.Final -> {
                session = null
                val text = e.text.trim()
                val result = if (text.isEmpty()) State.Problem(null) else State.Done(text, send = released && sendOnFinal)
                if (released || now !is State.Listening) {
                    _state.value = result
                } else {
                    // \u624b\u8fd8\u6309\u7740:\u5148\u7559\u7740,\u754c\u9762\u7167\u65e7\u663e\u793a\u542c\u5230\u7684\u5b57;\u677e\u5f00\u65f6\u505c\u5728\u53d6\u6d88\u4e0a\u5c31\u4e22\u6389,\u5426\u5219\u624d\u4ea4\u51fa\u53bb
                    pending = result
                    _state.value = now.copy(stable = text, tail = "", level = 0f, ended = true)
                }
            }
            is SpeechEvent.Failed -> {
                session = null
                val result = State.Problem(e.why)
                // \u51fa\u9519\u4e0d\u5fc5\u7b49\u677e\u5f00(\u518d\u6309\u7740\u4e5f\u4e0d\u4f1a\u6709\u5b57\u4e86);\u53ea\u6709\u624b\u505c\u5728\u53d6\u6d88\u4e0a\u65f6\u5148\u7559\u7740,\u677e\u5f00\u5728\u53d6\u6d88\u4e0a\u5c31\u4e0d\u518d\u63d0\u793a
                if (!released && now is State.Listening && now.cancelArmed) {
                    pending = result
                    _state.value = now.copy(level = 0f, ended = true)
                } else {
                    _state.value = result
                }
            }
        }
    }

    /** \u79bb\u5f00\u9875\u9762\u3001\u8f6c\u5c4f\u3001App \u5230\u540e\u53f0:\u4e22\u6389\u8fd9\u4e00\u6bb5,\u56de\u5230\u5e73\u65f6\u3002\u53ef\u4ee5\u91cd\u590d\u8c03\u3002 */
    fun dispose() {
        session?.cancel()
        session = null
        released = false
        pending = null
        sendOnFinal = false
        _state.value = State.Idle
    }

    /** \u754c\u9762\u7528\u5b8c\u4e86 [State.Done]/[State.Problem] \u4e4b\u540e\u56de\u5230\u5e73\u65f6;\u8fd8\u5728\u542c\u3001\u5728\u8f6c\u65f6\u4e0d\u52a8\u3002 */
    fun reset() {
        val s = _state.value
        if (s is State.Done || s is State.Problem) _state.value = State.Idle
    }

    companion object {
        /**
         * \u8bf4\u7684\u8bdd\u63a5\u5728\u8f93\u5165\u6846\u5df2\u6709\u7684\u5b57\u540e\u9762:\u4e24\u8fb9\u6328\u7740\u7684\u90fd\u662f\u4e2d\u65e5\u97e9\u6587\u5b57\u6216\u5168\u89d2\u6807\u70b9\u65f6\u76f4\u63a5\u63a5\u4e0a,
         * \u5426\u5219\u4e2d\u95f4\u52a0\u4e00\u4e2a\u7a7a\u683c(\u5df2\u6709\u7684\u5b57\u4ee5\u7a7a\u767d\u7ed3\u5c3e\u65f6\u4e0d\u518d\u52a0)\u3002
         */
        fun join(existing: String, spoken: String): String {
            if (existing.isEmpty()) return spoken
            if (spoken.isEmpty()) return existing
            val left = existing.last()
            if (left.isWhitespace()) return existing + spoken
            return if (isCjk(left) && isCjk(spoken.first())) existing + spoken else "$existing $spoken"
        }

        private fun isCjk(ch: Char): Boolean {
            val block = Character.UnicodeBlock.of(ch)
            if (block == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION ||
                block == Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS
            ) return true
            return when (Character.UnicodeScript.of(ch.code)) {
                Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA,
                Character.UnicodeScript.HANGUL, Character.UnicodeScript.BOPOMOFO -> true
                else -> false
            }
        }
    }
}
