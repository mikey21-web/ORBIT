package com.orbit.assistant.settings

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.SecureRandom
import java.util.Base64

/**
 * \u7535\u8111\u8fde\u63a5(MCP)\u7684\u8bbe\u7f6e:\u5f00\u5173\u548c\u7aef\u53e3\u5b58\u6210\u4e00\u4e2a\u5c0f JSON \u6587\u4ef6(\u8bfb\u4e0d\u61c2\u6309\u5173\u7740);
 * \u8bbf\u95ee\u4ee4\u724c\u548c\u670d\u52a1\u5546\u7684 Key \u4e00\u6837\u7ecf [KeyCipher] \u52a0\u5bc6\u540e\u53e6\u5b58\u4e00\u4e2a\u6587\u4ef6,\u7b2c\u4e00\u6b21\u8981\u7528\u65f6\u751f\u6210\u3002
 * \u9ed8\u8ba4\u5173\u7740\u3002
 */
class McpSettings(private val dir: File, private val cipher: KeyCipher, private val random: SecureRandom = SecureRandom()) {
    private val file = File(dir, "mcp.json")
    private val tokenFile = File(dir, "mcp-token.bin")
    private val _enabled: MutableStateFlow<Boolean>
    private val _historyEnabled: MutableStateFlow<Boolean>
    @Volatile private var cachedToken: String? = null

    /** \u76d1\u542c\u7684\u7aef\u53e3;\u6587\u4ef6\u91cc\u6ca1\u5199\u5c31\u7528 [DEFAULT_PORT]\u3002 */
    val port: Int get() = portValue

    @Volatile private var portValue: Int

    init {
        val o = runCatching { Json.parseToJsonElement(file.readText()) as? JsonObject }.getOrNull()
        _enabled = MutableStateFlow((o?.get("enabled") as? JsonPrimitive)?.booleanOrNull ?: false)
        _historyEnabled = MutableStateFlow((o?.get("historyEnabled") as? JsonPrimitive)?.booleanOrNull ?: false)
        portValue = (o?.get("port") as? JsonPrimitive)?.intOrNull?.takeIf { it in PORT_RANGE } ?: DEFAULT_PORT
    }

    /** \u6362\u4e00\u4e2a\u76d1\u542c\u7aef\u53e3(\u7535\u8111\u8fde\u63a5\u5f00\u7740\u65f6\u7531\u8c03\u7528\u65b9\u91cd\u7ed1\u5e76\u91cd\u5199\u8fde\u63a5\u4fe1\u606f);[port] \u5fc5\u987b\u5728 [PORT_RANGE] \u91cc\u3002 */
    @Synchronized fun setPort(port: Int) {
        require(port in PORT_RANGE) { "port must be in $PORT_RANGE" }
        if (port == portValue) return
        portValue = port
        save()
    }

    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()
    val historyEnabled: StateFlow<Boolean> = _historyEnabled.asStateFlow()

    /** Applies to authenticated USB and private-network clients; older settings grant no history access. */
    @Synchronized fun setHistoryEnabled(on: Boolean) {
        _historyEnabled.value = on
        save()
    }

    @Synchronized fun setEnabled(on: Boolean) {
        _enabled.value = on
        save()
    }

    /** \u5f53\u524d\u7684\u8bbf\u95ee\u4ee4\u724c;\u8fd8\u6ca1\u6709(\u6216\u8bfb\u4e0d\u51fa\u6765)\u5c31\u751f\u6210\u4e00\u4e2a\u5b58\u4e0b\u3002 */
    @Synchronized fun token(): String {
        cachedToken?.let { return it }
        val stored = runCatching { if (tokenFile.isFile) String(cipher.decrypt(tokenFile.readBytes()), Charsets.UTF_8) else null }.getOrNull()
        return stored?.takeIf { it.length >= MIN_TOKEN }?.also { cachedToken = it } ?: regenerate()
    }

    /** \u6362\u4e00\u4e2a\u65b0\u4ee4\u724c:\u65e7\u7684\u5f53\u573a\u5931\u6548,\u8fde\u7740\u7684\u7535\u8111\u8981\u6362\u4e0a\u65b0\u7684\u624d\u80fd\u518d\u7528\u3002 */
    @Synchronized fun regenerate(): String {
        val bytes = ByteArray(32).also(random::nextBytes)
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        dir.mkdirs()
        val tmp = File(dir, tokenFile.name + ".tmp")
        tmp.writeBytes(cipher.encrypt(token.toByteArray(Charsets.UTF_8)))
        Files.move(tmp.toPath(), tokenFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        cachedToken = token
        return token
    }

    @Synchronized private fun save() {
        dir.mkdirs()
        val tmp = File(dir, file.name + ".tmp")
        tmp.writeText(buildJsonObject {
            put("enabled", _enabled.value); put("port", port); put("historyEnabled", _historyEnabled.value)
        }.toString())
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    companion object {
        const val DEFAULT_PORT = 8765
        /** \u7aef\u53e3\u5141\u8bb8\u7684\u8303\u56f4;\u8bfb\u53d6\u548c\u5199\u5165\u540c\u4e00\u5957\u3002 */
        val PORT_RANGE = 1024..65535
        private const val MIN_TOKEN = 32
    }
}
