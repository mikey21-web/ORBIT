package com.orbit.assistant.teach

import com.orbit.assistant.core.learn.teach.TeachCodec
import com.orbit.assistant.core.learn.teach.TeachSession
import com.orbit.assistant.core.learn.teach.TeachSkill
import com.orbit.assistant.core.learn.teach.TeachTrace
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** \u4e00\u4efd\u793a\u8303\u8f68\u8ff9\uff0c\u53ea\u7559\u5408\u5e76\u540e\u7684\u6b65\u9aa4\u3002\u653e\u5f03\u3001\u62d2\u7edd\u3001\u5220\u9664\u6216\u6536\u4e0b\u540e\u6574\u4e2a\u76ee\u5f55\u5220\u6389\u3002 */
class TeachFiles(dir: File) {
    private val root = File(dir, "teach")
    private val file = File(root, "session.json")

    @Synchronized fun load(): TeachSession? {
        if (!file.isFile) return null
        val text = try {
            file.readText()
        } catch (e: Exception) {
            delete()
            return null
        }
        val session = try {
            TeachCodec.decode(text)
        } catch (e: Exception) {
            delete()
            return null
        }
        if (!TeachSkill.ID.matches(session.id)) {
            delete()
            return null
        }
        val redacted = TeachTrace.redactStored(session)
        if (redacted != session) runCatching { save(redacted) }
        return redacted
    }

    @Synchronized fun save(session: TeachSession) {
        if (!TeachSkill.ID.matches(session.id)) return
        root.mkdirs()
        val tmp = File(root, "session.json.tmp")
        tmp.writeText(TeachCodec.encode(session))
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    @Synchronized fun delete() {
        root.deleteRecursively()
    }
}
