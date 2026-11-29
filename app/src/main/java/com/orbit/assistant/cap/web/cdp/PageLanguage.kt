package com.orbit.assistant.cap.web.cdp

import com.orbit.assistant.i18n.AppLanguage
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Locale

/**
 * \u7f51\u9875\u6309\u54ea\u79cd\u8bed\u8a00\u8bf7\u6c42\u3002\u7528\u6237\u5728 Orbit \u91cc\u9009\u5b9a\u4e86\u754c\u9762\u8bed\u8a00\u65f6,\u7f51\u9875\u4e5f\u6309\u8fd9\u4e00\u79cd\u8981(Accept-Language \u8bf7\u6c42\u5934,
 * \u5185\u6838\u540c\u65f6\u8ba9 navigator.language(s) \u8ddf\u7740\u5b83);\u8ddf\u968f\u7cfb\u7edf\u65f6\u4e0d\u52a8,\u5185\u6838\u53d1\u7cfb\u7edf\u7ed9\u7684\u90a3\u4e32\u3002
 * \u7ecf `Emulation.setUserAgentOverride` \u7684 acceptLanguage \u8bbe:\u684c\u9762\u7248\u52a0\u5728\u684c\u9762\u8eab\u4efd\u4e0a([withLanguage]),
 * \u624b\u673a\u7248\u8981\u6362\u6210\u4e00\u4efd\u7167\u642c\u9ed8\u8ba4\u624b\u673a\u8eab\u4efd\u3001\u53ea\u591a\u4e86\u8bed\u8a00\u7684\u8986\u76d6([mobileOverride]),UA \u4e0e UA-CH \u90fd\u4e0d\u53d8\u3002
 * JS \u7684 Intl \u683c\u5f0f\u4e0d\u6539(`Emulation.setLocaleOverride` \u662f\u6574\u4e2a\u6e32\u67d3\u8fdb\u7a0b\u4e00\u4efd,\u5404\u6807\u7b7e\u62a2\u7740\u8bbe\u3001\u4e00\u4e2a\u6807\u7b7e\u65ad\u5f00\u5c31\u64a4\u6389),\u4ecd\u6309\u7cfb\u7edf\u3002
 */
object PageLanguage {
    /**
     * \u8bed\u8a00\u6807\u7b7e(\u8865\u5168\u8fc7\u7684,\u5982 en-Latn-US)\u5bf9\u5e94\u7684\u8bed\u8a00\u5217\u8868:\u5e26\u5730\u533a\u7684\u5199\u6210\u300c\u8bed\u8a00-\u5730\u533a,\u8bed\u8a00\u300d,
     * \u6587\u5b57\u4f53\u7cfb\u4e0d\u5199(\u4e0d\u5c11\u7f51\u7ad9\u53ea\u8ba4\u300c\u8bed\u8a00-\u5730\u533a\u300d);\u6ca1\u6709\u5730\u533a\u7684\u53ea\u5199\u8bed\u8a00\u3002\u522b\u7684\u8bed\u8a00\u4e0d\u5f80\u540e\u52a0\u3002
     * \u53ea\u7ed9\u5217\u8868\u3001\u4e0d\u5199 q \u503c:\u5185\u6838\u6309\u8fd9\u4efd\u5217\u8868\u540c\u65f6\u8bbe navigator.languages,\u5e76\u81ea\u5df1\u7ed9\u8bf7\u6c42\u5934\u9010\u9879\u52a0 q \u503c,\u5199\u4e86\u4f1a\u91cd\u590d\u3002
     * \u5b89\u5353\u7684 Locale \u7ed9\u5370\u5c3c\u8bed\u7b49\u51e0\u79cd\u8bed\u8a00\u7684\u662f\u65e7\u4ee3\u7801(in),\u7f51\u7ad9\u8ba4\u7684\u662f\u73b0\u884c\u4ee3\u7801(id),\u5199\u4e4b\u524d\u6362\u8fc7\u6765\u3002
     */
    fun acceptLanguage(tag: String): String {
        val l = Locale.forLanguageTag(tag)
        val lang = AppLanguage.modernCode(l.language.ifEmpty { return tag })
        return if (l.country.isEmpty()) lang else "$lang-${l.country},$lang"
    }

    /** \u7ed9\u4e00\u4efd UA \u8986\u76d6\u52a0\u4e0a\u8bed\u8a00;[acceptLanguage] \u4e3a null(\u8ddf\u968f\u7cfb\u7edf)\u65f6\u539f\u6837\u8fd4\u56de\u3002 */
    fun withLanguage(override: JsonObject, acceptLanguage: String?): JsonObject =
        if (acceptLanguage == null) override else JsonObject(override + ("acceptLanguage" to JsonPrimitive(acceptLanguage)))

    /**
     * \u624b\u673a\u7248\u7684 `Emulation.setUserAgentOverride` \u53c2\u6570\u3002\u8ddf\u968f\u7cfb\u7edf\u65f6\u662f\u7a7a UA,\u5373\u64a4\u9500\u8986\u76d6\u3001\u56de\u5230 WebView \u8bbe\u7f6e\u91cc\u7684\u9ed8\u8ba4\u8eab\u4efd;
     * \u9009\u5b9a\u4e86\u8bed\u8a00\u65f6\u7167\u642c\u9ed8\u8ba4\u8eab\u4efd:[defaultUa] \u662f WebView \u7684\u9ed8\u8ba4 UA,[metadata] \u662f\u6539\u8bbe\u7f6e\u524d\u53d6\u5230\u7684\u9ed8\u8ba4 UA-CH(CDP \u7684\u6837\u5b50)\u3002
     * \u7cfb\u7edf\u53d6\u4e0d\u5230\u9ed8\u8ba4 UA-CH(\u8001\u7684 WebView)\u65f6\u53ea\u5e26 UA,\u8fd9\u65f6\u9875\u9762\u8bfb\u5230\u7684 UA-CH \u53ef\u80fd\u4e0d\u5168\u3002
     */
    fun mobileOverride(defaultUa: String, metadata: JsonObject?, acceptLanguage: String?): JsonObject = buildJsonObject {
        if (acceptLanguage == null || defaultUa.isEmpty()) {
            put("userAgent", "")
            return@buildJsonObject
        }
        put("userAgent", defaultUa)
        put("acceptLanguage", acceptLanguage)
        metadata?.let { put("userAgentMetadata", it) }
    }
}
