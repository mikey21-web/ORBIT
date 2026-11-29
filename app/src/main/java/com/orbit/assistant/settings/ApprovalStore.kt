package com.orbit.assistant.settings

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

/**
 * \u8be2\u95ee / \u81ea\u4e3b(\u65b0\u4efb\u52a1\u5f00\u5de5\u65f6\u53d6\u5b83),\u5b58\u6210\u4e00\u4e2a\u5c0f JSON \u6587\u4ef6;\u8bfb\u4e0d\u61c2\u6309\u8be2\u95ee\u3002
 * \u5148\u5199\u4e34\u65f6\u6587\u4ef6\u518d\u6539\u540d,\u5199\u4e00\u534a\u65ad\u7535\u4e0d\u4f1a\u7559\u4e0b\u574f\u6587\u4ef6\u3002
 */
class ApprovalStore(private val file: File) {
    private val _autonomous: MutableStateFlow<Boolean>

    init {
        val o = runCatching { Json.parseToJsonElement(file.readText()) as? JsonObject }.getOrNull()
        _autonomous = MutableStateFlow((o?.get("autonomous") as? JsonPrimitive)?.booleanOrNull ?: false)
    }

    /** \u81ea\u4e3b\u6a21\u5f0f:\u6253\u5f00\u65f6\u8fde\u4ed8\u6b3e\u4e5f\u4e0d\u5148\u95ee\u4f60(\u8be2\u95ee\u65f6\u53ea\u6709\u4ed8\u6b3e\u5148\u95ee)\u3002\u6362\u5b83\u8bf7\u8d70 [ApprovalControl.setAutonomous],\u6b63\u5728\u8dd1\u7684\u4efb\u52a1\u624d\u4f1a\u8ddf\u7740\u6362\u3002 */
    val autonomous: StateFlow<Boolean> = _autonomous.asStateFlow()

    @Synchronized fun setAutonomous(on: Boolean) {
        _autonomous.value = on
        save()
    }

    @Synchronized private fun save() {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(buildJsonObject { put("autonomous", _autonomous.value) }.toString())
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}
