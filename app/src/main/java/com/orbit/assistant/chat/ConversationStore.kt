package com.orbit.assistant.chat

import android.content.Context
import com.orbit.assistant.core.agent.NoticeTurn
import com.orbit.assistant.core.run.record.RunMetricsStore
import com.orbit.assistant.core.model.usage.ConversationMeter
import com.orbit.assistant.core.model.usage.ConversationUsage
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.settings.ModelChoice
import com.orbit.assistant.settings.PersonaStore
import com.orbit.assistant.core.chat.GeneratedAudio
import com.orbit.assistant.core.chat.GeneratedPhoto
import com.orbit.assistant.core.learn.memory.MemoryNote
import com.orbit.assistant.core.learn.memory.NoteKind
import com.orbit.assistant.core.learn.skills.SkillNote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.onStart
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.LinkOption
import java.util.UUID

/** \u6bcf\u4e2a\u5bf9\u8bdd\u4e00\u4e2a\u5c0f JSON \u6587\u4ef6,\u653e\u5728 App \u79c1\u6709\u76ee\u5f55;\u91cd\u542f\u540e\u4ecd\u5728\u3002 */
class ConversationStore(
    private val dir: File,
    private val clock: () -> Long = System::currentTimeMillis,
    private val readConversation: (File) -> String = { it.readText() },
) {
    constructor(context: Context) : this(File(context.filesDir, "conversations"))

    fun newConversation(): String = UUID.randomUUID().toString()

    // Separate invalidation: model requests must not reload the transcript, reorder chats or reset auto-archive.
    private val usageRevision = MutableStateFlow(0L)
    private val metrics = RunMetricsStore(File(dir.parentFile, RunMetricsStore.FILE_NAME))
    private val usageJson = Json { ignoreUnknownKeys = true }

    fun observeUsage(id: String): Flow<ConversationUsage> =
        usageRevision.map { usageSnapshot(id) }.distinctUntilChanged().flowOn(Dispatchers.IO)

    fun meter(id: String) = ConversationMeter { change -> updateUsage(id, change) }

    private fun usageFile(id: String) = File(dir, "${file(id).name}.usage")

    @Synchronized
    internal fun usageSnapshot(id: String): ConversationUsage {
        val saved = usageFile(id)
        if (saved.isFile) return usageJson.decodeFromString(ConversationUsage.serializer(), saved.readText())
        val branch = branchOrigin(id)
        val inherited = branch?.let { it.parentTurn + if (it.afterTurn) 1 else 0 } ?: 0
        val history = turns(id).drop(inherited).filterNot(NoticeTurn::isNotice)
        if (history.isEmpty()) return ConversationUsage()
        val summaries = metrics.byIds(history.mapNotNull { it.runId }.toSet()).values
        // Historical summaries lack cache-report coverage and may omit calls made after a task ended.
        return ConversationUsage(input = summaries.sumOf { it.allInputTokens ?: it.inputTokens },
            output = summaries.sumOf { it.allOutputTokens ?: it.outputTokens }, partial = true)
    }

    @Synchronized
    private fun updateUsage(id: String, change: (ConversationUsage) -> ConversationUsage) {
        if (safe(id) in deleted) return
        val old = usageSnapshot(id)
        val next = change(old)
        if (old == next) return
        dir.mkdirs()
        val dest = usageFile(id)
        val tmp = File(dir, "${dest.name}.tmp")
        tmp.writeText(usageJson.encodeToString(ConversationUsage.serializer(), next))
        Files.move(tmp.toPath(), dest.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        usageRevision.value++
    }

    private val _changes = MutableSharedFlow<String>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /**
     * \u5199\u8fc7\u7684\u5bf9\u8bdd\u7f16\u53f7:\u5b58\u8fdb\u4e00\u8f6e\u3001\u6539\u4e86\u67d0\u4e00\u8f6e\u3001\u53bb\u6389\u8bb0\u5fc6\u63d0\u793a\u65f6\u5404\u53d1\u4e00\u6b21,\u4e0d\u7ba1\u662f\u8c01\u5199\u7684(\u5bf9\u8bdd\u9875\u3001\u60ac\u6d6e\u80f6\u56ca\u3001\u5b9a\u65f6\u4efb\u52a1)\u3002
     * \u5bf9\u8bdd\u9875\u548c\u4fa7\u680f\u636e\u6b64\u91cd\u8bfb,\u5c4f\u4e0a\u7684\u5c31\u662f\u5b58\u4e0b\u7684\u90a3\u4efd\u3002
     */
    val changes: SharedFlow<String> = _changes.asSharedFlow()

    private val _deletions = MutableSharedFlow<String>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** \u5220\u6389\u7684\u5bf9\u8bdd\u7f16\u53f7:[delete] \u65f6\u53d1\u4e00\u6b21([changes] \u4e5f\u7167\u53d1)\u3002\u60ac\u6d6e\u80f6\u56ca\u636e\u6b64\u62ff\u6389\u8fd9\u4e2a\u5bf9\u8bdd\u521a\u7ed3\u675f\u7684\u4efb\u52a1\u3001\u5361\u7247\u4e0d\u518d\u63a5\u7740\u5b83\u3002 */
    val deletions: SharedFlow<String> = _deletions.asSharedFlow()

    /**
     * \u7528\u6237\u6b64\u523b\u5728\u54ea\u4e2a\u5bf9\u8bdd,\u89c1 [CurrentChat]\u3002\u5b58\u5728\u5bf9\u8bdd\u76ee\u5f55\u91cc\u7684 `current` \u6587\u4ef6(\u4e0d\u662f `.json`,\u4e0d\u8fdb [list]);
     * \u8fdb\u7a0b\u91cd\u542f\u540e\u7167\u6837\u8bfb\u5f97\u56de\u6765,\u80f6\u56ca\u4e0d\u5fc5\u7b49\u5bf9\u8bdd\u6587\u4ef6\u5199\u4e0b\u6765\u624d\u77e5\u9053\u65b0\u5f00\u7684\u662f\u54ea\u4e2a\u3002
     */
    private val _current = MutableStateFlow(readCurrent())

    val current: StateFlow<CurrentChat?> = _current.asStateFlow()

    fun currentChat(): CurrentChat? = _current.value

    /** \u8bb0\u4e0b\u7528\u6237\u6b64\u523b\u5728\u54ea\u4e2a\u5bf9\u8bdd;\u5220\u6389\u7684\u5bf9\u8bdd\u8bb0\u4e0d\u4f4f\u3002\u5199\u8fdb\u53bb\u4e86\u53d1\u4e00\u6b21 [current]\u3002 */
    @Synchronized
    fun setCurrent(chat: CurrentChat?) {
        val target = when (chat) {
            is CurrentChat.Open -> if (safe(chat.id) in deleted) null else chat
            else -> chat
        }
        if (target == _current.value) return
        dir.mkdirs()
        runCatching {
            when (target) {
                null -> currentFile().delete()
                CurrentChat.Fresh -> currentFile().writeText(CURRENT_FRESH)
                is CurrentChat.Open -> currentFile().writeText(safe(target.id))
            }
        }
        _current.value = target
    }

    private fun readCurrent(): CurrentChat? {
        val f = currentFile().takeIf { it.isFile } ?: return null
        val text = runCatching { f.readText().trim() }.getOrNull().orEmpty()
        return when {
            text.isEmpty() -> null
            text == CURRENT_FRESH -> CurrentChat.Fresh
            else -> safe(text).takeIf(String::isNotEmpty)?.let(CurrentChat::Open)
        }
    }

    /**
     * \u5bf9\u8bdd\u5217\u8868,\u6700\u8fd1\u6539\u8fc7\u7684\u5728\u524d;[ConversationSummary.title] \u662f\u6807\u9898(\u7528\u6237\u6539\u7684\u6216\u8d77\u597d\u7684),\u6ca1\u6709\u65f6\u662f\u7b2c\u4e00\u53e5\u8bdd;
     * [ConversationSummary.pinnedAt] \u662f\u7f6e\u9876\u7684\u65f6\u95f4;[ConversationSummary.page] \u662f\u4ece\u54ea\u4e00\u9875\u5f00\u59cb\u7684;
     * [ConversationSummary.branchOf] \u662f\u4ece\u54ea\u4e2a\u5bf9\u8bdd\u7684\u7b2c\u51e0\u8f6e\u5206\u51fa\u6765\u7684;[ConversationSummary.archivedAt] \u662f\u5f52\u6863\u7684\u65f6\u95f4;
     * [ConversationSummary.restoredAt] \u662f\u6700\u8fd1\u4e00\u6b21\u624b\u52a8\u53d6\u6d88\u5f52\u6863\u7684\u65f6\u95f4(\u81ea\u52a8\u5f52\u6863\u636e\u6b64\u7ed9\u4e00\u6bb5\u5bbd\u9650)\u3002
     * \u6ca1\u6709\u5185\u5bb9\u7684\u5bf9\u8bdd\u4e0d\u5217;\u5f52\u6863\u7684\u5bf9\u8bdd\u9ed8\u8ba4\u4e0d\u5217,\u89c1 [includeArchived]\u3002
     */
    fun list(includeArchived: Boolean = false): List<ConversationSummary> =
        listPage(0, Int.MAX_VALUE, includeArchived = includeArchived)

    /**
     * \u4fa7\u680f\u641c\u7d22\u7528\u7684\u6b63\u6587\u7d22\u5f15:\u6807\u9898\u7531\u8c03\u7528\u65b9\u8fde\u540c [ConversationSummary] \u4e00\u8d77\u4f20\u8fdb\u6765,\u6b63\u6587\u6309\u5bf9\u8bdd\u6587\u4ef6\u7684\u4fee\u6539\u65f6\u95f4\u7f13\u5b58\u3002
     * \u8bfb\u6587\u4ef6\u4e0d\u5360\u672c\u7c7b\u7684\u9501,\u4e0d\u6321\u6b63\u5728\u6536\u5c3e\u7684\u4efb\u52a1\u8865\u5199\u3002
     */
    val search: ConversationSearch = ConversationSearch(::file) { read(it)?.map { record -> record.first } }

    /** \u5c1a\u672a\u4fdd\u5b58\u9996\u8f6e\u7684\u6d3b\u52a8\u5bf9\u8bdd\u6392\u5728\u524d\u9762\uff0c\u4e0e\u78c1\u76d8\u4e0a\u7684\u5bf9\u8bdd\u5171\u7528\u4e00\u5957\u5206\u9875\u3002\u5f52\u6863\u7684\u5bf9\u8bdd\u9ed8\u8ba4\u4e0d\u5217\u3002 */
    @Synchronized
    fun listPage(
        offset: Int,
        limit: Int,
        pending: List<ConversationSummary> = emptyList(),
        includeArchived: Boolean = false,
    ): List<ConversationSummary> {
        val unsaved = pending.asSequence()
            .filter { firstMessage(file(it.id)) == null }
            .filter { includeArchived || archivedAt(it.id) == null }
            .filterNot { hiddenDeskChild(it.id) }
        val saved = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") && !f.name.endsWith(SETTINGS_SUFFIX) }.orEmpty()
            .map { it to it.lastModified() }
            .sortedWith(compareByDescending<Pair<File, Long>> { it.second }.thenBy { it.first.name })
            .asSequence().mapNotNull { (f, updatedAt) ->
                val first = firstMessage(f) ?: return@mapNotNull null
                val id = f.nameWithoutExtension
                // \u524d\u53f0\u6d3e\u6d3b\u5f00\u7684\u5b50\u5bf9\u8bdd\u5728\u524d\u53f0\u5bf9\u8bdd\u91cc\u770b,\u4e0d\u5355\u72ec\u5217(\u524d\u53f0\u5bf9\u8bdd\u6ca1\u4e86\u5c31\u5355\u72ec\u5217,\u89c1 hiddenDeskChild)
                if (hiddenDeskChild(id)) return@mapNotNull null
                val archivedAt = archivedAt(id)
                if (!includeArchived && archivedAt != null) return@mapNotNull null
                ConversationSummary(id, title(id) ?: first, updatedAt, pinnedAt(id), pageOrigin(id), branchOrigin(id), archivedAt, restoredAt(id), projectId(id))
            }
        return (unsaved + saved).drop(offset).take(limit).toList()
    }

    /** \u53ea\u8bfb\u63a7\u5236\u53f0\u7528:\u6700\u8fd1\u7684\u5bf9\u8bdd(\u4e0d\u542b\u5f52\u6863),\u8fde\u540c\u8f6e\u6570\u4e00\u8d77\u8fd4\u56de\u3002 */
    @Synchronized
    fun listForConsole(limit: Int): List<ConversationSummary> =
        listPage(0, limit).map { s -> s.copy(turnCount = read(file(s.id))?.size ?: 0) }

    private data class FirstMessage(val modified: Long, val size: Long, val text: String?)
    private val firstMessages = mutableMapOf<String, FirstMessage>()

    private fun firstMessage(f: File): String? {
        if (!f.isFile) return null
        val modified = f.lastModified()
        val size = f.length()
        firstMessages[f.name]?.let { if (it.modified == modified && it.size == size) return it.text }
        val text = read(f)?.firstOrNull()?.first?.userText
        firstMessages[f.name] = FirstMessage(modified, size, text)
        return text
    }

    /** \u5bf9\u8bdd\u8d77\u597d\u7684\u6807\u9898(\u89c1 [ConversationTitler]);\u6ca1\u6709\u3001\u8bfb\u4e0d\u5230\u4e3a null\u3002\u6807\u9898\u653e\u5728\u5bf9\u8bdd\u6587\u4ef6\u65c1\u8fb9\u7684 `.title` \u6587\u4ef6\u91cc,\u4e0d\u52a8\u5bf9\u8bdd\u6587\u4ef6\u7684\u683c\u5f0f\u3002 */
    @Synchronized
    fun title(conversationId: String): String? =
        runCatching { titleFile(conversationId).takeIf { it.isFile }?.readText()?.trim() }.getOrNull()?.takeIf(String::isNotEmpty)

    /**
     * \u5220\u6389\u8fc7\u7684\u5bf9\u8bdd\u3002\u5220\u4e4b\u540e\u624d\u5230\u7684\u300c\u8865\u5199\u300d(\u540e\u53f0\u8d77\u597d\u7684\u6807\u9898\u3001\u4efb\u52a1\u6536\u5c3e\u540e\u8865\u7684\u7ed3\u5c40\u548c\u4ea4\u4ee3)\u4e0d\u518d\u628a\u5b83\u5199\u56de\u6765;
     * \u518d\u5f80\u91cc\u5b58\u8fdb\u4e00\u8f6e([append])\u5c31\u662f\u91cd\u65b0\u5f00\u59cb\u7528\u8fd9\u4e2a\u7f16\u53f7,\u4ece\u8fd9\u91cc\u62ff\u6389\u3002\u53ea\u8bb0\u5728\u8fdb\u7a0b\u91cc\u3002
     */
    private val deleted = mutableSetOf<String>()
    // \u53ea\u5728\u672c\u8fdb\u7a0b\u3001\u8fd9\u628a\u9501\u5185\u4f7f\u7528\uff0c\u9632\u6b62\u7b5b\u9009\u540e\u53d1\u751f\u5199\u5165\u7684\u5bf9\u8bdd\u88ab\u65e7\u5feb\u7167\u5f52\u6863\u3002
    private val archiveVersions = mutableMapOf<String, Long>()
    private data class MessageTime(val modified: Long, val size: Long, val time: Long?)
    private val messageTimes = mutableMapOf<String, MessageTime>()
    private fun bumpArchiveVersion(id: String) {
        val key = safe(id)
        archiveVersions[key] = (archiveVersions[key] ?: 0L) + 1L
    }

    /**
     * \u5220\u6389\u4e00\u4e2a\u5bf9\u8bdd\u5b58\u4e0b\u7684\u4e00\u5207:\u5bf9\u8bdd\u6587\u4ef6\u3001\u6807\u9898\u3001\u7f6e\u9876\u3001\u7f51\u9875\u6765\u6e90\u3001\u5206\u652f\u6765\u6e90,\u4ee5\u53ca\u5199\u5230\u4e00\u534a\u7684\u4e34\u65f6\u6587\u4ef6\u548c\u632a\u5230\u4e00\u8fb9\u7684\u635f\u574f\u6587\u4ef6\u3002
     * \u5220\u4e86\u4ec0\u4e48\u90fd\u53d1\u4e00\u6b21 [changes] \u548c [deletions]\u3002
     * \u5bf9\u8bdd\u7684\u5de5\u4f5c\u533a\u3001\u5b9a\u65f6\u4efb\u52a1\u3001\u5728\u8dd1\u7684\u4efb\u52a1\u4e0d\u5f52\u8fd9\u91cc\u7ba1,\u89c1 [ConversationDeleter]\u3002
     */
    @Synchronized
    fun delete(conversationId: String) {
        bumpArchiveVersion(conversationId)
        val main = file(conversationId).name
        val metadata = setOf(titleFile(conversationId).name, pinFile(conversationId).name,
            pageFile(conversationId).name, branchFile(conversationId).name, archiveFile(conversationId).name,
            restoreFile(conversationId).name, personaFile(conversationId).name, personaFile(conversationId).name + ".tmp",
            projectFile(conversationId).name, projectFile(conversationId).name + ".tmp", deskParentFile(conversationId).name,
            settingsFile(conversationId).name, settingsFile(conversationId).name + ".tmp")
        val files = dir.listFiles { f -> f.name == main || f.name.startsWith("$main.") || f.name in metadata }
            ?: if (Files.notExists(dir.toPath())) emptyArray() else throw IOException("Cannot list conversation files")
        // Leave the history in place if any of its companion files cannot be removed.
        files.sortedBy { it.name == main }.forEach { file ->
            val path = file.toPath()
            if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) throw IOException("Unexpected conversation directory: ${file.name}")
            Files.deleteIfExists(path)
        }
        usageRevision.value++
        deleted += safe(conversationId)
        pendingMainChoices.remove(safe(conversationId))
        firstMessages.remove(main)
        messageTimes.remove(main)
        // \u5220\u6389\u7684\u6b63\u662f\u7528\u6237\u6b64\u523b\u5728\u7684\u90a3\u4e2a:\u4e0d\u518d\u6307\u7740\u5b83,\u80f6\u56ca\u56de\u843d\u5230\u6700\u8fd1\u90a3\u4e2a
        if (_current.value == CurrentChat.Open(safe(conversationId))) setCurrent(null)
        _changes.tryEmit(conversationId)
        _deletions.tryEmit(conversationId)
    }

    /**
     * \u7ed9\u5bf9\u8bdd\u8bb0\u4e0b\u8d77\u597d\u7684\u6807\u9898;\u5df2\u7ecf\u6709\u6807\u9898(\u8d77\u597d\u7684\u6216\u7528\u6237\u6539\u7684)\u5c31\u4e0d\u52a8(\u6807\u9898\u53ea\u8d77\u4e00\u6b21)\u3002\u5199\u8fdb\u53bb\u4e86\u8fd4\u56de true\u3002
     * \u6240\u4ee5\u540e\u53f0\u8d77\u6807\u9898\u665a\u5230\u65f6,\u7528\u6237\u5148\u6539\u7684\u540d\u5b57\u4e0d\u4f1a\u88ab\u76d6\u6389\u3002
     */
    @Synchronized
    fun setTitle(conversationId: String, title: String): Boolean {
        if (title(conversationId) != null) return false
        return writeTitle(conversationId, title)
    }

    /** \u7528\u6237\u7ed9\u5bf9\u8bdd\u6539\u540d:\u4e0d\u7ba1\u6709\u6ca1\u6709\u6807\u9898\u90fd\u6362\u6210 [title];\u7a7a\u7684\u4e0d\u6539\u3002\u5199\u8fdb\u53bb\u4e86\u8fd4\u56de true\u3002 */
    @Synchronized
    fun rename(conversationId: String, title: String): Boolean = writeTitle(conversationId, title)

    private fun writeTitle(conversationId: String, title: String): Boolean {
        val t = title.trim()
        if (t.isEmpty() || safe(conversationId) in deleted) return false
        dir.mkdirs()
        val ok = runCatching { titleFile(conversationId).writeText(t) }.isSuccess
        if (ok) _changes.tryEmit(conversationId)
        return ok
    }

    /** \u5bf9\u8bdd\u7f6e\u9876\u7684\u65f6\u95f4;\u6ca1\u7f6e\u9876\u3001\u8bfb\u4e0d\u5230\u4e3a null\u3002\u653e\u5728\u5bf9\u8bdd\u6587\u4ef6\u65c1\u8fb9\u7684 `.pin` \u6587\u4ef6\u91cc\u3002 */
    @Synchronized
    fun pinnedAt(conversationId: String): Long? =
        runCatching { pinFile(conversationId).takeIf { it.isFile }?.readText()?.trim()?.toLongOrNull() }.getOrNull()

    /** \u7f6e\u9876([pinned] \u4e3a\u771f,\u8bb0\u4e0b\u65f6\u95f4 [at])\u6216\u53d6\u6d88\u7f6e\u9876\u3002\u5220\u6389\u7684\u5bf9\u8bdd\u4e0d\u52a8\u3002\u6539\u4e86\u8fd4\u56de true\u3002 */
    @Synchronized
    fun setPinned(conversationId: String, pinned: Boolean, at: Long = System.currentTimeMillis()): Boolean {
        if (safe(conversationId) in deleted) return false
        bumpArchiveVersion(conversationId)
        val f = pinFile(conversationId)
        val ok = if (pinned) {
            dir.mkdirs()
            runCatching { f.writeText(at.toString()) }.isSuccess
        } else !f.exists() || f.delete()
        if (ok) _changes.tryEmit(conversationId)
        return ok
    }

    /** \u5bf9\u8bdd\u5f52\u6863\u7684\u65f6\u95f4;\u6ca1\u5f52\u6863\u3001\u8bfb\u4e0d\u5230\u4e3a null\u3002\u653e\u5728\u5bf9\u8bdd\u6587\u4ef6\u65c1\u8fb9\u7684 `.archive` \u6587\u4ef6\u91cc\u3002 */
    @Synchronized
    fun archivedAt(conversationId: String): Long? =
        runCatching { archiveFile(conversationId).takeIf { it.isFile }?.readText()?.trim()?.toLongOrNull() }.getOrNull()

    /**
     * \u6700\u8fd1\u4e00\u6b21\u624b\u52a8\u53d6\u6d88\u5f52\u6863\u7684\u65f6\u95f4;\u6ca1\u53d6\u6d88\u8fc7\u3001\u8bfb\u4e0d\u5230\u4e3a null\u3002\u653e\u5728 `.restored` \u6587\u4ef6\u91cc\u3002
     * \u81ea\u52a8\u5f52\u6863\u636e\u6b64\u7ed9\u624b\u52a8\u6062\u590d\u7684\u5bf9\u8bdd\u4e00\u6bb5\u5bbd\u9650,\u4e0d\u4f1a\u521a\u6062\u590d\u5c31\u53c8\u88ab\u6536\u8d70\u3002
     */
    @Synchronized
    fun restoredAt(conversationId: String): Long? =
        runCatching { restoreFile(conversationId).takeIf { it.isFile }?.readText()?.trim()?.toLongOrNull() }.getOrNull()

    /** \u5f52\u6863([archived] \u4e3a\u771f,\u8bb0\u4e0b\u65f6\u95f4 [at])\u6216\u53d6\u6d88\u5f52\u6863\u3002\u53d6\u6d88\u5f52\u6863\u65f6\u53e6\u8bb0\u4e0b\u6062\u590d\u65f6\u95f4,\u89c1 [restoredAt]\u3002\u5220\u6389\u7684\u5bf9\u8bdd\u4e0d\u52a8\u3002\u6539\u4e86\u8fd4\u56de true\u3002 */
    @Synchronized
    fun setArchived(conversationId: String, archived: Boolean, at: Long = System.currentTimeMillis()): Boolean {
        if (safe(conversationId) in deleted) return false
        bumpArchiveVersion(conversationId)
        val f = archiveFile(conversationId)
        val ok = if (archived) {
            dir.mkdirs()
            runCatching { f.writeText(at.toString()) }.isSuccess
        } else {
            val removed = !f.exists() || f.delete()
            // \u624b\u52a8\u6062\u590d\u7684\u65f6\u95f4\u5355\u72ec\u8bb0\u7740:\u81ea\u52a8\u5f52\u6863\u770b\u5230\u5b83,\u4f1a\u7ed9\u8fd9\u4e2a\u5bf9\u8bdd\u4e00\u6bb5\u5bbd\u9650
            if (removed && dir.isDirectory) runCatching { restoreFile(conversationId).writeText(at.toString()) }
            removed
        }
        if (ok) _changes.tryEmit(conversationId)
        return ok
    }

    /** \u6d88\u606f\u65f6\u95f4\u7f3a\u5931\u7684\u65e7\u8bb0\u5f55\u4f7f\u7528\u6587\u4ef6\u65f6\u95f4\uff1b\u540e\u53f0\u8865\u5199\u4e0d\u5e94\u6539\u53d8\u6709\u65f6\u95f4\u8bb0\u5f55\u7684\u6700\u540e\u6d88\u606f\u65f6\u95f4\u3002 */
    private fun lastMessageAt(f: File): Long? {
        val records = read(f)?.takeIf { it.isNotEmpty() } ?: return null
        return records.maxOf { it.first.atMs ?: f.lastModified() }
    }

    internal data class ArchiveCandidate(val id: String, val version: Long)

    /** \u4ec5\u5feb\u7167\u6587\u4ef6\u540d\u548c\u7248\u672c\uff0c\u4e0d\u6301\u9501\u8bfb\u53d6\u6240\u6709\u5bf9\u8bdd\u6b63\u6587\u3002 */
    @Synchronized
    internal fun autoArchiveCandidates(): List<ArchiveCandidate> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".json") && !f.name.endsWith(SETTINGS_SUFFIX) }.orEmpty().map { f ->
            val id = f.nameWithoutExtension
            ArchiveCandidate(id, archiveVersions[id] ?: 0L)
        }

    /** \u6b63\u6587\u5728\u9501\u5916\u8bfb\u53d6\uff0c\u5199\u5165\u524d\u518d\u6b21\u68c0\u67e5\u72b6\u6001\u548c\u6587\u4ef6\u662f\u5426\u53d8\u5316\u3002 */
    internal fun archiveIfStillEligible(
        candidate: ArchiveCandidate,
        cutoff: Long,
        at: Long,
        isRunning: (String) -> Boolean = { false },
    ): Boolean {
        val id = candidate.id
        val f = file(id)
        fun eligible(): Boolean = !isRunning(id) &&
            (archiveVersions[id] ?: 0L) == candidate.version &&
            pinnedAt(id) == null && archivedAt(id) == null &&
            (restoredAt(id)?.let { it >= cutoff } != true) &&
            currentChat() != CurrentChat.Open(id)

        val snapshot = synchronized(this) {
            if (!eligible() || !f.isFile) return false
            val modified = f.lastModified()
            val size = f.length()
            val cached = messageTimes[f.name]?.takeIf { it.modified == modified && it.size == size }
            (cached ?: MessageTime(modified, size, null)) to (cached != null)
        }
        val (fileState, cached) = snapshot
        val time = if (cached) fileState.time else runCatching { lastMessageAt(f) }.getOrNull()
        return synchronized(this) {
            if (!eligible() || !f.isFile || f.lastModified() != fileState.modified || f.length() != fileState.size) return false
            if (time == null) return false
            messageTimes[f.name] = fileState.copy(time = time)
            if (time >= cutoff) return false
            setArchived(id, archived = true, at = at)
        }
    }

    /**
     * \u5bf9\u8bdd\u662f\u4ece\u54ea\u4e00\u9875\u5f00\u59cb\u7684(\u7528\u6237\u5728\u6d4f\u89c8\u5668\u9875\u4e0a\u5bf9\u7740\u4e00\u9875\u95ee Orbit);\u4e0d\u662f\u3001\u8bfb\u4e0d\u5230\u4e3a null\u3002
     * \u653e\u5728\u5bf9\u8bdd\u6587\u4ef6\u65c1\u8fb9\u7684 `.page` \u6587\u4ef6\u91cc(JSON:url\u3001host\u3001title),\u4e0d\u52a8\u5bf9\u8bdd\u6587\u4ef6\u7684\u683c\u5f0f;\u65e7\u5bf9\u8bdd\u6ca1\u6709\u8fd9\u4e2a\u6587\u4ef6\u3002
     */
    @Synchronized
    fun pageOrigin(conversationId: String): PageOrigin? = runCatching {
        val f = pageFile(conversationId).takeIf { it.isFile } ?: return@runCatching null
        val o = Json.parseToJsonElement(f.readText()) as? JsonObject ?: return@runCatching null
        PageOrigin(str(o, "url") ?: return@runCatching null, str(o, "host") ?: return@runCatching null, str(o, "title").orEmpty())
    }.getOrNull()

    /** \u8bb0\u4e0b\u5bf9\u8bdd\u4ece\u54ea\u4e00\u9875\u5f00\u59cb(\u4e4b\u540e\u5728\u540c\u4e00\u9875\u4e0a\u63a5\u7740\u95ee\u65f6\u6362\u6210\u6700\u65b0\u7684\u90a3\u4e00\u9875)\u3002\u5220\u6389\u7684\u5bf9\u8bdd\u4e0d\u52a8\u3002\u5199\u8fdb\u53bb\u4e86\u8fd4\u56de true\u3002 */
    @Synchronized
    fun setPageOrigin(conversationId: String, origin: PageOrigin): Boolean {
        if (safe(conversationId) in deleted) return false
        dir.mkdirs()
        val json = buildJsonObject { put("url", origin.url); put("host", origin.host); put("title", origin.title) }
        val ok = runCatching { pageFile(conversationId).writeText(json.toString()) }.isSuccess
        if (ok) _changes.tryEmit(conversationId)
        return ok
    }

    /**
     * \u8fd9\u4e2a\u5bf9\u8bdd\u7528\u7684\u4eba\u683c;\u6ca1\u6709\u3001\u8bfb\u4e0d\u5230\u3001id \u4e0d\u5408\u6cd5\u4e3a null\u3002\u653e\u5728 `<id>.persona` \u91cc(JSON:version\u3001current\u3001history)\u3002
     * \u4eba\u683c\u88ab\u5220\u9664\u540e\u65c1\u6587\u4ef6\u4ecd\u5728:\u8c03\u7528\u65b9\u62ff [PersonaBinding.personaId] \u53bb PersonaStore \u627e\u4e0d\u5230,\u5c31\u5f53\u7f3a\u5931\u5904\u7406\u3002
     */
    @Synchronized
    fun persona(conversationId: String): PersonaBinding? = runCatching {
        val f = personaFile(conversationId).takeIf { it.isFile } ?: return@runCatching null
        val o = Json.parseToJsonElement(f.readText()) as? JsonObject ?: return@runCatching null
        val current = str(o, "current")?.takeIf(PersonaStore::isValidId) ?: return@runCatching null
        val history = objects(o, "history").mapNotNull { h ->
            val to = str(h, "to")?.takeIf(PersonaStore::isValidId) ?: return@mapNotNull null
            val at = (h["at"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: return@mapNotNull null
            PersonaSwitch(at, str(h, "from")?.takeIf(PersonaStore::isValidId), to)
        }
        PersonaBinding(current, history.takeLast(MAX_PERSONA_HISTORY))
    }.getOrNull()

    /**
     * \u6362\u6389\u8fd9\u4e2a\u5bf9\u8bdd\u7528\u7684\u4eba\u683c;null \u8868\u793a\u56de\u5230\u9ed8\u8ba4(\u5220\u6389\u65c1\u6587\u4ef6)\u3002\u5199\u8fdb\u53bb\u4e86\u8fd4\u56de true\u3002
     * \u5207\u6362\u8ffd\u52a0\u4e00\u6761 history(\u6700\u591a [MAX_PERSONA_HISTORY] \u6761),\u540c\u4e00\u4e2a\u4eba\u683c\u91cd\u590d\u5199\u4e0d\u8ffd\u52a0;\u5148\u5199\u4e34\u65f6\u6587\u4ef6\u518d\u6539\u540d\u3002
     */
    @Synchronized
    fun setPersona(conversationId: String, personaId: String?, at: Long = System.currentTimeMillis()): Boolean {
        if (safe(conversationId) in deleted) return false
        val f = personaFile(conversationId)
        if (personaId == null) {
            val ok = !f.exists() || f.delete()
            if (ok) _changes.tryEmit(conversationId)
            return ok
        }
        if (!PersonaStore.isValidId(personaId)) return false
        val previous = persona(conversationId)
        val history = buildList {
            addAll(previous?.history.orEmpty())
            previous?.personaId?.takeIf { it != personaId }?.let { add(PersonaSwitch(at, it, personaId)) }
        }.takeLast(MAX_PERSONA_HISTORY)
        val json = buildJsonObject {
            put("version", 1)
            put("current", personaId)
            put("history", buildJsonArray {
                history.forEach { h ->
                    add(buildJsonObject {
                        put("at", h.at)
                        h.from?.let { put("from", it) }
                        put("to", h.to)
                    })
                }
            })
        }
        dir.mkdirs()
        val tmp = File(dir, "${f.name}.tmp")
        val ok = runCatching {
            tmp.writeText(json.toString())
            if (!tmp.renameTo(f)) {
                f.writeText(json.toString())
                tmp.delete()
            }
        }.isSuccess
        if (ok) _changes.tryEmit(conversationId)
        return ok
    }

    /** \u524d\u53f0\u6d3e\u6d3b\u5f00\u7684\u5b50\u5bf9\u8bdd [id] \u5c5e\u4e8e\u54ea\u4e2a\u524d\u53f0\u5bf9\u8bdd;\u4e0d\u662f\u5b50\u5bf9\u8bdd\u3001\u8bfb\u4e0d\u5230\u4e3a null\u3002\u653e\u5728 `<id>.desk_parent` \u91cc\u3002 */
    @Synchronized
    fun deskParent(id: String): String? =
        runCatching { deskParentFile(id).takeIf { it.isFile }?.readText()?.trim() }.getOrNull()?.let(::safe)?.takeIf(String::isNotEmpty)

    /** \u8fd9\u4e2a\u8fdb\u7a0b\u91cc\u6d3e\u8fc7\u6d3b\u7684\u524d\u53f0\u5bf9\u8bdd:\u5b83\u7684\u7b2c\u4e00\u8f6e\u53ef\u80fd\u8fd8\u6ca1\u5b58\u4e0b\u6765,\u5b50\u5bf9\u8bdd\u7167\u6837\u85cf\u5728\u5b83\u4e0b\u9762\u3002 */
    private val liveDeskParents = mutableSetOf<String>()

    /** \u8bb0\u4e0b\u5b50\u5bf9\u8bdd [child] \u662f\u524d\u53f0\u5bf9\u8bdd [parent] \u6d3e\u51fa\u53bb\u7684;\u6b64\u540e\u524d\u53f0\u5bf9\u8bdd\u8fd8\u5728\u65f6 [child] \u4e0d\u8fdb\u5bf9\u8bdd\u5217\u8868\u3002\u5220\u6389\u7684\u5bf9\u8bdd\u4e0d\u52a8\u3002 */
    @Synchronized
    fun setDeskParent(child: String, parent: String) {
        if (safe(child) in deleted || safe(parent).isEmpty()) return
        dir.mkdirs()
        liveDeskParents += safe(parent)
        if (runCatching { deskParentFile(child).writeText(safe(parent)) }.isSuccess) _changes.tryEmit(child)
    }

    /**
     * \u5b50\u5bf9\u8bdd\u53ea\u5728\u5b83\u7684\u524d\u53f0\u5bf9\u8bdd\u8fd8\u5728\u65f6\u85cf\u8d77\u6765(\u5728\u524d\u53f0\u5bf9\u8bdd\u91cc\u770b):\u524d\u53f0\u5bf9\u8bdd\u5220\u6389\u4e86\u3001\u6216\u91cd\u542f\u540e\u4ece\u6ca1\u5b58\u4e0b\u6765\u8fc7,
     * \u5b50\u5bf9\u8bdd\u5c31\u56de\u5230\u5217\u8868\u91cc,\u4e0d\u4f1a\u518d\u4e5f\u627e\u4e0d\u5230\u3002
     */
    private fun hiddenDeskChild(id: String): Boolean {
        val parent = deskParent(id) ?: return false
        if (parent in deleted) return false
        return file(parent).isFile || parent in liveDeskParents
    }

    /**
     * \u8fd9\u4e2a\u5bf9\u8bdd\u6240\u5c5e\u7684\u9879\u76ee;\u6ca1\u6709\u3001\u8bfb\u4e0d\u5230\u3001id \u4e0d\u5408\u6cd5\u4e3a null\u3002\u653e\u5728 `<id>.project` \u91cc\u3002
     * \u9879\u76ee\u88ab\u5220\u540e\u5982\u679c\u65c1\u6587\u4ef6\u610f\u5916\u8fd8\u5728,\u8c03\u7528\u65b9\u7ecf [WorkspaceResolver] \u6838\u5bf9\u540e\u518d\u7528\u3002
     */
    @Synchronized
    fun projectId(conversationId: String): String? =
        runCatching { projectFile(conversationId).takeIf { it.isFile }?.readText()?.trim() }
            .getOrNull()?.takeIf(ProjectStore::isValidId)

    /** \u7ed1\u5b9a\u5bf9\u8bdd\u6240\u5c5e\u7684\u9879\u76ee;null \u8868\u793a\u89e3\u9664\u7ed1\u5b9a(\u5220\u6389\u65c1\u6587\u4ef6)\u3002\u5220\u6389\u7684\u5bf9\u8bdd\u6216\u975e\u6cd5\u9879\u76ee\u7f16\u53f7\u4e0d\u52a8\u3002\u5199\u8fdb\u53bb\u4e86\u8fd4\u56de true\u3002 */
    @Synchronized
    fun setProject(conversationId: String, projectId: String?): Boolean {
        if (safe(conversationId) in deleted) return false
        val f = projectFile(conversationId)
        if (projectId == null) {
            val existed = f.exists()
            val ok = !existed || f.delete()
            if (existed && ok) _changes.tryEmit(conversationId)
            return ok
        }
        if (!ProjectStore.isValidId(projectId)) return false
        dir.mkdirs()
        val tmp = File(dir, "${f.name}.tmp")
        val ok = runCatching {
            tmp.writeText(projectId)
            try {
                Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: Exception) {
                if (!tmp.renameTo(f)) {
                    f.writeText(projectId)
                    tmp.delete()
                }
            }
        }.isSuccess
        if (ok) _changes.tryEmit(conversationId)
        return ok
    }

    /**
     * \u672a\u7269\u5316\u5bf9\u8bdd\u7684\u4e3b\u6a21\u578b\u9009\u62e9\uff1b\u8fdb\u7a0b\u5185\u4fdd\u5b58\uff0cnull \u952e\u8868\u793a\u5c1a\u672a\u7f16\u53f7\u7684\u65b0\u5bf9\u8bdd\u3002
     * \u4e0e\u65c1\u6587\u4ef6\u540c\u5c5e\u8fd9\u4e2a\u8fdb\u7a0b\u7ea7\u5b58\u50a8\uff0c\u754c\u9762\u91cd\u5efa\u4e0d\u4f1a\u4e22\u6389\uff0c\u4e5f\u4e0d\u4f1a\u628a ViewModel \u751f\u547d\u5468\u671f\u5e26\u8fdb\u6a21\u578b\u8bbe\u7f6e\u3002
     */
    private val pendingMainChoices = mutableMapOf<String?, ModelChoice?>()

    @Synchronized internal fun hasPendingMainChoice(id: String?): Boolean = pendingMainChoices.containsKey(id)

    @Synchronized internal fun pendingMainChoice(id: String?): ModelChoice? = pendingMainChoices[id]

    @Synchronized internal fun setPendingMainChoice(id: String?, choice: ModelChoice?) {
        pendingMainChoices[id] = choice
    }

    @Synchronized internal fun clearPendingMainChoice(id: String?) {
        pendingMainChoices.remove(id)
    }

    @Synchronized internal fun movePendingMainChoice(from: String?, to: String?) {
        if (!pendingMainChoices.containsKey(from)) return
        val choice = pendingMainChoices.remove(from)
        pendingMainChoices[to] = choice
    }

    /** \u5168\u5c40\u89d2\u8272\u3001\u5907\u63f4\u6216\u7ec4\u6210\u5458\u53d8\u52a8\u65f6\uff0c\u5bf9\u8bdd\u76f4\u63a5\u5f15\u7528\u7684\u6a21\u578b\u914d\u7f6e\u4ecd\u5c5e\u4e8e\u6709\u6548\u6240\u6709\u6743\u3002 */
    @Synchronized
    internal fun referencedModelConfigIds(): Set<String> {
        val saved = dir.listFiles { f -> f.isFile && f.name.endsWith(SETTINGS_SUFFIX) }.orEmpty().mapNotNull { f ->
            val id = f.name.removeSuffix(SETTINGS_SUFFIX)
            (settings(id).main as? ModelChoice.Model)?.configId
        }
        val pending = pendingMainChoices.values.mapNotNull { (it as? ModelChoice.Model)?.configId }
        return (saved + pending).toSet()
    }

    /** \u8fd9\u4e2a\u5bf9\u8bdd\u81ea\u5df1\u7684\u8fd0\u884c\u8bbe\u7f6e\uff1b\u6ca1\u6709\u65c1\u6587\u4ef6\u6216\u8bfb\u4e0d\u61c2\u65f6\u5168\u90e8\u8ddf\u968f\u5168\u5c40\u3002 */
    @Synchronized
    fun settings(conversationId: String): ConversationSettings = runCatching {
        val f = settingsFile(conversationId).takeIf { it.isFile } ?: return@runCatching ConversationSettings()
        val o = Json.parseToJsonElement(f.readText()) as? JsonObject ?: return@runCatching ConversationSettings()
        val main = (o["main"] as? JsonObject)?.let { choice ->
            val id = str(choice, "id")?.takeIf(String::isNotEmpty) ?: return@let null
            when (str(choice, "kind")) {
                "model" -> ModelChoice.Model(id)
                "group" -> ModelChoice.Group(id)
                else -> null
            }
        }
        ConversationSettings(main)
    }.getOrDefault(ConversationSettings())

    /**
     * \u6539\u8fd9\u4e2a\u5bf9\u8bdd\u4e0b\u4e00\u6b21\u4efb\u52a1\u7684\u8fd0\u884c\u8bbe\u7f6e\uff1b\u9ed8\u8ba4\u8bbe\u7f6e\u5220\u6389\u65c1\u6587\u4ef6\uff0c\u4e0d\u7559\u4e0b\u7a7a\u6587\u4ef6\u3002
     * \u975e\u9ed8\u8ba4\u8bbe\u7f6e\u5148\u5199\u4e34\u65f6\u6587\u4ef6\u518d\u539f\u5b50\u66ff\u6362\uff0c\u5931\u8d25\u65f6\u4fdd\u7559\u6b64\u524d\u5b8c\u6574\u7684\u9009\u62e9\u3002
     */
    @Synchronized
    fun setSettings(conversationId: String, settings: ConversationSettings): Boolean {
        if (safe(conversationId) in deleted) return false
        val f = settingsFile(conversationId)
        val ok = runCatching {
            if (settings == ConversationSettings()) {
                !f.exists() || Files.deleteIfExists(f.toPath()).let { true }
            } else {
                dir.mkdirs()
                val json = buildJsonObject {
                    settings.main?.let { choice ->
                        put("main", buildJsonObject {
                            put("kind", if (choice is ModelChoice.Model) "model" else "group")
                            put("id", when (choice) {
                                is ModelChoice.Model -> choice.configId
                                is ModelChoice.Group -> choice.groupId
                            })
                        })
                    }
                }
                val tmp = File(dir, "${f.name}.tmp")
                tmp.writeText(json.toString())
                Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                true
            }
        }.getOrDefault(false)
        if (ok) _changes.tryEmit(conversationId)
        return ok
    }

    /**
     * \u628a [sourceId] \u7684\u8f6e\u6b21\u590d\u5236\u6210\u65b0\u5bf9\u8bdd [targetId],\u590d\u5236\u5230 [throughTurn](0 \u8d77,\u542b\u5728\u5185)\u4e3a\u6b62\u3002
     * \u6e90\u4e0d\u5b58\u5728\u3001\u6e90\u6587\u4ef6\u635f\u574f\u3001[throughTurn] \u8d8a\u754c\u3001\u76ee\u6807\u5df2\u6709\u5bf9\u8bdd\u6587\u4ef6\u65f6\u8fd4\u56de false,\u4ec0\u4e48\u90fd\u4e0d\u5199\u3002
     * [title] \u975e\u7a7a\u767d\u65f6\u5199\u6210\u65b0\u5bf9\u8bdd\u6807\u9898;[origin] \u975e\u7a7a\u65f6\u5199 `<targetId>.branch`\u3002
     * \u6807\u9898\u3001\u7f51\u9875\u6765\u6e90\u3001\u5206\u652f\u6765\u6e90\u90fd\u662f\u65c1\u6587\u4ef6,\u5199\u4e0d\u8fdb\u53bb\u4e0d\u5f71\u54cd\u5bf9\u8bdd\u672c\u8eab\u5df2\u590d\u5236\u597d\u3002
     */
    @Synchronized
    fun branch(
        sourceId: String,
        targetId: String,
        throughTurn: Int,
        title: String? = null,
        origin: BranchOrigin? = null,
    ): Boolean = copyBranch(sourceId, targetId, throughTurn, includeTurn = true, title, origin)

    /**
     * \u628a [sourceId] \u5728 [beforeTurn] \u4e4b\u524d\u7684\u8f6e\u6b21(\u4e0d\u542b\u8fd9\u4e00\u8f6e)\u590d\u5236\u6210\u65b0\u5bf9\u8bdd [targetId],\u7ed9\u300c\u4ece\u7528\u6237\u6d88\u606f\u91cd\u65b0\u95ee\u300d\u7528\u3002
     * [beforeTurn] \u4e3a 0 \u65f6\u65b0\u5bf9\u8bdd\u8fd8\u6ca1\u6709\u8f6e\u6b21(\u548c\u521a\u65b0\u5f00\u7684\u5bf9\u8bdd\u4e00\u6837,\u4e0d\u8fdb\u4fa7\u680f\u5217\u8868),\u7b2c\u4e00\u53e5\u8bdd\u5b58\u8fdb\u6765\u540e\u624d\u7b97\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u7b2c\u4e00\u8f6e\u3002
     * \u5176\u4f59\u6761\u4ef6\u540c [branch]\u3002
     */
    @Synchronized
    fun branchBefore(
        sourceId: String,
        targetId: String,
        beforeTurn: Int,
        title: String? = null,
        origin: BranchOrigin? = null,
    ): Boolean = copyBranch(sourceId, targetId, beforeTurn, includeTurn = false, title, origin)

    /** [branch] \u548c [branchBefore] \u5171\u7528:\u590d\u5236 [sourceId] \u7684\u524d [turn] \u8f6e([includeTurn] \u65f6\u8fde\u8fd9\u4e00\u8f6e),\u518d\u5199\u6807\u9898\u3001\u7f51\u9875\u6765\u6e90\u3001\u5206\u652f\u6765\u6e90\u3002 */
    private fun copyBranch(sourceId: String, targetId: String, turn: Int, includeTurn: Boolean, title: String?, origin: BranchOrigin?): Boolean {
        val source = file(sourceId)
        if (!source.isFile) return false
        val records = read(source) ?: return false
        if (turn !in records.indices) return false
        if (file(targetId).exists()) return false
        deleted -= safe(targetId)
        write(targetId, records.take(if (includeTurn) turn + 1 else turn))
        title?.let { writeTitle(targetId, it) }
        pageOrigin(sourceId)?.let { setPageOrigin(targetId, it) }
        // \u4eba\u683c\u4e0e\u9879\u76ee\u5f52\u5c5e\u8ddf\u7740\u5bf9\u8bdd\u8d70;\u5207\u6362\u8bb0\u5f55\u4e0d\u590d\u5236,\u65b0\u5bf9\u8bdd\u4ece\u5f53\u524d\u8fd9\u4e00\u4efd\u5f00\u59cb
        persona(sourceId)?.let { setPersona(targetId, it.personaId) }
        projectId(sourceId)?.let { setProject(targetId, it) }
        // \u5206\u652f\u53ea\u590d\u5236\u521b\u5efa\u65f6\u7684\u9009\u62e9\uff1b\u4e4b\u540e\u6e90\u5bf9\u8bdd\u548c\u5206\u652f\u5404\u81ea\u72ec\u7acb\u4fee\u6539\u3002
        settings(sourceId).main?.let { setSettings(targetId, ConversationSettings(it)) }
        origin?.let { writeBranchOrigin(targetId, it) }
        return true
    }

    /** \u5206\u652f\u6765\u6e90:\u4ece\u54ea\u4e2a\u5bf9\u8bdd\u7684\u7b2c\u51e0\u8f6e\u5206\u51fa\u6765\u7684;\u6ca1\u6709\u3001\u8bfb\u4e0d\u5230\u4e3a null\u3002\u653e\u5728 `<id>.branch` \u91cc\u3002 */
    @Synchronized
    fun branchOrigin(conversationId: String): BranchOrigin? = runCatching {
        val f = branchFile(conversationId).takeIf { it.isFile } ?: return@runCatching null
        val o = Json.parseToJsonElement(f.readText()) as? JsonObject ?: return@runCatching null
        val parentId = str(o, "parent")?.takeIf(String::isNotEmpty) ?: return@runCatching null
        val parentTurn = (o["turn"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()?.takeIf { it >= 0 } ?: return@runCatching null
        val afterTurn = (o["after"] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull() ?: return@runCatching null
        val at = (o["at"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: return@runCatching null
        BranchOrigin(parentId, parentTurn, afterTurn, at)
    }.getOrNull()

    /** \u5199\u5206\u652f\u6765\u6e90;\u5148\u5199\u4e34\u65f6\u6587\u4ef6\u518d\u6539\u540d,\u5199\u5230\u4e00\u534a\u88ab\u6740\u4e0d\u4f1a\u7559\u4e0b\u534a\u4e2a\u6587\u4ef6\u3002 */
    private fun writeBranchOrigin(conversationId: String, origin: BranchOrigin) {
        dir.mkdirs()
        val json = buildJsonObject {
            put("parent", origin.parentId); put("turn", origin.parentTurn); put("after", origin.afterTurn); put("at", origin.at)
        }
        val f = branchFile(conversationId)
        val tmp = File(dir, "${f.name}.tmp")
        runCatching {
            tmp.writeText(json.toString())
            if (!tmp.renameTo(f)) {
                f.writeText(json.toString())
                tmp.delete()
            }
        }
    }

    /** \u6587\u4ef6\u635f\u574f\u65f6\u5f53\u4f5c\u7a7a\u5bf9\u8bdd,\u4e0d\u8ba9\u5b83\u6321\u4f4f\u65b0\u4efb\u52a1\u3002 */
    @Synchronized
    fun turns(conversationId: String): List<Turn> = records(conversationId).map { it.first }

    private fun callsFile(id: String) = File(dir, "${file(id).name}.calls")
    private val callsJson = Json { ignoreUnknownKeys = true }

    /** \u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u7684\u8bed\u97f3\u901a\u8bdd([ConversationCall]),\u6309\u63a5\u901a\u5148\u540e;\u6ca1\u6253\u8fc7\u6216\u8bfb\u4e0d\u61c2\u65f6\u4e3a\u7a7a\u3002 */
    fun calls(conversationId: String): List<ConversationCall> = runCatching {
        val f = callsFile(conversationId).takeIf { it.isFile } ?: return@runCatching emptyList()
        callsJson.decodeFromString(ListSerializer(ConversationCall.serializer()), f.readText())
    }.getOrDefault(emptyList())

    /** \u8bb0\u4e0b(\u6216\u66f4\u65b0\u540c\u4e00\u7f16\u53f7\u7684)\u4e00\u901a\u901a\u8bdd;\u548c\u5bf9\u8bdd\u6587\u4ef6\u4e00\u8d77\u5220\u3002\u5199\u5b8c\u53d1\u4e00\u6b21 [changes]\u3002 */
    @Synchronized
    fun recordCall(conversationId: String, call: ConversationCall) {
        if (safe(conversationId) in deleted) return
        val next = calls(conversationId).upsert(call)
        dir.mkdirs()
        val dest = callsFile(conversationId)
        val tmp = File(dir, "${dest.name}.tmp")
        val ok = runCatching {
            tmp.writeText(callsJson.encodeToString(ListSerializer(ConversationCall.serializer()), next))
            Files.move(tmp.toPath(), dest.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        }.isSuccess
        if (ok) _changes.tryEmit(conversationId)
    }

    /** \u8fd9\u4e2a\u5bf9\u8bdd\u7684\u901a\u8bdd\u8bb0\u5f55,\u5199\u8fc7\u5c31\u91cd\u8bfb\u4e00\u6b21\u3002 */
    fun observeCalls(conversationId: String): Flow<List<ConversationCall>> =
        changes.filter { it == conversationId }.map { calls(conversationId) }
            .onStart { emit(calls(conversationId)) }.distinctUntilChanged().flowOn(Dispatchers.IO)

    /** \u8fd9\u4e2a\u5bf9\u8bdd\u5b58\u8fc7\u5185\u5bb9(\u6709\u5bf9\u8bdd\u6587\u4ef6);\u7a7a\u7f16\u53f7\u3001\u8bfb\u4e0d\u5230\u4e3a false\u3002 */
    @Synchronized
    fun exists(conversationId: String): Boolean = file(conversationId).isFile

    /** \u6bcf\u4e00\u8f6e\u8fde\u540c\u8fd9\u4e00\u8f6e\u5bfc\u51fa\u7684\u6587\u4ef6(\u6587\u4ef6\u5361\u7247)\u3002 */
    @Synchronized
    fun records(conversationId: String): List<Pair<Turn, List<SharedFile>>> {
        val f = file(conversationId)
        if (!f.isFile) return emptyList()
        return read(f).orEmpty()
    }

    internal data class RecordsSnapshot(
        val conversations: List<Pair<String, List<Pair<Turn, List<SharedFile>>>>>,
        val hasReadFailures: Boolean,
    )

    /** \u8bfb\u53d6\u6240\u6709\u5df2\u4fdd\u5b58\u7684\u5bf9\u8bdd\uff1b\u5355\u4e2a\u6587\u4ef6\u8bfb\u4e0d\u5230\u65f6\u4fdd\u7559\u5176\u4f59\u7ed3\u679c\u5e76\u6807\u8bb0\u5931\u8d25\u3002 */
    @Synchronized
    internal fun allRecords(): RecordsSnapshot {
        val exists = runCatching { dir.exists() }.getOrElse { return RecordsSnapshot(emptyList(), true) }
        if (!exists) return RecordsSnapshot(emptyList(), false)
        val files = runCatching { dir.listFiles { f -> f.isFile && f.name.endsWith(".json") && !f.name.endsWith(SETTINGS_SUFFIX) } }.getOrNull()
            ?: return RecordsSnapshot(emptyList(), true)
        var failed = false
        val conversations = files.sortedBy { it.name }.mapNotNull { f ->
            val records = runCatching { read(f) }.getOrNull()
            if (records == null) {
                failed = true
                null
            } else f.nameWithoutExtension to records
        }
        return RecordsSnapshot(conversations, failed)
    }

    /** \u8bfb\u4e0d\u61c2(\u4e0d\u662f JSON \u6570\u7ec4)\u65f6\u8fd4\u56de null\u3002 */
    private fun read(f: File): List<Pair<Turn, List<SharedFile>>>? = try {
        (Json.parseToJsonElement(readConversation(f)) as? JsonArray)?.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            fun field(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
            val turn = Turn(
                field("userText") ?: return@mapNotNull null, field("outcome").orEmpty(), field("status") ?: return@mapNotNull null, field("note"), field("runId"),
                memoryNotes = objects(o, "memoryNotes").mapNotNull { n ->
                    val kind = NoteKind.entries.find { it.name == str(n, "kind") } ?: return@mapNotNull null
                    MemoryNote(kind, str(n, "memoryId") ?: return@mapNotNull null, str(n, "undoToken"), str(n, "pendingId"))
                },
                usedMemory = (o["usedMemory"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList(),
                skillNotes = objects(o, "skillNotes").map { n -> SkillNote(str(n, "text").orEmpty(), str(n, "draftId"), str(n, "suspended")) },
                unconfirmed = (o["unconfirmed"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList(),
                result = field("result"),
                steers = (o["steers"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList(),
                interruptedReplies = (o["interruptedReplies"] as? JsonArray)?.map { (it as? JsonPrimitive)?.contentOrNull.orEmpty() } ?: emptyList(),
                finishedReplies = (o["finishedReplies"] as? JsonArray)?.map { (it as? JsonPrimitive)?.contentOrNull.orEmpty() } ?: emptyList(),
                groups = (o["groups"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList(),
                keptPage = field("keptPage"),
                keptPageClosed = field("keptPageClosed"),
                atMs = field("atMs")?.toLongOrNull(),
                audios = objects(o, "audios").mapNotNull(::audioOf),
                photos = objects(o, "photos").mapNotNull(::photoOf),
                videos = objects(o, "videos").mapNotNull(::videoOf),
                verified = field("verified")?.toBooleanStrictOrNull(),
                remoteTaskId = field("remoteTaskId"),
                outcomeSystemType = field("outcomeSystemType"),
                deskTasks = (o["deskTasks"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList(),
                callId = field("callId"),
            )
            turn to (o["files"] as? JsonArray).orEmpty().mapNotNull(::fileOf)
        }
    } catch (e: SerializationException) {
        null
    }

    private fun fileOf(e: kotlinx.serialization.json.JsonElement): SharedFile? {
        val o = e as? JsonObject ?: return null
        fun field(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
        return SharedFile(field("name") ?: return null, field("size")?.toLongOrNull() ?: 0, field("savedAs").orEmpty(), field("uri").orEmpty(), field("sha256"))
    }

    /**
     * \u5f80\u5bf9\u8bdd\u91cc\u5b58\u8fdb\u4e00\u8f6e\u3002\u6709\u65b0\u7684\u4e00\u8f6e\u5c31\u662f\u53c8\u6709\u52a8\u9759\u4e86,\u5f52\u6863\u7684\u5bf9\u8bdd\u81ea\u52a8\u53d6\u6d88\u5f52\u6863(\u548c\u4e3b\u6d41\u804a\u5929\u8f6f\u4ef6\u4e00\u81f4);
     * \u53ea\u6539\u5df2\u6709\u90a3\u4e00\u8f6e\u7684 [updateTurn] \u4e0d\u7b97\u3002
     */
    private fun audioOf(o: JsonObject): GeneratedAudio? {
        val path = str(o, "path") ?: return null
        return GeneratedAudio(path, str(o, "durationMs")?.toLongOrNull(), str(o, "text"), str(o, "atMs")?.toLongOrNull())
    }

    private fun photoOf(o: JsonObject): GeneratedPhoto? {
        val path = str(o, "path") ?: return null
        return GeneratedPhoto(path, str(o, "width")?.toIntOrNull() ?: 0, str(o, "height")?.toIntOrNull() ?: 0, str(o, "prompt"), str(o, "atMs")?.toLongOrNull())
    }

    private fun videoOf(o: JsonObject): com.orbit.assistant.core.chat.GeneratedVideo? {
        val path = str(o, "path") ?: return null
        return com.orbit.assistant.core.chat.GeneratedVideo(
            path,
            str(o, "durationMs")?.toLongOrNull(),
            str(o, "width")?.toIntOrNull() ?: 0,
            str(o, "height")?.toIntOrNull() ?: 0,
            str(o, "prompt"),
            str(o, "atMs")?.toLongOrNull(),
        )
    }

    @Synchronized
    fun append(conversationId: String, turn: Turn, files: List<SharedFile> = emptyList()) {
        bumpArchiveVersion(conversationId)
        deleted -= safe(conversationId)
        // \u5148\u89e3\u9664\u5f52\u6863\u518d\u5199:write \u53d1\u51fa\u7684 changes \u91cc\u8bfb\u5230\u7684\u5c31\u662f\u53d6\u6d88\u5f52\u6863\u540e\u7684\u72b6\u6001
        archiveFile(conversationId).delete()
        val f = file(conversationId)
        val prior = if (f.isFile) read(f) else emptyList()
        if (prior == null) {
            // \u635f\u574f\u7684\u6587\u4ef6\u632a\u5230\u4e00\u8fb9\u7559\u7740,\u4e0d\u62ff\u65b0\u5185\u5bb9\u8986\u76d6\u6389
            f.renameTo(File(dir, "${f.name}.corrupt-${System.currentTimeMillis()}"))
        }
        // \u65b0\u7684\u4e00\u8f6e\u8bb0\u4e0b\u5b58\u8fdb\u6765\u7684\u65f6\u523b;\u5e26\u65f6\u95f4\u6233\u7684(\u5206\u652f\u590d\u5236\u3001\u6062\u590d)\u7167\u539f\u6837\u4fdd\u7559
        val stored = if (turn.atMs == null) turn.copy(atMs = clock()) else turn
        write(conversationId, prior.orEmpty() + (stored to files))
    }

    /** \u6539\u8fd0\u884c\u7f16\u53f7\u4e3a [runId] \u7684\u90a3\u4e00\u8f6e(\u4efb\u52a1\u7ed3\u675f\u540e\u8865\u4e0a\u5224\u7684\u7ed3\u5c40\u3001\u8bb0\u5fc6\u4e0e\u6280\u80fd\u63d0\u793a);\u627e\u4e0d\u5230\u5c31\u4e0d\u52a8\u3002 */
    @Synchronized
    fun updateTurn(conversationId: String, runId: String, transform: (Turn) -> Turn) {
        val f = file(conversationId)
        if (!f.isFile) return
        val records = read(f) ?: return
        if (records.none { it.first.runId == runId }) return
        write(conversationId, records.map { (t, fs) -> (if (t.runId == runId) transform(t) else t) to fs })
    }

    /** \u8bb0\u5fc6\u5220\u4e86\u6216\u5168\u90e8\u6e05\u9664\u65f6:\u53bb\u6389\u6307\u5411\u8fd9\u4e9b\u6761\u76ee\u7684\u63d0\u793a\u548c\u300c\u7528\u5230\u300d\u8bb0\u5f55;[ids] \u4e3a null \u65f6\u53bb\u6389\u5168\u90e8\u3002 */
    @Synchronized
    fun stripMemory(ids: Set<String>?) {
        dir.listFiles { f -> f.isFile && f.name.endsWith(".json") && !f.name.endsWith(SETTINGS_SUFFIX) }.orEmpty().forEach { f ->
            val records = read(f) ?: return@forEach
            fun keep(id: String) = ids != null && id !in ids
            val stripped = records.map { (t, fs) -> t.copy(memoryNotes = t.memoryNotes.filter { keep(it.memoryId) }, usedMemory = t.usedMemory.filter(::keep)) to fs }
            if (stripped != records) write(f.name.removeSuffix(".json"), stripped)
        }
    }

    private fun write(conversationId: String, all: List<Pair<Turn, List<SharedFile>>>) {
        bumpArchiveVersion(conversationId)
        messageTimes.remove(file(conversationId).name)
        dir.mkdirs()
        val json = JsonArray(all.map { (it, fs) ->
            buildJsonObject {
                put("userText", it.userText); put("outcome", it.outcome); put("status", it.status)
                it.note?.let { n -> put("note", n) }; it.runId?.let { r -> put("runId", r) }; it.result?.let { r -> put("result", r) }
                it.verified?.let { v -> put("verified", v) }
                it.remoteTaskId?.let { id -> put("remoteTaskId", id) }
                it.outcomeSystemType?.let { type -> put("outcomeSystemType", type) }
                // \u53ea\u5b58\u79cd\u7c7b\u548c\u7f16\u53f7:\u8bb0\u5fc6\u5185\u5bb9\u53ea\u5728\u52a0\u5bc6\u7684\u8bb0\u5fc6\u6587\u4ef6\u91cc,\u754c\u9762\u73b0\u53d6
                if (it.memoryNotes.isNotEmpty()) put("memoryNotes", JsonArray(it.memoryNotes.map { n ->
                    buildJsonObject {
                        put("kind", n.kind.name); put("memoryId", n.memoryId)
                        n.undoToken?.let { t -> put("undoToken", t) }; n.pendingId?.let { p -> put("pendingId", p) }
                    }
                }))
                if (it.usedMemory.isNotEmpty()) put("usedMemory", JsonArray(it.usedMemory.map(::JsonPrimitive)))
                if (it.unconfirmed.isNotEmpty()) put("unconfirmed", JsonArray(it.unconfirmed.map(::JsonPrimitive)))
                if (it.steers.isNotEmpty()) put("steers", JsonArray(it.steers.map(::JsonPrimitive)))
                if (it.interruptedReplies.any(String::isNotEmpty)) put("interruptedReplies", JsonArray(it.interruptedReplies.map(::JsonPrimitive)))
                if (it.finishedReplies.any(String::isNotEmpty)) put("finishedReplies", JsonArray(it.finishedReplies.map(::JsonPrimitive)))
                if (it.groups.isNotEmpty()) put("groups", JsonArray(it.groups.map(::JsonPrimitive)))
                if (it.deskTasks.isNotEmpty()) put("deskTasks", JsonArray(it.deskTasks.map(::JsonPrimitive)))
                it.callId?.let { c -> put("callId", c) }
                it.keptPage?.let { h -> put("keptPage", h) }; it.keptPageClosed?.let { r -> put("keptPageClosed", r) }
                it.atMs?.let { t -> put("atMs", t) }
                if (it.audios.isNotEmpty()) put("audios", JsonArray(it.audios.map { a ->
                    buildJsonObject {
                        put("path", a.path); a.durationMs?.let { d -> put("durationMs", d) }
                        a.text?.let { t -> put("text", t) }; a.atMs?.let { t -> put("atMs", t) }
                    }
                }))
                if (it.photos.isNotEmpty()) put("photos", JsonArray(it.photos.map { p ->
                    buildJsonObject {
                        put("path", p.path); put("width", p.width); put("height", p.height)
                        p.prompt?.let { text -> put("prompt", text) }
                        p.atMs?.let { t -> put("atMs", t) }
                    }
                }))
                if (it.videos.isNotEmpty()) put("videos", JsonArray(it.videos.map { v ->
                    buildJsonObject {
                        put("path", v.path); v.durationMs?.let { d -> put("durationMs", d) }
                        put("width", v.width); put("height", v.height)
                        v.prompt?.let { t -> put("prompt", t) }; v.atMs?.let { t -> put("atMs", t) }
                    }
                }))
                if (it.skillNotes.isNotEmpty()) put("skillNotes", JsonArray(it.skillNotes.map { n ->
                    buildJsonObject { put("text", n.text); n.draftId?.let { d -> put("draftId", d) }; n.suspended?.let { x -> put("suspended", x) } }
                }))
                if (fs.isNotEmpty()) put("files", JsonArray(fs.map { f ->
                    buildJsonObject {
                        put("name", f.name); put("size", f.size); put("savedAs", f.savedAs); put("uri", f.uri)
                        f.sha256?.let { put("sha256", it) }
                    }
                }))
            }
        })
        // \u5148\u5199\u4e34\u65f6\u6587\u4ef6\u518d\u6539\u540d,\u5199\u5230\u4e00\u534a\u88ab\u6740\u4e0d\u4f1a\u7559\u4e0b\u534a\u4e2a\u6587\u4ef6
        val tmp = File(dir, "${file(conversationId).name}.tmp")
        tmp.writeText(json.toString())
        if (!tmp.renameTo(file(conversationId))) {
            file(conversationId).writeText(json.toString())
            tmp.delete()
        }
        firstMessages.remove(file(conversationId).name)
        _changes.tryEmit(conversationId)
    }

    private fun objects(o: JsonObject, k: String) = (o[k] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()
    private fun str(o: JsonObject, k: String) = (o[k] as? JsonPrimitive)?.contentOrNull

    companion object {
        /** App \u8fdb\u7a0b\u91cc\u5171\u7528\u7684\u90a3\u4e00\u4efd(\u8bfb\u5199\u90fd\u5728\u5b83\u7684\u9501\u91cc\u4e32\u884c)\u3002 */
        fun shared(context: Context): ConversationStore = (context.applicationContext as com.orbit.assistant.OrbitApp).conversations

        /** `current` \u6587\u4ef6\u91cc\u8868\u793a\u300c\u65b0\u5f00\u8fd8\u6ca1\u8bf4\u8bdd\u7684\u5bf9\u8bdd\u300d\u7684\u90a3\u4e2a\u503c(\u5bf9\u8bdd\u7f16\u53f7\u53ea\u4f1a\u662f\u5b57\u6bcd\u6570\u5b57\u3001`-`\u3001`_`,\u4e0d\u4f1a\u649e\u4e0a)\u3002 */
        private const val CURRENT_FRESH = "fresh"

        /** \u4eba\u683c\u5207\u6362\u8bb0\u5f55\u6700\u591a\u7559\u8fd9\u4e48\u591a\u6761\u3002 */
        private const val MAX_PERSONA_HISTORY = 50
        /** \u5bf9\u8bdd\u81ea\u5df1\u7684\u8fd0\u884c\u8bbe\u7f6e\uff1b\u4e0d\u662f\u4e00\u8f6e\u5bf9\u8bdd\uff0c\u4e0d\u8fdb\u5165\u5217\u8868\u3001\u5f52\u6863\u6216\u5bfc\u51fa\u3002 */
        private const val SETTINGS_SUFFIX = ".settings.json"
    }

    // id \u6765\u81ea newConversation \u6216\u5916\u90e8\u4f20\u5165,\u53ea\u7559\u5b89\u5168\u5b57\u7b26,\u514d\u5f97\u62fc\u51fa\u76ee\u5f55\u5916\u7684\u8def\u5f84
    private fun file(id: String) = File(dir, "${safe(id)}.json")
    private fun titleFile(id: String) = File(dir, "${safe(id)}.title")
    private fun pinFile(id: String) = File(dir, "${safe(id)}.pin")
    private fun pageFile(id: String) = File(dir, "${safe(id)}.page")
    private fun branchFile(id: String) = File(dir, "${safe(id)}.branch")
    private fun archiveFile(id: String) = File(dir, "${safe(id)}.archive")
    private fun restoreFile(id: String) = File(dir, "${safe(id)}.restored")
    private fun personaFile(id: String) = File(dir, "${safe(id)}.persona")
    private fun projectFile(id: String) = File(dir, "${safe(id)}.project")
    private fun deskParentFile(id: String) = File(dir, "${safe(id)}.desk_parent")
    private fun settingsFile(id: String) = File(dir, "${safe(id)}$SETTINGS_SUFFIX")

    /** \u7528\u6237\u6b64\u523b\u5728\u54ea\u4e2a\u5bf9\u8bdd,\u89c1 [CurrentChat];\u4e0d\u662f `.json`,\u4e0d\u8fdb [list]\u3002 */
    private fun currentFile() = File(dir, "current")
    private fun safe(id: String) = id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
}

data class ConversationSummary(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val pinnedAt: Long? = null,
    val page: PageOrigin? = null,
    val branchOf: BranchOrigin? = null,
    val archivedAt: Long? = null,
    /** \u6700\u8fd1\u4e00\u6b21\u624b\u52a8\u53d6\u6d88\u5f52\u6863\u7684\u65f6\u95f4;\u81ea\u52a8\u5f52\u6863\u7ed9\u5b83\u4e00\u6bb5\u5bbd\u9650\u3002 */
    val restoredAt: Long? = null,
    /** \u6240\u5c5e\u9879\u76ee\u7f16\u53f7;\u72ec\u7acb\u5bf9\u8bdd\u4e3a null\u3002 */
    val projectId: String? = null,
    /** \u8fd9\u4e2a\u5bf9\u8bdd\u5df2\u6709\u7684\u8f6e\u6570;\u53ea\u8bfb\u63a7\u5236\u53f0\u67e5\u8be2\u65f6\u586b,\u666e\u901a\u5217\u8868\u4e3a 0\u3002 */
    val turnCount: Int = 0,
)

/** \u5bf9\u8bdd\u7528\u7684\u4eba\u683c\u548c\u5207\u6362\u8bb0\u5f55;\u4eba\u683c\u672c\u8eab\u5728 PersonaStore \u91cc,\u8fd9\u91cc\u53ea\u5b58 id\u3002 */
data class PersonaBinding(val personaId: String, val history: List<PersonaSwitch> = emptyList())

/** \u4e00\u6b21\u4eba\u683c\u5207\u6362:[from] \u4e3a null \u8868\u793a\u4ece\u9ed8\u8ba4\u6362\u8fc7\u6765\u3002 */
data class PersonaSwitch(val at: Long, val from: String?, val to: String)

/** \u5206\u652f\u6765\u6e90:\u4ece [parentId] \u7684\u7b2c [parentTurn] \u8f6e(0 \u8d77)\u5206\u51fa\u6765\u7684;[afterTurn] \u4e3a false \u65f6\u662f\u590d\u5236\u5230\u8fd9\u4e00\u8f6e\u4e4b\u524d(\u7b2c 2 \u9636\u6bb5\u4ece\u7528\u6237\u6d88\u606f\u91cd\u65b0\u95ee)\u3002 */
data class BranchOrigin(val parentId: String, val parentTurn: Int, val afterTurn: Boolean, val at: Long)

/**
 * \u7528\u6237\u6b64\u523b\u5728\u54ea\u4e2a\u5bf9\u8bdd:App \u91cc\u65b0\u5f00\u3001\u8fd8\u6ca1\u8bf4\u8fc7\u8bdd\u7684\u662f [Fresh],\u6b63\u5728\u770b\u7684\u662f [Open];\u6ca1\u6709\u8bb0\u5f55(\u6ca1\u8fdb\u8fc7 Orbit\u3001\u65e7\u7248\u672c)\u4e3a null\u3002
 * \u60ac\u6d6e\u80f6\u56ca\u636e\u6b64\u63a5\u7740\u8be5\u63a5\u7684\u90a3\u4e2a,\u800c\u4e0d\u662f\u6309\u300c\u54ea\u4e2a\u5bf9\u8bdd\u6587\u4ef6\u6700\u540e\u88ab\u5199\u8fc7\u300d\u53bb\u731c——\u65b0\u5f00\u7684\u5bf9\u8bdd\u8fd8\u6ca1\u6709\u6587\u4ef6,\u731c\u51fa\u6765\u7684\u4f1a\u662f\u4e0a\u4e00\u4e2a\u3002
 */
sealed interface CurrentChat {
    data object Fresh : CurrentChat

    data class Open(val id: String) : CurrentChat
}

/** \u5bf9\u8bdd\u4ece\u54ea\u4e00\u9875\u5f00\u59cb:\u7f51\u5740\u3001\u4e3b\u673a\u540d\u3001\u9875\u9762\u6807\u9898(\u6ca1\u6709\u4e3a\u7a7a\u4e32)\u3002 */
data class PageOrigin(val url: String, val host: String, val title: String = "")
