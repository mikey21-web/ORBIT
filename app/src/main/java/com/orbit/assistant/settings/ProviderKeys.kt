package com.orbit.assistant.settings

import com.orbit.assistant.core.model.KeyPoolManager

// \u670d\u52a1\u5546\u5b58\u50a8:API Key \u7684\u589e\u5220\u3001\u8f6e\u6362\u4e0e\u989d\u5ea6\u8fde\u63a5
/** \u670d\u52a1\u5546\u7684\u6240\u6709\u914d\u7f6e\u5bc6\u94a5 (KeyPool)\u3002 */
fun ProviderStore.providerKeys(providerId: String): List<String> {
    val raw = providerKey(providerId) ?: return emptyList()
    return KeyPoolManager.shared.parseKeys(raw)
}

/** \u5411\u670d\u52a1\u5546\u5bc6\u94a5\u6c60\u4e2d\u8ffd\u52a0\u65b0\u5bc6\u94a5\u3002 */
fun ProviderStore.addProviderKey(providerId: String, newKey: String) {
    synchronized(this) {
        val current = providerKeys(providerId)
        val added = KeyPoolManager.shared.parseKeys(newKey)
        val combined = (current + added).distinct()
        setKey(providerId, combined.joinToString(", "))
    }
}

/** \u4ece\u670d\u52a1\u5546\u5bc6\u94a5\u6c60\u4e2d\u79fb\u9664\u6307\u5b9a\u5bc6\u94a5\u3002 */
fun ProviderStore.removeProviderKey(providerId: String, keyToRemove: String) {
    synchronized(this) {
        val current = providerKeys(providerId)
        val remaining = current.filterNot { it == keyToRemove }
        setKey(providerId, remaining.joinToString(", "))
    }
}

/** \u670d\u52a1\u5546\u5f53\u524d\u6d3b\u8dc3\u53ef\u7528\u7684\u5bc6\u94a5 (\u4f18\u5148\u4ece KeyPool \u4e2d\u81ea\u52a8\u8f6e\u8be2\u3001\u907f\u5f00\u9650\u6d41\u5bc6\u94a5)\u3002 */
fun ProviderStore.activeApiKey(providerId: String): String? {
    val raw = providerKey(providerId) ?: return null
    KeyPoolManager.shared.register(providerId, raw)
    return KeyPoolManager.shared.getActiveKey(providerId) ?: providerKeys(providerId).firstOrNull()
}

/** \u8fd9\u4e2a\u6a21\u578b\u914d\u7f6e\u6240\u5c5e\u670d\u52a1\u5546\u7684 Key\u3002\u52a8\u6001\u4f18\u5148\u4ece KeyPool \u4e2d\u8fd4\u56de\u5065\u5eb7\u7684\u6d3b\u8dc3\u5bc6\u94a5\u3002 */
fun ProviderStore.apiKey(configId: String): String? =
    _configs.value.firstOrNull { it.id == configId }?.let { activeApiKey(it.providerId) }

/** \u670d\u52a1\u5546\u7684 Key \u539f\u6587\u3002\u89e3\u4e0d\u5f00(\u4f8b\u5982\u5bc6\u94a5\u5e93\u88ab\u7cfb\u7edf\u6e05\u6389)\u65f6\u5f53\u4f5c\u6ca1\u6709 Key\u3002 */
fun ProviderStore.providerKey(providerId: String): String? {
    val enc = synchronized(this) { keys[providerId] } ?: return null
    return runCatching { String(cipher.decrypt(decode(enc))) }.getOrNull()
}

/** \u53ea\u4e3a\u4ecd\u5339\u914d\u8fd9\u6b21\u989d\u5ea6\u67e5\u8be2\u7684\u670d\u52a1\u5546\u914d\u7f6e\u53d6 Key\u3002 */
internal fun ProviderStore.allowanceKey(provider: Provider, revision: Long): String? = synchronized(this) {
    if (matchesAllowanceConnection(provider, revision)) providerKey(provider.id) else null }

internal fun ProviderStore.matchesAllowanceConnection(provider: Provider, revision: Long): Boolean {
    val current = provider(provider.id) ?: return false
    return current.baseUrl == provider.baseUrl && current.kind == provider.kind && current.signIn == provider.signIn &&
        (_providerKeyRevisions.value[provider.id] ?: 0L) == revision
}

/** \u8fd9\u4e2a\u670d\u52a1\u5546\u5b58\u4e86 Key \u6ca1\u6709(\u672c\u5730\u670d\u52a1\u53ef\u4ee5\u4e0d\u586b)\u3002 */
fun ProviderStore.hasKey(providerId: String): Boolean = synchronized(this) { providerId in keys }

internal fun ProviderStore.setKey(providerId: String, apiKey: String) {
    keys = if (apiKey.isEmpty()) keys - providerId else keys + (providerId to encode(cipher.encrypt(apiKey.toByteArray())))
    writeAtomically(keyFile, keysJson())
    val revisions = _providerKeyRevisions.value
    _providerKeyRevisions.value = revisions + (providerId to ((revisions[providerId] ?: 0L) + 1))
    KeyPoolManager.shared.register(providerId, apiKey)
}

/** \u6362\u6389\u4e00\u4e2a\u670d\u52a1\u5546\u7684 Key(\u5b83\u4e0b\u9762\u7684\u6a21\u578b\u90fd\u7528\u8fd9\u4e00\u4e2a)\u3002 */
fun ProviderStore.updateProviderKey(providerId: String, apiKey: String) {
    synchronized(this) {
        if (provider(providerId) != null) setKey(providerId, apiKey)
    }
}
