package com.orbit.assistant.settings

import com.orbit.assistant.core.remote.RelayGateway
import com.orbit.assistant.core.remote.RelayPairing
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

/** [deviceAccess]:\u7ecf\u7f51\u5173\u6765\u7684\u8bf7\u6c42\u80fd\u5426\u5524\u9192\u3001\u89e3\u9501\u624b\u673a\u3001\u8bfb\u9501\u5c4f\u72b6\u6001\u3002\u9ed8\u8ba4\u5173,\u914d\u5bf9\u6216\u91cd\u65b0\u914d\u5bf9\u90fd\u56de\u5230\u5173\u3002 */
data class RelayConfig(val enabled: Boolean = false, val gateway: String? = null, val deviceAccess: Boolean = false) {
    val paired get() = gateway != null
}

/** \u7f51\u5173\u5730\u5740\u548c\u8bbe\u5907\u51ed\u636e\u6574\u4efd\u52a0\u5bc6\u539f\u5b50\u4fdd\u5b58\u3002\u72b6\u6001\u6d41\u53ea\u4fdd\u7559\u975e\u79d8\u5bc6\u5b57\u6bb5;\u8bfb\u4e0d\u61c2\u5373\u5173\u95ed\u3002 */
class RelaySettings(private val dir: File, private val cipher: KeyCipher) {
    private val file = File(dir, "remote-relay.bin")
    private val mutable = MutableStateFlow(runCatching { read()?.let { config(it) } }.getOrNull() ?: RelayConfig())
    val config = mutable.asStateFlow()

    @Synchronized fun pairing(): RelayPairing? = runCatching {
        val o = read() ?: return null
        if (config(o) != config.value) return null
        RelayPairing(string(o, "gateway"), string(o, "deviceToken"))
    }.getOrNull()

    @Synchronized fun save(pairing: RelayPairing) { write(pairing, false, false) }

    @Synchronized fun setEnabled(on: Boolean) {
        try {
            val p = pairing()
            if (p == null) { check(!on) { "Pair the gateway first" }; clear(); return }
            write(p, on, config.value.deviceAccess)
        } catch (e: Exception) {
            if (!on) { mutable.value = RelayConfig(); file.delete() }
            throw e
        }
    }

    @Synchronized fun setDeviceAccess(on: Boolean) {
        try {
            val p = checkNotNull(pairing()) { "Pair the gateway first" }
            write(p, config.value.enabled, on)
        } catch (e: Exception) {
            // \u64a4\u9500\u65f6\u5b58\u4e0d\u4e0b\u4e5f\u5148\u5728\u8fdb\u7a0b\u5185\u5173\u6389,\u4e0d\u7559\u4e0b\u8fd8\u80fd\u7528\u7684\u65e7\u8bb8\u53ef\u3002
            if (!on) mutable.value = mutable.value.copy(deviceAccess = false)
            throw e
        }
    }

    @Synchronized fun clear() {
        check(!file.exists() || file.delete()) { "Cannot remove pairing" }
        mutable.value = RelayConfig()
    }

    private fun config(o: JsonObject): RelayConfig {
        val gateway = RelayGateway.parse(string(o, "gateway")).toString()
        check(Regex("[A-Za-z0-9_-]{43}").matches(string(o, "deviceToken")))
        return RelayConfig((o["enabled"] as? JsonPrimitive)?.booleanOrNull == true, gateway,
            (o["deviceAccess"] as? JsonPrimitive)?.booleanOrNull == true)
    }

    private fun read(): JsonObject? {
        if (!file.exists()) return null
        val bytes = cipher.decrypt(file.readBytes())
        return try { Json.parseToJsonElement(bytes.toString(Charsets.UTF_8)) as JsonObject } finally { bytes.fill(0) }
    }

    private fun write(pairing: RelayPairing, enabled: Boolean, deviceAccess: Boolean) {
        val o = buildJsonObject {
            put("enabled", enabled); put("gateway", pairing.gateway); put("deviceAccess", deviceAccess)
            put("deviceToken", pairing.deviceToken)
        }
        val next = config(o)
        val bytes = o.toString().toByteArray(Charsets.UTF_8)
        dir.mkdirs(); val tmp = File(dir, file.name + ".tmp")
        try {
            tmp.writeBytes(cipher.encrypt(bytes))
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            mutable.value = next
        } finally { bytes.fill(0); tmp.delete() }
    }

    private fun string(o: JsonObject, name: String) = (o.getValue(name) as JsonPrimitive).content
}
