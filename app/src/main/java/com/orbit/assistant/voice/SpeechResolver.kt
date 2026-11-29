package com.orbit.assistant.voice

import com.orbit.assistant.settings.Provider

/**
 * \u624b\u673a\u81ea\u5e26\u8bc6\u522b\u7684\u80fd\u529b:\u7cfb\u7edf\u8bf4\u6709\u6ca1\u6709([available])\u3001\u662f\u4e0d\u662f\u5728\u672c\u673a\u4e0a\u8bc6\u522b(\u4e0d\u8054\u7f51)\u3001
 * \u4ee5\u53ca\u5728\u8fd9\u53f0\u624b\u673a\u4e0a\u8bd5\u8fc7\u65f6\u7406\u4e0d\u7406\u6211\u4eec([responsive];\u7cfb\u7edf\u8bf4\u6709\u3001\u8bf7\u6c42\u53d1\u8fc7\u53bb\u5374\u4e00\u4e2a\u56de\u8c03\u90fd\u4e0d\u7ed9,\u5c31\u8bb0\u6210 false)\u3002
 */
data class SystemCapability(val available: Boolean, val onDevice: Boolean, val responsive: Boolean = true) {
    /** \u771f\u80fd\u62ff\u6765\u542c\u5199:\u7cfb\u7edf\u6709\u3001\u800c\u4e14\u6ca1\u88ab\u8bb0\u6210\u4e0d\u54cd\u5e94\u3002 */
    val usable get() = available && responsive
}

/** \u8fd9\u4e00\u6b21\u5b9e\u9645\u8981\u7528\u7684\u8bc6\u522b\u5f15\u64ce;\u9009\u62e9\u7684\u4e1c\u897f\u4e0d\u5728\u4e86\u5c31\u7ed9\u51fa [Unavailable] \u548c\u539f\u56e0,\u7531\u754c\u9762\u63d0\u793a\u3002 */
sealed interface SpeechEngineSpec {
    data class System(val onDevice: Boolean) : SpeechEngineSpec
    data class Provider(val provider: com.orbit.assistant.settings.Provider, val model: String, val method: TranscribeMethod) : SpeechEngineSpec
    data class Doubao(val resourceId: String) : SpeechEngineSpec
    data class FunAsr(val url: String, val language: AsrLanguage = AsrLanguage.Auto) : SpeechEngineSpec
    data class Bailian(val model: String, val region: BailianRegion, val workspace: String = "", val language: AsrLanguage = AsrLanguage.Auto) : SpeechEngineSpec
    /** A vendor's own recognition API (upload per utterance). */
    data class Vendor(val model: String) : SpeechEngineSpec
    data class Unavailable(val why: Why) : SpeechEngineSpec
    /**
     * [SystemNoResponse]:\u624b\u673a\u81ea\u5e26\u8bc6\u522b\u7cfb\u7edf\u8bf4\u6709,\u4f46\u8bf7\u6c42\u53d1\u8fc7\u53bb\u4e00\u76f4\u6ca1\u6709\u56de\u5e94(\u5df2\u8bb0\u4e0b,\u7528\u6237\u91cd\u65b0\u9009\u5b83\u65f6\u6e05\u6389)\u3002
     * [SystemFailed]:\u624b\u673a\u81ea\u5e26\u8bc6\u522b\u672a\u80fd\u542f\u52a8,\u53ef\u4ee5\u91cd\u8bd5;\u4e0d\u636e\u6b64\u8ba4\u5b9a\u670d\u52a1\u4e0d\u5b58\u5728\u6216\u9ea6\u514b\u98ce\u88ab\u5360\u7528\u3002
     */
    enum class Why { Off, NoSystemNoModel, SystemGone, SystemNoResponse, SystemFailed, ProviderGone, DoubaoNotConfigured, BailianNotConfigured }
}

/** \u628a\u7528\u6237\u7684\u9009\u62e9\u3001\u624b\u673a\u80fd\u529b\u548c\u73b0\u6709\u670d\u52a1\u5546\u5bf9\u8d77\u6765,\u5f97\u51fa\u8fd9\u6b21\u7528\u54ea\u4e2a\u5f15\u64ce\u3002\u7eaf\u51fd\u6570,\u4e0d\u78b0\u7cfb\u7edf\u3002 */
object SpeechResolver {
    fun resolve(choice: SpeechChoice, system: SystemCapability, providers: List<Provider>): SpeechEngineSpec = when (choice) {
        SpeechChoice.Off -> SpeechEngineSpec.Unavailable(SpeechEngineSpec.Why.Off)
        is SpeechChoice.Doubao -> if (choice.resourceId in DoubaoProtocol.resources) SpeechEngineSpec.Doubao(choice.resourceId)
            else SpeechEngineSpec.Unavailable(SpeechEngineSpec.Why.DoubaoNotConfigured)
        is SpeechChoice.FunAsr -> SpeechEngineSpec.FunAsr(choice.url, choice.language)
        // \u6709\u6ca1\u6709\u5b58 Key \u7531 VoiceInput \u5f00\u4f1a\u8bdd\u65f6\u518d\u770b(Key \u4e0d\u8fdb\u9009\u62e9),\u8fd9\u91cc\u53ea\u6309\u9009\u62e9\u7ed9
        is SpeechChoice.Bailian -> SpeechEngineSpec.Bailian(choice.model, choice.region, choice.workspace, choice.language)
        // \u81ea\u5e26\u8bc6\u522b\u4e0d\u54cd\u5e94\u65f6\u7167\u5b9e\u8bf4\u3001\u6307\u53bb\u8bbe\u7f6e,\u4e0d\u6084\u6084\u6539\u7528\u8981\u82b1\u94b1\u7684\u670d\u52a1\u5546\u6a21\u578b
        SpeechChoice.Auto -> when {
            system.usable -> SpeechEngineSpec.System(system.onDevice)
            system.available -> SpeechEngineSpec.Unavailable(SpeechEngineSpec.Why.SystemNoResponse)
            else -> SpeechEngineSpec.Unavailable(SpeechEngineSpec.Why.NoSystemNoModel)
        }
        SpeechChoice.System -> when {
            system.usable -> SpeechEngineSpec.System(system.onDevice)
            system.available -> SpeechEngineSpec.Unavailable(SpeechEngineSpec.Why.SystemNoResponse)
            else -> SpeechEngineSpec.Unavailable(SpeechEngineSpec.Why.SystemGone)
        }
        is SpeechChoice.Provider -> {
            val p = providers.firstOrNull { it.id == choice.providerId }
            when {
                p == null -> SpeechEngineSpec.Unavailable(SpeechEngineSpec.Why.ProviderGone)
                else -> SpeechEngineSpec.Provider(p, choice.model, choice.method)
            }
        }
    }
}
