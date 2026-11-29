package com.orbit.assistant.core.mcp

import com.orbit.assistant.core.remote.RemoteHost
import com.orbit.assistant.core.remote.RemoteAccess
import com.orbit.assistant.core.remote.HttpRequest
import com.orbit.assistant.core.remote.HttpResponse
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Inet4Address
import java.net.InetAddress

/** \u7ecf USB \u7684\u7535\u8111\u8fde\u63a5:\u53ea\u7ed1\u56de\u73af\u3001\u56de\u73af\u6765\u7684\u624d\u8ba4 USB \u4ee4\u724c\u3001\u8fde\u63a5\u4fe1\u606f\u6587\u4ef6\u548c\u7535\u8111\u4e0a\u8dd1\u7684\u811a\u672c\u3002 */
class McpUsbTest {
    private fun req(token: String?, from: String) = HttpRequest(
        "POST", "/mcp", token?.let { mapOf("authorization" to "Bearer $it") }.orEmpty(), ByteArray(0), InetAddress.getByName(from),
    )

    private fun status(v: RemoteAccess.Verdict) = (v as? RemoteAccess.Verdict.Reject)?.status ?: 200

    @Test fun usbModeBindsIpv4LoopbackOnly() {
        val a = RemoteHost.bindAddress(allowAllInterfaces = false, port = 8765)
        assertTrue(a.address is Inet4Address)
        assertEquals("127.0.0.1", a.address.hostAddress)
        assertEquals(8765, a.port)
        // \u5c40\u57df\u7f51\u90a3\u79cd\u7ed1\u6240\u6709\u7f51\u5361
        assertTrue(RemoteHost.bindAddress(allowAllInterfaces = true, port = 8765).address.isAnyLocalAddress)
    }

    @Test fun usbTokenIsOnlyAcceptedFromLoopback() {
        val access = RemoteAccess({ null }, loopbackToken = { USB })
        assertEquals(200, status(access.check(req(USB, "127.0.0.1"))))
        assertEquals(401, status(access.check(req(USB, "192.168.1.20"))))
        assertEquals(401, status(access.check(req("wrong", "127.0.0.1"))))
        assertEquals(401, status(access.check(req(null, "127.0.0.1"))))
    }

    @Test fun bothTokensWorkWhenBothModesAreOn() {
        val access = RemoteAccess({ NET }, loopbackToken = { USB })
        assertEquals(200, status(access.check(req(NET, "192.168.1.20"))))
        assertEquals(200, status(access.check(req(NET, "127.0.0.1"))))
        assertEquals(200, status(access.check(req(USB, "127.0.0.1"))))
        // USB \u5173\u4e86:\u4ee4\u724c\u5f53\u573a\u4f5c\u5e9f
        val off = RemoteAccess({ NET }, loopbackToken = { null })
        assertEquals(401, status(off.check(req(USB, "127.0.0.1"))))
    }

    @Test fun usbTaskOwnerSurvivesTokenRotation() {
        var usb = USB
        val access = RemoteAccess({ NET }, loopbackToken = { usb })
        fun owner(token: String, address: String): Pair<Int, String?> {
            var owner: String? = null
            val response = access.handle(req(token, address)) {
                owner = it.accessOwner
                HttpResponse(200)
            }
            return response.status to owner
        }

        val original = owner(USB, "127.0.0.1")
        usb = "replacement-usb-token"
        assertEquals(200, original.first)
        assertEquals(original, owner(usb, "127.0.0.1"))
        assertEquals(401 to null, owner(USB, "127.0.0.1"))
        assertEquals(401 to null, owner(usb, "192.168.1.20"))
        assertTrue(original.second != owner(NET, "127.0.0.1").second)
    }

    @Test fun loopbackHostAcceptsTheUsbTokenOverHttp() {
        val host = RemoteHost(FakeRemoteTasks(), { null }, port = 0, allowAllInterfaces = false, serverVersion = "test", loopbackToken = { USB })
        host.start()
        try {
            val client = OkHttpClient()
            fun post(token: String) = client.newCall(
                Request.Builder().url("http://127.0.0.1:${host.boundPort}/mcp")
                    .post("""{"jsonrpc":"2.0","id":1,"method":"ping"}""".toRequestBody("application/json".toMediaType()))
                    .header("Accept", "application/json, text/event-stream").header("Authorization", "Bearer $token").build(),
            ).execute().use { it.code }
            assertEquals(200, post(USB))
            assertEquals(401, post(NET))
        } finally {
            host.stop()
        }
    }

    @Test fun infoHasTheClientConfigAndTheBoot() {
        val text = McpUsb.info(8765, USB, "17")
        val o = Json.parseToJsonElement(text).jsonObject
        assertEquals("http://127.0.0.1:8765/mcp", o["url"]!!.jsonPrimitive.content)
        assertEquals("Bearer $USB", o["headers"]!!.jsonObject["Authorization"]!!.jsonPrimitive.content)
        assertEquals(USB, o["token"]!!.jsonPrimitive.content)
        assertEquals("adb forward tcp:8765 tcp:8765", o["forward"]!!.jsonPrimitive.content)
        assertEquals("17", o["boot"]!!.jsonPrimitive.content)
        // \u811a\u672c\u6309 "boot": "<\u7f16\u53f7>" \u8ba4\u8fd9\u6b21\u5f00\u673a\u5199\u7684\u6587\u4ef6
        assertTrue(Regex("\"boot\": *\"17\"").containsMatchIn(text))
    }

    @Test fun scriptOnlyRunsAsShellAndHoldsNoSecret() {
        val s = McpUsb.script(
            "/sdcard/Android/data/p/files/connect-computer.sh", "/storage/emulated/0/Android/data/p/files/usb-start.sh",
            "/storage/emulated/0/Android/data/p/files/mcp-usb.json", "p/p.mcp.McpService", "p.USB_ON", "p.USB_OFF", 8765,
        )
        assertTrue(s.startsWith("#!/system/bin/sh\n"))
        assertTrue(s.contains("if [ \"\$(id -u)\" != \"2000\" ]; then"))
        assertTrue(s.contains("am start-foreground-service -n 'p/p.mcp.McpService' -a 'p.USB_ON'"))
        assertTrue(s.contains("am start-foreground-service -n 'p/p.mcp.McpService' -a 'p.USB_OFF'"))
        assertTrue(s.contains("sh '/storage/emulated/0/Android/data/p/files/usb-start.sh'"))
        assertTrue(s.contains("settings get global boot_count"))
        assertTrue(s.contains("adb forward tcp:8765 tcp:8765"))
        assertTrue(s.contains("adb shell sh /sdcard/Android/data/p/files/connect-computer.sh"))
        assertFalse(s.contains("Bearer"))
    }

    private companion object {
        const val USB = "usb-token-0123456789"
        const val NET = "net-token-0123456789"
    }
}
