package com.orbit.assistant.teach

import android.content.Context
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.cap.phone.a11y.ScreenAccessibility
import com.orbit.assistant.core.assembly.knownToolNames
import com.orbit.assistant.core.assembly.knownTools
import com.orbit.assistant.core.learn.knowledge.FrontMatter
import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.learn.skills.PersonalSkill
import com.orbit.assistant.core.learn.skills.PersonalSkills
import com.orbit.assistant.core.learn.teach.TeachDraft
import com.orbit.assistant.core.learn.teach.TeachObservation
import com.orbit.assistant.core.learn.teach.TeachPending
import com.orbit.assistant.core.learn.teach.TeachPhase
import com.orbit.assistant.core.learn.teach.TeachPublish
import com.orbit.assistant.core.learn.teach.TeachRecovery
import com.orbit.assistant.core.learn.teach.TeachRoute
import com.orbit.assistant.core.learn.teach.TeachSession
import com.orbit.assistant.core.learn.teach.TeachSkill
import com.orbit.assistant.core.learn.teach.TeachSummary
import com.orbit.assistant.core.learn.teach.TeachTrace
import com.orbit.assistant.core.learn.teach.TeachWatch
import com.orbit.assistant.core.learn.teach.teachGoalAccepted
import com.orbit.assistant.core.tool.Verb
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.modelFor
import com.orbit.assistant.task.TaskCenterState
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class TeachNotice { Busy, NoAccessibility, NeedGoal, SecretGoal, DraftFailed, NoSteps, SecretNote, NoVisibleStop, WatchLost }

data class TeachUi(
    val session: TeachSession? = null,
    val notice: TeachNotice? = null,
    /** \u8f93\u5165\u6846\u91cc\u8fd8\u6ca1\u53d1\u51fa\u7684\u5b57\uff0c\u53ea\u4f5c\u9884\u586b\uff0c\u4e0d\u4f1a\u81ea\u5df1\u5f00\u59cb\u3002 */
    val hint: String? = null,
    /** \u6574\u7406\u597d\u3001\u7b49\u7740\u7528\u6237\u6536\u4e0b\u7684\u6280\u80fd\u3002 */
    val draft: PersonalSkill? = null,
    /** \u88ab\u6298\u53e0\u6389\u3001\u6ca1\u6709\u5199\u8fdb\u6280\u80fd\u7684\u4eba\u5de5\u6b65\u9aa4\uff0c\u53ea\u7528\u4e8e\u603b\u7ed3\u9875\u8bf4\u660e\u3002 */
    val folded: List<String> = emptyList(),
    /** \u8fd9\u6b21\u6ca1\u6709\u914d\u7f6e\u6a21\u578b\uff0c\u6280\u80fd\u7531\u672c\u673a\u89c4\u5219\u6574\u7406\u3002 */
    val basic: Boolean = false,
    val acceptedName: String? = null,
)

/**
 * \u793a\u8303\u4f1a\u8bdd\u3002\u53ea\u6709 [TeachPhase.Recording] \u4f1a\u6536\u4e0b\u4e8b\u4ef6\u3002
 * \u8fdb\u7a0b\u8d77\u6765\u65f6\u82e5\u4e0a\u6b21\u505c\u5728\u91c7\u96c6\u6216\u6682\u505c\uff0c\u6539\u6210\u5df2\u505c\u4e0b\uff0c\u4e0d\u7ee7\u7eed\u91c7\u3002
 */
class TeachRuntime(
    private val app: Context,
    private val tasks: TaskCenterState,
) {
    private val files = TeachFiles(app.filesDir)
    private val chip = TeachChip(onPause = { pause() }, onResume = { resume() }, onEnd = { end(); openReview() })
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Any()
    private var session: TeachSession? = null
    /** \u6b63\u5728\u6574\u7406\u7684\u90a3\u4e00\u6b21;\u7528\u6237\u4e22\u5f03\u6216\u5f00\u59cb\u65b0\u7684\u793a\u8303\u65f6\u4f5c\u5e9f,\u665a\u5230\u7684\u7ed3\u679c\u4e0d\u8bb8\u518d\u5199\u3002 */
    private var work: Job? = null
    private var draft: PersonalSkill? = null
    private var folded: List<String> = emptyList()
    private var basic = false
    private val _ui = MutableStateFlow(TeachUi())
    val ui: StateFlow<TeachUi> = _ui.asStateFlow()

    init {
        scope.launch {
            ScreenAccessibility.instance.collect { connected ->
                if (connected == null) interrupt()
            }
        }
    }

    fun recover() {
        val loaded = files.load() ?: return
        val next = TeachRecovery.afterLoad(loaded)
        val snapshot = synchronized(lock) {
            session = next
            if (next != loaded) files.save(next)
            next
        }
        when (next.phase) {
            TeachPhase.Drafting -> {
                publish(null)
                launchWork(snapshot)
            }
            TeachPhase.Reviewing -> scope.launch { restoreDraft(snapshot) }
            else -> publish(null)
        }
    }

    fun wantsEvents(): Boolean = synchronized(lock) { session?.phase?.collects() == true }

    fun blocksTasks(): Boolean = synchronized(lock) { session?.phase?.blocksTasks() == true }

    fun offer(event: TeachObservation) {
        val saved = synchronized(lock) {
            val cur = session ?: return
            val next = TeachTrace.reduce(cur, event, app.packageName)
            if (next === cur) return
            val grew = next.steps.size != cur.steps.size || next.phase != cur.phase || next.truncated != cur.truncated
            session = next
            publish(null)
            next.takeIf { grew }
        }
        saved?.let { files.save(it) }
    }

    fun prefill(text: String?) {
        val hint = text?.trim()?.takeIf { teachGoalAccepted(it) }
        _ui.value = _ui.value.copy(hint = hint)
    }

    fun start(goal: String): TeachNotice? {
        val clean = goal.trim()
        if (clean.isEmpty()) return fail(TeachNotice.NeedGoal)
        if (!teachGoalAccepted(clean)) return fail(TeachNotice.SecretGoal)
        if (busy()) return fail(TeachNotice.Busy)
        if (ScreenAccessibility.instance.value == null) return fail(TeachNotice.NoAccessibility)
        synchronized(lock) {
            val current = session
            if (current != null && current.phase != TeachPhase.Saved && current.phase != TeachPhase.Idle) return null
        }
        work?.cancel()
        if (!chip.show(TeachPhase.Recording)) return fail(TeachNotice.NoVisibleStop)
        synchronized(lock) {
            session = TeachSession(newId(), clean, TeachPhase.Recording, updatedAt = System.currentTimeMillis())
            draft = null
            folded = emptyList()
            basic = false
            files.save(session!!)
            publish(null)
        }
        // \u63d0\u793a\u53ea\u4f5c\u9884\u586b:\u8fd9\u6b21\u7684\u76ee\u6807\u5df2\u7ecf\u5f00\u59cb\u4e86,\u522b\u518d\u62ff\u5b83\u53bb\u731c\u4e0b\u4e00\u6b21\u7684\u5165\u53e3
        _ui.value = _ui.value.copy(hint = null)
        TeachNotifier.tryShow(app, TeachPhase.Recording)
        (app.applicationContext as? OrbitApp)?.capsule?.yieldToTeaching()
        return null
    }

    fun pause() {
        setPhase(TeachPhase.Paused, TeachPhase.Recording)
        if (synchronized(lock) { session?.phase } == TeachPhase.Paused && !chip.show(TeachPhase.Paused)) loseWatch()
    }

    fun resume(): TeachNotice? {
        if (busy()) return fail(TeachNotice.Busy)
        if (ScreenAccessibility.instance.value == null) return fail(TeachNotice.NoAccessibility)
        synchronized(lock) {
            val cur = session ?: return TeachNotice.NeedGoal
            if (cur.phase != TeachPhase.Paused && cur.phase != TeachPhase.Interrupted) return null
        }
        if (!TeachWatch.allowsCollecting(chip.show(TeachPhase.Recording))) return fail(TeachNotice.NoVisibleStop)
        synchronized(lock) {
            val cur = session
            if (cur == null || (cur.phase != TeachPhase.Paused && cur.phase != TeachPhase.Interrupted)) {
                chip.hide()
                return if (cur == null) TeachNotice.NeedGoal else null
            }
            session = cur.copy(phase = TeachPhase.Recording, updatedAt = System.currentTimeMillis())
            files.save(session!!)
            publish(null)
        }
        TeachNotifier.tryShow(app, TeachPhase.Recording)
        return null
    }

    /** \u505a\u5b8c\u4e86\uff1a\u7acb\u523b\u8fdb\u5165\u6574\u7406\uff0c\u4e0d\u9700\u8981\u7528\u6237\u518d\u70b9\u751f\u6210\u3002 */
    fun end() {
        chip.hide()
        val snapshot = synchronized(lock) {
            val cur = session ?: return
            if (cur.phase != TeachPhase.Recording && cur.phase != TeachPhase.Paused && cur.phase != TeachPhase.Interrupted) return
            val next = cur.copy(phase = TeachPhase.Drafting, updatedAt = System.currentTimeMillis())
            session = next
            files.save(next)
            publish(null)
            next
        }
        TeachNotifier.cancel(app)
        launchWork(snapshot)
    }

    /** \u6574\u7406\u5931\u8d25\u6216\u6ca1\u770b\u5230\u64cd\u4f5c\u540e\uff0c\u518d\u6574\u7406\u4e00\u6b21\u3002 */
    fun retry() {
        val snapshot = synchronized(lock) {
            val cur = session ?: return
            if (cur.phase != TeachPhase.Reviewing || cur.draftId != null) return
            val next = cur.copy(phase = TeachPhase.Drafting, updatedAt = System.currentTimeMillis())
            session = next
            files.save(next)
            publish(null)
            next
        }
        launchWork(snapshot)
    }

    /** \u7528\u6237\u770b\u8fc7\u603b\u7ed3\u540e\u6536\u4e0b\uff1a\u8fd9\u65f6\u6280\u80fd\u624d\u542f\u7528\uff08\u8bd5\u7528\uff09\u3002 */
    fun accept(): TeachNotice? {
        val cur = synchronized(lock) { session } ?: return null
        val id = cur.draftId ?: return fail(TeachNotice.DraftFailed)
        val approved = runCatching { skills().approve(id) }.getOrNull() ?: return fail(TeachNotice.DraftFailed)
        val shown = (FrontMatter.parse(approved.markdown).first["display"] as? String)
            ?.takeIf { it.isNotBlank() } ?: approved.name
        synchronized(lock) {
            val live = session
            if (live?.id != cur.id) return null
            session = live.copy(phase = TeachPhase.Saved, acceptedName = shown, updatedAt = System.currentTimeMillis())
            files.save(session!!)
            publish(null)
        }
        return null
    }

    fun discard() {
        chip.hide()
        work?.cancel()
        val rejected = synchronized(lock) {
            val id = session?.draftId
            session = null
            draft = null
            folded = emptyList()
            basic = false
            files.delete()
            publish(null)
            id
        }
        TeachNotifier.cancel(app)
        if (rejected != null) skills().reject(rejected)
    }

    /** \u8349\u7a3f\u88ab\u62d2\u7edd\u3001\u5220\u9664\u6216\u6536\u4e0b\uff1a\u8f68\u8ff9\u4e0d\u518d\u9700\u8981\u3002 */
    fun forget(skill: PersonalSkill) {
        val traceId = synchronized(lock) { session?.id ?: files.load()?.id } ?: return
        if (!TeachSkill.retiresTrace(skill, traceId)) return
        chip.hide()
        synchronized(lock) {
            if (session?.id == traceId) {
                session = null
                draft = null
                folded = emptyList()
                basic = false
                publish(null)
            }
            if (files.load()?.id == traceId) files.delete()
        }
    }

    private suspend fun summarize(snapshot: TeachSession) {
        val route = withContext(Dispatchers.IO) {
            try {
                foldRoute(snapshot)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        } ?: return failDraft(snapshot, TeachNotice.DraftFailed)
        if (route.steps.none { it.kind != null }) return failDraft(snapshot, TeachNotice.NoSteps)
        val existing = withContext(Dispatchers.IO) { TeachPending.find(skills().drafts(), snapshot.id) }
        if (existing != null) {
            adoptDraft(snapshot, route, existing.first, TeachDraft.Result(existing.second, byModel = snapshot.byModel ?: false))
            return
        }
        val outcome = withContext(Dispatchers.IO) {
            TeachSummary.run(
                current = { isCurrent(snapshot) },
                build = { build(snapshot, route, model()) },
                store = { draftId, result -> commitDraft(snapshot, route, draftId, result) },
                newId = ::newId,
            )
        }
        if (outcome == TeachSummary.Outcome.Failed) failDraft(snapshot, TeachNotice.DraftFailed)
    }

    /** \u73b0\u5728\u8fd8\u662f\u4e0d\u662f\u8fd9\u4e00\u6b21\u793a\u8303\uff1a\u7528\u6237\u5df2\u7ecf\u4e22\u5f03\u3001\u6216\u5df2\u7ecf\u5f00\u59cb\u4e86\u65b0\u7684\u4e00\u6b21\uff0c\u665a\u5230\u7684\u6574\u7406\u7ed3\u679c\u5c31\u4e0d\u80fd\u518d\u5199\u3002 */
    private fun isCurrent(snapshot: TeachSession): Boolean = synchronized(lock) {
        val cur = session
        cur?.id == snapshot.id && cur.phase == TeachPhase.Drafting
    }

    /** \u8349\u7a3f\u4e0a\u6b21\u5df2\u7ecf\u5199\u5b8c\u3001\u4f1a\u8bdd\u6ca1\u6765\u5f97\u53ca\u843d\u76d8\uff1a\u53ea\u8865\u8bb0\u4f1a\u8bdd\uff0c\u4e0d\u518d\u5199\u4e00\u904d\u3002 */
    private fun adoptDraft(snapshot: TeachSession, route: TeachRoute, draftId: String, result: TeachDraft.Result) {
        synchronized(lock) {
            val cur = session ?: return
            if (cur.id != snapshot.id || cur.phase != TeachPhase.Drafting) return
            applyDraft(cur, route, draftId, result)
        }
    }

    /**
     * \u5199\u8fdb\u5f85\u786e\u8ba4\uff0c\u5e76\u628a\u8349\u7a3f\u7f16\u53f7\u8bb0\u8fdb\u4f1a\u8bdd\u3002\u68c0\u67e5\u548c\u5199\u76d8\u5728\u540c\u4e00\u628a\u9501\u91cc\uff0c\u4e22\u5f03\u90a3\u8fb9\u4e5f\u62ff\u8fd9\u628a\u9501\uff1a
     * \u4e24\u8fb9\u8c01\u4e5f\u63d2\u4e0d\u8fdb\u4e2d\u95f4\uff0c\u7528\u6237\u4e22\u5f03\u4ee5\u540e\u4e0d\u4f1a\u518d\u5192\u51fa\u4e00\u4efd\u6ca1\u4eba\u8ba4\u9886\u7684\u8349\u7a3f\u3002
     */
    private fun commitDraft(snapshot: TeachSession, route: TeachRoute, draftId: String, result: TeachDraft.Result): Boolean =
        synchronized(lock) {
            val cur = session
            if (cur?.id != snapshot.id || cur.phase != TeachPhase.Drafting) return@synchronized false
            if (runCatching { TeachPublish.toPending(skills(), draftId, result.skill) }.isFailure) return@synchronized false
            applyDraft(cur, route, draftId, result)
            true
        }

    private fun applyDraft(cur: TeachSession, route: TeachRoute, draftId: String, result: TeachDraft.Result) {
        draft = result.skill
        folded = route.folded
        basic = !result.byModel
        session = cur.copy(
            phase = TeachPhase.Reviewing,
            draftId = draftId,
            byModel = result.byModel,
            updatedAt = System.currentTimeMillis(),
        )
        files.save(session!!)
        publish(null)
    }

    /** \u6574\u7406\u4e00\u6b21\u3002\u4e0a\u4e00\u6b21\u8fd8\u6ca1\u8dd1\u5b8c\uff08\u7528\u6237\u53c8\u70b9\u4e86\u91cd\u6574\u7406\uff09\u5c31\u4f5c\u5e9f\uff0c\u7ed3\u679c\u53ea\u8ba4\u6700\u540e\u4e00\u6b21\u3002 */
    private fun launchWork(snapshot: TeachSession) {
        work?.cancel()
        work = scope.launch {
            try {
                summarize(snapshot)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                runCatching { failDraft(snapshot, TeachNotice.DraftFailed) }
            }
        }
    }

    /** \u8349\u7a3f\u5df2\u7ecf\u5b58\u8fc7\u3001\u4f1a\u8bdd\u6ca1\u6765\u5f97\u53ca\u843d\u76d8\uff1a\u6309\u8f68\u8ff9\u7f16\u53f7\u627e\u56de\uff0c\u4e0d\u91cd\u590d\u751f\u6210\u3002 */
    private suspend fun restoreDraft(snapshot: TeachSession) {
        val found = try {
            withContext(Dispatchers.IO) {
                val drafts = skills().drafts()
                snapshot.draftId?.let { id -> drafts[id]?.let { id to it } } ?: TeachPending.find(drafts, snapshot.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        if (found == null) {
            publish(TeachNotice.DraftFailed)
            return
        }
        val routeFolded = try {
            withContext(Dispatchers.IO) { foldRoute(snapshot).folded }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        val byModel = snapshot.byModel ?: withContext(Dispatchers.IO) { model() != null }
        synchronized(lock) {
            val cur = session ?: return
            if (cur.id != snapshot.id) return
            draft = found.second
            folded = routeFolded
            basic = !byModel
            session = cur.copy(phase = TeachPhase.Reviewing, draftId = found.first, byModel = byModel)
            files.save(session!!)
            publish(null)
        }
    }

    private fun failDraft(snapshot: TeachSession, notice: TeachNotice) {
        synchronized(lock) {
            val cur = session
            if (cur?.id != snapshot.id || cur.phase != TeachPhase.Drafting) return
            session = cur.copy(phase = TeachPhase.Reviewing, updatedAt = System.currentTimeMillis())
            // \u5199\u76d8\u5931\u8d25\u4e5f\u8981\u628a\u300c\u6ca1\u80fd\u5199\u6210\u8349\u7a3f\u3001\u53ef\u4ee5\u91cd\u6765\u300d\u7684\u9875\u9762\u7ed9\u51fa\u6765,\u4e0d\u80fd\u518d\u629b\u56de\u53bb\u628a\u8fdb\u7a0b\u5e26\u8d70
            runCatching { files.save(session!!) }
            publish(notice)
        }
    }

    private suspend fun build(snapshot: TeachSession, route: TeachRoute, chosen: ChatModel?): TeachDraft.Result? {
        val skills = skills()
        val bundled = GuideCatalog.loadBundled()
        val taken = { name: String ->
            skills.get(name) != null || skills.pending().any { it.name == name } || bundled.items.any { it.name == name }
        }
        return TeachDraft.draft(
            snapshot, route, chosen, knownToolNames(), knownTools().nameOf(Verb.RunBundledScript),
            bundled.runnableScripts(), taken, System.currentTimeMillis(),
        )
    }

    private fun foldRoute(snapshot: TeachSession): TeachRoute =
        TeachRoute.fold(snapshot.steps, TeachApps.launchers(app), TeachApps.defaultBrowsers(app)) { pkg ->
            TeachApps.label(app, pkg)
        }

    private fun model(): ChatModel? {
        val store = ProviderStore.get(app)
        return store.modelFor(ModelRole.Light) ?: store.modelFor(ModelRole.Main)
    }

    private fun skills(): PersonalSkills = (app.applicationContext as OrbitApp).memory.skills()

    private fun interrupt() = loseWatch()

    /** \u6d6e\u5c42\u6216\u65e0\u969c\u788d\u6ca1\u4e86\uff1a\u505c\u6b62\u91c7\u96c6\uff0c\u5e76\u7559\u4e0b\u539f\u56e0\u3002\u4e0d\u518d\u8bb0\u5f55\u3002 */
    private fun loseWatch() {
        chip.hide()
        val stopped = synchronized(lock) {
            val cur = session ?: return@synchronized false
            val next = TeachWatch.afterControlLost(cur.phase)
            if (next == cur.phase) return@synchronized false
            session = cur.copy(phase = next, updatedAt = System.currentTimeMillis())
            files.save(session!!)
            true
        }
        TeachNotifier.cancel(app)
        if (stopped) publish(TeachNotice.WatchLost)
    }

    private fun openReview() {
        val intent = com.orbit.assistant.task.TaskService.openAppIntent(app)
            .putExtra(com.orbit.assistant.ui.MainActivity.EXTRA_OPEN_TEACH, true)
        runCatching { app.startActivity(intent) }
    }

    private fun setPhase(next: TeachPhase, from: TeachPhase) {
        synchronized(lock) {
            val cur = session ?: return
            if (cur.phase != from) return
            session = cur.copy(phase = next, updatedAt = System.currentTimeMillis())
            files.save(session!!)
            publish(null)
        }
        TeachNotifier.tryShow(app, next)
    }

    private fun busy(): Boolean = tasks.busy.value || tasks.runs.value.isNotEmpty()

    private fun publish(notice: TeachNotice?) {
        _ui.value = _ui.value.copy(
            session = session,
            notice = notice,
            draft = draft,
            folded = folded,
            basic = basic,
            acceptedName = session?.acceptedName,
        )
    }

    private fun fail(notice: TeachNotice): TeachNotice {
        _ui.value = _ui.value.copy(notice = notice)
        return notice
    }

    private fun newId(): String = UUID.randomUUID().toString().replace("-", "")
}
