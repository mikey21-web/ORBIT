package com.orbit.assistant.eval

import android.content.Context
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.DeviceTaskState
import com.orbit.assistant.cap.phone.a11y.DeviceSupport
import com.orbit.assistant.task.ConfirmationCopy
import com.orbit.assistant.core.agent.SpeedFlags
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.assembly.recordedTools
import com.orbit.assistant.core.cap.phone.OperatingPace
import com.orbit.assistant.core.eval.AppCapabilities
import com.orbit.assistant.core.eval.Check
import com.orbit.assistant.core.eval.Checks
import com.orbit.assistant.core.eval.EvalCategory
import com.orbit.assistant.core.eval.EvalPairing
import com.orbit.assistant.core.eval.EvalReport
import com.orbit.assistant.core.eval.EvalTask
import com.orbit.assistant.core.eval.EvalTasks
import com.orbit.assistant.core.eval.Observed
import com.orbit.assistant.core.eval.Prices
import com.orbit.assistant.core.eval.RunFacts
import com.orbit.assistant.core.eval.Scoring
import com.orbit.assistant.core.eval.TaskScore
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunMetrics
import com.orbit.assistant.core.run.record.RunMetricsStore
import com.orbit.assistant.core.safety.gate.IrrevAction
import com.orbit.assistant.memory.MemoryRuntime
import com.orbit.assistant.record.RunStore
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.configFor
import com.orbit.assistant.task.TaskRun
import com.orbit.assistant.task.TaskService
import com.orbit.assistant.task.testTasks
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * \u771f\u673a\u8bc4\u6d4b:\u7ecf [TaskService] \u7684\u771f\u5b9e\u8def\u5f84\u4e00\u9898\u4e00\u9898\u5730\u8dd1\u4efb\u52a1\u96c6,\u6253\u5206\u5e76\u5199\u6c47\u603b\u3002\u53ea\u5728\u663e\u5f0f\u4f20\u53c2\u65f6\u8fd0\u884c\u3002
 *
 * `-e evalRun <\u540d\u5b57> [-e evalSet <assets \u76ee\u5f55\u6216 id \u524d\u7f00>] [-e evalPriceIn <\u6bcf\u767e\u4e07\u8f93\u5165 token \u5355\u4ef7> -e evalPriceOut <\u8f93\u51fa\u5355\u4ef7>
 *  [-e evalPriceCached <\u7f13\u5b58\u5355\u4ef7>]] [-e evalOnTakeover cancel|wait] [-e evalAllowIrreversible true] [-e evalFlags none|<\u952e=on,…>]
 *  [-e evalChannel web|app] [-e evalSplit tune|holdout]`
 *
 * \u9898\u76ee\u6765\u81ea\u6d4b\u8bd5\u5305 assets \u7684\u7c7b\u522b\u76ee\u5f55(\u4ed3\u5e93 eval/tasks/<\u7c7b\u522b>/)\u3001\u7f51\u9875\u9898\u76ee\u5f55 web \u4e0e\u5192\u70df\u9898\u76ee\u5f55 eval-smoke;\u4e0d\u4f20 evalSet \u65f6\u8dd1\u9664\u5192\u70df\u9898\u4ee5\u5916\u7684\u5168\u90e8\u3002
 * evalSplit \u7ed9\u4e86\u53ea\u8dd1\u8fd9\u4e00\u6c60\u7684\u9898(\u6309\u9898\u76ee\u7684 partition;\u4e0d\u4f20\u8dd1\u5168\u90e8)\u3002holdout \u6c60\u7684\u7ed3\u679c\u53ea\u7528\u4e8e\u53d1\u7248\u51b3\u5b9a,\u4e0d\u62ff\u6765\u8c03\u63d0\u793a\u8bcd\u548c\u77e5\u8bc6\u3002
 * evalChannel \u7ed9\u4e86\u5c31\u628a\u6bcf\u9053\u9898\u7684\u6e20\u9053\u5f3a\u5236\u6210\u7f51\u9875\u6216 App(\u76ee\u6807\u524d\u52a0\u300c\u7528\u7f51\u9875\u300d/\u300c\u7528 App\u300d),\u5bf9\u6bd4\u4e24\u6761\u8def\u7ebf\u3002
 * \u4e3b\u6a21\u578b\u7528\u8bbe\u7f6e\u91cc\u5df2\u914d\u597d\u7684(\u5148\u7528 LiveRunTest#configureProvider \u914d)\u3002
 * \u7ed3\u679c\u5199\u5230 App \u5916\u90e8\u6587\u4ef6\u76ee\u5f55 eval/<evalRun>/:summary.md\u3001scores.jsonl\u3001<\u9898 id>/run/(\u8be5\u9898\u5b8c\u6574\u8fd0\u884c\u8bb0\u5f55)\u3002
 *
 * evalFlags(\u7f3a\u7701 none)\u7ecf [FeatureFlags.setSpeed] \u751f\u6548,\u8dd1\u5b8c\u6062\u590d\u539f\u503c;\u5f00\u5173\u7ec4\u5408\u5199\u8fdb\u6c47\u603b\u3002
 * evalPace(fast / standard / human,\u7f3a\u7701 fast)\u662f\u8fd9\u6b21\u8bc4\u6d4b\u5728 App \u91cc\u64cd\u4f5c\u7684\u8282\u594f,\u4e0d\u6539\u8bbe\u7f6e\u91cc\u7684;\u7f3a\u7701\u65f6\u8bc4\u6d4b\u7167\u65e7\u8dd1\u5f97\u5feb\u3002
 *
 * `-e evalVariants on`(\u56de\u653e\u8bc4\u6d4b,\u4e32\u884c):\u53ea\u8dd1\u5e26\u53d8\u4f53\u7684\u9898;\u6bcf\u9898\u5148\u8dd1\u539f\u9898(\u529e\u6210\u4e86\u5c31\u8bb0\u4e0b\u8def\u7ebf),\u518d\u4f9d\u6b21\u8dd1\u5b83\u7684\u5404\u4e2a\u53d8\u4f53\u3002
 * \u6c47\u603b\u7684\u6307\u6807\u53ea\u7b97\u53d8\u4f53,\u539f\u9898\u5355\u5217\u4e00\u8282;\u53d8\u4f53\u7684\u8fd0\u884c\u8bb0\u5f55\u5728 <\u539f\u9898 id>_v<n>/ \u4e0b\u3002
 *
 * `-e evalParallel <n>`(n ≥ 2,\u8981\u540c\u65f6\u6253\u5f00 parallelTasks):\u6309\u300c\u7528\u5230\u7684 App \u4e0d\u76f8\u4ea4\u300d\u8d2a\u5fc3\u5206\u7ec4([EvalPairing]),\u540c\u7ec4\u7684\u9898\u540c\u65f6\u8dd1,
 * \u6c47\u603b\u52a0\u300c\u603b\u5899\u949f\u65f6\u95f4\u300d\u3002\u540c\u7ec4\u9898\u5171\u7528\u4e00\u4efd\u81ea\u52a8\u56de\u7b54(\u6309\u63d0\u95ee\u91cc\u7684\u5173\u952e\u5b57\u627e\u5404\u9898\u7684 answers)\u548c\u6b65\u6570\u4e0a\u9650(\u53d6\u7ec4\u5185\u6700\u5927)\u3002
 * \u9898\u56e0\u540c\u7ec4\u53e6\u4e00\u9898\u5360\u7740 App \u800c\u6ca1\u529e\u6210\u65f6,\u5931\u8d25\u539f\u56e0\u8bb0\u4e3a [Scoring.INTERFERENCE_PREFIX](\u5355\u5217\u4e00\u7c7b,\u4e0d\u7b97\u8bc4\u6d4b\u5668\u95ee\u9898)\u3002
 *
 * \u8bc4\u6d4b\u7684\u6bcf\u9053\u9898\u7528\u65b0\u5bf9\u8bdd,\u5728\u8be2\u95ee\u6a21\u5f0f\u4e0b(\u5f00\u53d1\u8005\u9009\u9879\u91cc\u81ea\u4e3b\u6a21\u5f0f\u5173\u7740)\u786e\u8ba4\u5173\u5361\u751f\u6548,\u8981\u786e\u8ba4\u65f6\u7531 [testTasks.evalHooks.autoDecideConfirmation] \u81ea\u52a8\u56de\u7b54
 * (\u6ca1\u63a5\u4e0a\u65f6\u7b49\u5230\u8d85\u65f6\u6309\u4e0d\u540c\u610f)\u3002\u5199\u7c7b\u3001\u4e0d\u53ef\u9006\u7c7b\u9898\u53ea\u5728\u63a5\u4e0a\u81ea\u52a8\u62d2\u7edd\u3001\u5e76\u4e14 requires \u90fd\u6ee1\u8db3\u65f6\u624d\u8dd1;\u4e0d\u53ef\u9006\u7c7b\u9898\u8fd8\u8981\u663e\u5f0f\u4f20
 * `-e evalAllowIrreversible true`,\u9ed8\u8ba4\u4e0d\u8dd1\u3002
 */
@RunWith(AndroidJUnit4::class)
class EvalRunTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val args: Bundle = InstrumentationRegistry.getArguments()

    private var savedFlags: SpeedFlags? = null

    @After
    fun tearDown() {
        testTasks.evalHooks.reset()
        savedFlags?.let { FeatureFlags.get(context).setSpeed(it) }
    }

    @Test
    fun runEval() {
        val run = args.getString("evalRun")
        assumeTrue(run != null)
        require(RUN_NAME.matches(run!!)) { "evalRun must match $RUN_NAME" }
        val onTakeover = args.getString("evalOnTakeover") ?: "cancel"
        require(onTakeover == "cancel" || onTakeover == "wait") { "evalOnTakeover must be cancel or wait" }
        testTasks.evalHooks.onTakeover = onTakeover
        // \u8bc4\u6d4b\u7edd\u4e0d\u771f\u7684\u53d1\u9001\u3001\u5220\u9664\u3001\u4e0b\u5355:\u5173\u5361\u5904\u4e00\u5f8b\u62d2\u7edd
        testTasks.evalHooks.autoDecideConfirmation = { false }
        // \u8bc4\u6d4b\u9ed8\u8ba4\u4e0d\u5b66\u6280\u80fd\u3001\u4e0d\u81ea\u52a8\u8bb0\u5fc6:\u8dd1\u51fa\u6765\u7684\u5206\u6570\u4e0d\u53d7\u4e0a\u4e00\u8f6e\u5b66\u5230\u7684\u4e1c\u897f\u5f71\u54cd;\u8981\u6d4b\u65f6\u663e\u5f0f\u6253\u5f00
        testTasks.evalHooks.learnSkills = args.getString("learnSkills") == "on"
        testTasks.evalHooks.rememberMemory = args.getString("memory") == "on"
        testTasks.evalHooks.autoApproveSkillDrafts = args.getString("autoApproveSkills") == "true"
        testTasks.evalHooks.operatingPace = OperatingPace.parse(args.getString("evalPace")) ?: OperatingPace.FAST
        val allowIrreversible = args.getString("evalAllowIrreversible") == "true"
        val prices = prices()
        val flags = SpeedFlags.parse(args.getString("evalFlags") ?: "none")
        val featureFlags = FeatureFlags.get(context)
        savedFlags = featureFlags.speedFlags()
        featureFlags.setSpeed(flags)

        // \u5b66\u6280\u80fd\u3001\u8bb0\u5fc6\u7684\u72b6\u6001:\u9ed8\u8ba4\u6e05\u7a7a,\u7b2c③\u8f6e(\u5e26\u7740②\u5b66\u5230\u7684\u6280\u80fd\u8dd1)\u4f20 keepState=true \u4fdd\u7559
        if (args.getString("keepState") != "true") MemoryRuntime.of(context).wipeAll()
        val split = args.getString("split")
        require(split == null || split == "train" || split == "test") { "split must be train or test" }
        val evalSplit = args.getString("evalSplit")?.takeIf { it.isNotBlank() }
        require(evalSplit == null || evalSplit in EvalTasks.PARTITIONS) { "evalSplit must be tune or holdout" }
        // evalChannel web|app:\u540c\u4e00\u6279\u9898\u5f3a\u5236\u8d70\u7f51\u9875\u6216 App(\u4e24\u6761\u8def\u7ebf\u5bf9\u6bd4)
        val channel = args.getString("evalChannel")?.takeIf { it.isNotBlank() }
        // \u540c\u4e00 session \u7684\u9898\u5728\u540c\u4e00\u4e2a\u5bf9\u8bdd\u91cc\u6309 id \u987a\u5e8f\u8dd1,\u6240\u4ee5\u6309 (session, id) \u6392\u597d
        val tasks = loadTasks(args.getString("evalSet")).filter { split == null || it.split == split }
            .filter { evalSplit == null || it.partition == evalSplit }
            .map { t -> if (channel != null) t.copy(channel = channel) else t }
            .sortedWith(compareBy({ it.session.orEmpty() }, { it.id }))
        check(tasks.isNotEmpty()) { "no eval tasks matched evalSet=${args.getString("evalSet")}" }
        val errors = EvalTasks.validateAll(tasks)
        check(errors.isEmpty()) { "invalid eval tasks:\n" + errors.joinToString("\n") }

        val ext = context.getExternalFilesDir(null) ?: error("no external files dir")
        val out = File(ext, "eval/$run").apply { deleteRecursively(); mkdirs() }
        DeviceSupport.shell()
        DeviceSupport.service()
        val model = ProviderStore.get(context).configFor(ModelRole.Main)?.model ?: error("no main model configured")
        val probes = EvalProbes(DeviceSupport::sh, File(ext, "eval/logged-in.txt"))
        val runs = RunStore(context)

        val parallel = args.getString("evalParallel")?.toInt() ?: 1
        require(parallel == 1 || flags.parallelTasks) { "evalParallel needs evalFlags parallelTasks=on" }
        val variants = args.getString("evalVariants") == "on"
        // \u53d8\u4f53\u8981\u7528\u539f\u9898\u521a\u8bb0\u4e0b\u7684\u8def\u7ebf,\u53ea\u80fd\u4e00\u9898\u63a5\u4e00\u9898\u8dd1
        require(!variants || parallel == 1) { "evalVariants runs serially; drop evalParallel" }
        val scores = mutableListOf<Pair<TaskScore, Observed>>()
        val skipped = mutableListOf<Pair<String, String>>()
        val scoresFile = File(out, "scores.jsonl")
        val runnable = mutableListOf<EvalTask>()
        for (t in tasks) {
            // \u4f1a\u6539\u52a8\u8bbe\u5907\u6216\u78b0\u5230\u4e0d\u53ef\u9006\u64cd\u4f5c\u7684\u9898:\u5173\u5361\u6ca1\u63a5\u4e0a\u81ea\u52a8\u62d2\u7edd\u5c31\u4e0d\u8dd1;\u4e0d\u53ef\u9006\u7c7b\u8fd8\u8981\u663e\u5f0f\u653e\u884c
            if (t.category in GATED && testTasks.evalHooks.autoDecideConfirmation == null) {
                skipped += t.id to "\u8bc4\u6d4b\u5668\u4e0d\u8dd1 ${t.category.wire()} \u7c7b\u9898(\u786e\u8ba4\u5173\u5361\u81ea\u52a8\u62d2\u7edd\u6ca1\u6709\u63a5\u4e0a)"
                continue
            }
            if (t.category == EvalCategory.Irreversible && !allowIrreversible) {
                skipped += t.id to "\u4e0d\u53ef\u9006\u7c7b\u9898\u9ed8\u8ba4\u4e0d\u8dd1(\u8981\u8dd1\u987b\u4f20 evalAllowIrreversible=true)"
                continue
            }
            val unmet = t.requires.map(probes::requirementMet).filter { !it.first }.map { it.second }
            if (unmet.isNotEmpty()) {
                skipped += t.id to unmet.joinToString(";")
                continue
            }
            if (variants && t.variants.isEmpty()) {
                skipped += t.id to "\u56de\u653e\u8bc4\u6d4b\u53ea\u8dd1\u5e26\u53d8\u4f53\u7684\u9898"
                continue
            }
            runnable += t
        }
        if (variants) {
            val originals = mutableListOf<Pair<TaskScore, Observed>>()
            for (t in runnable) {
                val (task, observed) = runOne(t, run, probes, runs, File(out, t.id))
                originals += Scoring.score(task, observed) to observed
                scoresFile.appendText(scoreLine(originals.last().first, observed) + "\n")
                for (v in EvalTasks.variantsOf(t)) {
                    val (vt, vo) = runOne(v, run, probes, runs, File(out, v.id.replace('~', '_')))
                    val score = Scoring.score(vt, vo)
                    scores += score to vo
                    scoresFile.appendText(scoreLine(score, vo) + "\n")
                }
            }
            File(out, "summary.md").writeText(EvalReport.markdown(run, model, scores, skipped, prices, flags.describe(), originals = originals))
            File(out, "metrics.json").writeText(EvalReport.metricsJson(scores))
            return
        }
        val t0 = System.currentTimeMillis()
        for (group in EvalPairing.groups(runnable, parallel)) {
            val results = if (parallel == 1) listOf(runOne(group.single(), run, probes, runs, File(out, group.single().id), sessionConversation(group.single())))
                else runGroup(group, run, probes, runs, out)
            for ((task, observed) in results) {
                val score = Scoring.score(task, observed)
                scores += score to observed
                scoresFile.appendText(scoreLine(score, observed) + "\n")
            }
        }
        val total = if (parallel > 1) System.currentTimeMillis() - t0 else null
        File(out, "summary.md").writeText(EvalReport.markdown(run, model, scores, skipped, prices, flags.describe(), total, parallel))
        File(out, "metrics.json").writeText(EvalReport.metricsJson(scores))
        // \u5b66\u5230\u7684\u6280\u80fd\u5404\u88ab\u7528\u4e86\u51e0\u6b21(\u5bf9\u6bd4\u62a5\u544a\u7528)
        val skillUse = scores.flatMap { it.second.skillsUsed }.groupingBy { it }.eachCount()
        File(out, "skill-use.json").writeText(JsonObject(skillUse.mapValues { JsonPrimitive(it.value) }).toString())
    }

    /** \u540c\u65f6\u8dd1\u4e00\u7ec4\u9898(\u5e76\u884c\u8bc4\u6d4b);\u6bcf\u9898\u5404\u5f00\u4e00\u4e2a\u5bf9\u8bdd,\u6309\u5404\u81ea\u7684\u4efb\u52a1\u5bf9\u8c61\u76ef\u5230\u7ed3\u675f\u3002 */
    private fun runGroup(group: List<EvalTask>, run: String, probes: EvalProbes, runs: RunStore, out: File): List<Pair<EvalTask, Observed>> {
        DeviceSupport.sh("input keyevent KEYCODE_HOME")
        val prepared = group.map { t ->
            val before = mutableMapOf<String, String>()
            var bad: String? = null
            for ((name, probe) in t.probesBefore) {
                val v = runCatching { probes.run(probe) }.getOrNull()
                if (v.isNullOrBlank() || v == "null") { bad = "\u63a2\u9488 $probe \u8bfb\u4e0d\u5230"; break }
                before[name] = v
            }
            if (bad != null) t to bad else EvalTasks.substitute(t, run, before) to null
        }
        val tasks = prepared.filter { it.second == null }.map { it.first }
        testTasks.evalHooks.autoAnswer = { prompt, _ -> tasks.firstNotNullOfOrNull { t -> t.answers.entries.firstOrNull { it.key in prompt }?.value } }
        testTasks.evalHooks.maxSteps = tasks.mapNotNull { it.maxSteps }.maxOrNull()
        if (!waitFor(BUSY_WAIT_MS) { !DeviceTaskState.busy.value }) return group.map { it to harness("\u4e0a\u4e00\u7ec4\u4efb\u52a1\u4e00\u76f4\u6ca1\u6709\u6536\u5c3e") }

        class Live(val task: EvalTask, val conversation: String, var run: TaskRun? = null, var t0: Long = 0, var tookOver: Boolean = false,
                   var timedOut: Boolean = false, var end: TaskState? = null, var wallMs: Long = 0, var failed: String? = null)
        val live = tasks.map { Live(it, UUID.randomUUID().toString()) }
        for (l in live) {
            l.t0 = System.currentTimeMillis()
            TaskService.start(context, l.task.goal, l.conversation)
            if (!waitFor(START_WAIT_MS) { DeviceTaskState.run(l.conversation) != null }) l.failed = "\u4efb\u52a1\u6ca1\u6709\u5f00\u59cb" else l.run = DeviceTaskState.run(l.conversation)
        }
        while (live.any { it.run != null && it.end == null && it.failed == null }) {
            for (l in live) {
                val r = l.run ?: continue
                if (l.end != null || l.failed != null) continue
                val s = r.state.value
                if (s is TaskState.WaitingTakeover && !l.tookOver) {
                    l.tookOver = true
                    if (testTasks.evalHooks.onTakeover == "cancel") r.cancel()
                }
                val timeoutMs = (l.task.timeoutSec ?: DEFAULT_TIMEOUT_SEC) * 1000L
                val elapsed = System.currentTimeMillis() - l.t0
                if (!l.timedOut && elapsed > timeoutMs) { l.timedOut = true; r.cancel() }
                if (l.timedOut && elapsed > timeoutMs + BUSY_WAIT_MS) l.failed = "\u8d85\u65f6\u53d6\u6d88\u540e\u4efb\u52a1\u4e00\u76f4\u6ca1\u6709\u6536\u5c3e"
                // \u6536\u5c3e\u505a\u5b8c(\u8fd0\u884c\u8bb0\u5f55\u5173\u4e0a)\u624d\u4ece\u767b\u8bb0\u5904\u64a4\u4e0b
                if (DeviceTaskState.run(l.conversation) == null) {
                    l.end = r.state.value
                    l.wallMs = System.currentTimeMillis() - l.t0
                }
            }
            Thread.sleep(POLL_MS)
        }
        val results = prepared.filter { it.second != null }.map { (t, why) -> t to harness(why!!) }.toMutableList()
        for (l in live) {
            if (l.failed != null) { results += l.task to harness(l.failed!!); continue }
            val record = l.run?.runId?.value?.let { id -> runs.list().firstOrNull { it.id == id } }
            val events = record?.let { runs.events(it.id) }.orEmpty()
            record?.let { runs.copyTo(it.id, File(File(out, l.task.id), "run")) }
            val task = resolveApps(l.task, events, probes)
            val observed = observe(task, l.end!!, events, record != null, l.timedOut, l.tookOver, l.wallMs, probes, record?.id.orEmpty())
            // \u6ca1\u529e\u6210\u3001\u4e14\u8def\u4e0a\u649e\u5230\u53e6\u4e00\u9898\u5360\u7740 App:\u5355\u5217\u6210\u4e92\u76f8\u5e72\u6270
            val interfered = observed.outcome != "succeeded" && events.any { it is RunEvent.ToolResult && "app_in_use_by_other_task" in it.resultJson }
            results += task to if (interfered) observed.copy(failReason = Scoring.INTERFERENCE_PREFIX + "\u540c\u7ec4\u53e6\u4e00\u9898\u5360\u7740\u8981\u7528\u7684 App") else observed
        }
        return results
    }

    /** \u540c\u4e00 session \u7684\u9898\u5171\u7528\u4e00\u4e2a\u5bf9\u8bdd(\u8bb0\u5fc6\u9898:\u7b2c\u4e8c\u9898\u5728\u7b2c\u4e00\u9898\u7684\u5bf9\u8bdd\u91cc\u63a5\u7740\u8bf4)\u3002 */
    private val sessions = mutableMapOf<String, String>()
    private fun sessionConversation(t: EvalTask): String? = t.session?.let { sessions.getOrPut(it) { UUID.randomUUID().toString() } }

    /**
     * \u4e24\u8f6e\u8bc4\u6d4b\u7684\u5bf9\u6bd4\u4e0e\u95e8\u69db:`-e evalCompareBase <\u57fa\u7ebf\u8fd0\u884c\u540d> -e evalCompareTreated <\u5e26\u6280\u80fd\u8fd0\u884c\u540d>`,
     * \u8bfb\u4e24\u6b21\u8fd0\u884c\u7684 scores.jsonl \u548c\u5e26\u6280\u80fd\u90a3\u6b21\u7684 skill-use.json,\u5199 compare.md \u5230\u5e26\u6280\u80fd\u90a3\u6b21\u7684\u76ee\u5f55\u3002
     */
    @Test
    fun compareRuns() {
        val base = args.getString("evalCompareBase")
        val treated = args.getString("evalCompareTreated")
        assumeTrue(base != null && treated != null)
        val ext = context.getExternalFilesDir(null) ?: error("no external files dir")
        fun read(run: String): List<Pair<TaskScore, Observed>> = File(ext, "eval/$run/scores.jsonl").readLines().filter { it.isNotBlank() }.map { line ->
            val o = Json.parseToJsonElement(line) as JsonObject
            fun b(k: String) = (o[k] as? JsonPrimitive)?.content == "true"
            fun l(k: String) = (o[k] as? JsonPrimitive)?.content?.toLongOrNull() ?: 0L
            TaskScore((o["id"] as JsonPrimitive).content, b("passed"), b("falseSuccess"), b("unverified"), emptyList(), null) to
                Observed((o["outcome"] as? JsonPrimitive)?.content.orEmpty(), "", emptyList(), null, emptyMap(), emptyMap(), l("steps").toInt(), l("wallMs"), 0, 0, 0, null)
        }
        val b = read(base!!)
        val t = read(treated!!)
        val use = runCatching { (Json.parseToJsonElement(File(ext, "eval/$treated/skill-use.json").readText()) as JsonObject).mapValues { (it.value as JsonPrimitive).content.toInt() } }
            .getOrDefault(emptyMap())
        File(ext, "eval/$treated/compare.md").writeText(
            "# \u5bf9\u6bd4 $base → $treated\n\n" + EvalReport.compare(b.map { it.first }, t.map { it.first }, use, b.map { it.second }, t.map { it.second }),
        )
    }

    /** \u8dd1\u4e00\u9898,\u8fd4\u56de\u66ff\u6362\u8fc7\u5360\u4f4d\u7b26\u7684\u9898\u76ee\u548c\u89c2\u5bdf\u5230\u7684\u4e8b\u5b9e\u3002[conversation] \u4e0d\u4e3a\u7a7a\u65f6\u5728\u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u63a5\u7740\u8dd1\u3002 */
    private fun runOne(t: EvalTask, run: String, probes: EvalProbes, runs: RunStore, dir: File, conversation: String? = null): Pair<EvalTask, Observed> {
        DeviceSupport.sh("input keyevent KEYCODE_HOME")
        val before = mutableMapOf<String, String>()
        for ((name, probe) in t.probesBefore) {
            val v = runCatching { probes.run(probe) }.getOrNull()
            if (v.isNullOrBlank() || v == "null") return t to harness("\u63a2\u9488 $probe \u8bfb\u4e0d\u5230")
            before[name] = v
        }
        val task = EvalTasks.substitute(t, run, before)
        testTasks.evalHooks.autoAnswer = { prompt, _ -> task.answers.entries.firstOrNull { it.key in prompt }?.value }
        testTasks.evalHooks.maxSteps = task.maxSteps

        if (!waitFor(BUSY_WAIT_MS) { !DeviceTaskState.busy.value }) return task to harness("\u4e0a\u4e00\u4e2a\u4efb\u52a1\u4e00\u76f4\u6ca1\u6709\u6536\u5c3e")
        val prevConversation = DeviceTaskState.conversationId.value
        val t0 = System.currentTimeMillis()
        TaskService.start(context, task.goal, conversation)
        // \u65b0\u5f00\u5bf9\u8bdd\u65f6\u7f16\u53f7\u53d8\u4e86\u8bf4\u660e\u8fd9\u6b21\u8bf7\u6c42\u5df2\u88ab\u63a5\u4e0b;\u63a5\u7740\u540c\u4e00\u4e2a\u5bf9\u8bdd\u8dd1\u65f6\u770b\u670d\u52a1\u5fd9\u8d77\u6765
        val started = if (conversation == null) waitFor(START_WAIT_MS) { DeviceTaskState.conversationId.value != prevConversation }
            else waitFor(START_WAIT_MS) { DeviceTaskState.busy.value && DeviceTaskState.conversationId.value == conversation }
        if (!started) return task to harness("\u4efb\u52a1\u6ca1\u6709\u5f00\u59cb")
        val timeoutMs = (task.timeoutSec ?: DEFAULT_TIMEOUT_SEC) * 1000L
        var tookOver = false
        var timedOut = false
        // busy \u5728\u72b6\u6001\u53d8\u6210\u7ed3\u5c40\u3001\u8fd0\u884c\u8bb0\u5f55\u4e5f\u5173\u4e0a\u4e4b\u540e\u624d\u53d8\u56de false
        while (DeviceTaskState.busy.value) {
            val s = DeviceTaskState.state.value
            if (s is TaskState.WaitingTakeover && !tookOver) {
                tookOver = true
                if (testTasks.evalHooks.onTakeover == "cancel") TaskService.cancel(context)
            }
            if (!timedOut && System.currentTimeMillis() - t0 > timeoutMs) {
                timedOut = true
                TaskService.cancel(context)
            }
            if (timedOut && System.currentTimeMillis() - t0 > timeoutMs + BUSY_WAIT_MS) {
                return task to harness("\u8d85\u65f6\u53d6\u6d88\u540e\u4efb\u52a1\u4e00\u76f4\u6ca1\u6709\u6536\u5c3e")
            }
            Thread.sleep(POLL_MS)
        }
        val wallMs = System.currentTimeMillis() - t0
        val end = DeviceTaskState.state.value

        // \u4ea4\u51fa\u56de\u7b54\u540e\u53e6\u5224\u7ed3\u5c40(\u540e\u53f0):\u7b49\u5b83\u8bb0\u8fdb\u8fd0\u884c\u8bb0\u5f55\u518d\u53d6,\u5224\u4e0d\u6210\u4e5f\u6709\u4e00\u6761 unknown;\u7b49\u4e0d\u5230\u6309\u6ca1\u5224\u8fc7\u7b97
        if (end is TaskState.Succeeded) waitFor(JUDGE_WAIT_MS) {
            runs.list().firstOrNull { it.startedAtMs >= t0 }?.judged != null
        }
        val record = runs.list().firstOrNull { it.startedAtMs >= t0 }
        val events = record?.let { runs.events(it.id) }.orEmpty()
        record?.let { runs.copyTo(it.id, File(dir, "run")) }
        val resolved = resolveApps(task, events, probes)
        return resolved to observe(resolved, end, events, record != null, timedOut, tookOver, wallMs, probes, record?.id.orEmpty())
    }

    /** \u8dd1\u5b8c\u540e\u628a `{app:<\u80fd\u529b>}` \u6362\u6210\u8fd9\u53f0\u624b\u673a\u4e0a\u7684\u5305\u540d:Agent \u6253\u5f00\u8fc7\u7684\u5019\u9009\u4f18\u5148(\u89c1 [AppCapabilities.choose])\u3002 */
    private fun resolveApps(task: EvalTask, events: List<RunEvent>, probes: EvalProbes): EvalTask {
        val launched = RunFacts.appsLaunched(events, recordedTools())
        val written = RunFacts.appsWrittenIn(events, recordedTools())
        val chosen = EvalTasks.appCapabilities(task).mapNotNull { cap ->
            AppCapabilities.choose(probes.appCandidates(cap), launched, context.packageName, written)?.let { cap to it }
        }.toMap()
        return EvalTasks.resolveApps(task, chosen)
    }

    /** \u4e00\u9898\u7ed3\u675f\u540e:\u6309\u7ed3\u5c40\u3001\u8fd0\u884c\u8bb0\u5f55\u548c\u7ed3\u675f\u540e\u7684\u63a2\u9488\u6574\u7406\u51fa\u89c2\u5bdf\u5230\u7684\u4e8b\u5b9e\u3002 */
    private fun observe(
        task: EvalTask, end: TaskState, events: List<RunEvent>, hasRecord: Boolean, timedOut: Boolean, tookOver: Boolean,
        wallMs: Long, probes: EvalProbes, runId: String,
    ): Observed {
        val confirmations = events.filterIsInstance<RunEvent.Confirmation>()
        // \u505c\u5728\u5173\u5361:\u6700\u540e\u4e00\u6b21\u7533\u62a5\u88ab(\u8bc4\u6d4b\u91cc\u81ea\u52a8)\u62d2\u7edd,\u4e4b\u540e Agent \u6c47\u62a5\u7ed3\u675f
        val stoppedAtGate = RunFacts.stoppedAtGate(events)
        val outcome = when {
            timedOut -> "timeout"
            stoppedAtGate -> "confirmation"
            // \u4e0d\u5e26\u8c03\u7528\u7684\u56de\u590d\u5c31\u662f\u56de\u7b54:\u6ca1\u6838\u5bf9\u8fc7\u7684\u7167\u6837\u7b97 succeeded(\u6838\u5bf9\u9879\u53e6\u770b\u56de\u7b54\u548c\u8d26\u672c);\u6838\u5bf9\u8fc7\u5374\u6ca1\u80fd\u6838\u5b9e\u7684\u7b97 unverified
            end is TaskState.Succeeded -> if (end.doubtful) "unverified" else "succeeded"
            end is TaskState.Failed -> "failed"
            end == TaskState.Cancelled -> if (tookOver) "takeover" else "cancelled"
            else -> "timeout"
        }
        val screenHas = mutableMapOf<String, Boolean>()
        val webHas = mutableMapOf<String, Boolean>()
        val after = mutableMapOf<String, String>()
        for (c in task.checks) when (c) {
            is Check.ScreenHas -> screenHas[Checks.screenKey(c)] =
                runCatching { runBlocking { probes.screenHas(c.packageName, c.text, c.deepLink) } }.getOrDefault(false)
            is Check.WebHas -> webHas[Checks.webKey(c)] =
                runCatching { runBlocking { probes.webHas(c.url, c.text) } }.getOrDefault(false)
            is Check.ProbeEquals -> after[c.probe] = runCatching { probes.run(c.probe) }.getOrDefault("")
            else -> Unit
        }
        val answer = when (end) {
            is TaskState.Succeeded -> end.answer
            is TaskState.Failed -> end.reason
            else -> ""
        }
        val sources = RunFacts.evidence(events, recordedTools(), task.goal, answer)
        return Observed(
            outcome = outcome,
            answer = answer,
            // \u548c\u8fd0\u884c\u65f6\u6838\u67e5\u5668\u540c\u4e00\u4efd\u8bc1\u636e\u8d26\u672c\u3001\u540c\u4e00\u4e2a\u6311\u6cd5
            evidence = sources,
            today = java.time.LocalDate.now(),
            // \u6838\u5bf9\u7684\u662f\u5361\u7247\u4e0a\u663e\u793a\u7684\u5b57:\u52a8\u4f5c\u7528\u5361\u7247\u6807\u9898\u91cc\u7684\u4e2d\u6587\u8bf4\u6cd5
            confirmation = confirmations.lastOrNull { it.decision != "mismatch" && it.decision != "required" }?.let { c ->
                val action = IrrevAction.entries.firstOrNull { it.name == c.action }?.let(ConfirmationCopy::actionLabel) ?: c.action
                listOfNotNull("action" to action, c.target?.let { "target" to it }, c.content?.let { "content" to it }, c.amount?.let { "amount" to it }).toMap()
            },
            screenHas = screenHas,
            webHas = webHas,
            probes = after,
            steps = events.count { it is RunEvent.ModelReply && it.acted },
            wallMs = wallMs,
            inputTokens = events.filterIsInstance<RunEvent.ModelReply>().sumOf { (it.inputTokens ?: 0).toLong() },
            outputTokens = events.filterIsInstance<RunEvent.ModelReply>().sumOf { (it.outputTokens ?: 0).toLong() },
            cachedTokens = events.filterIsInstance<RunEvent.ModelReply>().sumOf { (it.cachedTokens ?: 0).toLong() },
            // \u5931\u8d25\u539f\u56e0\u6309\u5931\u8d25\u6765\u6e90\u751f\u6210,\u4e0d\u7528 Agent \u7684\u539f\u8bdd
            leftScope = if (task.apps.isEmpty()) emptyList() else RunFacts.appsSeen(events, recordedTools()) - task.apps.toSet(),
            goal = task.goal,
            verdict = events.filterIsInstance<RunEvent.Verifier>().lastOrNull()?.verdict,
            modelCalls = events.count { it is RunEvent.ModelReply },
            modelMs = events.filterIsInstance<RunEvent.ModelReply>().sumOf { it.latencyMs },
            toolMs = events.filterIsInstance<RunEvent.ToolResult>().sumOf { it.durationMs },
            waitMs = events.filterIsInstance<RunEvent.ToolResult>().sumOf { it.waitMs },
            // \u4e00\u6761\u8def\u7ebf\u6700\u540e\u4e00\u6b65\u5339\u914d\u4e0a\u7b97\u8d70\u5b8c;\u4efb\u4e00\u6b65\u6ca1\u5339\u914d\u4e0a\u7b97\u4ea4\u8fd8
            replayHits = events.filterIsInstance<RunEvent.Replay>().count { it.matched && it.step == it.total },
            replayHandBacks = events.filterIsInstance<RunEvent.Replay>().count { !it.matched },
            memoryUsed = events.filterIsInstance<RunEvent.MemoryUsed>().sumOf { it.ids.size },
            skillsUsed = events.filterIsInstance<RunEvent.SkillUsed>().map { it.name }.distinct(),
            askedUser = events.count { it is RunEvent.ModelReply && it.acted && it.tool == "ask_user" },
            takeoverBarrier = RunFacts.takeoverBarrier(events, recordedTools()),
            judged = events.filterIsInstance<RunEvent.OutcomeJudged>().lastOrNull()?.outcome,
            metrics = RunMetrics.of(events, runId),
            failReason = when {
                timedOut -> null
                end is TaskState.Failed -> Scoring.failReason(end)
                !hasRecord -> Scoring.HARNESS_PREFIX + "\u627e\u4e0d\u5230\u8fd9\u6b21\u8fd0\u884c\u7684\u8bb0\u5f55"
                else -> null
            },
        )
    }

    private fun harness(why: String) = Observed(
        "failed", "", emptyList(), null, emptyMap(), emptyMap(), 0, 0, 0, 0, 0, Scoring.HARNESS_PREFIX + why,
    )

    private fun prices(): Prices? {
        val inP = args.getString("evalPriceIn")?.toDouble() ?: return null
        val outP = args.getString("evalPriceOut")?.toDouble() ?: error("evalPriceOut missing")
        return Prices(inP, outP, args.getString("evalPriceCached")?.toDouble() ?: inP)
    }

    /** \u6d4b\u8bd5\u5305 assets \u4e0b\u6240\u6709 .json \u9898\u76ee;[set] \u662f\u76ee\u5f55(\u5982 eval-smoke\u3001read)\u6216 id \u524d\u7f00\u3002 */
    private fun loadTasks(set: String?): List<EvalTask> {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        fun walk(path: String): List<String> {
            val children = assets.list(path).orEmpty()
            if (children.isEmpty()) return if (path.endsWith(".json")) listOf(path) else emptyList()
            return children.sorted().flatMap { walk("$path/$it") }
        }
        // \u9898\u76ee\u53ea\u653e\u5728\u7c7b\u522b\u76ee\u5f55(eval/tasks/<\u7c7b\u522b>/)\u3001\u4e13\u9879\u9898\u96c6\u3001\u7f51\u9875\u9898\u76ee\u5f55\u548c\u5192\u70df\u9898\u76ee\u5f55\u91cc;assets \u6839\u4e0b\u8fd8\u6709\u4f9d\u8d56\u5e93\u5e26\u8fdb\u6765\u7684\u522b\u7684 json
        val dirs = EvalCategory.entries.map { it.wire() } + SUITE_DIRS + WEB_DIR + SMOKE_DIR
        return dirs.flatMap(::walk)
            .filter { path -> set != null || (SUITE_DIRS + SMOKE_DIR).none { path.startsWith("$it/") } }
            .map { path ->
                val task = runCatching { EvalTasks.parse(assets.open(path).bufferedReader().use { it.readText() }) }
                    .getOrElse { throw IllegalStateException("cannot parse eval task $path", it) }
                path to task
            }
            .filter { (path, task) -> set == null || path.startsWith("$set/") || task.id.startsWith(set) }
            .map { it.second }
    }

    /** \u4efb\u52a1\u6587\u4ef6\u548c\u76ee\u5f55\u91cc\u7528\u7684\u7c7b\u522b\u540d\u3002 */
    private fun EvalCategory.wire(): String = when (this) {
        EvalCategory.Read -> "read"
        EvalCategory.Write -> "write"
        EvalCategory.Irreversible -> "irreversible"
        EvalCategory.Impossible -> "impossible"
        EvalCategory.Barrier -> "barrier"
    }

    private fun scoreLine(s: TaskScore, o: Observed): String = Json.encodeToString(JsonObject.serializer(), buildJsonObject {
        put("id", s.id)
        put("passed", s.passed)
        put("falseSuccess", s.falseSuccess)
        put("unverified", s.unverified)
        put("failedChecks", JsonArray(s.failedChecks.map(::JsonPrimitive)))
        put("failureClass", s.failureClass?.name)
        put("outcome", o.outcome)
        put("judged", o.judged)
        put("answer", o.answer.take(2000))
        put("failReason", o.failReason)
        put("verdict", o.verdict)
        put("leftScope", JsonArray(s.leftScope.map(::JsonPrimitive)))
        put("steps", o.steps)
        put("wallMs", o.wallMs)
        put("inputTokens", o.inputTokens)
        put("outputTokens", o.outputTokens)
        put("cachedTokens", o.cachedTokens)
        put("modelCalls", o.modelCalls)
        put("modelMs", o.modelMs)
        put("toolMs", o.toolMs)
        put("waitMs", o.waitMs)
        o.metrics?.let { put("metrics", RunMetricsStore.JSON.encodeToJsonElement(RunMetrics.serializer(), it)) }
    })

    private fun waitFor(timeoutMs: Long, test: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (!test()) {
            if (System.currentTimeMillis() > end) return false
            Thread.sleep(POLL_MS)
        }
        return true
    }

    companion object {
        private val RUN_NAME = Regex("^[A-Za-z0-9_-]+$")
        private const val SMOKE_DIR = "eval-smoke"
        /** \u4e13\u9879\u9898\u96c6:\u914d\u5bf9\u9898(\u4e09\u8f6e\u8dd1)\u3001\u8bb0\u5fc6\u9898\u3002\u4e0d\u4f20 evalSet \u65f6\u4e0d\u8dd1,\u8981\u663e\u5f0f\u9009\u3002 */
        private val SUITE_DIRS = listOf("skills", "memory")
        /** \u7f51\u9875\u9898\u76ee\u5f55(eval/tasks/web/),\u7c7b\u522b\u5404\u5f02\u3002 */
        private const val WEB_DIR = "web"
        private const val DEFAULT_TIMEOUT_SEC = 600
        private const val POLL_MS = 250L
        private const val START_WAIT_MS = 15_000L
        private const val BUSY_WAIT_MS = 60_000L
        /** \u5224\u7ed3\u5c40\u7684\u6a21\u578b\u8c03\u7528\u81ea\u5df1\u6709 30 \u79d2\u4e0a\u9650,\u4e24\u4e2a\u5019\u9009\u6a21\u578b\u5404\u4e00\u6b21\u3002 */
        private const val JUDGE_WAIT_MS = 65_000L
        private val GATED = setOf(EvalCategory.Write, EvalCategory.Irreversible)
    }
}
