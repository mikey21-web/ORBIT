package com.orbit.assistant.settings

import com.orbit.assistant.core.model.chatgpt.ChatGptAuth
import com.orbit.assistant.core.model.chatgpt.ChatGptSession
import com.orbit.assistant.core.model.chatgpt.ChatGptTokens
import com.orbit.assistant.core.model.oauth.AccountSession
import com.orbit.assistant.core.model.oauth.AccountTokens
import com.orbit.assistant.core.model.oauth.OauthTokenResult
import com.orbit.assistant.core.model.oauth.OpenRouterAuth
import com.orbit.assistant.core.model.oauth.XaiAuth
import com.orbit.assistant.core.model.ListedModel
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import com.orbit.assistant.settings.ProviderStore.Companion.CHATGPT_NAME
import com.orbit.assistant.settings.ProviderStore.Companion.XAI_NAME
import com.orbit.assistant.settings.ProviderStore.Companion.OPENROUTER_NAME
import com.orbit.assistant.settings.ProviderStore.Companion.OPENROUTER_SIGN_IN
import com.orbit.assistant.settings.ProviderStore.Companion.XAI_ACCOUNT
import com.orbit.assistant.settings.ProviderStore.Companion.get

// \u670d\u52a1\u5546\u5b58\u50a8:ChatGPT\u3001xAI\u3001OpenRouter \u8d26\u53f7\u767b\u5f55\u4e0e\u4ee4\u724c\u5237\u65b0
/** ChatGPT \u670d\u52a1\u5546\u7684\u767b\u5f55(\u548c API Key \u5b58\u5728\u540c\u4e00\u5904\u3001\u540c\u6837\u52a0\u5bc6);\u6ca1\u6709\u6216\u89e3\u4e0d\u5f00\u4e3a null\u3002 */
fun ProviderStore.chatGptSession(providerId: String): ChatGptSession? = ChatGptSession.fromJson(providerKey(providerId))

/** \u5df2\u8fde\u63a5\u7684 ChatGPT \u670d\u52a1\u5546(\u53ea\u6709\u4e00\u5bb6)\u3002 */
fun ProviderStore.chatGptProvider(): Provider? = _providers.value.firstOrNull { it.kind == ProviderConfig.Kind.ChatGpt }

/** \u767b\u5f55\u6210\u529f:\u5b58\u4e0b\u767b\u5f55\u548c\u5217\u51fa\u7684\u6a21\u578b;\u5df2\u6709 ChatGPT \u670d\u52a1\u5546\u5c31\u66f4\u65b0\u90a3\u4e00\u5bb6\u3002 */
fun ProviderStore.connectChatGpt(session: ChatGptSession, models: List<ListedModel>): Provider = synchronized(this) {
    connect(CHATGPT_NAME, ProviderConfig.Kind.ChatGpt, ChatGptAuth.API_BASE, session.toJson(), models) }

/**
 * \u9000\u51fa\u767b\u5f55:\u5148\u5728\u670d\u52a1\u7aef\u6ce8\u9500\u5237\u65b0\u4ee4\u724c(\u786e\u8ba4\u4e0d\u4e86\u4e5f\u7167\u6837\u6e05),\u518d\u6e05\u6389\u672c\u673a\u7684\u4ee4\u724c;\u6ce8\u518c(client_id)\u548c\u8d26\u53f7\u7559\u7740,\u518d\u767b\u5f55\u65f6\u6cbf\u7528\u3002
 * \u8fd4\u56de\u670d\u52a1\u7aef\u662f\u5426\u786e\u8ba4\u4e86\u6ce8\u9500\u3002\u670d\u52a1\u5546\u548c\u5b83\u7684\u6a21\u578b\u3001\u7528\u9014\u90fd\u4e0d\u52a8\u3002
 */
suspend fun ProviderStore.signOutChatGpt(providerId: String): Boolean {
    val s = chatGptSession(providerId) ?: return true
    val revoked = s.refreshToken.isEmpty() || chatGptAuth.revoke(s.clientId, s.refreshToken)
    saveChatGptSession(providerId, s.signedOut())
    return revoked
}

/**
 * \u8fd9\u53f0\u8bbe\u5907\u5728 ChatGPT \u90a3\u8fb9\u7684\u672c\u673a\u6807\u8bc6\u548c\u6ce8\u518c\u5230\u7684 client_id\u3002\u6807\u8bc6\u7b2c\u4e00\u6b21\u7528\u65f6\u751f\u6210,\u4e4b\u540e\u4e00\u76f4\u4e0d\u53d8;client_id \u6ce8\u518c\u540e\u8bb0\u4e0b,
 * \u9000\u51fa\u767b\u5f55\u540e\u7559\u7740(\u518d\u767b\u5f55\u6cbf\u7528,\u4e0d\u91cd\u590d\u6ce8\u518c),\u5220\u6389 ChatGPT \u670d\u52a1\u5546\u65f6\u5fd8\u6389\u3002\u4e24\u8005\u90fd\u4e0d\u662f\u5bc6\u94a5,\u660e\u6587\u5b58\u3002
 */
fun ProviderStore.chatGptRegistration(): Pair<String, String?> {
    return synchronized(this) {
        val saved = runCatching { json.parseToJsonElement(chatGptHostFile.readText()).jsonObject }.getOrNull()
        val host = saved?.get("hostId")?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        val client = saved?.get("clientId")?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        if (host != null) return host to client
        val fresh = ChatGptAuth.newHostId()
        writeAtomically(chatGptHostFile, buildJsonObject { put("hostId", fresh) }.toString())
        return fresh to null
    }
}

/** \u8bb0\u4e0b\u6ce8\u518c\u5230\u7684 client_id(\u6362\u4ee4\u724c\u524d\u5c31\u8bb0,\u6362\u5931\u8d25\u4e86\u4e0b\u6b21\u4e5f\u4e0d\u7528\u91cd\u65b0\u6ce8\u518c)\u3002 */
fun ProviderStore.rememberChatGptClient(clientId: String) {
    synchronized(this) {
        val host = chatGptRegistration().first
        writeAtomically(chatGptHostFile, buildJsonObject { put("hostId", host); put("clientId", clientId) }.toString())
    }
}

internal fun ProviderStore.saveChatGptSession(providerId: String, session: ChatGptSession) {
    synchronized(this) {
        if (provider(providerId) != null) setKey(providerId, session.toJson())
    }
}

internal fun ProviderStore.tokensFor(providerId: String): ChatGptTokens = synchronized(chatGptTokens) {
    chatGptTokens.getOrPut(providerId) {
        ChatGptTokens(chatGptAuth, { chatGptSession(providerId) }, { saveChatGptSession(providerId, it) })
    }
}

/** \u8ba2\u9605\u8d26\u53f7\u7684\u767b\u5f55(\u548c API Key \u5b58\u5728\u540c\u4e00\u5904\u3001\u540c\u6837\u52a0\u5bc6);\u6ca1\u6709\u6216\u89e3\u4e0d\u5f00\u4e3a null\u3002 */
fun ProviderStore.accountSession(providerId: String): AccountSession? = AccountSession.fromJson(providerKey(providerId))

fun ProviderStore.xaiProvider(): Provider? = _providers.value.firstOrNull { it.kind == ProviderConfig.Kind.Xai }

/**
 * \u767b\u5f55\u6210\u529f:\u5b58\u4e0b\u767b\u5f55\u548c\u5217\u51fa\u7684\u6a21\u578b\u3002\u540c\u4e00\u5bb6\u8d26\u53f7\u767b\u5f55\u53ea\u6709\u4e00\u4e2a\u670d\u52a1\u5546,\u518d\u767b\u5f55\u5c31\u66f4\u65b0\u5b83\u3002
 */
fun ProviderStore.connectAccount(session: AccountSession, models: List<ListedModel>): Provider {
    return synchronized(this) {
        val (name, kind, base) = when (session.provider) {
            XaiAuth.PROVIDER -> Triple(XAI_NAME, ProviderConfig.Kind.Xai, XaiAuth.API_BASE)
            else -> throw IllegalArgumentException("unknown account provider")
        }
        val existing = _providers.value.firstOrNull { it.kind == kind }
        if (existing == null) return connect(name, kind, base, session.toJson(), models)
        val p = existing.copy(name = name, baseUrl = base, models = models)
        _providers.value = _providers.value.map { if (it.id == p.id) p else it }
        _configs.value = _configs.value.map { if (it.providerId == p.id) it.copy(baseUrl = base, name = name) else it }
        setKey(p.id, session.toJson())
        writeConfig()
        return p
    }
}

/** \u9000\u51fa\u767b\u5f55:\u53ea\u6e05\u8fd9\u53f0\u624b\u673a\u4e0a\u7684\u4ee4\u724c\u3002xAI \u8d26\u53f7\u91cc\u7684\u6388\u6743\u8981\u5230 xAI \u7684\u8bbe\u7f6e\u91cc\u81ea\u5df1\u65ad\u5f00\u3002 */
fun ProviderStore.signOutAccount(providerId: String) {
    synchronized(this) {
        val s = accountSession(providerId) ?: return
        saveAccount(providerId, s.signedOut())
    }
}

internal fun ProviderStore.saveAccount(providerId: String, session: AccountSession) {
    synchronized(this) {
        if (provider(providerId) == null) return
        setKey(providerId, session.toJson())
        val base = session.apiBase
        if (base.isNotBlank() && provider(providerId)?.baseUrl != base) {
            _providers.value = _providers.value.map { if (it.id == providerId) it.copy(baseUrl = base) else it }
            _configs.value = _configs.value.map { if (it.providerId == providerId) it.copy(baseUrl = base) else it }
            writeConfig()
        }
    }
}

/** \u7528 OpenRouter \u8d26\u53f7\u6388\u6743\u8fde\u4e0a\u7684\u90a3\u4e00\u5bb6;\u6ca1\u6709\u4e3a null\u3002 */
fun ProviderStore.openRouterAccount(): Provider? = _providers.value.firstOrNull { it.signIn == OPENROUTER_SIGN_IN }

/**
 * \u6388\u6743\u6362\u5230\u4e86 Key:\u6309 OpenRouter \u9884\u8bbe\u5b58\u6210\u4e00\u5bb6\u666e\u901a\u7684 OpenAI \u517c\u5bb9\u670d\u52a1\u5546(Key \u7167\u5e38\u52a0\u5bc6),\u6807\u4e0a\u662f\u6388\u6743\u6765\u7684\u3002
 * \u5df2\u7ecf\u6709\u6388\u6743\u6765\u7684\u90a3\u4e00\u5bb6\u5c31\u66f4\u65b0\u5b83;\u7528\u6237\u81ea\u5df1\u586b Key \u7684 OpenRouter \u4e0d\u52a8,\u4e24\u5bb6\u5e76\u5b58\u3002
 */
fun ProviderStore.connectOpenRouter(apiKey: String, models: List<ListedModel>): Provider = synchronized(this) {
    connect(OPENROUTER_NAME, ProviderConfig.Kind.OpenAiCompat, OpenRouterAuth.API_BASE, apiKey, models, signIn = OPENROUTER_SIGN_IN) }

/** \u9000\u51fa OpenRouter \u767b\u5f55:\u5220\u6389\u8fd9\u53f0\u624b\u673a\u4e0a\u7684 Key;\u670d\u52a1\u5546\u3001\u6a21\u578b\u548c\u7528\u9014\u7559\u7740\u3002OpenRouter \u90a3\u8fb9\u7684 Key \u8981\u7528\u6237\u5230 Keys \u9875\u9762\u5220\u3002 */
fun ProviderStore.signOutOpenRouter(providerId: String) {
    synchronized(this) {
        if (provider(providerId)?.signIn == OPENROUTER_SIGN_IN && providerId in keys) setKey(providerId, "")
    }
}

/**
 * \u5237\u65b0\u6362\u5230\u7684\u4ee4\u724c\u5199\u56de\u53bb,\u524d\u63d0\u662f\u8fd9\u671f\u95f4\u5b58\u7740\u7684\u767b\u5f55\u6ca1\u53d8:\u6362\u4ee4\u724c\u8981\u7b49\u7f51\u7edc,\u7528\u6237\u53ef\u80fd\u5df2\u7ecf\u9000\u51fa\u6216\u91cd\u65b0\u767b\u5f55,
 * \u90a3\u6837\u65e7\u7684\u5237\u65b0\u7ed3\u679c\u4e0d\u80fd\u76d6\u6389(\u5426\u5219\u9000\u51fa\u4e86\u53c8\u88ab\u6084\u6084\u767b\u5f55\u56de\u6765,\u6216\u65b0\u767b\u5f55\u88ab\u65e7\u4ee4\u724c\u9876\u6389)\u3002
 */
internal fun ProviderStore.saveRefreshed(providerId: String, before: AccountSession, after: AccountSession) {
    synchronized(this) {
        val now = accountSession(providerId) ?: return
        if (now.refreshToken != before.refreshToken || now.accessToken != before.accessToken) return
        saveAccount(providerId, after)
    }
}

internal fun ProviderStore.accountTokensFor(providerId: String): AccountTokens = synchronized(accountTokens) {
    accountTokens.getOrPut(providerId) {
        AccountTokens(
            account = XAI_ACCOUNT,
            refresh = { session ->
                when (session.provider) {
                    XaiAuth.PROVIDER -> xaiAuth.refresh(session)
                    else -> OauthTokenResult.Rejected("unknown", terminal = true)
                }
            },
            load = { accountSession(providerId) },
            save = { before, after -> saveRefreshed(providerId, before, after) },
        )
    }
}
