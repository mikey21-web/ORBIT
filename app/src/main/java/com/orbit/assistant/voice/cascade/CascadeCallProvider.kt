package com.orbit.assistant.voice.cascade

import com.orbit.assistant.calls.CallRealtimeProvider
import com.orbit.assistant.calls.CallRealtimeSession
import com.orbit.assistant.calls.CallVoiceProfile
import com.orbit.assistant.calls.VolcRealtimeCredentials
import com.orbit.assistant.calls.VolcRealtimeProtocol
import com.orbit.assistant.core.frontdesk.DeskBackground
import com.orbit.assistant.core.frontdesk.LlmBrain
import com.orbit.assistant.voice.model.VoiceModelError
import kotlinx.serialization.json.JsonObject

/**
 * A standard call behind the realtime provider seam. The phone call's prompt becomes the thinking model's
 * instructions, and its keypad and ask-the-owner tools are offered as functions; credentials come from the voice models themselves.
 */
class CascadeCallProvider(
    private val engine: CascadeEngine,
    private val use: CallUse,
    private val language: String? = null,
    /** \u7535\u8bdd\u524d\u53f0\u7684\u5c3e\u968f\u9644\u6ce8(\u8fd9\u901a\u7535\u8bdd\u6240\u5c5e\u4efb\u52a1\u7684\u72b6\u6001),\u6bcf\u6b21\u8c03\u6a21\u578b\u524d\u53d6\u4e00\u6b21;\u6ca1\u6709\u6240\u5c5e\u4efb\u52a1\u65f6\u4e3a null\u3002 */
    private val background: DeskBackground? = null,
) : CallRealtimeProvider {
    override fun validate(profile: CallVoiceProfile, systemPrompt: String, enablePhoneDtmf: Boolean) {
        engine.blocker(use)?.let { throw VoiceModelError.IncompleteConfig("Standard call is not ready: $it") }
    }

    override suspend fun connect(
        profile: CallVoiceProfile,
        credentials: VolcRealtimeCredentials,
        systemPrompt: String,
        enablePhoneDtmf: Boolean,
    ): CallRealtimeSession {
        // \u8fd0\u8425\u5546\u7535\u8bdd:\u62e8\u53f7\u952e + \u7535\u8bdd\u524d\u53f0(\u53ea\u6709\u8bf7\u793a\u4e3b\u4eba)
        val tools = if (enablePhoneDtmf) VolcRealtimeProtocol.phoneCallTools().map { LlmBrain.toolSpec(it as JsonObject) } else emptyList()
        return engine.open(use, systemPrompt, tools, language, background = background)
    }
}
