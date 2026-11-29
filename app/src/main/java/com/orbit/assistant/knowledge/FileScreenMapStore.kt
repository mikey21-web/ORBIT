package com.orbit.assistant.knowledge

import com.orbit.assistant.core.screen.map.ScreenGraph
import com.orbit.assistant.core.screen.map.ScreenGraphCodec
import com.orbit.assistant.core.screen.map.ScreenMapStore
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * \u5c4f\u56fe\u843d\u76d8\uff1a`<dir>/knowledge/apps/<app>/screens.json`\u3002\u539f\u5b50\u5199\uff08\u4e34\u65f6\u6587\u4ef6 + ATOMIC_MOVE\uff0c\u65e7\u6587\u4ef6\u5728\u65b0\u6587\u4ef6\u5c31\u4f4d\u524d\u4e00\u76f4\u5b8c\u597d\uff09\uff0c
 * \u8bfb\u5931\u8d25/\u635f\u574f\u8fd4\u56de null \u4e0d\u629b\uff08\u5148\u4f8b [com.orbit.assistant.knowledge.FileRouteStore]\uff09\u3002\u5168\u8fdb\u7a0b\u4e00\u628a\u9501\u3002
 */
class FileScreenMapStore(dir: File) : ScreenMapStore {
    private val root = File(dir, "knowledge/apps")

    @Synchronized override fun load(app: String): ScreenGraph? {
        val f = fileOf(app)
        if (!f.isFile) return null
        return runCatching { ScreenGraphCodec.decode(f.readText()) }.getOrNull()
    }

    @Synchronized override fun save(app: String, graph: ScreenGraph) {
        val f = fileOf(app)
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, "${f.name}.tmp")
        tmp.writeText(ScreenGraphCodec.encode(graph))
        runCatching {
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        }.onFailure { tmp.delete() }
    }

    @Synchronized override fun apps(): List<String> =
        root.listFiles { it.isDirectory }?.map { it.name } ?: emptyList()

    private fun fileOf(app: String) = File(root, "${safe(app)}/screens.json")

    companion object {
        private val UNSAFE = Regex("[^A-Za-z0-9._-]")
        private fun safe(s: String) = UNSAFE.replace(s, "_").ifEmpty { "_" }.let { if (it == "." || it == "..") "_" else it }
    }
}
