package com.orbit.assistant.core.model

import com.orbit.assistant.core.net.ProxyFailure

sealed class ModelError(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class Auth : ModelError("API Key \u65E0\u6548\u6216\u6CA1\u6709\u6743\u9650")
    
    class IllegalHeader(val header: String) : ModelError("The request headers contain invalid characters")
    class QuotaExceeded : ModelError("Quota exceeded")
    
    class TaskBudgetExceeded(val limit: Long, val used: Long) : ModelError("The token budget for this task has been used up")
    
    class DailyBudgetExceeded(
        val providerName: String, val limit: Long, val used: Long, val providerId: String? = null,
    ) : ModelError("The provider's token budget for today has been used up")
    
    class ProactiveBudgetExceeded(val limit: Long, val used: Long, val byCalls: Boolean = false) : ModelError("The proactive budget for today has been used up")
    class RateLimited(val retryAfterMs: Long?) : ModelError("\u8BF7\u6C42\u592A\u9891\u7E41,\u8BF7\u7A0D\u540E\u518D\u8BD5")
    class ContextTooLong : ModelError("The conversation is longer than the model's context window")
    
    class ModelNotFound(val model: String = "", val detail: String = "") :
        ModelError(if (model.isEmpty()) "Model not found" else "Model \"$model\" not found")
    
    class ModelNotAvailable(val model: String = "", val detail: String = "") :
        ModelError(if (model.isEmpty()) "This account cannot use this model (not enabled or no access)" else "This account cannot use model \"$model\" (not enabled or no access)")
    
    class ToolsUnsupported(val model: String = "") :
        ModelError(if (model.isEmpty()) "This model does not support tool calls" else "Model \"$model\" does not support tool calls")
    class Network(cause: Throwable? = null) : ModelError("Network connection failed", cause)
    
    class Proxy(val failure: ProxyFailure, cause: Throwable? = null) : ModelError(
        when (failure) {
            ProxyFailure.Unreachable -> "Cannot connect to the network proxy"
            ProxyFailure.AuthFailed -> "The network proxy rejected the account or password"
        },
        cause,
    )
    
    class StreamCut : ModelError("The connection was closed before the response finished")
    
    class Server(val status: Int, val detail: String? = null) : ModelError(
        "Model service error (HTTP $status)" + (detail?.takeIf { it.isNotBlank() }?.let { ":" + it.take(200) } ?: ""),
    )
    class ContentRefused : ModelError("The model refused to process this content")
    
    class ReasoningEffortRejected(val detail: String) : ModelError("The model does not accept the selected reasoning effort")
    class ServiceTierRejected(val detail: String) : ModelError("OpenAI does not accept the selected response speed")
    
    class ChatGptLimitReached : ModelError("The ChatGPT quota has been used up")
    
    class ChatGptNotEligible(val detail: String = "") :
        ModelError(if (detail.isEmpty()) "This account cannot use the ChatGPT quota in other apps" else "This account cannot use the ChatGPT quota in other apps: $detail")
    
    class SignInExpired(val account: String = "ChatGPT") : ModelError("The session has expired; please sign in again")
    
    class AccountPlanNotAllowed(val account: String, val detail: String = "") :
        ModelError("Your ${account} subscription tier cannot use this endpoint")
    class BadResponse(detail: String = "", cause: Throwable? = null) :
        ModelError(if (detail.isEmpty()) "The model returned content that could not be parsed" else "The model returned content that could not be parsed: $detail", cause)
    
    class ChainFailed(val primary: ModelError, val entries: List<Pair<String, ModelError>>) :
        ModelError(primary.message.orEmpty())

    
    class GroupUnavailable(val group: String = "", val detail: String = "") :
        ModelError(if (detail.isEmpty()) "No models are available in group \"$group\"" else "No models are available in group \"$group\": $detail")

    
    class GroupExhausted(val group: String = "", val detail: String = "") :
        ModelError(if (detail.isEmpty()) "All models in group \"$group\" have reached their limits" else "All models in group \"$group\" have reached their limits: $detail")
}


object ModelErrors {
    fun transient(e: Throwable): Boolean = when (e) {
        is ModelError.RateLimited, is ModelError.Network, is ModelError.StreamCut -> true
        is ModelError.Server -> e.status in 500..599
        is ModelError.Proxy -> e.failure == ProxyFailure.Unreachable
        else -> false
    }
}
