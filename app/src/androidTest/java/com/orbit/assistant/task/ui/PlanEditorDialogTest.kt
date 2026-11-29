package com.orbit.assistant.task.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import android.util.Log
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.core.trigger.TriggerDefinition
import com.orbit.assistant.core.trigger.DEEPSEEK_OFF_PEAK_WINDOWS
import com.orbit.assistant.core.trigger.ExecutionWindow
import com.orbit.assistant.core.trigger.toPlanDraft
import com.orbit.assistant.core.trigger.newPlanDraft
import com.orbit.assistant.i18n.uiLocale
import kotlin.system.measureTimeMillis
import com.orbit.assistant.core.trigger.TriggerWindowState
import com.orbit.assistant.task.FileTriggerStore
import com.orbit.assistant.task.TriggerRuntime
import com.orbit.assistant.ui.theme.OrbitTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.util.UUID
import com.orbit.assistant.settings.ui.models.pick
import com.orbit.assistant.settings.ui.models.use

@RunWith(AndroidJUnit4::class)
class PlanEditorDialogTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()
    @get:Rule val compose = createComposeRule()

    private fun show(original: TriggerDefinition? = null, saved: MutableList<TriggerDefinition>) {
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) {
                PlanEditorDialog(original, "new-thread", onDismiss = {}, onSave = saved::add, use24Hour = use24Hour)
            }
        }
    }

    private var use24Hour = true

    @Test fun multipleDailyClocksShowThreeOccurrencesAndSurviveEditing() {
        val original = TriggerDefinition("multi", "owner", "\u6bcf\u5929\u63d0\u9192", System.currentTimeMillis() + 3_600_000,
            calendarTime = "08:00", calendarZone = "Asia/Shanghai", reminderText = "\u6bcf\u5929\u63d0\u9192")
        val saved = mutableListOf<TriggerDefinition>()
        show(original, saved)
        // Add two more daily times via the time picker
        compose.onNodeWithTag("plan-editor-clock-add").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("plan-time-ok").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("plan-editor-clock-add").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("plan-time-ok").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("plan-editor-preview-2").performScrollTo().assertIsDisplayed()
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val image = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        java.io.File(context.getExternalFilesDir(null), "schedule357-preview.png").outputStream().use {
            image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        image.recycle()
        compose.onNodeWithTag("plan-editor-save").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals("multi", saved.single().id)
        assertEquals("owner", saved.single().threadId)
        assertEquals(listOf("08:00", "09:00", "10:00"), saved.single().calendarClocks())
    }

    @Test fun createsFromVisibleFormWithThreePreviewTimes() {
        val saved = mutableListOf<TriggerDefinition>()
        show(saved = saved)

        compose.onNodeWithTag("plan-editor-content").performTextInput("\u68c0\u67e5\u5929\u6c14")
        compose.onNodeWithTag("plan-editor-preview-0").assertExists()
        compose.onNodeWithTag("plan-editor-interval").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("plan-editor-interval-minutes").performScrollTo().performTextClearance()
        compose.onNodeWithTag("plan-editor-interval-minutes").performTextInput("90")
        compose.onNodeWithTag("plan-editor-preview-2").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("plan-editor-save").performSemanticsAction(SemanticsActions.OnClick)

        val plan = saved.single()
        assertEquals("\u68c0\u67e5\u5929\u6c14", plan.goal)
        assertEquals("new-thread", plan.threadId)
        assertNotEquals("new-thread", plan.id)
        assertEquals(90 * 60_000L, plan.intervalMs)
    }

    @Test fun editsExistingPlanWithoutChangingOwnership() {
        val original = TriggerDefinition(
            "existing-id", "existing-thread", "\u65e7\u4efb\u52a1",
            Instant.parse("2099-01-01T00:00:00Z").toEpochMilli(),
            conditionGoal = "\u5df2\u7ecf\u51c6\u5907\u597d",
        )
        val saved = mutableListOf<TriggerDefinition>()
        show(original, saved)

        compose.onNodeWithTag("plan-editor-content").performTextClearance()
        compose.onNodeWithTag("plan-editor-content").performTextInput("\u65b0\u4efb\u52a1")
        compose.onNodeWithTag("plan-editor-daily").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("plan-editor-save").performSemanticsAction(SemanticsActions.OnClick)

        val plan = saved.single()
        assertEquals("existing-id", plan.id)
        assertEquals("existing-thread", plan.threadId)
        assertEquals("\u65b0\u4efb\u52a1", plan.goal)
        assertEquals("09:00", plan.calendarTime)
        assertEquals("\u5df2\u7ecf\u51c6\u5907\u597d", plan.conditionGoal)
    }

    @Test fun switchingToFixedReminderRemovesCondition() {
        val original = TriggerDefinition(
            "existing-id", "existing-thread", "\u65e7\u4efb\u52a1",
            Instant.parse("2099-01-01T00:00:00Z").toEpochMilli(),
            conditionGoal = "\u5df2\u7ecf\u51c6\u5907\u597d",
        )
        val saved = mutableListOf<TriggerDefinition>()
        show(original, saved)

        compose.onNodeWithTag("plan-editor-reminder").performClick()
        compose.onNodeWithTag("plan-editor-condition").assertDoesNotExist()
        compose.onNodeWithTag("plan-editor-save").performClick()

        val plan = saved.single()
        assertEquals("\u65e7\u4efb\u52a1", plan.reminderText)
        assertEquals("\u65e7\u4efb\u52a1", plan.goal)
        assertNull(plan.conditionGoal)
    }

    @Test fun deepSeekOffPeakCanBeSelectedAndSaved() {
        val saved = mutableListOf<TriggerDefinition>()
        show(saved = saved)
        compose.onNodeWithTag("plan-editor-content").performTextInput("\u68c0\u67e5\u5929\u6c14")
        compose.onNodeWithTag("plan-editor-window-off-peak").performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("plan-editor-save").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals("UTC", saved.single().executionWindowZone)
        assertEquals(DEEPSEEK_OFF_PEAK_WINDOWS, saved.single().executionWindows)
    }

    @Test fun customExecutionWindowCanCrossMidnight() {
        val saved = mutableListOf<TriggerDefinition>()
        show(saved = saved)
        compose.onNodeWithTag("plan-editor-content").performTextInput("\u68c0\u67e5\u5929\u6c14")
        compose.onNodeWithTag("plan-editor-window-custom").performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("plan-editor-window-zone").performScrollTo().performTextClearance()
        compose.onNodeWithTag("plan-editor-window-zone").performTextInput("Asia/Shanghai")
        compose.onNodeWithTag("plan-editor-window-start").performScrollTo().performTextClearance()
        compose.onNodeWithTag("plan-editor-window-start").performTextInput("23:00")
        compose.onNodeWithTag("plan-editor-window-end").performTextClearance()
        compose.onNodeWithTag("plan-editor-window-end").performTextInput("03:00")
        compose.onNodeWithTag("plan-editor-save").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(listOf(ExecutionWindow(23 * 60, 3 * 60)), saved.single().executionWindows)
        assertEquals("Asia/Shanghai", saved.single().executionWindowZone)
        assertEquals(saved.single().executionWindowZone, saved.single().toPlanDraft().zone)
    }

    /**
     * \u65b0\u5efa(\u6216\u590d\u5236\u51fa\u6765)\u7684\u4e00\u6b21\u6027\u8ba1\u5212\u65f6\u95f4\u5df2\u8fc7:\u4e0d\u8ba9\u4fdd\u5b58,\u63d0\u793a\u53ef\u6539\u5230\u660e\u5929\u540c\u4e00\u65f6\u95f4,\u6539\u5b8c\u80fd\u4fdd\u5b58\u3002
     * \u53ea\u5bf9\u65b0\u65f6\u95f4\u628a\u5173:\u7f16\u8f91\u5df2\u6709\u8ba1\u5212\u800c\u65f6\u95f4\u6ca1\u52a8\u65f6,\u6838\u5fc3\u7279\u610f\u653e\u884c(\u89c1\u4e0b\u4e00\u6761),\u6240\u4ee5\u8fd9\u91cc\u7528\u65b0\u5efa\u7684\u8349\u7a3f\u3002
     */
    @Test fun pastOneShotTimeStaysInEditorUntilMovedToTomorrow() {
        val past = newPlanDraft(System.currentTimeMillis() - 3 * 3_600_000).copy(content = "\u6d4b\u8bd5")
        val saved = mutableListOf<TriggerDefinition>()
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) {
                PlanEditorDialog(null, "new-thread", onDismiss = {}, onSave = saved::add, initialDraft = past, use24Hour = true)
            }
        }
        compose.onNodeWithTag("plan-editor-save").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("plan-editor-error").performScrollTo().assertExists()
        assertTrue(saved.isEmpty())

        compose.onNodeWithTag("plan-editor-use-tomorrow").performScrollTo().performClick()
        compose.onNodeWithTag("plan-editor-save").performSemanticsAction(SemanticsActions.OnClick)
        val plan = saved.single()
        assertTrue(plan.nextAtMs > System.currentTimeMillis())
        assertEquals("new-thread", plan.threadId)
    }

    /** \u7f16\u8f91\u4e00\u6761\u5df2\u8fc7\u65f6\u7684\u4e00\u6b21\u6027\u8ba1\u5212\u3001\u65f6\u95f4\u6ca1\u6539:\u7167\u5e38\u80fd\u5b58(\u6838\u5fc3\u5bf9\u300c\u65f6\u95f4\u672a\u6539\u7684\u7f16\u8f91\u300d\u4e0d\u67e5\u662f\u5426\u5728\u5c06\u6765),\u7ebf\u7a0b\u4e0d\u53d8\u3002 */
    @Test fun editingPastOneShotWithoutChangingTimeStillSaves() {
        val past = System.currentTimeMillis() - 3_600_000
        val original = TriggerDefinition("past-id", "past-thread", "\u6d4b\u8bd5", past)
        val saved = mutableListOf<TriggerDefinition>()
        show(original, saved)
        compose.onNodeWithTag("plan-editor-use-tomorrow").performScrollTo().assertExists()
        compose.onNodeWithTag("plan-editor-save").performSemanticsAction(SemanticsActions.OnClick)
        val plan = saved.single()
        assertEquals(past, plan.nextAtMs)
        assertEquals("past-thread", plan.threadId)
    }

    /** \u5feb\u6377\u65f6\u95f4\u4ece\u70b9\u4e0b\u53bb\u90a3\u4e00\u523b\u7b97:\u300c15 \u5206\u949f\u540e\u300d\u843d\u5728\u73b0\u5728\u4e4b\u540e 14\uff5e16 \u5206\u949f\u3002 */
    @Test fun quickChipUsesTheTimeOfTheTap() {
        val saved = mutableListOf<TriggerDefinition>()
        show(saved = saved)
        compose.onNodeWithTag("plan-editor-content").performTextInput("\u6d4b\u8bd5")
        val before = System.currentTimeMillis()
        compose.onNodeWithTag("plan-quick-15m").performScrollTo().performClick()
        compose.onNodeWithTag("plan-editor-save").performSemanticsAction(SemanticsActions.OnClick)
        val delta = saved.single().nextAtMs - before
        assertTrue("$delta", delta in 14 * 60_000L..16 * 60_000L)
    }

    /** \u65b0\u589e\u65f6\u523b\u4e0d\u7528\u6253\u5b57:\u9ed8\u8ba4\u4ece\u6700\u540e\u4e00\u4e2a\u65f6\u523b\u5f80\u540e\u4e00\u5c0f\u65f6,\u52a0\u5b8c\u70b9\u53c9\u8fd8\u80fd\u5220\u6389\u3002 */
    @Test fun clockChipsAddAndRemoveTimesWithoutTyping() {
        val saved = mutableListOf<TriggerDefinition>()
        show(saved = saved)
        compose.onNodeWithTag("plan-editor-content").performTextInput("\u68c0\u67e5\u5929\u6c14")
        compose.onNodeWithTag("plan-editor-daily").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("plan-editor-clock-add").performScrollTo().performClick()
        compose.onNodeWithTag("plan-time-ok").performClick()
        compose.onNodeWithTag("plan-editor-clock-0").assertTextContains("09:00", substring = true)
        compose.onNodeWithTag("plan-editor-clock-1").assertTextContains("10:00", substring = true)
        compose.onNodeWithTag("plan-editor-clock-remove-1").performScrollTo().performClick()
        compose.onNodeWithTag("plan-editor-clock-1").assertDoesNotExist()
        compose.onNodeWithTag("plan-editor-save").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(listOf("09:00"), saved.single().calendarClocks())
    }

    /** \u7cfb\u7edf\u662f 12 \u5c0f\u65f6\u5236\u65f6:\u4e2d\u6587\u628a\u300c\u4e0a\u5348/\u4e0b\u5348\u300d\u6eda\u8f6e\u653e\u5728\u5c0f\u65f6\u524d\u9762,\u9009\u300c\u4e0b\u5348 8:30\u300d\u5b58\u6210 20:30\u3002 */
    @Test fun twelveHourPickerFollowsTheLanguageAndSavesTwentyFourHourClock() {
        use24Hour = false
        val saved = mutableListOf<TriggerDefinition>()
        show(saved = saved)
        compose.onNodeWithTag("plan-editor-content").performTextInput("\u6d4b\u8bd5")
        compose.onNodeWithTag("plan-editor-daily").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("plan-editor-clock-0").performScrollTo().performClick()
        compose.onNodeWithTag("plan-time-hour").assertDoesNotExist()
        val period = compose.onNodeWithTag("plan-time-ampm").fetchSemanticsNode().boundsInRoot
        val hour = compose.onNodeWithTag("plan-time-hour12").fetchSemanticsNode().boundsInRoot
        assertTrue(period.left < hour.left)
        compose.onNodeWithTag("plan-time-ampm-1").performScrollTo().performClick()
        compose.onNodeWithTag("plan-time-hour12-7").performScrollTo().performClick()
        compose.onNodeWithTag("plan-time-minute-30").performScrollTo().performClick()
        compose.onNodeWithTag("plan-time-ok").performClick()
        compose.onNodeWithTag("plan-editor-clock-0").assertTextContains("\u4e0b\u53488:30", substring = true)
        compose.onNodeWithTag("plan-editor-save").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("20:30"), saved.single().calendarClocks())
    }

    /** \u65f6\u533a\u53ef\u6309\u504f\u79fb\u641c:\u300c+9\u300d\u53ea\u5217 +9 \u7684\u65f6\u533a,\u9009\u4e1c\u4eac\u540e\u8ba1\u5212\u5b58\u6210\u4e1c\u4eac\u65f6\u533a\u3002 */
    @Test fun timezonePickerSearchesByOffsetAndSavesTheZone() {
        val saved = mutableListOf<TriggerDefinition>()
        show(saved = saved)
        compose.onNodeWithTag("plan-editor-content").performTextInput("\u6d4b\u8bd5")
        compose.onNodeWithTag("plan-editor-daily").performSemanticsAction(SemanticsActions.OnClick)
        // \u5148\u5728\u6d4b\u8bd5\u7ebf\u7a0b\u4e0a\u628a\u8fd9\u95e8\u8bed\u8a00\u7684\u65f6\u533a\u7d22\u5f15\u5efa\u597d(\u7f16\u8f91\u5668\u6253\u5f00\u65f6\u4e5f\u4f1a\u5728\u540e\u53f0\u9884\u70ed\u540c\u4e00\u4efd),
        // \u9009\u62e9\u5668\u6253\u5f00\u65f6\u76f4\u63a5\u62ff\u5230\u73b0\u6210\u7d22\u5f15,\u4e0d\u518d\u9760\u8d85\u65f6\u53bb\u7b49\u540e\u53f0\u7ebf\u7a0b;\u987a\u4fbf\u628a\u771f\u673a\u4e0a\u7684\u5efa\u7d22\u5f15\u8017\u65f6\u8bb0\u8fdb\u65e5\u5fd7\u3002
        val buildMs = measureTimeMillis { PlanZoneIndex.get(uiLocale()) }
        Log.i("PlanEditorDialogTest", "zone index ready in $buildMs ms")
        compose.onNodeWithTag("plan-editor-zone").performScrollTo().performClick()
        compose.onNodeWithTag("plan-zone-list").assertExists()
        compose.onNodeWithTag("plan-zone-search").performTextInput("+9")
        compose.onNodeWithTag("plan-zone-Europe/London").assertDoesNotExist()
        // \u5217\u8868\u662f\u61d2\u52a0\u8f7d\u7684,\u4e1c\u4eac\u4e0d\u4e00\u5b9a\u5728\u9996\u5c4f:\u6309 key \u6eda\u8fc7\u53bb\u518d\u70b9\u3002
        compose.onNodeWithTag("plan-zone-list").performScrollToKey("Asia/Tokyo")
        compose.onNodeWithTag("plan-zone-Asia/Tokyo").performClick()
        compose.onNodeWithTag("plan-editor-save").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals("Asia/Tokyo", saved.single().calendarZone)
    }

    @Test fun swipingWheelSavesTheCenteredMinuteAndCancelKeepsIt() {
        val saved = mutableListOf<TriggerDefinition>()
        show(saved = saved)
        compose.onNodeWithTag("plan-editor-content").performTextInput("\u6d4b\u8bd5")
        compose.onNodeWithTag("plan-editor-daily").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("plan-editor-clock-0").performScrollTo().performClick()
        compose.onNodeWithTag("plan-time-minute").performTouchInput { swipeUp() }
        compose.waitForIdle()
        val center = compose.onNodeWithTag("plan-time-minute").fetchSemanticsNode().boundsInRoot.center.y
        val minute = (0..59).minBy { index ->
            kotlin.math.abs(compose.onNodeWithTag("plan-time-minute-$index").fetchSemanticsNode().boundsInRoot.center.y - center)
        }
        assertTrue(minute > 0)
        compose.onNodeWithTag("plan-time-ok").performClick()
        val selected = "09:%02d".format(java.util.Locale.ROOT, minute)
        compose.onNodeWithTag("plan-editor-clock-0").assertTextContains(selected, substring = true)
        compose.onNodeWithTag("plan-editor-clock-0").performScrollTo().performClick()
        compose.onNodeWithTag("plan-time-hour-23").performScrollTo().performClick()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.onNodeWithTag("plan-editor-clock-0").assertTextContains(selected, substring = true)
        compose.onNodeWithTag("plan-editor-save").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf(selected), saved.single().calendarClocks())
    }

    @Test fun editingWeeklyClockToDuplicateKeepsOneSavedTime() {
        val saved = mutableListOf<TriggerDefinition>()
        show(saved = saved)
        compose.onNodeWithTag("plan-editor-content").performTextInput("\u6d4b\u8bd5")
        compose.onNodeWithTag("plan-editor-weekly").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("plan-editor-clock-add").performScrollTo().performClick()
        compose.onNodeWithTag("plan-time-ok").performClick()
        compose.onNodeWithTag("plan-editor-clock-1").performScrollTo().performClick()
        compose.onNodeWithTag("plan-time-hour-9").performScrollTo().performClick()
        compose.onNodeWithTag("plan-time-minute-0").performScrollTo().performClick()
        compose.onNodeWithTag("plan-time-ok").performClick()
        compose.onNodeWithTag("plan-editor-clock-0").assertTextContains("09:00", substring = true)
        compose.onNodeWithTag("plan-editor-clock-1").assertDoesNotExist()
        compose.onNodeWithTag("plan-editor-save").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("09:00"), saved.single().calendarClocks())
        assertEquals(1, saved.single().calendarDays.size)
    }

    /** \u9996\u6b21\u6267\u884c\u8d70\u65e5\u671f + \u65f6\u95f4\u4e24\u5757\u70b9\u6309\u533a:\u9009\u4e2d\u7684 23:59 \u8981\u5199\u56de\u8349\u7a3f\u5e76\u663e\u793a\u5728\u65f6\u95f4\u5757\u4e0a\u3002 */
    @Test fun dateAndTimePickersWriteTheFirstRunTime() {
        val saved = mutableListOf<TriggerDefinition>()
        show(saved = saved)
        compose.onNodeWithTag("plan-editor-content").performTextInput("\u68c0\u67e5\u5929\u6c14")
        compose.onNodeWithTag("plan-editor-first-date-pick").performClick()
        compose.onNodeWithTag("plan-date-picker").assertExists()
        compose.onNodeWithTag("plan-date-ok").performClick()
        compose.onNodeWithTag("plan-editor-first-time-pick").performClick()
        compose.onNodeWithTag("plan-time-hour-23").performScrollTo().performClick()
        compose.onNodeWithTag("plan-time-minute-59").performScrollTo().performClick()
        compose.onNodeWithTag("plan-time-ok").performClick()

        compose.onNodeWithTag("plan-editor-first-time-pick").assertTextContains("23:59", substring = true)
    }

    @Test fun clockPickerWorksInDarkRtlWithLargeText() {
        val saved = mutableListOf<TriggerDefinition>()
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Rtl,
                LocalDensity provides Density(density.density, fontScale = 1.5f),
            ) {
                OrbitTheme(dark = true, reduceMotion = true) {
                    PlanEditorDialog(null, "new-thread", onDismiss = {}, onSave = saved::add, use24Hour = true)
                }
            }
        }
        compose.onNodeWithTag("plan-editor-content").performTextInput("\u6d4b\u8bd5")
        compose.onNodeWithTag("plan-editor-daily").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("plan-editor-clock-add").performScrollTo().performClick()
        val hour = compose.onNodeWithTag("plan-time-hour").fetchSemanticsNode().boundsInRoot
        val minute = compose.onNodeWithTag("plan-time-minute").fetchSemanticsNode().boundsInRoot
        assertTrue(hour.left < minute.left)
        compose.onNodeWithTag("plan-time-hour-23").performScrollTo().performClick()
        compose.onNodeWithTag("plan-time-minute-59").performScrollTo().performClick()
        compose.onNodeWithTag("plan-time-ok").assertIsDisplayed().performClick()
        compose.onNodeWithTag("plan-editor-clock-1").assertTextContains("23:59", substring = true)
        compose.onNodeWithTag("plan-editor-save").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("09:00", "23:59"), saved.single().calendarClocks())
    }

    @Test fun plansPageShowsExecutionWindowDeferredTime() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val id = UUID.randomUUID().toString()
        val goal = "\u6267\u884c\u65f6\u6bb5\u6d4b\u8bd5 $id"
        val plan = TriggerDefinition(
            id, "window-list-$id", goal, Instant.parse("2099-01-01T02:00:00Z").toEpochMilli(),
            executionWindowZone = "UTC", executionWindows = listOf(ExecutionWindow(10 * 60, 11 * 60)),
        )
        // \u548c\u8ba1\u5212\u9875\u540c\u4e00\u4e2a\u683c\u5f0f:\u754c\u9762\u8bed\u8a00\u7684\u65e5\u671f + \u7cfb\u7edf\u7684 12/24 \u5c0f\u65f6\u5236
        val is24Hour = android.text.format.DateFormat.is24HourFormat(context)
        fun format(ms: Long) = formatPlanTime(ms, is24Hour)
        try {
            TriggerRuntime.schedule(context, plan)
            compose.setContent {
                OrbitTheme(dark = false, reduceMotion = true) {
                    PlansScreen(context, onBack = {}, onOpenConversation = {})
                }
            }

            compose.onNodeWithText(format(plan.executionAtOrAfter(plan.nextAtMs)), substring = true)
                .performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(format(plan.nextAtMs), substring = true).assertDoesNotExist()
        } finally {
            TriggerRuntime.remove(context, id)
        }
    }

    @Test fun plansPageDoesNotShowPastDeferredTimeForDueOneShot() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val id = UUID.randomUUID().toString()
        val goal = "\u5230\u671f\u6267\u884c\u65f6\u6bb5\u6d4b\u8bd5 $id"
        val before = System.currentTimeMillis()
        val plan = TriggerDefinition(
            id, "due-window-list-$id", goal, before - 3_600_000,
            executionWindowZone = "UTC", executionWindows = listOf(ExecutionWindow(0, 24 * 60)),
        )
        // \u548c\u8ba1\u5212\u9875\u540c\u4e00\u4e2a\u683c\u5f0f:\u754c\u9762\u8bed\u8a00\u7684\u65e5\u671f + \u7cfb\u7edf\u7684 12/24 \u5c0f\u65f6\u5236
        val is24Hour = android.text.format.DateFormat.is24HourFormat(context)
        fun format(ms: Long) = formatPlanTime(ms, is24Hour)
        try {
            TriggerRuntime.schedule(context, plan)
            compose.setContent {
                OrbitTheme(dark = false, reduceMotion = true) {
                    PlansScreen(context, onBack = {}, onOpenConversation = {})
                }
            }
            val currentTimes = listOf(before, System.currentTimeMillis()).map(::format).distinct()

            assertTrue(currentTimes.any { text ->
                runCatching { compose.onNodeWithText(text, substring = true).assertExists() }.isSuccess
            })
            compose.onNodeWithText(format(plan.nextAtMs), substring = true).assertDoesNotExist()
        } finally {
            TriggerRuntime.remove(context, id)
        }
    }

    @Test fun plansPageHasManualCreationEntry() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) {
                PlansScreen(context, onBack = {}, onOpenConversation = {})
            }
        }

        compose.onNodeWithContentDescription("\u65b0\u5efa\u5b9a\u65f6\u4efb\u52a1").performClick()
        compose.onNodeWithTag("plan-editor-content").assertIsDisplayed()
    }

    @Test fun plansPageShowsRecordedRunsInTheSelectedPlansMenu() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val id = UUID.randomUUID().toString()
        val goal = "\u6267\u884c\u8bb0\u5f55\u6d4b\u8bd5 $id"
        val now = System.currentTimeMillis()
        val store = FileTriggerStore(File(context.filesDir, "triggers-v3.json"))
        try {
            store.upsert(TriggerDefinition(id, "history-$id", goal, now + 3_600_000, intervalMs = 60_000))
            val earlier = checkNotNull(store.claimNow(id, now - 3_600_000))
            store.mark(earlier.key, TriggerWindowState.Failed)
            val latest = checkNotNull(store.claimNow(id, now))
            store.mark(latest.key, TriggerWindowState.Delivered)
            compose.setContent {
                OrbitTheme(dark = false, reduceMotion = true) {
                    PlansScreen(context, onBack = {}, onOpenConversation = {})
                }
            }

            compose.onNodeWithText(goal).performScrollTo().performClick()
            compose.onNodeWithText("\u6267\u884c\u8bb0\u5f55").performClick()
            compose.onNodeWithText("\u77e5\u9053\u4e86").assertIsDisplayed()
            compose.onNodeWithText("\u6ca1\u6210\u529f").assertIsDisplayed()
        } finally {
            TriggerRuntime.remove(context, id)
        }
    }

    @Test fun copyFromPlanMenuSavesAnIndependentPausedPlan() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val id = UUID.randomUUID().toString()
        val goal = "\u590d\u5236\u8ba1\u5212\u6d4b\u8bd5 $id"
        val original = TriggerDefinition(id, "copy-test-$id", goal, System.currentTimeMillis() + 86_400_000)
        try {
            TriggerRuntime.schedule(context, original)
            compose.setContent {
                OrbitTheme(dark = false, reduceMotion = true) {
                    PlansScreen(context, onBack = {}, onOpenConversation = {})
                }
            }
            compose.onNodeWithText(goal).performScrollTo().performClick()
            compose.onNodeWithText("\u590d\u5236\u4e3a\u65b0\u8ba1\u5212").performClick()
            compose.onNodeWithTag("plan-editor-save").performSemanticsAction(SemanticsActions.OnClick)

            val plans = TriggerRuntime.list(context).filter { it.threadId == original.threadId }
            assertEquals(original, plans.single { it.id == id })
            val copy = plans.single { it.id != id }
            assertEquals(goal, copy.goal)
            assertEquals(false, copy.enabled)
        } finally {
            TriggerRuntime.list(context).filter { it.threadId == original.threadId }
                .forEach { TriggerRuntime.remove(context, it.id) }
        }
    }
}
