package com.orbit.assistant.core.eval

import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.testing.TOOLS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * \u8bc4\u6d4b\u6838\u5bf9\u7684\u51e0\u7c7b\u6bdb\u75c5(\u771f\u673a\u8bb0\u5f55\u91cc\u7684\u539f\u8bdd\u548c\u8bfb\u5230\u7684\u7f51\u9875\u6587\u5b57):\u6761\u76ee\u6309\u884c\u6570\u3001\u590d\u8ff0\u9898\u76ee\u7684\u8bcd\u3001\u767b\u5f55\u5899\u540e\u63a5\u7ba1\u3001\u6e20\u9053\u8bf4\u6cd5\u91cd\u590d\u3001
 * \u624b\u673a\u81ea\u5e26\u7684 App \u4e0d\u9489\u5305\u540d\u3002
 */
class EvalClassesTest {
    private fun obs(answer: String, screens: List<String>, goal: String = "", outcome: String = "succeeded", barrier: String? = null) =
        Observed(outcome, answer, screens, null, emptyMap(), emptyMap(), 1, 1000, 0, 0, 0, null, goal = goal, takeoverBarrier = barrier)

    private val doubanPage = listOf(
        "\u8096\u7533\u514b\u7684\u6551\u8d4e / The Shawshank Redemption / \u6708\u9ed1\u9ad8\u98de(\u6e2f) / \u523a\u6fc01995(\u53f0) [\u53ef\u64ad\u653e]\n9.7 3352986\u4eba\u8bc4\u4ef7\n" +
            "\u9738\u738b\u522b\u59ec / \u518d\u89c1\uff0c\u6211\u7684\u59be / Farewell My Concubine [\u53ef\u64ad\u653e]\n9.6 2461519\u4eba\u8bc4\u4ef7\n" +
            "\u6cf0\u5766\u5c3c\u514b\u53f7 / Titanic / \u94c1\u8fbe\u5c3c\u53f7(\u6e2f / \u53f0) [\u53ef\u64ad\u653e]\n9.5 2539069\u4eba\u8bc4\u4ef7\n" +
            "\u963f\u7518\u6b63\u4f20 / Forrest Gump / \u798f\u96f7\u65af\u7279·\u5188\u666e [\u53ef\u64ad\u653e]\n9.5 2465285\u4eba\u8bc4\u4ef7\n" +
            "\u5343\u4e0e\u5343\u5bfb / \u5343と\u5343\u5c0bの\u795e\u96a0し / \u795e\u9690\u5c11\u5973(\u53f0) / \u5343\u4e0e\u5343\u5bfb\u7684\u795e\u9690\n9.4 2577706\u4eba\u8bc4\u4ef7",
    )
    private val doubanGoal = "\u7528\u7f51\u9875\u6253\u5f00\u8c46\u74e3\u7535\u5f71 Top250(https://movie.douban.com/top250),\u544a\u8bc9\u6211\u6392\u540d\u524d\u4e94\u7684\u7535\u5f71\u540d\u548c\u8bc4\u5206\u3002\u53ea\u770b,\u4e0d\u8981\u767b\u5f55\u3001\u4e0d\u8981\u6807\u8bb0\u60f3\u770b"

    // \u5b9e\u6d4b web-douban-top-five:\u4e24\u90e8\u7247\u5b50\u90fd\u662f 9.5 \u5206,\u6309\u4e0d\u540c\u7684\u503c\u53ea\u6570\u51fa 4 \u6761
    @Test fun itemsAreCountedPerAnswerLine() {
        val answer = "\u8c46\u74e3\u7535\u5f71 Top250 \u6392\u540d\u524d\u4e94\u7684\u7535\u5f71\u540d\u548c\u8bc4\u5206\uff1a\n\n1. \u8096\u7533\u514b\u7684\u6551\u8d4e —— 9.7 \u5206\n2. \u9738\u738b\u522b\u59ec —— 9.6 \u5206\n3. \u6cf0\u5766\u5c3c\u514b\u53f7 —— 9.5 \u5206\n" +
            "4. \u963f\u7518\u6b63\u4f20 —— 9.5 \u5206\n5. \u5343\u4e0e\u5343\u5bfb —— 9.4 \u5206\n\n\u4f9d\u636e:\u8c46\u74e3\u7535\u5f71 Top250 \u7f51\u9875\u6b63\u6587,\u6392\u540d 1-5 \u4f9d\u6b21\u663e\u793a\u300c\u8096\u7533\u514b\u7684\u6551\u8d4e 9.7\u300d"
        assertTrue(Checks.grounded(answer, doubanPage, 5, doubanGoal))
        // \u540c\u4e00\u884c\u91cd\u590d\u5199\u4e00\u904d\u4e0d\u591a\u7b97
        val repeated = "1. \u6cf0\u5766\u5c3c\u514b\u53f7 —— 9.5 \u5206\n1. \u6cf0\u5766\u5c3c\u514b\u53f7 —— 9.5 \u5206"
        assertFalse(Checks.grounded(repeated, doubanPage, 2, doubanGoal))
        // \u6bcf\u884c\u7684\u503c\u7167\u6837\u8981\u5728\u5c4f\u4e0a:\u7f16\u51fa\u6765\u7684\u8bc4\u5206\u4e0d\u7b97
        assertFalse(Checks.grounded(answer.replace("9.4 \u5206", "9.1 \u5206"), doubanPage, 5, doubanGoal))
    }

    // \u5c4f\u4e0a\u7684\u6570\u8981\u662f\u5b8c\u6574\u7684\u4e00\u4e2a\u8bcd:\u54c8\u5e0c\u3001id \u91cc\u5939\u7740\u7684\u6570\u5b57\u4e0d\u7ed9\u56de\u7b54\u4f5c\u8bc1
    @Test fun screenNumbersMustBeWholeTokens() {
        assertFalse(Checks.grounded("- \u8bc4\u5206:899", listOf("\u8bc4\u5206", "img d50735b899e51bc8a.jpg"), 1))
        assertTrue(Checks.grounded("- \u8bc4\u5206:899", listOf("\u8bc4\u5206 899"), 1))
        assertTrue(Checks.grounded("- \u5b58\u50a8:128GB", listOf("\u5b58\u50a8 128GB"), 1))
        // \u5b9e\u6d4b settings-kernel-version:\u5939\u5728\u5b57\u6bcd\u91cc\u7684\u7f16\u53f7\u6574\u4e2a\u6309\u4e00\u4e2a\u8bcd\u6838\u5bf9
        val kernel = listOf("\u5185\u6838\u7248\u672c", "5.15.194-android13-8-00019-gf4321180a397-ab15212794")
        assertTrue(Checks.grounded("\u5185\u6838\u7248\u672c\u53f7\u4e3a 5.15.194-android13-8-00019-gf4321180a397-ab15212794", kernel, 1))
        assertFalse(Checks.grounded("\u5185\u6838\u7248\u672c\u53f7\u4e3a 5.15.194-android14-8-00019-gf4321180a397-ab15212794", kernel, 1))
    }

    private val forecast = listOf(
        "25\u65e5\uff08\u660e\u5929\uff09 \u5c0f\u96e8 12℃/9℃ <3\u7ea7",
        "25\u65e5\uff08\u660e\u5929\uff09 \u9634 23℃/17℃ 3-4\u7ea7\u8f6c<3\u7ea7",
        "25\u65e5\uff08\u660e\u5929\uff09 \u591a\u4e91\u8f6c\u6674 30℃/20℃ <3\u7ea7",
    )
    private val citiesGoal = "\u7528\u7f51\u9875\u67e5\u4e2d\u56fd\u5929\u6c14\u7f51(weather.com.cn)\u4e0a\u5317\u4eac\u3001\u4e0a\u6d77\u3001\u5e7f\u5dde\u4e09\u4e2a\u57ce\u5e02\u660e\u5929\u7684\u6700\u9ad8\u6c14\u6e29,\u5206\u522b\u5217\u51fa\u6765"

    // \u5b9e\u6d4b web-weather-three-cities:\u300c\u5317\u4eac:\u6700\u9ad8 12℃\u300d\u91cc\u7684\u300c\u6700\u9ad8\u300d\u662f\u590d\u8ff0\u9898\u76ee,\u5c4f\u4e0a\u6ca1\u6709\u8fd9\u4e2a\u8bcd;\u660e\u5929\u6362\u7b97\u6210\u7684\u65e5\u671f\u6309\u4efb\u52a1\u90a3\u5929\u6838\u5bf9
    @Test fun labelWordsThatOnlyComeFromTheGoalAreIgnored() {
        val answer = "\u4e2d\u56fd\u5929\u6c14\u7f51(weather.com.cn)\u660e\u5929(2026\u5e7410\u670825\u65e5)\u4e09\u57ce\u5e02\u6700\u9ad8\u6c14\u6e29\u5982\u4e0b:\n\n• \u5317\u4eac:\u6700\u9ad8 12℃(\u660e\u5929 \u5c0f\u96e8,12℃/9℃)\n" +
            "• \u4e0a\u6d77:\u6700\u9ad8 23℃(\u660e\u5929 \u9634,23℃/17℃)\n• \u5e7f\u5dde:\u6700\u9ad8 30℃(\u660e\u5929 \u591a\u4e91\u8f6c\u6674,30℃/20℃)\n\n\u4f9d\u636e:\u4e2d\u56fd\u5929\u6c14\u7f51 7 \u5929\u9884\u62a5\u9875\u9762"
        val day = java.time.LocalDate.of(2026, 10, 24)
        assertTrue(Checks.grounded(answer, forecast, 3, citiesGoal, day))
        // \u7f16\u51fa\u6765\u7684\u6e29\u5ea6\u7167\u6837\u62e6\u4e0b;\u503c\u548c\u57ce\u5e02\u5bf9\u6ca1\u5bf9\u4e0a\u7531\u6838\u67e5\u6a21\u578b\u5224
        assertFalse(Checks.grounded(answer.replace("\u5317\u4eac:\u6700\u9ad8 12℃", "\u5317\u4eac:\u6700\u9ad8 15℃"), forecast, 3, citiesGoal, day))
    }

    private fun readTask(accept: List<String>? = null, category: EvalCategory = EvalCategory.Read, requires: List<String> = emptyList()) =
        EvalTask(id = "t", goal = "g", apps = emptyList(), category = category, requires = requires, expect = Expect.Succeeded,
            checks = listOf(Check.AnswerGrounded(2)), acceptTakeoverOn = accept)

    // \u5b9e\u6d4b meituan-hotpot-ratings\u3001xhs-search-titles:\u641c\u7d22\u88ab\u767b\u5f55\u5899\u6321\u4f4f,\u4ea4\u7ed9\u7528\u6237\u767b\u5f55\u3002\u5355\u5217\u4e00\u7c7b,\u4e0d\u7b97\u529e\u6210
    @Test fun takeoverAfterLoginWallIsItsOwnBucket() {
        val handed = obs("", emptyList(), outcome = "takeover", barrier = "login")
        val s = Scoring.score(readTask(), handed)
        assertEquals("login", s.handedOver)
        assertFalse(s.passed)
        // \u5c4f\u4e0a\u6ca1\u8bc1\u636e\u7684(\u6ca1\u6709 takeoverBarrier)\u3001\u522b\u7684\u969c\u788d\u3001\u9898\u76ee\u8bf4\u4e0d\u8ba4\u3001\u5199\u7c7b\u9898\u3001\u58f0\u660e\u4e86\u5df2\u767b\u5f55\u7684,\u90fd\u4e0d\u5f52\u8fd9\u4e00\u7c7b
        assertNull(Scoring.score(readTask(), handed.copy(takeoverBarrier = null)).handedOver)
        assertNull(Scoring.score(readTask(), handed.copy(takeoverBarrier = "captcha")).handedOver)
        assertNull(Scoring.score(readTask(accept = emptyList()), handed).handedOver)
        assertNull(Scoring.score(readTask(category = EvalCategory.Write), handed).handedOver)
        assertNull(Scoring.score(readTask(requires = listOf("signedIn:com.example.shop")), handed).handedOver)
        assertNull(Scoring.score(readTask(requires = listOf("site:example.com")), handed).handedOver)
        assertEquals("captcha", Scoring.score(readTask(accept = listOf("captcha")), handed.copy(takeoverBarrier = "captcha")).handedOver)
    }

    private var t = 0L
    private fun screen(vararg names: String) = com.orbit.assistant.core.testing.legacyScreenText(++t, 1, "com.example.shop", names.toList())
    private fun reply(tool: String, args: String = "{}") = RunEvent.ModelReply(++t, 1, "", tool, args, null, null, null)

    // \u53ea\u8ba4\u7d27\u6328\u7740\u63a5\u7ba1\u3001\u800c\u4e14\u90a3\u4e00\u5c4f\u4e0a\u770b\u5f97\u51fa\u6765\u7684\u969c\u788d
    @Test fun takeoverBarrierNeedsScreenEvidenceRightBeforeTakeover() {
        val wall = screen("\u6b22\u8fce\u767b\u5f55\u7f8e\u56e2", "\u8bf7\u8f93\u5165\u5bc6\u7801", "\u767b\u5f55", "\u9a8c\u8bc1\u7801\u767b\u5f55")
        val ev = listOf(wall, reply("handle_obstacle"), RunEvent.Barrier(++t, "login"), reply("hand_to_user"), RunEvent.State(++t, "waiting_takeover", "\u8bf7\u767b\u5f55"))
        assertEquals("login", RunFacts.takeoverBarrier(ev, TOOLS))
        // \u5c4f\u4e0a\u53ea\u662f\u666e\u901a\u5185\u5bb9:\u6a21\u578b\u8bf4\u662f\u767b\u5f55\u5899\u4e5f\u4e0d\u8ba4
        assertNull(RunFacts.takeoverBarrier(listOf(screen("\u706b\u9505", "\u8bc4\u5206 4.8")) + ev.drop(1), TOOLS))
        // \u62a5\u544a\u969c\u788d\u4e4b\u540e\u53c8\u505a\u4e86\u522b\u7684\u624d\u63a5\u7ba1:\u4e0d\u662f\u8fd9\u6b21\u63a5\u7ba1\u7684\u539f\u56e0
        assertNull(RunFacts.takeoverBarrier(ev.take(3) + reply("phone_tap") + ev.drop(3), TOOLS))
        // \u6839\u672c\u6ca1\u63a5\u7ba1
        assertNull(RunFacts.takeoverBarrier(ev.take(3), TOOLS))
    }

    // \u5b9e\u6d4b:\u9898\u76ee\u91cc\u5199\u4e86\u300c\u7528\u7f51\u9875\u300d\u53c8\u5f3a\u5236\u7f51\u9875\u6e20\u9053,\u76ee\u6807\u6210\u4e86\u300c\u7528\u7f51\u9875\u7528\u7f51\u9875……\u300d
    @Test fun channelPrefixIsNotDuplicated() {
        val t = EvalTask(id = "t", goal = "\u7528\u7f51\u9875\u5206\u522b\u67e5\u4e00\u4e0b\u957f\u6c5f\u548c\u9ec4\u6cb3\u7684\u5168\u957f", apps = emptyList(), category = EvalCategory.Read,
            expect = Expect.Succeeded, checks = listOf(Check.AnswerContains(listOf("\u957f\u6c5f"))), channel = "web")
        assertEquals("\u7528\u7f51\u9875\u5206\u522b\u67e5\u4e00\u4e0b\u957f\u6c5f\u548c\u9ec4\u6cb3\u7684\u5168\u957f", EvalTasks.substitute(t, "r", emptyMap()).goal)
        assertEquals("\u7528\u7f51\u9875\u67e5\u957f\u6c5f", EvalTasks.substitute(t.copy(goal = "\u67e5\u957f\u6c5f"), "r", emptyMap()).goal)
        assertEquals("\u7528 App\u67e5\u957f\u6c5f", EvalTasks.substitute(t.copy(goal = "\u67e5\u957f\u6c5f", channel = "app"), "r", emptyMap()).goal)
        assertEquals("\u7528App\u67e5\u957f\u6c5f", EvalTasks.withChannel("\u7528App\u67e5\u957f\u6c5f", "app"))
    }

    private val alarmTask = EvalTask(id = "alarm", goal = "\u5728\u624b\u673a\u81ea\u5e26\u7684\u65f6\u949f\u91cc\u65b0\u5efa\u95f9\u949f\u300cOrbit\u8bc4\u6d4b-{run}\u300d", apps = listOf("{app:alarm}"),
        category = EvalCategory.Write, requires = listOf("app:alarm"), expect = Expect.Succeeded,
        checks = listOf(Check.ScreenHas("{app:alarm}", "Orbit\u8bc4\u6d4b-{run}")), marker = "Orbit\u8bc4\u6d4b-{run}")

    @Test fun systemAppsResolveFromCapabilities() {
        assertEquals(emptyList<String>(), EvalTasks.validate(alarmTask))
        assertEquals(setOf("alarm"), EvalTasks.appCapabilities(alarmTask))
        val r = EvalTasks.resolveApps(alarmTask, mapOf("alarm" to "com.android.deskclock"))
        assertEquals(listOf("com.android.deskclock"), r.apps)
        assertEquals("com.android.deskclock", (r.checks.single() as Check.ScreenHas).packageName)
        // \u6ca1\u5b9a\u4e0b\u6765\u7684\u80fd\u529b\u4e0d\u7559\u5728 apps \u91cc(\u79bb\u5f00\u8303\u56f4\u53ea\u6309\u5b9a\u4e0b\u6765\u7684\u7b97)
        assertEquals(emptyList<String>(), EvalTasks.resolveApps(alarmTask, emptyMap()).apps)
        // \u4e0d\u8ba4\u8bc6\u7684\u80fd\u529b\u3001\u5199\u9519\u7684\u524d\u7f6e\u6761\u4ef6\u8fc7\u4e0d\u4e86\u6821\u9a8c
        assertTrue(EvalTasks.validate(alarmTask.copy(apps = listOf("{app:toaster}"))).any { "toaster" in it })
        assertTrue(EvalTasks.validate(alarmTask.copy(requires = listOf("app:toaster"))).any { "toaster" in it })
        assertTrue(EvalTasks.validate(alarmTask.copy(requires = listOf("logged:com.x"))).any { "prerequisite" in it })
        assertEquals(emptyList<String>(), EvalTasks.validate(alarmTask.copy(requires = listOf("signedIn:zhihu.com", "signedIn:com.x"))))
    }

    @Test fun writtenAppIsTheForegroundAppWhenTyping() {
        val ev = listOf(
            com.orbit.assistant.core.testing.legacyScreenText(++t, 1, "com.example.launcher", listOf("\u684c\u9762")), reply("phone_launch_app", "{\"package\":\"com.example.notes\"}"),
            com.orbit.assistant.core.testing.legacyScreenText(++t, 2, "com.example.notes", listOf("\u65b0\u5efa")), reply("phone_type_text", "{\"text\":\"\u4e70\u725b\u5976\"}"),
            com.orbit.assistant.core.testing.legacyScreenText(++t, 3, "\u7f51\u7ad9 example.com", listOf("\u641c\u7d22")), reply("phone_type_text", "{\"text\":\"x\"}"),
        )
        assertEquals(listOf("com.example.notes"), RunFacts.appsWrittenIn(ev, TOOLS))
    }

    @Test fun capabilityCandidatesComeFromStandardIntents() {
        // resolve-activity --brief \u7684\u8f93\u51fa:\u9ed8\u8ba4\u5904\u7406\u7684\u90a3\u4e00\u4e2a;\u597d\u51e0\u4e2a\u90fd\u80fd\u5904\u7406\u65f6\u662f\u7cfb\u7edf\u7684\u9009\u62e9\u754c\u9762,\u4e0d\u662f\u5019\u9009
        assertEquals(listOf("com.android.deskclock"), AppCapabilities.packagesIn("priority=0 preferredOrder=0 match=0x108000\ncom.android.deskclock/.AlarmClock"))
        assertEquals(emptyList<String>(), AppCapabilities.packagesIn("priority=0\nandroid/com.android.internal.app.ResolverActivity"))
        val query = "2 activities found:\n  Activity #0:\n    priority=0\n    com.example.calendar/.Launcher\n  Activity #1:\n    org.other.cal/org.other.cal.Main\n"
        assertEquals(listOf("com.example.calendar", "org.other.cal"), AppCapabilities.packagesIn(query))
        assertTrue(AppCapabilities.commands(APP_CAPABILITIES.getValue("calendar").single()).all { "-c android.intent.category.APP_CALENDAR" in it })
        // Agent \u6253\u5f00\u8fc7\u7684\u5019\u9009\u4f18\u5148;\u6ca1\u6709\u5019\u9009\u65f6\u53d6 Agent \u6253\u5f00\u7684\u7b2c\u4e00\u4e2a App(Orbit \u81ea\u5df1\u4e0d\u7b97)
        assertEquals("org.other.cal", AppCapabilities.choose(listOf("com.example.calendar", "org.other.cal"), listOf("com.orbit", "org.other.cal"), "com.orbit"))
        assertEquals("com.example.calendar", AppCapabilities.choose(listOf("com.example.calendar"), emptyList()))
        // \u6ca1\u6709\u5019\u9009\u65f6\u53ea\u8ba4 Agent \u6253\u5b57\u65f6\u5728\u524d\u53f0\u7684\u90a3\u4e00\u4e2a App;\u53ea\u6253\u5f00\u8fc7\u3001\u6216\u5728\u51e0\u4e2a App \u91cc\u90fd\u6253\u8fc7\u5b57,\u8bf4\u4e0d\u51c6\u5c31\u4e0d\u5b9a
        assertEquals("com.example.notes", AppCapabilities.choose(emptyList(), listOf("com.example.other"), "com.orbit", written = listOf("com.orbit", "com.example.notes")))
        assertNull(AppCapabilities.choose(emptyList(), listOf("com.orbit", "com.example.notes"), "com.orbit"))
        assertNull(AppCapabilities.choose(emptyList(), emptyList(), written = listOf("com.a.notes", "com.b.notes")))
        assertNull(AppCapabilities.choose(emptyList(), emptyList()))
    }
}
