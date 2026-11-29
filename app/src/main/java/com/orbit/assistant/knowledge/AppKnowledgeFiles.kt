package com.orbit.assistant.knowledge

import com.orbit.assistant.core.learn.knowledge.AppKnowledgeDraft
import com.orbit.assistant.core.learn.knowledge.AppKnowledgeDraftStore
import com.orbit.assistant.core.learn.knowledge.AppKnowledgeStage
import com.orbit.assistant.core.learn.knowledge.AppKnowledgeTrial
import com.orbit.assistant.core.learn.knowledge.LearnedNote
import com.orbit.assistant.core.learn.knowledge.FrontMatter
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * App \u77e5\u8bc6\u8865\u5145\u7684\u5404\u4e2a\u7248\u672c\u4e0e\u9636\u6bb5\u8d26\u672c;\u5f85\u786e\u8ba4\u7684(\u8349\u7a3f)\u4e0d\u4f1a\u88ab\u77e5\u8bc6\u5e93\u8bfb\u53d6\u3002\u6bcf\u4e2a App \u81f3\u591a\u4e00\u4efd\u5f85\u786e\u8ba4\u7684\u3001\u53ea\u6ce8\u5165\u4e00\u4efd
 * ([AppKnowledgeTrial.inUse]):\u6536\u4e0b\u7684\u4fee\u8ba2\u8bd5\u7528\u671f\u95f4\u9876\u66ff\u65e7\u7684\u90a3\u4efd,\u8f6c\u6b63\u5f0f\u624d\u628a\u65e7\u7684\u5f52\u6863,\u88ab\u5f52\u6863\u5c31\u6362\u56de\u65e7\u7684
 * (\u6539\u52a8\u524d\u7684\u6587\u4ef6\u90fd\u7559\u5728 archive \u91cc)\u3002
 */
class AppKnowledgeFiles(dir: File) : AppKnowledgeDraftStore {
    private val root = File(dir, "knowledge/app-drafts")
    private val archive = File(root, "archive")
    private val journal = File(root, "changes.jsonl")
    private val idPattern = Regex("[A-Za-z0-9_-]+")

    @Synchronized override fun all(): List<AppKnowledgeDraft> =
        root.listFiles { f -> f.isDirectory && f.name != "archive" && idPattern.matches(f.name) }.orEmpty()
            .mapNotNull { d ->
                runCatching {
                    val row = Json.decodeFromString(AppKnowledgeDraft.serializer(), File(d, "meta.json").readText())
                    row.copy(markdown = File(d, "APP.md").readText())
                }.getOrNull()
            }

    @Synchronized override fun putPending(draft: AppKnowledgeDraft): Boolean {
        val rows = all()
        if (!idPattern.matches(draft.id) || !idPattern.matches(draft.appName) ||
            draft.stage != AppKnowledgeStage.Draft ||
            rows.any { it.appName == draft.appName && it.stage == AppKnowledgeStage.Draft } || stale(draft, rows)) return false
        save(draft)
        return true
    }

    @Synchronized override fun approve(id: String): Boolean {
        val rows = all()
        val old = rows.firstOrNull { it.id == id && it.stage == AppKnowledgeStage.Draft } ?: return false
        if (stale(old, rows)) {
            save(old.copy(stage = AppKnowledgeStage.Archived))
            return false
        }
        save(old.copy(stage = AppKnowledgeStage.Trial))
        archiveStale(old.appName)
        return true
    }

    @Synchronized override fun reject(id: String): Boolean {
        val old = all().firstOrNull { it.id == id && it.stage != AppKnowledgeStage.Archived } ?: return false
        save(old.copy(stage = AppKnowledgeStage.Archived))
        archiveStale(old.appName)
        return true
    }

    /** \u8bd5\u7528\u7684\u662f\u6ce8\u5165\u7684\u90a3\u4efd;\u8f6c\u6b63\u5f0f\u65f6\u5b83\u9876\u66ff\u8fc7\u7684\u65e7\u7248\u672c\u4e00\u5e76\u5f52\u6863,\u5f52\u6863\u65f6\u65e7\u7248\u672c\u81ea\u7136\u6362\u56de\u6765\u3002 */
    @Synchronized override fun recordTrial(appName: String, good: Boolean): AppKnowledgeDraft? {
        val rows = all()
        val old = AppKnowledgeTrial.inUse(rows, appName)?.takeIf { it.stage == AppKnowledgeStage.Trial } ?: return null
        val next = AppKnowledgeTrial.next(old, good)
        if (next.stage == AppKnowledgeStage.Verified) rows.filter {
            it.appName == appName && it.id != old.id && (it.stage == AppKnowledgeStage.Trial || it.stage == AppKnowledgeStage.Verified)
        }.forEach { save(it.copy(stage = AppKnowledgeStage.Archived)) }
        save(next)
        archiveStale(appName)
        return next
    }

    /** \u6bcf\u4e2a App \u6ce8\u5165\u7684\u90a3\u4efd;\u65e7\u7248\u672c\u8d77\u8349\u7684\u662f\u5e26\u5934\u90e8\u7684\u6574\u4efd APP.md,\u53ea\u53d6\u6b63\u6587\u3002 */
    @Synchronized override fun notes(): Map<String, LearnedNote> {
        val rows = all()
        return rows.map { it.appName }.distinct().mapNotNull { app -> AppKnowledgeTrial.inUse(rows, app) }
            .associate { row -> row.appName to LearnedNote(FrontMatter.parse(row.markdown).second.trim(), trial = row.stage == AppKnowledgeStage.Trial) }
    }

    /** \u4fee\u8ba2\u8d77\u8349\u65f6\u5bf9\u7740\u7684\u90a3\u4efd\u5df2\u7ecf\u4e0d\u662f\u73b0\u5728\u6ce8\u5165\u7684\u4e86(\u53e6\u4e00\u4efd\u4fee\u8ba2\u5148\u6536\u4e0b\u4e86):\u6536\u4e0b\u5b83\u4f1a\u4e22\u6389\u90a3\u4e00\u4efd\u3002 */
    private fun stale(draft: AppKnowledgeDraft, rows: List<AppKnowledgeDraft>) =
        draft.revises != AppKnowledgeTrial.inUse(rows, draft.appName)?.id

    /**
     * \u5728\u7528\u7684\u90a3\u4efd\u53d8\u4e86(\u6536\u4e0b\u3001\u5f52\u6863\u3001\u8bd5\u7528\u6539\u4e86\u9636\u6bb5)\u4e4b\u540e,\u5bf9\u7740\u522b\u7684\u90a3\u4efd\u8d77\u8349\u7684\u5f85\u786e\u8ba4\u4fee\u8ba2\u518d\u4e5f\u6536\u4e0d\u4e0b:\u5f52\u6863,
     * \u514d\u5f97\u5b83\u4e00\u76f4\u5360\u7740\u300c\u6bcf\u4e2a App \u81f3\u591a\u4e00\u4efd\u5f85\u786e\u8ba4\u7684\u300d,\u6321\u4f4f\u8fd9\u4e2a App \u5f80\u540e\u7684\u8349\u7a3f\u3002
     */
    private fun archiveStale(appName: String) {
        val rows = all()
        rows.filter { it.appName == appName && it.stage == AppKnowledgeStage.Draft && stale(it, rows) }
            .forEach { save(it.copy(stage = AppKnowledgeStage.Archived)) }
    }

    private fun save(row: AppKnowledgeDraft) {
        val d = File(root, row.id)
        if (d.exists()) {
            val revision = UUID.randomUUID().toString()
            d.copyRecursively(File(archive, revision), overwrite = true)
            journal.parentFile.mkdirs()
            journal.appendText(revision + " " + row.id + " " + row.stage + " " + System.currentTimeMillis() + "\n")
        }
        d.mkdirs()
        atomic(File(d, "APP.md"), row.markdown)
        atomic(File(d, "meta.json"), Json.encodeToString(AppKnowledgeDraft.serializer(), row.copy(markdown = "")))
    }

    private fun atomic(file: File, content: String) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(content)
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }
}
