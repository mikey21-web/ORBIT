package com.orbit.assistant.calls

import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.frontdesk.DeskToolSet
import com.orbit.assistant.core.frontdesk.DeskTools
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneDeskTest {
    /** \u8bb0\u4e0b\u95ee\u8fc7\u4ec0\u4e48\u3001\u64a4\u8fc7\u51e0\u6b21;[reply] \u6a21\u62df\u4e3b\u4eba\u56de\u4e86\u4e00\u53e5(\u901a\u77e5\u91cc\u6216\u4f1a\u8bdd\u91cc)\u3002 */
    private class FakeAsk(var reach: OwnerReach = OwnerReach.Notified) : OwnerAsk {
        val questions = mutableListOf<String>()
        var cancels = 0
        private var onReply: ((String) -> Unit)? = null

        override fun ask(question: String, onReply: (String) -> Unit): OwnerReach {
            if (reach == OwnerReach.Unreachable) return reach
            questions += question
            this.onReply = onReply
            return reach
        }

        override fun cancel() {
            cancels++
        }

        /** \u4e0d\u7ba1\u6709\u6ca1\u6709\u64a4,\u8fdf\u5230\u7684\u56de\u590d\u7167\u6837\u9001\u8fdb\u6765:\u5ffd\u7565\u5b83\u662f PhoneDesk \u7684\u4e8b\u3002 */
        fun reply(text: String) = onReply!!.invoke(text)
    }

    /** \u4ea4\u7ed9\u6a21\u578b\u7684\u63d0\u793a;[ended] \u7559\u7740\u7531\u6d4b\u8bd5\u51b3\u5b9a\u8bf4\u6ca1\u8bf4\u5b8c\u3002 */
    private class FakeCues(var accept: Boolean = true) {
        val sent = mutableListOf<String>()
        val ended = mutableListOf<(Boolean) -> Unit>()
        val context = mutableListOf<String>()
        fun cue(text: String, end: (Boolean) -> Unit): Boolean {
            if (!accept) return false
            sent += text
            ended += end
            return true
        }
        fun context(text: String): Boolean {
            if (!accept) return false
            context += text
            return true
        }
    }

    private fun args(question: String) = buildJsonObject { put("question", question) }
    private fun JsonObject.status() = getValue("status").jsonPrimitive.content
    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    @Test fun phoneHasOnlyAskOwner() = runBlocking {
        assertEquals(setOf(DeskTools.ASK_OWNER), DeskTools.specs(DeskToolSet.Phone).map { it.getValue("name").jsonPrimitive.content }.toSet())
        val ask = FakeAsk()
        val desk = PhoneDesk({ null }, ask)
        for (name in listOf(DeskTools.DISPATCH, DeskTools.ADD, DeskTools.ANSWER, DeskTools.CANCEL, "web_search", "check_tasks", "send_dtmf")) {
            assertEquals(name, "unsupported", desk.execute(name, buildJsonObject { put("words", "\u5e2e\u6211\u8ba2\u4e2a\u4f4d"); put("title", "x") }).status())
        }
        assertTrue(ask.questions.isEmpty())
    }

    @Test fun askOwnerReturnsImmediatelyAndRelaysReplyAsACueNotVerbatim() = runBlocking {
        val ask = FakeAsk()
        val cues = FakeCues()
        val desk = PhoneDesk({ null }, ask, cues::cue)
        val result = withTimeout(1_000) { desk.execute(DeskTools.ASK_OWNER, args("\u5bf9\u65b9\u95ee\u80fd\u4e0d\u80fd\u6539\u5230\u5468\u65e5")) }
        assertEquals("asked", result.status())
        assertTrue(result.text("next").startsWith("Tell the caller you are checking"))
        assertEquals(listOf("\u5bf9\u65b9\u95ee\u80fd\u4e0d\u80fd\u6539\u5230\u5468\u65e5"), ask.questions)
        assertTrue(cues.sent.isEmpty())
        ask.reply("\u5468\u65e5\u4e5f\u884c\uff0c\u4e0b\u5348\u4e24\u70b9\u4ee5\u540e")
        // \u4ea4\u7ed9\u6a21\u578b\u7684\u662f\u4e00\u6761\u63d0\u793a:\u5e26\u7740\u4e3b\u4eba\u539f\u8bdd,\u6807\u660e\u4e0d\u662f\u5bf9\u65b9\u8bf4\u7684\u3001\u4e0d\u8981\u7167\u5ff5,\u7531\u6a21\u578b\u8f6c\u8ff0
        val cue = cues.sent.single()
        assertTrue(cue.contains("\u5468\u65e5\u4e5f\u884c\uff0c\u4e0b\u5348\u4e24\u70b9\u4ee5\u540e"))
        assertTrue(cue.startsWith(PhoneDesk.CUE_MARK))
    }

    @Test fun secondAskWhilePendingIsBusy() = runBlocking {
        val ask = FakeAsk()
        val desk = PhoneDesk({ null }, ask, FakeCues()::cue)
        assertEquals("asked", desk.execute(DeskTools.ASK_OWNER, args("\u7b2c\u4e00\u4e2a\u95ee\u9898")).status())
        assertEquals("busy", desk.execute(DeskTools.ASK_OWNER, args("\u7b2c\u4e8c\u4e2a\u95ee\u9898")).status())
        assertEquals(listOf("\u7b2c\u4e00\u4e2a\u95ee\u9898"), ask.questions)
        ask.reply("\u597d")
        // \u56de\u4e86\u4ee5\u540e\u53ef\u4ee5\u518d\u95ee
        assertEquals("asked", desk.execute(DeskTools.ASK_OWNER, args("\u7b2c\u4e09\u4e2a\u95ee\u9898")).status())
    }

    @Test fun dtmfStillHandledByBridge() {
        assertEquals(CallToolRoute.Dtmf, callToolRoute(VolcRealtimeProtocol.DTMF_FUNCTION))
        assertEquals(CallToolRoute.Desk, callToolRoute(DeskTools.ASK_OWNER))
        // \u7528\u6237\u90a3\u5957\u524d\u53f0\u5de5\u5177\u540d\u3001\u7f16\u9020\u7684\u540d\u5b57\u90fd\u8fdb PhoneDesk,\u7531\u5b83\u56de unsupported,\u7edd\u4e0d\u8d70\u7528\u6237\u524d\u53f0\u7684\u6267\u884c\u5668
        assertEquals(CallToolRoute.Desk, callToolRoute(DeskTools.DISPATCH))
        assertEquals(CallToolRoute.Desk, callToolRoute("dial_number"))
    }

    @Test fun callEndCancelsOwnerAsk() = runBlocking {
        val ask = FakeAsk()
        val cues = FakeCues()
        val unrelayed = mutableListOf<String>()
        val desk = PhoneDesk({ null }, ask, cues::cue) { unrelayed += it }
        desk.execute(DeskTools.ASK_OWNER, args("\u8981\u4e0d\u8981\u52a0\u4e00\u4e2a\u4eba"))
        desk.close()
        assertEquals(1, ask.cancels)
        ask.reply("\u52a0")
        assertTrue(cues.sent.isEmpty())
        assertTrue(unrelayed.isEmpty())
        assertEquals("unavailable", desk.execute(DeskTools.ASK_OWNER, args("\u8fd8\u5728\u5417")).status())
        assertEquals(listOf("\u8981\u4e0d\u8981\u52a0\u4e00\u4e2a\u4eba"), ask.questions)
    }

    @Test fun askWithoutAReachableOwnerSaysSoAndFreesTheSlot() = runBlocking {
        val ask = FakeAsk(OwnerReach.Unreachable)
        val desk = PhoneDesk({ null }, ask)
        assertEquals("unavailable", desk.execute(DeskTools.ASK_OWNER, args("\u80fd\u4e0d\u80fd\u4ed8\u5b9a\u91d1")).status())
        ask.reach = OwnerReach.Notified
        assertEquals("asked", desk.execute(DeskTools.ASK_OWNER, args("\u80fd\u4e0d\u80fd\u4ed8\u5b9a\u91d1")).status())
        assertEquals("invalid_arguments", PhoneDesk({ null }, FakeAsk()).execute(DeskTools.ASK_OWNER, args("  ")).status())
    }

    @Test fun aQuestionThatOnlyReachedTheConversationTellsTheCallerToExpectAFollowUp() = runBlocking {
        // \u901a\u77e5\u53d1\u4e0d\u51fa\u53bb(\u8bf7\u793a\u9891\u9053\u88ab\u5173\u4e86)\u65f6\u95ee\u9898\u7167\u6837\u8fdb\u4f1a\u8bdd:\u8fd8\u662f asked,\u4f46\u8ba9\u6a21\u578b\u8ddf\u5bf9\u65b9\u8bf4\u56de\u5934\u518d\u7b54\u590d
        val desk = PhoneDesk({ null }, FakeAsk(OwnerReach.InConversation))
        val result = desk.execute(DeskTools.ASK_OWNER, args("\u51e0\u70b9\u5230"))
        assertEquals("asked", result.status())
        assertTrue(result.text("next").contains("get back to them"))
    }

    @Test fun cutReplyIsResentOnceThenHeldForTheNextAskAndLoggedIfNeverRelayed() = runBlocking {
        val ask = FakeAsk()
        val cues = FakeCues()
        val unrelayed = mutableListOf<String>()
        val desk = PhoneDesk({ null }, ask, cues::cue) { unrelayed += it }
        desk.execute(DeskTools.ASK_OWNER, args("\u51e0\u70b9\u5230"))
        ask.reply("\u4e03\u70b9")
        cues.ended.single().invoke(false)
        assertEquals(2, cues.sent.size)
        cues.ended[1].invoke(false)
        assertEquals(2, cues.sent.size)
        // \u4e24\u6b21\u90fd\u6ca1\u8bf4\u51fa\u53bb:\u7559\u7740,\u6a21\u578b\u4e0b\u6b21\u8bf7\u793a\u65f6\u4f5c\u4e3a\u7ed3\u679c\u62ff\u5230,\u7531\u5b83\u8f6c\u8ff0
        val held = desk.execute(DeskTools.ASK_OWNER, args("\u4e3b\u4eba\u56de\u4e86\u5417"))
        assertEquals("owner_replied", held.status())
        assertEquals("\u4e03\u70b9", held.text("reply"))
        assertEquals(listOf("\u51e0\u70b9\u5230"), ask.questions)
        assertTrue(unrelayed.isEmpty())

        // \u8bf4\u51fa\u53bb\u4e86\u5c31\u4e0d\u7559
        desk.execute(DeskTools.ASK_OWNER, args("\u51e0\u4e2a\u4eba"))
        ask.reply("\u56db\u4e2a")
        cues.ended.last().invoke(true)
        desk.close()
        assertTrue(unrelayed.isEmpty())
    }

    @Test fun withoutACueInputTheReplyWaitsForTheNextAskOrGoesToTheTranscript() = runBlocking {
        // \u534f\u8bae\u6ca1\u6709\u80fd\u8ba9\u6a21\u578b\u63a5\u7740\u56de\u8bdd\u7684\u6587\u5b57\u8f93\u5165(cue \u8fd4\u56de false):\u4e0d\u91cd\u8bd5,\u7559\u7ed9\u4e0b\u4e00\u6b21\u8bf7\u793a;\u5230\u6302\u65ad\u8fd8\u6ca1\u53d6\u8d70\u5c31\u8bb0\u8fdb\u901a\u8bdd\u8bb0\u5f55
        val ask = FakeAsk()
        val cues = FakeCues(accept = false)
        val unrelayed = mutableListOf<String>()
        val desk = PhoneDesk({ null }, ask, cues::cue) { unrelayed += it }
        desk.execute(DeskTools.ASK_OWNER, args("\u8981\u5305\u95f4\u5417"))
        ask.reply("\u4e0d\u8981")
        assertTrue(cues.sent.isEmpty())
        assertTrue(unrelayed.isEmpty())
        desk.close()
        assertEquals(listOf("\u4e0d\u8981"), unrelayed)
    }

    @Test fun withoutCuesTheModelIsToldToCollectTheReplyAndReAskingCollectsIt() = runBlocking {
        // \u6536\u4e0d\u5230\u63d0\u793a\u7684\u534f\u8bae:\u56de\u590d\u4e0d\u4f1a\u81ea\u5df1\u5230,\u8bf7\u793a\u7ed3\u679c\u548c\u63d0\u793a\u8bcd\u90fd\u8ba9\u6a21\u578b\u518d\u8bf7\u793a\u4e00\u6b21\u53bb\u53d6
        val ask = FakeAsk()
        val desk = PhoneDesk({ null }, ask, canCue = false)
        val asked = desk.execute(DeskTools.ASK_OWNER, args("\u80fd\u4e0d\u80fd\u6539\u5230\u5468\u65e5"))
        assertEquals("asked", asked.status())
        assertTrue(asked.text("next").contains("will NOT arrive by itself"))
        assertTrue(asked.text("next").contains("call ask_owner again"))
        // \u8fd8\u6ca1\u56de:\u518d\u8bf7\u793a\u4e0d\u7b97\u5fd9,\u544a\u8bc9\u5b83\u8fd8\u5728\u7b49,\u4e5f\u4e0d\u518d\u53d1\u65b0\u95ee\u9898
        val waiting = desk.execute(DeskTools.ASK_OWNER, args("\u80fd\u4e0d\u80fd\u6539\u5230\u5468\u65e5"))
        assertEquals("still_waiting", waiting.status())
        assertEquals(listOf("\u80fd\u4e0d\u80fd\u6539\u5230\u5468\u65e5"), ask.questions)
        // \u56de\u4e86:\u518d\u8bf7\u793a\u5c31\u62ff\u5230\u539f\u8bdd,\u7531\u6a21\u578b\u8f6c\u8ff0
        ask.reply("\u5468\u65e5\u4e5f\u884c")
        val replied = desk.execute(DeskTools.ASK_OWNER, args("\u80fd\u4e0d\u80fd\u6539\u5230\u5468\u65e5"))
        assertEquals("owner_replied", replied.status())
        assertEquals("\u5468\u65e5\u4e5f\u884c", replied.text("reply"))
        // \u53d6\u8d70\u4ee5\u540e\u518d\u95ee\u5c31\u662f\u65b0\u95ee\u9898
        assertEquals("asked", desk.execute(DeskTools.ASK_OWNER, args("\u51e0\u4e2a\u4eba")).status())
        assertEquals(listOf("\u80fd\u4e0d\u80fd\u6539\u5230\u5468\u65e5", "\u51e0\u4e2a\u4eba"), ask.questions)
    }

    @Test fun withoutCuesAQuietQuestionAlsoSaysToCollectTheReply() = runBlocking {
        val next = PhoneDesk({ null }, FakeAsk(OwnerReach.InConversation), canCue = false)
            .execute(DeskTools.ASK_OWNER, args("\u51e0\u70b9\u5230")).text("next")
        assertTrue(next.contains("get back to them"))
        assertTrue(next.contains("call ask_owner again"))
    }

    @Test fun cueCapableCallsKeepTheNoteWordingAndBusy() = runBlocking {
        val ask = FakeAsk()
        val desk = PhoneDesk({ null }, ask, FakeCues()::cue)
        val next = desk.execute(DeskTools.ASK_OWNER, args("\u51e0\u70b9\u5230")).text("next")
        assertTrue(next.contains("will reach you as a note"))
        assertFalse(next.contains("call ask_owner again"))
        assertEquals("busy", desk.execute(DeskTools.ASK_OWNER, args("\u51e0\u70b9\u5230")).status())
    }

    @Test fun thePromptsRelayRuleFollowsWhetherTheProtocolCanCue() {
        val cue = PhoneDesk.systemPrompt("\u7535\u8bdd\u89c4\u5219", null, null, canCue = true)
        val noCue = PhoneDesk.systemPrompt("\u7535\u8bdd\u89c4\u5219", null, null, canCue = false)
        assertTrue(cue.contains(PhoneDesk.RELAY_BY_CUE))
        assertFalse(cue.contains(PhoneDesk.RELAY_BY_ASKING))
        assertTrue(noCue.contains(PhoneDesk.RELAY_BY_ASKING))
        assertFalse(noCue.contains(PhoneDesk.RELAY_BY_CUE))
        // \u54ea\u4e9b\u534f\u8bae\u80fd\u6536\u63d0\u793a:\u6807\u51c6\u901a\u8bdd\u3001\u80fd\u52a0 system \u6587\u5b57\u9879\u7684\u5b9e\u65f6\u534f\u8bae\u80fd;\u53cc\u5de5\u5bf9\u8bdd\u534f\u8bae\u53ea\u6709\u7167\u5ff5\u7684\u6587\u5b57\u8f93\u5165,\u4e0d\u80fd
        assertTrue(PhoneDesk.canCue(standard = true, protocol = CallVoiceProtocol.VOLC_DUPLEX))
        assertTrue(PhoneDesk.canCue(standard = false, protocol = CallVoiceProtocol.OPENAI_REALTIME))
        assertFalse(PhoneDesk.canCue(standard = false, protocol = CallVoiceProtocol.VOLC_DUPLEX))
    }

    @Test fun ownerTaskStateIsRenderedForTheDeskContext() = runBlocking {
        val state = MutableStateFlow<TaskState>(TaskState.Running(step = 3, note = "phone_call_dial"))
        val desk = PhoneDesk({ state }, FakeAsk())
        assertEquals(PhoneDesk.OWNER_TASK_PREFIX + "\u8fdb\u884c\u4e2d", desk.ownerTaskLine())
        state.value = TaskState.WaitingInput("\u54ea\u5929?")
        assertEquals(PhoneDesk.OWNER_TASK_PREFIX + "\u7b49\u4e3b\u4eba\u5904\u7406", desk.ownerTaskLine())
        // \u8bf7\u793a\u7684\u7ed3\u679c\u91cc\u4e5f\u5e26\u7740,\u534f\u8bae\u63a8\u4e0d\u4e86\u72b6\u6001\u65f6\u6a21\u578b\u7167\u6837\u77e5\u9053
        assertEquals(PhoneDesk.OWNER_TASK_PREFIX + "\u7b49\u4e3b\u4eba\u5904\u7406", desk.execute(DeskTools.ASK_OWNER, args("x")).text("owner_task"))
        state.value = TaskState.Cancelled
        assertEquals(PhoneDesk.OWNER_TASK_PREFIX + "\u5df2\u53d6\u6d88", desk.ownerTaskLine())
        assertNull(PhoneDesk({ null }, FakeAsk()).ownerTaskLine())
    }

    @Test fun realtimePushesOnlyOwnerTaskChangesAsSilentContext() = runBlocking {
        val state = MutableStateFlow<TaskState>(TaskState.Running(step = 1, note = "a"))
        val cues = FakeCues()
        val desk = PhoneDesk({ state }, FakeAsk(), cues::cue, context = cues::context)
        val pushing = async { desk.pushOwnerTaskChanges() }
        yield()
        // \u5f00\u573a\u7684\u72b6\u6001\u5df2\u7ecf\u5728\u63d0\u793a\u8bcd\u91cc;\u540c\u4e00\u79cd\u72b6\u6001\u91cc\u7684\u6b65\u6570\u53d8\u5316\u4e0d\u63a8
        state.value = TaskState.Running(step = 2, note = "b")
        yield()
        assertTrue(cues.context.isEmpty())
        state.value = TaskState.Succeeded("\u5df2\u7ecf\u8ba2\u597d")
        withTimeout(1_000) { while (cues.context.isEmpty()) yield() }
        val line = cues.context.single()
        assertTrue(line.startsWith(PhoneDesk.CUE_MARK))
        assertTrue(line.contains(PhoneDesk.OWNER_TASK_PREFIX + "\u5df2\u5b8c\u6210"))
        // \u72b6\u6001\u53ea\u5f53\u80cc\u666f,\u4e0d\u89e6\u53d1\u6a21\u578b\u5f00\u53e3
        assertTrue(cues.sent.isEmpty())
        desk.close()
        withTimeout(1_000) { pushing.await() }
        assertFalse(pushing.isCancelled)
    }
}
