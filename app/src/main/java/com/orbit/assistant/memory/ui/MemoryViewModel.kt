package com.orbit.assistant.memory.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.core.learn.memory.MemoryIndex
import com.orbit.assistant.core.learn.memory.MemoryItem
import com.orbit.assistant.core.learn.memory.MemoryKind
import com.orbit.assistant.core.learn.memory.MemoryRejected
import com.orbit.assistant.core.learn.memory.MemorySource
import com.orbit.assistant.core.learn.memory.MemoryStatus
import com.orbit.assistant.core.learn.memory.MemoryStore
import com.orbit.assistant.core.learn.memory.TaskMemory
import com.orbit.assistant.core.learn.memory.TaskMemoryStore
import com.orbit.assistant.core.learn.knowledge.FrontMatter
import com.orbit.assistant.core.learn.skills.SkillDrafter
import com.orbit.assistant.core.learn.skills.SkillImport
import com.orbit.assistant.core.assembly.knownToolNames
import com.orbit.assistant.core.learn.skills.PersonalSkill
import com.orbit.assistant.core.learn.skills.PersonalSkills
import com.orbit.assistant.core.learn.skills.SkillStatus
import com.orbit.assistant.core.learn.knowledge.AppKnowledgeDraftStore
import com.orbit.assistant.core.learn.knowledge.AppKnowledgeDrafter
import com.orbit.assistant.core.learn.knowledge.AppKnowledgeStage
import com.orbit.assistant.core.learn.knowledge.AppKnowledgeTrial
import com.orbit.assistant.settings.MemorySettings
import com.orbit.assistant.settings.MemorySwitches
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import com.orbit.assistant.i18n.uiLocale
import com.orbit.assistant.core.assembly.knownTools
import com.orbit.assistant.core.tool.Verb
import com.orbit.assistant.settings.ui.models.edit
import com.orbit.assistant.voice.ui.nameOf

/** \u9875\u9762\u4e09\u6bb5:\u5df2\u8bb0\u4e0b\u7684\u3001\u4e2a\u4eba\u6280\u80fd\u3001\u7b49\u4f60\u786e\u8ba4\u7684(\u5f85\u6279\u51c6\u7684\u505a\u6cd5 + \u6280\u80fd\u4e0e App \u77e5\u8bc6\u8349\u7a3f)\u3002 */
enum class Segment { Memories, Skills, Pending }

/** \u5217\u8868\u91cc\u7684\u4e00\u6761\u8bb0\u5fc6;[source] \u662f\u300c\u4f60\u5728 10 \u6708 23 \u65e5\u8bf4:\u300e…\u300f\u300d\u6216\u300c\u4f60\u624b\u5199\u7684\u300d\u3002 */
data class Row(
    val id: String, val kind: MemoryKind, val content: String, val keywords: List<String>, val source: String,
    val pinned: Boolean, val pending: Boolean, val replaces: String?,
)

/** [clearStage]:0 \u6ca1\u5728\u6e05\u9664,1 \u7b2c\u4e00\u6b21\u786e\u8ba4,2 \u7b2c\u4e8c\u6b21\u786e\u8ba4\u3002[message] \u662f\u4e00\u6b21\u6027\u7684\u63d0\u793a(\u6bd4\u5982\u300c\u8fd9\u7c7b\u4fe1\u606f\u6211\u4e0d\u4f1a\u8bb0\u300d)\u3002 */
data class MemoryUi(
    val segment: Segment = Segment.Memories,
    val query: String = "",
    val pending: List<Row> = emptyList(),
    val rows: List<Row> = emptyList(),
    val brokenNotice: String? = null,
    val switches: MemorySwitches = MemorySwitches(),
    val message: String? = null,
    val clearStage: Int = 0,
    val skills: SkillsUi = SkillsUi(),
) {
    /** \u300c\u5f85\u786e\u8ba4\u300d\u6bb5\u7684\u6761\u6570:\u5f85\u6279\u51c6\u7684\u8bb0\u5fc6 + \u6280\u80fd\u8349\u7a3f + \u8fd8\u6ca1\u6536\u4e0b\u7684 App \u77e5\u8bc6\u8349\u7a3f\u3002 */
    val pendingCount: Int get() = pending.size + skills.drafts.size + skills.appKnowledge.count { it.stage == AppKnowledgeStage.Draft }
}

/**
 * \u300c\u8bb0\u5fc6\u4e0e\u6280\u80fd\u300d\u9875\u7684\u72b6\u6001:\u5206\u6bb5\u3001\u641c\u7d22(\u7a7a\u67e5\u8be2\u6309\u66f4\u65b0\u65f6\u95f4\u5012\u5e8f)\u3001\u5f85\u6279\u51c6\u7684\u505a\u6cd5\u7f6e\u9876\u3001\u7f16\u8f91\u3001\u7f6e\u9876\u3001\u5220\u9664\u3001\u624b\u5199\u65b0\u589e\u3001
 * \u5168\u90e8\u6e05\u9664(\u4e24\u6b21\u786e\u8ba4)\u548c\u4e09\u4e2a\u5f00\u5173\u3002\u6280\u80fd\u5206\u6bb5\u89c1 [SkillsUi]\u3002
 */
class MemoryViewModel(
    private val store: MemoryStore,
    private val settings: MemorySettings,
    private val skills: PersonalSkills?,
    scope: CoroutineScope,
    brokenNotice: StateFlow<String?> = MutableStateFlow(null),
    /** \u5168\u90e8\u6e05\u9664:\u8bb0\u5fc6\u6587\u4ef6\u3001\u574f\u6587\u4ef6\u53e6\u5b58\u3001\u4e2a\u4eba\u6280\u80fd\u90fd\u5220\u6389\u5e76\u91cd\u5efa\u5bc6\u94a5\u3002 */
    private val wipe: () -> Unit = { store.clearAll() },
    private val clock: () -> Long = System::currentTimeMillis,
    /** \u5220\u6389\u4e86\u4e00\u6761\u8bb0\u5fc6:\u5bf9\u8bdd\u91cc\u6307\u5411\u5b83\u7684\u63d0\u793a\u4e5f\u53bb\u6389\u3002 */
    private val onForgotten: (String) -> Unit = {},
    /** \u6536\u4e0b\u6539\u8fc7\u7684\u6280\u80fd\u65f6\u6821\u9a8c\u63d0\u5230\u7684\u5de5\u5177\u540d\u3002 */
    private val toolNames: Set<String> = knownToolNames(),
    /** \u8dd1\u6280\u80fd\u811a\u672c\u7684\u5de5\u5177\u540d\u3002 */
    private val scriptTool: String? = knownTools().nameOf(Verb.RunBundledScript),
    /** \u6536\u4e0b\u6539\u8fc7\u7684\u6280\u80fd\u65f6:\u63d0\u5230\u8dd1\u811a\u672c\u7684\u5de5\u5177\u7684,\u811a\u672c\u5f97\u662f\u6e05\u5355\u91cc\u6807\u4e3a\u53ef\u8fd0\u884c\u7684\u3002 */
    private val runnableScripts: Set<String> = emptySet(),
    private val appDrafts: AppKnowledgeDraftStore? = null,
    /** \u5185\u7f6e\u6280\u80fd\u7684\u540d\u5b57:\u5bfc\u5165\u7684\u6280\u80fd\u4e0d\u80fd\u7528\u3002 */
    private val builtinSkillNames: Set<String> = emptySet(),
    /** \u793a\u8303\u8349\u7a3f\u6536\u4e0b\u3001\u62d2\u7edd\u6216\u5220\u9664\u540e\u6e05\u6389\u672c\u673a\u8f68\u8ff9\u3002 */
    private val onSkillRetired: (PersonalSkill) -> Unit = {},
    /** \u8de8\u4f1a\u8bdd\u4efb\u52a1\u6458\u8981;\u5f00\u5173\u5173\u7740\u6216\u6ca1\u7ed9\u65f6\u4e3a null\u3002 */
    private val taskMemory: TaskMemoryStore? = null,
) {
    private val local = MutableStateFlow(MemoryUi())
    private val skillsVersion = MutableStateFlow(0)

    /** \u8de8\u4f1a\u8bdd\u4efb\u52a1\u6458\u8981(\u65b0\u7684\u5728\u524d);\u5f00\u5173\u5173\u7740\u65f6\u6052\u4e3a\u7a7a\u3002 */
    val tasks: StateFlow<List<TaskMemory>> = taskMemory?.items ?: MutableStateFlow(emptyList())

    val ui: StateFlow<MemoryUi> = combine(local, store.items, settings.switches, brokenNotice, skillsVersion) { l, items, sw, broken, _ ->
        val all = filtered(items, l.query)
        l.copy(
            pending = all.filter { it.status == MemoryStatus.pending }.map(::row),
            rows = all.filter { it.status == MemoryStatus.active }.map(::row),
            brokenNotice = broken, switches = sw,
            skills = skillsUi(),
        )
    }.stateIn(scope, SharingStarted.Eagerly, MemoryUi())

    fun select(s: Segment) = local.update { it.copy(segment = s) }
    fun search(q: String) = local.update { it.copy(query = q) }
    fun dismissMessage() = local.update { it.copy(message = null) }

    fun edit(id: String, content: String, keywords: List<String>) =
        report(store.update(id, content, keywords, MemorySource("manual", atMs = clock())).exceptionOrNull())
    fun setPinned(id: String, pinned: Boolean) = store.setPinned(id, pinned)
    fun delete(id: String) {
        if (store.forget(id).isSuccess) onForgotten(id)
    }
    fun approve(id: String) { store.approve(id) }
    /** \u5f85\u6279\u51c6\u7684\u505a\u6cd5\u70b9\u300c\u4e0d\u8981\u300d= \u5220\u9664\u3002 */
    fun reject(id: String) = delete(id)

    fun add(kind: MemoryKind, content: String, keywords: List<String>) =
        report(store.add(kind, content, keywords, MemorySource("manual", atMs = clock())).exceptionOrNull())

    fun requestClear() = local.update { it.copy(clearStage = 1) }
    fun cancelClear() = local.update { it.copy(clearStage = 0) }
    fun confirmClear() {
        val stage = local.value.clearStage
        if (stage == 2) wipe()
        local.update { it.copy(clearStage = if (stage == 1) 2 else 0) }
        skillsVersion.update { it + 1 }
    }

    fun setSwitches(transform: (MemorySwitches) -> MemorySwitches) = settings.update(transform)

    /** \u5220\u6389\u4e00\u6761\u4efb\u52a1\u6458\u8981(\u8de8\u4f1a\u8bdd\u68c0\u7d22\u7528\u7684\u7ecf\u9a8c\u7f13\u5b58)\u3002 */
    fun deleteTask(id: String) { taskMemory?.forget(id) }

    private fun report(e: Throwable?) {
        val msg = when ((e as? MemoryRejected)?.code) {
            null -> null
            "sensitive" -> tr(R.string.memory_sensitive)
            "too_long" -> tr(R.string.memory_too_long)
            "memory_full" -> tr(R.string.memory_full)
            "unavailable" -> tr(R.string.memory_unavailable)
            else -> tr(R.string.memory_not_changed)
        }
        if (msg != null) local.update { it.copy(message = msg) }
    }

    private fun filtered(items: List<MemoryItem>, query: String): List<MemoryItem> =
        if (query.isBlank()) items.sortedByDescending { it.updatedAt }
        else MemoryIndex(items).search(query, items.size.coerceAtLeast(1), includePending = true).map { it.first }

    private fun row(m: MemoryItem) = Row(m.id, m.kind, m.content, m.keywords, sourceLine(m.source), m.pinned, m.status == MemoryStatus.pending, m.replaces)

    // ---- \u6280\u80fd\u5206\u6bb5 ----
    private fun skillsUi(): SkillsUi = skills?.let { SkillsUi.of(it, appDrafts) } ?: SkillsUi()
    private fun skillsChanged() = skillsVersion.update { it + 1 }

    /**
     * \u6536\u4e0b\u8349\u7a3f;[edited] \u662f\u7528\u6237\u6539\u8fc7\u7684\u5168\u6587,\u548c\u8d77\u8349\u51fa\u6765\u7684\u4e00\u6837\u8981\u8fc7\u683c\u5f0f\u4e0e\u5b89\u5168\u6821\u9a8c,\u4e0d\u8fc7\u5c31\u4e0d\u6536\u5e76\u8bf4\u660e\u3002
     * \u5bfc\u5165\u7684\u8349\u7a3f\u662f\u522b\u4eba\u5199\u7684,\u6ca1\u6539\u8fc7\u4e5f\u7167\u6837\u518d\u6821\u9a8c\u4e00\u904d;\u81ea\u5b66\u7684\u8349\u7a3f\u8d77\u8349\u65f6\u5df2\u6309\u90a3\u6b21\u8fd0\u884c\u7684\u5de5\u5177\u6821\u9a8c\u8fc7,\u6ca1\u6539\u8fc7\u5c31\u4e0d\u518d\u67e5\u3002
     */
    fun approveSkill(draftId: String, edited: String? = null) {
        val p = skills ?: return
        val checked = edited ?: p.drafts()[draftId]?.takeIf { it.imported }?.markdown
        val problem = checked?.let { SkillDrafter.validate(it, toolNames, scriptTool, runnableScripts) }
        if (problem != null) {
            local.update { it.copy(message = SKILL_PROBLEMS[problem] ?: tr(R.string.skill_bad_format)) }
            return
        }
        val before = p.drafts()[draftId]
        if (p.approve(draftId, edited) == null) {
            local.update { it.copy(message = tr(R.string.skill_changed)) }
        } else before?.let(onSkillRetired)
        skillsChanged()
    }

    fun rejectSkill(draftId: String) {
        val before = skills?.drafts()?.get(draftId)
        skills?.reject(draftId)
        before?.let(onSkillRetired)
        skillsChanged()
    }

    /**
     * \u5bfc\u5165\u522b\u4eba\u5206\u4eab\u7684\u6280\u80fd\u5168\u6587:\u8fc7\u4e86\u6821\u9a8c\u653e\u8fdb\u300c\u5f85\u786e\u8ba4\u300d\u5e76\u5207\u8fc7\u53bb,\u8fd4\u56de null;\u4e0d\u8fc7\u5c31\u8fd4\u56de\u539f\u56e0,\u7531\u5bfc\u5165\u6846\u81ea\u5df1\u663e\u793a(\u6846\u8fd8\u5f00\u7740,\u7c98\u7684\u5b57\u4e0d\u4e22)\u3002
     */
    fun importSkill(text: String): String? {
        val p = skills ?: return tr(R.string.skill_bad_format)
        return when (val r = SkillImport.prepare(text, p, builtinSkillNames, toolNames, scriptTool, runnableScripts, UUID.randomUUID().toString(), clock())) {
            is SkillImport.Result.Ready -> {
                p.putPending(r.id, r.skill)
                skillsChanged()
                local.update { it.copy(segment = Segment.Pending, message = tr(R.string.skill_imported)) }
                null
            }
            is SkillImport.Result.Rejected -> SKILL_PROBLEMS[r.problem] ?: tr(R.string.skill_bad_format)
        }
    }

    fun approveAppDraft(id: String) { appDrafts?.approve(id); skillsChanged() }
    fun rejectAppDraft(id: String) { appDrafts?.reject(id); skillsChanged() }

    fun suspendSkill(name: String) = changeSkill(name) { it.copy(status = SkillStatus.suspended) }

    /** \u6062\u590d\u65f6\u6e05\u6389\u65e7\u7ed3\u679c,\u514d\u5f97\u4e0b\u4e00\u6b21\u4e00\u4e0d\u987a\u53c8\u9a6c\u4e0a\u88ab\u505c\u7528\u3002 */
    fun restoreSkill(name: String) = changeSkill(name) {
        it.copy(status = it.restoredStatus(), outcomes = emptyList())
    }

    fun deleteSkill(name: String) {
        val before = skills?.get(name)
        skills?.remove(name)
        before?.let(onSkillRetired)
        skillsChanged()
    }

    fun restorePreviousSkill(name: String) {
        val p = skills ?: return
        val revision = p.revisions(name).firstOrNull() ?: return
        if (!p.restore(revision.id)) local.update { it.copy(message = tr(R.string.skill_restore_failed)) }
        skillsChanged()
    }

    private fun changeSkill(name: String, change: (PersonalSkill) -> PersonalSkill) {
        val p = skills ?: return
        p.get(name)?.let { p.put(change(it)) }
        skillsChanged()
    }

    companion object {
        private val SKILL_PROBLEMS get() = mapOf(
            "sensitive" to tr(R.string.memory_sensitive),
            "invalid_name" to tr(R.string.skill_invalid_name),
            "missing_description" to tr(R.string.skill_missing_description),
            "missing_section" to tr(R.string.skill_missing_section),
            "too_long" to tr(R.string.skill_too_long),
            "unknown_tool" to tr(R.string.skill_unknown_tool),
            "builtin_name" to tr(R.string.skill_builtin_name),
            "draft_pending" to tr(R.string.skill_draft_pending),
        )

        fun sourceLine(s: MemorySource): String =
            if (s.type == "manual") tr(R.string.memory_manual)
            else SimpleDateFormat(tr(R.string.date_pattern_md), uiLocale()).format(Date(s.atMs)).let { day ->
                // Orbit \u81ea\u5df1\u5f52\u7eb3\u51fa\u6765\u7684:\u5f15\u7684\u662f\u7528\u6237\u63d0\u51fa\u8981\u6c42\u7684\u90a3\u53e5\u8bdd,\u4e0d\u80fd\u8bf4\u6210\u300c\u4f60\u8bf4\u7684\u300d
                if (s.type == com.orbit.assistant.core.learn.memory.MemoryContext.INFERRED) tr(R.string.memory_inferred, day, s.quote.orEmpty())
                else if (s.channel != null && s.channel != "Ui") tr(R.string.memory_said_via, day, s.channel, s.quote.orEmpty())
                else tr(R.string.memory_said, day, s.quote.orEmpty())
            }
    }
}

/**
 * \u4e00\u4efd App \u77e5\u8bc6\u8865\u5145\u3002\u5f85\u786e\u8ba4\u7684:[revision] \u4e3a true \u662f\u5bf9\u5728\u7528\u90a3\u4efd\u7684\u4fee\u8ba2,\u5426\u5219\u662f\u7b2c\u4e00\u6b21\u8865\u5145;
 * [changedLines] \u662f\u76f8\u5bf9\u5728\u7528\u90a3\u4efd(\u7b2c\u4e00\u6b21\u8865\u5145\u65f6\u76f8\u5bf9\u7a7a\u767d)\u52a0\u4e86\u3001\u53bb\u6389\u7684\u884c\u3002
 * [replaced]:\u6536\u4e0b\u7684\u4fee\u8ba2\u6b63\u5728\u8bd5\u7528,\u6682\u65f6\u9876\u66ff\u4e86\u8fd9\u4e00\u4efd(\u4e0d\u6ce8\u5165;\u4fee\u8ba2\u88ab\u5f52\u6863\u5c31\u6362\u56de\u6765)\u3002
 */
data class AppKnowledgeRow(val id: String, val name: String, val markdown: String, val stage: AppKnowledgeStage,
    val revision: Boolean = false, val changedLines: List<String> = emptyList(), val replaced: Boolean = false)

/** \u6280\u80fd\u5206\u6bb5\u7684\u5185\u5bb9:\u5f85\u6536\u4e0b\u7684\u8349\u7a3f\u548c\u5df2\u6536\u4e0b\u7684\u4e2a\u4eba\u6280\u80fd(\u5728\u7528\u7684\u5728\u524d)\u3002 */

data class SkillsUi(val drafts: List<SkillRow> = emptyList(), val installed: List<SkillRow> = emptyList(),
    val appKnowledge: List<AppKnowledgeRow> = emptyList()) {
    companion object {
        fun of(skills: PersonalSkills, appDrafts: AppKnowledgeDraftStore? = null): SkillsUi {
            val installed = skills.list()
            val byName = installed.associateBy { it.name }
            val drafts = skills.drafts().map { (id, d) ->
                row(id, d).copy(changedLines = d.replacesDraftOf?.let { byName[it] }?.let { changedLines(it.markdown, d.markdown) }.orEmpty())
            }
            val all = appDrafts?.all().orEmpty()
            val byId = all.associateBy { it.id }
            val appRows = all.filter { it.stage != AppKnowledgeStage.Archived }.map { d ->
                val row = AppKnowledgeRow(d.id, d.display.ifBlank { d.appName }, d.markdown, d.stage)
                if (d.stage != AppKnowledgeStage.Draft) row.copy(replaced = AppKnowledgeTrial.inUse(all, d.appName)?.id != d.id)
                else row.copy(revision = d.revises != null,
                    changedLines = changedLines(d.revises?.let { byId[it] }?.markdown?.let(AppKnowledgeDrafter::facts).orEmpty(), d.markdown))
            }
            return SkillsUi(drafts, installed.sortedBy { it.status == SkillStatus.suspended }.map { row(it.name, it, skills) }, appRows)
        }

        private fun row(id: String, s: PersonalSkill, skills: PersonalSkills? = null): SkillRow {
            val meta = FrontMatter.parse(s.markdown).first
            return SkillRow(
                id, s.name, (meta["display"] as? String)?.takeIf { it.isNotBlank() } ?: s.name, meta["description"] as? String ?: "",
                s.markdown, suspended = s.status == SkillStatus.suspended, trial = s.status == SkillStatus.trial,
                canRestore = skills?.revisions(s.name)?.isNotEmpty() == true,
                recent = s.outcomes.takeLast(3).map(::outcomeLabel),
                userCreated = s.createdByUser,
                imported = s.imported,
            )
        }

        /** \u66f4\u65b0\u8349\u7a3f\u76f8\u5bf9\u539f\u6765\u90a3\u4efd(\u6280\u80fd\u6216 App \u77e5\u8bc6\u8865\u5145):\u300c+ \u300d\u65b0\u589e\u7684\u884c\u3001\u300c- \u300d\u53bb\u6389\u7684\u884c(\u4e0d\u6bd4\u7a7a\u884c)\u3002 */
        fun changedLines(old: String, new: String): List<String> {
            val before = old.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            val after = new.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            return after.filter { it !in before }.map { "+ $it" } + before.filter { it !in after }.map { "- $it" }
        }

        private fun outcomeLabel(o: String) = when (o) {
            "verified" -> tr(R.string.verify_passed)
            "unverified" -> tr(R.string.verify_unverified)
            "verifier_rejected" -> tr(R.string.verify_returned)
            else -> tr(R.string.capsule_failed)
        }
    }
}

/** [id] \u662f\u8349\u7a3f\u7f16\u53f7(\u5df2\u6536\u4e0b\u7684\u4e3a\u6280\u80fd\u540d);[changedLines] \u662f\u66f4\u65b0\u8349\u7a3f\u76f8\u5bf9\u539f\u6280\u80fd\u6539\u4e86\u7684\u884c\u3002 */
data class SkillRow(
    val id: String, val name: String, val display: String, val description: String, val markdown: String,
    val suspended: Boolean = false, val trial: Boolean = false, val canRestore: Boolean = false,
    val recent: List<String> = emptyList(), val changedLines: List<String> = emptyList(),
    /** \u7528\u6237\u5728\u4efb\u52a1\u91cc\u8981\u6c42\u5199\u4e0b\u7684(\u4e0d\u662f\u4ece\u529e\u6210\u7684\u4efb\u52a1\u91cc\u5b66\u6765\u7684)\u3002 */
    val userCreated: Boolean = false,
    /** \u4ece\u522b\u4eba\u5206\u4eab\u7684\u5168\u6587\u5bfc\u5165\u7684\u3002 */
    val imported: Boolean = false,
)
