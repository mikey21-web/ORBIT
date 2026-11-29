package com.orbit.assistant.settings

import com.orbit.assistant.i18n.ChineseTexts
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.settings.ui.models.AddForm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ProviderPresetsTest {
    @get:Rule val texts = ChineseTexts()

    private fun preset(label: String) = ProviderPresets.all.single { it.label == label }

    /** \u5730\u5740\u3001\u540d\u5b57\u4e0d\u91cd\u590d(\u6309\u5730\u5740\u8ba4\u9884\u8bbe);\u4e91\u7aef\u7684\u90fd\u8d70 https,\u660e\u6587 http \u53ea\u7ed9\u81ea\u5df1\u673a\u5668\u4e0a\u8dd1\u7684\u3002 */
    @Test fun urlsAreUniqueAndOnlySelfHostedUsePlainHttp() {
        val withUrl = ProviderPresets.all.filter { it.baseUrl.isNotEmpty() }
        assertEquals(withUrl.size, withUrl.map { it.baseUrl }.distinct().size)
        assertEquals(ProviderPresets.all.size, ProviderPresets.all.map { it.label }.distinct().size)
        withUrl.forEach { p ->
            if (p.selfHosted) assertTrue(p.label, p.baseUrl.startsWith("http://127.0.0.1:"))
            else assertTrue(p.label, p.baseUrl.startsWith("https://"))
            assertEquals(p, ProviderPresets.forBaseUrl(p.baseUrl))
        }
    }

    /** \u81ea\u5df1\u8dd1\u7684\u670d\u52a1:\u5730\u5740\u53ef\u6539\u3001Key \u53ef\u4e0d\u586b,\u540d\u5b57\u4ecd\u7528\u9884\u8bbe\u540d;\u4e91\u7aef\u9884\u8bbe\u5730\u5740\u4e0d\u7ed9\u6539\u3001Key \u5fc5\u586b\u3002 */
    @Test fun selfHostedPresetsHaveEditableUrlAndOptionalKey() {
        val ollama = AddForm.of(preset("Ollama")).copy(baseUrl = "http://192.168.1.20:11434/v1")
        assertTrue(ollama.urlEditable)
        assertFalse(ollama.keyRequired)
        assertTrue("\u4e0d\u586b Key \u4e5f\u80fd\u6d4b\u8bd5", ollama.canTest)
        assertEquals("Ollama", ollama.providerName)
        val openAi = AddForm.of(preset("OpenAI"))
        assertFalse(openAi.urlEditable)
        assertTrue(openAi.keyRequired)
        assertFalse(openAi.canTest)
        assertTrue(openAi.copy(apiKey = "sk").canTest)
    }

    /** \u4e3b\u673a\u540d\u5bf9\u5f97\u4e0a\u5c31\u8ba4\u51fa\u662f\u54ea\u5bb6(\u8def\u5f84\u4e0d\u8bba);\u81ea\u5df1\u8dd1\u7684\u670d\u52a1\u3001\u8ba4\u4e0d\u51fa\u7684\u5730\u5740\u4e0d\u7b97\u3002 */
    @Test fun presetByHost() {
        assertEquals("Gemini", ProviderPresets.forHost("https://generativelanguage.googleapis.com")?.label)
        assertEquals("Gemini", ProviderPresets.forHost(" https://generativelanguage.googleapis.com/v1beta/openai/ ")?.label)
        assertEquals("Anthropic", ProviderPresets.forHost("https://api.anthropic.com/v1")?.label)
        assertEquals("OpenAI", ProviderPresets.forHost("https://api.openai.com")?.label)
        assertEquals("DeepSeek", ProviderPresets.forHost("https://api.deepseek.com/v1")?.label)
        assertEquals("\u667a\u8c31", ProviderPresets.forHost("https://open.bigmodel.cn/api/paas/v4")?.label)
        assertEquals("\u667a\u8c31 Coding Plan", ProviderPresets.forHost("https://open.bigmodel.cn/api/coding/paas/v4")?.label)
        assertNull(ProviderPresets.forHost("https://models.example.com/v1"))
        assertNull(ProviderPresets.forHost("http://127.0.0.1:11434/v1"))
        assertNull(ProviderPresets.forHost("not a url"))
        // \u6bcf\u4e2a\u6709\u5730\u5740\u3001\u4e0d\u662f\u81ea\u5df1\u8dd1\u7684\u9884\u8bbe\u90fd\u8ba4\u5f97\u51fa\u81ea\u5df1
        ProviderPresets.all.filter { it.baseUrl.isNotEmpty() && !it.selfHosted }.forEach {
            assertEquals(it.label, ProviderPresets.forHost(it.baseUrl)?.label)
        }
    }

    /** DeepSeek \u7684 V4 \u4e24\u4e2a\u6a21\u578b\u4e0a\u4e0b\u6587\u90fd\u662f 1M:\u7a97\u53e3\u6309\u65e7\u9ed8\u8ba4 64k \u65f6\u538b\u7f29\u9891\u7e41\u6539\u5199\u524d\u7f00,\u524d\u7f00\u7f13\u5b58\u6574\u6bb5\u5931\u6548\u3002 */
    @Test fun deepSeekPresetUsesTheFullWindow() {
        val deepseek = preset("DeepSeek")
        assertEquals(1_000_000, deepseek.capabilities.contextTokens)
        assertFalse(deepseek.capabilities.vision)
    }

    /** \u9884\u7f6e\u7684\u601d\u8003\u6863\u4f4d\u53ea\u6765\u81ea\u5b98\u65b9\u6587\u6863:DeepSeek \u7684 reasoning_effort \u53ef\u80fd\u503c\u662f none/low/high/max(none \u5173\u601d\u8003),\u522b\u540d\u4e0d\u9884\u7f6e\u3002 */
    @Test fun reasoningLevelsAreCuratedAndOfficialOnly() {
        assertEquals(listOf("none", "low", "high", "max"), preset("DeepSeek").reasoningLevels)
        // \u6ca1\u6838\u5b9e\u7684\u5e97\u5bb6\u4e00\u5f8b\u4e0d\u9884\u7f6e,\u754c\u9762\u4e0a\u7167\u65e7\u4e0d\u51fa\u6863\u4f4d(\u89c1 ReasoningOptions)
        ProviderPresets.all.filter { it.label != "DeepSeek" }.forEach { p ->
            assertEquals(p.label, emptyList<String>(), p.reasoningLevels)
        }
    }

    @Test fun openDesignGoUsesTheCompatibleEndpointAndRequiresTheUsersKey() {
        val go = preset("OpenDesign Go")
        assertEquals(ProviderConfig.Kind.OpenAiCompat, go.kind)
        assertEquals("https://amr-link.open-design.ai/v1", go.baseUrl)
        assertTrue(go.familyTokens.isEmpty())
        assertEquals(go, ProviderPresets.forHost("https://amr-link.open-design.ai/v1/models"))
        val form = AddForm.of(go)
        assertTrue(form.keyRequired)
        assertFalse(form.canTest)
        assertTrue(form.copy(apiKey = "test-key").canTest)
    }

    /** Coding Plan \u7684 Key \u548c\u6807\u51c6 API \u4e0d\u901a\u7528;\u5730\u5740\u8981\u843d\u5728\u5b98\u65b9\u5206\u5f00\u7684 OpenAI \u517c\u5bb9\u7aef\u70b9\u4e0a\u3002 */
    @Test fun codingPlanUsesItsOwnDocumentedEndpoint() {
        val standard = preset("\u667a\u8c31")
        val coding = preset("\u667a\u8c31 Coding Plan")
        assertEquals("https://open.bigmodel.cn/api/coding/paas/v4", coding.baseUrl)
        assertEquals(ProviderConfig.Kind.OpenAiCompat, coding.kind)
        assertNotEquals(standard.baseUrl, coding.baseUrl)
    }

    /** Cloudflare Workers AI \u9884\u8bbe\u8981\u6c42\u7528\u6237\u66ff\u6362 {account_id}\uff0c\u5730\u5740\u53ef\u7f16\u8f91\uff0c\u4e14\u80fd\u6309\u6a21\u677f\u5339\u914d\u5b9e\u9645\u7aef\u70b9\u3002 */
    @Test fun cloudflarePresetRequiresAccountIdAndHasEditableUrl() {
        val cf = preset("Cloudflare Workers AI")
        assertEquals(ProviderConfig.Kind.OpenAiCompat, cf.kind)
        assertTrue(cf.capabilities.vision)
        assertTrue(cf.familyTokens.contains("llama-3.3"))
        assertTrue(cf.urlEditable)

        val form = AddForm.of(cf)
        assertTrue(cf.urlEditable)
        assertTrue(form.isCloudflare)
        assertFalse("Cloudflare \u5355\u72ec\u5c55\u793a Account ID \u8f93\u5165\u9879\uff0c\u9690\u85cf\u539f\u59cb URL \u8f93\u5165\u6846", form.urlEditable)
        assertTrue(form.keyRequired)
        assertEquals(tr(com.orbit.assistant.R.string.model_url_account_id), form.urlProblem)
        assertFalse(form.canTest)

        val filledForm = form.copy(
            baseUrl = "https://api.cloudflare.com/client/v4/accounts/test_account_id_123/ai/v1",
            apiKey = "test_key",
        )
        assertNull(filledForm.urlProblem)
        assertTrue(filledForm.canTest)

        assertEquals(cf, ProviderPresets.forBaseUrl("https://api.cloudflare.com/client/v4/accounts/test_account_id_123/ai/v1"))
        assertEquals(cf, ProviderPresets.forHost("https://api.cloudflare.com/client/v4/accounts/test_account_id_123/ai/v1"))
    }
}
