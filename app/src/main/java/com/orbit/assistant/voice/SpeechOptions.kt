package com.orbit.assistant.voice

import com.orbit.assistant.R
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.settings.Provider

/**
 * \u8bbe\u7f6e › \u6a21\u578b \u91cc\u300c\u8bed\u97f3\u8f6c\u6587\u5b57\u300d\u7528\u5230\u7684\u7eaf\u903b\u8f91:\u9009\u62e9\u9875\u600e\u4e48\u7ed9\u670d\u52a1\u5546\u5206\u7ec4\u3001\u7528\u9014\u5361\u7247\u53f3\u8fb9\u5199\u4ec0\u4e48\u3002
 * \u4e0d\u78b0\u754c\u9762\u548c\u7f51\u7edc,\u6240\u4ee5\u80fd\u76f4\u63a5\u5355\u6d4b\u3002
 */
object SpeechOptions {
    /**
     * \u9009\u62e9\u9875\u91cc\u7684\u4e00\u7ec4:[models] \u53ea\u653e\u50cf\u8bed\u97f3\u6a21\u578b\u7684\u3002\u6bcf\u7ec4\u4e0b\u9762\u90fd\u53e6\u6709\u4e00\u4e2a\u624b\u586b\u5165\u53e3(\u754c\u9762\u8d1f\u8d23):
     * \u670d\u52a1\u5546\u7684\u6a21\u578b\u5217\u8868\u5e38\u5e38\u4e0d\u5168,\u8bed\u97f3\u6a21\u578b\u5c24\u5176\u5bb9\u6613\u6f0f\u6389,\u4e5f\u53ef\u80fd\u6839\u672c\u4e0d\u63d0\u4f9b\u5217\u8868\u3002
     */
    data class Group(val provider: Provider, val models: List<String>)

    /** \u80fd\u505a\u8f6c\u5199\u7684\u670d\u52a1\u5546\u5404\u4e00\u7ec4;\u6a21\u578b\u6309\u670d\u52a1\u5546\u7ed9\u7684\u5217\u8868\u539f\u6837\u5217\u51fa,\u4e0d\u6309\u540d\u5b57\u731c\u7528\u9014\u3002 */
    fun groups(providers: List<Provider>): List<Group> =
        providers.filter(Transcriber::supports).map { provider ->
            Group(provider, provider.models.orEmpty().map { it.id })
        }

    /** \u5361\u7247\u53f3\u8fb9\u4e24\u884c:[title] \u662f\u9009\u4e86\u4ec0\u4e48,[sub] \u662f\u8865\u5145(\u53ef\u80fd\u6ca1\u6709),[subOk] \u4e3a\u771f\u65f6\u8865\u5145\u7528\u300c\u53ef\u7528\u300d\u7684\u7eff\u8272\u3002 */
    data class Summary(val title: String, val sub: String?, val subOk: Boolean)

    fun summary(choice: SpeechChoice, system: SystemCapability, providers: List<Provider>): Summary {
        val unset = Summary(tr(R.string.settings_not_set), null, false)
        // \u7cfb\u7edf\u8bf4\u6709\u3001\u8bd5\u8fc7\u5374\u4e0d\u54cd\u5e94
        val silent = Summary(tr(R.string.speech_system), tr(R.string.speech_system_silent), false)
        return when (choice) {
            SpeechChoice.Off -> Summary(tr(R.string.models_off), null, false)
            is SpeechChoice.Doubao -> Summary(tr(R.string.speech_doubao_model), tr(R.string.speech_doubao_provider), false)
            is SpeechChoice.FunAsr -> Summary(tr(R.string.speech_funasr_model), FunAsrProtocol.hostOf(choice.url), false)
            is SpeechChoice.Bailian -> Summary(
                choice.model,
                tr(R.string.speech_bailian_provider) + " · " + tr(if (choice.region == BailianRegion.Singapore) R.string.speech_bailian_singapore else R.string.speech_bailian_beijing),
                false,
            )
            SpeechChoice.Auto -> when {
                system.usable -> systemSummary(system)
                system.available -> silent
                else -> unset
            }
            SpeechChoice.System -> when {
                // \u660e\u786e\u9009\u4e86\u624b\u673a\u81ea\u5e26\u3001\u73b0\u5728\u5374\u7528\u4e0d\u4e86:\u7167\u5b9e\u8bf4,\u4e0d\u6084\u6084\u6362\u522b\u7684
                system.usable -> systemSummary(system)
                system.available -> silent
                else -> Summary(tr(R.string.speech_system), tr(R.string.speech_system_gone), false)
            }
            is SpeechChoice.Provider -> {
                val p = providers.firstOrNull { it.id == choice.providerId } ?: return unset
                Summary(choice.model, p.name, false)
            }
        }
    }

    /** \u8fb9\u8bf4\u8fb9\u8f6c\u7684\u670d\u52a1\u5728\u8bbe\u7f6e\u9875\u91cc\u8bd5\u8fde\u6ca1\u901a\u65f6\u7684\u8bf4\u6cd5;\u4e0d\u5e26\u670d\u52a1\u7aef\u539f\u8bdd\u3002 */
    fun probeFailure(e: Throwable): String = when {
        e is ModelError.Auth || e is LiveAsrError && e.auth -> tr(R.string.speech_live_auth)
        e is LiveAsrError -> tr(R.string.speech_live_refused, e.code)
        e is ModelError.RateLimited -> tr(R.string.speech_live_refused, "429")
        else -> tr(R.string.speech_live_unreachable)
    }

    private fun systemSummary(system: SystemCapability) = Summary(
        tr(R.string.speech_system),
        tr(if (system.onDevice) R.string.speech_system_offline else R.string.speech_system_online),
        subOk = system.onDevice,
    )
}
