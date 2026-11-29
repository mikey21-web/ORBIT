package com.orbit.assistant.voice.cascade

import android.content.Context
import android.util.Log
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.frontdesk.DeskBackground
import com.orbit.assistant.core.frontdesk.LlmBrain
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.model.TtsCapabilities
import com.orbit.assistant.core.model.TtsRequest
import com.orbit.assistant.frontdesk.deskModel
import com.orbit.assistant.settings.VoiceSettings
import com.orbit.assistant.voice.Pcm16
import com.orbit.assistant.voice.model.CallEngine
import com.orbit.assistant.voice.model.SttSelection
import com.orbit.assistant.voice.model.SttSelectionController
import com.orbit.assistant.voice.model.VoiceErrorCategory
import com.orbit.assistant.voice.model.VoiceModelEnvironment
import com.orbit.assistant.voice.model.VoiceModelError
import com.orbit.assistant.voice.model.VoiceModelRef
import com.orbit.assistant.voice.model.VoiceSelections
import com.orbit.assistant.voice.model.adapters.SttHooks

/** Which call is asking: the in-app voice call or an AI phone call (which may have its own models). */
enum class CallUse { InApp, Phone }

/** Why a standard call cannot start; each one has a settings page that fixes it. */
enum class StandardBlocker { NoListenModel, ListenNotConfigured, NoSpeakModel, SpeakNotConfigured, NoThinkModel }

/**
 * Builds standard (listen → think → speak) calls from the voice selections. Device speech recognition cannot hear
 * a call's audio, so listening always uses a service model.
 */
class CascadeEngine(private val context: Context, private val environment: VoiceModelEnvironment = VoiceModelEnvironment.get(context)) {
    private val selections: VoiceSelections get() = environment.catalog.state.value.selections

    fun engine(use: CallUse): CallEngine = when (use) {
        CallUse.InApp -> selections.resolvedEngine
        CallUse.Phone -> selections.resolvedCallEngine
    }

    fun listenRef(use: CallUse): VoiceModelRef? {
        val shared = (selections.stt as? SttSelection.Model)?.ref?.takeIf { it != SttSelectionController.SYSTEM_STT_REF }
        return when (use) {
            CallUse.InApp -> shared
            CallUse.Phone -> selections.callStt ?: shared
        }
    }

    fun speakRef(use: CallUse): VoiceModelRef? = when (use) {
        CallUse.InApp -> selections.tts
        CallUse.Phone -> selections.callTts ?: selections.tts
    }

    /** The phone's own voice when calls have their own speak model, else the voice chosen for reading aloud. */
    private fun voice(use: CallUse): String? =
        selections.callTtsVoice.takeIf { use == CallUse.Phone && selections.callTts != null && it.isNotBlank() }
            ?: VoiceSettings.get(context).state.value.voice.takeIf { it.isNotBlank() && !(use == CallUse.Phone && selections.callTts != null) }

    /** \u548c\u524d\u53f0\u7528\u540c\u4e00\u4e2a\u601d\u8003\u6a21\u578b(\u89c1 [deskModel])\u3002 */
    private fun thinkModel(): ChatModel? = deskModel(context)

    /** The first thing missing, or null when a standard call can start. Reads no secrets. */
    fun blocker(use: CallUse): StandardBlocker? {
        val listen = listenRef(use) ?: return StandardBlocker.NoListenModel
        if (!configured(listen)) return StandardBlocker.ListenNotConfigured
        val speak = speakRef(use) ?: return StandardBlocker.NoSpeakModel
        if (!configured(speak)) return StandardBlocker.SpeakNotConfigured
        if (thinkModel() == null) return StandardBlocker.NoThinkModel
        return null
    }

    private fun configured(ref: VoiceModelRef): Boolean = runCatching {
        val snapshot = environment.catalog.state.value
        val service = snapshot.services.firstOrNull { it.id == ref.serviceId } ?: return false
        snapshot.models.any { it.serviceId == ref.serviceId && it.id == ref.modelId } &&
            environment.accountResolver.credentialsConfigured(service)
    }.getOrDefault(false)

    /**
     * Opens a standard call. [instructions] are the call's own rules (phone policy, or the in-app voice rules);
     * [tools] are offered to the thinking model and surface as function calls. Throws [VoiceModelError] when
     * something is missing. [prior] seeds the thinking model's history with the conversation so far (only when the
     * brain has none yet); [background] is fetched before every model call (the front desk's task board and memory).
     */
    fun open(
        use: CallUse,
        instructions: String,
        tools: List<ToolSpec>,
        language: String?,
        prior: List<Turn> = emptyList(),
        background: DeskBackground? = null,
    ): CascadeVoiceSession {
        blocker(use)?.let { throw VoiceModelError.IncompleteConfig("Standard call is not ready: $it") }
        val listen = listenRef(use)!!
        val speakRef = speakRef(use)!!
        val think = thinkModel() ?: throw VoiceModelError.IncompleteConfig("No chat model")
        // \u9009\u7684\u5c31\u662f\u6717\u8bfb/\u8bed\u97f3\u8f93\u5165\u90a3\u4e00\u4e2a\u65f6\u5e26\u4e0a\u5b83\u7684\u5907\u63f4\u94fe(\u89c1 backupsFor),AI \u7535\u8bdd\u81ea\u5df1\u53e6\u9009\u7684\u4e0d\u5e26
        val tts = environment.tts.createSpeaker(context, speakRef, TtsCapabilities())
        val listenBackups = environment.stt.backupsFor(listen)
        val voice = voice(use)
        val speed = VoiceSettings.get(context).state.value.speed.takeIf { it > 0f && it != 1f }
        // \u53e3\u8bed\u8bf4\u660e\u53ea\u653e\u4e00\u6b21:\u524d\u53f0\u7684\u53e3\u8bed\u63d0\u793a\u8bcd\u81ea\u5df1\u5df2\u7ecf\u5e26\u7740\u3002
        val system = if (instructions.startsWith(LlmBrain.SPOKEN_STYLE)) instructions else LlmBrain.SPOKEN_STYLE + "\n\n" + instructions
        val brain = LlmBrain(think, system, tools, background = background, log = { Log.w(TAG, it) })
        brain.seed(prior)
        val s = selections
        return CascadeVoiceSession(
            brain = brain,
            listen = { feed -> environment.stt.start(context, listen, language, SttHooks(recorder = feed), listenBackups) },
            speak = { text ->
                val response = tts.synthesize(TtsRequest(text, voice = voice, speed = speed, format = "wav"))
                val wav = Pcm16.parseWav(response.bytes)
                    ?: throw VoiceModelError.Protocol(VoiceErrorCategory.UNSUPPORTED, "Speech is not WAV audio")
                CascadeVoiceSession.PcmAudioOut(Pcm16.toBytes(wav.samples), wav.sampleRate)
            },
            silenceMs = s.silenceMs.coerceIn(VoiceSelections.MIN_SILENCE_MS, VoiceSelections.MAX_SILENCE_MS),
            bargeIn = s.bargeIn,
        )
    }

    private companion object {
        const val TAG = "OrbitCascade"
    }
}
