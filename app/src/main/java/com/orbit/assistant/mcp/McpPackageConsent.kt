package com.orbit.assistant.mcp

import com.orbit.assistant.core.cap.mcp.McpPackageSpec
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * stdio \u5305\u4e0b\u8f7d\u786e\u8ba4:\u540c\u610f\u7ed1\u5b9a\u300c\u5305\u540d + \u7cbe\u786e\u7248\u672c + \u6765\u6e90\u300d(\u6570\u636e\u7c7b\u76f8\u7b49,\u542b\u751f\u6001),\u4efb\u4f55\u4e00\u9879\u53d8\u4e86\u90fd\u8981\u91cd\u65b0\u786e\u8ba4\u3002
 * \u786e\u8ba4\u662f\u6301\u4e45\u7684\u7528\u6237\u51b3\u5b9a:\u4f20\u5165 [file] \u65f6\u5199\u76d8,\u91cd\u88c5 App \u540e\u4ecd\u6709\u6548;\u4e0d\u4f20\u5219\u8fdb\u7a0b\u5185\u6682\u5b58(\u6d4b\u8bd5\u7528)\u3002
 */
class McpPackageConsent(private val file: File? = null) {
    private val accepted = mutableSetOf<McpPackageSpec>()
    private val json = Json { ignoreUnknownKeys = true }

    init {
        file?.let { load(it) }
    }

    fun accepted(spec: McpPackageSpec): Boolean = spec in accepted

    fun accept(spec: McpPackageSpec) {
        accepted += spec
        file?.let { save(it) }
    }

    fun clear() {
        accepted.clear()
        file?.let { save(it) }
    }

    private fun load(f: File) {
        if (!f.isFile) return
        runCatching { json.decodeFromString<List<McpPackageSpec>>(f.readText()) }.getOrNull()
            ?.let { accepted += it }
    }

    private fun save(f: File) {
        f.parentFile?.mkdirs()
        val tmp = File(f.path + ".tmp")
        tmp.writeText(json.encodeToString(accepted.toList()))
        Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}
