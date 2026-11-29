package com.orbit.assistant.calls

import com.orbit.assistant.core.frontdesk.DeskPersona
import com.orbit.assistant.core.frontdesk.DeskPrompt
import com.orbit.assistant.core.prompt.PersonaPrompt
import com.orbit.assistant.core.frontdesk.DeskToolSet
import com.orbit.assistant.core.frontdesk.DeskTools
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

/** Local real WebSocket tests for front desk tool registration; no credentials, provider calls or carrier calls. */
class VolcRealtimeAgentToolsTest {
    @Test fun deskToolsAreTheUserSetAndWordsGetAFullUtterance() {
        assertEquals(DeskTools.specs(DeskToolSet.User).map { it.getValue("name").jsonPrimitive.content }.toSet(), VolcRealtimeProtocol.deskToolNames)
        // \u505c\u4efb\u52a1\u4e5f\u8981\u5e26\u4e0a\u7528\u6237\u8fd9\u4e00\u53e5\u7684\u539f\u8bdd,\u4e00\u53e5\u957f\u7684\u300c\u505c\u6389\u90a3\u4ef6\u4e8b\u300d\u4e0d\u80fd\u88ab\u6574\u5305\u4e0a\u9650\u6321\u6389
        for (name in listOf(DeskTools.DISPATCH, DeskTools.ADD, DeskTools.ANSWER, DeskTools.CANCEL)) {
            // \u6574\u5305\u4e0a\u9650\u7ed9\u539f\u8bdd\u4ee5\u5916\u7684\u5b57\u6bb5(title\u3001note)\u548c JSON \u8f6c\u4e49\u7559\u51fa\u4f59\u91cf
            assertTrue(VolcRealtimeProtocol.maxArgumentCharsFor(name) > VolcRealtimeProtocol.MAX_UTTERANCE_CHARS + 2 * VolcRealtimeProtocol.MAX_FUNCTION_ARGUMENT_CHARS)
        }
        assertEquals(VolcRealtimeProtocol.MAX_FUNCTION_ARGUMENT_CHARS, VolcRealtimeProtocol.maxArgumentCharsFor("send_dtmf"))
    }

    @Test fun disabledAgentToolsSendNoUpdateAndKeepInstructionsUntouched() = runBlocking {
        fixture {
            val session = client.connect(credentials, VolcRealtimeConfig(systemPrompt = "\u7167\u7740\u8bf4\u3002"))
            val create = nextMessage()
            assertEquals("session.create", create.type)
            val created = create.getValue("session").jsonObject
            assertEquals("\u7167\u7740\u8bf4\u3002", created.getValue("instructions").jsonPrimitive.content)
            assertFalse(created.containsKey("tools"))
            assertTrue(messages.tryReceive().isFailure)
            finish(session)
        }
    }

    @Test fun enabledAgentToolsRegisterDeskToolsAndWaitForTheAck() = runBlocking {
        fixture(autoAck = false) {
            val connecting = async {
                client.connect(credentials, VolcRealtimeConfig(systemPrompt = "\u7167\u7740\u8bf4\u3002", agentTools = true))
            }
            val create = nextMessage()
            assertEquals("session.create", create.type)
            val created = create.getValue("session").jsonObject
            val instructions = created.getValue("instructions").jsonPrimitive.content
            // \u524d\u53f0\u8bf4\u660e\u5728\u524d,\u5f00\u573a\u7684\u4efb\u52a1\u677f\u63a5\u5728\u540e\u9762\u3002
            assertTrue(instructions.startsWith(DeskPrompt.user(spoken = true)))
            assertTrue(instructions.endsWith("\u7167\u7740\u8bf4\u3002"))
            assertFalse(created.containsKey("tools"))
            peer().send("""{"type":"session.created","session":{"id":"local"}}""")
            val update = nextMessage()
            assertEquals("session.update", update.type)
            val tools = update.getValue("session").jsonObject.getValue("tools").jsonArray
            assertEquals(JsonArray(DeskTools.specs(DeskToolSet.User)), tools)
            assertFalse(connecting.isCompleted)
            // event_id identifies this server event; it need not echo the request ID.
            peer().send("""{"type":"session.updated","event_id":"server-generated-update-event"}""")
            val session = withTimeout(3_000) { connecting.await() }
            assertTrue(session.sendGreeting("\u4f60\u597d"))
            assertEquals("speech_text_buffer.commit", nextMessage().type)
            // \u524d\u53f0\u6c47\u62a5\u8d70\u540c\u4e00\u6761\u8def,\u539f\u6837\u5ff5\u51fa\u4ee3\u7801\u62fc\u597d\u7684\u4e00\u53e5\u8bdd\u3002
            assertTrue(session.sendNotice("\u8ba2\u65e5\u6599\u90a3\u4ef6\uff0c\u529e\u597d\u4e86"))
            val notice = nextMessage()
            assertEquals("speech_text_buffer.commit", notice.type)
            assertEquals("\u8ba2\u65e5\u6599\u90a3\u4ef6\uff0c\u529e\u597d\u4e86", notice.getValue("text").jsonPrimitive.content)
            assertFalse(session.sendNotice(""))
            finish(session)
        }
    }

    @Test fun blankPromptStillCarriesTheDeskPrompt() = runBlocking {
        fixture {
            val session = client.connect(credentials, VolcRealtimeConfig(agentTools = true))
            val create = nextMessage()
            assertEquals("session.create", create.type)
            val instructions = create.getValue("session").jsonObject.getValue("instructions").jsonPrimitive.content
            assertEquals(DeskPrompt.user(spoken = true), instructions)
            assertEquals("session.update", nextMessage().type)
            finish(session)
        }
    }

    @Test fun phoneAndAgentToolsShareOneCompleteReplacementUpdate() = runBlocking {
        fixture {
            val session = client.connect(
                credentials,
                VolcRealtimeConfig(enablePhoneDtmf = true, agentTools = true),
            )
            assertEquals("session.create", nextMessage().type)
            val update = nextMessage()
            assertEquals("session.update", update.type)
            // tools is a complete replacement on the wire, so one update must carry the whole set.
            val names = update.getValue("session").jsonObject.getValue("tools").jsonArray
                .map { it.jsonObject.getValue("name").jsonPrimitive.content }
            assertEquals(listOf("send_dtmf", DeskTools.ASK_OWNER) + DeskTools.specs(DeskToolSet.User).map { it.getValue("name").jsonPrimitive.content }, names)
            assertTrue(messages.tryReceive().isFailure)
            finish(session)
        }
    }

    @Test fun agentToolsFailFastOnTheOpenAiProtocol() {
        val error = runCatching {
            VolcRealtimeConfig(agentTools = true, protocol = CallVoiceProtocol.OPENAI_REALTIME)
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test fun dispatchCallsArriveWithFullLengthWordsAndGetResults() = runBlocking {
        fixture {
            val session = connectAgent()
            val events = Channel<VolcRealtimeEvent>(32)
            val collector = async { session.events.collect { events.send(it) } }
            // Longer than the 256-char DTMF argument cap, well within the 4096-char utterance cap.
            val utterance = "\u628a\u8fd9\u6bb5\u8bdd\u5b8c\u6574\u4ea4\u7ed9\u4efb\u52a1\u7cfb\u7edf\u6267\u884c" + "\uff0c\u4e00\u5b57\u4e0d\u843d".repeat(500)
            peer().send(functionFrame(item("call-1", DeskTools.DISPATCH, """{"words":"$utterance","title":"\u8f6c\u4ea4"}""")))
            val call = nextEvent(events) as VolcRealtimeEvent.FunctionCall
            assertEquals("call-1", call.callId)
            assertEquals(DeskTools.DISPATCH, call.name)
            assertEquals(utterance, call.arguments.getValue("words").jsonPrimitive.content)
            assertTrue(session.sendToolResult("call-1", buildJsonObject { put("ok", true); put("text", "\u5df2\u8f6c\u4ea4") }))
            val returned = nextMessage()
            assertEquals("conversation.item.create", returned.type)
            val item = returned.getValue("items").jsonArray.single().jsonObject
            assertEquals("call-1", item.getValue("call_id").jsonPrimitive.content)
            finish(session)
            withTimeout(3_000) { collector.await() }
        }
    }

    @Test fun fullLengthWordsWithTitleAndNoteArriveEvenWhenEscaped() = runBlocking {
        fixture {
            val session = connectAgent()
            val events = Channel<VolcRealtimeEvent>(32)
            val collector = async { session.events.collect { events.send(it) } }
            val words = "\u8ba2".repeat(VolcRealtimeProtocol.MAX_UTTERANCE_CHARS)
            val title = "\u9898".repeat(VolcRealtimeProtocol.MAX_FUNCTION_ARGUMENT_CHARS)
            val note = "\u5907".repeat(VolcRealtimeProtocol.MAX_FUNCTION_ARGUMENT_CHARS)
            // \u6709\u7684\u670d\u52a1\u7aef\u628a\u975e ASCII \u5b57\u8f6c\u4e49\u6210 \uXXXX,\u4e00\u4e2a\u5b57\u5360\u516d\u4e2a\u5b57\u7b26
            fun escaped(text: String) = text.map { "\\u%04x".format(it.code) }.joinToString("")
            val raw = """{"words":"${escaped(words)}","title":"${escaped(title)}","note":"${escaped(note)}"}"""
            peer().send(functionFrame(item("full", DeskTools.DISPATCH, raw)))
            val call = nextEvent(events) as VolcRealtimeEvent.FunctionCall
            assertEquals(words, call.arguments.getValue("words").jsonPrimitive.content)
            assertEquals(note, call.arguments.getValue("note").jsonPrimitive.content)
            finish(session)
            withTimeout(3_000) { collector.await() }
        }
    }

    private fun audio(type: String, response: String, request: String? = null) = buildJsonObject {
        put("type", type); put("response_id", response)
        request?.let { put("event_id", it) }
    }.toString()

    @Test fun aNoticeEndsSpokenOnlyWhenItsResponseFinishes() = runBlocking {
        fixture {
            val session = connectAgent()
            val events = Channel<VolcRealtimeEvent>(32)
            val collector = async { session.events.collect { events.send(it) } }
            // \u4e0a\u4e00\u53e5\u8fd8\u5728\u64ad:\u5b83\u64ad\u5b8c\u4e0d\u7b97\u8fd9\u6761\u6c47\u62a5\u8bf4\u5b8c\u3002\u7b49\u5ba2\u6237\u7aef\u8ba4\u5230\u5b83\u5f00\u64ad\u518d\u4ea4\u6c47\u62a5,\u6162\u673a\u5668\u4e0a\u4e5f\u662f\u8fd9\u4e2a\u5148\u540e
            peer().send(audio(VolcRealtimeProtocol.AUDIO_STARTED, "r0"))
            withTimeout(3_000) { while (events.receive() !is VolcRealtimeEvent.AssistantAudioStarted) Unit }
            val ends = Channel<Boolean>(4)
            assertTrue(session.sendNotice("\u8ba2\u65e5\u6599\u90a3\u4ef6,\u529e\u597d\u4e86") { ends.trySend(it) })
            val notice = nextMessage()
            assertEquals("speech_text_buffer.commit", notice.type)
            peer().send(audio(VolcRealtimeProtocol.AUDIO_DONE, "r0"))
            peer().send(audio(VolcRealtimeProtocol.AUDIO_STARTED, "r1", notice.getValue("event_id").jsonPrimitive.content))
            delay(200)
            assertTrue("\u4e0a\u4e00\u53e5\u64ad\u5b8c\u3001\u8fd9\u6761\u521a\u5f00\u64ad,\u8fd8\u4e0d\u7b97\u8bf4\u5b8c", ends.isEmpty)
            peer().send(audio(VolcRealtimeProtocol.AUDIO_DONE, "r1"))
            assertEquals(true, withTimeout(3_000) { ends.receive() })
            finish(session)
            withTimeout(3_000) { collector.await() }
        }
    }

    @Test fun aNoticeCutByTheUserOrACancelEndsUnspoken() = runBlocking {
        fixture {
            val session = connectAgent()
            val collector = async { session.events.collect {} }
            val ends = Channel<Boolean>(4)
            assertTrue(session.sendNotice("\u8ba2\u65e5\u6599\u90a3\u4ef6,\u529e\u597d\u4e86") { ends.trySend(it) })
            assertEquals("speech_text_buffer.commit", nextMessage().type)
            peer().send(audio(VolcRealtimeProtocol.AUDIO_STARTED, "r1"))
            peer().send("""{"type":"${VolcRealtimeProtocol.USER_STARTED}","item_id":"u1"}""")
            assertEquals(false, withTimeout(3_000) { ends.receive() })
            // \u670d\u52a1\u7aef\u53d6\u6d88\u56de\u590d\u4e5f\u7b97\u6ca1\u8bf4\u5b8c
            assertTrue(session.sendNotice("\u67e5\u5929\u6c14\u90a3\u4ef6,\u660e\u5929\u6674") { ends.trySend(it) })
            assertEquals("speech_text_buffer.commit", nextMessage().type)
            peer().send(audio(VolcRealtimeProtocol.AUDIO_STARTED, "r2"))
            peer().send(audio(VolcRealtimeProtocol.CANCELED, "r2"))
            assertEquals(false, withTimeout(3_000) { ends.receive() })
            finish(session)
            withTimeout(3_000) { collector.await() }
        }
    }

    @Test fun aNoticeStillPendingWhenTheCallEndsEndsUnspoken() = runBlocking {
        fixture {
            val session = connectAgent()
            val ends = Channel<Boolean>(4)
            assertTrue(session.sendNotice("\u8ba2\u65e5\u6599\u90a3\u4ef6,\u529e\u597d\u4e86") { ends.trySend(it) })
            assertEquals("speech_text_buffer.commit", nextMessage().type)
            finish(session)
            assertEquals(false, withTimeout(3_000) { ends.receive() })
        }
    }

    @Test fun oversizedOrMalformedDeskArgumentsAreAnsweredWithErrors() = runBlocking {
        fixture {
            val session = connectAgent()
            val events = Channel<VolcRealtimeEvent>(32)
            val collector = async { session.events.collect { events.send(it) } }
            val cases = listOf(
                item("huge", DeskTools.DISPATCH, """{"words":"${"\u5b57".repeat(VolcRealtimeProtocol.maxArgumentCharsFor(DeskTools.DISPATCH))}","title":"x"}"""),
                item("empty", DeskTools.DISPATCH, """{"words":"","title":"x"}"""),
                item("missing", DeskTools.ANSWER, """{"words":"\u4e03\u70b9"}"""),
                item("extra", DeskTools.DISPATCH, """{"words":"\u5e2e\u6211\u8ba2\u4e2a\u95f9\u949f","title":"x","foo":"x"}"""),
                item("number", DeskTools.CANCEL, """{"task_id":1}"""),
                item("old", "orbit_request", """{"utterance":"\u5e2e\u6211\u8ba2\u4e2a\u95f9\u949f"}"""),
                item("dtmf", "send_dtmf", """{"digits":"1"}"""),
                item("other", "dial_number", """{"number":"123"}"""),
            )
            for (case in cases) peer().send(functionFrame(case))
            val errors = (1..cases.size).map { nextMessage() }
            val contents = errors.flatMap { frame ->
                frame.getValue("items").jsonArray.map {
                    it.jsonObject.getValue("content").jsonArray.single().jsonObject.getValue("text").jsonPrimitive.content
                }
            }
            assertTrue(contents.all { it.contains("invalid_arguments") || it.contains("unsupported_tool") })
            assertTrue(contents.any { it.contains("unsupported_tool") })
            assertFalse(events.tryReceive().isSuccess)
            finish(session)
            withTimeout(3_000) { collector.await() }
        }
    }

    @Test fun phoneCallsOnlyLetAskOwnerThroughNotTheUserDeskTools() = runBlocking {
        fixture {
            val session = connectAgent(VolcRealtimeConfig(enablePhoneDtmf = true))
            val events = Channel<VolcRealtimeEvent>(32)
            val collector = async { session.events.collect { events.send(it) } }
            peer().send(functionFrame(item("ask", DeskTools.ASK_OWNER, """{"question":"\u5bf9\u65b9\u95ee\u80fd\u4e0d\u80fd\u6539\u5230\u5468\u65e5"}""")))
            val call = nextEvent(events) as VolcRealtimeEvent.FunctionCall
            assertEquals(DeskTools.ASK_OWNER, call.name)
            assertEquals("\u5bf9\u65b9\u95ee\u80fd\u4e0d\u80fd\u6539\u5230\u5468\u65e5", call.arguments.getValue("question").jsonPrimitive.content)
            // \u7528\u6237\u524d\u53f0\u7684\u6d3e\u6d3b\u5de5\u5177\u5728\u7535\u8bdd\u91cc\u6ca1\u767b\u8bb0,\u5ba2\u6237\u7aef\u81ea\u5df1\u56de unsupported_tool,\u4e0d\u4ea4\u7ed9\u4e0a\u5c42
            peer().send(functionFrame(item("dispatch", DeskTools.DISPATCH, """{"words":"\u5e2e\u6211\u8ba2\u4e2a\u4f4d","title":"x"}""")))
            assertTrue(nextMessage().toString().contains("unsupported_tool"))
            assertFalse(events.tryReceive().isSuccess)
            // \u8fd9\u5957\u534f\u8bae\u80fd\u4ea4\u7ed9\u6a21\u578b\u7684\u6587\u5b57\u53ea\u6709\u7167\u5ff5\u7684 speech_text_buffer:\u6ca1\u6709\u63d0\u793a\u8f93\u5165,\u8bf4\u4e0d\u4e86\u5c31\u8fd4\u56de false,\u4ec0\u4e48\u4e5f\u4e0d\u53d1
            assertFalse(session.sendCue("[\u63d0\u793a] \u4e3b\u4eba\u56de\u590d\uff1a\u4e03\u70b9"))
            assertFalse(session.sendContext("[\u63d0\u793a] \u4efb\u52a1\u5df2\u5b8c\u6210"))
            finish(session)
            withTimeout(3_000) { collector.await() }
        }
    }

    @Test fun toolSetupTimeoutIsBoundedAndNeverRetries() = runBlocking {
        fixture(autoAck = true, ackTools = false, timeoutMs = 250) {
            val failure = runCatching { client.connect(credentials, VolcRealtimeConfig(agentTools = true)) }
                .exceptionOrNull()
            assertEquals(VolcRealtimeException.Kind.TIMEOUT, (failure as VolcRealtimeException).kind)
            assertEquals("session.create", nextMessage().type)
            assertEquals("session.update", nextMessage().type)
            assertEquals(1, server.requestCount)
        }
    }

    private val credentials = VolcRealtimeCredentials(apiKey = "local-test-key")
    private val JsonObject.type get() = getValue("type").jsonPrimitive.content

    private fun item(id: String, name: String, arguments: String) = buildJsonObject {
        put("call_id", id); put("name", name); put("arguments", arguments)
    }

    private fun functionFrame(vararg items: JsonObject) = buildJsonObject {
        put("type", VolcRealtimeProtocol.FUNCTION_CALL)
        put("items", JsonArray(items.toList()))
    }.toString()

    private suspend fun nextEvent(events: Channel<VolcRealtimeEvent>) = withTimeout(3_000) { events.receive() }

    private inner class Fixture(val server: MockWebServer, val client: VolcRealtimeClient, val scope: CoroutineScope) : CoroutineScope by scope {
        val messages = Channel<JsonObject>(32)
        val socket = CompletableDeferred<WebSocket>()
        suspend fun peer() = withTimeout(3_000) { socket.await() }
        suspend fun nextMessage() = withTimeout(3_000) { messages.receive() }
        suspend fun connectAgent(config: VolcRealtimeConfig = VolcRealtimeConfig(agentTools = true)): VolcRealtimeSession {
            val session = client.connect(credentials, config)
            assertEquals("session.create", nextMessage().type)
            assertEquals("session.update", nextMessage().type)
            return session
        }
        suspend fun finish(session: VolcRealtimeSession) {
            session.close()
            assertEquals("session.close", nextMessage().type)
            withTimeout(3_000) { session.awaitClosed() }
        }
    }

    private suspend fun fixture(
        autoAck: Boolean = true,
        ackTools: Boolean = true,
        timeoutMs: Long = 3_000,
        block: suspend Fixture.() -> Unit,
    ) = coroutineScope {
        val server = MockWebServer()
        val http = OkHttpClient()
        val fixture = Fixture(server, VolcRealtimeClient(http, server.url("/realtime").toString(), timeoutMs, 250), this)
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { fixture.socket.complete(webSocket) }
            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = Json.parseToJsonElement(text).jsonObject
                check(fixture.messages.trySend(frame).isSuccess)
                when (frame.type) {
                    "session.create" -> if (autoAck) webSocket.send("""{"type":"session.created"}""")
                    "session.update" -> if (autoAck && ackTools) webSocket.send("""{"type":"session.updated"}""")
                    "session.close" -> webSocket.send("""{"type":"session.closed"}""")
                }
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, null) }
        }))
        try { fixture.block() } finally {
            http.dispatcher.executorService.shutdownNow()
            http.connectionPool.evictAll()
            server.shutdown()
        }
    }

    // \u5b9e\u65f6\u901a\u8bdd\u7684\u524d\u53f0\u8bf4\u660e\u4e5f\u5e26\u7528\u6237\u9009\u7684\u4eba\u683c:\u79f0\u547c\u8fdb\u7b2c\u4e00\u53e5,\u4eba\u683c\u5c42\u63a5\u5728\u524d\u53f0\u8bf4\u660e\u540e\u9762,\u5f00\u573a\u7684\u4efb\u52a1\u677f\u5728\u6700\u540e
    @Test fun realtimeDeskInstructionsCarryThePersona() {
        val layer = PersonaPrompt.layer("\u6e29\u67d4", "\u8bf4\u8bdd\u6e29\u67d4\u4e00\u70b9\u3002", assistant = "\u5c0f\u8587")!!
        val config = VolcRealtimeConfig(systemPrompt = "\u4efb\u52a1\u677f", agentTools = true, deskPersona = DeskPersona("\u5c0f\u8587", layer))
        val session = Json.parseToJsonElement(VolcRealtimeProtocol.create("e1", config)).jsonObject.getValue("session").jsonObject
        val instructions = session.getValue("instructions").jsonPrimitive.content
        assertEquals(DeskPrompt.user(spoken = true, persona = DeskPersona("\u5c0f\u8587", layer)) + "\n\n\u4efb\u52a1\u677f", instructions)
        assertTrue(instructions.contains(layer))
    }
}
