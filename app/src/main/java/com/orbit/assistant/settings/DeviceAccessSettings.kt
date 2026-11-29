package com.orbit.assistant.settings

import com.orbit.assistant.core.device.CredentialKind
import com.orbit.assistant.core.device.DeviceAccessStore
import com.orbit.assistant.core.device.DeviceCredential
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

data class DeviceAccessConfig(val enabled: Boolean = false, val localEnabled: Boolean = false,
    val kind: CredentialKind? = null, val blocked: Boolean = false, val localBlocked: Boolean = false,
    val revision: String = "")

/** \u5168\u90e8\u8bbe\u7f6e\u52a0\u5bc6\u539f\u5b50\u5199\u5165\u3002\u4ec5\u4fdd\u7559\u975e\u79d8\u5bc6\u72b6\u6001\u6d41,\u4e0d\u7f13\u5b58\u89e3\u5bc6\u540e\u7684\u51ed\u636e\u3002\u8bfb\u4e0d\u51fa\u65f6\u6309\u5173\u95ed\u5904\u7406\u3002 */
class DeviceAccessSettings(private val dir: File, private val cipher: KeyCipher) : DeviceAccessStore {
    private val file = File(dir, "device-access.bin")
    private val mutable = MutableStateFlow(runCatching { read()?.let(::configOf) }.getOrNull() ?: DeviceAccessConfig())
    val config = mutable.asStateFlow()
    override val enabled get() = config.value.enabled
    override val localEnabled get() = config.value.localEnabled
    override val credentialConfigured get() = config.value.kind != null
    override val attemptBlocked get() = config.value.blocked

    @Synchronized fun setEnabled(on: Boolean) {
        try { update(config.value.copy(enabled = on)) }
        catch (e: Exception) {
            // \u64a4\u9500\u8bb8\u53ef\u65f6\u5373\u4f7f\u78c1\u76d8/\u5bc6\u94a5\u4e0d\u53ef\u7528\u4e5f\u5148\u5728\u8fdb\u7a0b\u5185\u5173\u95ed;\u4e0d\u8ba9\u4fdd\u5b58\u9519\u8bef\u7559\u4e0b\u53ef\u7528\u7684\u65e7\u8bb8\u53ef\u3002
            if (!on) { mutable.value = config.value.copy(enabled = false); file.delete() }
            throw e
        }
    }

    /** \u672c\u673a\u5f00\u5173\u4e0e\u8fdc\u7a0b\u5f00\u5173\u4e92\u4e0d\u5e26\u52a8;\u5173\u95ed\u65f6\u7684\u5931\u8d25\u5904\u7406\u4e0e [setEnabled] \u540c\u6b3e\u3002 */
    @Synchronized fun setLocalEnabled(on: Boolean) {
        try { update(config.value.copy(localEnabled = on)) }
        catch (e: Exception) {
            if (!on) { mutable.value = config.value.copy(localEnabled = false); file.delete() }
            throw e
        }
    }

    @Synchronized fun setCredential(kind: CredentialKind, value: String) {
        val chars = value.toCharArray()
        try { require(DeviceCredential.valid(kind, chars)) { "Unsupported credential format" } } finally { chars.fill('\u0000') }
        // \u91cd\u65b0\u4fdd\u5b58\u51ed\u636e\u540c\u65f6\u89e3\u9664\u4e24\u4e2a\u5360\u4f4d:\u65b0\u51ed\u636e\u5404\u81ea\u5141\u8bb8\u4e00\u6b21\u65b0\u5c1d\u8bd5
        save(config.value.copy(kind = kind, blocked = false, localBlocked = false, revision = UUID.randomUUID().toString()), value)
    }

    @Synchronized fun clearCredential() { save(config.value.copy(kind = null, blocked = false, localBlocked = false, revision = ""), null) }

    @Synchronized override fun credential(): DeviceCredential? = runCatching {
        val o = read() ?: return null
        val c = configOf(o)
        if (c != config.value) return null
        c.kind?.let { DeviceCredential(it, (o.getValue("credential") as JsonPrimitive).content.toCharArray(), c.revision) }
    }.getOrNull()

    @Synchronized override fun beginAttempt(credential: DeviceCredential): Boolean {
        if (!enabled || attemptBlocked || config.value.revision != credential.revision || config.value.kind != credential.kind) return false
        update(config.value.copy(blocked = true))
        return true
    }

    /** \u672c\u673a\u4efb\u52a1\u7684\u72ec\u7acb\u5360\u4f4d:\u4e0e [beginAttempt] \u7684\u5360\u4f4d\u4e92\u4e0d\u901a,\u540c\u6837\u8f93\u5165\u524d\u843d\u3001\u5931\u8d25\u5373\u505c\u3002 */
    @Synchronized override fun beginLocalAttempt(): Boolean {
        if (!localEnabled || config.value.localBlocked || config.value.kind == null) return false
        update(config.value.copy(localBlocked = true))
        return true
    }

    @Synchronized override fun completeAttempt(credential: DeviceCredential) {
        // \u5360\u4f4d\u4e3a\u300c\u51ed\u636e\u53ef\u80fd\u4e0d\u5bf9\u300d\u800c\u8bbe;\u540c\u4fee\u8ba2\u53f7\u7684\u6838\u5b9e\u6210\u529f\u628a\u5b83\u8bc1\u4f2a,\u4e24\u4e2a\u5360\u4f4d\u4e00\u8d77\u89e3\u9664
        if (config.value.revision == credential.revision) update(config.value.copy(blocked = false, localBlocked = false))
    }

    private fun read(): JsonObject? {
        if (!file.isFile) return null
        val bytes = cipher.decrypt(file.readBytes())
        return try { Json.parseToJsonElement(bytes.toString(Charsets.UTF_8)) as JsonObject } finally { bytes.fill(0) }
    }

    private fun configOf(o: JsonObject): DeviceAccessConfig {
        val kind = (o["kind"] as? JsonPrimitive)?.content?.let(CredentialKind::valueOf)
        val value = (o["credential"] as? JsonPrimitive)?.content
        val chars = value?.toCharArray()
        try { check(kind == null && value == null || kind != null && chars != null && DeviceCredential.valid(kind, chars)) }
        finally { chars?.fill('\u0000') }
        val revision = (o["revision"] as? JsonPrimitive)?.content.orEmpty()
        check(kind == null || revision.isNotEmpty())
        // \u65e7\u6587\u4ef6\u6ca1\u6709\u672c\u673a\u5f00\u5173\u5b57\u6bb5:\u6309\u5173\u95ed\u7f3a\u7701,\u5411\u540e\u517c\u5bb9
        return DeviceAccessConfig(enabled = (o["enabled"] as? JsonPrimitive)?.booleanOrNull == true,
            localEnabled = (o["local_enabled"] as? JsonPrimitive)?.booleanOrNull == true, kind = kind,
            blocked = (o["blocked"] as? JsonPrimitive)?.booleanOrNull == true,
            localBlocked = (o["local_blocked"] as? JsonPrimitive)?.booleanOrNull == true, revision = revision)
    }

    private fun update(config: DeviceAccessConfig) {
        val c = credential()
        try {
            check(config.kind == null || c != null) { "Credential unavailable; configure it again on the phone" }
            save(config, c?.let { String(it.value) })
        } finally { c?.close() }
    }

    private fun save(config: DeviceAccessConfig, value: String?) {
        val bytes = buildJsonObject {
            put("enabled", config.enabled); put("local_enabled", config.localEnabled)
            put("blocked", config.blocked); put("local_blocked", config.localBlocked); put("revision", config.revision)
            config.kind?.let { put("kind", it.name); put("credential", value) }
        }.toString().toByteArray(Charsets.UTF_8)
        dir.mkdirs()
        val tmp = File(dir, file.name + ".tmp")
        try {
            tmp.writeBytes(cipher.encrypt(bytes))
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            mutable.value = config
        } finally { bytes.fill(0); tmp.delete() }
    }
}
