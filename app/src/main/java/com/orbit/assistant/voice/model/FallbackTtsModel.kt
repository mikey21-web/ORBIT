package com.orbit.assistant.voice.model

import com.orbit.assistant.core.model.StreamingTtsModel
import com.orbit.assistant.core.model.TtsAudioPart
import com.orbit.assistant.core.model.TtsCapabilities
import com.orbit.assistant.core.model.TtsModel
import com.orbit.assistant.core.model.TtsRequest
import com.orbit.assistant.core.model.TtsResponse
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * \u6717\u8bfb\u7684\u5907\u63f4\u94fe\u548c\u5bc6\u94a5\u6c60\u8f6e\u6362:\u6bcf\u6b21\u5408\u6210\u5148\u7528\u94fe\u5934,\u5931\u8d25\u4e86\u7531 [VoiceFailover] \u51b3\u5b9a\u6362\u4e0d\u6362\u4e0b\u4e00\u4e2a;\u6bcf\u4e2a\u6a21\u578b\u90fd\u8d70\u81ea\u5df1\u8d26\u53f7\u7684
 * \u5bc6\u94a5\u6c60([VoiceAccountResolver.withPooledKey])\u3002\u5907\u63f4\u7528\u81ea\u5df1\u7684\u9ed8\u8ba4\u97f3\u8272(\u8bf7\u6c42\u91cc\u7684\u97f3\u8272\u662f\u7ed9\u94fe\u5934\u9009\u7684,\u522b\u5bb6\u591a\u534a\u4e0d\u8ba4),
 * \u8bed\u901f\u7167\u7528\u3002\u6d41\u5f0f\u6717\u8bfb\u53ea\u5728\u8fd8\u6ca1\u4ea4\u51fa\u58f0\u97f3\u524d\u6362,\u5df2\u7ecf\u5f00\u59cb\u64ad\u4e86\u5c31\u7167\u5e38\u62a5\u9519,\u4e0d\u4f1a\u4e00\u53e5\u8bdd\u6362\u4e2a\u58f0\u97f3\u63a5\u7740\u5ff5\u3002
 */
internal class FallbackTtsModel(
    private val chain: List<VoiceModelRef>,
    private val first: ResolvedVoiceModel,
    private val resolve: (VoiceModelRef) -> ResolvedVoiceModel,
    private val accounts: VoiceAccountResolver,
    private val create: (ResolvedVoiceModel) -> TtsModel,
    private val head: TtsModel,
) : TtsModel {
    override val name: String get() = head.name
    override val capabilities: TtsCapabilities get() = head.capabilities

    /** \u5efa\u597d\u7684\u6a21\u578b\u6309\u300c\u7b2c\u51e0\u4e2a + \u54ea\u628a\u5bc6\u94a5\u300d\u7559\u7740:\u7cfb\u7edf\u5f15\u64ce\u3001HTTP \u5ba2\u6237\u7aef\u4e0d\u5fc5\u6bcf\u53e5\u8bdd\u91cd\u5efa\u3002 */
    private val built = mutableMapOf<Pair<Int, String>, TtsModel>()

    @Synchronized
    private fun modelFor(index: Int, keyed: ResolvedVoiceModel): TtsModel {
        val key = index to keyed.account.credentials.apiKey
        if (index == 0 && keyed.account.credentials.apiKey == first.account.credentials.apiKey) return head
        return built.getOrPut(key) { create(keyed) }
    }

    private fun resolveAt(ref: VoiceModelRef): ResolvedVoiceModel = if (ref == chain.first()) first else resolve(ref)

    private fun TtsRequest.forIndex(index: Int): TtsRequest = if (index == 0) this else copy(voice = null)

    override suspend fun synthesize(request: TtsRequest): TtsResponse =
        VoiceFailover.run(chain, ::resolveAt) { resolved, index ->
            accounts.withPooledKey(resolved) { keyed -> modelFor(index, keyed).synthesize(request.forIndex(index)) }
        }

    /** \u94fe\u5934\u80fd\u8fb9\u5408\u6210\u8fb9\u64ad\u65f6\u624d\u662f [StreamingTtsModel];\u5907\u63f4\u4e0d\u80fd\u6d41\u5f0f\u7684,\u6574\u6bb5\u5408\u6210\u597d\u5f53\u4e00\u4efd\u5b8c\u6574\u97f3\u9891\u4ea4\u51fa\u3002 */
    fun streamAudio(request: TtsRequest): Flow<TtsAudioPart> = flow {
        var started = false
        VoiceFailover.run(chain, ::resolveAt, mayContinue = { !started }) { resolved, index ->
            accounts.withPooledKey(resolved, mayRetry = { !started }) { keyed ->
                val model = modelFor(index, keyed)
                val piece = request.forIndex(index)
                if (model is StreamingTtsModel) {
                    model.streamAudio(piece).collect { part ->
                        // \u5148\u8bb0\u4e0b\u518d\u4ea4:\u4e0b\u6e38\u51fa\u7684\u9519\u4e5f\u7b97\u5df2\u7ecf\u5f00\u59cb,\u4e0d\u518d\u6362\u6a21\u578b\u91cd\u6765
                        started = true
                        emit(part)
                    }
                } else {
                    val response = model.synthesize(piece)
                    started = true
                    emit(TtsAudioPart.Complete(response))
                }
            }
        }
    }

    companion object {
        /** \u94fe\u5934\u80fd\u6d41\u5f0f\u5c31\u7ed9\u6d41\u5f0f\u7684\u5916\u58f3,\u5426\u5219\u666e\u901a\u7684\u3002 */
        fun of(
            chain: List<VoiceModelRef>,
            first: ResolvedVoiceModel,
            resolve: (VoiceModelRef) -> ResolvedVoiceModel,
            accounts: VoiceAccountResolver,
            create: (ResolvedVoiceModel) -> TtsModel,
        ): TtsModel {
            val head = create(first)
            val model = FallbackTtsModel(chain, first, resolve, accounts, create, head)
            if (head !is StreamingTtsModel) return model
            return object : StreamingTtsModel {
                override val name: String get() = model.name
                override val capabilities: TtsCapabilities get() = model.capabilities
                override suspend fun synthesize(request: TtsRequest): TtsResponse = model.synthesize(request)
                override fun streamAudio(request: TtsRequest): Flow<TtsAudioPart> = model.streamAudio(request)
            }
        }
    }
}
