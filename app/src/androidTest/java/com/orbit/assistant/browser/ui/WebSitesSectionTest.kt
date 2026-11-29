package com.orbit.assistant.browser.ui

import com.orbit.assistant.ChineseUi
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.cap.web.SiteEntry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.orbit.assistant.ui.awaitOne
import com.orbit.assistant.ui.clickInDialog

/** \u8bbe\u7f6e\u9875\u300c\u7f51\u7ad9\u767b\u5f55\u300d:\u5217\u8868\u3001\u5355\u7ad9\u9000\u51fa(\u5e26\u300c\u53ef\u80fd\u4ecd\u5728\u300d\u63d0\u793a)\u3001\u5168\u90e8\u9000\u51fa\u8981\u4e8c\u6b21\u786e\u8ba4\u3002 */
@RunWith(AndroidJUnit4::class)
class WebSitesSectionTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(open: ((String) -> Unit)? = { calls += "open $it" }) {
        compose.setContent {
            Column {
                WebSitesSection(
                    WebSitesState(
                        sites = listOf(SiteEntry("shop.example.com", 1_000, true), SiteEntry("news.example.org", 2_000, false)),
                        onOpenLogin = open,
                        onLogout = { calls += "logout $it"; 2 },
                        onLogoutAll = { calls += "all" },
                    ),
                )
            }
        }
    }

    @Test
    fun listsSitesAndDataNote() {
        show()
        compose.onNodeWithText("shop.example.com").assertIsDisplayed()
        compose.onNodeWithText("news.example.org").assertIsDisplayed()
        compose.onNodeWithText(WEB_DATA_NOTE).assertIsDisplayed()
    }

    @Test
    fun logoutOneSiteWarnsItMayPersist() {
        show()
        compose.awaitOne("shop.example.com").performClick()
        compose.clickInDialog("\u9000\u51fa\u8fd9\u4e2a\u7f51\u7ad9")
        assertEquals(listOf("logout shop.example.com"), calls)
        compose.onNodeWithText("\u5df2\u9000\u51fa shop.example.com\u3002$WEB_LOGOUT_PARTIAL").assertIsDisplayed()
    }

    @Test
    fun openLoginFromTheSiteDialog() {
        show()
        compose.awaitOne("news.example.org").performClick()
        compose.clickInDialog("\u6253\u5f00\u767b\u5f55")
        assertEquals(listOf("open news.example.org"), calls)
    }

    @Test
    fun logoutAllNeedsConfirmation() {
        show()
        compose.awaitOne("\u5168\u90e8\u9000\u51fa\u5e76\u6e05\u9664\u7f51\u9875\u6570\u636e").performClick()
        assertEquals(emptyList<String>(), calls)
        compose.clickInDialog("\u5168\u90e8\u9000\u51fa")
        assertEquals(listOf("all"), calls)
    }
}
