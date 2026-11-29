package com.orbit.assistant.voice

import com.orbit.assistant.settings.FeatureFlagsCapsuleTest.MemoryPrefs
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechSettingsTest {
    @Test fun freshIsAuto() {
        assertEquals(SpeechChoice.Auto, SpeechSettings(MemoryPrefs()).choice.value)
    }

    @Test fun everyChoiceSurvivesARestart() {
        val choices = listOf(
            SpeechChoice.Auto,
            SpeechChoice.System,
            SpeechChoice.Off,
            SpeechChoice.Doubao(),
            SpeechChoice.Doubao(DoubaoProtocol.CONCURRENT),
            SpeechChoice.Provider("p1", "whisper-1", TranscribeMethod.AudioTranscriptions),
            SpeechChoice.Provider("p2", "gpt-4o-audio", TranscribeMethod.ChatInputAudio),
            SpeechChoice.Provider("p3", "gemini-flash", TranscribeMethod.GeminiInline),
            SpeechChoice.Provider("p4", "asr-x", TranscribeMethod.ChatInputAudioUri),
            SpeechChoice.Provider("p5", "asr-y", TranscribeMethod.ChatInputAudioOnly),
        )
        for (c in choices) {
            val prefs = MemoryPrefs()
            val s = SpeechSettings(prefs)
            s.set(c)
            assertEquals(c, s.choice.value)
            assertEquals(c, SpeechSettings(prefs).choice.value)
        }
    }

    @Test fun silentMarkNeedsTwoSilentSessionsInARow() {
        val prefs = MemoryPrefs()
        val s = SpeechSettings(prefs)
        assertEquals(false, s.systemSilent.value)
        // \u4e00\u6b21\u5361\u4f4f(\u51b7\u542f\u52a8\u6162)\u4e0d\u7b97
        s.noteSystemSilent()
        assertEquals(false, s.systemSilent.value)
        assertEquals(false, SpeechSettings(prefs).systemSilent.value)
        // \u6b21\u6570\u4e5f\u8bb0\u5728\u8bbe\u7f6e\u91cc:\u91cd\u542f App \u540e\u518d\u4e00\u6b21\u4e0d\u54cd\u5e94\u5c31\u591f\u4e86
        SpeechSettings(prefs).noteSystemSilent()
        assertEquals(true, SpeechSettings(prefs).systemSilent.value)
    }

    @Test fun anAnswerInBetweenStartsTheCountOver() {
        val prefs = MemoryPrefs()
        val s = SpeechSettings(prefs)
        s.noteSystemSilent()
        s.noteSystemAnswered()
        s.noteSystemSilent()
        assertEquals(false, s.systemSilent.value)
        s.noteSystemSilent()
        assertEquals(true, s.systemSilent.value)
    }

    @Test fun silentMarkSurvivesUntilAutoOrSystemIsPickedAgain() {
        for (retry in listOf(SpeechChoice.System, SpeechChoice.Auto)) {
            val prefs = MemoryPrefs()
            val s = SpeechSettings(prefs)
            s.noteSystemSilent()
            s.noteSystemSilent()
            assertEquals(true, s.systemSilent.value)
            assertEquals(true, SpeechSettings(prefs).systemSilent.value)
            // \u9009\u522b\u7684\u4e0d\u6e05:\u8bb0\u53f7\u8bf4\u7684\u662f\u8fd9\u53f0\u624b\u673a\u7684\u8bc6\u522b\u670d\u52a1
            s.set(SpeechChoice.Off)
            s.set(SpeechChoice.Provider("p", "m", TranscribeMethod.AudioTranscriptions))
            assertEquals(true, SpeechSettings(prefs).systemSilent.value)
            s.set(retry)
            assertEquals(false, s.systemSilent.value)
            assertEquals(false, SpeechSettings(prefs).systemSilent.value)
            // \u6b21\u6570\u4e5f\u6e05\u4e86:\u518d\u4e00\u6b21\u4e0d\u54cd\u5e94\u4e0d\u7acb\u523b\u8bb0\u4e0a
            s.noteSystemSilent()
            assertEquals(retry.toString(), false, s.systemSilent.value)
        }
    }

    @Test fun pickingAutoOrSystemClearsAHalfCount() {
        val prefs = MemoryPrefs()
        val s = SpeechSettings(prefs)
        s.noteSystemSilent()
        s.set(SpeechChoice.Auto)
        s.noteSystemSilent()
        assertEquals(false, s.systemSilent.value)
    }

    @Test fun earlierStoredMethodStillReads() {
        val prefs = MemoryPrefs()
        prefs.edit().putString("speech_choice", """{"type":"provider","providerId":"p2","model":"m","method":"ChatInputAudio"}""").commit()
        assertEquals(SpeechChoice.Provider("p2", "m", TranscribeMethod.ChatInputAudio), SpeechSettings(prefs).choice.value)
    }

    @Test fun brokenJsonReadsAsAuto() {
        for (bad in listOf("{not json", "[]", """{"type":"nope"}""", """{"type":"provider","providerId":"p1"}""")) {
            val prefs = MemoryPrefs()
            prefs.edit().putString("speech_choice", bad).commit()
            assertEquals(bad, SpeechChoice.Auto, SpeechSettings(prefs).choice.value)
        }
    }

    /** \u70b9\u540d\u8bd5\u901a\u7684\u670d\u52a1\u8bb0\u4e0b\u6765\u3001\u91cd\u5f00 App \u8fd8\u5728;\u4e4b\u540e\u7cfb\u7edf\u9ed8\u8ba4\u7684\u56de\u4e86\u8bdd,\u5c31\u4e0d\u518d\u8bb0\u7740\u70b9\u540d\u7684\u90a3\u4e2a\u3002 */
    @Test fun theServiceThatAnsweredIsRemembered() {
        val prefs = MemoryPrefs()
        SpeechSettings(prefs).noteSystemAnswered("a.b/.Two")
        assertEquals("a.b/.Two", SpeechSettings(prefs).systemService)
        SpeechSettings(prefs).noteSystemAnswered(null)
        assertEquals(null, SpeechSettings(prefs).systemService)
    }
}
