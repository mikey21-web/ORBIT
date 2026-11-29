package com.orbit.assistant.settings

import com.orbit.assistant.core.prompt.PersonaPrompt
import com.orbit.assistant.core.prompt.PersonaStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * \u4e00\u4efd\u4eba\u683c:\u540d\u5b57\u3001\u7b80\u4ecb\u3001\u4e00\u7ec4\u9009\u9879\u548c\u4e00\u6bb5\u63d0\u793a\u8bcd\u6b63\u6587\u3002\u9009\u9879\u548c\u6b63\u6587\u7531 [com.orbit.assistant.core.prompt.PersonaPrompt] \u62fc\u8fdb\u7cfb\u7edf\u63d0\u793a\u8bcd,
 * \u56fa\u5b9a\u5934\u5c3e\u7531\u4ee3\u7801\u5199\u6b7b\u3002\u4eba\u683c\u4e0d\u5e26\u5de5\u5177\u3001\u6743\u9650\u3001\u8bb0\u5fc6\u6216\u6a21\u578b,\u4e5f\u4e0d\u53c2\u4e0e\u5b83\u4eec\u7684\u9009\u62e9\u3002
 */
@Serializable
data class Persona(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val prompt: String,
    /** \u754c\u9762\u4e0a\u9009\u7684\u9009\u9879;\u65e7\u6587\u4ef6\u91cc\u6ca1\u6709\u8fd9\u4e00\u9879\u65f6\u5168\u662f\u9ed8\u8ba4\u503c\u3002 */
    val style: PersonaStyle = PersonaStyle.DEFAULT,
    /** \u79f0\u547c:\u52a9\u7406\u7684\u81ea\u79f0;\u7a7a\u7740\u5c31\u662f\u9ed8\u8ba4\u7684 Orbit\u3002\u8fdb\u63d0\u793a\u8bcd\u524d\u7531 [PersonaPrompt.nickname] \u6e05\u6d17\u3002 */
    val nickname: String = "",
    /** \u6bcf\u6b21\u4fdd\u5b58 +1;v1 \u53ea\u4fdd\u7559\u6700\u65b0\u6b63\u6587,\u65e7\u4fee\u8ba2\u4e0d\u4fdd\u7559\u3002 */
    val revision: Int = 1,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    /** v1 \u4e0d\u53d1\u5185\u7f6e\u793a\u4f8b;\u5b57\u6bb5\u9884\u7559\u7ed9\u4ee5\u540e\u968f\u5305\u53d1\u5e03\u3002 */
    val builtin: Boolean = false,
)

/** \u8fd9\u4e00\u5957\u7684\u81ea\u79f0:\u6e05\u6d17\u8fc7\u7684\u79f0\u547c,\u6ca1\u586b\u5c31\u662f Orbit\u3002 */
val Persona.assistant: String get() = PersonaPrompt.nickname(nickname)

/** \u8fd9\u4e00\u5957\u5b9e\u9645\u4e0a\u4ec0\u4e48\u90fd\u4e0d\u6539:\u9009\u9879\u5168\u9ed8\u8ba4\u3001\u6ca1\u6709\u6307\u4ee4\u3001\u79f0\u547c\u4e5f\u662f\u9ed8\u8ba4\u7684\u3002 */
val Persona.changesNothing: Boolean
    get() = style.isDefault && prompt.isBlank() && assistant == PersonaPrompt.DEFAULT_NICKNAME

@Serializable
private data class PersonaFile(
    val version: Int = 1,
    val personas: List<Persona> = emptyList(),
    /** \u8bbe\u7f6e\u91cc\u9009\u7684\u3001\u73b0\u5728\u5728\u7528\u7684\u90a3\u4e00\u5957\u7684 id;\u6ca1\u6709\u4e3a null(\u65e7\u6587\u4ef6\u6ca1\u6709\u8fd9\u4e00\u9879,\u7b49\u4e8e\u6ca1\u6709\u5728\u7528\u7684)\u3002 */
    val active: String? = null,
)

/**
 * \u4eba\u683c\u8bbe\u7f6e:`files/settings/personas.json`\u3002\u539f\u5b50\u5199\u3001\u5e26\u7248\u672c\u53f7,\u8bfb\u4e0d\u61c2\u65f6\u628a\u539f\u6587\u4ef6\u53e6\u5b58\u6210 `.bad-<\u65f6\u95f4>` \u5e76\u5f53\u7a7a\u5217\u8868\u3002
 * \u9664\u4e86\u4eba\u683c\u5217\u8868,\u8fd8\u8bb0\u7740\u8bbe\u7f6e\u91cc\u9009\u7684\u300c\u5728\u7528\u7684\u90a3\u4e00\u5957\u300d([activeId]);\u5b83\u548c\u5217\u8868\u5728\u540c\u4e00\u6b21\u5199\u76d8\u91cc\u4e00\u8d77\u843d\u4e0b,
 * \u6240\u4ee5\u4e0d\u4f1a\u51fa\u73b0\u5728\u7528\u7684\u6307\u5411\u4e00\u4e2a\u5df2\u7ecf\u4e0d\u5728\u7684\u4eba\u683c\u3002
 * \u4e0d\u542b\u5bc6\u94a5,\u4e0d\u52a0\u5bc6;\u540c\u4e00\u8fdb\u7a0b\u4e00\u4efd,\u7531 [com.orbit.assistant.OrbitApp] \u7ed9\u51fa\u3002
 */
class PersonaStore(private val dir: File) {
    private val file = File(dir, "personas.json")
    // coerceInputValues:\u9009\u9879\u91cc\u4e0d\u8ba4\u8bc6\u7684\u53d6\u503c(\u4ee5\u540e\u7684\u7248\u672c\u3001\u624b\u6539\u7684\u6587\u4ef6)\u6309\u9ed8\u8ba4\u8bfb,\u4e0d\u8ba9\u6574\u4efd\u6587\u4ef6\u88ab\u5f53\u6210\u574f\u6587\u4ef6
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
    private val _personas: MutableStateFlow<List<Persona>>
    private val _activeId: MutableStateFlow<String?>

    init {
        val loaded = load()
        _personas = MutableStateFlow(loaded.personas)
        _activeId = MutableStateFlow(loaded.active)
    }

    val personas: StateFlow<List<Persona>> = _personas.asStateFlow()

    /** \u8bbe\u7f6e\u91cc\u9009\u7684\u5728\u7528\u7684\u90a3\u4e00\u5957\u7684 id;\u6ca1\u6709\u9009\u3001\u6216\u9009\u7684\u90a3\u4e00\u5957\u88ab\u5220\u4e86\u4e3a null\u3002 */
    val activeId: StateFlow<String?> = _activeId.asStateFlow()

    /** \u5728\u7528\u7684\u90a3\u4e00\u5957;\u6ca1\u6709\u4e3a null(Orbit \u6309\u5e73\u5e38\u7684\u65b9\u5f0f\u8bf4\u8bdd)\u3002 */
    fun active(): Persona? = get(_activeId.value)

    /** \u9009\u7528\u4e00\u5957([id] \u5fc5\u987b\u5728\u5217\u8868\u91cc),\u6216\u4f20 null \u56de\u5230\u6ca1\u6709\u5728\u7528\u7684\u3002\u5199\u8fdb\u53bb\u4e86\u8fd4\u56de true\u3002 */
    @Synchronized fun setActive(id: String?): Boolean {
        if (id != null && get(id) == null) return false
        if (id == _activeId.value) return true
        return runCatching { save(_personas.value, id); true }.getOrDefault(false)
    }

    fun get(id: String?): Persona? = id?.takeIf(ID::matches)?.let { key -> _personas.value.firstOrNull { it.id == key } }

    @Synchronized fun add(
        name: String, description: String, prompt: String, style: PersonaStyle = PersonaStyle.DEFAULT,
    ): Result<Persona> = runCatching {
        val now = System.currentTimeMillis()
        val persona = Persona(
            name = name.trim(), description = description.trim(), prompt = prompt.trim(), style = style,
            createdAt = now, updatedAt = now,
        )
        validate(persona)
        checkRoom()
        save(_personas.value + persona)
        persona
    }

    /**
     * \u6539\u5728\u7528\u7684\u90a3\u4e00\u5957,\u5f53\u573a\u5199\u4e0b\u53bb\u3002\u8fd8\u6ca1\u6709\u5728\u7528\u7684\u65f6,\u7528 [defaultName] \u65b0\u5efa\u4e00\u5957\u5e76\u8bbe\u4e3a\u5728\u7528(\u540c\u4e00\u6b21\u5199\u76d8),
     * \u7528\u6237\u4e0d\u7528\u5148\u300c\u5efa\u4e00\u4e2a\u4eba\u683c\u300d\u518d\u8c03;\u4f46\u6539\u5b8c\u4ecd\u7136\u4ec0\u4e48\u90fd\u4e0d\u6539\u53d8(\u9009\u9879\u5168\u9ed8\u8ba4\u3001\u6307\u4ee4\u4e3a\u7a7a\u3001\u79f0\u547c\u662f\u9ed8\u8ba4\u7684)\u65f6\u4e0d\u5efa,\u514d\u5f97\u7559\u4e0b\u4e00\u5957\u7a7a\u7684\u3002
     */
    @Synchronized fun editActive(defaultName: String, change: (Persona) -> Persona): Result<Persona> = runCatching {
        val current = active()
        if (current != null) return@runCatching update(change(current)).getOrThrow()
        val now = System.currentTimeMillis()
        val created = change(Persona(name = defaultName.trim().take(PersonaPrompt.MAX_NAME), prompt = "", createdAt = now, updatedAt = now))
        if (created.changesNothing) return@runCatching created
        validate(created)
        checkRoom()
        save(_personas.value + created, created.id)
        created
    }

    /** \u65b0\u5efa\u4e00\u5957\u5168\u9ed8\u8ba4\u7684\u5e76\u8bbe\u4e3a\u5728\u7528:\u7528\u6237\u65b0\u5efa\u5c31\u662f\u4e3a\u4e86\u9a6c\u4e0a\u53bb\u8c03,\u5168\u9ed8\u8ba4\u7684\u4e00\u5957\u4e0d\u4f1a\u8ba9 Orbit \u53d8\u6837\u3002 */
    @Synchronized fun create(name: String): Result<Persona> = runCatching {
        val now = System.currentTimeMillis()
        val persona = Persona(name = name.trim(), prompt = "", createdAt = now, updatedAt = now)
        validate(persona)
        checkRoom()
        save(_personas.value + persona, persona.id)
        persona
    }

    @Synchronized fun rename(id: String, name: String): Result<Persona> = runCatching {
        update((get(id) ?: error("persona not found")).copy(name = name.trim())).getOrThrow()
    }

    @Synchronized fun update(persona: Persona): Result<Persona> = runCatching {
        validate(persona)
        val existing = _personas.value.firstOrNull { it.id == persona.id } ?: error("persona not found")
        // \u5185\u5bb9\u6ca1\u53d8\u5c31\u4e0d\u5199\u3001\u4e0d\u6da8\u4fee\u8ba2\u53f7(\u754c\u9762\u4e0a\u70b9\u4e86\u73b0\u5728\u5df2\u7ecf\u9009\u7740\u7684\u90a3\u4e00\u6863)
        if (persona.copy(revision = existing.revision, createdAt = existing.createdAt, updatedAt = existing.updatedAt, builtin = existing.builtin) == existing) {
            return@runCatching existing
        }
        val next = persona.copy(
            revision = existing.revision + 1,
            createdAt = existing.createdAt,
            updatedAt = System.currentTimeMillis(),
            builtin = existing.builtin,
        )
        save(_personas.value.map { if (it.id == persona.id) next else it })
        next
    }

    /** \u590d\u5236\u4e00\u4efd,\u540d\u79f0\u7531\u754c\u9762\u7ed9(\u5404\u8bed\u8a00\u7684\u300c\u526f\u672c\u300d\u5199\u6cd5\u4e0d\u4e00\u6837),\u592a\u957f\u5c31\u622a;\u590d\u5236\u51fa\u6765\u7684\u4e0d\u662f\u5728\u7528\u7684\u3002 */
    @Synchronized fun duplicate(id: String, name: (String) -> String = { "$it (copy)" }): Result<Persona> = runCatching {
        val source = get(id) ?: error("persona not found")
        val now = System.currentTimeMillis()
        val copy = source.copy(
            id = UUID.randomUUID().toString(), name = name(source.name).trim().take(PersonaPrompt.MAX_NAME),
            revision = 1, createdAt = now, updatedAt = now, builtin = false,
        )
        validate(copy)
        checkRoom()
        save(_personas.value + copy)
        copy
    }

    @Synchronized fun delete(id: String): Boolean {
        val existing = get(id) ?: return false
        if (existing.builtin) return false
        val next = _personas.value.filterNot { it.id == id }
        // \u5220\u7684\u6b63\u662f\u5728\u7528\u7684\u90a3\u4e00\u5957:\u540c\u4e00\u6b21\u5199\u76d8\u91cc\u628a\u5728\u7528\u7684\u6e05\u6389
        return runCatching { save(next, _activeId.value.takeIf { it != id }); true }.getOrDefault(false)
    }

    private fun checkRoom() = check(_personas.value.size < MAX_PERSONAS) { "too many personas" }

    private fun validate(persona: Persona) {
        require(ID.matches(persona.id)) { "invalid persona id" }
        require(persona.name.isNotBlank()) { "name is required" }
        require(persona.name.length <= PersonaPrompt.MAX_NAME) { "name is too long" }
        require(persona.description.length <= MAX_DESCRIPTION) { "description is too long" }
        require(persona.prompt.length <= PersonaPrompt.MAX_PROMPT_CHARS) { "prompt is too long" }
        require(PersonaPrompt.nicknameAccepted(persona.nickname)) { "nickname has characters that cannot be used" }
    }

    @Synchronized private fun save(list: List<Persona>, active: String? = _activeId.value) {
        dir.mkdirs()
        val text = json.encodeToString(PersonaFile(personas = list, active = active))
        val tmp = File(dir, "${file.name}.tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(file)) {
            file.writeText(text)
            tmp.delete()
        }
        _personas.value = list
        _activeId.value = active
    }

    private class Loaded(val personas: List<Persona>, val active: String?)

    private fun load(): Loaded {
        if (!file.isFile) return Loaded(emptyList(), null)
        return runCatching {
            val stored = json.decodeFromString<PersonaFile>(file.readText())
            val personas = stored.personas.filter { ID.matches(it.id) }
            // \u5728\u7528\u7684\u5fc5\u987b\u6307\u5411\u5217\u8868\u91cc\u8fd8\u5728\u7684\u4e00\u5957(\u624b\u6539\u7684\u6587\u4ef6\u3001\u65e7\u7248\u672c\u7559\u4e0b\u7684\u60ac\u7a7a id \u90fd\u5f53\u6ca1\u6709)
            Loaded(personas, stored.active?.takeIf { id -> personas.any { it.id == id } })
        }.getOrElse {
            // \u8bfb\u4e0d\u61c2\u7684\u65e7\u6587\u4ef6\u7559\u7740,\u522b\u88ab\u4e0b\u4e00\u6b21\u4fdd\u5b58\u76f4\u63a5\u76d6\u6389
            runCatching { file.renameTo(File(dir, "${file.name}.bad-${System.currentTimeMillis()}")) }
            Loaded(emptyList(), null)
        }
    }

    companion object {
        const val MAX_DESCRIPTION = 160
        /** \u6700\u591a\u5b58\u8fd9\u4e48\u591a\u5957;\u591f\u7528,\u53c8\u4e0d\u81f3\u4e8e\u8ba9\u5217\u8868\u6ca1\u6cd5\u770b\u3002 */
        const val MAX_PERSONAS = 20
        private val ID = Regex("[A-Za-z0-9_-]{1,64}")

        fun isValidId(id: String?): Boolean = id != null && ID.matches(id)
    }
}
