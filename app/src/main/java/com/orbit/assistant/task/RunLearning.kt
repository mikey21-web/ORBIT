package com.orbit.assistant.task

import com.orbit.assistant.core.general.NOTICES_READ
import com.orbit.assistant.core.proactive.ObservedContext
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.core.agent.LearnGate
import com.orbit.assistant.core.agent.RunOutcome
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.learn.knowledge.FrontMatter
import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import com.orbit.assistant.core.learn.knowledge.KnowledgeStore
import com.orbit.assistant.core.learn.knowledge.AppKnowledgeDrafter
import com.orbit.assistant.core.learn.knowledge.AppKnowledgeDraftStore
import com.orbit.assistant.core.learn.knowledge.AppKnowledgeStage
import com.orbit.assistant.core.learn.knowledge.AppRunInput
import com.orbit.assistant.core.learn.memory.Change
import com.orbit.assistant.core.learn.memory.MemoryExtractor
import com.orbit.assistant.core.learn.memory.MemorySource
import com.orbit.assistant.core.learn.memory.MemoryStore
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.screen.observation.PlaceKind
import com.orbit.assistant.core.run.RunOrigin
import com.orbit.assistant.core.learn.skills.DraftInput
import com.orbit.assistant.core.learn.skills.DraftResult
import com.orbit.assistant.core.learn.skills.Eligibility
import com.orbit.assistant.core.learn.skills.PersonalSkills
import com.orbit.assistant.core.learn.skills.SkillDrafter
import com.orbit.assistant.core.learn.skills.SkillFollow
import com.orbit.assistant.core.learn.skills.SkillNote
import com.orbit.assistant.core.learn.skills.SkillOutcomes
import com.orbit.assistant.core.learn.skills.SkillResult
import com.orbit.assistant.core.learn.skills.SkillStatus
import com.orbit.assistant.core.screen.map.ScreenMapBuilder
import com.orbit.assistant.core.screen.map.ScreenMapGrower
import com.orbit.assistant.core.screen.map.ScreenMapStore
import com.orbit.assistant.memory.RunNotes
import com.orbit.assistant.settings.MemorySwitches
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.orbit.assistant.core.tool.ToolIndex

/** \u4e00\u6b21\u8fd0\u884c\u7ed3\u675f\u540e,\u5b66\u4e1c\u897f\u8981\u7528\u7684\u5168\u90e8\u6750\u6599;\u7531 [TaskRun] \u5728\u4efb\u52a1\u6536\u5c3e\u65f6\u4ea4\u51fa\u3002 */
data class RunAftermath(
    val conversationId: String,
    val runId: String?,
    val goal: String,
    val end: TaskState,
    /** \u7528\u6237\u672c\u6b21\u8bf4\u7684\u8bdd;\u8bb0\u5fc6\u5173\u7740\u65f6\u4e3a\u7a7a\u3002 */
    val utterances: List<String>,
    /** \u4efb\u52a1\u4e2d memory_save / memory_edit \u5199\u4e0b\u7684\u53d8\u66f4\u3002 */
    val saved: List<Change>,
    val usedMemory: List<String>,
    val toolNames: Set<String>,
    /** \u6309\u540d\u5b57\u67e5\u5de5\u5177\u505a\u7684\u52a8\u4f5c\u3002 */
    val tools: ToolIndex,
    /** \u8fd9\u6b21\u8fd0\u884c\u7684\u4e8b\u4ef6(\u4ece\u8fd0\u884c\u8bb0\u5f55\u8bfb);\u8bfb\u4e0d\u5230\u4e3a\u7a7a\u3002 */
    val events: suspend () -> List<RunEvent>,
    val origin: RunOrigin = RunOrigin.Ui,
    val knowledge: KnowledgeStore? = null,
    /** \u4ea4\u51fa\u56de\u7b54\u540e\u5224\u7684\u7ed3\u5c40;\u53ea\u4ece\u529e\u6210\u7684\u5b66([LearnGate])\u3002\u6ca1\u5224\u6210\u3001\u6ca1\u5224\u8fc7\u4e3a [RunOutcome.Unknown]\u3002 */
    val outcome: RunOutcome = RunOutcome.Unknown,
    /**
     * \u8fd9\u6bb5\u5bf9\u8bdd\u91cc\u6709\u901a\u77e5\u63d0\u9192([com.orbit.assistant.core.agent.NoticeTurn]),\u6216\u8fd9\u6b21\u4efb\u52a1\u5f00\u5de5\u65f6\u5e26\u4e86\u4ece\u901a\u77e5\u91cc\u5f97\u6765\u7684\u90a3\u4e00\u6bb5
     * ([com.orbit.assistant.core.proactive.ObservedContext]):\u7528\u6237\u5728\u8fd9\u91cc\u8bf4\u7684\u8bdd\u591a\u534a\u662f\u5728\u56de\u5e94\u522b\u4eba\u5199\u7684\u901a\u77e5
     * (\u300c\u597d,\u5c31\u6309\u4ed6\u8bf4\u7684\u300d),\u548c\u8bfb\u8fc7\u7f51\u9875\u7684\u4efb\u52a1\u4e00\u6837,\u4e0d\u81ea\u52a8\u4ece\u91cc\u9762\u63d0\u53d6\u8bb0\u5fc6\u3002\u7528\u6237\u660e\u8bf4\u8981\u8bb0\u7684(memory_save)\u4e0d\u53d7\u5f71\u54cd\u3002
     */
    val noticeTainted: Boolean = false,
)

/**
 * \u4efb\u52a1\u7ed3\u675f\u540e:\u8bb0\u4e0b\u7528\u5230\u7684\u4e2a\u4eba\u6280\u80fd\u548c\u8bd5\u7528\u4e2d App \u77e5\u8bc6\u7684\u7ed3\u679c(\u53ef\u80fd\u81ea\u52a8\u505c\u7528\u3001\u8f6c\u6b63\u5f0f\u6216\u5f52\u6863)\u3001\u4ece\u7528\u6237\u7684\u8bdd\u91cc\u63d0\u53d6\u8bb0\u5fc6\u3001
 * \u529e\u6210\u7684\u4efb\u52a1\u8d77\u8349\u6280\u80fd;\u52a8\u8fc7\u624b\u7684 App \u4ece\u529e\u6210\u7684\u3001\u6ca1\u529e\u6210\u7684\u548c\u78d5\u78d5\u7eca\u7eca\u7684\u8fd0\u884c\u91cc\u8d77\u8349\u77e5\u8bc6\u8865\u5145\u7684\u4fee\u8ba2(\u89c1 [AppKnowledgeDrafter])\u3002
 * \u529e\u6210\u6309\u4ea4\u51fa\u56de\u7b54\u540e\u5224\u7684\u7ed3\u5c40([RunAftermath.outcome])\u7b97,\u4e0d\u6309\u300c\u4ea4\u51fa\u4e86\u56de\u7b54\u300d,\u4e5f\u4e0d\u8981\u6c42\u8dd1\u8fc7\u6700\u7ec8\u6838\u67e5([LearnGate])\u3002
 * \u5168\u5728\u7ed3\u679c\u901a\u77e5\u53d1\u51fa\u4e4b\u540e\u7684\u540e\u53f0\u534f\u7a0b\u91cc\u505a([launchAfter]);\u54ea\u4e00\u6b65\u51fa\u9519\u90fd\u4e0d\u5f71\u54cd\u4efb\u52a1\u7ed3\u5c40\u3002
 *
 * \u4e0d\u8d77\u8349\u7684\u60c5\u5f62\u53e6\u52a0\u4e00\u6761:\u8fd9\u6b21\u8d70\u7684\u662f\u56de\u653e\u7684\u8def\u7ebf([RunEvent.Replay] \u6709\u5bf9\u4e0a\u7684\u6b65)——\u8def\u7ebf\u5df2\u7ecf\u8bb0\u4f4f\u4e86,
 * \u518d\u8d77\u8349\u53ea\u4f1a\u628a\u540c\u4e00\u6761\u8def\u7ebf\u6284\u4e00\u904d\u3002\u53ea\u8d70\u4e86\u51e0\u6b65\u6279\u91cf(do_steps)\u7684\u7167\u5e38\u8d77\u8349,\u90a3\u662f\u6a21\u578b\u81ea\u5df1\u89c4\u5212\u7684\u3002
 */
class RunLearning(
    private val switches: MemorySwitches,
    /** \u8bb0\u5fc6\u603b\u5f00\u5173\u5173\u7740\u65f6\u4e3a null\u3002 */
    private val store: MemoryStore?,
    private val skills: PersonalSkills,
    private val catalog: GuideCatalog,
    private val extractor: MemoryExtractor?,
    private val drafter: SkillDrafter?,
    private val ids: () -> String,
    /** \u8bc4\u6d4b\u94a9\u5b50:\u8349\u7a3f\u8d77\u597d\u76f4\u63a5\u6536\u4e0b(\u8bad\u7ec3\u8f6e)\u3002 */
    private val autoApprove: Boolean = false,
    private val yieldToForeground: suspend () -> Unit = {},
    private val appDrafter: AppKnowledgeDrafter? = null,
    private val appDrafts: AppKnowledgeDraftStore? = null,
    /** \u5404 App \u7684\u5c4f\u56fe\u4ed3\u5e93;\u4e3a null \u65f6\u6536\u5c3e\u4e0d\u957f\u56fe\u3002 */
    private val screenMaps: ScreenMapStore? = null,
) {
    suspend fun learn(a: RunAftermath): RunNotes {
        yieldToForeground()
        val events = guarded(emptyList()) { a.events() }
        growGraphs(a, events)
        val used = events.filterIsInstance<RunEvent.SkillUsed>()
        // \u7167\u7740\u505a\u4e86\u7684\u6280\u80fd(\u53ea\u8bfb\u8fc7\u7684\u4e0d\u7b97):\u8bb0\u7ed3\u679c\u548c\u8981\u4e0d\u8981\u8d77\u8349\u90fd\u770b\u5b83
        val followed = SkillFollow.followed(events, used, a.tools, catalog::skillPlaces)
        val skillNotes = recordOutcomes(followed, used, a.end, a.outcome).toMutableList()
        // \u8bd5\u7528\u4e2d\u7684 App \u77e5\u8bc6\u548c\u4e2a\u4eba\u6280\u80fd\u6309\u540c\u4e00\u79cd\u7ed3\u679c\u7b97:\u53d6\u6d88\u7684\u3001\u6ca1\u5224\u6210\u7684\u4e0d\u8bb0
        val trial = SkillOutcomes.resultOf(a.end, a.outcome)?.takeIf { it != SkillResult.unreviewed }
        val trialNames = events.filterIsInstance<RunEvent.State>().filter { it.name == "knowledge_trial_used" }.map { it.detail }.distinct()
        if (trial != null) trialNames.forEach { name -> guarded(null) { appDrafts?.recordTrial(name, trial == SkillResult.verified) } }

        val changes = a.saved.toMutableList()
        val store = store
        val extractor = extractor
        // \u6ca1\u6709\u8fd0\u884c\u7f16\u53f7\u5c31\u6ca1\u5904\u6302\u63d0\u793a,\u7528\u6237\u770b\u4e0d\u5230\u4e5f\u64a4\u9500\u4e0d\u4e86:\u4e0d\u63d0\u53d6
        val learnable = a.origin == RunOrigin.Ui && a.end is TaskState.Succeeded
        val readWeb = events.filterIsInstance<RunEvent.Observed>().any { it.place?.kind in setOf(PlaceKind.Site, PlaceKind.Page) }
        // \u8bfb\u8fc7\u901a\u77e5\u7684\u4efb\u52a1\u548c\u8bfb\u8fc7\u7f51\u9875\u7684\u4e00\u6837:\u7528\u6237\u8fd9\u6b21\u8bf4\u7684\u8bdd\u591a\u534a\u662f\u5728\u56de\u5e94\u522b\u4eba\u5199\u7684\u4e1c\u897f,\u4e0d\u81ea\u52a8\u63d0\u53d6
        val readNotices = events.filterIsInstance<RunEvent.Activity>().any { it.label == NOTICES_READ }
            // \u5f00\u5de5\u65f6\u5c31\u5e26\u7740\u4ece\u901a\u77e5\u91cc\u5f97\u6765\u7684\u90a3\u4e00\u6bb5\u7684\u4e5f\u4e00\u6837(\u8fd0\u884c\u8bb0\u5f55\u91cc\u6709\u90a3\u4e00\u7b14;\u8bb0\u5f55\u8bfb\u4e0d\u5230\u65f6\u8fd8\u6709 a.noticeTainted)
            || events.filterIsInstance<RunEvent.State>().any { it.name == ObservedContext.RUN_STATE }
        if (learnable && !readWeb && !readNotices && !a.noticeTainted && a.runId != null && store != null && extractor != null && switches.autoRemember && a.utterances.isNotEmpty()) {
            val now = store.clock()
            changes += guarded(emptyList()) {
                yieldToForeground()
                extractor.extract(a.utterances, MemoryExtractor.related(a.utterances, store.items.value), store) { q ->
                    MemorySource("user_said", q, a.conversationId, now, a.origin.name)
                }
            }
        }

        // \u505a\u6cd5\u53ea\u4ece\u529e\u6210\u7684\u5b66:\u56de\u7b54\u5982\u5b9e\u8bf4\u6ca1\u529e\u6210\u3001\u53ea\u529e\u4e86\u4e00\u90e8\u5206,\u6216\u6ca1\u5224\u6210\u7684,\u4e0d\u8d77\u8349
        val done = learnable && LearnGate.done(a.end, a.outcome)
        if (done) draft(a, events, followed.toList())?.let(skillNotes::add)
        // App \u77e5\u8bc6\u4e5f\u4ece\u6ca1\u529e\u6210\u3001\u78d5\u78d5\u7eca\u7eca\u7684\u8fd0\u884c\u91cc\u5b66(\u503c\u4e0d\u503c\u5f97\u7531 AppKnowledgeDrafter \u6309\u7ecf\u8fc7\u5224)
        if (a.origin == RunOrigin.Ui) skillNotes += draftApps(a, events)
        return RunNotes(a.conversationId, a.runId.orEmpty(), MemoryExtractor.notes(changes), a.usedMemory, skillNotes)
    }

    /**
     * \u6bcf\u4efd\u6280\u80fd\u5355\u72ec\u8bfb\u6539\u5199(\u548c\u522b\u7684\u4efb\u52a1\u540c\u65f6\u8bb0\u7ed3\u679c\u4e5f\u4e0d\u4e22);\u4e00\u4efd\u51fa\u9519\u4e0d\u5f71\u54cd\u522b\u7684\u3002
     * \u7ed3\u679c\u53ea\u8bb0\u5230\u8fd9\u6b21\u7167\u7740\u505a\u4e86\u7684\u6280\u80fd\u4e0a([followed],\u89c1 [SkillFollow]):\u53ea\u662f\u8bfb\u8fc7\u7684\u4e0d\u8bb0;
     * \u7167\u7740\u505a\u4e86\u7684\u4e0d\u6b62\u4e00\u4efd\u65f6\u5206\u4e0d\u6e05\u7ed3\u679c\u5f52\u8c01,\u4e00\u4efd\u4e5f\u4e0d\u8bb0,\u514d\u5f97\u6ca1\u7528\u4e0a\u7684\u6280\u80fd\u8ddf\u7740\u88ab\u8bb0\u6210\u6ca1\u529e\u6210\u3001\u88ab\u505c\u7528(#569)\u3002
     */
    private suspend fun recordOutcomes(followed: Set<String>, used: List<RunEvent.SkillUsed>, end: TaskState, outcome: RunOutcome): List<SkillNote> {
        val result = SkillOutcomes.resultOf(end, outcome) ?: return emptyList()
        if (followed.size != 1) return emptyList()
        return used.filter { it.name in followed }.groupBy { it.name }.mapNotNull { (name, uses) ->
            val next = guarded(null) {
                skills.update(name) { s -> if (s.status == SkillStatus.active || s.status == SkillStatus.trial) SkillOutcomes.record(s, result, followed = true) else null }
            } ?: return@mapNotNull null
            when (next.status) {
                SkillStatus.suspended -> SkillNote(tr(R.string.skill_suspended, name), suspended = name)
                SkillStatus.active -> if (uses.isNotEmpty() && result == SkillResult.verified) SkillNote(tr(R.string.skill_verified, name)) else null
                else -> null
            }
        }
    }

    private suspend fun draft(a: RunAftermath, events: List<RunEvent>, used: List<String>): SkillNote? {
        val d = drafter ?: return null
        val runId = a.runId ?: return null
        if (!switches.learnSkills) return null
        if (events.any { it is RunEvent.Replay && it.matched }) return null
        // \u7167\u7740\u4e2a\u4eba\u6280\u80fd\u505a\u6210\u7684\u53ea\u8bb0\u4e00\u6b21\u7ed3\u679c,\u4e0d\u518d\u8d77\u8349;\u53ea\u662f\u8bfb\u8fc7\u3001\u6ca1\u7167\u7740\u505a\u7684\u4e0d\u6321\u8d77\u8349(\u8fd9\u6b21\u662f\u81ea\u5df1\u529e\u6210\u7684)
        val followed = used.firstOrNull().takeIf { SkillOutcomes.resultOf(a.end, a.outcome) == SkillResult.verified }
        val done = a.end as? TaskState.Succeeded
        if (Eligibility.check(events, followed, a.tools, done = LearnGate.done(a.end, a.outcome)) != null) return null
        val r = guarded(null) {
            yieldToForeground()
            d.draft(DraftInput(runId, a.goal, done?.answer.orEmpty(), done?.sources.orEmpty(), events, a.toolNames, a.tools), skills, catalog)
        }
        val draft = r as? DraftResult.Draft ?: return null
        // \u662f\u5bf9\u4e00\u4efd\u5f85\u786e\u8ba4\u8349\u7a3f\u7684\u66f4\u65b0:\u5199\u56de\u90a3\u4efd\u8349\u7a3f,\u4e0d\u53e6\u8d77\u4e00\u4efd
        val id = draft.replacesPending ?: ids()
        guarded(Unit) { skills.putPending(id, draft.skill) }
        if (autoApprove) {
            guarded(null) { skills.approve(id) }
            return null
        }
        val description = FrontMatter.parse(draft.skill.markdown).first["description"] as? String ?: draft.skill.name
        return SkillNote(tr(R.string.skill_learned, description), draftId = id)
    }

    /** \u8fd9\u6b21\u52a8\u8fc7\u624b\u3001\u6709\u77e5\u8bc6\u6761\u76ee\u7684\u6bcf\u4e2a App \u5404\u5224\u4e00\u6b21;\u540c\u4e00\u4e2a App \u5df2\u6709\u5f85\u786e\u8ba4\u7684\u4fee\u8ba2\u5c31\u4e0d\u518d\u8d77\u8349\u3002 */
    private suspend fun draftApps(a: RunAftermath, events: List<RunEvent>): List<SkillNote> {
        val drafter = appDrafter ?: return emptyList()
        val drafts = appDrafts ?: return emptyList()
        val knowledge = a.knowledge ?: return emptyList()
        val runId = a.runId ?: return emptyList()
        if (!switches.learnSkills) return emptyList()
        val run = AppRunInput(runId, a.goal, a.end, a.outcome, events, a.tools)
        return AppKnowledgeDrafter.touched(events, a.tools, knowledge).mapNotNull { app ->
            if (guarded(true) { drafts.all().any { it.appName == app.name && it.stage == AppKnowledgeStage.Draft } }) return@mapNotNull null
            val current = guarded(null) { drafts.inUse(app.name) }
            val draft = guarded(null) {
                yieldToForeground()
                drafter.draft(run, app, knowledge.builtIn(app.name), current, ids(), events.lastOrNull()?.atMs ?: 0L)
            } ?: return@mapNotNull null
            if (!guarded(false) { drafts.putPending(draft) }) return@mapNotNull null
            SkillNote(tr(if (draft.revises != null) R.string.skill_app_revised else R.string.skill_app_draft, app.display))
        }
    }

    /** \u5b66\u7684\u6bcf\u4e00\u6b65\u51fa\u9519\u90fd\u4e0d\u5f71\u54cd\u522b\u7684\u6b65\u9aa4;\u53d6\u6d88\u7167\u5e38\u5f80\u5916\u629b\u3002 */
    private suspend fun <T> guarded(fallback: T, block: suspend () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        fallback
    }

    /** \u6536\u5c3e\u957f\u56fe:\u91cd\u653e\u672c\u6b21 events \u5f97\u5230\u5c4f/\u8fb9\u7247\u6bb5,\u6309\u5c4f id \u5e76\u8fdb\u5df2\u5b58\u56fe\u3002\u5931\u8d25\u53ea\u8ba1\u6570\u3001\u4e0d\u5f71\u54cd\u4efb\u52a1\u7ed3\u5c40\u3002 */
    private suspend fun growGraphs(a: RunAftermath, events: List<RunEvent>) {
        val store = screenMaps ?: return
        if (a.origin != RunOrigin.Ui) return
        val fragments = ScreenMapBuilder().apply(a.runId ?: "", events)
        if (fragments.isEmpty()) return
        guarded(Unit) {
            withContext(Dispatchers.IO) { ScreenMapGrower.grow(store, fragments) }
        }
    }

    companion object {
        /** \u5148\u53d1\u7ed3\u679c\u901a\u77e5,\u518d\u5728\u540e\u53f0\u5b66:\u7528\u6237\u5148\u770b\u5230\u7ed3\u679c,\u5b66\u4e1c\u897f\u6162\u4e00\u70b9\u6ca1\u5173\u7cfb\u3002 */
        suspend fun launchAfter(scope: CoroutineScope, notify: suspend () -> Unit, learn: suspend () -> Unit): Job {
            notify()
            return scope.launch { learn() }
        }
    }
}
