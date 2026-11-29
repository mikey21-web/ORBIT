package com.orbit.assistant.core.agent

import com.orbit.assistant.core.screen.observation.Place
import com.orbit.assistant.core.tool.placeOf
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.GroupMember
import com.orbit.assistant.core.model.MemberKey
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelGroup
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.ToolSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.testing.BATCHABLE
import com.orbit.assistant.core.testing.verb
import com.orbit.assistant.core.testing.SANDBOX_TOOLS

private class NamedModel(override val name: String, toolCalls: Boolean = true, vision: Boolean = false) : ChatModel {
    override val capabilities = Capabilities(toolCalls = toolCalls, vision = vision, contextTokens = 64_000, reasoning = false)
    override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply = error("not called")
}

class ModelRouterTest {
    private val main = NamedModel("main")
    private val light = NamedModel("light")
    private fun clean(step: Int) = StepContext(step, lastOk = true, lastHadGuard = false, lastChanged = true, lastWasRecovery = false, sameAppAsLast = true)

    @Test fun firstStepUsesMain() {
        assertSame(main, ModelRouter(main, light).pick(clean(1)))
    }

    @Test fun lightGroupPoolIsRecognizedAndActive() {
        val tool = NamedModel("tool")
        val plain = NamedModel("plain", toolCalls = false)
        val g = ModelGroup("g", "\u8f7b\u91cf\u7ec4", members = listOf(GroupMember("a"), GroupMember("b")))
        val pool = GroupPool(
            g,
            listOf(PoolMember(MemberKey("p", "tool"), tool), PoolMember(MemberKey("p", "plain"), plain, priority = 1)),
            ModelHealthRegistry(), StickyTable(), null,
        )
        val r = ModelRouter(main, pool)
        // \u53ea\u8981\u6709\u4e00\u4e2a\u6210\u5458\u652f\u6301\u5de5\u5177\u5c31\u542f\u7528 lightSteps;\u5177\u4f53\u5230\u9700\u8981\u5de5\u5177\u7684\u6b65\u518d\u6309\u6210\u5458\u8fc7\u6ee4
        assertTrue(r.active)
        assertSame(pool, r.pick(clean(2)))
        assertTrue(r.isLight(pool))
        assertEquals("\u8f7b\u91cf\u7ec4", r.groupOf(pool))
    }

    @Test fun lightAfterCleanStep() {
        val r = ModelRouter(main, light)
        assertSame(light, r.pick(clean(2)))
        assertSame(light, r.pick(clean(3)))
        // \u8bfb\u5c4f\u4e00\u7c7b\u4e0d\u62a5\u753b\u9762\u53d8\u5316,\u4e0d\u7b97\u6ca1\u53d8
        assertSame(light, r.pick(clean(4).copy(lastChanged = null)))
    }

    @Test fun eachConditionKeepsMain() {
        val r = ModelRouter(main, light)
        assertSame(main, r.pick(clean(5).copy(lastWasRecovery = true)))
        assertSame(main, r.pick(clean(5).copy(sameAppAsLast = false)))
        // \u4e0d\u770b\u56fe\u7684\u8f7b\u91cf\u6a21\u578b\u6536\u4e0d\u4e86\u622a\u56fe
        assertSame(main, r.pick(clean(5).copy(hasImages = true)))
        val seeing = NamedModel("seeing", vision = true)
        assertSame(seeing, ModelRouter(main, seeing).pick(clean(5).copy(hasImages = true)))
    }

    @Test fun userSteerKeepsThatStepOnMainOnly() {
        val r = ModelRouter(main, light)
        assertSame(main, r.pick(clean(5).copy(userSpoke = true)))
        // \u4e0d\u7b97\u51fa\u72b6\u51b5:\u4e0b\u4e00\u6b65\u7167\u5e38\u7ed9\u8f7b\u91cf\u6a21\u578b
        assertSame(light, r.pick(clean(6)))
    }

    @Test fun troubleForcesMainForTwoSteps() {
        for (trouble in listOf(clean(3).copy(lastOk = false), clean(3).copy(lastHadGuard = true), clean(3).copy(lastChanged = false))) {
            val r = ModelRouter(main, light)
            assertSame(main, r.pick(trouble))
            assertSame(main, r.pick(clean(4)))
            assertSame(light, r.pick(clean(5)))
        }
        val r = ModelRouter(main, light)
        r.noteTrouble()
        assertSame(main, r.pick(clean(6)))
        assertSame(main, r.pick(clean(7)))
        assertSame(light, r.pick(clean(8)))
    }

    @Test fun disabledRouterAlwaysMain() {
        val r = ModelRouter(main, light)
        r.disable()
        assertSame(main, r.pick(clean(5)))
        org.junit.Assert.assertFalse(r.active)
    }

    @Test fun markRecoveryMakesNextStepRecovery() {
        val t = StepTrack()
        t.after(verb("phone_observe"), ok = true, guard = false, changed = null, recovery = false, app = "com.x")
        t.after(verb("phone_observe"), ok = true, guard = false, changed = null, recovery = false, app = "com.x")
        assertSame(light, ModelRouter(main, light).pick(t.context(3, hasImages = false)))
        t.markRecovery()
        assertSame(main, ModelRouter(main, light).pick(t.context(3, hasImages = false)))
    }

    @Test fun noToolCapableLightMeansMain() {
        val r = ModelRouter(main, NamedModel("plain", toolCalls = false))
        assertSame(main, r.pick(clean(2)))
        assertSame(main, ModelRouter(main, null).pick(clean(2)))
    }

    // root \u4e0b\u8dd1\u7684\u547d\u4ee4\u662f\u6a21\u578b\u5199\u7684,\u548c phone_system_command \u4e00\u6837\u53ea\u8ba9\u4e3b\u6a21\u578b\u7ed9
    @Test fun rootCommandIsMainOnly() {
        assertTrue(ModelRouter.mainOnly("root_run_command", com.orbit.assistant.core.tool.Verb.RootCommand))
        assertTrue(ModelRouter.mainOnly("phone_system_command", com.orbit.assistant.core.tool.Verb.PhoneCommand))
    }

    @Test fun sandboxToolsAreMainOnlyAndNotBatchable() {
        assertTrue(SANDBOX_TOOLS.all { ModelRouter.mainOnly(it, verb(it)) })
        assertTrue(SANDBOX_TOOLS.none { it in BATCHABLE })
    }
}

/** \u300c\u5728\u54ea\u300d\u5206\u624b\u673a App \u4e0e\u7f51\u7ad9:\u6362\u5230\u7f51\u9875\u3001\u6253\u5f00\u7f51\u5740\u90fd\u7b97\u6362\u4e86\u5730\u65b9\u3002 */
class PlaceTrackingTest {
    @Test fun placeOfSeparatesAppsAndSites() {
        fun o(s: String) = kotlinx.serialization.json.Json.parseToJsonElement(s) as kotlinx.serialization.json.JsonObject
        org.junit.Assert.assertEquals(Place.app("com.x"), placeOf(o("""{"currentApp":"com.x"}""")))
        org.junit.Assert.assertEquals(Place.site("a.com"), placeOf(o("""{"currentSite":"a.com"}""")))
        org.junit.Assert.assertEquals(Place.site("a.com"), placeOf(o("""{"ok":true,"screen":{"currentSite":"a.com"}}""")))
        org.junit.Assert.assertNull(placeOf(o("""{"ok":true}""")))
    }

    @Test fun navigatingIsASwitch() {
        val t = StepTrack()
        t.after(verb("phone_tap"), true, false, true, false, "\u7f51\u7ad9 a.com")
        t.after(verb("phone_tap"), true, false, true, false, "\u7f51\u7ad9 a.com")
        org.junit.Assert.assertTrue(t.context(3, false).sameAppAsLast)
        t.after(verb("web_navigate"), true, false, true, false, "\u7f51\u7ad9 a.com")
        org.junit.Assert.assertFalse(t.context(4, false).sameAppAsLast)
    }
}
