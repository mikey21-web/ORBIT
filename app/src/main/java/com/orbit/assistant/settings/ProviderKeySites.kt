package com.orbit.assistant.settings

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * \u5404\u5bb6\u5b98\u65b9\u7533\u8bf7 API Key \u7684\u9875\u9762,\u6309 baseUrl \u7684\u4e3b\u673a\u540d\u8ba4:\u9009\u4e86\u9884\u8bbe\u3001\u6216\u81ea\u5b9a\u4e49\u624b\u586b\u4e86\u5b98\u65b9\u5730\u5740,\u90fd\u80fd\u7ed9\u51fa\u76f4\u8fbe\u94fe\u63a5\u3002
 * \u53ea\u6536\u5b98\u65b9\u6587\u6863/\u63a7\u5236\u53f0\u5199\u660e\u7684\u5730\u5740,\u8ddf\u7740 [ProviderPresets] \u7684\u6e05\u5355\u8d70;\u8ba4\u4e0d\u51fa\u7684\u4e3a null,\u754c\u9762\u4e0a\u4e0d\u663e\u793a\u94fe\u63a5\u3002
 */
object ProviderKeySites {
    private val byHost: Map<String, String> = mapOf(
        "api.deepseek.com" to "https://platform.deepseek.com/api_keys",
        "dashscope.aliyuncs.com" to "https://bailian.console.aliyun.com/#/api-key",
        "api.moonshot.cn" to "https://platform.moonshot.cn/console/api-keys",
        "open.bigmodel.cn" to "https://bigmodel.cn/usercenter/proj-mgmt/apikeys",
        "api.siliconflow.cn" to "https://cloud.siliconflow.cn/account/ak",
        "ark.cn-beijing.volces.com" to "https://ark.volcengine.com/region:cn-beijing/openManagement?advancedActiveKey=model",
        "api.minimax.cn" to "https://platform.minimaxi.com/user-center/basic-information/interface-key",
        "api.stepfun.com" to "https://platform.stepfun.com/interface-key",
        "tokenhub.tencentmaas.com" to "https://console.cloud.tencent.com/hunyuan/api-key",
        "qianfan.baidubce.com" to "https://console.bce.baidu.com/qianfan/ais/console/apiKey",
        "openrouter.ai" to "https://openrouter.ai/settings/keys",
        "api.anthropic.com" to "https://console.anthropic.com/settings/keys",
        "generativelanguage.googleapis.com" to "https://aistudio.google.com/app/apikey",
        "api.openai.com" to "https://platform.openai.com/api-keys",
        "api.x.ai" to "https://console.x.ai/",
        "api.mistral.ai" to "https://console.mistral.ai/api-keys",
        "api.groq.com" to "https://console.groq.com/keys",
        "api.cloudflare.com" to "https://dash.cloudflare.com/profile/api-tokens",
    )

    /** [baseUrl] \u7684\u4e3b\u673a\u540d\u5bf9\u5f97\u4e0a\u7684\u5b98\u65b9 Key \u7533\u8bf7\u9875;\u8ba4\u4e0d\u51fa(\u542b\u5730\u5740\u4e0d\u5408\u6cd5)\u4e3a null\u3002 */
    fun forBaseUrl(baseUrl: String): String? = byHost[baseUrl.trim().toHttpUrlOrNull()?.host]
}
