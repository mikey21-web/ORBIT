package com.orbit.assistant.voice

import android.speech.SpeechRecognizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SystemSpeechTest {
    @Test
    fun errorCodesMapToFailures() {
        assertNull(SystemSpeech.failureOf(SpeechRecognizer.ERROR_NO_MATCH))
        assertNull(SystemSpeech.failureOf(SpeechRecognizer.ERROR_SPEECH_TIMEOUT))
        assertEquals(SpeechFailure.Busy, SystemSpeech.failureOf(SpeechRecognizer.ERROR_RECOGNIZER_BUSY))
        assertEquals(SpeechFailure.Network, SystemSpeech.failureOf(SpeechRecognizer.ERROR_NETWORK))
        assertEquals(SpeechFailure.Network, SystemSpeech.failureOf(SpeechRecognizer.ERROR_NETWORK_TIMEOUT))
        assertEquals(SpeechFailure.NoPermission, SystemSpeech.failureOf(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS))
        assertEquals(SpeechFailure.AudioError, SystemSpeech.failureOf(SpeechRecognizer.ERROR_AUDIO))
        assertEquals(SpeechFailure.Unavailable(SpeechEngineSpec.Why.SystemFailed), SystemSpeech.failureOf(SpeechRecognizer.ERROR_CLIENT))
    }

    @Test
    fun silenceFromAServiceThatNeverAnsweredIsNoResponse() {
        assertEquals(
            SystemSpeech.Outcome.Fail(SpeechFailure.Unavailable(SpeechEngineSpec.Why.SystemNoResponse)),
            SystemSpeech.afterSilence(answered = false),
        )
        // \u56de\u8fc7\u8bdd\u7684\u670d\u52a1\u53ea\u662f\u8fd9\u4e00\u6bb5\u5361\u4f4f:\u6309\u5df2\u542c\u5230\u7684\u6536\u5c3e,\u4e0d\u8bb0\u6210\u4e0d\u54cd\u5e94
        assertEquals(SystemSpeech.Outcome.Finish, SystemSpeech.afterSilence(answered = true))
    }

    @Test
    fun releaseWaitStillEndsWhenTheRecognizerNeverAnswered() {
        assertEquals(
            SystemSpeech.Outcome.Fail(SpeechFailure.Unavailable(SpeechEngineSpec.Why.SystemNoResponse)),
            SystemSpeech.afterReleaseWait(answered = false),
        )
        assertEquals(SystemSpeech.Outcome.Finish, SystemSpeech.afterReleaseWait(answered = true))
    }

    @Test
    fun languageTagsFollowAppLanguage() {
        assertEquals("zh-CN", SystemSpeech.speechTag(com.orbit.assistant.i18n.AppLanguage.SimplifiedChinese, java.util.Locale.US))
        assertEquals("zh-TW", SystemSpeech.speechTag(com.orbit.assistant.i18n.AppLanguage.TraditionalChinese, java.util.Locale.US))
        assertEquals("en-US", SystemSpeech.speechTag(com.orbit.assistant.i18n.AppLanguage.English, java.util.Locale.CHINA))
        assertEquals("ar-MA", SystemSpeech.speechTag(com.orbit.assistant.i18n.AppLanguage.Arabic, java.util.Locale.US))
        assertEquals("fr-FR", SystemSpeech.speechTag(com.orbit.assistant.i18n.AppLanguage.System, java.util.Locale.FRANCE))
        // \u9009\u7684\u8bed\u8a00\u548c\u7cfb\u7edf\u4e0d\u540c\u65f6\u7528\u8fd9\u79cd\u8bed\u8a00\u6700\u5e38\u89c1\u7684\u5730\u533a;\u76f8\u540c\u65f6\u6cbf\u7528\u7cfb\u7edf\u7684\u5730\u533a
        assertEquals("ja-JP", SystemSpeech.speechTag(com.orbit.assistant.i18n.AppLanguage.Japanese, java.util.Locale.US))
        assertEquals("pt-BR", SystemSpeech.speechTag(com.orbit.assistant.i18n.AppLanguage.Portuguese, java.util.Locale.US))
        assertEquals("pt-PT", SystemSpeech.speechTag(com.orbit.assistant.i18n.AppLanguage.Portuguese, java.util.Locale.forLanguageTag("pt-PT")))
        assertEquals("es-MX", SystemSpeech.speechTag(com.orbit.assistant.i18n.AppLanguage.Spanish, java.util.Locale.forLanguageTag("es-MX")))
        assertEquals("id-ID", SystemSpeech.speechTag(com.orbit.assistant.i18n.AppLanguage.Indonesian, java.util.Locale.forLanguageTag("in-ID")))
        // \u4e2d\u6587\u6309\u9009\u7684\u7b80\u7e41\u5b9a\u5730\u533a,\u4e0d\u8ddf\u7cfb\u7edf
        assertEquals("zh-CN", SystemSpeech.speechTag(com.orbit.assistant.i18n.AppLanguage.SimplifiedChinese, java.util.Locale.TAIWAN))
        assertEquals("zh", SystemSpeech.isoCode("zh-TW"))
        assertEquals("en", SystemSpeech.isoCode("en-US"))
    }

    @Test
    fun appLanguageWithoutRegionFallsBackToItsUsualRegion() {
        // \u5728 App \u91cc\u9009\u4e86\u82f1\u8bed\u540e\u8fdb\u7a0b\u9ed8\u8ba4\u8bed\u8a00\u662f\u4e0d\u5e26\u5730\u533a\u7684 en:\u6ca1\u6709\u5730\u533a\u53ef\u6cbf\u7528,\u4e0d\u80fd\u53ea\u9001 en
        assertEquals("en-US", SystemSpeech.speechTag(com.orbit.assistant.i18n.AppLanguage.English, java.util.Locale.forLanguageTag("en")))
        assertEquals("ja-JP", SystemSpeech.speechTag(com.orbit.assistant.i18n.AppLanguage.Japanese, java.util.Locale.forLanguageTag("ja")))
        assertEquals("en-GB", SystemSpeech.speechTag(com.orbit.assistant.i18n.AppLanguage.English, java.util.Locale.UK))
    }

    @Test
    fun installedTagMatchesTheSameLanguageWrittenDifferently() {
        // Pixel 10 Pro \u7684\u672c\u673a\u8bc6\u522b\u5b9e\u9645\u62a5\u7684:\u88c5\u4e86\u53f0\u6e7e\u4e2d\u6587,\u4f46\u767b\u8bb0\u7684\u5199\u6cd5\u5e26\u6587\u5b57\u5b50\u6807\u7b7e
        val pixel = listOf("en-US", "zh-Hant-TW", "cmn-Hant-TW")
        assertEquals("zh-Hant-TW", SystemSpeech.installedTag("zh-TW", pixel))
        assertEquals("en-US", SystemSpeech.installedTag("en-US", pixel))
        assertEquals("en-US", SystemSpeech.installedTag("en", pixel))
        assertEquals("cmn-Hans-CN", SystemSpeech.installedTag("zh-CN", listOf("en-US", "cmn-Hans-CN")))
        assertEquals("id-ID", SystemSpeech.installedTag("in-ID", listOf("id-ID")))
        // \u5730\u533a\u4e0d\u540c\u3001\u8bed\u8a00\u4e0d\u540c\u7684\u4e0d\u7b97
        assertNull(SystemSpeech.installedTag("zh-CN", pixel))
        assertNull(SystemSpeech.installedTag("en-GB", pixel))
        assertNull(SystemSpeech.installedTag("ja-JP", pixel))
        assertNull(SystemSpeech.installedTag("zh-TW", emptyList()))
    }

    @Test
    fun systemLanguageDropsScriptAndExtensions() {
        val system = com.orbit.assistant.i18n.AppLanguage.System
        assertEquals("zh-CN", SystemSpeech.speechTag(system, java.util.Locale.forLanguageTag("zh-Hans-CN")))
        assertEquals("zh-TW", SystemSpeech.speechTag(system, java.util.Locale.forLanguageTag("zh-Hant-TW")))
        assertEquals("sr-RS", SystemSpeech.speechTag(system, java.util.Locale.forLanguageTag("sr-Latn-RS")))
        assertEquals("de-DE", SystemSpeech.speechTag(system, java.util.Locale.forLanguageTag("de-DE-u-co-phonebk")))
        assertEquals("ja", SystemSpeech.speechTag(system, java.util.Locale.forLanguageTag("ja")))
        val english = com.orbit.assistant.i18n.AppLanguage.English
        assertEquals("en-GB", SystemSpeech.speechTag(english, java.util.Locale.forLanguageTag("en-Latn-GB")))
    }

    private fun svc(name: String, open: Boolean = true) = RecognizerService("a.b/.$name", open, null)

    /** \u53ea\u6709\u4e00\u4e2a\u8bc6\u522b\u670d\u52a1\u65f6\u5b83\u5c31\u662f\u9ed8\u8ba4\u7684:\u53ea\u8bd5\u9ed8\u8ba4\u7684,\u4e0d\u70b9\u540d\u518d\u8bd5\u4e00\u904d\u767d\u7b49\u3002 */
    @Test
    fun aSingleServiceIsOnlyTriedAsTheDefault() {
        assertEquals(listOf<String?>(null), SystemSpeech.attempts(listOf(svc("One")), remembered = null))
        assertEquals(listOf<String?>(null), SystemSpeech.attempts(emptyList(), remembered = null))
    }

    /** \u9ed8\u8ba4\u7684\u4e0d\u56de\u8bdd\u65f6,\u518d\u70b9\u540d\u8bd5\u5176\u4f59\u7684,\u5bf9\u522b\u7684 App \u5f00\u653e\u7684\u5728\u524d;\u603b\u6570\u6709\u4e0a\u9650\u3002 */
    @Test
    fun otherServicesFollowTheDefaultOpenOnesFirst() {
        val services = listOf(svc("Closed", open = false), svc("Open"), svc("Third"))
        assertEquals(listOf(null, "a.b/.Open", "a.b/.Third"), SystemSpeech.attempts(services, remembered = null))
        assertEquals(SystemSpeech.MAX_ATTEMPTS, SystemSpeech.attempts(services + svc("Fourth"), null).size)
    }

    /** \u4e4b\u524d\u70b9\u540d\u8bd5\u901a\u7684\u6392\u6700\u524d\u3001\u4e0d\u91cd\u590d;\u5b83\u5df2\u7ecf\u4e0d\u5728\u624b\u673a\u4e0a\u4e86\u5c31\u4e0d\u7ba1\u5b83\u3002 */
    @Test
    fun theServiceThatAnsweredBeforeGoesFirst() {
        val services = listOf(svc("One"), svc("Two"))
        assertEquals(listOf("a.b/.Two", null, "a.b/.One"), SystemSpeech.attempts(services, remembered = "a.b/.Two"))
        assertEquals(listOf(null, "a.b/.One", "a.b/.Two"), SystemSpeech.attempts(services, remembered = "a.b/.Gone"))
    }

    @Test fun compatibilityIsLimitedToTheVerifiedBuildFamilyAndApi() {
        assertEquals(true, SystemSpeech.serviceCompatibility("Xiaomi", "OS3.0.1.0.TEST", 36))
        assertEquals(true, SystemSpeech.serviceCompatibility("POCO", "OS3.1.0.0.TEST", 36))
        assertEquals(true, SystemSpeech.serviceCompatibility(" Redmi ", " OS4.0.0.0.TEST ", 37))
        assertEquals(false, SystemSpeech.serviceCompatibility("Other", "OS3.0.1.0.TEST", 36))
        assertEquals(false, SystemSpeech.serviceCompatibility("Xiaomi", "AOSP.TEST", 36))
        assertEquals(false, SystemSpeech.serviceCompatibility("Xiaomi", "V14.0.1.0.TEST", 36))
        assertEquals(true, SystemSpeech.serviceCompatibility("Xiaomi", "OS1.0.1.0.TEST", 34))
        assertEquals(true, SystemSpeech.serviceCompatibility("Xiaomi", "OS2.0.1.0.TEST", 35))
        assertEquals(false, SystemSpeech.serviceCompatibility("Xiaomi", "OS1.0.1.0.TEST", 33))
        assertEquals(false, SystemSpeech.serviceCompatibility("Xiaomi", "OS-preview", 36))
    }

    @Test fun compatibleSingleServiceStillHasAnExplicitFallback() {
        val one = listOf(svc("Only"))
        assertEquals(listOf(null, "a.b/.Only"), SystemSpeech.attempts(one, null, compatibility = true))
        assertEquals(listOf("a.b/.Only", null), SystemSpeech.attempts(one, "a.b/.Only", compatibility = true))
        assertEquals(listOf<String?>(null), SystemSpeech.attempts(emptyList(), null, compatibility = true))
        assertEquals(SystemSpeech.MAX_ATTEMPTS,
            SystemSpeech.attempts(listOf(svc("One"), svc("Two"), svc("Three"), svc("Four")), null, compatibility = true).size)
    }

    @Test fun clientFallbackIsBoundedAndNeverReopensAfterReleaseOrLosesText() {
        val client = SpeechRecognizer.ERROR_CLIENT
        assertEquals(SystemSpeech.Outcome.NextService, SystemSpeech.afterError(client, true, false, canTryNext = true))
        assertEquals(SystemSpeech.Outcome.Fail(SpeechFailure.Unavailable(SpeechEngineSpec.Why.SystemFailed)),
            SystemSpeech.afterError(client, true, false, canTryNext = false))
        assertEquals(SystemSpeech.Outcome.Finish, SystemSpeech.afterError(client, false, false, canTryNext = true))
        assertEquals(SystemSpeech.Outcome.Finish, SystemSpeech.afterError(client, true, true, canTryNext = true))
        assertEquals(SystemSpeech.Outcome.Fail(SpeechFailure.NoPermission),
            SystemSpeech.afterError(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, true, false, canTryNext = true))
        assertEquals(SystemSpeech.Outcome.Fail(SpeechFailure.AudioError),
            SystemSpeech.afterError(SpeechRecognizer.ERROR_AUDIO, true, false, canTryNext = true))
        assertEquals(SystemSpeech.Outcome.Fail(SpeechFailure.Network),
            SystemSpeech.afterError(SpeechRecognizer.ERROR_NETWORK, true, false, canTryNext = true))
    }

}
