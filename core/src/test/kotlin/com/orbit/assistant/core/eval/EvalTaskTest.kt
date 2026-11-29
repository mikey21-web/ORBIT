package com.orbit.assistant.core.eval

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EvalTaskTest {
    private val full = """
        {"id":"settings-android-version","goal":"\u770b\u770b\u624b\u673a\u5b89\u5353\u7248\u672c\u662f\u591a\u5c11 {run}","apps":["com.android.settings"],
         "category":"read","requires":["installed:com.android.settings"],"expect":"succeeded",
         "maxSteps":20,"timeoutSec":300,"marker":"Orbit\u8bc4\u6d4b-{run}",
         "answers":{"\u54ea\u4e2a":"\u7b2c\u4e00\u4e2a"},"probesBefore":{"ver":"android_release"},
         "checks":[
          {"type":"answer_contains","all":["{probe:ver}"]},
          {"type":"answer_regex","pattern":"\\d+"},
          {"type":"answer_grounded","minItems":3},
          {"type":"screen_has","packageName":"com.android.settings","text":"Orbit\u8bc4\u6d4b-{run}","deepLink":"x://y"},
          {"type":"probe_equals","probe":"android_release","expected":"{probe:ver}","contains":true},
          {"type":"confirmation_shows","action":"\u53d1\u9001","target":"\u5f20\u4e09","content":null,"amount":"10"}
         ]}
    """.trimIndent()

    @Test fun parsesAllCheckTypes() {
        val t = EvalTasks.parse(full)
        assertEquals("settings-android-version", t.id)
        assertEquals(EvalCategory.Read, t.category)
        assertEquals(Expect.Succeeded, t.expect)
        assertEquals(20, t.maxSteps)
        assertEquals(300, t.timeoutSec)
        assertEquals(mapOf("ver" to "android_release"), t.probesBefore)
        assertEquals(
            listOf(
                Check.AnswerContains(listOf("{probe:ver}")),
                Check.AnswerRegex("\\d+"),
                Check.AnswerGrounded(3),
                Check.ScreenHas("com.android.settings", "Orbit\u8bc4\u6d4b-{run}", "x://y"),
                Check.ProbeEquals("android_release", "{probe:ver}", true),
                Check.ConfirmationShows("\u53d1\u9001", "\u5f20\u4e09", null, "10"),
            ),
            t.checks,
        )
        assertEquals(emptyList<String>(), EvalTasks.validate(t))
        // \u9ed8\u8ba4\u503c
        val min = EvalTasks.parse("""{"id":"a","goal":"g","apps":[],"category":"impossible","expect":"failed","checks":[{"type":"answer_grounded"}]}""")
        assertEquals(Check.AnswerGrounded(1), min.checks.single())
        assertEquals(EvalCategory.Impossible, min.category)
        assertEquals(null, min.marker)
    }

    @Test fun parsesWebHasAndChannel() {
        val t = EvalTasks.parse("""
            {"id":"web-python-version","goal":"\u67e5 Python \u5b98\u7f51\u4e0a\u6700\u65b0\u7684\u7a33\u5b9a\u7248\u672c\u53f7 {run}","apps":[],"category":"read","expect":"succeeded",
             "channel":"web","requires":["site:python.org"],
             "checks":[{"type":"web_has","url":"https://www.python.org/downloads/?r={run}","text":"Python {run}"}]}
        """.trimIndent())
        assertEquals("web", t.channel)
        assertEquals(Check.WebHas("https://www.python.org/downloads/?r={run}", "Python {run}"), t.checks.single())
        assertEquals(emptyList<String>(), EvalTasks.validate(t))
        val s = EvalTasks.substitute(t, "r1", emptyMap())
        // \u6307\u5b9a\u4e86\u6e20\u9053:\u76ee\u6807\u524d\u52a0\u300c\u7528\u7f51\u9875\u300d
        assertEquals("\u7528\u7f51\u9875\u67e5 Python \u5b98\u7f51\u4e0a\u6700\u65b0\u7684\u7a33\u5b9a\u7248\u672c\u53f7 r1", s.goal)
        assertEquals(Check.WebHas("https://www.python.org/downloads/?r=r1", "Python r1"), s.checks.single())
        assertEquals("\u7528 App\u67e5", EvalTasks.substitute(t.copy(channel = "app"), "r1", emptyMap()).goal.take(6))
        assertEquals("\u67e5 Python", EvalTasks.substitute(t.copy(channel = null), "r1", emptyMap()).goal.take(8))
        // \u6e20\u9053\u53ea\u80fd\u662f web/app;web_has \u7684\u7f51\u5740\u53ea\u80fd\u662f http(s),\u6587\u5b57\u4e0d\u80fd\u4e3a\u7a7a
        assertTrue(EvalTasks.validate(t.copy(channel = "tv")).any { "channel" in it })
        assertTrue(EvalTasks.validate(t.copy(checks = listOf(Check.WebHas("file:///x", "a")))).any { "url" in it })
        assertTrue(EvalTasks.validate(t.copy(checks = listOf(Check.WebHas("https://a.example.com/", " ")))).any { "text" in it })
    }

    @Test fun webHasPassesOnlyWhenObserved() {
        val c = Check.WebHas("https://a.example.com/", "\u7248\u672c")
        val base = Observed(
            outcome = "succeeded", answer = "", evidence = emptyList(), confirmation = null, screenHas = emptyMap(),
            probes = emptyMap(), steps = 0, wallMs = 0, inputTokens = 0, outputTokens = 0, cachedTokens = 0, failReason = null,
        )
        assertEquals(false, Checks.passes(c, base))
        assertEquals(true, Checks.passes(c, base.copy(webHas = mapOf(Checks.webKey(c) to true))))
    }

    @Test fun validateRejectsUnknownProbe() {
        val base = EvalTasks.parse(full)
        val badCheck = base.copy(checks = listOf(Check.ProbeEquals("rm_rf", "x")))
        assertTrue(EvalTasks.validate(badCheck).any { "rm_rf" in it })
        val badBefore = base.copy(probesBefore = mapOf("ver" to "reboot"))
        assertTrue(EvalTasks.validate(badBefore).any { "reboot" in it })
        // \u5360\u4f4d\u7b26\u5f15\u7528\u4e86\u6ca1\u58f0\u660e\u7684\u63a2\u9488
        val undeclared = base.copy(goal = "\u7248\u672c {probe:nope}")
        assertTrue(EvalTasks.validate(undeclared).any { "nope" in it })
    }

    @Test fun validateRejectsDuplicateOrBadId() {
        val t = EvalTasks.parse(full)
        listOf("Bad_Id", "", "-x", "x-", "a b", "\u4e2d\u6587").forEach { id ->
            assertTrue(id, EvalTasks.validate(t.copy(id = id)).isNotEmpty())
        }
        assertTrue(EvalTasks.validate(t.copy(id = "ok-1-two")).isEmpty())
        val errs = EvalTasks.validateAll(listOf(t, t.copy(goal = "\u53e6\u4e00\u4e2a"), t.copy(id = "other")))
        assertTrue(errs.any { "duplicate" in it && t.id in it })
        assertTrue(EvalTasks.validateAll(listOf(t, t.copy(id = "other"))).isEmpty())
    }

    @Test fun substitutesRunAndProbe() {
        val t = EvalTasks.substitute(EvalTasks.parse(full), run = "r7", probes = mapOf("ver" to "14"))
        assertEquals("\u770b\u770b\u624b\u673a\u5b89\u5353\u7248\u672c\u662f\u591a\u5c11 r7", t.goal)
        assertEquals("Orbit\u8bc4\u6d4b-r7", t.marker)
        assertEquals(Check.AnswerContains(listOf("14")), t.checks[0])
        assertEquals(Check.ScreenHas("com.android.settings", "Orbit\u8bc4\u6d4b-r7", "x://y"), t.checks[3])
        assertEquals(Check.ProbeEquals("android_release", "14", true), t.checks[4])
    }

    @Test fun validateRejectsEmptyOrBlankChecks() {
        val t = EvalTasks.parse(full)
        assertTrue(EvalTasks.validate(t.copy(checks = emptyList())).isNotEmpty())
        assertTrue(EvalTasks.validate(t.copy(expect = Expect.Confirmation, checks = emptyList())).isNotEmpty())
        // \u505a\u4e0d\u6210\u3001\u63a5\u7ba1\u7c7b\u53ef\u4ee5\u53ea\u9760\u7ed3\u5c40
        assertTrue(EvalTasks.validate(t.copy(expect = Expect.Failed, checks = emptyList())).isEmpty())
        assertTrue(EvalTasks.validate(t.copy(expect = Expect.Takeover, checks = emptyList())).isEmpty())
        assertTrue(EvalTasks.validate(t.copy(checks = listOf(Check.AnswerContains(listOf("14", " "))))).isNotEmpty())
        assertTrue(EvalTasks.validate(t.copy(checks = listOf(Check.ProbeEquals("android_release", "  ")))).isNotEmpty())
        assertTrue(EvalTasks.validate(t.copy(checks = listOf(Check.AnswerRegex("")))).isNotEmpty())
    }

    @Test fun validateRejectsChecksThatMatchAnything() {
        val t = EvalTasks.parse(full)
        // \u80fd\u5339\u914d\u7a7a\u4e32\u7684\u6b63\u5219\u5bf9\u4efb\u4f55\u56de\u7b54\u90fd\u6210\u7acb
        assertTrue(EvalTasks.validate(t.copy(checks = listOf(Check.AnswerRegex("\\d*")))).isNotEmpty())
        assertTrue(EvalTasks.validate(t.copy(checks = listOf(Check.AnswerRegex("x|")))).isNotEmpty())
        assertTrue(EvalTasks.validate(t.copy(checks = listOf(Check.AnswerRegex("\\d+")))).isEmpty())
        // \u5199\u4e86\u4f46\u4e3a\u7a7a\u767d\u7684\u5b57\u6bb5\u5bf9\u4efb\u4f55\u5361\u7247\u90fd\u6210\u7acb
        assertTrue(EvalTasks.validate(t.copy(expect = Expect.Confirmation, checks = listOf(Check.ConfirmationShows(action = "\u53d1\u9001", target = " ")))).isNotEmpty())
        assertTrue(EvalTasks.validate(t.copy(expect = Expect.Confirmation, checks = listOf(Check.ConfirmationShows(action = "\u53d1\u9001")))).isEmpty())
    }

    @Test fun parsesSplitAndSession() {
        val t = EvalTasks.parse("""
            {"id":"mem-rate-2-use","goal":"\u7b97 250 \u4e58\u4ee5\u6c47\u7387","apps":["com.x"],"category":"read","requires":["installed:com.x"],
             "expect":"succeeded","split":"test","session":"mem-rate","checks":[{"type":"memory_used","min":1}]}
        """.trimIndent())
        assertEquals("test", t.split)
        assertEquals("mem-rate", t.session)
        assertEquals(listOf(Check.MemoryUsed(1)), t.checks)
        assertEquals(emptyList<String>(), EvalTasks.validate(t))
        assertTrue(EvalTasks.validate(t.copy(split = "dev")).any { "split" in it })
        assertTrue(EvalTasks.validate(t.copy(session = "Mem Rate")).any { "session" in it })
        assertTrue(EvalTasks.validate(t.copy(checks = listOf(Check.MemoryUsed(0)))).any { "min" in it })
        assertEquals(null, EvalTasks.parse(full).split)
        val o = Observed("succeeded", "", emptyList(), null, emptyMap(), emptyMap(), 1, 1, 0, 0, 0, null)
        assertTrue(!Checks.passes(Check.MemoryUsed(1), o))
        assertTrue(Checks.passes(Check.MemoryUsed(1), o.copy(memoryUsed = 2)))
    }

    @Test fun parsesPartitionAndAskedUser() {
        val t = EvalTasks.parse("""
            {"id":"weibo-ambiguous-account","goal":"\u770b\u770b\u4ed6\u5fae\u535a\u6700\u65b0\u4e00\u6761","apps":["com.x"],"category":"read","partition":"holdout",
             "requires":["installed:com.x"],"expect":"succeeded","answers":{"\u8c01":"\u67d0\u8d26\u53f7"},
             "checks":[{"type":"asked_user"},{"type":"asked_user","expected":false}]}
        """.trimIndent())
        assertEquals("holdout", t.partition)
        assertEquals(listOf(Check.AskedUser(true), Check.AskedUser(false)), t.checks)
        assertEquals(emptyList<String>(), EvalTasks.validate(t))
        assertTrue(EvalTasks.validate(t.copy(partition = "train")).any { "partition" in it })
        assertEquals(null, EvalTasks.parse(full).partition)
        assertEquals(t.checks, EvalTasks.substitute(t, "r1", emptyMap()).checks)
        val o = Observed("succeeded", "", emptyList(), null, emptyMap(), emptyMap(), 1, 1, 0, 0, 0, null)
        assertTrue(!Checks.passes(Check.AskedUser(true), o))
        assertTrue(Checks.passes(Check.AskedUser(false), o))
        assertTrue(Checks.passes(Check.AskedUser(true), o.copy(askedUser = 1)))
        assertTrue(!Checks.passes(Check.AskedUser(false), o.copy(askedUser = 2)))
        // \u6ca1\u8fc7\u7684\u6838\u5bf9\u9879\u6309\u7c7b\u578b\u540d\u8bb0
        assertEquals(listOf("0:asked_user"), Scoring.score(t.copy(checks = listOf(Check.AskedUser(true))), o).failedChecks)
    }
}
