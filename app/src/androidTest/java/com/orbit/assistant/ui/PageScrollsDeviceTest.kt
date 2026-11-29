package com.orbit.assistant.ui

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.PageScaffold
import com.orbit.assistant.ui.components.PageScrolls
import com.orbit.assistant.ui.components.PlainListTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * \u5728\u4e00\u5904\u5207\u9875\u663e\u793a\u7684\u9875\u9762\u4ece\u5b50\u9875\u56de\u6765\u505c\u5728\u539f\u6765\u7684\u4f4d\u7f6e:\u548c\u8bbe\u7f6e\u9875\u4e00\u4e2a\u7ed3\u6784,\u5207\u9875\u7684\u4e00\u65b9\u6301\u6709 [PageScrolls],\u5404\u9875\u4ece\u91cc\u9762\u53d6\u81ea\u5df1\u7684\u3002
 * \u5217\u8868\u9875\u7684\u884c\u90fd\u5e26\u8bf4\u660e:\u7b80\u7ea6\u5217\u8868\u91cc\u8bf4\u660e\u6536\u5230\u5361\u7247\u4e0b\u9762\u5f53\u811a\u6ce8,\u665a\u4e00\u5e27\u624d\u51fa\u6765,\u9875\u9762\u9996\u5e27\u504f\u77ee,\u505c\u5728\u5e95\u90e8\u9644\u8fd1\u65f6\u5e26\u7740\u7684\u4f4d\u7f6e\u4f1a\u88ab\u622a\u77ed\u3002
 */
@RunWith(AndroidJUnit4::class)
class PageScrollsDeviceTest {
    @get:Rule val compose = createComposeRule()

    private enum class Page { List, Child }

    private var page by mutableStateOf(Page.List)

    @Before fun startOnTheList() {
        page = Page.List
    }

    private fun show(scrolls: @Composable () -> PageScrolls) {
        compose.setContent { Screens(scrolls()) }
    }

    @Composable private fun Screens(scrolls: PageScrolls) {
        PlainListTheme {
            when (page) {
                Page.List -> PageScaffold("\u5217\u8868", onBack = {}, scrollState = scrolls.of(Page.List)) {
                    GroupCard {
                        repeat(ROWS) { i ->
                            key(i) { ListRow(null, "\u7b2c $i \u884c", note = "\u7b2c $i \u884c\u7684\u8bf4\u660e", onClick = { page = Page.Child }) }
                        }
                    }
                    Text("\u5217\u8868\u7ed3\u5c3e", Modifier.testTag("end"))
                }
                Page.Child -> PageScaffold("\u5b50\u9875", onBack = { page = Page.List }) {
                    TextButton(onClick = { page = Page.List }) { Text("\u8fd4\u56de\u5217\u8868") }
                }
            }
        }
    }

    /** \u8fd9\u4e00\u884c\u7684\u5c4f\u5e55\u7eb5\u5750\u6807\u3002\u6eda\u51fa\u5c4f\u5e55\u7684\u884c\u88ab\u88c1\u526a\u540e\u5750\u6807\u662f 0,\u6240\u4ee5\u5148\u786e\u8ba4\u5b83\u771f\u5728\u5c4f\u5e55\u91cc,\u514d\u5f97\u4e24\u8fb9\u90fd\u662f 0 \u7a7a\u8fc7\u3002 */
    private fun topOf(row: String): Float =
        compose.awaitOne(row).fetchSemanticsNode().boundsInRoot.top.also { assertTrue("$row \u8981\u5728\u5c4f\u5e55\u91cc", it > 0f) }

    private fun roundTrip(row: String) {
        val before = topOf(row)
        compose.awaitOne(row).performClick()
        compose.awaitOne("\u8fd4\u56de\u5217\u8868").assertIsDisplayed()
        compose.awaitOne("\u8fd4\u56de\u5217\u8868").performClick()
        compose.waitForIdle()
        assertEquals(before, topOf(row), 1f)
    }

    // \u505c\u5728\u6700\u5e95:\u8fd4\u56de\u7684\u9996\u5e27\u5361\u7247\u811a\u6ce8\u8fd8\u6ca1\u51fa\u6765,\u5e26\u7740\u7684\u4f4d\u7f6e\u88ab\u504f\u5c0f\u7684\u4e0a\u9650\u622a\u77ed,\u8981\u7b49\u4e0a\u9650\u957f\u56de\u6765\u518d\u653e\u56de\u53bb
    @Test fun aPageScrolledToTheBottomComesBackWhereItWas() {
        show { PageScrolls() }
        compose.onNodeWithTag("end").performScrollTo()
        compose.waitForIdle()
        roundTrip("\u7b2c ${ROWS - 1} \u884c")
    }

    @Test fun aPageScrolledToTheMiddleComesBackWhereItWas() {
        show { PageScrolls() }
        compose.awaitOne("\u7b2c ${ROWS / 2} \u884c").performScrollTo()
        compose.waitForIdle()
        roundTrip("\u7b2c ${ROWS / 2} \u884c")
    }

    // \u6362\u754c\u9762\u8bed\u8a00\u3001\u8fdb\u7a0b\u88ab\u56de\u6536\u540e\u9875\u9762\u91cd\u5efa:\u4f4d\u7f6e\u7ecf PageScrolls.Saver \u5b58\u4e0b\u6765,\u91cd\u5efa\u540e\u63a5\u4e0a\u3002\u505c\u5728\u5e95\u90e8,\u91cd\u5efa\u7684\u9996\u5e27\u540c\u6837\u88ab\u622a\u77ed
    @Test fun positionsComeBackAfterThePageIsRebuilt() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { Screens(rememberSaveable(saver = PageScrolls.Saver) { PageScrolls() }) }
        compose.onNodeWithTag("end").performScrollTo()
        compose.waitForIdle()
        val row = "\u7b2c ${ROWS - 1} \u884c"
        val before = topOf(row)

        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()

        assertEquals(before, topOf(row), 1f)
    }

    private companion object {
        /** \u591f\u957f,\u624b\u673a\u7ad6\u5c4f\u4e0a\u8981\u6eda\u597d\u51e0\u5c4f\u3002 */
        const val ROWS = 30
    }
}
