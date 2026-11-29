package com.orbit.assistant.core.orbit

import com.orbit.assistant.core.general.SeeqTool
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object OrbitBridge {
    private val graph = KnowledgeGraph()
    private val twin = DigitalTwin()
    private val registry = DeviceRegistry()
    private val bus = OrbitEventBus()
    private val handoff = CrossDeviceHandoff(registry, bus)
    private val monitor = SelfMonitor()
    private val ownership = DataOwnership()
    private val scheduler = WorkloadScheduler()
    private val learn = OrbitLearn()
    private val learnPipeline = OrbitLearnPipeline()

    fun systems(): String = buildString {
        appendLine("ORBIT systems")
        appendLine(graph.snapshot())
        appendLine("devices=${registry.all().size}")
        appendLine("scheduler=${scheduler.choose(false, true, true)}")
        appendLine("audit=${ownership.auditLog().size}")
    }

    fun seeqStatus(): String = if (SeeqTool.enabled) {
        "SeeQ tool enabled; mock transport; hardware=false"
    } else {
        "SeeQ tool disabled; mock transport; hardware=false"
    }

    fun setSeeqEnabled(enabled: Boolean): String {
        SeeqTool.enabled = enabled
        return seeqStatus()
    }

    fun addFact(key: String, value: String): String {
        twin.learn(key, value)
        return "$key=$value"
    }

    fun recall(key: String): String = twin.fact(key) ?: "not found"

    fun registerDevice(id: String, kind: String): String {
        registry.register(MockDevicePort(id, kind))
        return "registered:$id"
    }

    fun devices(): String = registry.all().joinToString("\n") { "${it.id} (${it.kind})" }.ifBlank { "none" }

    fun handoff(taskId: String, to: String): String = try {
        handoff.start(taskId, "phone", to, buildJsonObject { put("source", "orbit-systems-ui") })
        "handoff:$taskId -> $to"
    } catch (e: IllegalArgumentException) {
        e.message ?: "handoff failed"
    }

    fun health(): String {
        monitor.check("core", true)
        monitor.check("voice", ownership.allowed("microphone"))
        return monitor.unhealthy().joinToString("\n") { "${it.name}: ${it.message}" }.ifBlank { "all healthy" }
    }

    fun consent(source: String, allowed: Boolean): String {
        ownership.consent(source, allowed)
        return "$source=$allowed"
    }

    fun export(): String = ownership.export().ifBlank { "no consent records" }

    fun proposal(url: String): String {
        val p = learn.inspect(url)
        return "${p.risk}: ${p.summary}"
    }

    fun learnRepo(input: String): String {
        val inspection = learnPipeline.inspect(input)
        val draft = learnPipeline.draft(inspection)
        val test = learnPipeline.test(draft.id)
        val path = learnPipeline.persist(draft.id)
        return "id=${draft.id}\nname=${draft.skillName}\nlicense=${draft.license}\nrisk=${draft.risk}\ntest=${test.passed}\ndraft=$path\nsummary=${draft.summary}"
    }

    fun approveLearnedSkill(id: String): String = learnPipeline.approve(id)

    fun learnedSkills(): String =
        learnPipeline.skills().joinToString("\n") { "${it.name} (${it.status})" }.ifBlank { "none" }

    fun codeCoach(code: String, mode: String = "explain_error"): String {
        val result = CodeCoach.analyze(code)
        return buildString {
            appendLine("Mode: $mode")
            appendLine("Lines: ${result.lines.size}")
            result.lines.forEach { appendLine("${it.number}: ${it.plain}") }
            if (result.issues.isEmpty()) {
                appendLine("No obvious bug found by the rule checks.")
            } else {
                result.issues.forEach {
                    appendLine("Line ${it.line}: ${it.problem} Token: ${it.token}")
                    appendLine("Why: ${it.kidReason}")
                    appendLine("Fix: ${it.fix}")
                }
            }
            result.guide.forEach { appendLine("Write: $it") }
        }
    }
}
