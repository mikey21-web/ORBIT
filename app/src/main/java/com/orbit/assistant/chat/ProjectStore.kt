package com.orbit.assistant.chat

import android.content.Context
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * \u9879\u76ee\u5206\u7ec4:\u4e00\u7ec4\u5171\u7528\u540c\u4e00\u4e2a\u6c99\u7bb1\u5de5\u4f5c\u533a\u7684\u5bf9\u8bdd\u3002
 * v1 \u53ea\u4fdd\u7559\u6838\u5fc3\u6807\u8bc6\u3001\u540d\u5b57\u548c\u65f6\u95f4\u6233;\u66f4\u591a\u914d\u7f6e(\u9ed8\u8ba4\u4eba\u683c\u3001\u9879\u76ee\u8bf4\u660e)\u4ee5\u540e\u6309\u53ef\u9009\u5b57\u6bb5\u52a0\u8fdb JSON\u3002
 */
@Serializable
data class Project(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

@Serializable
private data class ProjectFile(val version: Int = 1, val projects: List<Project> = emptyList())

/**
 * \u9879\u76ee\u5217\u8868:`files/projects/projects-v1.json`\u3002\u539f\u5b50\u5199\u3001\u5e26\u7248\u672c\u53f7,\u8bfb\u4e0d\u61c2\u65f6\u628a\u539f\u6587\u4ef6\u53e6\u5b58\u6210 `.bad-<\u65f6\u95f4>` \u5e76\u5f53\u7a7a\u5217\u8868\u3002
 * \u540c\u4e00\u8fdb\u7a0b\u4e00\u4efd,\u7531 [com.orbit.assistant.OrbitApp] \u7ed9\u51fa\u3002
 */
class ProjectStore(
    private val dir: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    constructor(context: Context) : this(File(context.filesDir, "projects"))

    private val file = File(dir, "projects-v1.json")
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private val _projects = MutableStateFlow(load())
    val projects: StateFlow<List<Project>> = _projects.asStateFlow()
    private val _deletions = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val deletions: SharedFlow<String> = _deletions.asSharedFlow()

    fun get(id: String?): Project? = id?.takeIf(Companion::isValidId)?.let { key -> _projects.value.firstOrNull { it.id == key } }

    @Synchronized
    fun create(name: String): Result<Project> = runCatching {
        val trimmed = normalizeName(name)
        val now = clock()
        val project = Project(
            id = UUID.randomUUID().toString(),
            name = trimmed,
            createdAt = now,
            updatedAt = now,
        )
        validate(project)
        save(_projects.value + project)
        project
    }

    @Synchronized
    fun rename(id: String, name: String): Result<Project> = runCatching {
        require(isValidId(id)) { "invalid project id" }
        val trimmed = normalizeName(name)
        val existing = _projects.value.firstOrNull { it.id == id } ?: error("project not found")
        val next = existing.copy(name = trimmed, updatedAt = clock())
        validate(next)
        save(_projects.value.map { if (it.id == id) next else it })
        next
    }

    @Synchronized
    fun delete(id: String): Boolean {
        val existing = get(id) ?: return false
        val next = _projects.value.filterNot { it.id == existing.id }
        return runCatching { save(next); _deletions.tryEmit(existing.id); true }.getOrDefault(false)
    }

    private fun normalizeName(raw: String): String = raw.trim().also {
        require(it.isNotEmpty()) { "name is required" }
        require(it.length <= MAX_NAME) { "name is too long" }
    }

    private fun validate(project: Project) {
        require(isValidId(project.id)) { "invalid project id" }
        require(project.name.isNotBlank()) { "name is required" }
        require(project.name.length <= MAX_NAME) { "name is too long" }
    }

    @Synchronized
    private fun save(list: List<Project>) {
        dir.mkdirs()
        val text = json.encodeToString(ProjectFile(projects = list))
        val tmp = File(dir, "${file.name}.tmp")
        tmp.writeText(text)
        try {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Exception) {
            if (!tmp.renameTo(file)) {
                file.writeText(text)
                tmp.delete()
            }
        }
        _projects.value = list
    }

    private fun load(): List<Project> {
        if (!file.isFile) return emptyList()
        return runCatching {
            json.decodeFromString<ProjectFile>(file.readText())
                .projects
                .filter { isValidId(it.id) && it.name.isNotBlank() }
                .distinctBy { it.id }
        }.getOrElse {
            // \u8bfb\u4e0d\u61c2\u7684\u65e7\u6587\u4ef6\u7559\u7740,\u522b\u88ab\u4e0b\u4e00\u6b21\u4fdd\u5b58\u76f4\u63a5\u76d6\u6389
            runCatching { file.renameTo(File(dir, "${file.name}.bad-${clock()}")) }
            emptyList()
        }
    }

    companion object {
        const val MAX_NAME = 80
        private val ID = Regex("[A-Za-z0-9_-]{1,64}")

        fun isValidId(id: String?): Boolean = id != null && ID.matches(id)
    }
}
