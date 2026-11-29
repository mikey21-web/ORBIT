package com.orbit.assistant.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.orbit.assistant.i18n.AppLanguage
import kotlinx.coroutines.flow.Flow
import java.util.Locale

/** \u624b\u673a\u4e0a\u767b\u8bb0\u7684\u4e00\u4e2a\u8bc6\u522b\u670d\u52a1,\u89c1 [SystemSpeech.services]\u3002[component] \u662f\u300c\u5305\u540d/\u7c7b\u540d\u300d\u7684\u77ed\u5199\u3002 */
data class RecognizerService(val component: String, val open: Boolean, val permission: String?)

/** \u624b\u673a\u81ea\u5e26\u8bc6\u522b:\u80fd\u529b\u68c0\u6d4b\u3001\u9519\u8bef\u7801\u600e\u4e48\u5f52\u7c7b\u3001\u8bc6\u522b\u7528\u7684\u8bed\u8a00\u3002 */
object SystemSpeech {
    /**
     * \u5b89\u5353 11 \u8d77\u8981\u5728\u6e05\u5355\u91cc\u58f0\u660e\u67e5\u8be2 RecognitionService,\u5426\u5219\u8fd9\u91cc\u6c38\u8fdc\u662f\u4e0d\u53ef\u7528\u3002
     * [silent] \u662f\u4e4b\u524d\u8bd5\u8fc7\u3001\u670d\u52a1\u4e0d\u54cd\u5e94\u7684\u8bb0\u53f7(\u89c1 [SpeechSettings.systemSilent]):\u7cfb\u7edf\u53ea\u80fd\u8bf4\u6709\u6ca1\u6709,\u7406\u4e0d\u7406\u8981\u8bd5\u4e86\u624d\u77e5\u9053\u3002
     */
    fun capability(context: Context, silent: Boolean = false): SystemCapability {
        val onDevice = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
        val online = runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)
        return SystemCapability(available = online || onDevice, onDevice = onDevice, responsive = !silent)
    }

    /**
     * \u8bc6\u522b\u670d\u52a1\u7684\u9519\u8bef\u7801\u5f52\u5230\u54ea\u79cd\u5931\u8d25;null \u8868\u793a\u300c\u8fd9\u4e00\u6bb5\u6ca1\u542c\u5230\u8bdd\u300d(\u6ca1\u5339\u914d\u4e0a\u3001\u6ca1\u5f00\u53e3),\u6309\u7740\u65f6\u91cd\u5f00\u3001\u677e\u5f00\u540e\u7167\u5df2\u6709\u7684\u7ed9\u7ed3\u679c\u3002
     * \u5217\u8868\u5916\u7684\u7801(\u670d\u52a1\u7aef\u9519\u8bef\u3001\u8bed\u8a00\u4e0d\u652f\u6301\u7b49)\u6309\u670d\u52a1\u51fa\u4e86\u95ee\u9898\u5904\u7406\u3002
     */
    fun failureOf(code: Int): SpeechFailure? = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> null
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY, ERROR_TOO_MANY_REQUESTS -> SpeechFailure.Busy
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
        SpeechRecognizer.ERROR_SERVER, ERROR_SERVER_DISCONNECTED -> SpeechFailure.Network
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SpeechFailure.NoPermission
        SpeechRecognizer.ERROR_AUDIO -> SpeechFailure.AudioError
        SpeechRecognizer.ERROR_CLIENT -> SpeechFailure.Unavailable(SpeechEngineSpec.Why.SystemFailed)
        else -> SpeechFailure.Unavailable(SpeechEngineSpec.Why.SystemGone)
    }

    /** \u4e00\u4e2a\u9519\u8bef\u7801\u5230\u4e86\u4e4b\u540e\u600e\u4e48\u529e:\u91cd\u5f00\u3001\u6309\u5df2\u542c\u5230\u7684\u6536\u5c3e\u3001\u62a5\u5931\u8d25\u3002 */
    sealed interface Outcome {
        data object Retry : Outcome
        /** \u5f53\u524d\u5165\u53e3\u7528\u4e0d\u4e86,\u6539\u8bd5\u8fd9\u6b21\u4f1a\u8bdd\u7684\u4e0b\u4e00\u4e2a\u8bc6\u522b\u670d\u52a1\u3002 */
        data object NextService : Outcome
        data object Finish : Outcome
        data class Fail(val why: SpeechFailure) : Outcome
    }

    /**
     * [holding] \u662f\u624b\u8fd8\u6309\u7740,[heard] \u662f\u5df2\u7ecf\u542c\u5230\u8fc7\u5b57\u3002\u5df2\u7ecf\u542c\u5230\u7684\u5b57\u4e0d\u4e22:\u677e\u5f00\u540e\u3001\u6216\u6309\u7740\u65f6\u4e2d\u9014\u51fa\u9519,\u90fd\u6309\u542c\u5230\u7684\u6536\u5c3e\u3002
     * \u677e\u5f00\u540e\u6709\u7684\u670d\u52a1\u5728 stopListening \u4e4b\u540e\u62a5 ERROR_CLIENT,\u4ec0\u4e48\u90fd\u6ca1\u542c\u5230\u65f6\u90a3\u662f\u6ca1\u542c\u6e05,\u4e0d\u662f\u9ea6\u514b\u98ce\u574f\u4e86\u3002
     */
    fun afterError(code: Int, holding: Boolean, heard: Boolean, canTryNext: Boolean = false): Outcome {
        val failure = failureOf(code)
        return when {
            failure == null && holding -> Outcome.Retry
            failure == null || heard -> Outcome.Finish
            !holding && code == SpeechRecognizer.ERROR_CLIENT -> Outcome.Finish
            code == SpeechRecognizer.ERROR_CLIENT && canTryNext -> Outcome.NextService
            else -> Outcome.Fail(failure)
        }
    }

    /**
     * \u5f00\u59cb\u542c\u4e4b\u540e [SystemSpeechSession.NO_RESPONSE_MS] \u5185\u8bc6\u522b\u670d\u52a1\u4e00\u4e2a\u56de\u8c03\u90fd\u6ca1\u7ed9\u65f6\u600e\u4e48\u529e\u3002
     * [answered] \u662f\u8fd9\u4e2a\u8bc6\u522b\u5668\u4e4b\u524d\u56de\u8fc7\u8bdd(\u8bf4\u660e\u670d\u52a1\u662f\u597d\u7684,\u53ea\u662f\u8fd9\u4e00\u6bb5\u5361\u4f4f\u4e86):\u6309\u5df2\u542c\u5230\u7684\u6536\u5c3e,\u4ec0\u4e48\u90fd\u6ca1\u542c\u5230\u5c31\u662f\u6ca1\u542c\u6e05\u3002
     * \u4ece\u6ca1\u56de\u8fc7\u8bdd\u5c31\u662f\u8fd9\u53f0\u624b\u673a\u7684\u8bc6\u522b\u670d\u52a1\u4e0d\u7406\u7b2c\u4e09\u65b9 App \u7684\u8bf7\u6c42,\u518d\u7b49\u4e5f\u4e0d\u4f1a\u6709\u5b57,\u62a5 [SpeechEngineSpec.Why.SystemNoResponse]\u3002
     */
    fun afterSilence(answered: Boolean): Outcome =
        if (answered) Outcome.Finish else Outcome.Fail(SpeechFailure.Unavailable(SpeechEngineSpec.Why.SystemNoResponse))

    /**
     * \u677e\u5f00\u540e\u518d\u7b49 [SystemSpeechSession.FINAL_WAIT_MS] \u4ecd\u6ca1\u6709\u6700\u7ec8\u7ed3\u679c\u65f6\u600e\u4e48\u6536\u3002
     * \u548c [afterSilence] \u4e00\u6837:\u56de\u8fc7\u8bdd\u6309\u5df2\u542c\u5230\u7684\u6536\u5c3e,\u4ece\u6ca1\u56de\u8fc7\u8bdd\u5c31\u662f\u4e0d\u54cd\u5e94\u3002
     * \u4e0d\u80fd\u56e0\u4e3a\u6ca1\u56de\u8fc7\u8bdd\u5c31\u4ec0\u4e48\u4e5f\u4e0d\u505a,\u5426\u5219\u60ac\u6d6e\u80f6\u56ca\u4f1a\u505c\u5728\u300c\u8f6c\u6587\u5b57…\u300d\u3002
     */
    fun afterReleaseWait(answered: Boolean): Outcome = afterSilence(answered)

    /**
     * \u624b\u673a\u4e0a\u767b\u8bb0\u7684\u8bc6\u522b\u670d\u52a1(\u58f0\u660e\u4e86 RecognitionService \u7684\u7ec4\u4ef6)\u3002[RecognizerService.open] \u662f\u5b83\u5bf9\u522b\u7684 App \u5f00\u653e(exported);
     * [RecognizerService.permission] \u662f\u7ed1\u5b9a\u5b83\u8981\u7684\u6743\u9650\u3002\u7ed9\u8bca\u65ad\u4fe1\u606f\u548c [attempts] \u7528\u3002
     */
    fun services(context: Context): List<RecognizerService> = runCatching {
        context.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0).map { r ->
            val s = r.serviceInfo
            RecognizerService(ComponentName(s.packageName, s.name).flattenToShortString(), s.exported, s.permission)
        }
    }.getOrDefault(emptyList())

    /**
     * \u4e00\u6b21\u4f1a\u8bdd\u4f9d\u6b21\u53bb\u8bd5\u7684\u8bc6\u522b\u670d\u52a1,null \u662f\u7cfb\u7edf\u9ed8\u8ba4\u7684\u90a3\u4e2a(\u4e0d\u70b9\u540d,\u7531\u7cfb\u7edf\u6311)\u3002
     * \u4e4b\u524d\u70b9\u540d\u8bd5\u8fc7\u3001\u56de\u4e86\u8bdd\u7684([remembered],\u8fd8\u5728\u624b\u673a\u4e0a)\u6392\u6700\u524d;\u9ed8\u8ba4\u7684\u4e00\u4e2a\u56de\u8c03\u90fd\u4e0d\u7ed9\u65f6,\u518d\u70b9\u540d\u8bd5\u5176\u4f59\u7684,\u5bf9\u522b\u7684 App \u5f00\u653e\u7684\u5148\u8bd5\u3002
     * \u517c\u5bb9\u6a21\u5f0f\u4e0b\u5373\u4f7f\u53ea\u767b\u8bb0\u4e86\u4e00\u4e2a\u670d\u52a1,\u4e5f\u4fdd\u7559\u70b9\u540d\u7684\u5019\u9009:\u767b\u8bb0\u4e86\u670d\u52a1\u4e0d\u4ee3\u8868\u7cfb\u7edf\u5df2\u9009\u597d\u9ed8\u8ba4\u7684\u3002
     * \u5176\u4ed6\u8bbe\u5907\u4fdd\u6301\u539f\u6709\u7684\u5019\u9009\u89c4\u5219;\u6700\u591a\u8bd5 [MAX_ATTEMPTS] \u4e2a,\u514d\u5f97\u6309\u7740\u7684\u4eba\u5e72\u7b49\u3002
     */
    fun attempts(services: List<RecognizerService>, remembered: String?, compatibility: Boolean = false): List<String?> {
        val known = remembered?.takeIf { r -> services.any { it.component == r } }
        val others = if (services.size < 2 && !compatibility) emptyList() else
            services.filter { it.component != known }.sortedBy { !it.open }.map { it.component }
        return (listOfNotNull(known) + listOf(null) + others).take(MAX_ATTEMPTS)
    }

    /**
     * \u53ea\u5bf9\u5df2\u9a8c\u8bc1\u7684\u8bbe\u5907\u7cfb\u5217\u542f\u7528\u8bc6\u522b\u670d\u52a1\u517c\u5bb9\u8def\u5f84,\u4e0d\u6839\u636e\u5355\u4e2a\u673a\u578b\u5217\u767d\u540d\u5355\u3002
     * \u7528\u516c\u5f00\u7684\u5382\u5546\u548c\u589e\u91cf\u6784\u5efa\u53f7\u8bc6\u522b,\u4e0d\u8bfb\u53d6\u6216\u4fee\u6539\u7cfb\u7edf\u7684\u9ed8\u8ba4\u8bc6\u522b\u8bbe\u7f6e;\u522b\u7684\u8bbe\u5907\u4ecd\u8d70\u539f\u6765\u7684\u8c03\u7528\u65b9\u5f0f\u3002
     */
    fun serviceCompatibility(
        manufacturer: String = Build.MANUFACTURER,
        incremental: String = Build.VERSION.INCREMENTAL,
        sdk: Int = Build.VERSION.SDK_INT,
    ): Boolean = sdk >= 34 && manufacturer.trim().lowercase(Locale.ROOT) in setOf("xiaomi", "redmi", "poco") &&
        Regex("""^OS[0-9]+\..*""").matches(incremental.trim())

    /** \u4e00\u6b21\u4f1a\u8bdd\u6700\u591a\u8bd5\u51e0\u4e2a\u8bc6\u522b\u670d\u52a1(\u542b\u9ed8\u8ba4\u7684)\u3002 */
    const val MAX_ATTEMPTS = 3

    /** \u672c\u673a\u8bc6\u522b\u8bf4\u8fd9\u4e2a\u8bed\u8a00\u7528\u4e0d\u4e86(\u6ca1\u88c5\u8bed\u8a00\u5305\u7b49):\u6362\u6210\u8054\u7f51\u8bc6\u522b\u518d\u8bd5\u3002 */
    internal fun languageMissing(code: Int) = code == ERROR_LANGUAGE_NOT_SUPPORTED || code == ERROR_LANGUAGE_UNAVAILABLE

    /** App \u8bed\u8a00\u5bf9\u5e94\u7684\u8bc6\u522b\u8bed\u8a00(BCP-47);\u8ddf\u968f\u7cfb\u7edf\u65f6\u7528\u7cfb\u7edf\u7684\u8bed\u8a00\u3002\u9009\u7684\u8bed\u8a00\u548c\u7cfb\u7edf\u8bed\u8a00\u76f8\u540c\u65f6(\u4e2d\u6587\u9664\u5916)\u6cbf\u7528\u7cfb\u7edf\u7684\u5730\u533a\u3002 */
    fun speechTag(language: AppLanguage, system: Locale = Locale.getDefault()): String = when {
        language == AppLanguage.System -> languageRegion(system)
        // \u4e2d\u6587\u6309\u9009\u7684\u7b80\u7e41\u5b9a\u5730\u533a,\u4e0d\u8ddf\u7cfb\u7edf
        language.language == "zh" -> language.speechTag!!
        // \u7cfb\u7edf\u4e5f\u662f\u8fd9\u79cd\u8bed\u8a00\u65f6\u7528\u7cfb\u7edf\u7684\u5730\u533a(\u82f1\u5f0f\u82f1\u8bed\u3001\u58a8\u897f\u54e5\u897f\u73ed\u7259\u8bed…),\u5426\u5219\u7528\u8fd9\u79cd\u8bed\u8a00\u6700\u5e38\u89c1\u7684\u5730\u533a\u3002
        // \u5728 App \u91cc\u9009\u4e86\u8bed\u8a00\u540e\u8fdb\u7a0b\u7684\u9ed8\u8ba4\u8bed\u8a00\u5c31\u662f\u5b83\u3001\u4e0d\u5e26\u5730\u533a(en):\u8fd9\u65f6\u6ca1\u6709\u5730\u533a\u53ef\u6cbf\u7528,\u53ea\u9001 en \u8bc6\u522b\u670d\u52a1\u4e0d\u8ba4
        AppLanguage.modernCode(system.language) == language.language && system.country.isNotEmpty() -> languageRegion(system)
        else -> language.speechTag!!
    }

    /**
     * \u53ea\u7559\u300c\u8bed\u8a00-\u5730\u533a\u300d:\u7cfb\u7edf\u8bed\u8a00\u5e38\u5e26\u6587\u5b57\u5b50\u6807\u7b7e(zh-Hans-CN),\u8bc6\u522b\u670d\u52a1\u666e\u904d\u53ea\u8ba4 zh-CN \u8fd9\u6837\u7684\u5199\u6cd5,
     * \u591a\u4e00\u6bb5\u5c31\u53ef\u80fd\u5f53\u6210\u4e0d\u652f\u6301\u7684\u8bed\u8a00\u3002\u6269\u5c55\u3001\u53d8\u4f53\u4e5f\u4e00\u5e76\u53bb\u6389\u3002
     */
    private fun languageRegion(locale: Locale): String =
        Locale.Builder().setLanguage(locale.language).setRegion(locale.country).build().toLanguageTag()

    /**
     * \u672c\u673a\u8bc6\u522b\u88c5\u4e86\u7684\u8bed\u8a00([installed],\u6765\u81ea checkRecognitionSupport)\u91cc,\u548c [tag] \u540c\u4e00\u79cd\u8bed\u8a00\u3001\u540c\u4e00\u5730\u533a\u7684\u90a3\u4e2a\u5199\u6cd5;\u6ca1\u6709\u5c31\u662f null\u3002
     * \u5404\u5bb6\u767b\u8bb0\u7684\u5199\u6cd5\u4e0d\u4e00:Pixel \u7684\u672c\u673a\u8bc6\u522b\u628a\u53f0\u6e7e\u4e2d\u6587\u767b\u8bb0\u6210 zh-Hant-TW \u548c cmn-Hant-TW,\u9001 zh-TW \u5b83\u6309\u300c\u6ca1\u88c5\u300d\u62a5\u9519\u3002
     * \u6bd4\u7684\u65f6\u5019\u4e0d\u770b\u6587\u5b57\u5b50\u6807\u7b7e,cmn(\u666e\u901a\u8bdd)\u5f53\u4f5c zh;[tag] \u4e0d\u5e26\u5730\u533a\u65f6\u540c\u4e00\u79cd\u8bed\u8a00\u7684\u5c31\u7b97\u3002[tag] \u672c\u8eab\u88c5\u4e86\u5c31\u7528\u5b83\u3002
     */
    fun installedTag(tag: String, installed: List<String>): String? {
        if (tag in installed) return tag
        val (language, region) = languageAndRegion(tag)
        return installed.firstOrNull { languageAndRegion(it) == language to region }
            ?: installed.firstOrNull { region.isEmpty() && languageAndRegion(it).first == language }
    }

    private fun languageAndRegion(tag: String): Pair<String, String> {
        val locale = Locale.forLanguageTag(tag)
        val language = AppLanguage.modernCode(locale.language)
        return (if (language == "cmn") "zh" else language) to locale.country
    }

    /** \u8f6c\u5199\u63a5\u53e3\u8981\u7684 ISO-639-1 \u8bed\u8a00\u4ee3\u7801\u3002 */
    fun isoCode(tag: String): String = Locale.forLanguageTag(tag).language

    // \u5b89\u5353 12 \u8d77\u624d\u6709\u7684\u9519\u8bef\u7801;\u5199\u6210\u6570\u503c,\u4f4e\u7248\u672c\u6536\u4e0d\u5230\u4e5f\u4e0d\u5f71\u54cd
    private const val ERROR_TOO_MANY_REQUESTS = 10
    private const val ERROR_SERVER_DISCONNECTED = 11
    private const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
    private const val ERROR_LANGUAGE_UNAVAILABLE = 13
}

/**
 * \u624b\u673a\u81ea\u5e26\u8bc6\u522b\u7684\u4e00\u6b21\u4f1a\u8bdd\u3002[SpeechRecognizer] \u53ea\u80fd\u5728\u4e3b\u7ebf\u7a0b\u5efa\u548c\u8c03,\u6240\u4ee5\u8fd9\u91cc\u6240\u6709\u5bf9\u5b83\u7684\u64cd\u4f5c\u90fd\u6295\u5230\u4e3b\u7ebf\u7a0b\u3002
 * \u6309\u7740\u671f\u95f4\u8bc6\u522b\u670d\u52a1\u81ea\u5df1\u7ed3\u675f\u4e00\u6bb5(\u51fa\u6700\u7ec8\u7ed3\u679c\u6216\u300c\u6ca1\u542c\u5230\u300d)\u5c31\u7acb\u523b\u91cd\u5f00,\u5404\u6bb5\u7531 [Segments] \u62fc\u8d77\u6765;
 * \u677e\u5f00\u540e stopListening,\u6700\u591a\u7b49 [FINAL_WAIT_MS] \u62ff\u6700\u7ec8\u7ed3\u679c,\u7b49\u4e0d\u5230\u5c31\u7528\u6700\u540e\u4e00\u6b21\u4e2d\u95f4\u7ed3\u679c\u3002
 * \u6bcf\u6b21 startListening \u540e [NO_RESPONSE_MS] \u5185\u670d\u52a1\u4e00\u4e2a\u56de\u8c03\u90fd\u6ca1\u6709:\u624b\u8fd8\u6309\u7740\u3001[attempts] \u91cc\u8fd8\u6709\u6ca1\u8bd5\u7684\u670d\u52a1,\u5c31\u6362\u4e0b\u4e00\u4e2a\u53bb\u542c;
 * \u90fd\u8bd5\u8fc7\u4e86\u6309 [SystemSpeech.afterSilence] \u6536\u5c3e\u3002\u4ece\u6ca1\u56de\u8fc7\u8bdd\u65f6\u8c03 [onNoResponse],\u56de\u8fc7\u8bdd\u65f6\u8c03\u4e00\u6b21 [onAnswered] \u5e76\u5e26\u4e0a\u56de\u8bdd\u7684\u670d\u52a1
 * (null \u662f\u7cfb\u7edf\u9ed8\u8ba4\u7684):\u8bbe\u7f6e\u636e\u6b64\u6570\u8fde\u7740\u51e0\u6b21\u4e0d\u54cd\u5e94,\u591f\u4e86\u624d\u8bb0\u4e0b,\u4e5f\u8bb0\u4f4f\u70b9\u540d\u8bd5\u901a\u7684\u90a3\u4e2a\u3002
 * \u672c\u673a\u8bc6\u522b\u62a5\u8fd9\u4e2a\u8bed\u8a00\u7528\u4e0d\u4e86\u65f6,\u5148\u95ee\u5b83\u88c5\u4e86\u54ea\u4e9b\u8bed\u8a00:\u6709\u540c\u4e00\u79cd\u8bed\u8a00\u3001\u53ea\u662f\u5199\u6cd5\u4e0d\u540c\u7684(\u89c1 [SystemSpeech.installedTag])
 * \u5c31\u6362\u90a3\u4e2a\u5199\u6cd5\u63a5\u7740\u7528\u672c\u673a\u8bc6\u522b,\u6ca1\u6709\u624d\u6362\u8054\u7f51\u8bc6\u522b\u3002
 */
class SystemSpeechSession(
    context: Context,
    private val onDevice: Boolean,
    private val languageTag: String,
    private val onNoResponse: () -> Unit = {},
    private val onAnswered: (String?) -> Unit = {},
    /** \u4f9d\u6b21\u53bb\u8bd5\u7684\u8bc6\u522b\u670d\u52a1,\u89c1 [SystemSpeech.attempts];null \u662f\u7cfb\u7edf\u9ed8\u8ba4\u7684\u3002 */
    private val attempts: List<String?> = listOf(null),
    /** \u9ed8\u8ba4\u5173\u7740:\u53ea\u7531\u5165\u53e3\u5bf9\u5df2\u7ecf\u786e\u8ba4\u9700\u8981\u517c\u5bb9\u7684\u8bbe\u5907\u5f00\u542f\u3002 */
    private val compatibility: Boolean = false,
    /**
     * \u8bc6\u522b\u670d\u52a1\u8bf4\u6ca1\u6709\u6743\u9650\u65f6\u95ee\u4e00\u53e5:\u662f\u4e0d\u662f\u8fd9\u6b21\u7528\u7684\u90a3\u4e2a\u670d\u52a1\u81ea\u5df1\u6ca1\u6709\u5f55\u97f3\u6743\u9650\u3002\u7ed9\u7684\u662f\u8fd9\u6b21\u70b9\u540d\u7684\u670d\u52a1\u7684\u5305\u540d(\u6ca1\u70b9\u540d\u4e3a null)\u3001
     * \u7528\u7684\u662f\u4e0d\u662f\u672c\u673a\u8bc6\u522b;\u786e\u5b9a\u662f\u5b83\u7f3a\u6743\u9650\u624d\u8fd4\u56de\u5b83(\u89c1 [SpeechServiceMic.missing]),\u522b\u7684\u60c5\u51b5\u4e3a null\u3002
     */
    private val serviceWithoutMic: (String?, Boolean) -> SpeechServiceTarget? = { _, _ -> null },
) : SpeechSession {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val out = SessionEvents()
    private val segments = Segments()
    override val events: Flow<SpeechEvent> = out.flow
    override val live = true

    // \u4e0b\u9762\u8fd9\u4e9b\u53ea\u5728\u4e3b\u7ebf\u7a0b\u8bfb\u5199
    private var recognizer: SpeechRecognizer? = null
    private var serviceLease: SpeechServiceLease? = null
    private var bindingPending = false
    /** \u6362\u8bc6\u522b\u5668\u6216\u7ed3\u675f\u65f6\u4f5c\u5e9f\u65e7\u8fde\u63a5\u56de\u8c03\u3002 */
    private var generation = 0L
    private var usingOnDevice = false
    /** \u8fd9\u6b21\u9001\u7ed9\u8bc6\u522b\u670d\u52a1\u7684\u8bed\u8a00;\u672c\u673a\u8bc6\u522b\u88c5\u7684\u662f\u53e6\u4e00\u79cd\u5199\u6cd5\u65f6\u6362\u6210\u90a3\u4e2a,\u89c1 [retag]\u3002 */
    private var tag = languageTag
    /** \u8fd9\u6b21\u4f1a\u8bdd\u5df2\u7ecf\u95ee\u8fc7\u672c\u673a\u8bc6\u522b\u88c5\u4e86\u54ea\u4e9b\u8bed\u8a00;\u53ea\u95ee\u4e00\u6b21\u3002 */
    private var retagged = false
    /** \u6b63\u5728\u7b49\u672c\u673a\u8bc6\u522b\u56de\u7b54\u88c5\u4e86\u54ea\u4e9b\u8bed\u8a00\u3002 */
    private var asking = false
    /** \u6b63\u5728\u8bd5 [attempts] \u91cc\u7684\u7b2c\u51e0\u4e2a\u3002 */
    private var attempt = 0
    private var holding = true
    private val restarts = Restarts()
    private var restartPending = false
    /** \u5f53\u524d\u8bc6\u522b\u5668\u56de\u8fc7\u8bdd\u6ca1\u6709(\u51b3\u5b9a\u6536\u5c3e\u65b9\u5f0f);\u9519\u8bef\u4e0d\u636e\u6b64\u8bb0\u4e3a\u4e0b\u6b21\u4f18\u5148\u4f7f\u7528\u7684\u670d\u52a1\u3002 */
    private var answered = false
    /** \u5f53\u524d\u8bc6\u522b\u5668\u5df2\u7ecf\u62a5\u8fc7 [onAnswered];\u6bcf\u4e2a\u8bc6\u522b\u5668\u53ea\u62a5\u4e00\u6b21,\u5207\u6362\u540e\u518d\u8bb0,\u514d\u5f97\u6bcf\u4e2a\u97f3\u91cf\u56de\u8c03\u90fd\u5199\u8bbe\u7f6e\u3002 */
    private var reported = false
    /** \u8fd9\u6b21\u4f1a\u8bdd\u5df2\u7ecf\u56e0\u4e3a\u4e0d\u54cd\u5e94\u8bb0\u8fc7\u4e00\u6b21\u3002\u677e\u5f00\u540e\u7684\u7b49\u5f85\u548c\u9759\u9ed8\u8ba1\u65f6\u53ef\u80fd\u5148\u540e\u5230,\u4e0d\u80fd\u8bb0\u6210\u4e24\u6b21\u3002 */
    private var notedSilent = false
    // \u677e\u5f00\u540e\u518d\u7b49 [FINAL_WAIT_MS]\u3002\u56de\u8fc7\u8bdd\u6309\u5df2\u542c\u5230\u7684\u6536\u5c3e;\u4e00\u4e2a\u56de\u8c03\u90fd\u6ca1\u6709\u4e5f\u8981\u7ed3\u675f,\u4e0d\u80fd\u505c\u5728\u300c\u8f6c\u6587\u5b57…\u300d
    private val timeout = Runnable { concludeRelease() }
    private val silence = Runnable {
        if (done()) return@Runnable
        if (!answered && holding && attempt + 1 < attempts.size) {
            // \u8fd9\u4e2a\u670d\u52a1\u4e00\u4e2a\u56de\u8c03\u90fd\u6ca1\u7ed9:\u624b\u8fd8\u6309\u7740,\u6362\u4e0b\u4e00\u4e2a\u670d\u52a1\u63a5\u7740\u542c
            attempt++
            open(preferOnDevice = false)
            return@Runnable
        }
        concludeSilence()
    }

    /** \u989d\u5916\u7ed1\u5b9a\u4e5f\u8981\u6709\u7b49\u5f85\u4e0a\u9650,\u53d6\u6d88/\u677e\u5f00\u4e0d\u80fd\u7559\u4e0b\u7b49\u8fde\u63a5\u7684\u4f1a\u8bdd\u3002 */
    private val bindingTimeout = Runnable {
        if (!bindingPending || done()) return@Runnable
        bindingPending = false
        if (holding && attempt + 1 < attempts.size) {
            attempt++
            open(preferOnDevice = false)
        } else concludeSilence()
    }

    /** \u9759\u9ed8\u5230\u70b9\u3001\u4e14\u4e0d\u518d\u6362\u4e0b\u4e00\u4e2a\u670d\u52a1:\u6309\u6709\u6ca1\u6709\u56de\u8fc7\u8bdd\u6536\u5c3e\u3002\u4e0d\u54cd\u5e94\u540c\u4e00\u6b21\u4f1a\u8bdd\u53ea\u8bb0\u4e00\u6b21\u3002 */
    private fun concludeSilence() {
        if (done()) return
        when (val o = SystemSpeech.afterSilence(answered)) {
            is SystemSpeech.Outcome.Fail -> {
                noteSilent()
                finish(SpeechEvent.Failed(o.why))
            }
            else -> finish(SpeechEvent.Final(segments.full()))
        }
    }
    // \u95ee\u672c\u673a\u8bc6\u522b\u88c5\u4e86\u54ea\u4e9b\u8bed\u8a00,\u5230\u70b9\u6ca1\u56de\u7b54:\u4e0d\u518d\u7b49,\u6362\u8054\u7f51\u8bc6\u522b
    private val askTimeout = Runnable {
        if (!asking || done()) return@Runnable
        asking = false
        toOnline()
    }
    private val restart = Runnable {
        restartPending = false
        if (done()) return@Runnable
        if (holding) listen() else concludeRelease()
    }

    /** \u677e\u5f00\u540e\u7684\u7b49\u5f85\u5230\u70b9,\u6216\u91cd\u5f00\u65f6\u53d1\u73b0\u624b\u6307\u5df2\u7ecf\u79bb\u5f00:\u4e00\u5b9a\u7ed3\u675f\u8fd9\u6b21\u4f1a\u8bdd\u3002 */
    private fun concludeRelease() {
        if (done()) return
        when (val o = SystemSpeech.afterReleaseWait(answered)) {
            is SystemSpeech.Outcome.Fail -> {
                noteSilent()
                finish(SpeechEvent.Failed(o.why))
            }
            else -> finish(SpeechEvent.Final(segments.full()))
        }
    }

    private fun noteSilent() {
        if (notedSilent) return
        notedSilent = true
        onNoResponse()
    }

    override fun release() = onMain {
        if (!holding || done()) return@onMain
        holding = false
        if (bindingPending) {
            // \u8fd8\u6ca1\u8fde\u4e0a,\u4e5f\u5c31\u8fd8\u6ca1\u5f00\u59cb\u542c:\u677e\u5f00\u540e\u4e0d\u518d\u7a81\u7136\u6253\u5f00\u5f55\u97f3\u3002
            finish(SpeechEvent.Final(segments.full()))
            return@onMain
        }
        if (restartPending) {
            // \u4e0a\u4e00\u6bb5\u5df2\u7ecf\u7ed3\u675f\u3001\u8fd8\u6ca1\u91cd\u5f00:\u6ca1\u6709\u5728\u542c\u7684,\u76f4\u63a5\u6309\u5df2\u542c\u5230\u7684\u6536\u5c3e
            finish(SpeechEvent.Final(segments.full()))
            return@onMain
        }
        try {
            // \u6b63\u5728\u95ee\u672c\u673a\u8bc6\u522b\u88c5\u4e86\u54ea\u4e9b\u8bed\u8a00\u65f6\u6ca1\u6709\u5728\u542c\u7684;\u95ee\u5b8c\u91cd\u65b0\u542c\u4e86\u518d\u505c,\u89c1 [afterSwitch]
            if (!asking) recognizer?.stopListening()
        } catch (_: RuntimeException) {
            handleError(SpeechRecognizer.ERROR_CLIENT)
        } finally {
            // stopListening \u91cc\u540c\u6b65\u56de\u8c03\u53ef\u80fd\u5df2\u7ecf\u7ed3\u675f\u4f1a\u8bdd,\u4e5f\u53ef\u80fd\u62c6\u6389\u4e86\u7b49\u5f85;\u6ca1\u7ed3\u675f\u5c31\u4e00\u5b9a\u518d\u6392\u4e0a
            if (!done()) main.postDelayed(timeout, FINAL_WAIT_MS)
        }
    }

    override fun cancel() {
        // \u5148\u5173\u4e8b\u4ef6\u51fa\u53e3(\u4efb\u4f55\u7ebf\u7a0b\u90fd\u7acb\u523b\u751f\u6548),\u518d\u5230\u4e3b\u7ebf\u7a0b\u6536\u62fe\u8bc6\u522b\u5668
        if (!out.cancel()) return
        onMain {
            try { recognizer?.cancel() } catch (_: RuntimeException) {
                // \u53d6\u6d88\u5931\u8d25\u4e5f\u5fc5\u987b\u91ca\u653e\u989d\u5916\u7ed1\u5b9a\u3002
            } finally { teardown() }
        }
    }

    private fun done() = out.finished || out.cancelled

    private fun open(preferOnDevice: Boolean) {
        if (done()) return
        teardown()
        answered = false
        reported = false
        val thisGeneration = generation
        val local = if (preferOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }.getOrNull()
        } else null
        usingOnDevice = local != null
        if (local != null) {
            startRecognizer(local)
            return
        }
        val named = attempts.getOrNull(attempt)?.let(ComponentName::unflattenFromString)
        fun begin() {
            if (done() || generation != thisGeneration) return
            val rec = runCatching { SpeechRecognizer.createSpeechRecognizer(context, named) }.getOrNull()
            if (rec == null) handleError(SpeechRecognizer.ERROR_CLIENT) else startRecognizer(rec)
        }
        // \u9ed8\u8ba4\u5165\u53e3\u7167\u65e7\u7531\u7cfb\u7edf\u7ed1\u5b9a\u3002\u517c\u5bb9\u8def\u5f84\u70b9\u540d\u7684\u516c\u5f00\u670d\u52a1,\u5728\u672c\u6b21\u8bed\u97f3\u4f1a\u8bdd\u671f\u95f4\u5e26\u4e0a\u8c03\u7528\u65b9\u5df2\u6709\u7684\u524d\u53f0\u80fd\u529b;
        // \u7b49\u8fde\u63a5\u5efa\u7acb\u624d\u5f00\u59cb\u542c,\u4e0d\u6539\u9ed8\u8ba4\u670d\u52a1\u3001\u4e0d\u66ff\u7528\u6237\u6388\u4e88\u6743\u9650,\u7ed3\u675f\u65f6\u7531 teardown \u4e00\u5e76\u89e3\u7ed1\u3002
        val lease = if (compatibility && named != null) SpeechServiceLease.forService(context, named,
            onReady = {
                if (generation == thisGeneration && !done() && bindingPending) {
                    bindingPending = false
                    main.removeCallbacks(bindingTimeout)
                    begin()
                }
            },
            onUnavailable = {
                if (generation == thisGeneration && !done()) {
                    bindingPending = false
                    main.removeCallbacks(bindingTimeout)
                    handleError(SpeechRecognizer.ERROR_CLIENT)
                }
            },
        ) else null
        if (lease != null) {
            serviceLease = lease
            bindingPending = true
            main.postDelayed(bindingTimeout, NO_RESPONSE_MS)
            if (lease.start() || done() || generation != thisGeneration) return
            serviceLease = null
            bindingPending = false
            main.removeCallbacks(bindingTimeout)
            lease.close()
        }
        begin()
    }

    private fun startRecognizer(rec: SpeechRecognizer) {
        recognizer = rec
        try {
            rec.setRecognitionListener(listenerFor(rec))
            listen()
        } catch (_: RuntimeException) {
            handleError(SpeechRecognizer.ERROR_CLIENT)
        }
    }

    /** \u521d\u59cb\u5316\u5931\u8d25\u53ef\u5728\u517c\u5bb9\u6a21\u5f0f\u5185\u6362\u4e00\u4e2a\u5165\u53e3;\u5df2\u542c\u5230\u7684\u5b57\u3001\u677e\u5f00\u540e\u7684\u6536\u5c3e\u4f18\u5148,\u7edd\u4e0d\u91cd\u65b0\u5f55\u97f3\u3002 */
    private fun handleError(error: Int) {
        if (done()) return
        if (usingOnDevice && SystemSpeech.languageMissing(error) && segments.full().isEmpty()) {
            heard(remember = false)
            if (!retag()) toOnline()
            return
        }
        val outcome = SystemSpeech.afterError(error, holding, heard = segments.full().isNotEmpty(),
            canTryNext = compatibility && attempt + 1 < attempts.size)
        if (outcome == SystemSpeech.Outcome.NextService) {
            attempt++
            open(preferOnDevice = false)
            return
        }
        // \u4ec5\u6709\u9519\u8bef\u56de\u8c03\u4e0d\u80fd\u8bc1\u660e\u670d\u52a1\u53ef\u7528,\u4e0d\u80fd\u636e\u6b64\u628a\u7ec4\u4ef6\u8bb0\u6210\u4e0b\u6b21\u4f18\u5148\u4f7f\u7528\u7684\u670d\u52a1\u3002
        heard(remember = SystemSpeech.failureOf(error) == null)
        when (outcome) {
            SystemSpeech.Outcome.Retry -> emptySegment()
            SystemSpeech.Outcome.Finish -> finish(SpeechEvent.Final(segments.full()))
            is SystemSpeech.Outcome.Fail -> finish(SpeechEvent.Failed(explained(outcome.why)))
            SystemSpeech.Outcome.NextService -> Unit
        }
    }

    /**
     * \u8bc6\u522b\u670d\u52a1\u8bf4\u6ca1\u6709\u6743\u9650:Orbit \u7684\u5f55\u97f3\u6743\u9650\u662f\u5f00\u4f1a\u8bdd\u524d\u67e5\u8fc7\u7684,\u6240\u4ee5\u591a\u534a\u662f\u8bc6\u522b\u670d\u52a1\u81ea\u5df1\u7684\u6ca1\u7ed9\u3002\u67e5\u5f97\u51fa\u6765\u5c31\u7167\u5b9e\u8bf4\u662f\u5b83,
     * \u67e5\u4e0d\u51fa\u6765\u7684\u7167\u539f\u6765\u7684\u8bf4\u6cd5\u3002\u8981\u5728\u6536\u62fe\u8bc6\u522b\u5668\u4e4b\u524d\u95ee:\u8fd9\u6b21\u7528\u7684\u662f\u54ea\u4e2a\u5165\u53e3\u90a3\u65f6\u624d\u77e5\u9053\u3002
     */
    private fun explained(why: SpeechFailure): SpeechFailure {
        if (why != SpeechFailure.NoPermission) return why
        val named = attempts.getOrNull(attempt)?.let(ComponentName::unflattenFromString)?.packageName
        return serviceWithoutMic(named, usingOnDevice)?.let { SpeechFailure.ServiceNoPermission(it) } ?: why
    }

    private fun request(): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            // \u8054\u7f51\u8bc6\u522b\u65f6:\u624b\u673a\u6709\u672c\u673a\u8bc6\u522b\u80fd\u529b\u5c31\u8bf7\u670d\u52a1\u5c3d\u91cf\u79bb\u7ebf\u8bc6\u522b
            if (!usingOnDevice && onDevice) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }

    private fun listen() {
        val intent = request()
        main.removeCallbacks(silence)
        main.postDelayed(silence, NO_RESPONSE_MS)
        try {
            recognizer?.startListening(intent)
        } catch (_: RuntimeException) {
            handleError(SpeechRecognizer.ERROR_CLIENT)
        }
    }

    /**
     * \u672c\u673a\u8bc6\u522b\u62a5\u8fd9\u4e2a\u8bed\u8a00\u7528\u4e0d\u4e86:\u95ee\u5b83\u88c5\u4e86\u54ea\u4e9b\u8bed\u8a00(\u5b89\u5353 13 \u8d77),\u6709\u540c\u4e00\u79cd\u8bed\u8a00\u3001\u5199\u6cd5\u4e0d\u540c\u7684\u5c31\u6362\u90a3\u4e2a\u5199\u6cd5\u518d\u542c\u3002
     * \u8fd4\u56de false \u662f\u95ee\u4e0d\u4e86(\u7cfb\u7edf\u592a\u65e7\u3001\u8fd9\u6b21\u4f1a\u8bdd\u95ee\u8fc7\u4e86\u3001\u8c03\u7528\u5931\u8d25),\u7531\u8c03\u7528\u65b9\u6362\u8054\u7f51\u8bc6\u522b\u3002
     */
    private fun retag(): Boolean {
        val rec = recognizer ?: return false
        if (retagged || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        retagged = true
        val callback = object : RecognitionSupportCallback {
            override fun onSupportResult(support: RecognitionSupport) = answer(support.installedOnDeviceLanguages)
            override fun onError(error: Int) = answer(emptyList())

            private fun answer(installed: List<String>) {
                if (!asking || recognizer !== rec || done()) return
                asking = false
                main.removeCallbacks(askTimeout)
                val other = SystemSpeech.installedTag(tag, installed)
                if (other == null || other == tag) {
                    toOnline()
                    return
                }
                tag = other
                listen()
                afterSwitch()
            }
        }
        asking = runCatching { rec.checkRecognitionSupport(request(), context.mainExecutor, callback) }.isSuccess
        if (asking) main.postDelayed(askTimeout, NO_RESPONSE_MS)
        return asking
    }

    /** \u672c\u673a\u8bc6\u522b\u7528\u4e0d\u4e86\u8fd9\u4e2a\u8bed\u8a00:\u6362\u8054\u7f51\u8bc6\u522b,\u8bed\u8a00\u7167\u539f\u6765\u7684\u5199\u6cd5\u9001\u3002 */
    private fun toOnline() {
        tag = languageTag
        open(preferOnDevice = false)
        afterSwitch()
    }

    /** \u6362\u4e86\u8bc6\u522b\u5668\u6216\u8bed\u8a00\u5199\u6cd5\u91cd\u65b0\u542c\u4e4b\u540e:\u5df2\u7ecf\u677e\u5f00\u4e86\u5c31\u53ea\u6536\u5c3e,\u7b49\u5f85\u4e0a\u9650\u91cd\u65b0\u7b97\u3002 */
    private fun afterSwitch() {
        if (holding || done()) return
        recognizer?.stopListening()
        main.removeCallbacks(timeout)
        main.postDelayed(timeout, FINAL_WAIT_MS)
    }

    private fun finish(e: SpeechEvent) {
        main.removeCallbacks(timeout)
        out.finish(e)
        teardown()
    }

    /** \u6309\u7740\u65f6\u8fd9\u4e00\u6bb5\u7a7a\u4e86:\u6309 [Restarts] \u51b3\u5b9a\u9694\u591a\u4e45\u91cd\u5f00,\u6216\u8005\u4e0d\u518d\u91cd\u5f00\u3001\u6309\u5df2\u542c\u5230\u7684\u6536\u5c3e\u3002\u91cd\u5f00\u603b\u662f\u6295\u5230\u4e3b\u7ebf\u7a0b\u7a0d\u540e\u505a,\u4e0d\u5728\u56de\u8c03\u91cc\u76f4\u63a5\u5f00\u3002 */
    private fun emptySegment() {
        when (val d = restarts.onEmpty(android.os.SystemClock.elapsedRealtime())) {
            Restarts.Decision.GiveUp -> finish(SpeechEvent.Final(segments.full()))
            is Restarts.Decision.Restart -> {
                restartPending = true
                main.postDelayed(restart, d.delayMs)
            }
        }
    }

    /** \u670d\u52a1\u56de\u4e86\u8bdd:\u8fd9\u4e00\u6bb5\u4e0d\u7b97\u6ca1\u54cd\u5e94\u3002 */
    private fun heard(remember: Boolean = true) {
        answered = true
        main.removeCallbacks(silence)
        if (remember && !reported) {
            reported = true
            onAnswered(if (usingOnDevice) null else attempts.getOrNull(attempt))
        }
    }

    private fun teardown() {
        generation++
        bindingPending = false
        main.removeCallbacks(bindingTimeout)
        main.removeCallbacks(timeout)
        main.removeCallbacks(silence)
        main.removeCallbacks(restart)
        main.removeCallbacks(askTimeout)
        asking = false
        restartPending = false
        val rec = recognizer
        recognizer = null
        // \u5148\u6458\u6389\u518d destroy:destroy \u91cc\u53ef\u80fd\u540c\u6b65\u56de\u8c03 onError,\u8fd9\u65f6\u4e0d\u80fd\u518d\u6362\u5f15\u64ce,\u5426\u5219\u4f1a\u5728\u5931\u8d25\u5904\u7406\u91cc\u5d4c\u5957\u91cd\u5f00
        usingOnDevice = false
        rec?.let { runCatching { it.destroy() } }
        val lease = serviceLease
        serviceLease = null
        lease?.close()
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    private fun firstText(results: Bundle?): String =
        results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

    private fun listenerFor(rec: SpeechRecognizer) = object : RecognitionListener {
        // \u4e00\u4e2a\u9ed8\u8ba4\u5165\u53e3\u53ef\u80fd\u8fde\u7eed\u56de\u4e24\u4e2a\u5ba2\u6237\u7aef\u9519\u8bef;\u5207\u6362\u540e\u7684\u65e7\u56de\u8c03\u4e0d\u80fd\u7ed3\u675f\u6216\u6c61\u67d3\u65b0\u8bc6\u522b\u5668\u3002
        private fun current() = recognizer === rec && !done()
        override fun onReadyForSpeech(params: Bundle?) { if (current()) heard() }
        override fun onBeginningOfSpeech() { if (current()) heard() }
        override fun onBufferReceived(buffer: ByteArray?) { if (current()) heard() }
        override fun onEndOfSpeech() { if (current()) heard() }
        override fun onEvent(eventType: Int, params: Bundle?) { if (current()) heard() }

        override fun onRmsChanged(rmsdB: Float) {
            if (!current()) return
            heard()
            // \u8bc6\u522b\u670d\u52a1\u7ed9\u7684\u5927\u81f4\u5728 -2..10 dB,\u538b\u5230 0..1 \u753b\u6ce2\u5f62
            out.send(SpeechEvent.Level(((rmsdB + 2f) / 12f).coerceIn(0f, 1f)))
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (!current()) return
            heard()
            val text = firstText(partialResults)
            if (text.isBlank()) return
            restarts.onSpeech()
            out.send(Segments.split(segments.partial(text)))
        }

        override fun onResults(results: Bundle?) {
            if (!current()) return
            heard()
            val text = firstText(results)
            segments.segmentDone(text)
            if (holding) {
                // \u8bc6\u522b\u670d\u52a1\u89c9\u5f97\u4e00\u53e5\u8bf4\u5b8c\u4e86,\u4f46\u624b\u8fd8\u6309\u7740:\u63a5\u7740\u542c\u4e0b\u4e00\u6bb5
                if (text.isBlank()) {
                    emptySegment()
                } else {
                    restarts.onSpeech()
                    out.send(Segments.split(segments.full()))
                    restartPending = true
                    main.post(restart)
                }
            } else {
                finish(SpeechEvent.Final(segments.full()))
            }
        }

        override fun onError(error: Int) {
            if (!current()) return
            handleError(error)
        }
    }

    // \u653e\u5728\u6240\u6709\u5c5e\u6027\u4e4b\u540e:onMain \u5728\u4e3b\u7ebf\u7a0b\u4e0a\u662f\u5f53\u573a\u6267\u884c,open \u7528\u5230\u7684\u8ba1\u65f6\u5668\u7b49\u5c5e\u6027\u6b64\u65f6\u90fd\u5df2\u521d\u59cb\u5316
    init {
        onMain { open(onDevice && attempts.firstOrNull() == null) }
    }

    companion object {
        /** \u677e\u5f00\u540e\u7b49\u6700\u7ec8\u7ed3\u679c\u7684\u4e0a\u9650\u3002 */
        const val FINAL_WAIT_MS = 2_000L

        /**
         * \u5f00\u59cb\u542c\u4e4b\u540e\u7b49\u8bc6\u522b\u670d\u52a1\u7b2c\u4e00\u4e2a\u56de\u8c03(\u901a\u5e38\u662f onReadyForSpeech,\u6b63\u5e38\u51e0\u767e\u6beb\u79d2\u5185\u5230)\u7684\u4e0a\u9650\u3002
         * \u7559\u51fa\u8bc6\u522b\u670d\u52a1\u8fdb\u7a0b\u51b7\u542f\u52a8\u7684\u65f6\u95f4;\u8d85\u8fc7\u5c31\u5f53\u8fd9\u4e00\u6bb5\u6ca1\u54cd\u5e94\u3002
         */
        const val NO_RESPONSE_MS = 3_000L
    }
}
