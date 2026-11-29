package com.orbit.assistant.cap.phone.shell

import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** \u771f\u7684 AccessibilityNodeInfo \u7ecf\u9002\u914d\u5c42\u5199\u51fa\u65f6,\u5bc6\u7801\u6846\u7684\u6587\u5b57\u548c\u63cf\u8ff0\u4e0d\u51fa\u73b0;\u666e\u901a\u6587\u5b57\u7167\u5e38\u4fdd\u7559\u3002 */
@RunWith(AndroidJUnit4::class)
class ScreenInspectDeviceTest {
    @Suppress("DEPRECATION") // obtain() \u5728 API 30 \u8d77\u6709\u6784\u9020\u65b9\u6cd5\u66ff\u4ee3,\u6700\u4f4e API 29 \u4ecd\u7528\u5b83
    private fun node(): AccessibilityNodeInfo = AccessibilityNodeInfo.obtain()

    @Test fun passwordFieldTextNeverLeavesTheAdapter() {
        val field = node().apply {
            isPassword = true
            text = "secret-value"
            contentDescription = "secret-description"
            className = "android.widget.EditText"
        }
        val json = ScreenInspectTree.node(A11yInspectNode(field), InspectBudget())!!
        assertFalse(json.toString().contains("secret-"))
        assertEquals(JsonNull, json["text"])
        assertEquals(JsonNull, json["description"])
        assertTrue(json.getValue("password").jsonPrimitive.boolean)
        assertEquals("android.widget.EditText", json.getValue("class").jsonPrimitive.content)
    }

    @Test fun readableTextIsKept() {
        val label = node().apply { text = "Example" }
        val budget = InspectBudget()
        val json = ScreenInspectTree.node(A11yInspectNode(label), budget)!!
        assertEquals("Example", json.getValue("text").jsonPrimitive.content)
        assertEquals(1, budget.nodes)
        assertFalse(budget.truncated)
    }
}
