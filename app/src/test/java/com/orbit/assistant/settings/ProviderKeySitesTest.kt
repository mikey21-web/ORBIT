package com.orbit.assistant.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProviderKeySitesTest {

    @Test
    fun `\u5df2\u77e5\u670d\u52a1\u5546\u6309\u4e3b\u673a\u540d\u7ed9\u51fa\u5b98\u65b9 Key \u7533\u8bf7\u9875`() {
        assertEquals("https://platform.deepseek.com/api_keys", ProviderKeySites.forBaseUrl("https://api.deepseek.com"))
        assertEquals("https://platform.openai.com/api-keys", ProviderKeySites.forBaseUrl("https://api.openai.com/v1"))
        assertEquals("https://aistudio.google.com/app/apikey", ProviderKeySites.forBaseUrl("https://generativelanguage.googleapis.com"))
        assertEquals("https://console.anthropic.com/settings/keys", ProviderKeySites.forBaseUrl("https://api.anthropic.com"))
        assertEquals("https://console.groq.com/keys", ProviderKeySites.forBaseUrl("https://api.groq.com/openai/v1"))
    }

    @Test
    fun `\u540c\u4e00\u4e3b\u673a\u8def\u5f84\u4e0d\u540c\u4e5f\u8ba4`() {
        // \u81ea\u5b9a\u4e49\u8868\u5355\u91cc\u624b\u586b\u4e86\u5b98\u65b9\u5730\u5740\u3001\u8def\u5f84\u548c\u9884\u8bbe\u4e0d\u4e00\u6837,\u4e5f\u6309\u4e3b\u673a\u8ba4\u51fa\u6765
        assertEquals("https://platform.deepseek.com/api_keys", ProviderKeySites.forBaseUrl("https://api.deepseek.com/v1"))
    }

    @Test
    fun `\u8ba4\u4e0d\u51fa\u7684\u5730\u5740\u4e0d\u7ed9\u94fe\u63a5`() {
        assertNull(ProviderKeySites.forBaseUrl("https://llm.example.com/v1"))
        assertNull(ProviderKeySites.forBaseUrl("http://127.0.0.1:11434/v1"))
        assertNull(ProviderKeySites.forBaseUrl(""))
        assertNull(ProviderKeySites.forBaseUrl("not a url"))
    }

    @Test
    fun `\u6bcf\u4e2a\u4e91\u670d\u52a1\u5546\u9884\u8bbe\u90fd\u80fd\u8ba4\u51fa\u7533\u8bf7\u9875`() {
        // \u5b98\u65b9 Key \u7533\u8bf7\u9875\u6682\u672a\u786e\u8ba4\u7684\u9884\u8bbe:\u663e\u5f0f\u8c41\u514d,\u786e\u8ba4\u4e86\u5c31\u628a\u6620\u5c04\u8865\u4e0a\u3001\u4ece\u8fd9\u91cc\u53bb\u6389
        val unmapped = setOf("OpenDesign Go", "OpenCode Go")
        // \u81ea\u5efa(\u672c\u673a\u5730\u5740)\u548c\u81ea\u5b9a\u4e49(\u7a7a\u5730\u5740)\u4e0d\u5728\u5185;\u6620\u5c04\u8868\u8ddf\u7740\u9884\u8bbe\u6e05\u5355\u8d70,\u6f0f\u4e86\u5c31\u5931\u8d25
        val missing = ProviderPresets.all
            .filter { !it.selfHosted && it.baseUrl.isNotEmpty() }
            .filter { it.label !in unmapped }
            .filter { ProviderKeySites.forBaseUrl(it.baseUrl) == null }
            .map { it.label }
        assertEquals("\u4ee5\u4e0b\u9884\u8bbe\u7f3a\u5b98\u65b9 Key \u7533\u8bf7\u9875\u6620\u5c04: $missing", emptyList<String>(), missing)
    }
}
