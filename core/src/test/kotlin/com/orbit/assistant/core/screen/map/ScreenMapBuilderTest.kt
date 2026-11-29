package com.orbit.assistant.core.screen.map

import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.learn.replay.Anchors
import com.orbit.assistant.core.learn.replay.Selector
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenMapBuilderTest {
    private fun nav(step: Int, tool: String, target: Selector?, before: Anchors, after: Anchors, effective: Boolean = true) =
        RunEvent.ActionTarget(atMs = step.toLong(), step = step, tool = tool, argsJson = "{}", target = target,
            before = before, after = after, effective = effective)

    @Test fun buildNavigatesBetweenTwoScreensDeterministically() {
        val app = "com.example.app"
        val a = Anchors(app, listOf("\u4e3b\u9875", "\u8bbe\u7f6e"))
        val b = Anchors(app, listOf("\u5173\u4e8e\u672c\u673a"))
        val events = listOf(
            nav(1, "phone_tap", Selector("button", "\u8bbe\u7f6e", null, listOf(1, 2, 3, 4), 0), a, b),
            nav(2, "phone_back", null, b, a),
        )
        val builder = ScreenMapBuilder()
        val g1 = builder.apply("run1", events)
        val g2 = builder.apply("run1", events)

        // \u4e00\u5f20\u56fe\u3001\u4e24\u5c4f
        assertEquals(setOf(app), g1.keys)
        val graph = g1.getValue(app)
        assertEquals(2, graph.nodes.size)

        val screenA = graph.nodes.values.first { it.anchors.containsKey("\u4e3b\u9875") }
        val screenB = graph.nodes.values.first { it.anchors.containsKey("\u5173\u4e8e\u672c\u673a") }

        // \u5c4f id \u786e\u5b9a\uff1a\u4e0d\u540c\u7ed3\u6784\u4e0d\u540c id
        assertTrue(screenA.id != screenB.id)
        assertEquals(2, screenA.visits)
        assertEquals(2, screenB.visits)
        assertEquals("confirmed", screenA.status)
        assertEquals("confirmed", screenB.status)

        // \u8f6c\u79fb\u8fb9\uff1aA \u70b9\u300c\u8bbe\u7f6e\u300d→ B\uff08NAVIGATED\uff09\uff1bB \u8fd4\u56de → A
        val aTrans = screenA.transitions.values.single()
        assertEquals("phone_tap", aTrans.action)
        assertEquals("\u8bbe\u7f6e", aTrans.target)
        assertEquals(TransitionEffect.NAVIGATED, aTrans.effect)
        assertEquals(screenB.id, aTrans.to)
        assertEquals(1, aTrans.count)

        val bTrans = screenB.transitions.values.single()
        assertEquals("phone_back", bTrans.action)
        assertEquals(null, bTrans.target)
        assertEquals(TransitionEffect.NAVIGATED, bTrans.effect)
        assertEquals(screenA.id, bTrans.to)

        // \u786e\u5b9a\u6027\uff1a\u540c\u6279 events \u8dd1\u4e24\u904d\uff0c\u5e8f\u5217\u5316\u540e\u9010\u5b57\u8282\u76f8\u540c
        val enc = Json { prettyPrint = false }
        val s1 = enc.encodeToString(g1.mapValues { it.value.nodes })
        val s2 = enc.encodeToString(g2.mapValues { it.value.nodes })
        assertEquals(s1, s2)
    }

    @Test fun classifiesLeftAppAndStateChangeEffects() {
        val app = "com.example.app"
        val other = "com.other.app"
        val home = Anchors(app, listOf("\u4e3b\u9875"))
        val detail = Anchors(app, listOf("\u8be6\u60c5"))
        val foreign = Anchors(other, listOf("\u4ed6App"))

        val events = listOf(
            nav(1, "phone_tap", Selector("button", "\u8be6\u60c5", null, listOf(0, 0, 1, 1), 0), home, detail, effective = true),
            nav(2, "phone_tap", Selector("button", "\u5206\u4eab", null, listOf(0, 0, 1, 1), 0), detail, foreign, effective = true),
        )
        val graphs = ScreenMapBuilder().apply("run2", events)
        val graph = graphs.getValue(app)
        val homeNode = graph.nodes.values.first { it.anchors.containsKey("\u4e3b\u9875") }
        val detailNode = graph.nodes.values.first { it.anchors.containsKey("\u8be6\u60c5") }

        // \u6362\u5c4f\u5bfc\u822a
        assertEquals(TransitionEffect.NAVIGATED, homeNode.transitions.values.single().effect)
        assertEquals(detailNode.id, homeNode.transitions.values.single().to)
        // \u8df3\u5230\u522b\u7684 App → LEFT_APP\uff0cto \u4e3a\u7a7a
        assertEquals(TransitionEffect.LEFT_APP, detailNode.transitions.values.single().effect)
        assertEquals(null, detailNode.transitions.values.single().to)
        // \u522b\u7684 App \u5355\u72ec\u4e00\u5f20\u56fe
        assertNotNull(graphs[other])
    }

    @Test fun stateChangeSameScreenAddsStateChangedEdge() {
        val app = "com.example.app"
        val home = Anchors(app, listOf("\u4e3b\u9875", "\u5f00\u5173"))
        val events = listOf(
            nav(1, "phone_tap", Selector("switch", "\u5f00\u5173", null, listOf(0, 0, 1, 1), 0), home, home, effective = true),
        )
        val graphs = ScreenMapBuilder().apply("run3", events)
        val node = graphs.getValue(app).nodes.values.single()
        assertEquals(1, node.transitions.size)
        val t = node.transitions.values.single()
        assertEquals(TransitionEffect.STATE_CHANGED, t.effect)
        assertEquals(node.id, t.to)
    }
}
