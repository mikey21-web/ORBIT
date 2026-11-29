package com.orbit.assistant.core.cap.sandbox

import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.tool.Entry
import com.orbit.assistant.core.screen.observation.ObsKind
import com.orbit.assistant.core.screen.observation.Observation
import com.orbit.assistant.core.screen.observation.Place
import com.orbit.assistant.core.prompt.Prompts
import com.orbit.assistant.core.tool.AgentTool
import com.orbit.assistant.core.tool.Args
import com.orbit.assistant.core.tool.Concurrency
import com.orbit.assistant.core.tool.EvidenceLog
import com.orbit.assistant.core.tool.Risk
import com.orbit.assistant.core.tool.ToolContext
import com.orbit.assistant.core.tool.ToolDef
import com.orbit.assistant.core.tool.ToolExecution
import com.orbit.assistant.core.tool.Verb
import com.orbit.assistant.core.tool.argStr
import com.orbit.assistant.core.tool.bool
import com.orbit.assistant.core.tool.fail
import com.orbit.assistant.core.tool.int
import com.orbit.assistant.core.tool.str
import com.orbit.assistant.core.tool.strArray
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

internal const val SANDBOX = "sandbox"

private const val TIMEOUT = "Time limit in seconds, 1-600 (default 60). The command is stopped when it runs out."


internal interface SandboxTool : AgentTool {
    override val capability: String get() = SANDBOX
    override val offScreen: Boolean get() = true
    override fun available(ctx: ToolContext) = ctx.sandboxRunner != null
    override fun offered(ctx: ToolContext) = ctx.sandboxAvailable()
}


private fun res(r: ToolExecution, k: String) = (r.content[k] as? JsonPrimitive)?.contentOrNull
private fun ok(r: ToolExecution) = r.content["ok"] == JsonPrimitive(true)

internal object RunCommand : SandboxTool {
    override val verb = Verb.RunCommand
    override val label = "Process file"
    override val risk = Risk.Write
    override val entry = Entry.Opens
    override val composite = true
    override val logged = true
    override val wideTarget = true
    override val def = ToolDef("run_command",
        Prompts.tool("run_command"),
        mapOf(
            "command" to buildJsonObject { put("type", "string"); put("description", "The shell command, 1-20000 characters."); put("minLength", 1); put("maxLength", 20000) },
            "timeoutSec" to int(TIMEOUT, 1, 600),
            "cwd" to str("Optional working directory, a relative path under /workspace."),
        ), listOf("command"))

    override suspend fun execute(a: Args, ctx: ToolContext) = ctx.sandboxRunner!!.run { ws, _ -> runCommand(a, ws, ctx.callId, ctx.sub, ctx.tools) }
    override fun logTarget(o: JsonObject, r: ToolExecution, ctx: ToolContext) = o.argStr("command")
    override fun observations(o: JsonObject, r: ToolExecution, log: EvidenceLog) =
        
        listOfNotNull(res(r, "output")?.let { output("Exit code ${res(r, "exitCode")}:\n$it", Place.command("run_command\u300c${o.argStr("command")?.take(200)}\u300d"), o.argStr("command")) })
}

internal object RunBundledScript : SandboxTool {
    override val verb = Verb.RunBundledScript
    override val label = "Run a bundled script"
    override val risk = Risk.Write
    override val composite = true
    override val logged = true
    override val wideTarget = true
    override val def = ToolDef("run_bundled_script",
        Prompts.tool("run_bundled_script"),
        mapOf(
            "source" to str("Directory the script ships in, under /opt/orbit/skills: the scriptSource from knowledge_read or skill_read, e.g. skills/documents."),
            "script" to str("Path of the script inside that directory, e.g. scripts/extract_pdf.py."),
            "args" to strArray("Arguments, at most 50, each passed unchanged.", 50),
            "timeoutSec" to int(TIMEOUT, 1, 600),
        ), listOf("source", "script"))

    override suspend fun execute(a: Args, ctx: ToolContext) = ctx.sandboxRunner!!.run { ws, ready -> runScript(a, ws, ready.network, ctx.callId, ctx.sub, ctx.tools) }
    override fun logTarget(o: JsonObject, r: ToolExecution, ctx: ToolContext) = listOfNotNull(o.argStr("source"), o.argStr("script")).joinToString("/")
    override fun observations(o: JsonObject, r: ToolExecution, log: EvidenceLog) =
        listOfNotNull(res(r, "output")?.let { output("Exit code ${res(r, "exitCode")}:\n$it", Place.command("run_bundled_script ${o.argStr("source")}/${o.argStr("script")}"), o["args"]?.toString()) })
}

internal object ReadFile : SandboxTool {
    override val verb = Verb.ReadFile
    override val label = "Read file"
    override val risk = Risk.Read
    override val concurrency = Concurrency.ParallelSafe
    override val def = ToolDef("read_file",
        Prompts.tool("read_file"),
        mapOf(
            "path" to str("Workspace/skill path, or a /folders file returned by list_folder_files."),
            "offset" to int("Byte offset to start at (default 0).", 0),
            "limit" to int("Bytes to read, 1-262144 (default 65536).", 1, MAX_READ_BYTES),
        ), listOf("path"))

    override suspend fun execute(a: Args, ctx: ToolContext) = ctx.sandboxRunner!!.run { ws, _ -> withContext(Dispatchers.IO) { readFile(a, ws) } }
    override fun observations(o: JsonObject, r: ToolExecution, log: EvidenceLog) =
        
        listOfNotNull(if (ok(r) && res(r, "path") !in log.writtenPaths) res(r, "content")?.let { output(it, Place.file("read_file ${res(r, "path")}")) } else null)
}

internal object WriteFile : SandboxTool {
    override val verb = Verb.WriteFile
    override val label = "Write file"
    override val risk = Risk.Write
    override val logged = true
    override val wideTarget = true
    override val def = ToolDef("write_file",
        Prompts.tool("write_file"),
        mapOf(
            "path" to str("Workspace path, or a file in a granted /folders directory returned by list_folder_files."),
            "content" to str("The text to write, at most 1 MB."),
            "append" to bool("Append instead of replacing (default false)."),
            "expectedSha256" to str("For an existing /folders file, sha256 from its latest read_file result. Omit only to create a new file."),
        ), listOf("path", "content"))

    override suspend fun execute(a: Args, ctx: ToolContext) = ctx.sandboxRunner!!.run { ws, _ -> tree.shared { withContext(Dispatchers.IO) { writeFile(a, ws) } } }
    override fun logTarget(o: JsonObject, r: ToolExecution, ctx: ToolContext) = o.argStr("path")
    override fun observations(o: JsonObject, r: ToolExecution, log: EvidenceLog): List<Observation> {
        if (!ok(r)) return emptyList()
        res(r, "path")?.let { log.writtenPaths += it }
        return listOf(output("write_file wrote to ${res(r, "path")} (${res(r, "bytesWritten")} bytes; file is now ${res(r, "size")} bytes)"))
    }
}

internal object SearchFiles : SandboxTool {
    override val verb = Verb.SearchFiles
    override val label = "Search files"
    override val risk = Risk.Read
    override val concurrency = Concurrency.ParallelSafe
    override val def = ToolDef("search_files",
        Prompts.tool("search_files"),
        mapOf(
            "pattern" to str("Regular expression to search for."),
            "path" to str("Directory or file to search (default /workspace)."),
            "glob" to str("Optional file name filter, e.g. *.csv or **/*.py."),
        ), listOf("pattern"))

    override suspend fun execute(a: Args, ctx: ToolContext) = ctx.sandboxRunner!!.run { ws, _ -> withContext(Dispatchers.IO) { searchFiles(a, ws) } }
    override fun observations(o: JsonObject, r: ToolExecution, log: EvidenceLog): List<Observation> {
        if (!ok(r)) return emptyList()
        return listOfNotNull((r.content["matches"] as? JsonArray)?.joinToString("\n") { m ->
            val mo = m as? JsonObject
            "${(mo?.get("file") as? JsonPrimitive)?.contentOrNull}:${(mo?.get("line") as? JsonPrimitive)?.contentOrNull}: ${(mo?.get("text") as? JsonPrimitive)?.contentOrNull}"
        }?.let { output(it, Place.command("search_files\u300c${o.argStr("pattern")?.take(100)}\u300d")) })
    }
}

internal object ShareFile : SandboxTool {
    override val verb = Verb.ShareFile
    override val label = "Export file"
    override val risk = Risk.Write
    override val logged = true
    override val wideTarget = true
    override val def = ToolDef("share_file",
        Prompts.tool("share_file"),
        mapOf(
            "path" to str("Sandbox path of the file under /workspace."),
            "name" to str("Optional file name to save as (default: the file's own name)."),
            "folderPath" to str("Optional destination /folders path for a UTF-8 text file up to 1 MiB; otherwise saves to Downloads."),
            "expectedSha256" to str("Required when folderPath already exists; use sha256 from its latest read_file result."),
        ), listOf("path"))

    override suspend fun execute(a: Args, ctx: ToolContext) = ctx.sandboxRunner!!.run { ws, _ -> shareFile(a, ws) }
    override fun logTarget(o: JsonObject, r: ToolExecution, ctx: ToolContext) = o.argStr("path")
    override fun observations(o: JsonObject, r: ToolExecution, log: EvidenceLog) =
        listOfNotNull(if (ok(r)) output("share_file saved to ${res(r, "savedAs")}") else null)
}


private fun output(text: String, place: Place? = null, authored: String? = null) =
    Observation(ObsKind.Output, text, source = SANDBOX, place = place, authored = authored)


internal object ViewImage : SandboxTool {
    override val verb = Verb.ViewImage
    override val label = "View image"
    override val risk = Risk.Read
    override val concurrency = Concurrency.ParallelSafe
    override val def = ToolDef("view_image",
        Prompts.tool("view_image"),
        mapOf(
            "path" to str("Sandbox path of the image, absolute or relative to /workspace."),
            "question" to str("What to look for in the image, 1-300 characters."),
        ), listOf("path"))

    override fun offered(ctx: ToolContext) = ctx.sandboxAvailable() && ctx.config.vision != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val read = ctx.sandboxRunner!!.run { ws, _ -> withContext(Dispatchers.IO) { readImage(a, ws) } }
        val bytes = read.image ?: return read
        val vision = ctx.config.vision ?: return fail("vision_unavailable", "No vision model is configured; read the image another way.")
        val question = a.str("question", max = 300)?.trim()?.takeIf { it.isNotEmpty() }
            ?: "Describe this image and transcribe any text in it."
        val seen = try {
            vision.ask(ROLE, question, listOf(bytes))
        } catch (e: CancellationException) {
            throw e
        } catch (e: ModelError) {
            return fail("vision_failed", "The vision model could not read the image: ${e.message}")
        }
        return ToolExecution(JsonObject(read.content + ("seen" to JsonPrimitive(seen))))
    }

    private val ROLE: String by lazy { Prompts.role("view_image") }
}

internal object ListFolderFiles : SandboxTool {
    override val verb = Verb.ListFolderFiles
    override val label = "View allowed folders"
    override val risk = Risk.Read
    override val entry = Entry.Opens
    override val def = ToolDef("list_folder_files", Prompts.tool("list_folder_files"), mapOf(
        "path" to str("Directory path from a previous listing; omit to list user-granted folders."),
    ), emptyList())
    override fun available(ctx: ToolContext) = ctx.sandboxRunner?.foldersAvailable == true
    override suspend fun execute(a: Args, ctx: ToolContext) = ctx.sandboxRunner!!.run { _, _ ->
        withContext(Dispatchers.IO) { listFolders(a) }
    }
}

internal object SandboxGroup {
    val tools: List<AgentTool> = listOf(RunCommand, RunBundledScript, ReadFile, WriteFile, SearchFiles, ShareFile, ViewImage, ListFolderFiles)
}
