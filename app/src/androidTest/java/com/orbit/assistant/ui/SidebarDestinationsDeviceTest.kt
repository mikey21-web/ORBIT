package com.orbit.assistant.ui

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.R
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import com.orbit.assistant.settings.ui.models.edit

/** \u5728\u5c55\u5f00\u7684\u8bbe\u5907\u4e0a\u9a8c\u8bc1\u771f\u5b9e\u4fa7\u680f\u5165\u53e3\u3001\u9875\u9762\u5e03\u5c40\u3001\u7cfb\u7edf\u8fd4\u56de\u548c\u804a\u5929\u8349\u7a3f\u3002 */
class SidebarDestinationsDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val preferences = listOf("onboarding" to "model_setup_done", "phone_setup" to "guide_seen", "app_language" to "language_prompted")
    private var saved = emptyList<Boolean?>()
    @get:Rule(order = 0) val setup = object : ExternalResource() {
        override fun before() {
            assumeTrue(context.resources.configuration.let { it.screenWidthDp >= 640 && it.screenHeightDp >= 480 })
            saved = preferences.map { (file, key) ->
                context.getSharedPreferences(file, Context.MODE_PRIVATE).let { if (it.contains(key)) it.getBoolean(key, false) else null }
            }
            preferences.forEach { (file, key) -> context.getSharedPreferences(file, Context.MODE_PRIVATE).edit().putBoolean(key, true).commit() }
        }
        override fun after() {
            preferences.forEachIndexed { index, (file, key) ->
                context.getSharedPreferences(file, Context.MODE_PRIVATE).edit().apply {
                    saved[index]?.let { putBoolean(key, it) } ?: remove(key)
                }.commit()
            }
        }
    }
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    private fun open(label: Int) {
        compose.onNode((hasText(context.getString(label)) or hasContentDescription(context.getString(label))) and hasAnyAncestor(hasTestTag("drawer"))).performClick()
        compose.onNodeWithTag("permanent-navigation").assertIsDisplayed()
        val navigation = compose.onNodeWithTag("permanent-navigation").fetchSemanticsNode().boundsInRoot
        val detail = compose.onNodeWithTag("navigation-detail").fetchSemanticsNode().boundsInRoot
        assertTrue("detail must stay beside the sidebar", detail.left >= navigation.right && detail.width > 0)
    }

    @Test fun sidebarPagesStayBesideNavigationAndBackRestoresChatDraft() {
        compose.runOnUiThread { (context.applicationContext as OrbitApp).chat.newConversation() }
        compose.onNodeWithTag("composer-field").performTextReplacement("\u4fdd\u7559\u8fd9\u6bb5\u6298\u53e0\u5c4f\u8349\u7a3f")
        open(R.string.drawer_browser)
        compose.onNodeWithTag("browser-search").assertIsDisplayed()
        // \u65cb\u8f6c\u5230\u7a84\u7a97\u53e3\u540e\u53ea\u663e\u793a\u529f\u80fd\u9875\uff0c\u56de\u5230\u5bbd\u7a97\u53e3\u65f6\u6062\u590d\u4fa7\u680f\u4e14\u4ecd\u505c\u7559\u5728\u6d4f\u89c8\u5668\u3002
        compose.runOnUiThread { compose.activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag("permanent-navigation")).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("browser-search").assertIsDisplayed()
        compose.runOnUiThread { compose.activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag("permanent-navigation")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("browser-search").assertIsDisplayed()
        // \u9996\u5e27\u51fa\u73b0\u4e0d\u4ee3\u8868\u65b0 Activity \u5df2\u6062\u590d\uff1b\u7b49\u7cfb\u7edf\u8fd4\u56de\u56de\u8c03\u6062\u590d\u540e\u518d\u53d1\u9001\u771f\u5b9e\u8fd4\u56de\u952e\u3002
        compose.waitUntil(10_000) { compose.activity.lifecycle.currentState == androidx.lifecycle.Lifecycle.State.RESUMED }
        instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.onNodeWithTag("composer-field").assertTextEquals("\u4fdd\u7559\u8fd9\u6bb5\u6298\u53e0\u5c4f\u8349\u7a3f")
        compose.onNodeWithTag("permanent-navigation").assertIsDisplayed()
        // \u5728\u529f\u80fd\u9875\u70b9\u65b0\u5bf9\u8bdd\u4e5f\u5fc5\u987b\u56de\u5230\u53f3\u4fa7\u804a\u5929\uff0c\u800c\u4e0d\u662f\u53ea\u6539\u9690\u85cf\u7684 ViewModel\u3002
        open(R.string.drawer_browser)
        open(R.string.chat_new)
        compose.onNodeWithTag("composer-field").assertIsDisplayed()
    }
}
