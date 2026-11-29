package com.orbit.assistant.settings

import com.orbit.assistant.mcp.McpModes
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.crypto.KeyGenerator

/** \u7ecf USB \u7684\u7535\u8111\u8fde\u63a5:\u5f00\u5173\u600e\u4e48\u53d8\u3001\u4ee4\u724c\u4f55\u65f6\u6362\u3001\u8fde\u63a5\u4fe1\u606f\u6587\u4ef6\u4f55\u65f6\u5199\u4f55\u65f6\u5220\u3001\u4e0d\u8de8\u91cd\u542f,\u548c\u5c40\u57df\u7f51\u90a3\u79cd\u4e92\u4e0d\u5f71\u54cd\u3002 */
class McpUsbSettingsTest {
    @get:Rule val tmp = TemporaryFolder()
    private var boot = "5"
    private val internal get() = tmp.root.resolve("settings")
    private val info get() = tmp.root.resolve("external/mcp-usb.json")
    private fun usb() = McpUsbSettings(internal, { boot }, { info })
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private fun network() = McpSettings(internal, AesGcmKeyCipher { key })

    @Test fun offByDefault() {
        val u = usb()
        assertFalse(u.enabled.value)
        assertNull(u.token())
        assertFalse(info.exists())
    }

    @Test fun enableTwiceKeepsTheTokenAndPublishWritesTheConnectionInfo() {
        val u = usb()
        val t = u.enable()
        assertTrue(t.length >= 40)
        assertEquals(t, u.enable())
        // \u6ca1\u5728\u76d1\u542c\u524d\u4e0d\u5199\u7ed9\u7535\u8111
        assertFalse(info.exists())
        u.publish(8765)
        val o = Json.parseToJsonElement(info.readText()).jsonObject
        assertEquals("http://127.0.0.1:8765/mcp", o["url"]!!.jsonPrimitive.content)
        assertEquals("Bearer $t", o["headers"]!!.jsonObject["Authorization"]!!.jsonPrimitive.content)
        assertEquals("5", o["boot"]!!.jsonPrimitive.content)
        // \u8fdb\u7a0b\u91cd\u542f(\u540c\u4e00\u6b21\u5f00\u673a)\u63a5\u7740\u5f00\u7740\u3001\u4ee4\u724c\u4e0d\u53d8
        val again = usb()
        assertTrue(again.enabled.value)
        assertEquals(t, again.token())
    }

    @Test fun disableDeletesTheFileAndTheNextEnableGetsANewToken() {
        val u = usb()
        val old = u.enable()
        u.publish(8765)
        u.disable()
        assertFalse(u.enabled.value)
        assertNull(u.token())
        assertFalse(info.exists())
        assertFalse(usb().enabled.value)
        assertNotEquals(old, u.enable())
    }

    @Test fun publishWhileOffWritesNothingAndUnpublishDeletes() {
        val u = usb()
        u.publish(8765)
        assertFalse(info.exists())
        u.enable()
        u.publish(8765)
        assertTrue(info.exists())
        u.unpublish()
        assertFalse(info.exists())
        assertTrue(u.enabled.value)
    }

    @Test fun doesNotSurviveARestartOfThePhone() {
        val u = usb()
        u.enable()
        u.publish(8765)
        boot = "6"
        val after = usb()
        assertFalse(after.enabled.value)
        assertNull(after.token())
        // \u4e0a\u6b21\u5f00\u673a\u7559\u4e0b\u7684\u8fde\u63a5\u4fe1\u606f\u4e5f\u6e05\u6389
        assertFalse(info.exists())
    }

    @Test fun unreadableStateMeansOff() {
        internal.mkdirs()
        internal.resolve("mcp-usb.json").writeText("{oops")
        assertFalse(usb().enabled.value)
    }

    @Test fun commandsFromTheComputerAndTheNotification() {
        val n = network()
        val u = usb()
        McpModes.apply(McpModes.ACTION_USB_ON, n, u)
        assertTrue(u.enabled.value)
        // \u6253\u5f00 USB \u4e0d\u4f1a\u6253\u5f00\u5c40\u57df\u7f51\u90a3\u79cd
        assertFalse(n.enabled.value)
        assertFalse(network().enabled.value)
        assertEquals(McpModes.Listen.LoopbackOnly, McpModes.listen(n.enabled.value, u.enabled.value))

        val t = u.token()
        McpModes.apply(McpModes.ACTION_USB_ON, n, u)
        assertEquals(t, u.token())
        // \u6ca1\u6709\u52a8\u4f5c(\u670d\u52a1\u88ab\u7cfb\u7edf\u91cd\u5efa)\u3001\u4e0d\u8ba4\u8bc6\u7684\u52a8\u4f5c:\u5f00\u5173\u4e0d\u53d8
        McpModes.apply(null, n, u)
        McpModes.apply("something.else", n, u)
        assertTrue(u.enabled.value)

        McpModes.apply(McpModes.ACTION_USB_OFF, n, u)
        assertFalse(u.enabled.value)
        assertEquals(McpModes.Listen.Off, McpModes.listen(n.enabled.value, u.enabled.value))

        // \u901a\u77e5\u4e0a\u7684\u300c\u5173\u95ed\u300d\u4e24\u79cd\u90fd\u5173
        n.setEnabled(true)
        u.enable()
        assertEquals(McpModes.Listen.PrivateNetworks, McpModes.listen(n.enabled.value, u.enabled.value))
        McpModes.apply(McpModes.ACTION_TURN_OFF, n, u)
        assertFalse(n.enabled.value)
        assertFalse(u.enabled.value)
    }

    @Test fun usbOffLeavesTheNetworkModeAlone() {
        val n = network()
        n.setEnabled(true)
        val token = n.token()
        val u = usb()
        u.enable()
        McpModes.apply(McpModes.ACTION_USB_OFF, n, u)
        assertTrue(n.enabled.value)
        assertEquals(token, n.token())
        assertEquals(McpModes.Listen.PrivateNetworks, McpModes.listen(n.enabled.value, u.enabled.value))
    }
}
