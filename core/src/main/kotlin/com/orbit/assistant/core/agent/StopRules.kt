package com.orbit.assistant.core.agent

import com.orbit.assistant.core.net.ProxyFailure
import com.orbit.assistant.core.safety.guard.GuardVerdict
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.tool.Outcome
import kotlinx.serialization.json.JsonPrimitive





internal object StopRules {

    fun afterAction(outcome: Outcome?, stop: GuardVerdict?): TaskState? = when (outcome) {
        is Outcome.Failure -> TaskState.Failed(outcome.message, FailKind.GaveUp)
        else -> stop?.let(::guard)
    }


    fun afterFinalTurn(outcome: Outcome?, maxSteps: Int): TaskState = when (outcome) {
        is Outcome.Failure -> TaskState.Failed(outcome.message, FailKind.GaveUp)
        else -> stepLimit(maxSteps)
    }

    fun stepLimit(maxSteps: Int) = TaskState.Failed("The $maxSteps step limit has been reached; the task was not completed.", FailKind.StepLimit)


    fun closeoutFailed(reason: Closeout, maxSteps: Int): TaskState.Failed = when (reason) {
        Closeout.StepLimit -> stepLimit(maxSteps)
        Closeout.Completed -> TaskState.Failed("The task progress is complete, but the model did not provide a result.", FailKind.Model)
        Closeout.NoNewData -> TaskState.Failed("No new data was read ${NewDataTracker.LIMIT} times in a row; the task has stopped.", FailKind.Guard)
    }


    fun noAnswer() = TaskState.Failed("The model stopped working without giving an answer.", FailKind.Model)


    fun toolCallAsText() = TaskState.Failed("The model's tool call was not recognized by the server, was returned as plain text, and could not be executed.", FailKind.Model)


    fun modelFailed(e: Throwable): TaskState.Failed = when (e) {
        is ModelError.TaskBudgetExceeded -> TaskState.Failed(userReason(e), FailKind.TokenLimit)
        is ModelError.DailyBudgetExceeded -> TaskState.Failed(userReason(e), FailKind.TokenLimit)
        is ModelError.ProactiveBudgetExceeded -> TaskState.Failed(userReason(e), FailKind.TokenLimit)
        is ModelError.RateLimited -> TaskState.Failed(userReason(e), FailKind.Model, FailureCode.ModelRateLimited)
        is ModelError -> TaskState.Failed(userReason(e), FailKind.Model)
        else -> TaskState.Failed("Model call failed: ${e.message ?: e::class.simpleName}", FailKind.Model)
    }

    fun guard(v: GuardVerdict): TaskState.Failed {
        val treeBlind = v.evidence["treeBlind"] == JsonPrimitive(true)
        val why = when (v.code) {
            "repeating_action" -> "The same action was repeated with no effect"
            "no_progress" -> if (treeBlind) "The screen elements cannot be read, and tapping or swiping has no effect; this app may not respond to Orbit's automation"
                else "The screen has not changed after multiple actions"
            "read_loop" -> "The page has not changed, and repeated reads do not reveal the requested content"
            "too_many_failures" -> "Actions failed repeatedly"
            "sandbox_loop" -> "Repeating the same command still fails"
            else -> "An action guard was triggered"
        }
        return TaskState.Failed("Stopped safely (${v.code}): $why.", FailKind.Guard)
    }
}

internal fun userReason(e: ModelError): String = when (e) {
    is ModelError.Auth -> "The model service rejected the request: the API key is invalid or lacks permission. Check in Settings that the API key is correct and that you have access to this model."
    is ModelError.IllegalHeader -> "The API key contains invalid characters. In Settings > Model, paste only the key itself, with no explanatory text, line breaks, or emojis."
    is ModelError.QuotaExceeded -> "The model account quota is exhausted. Check your provider account balance or plan."
    is ModelError.TaskBudgetExceeded -> "The ${e.limit}-token budget for this task has been reached; the task was not completed."
    is ModelError.DailyBudgetExceeded ->
        "Provider \"${e.providerName}\" has reached today's ${e.limit}-token budget; the task was not completed. It will resume automatically after the local date changes."

    is ModelError.ProactiveBudgetExceeded -> "The proactive capability has reached today's budget. It will resume automatically after the local date changes."
    is ModelError.ModelNotFound -> {

        val check = if (e.model.isEmpty()) "Go to Settings > Model and check that the model name and Base URL are correct."
            else "Go to Settings > Model and check the model name (use the full model ID; for Gemini, names look like gemini-flash-latest), or switch to a matching preset."
        when {
            e.detail.isNotEmpty() ->
                (if (e.model.isEmpty()) "" else "When calling model ${e.model}, ") +
                    "The server replied: ${quoted(e.detail)}. The model name may be wrong, or the service may be temporarily unavailable. $check"
            e.model.isEmpty() -> "The model was not found; $check"
            else -> "Model ${e.model} does not exist with this provider. $check"
        }
    }
    is ModelError.ModelNotAvailable ->
        "Model ${e.model.ifEmpty { "the current model" }} is not enabled for this account or you do not have permission to use it. Switch to another model in Settings > Model, or enable it in your provider account."
    is ModelError.ToolsUnsupported ->
        "Model ${e.model.ifEmpty { "the current model" }} does not support tool calls, which Orbit needs to work. Switch to a model that supports tool calls in Settings > Model."
    is ModelError.ContextTooLong -> "The conversation exceeds the model's context length. Use a model with a longer context, or break the task into smaller parts."
    is ModelError.ContentRefused -> "The model refused to process this content. Adjust the task description or switch to another model."
    is ModelError.ReasoningEffortRejected ->
        "The model does not accept the selected reasoning effort. The server replied: ${quoted(e.detail)}. In Settings > Model, set the reasoning effort to Default or a level supported by the server."
    is ModelError.ServiceTierRejected ->
        "OpenAI does not accept the selected response speed." +
            (if (e.detail.isBlank()) "" else "The server replied: ${quoted(e.detail)}. ") +
            "In Settings > Model > Provider, enable this model and set the response speed to Default or another available option."
    is ModelError.RateLimited -> "The model service is rate-limiting requests even after retries. Try again later, or check your account's rate limits."
    is ModelError.Network -> "Could not connect to the model service, even after retries. Check your network and the Base URL."
    is ModelError.Proxy -> when (e.failure) {
        ProxyFailure.Unreachable ->
            "Cannot reach the network proxy, or the proxy did not forward the request, even after retries. Check that the proxy is enabled and that the address and port in Settings > Network Proxy are correct; clear them if you do not need a proxy."
        ProxyFailure.AuthFailed -> "The network proxy rejected the username or password (HTTP 407). Check the username and password in the proxy address under Settings > Network Proxy."
    }
    is ModelError.Server -> {
        val detail = safeServerDetail(e.detail)
        if (detail != null) "The model service returned an error (HTTP ${e.status}: $detail). Please try again later."
        else "The model service returned an error (HTTP ${e.status}). Please try again later."
    }
    is ModelError.StreamCut ->
        "The model's reply was cut off when the upstream connection closed, even after retries. This is usually caused by an unstable network or a short idle timeout on a relay or gateway (easy to hit while the model thinks for a long time). Please try again later."
    is ModelError.BadResponse -> "${e.message}. Check that the Base URL matches the API type."
    is ModelError.ChatGptLimitReached ->
        "ChatGPT quota is exhausted; try again later. Usage can be checked in ChatGPT Settings > Usage (chatgpt.com/settings/usage); the Plus 5-hour quota is shared with other apps that sign in with ChatGPT. You can also switch to another model."
    is ModelError.ChatGptNotEligible ->
        "This account cannot use ChatGPT quota in other apps (requires Plus or Pro, with the region and account settings permitting it). ${if (e.detail.isEmpty()) "" else "The server said: ${quoted(e.detail)}. "}You can switch to another model."
    is ModelError.SignInExpired -> "${e.account} sign-in has expired. Sign in again with ${e.account} under Settings > Model."
    is ModelError.AccountPlanNotAllowed ->
        "Your ${e.account} subscription plan cannot use this endpoint (HTTP 403). ${if (e.detail.isEmpty()) "" else "The server said: ${quoted(e.detail)}. "}You can use an ${e.account} API key instead, or switch to another model in Settings > Model."
    is ModelError.ChainFailed -> {

        val trail = e.entries.joinToString("; ") { (name, err) ->
            "\"$name\"${chainErrorTag(err)}: ${err.message.orEmpty().lineSequence().firstOrNull().orEmpty().take(80)}"
        }
        userReason(e.primary) + " This task tried the entire fallback chain; all failed: $trail."
    }
    is ModelError.GroupUnavailable ->
        "Model group ${e.group} has no available models${if (e.detail.isEmpty()) "" else " (${e.detail})"}. In Settings > Model, check that group members are enabled and have the required capabilities, or try again later."
    is ModelError.GroupExhausted ->
        "All models in group ${e.group} have reached their limits${if (e.detail.isEmpty()) "" else " (${e.detail})"}. Try again later or adjust the group settings."
}


private fun chainErrorTag(e: ModelError): String = when (e) {
    is ModelError.Server -> " HTTP ${e.status}"
    is ModelError.RateLimited -> " HTTP 429"
    is ModelError.Auth -> " " + RetryPolicy.label(e)
    else -> " ${RetryPolicy.label(e)}"
}

private fun safeServerDetail(raw: String?): String? {
    val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (trimmed.startsWith("<!", ignoreCase = true) ||
        trimmed.startsWith("<html", ignoreCase = true) ||
        trimmed.startsWith("<head", ignoreCase = true) ||
        trimmed.startsWith("<body", ignoreCase = true)
    ) return null
    val normalized = trimmed.replace(Regex("""\s+"""), " ")
    val masked = com.orbit.assistant.core.run.record.Redactor.text(normalized).trim()
    return masked.takeIf { it.isNotEmpty() }?.let(::quoted)
}


private fun quoted(detail: String): String =
    when {
        detail.endsWith("..") -> detail
        detail.endsWith(".") || detail.endsWith("\u3002") -> detail.dropLast(1)
        else -> detail
    }
