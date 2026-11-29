package com.orbit.assistant.task

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import android.util.Log
import com.orbit.assistant.core.run.ChannelPeer
import com.orbit.assistant.core.run.Delivery
import com.orbit.assistant.core.run.DeliveryRecord
import com.orbit.assistant.core.run.DeliveryState
import com.orbit.assistant.core.run.OutboxStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.io.FileOutputStream

/** \u9001\u8fbe\u8d26\u672c\u6301\u4e45\u5316\uff1bAttempting \u5728\u8fdb\u7a0b\u91cd\u542f\u540e\u662f\u7ed3\u679c\u4e0d\u660e\uff0c\u4e0d\u80fd\u81ea\u52a8\u91cd\u53d1\u3002 */
class FileOutboxStore(private val file: File) : OutboxStore {
    private val records = linkedMapOf<String, DeliveryRecord>()

    init {
        if (file.isFile) runCatching {
            Json.parseToJsonElement(file.readText()).jsonArray.forEach { item ->
                val o = item.jsonObject
                val id = o.getValue("id").jsonPrimitive.content
                val threadId = o.getValue("threadId").jsonPrimitive.content
                val peer = ChannelPeer(o.getValue("channelId").jsonPrimitive.content,
                    o.getValue("peerId").jsonPrimitive.content, threadId)
                val text = o["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val delivery: Delivery = when (o.getValue("kind").jsonPrimitive.content) {
                    "ask" -> Delivery.Ask(id, threadId, o.getValue("askId").jsonPrimitive.content,
                        Delivery.Ask.Kind.valueOf(o.getValue("askKind").jsonPrimitive.content), text)
                    "result" -> Delivery.Result(id, threadId, text,
                        o["restored"]?.jsonPrimitive?.content == "true", o["title"]?.jsonPrimitive?.contentOrNull ?: tr(R.string.notif_result_title))
                    "progress" -> Delivery.Progress(id, threadId, text)
                    "image" -> Delivery.Image(id, threadId, o.getValue("uri").jsonPrimitive.content,
                        o.getValue("name").jsonPrimitive.content, o.getValue("size").jsonPrimitive.content.toLong(),
                        o["sha256"]?.jsonPrimitive?.contentOrNull)
                    else -> Delivery.Notice(id, threadId, text)
                }
                records[id] = DeliveryRecord(peer, delivery, DeliveryState.valueOf(o.getValue("state").jsonPrimitive.content))
            }
        }.onFailure {
            Log.e("OrbitOutbox", "outbox could not be read; preserving damaged file", it)
            file.copyTo(File(file.parentFile, file.name + ".corrupt"), overwrite = true)
            records.clear()
        }
    }

    @Synchronized override fun get(id: String): DeliveryRecord? = records[id]
    @Synchronized override fun all(): List<DeliveryRecord> = records.values.toList()

    @Synchronized override fun save(record: DeliveryRecord) = saveAll(listOf(record))

    @Synchronized override fun saveAll(records: List<DeliveryRecord>) {
        if (records.isEmpty()) return
        val next = LinkedHashMap(this.records)
        records.forEach { next[it.delivery.id] = it }
        file.parentFile?.mkdirs()
        val json = JsonArray(next.values.map { r -> buildJsonObject {
            val d = r.delivery
            put("id", d.id); put("threadId", d.threadId)
            put("channelId", r.peer.channelId); put("peerId", r.peer.peerId)
            put("state", r.state.name)
            when (d) {
                is Delivery.Ask -> {
                    put("kind", "ask"); put("askId", d.askId); put("askKind", d.kind.name)
                    put("text", d.text)
                }
                is Delivery.Result -> {
                    put("kind", "result"); put("text", d.text); put("restored", d.restored); put("title", d.title)
                }
                is Delivery.Progress -> { put("kind", "progress"); put("text", d.text) }
                is Delivery.Image -> {
                    put("kind", "image"); put("uri", d.uri); put("name", d.name); put("size", d.size)
                    d.sha256?.let { put("sha256", it) }
                }
                is Delivery.Notice -> { put("kind", "notice"); put("text", d.text) }
            }
        } }).toString()
        val temp = File(file.parentFile, file.name + ".tmp")
        FileOutputStream(temp).use { out -> out.write(json.toByteArray(Charsets.UTF_8)); out.fd.sync() }
        check(temp.renameTo(file)) { "outbox rename failed" }
        this.records.clear()
        this.records.putAll(next)
    }
}
