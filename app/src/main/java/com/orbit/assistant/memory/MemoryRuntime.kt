package com.orbit.assistant.memory

import android.content.Context
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.core.learn.memory.MemoryItem
import com.orbit.assistant.core.learn.memory.MemoryNote
import com.orbit.assistant.core.learn.memory.MemoryStore
import com.orbit.assistant.core.learn.memory.ProfileStore
import com.orbit.assistant.core.learn.memory.TaskMemoryStore
import com.orbit.assistant.core.learn.skills.SkillNote
import com.orbit.assistant.settings.KeystoreKeyCipher
import com.orbit.assistant.settings.MemorySettings
import com.orbit.assistant.skills.PersonalSkillFiles
import com.orbit.assistant.knowledge.AppKnowledgeFiles
import com.orbit.assistant.knowledge.FileScreenMapStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.security.KeyStore
import java.util.UUID

/** \u4e00\u6b21\u8fd0\u884c\u7ed3\u675f\u540e\u7ed3\u679c\u5361\u7247\u4e0b\u7684\u63d0\u793a;\u6309\u8fd0\u884c\u7f16\u53f7\u6302\u5230\u90a3\u4e00\u95ee\u4e00\u7b54\u4e0a\u3002 */
data class RunNotes(
    val conversationId: String,
    val runId: String,
    val memoryNotes: List<MemoryNote> = emptyList(),
    val usedMemory: List<String> = emptyList(),
    val skillNotes: List<SkillNote> = emptyList(),
)

/** \u6253\u5f00\u300c\u8bb0\u5fc6\u4e0e\u6280\u80fd\u300d\u7684\u8bf7\u6c42(\u7ed3\u679c\u5361\u7247\u4e0a\u70b9\u300c\u770b\u770b\u300d):[draftId] \u662f\u8981\u770b\u7684\u6280\u80fd\u8349\u7a3f\u3002 */
data class MemoryOpen(val draftId: String? = null)

/**
 * \u8bb0\u5fc6\u5b58\u50a8\u3001\u4e2a\u4eba\u6280\u80fd\u3001\u5f00\u5173\u4e0e\u7ed3\u679c\u5361\u7247\u63d0\u793a\u3002\u7531 App \u5efa\u4e00\u4efd\u3001\u7ecf [Owner] \u7ed9\u51fa:\u5e76\u884c\u7684\u51e0\u4e2a\u4efb\u52a1\u5171\u7528\u540c\u4e00\u4e2a [MemoryStore],
 * \u5199\u5165\u7531\u5b83\u81ea\u5df1\u7684\u9501\u4e32\u884c\u3002\u7b2c\u4e00\u6b21\u53d6\u7528\u4f1a\u8bfb\u76d8\u89e3\u5bc6,\u522b\u5728\u4e3b\u7ebf\u7a0b\u4e0a\u8c03\u3002
 */
class MemoryRuntime(context: Context) {
    private val app = context.applicationContext

    private var file: EncryptedMemoryFile? = null
    private var store: MemoryStore? = null
    private var skills: PersonalSkillFiles? = null
    private var settings: MemorySettings? = null
    private var profile: ProfileStore? = null
    private var appKnowledge: AppKnowledgeFiles? = null
    private var screenMaps: FileScreenMapStore? = null
    private var taskMemoryFile: TaskMemoryFile? = null
    private var taskMemory: TaskMemoryStore? = null

    /** \u4efb\u52a1\u6536\u5c3e\u540e\u7684\u5b66\u4e60\u5728\u8fd9\u91cc\u8dd1:\u4e0d\u968f\u670d\u52a1\u9000\u51fa\u800c\u53d6\u6d88\u3002 */
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _notes = MutableStateFlow<Map<String, RunNotes>>(emptyMap())
    /** \u8fd0\u884c\u7f16\u53f7 → \u63d0\u793a;\u754c\u9762\u636e\u6b64\u5728\u7ed3\u679c\u5361\u7247\u4e0b\u663e\u793a\u3002 */
    val notes: StateFlow<Map<String, RunNotes>> = _notes.asStateFlow()

    private val _open = MutableStateFlow<MemoryOpen?>(null)
    val openRequest: StateFlow<MemoryOpen?> = _open.asStateFlow()

    fun requestOpen(o: MemoryOpen?) { _open.value = o }

    fun publish(n: RunNotes) = _notes.update { it + (n.runId to n) }

    /**
     * \u8bb0\u5fc6\u6761\u76ee,\u7ed9\u7ed3\u679c\u5361\u7247\u73b0\u53d6\u63d0\u793a\u6587\u5b57\u3002\u7b2c\u4e00\u6b21\u53d6\u7528\u65f6\u5728\u540e\u53f0\u8bfb\u76d8\u89e3\u5bc6,\u8bfb\u51fa\u4e4b\u524d\u662f\u7a7a\u7684;
     * \u4e4b\u540e\u8ddf\u7740\u5b58\u50a8\u53d8\u3002
     */
    fun items(): StateFlow<List<MemoryItem>> {
        val out = MutableStateFlow<List<MemoryItem>>(emptyList())
        scope.launch(Dispatchers.IO) { runCatching { store() }.getOrNull()?.items?.collect { out.value = it } }
        return out.asStateFlow()
    }

    @Synchronized fun file(): EncryptedMemoryFile =
        file ?: EncryptedMemoryFile(app.filesDir, KeystoreKeyCipher(KEY_ALIAS), System::currentTimeMillis).also { file = it }

    @Synchronized fun store(): MemoryStore =
        store ?: MemoryStore(
            file(), System::currentTimeMillis, { UUID.randomUUID().toString() },
            // \u6bcf\u6b21\u4fdd\u5b58\u65f6\u73b0\u8bfb\u5f00\u5173:\u7528\u6237\u5728\u9875\u9762\u4e0a\u4e00\u6539\u5c31\u751f\u6548
            inferenceAllowed = { settings().switches.value.inferMemories },
        ).also { store = it }

    @Synchronized fun skills(): PersonalSkillFiles =
        skills ?: PersonalSkillFiles(app.filesDir).also { skills = it }

    @Synchronized fun profile(): ProfileStore =
        profile ?: ProfileStore(FileProfileBackend(File(app.filesDir, "memory/profile.bin"), KeystoreKeyCipher(KEY_ALIAS)), ids = { UUID.randomUUID().toString() }).also { profile = it }

    @Synchronized fun appKnowledge(): AppKnowledgeFiles =
        appKnowledge ?: AppKnowledgeFiles(app.filesDir).also { appKnowledge = it }

    @Synchronized fun screenMaps(): FileScreenMapStore =
        screenMaps ?: FileScreenMapStore(app.filesDir).also { screenMaps = it }

    @Synchronized fun settings(): MemorySettings =
        settings ?: MemorySettings(File(app.filesDir, "memory_settings.json")).also { settings = it }

    @Synchronized fun taskMemoryFile(): TaskMemoryFile =
        taskMemoryFile ?: TaskMemoryFile(app.filesDir, KeystoreKeyCipher(KEY_ALIAS), System::currentTimeMillis).also { taskMemoryFile = it }

    @Synchronized fun taskMemory(): TaskMemoryStore =
        taskMemory ?: TaskMemoryStore(taskMemoryFile(), System::currentTimeMillis, { UUID.randomUUID().toString() }).also { taskMemory = it }

    /** \u300c\u5168\u90e8\u6e05\u9664\u300d:\u8bb0\u5fc6\u3001\u53e6\u5b58\u7684\u574f\u6587\u4ef6\u3001\u4e2a\u4eba\u6280\u80fd\u4e0e\u8349\u7a3f\u90fd\u5220\u6389,\u5e76\u91cd\u5efa\u8bb0\u5fc6\u5bc6\u94a5;\u5bf9\u8bdd\u91cc\u7684\u8bb0\u5fc6\u63d0\u793a\u4e5f\u53bb\u6389\u3002 */
    @Synchronized fun wipeAll() {
        store().clearAll()
        file().wipe()
        taskMemory().clearAll()
        taskMemoryFile().wipe()
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(KEY_ALIAS) }
        File(app.filesDir, "skills").deleteRecursively()
        File(app.filesDir, "knowledge/app-drafts").deleteRecursively()
        File(app.filesDir, "knowledge/apps").deleteRecursively()
        stripMemory(null)
        _notes.update { m -> m.mapValues { (_, n) -> n.copy(skillNotes = emptyList()) } }
    }

    /** \u5220\u6389\u4e86\u8fd9\u4e9b\u8bb0\u5fc6([ids] \u4e3a null = \u5168\u90e8):\u7ed3\u679c\u5361\u7247\u548c\u5bf9\u8bdd\u6587\u4ef6\u91cc\u4e0d\u518d\u63d0\u5b83\u4eec\u3002 */
    fun stripMemory(ids: Set<String>?) {
        fun keep(id: String) = ids != null && id !in ids
        _notes.update { m -> m.mapValues { (_, n) -> n.copy(memoryNotes = n.memoryNotes.filter { keep(it.memoryId) }, usedMemory = n.usedMemory.filter(::keep)) } }
        runCatching { ConversationStore.shared(app).stripMemory(ids) }
    }

    /** \u7ed9\u51fa\u8fdb\u7a0b\u91cc\u90a3\u4e00\u4efd\u7684 Application\u3002 */
    interface Owner {
        val memory: MemoryRuntime
    }

    companion object {
        const val KEY_ALIAS = "orbit-memory"

        fun of(context: Context): MemoryRuntime = (context.applicationContext as? Owner)?.memory
            ?: error("the Application (${context.applicationContext.javaClass.name}) must implement MemoryRuntime.Owner to give the memory runtime")
    }
}
