package com.orbit.assistant.memory

import com.orbit.assistant.core.learn.memory.ProfileBackend
import com.orbit.assistant.core.learn.memory.ProfileEntry
import com.orbit.assistant.settings.KeyCipher
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** \u4e0e\u666e\u901a\u8bb0\u5fc6\u5206\u5f00\u7684\u7528\u6237\u753b\u50cf\u6587\u4ef6\uff1b\u5168\u91cf\u539f\u5b50\u66ff\u6362\uff0c\u4fdd\u7559\u88ab\u66ff\u4ee3\u6761\u76ee\u3002 */
class FileProfileBackend(private val file: File, private val cipher: KeyCipher) : ProfileBackend {
    private val codec = ListSerializer(ProfileEntry.serializer())

    @Synchronized override fun read(): List<ProfileEntry> =
        if (!file.exists()) emptyList() else Json.decodeFromString(codec, cipher.decrypt(file.readBytes()).toString(Charsets.UTF_8))

    @Synchronized override fun write(entries: List<ProfileEntry>) {
        file.parentFile.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeBytes(cipher.encrypt(Json.encodeToString(codec, entries).toByteArray(Charsets.UTF_8)))
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }
}
