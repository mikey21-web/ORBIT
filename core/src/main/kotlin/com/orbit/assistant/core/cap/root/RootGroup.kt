package com.orbit.assistant.core.cap.root

import com.orbit.assistant.core.action.ActionRisk
import com.orbit.assistant.core.action.Risk as ApprovalRisk
import com.orbit.assistant.core.tool.OutputClip
import com.orbit.assistant.core.screen.observation.ObsKind
import com.orbit.assistant.core.screen.observation.Observation
import com.orbit.assistant.core.screen.observation.Place
import com.orbit.assistant.core.screen.observation.Trust
import com.orbit.assistant.core.screen.observation.Untrusted
import com.orbit.assistant.core.prompt.Feedback
import com.orbit.assistant.core.prompt.Prompts
import com.orbit.assistant.core.tool.AgentTool
import com.orbit.assistant.core.tool.Args
import com.orbit.assistant.core.tool.Risk
import com.orbit.assistant.core.tool.ToolContext
import com.orbit.assistant.core.tool.ToolDef
import com.orbit.assistant.core.tool.ToolExecution
import com.orbit.assistant.core.tool.Verb
import com.orbit.assistant.core.tool.argStr
import com.orbit.assistant.core.tool.int
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put


const val ROOT_CONFIRM_APP = "root"


private const val COMMAND_MAX = 4_000
private const val DEFAULT_TIMEOUT_SEC = 30
private const val MAX_TIMEOUT_SEC = 300


internal object RootRunCommand : AgentTool {
    override val capability: String get() = ROOT
    override val verb = Verb.RootCommand
    override val label = "root command"
    override val risk = Risk.Write
    override val offScreen = true
    override val logged = true
    override val wideTarget = true
    override val def = ToolDef("root_run_command", Prompts.tool("root_run_command"), mapOf(
        "command" to buildJsonObject {
            put("type", "string"); put("description", "The Android shell command to run as root, 1-$COMMAND_MAX characters.")
            put("minLength", 1); put("maxLength", COMMAND_MAX)
        },
        "timeoutSec" to int("Time limit in seconds, 1-$MAX_TIMEOUT_SEC (default $DEFAULT_TIMEOUT_SEC). The command is stopped when it runs out.", 1, MAX_TIMEOUT_SEC),
    ), listOf("command"))

    override fun available(ctx: ToolContext) = ctx.rootPort != null

    
    override fun approvalRisk(args: JsonObject): ApprovalRisk {
        val command = (args["command"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        return if (command.isNotEmpty() && RootCommandClass.classify(command) == RootCommandClass.Kind.ReadOnly) ApprovalRisk(ActionRisk.Read)
        else ApprovalRisk(ActionRisk.Irreversible)
    }

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val command = a.str("command", max = COMMAND_MAX)!!
        val timeoutSec = a.int("timeoutSec", 1, MAX_TIMEOUT_SEC) ?: DEFAULT_TIMEOUT_SEC
        return when (val r = ctx.rootPort!!.run(command, timeoutSec * 1000L)) {
            is RootRun.Done -> done(r, command)
            RootRun.Denied -> fail("root_denied", Feedback["root.denied"])
            RootRun.NoAnswer -> fail("root_no_answer", Feedback["root.no_answer"])
            RootRun.Unavailable -> fail("root_unavailable", Feedback["root.unavailable"])
        }
    }

    
    private fun done(r: RootRun.Done, command: String): ToolExecution {
        val (out, outClipped) = OutputClip.clip(r.stdout)
        val (err, errClipped) = OutputClip.clip(r.stderr, head = 1_000, tail = 3_000)
        val hints = listOfNotNull(
            Feedback["root.timed_out"].takeIf { r.timedOut },
            Feedback["root.truncated"].takeIf { outClipped || errClipped || r.droppedBytes > 0 },
        )
        return ToolExecution(buildJsonObject {
            put("ok", r.exitCode == 0 && !r.timedOut); put("exitCode", r.exitCode); put("timedOut", r.timedOut); put("durationMs", r.durationMs)
            put("stdout", Untrusted.wrap(out)); put("stderr", Untrusted.wrap(err))
            if (r.droppedBytes > 0) put("droppedBytes", r.droppedBytes)
            if (hints.isNotEmpty()) put("hint", hints.joinToString(" "))
        }, observations = listOf(Observation(ObsKind.Output, "Exit code ${r.exitCode}:\n$out", source = ROOT,
            place = Place.command("root_run_command\u300c${command.take(200)}\u300d"), trust = Trust.Untrusted, authored = command)))
    }

    private fun fail(error: String, message: String) = ToolExecution(buildJsonObject {
        put("ok", false); put("error", error); put("message", message); put("recoverable", false)
    })

    override fun logTarget(o: JsonObject, r: ToolExecution, ctx: ToolContext) = o.argStr("command")
}

internal object RootGroup {
    val tools: List<AgentTool> = listOf(RootRunCommand)
}
