package com.orbit.assistant.cap.web.cdp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.TimeUnit

/**
 * \u5728 node \u91cc\u7ed9\u8865\u4e01\u642d\u4e00\u4e2a\u6700\u5c0f\u7684\u624b\u673a\u6d4f\u89c8\u5668\u73af\u5883(test resources \u91cc\u7684 identity-harness.js)\u8dd1\u4e00\u904d\u3002
 * \u673a\u5668\u4e0a\u6ca1\u6709 node \u65f6\u8df3\u8fc7\u3002
 */
class IdentityScriptTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun node(): String? = listOf("node", "/opt/homebrew/bin/node", "/usr/local/bin/node", "/usr/bin/node").firstOrNull { n ->
        runCatching { ProcessBuilder(n, "--version").redirectErrorStream(true).start().let { it.waitFor(10, TimeUnit.SECONDS) && it.exitValue() == 0 } }.getOrDefault(false)
    }

    private fun run(): JsonObject {
        val node = node()
        assumeTrue("node not installed", node != null)
        val script = tmp.newFile("identity.js").apply { writeText(DesktopProfile.identityScript()) }
        val harness = tmp.newFile("harness.js").apply { writeText(IdentityScriptTest::class.java.getResource("/web/identity-harness.js")!!.readText()) }
        val p = ProcessBuilder(node, harness.path, script.path).redirectErrorStream(true).start()
        assertTrue(p.waitFor(30, TimeUnit.SECONDS))
        val out = p.inputStream.bufferedReader().readText()
        assertEquals(out, 0, p.exitValue())
        return Json.parseToJsonElement(out.trim().lines().last()) as JsonObject
    }

    private fun JsonObject.str(k: String) = getValue(k).jsonPrimitive.content

    @Test fun reportsTheDesktopIdentity() {
        val o = run()
        assertEquals(0, o.getValue("maxTouchPoints").jsonPrimitive.int)
        assertEquals(DesktopProfile.NAVIGATOR_PLATFORM, o.str("platform"))
        assertFalse(o.getValue("touchInWindow").jsonPrimitive.boolean)
        assertFalse(o.getValue("touchInElement").jsonPrimitive.boolean)
        assertEquals(listOf(1280, 800 + DesktopProfile.WINDOW_CHROME_PX), o.getValue("outer").jsonArray.map { it.jsonPrimitive.int })
        assertFalse(o.getValue("coarse").jsonPrimitive.boolean)
        assertTrue(o.getValue("fine").jsonPrimitive.boolean)
        assertTrue(o.getValue("hover").jsonPrimitive.boolean)
        assertTrue(o.str("createTouch").contains("is invalid"))
        assertEquals("object", o.str("chrome"))
    }

    @Test fun mediaListKeepsThePageQueryWithoutOwnProperties() {
        val o = run()
        assertEquals("(pointer: fine)", o.str("media"))
        assertEquals("(min-width: 100px)", o.str("otherQuery"))
        assertTrue(o.getValue("mediaOwnProps").jsonArray.isEmpty())
    }

    @Test fun patchedFunctionsBehaveLikeBuiltIns() {
        val o = run()
        // \u63a5\u6536\u8005\u4e0d\u5bf9\u65f6\u7167\u6837\u62a5 Illegal invocation;\u7f3a\u53c2\u6570\u65f6\u7167\u6837\u62a5\u5185\u6838\u7684\u9519
        for (k in listOf("getterIllegal", "outerIllegal", "mediaIllegal", "methodIllegal")) assertEquals(k, "Illegal invocation", o.str(k))
        assertEquals("1 argument required", o.str("methodNoArgs"))
        // length \u4e0e\u539f\u6765\u7684\u4e00\u6837
        assertEquals(listOf(1, 1, 0, 0), o.getValue("lengths").jsonArray.map { it.jsonPrimitive.int })
        assertEquals(
            listOf("function matchMedia() { [native code] }", "function get maxTouchPoints() { [native code] }", "function toString() { [native code] }"),
            o.getValue("sources").jsonArray.map { it.jsonPrimitive.content },
        )
        assertFalse(o.getValue("hasPrototype").jsonPrimitive.boolean)
    }

    @Test fun scriptCreatedFramesGetTheSameIdentityAndToStringHoldsAcrossFrames() {
        val o = run()
        assertEquals(0, o.getValue("childTouch").jsonPrimitive.int)
        assertEquals("function matchMedia() { [native code] }", o.str("crossSource"))
        assertEquals("function get platform() { [native code] }", o.str("crossSourceBack"))
        // \u518d\u8dd1\u4e00\u904d\u4e0d\u4f1a\u8865\u7b2c\u4e8c\u5c42
        assertTrue(o.getValue("matchMediaStillOnce").jsonPrimitive.boolean)
    }
}
