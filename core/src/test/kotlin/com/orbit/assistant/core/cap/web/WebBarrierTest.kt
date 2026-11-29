package com.orbit.assistant.core.cap.web

import com.orbit.assistant.core.tool.execute
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.screen.uistate.ScreenDiagnosis
import com.orbit.assistant.core.screen.uistate.ScreenFacts
import com.orbit.assistant.core.screen.uistate.ScreenState
import com.orbit.assistant.core.tool.FakeScreen
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.assembly.toolDispatcher

class WebBarrierTest {
    private fun facts(
        texts: List<String> = listOf("\u5546\u54c1\u5217\u8868", "\u52a0\u5165\u8d2d\u7269\u8f66"),
        status: Int? = 200,
        frames: List<String> = emptyList(),
        host: String = "shop.example.com",
        password: Boolean = false,
    ) = WebFacts(
        ScreenFacts("shop.example.com", true, texts.size, false, emptyList(), texts, password),
        status, frames, host,
    )

    @Test fun status429WithTextIsRiskControl() {
        val c = WebBarrier.classify(facts(listOf("Too Many Requests", "\u8bf7\u7a0d\u540e\u518d\u8bd5"), 429))
        assertEquals(ScreenState.NEEDS_HUMAN, c.state); assertTrue(c.needsHuman)
        assertEquals("access_blocked", c.takeoverReason)
        assertEquals("access_blocked", WebBarrier.classify(facts(listOf("\u8bbf\u95ee\u8fc7\u4e8e\u9891\u7e41,\u8bf7\u7a0d\u540e"), 503)).takeoverReason)
        assertEquals("access_blocked", WebBarrier.classify(facts(listOf("Access blocked"), 403)).takeoverReason)
    }

    @Test fun status403AloneIsNotRiskControl() {
        val c = WebBarrier.classify(facts(listOf("Forbidden"), 403))
        assertEquals(ScreenState.NORMAL, c.state); assertFalse(c.needsHuman)
        // \u6709\u90a3\u7c7b\u5b57\u4f46\u72b6\u6001\u6b63\u5e38\u4e5f\u4e0d\u7b97
        assertEquals(ScreenState.NORMAL, WebBarrier.classify(facts(listOf("\u8d26\u53f7\u5f02\u5e38\u5904\u7406\u6307\u5357"), 200)).state)
    }

    @Test fun captchaFrameHostIsCaptcha() {
        for (u in listOf("https://www.google.com/recaptcha/api2/anchor?k=x", "https://www.recaptcha.net/recaptcha/api2/bframe",
                "https://newassets.hcaptcha.com/captcha/v1/x", "https://challenges.cloudflare.com/cdn-cgi/challenge-platform/x",
                "https://static.geetest.com/x", "https://client-api.arkoselabs.com/fc/x")) {
            val c = WebBarrier.classify(facts(frames = listOf("https://ads.example.net/slot", u)))
            assertEquals(u, "captcha", c.takeoverReason); assertTrue(c.needsHuman)
        }
        // google.com \u4e0a\u522b\u7684\u6846\u67b6(\u5730\u56fe\u3001\u89c6\u9891)\u4e0d\u7b97
        assertEquals(ScreenState.NORMAL, WebBarrier.classify(facts(frames = listOf("https://www.google.com/maps/embed?pb=1"))).state)
        assertEquals(ScreenState.NORMAL, WebBarrier.classify(facts(frames = listOf("https://player.video.example.org/v/1"))).state)
        // \u540c\u6e90\u6846\u67b6\u4e0d\u7b97(\u53ea\u770b\u8de8\u6e90\u7684)
        assertEquals(ScreenState.NORMAL, WebBarrier.classify(facts(frames = listOf("https://hcaptcha.com/x"), host = "www.hcaptcha.com")).state)
        assertEquals("captcha", WebBarrier.classify(facts(listOf("\u8bf7\u5b8c\u6210\u5b89\u5168\u9a8c\u8bc1"))).takeoverReason)
    }

    @Test fun unsupportedBrowserNeedsNoHuman() {
        for (t in listOf("\u8bf7\u5728\u6d4f\u89c8\u5668\u4e2d\u6253\u5f00", "\u5f53\u524d\u6d4f\u89c8\u5668\u4e0d\u652f\u6301", "\u8bf7\u4e0b\u8f7d App \u7ee7\u7eed", "\u8bf7\u4e0b\u8f7dApp\u7ee7\u7eed\u4f7f\u7528", "Your browser is not supported")) {
            val c = WebBarrier.classify(facts(listOf(t)))
            assertEquals(t, ScreenState.NORMAL, c.state); assertFalse(c.needsHuman)
            assertEquals(ScreenDiagnosis.UNSUPPORTED_BROWSER, c.takeoverReason)
            assertTrue(c.cause!!.contains("switch route"))
        }
        // \u53ea\u662f\u63d0\u5230\u6d4f\u89c8\u5668\u6216\u4e0b\u8f7d App,\u4e0d\u7b97\u62d2\u7edd
        for (t in listOf("Open in browser", "\u4e0b\u8f7d App \u9886\u7ea2\u5305", "\u8bf7\u4e0b\u8f7d App")) assertEquals(t, null, WebBarrier.classify(facts(listOf(t))).takeoverReason)
    }

    @Test fun fallsBackToScreenDiagnosisForPasswordField() {
        val c = WebBarrier.classify(facts(listOf("\u767b\u5f55", "\u7528\u6237\u540d"), password = true))
        assertEquals(ScreenState.NEEDS_HUMAN, c.state); assertEquals("login", c.takeoverReason)
    }

    @Test fun screenDiagnosisNeedsHumanWinsFirst() {
        // 429 \u9650\u6d41\u9875\u4e0a\u540c\u65f6\u6709\u5bc6\u7801\u6846:\u5148\u6309\u540c\u4e00\u5957\u89c4\u5219\u5224\u6210\u767b\u5f55
        val c = WebBarrier.classify(facts(listOf("Too many requests"), 429, password = true))
        assertEquals("login", c.takeoverReason)
        assertEquals("captcha", WebBarrier.classify(facts(listOf("\u8bf7\u5b8c\u6210\u5b89\u5168\u9a8c\u8bc1", "\u8bf7\u5728\u6d4f\u89c8\u5668\u4e2d\u6253\u5f00"))).takeoverReason)
    }

    @Test fun normalPageNormal() {
        val c = WebBarrier.classify(facts())
        assertEquals(ScreenState.NORMAL, c.state); assertFalse(c.needsHuman); assertNull(c.takeoverReason)
        assertEquals("shop.example.com", c.currentApp)
    }

    @Test fun riskControlInterstitialNeedsHuman() {
        for (t in listOf(
            listOf("\u5b89\u5168\u63d0\u793a", "\u5f53\u524d\u7f51\u7edc\u73af\u5883\u5b58\u5728\u5f02\u5e38\uff0c\u8bf7\u7a0d\u540e\u518d\u8bd5"),
            listOf("\u8bbf\u95ee\u5f02\u5e38", "\u8fd4\u56de\u9996\u9875"),
            listOf("\u60a8\u7684\u64cd\u4f5c\u8fc7\u4e8e\u9891\u7e41"),
            listOf("\u5b89\u5168\u63d0\u793a", "\u8bf7\u5b8c\u6210\u4e0b\u65b9\u9a8c\u8bc1\u540e\u7ee7\u7eed\u8bbf\u95ee"),
            listOf("Security check", "We need to verify this request"),
            listOf("Our systems have detected unusual traffic from your computer network"),
        )) {
            val c = WebBarrier.classify(facts(t))
            assertEquals("$t", ScreenState.NEEDS_HUMAN, c.state); assertTrue(c.needsHuman)
            assertTrue("$t", c.takeoverReason == "access_blocked" || c.takeoverReason == "captcha")
        }
        assertEquals("access_blocked", WebBarrier.classify(facts(listOf("\u5b89\u5168\u63d0\u793a", "\u8bbf\u95ee\u5b58\u5728\u5f02\u5e38"))).takeoverReason)
        // \u53ea\u6709\u6807\u9898\u3001\u6ca1\u6709\u5f02\u5e38\u4e00\u7c7b\u7684\u5b57:\u4e0d\u7b97
        assertEquals(ScreenState.NORMAL, WebBarrier.classify(facts(listOf("\u5b89\u5168\u63d0\u793a", "\u8bf7\u52ff\u5411\u964c\u751f\u4eba\u8f6c\u8d26"))).state)
        // \u5b57\u5f88\u591a\u7684\u9875\u9762(\u8bb2\u8fd9\u7c7b\u95ee\u9898\u7684\u6587\u7ae0)\u4e0d\u7b97
        val article = listOf("\u7f51\u7edc\u73af\u5883\u5f02\u5e38\u600e\u4e48\u529e") + List(60) { "\u7b2c $it \u6bb5\u6b63\u6587,\u8bb2\u89e3\u5e38\u89c1\u539f\u56e0\u548c\u5904\u7406\u529e\u6cd5\u3002" }
        assertEquals(ScreenState.NORMAL, WebBarrier.classify(facts(article)).state)
    }

    @Test fun apiRiskReadsTopLevelMessage() {
        assertEquals("\u60a8\u7684\u73af\u5883\u5b58\u5728\u5f02\u5e38", WebBarrier.apiRisk("""{"code":37,"message":"\u60a8\u7684\u73af\u5883\u5b58\u5728\u5f02\u5e38","zpData":{}}"""))
        assertEquals("Too Many Requests", WebBarrier.apiRisk("""{"error":"Too Many Requests"}"""))
        assertEquals("\u8bbf\u95ee\u8fc7\u4e8e\u9891\u7e41", WebBarrier.apiRisk("""{"ret":1,"msg":"\u8bbf\u95ee\u8fc7\u4e8e\u9891\u7e41"}"""))
        // \u6210\u529f\u7684\u3001\u4e0d\u662f JSON \u7684\u3001\u53ea\u5728\u6570\u636e\u91cc\u63d0\u5230\u7684:\u90fd\u4e0d\u7b97
        assertNull(WebBarrier.apiRisk("""{"code":0,"message":"Success","data":{"list":[]}}"""))
        assertNull(WebBarrier.apiRisk("""{"code":0,"data":{"title":"\u8bbf\u95ee\u5f02\u5e38\u6392\u67e5\u6307\u5357"}}"""))
        assertNull(WebBarrier.apiRisk("<html>\u8bbf\u95ee\u5f02\u5e38</html>"))
        assertNull(WebBarrier.apiRisk("[1,2]"))
        assertNull(WebBarrier.apiRisk(null))
    }

    @Test fun checkScreenHintsSwitchingRoute() = runTest {
        val web = FakeWebPort().apply { check = WebBarrier.classify(facts(listOf("\u8bf7\u5728\u6d4f\u89c8\u5668\u4e2d\u6253\u5f00"))) }
        val t = toolDispatcher(FakeScreen(), web = web)
        t.execute(Part.ToolCall("c1", "web_navigate", """{"url":"https://shop.example.com/"}"""))
        val r = t.execute(Part.ToolCall("c2", "web_diagnose", "{}")).content
        assertEquals("unsupported_browser", r["takeoverReason"]!!.jsonPrimitive.content)
        assertEquals("false", r["needsHuman"]!!.jsonPrimitive.content)
        assertEquals("This site refuses this embedded browser. Switch route once: open the app if it is installed, otherwise end_not_done.", r["hint"]!!.jsonPrimitive.content)
    }
}
