package com.orbit.assistant.cap.phone.a11y

import android.view.accessibility.AccessibilityEvent
import com.orbit.assistant.cap.phone.a11y.MainScreenSpill.InUse
import com.orbit.assistant.cap.phone.a11y.MainScreenSpill.PullBack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MainScreenSpillTest {
    private val since = 10_000L
    private val window = 6_000L
    private val launchers = setOf("com.home")
    private val home = launchers + "com.orbit.assistant"

    private fun arrival(
        task: Int = 7, pkg: String? = "com.chat", at: Long = since + 500, from: Int = MainScreenSpill.NEW,
        sameTask: Boolean = false, standard: Boolean = true, now: Int = MainScreenSpill.MAIN, user: Int = 0,
    ) = MainScreenSpill.Arrival(task, pkg, user, at, from, sameTask, standard, now)

    private fun decide(
        vararg a: MainScreenSpill.Arrival,
        topBefore: Int = 3,
        taps: List<MainScreenSpill.Tap> = emptyList(),
        userActiveBefore: Boolean = false,
    ) = MainScreenSpill.decide(a.toList(), since, window, topBefore, home, taps, launchers, userActiveBefore)

    @Test fun newTaskOnTheMainScreenRightAfterTheActionIsPulledBack() {
        assertEquals(listOf(PullBack(arrival())), decide(arrival()))
    }

    @Test fun backgroundTaskOnTheMainScreenBroughtToFrontIsPulledBackToo() {
        // \u7cfb\u7edf\u628a\u90a3\u4e2a App \u5df2\u6709\u7684\u540e\u53f0\u4efb\u52a1\u62c9\u5230\u524d\u53f0,\u4e0d\u65b0\u5efa\u4efb\u52a1
        val a = arrival(from = MainScreenSpill.MAIN)
        assertEquals(listOf(PullBack(a)), decide(a))
    }

    @Test fun outsideTheWindowIsNotThisAction() {
        assertTrue(decide(arrival(at = since - 1)).isEmpty())
        assertTrue(decide(arrival(at = since + window + 1)).isEmpty())
    }

    @Test fun launcherOrbitAndNonStandardPagesAreNotSpills() {
        assertTrue(decide(arrival(pkg = "com.home")).isEmpty())
        assertTrue(decide(arrival(pkg = "com.orbit.assistant")).isEmpty())
        assertTrue(decide(arrival(standard = false)).isEmpty())
        assertTrue(decide(arrival(pkg = null)).isEmpty())
    }

    @Test fun taskMovedFromAnotherDisplayIsATakeoverNotASpill() {
        // \u63a5\u7ba1(\u672c\u4efb\u52a1\u6216\u522b\u7684\u4efb\u52a1)\u662f\u628a\u4efb\u52a1\u4ece Orbit \u7684\u5c4f\u632a\u5230\u4e3b\u5c4f
        assertTrue(decide(arrival(from = 5)).isEmpty())
    }

    @Test fun taskNoLongerOnTheMainScreenIsLeftAlone() {
        assertTrue(decide(arrival(now = 5)).isEmpty())
        assertTrue(decide(arrival(now = -1)).isEmpty())
    }

    @Test fun userTappingTheMainScreenMeansTheUserOpenedIt() {
        val other = MainScreenSpill.Tap(since + 400, "com.other")
        assertTrue(decide(arrival(at = since + 900), taps = listOf(other)).isEmpty())
    }

    @Test fun userActivityJustBeforeTheActionIsConservative() {
        // \u52a8\u4f5c\u5f00\u59cb\u524d\u7528\u6237\u521a\u5728\u4e3b\u5c4f\u4e0a\u52a8\u8fc7\u624b(\u4e24\u6b21\u52a8\u4f5c\u4e4b\u95f4\u70b9\u7684,\u53ea\u6709\u8ba1\u6570\u3001\u6ca1\u6709\u5177\u4f53\u65f6\u523b):\u5f52\u5c5e\u8bf4\u4e0d\u6e05,\u4e0d\u62c9\u56de\u3001\u62a5\u6210\u7528\u6237\u5728\u7528
        val a = arrival(at = since + 900)
        assertEquals(listOf(InUse(a)), decide(a, userActiveBefore = true))
        // \u52a8\u4f5c\u4e4b\u524d\u6ca1\u52a8\u8fc7\u624b:\u7167\u5e38\u62c9\u56de
        assertEquals(listOf(PullBack(a)), decide(a, userActiveBefore = false))
    }

    @Test fun systemTouchWithoutASemanticClickKeepsTheUsersAppOnTheMainScreen() {
        // \u7cfb\u7edf\u82e5\u6295\u9012\u89e6\u6478\u4e8b\u4ef6\uff0c\u5b83\u662f\u63a7\u4ef6\u70b9\u51fb\u4e4b\u5916\u7684\u8865\u5145\u8bc1\u636e
        assertTrue(MainScreenSpill.isUserTap(AccessibilityEvent.TYPE_TOUCH_INTERACTION_START))
        assertFalse(MainScreenSpill.isUserTap(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED))
        val touch = MainScreenSpill.Tap(since + 400, null)
        assertTrue(decide(arrival(at = since + 900), taps = listOf(touch)).isEmpty())
    }

    @Test fun returningHomeBeforeOpeningAnAppKeepsTheUsersAppOnTheMainScreen() {
        val desktop = arrival(task = 2, pkg = "com.home", at = since + 200, from = MainScreenSpill.MAIN)
        val opened = arrival(at = since + 900)
        // \u684c\u9762\u548c\u901a\u77e5\u680f\u5165\u53e3\u4e0d\u53d1\u63a7\u4ef6\u70b9\u51fb\u65f6\uff0c\u5148\u6709\u56de\u684c\u9762\u7684\u4e3b\u5c4f\u5bfc\u822a\u4e5f\u8db3\u4ee5\u8bc1\u660e\u662f\u7528\u6237\u5165\u53e3
        assertTrue(decide(desktop, opened).isEmpty())
        // Orbit \u81ea\u5df1\u7684\u4e3b\u5c4f\u9875\u9762\u4e0d\u662f\u684c\u9762\uff0c\u4e0d\u80fd\u628a Agent \u7684\u771f\u5b9e\u5916\u6ea2\u5f53\u6210\u7528\u6237\u64cd\u4f5c
        val orbit = arrival(task = 2, pkg = "com.orbit.assistant", at = since + 200, from = MainScreenSpill.MAIN)
        assertEquals(listOf(PullBack(opened)), decide(orbit, opened))
    }

    @Test fun userTappingThePopupItselfLeavesItThere() {
        // \u5f39\u7a97\u5192\u51fa\u6765\u4e4b\u540e\u7528\u6237\u5c31\u70b9\u5728\u4e0a\u9762(\u5728\u5c4f\u5e55\u4e0a\u70b9\u786e\u8ba4):\u7528\u6237\u5728\u7528\u5b83,\u4e0d\u632a
        val a = arrival(at = since + 900)
        assertEquals(listOf(InUse(a)), decide(a, taps = listOf(MainScreenSpill.Tap(since + 1_500, "com.chat"))))
        // \u70b9\u7684\u662f\u522b\u7684 App \u7684\u7a97\u53e3:\u8bf4\u4e0d\u6e05,\u7167\u5e38\u632a\u56de
        assertEquals(1, decide(a, taps = listOf(MainScreenSpill.Tap(since + 1_500, "com.other"))).size)
    }

    @Test fun previousTopComingBackIsNotASpill() {
        // \u632a\u8d70\u5f00\u51fa\u6765\u7684\u90a3\u4e2a\u4e4b\u540e,\u539f\u6765\u6700\u4e0a\u9762\u7684\u53c8\u9732\u51fa\u6765
        assertTrue(decide(arrival(task = 3, from = MainScreenSpill.MAIN), topBefore = 3).isEmpty())
    }

    @Test fun newPageInTheAppTheUserIsUsingIsReportedNotMoved() {
        val a = arrival(task = 3, sameTask = true, from = MainScreenSpill.MAIN)
        assertEquals(listOf(InUse(a)), decide(a, topBefore = 3))
    }

    @Test fun systemQuestionIsLeftForTheUserAndNothingElseIs() {
        val leave = MainScreenSpill.Handling.LeaveForUser
        val move = MainScreenSpill.Handling.Move
        // \u7cfb\u7edf\u7684\u9009\u62e9\u5668,\u6216\u7cfb\u7edf\u5305\u7684\u7a97\u53e3\u91cc\u7684\u9009\u9879\u5bf9\u5f97\u4e0a\u88c5\u4e86\u4e24\u4efd\u7684 App:\u7559\u7ed9\u7528\u6237\u9009,\u4ece\u4e0d\u632a\u3001\u4ece\u4e0d\u91cd\u5f00
        assertEquals(leave, MainScreenSpill.handling(systemPackage = true, systemPicker = true, optionsMatch = false))
        assertEquals(leave, MainScreenSpill.handling(systemPackage = true, systemPicker = false, optionsMatch = true))
        // \u7cfb\u7edf\u8bbe\u7f6e\u4e00\u7c7b\u7684\u666e\u901a\u7cfb\u7edf\u9875\u9762\u3001\u666e\u901a App:\u632a\u56de
        assertEquals(move, MainScreenSpill.handling(systemPackage = true, systemPicker = false, optionsMatch = false))
        assertEquals(move, MainScreenSpill.handling(systemPackage = false, systemPicker = false, optionsMatch = true))
    }

    @Test fun appPickedByTheUserIsWhatCameUpAfterTheQuestionClosed() {
        val gone = since + 20_000
        val chooser = arrival(task = 8, pkg = "android", at = since + 300)
        val picked = arrival(task = 9, at = gone - 200)
        val pick = { list: List<MainScreenSpill.Arrival> -> MainScreenSpill.picked(list, 8, gone, 1_000, 3_000, 3, home) }
        assertEquals(picked, pick(listOf(chooser, picked)))
        // \u7528\u6237\u521a\u70b9\u8fc7\u9009\u9879\u4e5f\u7b97(\u90a3\u4e00\u4e0b\u5c31\u662f\u9009)
        assertEquals(picked, MainScreenSpill.picked(listOf(picked), 8, gone, 1_000, 3_000, 3, home))
        // \u5173\u6389\u9009\u62e9\u6846\u540e\u9732\u51fa\u6765\u7684\u539f\u6765\u90a3\u4e2a\u4e0d\u7b97:\u7528\u6237\u628a\u95ee\u9898\u5173\u4e86
        assertEquals(null, pick(listOf(chooser, arrival(task = 3, at = gone, from = MainScreenSpill.MAIN))))
        // \u9009\u62e9\u6846\u5173\u6389\u5f88\u4e45\u4e4b\u524d\u5192\u51fa\u6765\u7684\u4e0d\u662f\u9009\u51fa\u6765\u7684
        assertEquals(null, pick(listOf(arrival(task = 9, at = gone - 5_000))))
        // \u672c\u6765\u5c31\u5728\u4e3b\u5c4f\u540e\u53f0\u7684\u90a3\u4e2a App \u88ab\u62c9\u5230\u524d\u53f0:\u5c31\u662f\u9009\u4e2d\u7684\u90a3\u4efd
        val existing = arrival(task = 12, at = gone + 400, from = MainScreenSpill.MAIN, user = 128)
        assertEquals(existing, pick(listOf(chooser, existing)))
    }

    @Test fun pickedAppNeedsTheUserForAPasswordOrASecureUnreadablePage() {
        assertTrue(MainScreenSpill.needsUser(passwordField = true, readable = true, secureWindow = false))
        assertTrue(MainScreenSpill.needsUser(passwordField = false, readable = false, secureWindow = true))
        // \u6811\u672c\u6765\u5c31\u8bfb\u4e0d\u51fa\u4e1c\u897f\u7684 App \u4e0d\u7b97\u8981\u7528\u6237\u5904\u7406,\u7167\u5e38\u632a\u56de
        assertEquals(false, MainScreenSpill.needsUser(passwordField = false, readable = false, secureWindow = false))
        assertEquals(false, MainScreenSpill.needsUser(passwordField = false, readable = true, secureWindow = false))
    }

    @Test fun accountServiceWithoutLauncherIsAUserStep() {
        val auth = setOf("com.example.accounts", "com.example.chat")
        // \u7cfb\u7edf\u7684\u8d26\u53f7\u767b\u5f55\u670d\u52a1:\u767b\u8bb0\u4e86\u8ba4\u8bc1\u5668\u3001\u6ca1\u6709\u684c\u9762\u56fe\u6807,\u5192\u5230\u4e3b\u5c4f\u4e0a\u7684\u52a0\u8d26\u53f7\u3001\u9a8c\u8bc1\u7801\u9875\u6574\u5c4f\u3001\u6ca1\u6709\u5bc6\u7801\u6846\u4e5f\u7559\u7ed9\u7528\u6237
        assertTrue(MainScreenSpill.authenticatorUi("com.example.accounts", auth, hasLauncher = false))
    }

    @Test fun authenticatorAppWithLauncherIsMovedBackAsBefore() {
        val auth = setOf("com.example.accounts", "com.example.chat")
        // \u804a\u5929 App \u4e3a\u540c\u6b65\u8054\u7cfb\u4eba\u767b\u8bb0\u4e86\u8ba4\u8bc1\u5668,\u4f46\u5b83\u6709\u684c\u9762\u56fe\u6807:\u4f1a\u8bdd\u3001\u5206\u4eab\u9875\u5192\u5230\u4e3b\u5c4f\u4e0a\u7167\u5e38\u632a\u56de,\u4e0d\u56e0\u8ba4\u8bc1\u5668\u7559\u4e0b
        assertFalse(MainScreenSpill.authenticatorUi("com.example.chat", auth, hasLauncher = true))
        // \u4e0d\u662f\u8ba4\u8bc1\u5668\u7684\u5305,\u6ca1\u6709\u684c\u9762\u56fe\u6807\u4e5f\u4e0d\u7b97
        assertFalse(MainScreenSpill.authenticatorUi("com.example.helper", auth, hasLauncher = false))
    }

    @Test fun oneVerdictPerTaskInOrder() {
        val chooser = arrival(task = 8, pkg = "android", at = since + 300)
        val first = arrival(task = 7, at = since + 200)
        val again = arrival(task = 7, at = since + 600, sameTask = true, from = MainScreenSpill.MAIN)
        assertEquals(listOf(PullBack(chooser), PullBack(again)), decide(again, first, chooser))
    }
}
