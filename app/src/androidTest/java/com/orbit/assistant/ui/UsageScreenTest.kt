package com.orbit.assistant.ui

import com.orbit.assistant.ChineseUi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.core.model.usage.UsageCounts
import com.orbit.assistant.core.model.usage.UsageKey
import com.orbit.assistant.core.model.usage.UsageLedger
import com.orbit.assistant.core.model.usage.UsagePurpose
import com.orbit.assistant.core.model.usage.UsageQuery
import com.orbit.assistant.core.model.usage.UsageRange
import com.orbit.assistant.core.model.usage.UsageReport
import com.orbit.assistant.core.model.usage.UsageRow
import com.orbit.assistant.core.model.usage.UsageSnapshot
import com.orbit.assistant.ui.theme.OrbitTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import com.orbit.assistant.settings.ui.UsageContent
import com.orbit.assistant.settings.ui.UsageCopy
import com.orbit.assistant.settings.ui.UsagePreset

@RunWith(AndroidJUnit4::class)
class UsageScreenTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createComposeRule()

    private val now = Instant.parse("2026-10-27T10:00:00Z")
    private val today = LocalDate.of(2026, 10, 27)
    private val h = now.toEpochMilli() / UsageLedger.HOUR_MS

    private fun row(provider: String, model: String, purpose: UsagePurpose, input: Long, output: Long, calls: Long = 1, missing: Long = 0) =
        UsageRow(h, UsageKey(provider, model, purpose), UsageCounts(input, output, cached = input / 2, calls = calls, callsWithoutUsage = missing))

    private val snapshot = UsageSnapshot(
        listOf(
            row("p1", "chat-large", UsagePurpose.Main, 80_000, 20_000, calls = 5, missing = 2),
            row("p1", "chat-large", UsagePurpose.Light, 10_000, 5_000, calls = 3),
            row("p1", "chat-small", UsagePurpose.Vision, 3_000, 1_000),
            row("old", "legacy", UsagePurpose.Main, 500, 100),
        ),
        mapOf("old" to "\u65e7\u670d\u52a1\u5546"),
    )

    private fun report(range: UsageRange = UsageRange.LastDays(7)): UsageReport =
        UsageQuery.report(snapshot, range, now, ZoneOffset.UTC, mapOf("p1" to "\u670d\u52a1\u5546\u7532"))

    private fun content(
        r: UsageReport = report(), preset: UsagePreset = UsagePreset.Week, dark: Boolean = false,
        onPreset: (UsagePreset) -> Unit = {}, onPickCustom: () -> Unit = {},
    ) {
        compose.setContent {
            OrbitTheme(dark = dark) { UsageContent(r, preset, today, null, onPreset, onPickCustom, onSelect = {}, onBack = {}) }
        }
    }

    @Test
    fun showsTotalTrendRankingsAndNotes() {
        content()
        compose.onNodeWithText("10 \u6708 21 \u65e5 – \u4eca\u5929").assertIsDisplayed()
        compose.onNodeWithText("\u603b\u7528\u91cf").assertIsDisplayed()
        compose.onNodeWithTag("usage-total").assertTextEquals("12 \u4e07")
        compose.onNodeWithText("10 \u6b21").assertIsDisplayed()
        compose.onNodeWithText("\u6bcf\u5929").assertIsDisplayed()
        compose.onNodeWithTag("usage-chart").assertIsDisplayed()
        compose.onNodeWithTag("usage-rank-provider-p1").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("\u70b9\u4e00\u5bb6\u770b\u5b83\u7684\u6a21\u578b").assertExists()
        // \u56fe\u4f8b\u3001\u670d\u52a1\u5546\u6392\u884c\u3001\u80f6\u56ca\u5404\u4e00\u5904
        compose.onAllNodesWithText("\u65e7\u670d\u52a1\u5546\uff08\u5df2\u5220\u9664\uff09").assertCountEquals(3)
        compose.onNodeWithTag("usage-rank-model-p1-chat-large").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("usage-rank-model-old-legacy").assertExists()
        compose.onNodeWithText("\u6709 2 \u6b21\u8c03\u7528\u670d\u52a1\u5546\u6ca1\u62a5\u7528\u91cf\uff0c\u6ca1\u7b97\u8fdb\u53bb\u3002").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(UsageCopy.NOTE).performScrollTo().assertIsDisplayed()
        // \u4e0d\u5206\u7528\u9014
        compose.onAllNodesWithText("\u4e3b\u6a21\u578b").assertCountEquals(0)
    }

    @Test
    fun tappingAColumnShowsItsBreakdown() {
        content(report(UsageRange.LastDays(1)), dark = true)
        compose.onAllNodesWithTag("usage-chart-tip").assertCountEquals(0)
        compose.onNodeWithTag("usage-chart").performClick()
        compose.onNodeWithTag("usage-chart-tip").assertIsDisplayed()
        compose.onNodeWithText("10 \u6708 27 \u65e5 · 12 \u4e07").assertIsDisplayed()
        compose.onNodeWithText("\u670d\u52a1\u5546\u7532\u300011.9 \u4e07").assertIsDisplayed()
    }

    @Test
    fun presetsAreReportedAndCustomAsksForDates() {
        val picked = mutableListOf<UsagePreset>()
        content(onPreset = { picked += it })
        compose.onNodeWithTag("usage-range-Day").performClick()
        compose.onNodeWithTag("usage-range-Custom").performClick()
        assertEquals(listOf(UsagePreset.Day, UsagePreset.Custom), picked)
        compose.onAllNodesWithTag("usage-change-dates").assertCountEquals(0)
    }

    @Test
    fun customRangeOffersChangeDates() {
        var custom = 0
        content(report(UsageRange.Custom(LocalDate.of(2026, 10, 1), today)), UsagePreset.Custom, onPickCustom = { custom++ })
        compose.onNodeWithText("10 \u6708 1 \u65e5 – 10 \u6708 27 \u65e5").assertIsDisplayed()
        compose.onNodeWithTag("usage-change-dates").performClick()
        assertEquals(1, custom)
    }

    @Test
    fun emptyRangeShowsEmptyState() {
        content(UsageQuery.report(UsageSnapshot.EMPTY, UsageRange.Last24Hours, now, ZoneOffset.UTC, emptyMap()), UsagePreset.Day, dark = true)
        compose.onNodeWithTag("usage-empty").assertIsDisplayed()
        compose.onNodeWithText(UsageCopy.EMPTY_TITLE).assertIsDisplayed()
        compose.onAllNodesWithTag("usage-chart").assertCountEquals(0)
        compose.onAllNodesWithTag("usage-missing").assertCountEquals(0)
    }

    /** \u70b9\u6392\u884c\u91cc\u7684\u4e00\u5bb6\u9009\u4e2d\u5b83(\u518d\u70b9\u53d6\u6d88),\u6a21\u578b\u6392\u884c\u53ea\u5217\u8fd9\u5bb6\u7684;\u80f6\u56ca\u548c\u6392\u884c\u662f\u540c\u4e00\u4e2a\u9009\u62e9,\u603b\u7528\u91cf\u4e0d\u53d8\u3002 */
    @Test
    fun selectingAProviderNarrowsTheModelRanking() {
        var selected by mutableStateOf<String?>(null)
        val r = report()
        compose.setContent {
            OrbitTheme { UsageContent(r, UsagePreset.Week, today, selected, onPreset = {}, onPickCustom = {}, onSelect = { selected = it }, onBack = {}) }
        }
        compose.onNodeWithTag("usage-rank-provider-p1").performScrollTo().performClick()
        assertEquals("p1", selected)
        compose.onNodeWithTag("usage-total").assertTextEquals("12 \u4e07")
        compose.onAllNodesWithTag("usage-rank-model-old-legacy").assertCountEquals(0)
        compose.onNodeWithTag("usage-chip-p1").performScrollTo().assertIsSelected()

        compose.onNodeWithTag("usage-rank-provider-p1").performScrollTo().performClick()
        assertEquals(null, selected)
        compose.onNodeWithTag("usage-chip-old").performScrollTo().performClick()
        assertEquals("old", selected)
        compose.onAllNodesWithTag("usage-rank-model-p1-chat-large").assertCountEquals(0)
        compose.onNodeWithTag("usage-chip-all").performScrollTo().performClick()
        assertEquals(null, selected)
    }
}
