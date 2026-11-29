package com.orbit.assistant.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.ui.theme.OrbitTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** \u6362\u9875\u65f6\u754c\u9762\u72b6\u6001:\u8fd4\u56de\u5230\u8fd8\u5728\u6808\u91cc\u7684\u9875\u539f\u6837\u6062\u590d,\u51fa\u6808\u540e\u91cd\u65b0\u8fdb\u6765\u662f\u65b0\u7684\u4e00\u9875\u3002 */
@RunWith(AndroidJUnit4::class)
class NavSlideStateTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun backRestoresAndReentryStartsFresh() {
        var stack by mutableStateOf(listOf("root", "list"))
        compose.setContent {
            OrbitTheme {
                val states = rememberPageStates()
                NavSlide(stack, depth = { it.size }, states = states, pageKey = { it.last() }) { s ->
                    var taps by rememberSaveable { mutableIntStateOf(0) }
                    Column {
                        Text("${s.last()}:$taps")
                        Button(onClick = { taps++ }) { Text("tap-${s.last()}") }
                    }
                }
            }
        }
        repeat(2) { compose.onNodeWithText("tap-list").performClick() }
        compose.onNodeWithText("list:2").assertIsDisplayed()

        // \u8fdb\u4e0b\u4e00\u5c42\u518d\u8fd4\u56de:\u4e0a\u4e00\u5c42\u539f\u6837
        compose.runOnIdle { stack = listOf("root", "list", "detail") }
        compose.onNodeWithText("tap-detail").performClick()
        compose.onNodeWithText("detail:1").assertIsDisplayed()
        compose.runOnIdle { stack = listOf("root", "list") }
        compose.onNodeWithText("list:2").assertIsDisplayed()

        // \u51fa\u6808\u7684\u90a3\u4e00\u5c42\u518d\u8fdb\u6765:\u4ece\u5934\u5f00\u59cb
        compose.runOnIdle { stack = listOf("root", "list", "detail") }
        compose.onNodeWithText("detail:0").assertIsDisplayed()

        // \u8fd4\u56de\u5230\u6839,\u518d\u4ece\u5165\u53e3\u8fdb list:\u4e5f\u4ece\u5934\u5f00\u59cb
        compose.runOnIdle { stack = listOf("root") }
        compose.onNodeWithText("root:0").assertIsDisplayed()
        compose.runOnIdle { stack = listOf("root", "list") }
        compose.onNodeWithText("list:0").assertIsDisplayed()
    }

    @Test
    fun sameTopWithDifferentStackKeepsThePage() {
        // \u4e0b\u9762\u7684\u9875\u88ab\u62bd\u6389\u3001\u6700\u4e0a\u9762\u4e0d\u53d8:\u4e0d\u91cd\u6f14\u6362\u9875\u3001\u4e0d\u51fa\u73b0\u4e24\u4efd\u540c\u540d\u9875
        var stack by mutableStateOf(listOf("root", "call", "settings"))
        compose.setContent {
            OrbitTheme {
                val states = rememberPageStates()
                NavSlide(stack, depth = { it.size }, states = states, pageKey = { it.last() }) { s ->
                    var taps by rememberSaveable { mutableIntStateOf(0) }
                    Column {
                        Text("${s.last()}:$taps")
                        Button(onClick = { taps++ }) { Text("tap-${s.last()}") }
                    }
                }
            }
        }
        compose.onNodeWithText("tap-settings").performClick()
        compose.runOnIdle { stack = listOf("root", "settings") }
        compose.onNodeWithText("settings:1").assertIsDisplayed()
    }
}
