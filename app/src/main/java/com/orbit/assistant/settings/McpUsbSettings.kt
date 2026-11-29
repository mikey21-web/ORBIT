package com.orbit.assistant.settings

import com.orbit.assistant.core.mcp.McpUsb
import com.orbit.assistant.core.remote.RemoteOwnership
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.SecureRandom
import java.util.Base64

/**
 * \u7ecf USB \u7684\u7535\u8111\u8fde\u63a5(\u7535\u8111\u7528 adb \u6253\u5f00\u7684\u90a3\u79cd)\u7684\u5f00\u5173\u548c\u4ee4\u724c\u3002\u548c\u5c40\u57df\u7f51\u90a3\u79cd([McpSettings])\u5404\u7ba1\u5404\u7684,\u4ee4\u724c\u4e5f\u5404\u7528\u5404\u7684\u3002
 *
 * - \u6253\u5f00\u65f6\u751f\u6210\u4e00\u4e2a\u65b0\u4ee4\u724c;\u5df2\u7ecf\u5f00\u7740\u518d\u6253\u5f00\u6cbf\u7528\u539f\u6765\u7684(\u7535\u8111\u91cd\u8dd1\u4e00\u6b21\u547d\u4ee4,\u5df2\u7ecf\u914d\u597d\u7684\u4e0d\u5931\u6548)\u3002
 * - \u76d1\u542c\u8d77\u6765\u540e [publish] \u628a\u8fde\u63a5\u4fe1\u606f\u5199\u5230 [infoFile](\u5916\u90e8\u6587\u4ef6\u76ee\u5f55,\u5b89\u5353 11 \u8d77\u53ea\u6709 Orbit \u548c shell \u8bfb\u5f97\u5230)\u3002
 * - \u5173\u6389\u65f6\u5fd8\u6389\u4ee4\u724c(\u4e0b\u6b21\u6253\u5f00\u6362\u65b0\u7684)\u3001\u5220\u6389\u8fde\u63a5\u4fe1\u606f\u6587\u4ef6\u3002
 * - \u4e0d\u8de8\u91cd\u542f:\u5f00\u5173\u8bb0\u7740\u662f\u54ea\u6b21\u5f00\u673a([bootId])\u6253\u5f00\u7684,\u6362\u4e86\u4e00\u6b21\u5f00\u673a\u5c31\u5f53\u5173\u7740,\u987a\u624b\u6e05\u6389\u4e0a\u6b21\u7559\u4e0b\u7684\u6587\u4ef6\u3002
 *
 * \u4ee4\u724c\u540c\u65f6\u4ee5\u660e\u6587\u5199\u5728\u8fde\u63a5\u4fe1\u606f\u6587\u4ef6\u91cc(\u7535\u8111\u8981\u8bfb),\u6240\u4ee5 App \u81ea\u5df1\u7684\u79c1\u6709\u76ee\u5f55\u91cc\u4e5f\u5b58\u660e\u6587,\u4e0d\u53e6\u52a0\u5bc6\u3002
 */
class McpUsbSettings(
    private val dir: File,
    private val bootId: () -> String,
    private val infoFile: () -> File?,
    private val random: SecureRandom = SecureRandom(),
    migrateTaskOwner: (String) -> Unit = {},
) {
    private val file = File(dir, "mcp-usb.json")
    private val _enabled = MutableStateFlow(false)
    @Volatile private var token: String? = null

    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    init {
        val o = runCatching { Json.parseToJsonElement(file.readText()) as? JsonObject }.getOrNull()
        val boot = (o?.get("boot") as? JsonPrimitive)?.content
        val t = (o?.get("token") as? JsonPrimitive)?.content?.takeIf { it.length >= MIN_TOKEN }
        // \u65e7\u7248\u7528\u4ee4\u724c\u6458\u8981\u4f5c\u4e3a\u5f52\u5c5e\uff0c\u5728\u6e05\u9664\u4e0a\u6b21\u5f00\u673a\u7684\u4ee4\u724c\u524d\u5148\u8fc1\u79fb\u5b83\u7684\u4efb\u52a1\u3002
        if (t != null) migrateTaskOwner(RemoteOwnership.of(t))
        if (boot != null && boot == bootId() && t != null) {
            token = t
            _enabled.value = true
        } else {
            file.delete()
            runCatching { infoFile()?.delete() }
        }
    }

    /** \u5f00\u7740\u65f6\u7684\u4ee4\u724c;\u5173\u7740\u4e3a null\u3002 */
    fun token(): String? = token

    /** \u6253\u5f00;\u5df2\u7ecf\u5f00\u7740\u5c31\u6cbf\u7528\u539f\u6765\u7684\u4ee4\u724c\u3002\u8fd4\u56de\u6b64\u523b\u7684\u4ee4\u724c\u3002 */
    @Synchronized fun enable(): String {
        token?.let { return it }
        val t = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))
        dir.mkdirs()
        val tmp = File(dir, file.name + ".tmp")
        tmp.writeText(buildJsonObject { put("boot", bootId()); put("token", t) }.toString())
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        token = t
        _enabled.value = true
        return t
    }

    /** \u5173\u6389:\u4ee4\u724c\u5f53\u573a\u4f5c\u5e9f,\u8fde\u63a5\u4fe1\u606f\u6587\u4ef6\u5220\u6389\u3002 */
    @Synchronized fun disable() {
        token = null
        _enabled.value = false
        file.delete()
        unpublish()
    }

    /** \u76d1\u542c\u8d77\u6765\u4e86:\u628a\u8fde\u63a5\u4fe1\u606f\u5199\u7ed9\u7535\u8111(\u5148\u5199\u4e34\u65f6\u6587\u4ef6\u518d\u6539\u540d,\u7535\u8111\u6b63\u5728\u8bfb\u65f6\u4e0d\u4f1a\u8bfb\u5230\u534a\u622a)\u3002\u5173\u7740\u65f6\u4ec0\u4e48\u4e5f\u4e0d\u505a\u3002 */
    @Synchronized fun publish(port: Int) {
        val t = token ?: return
        val f = infoFile() ?: return
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(McpUsb.info(port, t, bootId()))
        if (!tmp.renameTo(f)) {
            f.delete()
            check(tmp.renameTo(f)) { "rename failed" }
        }
    }

    /** \u6ca1\u5728\u76d1\u542c(\u6ca1\u5f00\u8d77\u6765\u3001\u5173\u4e86):\u5220\u6389\u8fde\u63a5\u4fe1\u606f\u6587\u4ef6,\u7535\u8111\u90a3\u8fb9\u7684\u811a\u672c\u5c31\u77e5\u9053\u6ca1\u5f00\u6210\u3002 */
    @Synchronized fun unpublish() {
        runCatching { infoFile()?.delete() }
    }

    private companion object {
        const val MIN_TOKEN = 32
    }
}
