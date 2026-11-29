package com.orbit.assistant.calls

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonObject

interface CallRealtimeSession : AutoCloseable {
    val events: Flow<VolcRealtimeEvent>
    val playbackTruncation: CallPlaybackTruncation? get() = null
    val inputSampleRate: Int get() = VolcRealtimeClient.INPUT_SAMPLE_RATE
    val outputSampleRate: Int get() = VolcRealtimeClient.OUTPUT_SAMPLE_RATE
    val inputChunkBytes: Int get() = VolcRealtimeClient.INPUT_CHUNK_BYTES
    fun sendPcm16(bytes: ByteArray, byteCount: Int = bytes.size): Boolean
    fun sendGreeting(text: String): Boolean
    fun setMuted(muted: Boolean): Boolean
    fun sendToolResult(callId: String, result: JsonObject): Boolean = false
    /**
     * \u540e\u53f0\u4efb\u52a1\u6765\u4e86\u6d88\u606f:\u7b49\u624b\u4e0a\u8fd9\u53e5\u8bf4\u5b8c\u3001\u7528\u6237\u4e5f\u6ca1\u5728\u8bf4\u8bdd\u65f6\u518d\u8bf4,\u4e0d\u6253\u65ad;\u8bf4\u4e0d\u4e86\u8fd4\u56de false(\u8c03\u7528\u65b9\u6539\u8d70\u522b\u7684\u8def)\u3002
     * \u6536\u4e0b\u7684\u6d88\u606f\u6700\u540e\u4e00\u5b9a\u56de\u4e00\u6b21 [ended]:\u8bf4\u5b8c\u4e86\u4e3a true;\u88ab\u63d2\u8bdd\u6253\u65ad\u3001\u6216\u6ca1\u8f6e\u5230\u8bf4\u901a\u8bdd\u5c31\u65ad\u4e86\u4e3a false\u3002
     */
    fun sendNotice(text: String, ended: (spoken: Boolean) -> Unit = {}): Boolean = false
    /**
     * \u4ea4\u7ed9\u6a21\u578b\u7684\u4e00\u6761\u63d0\u793a(\u4e0d\u662f\u5bf9\u65b9\u8bf4\u7684\u8bdd,\u4e5f\u4e0d\u539f\u6837\u5ff5):\u6a21\u578b\u8bfb\u4e86\u4ee5\u540e\u7528\u81ea\u5df1\u7684\u8bdd\u63a5\u7740\u8bf4\u3002\u6392\u961f\u3001[ended] \u7684\u7ea6\u5b9a\u540c [sendNotice]\u3002
     * \u534f\u8bae\u6ca1\u6709\u80fd\u8ba9\u6a21\u578b\u63a5\u7740\u56de\u8bdd\u7684\u6587\u5b57\u8f93\u5165\u65f6\u8fd4\u56de false,\u8c03\u7528\u65b9\u6539\u8d70\u522b\u7684\u8def\u3002
     */
    fun sendCue(text: String, ended: (spoken: Boolean) -> Unit = {}): Boolean = false

    /** \u53ea\u7ed9\u6a21\u578b\u5f53\u80cc\u666f\u7684\u4e00\u6761\u63d0\u793a:\u52a0\u8fdb\u4e0a\u4e0b\u6587,\u4e0d\u8ba9\u5b83\u4e3a\u6b64\u5f00\u53e3;\u534f\u8bae\u6ca1\u6709\u8fd9\u79cd\u8f93\u5165\u65f6\u8fd4\u56de false\u3002 */
    fun sendContext(text: String): Boolean = false

    /** \u7528\u6237\u6253\u5b57\u8bf4\u7684\u8bdd,\u5f53\u6210\u4e00\u53e5\u8bdd\u6765\u56de;\u4e0d\u652f\u6301\u8fd4\u56de false\u3002 */
    fun sendUserText(text: String): Boolean = false
    override fun close()
}

interface CallRealtimeProvider {
    /** Local validation only: invalid config must fail before an outgoing carrier call is placed. */
    fun validate(profile: CallVoiceProfile, systemPrompt: String, enablePhoneDtmf: Boolean = false) {}

    suspend fun connect(
        profile: CallVoiceProfile,
        credentials: VolcRealtimeCredentials,
        systemPrompt: String,
        enablePhoneDtmf: Boolean = false,
    ): CallRealtimeSession
}

class ProfileRealtimeProvider : CallRealtimeProvider {
    private fun config(profile: CallVoiceProfile, systemPrompt: String, enablePhoneDtmf: Boolean): VolcRealtimeConfig {
        if (profile.protocol == CallVoiceProtocol.OPENAI_REALTIME) require(profile.endpoint == OpenAiCallProtocol.ENDPOINT)
        return VolcRealtimeConfig(systemPrompt = systemPrompt, speaker = profile.speaker, model = profile.model, enablePhoneDtmf = enablePhoneDtmf, protocol = profile.protocol)
    }

    override fun validate(profile: CallVoiceProfile, systemPrompt: String, enablePhoneDtmf: Boolean) {
        config(profile, systemPrompt, enablePhoneDtmf)
    }

    override suspend fun connect(
        profile: CallVoiceProfile,
        credentials: VolcRealtimeCredentials,
        systemPrompt: String,
        enablePhoneDtmf: Boolean,
    ): CallRealtimeSession {
        return VolcRealtimeClient(endpoint = profile.endpoint).connect(credentials, config(profile, systemPrompt, enablePhoneDtmf))
    }
}
