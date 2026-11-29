package com.orbit.assistant.core.agent

import com.orbit.assistant.core.model.ModelError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelErrorReasonTest {
    @Test fun rateLimitHasStableFailureCode() {
        val failure = StopRules.modelFailed(ModelError.RateLimited(null))
        assertEquals(FailKind.Model, failure.kind)
        assertEquals(FailureCode.ModelRateLimited, failure.code)
        assertEquals(null, StopRules.modelFailed(ModelError.Network()).code)
    }

    /** \u627e\u4e0d\u5230\u6a21\u578b:\u77e5\u9053\u6a21\u578b\u540d\u65f6\u8bf4\u6e05\u662f\u54ea\u4e2a\u3001\u53bb\u54ea\u6539\u3001\u6a21\u578b\u540d\u5927\u6982\u957f\u4ec0\u4e48\u6837;\u4e0d\u77e5\u9053\u65f6\u9000\u56de\u4e00\u822c\u7684\u8bf4\u6cd5\u3002 */
    @Test fun modelNotFoundNamesTheModel() {
        assertEquals(
            "Model gemini does not exist with this provider. Go to Settings > Model and check the model name (use the full model ID; for Gemini, names look like gemini-flash-latest), or switch to a matching preset.",
            StopRules.modelFailed(ModelError.ModelNotFound("gemini")).reason,
        )
        assertEquals("The model was not found; Go to Settings > Model and check that the model name and Base URL are correct.", StopRules.modelFailed(ModelError.ModelNotFound()).reason)
        assertEquals("Model \"gemini\" not found", ModelError.ModelNotFound("gemini").message)
    }

    /** 404 \u4e5f\u53ef\u80fd\u662f\u7f51\u5173\u3001\u4e2d\u8f6c\u670d\u52a1\u5728\u8bf4\u522b\u7684:\u6709\u539f\u8bdd\u65f6\u7167\u539f\u8bdd\u8bf4\u3001\u4e0d\u65ad\u5b9a\u6a21\u578b\u4e0d\u5b58\u5728,\u53e5\u672b\u7684\u70b9\u4e0d\u91cd\u590d;\u6ca1\u6709\u539f\u8bdd\u65f6\u548c\u4e0a\u9762\u4e00\u6837\u3002 */
    @Test fun modelNotFoundCarriesWhatTheServerSaid() {
        assertEquals(
            "When calling model group/rpa, The server replied: none of group/rpa's models is ready. The model name may be wrong, or the service may be temporarily unavailable. " +
                "Go to Settings > Model and check the model name (use the full model ID; for Gemini, names look like gemini-flash-latest), or switch to a matching preset.",
            StopRules.modelFailed(ModelError.ModelNotFound("group/rpa", "none of group/rpa's models is ready")).reason,
        )
        assertEquals(
            "The server replied: The model `x` does not exist. The model name may be wrong, or the service may be temporarily unavailable. Go to Settings > Model and check that the model name and Base URL are correct.",
            StopRules.modelFailed(ModelError.ModelNotFound("", "The model `x` does not exist.")).reason,
        )
        val said = StopRules.modelFailed(ModelError.ModelNotFound("m", "gone")).reason
        assertFalse(said.contains("does not exist"))
    }

    /** \u5f15\u5728\u53e5\u4e2d\u7684\u670d\u52a1\u7aef\u539f\u8bdd,\u4e09\u79cd\u5e26\u539f\u8bdd\u7684\u5931\u8d25\u90fd\u53ea\u53bb\u6389\u672b\u5c3e\u4e00\u4e2a\u53e5\u53f7;\u622a\u77ed\u7684\u7701\u7565\u53f7\u4e0d\u52a8\u3002 */
    @Test fun quotedServerTextDropsOneTrailingPeriod() {
        fun reasons(detail: String) = listOf(
            StopRules.modelFailed(ModelError.ModelNotFound("m", detail)).reason,
            StopRules.modelFailed(ModelError.ChatGptNotEligible(detail)).reason,
            StopRules.modelFailed(ModelError.AccountPlanNotAllowed("ChatGPT", detail)).reason,
        )
        reasons("Not allowed.").forEach { assertTrue(it, it.contains("Not allowed.") && !it.contains("Not allowed..")) }
        reasons("\u4e0d\u5141\u8bb8\u3002").forEach { assertTrue(it, it.contains("\u4e0d\u5141\u8bb8.") && !it.contains("\u4e0d\u5141\u8bb8\u3002")) }
        reasons("Not allowed").forEach { assertTrue(it, it.contains("Not allowed.")) }
        reasons("Too long…").forEach { assertTrue(it, it.contains("Too long….")) }
        reasons("Wait...").forEach { assertTrue(it, it.contains("Wait....")) }
    }

    /** \u8fd9\u4e2a\u8d26\u53f7\u7528\u4e0d\u4e86\u7684\u6a21\u578b\u3001\u4e0d\u652f\u6301\u5de5\u5177\u7684\u6a21\u578b:\u8bf4\u6e05\u662f\u54ea\u4e2a\u3001\u53bb\u54ea\u6362,\u6216\u5230\u670d\u52a1\u5546\u540e\u53f0\u5f00\u901a\u3002 */
    @Test fun modelNotAvailableNamesTheModel() {
        assertEquals(
            "Model qwen-max is not enabled for this account or you do not have permission to use it. Switch to another model in Settings > Model, or enable it in your provider account.",
            StopRules.modelFailed(ModelError.ModelNotAvailable("qwen-max", "not activated")).reason,
        )
        assertEquals(
            "Model gemma does not support tool calls, which Orbit needs to work. Switch to a model that supports tool calls in Settings > Model.",
            StopRules.modelFailed(ModelError.ToolsUnsupported("gemma")).reason,
        )
    }

    /** \u601d\u8003\u5f3a\u5ea6\u88ab\u670d\u52a1\u7aef\u62d2\u7edd\u65f6\u4fdd\u7559\u53c2\u6570\u9519\u8bef\u5e76\u6307\u5411\u6863\u4f4d\u8bbe\u7f6e,\u4e0d\u518d\u8bef\u62a5 Base URL \u6216\u63a5\u53e3\u7c7b\u578b\u3002 */
    @Test fun rejectedReasoningEffortPointsToTheActualSetting() {
        val detail = "Invalid value: 'ultra'. Supported values are: 'none', 'minimal', 'low', 'medium', 'high', 'xhigh', and 'max'."
        val reason = StopRules.modelFailed(ModelError.ReasoningEffortRejected(detail)).reason
        assertTrue(reason.contains(detail.dropLast(1)))
        assertTrue(reason.contains("reasoning effort to Default"))
        assertFalse(reason.contains("Base URL"))
        assertFalse(reason.contains("API type"))
    }

    /** \u6574\u6761\u94fe\u5931\u8d25:\u4e3b\u6d88\u606f\u662f\u4e3b\u6a21\u578b\u7684\u9519\u8bef,\u540e\u9762\u9644\u6bcf\u4e2a\u6a21\u578b\u7684\u72b6\u6001\u7801\u4e0e\u4e00\u884c\u6458\u8981(MK-1 \u7b2c 2 \u6279)\u3002 */
    @Test fun chainFailedLeadsWithPrimaryAndListsTrail() {
        val primary = ModelError.RateLimited(null)
        val e = ModelError.ChainFailed(primary, listOf("inferx-main" to primary, "gemini-backup" to ModelError.Server(400)))
        val reason = StopRules.modelFailed(e).reason
        assertTrue(reason.startsWith(userReason(primary)))
        assertTrue(reason.contains("\"inferx-main\" HTTP 429"))
        assertTrue(reason.contains("\"gemini-backup\" HTTP 400"))
    }

    /** \u65ad\u6d41\u6709\u81ea\u5df1\u7684\u8bf4\u6cd5\u3001\u4e0d\u63d0 Base URL;\u771f\u7684\u89e3\u6790\u4e0d\u4e86(\u683c\u5f0f\u5bf9\u4e0d\u4e0a)\u624d\u63d0\u793a\u68c0\u67e5 Base URL \u548c\u63a5\u53e3\u7c7b\u578b\u3002 */
    @Test fun serverErrorIncludesQuotedDetailWhenPresentAndOmitsWhenBlank() {
        val withDetail = userReason(ModelError.Server(400, "Invalid schema: Pointer '/\$defs/Filter' does not exist."))
        assertTrue(withDetail.contains("HTTP 400: Invalid schema: Pointer '/\$defs/Filter' does not exist"))
        assertFalse(withDetail.contains("does not exist.)"))

        assertEquals("The model service returned an error (HTTP 500). Please try again later.", userReason(ModelError.Server(500, null)))
        assertEquals("The model service returned an error (HTTP 502). Please try again later.", userReason(ModelError.Server(502, "   ")))
        assertEquals("The model service returned an error (HTTP 502). Please try again later.", userReason(ModelError.Server(502, "<html><body>502 Bad Gateway</body></html>")))

        val redacted = userReason(ModelError.Server(400, "Invalid key sk-1234567890abcdef123456 or Bearer secretToken123456"))
        assertFalse(redacted.contains("sk-1234567890abcdef123456"))
        assertFalse(redacted.contains("secretToken123456"))
        assertTrue(redacted.contains("***"))
    }

    @Test fun streamCutIsNotBlamedOnConfiguration() {
        val cut = StopRules.modelFailed(ModelError.StreamCut()).reason
        assertTrue(cut.contains("The model's reply was cut off when the upstream connection closed"))
        assertTrue(cut.contains("even after retries"))
        assertFalse(cut.contains("Base URL"))
        assertFalse(cut.contains("API type"))
        assertTrue(StopRules.modelFailed(ModelError.BadResponse("invalid JSON")).reason.contains("Check that the Base URL matches the API type."))
    }
}
