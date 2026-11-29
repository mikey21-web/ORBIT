package com.orbit.assistant.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.R
import com.orbit.assistant.i18n.AppLanguage

/**
 * \u754c\u9762\u6d4b\u8bd5\u7684\u51e0\u4e2a\u6b65\u9aa4,\u4e0d\u4f9d\u8d56\u524d\u4e00\u4e2a\u6d4b\u8bd5\u7559\u4e0b\u7684\u72b6\u6001:\u6bcf\u4e2a\u6d4b\u8bd5\u7684\u6d3b\u52a8\u662f\u65b0\u5f00\u7684,\u4f46\u4e0a\u4e00\u4e2a\u6d4b\u8bd5\u7684\u7a97\u53e3(\u6d3b\u52a8\u3001\u5f39\u7a97)
 * \u9000\u573a\u9700\u8981\u65f6\u95f4\u3002\u70b9\u4e4b\u524d\u5148\u7b49\u8fd9\u4e00\u4e2a\u6d4b\u8bd5\u8981\u70b9\u7684\u4e1c\u897f\u771f\u7684\u51fa\u73b0\u5728\u5c4f\u4e0a\u3001\u53ea\u6709\u4e00\u4e2a,\u70b9\u7684\u5c31\u4e0d\u4f1a\u662f\u65e7\u7a97\u53e3\u91cc\u7684\u6216\u8fd8\u6ca1\u6446\u597d\u7684\u3002
 */
internal fun ComposeContentTestRule.awaitOne(text: String, inDialog: Boolean = false, timeoutMs: Long = 5_000): SemanticsNodeInteraction {
    val matcher = if (inDialog) hasText(text) and hasAnyAncestor(isDialog()) else hasText(text)
    waitUntil(timeoutMs) { onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().size == 1 }
    return onNode(matcher, useUnmergedTree = true)
}

/** \u5f39\u7a97\u91cc\u7684\u6309\u94ae:\u7b49\u5f39\u7a97\u51fa\u73b0\u518d\u70b9\u3002 */
internal fun ComposeContentTestRule.clickInDialog(text: String) {
    awaitOne(text, inDialog = true).performClick()
    waitForIdle()
}

/**
 * \u5728\u5bf9\u8bdd\u9875\u8f93\u5165\u6846\u91cc\u5199\u4e0b [text] \u518d\u70b9\u53d1\u9001\u3002\u53d1\u9001\u8d70\u6309\u94ae\u81ea\u5df1\u7684\u70b9\u51fb\u52a8\u4f5c,\u4e0d\u6309\u5c4f\u5e55\u5750\u6807\u70b9:\u5199\u5b57\u65f6\u8f93\u5165\u6846\u62ff\u5230\u7126\u70b9\u3001\u8f93\u5165\u6cd5\u5f00\u59cb\u5f39\u8d77,
 * \u8f93\u5165\u680f\u8ddf\u7740\u952e\u76d8\u5f80\u4e0a\u8d70;\u6309\u5750\u6807\u70b9\u7684\u90a3\u4e00\u4e0b\u53d6\u7684\u662f\u52a8\u753b\u9014\u4e2d\u7684\u4f4d\u7f6e,\u5e38\u843d\u5728\u8f93\u5165\u680f\u5916\u9762——\u6ca1\u70b9\u5230\u53d1\u9001,
 * \u8fd8\u88ab\u5f53\u6210\u300c\u5728\u8f93\u5165\u533a\u5916\u70b9\u4e86\u4e00\u4e0b\u300d\u6536\u8d77\u4e86\u952e\u76d8,\u5b57\u7559\u5728\u6846\u91cc,\u4efb\u52a1\u6ca1\u5f00\u59cb\u3002\u6309\u94ae\u540d\u6309 App \u5f53\u524d\u7684\u754c\u9762\u8bed\u8a00\u53d6\u3002
 */
internal fun ComposeContentTestRule.typeAndSend(text: String) {
    onNode(hasSetTextAction()).performTextInput(text)
    onNodeWithContentDescription(appString(R.string.chat_send)).performSemanticsAction(SemanticsActions.OnClick)
    waitForIdle()
}

/** \u6309 App \u5f53\u524d\u754c\u9762\u8bed\u8a00\u53d6\u7684\u6587\u5b57\u3002 */
internal fun appString(id: Int): String =
    AppLanguage.resources(InstrumentationRegistry.getInstrumentation().targetContext).getString(id)
