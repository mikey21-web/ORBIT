package com.orbit.assistant.capsule

import com.orbit.assistant.ChineseUi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.ui.theme.OrbitTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CapsuleContentTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createComposeRule()

    private val clicks = mutableListOf<String>()

    private fun show(view: CapsuleView.Shown) {
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) {
                CapsuleContent(view, onTap = { clicks += "open" }, onStop = { clicks += "stop" }, onHandBack = { clicks += "back" })
            }
        }
    }

    @Test fun runningIsABallWithRingThatSaysWhatItDoesAndOpensOnTap() {
        show(CapsuleView.Shown(CapsuleKind.Running, "\u5728\u641c\u7259\u818f", count = 1, runKey = "a", conversationId = "c"))
        compose.onNodeWithContentDescription("Orbit \u5728\u5e72\u6d3b\uff1a\u5728\u641c\u7259\u818f\uff0c\u70b9\u5f00\u770b\u8be6\u60c5").assertIsDisplayed()
        compose.onNodeWithTag("capsule-ring", useUnmergedTree = true).assertIsDisplayed()
        // \u4e00\u9897\u4e0a\u4e0d\u5199\u90a3\u53e5\u8bdd
        compose.onNodeWithText("\u5728\u641c\u7259\u818f").assertDoesNotExist()
        compose.onNodeWithTag("capsule-ball").performClick()
        assertEquals(listOf("open"), clicks)
    }

    @Test fun eachBallStateShowsItsMarks() {
        var view by mutableStateOf(CapsuleView.Shown(CapsuleKind.Running, "\u5728\u641c", count = 3))
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) { CapsuleContent(view, {}, {}, {}) }
        }
        // \u597d\u51e0\u4ef6:\u89d2\u4e0a\u5199\u4ef6\u6570
        compose.onNodeWithTag("capsule-count", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("3", useUnmergedTree = true).assertIsDisplayed()
        // \u7b49\u6761\u4ef6:\u7070\u5708,\u6ca1\u6709\u4ef6\u6570
        view = CapsuleView.Shown(CapsuleKind.Held, "\u5148\u7b49\u7b49\uff1a\u6392\u961f\u4e2d", count = 1)
        compose.onNodeWithTag("capsule-ring", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("capsule-count", useUnmergedTree = true).assertDoesNotExist()
        // \u770b\u8fc7\u7684\u8981\u4f60\u5904\u7406:\u8fd8\u662f\u4e00\u9897,\u6a59\u5708
        view = CapsuleView.Shown(CapsuleKind.NeedConfirm, "\u8981\u4f60\u540c\u610f\uff1a\u53d1\u9001", count = 1, needCount = 1)
        compose.onNodeWithContentDescription("\u8981\u4f60\u540c\u610f\uff1a\u53d1\u9001\uff0c\u70b9\u5f00\u5904\u7406").assertIsDisplayed()
        compose.onNodeWithTag("capsule-ring", useUnmergedTree = true).assertIsDisplayed()
        // \u529e\u597d\u4e86\u3001\u6ca1\u529e\u6210\u3001\u5df2\u505c\u6b62:\u89d2\u6807,\u6ca1\u6709\u5708
        for (kind in listOf(CapsuleKind.Done, CapsuleKind.Failed, CapsuleKind.Cancelled)) {
            view = CapsuleView.Shown(kind, "\u7ed3\u679c")
            compose.onNodeWithTag("capsule-badge", useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithTag("capsule-ring", useUnmergedTree = true).assertDoesNotExist()
        }
        // \u7a7a\u95f2:\u53ea\u6709\u56fe\u6807
        view = CapsuleView.Shown(CapsuleKind.Idle, "")
        compose.onNodeWithContentDescription(CapsuleCopy.IDLE).assertIsDisplayed()
        compose.onNodeWithTag("capsule-badge", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("capsule-ring", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun pillShowsItsLineAndOpensOnTap() {
        var view by mutableStateOf(CapsuleView.Shown(CapsuleKind.NeedTakeover, "\u9700\u8981\u4f60\uff1a\u4ed8\u6b3e", pill = true))
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) { CapsuleContent(view, { clicks += "open" }, {}, {}) }
        }
        for (v in listOf(
            CapsuleView.Shown(CapsuleKind.NeedTakeover, "\u9700\u8981\u4f60\uff1a\u4ed8\u6b3e", pill = true),
            CapsuleView.Shown(CapsuleKind.NeedConfirm, "\u8981\u4f60\u540c\u610f\uff1a\u53d1\u9001", pill = true),
            CapsuleView.Shown(CapsuleKind.NeedAnswer, "Orbit \u95ee\u4f60\uff1a\u8981\u54ea\u4e2a\uff1f", pill = true),
            CapsuleView.Shown(CapsuleKind.Done, "\u529e\u597d\u4e86 · \u70b9\u5f00\u770b\u7ed3\u679c", pill = true),
            CapsuleView.Shown(CapsuleKind.Failed, "\u6ca1\u529e\u6210 · \u70b9\u5f00\u770b\u539f\u56e0", pill = true),
            CapsuleView.Shown(CapsuleKind.Cancelled, "\u5df2\u505c\u6b62", pill = true),
            CapsuleView.Shown(CapsuleKind.NeedAnswer, "1 \u4ef6\u8981\u4f60\u5904\u7406 · \u5171 2 \u4ef6", count = 2, needCount = 1, pill = true),
        )) {
            view = v
            compose.onNodeWithText(v.text).assertIsDisplayed()
            compose.onNodeWithTag("capsule-ring", useUnmergedTree = true).assertDoesNotExist()
        }
        compose.onNodeWithTag("capsule").performClick()
        assertEquals(listOf("open"), clicks)
    }

    /** \u5c55\u5f00\u3001\u7f29\u56de:\u540c\u4e00\u5757\u5e95\u6362\u5bbd\u5ea6,\u7f29\u56de\u540e\u662f\u4e00\u9897\u90a3\u4e48\u5bbd\u3002 */
    @Test fun pillShrinksBackToBall() {
        var view by mutableStateOf(CapsuleView.Shown(CapsuleKind.Done, "\u529e\u597d\u4e86 · \u70b9\u5f00\u770b\u7ed3\u679c", pill = true))
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) { CapsuleContent(view, {}, {}, {}, side = DockSide.Left) }
        }
        val wide = compose.onNodeWithTag("capsule").getBoundsInRoot().width
        view = view.copy(pill = false)
        compose.waitForIdle()
        val ball = compose.onNodeWithTag("capsule-ball").getBoundsInRoot()
        assertTrue("ball should be narrower: ${ball.width} vs $wide", ball.width < wide)
        assertEquals(ball.height.value, ball.width.value, 1f)
        compose.onNodeWithTag("capsule-badge", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun handedOverBarHasStopAndHandBack() {
        show(CapsuleView.Shown(CapsuleKind.HandedOver, CapsuleModel.HANDED_OVER, detail = "\u4ed8\u6b3e · \u5f04\u597d\u540e\u70b9\u53f3\u8fb9", runKey = "a"))
        compose.onNodeWithTag("capsule-bar").assertIsDisplayed()
        compose.onNodeWithText("\u4ed8\u6b3e · \u5f04\u597d\u540e\u70b9\u53f3\u8fb9").assertIsDisplayed()
        compose.onNodeWithText(CapsuleCopy.STOP).performClick()
        compose.onNodeWithText("\u5904\u7406\u597d\u4e86").performClick()
        assertEquals(listOf("stop", "back"), clicks)
    }

    /** \u540c\u4e00\u6bb5([CapsuleView.Shown.widthEpoch] \u4e0d\u53d8)\u91cc\u6362\u6210\u77ed\u53e5,\u80f6\u56ca\u4e0d\u53d8\u7a84;\u6362\u4e86\u4e00\u6bb5\u624d\u91cd\u65b0\u5b9a\u5bbd\u3002 */
    @Test fun widthOnlyGrowsWithinEpoch() {
        var view by mutableStateOf(CapsuleView.Shown(CapsuleKind.NeedAnswer, "Orbit \u95ee\u4f60\uff1a\u8981\u4e09\u5bb6\u5e97\u91cc\u54ea\u4e00\u5bb6\u7684", pill = true, widthEpoch = 1))
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) { CapsuleContent(view, {}, {}, {}) }
        }
        val wide = compose.onNodeWithTag("capsule").getBoundsInRoot().width
        view = view.copy(text = "\u77ed")
        compose.onNodeWithTag("capsule").assertWidthIsAtLeast(wide)
        view = view.copy(widthEpoch = 2)
        compose.waitForIdle()
        val narrow = compose.onNodeWithTag("capsule").getBoundsInRoot().width
        assertTrue("new epoch should re-fit: $narrow vs $wide", narrow < wide)
    }

    /** \u4e00\u9897\u6de1\u4e0b\u53bb\u65f6\u5916\u5708\u548c\u89d2\u6807\u7167\u6837\u5728;\u8bfb\u5c4f\u65f6\u80fd\u300c\u79fb\u5230\u5c4f\u5e55\u53e6\u4e00\u8fb9\u300d\u3002 */
    @Test fun fadedBallKeepsMarksAndOffersSwapSide() {
        var swapped = 0
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) {
                CapsuleContent(
                    CapsuleView.Shown(CapsuleKind.Running, "\u5728\u641c", count = 2), {}, {}, {},
                    alpha = CapsuleFade.BALL, onSwapSide = { swapped++ },
                )
            }
        }
        compose.onNodeWithTag("capsule-ring", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("capsule-count", useUnmergedTree = true).assertIsDisplayed()
        val actions = compose.onNodeWithTag("capsule-ball").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        compose.runOnIdle { actions.first { it.label == CapsuleCopy.SWAP_SIDE }.action() }
        assertEquals(1, swapped)
    }

    /** \u8bfb\u5c4f\u65f6\u591a\u4e00\u4e2a\u300c\u8bf4\u8bdd\u300d\u4ee3\u66ff\u957f\u6309;\u957f\u6309\u8bf4\u8bdd\u4e2d\u80f6\u56ca\u4eae\u84dd\u8fb9\u3002 */
    @Test fun talkActionAndHoldingRing() {
        var talked = 0
        compose.setContent {
            OrbitTheme(dark = false, reduceMotion = true) {
                CapsuleContent(
                    CapsuleView.Shown(CapsuleKind.Idle, ""), {}, {}, {},
                    holding = true, onTalk = { talked++ }, talkLabel = "\u8bf4\u8bdd",
                )
            }
        }
        compose.onNodeWithTag("capsule-holding", useUnmergedTree = true).assertIsDisplayed()
        val actions = compose.onNodeWithTag("capsule-ball").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        compose.runOnIdle { actions.first { it.label == "\u8bf4\u8bdd" }.action() }
        assertEquals(1, talked)
    }
}
