package com.orbit.assistant.core.agent

import com.orbit.assistant.core.agent.ReplyLanguage.CHINESE
import com.orbit.assistant.core.agent.ReplyLanguage.JAPANESE
import com.orbit.assistant.core.agent.ReplyLanguage.Mismatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReplyLanguageTest {
    private fun decoded(raw: String) = Regex("\\\\u([0-9a-fA-F]{4})").replace(raw) { it.groupValues[1].toInt(16).toChar().toString() }
    private val latin = ReplyLanguage.Family("Latin script")
    private val english = "What Android version is this phone on, and how much storage is used?"

    // \u5f00\u5934\u4e00\u53e5\u82f1\u6587,\u540e\u9762\u6574\u6bb5\u6f02\u6210\u4e2d\u6587(\u8bfb\u5230\u7684\u4e2d\u6587\u6807\u7b7e\u6ca1\u8bd1)
    private val drifted = decoded("""
        Done — I opened Settings and looked at both pages.

        **Android \u7248\u672c\uff1a14**
        - \u8bbe\u5907\uff1aPhone X\uff08\u578b\u53f7 AB-1234\uff09\uff0c\u7cfb\u7edf\u4e3a OEM OS 8.0\uff0c\u5b89\u5168\u8865\u4e01\u662f 2024 \u5e74 9 \u6708 1 \u65e5
        **\u5b58\u50a8\u4f7f\u7528\u60c5\u51b5**
        - \u5df2\u4f7f\u7528 **250.53 GB / 512 GB**\uff0c\u53ef\u7528 261.47 GB
        - \u5e94\u7528\u5360 167.7 GB\uff0c\u56fe\u7247\u548c\u89c6\u9891\u5360 40.2 GB
        \u4e24\u4e2a\u6570\u5b57\u5bf9\u7167\u5f97\u4e0a\uff0c\u5b58\u50a8\u9875\u548c\u5173\u4e8e\u624b\u673a\u9875\u663e\u793a\u7684\u4e00\u81f4\u3002
    """.trimIndent())

    @Test fun driftedAnswerToEnglishGoalMismatches() {
        assertEquals(Mismatch(CHINESE, latin), ReplyLanguage.mismatch(english, drifted))
    }

    @Test fun fullyChineseAnswerToEnglishGoalMismatches() {
        val answer = "\u5df2\u7ecf\u6253\u5f00\u8bbe\u7f6e\u770b\u8fc7\u4e86\uff1a\u5b89\u5353\u7248\u672c\u662f 14\uff0c\u5b58\u50a8\u5df2\u4f7f\u7528 250.53 GB\uff0c\u603b\u5171 512 GB\uff0c\u5269\u4f59 261.47 GB\uff0c\u4e24\u4e2a\u9875\u9762\u7684\u6570\u5b57\u5bf9\u5f97\u4e0a\u3002"
        assertEquals(Mismatch(CHINESE, latin), ReplyLanguage.mismatch(english, answer))
    }

    // \u82f1\u6587\u6b63\u6587\u3001\u6807\u7b7e\u5199\u6210\u300c\u8bd1\u6587(\u539f\u6587)\u300d
    @Test fun englishAnswerWithOriginalLabelsInParenthesesPasses() {
        val answer = decoded("""
            **Android version: 14**
            (from \u5173\u4e8e\u624b\u673a / About phone, where it lists Android \u7248\u672c 14 and \u5b89\u5168\u8865\u4e01 2024-09-01)
            - \u5e94\u7528 (Apps): 167.7 GB
            - Storage used: 250.53 GB of 512 GB, with 261.47 GB free; the two pages agree with each other.
        """.trimIndent())
        assertNull(ReplyLanguage.mismatch(english, answer))
    }

    @Test fun englishAnswerQuotingManyChineseLabelsPasses() {
        val answer = "Open \u300c\u8bbe\u7f6e\u300d, then \u300c\u5173\u4e8e\u624b\u673a\u300d and tap \u300c\u5b58\u50a8\u300d. The page titled \u300c\u5b58\u50a8\u4f7f\u7528\u60c5\u51b5\u300d shows that " +
            "250.53 GB is used (\u5df2\u4f7f\u7528) and 261.47 GB is free (\u53ef\u7528\u7a7a\u95f4); the app list (\u5e94\u7528\u5217\u8868) takes most of it, " +
            "followed by photos (\u56fe\u7247\u548c\u89c6\u9891) and the system (\u7cfb\u7edf\u6570\u636e)."
        assertNull(ReplyLanguage.mismatch(english, answer))
    }

    @Test fun chineseAnswerQuotingEnglishNamesToChineseGoalPasses() {
        val answer = "\u5df2\u7ecf\u67e5\u8fc7\u4e86\uff1aSettings \u91cc Wi-Fi \u8fde\u7740 HomeNetwork\uff0cBluetooth \u5df2\u5173\u95ed\uff0cGoogle Play \u6709 3 \u4e2a\u5e94\u7528\u5f85\u66f4\u65b0\uff0c" +
            "Android System WebView \u662f\u6700\u65b0\u7248\u672c\uff0cChrome \u4e5f\u4e0d\u7528\u66f4\u65b0\u3002"
        assertNull(ReplyLanguage.mismatch("\u5e2e\u6211\u770b\u770b\u624b\u673a\u7684\u7f51\u7edc\u548c\u5e94\u7528\u66f4\u65b0\u60c5\u51b5", answer))
    }

    @Test fun answerListingOnlyForeignNamesPasses() {
        val answer = "Here are the apps on your home screen:\n- \u5fae\u4fe1\n- \u652f\u4ed8\u5b9d\n- \u6dd8\u5b9d\n- \u6296\u97f3\n- \u7f8e\u56e2\n- \u9ad8\u5fb7\u5730\u56fe\n- \u5c0f\u7ea2\u4e66\n- \u7f51\u6613\u4e91\u97f3\u4e50\n- \u54d4\u54e9\u54d4\u54e9\n- \u62fc\u591a\u591a"
        assertNull(ReplyLanguage.mismatch("Which apps are on my home screen?", answer))
        assertNull(ReplyLanguage.mismatch("Which apps are on my home screen?", "Apps: \u5fae\u4fe1\u3001\u652f\u4ed8\u5b9d\u3001\u6dd8\u5b9d\u3001\u6296\u97f3\u3001\u7f8e\u56e2\u3001\u9ad8\u5fb7\u5730\u56fe\u3001\u5c0f\u7ea2\u4e66\u3001\u7f51\u6613\u4e91\u97f3\u4e50\u3001\u54d4\u54e9\u54d4\u54e9"))
    }

    @Test fun shortAnswersNeverMismatch() {
        assertNull(ReplyLanguage.mismatch(english, "\u84dd\u7259\u5df2\u5f00\u542f\u3002"))
        assertNull(ReplyLanguage.mismatch("\u770b\u770b\u84dd\u7259\u5f00\u6ca1\u5f00", "Bluetooth is on."))
    }

    @Test fun emptyOrTinyUserMessageNeverMismatches() {
        assertNull(ReplyLanguage.mismatch("", drifted))
        assertNull(ReplyLanguage.mismatch("  14  ", drifted))
    }

    @Test fun sameFamilyNeverMismatches() {
        assertNull(ReplyLanguage.mismatch("\u5b89\u5353\u7248\u672c\u662f\u591a\u5c11\uff0c\u5b58\u50a8\u7528\u4e86\u591a\u5c11", drifted))
        val english = "I opened Settings and checked both pages: the phone runs Android 14, and 250.53 GB of 512 GB is used, " +
            "leaving 261.47 GB free. The numbers on the storage page match the ones on the about page."
        assertNull(ReplyLanguage.mismatch("What Android version is this phone on?", english))
    }

    @Test fun japaneseIsTellFromChineseByKana() {
        val japanese = "\u8a2d\u5b9aを\u958bいて\u78ba\u8a8dしました\u3002アンドロイドのバージョンは14で\u3001ストレージは250ギガバイト\u4f7fわれています\u3002"
        assertEquals(JAPANESE, ReplyLanguage.units(japanese, skipNames = false).keys.single())
        // \u65e5\u6587\u95ee\u3001\u4e2d\u6587\u7b54:\u4e0d\u540c\u8bed\u65cf
        assertEquals(Mismatch(CHINESE, JAPANESE), ReplyLanguage.mismatch("アンドロイドのバージョンを\u6559えてください", drifted.substringAfter("\n")))
        // \u65e5\u6587\u95ee\u3001\u65e5\u6587\u7b54
        assertNull(ReplyLanguage.mismatch("アンドロイドのバージョンを\u6559えてください", japanese))
        // \u82f1\u6587\u95ee\u3001\u65e5\u6587\u7b54
        assertEquals(Mismatch(JAPANESE, latin), ReplyLanguage.mismatch(english, japanese))
    }

    @Test fun codeUrlsAndQuotesAreIgnored() {
        val stripped = ReplyLanguage.stripQuoted("\u770b `\u8bbe\u7f6e\u9875\u9762` \u548c https://\u4f8b\u5b50.com/\u8def\u5f84 \u8fd8\u6709 “\u5f15\u53f7\u91cc” \"\u53cc\u5f15\u53f7\" \u300a\u4e66\u540d\u300b \uff08\u5916\uff08\u91cc\uff09\u5c42\uff09<\u6807\u7b7e>")
        assertEquals(setOf("\u770b", "\u548c", "\u8fd8\u6709"), stripped.split(Regex("\\s+")).filter(String::isNotBlank).toSet())
    }

    // \u6c49\u5b57\u6309\u5b57\u3001\u62c9\u4e01\u6309\u8bcd;\u6ca1\u6709\u5c0f\u5199\u5b57\u6bcd\u7684\u7f29\u5199\u548c\u5355\u4f4d\u4e0d\u7b97
    @Test fun unitsAreFairAcrossScripts() {
        assertEquals(mapOf(CHINESE to 4), ReplyLanguage.units("\u6253\u5f00\u8bbe\u7f6e", skipNames = false))
        assertEquals(mapOf(latin to 2), ReplyLanguage.units("Open Settings 512 GB OS", skipNames = false))
        assertEquals(mapOf(ReplyLanguage.KOREAN to 2), ReplyLanguage.units("설정 열기", skipNames = false))
    }
}
