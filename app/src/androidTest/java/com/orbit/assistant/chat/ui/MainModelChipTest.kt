package com.orbit.assistant.chat.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.settings.ModelChoice
import com.orbit.assistant.ui.theme.OrbitTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** \u8f93\u5165\u6846\u4e0a\u65b9\u7684\u4e3b\u6a21\u578b chip\uff1a\u9009\u62e9\u3001\u56de\u9000\u548c\u300c\u4e0b\u4e00\u4ef6\u4e8b\u751f\u6548\u300d\u3002 */
@RunWith(AndroidJUnit4::class)
class MainModelChipTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()
    @get:Rule val compose = createComposeRule()

    private val model = ModelChoice.Model("cfg-1")
    private val group = ModelChoice.Group("group-1")

    private fun chip(ui: MainModelUi, busy: Boolean = false, onClick: () -> Unit = {}) {
        compose.setContent { OrbitTheme { Column { MainModelChip(ui, busy = busy, onClick = onClick) } } }
    }

    @Test fun showsTheChosenModelAndForwardsClicks() {
        var clicked = 0
        chip(MainModelUi(available = true, override = model, label = "DeepSeek V3"), onClick = { clicked++ })
        compose.onNodeWithText("\u6a21\u578b\uff1aDeepSeek V3").assertIsDisplayed()
        compose.onNodeWithTag("main-model-chip").performClick()
        compose.runOnIdle { assertEquals(1, clicked) }
    }

    @Test fun showsGroupAndFollowingSettings() {
        chip(MainModelUi(available = true, override = group, label = "\u4e3b\u529b\u515c\u5e95", group = true))
        compose.onNodeWithText("\u7ec4\uff1a\u4e3b\u529b\u515c\u5e95").assertIsDisplayed()
    }

    @Test fun followingShowsTheSettingsMainModel() {
        chip(MainModelUi(available = true, label = "DeepSeek V3"))
        compose.onNodeWithText("\u8ddf\u968f · DeepSeek V3").assertIsDisplayed()
    }

    @Test fun unavailableChoiceShowsTheFallbackAndNextTaskNote() {
        chip(MainModelUi(available = true, override = model, label = "DeepSeek V3", fallback = true), busy = true)
        compose.onNodeWithText("\u5df2\u56de\u9000\uff1aDeepSeek V3").assertIsDisplayed()
        compose.onNodeWithText("\u4e0b\u4e00\u4ef6\u4e8b\u751f\u6548").assertIsDisplayed()
    }

    @Test fun sheetPicksFollowSettingsAndCloses() {
        var picked: ModelChoice? = model
        var closed = false
        compose.setContent {
            OrbitTheme {
                MainModelSheet(MainModelUi(available = true, override = model, label = "DeepSeek V3", globalLabel = "DeepSeek V3"),
                    onPick = { picked = it }, onMore = {}, onDismiss = { closed = true })
            }
        }
        compose.onNodeWithText("\u8ddf\u968f\u8bbe\u7f6e").performClick()
        compose.runOnIdle {
            assertNull(picked)
            assertTrue(closed)
        }
    }

    @Test fun sheetPicksAGroup() {
        var picked: ModelChoice? = null
        compose.setContent {
            OrbitTheme {
                MainModelSheet(MainModelUi(available = true,
                    options = listOf(MainModelOption(group, "\u4e3b\u529b\u515c\u5e95", group = true, memberCount = 2))),
                    onPick = { picked = it }, onMore = {}, onDismiss = {})
            }
        }
        compose.onNodeWithText("\u4e3b\u529b\u515c\u5e95").performClick()
        compose.runOnIdle { assertEquals(group, picked) }
    }
}
