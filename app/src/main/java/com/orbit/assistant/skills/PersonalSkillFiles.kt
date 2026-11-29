package com.orbit.assistant.skills

import com.orbit.assistant.core.learn.skills.PersonalSkill
import com.orbit.assistant.core.learn.skills.PersonalSkills
import com.orbit.assistant.core.learn.skills.SkillStatus
import com.orbit.assistant.core.learn.skills.SkillRevision
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * \u4e2a\u4eba\u6280\u80fd `skills/personal/<name>/`\u3001\u5f85\u6536\u4e0b\u8349\u7a3f `skills/pending/<id>/`,\u5404\u542b `SKILL.md` + `meta.json`,\u660e\u6587
 * (\u6c89\u6dc0\u65f6\u5df2\u53bb\u6389\u4e2a\u4eba\u4fe1\u606f,\u4fbf\u4e8e\u67e5\u770b\u4e0e\u8c03\u8bd5)\u3002SKILL.md \u8bfb\u4e0d\u51fa\u6216\u7f3a\u5931\u65f6\u7167\u6837\u5217\u51fa,\u7531\u6280\u80fd\u76ee\u5f55\u62a5\u300c\u574f\u4e86\u300d,\u4e0d\u9759\u9ed8\u6d88\u5931\u3002
 */
class PersonalSkillFiles(dir: File) : PersonalSkills {
    private val personalDir = File(dir, "skills/personal")
    private val pendingDir = File(dir, "skills/pending")
    private val archiveDir = File(dir, "skills/archive")
    private val journal = File(dir, "skills/changes.jsonl")

    @Synchronized override fun list(): List<PersonalSkill> = readAll(personalDir)

    @Synchronized override fun get(name: String): PersonalSkill? =
        if (PersonalSkills.NAME.matches(name)) read(File(personalDir, name), name) else null

    @Synchronized override fun put(s: PersonalSkill) {
        require(PersonalSkills.NAME.matches(s.name)) { "invalid skill name: ${s.name}" }
        archive(s.name, "put")
        write(File(personalDir, s.name), s)
    }

    @Synchronized override fun update(name: String, transform: (PersonalSkill) -> PersonalSkill?): PersonalSkill? {
        val next = get(name)?.let(transform) ?: return null
        require(next.name == name) { "update must keep the name" }
        archive(name, "update")
        write(File(personalDir, name), next)
        return next
    }

    @Synchronized override fun remove(name: String) {
        if (PersonalSkills.NAME.matches(name)) {
            archive(name, "remove")
            File(personalDir, name).deleteRecursively()
        }
    }

    @Synchronized override fun pending(): List<PersonalSkill> = drafts().values.toList()

    @Synchronized override fun drafts(): Map<String, PersonalSkill> =
        pendingDir.listFiles { f -> f.isDirectory && ID.matches(f.name) }.orEmpty().sortedBy { it.name }
            .mapNotNull { d -> read(d, null)?.let { d.name to it.copy(status = SkillStatus.pending) } }.toMap()

    @Synchronized override fun putPending(id: String, s: PersonalSkill) {
        require(ID.matches(id)) { "invalid draft id: $id" }
        require(PersonalSkills.NAME.matches(s.name)) { "invalid skill name: ${s.name}" }
        write(File(pendingDir, id), s.copy(status = SkillStatus.pending))
    }

    @Synchronized override fun approve(id: String, editedMarkdown: String?): PersonalSkill? {
        if (!ID.matches(id)) return null
        val draftDir = File(pendingDir, id)
        val draft = read(draftDir, null) ?: return null
        // \u66f4\u65b0\u8349\u7a3f\u6536\u4e0b\u540e\u8986\u76d6\u5b83\u6307\u5411\u7684\u90a3\u4efd\u5df2\u6709\u6280\u80fd
        val name = draft.replacesDraftOf?.takeIf { PersonalSkills.NAME.matches(it) } ?: draft.name
        if (draft.replacesDraftOf != null && draft.baseHash != null &&
            get(name)?.markdown?.let { PersonalSkills.fingerprint(it) } != draft.baseHash) return null
        // \u5934\u90e8\u540d\u5b57\u8ddf\u5b58\u653e\u7684\u540d\u5b57\u8d70:\u66f4\u65b0\u8349\u7a3f\u3001\u7528\u6237\u6539\u8fc7\u7684\u5168\u6587\u90fd\u53ef\u80fd\u5bf9\u4e0d\u4e0a
        val markdown = PersonalSkills.withName(editedMarkdown ?: draft.markdown, name)
        val skill = draft.copy(name = name, markdown = markdown, status = SkillStatus.trial, replacesDraftOf = null, baseHash = null)
        archive(name, "approve")
        write(File(personalDir, name), skill)
        draftDir.deleteRecursively()
        return skill
    }

    @Synchronized override fun reject(id: String) {
        if (ID.matches(id)) {
            val d = File(pendingDir, id)
            if (d.exists()) {
                val revision = UUID.randomUUID().toString()
                d.copyRecursively(File(archiveDir, revision), overwrite = true)
                log(revision, "reject", id, false)
                d.deleteRecursively()
            }
        }
    }

    /** \u64a4\u9500\u4e00\u6b21\u5220\u9664\u6216\u8986\u76d6\uff1a\u53ea\u63a5\u53d7\u672c\u5730\u6539\u52a8\u65e5\u5fd7\u4e2d\u7684\u65e7\u7248\u672c\uff0c\u4e0d\u4ece\u5916\u90e8\u8def\u5f84\u8bfb\u3002 */
    @Synchronized override fun revisions(name: String): List<SkillRevision> {
        if (!PersonalSkills.NAME.matches(name)) return emptyList()
        return journal.takeIf { it.exists() }?.useLines { lines -> lines.mapNotNull { line ->
            val row = runCatching { Json.parseToJsonElement(line) as? JsonObject }.getOrNull() ?: return@mapNotNull null
            if ((row["name"] as? JsonPrimitive)?.contentOrNull != name || row["hadPrevious"] != JsonPrimitive(true)) return@mapNotNull null
            SkillRevision((row["revision"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null,
                (row["operation"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                (row["at"] as? JsonPrimitive)?.longOrNull ?: 0L)
        }.toList() }?.asReversed() ?: emptyList()
    }

    @Synchronized override fun restore(revision: String): Boolean {
        if (!ID.matches(revision)) return false
        val row = journal.takeIf { it.exists() }?.useLines { lines -> lines.mapNotNull {
            runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull()
        }.firstOrNull { (it["revision"] as? JsonPrimitive)?.contentOrNull == revision } } ?: return false
        if (row["hadPrevious"] != JsonPrimitive(true)) return false
        val name = (row["name"] as? JsonPrimitive)?.contentOrNull?.takeIf(PersonalSkills.NAME::matches) ?: return false
        val before = File(archiveDir, revision)
        if (!before.isDirectory || read(before, name) == null) return false
        archive(name, "restore")
        before.copyRecursively(File(personalDir, name), overwrite = true)
        log(UUID.randomUUID().toString(), "restored", name, true)
        return true
    }

    private fun archive(name: String, operation: String) {
        val previous = File(personalDir, name)
        val revision = UUID.randomUUID().toString()
        val existed = previous.isDirectory
        if (existed) previous.copyRecursively(File(archiveDir, revision), overwrite = true)
        log(revision, operation, name, existed)
    }

    private fun log(revision: String, operation: String, name: String, existed: Boolean) {
        journal.parentFile.mkdirs()
        journal.appendText(buildJsonObject {
            put("revision", revision); put("at", System.currentTimeMillis()); put("operation", operation)
            put("name", name); put("hadPrevious", existed)
        }.toString() + "\n")
    }

    private fun readAll(root: File): List<PersonalSkill> =
        root.listFiles { f -> f.isDirectory }.orEmpty().sortedBy { it.name }.mapNotNull { read(it, null) }

    /** [expectedName] \u4e3a null \u65f6\u540d\u5b57\u53d6 meta.json(\u8349\u7a3f\u76ee\u5f55\u540d\u662f\u7f16\u53f7),\u7f3a\u4e86\u5c31\u7528\u76ee\u5f55\u540d\u3002 */
    private fun read(d: File, expectedName: String?): PersonalSkill? {
        if (!d.isDirectory) return null
        val meta = try {
            File(d, META).takeIf { it.exists() }?.readText()?.let { Json.parseToJsonElement(it) as? JsonObject }
        } catch (e: SerializationException) {
            null
        }
        fun str(k: String) = (meta?.get(k) as? JsonPrimitive)?.contentOrNull
        val md = File(d, SKILL_FILE).takeIf { it.exists() }?.readText() ?: ""
        return PersonalSkill(
            name = expectedName ?: str("name") ?: d.name,
            markdown = md,
            status = str("status")?.let { s -> SkillStatus.entries.find { it.name == s } } ?: SkillStatus.active,
            learnedFrom = str("learnedFrom"),
            replacesDraftOf = str("replacesDraftOf"),
            createdAt = (meta?.get("createdAt") as? JsonPrimitive)?.longOrNull ?: 0L,
            outcomes = (meta?.get("outcomes") as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList(),
            baseHash = str("baseHash"),
            source = str("source"),
        )
    }

    private fun write(d: File, s: PersonalSkill) {
        d.mkdirs()
        val meta = buildJsonObject {
            put("name", s.name)
            put("status", s.status.name)
            s.learnedFrom?.let { put("learnedFrom", it) }
            s.replacesDraftOf?.let { put("replacesDraftOf", it) }
            put("createdAt", s.createdAt)
            put("outcomes", JsonArray(s.outcomes.map(::JsonPrimitive)))
            s.baseHash?.let { put("baseHash", it) }
            s.source?.let { put("source", it) }
        }
        atomicWrite(File(d, SKILL_FILE), s.markdown)
        atomicWrite(File(d, META), meta.toString())
    }

    private fun atomicWrite(f: File, text: String) {
        val tmp = File(f.parentFile, "${f.name}.tmp")
        tmp.writeText(text)
        Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    private companion object {
        const val SKILL_FILE = "SKILL.md"
        const val META = "meta.json"
        val ID = Regex("[A-Za-z0-9_-]+")
    }
}
