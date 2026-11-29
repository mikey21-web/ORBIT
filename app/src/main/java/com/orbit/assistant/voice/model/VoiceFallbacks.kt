package com.orbit.assistant.voice.model

import com.orbit.assistant.core.agent.FailoverPolicy
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.settings.movedFallbacks
import kotlinx.coroutines.CancellationException

/**
 * \u8bed\u97f3\u7684\u5907\u63f4\u94fe([VoiceSelections.sttFallbacks] / [VoiceSelections.ttsFallbacks])\u600e\u4e48\u6539\u3002\u7eaf\u51fd\u6570,
 * [VoiceCatalogStore] \u548c\u754c\u9762\u90fd\u6309\u5b83\u7b97;\u89c4\u5219\u548c\u5bf9\u8bdd\u6a21\u578b\u7684\u5907\u63f4\u94fe([com.orbit.assistant.settings.setFallback])\u4e00\u6837\u3002
 */
object VoiceFallbacks {
    /** \u4e00\u6761\u94fe\u6700\u591a\u51e0\u4e2a\u5907\u63f4\u3002\u8bed\u97f3\u662f\u8fb9\u8bf4\u8fb9\u7b49\u7684,\u94fe\u592a\u957f\u6700\u574f\u8981\u7b49\u5f88\u4e45\u3002 */
    const val MAX = 3

    /**
     * \u53ea\u6536\u6574\u6bb5\u4e0a\u4f20\u8bc6\u522b\u7684\u6a21\u578b:\u677e\u624b\u540e\u628a\u6574\u6bb5\u5f55\u97f3\u4ea4\u51fa\u53bb\u8f6c\u5199,\u5931\u8d25\u4e86\u540c\u4e00\u6bb5\u5f55\u97f3\u53ef\u4ee5\u4ea4\u7ed9\u4e0b\u4e00\u4e2a\u3002
     * \u8fb9\u8bf4\u8fb9\u51fa\u5b57\u7684\u6d41\u5f0f\u8bc6\u522b(\u548c\u7cfb\u7edf\u8bc6\u522b)\u5728\u8bf4\u8bdd\u8fc7\u7a0b\u4e2d\u5c31\u8fde\u7740\u670d\u52a1,\u4e2d\u9014\u6362\u4e0d\u4e86,\u4e0d\u8fdb\u94fe\u4e5f\u4e0d\u5f53\u94fe\u5934\u3002
     */
    val UTTERANCE_STT_PROTOCOLS: Set<SttProtocol> = setOf(
        SttProtocol.AudioTranscriptions,
        SttProtocol.ChatInputAudio,
        SttProtocol.GeminiInline,
        SttProtocol.ElevenLabsUpload,
        SttProtocol.DeepgramUpload,
        SttProtocol.AzureShortAudio,
        SttProtocol.TencentSentence,
        SttProtocol.XfyunDictation,
    )

    /** [model] \u80fd\u4e0d\u80fd\u8fdb [capability] \u7684\u5907\u63f4\u94fe(\u4e5f\u662f\u8fd9\u6761\u94fe\u80fd\u4e0d\u80fd\u6302\u5728\u5b83\u540e\u9762)\u3002\u5b9e\u65f6\u901a\u8bdd\u6ca1\u6709\u5907\u63f4\u94fe\u3002 */
    fun eligible(model: VoiceModel, capability: VoiceCapability): Boolean = when (capability) {
        VoiceCapability.STT -> model.stt?.protocol in UTTERANCE_STT_PROTOCOLS
        VoiceCapability.TTS -> model.tts != null
        VoiceCapability.REALTIME -> false
    }

    /**
     * \u6539\u7b2c [slot] \u4f4d:[ref] \u4e3a null \u662f\u64a4\u6389\u8fd9\u4e00\u4f4d(\u540e\u9762\u7684\u5f80\u524d\u8865);\u5df2\u5728\u94fe\u91cc\u7684\u662f\u79fb\u5230\u76ee\u6807\u4f4d(\u4e0d\u91cd\u590d\u5360\u4f4d);
     * \u65b0\u7684\u5728\u76ee\u6807\u4f4d\u6709\u4eba\u65f6\u66ff\u6362\u3001\u94fe\u6ca1\u6ee1\u65f6\u63a5\u5728\u672b\u5c3e\u3002\u8d8a\u754c\u6216\u94fe\u6ee1\u8fd4\u56de null\u3002
     */
    fun set(chain: List<VoiceModelRef>, slot: Int, ref: VoiceModelRef?): List<VoiceModelRef>? {
        if (slot < 0 || slot >= MAX) return null
        return when {
            ref == null -> if (slot in chain.indices) chain.toMutableList().apply { removeAt(slot) } else chain
            ref in chain -> {
                val rest = chain.filter { it != ref }
                rest.toMutableList().apply { add(minOf(slot, rest.size), ref) }
            }
            slot in chain.indices -> chain.toMutableList().apply { this[slot] = ref }
            chain.size < MAX -> chain + ref
            else -> null
        }
    }

    /** \u7b2c [from] \u4f4d\u632a\u5230\u7b2c [to] \u4f4d;\u548c\u5bf9\u8bdd\u5907\u63f4\u94fe\u540c\u4e00\u4e2a\u7b97\u6cd5\u3002\u8d8a\u754c\u4e3a null\u3002 */
    fun moved(chain: List<VoiceModelRef>, from: Int, to: Int): List<VoiceModelRef>? = movedFallbacks(chain, from, to)

    /**
     * \u5b58\u4e4b\u524d\u6536\u62fe\u4e00\u904d:\u53bb\u91cd,\u53bb\u6389\u94fe\u5934 [primary] \u81ea\u5df1\u3001\u80fd\u529b\u4e0d\u5bf9\u7684\u3001[usable] \u8bf4\u5df2\u7ecf\u4e0d\u5728\u76ee\u5f55\u91cc\u6216\u4e0d\u80fd\u8fdb\u94fe\u7684,\u622a\u5230 [MAX]\u3002
     */
    fun normalized(
        chain: List<VoiceModelRef>,
        primary: VoiceModelRef?,
        capability: VoiceCapability,
        usable: (VoiceModelRef) -> Boolean,
    ): List<VoiceModelRef> = chain
        .asSequence()
        .distinct()
        .filter { it.capability == capability && it != primary && usable(it) }
        .take(MAX)
        .toList()
}

/**
 * \u8bed\u97f3\u8fd9\u4e00\u6b65\u5931\u8d25\u540e\u8981\u4e0d\u8981\u6362\u94fe\u4e0a\u7684\u4e0b\u4e00\u4e2a:\u5224\u65ad\u53ea\u6709\u8fd9\u4e00\u5904\u3002\u670d\u52a1\u5546\u8fd4\u56de\u7684\u9519\u8bef([ModelError],\u53ef\u80fd\u88ab\u8bed\u97f3\u5c42\u5305\u4e86\u4e00\u5c42)
 * \u4ea4\u7ed9\u5bf9\u8bdd\u6a21\u578b\u94fe\u540c\u4e00\u4e2a\u5224\u65ad [FailoverPolicy.canFailover](\u9650\u6d41\u30015xx\u3001\u7f51\u7edc\u3001\u9274\u6743\u3001\u989d\u5ea6\u3001\u6a21\u578b\u4e0d\u5728……\u6362;
 * \u5185\u5bb9\u88ab\u62d2\u3001\u8bf7\u6c42\u4e0d\u5bf9\u3001\u56de\u590d\u89e3\u6790\u4e0d\u4e86\u4e0d\u6362)\u3002\u8bed\u97f3\u81ea\u5df1\u7684\u5206\u7c7b\u91cc:\u8d85\u65f6\u3001\u7f51\u7edc\u3001\u9650\u6d41\u3001\u9274\u6743\u3001\u8fd9\u4e2a\u6a21\u578b\u6ca1\u914d\u597d
 * (\u7f3a\u51ed\u636e\u3001\u7f3a\u5730\u5740)\u3001\u8bbe\u5907\u4e0a\u7684\u5f15\u64ce\u4e0d\u5728,\u90fd\u662f\u8fd9\u4e2a\u6a21\u578b/\u8d26\u53f7\u7684\u4e8b,\u6362;\u53d6\u6d88\u3001\u56de\u590d\u89e3\u6790\u4e0d\u4e86\u4e0d\u6362\u3002
 */
object VoiceFailover {
    fun canTryNext(error: Throwable): Boolean {
        if (error is CancellationException || error is VoiceModelError.Cancelled) return false
        val modelError = generateSequence(error) { it.cause }.take(8).firstOrNull { it is ModelError }
        if (modelError != null) return FailoverPolicy.canFailover(modelError)
        return when (VoiceModelError.from(error).category) {
            VoiceErrorCategory.TIMEOUT,
            VoiceErrorCategory.NETWORK,
            VoiceErrorCategory.RATE_LIMITED,
            VoiceErrorCategory.AUTH_FAILED,
            VoiceErrorCategory.MISSING_CREDENTIALS,
            VoiceErrorCategory.INCOMPLETE_CONFIG,
            VoiceErrorCategory.SYSTEM_UNAVAILABLE -> true
            VoiceErrorCategory.UNSUPPORTED,
            VoiceErrorCategory.PROTOCOL_ERROR,
            VoiceErrorCategory.CANCELLED -> false
        }
    }

    /**
     * \u6309 [candidates] \u7684\u987a\u5e8f\u8bd5:\u6bcf\u4e2a\u5148 [resolve](\u8bfb\u8d26\u53f7;\u6ca1\u914d\u597d\u7684\u5907\u63f4\u76f4\u63a5\u8df3\u8fc7,\u94fe\u5934\u6ca1\u914d\u597d\u7167\u5e38\u629b),\u518d [attempt]\u3002
     * \u5931\u8d25\u4e86 [canTryNext] \u8bf4\u6362\u3001\u4e14 [mayContinue] \u8fd8\u5141\u8bb8(\u6bd4\u5982\u6d41\u5f0f\u6717\u8bfb\u8fd8\u6ca1\u4ea4\u51fa\u58f0\u97f3)\u624d\u8bd5\u4e0b\u4e00\u4e2a;
     * \u90fd\u4e0d\u884c\u629b\u6700\u540e\u4e00\u6b21\u771f\u6b63\u53d1\u51fa\u53bb\u7684\u8bf7\u6c42\u7684\u9519\u8bef,\u6ca1\u53d1\u51fa\u53bb\u8fc7\u624d\u629b\u914d\u7f6e\u9519\u8bef\u3002
     */
    suspend fun <C, M, T> run(
        candidates: List<C>,
        resolve: (C) -> M,
        mayContinue: () -> Boolean = { true },
        attempt: suspend (model: M, index: Int) -> T,
    ): T {
        require(candidates.isNotEmpty())
        var lastAttemptError: Throwable? = null
        var lastConfigError: Throwable? = null
        for ((index, candidate) in candidates.withIndex()) {
            val model = try {
                resolve(candidate)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (index == 0) throw e
                lastConfigError = e
                continue
            }
            try {
                return attempt(model, index)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastAttemptError = e
                if (!canTryNext(e) || !mayContinue()) throw e
            }
        }
        throw lastAttemptError ?: lastConfigError!!
    }
}
