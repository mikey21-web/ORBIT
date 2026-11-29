package com.orbit.assistant.mcp

import com.orbit.assistant.settings.McpSettings
import com.orbit.assistant.settings.McpUsbSettings
import com.orbit.assistant.settings.RelaySettings

/**
 * \u5c40\u57df\u7f51\u548c USB \u5171\u7528\u7684\u672c\u5730\u76d1\u542c:\u5c40\u57df\u7f51\u5f00\u7740\u5c31\u7ed1\u6240\u6709\u7f51\u5361,\u53ea\u6709 USB \u5f00\u7740\u5c31\u53ea\u7ed1\u56de\u73af\u3002
 * \u8fdc\u7a0b\u7f51\u5173\u7528\u72ec\u7acb\u7684\u51fa\u7ad9\u901a\u9053,\u4e0d\u6539\u53d8\u672c\u5730\u76d1\u542c\u8303\u56f4;\u4e09\u4e2a\u5f00\u5173\u5404\u7ba1\u5404\u7684,\u901a\u77e5\u300c\u5173\u95ed\u300d\u4f1a\u4e00\u8d77\u5173\u95ed\u3002
 * \u4e0d\u78b0\u5b89\u5353\u63a5\u53e3,\u5728\u7535\u8111\u4e0a\u6d4b\u3002
 */
object McpModes {
    /** \u7535\u8111\u7ecf adb \u6253\u5f00 USB \u65b9\u5f0f(`am start-foreground-service -a`)\u3002 */
    const val ACTION_USB_ON = "com.orbit.assistant.mcp.USB_ON"
    /** \u7535\u8111\u7ecf adb \u5173\u6389 USB \u65b9\u5f0f\u3002 */
    const val ACTION_USB_OFF = "com.orbit.assistant.mcp.USB_OFF"
    /** \u901a\u77e5\u4e0a\u7684\u300c\u5173\u95ed\u300d:\u672c\u5730\u76d1\u542c\u548c\u8fdc\u7a0b\u901a\u9053\u90fd\u5173\u3002 */
    const val ACTION_TURN_OFF = "com.orbit.assistant.mcp.TURN_OFF"

    enum class Listen { Off, LoopbackOnly, PrivateNetworks }

    fun listen(network: Boolean, usb: Boolean): Listen = when {
        network -> Listen.PrivateNetworks
        usb -> Listen.LoopbackOnly
        else -> Listen.Off
    }

    /** \u670d\u52a1\u6536\u5230\u7684\u52a8\u4f5c\u6539\u54ea\u4e2a\u5f00\u5173;\u522b\u7684\u52a8\u4f5c(\u542b\u6ca1\u6709\u52a8\u4f5c)\u4e0d\u6539,\u53ea\u6309\u5f00\u5173\u73b0\u72b6\u6765\u3002 */
    fun apply(action: String?, network: McpSettings, usb: McpUsbSettings, relay: RelaySettings? = null) {
        when (action) {
            ACTION_USB_ON -> usb.enable()
            ACTION_USB_OFF -> usb.disable()
            ACTION_TURN_OFF -> {
                try { network.setEnabled(false) }
                finally { try { usb.disable() } finally { relay?.setEnabled(false) } }
            }
        }
    }
}
