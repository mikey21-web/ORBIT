package com.orbit.assistant.voice.model.adapters

import android.content.Context
import com.orbit.assistant.core.model.TtsCapabilities
import com.orbit.assistant.core.model.TtsModel
import com.orbit.assistant.i18n.AppLanguage
import com.orbit.assistant.voice.AndroidSystemTtsEngine
import com.orbit.assistant.voice.SystemTtsEngine
import com.orbit.assistant.voice.SystemTtsModel
import com.orbit.assistant.voice.model.ResolvedVoiceModel
import com.orbit.assistant.voice.model.TtsProtocol
import com.orbit.assistant.voice.model.VoiceCapability
import com.orbit.assistant.voice.model.VoiceModelError
import java.io.File

/**
 * \u5185\u7f6e Android \u7cfb\u7edf TTS:\u4e00\u6b21\u5408\u6210\u4e00\u4e2a\u5b8c\u6574 WAV,\u975e\u6d41\u5f0f,\u80fd\u529b\u58f0\u660e\u4e0d\u4ea4\u7ed9\u4e91\u7aef\u6216\u7b2c\u4e8c\u5957\u64ad\u653e\u8def\u5f84\u3002
 * \u7528\u54ea\u4e2a\u5f15\u64ce\u770b\u7ed1\u5b9a\u91cc\u7684 [com.orbit.assistant.voice.model.TtsBinding.engine](\u7a7a = \u624b\u673a\u9ed8\u8ba4\u5f15\u64ce)\u3002
 */
class AndroidSystemTtsAdapter(
    private val engineFactory: (context: Context, enginePackage: String?) -> SystemTtsEngine =
        { context, enginePackage -> AndroidSystemTtsEngine(context, enginePackage) },
) : TtsAdapter {
    override val protocol = TtsProtocol.AndroidSystem

    override fun create(context: Context, model: ResolvedVoiceModel, capabilities: TtsCapabilities): TtsModel {
        val binding = model.model.tts ?: throw VoiceModelError.Unsupported(VoiceCapability.TTS)
        if (binding.protocol != protocol) throw VoiceModelError.Unsupported(VoiceCapability.TTS, binding.protocol.name)
        val app = context.applicationContext
        val engine = binding.engine.trim().ifEmpty { null }
        return SystemTtsModel(
            context = app,
            engineFactory = { engineFactory(it, engine) },
            resolvedLanguage = { AppLanguage.resolved(app) },
            outputDir = { File(app.cacheDir, "voice") },
            maxChars = capabilities.maxChars,
        )
    }
}
