package com.orbit.assistant.core.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemPromptLanguageTest {

    @Test
    fun testLanguageDirectiveEnglish() {
        val directive = SystemPrompt.languageDirective("en")
        assertTrue(directive.contains("Communication & Reasoning Language"))
        assertTrue(directive.contains("final replies in English"))
        assertFalse(directive.contains("\u6240\u6709\u601d\u8003\u8fc7\u7a0b"))
    }

    @Test
    fun testLanguageDirectiveChineseTagStillUsesEnglish() {
        val directive = SystemPrompt.languageDirective("zh-CN")
        assertTrue(directive.contains("final replies in English"))
        assertFalse(directive.contains("\u8bed\u8a00\u8bbe\u5b9a"))
    }

    @Test
    fun testLanguageDirectiveJapaneseTagStillUsesEnglish() {
        val directive = SystemPrompt.languageDirective("ja")
        assertTrue(directive.contains("final replies in English"))
        assertFalse(directive.contains("\u8a00\u8a9e\u8a2d\u5b9a"))
    }

    @Test
    fun testLanguageDirectiveSystemOrEmpty() {
        for (tag in listOf(null, "  ", "system", "vi", "und", "not-a-language")) {
            assertTrue(SystemPrompt.languageDirective(tag).contains("final replies in English"))
        }
    }

    @Test
    fun allLocalesUseEnglishDirective() {
        for (tag in listOf("en", "zh-Hans", "zh-Hant", "ja", "ko", "es", "pt", "ru", "ar", "fa", "id", "tr")) {
            assertTrue(tag, SystemPrompt.languageDirective(tag).contains("final replies in English"))
        }
    }

    @Test
    fun testWithLanguageAppendsToPrompt() {
        val base = "You are Orbit."
        val withEn = SystemPrompt.withLanguage(base, "en")
        assertTrue(withEn.startsWith("You are Orbit."))
        assertTrue(withEn.contains("Communication & Reasoning Language"))
    }
}
