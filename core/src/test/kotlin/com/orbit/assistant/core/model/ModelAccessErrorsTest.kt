package com.orbit.assistant.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelAccessErrorsTest {
    private fun notAvailable(status: Int, body: String) = ModelAccessErrors.of(status, body, "m") as ModelError.ModelNotAvailable

    /** \u5404\u5bb6\u300c\u8fd9\u4e2a\u8d26\u53f7\u7528\u4e0d\u4e86\u8fd9\u4e2a\u6a21\u578b\u300d\u7684\u8bf4\u6cd5:\u8ba4\u6210 ModelNotAvailable,\u5e26\u4e0a\u670d\u52a1\u7aef\u7684\u539f\u8bdd\u3002 */
    @Test fun accountCannotUseTheModel() {
        val notActivated = """{"code":"InvalidParameter","message":"The product is not activated, please confirm that you have activated products and try again after activation.","request_id":"x"}"""
        val e = notAvailable(400, notActivated)
        assertEquals("m", e.model)
        assertTrue(e.detail, e.detail.startsWith("The product is not activated"))
        assertEquals("Model access denied.", notAvailable(403, """{"error":{"code":"Model.AccessDenied","message":"Model access denied."}}""").detail)
        notAvailable(403, """{"error":{"message":"You are not authorized to access this model","type":"permission_error"}}""")
        notAvailable(403, """{"error":{"message":"Project does not have access to model gpt-x","code":"model_not_found"}}""")
        notAvailable(400, """{"error":{"code":"1220","message":"\u60a8\u5f53\u524d\u4f7f\u7528\u8be5 API \u7684\u6743\u9650\u672a\u5f00\u901a"}}""")
        notAvailable(403, """{"error":{"message":"\u65e0\u6743\u9650\u8bbf\u95ee\u8be5\u6a21\u578b"}}""")
        // 404 \u4e5f\u53ef\u80fd\u8fd9\u6837\u8bf4
        notAvailable(404, """{"error":{"message":"Model not activated for this account"}}""")
        assertEquals("plain text not activated", notAvailable(400, "plain text not activated").detail)
        val cfError = """{"errors":[{"message":"AiError: Model @cf/zai-org/glm-5.3 is not available on the Workers Free plan: Upgrade to access this model","code":5035}],"success":false}"""
        val cfE = notAvailable(403, cfError)
        assertEquals("m", cfE.model)
        assertTrue(cfE.detail.contains("not available on the Workers Free plan"))
    }

    @Test fun modelDoesNotSupportTools() {
        assertTrue(ModelAccessErrors.of(400, """{"error":{"message":"registry.ollama.ai/library/gemma:2b does not support tools"}}""", "gemma") is ModelError.ToolsUnsupported)
        assertTrue(ModelAccessErrors.of(400, """{"error":{"message":"Function calling is not supported for this model"}}""", "x") is ModelError.ToolsUnsupported)
    }

    /** 400 / 403 \u91cc\u8bf4\u6ca1\u6709\u8fd9\u4e2a\u6a21\u578b\u7684:\u8ba4\u6210\u627e\u4e0d\u5230\u6a21\u578b,\u5e26\u4e0a\u539f\u8bdd;404 \u6ca1\u8bf4\u522b\u7684\u7531\u8c03\u7528\u65b9\u7167\u65e7\u5904\u7406\u3002 */
    @Test fun modelNotFoundInsideOtherStatuses() {
        val nf = ModelAccessErrors.of(400, """{"error":{"message":"Model Not Exist","type":"invalid_request_error"}}""", "m") as ModelError.ModelNotFound
        assertEquals("m", nf.model)
        assertEquals("Model Not Exist", nf.detail)
        assertTrue(ModelAccessErrors.of(400, """{"error":{"code":"model_not_found"}}""", "m") is ModelError.ModelNotFound)
        assertNull(ModelAccessErrors.of(404, """{"error":{"code":"model_not_found","message":"The model `x` does not exist or you do not have access to it."}}""", "m"))
    }

    /** \u627e\u4e0d\u5230\u6a21\u578b\u65f6\u53ea\u8981 JSON \u91cc\u7684\u539f\u8bdd:\u5730\u5740\u4e0d\u5bf9\u65f6\u53cd\u5411\u4ee3\u7406\u56de\u7684 HTML \u9875\u3001\u7a7a\u5185\u5bb9\u4e0d\u5f53\u539f\u8bdd\u3002 */
    @Test fun jsonDetailTakesOnlyWhatJsonSays() {
        assertEquals("none of group/rpa's models is ready", ModelAccessErrors.jsonDetail("""{"error":{"type":"not_found_error","message":"none of group/rpa's models is ready"}}"""))
        assertEquals("no route", ModelAccessErrors.jsonDetail("""{"error":"no route"}"""))
        assertEquals("Not Found", ModelAccessErrors.jsonDetail("""{"detail":"Not Found"}"""))
        assertEquals("models/x not found", ModelAccessErrors.jsonDetail("""[{"error":{"code":404,"message":"models/x not found"}}]"""))
        assertEquals("", ModelAccessErrors.jsonDetail("<html><head><title>404 Not Found</title></head></html>"))
        assertEquals("", ModelAccessErrors.jsonDetail(""))
        assertEquals("<html><head><title>404 Not Found</title></head></html>", ModelAccessErrors.detail("<html><head><title>404 Not Found</title></head></html>"))
    }

    /** \u539f\u8bdd\u53bb\u6389\u9996\u5c3e\u7a7a\u767d;\u592a\u957f\u7684\u622a\u77ed,\u672b\u5c3e\u52a0\u300c…\u300d\u3002 */
    @Test fun longDetailIsClippedWithAnEllipsis() {
        assertEquals("short", ModelAccessErrors.jsonDetail("""{"error":{"message":"  short \n"}}"""))
        val long = "models/x is not found. " + "y".repeat(200)
        val clipped = ModelAccessErrors.jsonDetail("""{"error":{"message":"$long"}}""")
        assertEquals(161, clipped.length)
        assertTrue(clipped, clipped.startsWith("models/x is not found. yyy") && clipped.endsWith("y…"))
        assertEquals(clipped, ModelAccessErrors.detail("""{"error":{"message":"$long"}}"""))
    }

    /** 429 \u91cc\u8bf4\u8fd9\u4e2a\u8d26\u53f7\u5728\u8fd9\u4e2a\u6a21\u578b\u4e0a\u989d\u5ea6\u4e3a\u96f6:\u6362\u6a21\u578b\u624d\u884c,\u8ba4\u6210\u7528\u4e0d\u4e86;\u5176\u4f59 429(\u771f\u9650\u6d41\u3001\u989d\u5ea6\u7528\u5b8c)\u4ea4\u7ed9\u8c03\u7528\u65b9\u3002 */
    @Test fun quotaZeroForThisModelIsNotAvailable() {
        val freeTierZero = """{"error":{"code":429,"message":"You exceeded your current quota, please check your plan and billing details. """ +
            """* Quota exceeded for metric: generativelanguage.googleapis.com/generate_content_free_tier_requests, limit: 0, model: gemini-x-pro",""" +
            """"status":"RESOURCE_EXHAUSTED","details":[{"@type":"type.googleapis.com/google.rpc.QuotaFailure","violations":[{"quotaMetric":"generate_content_free_tier_requests"}]}]}}"""
        val e = notAvailable(429, freeTierZero)
        assertTrue(e.detail, e.detail.startsWith("You exceeded your current quota"))
        notAvailable(429, """{"error":{"code":429,"message":"Quota exceeded","status":"RESOURCE_EXHAUSTED","details":[{"violations":[{"quotaValue":"0"}]}]}}""")
        notAvailable(429, """{"error":{"code":429,"message":"This model doesn't have a free quota tier. Please enable billing.","status":"RESOURCE_EXHAUSTED"}}""")
        // OpenAI \u517c\u5bb9\u7684\u5165\u53e3\u56de\u7684\u662f\u6570\u7ec4
        val inArray = notAvailable(429, """[{"error":{"code":429,"message":"Quota exceeded for metric: free_tier_input_token_count, limit: 0","status":"RESOURCE_EXHAUSTED"}}]""")
        assertEquals("Quota exceeded for metric: free_tier_input_token_count, limit: 0", inArray.detail)
        assertNull(ModelAccessErrors.of(429, """{"error":{"code":429,"message":"Quota exceeded for metric: requests_per_minute, limit: 10. Please retry in 7s.","status":"RESOURCE_EXHAUSTED"}}""", "m"))
        assertNull(ModelAccessErrors.of(429, """{"error":{"code":429,"message":"Resource has been exhausted (e.g. check quota).","status":"RESOURCE_EXHAUSTED"}}""", "m"))
        assertNull(ModelAccessErrors.of(429, """{"error":{"code":429,"message":"limit: 0.5 rps","status":"RESOURCE_EXHAUSTED"}}""", "m"))
        assertNull(ModelAccessErrors.of(429, "", "m"))
    }

    /** \u6a21\u578b\u4e0b\u7ebf\u4e86:404 / 400 \u91cc\u8bf4 no longer available\u3001retired\u3001model … deprecated \u7684\u8ba4\u6210\u7528\u4e0d\u4e86,\u5e26\u539f\u8bdd;Gemini \u7684 not found for API version \u8ba4\u6210\u627e\u4e0d\u5230\u3002 */
    @Test fun retiredModels() {
        assertEquals(
            "Gemini 1.5 Flash is no longer available. Please switch to a newer model.",
            notAvailable(404, """{"error":{"code":404,"message":"Gemini 1.5 Flash is no longer available. Please switch to a newer model.","status":"NOT_FOUND"}}""").detail,
        )
        notAvailable(400, """{"error":{"message":"The model gemini-1.0-pro has been retired."}}""")
        notAvailable(400, """{"error":{"message":"models/gemini-1.5-pro-001 is deprecated and no longer served"}}""")
        notAvailable(400, """{"error":{"message":"This model is deprecated."}}""")
        notAvailable(400, """{"error":{"message":"\u8be5\u6a21\u578b\u5df2\u4e0b\u7ebf"}}""")
        assertTrue(
            ModelAccessErrors.of(400, """{"error":{"code":400,"message":"models/gemini-x is not found for API version v1beta, or is not supported for generateContent.","status":"INVALID_ARGUMENT"}}""", "m")
                is ModelError.ModelNotFound,
        )
        // \u53ea\u8bf4\u67d0\u4e2a\u53c2\u6570\u5f03\u7528\u4e86\u7684\u4e0d\u8ba4
        assertNull(ModelAccessErrors.of(400, """{"error":{"message":"The parameter `max_tokens` is deprecated, use `max_completion_tokens`."}}""", "m"))
    }

    /** 400 \u91cc\u8bf4\u8fd9\u4e2a\u6a21\u578b\u4e0d\u80fd\u8d70\u5f53\u524d\u8fd9\u4e2a\u63a5\u53e3(\u670d\u52a1\u5546\u8981\u6c42\u53e6\u4e00\u5957\u5f62\u72b6):\u7b97\u8fd9\u4e2a\u6a21\u578b\u7528\u4e0d\u4e86\u3001\u63a5\u7740\u8bd5\u4e0b\u4e00\u4e2a,\u5e26\u4e0a\u670d\u52a1\u7aef\u7684\u539f\u8bdd\u3002 */
    @Test fun modelCannotGoThroughThisEndpoint() {
        val shape = """{"error":{"message":"Model claude-sonnet-5-5 must be called via /provider/v1/messages (Anthropic Messages shape).","type":"invalid_request_error","param":"model","code":"unsupported_model"}}"""
        val e = notAvailable(400, shape)
        assertEquals("m", e.model)
        assertTrue(e.detail, e.detail.startsWith("Model claude-sonnet-5-5 must be called via /provider/v1/messages"))
        // \u53ea\u8bf4\u9519\u8bef\u4ee3\u7801\u7684
        notAvailable(400, """{"error":{"type":"invalid_request_error","param":"model","code":"unsupported_model"}}""")
        notAvailable(400, """{"error":{"message":"This model is only supported in v1/responses and not in v1/chat/completions.","param":"model"}}""")
        assertTrue(ModelAccessErrors.of(400, """{"error":{"message":"gpt-4o is not supported for this endpoint"}}""", "gpt-4o") is ModelError.ModelNotAvailable)
        // \u8bf7\u6c42\u672c\u8eab\u4e0d\u5bf9\u7684\u4e0d\u8ba4,\u4ea4\u7ed9\u8c03\u7528\u65b9\u6309\u72b6\u6001\u7801\u8bf4
        assertNull(ModelAccessErrors.of(400, """{"error":{"message":"Invalid value for 'temperature': 3"}}""", "m"))
        // \u8bf4\u7684\u662f Key \u4e0d\u80fd\u7528\u8fd9\u4e2a\u63a5\u53e3\u3001\u4e0d\u662f\u6a21\u578b:\u4e0d\u8ba4,403 \u7167\u65e7\u7531\u8c03\u7528\u65b9\u5f53 Key \u7684\u95ee\u9898
        assertNull(ModelAccessErrors.of(403, """{"error":{"message":"Your API key is not supported for this endpoint"}}""", "gpt-x"))
        assertTrue(ModelHttp.openAiError(403, null, """{"error":{"message":"Your API key is not supported for this endpoint"}}""", "gpt-x") is ModelError.Auth)
    }

    /** \u6ca1\u6709\u66f4\u5177\u4f53\u8bf4\u6cd5\u7684 HTTP \u9519\u8bef\u6309\u72b6\u6001\u7801\u5f52\u7c7b(MK-1 \u7b2c 2 \u6279):>= 400 \u5f52 Server,\u5907\u63f4\u94fe\u63a5\u5f97\u4f4f\u3002 */
    @Test fun unmappedHttpErrorsBecomeServer() {
        val e = ModelHttp.openAiError(400, null, "Bad Request", "m")
        assertTrue(e is ModelError.Server)
        assertEquals(400, (e as ModelError.Server).status)
        assertTrue(ModelHttp.geminiError(400, null, "{}", "m") is ModelError.Server)
        // \u66f4\u5177\u4f53\u7684\u8bf4\u6cd5\u4f18\u5148:\u4e0a\u4e0b\u6587\u8d85\u957f\u7167\u65e7\u5148\u8ba4\u51fa\u6765,\u4e0d\u88ab\u72b6\u6001\u7801\u5f52\u7c7b\u76d6\u6389
        assertTrue(ModelHttp.openAiError(400, null, "This model's maximum context length is 8192 tokens", "m") is ModelError.ContextTooLong)
    }

    /** Key\u3001\u989d\u5ea6\u3001\u8bf7\u6c42\u672c\u8eab\u4e0d\u5bf9\u7684\u4e0d\u8ba4;401 \u4e00\u5f8b\u4e0d\u770b\u3002 */
    @Test fun unmappedHttpErrorKeepsProviderDetailForDiagnostics() {
        val e = ModelHttp.openAiError(400, null, """{"error":{"type":"MissingSessionID"}}""", "m")
        assertTrue(e is ModelError.Server)
        assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("MissingSessionID"))
    }

    @Test fun otherErrorsAreLeftToTheAdapter() {
        assertNull(ModelAccessErrors.of(401, """{"error":{"message":"not activated"}}""", "m"))
        assertNull(ModelAccessErrors.of(400, """{"error":{"message":"Invalid parameter: messages"}}""", "m"))
        assertNull(ModelAccessErrors.of(403, """{"error":{"message":"Incorrect API key provided"}}""", "m"))
        assertNull(ModelAccessErrors.of(500, """{"error":{"message":"not activated"}}""", "m"))
        assertNull(ModelAccessErrors.of(400, "context_length_exceeded", "m"))
    }
}
