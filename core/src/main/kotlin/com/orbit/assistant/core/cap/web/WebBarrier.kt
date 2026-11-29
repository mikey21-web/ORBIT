package com.orbit.assistant.core.cap.web

import com.orbit.assistant.core.screen.uistate.ScreenCheck
import com.orbit.assistant.core.screen.uistate.ScreenDiagnosis
import com.orbit.assistant.core.screen.uistate.ScreenFacts
import com.orbit.assistant.core.screen.uistate.ScreenState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URI


data class WebFacts(val base: ScreenFacts, val httpStatus: Int?, val frameUrls: List<String>, val host: String?)


object WebBarrier {
    private val RISK_STATUS = setOf(403, 429, 503)
    private val RISK_WORDS = listOf("\u8BBF\u95EE\u53D7\u9650", "\u9891\u7E41", "\u5F02\u5E38", "blocked", "too many requests")

    
    private val CAPTCHA_HOSTS = listOf(
        "recaptcha.net", "hcaptcha.com", "challenges.cloudflare.com", "geetest.com", "arkoselabs.com", "funcaptcha.com",
    )
    
    private val CAPTCHA_PATHS = listOf("google.com" to "/recaptcha", "gstatic.com" to "/recaptcha")
    private val CAPTCHA_HOST_WORDS = listOf("captcha")

    
    private val INTERSTITIAL_WORDS = listOf(
        "\u8BBF\u95EE\u5F02\u5E38", "\u5F02\u5E38\u8BBF\u95EE", "\u8BBF\u95EE\u884C\u4E3A\u5F02\u5E38", "\u8BBF\u95EE\u5B58\u5728\u5F02\u5E38", "\u73AF\u5883\u5F02\u5E38", "\u73AF\u5883\u5B58\u5728\u5F02\u5E38", "\u5B58\u5728\u5B89\u5168\u98CE\u9669", "\u5F53\u524D\u8BBF\u95EE\u5B58\u5728\u98CE\u9669",
        "\u64CD\u4F5C\u9891\u7E41", "\u64CD\u4F5C\u8FC7\u4E8E\u9891\u7E41", "\u8BBF\u95EE\u8FC7\u4E8E\u9891\u7E41", "\u8BF7\u6C42\u8FC7\u4E8E\u9891\u7E41", "\u8BBF\u95EE\u9891\u7E41",
        "unusualtraffic", "unusualactivity", "suspiciousactivity", "automatedqueries", "automatedrequests", "checkingyourbrowser",
        "accesstemporarilyrestricted", "requestwasblocked", "requesthasbeenblocked",
    )
    
    private val INTERSTITIAL_TITLES = listOf("\u5B89\u5168\u63D0\u793A", "\u5B89\u5168\u68C0\u67E5", "\u5B89\u5168\u8B66\u544A", "securitycheck", "securitynotice", "securityverification")
    private val INTERSTITIAL_CUES = listOf("\u5F02\u5E38", "\u9A8C\u8BC1", "\u9891\u7E41", "\u98CE\u9669", "unusual", "verify", "suspicious", "robot", "automated")
    
    private const val INTERSTITIAL_MAX_CHARS = 800
    private const val INTERSTITIAL_MAX_TEXTS = 40

    
    private val API_RISK_WORDS = INTERSTITIAL_WORDS + listOf(
        "\u73AF\u5883\u5B58\u5728\u98CE\u9669", "\u8D26\u53F7\u5B58\u5728\u98CE\u9669", "\u8BF7\u6C42\u5F02\u5E38", "\u8BBF\u95EE\u53D7\u9650", "abnormal", "riskcontrol", "toomanyrequests", "ratelimit",
    )
    
    private val API_MESSAGE_KEYS = setOf("message", "msg", "errmsg", "errormsg", "error_msg", "errormessage", "error", "tip", "tips", "toast", "reason")
    private const val API_MESSAGE_MAX = 200

    
    private val UNSUPPORTED_WORDS = listOf(
        "\u8BF7\u5728\u6D4F\u89C8\u5668\u4E2D\u6253\u5F00", "\u5F53\u524D\u6D4F\u89C8\u5668\u4E0D\u652F\u6301", "\u4E0D\u652F\u6301\u6B64\u6D4F\u89C8\u5668", "\u8BF7\u4E0B\u8F7Dapp\u7EE7\u7EED", "browserisnotsupported", "browsernotsupported",
    )

    fun classify(f: WebFacts): ScreenCheck {
        
        val base = ScreenDiagnosis.classify(f.base)
        if (base.state == ScreenState.NEEDS_HUMAN) return base
        val text = f.base.texts.joinToString("\n").lowercase()
        val compact = text.filterNot(Char::isWhitespace)
        val app = f.base.currentApp ?: f.host
        if (f.httpStatus in RISK_STATUS) {
            RISK_WORDS.firstOrNull { it in text }?.let {
                return ScreenCheck(ScreenState.NEEDS_HUMAN, app, true, "access_blocked", "HTTP ${f.httpStatus} with text: $it")
            }
        }
        f.frameUrls.firstOrNull { captchaFrame(it, f.host) }?.let {
            return ScreenCheck(ScreenState.NEEDS_HUMAN, app, true, "captcha", "verification frame from ${WebUrlPolicy.host(it)}")
        }
        interstitial(f.base.texts, compact)?.let {
            return ScreenCheck(ScreenState.NEEDS_HUMAN, app, true, "access_blocked", "risk-control page: \"$it\"")
        }
        UNSUPPORTED_WORDS.firstOrNull { it in compact }?.let {
            return ScreenCheck(ScreenState.NORMAL, app, false, ScreenDiagnosis.UNSUPPORTED_BROWSER,
                "the site refuses this embedded browser (\"$it\"): switch route to the app if it is installed, or end_not_done")
        }
        return base
    }

    
    private fun interstitial(texts: List<String>, compact: String): String? {
        if (texts.size > INTERSTITIAL_MAX_TEXTS || compact.length > INTERSTITIAL_MAX_CHARS) return null
        INTERSTITIAL_WORDS.firstOrNull { it in compact }?.let { return it }
        val title = INTERSTITIAL_TITLES.firstOrNull { it in compact } ?: return null
        return INTERSTITIAL_CUES.firstOrNull { it in compact }?.let { "$title … $it" }
    }

    
    fun apiRisk(body: String?): String? {
        val text = body?.trim()?.takeIf { it.startsWith("{") } ?: return null
        val o = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        for ((k, v) in o) {
            if (k.lowercase() !in API_MESSAGE_KEYS) continue
            val s = (v as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
            val compact = s.lowercase().filterNot(Char::isWhitespace)
            if (compact.length > API_MESSAGE_MAX) continue
            if (API_RISK_WORDS.any { it in compact }) return s.trim().take(API_MESSAGE_MAX)
        }
        return null
    }

    
    private fun captchaFrame(url: String, pageHost: String?): Boolean {
        val h = WebUrlPolicy.host(url) ?: return false
        if (pageHost != null && h == pageHost.lowercase().removePrefix("www.")) return false
        fun under(d: String) = h == d || h.endsWith(".$d")
        val path = runCatching { URI(url.trim()).rawPath }.getOrNull().orEmpty()
        return CAPTCHA_HOSTS.any(::under) || CAPTCHA_PATHS.any { (d, p) -> under(d) && path.startsWith(p) } ||
            CAPTCHA_HOST_WORDS.any { it in h }
    }
}
