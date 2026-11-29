package com.orbit.assistant.core.cap.web

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Random
import java.util.concurrent.TimeUnit

class SelectorPolicyTest {
    companion object {
        /**
         * \u90fd\u662f\u6309 value \u5c5e\u6027\u9009\u5143\u7d20\u7684\u5199\u6cd5(\u5728\u6d4f\u89c8\u5668\u91cc\u5bf9\u7740 value \u4e0d\u540c\u7684\u4e24\u4e2a\u8f93\u5165\u6846,\u547d\u4e2d\u7684\u4e0d\u4e00\u6837)\u3002
         * ReadScriptEnforcementTest \u62ff\u540c\u4e00\u6279\u53bb\u8dd1\u9875\u9762\u91cc\u7684 JS \u7248,\u4e24\u8fb9\u8981\u4e00\u6837\u3002
         */
        val BY_VALUE = listOf(
            """input[value^="h"]""",
            """input[ VALUE ]""",
            """input[v\61 lue^="h"]""",
            """input[\76 alue]""",
            """input[v\000061lue^="h"]""",
            """input[\v\61 l\u\65 ^="h"]""",
            """input[*|value^="h"]""",
            """input[|value]""",
            """input[/* x */value^="h"]""",
            """input[value/* x */^="h"]""",
            """input[value^='h' i]""",
            """form:has(input[value^="h"])""",
            """input:is([value^="h"])""",
            // \u5f15\u53f7\u91cc\u7684\u6ce8\u91ca\u8bb0\u53f7\u4e0d\u7b97\u6570:\u53ea\u6309\u5b57\u9762\u53bb\u6ce8\u91ca\u7684\u8bdd,\u4e2d\u95f4\u90a3\u6bb5 [value \u5c31\u88ab\u5f53\u6210\u6ce8\u91ca\u5403\u6389\u4e86
            """input:not([data-x="/*"])[value^="h"]:not([data-y="*/"])""",
            // \u5f15\u53f7\u91cc\u8f6c\u4e49\u540e\u9762\u7684\u6362\u884c\u7b97\u5728\u8f6c\u4e49\u91cc,\u7eed\u884c\u7684\u53cd\u659c\u6760\u52a0\u6362\u884c\u4e5f\u4e0d\u7ed3\u675f\u8fd9\u6bb5\u5b57
            "input:not([data-x=\"\\41\n\"])[value^=\"h\"]",
            "input:not([data-x=\"\\41\r\n\"])[value^=\"h\"]",
            "input:not([data-x=\"a\\\nb\"])[value^=\"h\"]",
            // \u6ca1\u5199\u5b8c\u7684\u5f15\u53f7\u548c\u65b9\u62ec\u53f7,\u6d4f\u89c8\u5668\u8bfb\u5230\u7ed3\u5c3e\u81ea\u5df1\u8865\u4e0a
            """input[value^="h""",
            // \u4e0d\u5e26\u5f15\u53f7\u7684 url( \u5230 ) \u4e3a\u6b62\u662f\u4e00\u4e2a\u8bb0\u53f7,\u91cc\u9762\u7684\u6ce8\u91ca\u8bb0\u53f7\u3001\u5f15\u53f7\u4e0d\u7b97\u6570;:is() \u4e22\u6389\u8fd9\u4e00\u9879,\u540e\u9762\u7684\u7167\u6837\u751f\u6548
            """input:is(url(/*),[value^="h"])""",
            """input:is(url(x"),[value^="h"])""",
            """input:where(u\72 l(/*),[value^="h"])""",
            """input:is(URL( /*),[value^="h"])""",
        )

        /** \u4e0d\u6309 value \u5c5e\u6027\u9009\u7684,\u7167\u5e38\u653e\u884c\u3002 */
        val NOT_BY_VALUE = listOf(
            "li.item",
            """input[name="q"]""",
            "input[data-value]",
            "input[value-x]",
            "input[valuex]",
            ".value",
            "#value",
            """input[type="value"]""",
            """[title="[value"]""",
            """[title='[value^=h]']""",
            """[data-x|="value"]""",
            "input:not([type=hidden])",
            """[d\61 ta-id]""",
            """[title="/*"], [data-x="*/"]""",
            """a[data-url="x"]""",
            "a.url",
            // \u5f15\u53f7\u91cc\u7684 url( \u4e0d\u7b97:url( \u8981\u5728\u8fd8\u539f\u4e4b\u540e\u627e
            """[style*="url("]""",
        )
    }

    @Test fun valueSelectorsAreCaught() {
        for (s in BY_VALUE) assertTrue(s, SelectorPolicy.selectsByValue(s))
    }

    @Test fun otherSelectorsPass() {
        for (s in NOT_BY_VALUE) assertFalse(s, SelectorPolicy.selectsByValue(s))
    }

    @Test fun readsLikeCss() {
        assertEquals("[value]", SelectorPolicy.plain("""[v\61 lue]"""))
        assertEquals("[value]", SelectorPolicy.plain("""[v\000061lue]"""))
        assertEquals("[value]", SelectorPolicy.plain("""[\v\61 l\u\65 ]"""))
        assertEquals("a b", SelectorPolicy.plain("a/* [value] */b"))
        assertEquals("a ", SelectorPolicy.plain("a/* not closed"))
        assertEquals("""[title=""][x=""]""", SelectorPolicy.plain("""[title="[value\"/*"][x='\27']"""))
        // \u6362\u884c\u4e00\u5f8b\u6309 \n \u7b97;\u6ca1\u8f6c\u4e49\u7684\u6362\u884c\u8ba9\u5f15\u53f7\u91cc\u7684\u5b57\u5230\u6b64\u4e3a\u6b62
        assertEquals("[a=\"\"\n[value]", SelectorPolicy.plain("[a=\"x\r\n[value]"))
        // 0\u3001\u4ee3\u7406\u533a\u3001\u8d85\u51fa\u8303\u56f4\u7684\u7801\u70b9\u6362\u6210\u66ff\u6362\u5b57\u7b26;\u672b\u5c3e\u5355\u72ec\u7684\u53cd\u659c\u6760\u4e5f\u662f
        assertEquals("\uFFFD\uFFFD\uFFFD\uFFFD", SelectorPolicy.plain("""\0 \D800 \110000 \"""))
    }

    /** \u9875\u9762\u91cc\u7684 JS \u7248\u548c Kotlin \u7248\u5224\u65ad\u4e00\u6837:\u4e0a\u9762\u4e24\u7ec4,\u52a0\u4e00\u6279\u5728\u5c5e\u6027\u540d\u524d\u540e\u968f\u673a\u62fc\u4e0a\u5bb9\u6613\u51fa\u9519\u7684\u7247\u6bb5\u7684\u3002\u673a\u5668\u4e0a\u6ca1\u6709 Node \u65f6\u8df3\u8fc7\u3002 */
    @Test fun jsVersionAgrees() {
        val node = ReadScriptEnforcementTest.node()
        assumeTrue("no node on this machine", node != null)
        val names = listOf("value", "VaLuE", "v\\61 lue", "\\76 alue", "v\\000061lue", "*|value", "|value", " value", "valu", "valuex", "value-x", "data-value", "val/**/ue", "va\\\nlue")
        val parts = listOf(
            "[", "]", "v", "e", "\\61 ", "\\76", "\\", "\"", "'", "/*", "*/", "*|", "|", " ", "\t", "\n", "\r", "\r\n", "\u000C",
            "x", "=\"h\"", "^", "(", ")", ":is(", "\\\n", "\\41\n", "-", "0", "\u00E9", "url(", "URL(", "u\\72 l(",
        )
        val rnd = Random(7)
        fun noise(n: Int) = buildString { repeat(rnd.nextInt(n)) { append(parts[rnd.nextInt(parts.size)]) } }
        val random = List(3000) { noise(4) + (if (rnd.nextBoolean()) "[" else "") + noise(2) + names[rnd.nextInt(names.size)] + noise(4) }
        val all = BY_VALUE + NOT_BY_VALUE + random
        val dir = kotlin.io.path.createTempDirectory("selector-policy").toFile()
        val input = File(dir, "all.json").apply { writeText(JsonArray(all.map(::JsonPrimitive)).toString()) }
        val script = File(dir, "check.js").apply {
            writeText("'use strict';\n" + SelectorPolicy.JS + "\nconst all = JSON.parse(require('fs').readFileSync(process.argv[2], 'utf8'));\nprocess.stdout.write(JSON.stringify(all.map(selectsByValue)));\n")
        }
        val p = ProcessBuilder(node, script.path, input.path).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        assertTrue("node timed out", p.waitFor(60, TimeUnit.SECONDS))
        dir.deleteRecursively()
        val js = runCatching { Json.parseToJsonElement(out).jsonArray.map { it.jsonPrimitive.boolean } }.getOrElse { error("node output: $out") }
        assertEquals(all.size, js.size)
        for ((i, s) in all.withIndex()) assertEquals(s, SelectorPolicy.selectsByValue(s), js[i])
        // \u968f\u673a\u62fc\u7684\u91cc\u4e24\u79cd\u7ed3\u679c\u90fd\u8981\u6709\u4e0d\u5c11,\u4e0d\u7136\u6bd4\u7684\u53ea\u662f\u4e00\u8fb9
        val hits = random.count { SelectorPolicy.selectsByValue(it) }
        assertTrue("$hits of ${random.size}", hits > 300 && random.size - hits > 300)
    }
}
