package com.orbit.assistant.task

import com.orbit.assistant.core.run.ChildPhase
import com.orbit.assistant.core.run.ChildRecord
import com.orbit.assistant.core.run.ChildRunStore
import java.io.File
import java.io.FileOutputStream
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/** \u5b50 Run \u7684\u72ec\u7acb\u8d26\u672c\uff1b\u91cd\u542f\u65f6\u8fdb\u884c\u4e2d\u7684\u5b50 Run \u53d8\u6210\u672a\u77e5\uff0c\u7edd\u4e0d\u81ea\u52a8\u91cd\u8dd1\u6216\u7ed9\u7528\u6237\u5355\u72ec\u6295\u9012\u3002 */
class FileChildRunStore(private val file: File) : ChildRunStore {
    private val records = linkedMapOf<String, ChildRecord>()

    init {
        if (file.isFile) runCatching { Json.decodeFromString<List<ChildRecord>>(file.readText()) }.onSuccess { loaded ->
            loaded.forEach { records[it.id] = if (it.phase == ChildPhase.Running) it.copy(phase = ChildPhase.Unknown) else it }
            if (loaded.any { it.phase == ChildPhase.Running }) persist()
        }.onFailure { file.copyTo(File(file.parentFile, file.name + ".corrupt"), overwrite = true) }
    }

    @Synchronized override fun save(record: ChildRecord) { records[record.id] = record; persist() }
    @Synchronized override fun get(id: String) = records[id]
    @Synchronized override fun all() = records.values.toList()

    private fun persist() {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, file.name + ".tmp")
        FileOutputStream(temp).use { out -> out.write(Json.encodeToString(records.values.toList()).toByteArray()); out.fd.sync() }
        check(temp.renameTo(file)) { "child run store rename failed" }
    }
}
