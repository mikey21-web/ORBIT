package com.orbit.assistant.core.learn.replay

import com.orbit.assistant.core.tool.ToolIndex
import com.orbit.assistant.core.tool.ToolInfo
import com.orbit.assistant.core.tool.Verb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteShareTest {
    private val tap = RouteStep("phone_tap", """{"ref":"@e1","snapshotId":"snap1"}""",
        Selector("button", "\u7b7e\u5230", "jd:id/sign", listOf(10, 20, 30, 40), 0, uniqueAtRecord = true),
        Anchors("com.jingdong", listOf("\u6211\u7684")), Anchors("com.jingdong", listOf("\u7b7e\u5230\u6210\u529f")))
    private val type = RouteStep("phone_type_text", """{"text":"{1}"}""",
        Selector("edittext", "", "jd:id/search", listOf(0, 0, 900, 60), 0),
        Anchors("com.jingdong", listOf("\u9996\u9875")), Anchors("com.jingdong", listOf("\u9996\u9875")))

    private fun route(vararg steps: RouteStep) = Route(
        id = "r1", template = "\u53bb\u4eac\u4e1c\u7b7e\u5230", slots = 0, packages = listOf("com.jingdong"),
        appVersions = mapOf("com.jingdong" to "12.0"), steps = steps.toList(), lastUsedMs = 0L,
    )

    private val tools = ToolIndex(listOf(
        info("phone_tap", Verb.Tap, routable = true),
        info("phone_type_text", Verb.TypeText, routable = true),
        info("phone_run", Verb.PhoneRun, routable = false),
    ))

    private fun info(name: String, verb: Verb, routable: Boolean) = object : ToolInfo {
        override val name = name
        override val verb = verb
        override val capability = "phone"
        override val batchable = false
        override val routable = routable
        override val label = null
    }

    /** \u6307\u7eb9\u8ba4\u300c\u540c\u4e00\u6761\u8def\u300d\u7684\u53e3\u5f84\u4e0e [samePath] \u4e00\u81f4:\u951a\u70b9\u4e0d\u7b97,\u5de5\u5177/\u53c2\u6570/\u76ee\u6807\u7b97\u3002 */
    @Test fun fingerprintIgnoresAnchorsAndAgreesWithSamePath() {
        val a = route(tap)
        val otherAnchors = a.copy(steps = listOf(
            tap.copy(before = Anchors("com.jingdong", listOf("\u9996\u9875")), after = Anchors("com.jingdong", listOf("\u5df2\u7b7e")))))
        assertEquals(RouteFingerprint.of(a), RouteFingerprint.of(otherAnchors))
        assertTrue(samePath(a, otherAnchors))
        // \u6a21\u677f\u3001\u53c2\u6570\u3001\u76ee\u6807\u3001App \u6709\u4e00\u4e2a\u4e0d\u540c\u5c31\u4e0d\u540c
        assertNotEquals(RouteFingerprint.of(a), RouteFingerprint.of(a.copy(template = "\u4eac\u4e1c\u7b7e\u5230")))
        assertNotEquals(RouteFingerprint.of(a), RouteFingerprint.of(a.copy(steps = listOf(tap.copy(argsJson = "{}")))))
        assertNotEquals(RouteFingerprint.of(a), RouteFingerprint.of(a.copy(steps = listOf(
            tap.copy(target = tap.target!!.copy(ordinal = 1))))))
        assertNotEquals(RouteFingerprint.of(a), RouteFingerprint.of(a.copy(packages = listOf("com.jd"))))
        // \u5305\u540d\u987a\u5e8f\u4e0d\u5f71\u54cd\u6307\u7eb9
        assertEquals(RouteFingerprint.of(a.copy(packages = listOf("a", "b"))), RouteFingerprint.of(a.copy(packages = listOf("b", "a"))))
    }

    @Test fun roundtripKeepsContentAndPassesLint() {
        val share = RouteShare.of(route(tap, type), "\u4eac\u4e1c\u7b7e\u5230", "\u6253\u5f00\u4eac\u4e1c,\u70b9\u7b7e\u5230")
        val back = RouteShare.decode(share.encode())
        assertEquals(share, back)
        assertEquals(share.fingerprint, RouteFingerprint.of(back.route))
        assertEquals(emptyList<String>(), RouteShareLint.check(back, tools))
    }

    @Test fun lintRejectsUnknownNonRoutableAndTamperedContent() {
        val unknown = RouteShare.of(route(tap.copy(tool = "no_such_tool")), "x")
        assertEquals(listOf("step 1: unknown tool no_such_tool"), RouteShareLint.check(unknown, tools))
        val notRoutable = RouteShare.of(route(tap.copy(tool = "phone_run")), "x")
        assertEquals(listOf("step 1: phone_run is not a replayable action"), RouteShareLint.check(notRoutable, tools))
        // \u5185\u5bb9\u88ab\u6539\u8fc7\u800c\u6307\u7eb9\u6ca1\u8ddf\u7740\u7b97:\u62d2\u7edd
        val tampered = RouteShare.decode(RouteShare.of(route(tap), "x").encode().replace("\u7b7e\u5230", "\u5df2\u7b7e"))
        assertTrue(RouteShareLint.check(tampered, tools).any { it.startsWith("fingerprint") })
        // \u505c\u7528\u7684\u3001\u6a21\u677f\u7a7a\u7684\u3001\u53c2\u6570\u4e0d\u662f JSON \u5bf9\u8c61\u7684
        val disabled = RouteShare.of(route(tap).copy(disabled = true), "x")
        assertTrue(RouteShareLint.check(disabled, tools).any { it.contains("disabled") })
        val blank = RouteShare.of(route(tap).copy(template = " "), "x")
        assertTrue(RouteShareLint.check(blank, tools).any { it.contains("template") })
        val badArgs = RouteShare.of(route(tap.copy(argsJson = "not json")), "x")
        assertTrue(RouteShareLint.check(badArgs, tools).any { it.contains("not a JSON object") })
    }

    /** \u8def\u7ebf\u5b9e\u9645\u78b0\u5230\u7684 App \u4ece\u951a\u70b9\u91cc\u53d6;\u5ba1\u6838\u636e\u6b64\u6838\u5bf9\u300c\u6b65\u9aa4\u6ca1\u8d70\u5230\u58f0\u660e\u7684 App \u4e4b\u5916\u300d\u3002 */
    @Test fun touchedPackagesComesFromAnchors() {
        val share = RouteShare.of(route(tap, type), "\u4eac\u4e1c\u7b7e\u5230")
        assertEquals(setOf("com.jingdong"), RouteShareLint.touchedPackages(share))
        val extra = share.copy(route = share.route.copy(steps = listOf(
            tap, type.copy(before = Anchors("com.other", listOf("\u9996\u9875"))))))
        assertEquals(setOf("com.jingdong", "com.other"), RouteShareLint.touchedPackages(extra))
        // \u6700\u540e\u4e00\u6b65\u70b9\u5b8c\u8df3\u8fdb\u522b\u7684 App(\u6bd4\u5982\u70b9\u4e86\u5206\u4eab):\u8fd9\u4e00\u6b65\u4e4b\u524d\u5728\u539f App,\u4e4b\u540e\u5728\u522b\u7684 App,\u540e\u9762\u6ca1\u6709\u6b65\u9aa4\u4e86,\u522b\u7684 App \u4e5f\u7b97\u78b0\u5230
        val jumps = share.copy(route = share.route.copy(steps = listOf(
            type, tap.copy(target = tap.target!!.copy(name = "\u5206\u4eab"), after = Anchors("com.other", listOf("\u5206\u4eab\u5230"))))))
        assertEquals(setOf("com.jingdong", "com.other"), RouteShareLint.touchedPackages(jumps))
    }

    @Test fun lintRejectsOversizedShares() {
        val big = RouteShare.of(route(tap.copy(argsJson = """{"pad":"${"x".repeat(MAX_ROUTE_BYTES)}"}""")), "x")
        val problems = RouteShareLint.check(big, tools)
        assertTrue(problems.any { it.contains("exceeds") })
    }

    @Test fun unknownSchemaIsRejected() {
        val current = RouteShare.of(route(tap), "x")
        assertEquals(current, RouteShare.decode(current.encode()))
        try {
            RouteShare.decode(current.encode().replace("\"schema\":1", "\"schema\":99"))
            org.junit.Assert.fail("unknown schema must be rejected")
        } catch (e: IllegalArgumentException) {
            // \u8ba4\u4e0d\u51fa\u7684\u7248\u672c\u4e0d\u6536
        }
    }
}
