package com.orbit.assistant.voice.model

import com.orbit.assistant.core.model.KeyPoolManager
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.activeApiKey
import com.orbit.assistant.settings.clientHeaders
import com.orbit.assistant.settings.hasKey
import com.orbit.assistant.settings.providerKey
import com.orbit.assistant.settings.providerKeys
import com.orbit.assistant.core.model.keyRejectionOf
import com.orbit.assistant.core.model.withKeyRotation
import kotlinx.coroutines.CancellationException
import java.security.MessageDigest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

interface VoiceProviderAccountSource {
    fun provider(id: String): Provider?
    fun activeApiKey(id: String): String?
    fun hasKey(id: String): Boolean
    fun keyRevision(id: String): Long
    fun headers(provider: Provider): Map<String, String>
    /** \u8fd9\u5bb6\u5bc6\u94a5\u6c60\u91cc\u6709\u51e0\u628a\u5bc6\u94a5;\u53ea\u6709\u4e00\u628a\u65f6\u6ca1\u5f97\u8f6e\u6362\u3002 */
    fun keyCount(id: String): Int = 1
    /** \u4e0a\u6e38\u62d2\u4e86 [key]:\u548c\u5bf9\u8bdd\u6a21\u578b\u540c\u4e00\u5904\u8bb0\u8d26(429 \u51b7\u5374,401/403 \u8017\u5c3d),\u89c1 [KeyPoolManager.markRejected]\u3002 */
    fun rejectKey(id: String, key: String, status: Int, retryAfterMs: Long?) {}
}

class ProviderStoreVoiceAccountSource(private val store: ProviderStore) : VoiceProviderAccountSource {
    override fun provider(id: String): Provider? = store.provider(id)

    override fun activeApiKey(id: String): String? =
        store.activeApiKey(id) ?: store.providerKey(id)?.let { KeyPoolManager.shared.parseKeys(it).firstOrNull() }

    override fun hasKey(id: String): Boolean = store.hasKey(id)
    override fun keyRevision(id: String): Long = store.providerKeyRevisions.value[id] ?: 0L
    override fun headers(provider: Provider): Map<String, String> = store.clientHeaders(provider)
    override fun keyCount(id: String): Int = store.providerKeys(id).size
    override fun rejectKey(id: String, key: String, status: Int, retryAfterMs: Long?) =
        KeyPoolManager.shared.markRejected(id, key, status, retryAfterMs)
}

sealed interface ResolvedAccount {
    val credentials: VoiceCredentials
    val credentialsConfigured: Boolean
    val configurationFingerprint: String

    data class ExistingProvider(
        val provider: Provider,
        override val credentials: VoiceCredentials,
        val headers: Map<String, String>,
        val keyRevision: Long,
        override val credentialsConfigured: Boolean = credentials.configured,
    ) : ResolvedAccount {
        override val configurationFingerprint: String
            get() = VoiceFingerprints.account(
                "provider:${provider.id}|${provider.kind}|${provider.baseUrl}|${provider.sessionHeader.orEmpty()}|$keyRevision",
            )

        override fun toString(): String =
            "ExistingProvider(providerId=${provider.id}, baseUrl=${provider.baseUrl}, keyRevision=$keyRevision, configured=$credentialsConfigured)"
    }

    data class VoiceOwned(
        val secretId: String,
        override val credentials: VoiceCredentials,
        override val credentialsConfigured: Boolean = credentials.configured,
        val configurationToken: String = "configured",
    ) : ResolvedAccount {
        override val configurationFingerprint: String
            get() = VoiceFingerprints.account("owned:$secretId|$configurationToken")

        override fun toString(): String = "VoiceOwned(secretId=$secretId, configured=$credentialsConfigured)"
    }

    data object None : ResolvedAccount {
        override val credentials: VoiceCredentials = VoiceCredentials()
        override val credentialsConfigured: Boolean = true
        override val configurationFingerprint: String = VoiceFingerprints.account("none")
    }
}

data class ResolvedVoiceModel(
    val service: VoiceService,
    val model: VoiceModel,
    val account: ResolvedAccount,
    val configurationFingerprint: String,
)

class VoiceAccountResolver(
    private val providers: VoiceProviderAccountSource,
    private val owned: VoiceOwnedAccountSource,
) {
    constructor(store: ProviderStore, owned: VoiceOwnedAccountSource) :
        this(ProviderStoreVoiceAccountSource(store), owned)

    fun resolve(service: VoiceService): ResolvedAccount = when (val source = service.account) {
        is VoiceAccount.ExistingProvider -> {
            val provider = providers.provider(source.providerId) ?: throw VoiceModelError.MissingAccount(source.providerId)
            ResolvedAccount.ExistingProvider(
                provider = provider,
                credentials = VoiceCredentials(apiKey = providers.activeApiKey(provider.id).orEmpty()),
                headers = providers.headers(provider),
                keyRevision = providers.keyRevision(provider.id),
                credentialsConfigured = providers.hasKey(provider.id),
            )
        }
        is VoiceAccount.VoiceOwned -> {
            val credentials = owned.read(source.secretId) ?: throw VoiceModelError.MissingCredentials()
            ResolvedAccount.VoiceOwned(
                secretId = source.secretId,
                credentials = credentials,
                configurationToken = owned.configurationToken(source.secretId),
            )
        }
        VoiceAccount.None -> ResolvedAccount.None
    }

    fun resolve(service: VoiceService, model: VoiceModel): ResolvedVoiceModel {
        if (service.id != model.serviceId) throw VoiceModelError.IncompleteConfig("Voice model belongs to another service")
        val account = resolve(service)
        return ResolvedVoiceModel(
            service = service,
            model = model,
            account = account,
            configurationFingerprint = configurationFingerprint(service, model),
        )
    }

    /** [model] \u501f\u7528\u7684\u5bf9\u8bdd\u670d\u52a1\u5546\u5bc6\u94a5\u6c60\u91cc\u6709\u4e0d\u6b62\u4e00\u628a\u5bc6\u94a5,\u503c\u5f97\u8f6e\u6362\u3002\u81ea\u5e26\u5bc6\u94a5\u7684\u8bed\u97f3\u670d\u52a1\u53ea\u6709\u4e00\u628a\u3002 */
    fun pooled(model: ResolvedVoiceModel): Boolean =
        (model.account as? ResolvedAccount.ExistingProvider)?.let { providers.keyCount(it.provider.id) > 1 } == true

    /**
     * \u7528 [model] \u7684\u8d26\u53f7\u53d1\u4e00\u6b21\u8bf7\u6c42\u3002\u501f\u7528\u5bf9\u8bdd\u670d\u52a1\u5546\u8d26\u53f7\u7684,\u8d70\u90a3\u5bb6\u7684\u5bc6\u94a5\u6c60,\u548c\u5bf9\u8bdd\u6a21\u578b\u5171\u7528\u540c\u4e00\u4efd\u5bc6\u94a5\u3001\u540c\u4e00\u4e2a\u8f6e\u8be2\u3001
     * \u540c\u4e00\u4efd\u51b7\u5374:\u6bcf\u6b21\u8bf7\u6c42\u5411\u6c60\u91cc\u73b0\u53d6\u4e00\u628a,\u88ab\u62d2(429/401/403,\u89c1 [keyRejectionOf])\u5c31\u7167\u5bf9\u8bdd\u90a3\u8fb9\u8bb0\u8d26,\u6362\u6c60\u91cc\u4e0b\u4e00\u628a\u91cd\u53d1,
     * \u6bcf\u628a\u6700\u591a\u4e00\u6b21([withKeyRotation])\u3002[mayRetry] \u4e3a false \u65f6(\u6bd4\u5982\u6d41\u5f0f\u6717\u8bfb\u5df2\u7ecf\u4ea4\u51fa\u4e86\u58f0\u97f3)\u4e0d\u518d\u6362\u5bc6\u94a5\u91cd\u53d1\u3002
     * \u81ea\u5e26\u5bc6\u94a5\u7684\u8bed\u97f3\u670d\u52a1\u539f\u6837\u53d1\u4e00\u6b21\u3002
     */
    suspend fun <T> withPooledKey(
        model: ResolvedVoiceModel,
        mayRetry: () -> Boolean = { true },
        send: suspend (ResolvedVoiceModel) -> T,
    ): T {
        val account = model.account as? ResolvedAccount.ExistingProvider ?: return send(model)
        val providerId = account.provider.id
        val resolvedKey = account.credentials.apiKey.ifBlank { null }
        val result = withKeyRotation(
            // \u548c\u5bf9\u8bdd\u6a21\u578b\u7684 keySupplier \u4e00\u6837\u6bcf\u6b21\u8bf7\u6c42\u73b0\u53d6:\u8f6e\u8be2\u3001\u8df3\u8fc7\u51b7\u5374\u4e2d\u7684\u5bc6\u94a5\u90fd\u5728\u6c60\u91cc\u505a
            nextKey = { providers.activeApiKey(providerId) ?: resolvedKey },
            rejected = { key, retryAfterMs, status -> providers.rejectKey(providerId, key, status, retryAfterMs) },
            rejectionOf = { outcome: Result<T> ->
                outcome.exceptionOrNull()?.takeIf { mayRetry() }?.let(::keyRejectionOf)
            },
            send = { key ->
                val keyed = model.copy(account = account.copy(credentials = VoiceCredentials(apiKey = key.orEmpty())))
                try {
                    Result.success(send(keyed))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
            },
        )
        return result.getOrThrow()
    }

    /**
     * Non-decrypting configuration fingerprint for [model] under [service]. Used by probe gating and UI probe
     * state so that no secret plaintext is ever read just to display or compare progress; decryption stays at
     * connection time only. For provider accounts it keys on the provider's public fields and key revision, and
     * for owned accounts on the secret id and the ciphertext token, never the decrypted credentials.
     */
    fun configurationFingerprint(service: VoiceService, model: VoiceModel): String {
        val accountFingerprint: String
        val providerBaseUrl: String?
        when (val source = service.account) {
            is VoiceAccount.ExistingProvider -> {
                val provider = providers.provider(source.providerId)
                    ?: throw VoiceModelError.MissingAccount(source.providerId)
                accountFingerprint = VoiceFingerprints.account(
                    "provider:${provider.id}|${provider.kind}|${provider.baseUrl}|${provider.sessionHeader.orEmpty()}|${providers.keyRevision(provider.id)}",
                )
                providerBaseUrl = provider.baseUrl
            }
            is VoiceAccount.VoiceOwned -> {
                accountFingerprint = VoiceFingerprints.account("owned:${source.secretId}|${owned.configurationToken(source.secretId)}")
                providerBaseUrl = null
            }
            VoiceAccount.None -> {
                accountFingerprint = VoiceFingerprints.account("none")
                providerBaseUrl = null
            }
        }
        return VoiceFingerprints.model(accountFingerprint, providerBaseUrl, model)
    }

    /** Non-decrypting credential-presence check for UI/profile display; never reads secret plaintext. */
    fun credentialsConfigured(service: VoiceService): Boolean = when (val source = service.account) {
        is VoiceAccount.ExistingProvider -> providers.hasKey(source.providerId)
        is VoiceAccount.VoiceOwned -> owned.configurationToken(source.secretId).isNotBlank()
        VoiceAccount.None -> true
    }
}

private object VoiceFingerprints {
    private val json = Json

    fun account(value: String): String = sha256(value)

    fun model(accountFingerprint: String, providerBaseUrl: String?, model: VoiceModel): String {
        val accountEndpoint = providerBaseUrl
            ?: listOfNotNull(model.stt?.endpoint, model.tts?.endpoint, model.realtime?.endpoint).joinToString("|")
        return sha256(accountFingerprint + "|" + accountEndpoint + "|" + json.encodeToString(model))
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
