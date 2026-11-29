package com.orbit.assistant.core.remote

import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.mcp.FakeRemoteTasks
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/** \u8fd0\u884c\u771f\u5b9e Python CLI,\u8fde\u771f\u5b9e Kotlin HTTP \u670d\u52a1\u3002\u4e0e\u7eaf JVM \u6d4b\u8bd5\u5206\u5f00\u7531 :core:cliTest \u8fd0\u884c\u3002 */
class RemoteCliContractTest {
    @Test fun realCliCompletesLifecycleOverThePlainApiOnly() {
        val tasks = FakeRemoteTasks()
        val host = RemoteHost(tasks, { "contract-test-token" }, 0, false, "test")
        // \u81ea\u5df1\u8d77\u76d1\u542c\u3001\u8bb0\u4e0b CLI \u8bf7\u6c42\u8fc7\u7684\u8def\u5f84,\u6838\u5bf9\u5b83\u4e00\u6b21\u4e5f\u6ca1\u8d70 MCP\u3002
        val paths = java.util.Collections.synchronizedList(mutableListOf<String>())
        val server = MiniHttpServer(RemoteHost.bindAddress(false, 0), { req -> paths += req.path; host.handle(req) })
        val directory = Files.createTempDirectory("orbit-cli-contract").toFile()
        val token = File(directory, "token").apply { writeText("contract-test-token") }
        val errors = File(directory, "stderr")
        val script = File("../companions/orbit/scripts/orbit_cli.py").canonicalPath
        server.start()
        try {
            fun cli(vararg args: String, exit: Int = 0): JsonObject {
                val process = ProcessBuilder(listOf(System.getProperty("orbit.python", "python3"), script,
                    "--url", "http://127.0.0.1:${server.port}", "--token-file", token.absolutePath, "--json") + args)
                    // stderr \u662f\u7ed9\u4eba\u770b\u7684\u8fdb\u5ea6,stdout \u53ea\u6709 JSON:\u5206\u5f00\u8bfb,\u53e3\u4ee4\u4e24\u8fb9\u90fd\u4e0d\u8bb8\u51fa\u73b0
                    .directory(directory).redirectError(errors).start()
                if (!process.waitFor(10, TimeUnit.SECONDS)) {
                    process.destroyForcibly()
                    fail("CLI did not finish within its test budget")
                }
                val output = process.inputStream.bufferedReader().readText()
                val progress = errors.readText()
                assertFalse(output.contains("contract-test-token") || progress.contains("contract-test-token"))
                assertEquals(output + progress, exit, process.exitValue())
                return Json.parseToJsonElement(output).jsonObject
            }
            assertTrue(cli("connect")["connected"]!!.jsonPrimitive.boolean)
            assertEquals("unverified", cli("doctor")["model_configuration"]!!.jsonPrimitive.content)
            val goal = "\u67e5\u8be2\u7248\u672c\n\u4fdd\u7559\u5f15\u53f7 \"\u4e0e\" emoji 👋"
            val requestId = java.util.UUID.randomUUID().toString()
            val run = cli("task", "run", "--goal", goal, "--request-id", requestId)
            val id = run["task_id"]!!.jsonPrimitive.content
            assertEquals(requestId, id)
            assertEquals(goal, tasks.get(id)!!.goal)
            assertEquals(1, cli("task", "list")["tasks"]!!.jsonArray.size)
            tasks.set(id, TaskState.Running(1, "working"))
            val steer = cli("task", "steer", id, "--text", "\u53ea\u8bfb\u4eca\u5929\n\u4e0d\u8981\u53d1\u9001 👋")
            assertTrue(steer["accepted"]!!.jsonPrimitive.boolean)
            assertEquals(id, steer["task_id"]!!.jsonPrimitive.content)
            val messageId = steer["message_id"]!!.jsonPrimitive.content
            assertEquals(listOf(id to "\u53ea\u8bfb\u4eca\u5929\n\u4e0d\u8981\u53d1\u9001 👋"), tasks.steered)
            assertEquals(messageId, cli("task", "status", id)["steers"]!!.jsonArray.single().jsonObject["message_id"]!!.jsonPrimitive.content)
            assertEquals(1, tasks.tasks.size)
            assertEquals("running", cli("task", "wait", id, "--timeout", "1")["status"]!!.jsonPrimitive.content)
            assertTrue(tasks.cancelled.isEmpty())
            tasks.set(id, TaskState.WaitingInput("Which account?", listOf("personal", "work")))
            assertEquals("conflict", cli("task", "steer", id, "--text", "work", exit = 1)["error"]!!.jsonObject["code"]!!.jsonPrimitive.content)
            assertEquals("Which account?", cli("task", "wait", id)["question"]!!.jsonPrimitive.content)
            assertTrue(cli("task", "answer", id, "--text", "personal")["accepted"]!!.jsonPrimitive.boolean)
            assertEquals(listOf(id to "personal"), tasks.answers)
            tasks.set(id, TaskState.WaitingTakeover("payment", "Use the phone"))
            assertEquals("conflict", cli("task", "answer", id, "--text", "yes", exit = 1)["error"]!!.jsonObject["code"]!!.jsonPrimitive.content)
            assertEquals(1, tasks.answers.size)
            val accepted = cli("task", "cancel", id)
            assertTrue(accepted["accepted"]!!.jsonPrimitive.boolean)
            assertNull(accepted["status"])
            tasks.set(id, TaskState.Cancelled)
            assertEquals("cancelled", cli("task", "status", id, exit = 1)["status"]!!.jsonPrimitive.content)
            val next = cli("task", "run", "--goal", "next", "--conversation", run["conversation"]!!.jsonPrimitive.content)
            val nextId = next["task_id"]!!.jsonPrimitive.content
            tasks.set(nextId, TaskState.Succeeded("Android", reviewed = false))
            val result = cli("task", "wait", nextId)
            assertEquals("done", result["status"]!!.jsonPrimitive.content)
            assertNull(result["verified"])
            assertEquals(2, tasks.tasks.size)
            assertTrue(paths.isNotEmpty())
            assertTrue(paths.toString(), paths.all { it == RemoteTaskApi.ROOT || it.startsWith("${RemoteTaskApi.ROOT}/") })
        } finally {
            server.stop()
            directory.deleteRecursively()
        }
    }
}
