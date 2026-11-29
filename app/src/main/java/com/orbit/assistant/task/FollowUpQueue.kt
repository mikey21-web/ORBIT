package com.orbit.assistant.task

import com.orbit.assistant.core.run.Attendance
import com.orbit.assistant.core.run.ChannelPeer
import com.orbit.assistant.core.run.RunOrigin
import com.orbit.assistant.core.run.RunProvenance
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.io.FileOutputStream

/** \u6392\u961f\u9879\u7684\u6765\u5386:\u7528\u6237\u660e\u786e\u9009\u4e86\u300c\u6392\u961f\u300d,\u6216\u5f15\u5bfc\u6ca1\u8d76\u4e0a\u5f53\u524d\u4efb\u52a1\u6536\u5c3e\u3001\u53ea\u80fd\u6392\u5230\u4e0b\u4e00\u4ef6\u3002 */
enum class QueuedSource { Explicit, Fallback }

/**
 * \u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u7b49\u7740\u4e0b\u4e00\u4ef6\u5f00\u59cb\u7684\u8bdd:\u7528\u6237\u9009\u4e86\u6392\u961f\u7684,\u6216\u6ca1\u6765\u5f97\u53ca\u4ea4\u7ed9\u5f53\u524d\u4efb\u52a1\u7684\u5f15\u5bfc\u3002
 * [claimed] \u53ea\u5728\u5185\u5b58\u91cc:\u670d\u52a1\u5df2\u7ecf\u53d6\u8d70\u3001\u6b63\u5728\u767b\u8bb0\u8fd0\u884c;\u8fdb\u7a0b\u6b64\u65f6\u88ab\u6740,\u91cd\u542f\u540e\u5b83\u4ecd\u662f\u5f85\u5904\u7406(\u5b81\u53ef\u91cd\u8dd1,\u4e0d\u80fd\u4e22)\u3002
 */
data class QueuedFollowUp(
    val id: String,
    val conversationId: String,
    val text: String,
    val createdAt: Long = 0L,
    val source: QueuedSource = QueuedSource.Explicit,
    val claimed: Boolean = false,
    /** \u6392\u961f\u4e0d\u80fd\u6539\u53d8\u4efb\u52a1\u8eab\u4efd\uff1b\u6062\u590d\u540e\u4ecd\u6309\u539f\u6e20\u9053\u6267\u884c\u3001\u56de\u590d\u5e76\u5e94\u7528\u5bf9\u5e94\u7684\u89e3\u9501\u7b56\u7565\u3002 */
    val provenance: RunProvenance = RunProvenance(),
    val channelPeer: ChannelPeer? = null,
    val channelMessageId: String? = null,
)

/** \u6392\u961f\u9879\u7684\u843d\u76d8\u65b9\u5f0f,\u6d4b\u8bd5\u91cc\u6362\u6210\u5185\u5b58\u5b9e\u73b0\u3002 */
interface FollowUpQueueStore {
    fun load(): List<QueuedFollowUp>
    fun save(items: List<QueuedFollowUp>)
}

/** \u53ea\u5b58\u5728\u5185\u5b58\u91cc\u7684\u961f\u5217,\u6d4b\u8bd5\u548c `FollowUpQueue` \u7684\u9ed8\u8ba4\u4f9d\u8d56\u7528\u3002 */
class MemoryFollowUpQueueStore(initial: List<QueuedFollowUp> = emptyList()) : FollowUpQueueStore {
    private var items = initial.toList()
    @Synchronized override fun load(): List<QueuedFollowUp> = items
    @Synchronized override fun save(items: List<QueuedFollowUp>) { this.items = items.toList() }
}

/**
 * App \u79c1\u6709\u76ee\u5f55\u91cc\u7684\u6392\u961f\u8d26\u672c:\u6bcf\u6b21\u589e\u5220\u5148\u5199\u4e34\u65f6\u6587\u4ef6\u3001\u843d\u76d8\u3001\u518d\u539f\u5b50\u66ff\u6362\u3002
 * \u8bfb\u4e0d\u51fa\u6765\u65f6\u628a\u539f\u6587\u4ef6\u632a\u5230 `.corrupt-\u65f6\u95f4\u6233` \u7559\u7740,\u5f53\u4f5c\u7a7a\u961f\u5217,\u4e0d\u8986\u76d6\u7528\u6237\u53ef\u80fd\u8fd8\u60f3\u770b\u7684\u6587\u4ef6\u3002
 * `claimed` \u4e0d\u843d\u76d8:\u8fdb\u7a0b\u5728\u53d6\u8d70\u4e4b\u540e\u3001\u8fd0\u884c\u767b\u8bb0\u4e4b\u524d\u88ab\u6740,\u91cd\u542f\u540e\u8fd9\u6761\u4ecd\u662f\u5f85\u5904\u7406\u3002
 */
class FileFollowUpQueueStore(private val file: File) : FollowUpQueueStore {
    @Synchronized override fun load(): List<QueuedFollowUp> {
        if (!file.isFile) return emptyList()
        return runCatching {
            Json.parseToJsonElement(file.readText()).jsonArray.mapNotNull { element ->
                val o = element as? JsonObject ?: return@mapNotNull null
                val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val conversationId = o["conversationId"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val text = o["text"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                QueuedFollowUp(
                    id = id,
                    conversationId = conversationId,
                    text = text,
                    createdAt = o["createdAt"]?.jsonPrimitive?.longOrNull ?: 0L,
                    source = QueuedSource.entries.firstOrNull { it.name == o["source"]?.jsonPrimitive?.contentOrNull }
                        ?: QueuedSource.Explicit,
                    provenance = provenance(o),
                    channelPeer = channelPeer(o),
                    channelMessageId = o["channelMessageId"]?.jsonPrimitive?.contentOrNull,
                )
            }.distinctBy { it.id }
        }.getOrElse {
            // \u574f\u6587\u4ef6\u7559\u7740,\u522b\u8ba9\u4e0b\u4e00\u6b21\u5199\u5165\u628a\u5b83\u76d6\u6389;\u540c\u4e00\u6beb\u79d2\u91cd\u590d\u65f6\u52a0\u4e2a\u5e8f\u53f7
            var backup = File(file.parentFile, file.name + ".corrupt-" + System.currentTimeMillis())
            var n = 1
            while (backup.exists()) backup = File(file.parentFile, file.name + ".corrupt-" + System.currentTimeMillis() + "-" + n++)
            runCatching { file.renameTo(backup) }
            emptyList()
        }
    }

    @Synchronized override fun save(items: List<QueuedFollowUp>) {
        file.parentFile?.mkdirs()
        val json = JsonArray(items.map { q ->
            buildJsonObject {
                put("id", q.id)
                put("conversationId", q.conversationId)
                put("text", q.text)
                put("createdAt", q.createdAt)
                put("source", q.source.name)
                put("provenance", buildJsonObject {
                    put("origin", q.provenance.origin.name)
                    put("attendance", q.provenance.attendance.name)
                })
                q.channelPeer?.let { peer -> put("channelPeer", buildJsonObject {
                    put("channelId", peer.channelId)
                    put("peerId", peer.peerId)
                    put("threadId", peer.threadId)
                }) }
                put("channelMessageId", q.channelMessageId)
            }
        }).toString()
        val temp = File(file.parentFile, file.name + ".tmp")
        FileOutputStream(temp).use { out -> out.write(json.toByteArray(Charsets.UTF_8)); out.fd.sync() }
        if (!temp.renameTo(file)) {
            temp.delete()
            error("follow-up queue rename failed")
        }
    }

    private fun provenance(o: JsonObject): RunProvenance {
        val value = o["provenance"] as? JsonObject ?: return RunProvenance()
        return RunProvenance(
            origin = RunOrigin.entries.firstOrNull { it.name == value["origin"]?.jsonPrimitive?.contentOrNull }
                ?: RunOrigin.Ui,
            attendance = Attendance.entries.firstOrNull { it.name == value["attendance"]?.jsonPrimitive?.contentOrNull }
                ?: Attendance.Present,
        )
    }

    private fun channelPeer(o: JsonObject): ChannelPeer? {
        val peer = o["channelPeer"] as? JsonObject ?: return null
        return runCatching {
            ChannelPeer(
                peer.getValue("channelId").jsonPrimitive.content,
                peer.getValue("peerId").jsonPrimitive.content,
                peer.getValue("threadId").jsonPrimitive.content,
            )
        }.getOrNull()
    }
}

/**
 * \u540c\u5bf9\u8bdd\u4e0b\u4e00\u4ef6\u4efb\u52a1\u7684\u6301\u4e45 FIFO:\u7528\u6237\u660e\u786e\u6392\u961f\u7684\u548c\u5f15\u5bfc fallback \u90fd\u5728\u8fd9\u91cc\u3002
 * \u670d\u52a1\u6309\u5bf9\u8bdd\u4e00\u6b21\u53ea\u53d6\u4e00\u4ef6([claimNext]);\u53d6\u8d70\u540e\u767b\u8bb0\u8fd0\u884c,\u771f\u6b63\u5f00\u59cb\u6267\u884c\u65f6\u518d [remove]\u3002
 * `changes` \u662f\u754c\u9762\u770b\u5230\u7684\u552f\u4e00\u6765\u6e90(\u5305\u62ec\u5df2 claim\u3001\u8fd8\u6ca1 remove \u7684\u9879,\u754c\u9762\u6309 `claimed` \u9690\u85cf)\u3002
 */
class FollowUpQueue(private val store: FollowUpQueueStore = MemoryFollowUpQueueStore()) {
    private val _changes = MutableStateFlow(store.load())
    val changes: StateFlow<List<QueuedFollowUp>> = _changes.asStateFlow()

    /** \u6309 id \u5e42\u7b49:\u540c\u4e00\u53e5\u53c8\u5165\u961f\u4e00\u6b21\u65f6\u6362\u6210\u672a claim \u7684\u65b0\u7248\u672c(\u53d1\u9001\u4e0e\u6536\u5c3e\u8d5b\u8dd1\u7528)\u3002 */
    @Synchronized
    fun add(item: QueuedFollowUp): Boolean {
        val current = _changes.value
        val next = if (current.any { it.id == item.id }) {
            current.map { if (it.id == item.id) item.copy(claimed = false) else it }
        } else current + item.copy(claimed = false)
        return publish(next)
    }

    /** \u7528\u6237\u53d6\u6d88:\u5df2\u7ecf claim(\u6b63\u5728\u5f00\u59cb)\u7684\u4e0d\u80fd\u53d6\u6d88\u3002 */
    @Synchronized
    fun cancel(id: String): QueuedFollowUp? {
        val item = _changes.value.firstOrNull { it.id == id && !it.claimed } ?: return null
        return if (publish(_changes.value.filterNot { it.id == id })) item else null
    }

    /**
     * \u53d6\u4e0b\u4e00\u4ef6:\u53ea\u7ed9\u6240\u5728\u5bf9\u8bdd\u7a7a\u95f2\u3001\u4e14\u8fd8\u6ca1 claim \u7684\u9879;\u7ed9\u4e86 [onlyConversation] \u65f6\u53ea\u770b\u90a3\u4e2a\u5bf9\u8bdd\u3002
     * \u4e0d\u7ed9\u5bf9\u8bdd\u65f6\u6bcf\u4e2a\u5bf9\u8bdd\u81f3\u591a\u53d6\u4e00\u4ef6(\u6309\u961f\u5217\u5148\u540e)\u3002claim \u4e0d\u843d\u76d8:\u767b\u8bb0\u524d\u6b7b\u4ea1\u4f1a\u91cd\u8bd5,\u767b\u8bb0\u540e\u7531\u8fd0\u884c\u8bb0\u5f55\u91cc\u7684 followUpId \u53bb\u91cd\u3002
     */
    @Synchronized
    fun claimNext(isFree: (String) -> Boolean, onlyConversation: String? = null,
        alreadyStarted: (QueuedFollowUp) -> Boolean = { false }): List<QueuedFollowUp> {
        val picked = mutableListOf<QueuedFollowUp>()
        val conversations = mutableSetOf<String>()
        for (item in _changes.value) {
            if (item.claimed || alreadyStarted(item)) continue
            if (onlyConversation != null && item.conversationId != onlyConversation) continue
            if (!conversations.add(item.conversationId)) continue
            if (!isFree(item.conversationId)) { conversations.remove(item.conversationId); continue }
            picked += item
            if (onlyConversation != null) break
        }
        if (picked.isEmpty()) return emptyList()
        val ids = picked.map { it.id }.toSet()
        _changes.value = _changes.value.map { if (it.id in ids) it.copy(claimed = true) else it }
        return picked
    }

    /** \u8fd0\u884c\u5f00\u59cb\u6267\u884c\u3001\u5df2\u767b\u8bb0\u8fd0\u884c\u9700\u8981\u6062\u590d\u53bb\u91cd,\u6216\u5bb9\u91cf\u6392\u961f\u88ab\u53d6\u6d88:\u628a\u8fd9\u4e00\u9879\u4ece\u8d26\u672c\u91cc\u62ff\u6389\u5e76\u843d\u76d8\u3002 */
    @Synchronized
    fun remove(id: String): Boolean {
        val current = _changes.value
        if (current.none { it.id == id }) return false
        return publish(current.filterNot { it.id == id })
    }

    /** \u7528\u6237\u6682\u505c\u4e86 Orbit:\u6574\u4e2a\u961f\u5217\u6e05\u7a7a\u5e76\u843d\u76d8,\u6062\u590d\u540e\u4e0d\u4f1a\u81ea\u5df1\u8dd1\u8d77\u6765\u3002\u8fd4\u56de\u62ff\u6389\u7684\u9879\u3002 */
    @Synchronized
    fun clear(): List<QueuedFollowUp> {
        val current = _changes.value
        if (current.isEmpty() || !publish(emptyList())) return emptyList()
        return current
    }

    @Synchronized
    fun dropConversation(conversationId: String) {
        val current = _changes.value
        if (current.none { it.conversationId == conversationId }) return
        publish(current.filterNot { it.conversationId == conversationId })
    }

    /** \u8fd9\u4e2a\u5bf9\u8bdd\u8fd8\u6ca1\u88ab\u53d6\u8d70\u7684\u6392\u961f\u9879,\u6309\u5148\u540e\u3002 */
    @Synchronized
    fun pendingFor(conversationId: String): List<QueuedFollowUp> =
        _changes.value.filter { it.conversationId == conversationId && !it.claimed }

    @Synchronized
    fun containsId(id: String): Boolean = _changes.value.any { it.id == id }

    @Synchronized
    fun contains(conversationId: String): Boolean =
        _changes.value.any { it.conversationId == conversationId && !it.claimed }

    /** \u5148\u843d\u76d8\u518d\u53d1\u5e03\u5185\u5b58\u72b6\u6001\uff1b\u5199\u76d8\u5931\u8d25\u65f6\u8c03\u7528\u65b9\u4e0d\u5f97\u628a\u8fd9\u4e00\u9879\u62a5\u544a\u4e3a\u5df2\u6301\u4e45\u6392\u961f\u3002 */
    private fun publish(items: List<QueuedFollowUp>): Boolean {
        val next = items.toList()
        return runCatching {
            store.save(next)
            _changes.value = next
        }.isSuccess
    }
}
