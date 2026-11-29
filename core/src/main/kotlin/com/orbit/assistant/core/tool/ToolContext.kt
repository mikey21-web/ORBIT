package com.orbit.assistant.core.tool

import com.orbit.assistant.core.safety.gate.ConfirmationRequest
import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import com.orbit.assistant.core.learn.memory.Change
import com.orbit.assistant.core.learn.memory.MemoryStore
import com.orbit.assistant.core.learn.memory.ProfileStore
import com.orbit.assistant.core.learn.memory.UserUtterances
import com.orbit.assistant.core.screen.vision.ImageOps
import com.orbit.assistant.core.screen.vision.VisionService
import com.orbit.assistant.core.screen.visual.Shots
import com.orbit.assistant.core.capability.CapabilityKey
import com.orbit.assistant.core.learn.knowledge.BundledScripts
import com.orbit.assistant.core.trigger.Scheduled
import com.orbit.assistant.core.trigger.TriggerDefinition
import com.orbit.assistant.core.trigger.ScheduleAdmin
import com.orbit.assistant.core.run.ChildRunHost
import com.orbit.assistant.core.run.RunSpec

internal class ToolConfig(
    val visionEnabled: Boolean,
    val skills: GuideCatalog?,
    val recordFrames: Boolean,
    val vision: VisionService?,
    val inlineScreen: Boolean,
    val adaptiveVision: Boolean,
    val memory: MemoryStore?,
    val profile: ProfileStore?,
    val utterances: UserUtterances?,
    val conversationId: String?,
    val imageOps: ImageOps?,
    val scheduleTrigger: ((TriggerDefinition) -> Scheduled)? = null,
    val scheduleAdmin: ScheduleAdmin? = null,
    val runSpec: RunSpec? = null,
    val childHost: ChildRunHost? = null,
    val userScreens: com.orbit.assistant.core.screen.user.UserScreenSource? = null,
    val personalSkills: com.orbit.assistant.core.learn.skills.PersonalSkills? = null,
    val selfConfig: com.orbit.assistant.core.self.SelfConfig? = null,
    val runRecords: com.orbit.assistant.core.run.record.RunRecords? = null,
    val webSearch: com.orbit.assistant.core.search.WebSearch? = null,
    val self: com.orbit.assistant.core.self.SelfPort? = null,
    val selfOperate: com.orbit.assistant.core.self.SelfPort? = null,
    /** Save a captured PNG in this task's workspace; screen tools do not depend on the sandbox capability. */
    val saveScreenshot: (suspend (String, ByteArray) -> String)? = null,
    val taskMemory: com.orbit.assistant.core.learn.memory.TaskMemoryStore? = null,
    val notices: com.orbit.assistant.core.proactive.NoticeSource? = null,
)

internal const val MAX_QUIET_MEMORY_REFUSALS = 12

internal class ToolContext(
    val config: ToolConfig,
    val evidence: EvidenceLog,
    val tools: ToolIndex,
    val scripts: BundledScripts?,
    val shots: Shots,
) {
    private val parts = HashMap<CapabilityKey<*>, Any>()

    @Suppress("UNCHECKED_CAST")
    operator fun <T : Any> get(key: CapabilityKey<T>): T? = parts[key] as T?

    operator fun <T : Any> set(key: CapabilityKey<T>, value: T) { parts[key] = value }

    var refusedPay: ConfirmationRequest? = null
    var appOpened = false
    var callId = ""
    var mcpConnector: String? = null
    var onMcpCallStarted: ((String) -> (() -> Unit))? = null
    var sub: SubActions? = null
    var ask: AskPort? = null
    var selfNotifies = 0
    var selfBrowserOps = 0
    var currentStep: Int
        get() = shots.step
        set(v) { shots.step = v }

    val allowedLinks = mutableSetOf<Pair<String, String?>>()

    private val saved = mutableListOf<Change>()
    val savedChanges: List<Change> get() = synchronized(saved) { saved.toList() }
    fun noteSaved(c: Change) = synchronized(saved) { saved += c }

    @Volatile private var memoryCandidates: List<String>? = null
    fun noteMemorySearch(ids: List<String>) { memoryCandidates = ids }
    fun memorySearchCandidates(): List<String>? = memoryCandidates

    private val memoryRefusals = mutableSetOf<String>()
    fun noteMemoryRefusal(key: String): Boolean =
        synchronized(memoryRefusals) { memoryRefusals.add(key) && memoryRefusals.size <= MAX_QUIET_MEMORY_REFUSALS }

    var reportsEffect = false

    var pacedWaitMs = 0L

    var idleScrolls = 0
}

internal fun capField(s: String): String = s.trim().let { if (it.length <= CONFIRM_FIELD_MAX) it else it.take(CONFIRM_FIELD_MAX - 1) + "…" }
