package com.orbit.assistant.browser.ui

import com.orbit.assistant.ChineseUi
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orbit.assistant.browser.AddressInput
import com.orbit.assistant.browser.BrowserPage
import com.orbit.assistant.browser.BrowserTab
import com.orbit.assistant.browser.FavoriteSite
import com.orbit.assistant.browser.PageBookmark
import com.orbit.assistant.browser.FindState
import com.orbit.assistant.browser.RecentItem
import com.orbit.assistant.browser.RecentPage
import com.orbit.assistant.browser.SearchEngine
import com.orbit.assistant.browser.SiteLook
import com.orbit.assistant.browser.SiteLooks
import com.orbit.assistant.browser.StartPageModel
import com.orbit.assistant.settings.Prerequisites
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.orbit.assistant.voice.ui.nameOf

/** \u4fa7\u680f\u7684\u300c\u6d4f\u89c8\u5668\u300d\u5165\u53e3;\u8d77\u59cb\u9875\u7684\u51e0\u6bb5(\u641c\u7d22\u3001\u5e38\u7528\u7f51\u7ad9\u3001\u6574\u7406\u3001\u6700\u8fd1\u6253\u5f00),\u7f51\u9875\u7684\u9876\u680f\u548c\u5de5\u5177\u680f\u3001\u300c\u66f4\u591a\u300d\u9762\u677f\u3001\u300c\u7ed9 Orbit \u767b\u5f55\u300d\u6a2a\u5e45\u3002 */
@RunWith(AndroidJUnit4::class)
class BrowserScreenTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val looks = mapOf("shop.example.com" to SiteLook("\u8d2d\u7269", 3, null), "example.org" to SiteLook("\u65b0\u95fb", 3, null))
    private val face = { host: String -> SiteLooks.faceOf(host, looks) { null } }
    private val sites = listOf(FavoriteSite("shop.example.com", true), FavoriteSite("news.example.org", false))
    private val recent = StartPageModel.recentRows(
        listOf(
            RecentPage(AddressInput.search("\u5468\u672b\u53bb\u54ea\u73a9"), "", 3_000),
            RecentPage("https://docs.example.net/guide", "\u4f7f\u7528\u6307\u5357", 2_000),
        ),
        nameOf = { face(it).name },
    )

    private fun start() {
        compose.setContent {
            OrbitTheme {
                BrowserStart(
                    sites, recent, face,
                    onBack = { calls += "back" },
                    onSubmit = { calls += "submit $it" },
                    onOpenUrl = { calls += "open $it" },
                    onOpenSite = { calls += "site ${it.host}" },
                    onRemoveSite = { calls += "remove ${it.host}" },
                    onAddHint = { calls += "add" },
                    tabsCount = 2,
                    onMenu = { calls += "menu" },
                    onHistory = { calls += "history" },
                    now = 3_000,
                )
            }
        }
    }

    @Test
    fun startPageShowsSearchSitesAndRecent() {
        start()
        compose.onNodeWithText(BROWSER_SEARCH_HINT).assertIsDisplayed()
        compose.onNodeWithText(tr(R.string.browser_engine_note, SearchEngine.Bing.displayName)).assertIsDisplayed()
        compose.onNodeWithText("\u5e38\u7528\u7f51\u7ad9").assertIsDisplayed()
        compose.onNodeWithText(BROWSER_LOGIN_LEGEND).assertIsDisplayed()
        compose.onAllNodesWithTag("browser-site-logged-in", useUnmergedTree = true).fetchSemanticsNodes().let { assertEquals(1, it.size) }
        compose.onNodeWithText("\u6700\u8fd1\u6253\u5f00").assertIsDisplayed()
        compose.onNodeWithText("\u641c\u7d22\uff1a\u5468\u672b\u53bb\u54ea\u73a9").assertIsDisplayed()
        compose.onNodeWithText("\u4f7f\u7528\u6307\u5357").performClick()
        compose.onNodeWithText("\u5168\u90e8").performClick()
        compose.onNodeWithText("\u6dfb\u52a0").performClick()
        assertEquals(listOf("open https://docs.example.net/guide", "history", "add"), calls)
    }

    @Test
    fun engineNoteOpensTheEnginePicker() {
        start()
        compose.onNodeWithTag("browser-engine").performClick()
        compose.onNodeWithTag("browser-engine-picker").assertIsDisplayed()
        compose.onNodeWithText("\u8c37\u6b4c").assertIsDisplayed()
    }

    @Test
    fun typingShowsSuggestions() {
        start()
        compose.onNodeWithTag("browser-search").performTextInput("\u5468\u672b")
        compose.onNodeWithTag("browser-suggestions").assertIsDisplayed()
        compose.onNodeWithText("\u641c\u7d22\u300c\u5468\u672b\u300d").assertIsDisplayed()
        compose.onNodeWithText("\u641c\u7d22\uff1a\u5468\u672b\u53bb\u54ea\u73a9").performClick()
        assertEquals(listOf("open ${AddressInput.search("\u5468\u672b\u53bb\u54ea\u73a9")}"), calls)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun keyboardGoAndEnterSubmitTheSearch() {
        start()
        compose.onNodeWithTag("browser-search").performTextInput("weather")
        compose.onNodeWithTag("browser-search").performImeAction()
        compose.onNodeWithTag("browser-search").performTextInput("\u5929\u6c14")
        compose.onNodeWithTag("browser-search").performKeyInput { pressKey(Key.Enter) }
        assertEquals(listOf("submit weather", "submit \u5929\u6c14"), calls)
    }

    @Test
    fun editModeRemovesAndFinishes() {
        start()
        compose.onNodeWithText("\u6574\u7406").performClick()
        compose.onNodeWithText("\u6574\u7406\u5e38\u7528\u7f51\u7ad9").assertIsDisplayed()
        compose.onNodeWithContentDescription("\u79fb\u9664\u8d2d\u7269", useUnmergedTree = true).performClick()
        compose.onNodeWithText("\u5b8c\u6210").performClick()
        compose.onNodeWithText("\u6d4f\u89c8\u5668").assertIsDisplayed()
        assertEquals("remove shop.example.com", calls.first())
    }

    @Test
    fun longPressEntersEditMode() {
        start()
        compose.onAllNodesWithTag("browser-sites")[0].performTouchInput { longClick(center.copy(x = width / 8f, y = 40f)) }
        compose.onNodeWithText("\u6574\u7406\u5e38\u7528\u7f51\u7ad9").assertIsDisplayed()
    }

    @Test
    fun pageBarAndToolbar() {
        val page = BrowserPage("https://shop.example.com/", "\u8d2d\u7269", 40, loading = true, canBack = false, canForward = false, desktop = true)
        compose.setContent {
            OrbitTheme {
                Column {
                    BrowserPageBar(page, face("shop.example.com"), onClose = { calls += "close" }, onSubmit = {}, onReload = {}, onStop = { calls += "stop" })
                    BrowserToolbar(page, onBackPage = {}, onForward = {}, onHome = { calls += "home" }, onShare = { calls += "share" }, onMore = { calls += "more" })
                }
            }
        }
        compose.onNodeWithText(BROWSER_DESKTOP_TAG).assertIsDisplayed()
        compose.onNodeWithTag("browser-progress").assertIsDisplayed()
        compose.onNodeWithContentDescription("\u8fd4\u56de").assertIsNotEnabled()
        compose.onNodeWithContentDescription("\u505c\u6b62").performClick()
        compose.onNodeWithContentDescription("\u8d77\u59cb\u9875").performClick()
        compose.onNodeWithContentDescription("\u5206\u4eab").performClick()
        compose.onNodeWithContentDescription("\u66f4\u591a").performClick()
        compose.onNodeWithTag("browser-address-pill").performClick()
        compose.onNodeWithText("\u53d6\u6d88").assertIsDisplayed()
        assertEquals(listOf("stop", "home", "share", "more"), calls)
    }

    @Test
    fun moreSheetOffersSiteActions() {
        compose.setContent {
            OrbitTheme {
                BrowserMoreSheet(
                    face("shop.example.com"), "shop.example.com", favorite = false, desktop = false,
                    onDismiss = { calls += "dismiss" }, onReload = {}, onCopy = { calls += "copy" }, onOpenOutside = {},
                    onToggleFavorite = { calls += "fav" }, onToggleDesktop = { calls += "desktop" },
                )
            }
        }
        compose.onNodeWithText("\u590d\u5236\u94fe\u63a5").assertIsDisplayed()
        compose.onNodeWithText("\u5728\u5176\u4ed6\u6d4f\u89c8\u5668\u91cc\u6253\u5f00").assertIsDisplayed()
        compose.onNodeWithText("\u52a0\u5165\u5e38\u7528\u7f51\u7ad9").assertIsDisplayed()
        compose.onNodeWithText("\u8fd9\u4e2a\u7f51\u7ad9\u4e0b\u6b21\u4e5f\u7528\u7535\u8111\u7248").assertIsDisplayed()
        compose.onNodeWithText("\u6362\u6210\u7535\u8111\u7248").performClick()
        assertEquals(listOf("dismiss", "desktop"), calls)
    }

    @Test
    fun bookmarksSheetOpensInEditModeAndRemoves() {
        val items = listOf(PageBookmark("https://shop.example.com/item/1", "\u8d2d\u7269\u9875", 1_000))
        compose.setContent {
            OrbitTheme {
                BookmarksSheet(
                    items, face,
                    onDismiss = {}, onOpen = { calls += "open ${it.url}" },
                    onRemove = { calls += "remove ${it.url}" }, onRename = { _, _ -> },
                )
            }
        }
        compose.onNodeWithText("\u8d2d\u7269\u9875").assertIsDisplayed()
        compose.onNodeWithText("\u6574\u7406").performClick()
        compose.onNodeWithContentDescription("\u79fb\u9664\u8d2d\u7269\u9875", useUnmergedTree = true).performClick()
        assertEquals(listOf("remove https://shop.example.com/item/1"), calls)
    }

    @Test
    fun tabsSheetSelectsClosesAndOpensNew() {
        compose.setContent {
            OrbitTheme {
                TabsSheet(
                    listOf(BrowserTab("t1", "A", "https://a.example.com/", "a.example.com", active = true)),
                    onDismiss = {}, onSelect = { calls += "select $it" }, onClose = { calls += "close $it" }, onNew = { calls += "new" },
                )
            }
        }
        compose.onNodeWithText("A").performClick()
        compose.onNodeWithContentDescription("\u5173\u95ed\u6807\u7b7e\u9875", useUnmergedTree = true).performClick()
        compose.onNodeWithText("\u65b0\u5efa\u6807\u7b7e\u9875").performClick()
        assertEquals(listOf("select t1", "close t1", "new"), calls)
    }

    @Test
    fun historySheetRemovesInEditMode() {
        val pages = listOf(RecentItem("https://a.example.com/", "A", "a.example.com", null, false, 1_000))
        compose.setContent {
            OrbitTheme {
                HistorySheet(
                    pages, now = 2_000, onDismiss = {}, onOpen = { calls += "open ${it.url}" },
                    onRemove = { calls += "remove ${it.url}" }, onClear = { calls += "clear" },
                )
            }
        }
        compose.onNodeWithText("\u6574\u7406").performClick()
        compose.onNodeWithContentDescription("\u79fb\u9664A", useUnmergedTree = true).performClick()
        assertEquals(listOf("remove https://a.example.com/"), calls)
    }

    @Test
    fun clearDataSheetClearsTheSelectedKinds() {
        compose.setContent { OrbitTheme { ClearDataSheet({}) { h, s, c -> calls += "clear $h $s $c" } } }
        compose.onNodeWithText("\u6e05\u9664").performClick()
        assertEquals(listOf("clear true true true"), calls)
    }

    @Test
    fun findBarShowsTheCurrentMatch() {
        compose.setContent { OrbitTheme { BrowserFindBar(FindState(active = true, query = "a", matches = 3, index = 2), {}, {}, {}, {}) } }
        compose.onNodeWithText("2/3").assertIsDisplayed()
    }

    @Test
    fun loginBannerConfirms() {
        compose.setContent { OrbitTheme { LoginBanner(desktop = true, onDone = { calls += "done" }) } }
        compose.onNodeWithTag("browser-login-banner").assertIsDisplayed()
        compose.onNodeWithText(BROWSER_LOGIN_DONE).performClick()
        assertEquals(listOf("done"), calls)
    }

    @Test
    fun siteTileFallsBackToInitial() {
        compose.setContent { OrbitTheme { SiteTile(face("news.example.org"), 54.dp, RoundedCornerShape(16.dp), OrbitType.Title) } }
        compose.onNodeWithText("\u65b0").assertIsDisplayed()
    }
}
