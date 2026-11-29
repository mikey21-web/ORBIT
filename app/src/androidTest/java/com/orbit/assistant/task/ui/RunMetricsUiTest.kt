package com.orbit.assistant.task.ui

import com.orbit.assistant.ChineseUi
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.core.run.record.RunMetrics
import com.orbit.assistant.core.run.record.RunStats
import com.orbit.assistant.ui.theme.OrbitTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** \u300c\u67e5\u770b\u8fc7\u7a0b\u300d\u9876\u4e0a\u7684\u5c0f\u7ed3\u4e00\u884c\u548c\u5f00\u53d1\u8005\u9009\u9879\u91cc\u7684\u8fd0\u884c\u7edf\u8ba1\u9875(\u4e0d\u7528\u771f\u673a\u4efb\u52a1)\u3002 */
@RunWith(AndroidJUnit4::class)
class RunMetricsUiTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createComposeRule()

    @Test fun summaryLineShowsAndExpands() {
        val m = RunMetrics(totalMs = 133_000, firstFeedbackMs = 3_200, modelCalls = 14, inputTokens = 80_000, outputTokens = 6_000,
            modelMs = 60_000, observeMs = 30_000, actMs = 20_000, steps = 9)
        compose.setContent { OrbitTheme { Column { RunMetricsSummary(m) } } }
        compose.onNodeWithText(RunMetricsCopy.summaryLine(m)).assertIsDisplayed()
        compose.onNodeWithTag("run-metrics-summary").performClick()
        compose.onNodeWithText(RunMetricsCopy.MODEL).assertIsDisplayed()
        compose.onNodeWithText("9 \u6b65").assertIsDisplayed()
    }

    @Test fun statsPageShowsAggregatesAndExports() {
        val stats = RunStats.of(listOf(
            RunMetrics(totalMs = 10_000, firstFeedbackMs = 2_000, modelCalls = 4, outcome = "succeeded"),
            RunMetrics(totalMs = 30_000, firstFeedbackMs = 4_000, modelCalls = 8, outcome = "failed"),
        ))
        var range = 1
        var copied = 0
        compose.setContent { OrbitTheme { RunStatsContent(stats, 1, { range = it }, onCopy = { copied++ }, onShare = {}, onBack = {}) } }
        compose.onNodeWithText(RunMetricsCopy.STATS_TITLE).assertIsDisplayed()
        compose.onNodeWithText("50%\uff081/2\uff09").assertExists()
        compose.onNodeWithText("20 \u79d2").assertExists()
        compose.onNodeWithTag("run-stats-range-100").performClick()
        assertEquals(2, range)
        compose.onNodeWithTag("run-stats-copy").performScrollTo().performClick()
        assertEquals(1, copied)
    }

    @Test fun statsPageWithoutRunsSaysSo() {
        compose.setContent { OrbitTheme { RunStatsContent(null, 0, {}, onCopy = {}, onShare = {}, onBack = {}) } }
        compose.onNodeWithText(RunMetricsCopy.STATS_EMPTY).assertExists()
    }
}
