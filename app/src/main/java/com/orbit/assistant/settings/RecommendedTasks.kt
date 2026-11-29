package com.orbit.assistant.settings

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.io.IOException
import java.util.UUID

/** \u9996\u9875\u4e0a\u7684\u4e00\u6761\u63a8\u8350\u4efb\u52a1\u3002\u70b9\u5b83\u53ea\u628a [prompt] \u586b\u8fdb\u8f93\u5165\u6846,\u4e0d\u81ea\u52a8\u53d1\u9001\u3002 */
data class RecommendedTask(val id: String, val title: String, val prompt: String, val fillIn: Boolean = false)

/** \u4fdd\u5b58\u6ca1\u901a\u8fc7\u65f6\u7684\u539f\u56e0\u3002\u754c\u9762\u53ea\u5728\u5199\u5165\u6210\u529f\u540e\u6539\u5217\u8868\u3002 */
enum class RecommendedTaskError { BlankTitle, BlankPrompt, TooLong, TooMany, TooManyFields, SaveFailed, Unreadable }

/**
 * \u9996\u9875\u63a8\u8350\u4efb\u52a1\u3002\u548c\u5185\u7f6e\u793a\u4f8b\u662f\u540c\u4e00\u4efd\u5217\u8868:\u6587\u4ef6\u8fd8\u4e0d\u5b58\u5728\u65f6\u7528 [ensureLoaded] \u4f20\u5165\u7684\u5185\u5bb9\u521d\u59cb\u5316\u4e00\u6b21,
 * \u4e4b\u540e\u7528\u6237\u7684\u589e\u5220\u6539\u5c31\u662f\u8fd9\u4efd\u5217\u8868\u672c\u8eab\u3002\u7a7a\u5217\u8868\u4e5f\u8981\u5199\u8fdb\u6587\u4ef6,\u907f\u514d\u4e0b\u6b21\u542f\u52a8\u628a\u5220\u6389\u7684\u9ed8\u8ba4\u4efb\u52a1\u52a0\u56de\u6765\u3002
 * \u6587\u4ef6\u8bfb\u4e0d\u51fa\u6765\u65f6\u4e0d\u8986\u76d6\u539f\u6587\u4ef6,\u8981\u7b49\u7528\u6237\u660e\u786e\u6e05\u7a7a\u3002
 */
class RecommendedTaskStore(private val file: File, private val ids: () -> String = { UUID.randomUUID().toString() }) {
    private val _tasks = MutableStateFlow<List<RecommendedTask>>(emptyList())
    private val _unreadable = MutableStateFlow(false)
    private var loaded = false
    private var attempted = false

    val tasks: StateFlow<List<RecommendedTask>> = _tasks.asStateFlow()

    /** \u5df2\u6709\u6587\u4ef6\u8bfb\u4e0d\u51fa\u6765\u3002\u6b64\u65f6\u4e0d\u80fd\u589e\u5220\u6539,\u907f\u514d\u7528\u7a7a\u5217\u8868\u76d6\u6389\u8fd8\u6ca1\u8bfb\u5230\u7684\u5185\u5bb9\u3002 */
    val unreadable: StateFlow<Boolean> = _unreadable.asStateFlow()

    /**
     * \u7b2c\u4e00\u6b21\u6253\u5f00\u65f6\u8f7d\u5165\u5217\u8868:\u6587\u4ef6\u8fd8\u6ca1\u6709\u65f6\u7528 [seed] \u521d\u59cb\u5316\u4e00\u6b21\u3002\u5df2\u6709\u5217\u8868\u65f6\u628a\u7528\u6237\u6ca1\u52a8\u8fc7\u7684\u3001
     * \u5df2\u7ecf\u4e0b\u7ebf\u4e0d\u518d\u5185\u7f6e\u7684\u793a\u4f8b([retired])\u5254\u6389;\u6539\u8fc7\u6807\u9898\u6216\u63d0\u793a\u8bcd\u7684\u3001\u81ea\u5df1\u52a0\u7684\u4e00\u6761\u4e0d\u52a8\u3002
     */
    @Synchronized
    fun ensureLoaded(retired: () -> List<Pair<String, String>> = { emptyList() }, seed: () -> List<Pair<String, String>>) {
        if (loaded || attempted) return
        attempted = true
        when (val read = read()) {
            Read.Missing -> {
                val seeded = seed().mapNotNull { (title, prompt) ->
                    (normalize(title, prompt) as? Normalized.Ok)?.let { RecommendedTask(ids(), it.title, it.prompt) }
                }
                if (write(seeded)) publish(seeded)
            }
            is Read.Ok -> {
                val gone = retired().toSet()
                publish(if (gone.isEmpty()) read.tasks else read.tasks.filterNot { (it.title to it.prompt) in gone })
            }
            Read.Corrupt, Read.Failed -> {
                _tasks.value = emptyList()
                _unreadable.value = true
                loaded = true
            }
        }
    }

    @Synchronized
    fun add(title: String, prompt: String, fillIn: Boolean = false): RecommendedTaskError? {
        guard()?.let { return it }
        val text = normalize(title, prompt)
        if (text is Normalized.Invalid) return text.error
        if (_tasks.value.size >= MAX_TASKS) return RecommendedTaskError.TooMany
        val ok = text as Normalized.Ok
        if (fillIn && TaskTemplate.fields(ok.prompt).size > TaskTemplate.MAX_FIELDS) return RecommendedTaskError.TooManyFields
        return commit(_tasks.value + RecommendedTask(ids(), ok.title, ok.prompt, fillIn))
    }

    @Synchronized
    fun update(id: String, title: String, prompt: String, fillIn: Boolean? = null): RecommendedTaskError? {
        guard()?.let { return it }
        val text = normalize(title, prompt)
        if (text is Normalized.Invalid) return text.error
        val index = _tasks.value.indexOfFirst { it.id == id }
        if (index < 0) return null
        val ok = text as Normalized.Ok
        val enabled = fillIn ?: _tasks.value[index].fillIn
        if (enabled && TaskTemplate.fields(ok.prompt).size > TaskTemplate.MAX_FIELDS) return RecommendedTaskError.TooManyFields
        return commit(_tasks.value.mapIndexed { i, task -> if (i == index) task.copy(title = ok.title, prompt = ok.prompt, fillIn = enabled) else task })
    }

    @Synchronized
    fun delete(id: String): RecommendedTaskError? {
        guard()?.let { return it }
        if (_tasks.value.none { it.id == id }) return null
        return commit(_tasks.value.filterNot { it.id == id })
    }

    /** \u6309\u62d6\u52a8\u5f00\u59cb\u65f6\u770b\u5230\u7684\u5b8c\u6574 ID \u5217\u8868\u6392\u5e8f\uff0c\u907f\u514d\u5e76\u53d1\u589e\u5220\u65f6\u4e22\u5931\u4efb\u52a1\u3002 */
    @Synchronized
    fun reorder(ids: List<String>): RecommendedTaskError? {
        guard()?.let { return it }
        val current = _tasks.value
        if (ids.size != current.size || ids.toSet() != current.map { it.id }.toSet()) return RecommendedTaskError.SaveFailed
        val byId = current.associateBy { it.id }
        val reordered = ids.map { byId.getValue(it) }
        return if (reordered == current) null else commit(reordered)
    }

    /** \u7528\u6237\u660e\u786e\u4e0d\u8981\u8bfb\u4e0d\u51fa\u6765\u7684\u65e7\u6587\u4ef6\u65f6,\u6362\u6210\u7a7a\u5217\u8868\u3002 */
    @Synchronized
    fun discardUnreadable(): RecommendedTaskError? {
        if (!_unreadable.value) return null
        return commit(emptyList())
    }

    private fun guard(): RecommendedTaskError? = when {
        _unreadable.value -> RecommendedTaskError.Unreadable
        !loaded && file.exists() -> RecommendedTaskError.Unreadable
        else -> null
    }

    private fun publish(tasks: List<RecommendedTask>) {
        _tasks.value = tasks
        _unreadable.value = false
        loaded = true
    }

    private fun commit(tasks: List<RecommendedTask>): RecommendedTaskError? {
        if (!write(tasks)) return RecommendedTaskError.SaveFailed
        publish(tasks)
        return null
    }

    private fun read(): Read {
        if (!file.exists()) return Read.Missing
        if (!file.isFile) return Read.Failed
        return try {
            val array = Json.parseToJsonElement(file.readText()) as? JsonArray ?: return Read.Corrupt
            val tasks = array.mapNotNull { element ->
                val o = element as? JsonObject ?: return@mapNotNull null
                val id = text(o, "id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val title = text(o, "title")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val prompt = text(o, "prompt")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                RecommendedTask(id, title, prompt, (o["fillIn"] as? JsonPrimitive)?.booleanOrNull == true)
            }.distinctBy { it.id }
            Read.Ok(tasks)
        } catch (_: SerializationException) {
            Read.Corrupt
        } catch (_: IOException) {
            Read.Failed
        }
    }

    private fun write(tasks: List<RecommendedTask>): Boolean {
        val parent = file.parentFile ?: return false
        if (!parent.isDirectory && !parent.mkdirs()) return false
        return try {
            val json = JsonArray(tasks.map { task ->
                buildJsonObject {
                    put("id", task.id)
                    put("title", task.title)
                    put("prompt", task.prompt)
                    if (task.fillIn) put("fillIn", true)
                }
            }).toString()
            // \u5148\u5199\u4e34\u65f6\u6587\u4ef6\u518d\u6539\u540d,\u5199\u5230\u4e00\u534a\u88ab\u6740\u4e0d\u4f1a\u7559\u4e0b\u534a\u4e2a\u6587\u4ef6\u3002\u76ee\u6807\u5df2\u5b58\u5728\u65f6\u6539\u540d\u4f1a\u5931\u8d25,\u8fd9\u65f6\u518d\u8986\u76d6\u5199\u3002
            val tmp = File(parent, "${file.name}.tmp")
            tmp.writeText(json)
            if (!tmp.renameTo(file)) {
                file.writeText(json)
                tmp.delete()
            }
            file.isFile
        } catch (_: IOException) {
            false
        }
    }

    private sealed interface Read {
        data object Missing : Read
        data class Ok(val tasks: List<RecommendedTask>) : Read
        data object Corrupt : Read
        data object Failed : Read
    }

    private sealed interface Normalized {
        data class Ok(val title: String, val prompt: String) : Normalized
        data class Invalid(val error: RecommendedTaskError) : Normalized
    }

    companion object {
        const val FILE = "recommended-tasks-v2.json"
        const val TITLE_MAX = 500
        const val PROMPT_MAX = 8_000
        const val MAX_TASKS = 50

        private fun text(o: JsonObject, key: String) = (o[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

        /** \u53ea\u53bb\u6389\u9996\u5c3e\u7a7a\u767d\u6765\u5224\u65ad\u7a7a;\u4e2d\u95f4\u7684\u7a7a\u683c\u548c\u6362\u884c\u7559\u7740\u3002 */
        private fun normalize(title: String, prompt: String): Normalized {
            val t = title.trim()
            val p = prompt.trim()
            return when {
                t.isEmpty() -> Normalized.Invalid(RecommendedTaskError.BlankTitle)
                p.isEmpty() -> Normalized.Invalid(RecommendedTaskError.BlankPrompt)
                t.codePointCount(0, t.length) > TITLE_MAX || p.codePointCount(0, p.length) > PROMPT_MAX ->
                    Normalized.Invalid(RecommendedTaskError.TooLong)
                else -> Normalized.Ok(t, p)
            }
        }
    }
}
