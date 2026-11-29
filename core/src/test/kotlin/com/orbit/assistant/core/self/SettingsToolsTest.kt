package com.orbit.assistant.core.self

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.tool.FakeScreen
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u770b\u8bbe\u7f6e\u662f\u53ea\u8bfb\u7684\u4e00\u4ef6,\u6539\u8bbe\u7f6e\u662f\u4f1a\u5199\u7684\u53e6\u4e00\u4ef6;\u7528\u6237\u6ca1\u5141\u8bb8\u65f6\u4e24\u4ef6\u90fd\u4e0d\u51fa\u73b0\u3002 */
class SettingsToolsTest {
    private val values = mutableMapOf("appearance" to "system")
    private val port = object : SelfConfig {
        override fun options() = listOf(SelfConfig.Option("appearance", "\u5916\u89c2", values.getValue("appearance"), listOf("system", "light", "dark")))
        override fun set(key: String, value: String): String? {
            if (key != "appearance" || value !in listOf("system", "light", "dark")) return "no"
            values[key] = value; return null
        }
    }

    @Test fun notOfferedUnlessTheUserAllowsIt() {
        val names = toolDispatcher(FakeScreen()).definitions().map { it.name }
        assertFalse(names.any { it.startsWith("settings_") })
        val allowed = toolDispatcher(FakeScreen(), selfConfig = port).definitions().map { it.name }
        assertTrue(SETTINGS_LIST in allowed && SETTINGS_SET in allowed)
    }

    @Test fun listingIsAReadAndChangingIsNot() = runTest {
        val d = toolDispatcher(FakeScreen(), selfConfig = port)
        val list = d.executeRead(Part.ToolCall("l", SETTINGS_LIST, "{}")).content.toString()
        assertTrue(list, list.contains("\"key\":\"appearance\"") && list.contains("\"dark\""))
        val set = d.executeRead(Part.ToolCall("s", SETTINGS_SET, """{"key":"appearance","value":"dark"}""")).content.toString()
        assertTrue(set, set.contains("not_a_read"))
        assertEquals("system", values["appearance"])
    }
}
