package com.orbit.assistant.core.mcp

import com.orbit.assistant.core.remote.RemoteAccess
import kotlinx.serialization.json.Json
import com.orbit.assistant.core.remote.RemoteTaskApi
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * \u7ecf USB \u7684\u7535\u8111\u8fde\u63a5:\u7535\u8111\u7528 adb \u6253\u5f00\u3001\u53ea\u5728\u672c\u673a\u56de\u73af\u4e0a\u76d1\u542c,\u7535\u8111\u7ecf `adb forward` \u8fde\u8fdb\u6765\u3002
 * \u8fd9\u91cc\u662f\u548c\u7535\u8111\u4e4b\u95f4\u7684\u7ea6\u5b9a:\u8fde\u63a5\u4fe1\u606f\u6587\u4ef6\u7684\u5185\u5bb9\u3001\u7535\u8111\u4e0a\u8dd1\u7684\u811a\u672c\u3002\u90fd\u53ea\u7528\u5b89\u5353\u539f\u7248 sh \u548c toybox \u91cc\u6709\u7684\u547d\u4ee4\u3002
 */
object McpUsb {
    /** \u8fde\u63a5\u4fe1\u606f\u6587\u4ef6\u540d,\u653e\u5728 App \u7684\u5916\u90e8\u6587\u4ef6\u76ee\u5f55\u91cc:\u5b89\u5353 11 \u8d77\u522b\u7684 App \u8bfb\u4e0d\u5230,\u7535\u8111\u7ecf USB \u8c03\u8bd5\u4ee5 shell \u8eab\u4efd\u8bfb\u3002 */
    const val INFO_FILE = "mcp-usb.json"

    /** \u7535\u8111\u4e0a\u8dd1\u7684\u811a\u672c\u6587\u4ef6\u540d,\u548c\u300c\u7528\u7535\u8111\u542f\u52a8\u300d\u7684\u811a\u672c\u653e\u5728\u4e00\u8d77\u3002 */
    const val SCRIPT = "connect-computer.sh"

    private val pretty = Json { prettyPrint = true }

    /**
     * \u8fde\u63a5\u4fe1\u606f:\u7535\u8111\u4e0a\u7684 MCP \u5ba2\u6237\u7aef\u8981\u586b\u7684\u5730\u5740\u548c\u8bf7\u6c42\u5934,\u52a0\u4e0a\u8981\u5148\u8dd1\u7684\u7aef\u53e3\u8f6c\u53d1\u3002
     * [boot] \u662f\u8fd9\u6b21\u5f00\u673a\u7684\u7f16\u53f7(\u548c shell \u91cc `settings get global boot_count` \u8bfb\u5230\u7684\u4e00\u6837),\u811a\u672c\u636e\u6b64\u8ba4\u51fa\u4e0d\u662f\u4e0a\u6b21\u5f00\u673a\u7559\u4e0b\u7684\u65e7\u6587\u4ef6\u3002
     */
    fun info(port: Int, token: String, boot: String): String = pretty.encodeToString(
        kotlinx.serialization.json.JsonObject.serializer(),
        buildJsonObject {
            put("api_version", 1)
            put("api_url", "http://127.0.0.1:$port${RemoteTaskApi.ROOT}")
            put("transport", "streamable-http")
            put("url", "http://127.0.0.1:$port${McpRpc.PATH}")
            putJsonObject("headers") { put("Authorization", "Bearer $token") }
            put("token", token)
            put("port", port)
            put("forward", forward(port))
            put("boot", boot)
        },
    ) + "\n"

    /** \u7535\u8111\u4e0a\u628a\u672c\u673a\u7aef\u53e3\u8f6c\u5230\u624b\u673a\u56de\u73af\u7aef\u53e3\u7684\u547d\u4ee4;\u62d4\u63d2\u6570\u636e\u7ebf\u540e\u8981\u518d\u8dd1\u4e00\u6b21\u3002 */
    fun forward(port: Int) = "adb forward tcp:$port tcp:$port"

    /**
     * \u7535\u8111\u7ecf USB \u8c03\u8bd5\u8dd1\u7684\u811a\u672c(`adb shell sh <scriptPath>`,\u5173\u6389\u65f6\u672b\u5c3e\u52a0 `off`)\u3002\u4e0d\u5e26\u4efb\u4f55\u53e3\u4ee4\u6216\u4ee4\u724c,\u53ef\u4ee5\u4e00\u76f4\u653e\u7740\u3002
     * \u6253\u5f00:\u5148\u8dd1\u4e00\u6b21\u300c\u7528\u7535\u8111\u542f\u52a8\u300d\u7684\u811a\u672c [helperScript](\u624b\u673a\u52a9\u624b\u4e0d\u5728\u5c31\u8d77,\u5728\u5c31\u8bf4\u4e00\u53e5),
     * \u518d\u4ee5 shell \u8eab\u4efd\u8d77 Orbit \u7684\u524d\u53f0\u670d\u52a1 [component]\u3001\u52a8\u4f5c [onAction],\u7b49\u5230\u8fd9\u6b21\u5f00\u673a\u7684\u8fde\u63a5\u4fe1\u606f\u6587\u4ef6 [infoPath] \u5199\u597d,\u628a\u5b83\u6253\u51fa\u6765\u3002
     * \u5173\u6389:\u8d77\u540c\u4e00\u670d\u52a1\u3001\u52a8\u4f5c [offAction],\u7b49\u8fde\u63a5\u4fe1\u606f\u6587\u4ef6\u88ab\u5220\u6389(\u4ee4\u724c\u968f\u4e4b\u4f5c\u5e9f)\u3002
     * \u4e0d\u662f shell \u8eab\u4efd\u65f6\u4e0d\u8dd1:\u670d\u52a1\u53ea\u6536\u6301\u6709 shell \u7ea7\u6743\u9650\u7684\u8c03\u7528\u65b9,\u666e\u901a App \u8d77\u4e0d\u4e86\u5b83\u3002
     */
    fun script(scriptPath: String, helperScript: String, infoPath: String, component: String, onAction: String, offAction: String, port: Int): String {
        val again = "adb shell sh $scriptPath"
        return """
            |#!/system/bin/sh
            |# Written by Orbit. Lets AI tools on a computer use Orbit over USB: $again   (turn off: $again off)
            |if [ "${'$'}(id -u)" != "2000" ]; then
            |  echo "Run this from a computer over USB: $again"
            |  exit 1
            |fi
            |info=${quote(infoPath)}
            |if [ "${'$'}1" = "off" ]; then
            |  out=${'$'}(am start-foreground-service -n ${quote(component)} -a ${quote(offAction)} 2>&1)
            |  case "${'$'}out" in *rror*|*xception*) echo "${'$'}out"; exit 1 ;; esac
            |  i=0
            |  while [ -f "${'$'}info" ]; do
            |    i=${'$'}((i + 1))
            |    if [ ${'$'}i -gt 10 ]; then echo "Orbit did not confirm. Open Orbit > Settings > Computer access (MCP) and turn off USB there."; exit 1; fi
            |    sleep 1
            |  done
            |  echo "Computer access over USB is off. The old token no longer works."
            |  exit 0
            |fi
            |if [ -f ${quote(helperScript)} ]; then
            |  sh ${quote(helperScript)} || echo "Phone control is not ready yet; tasks that operate apps wait until it is."
            |fi
            |boot=${'$'}(settings get global boot_count 2>/dev/null)
            |out=${'$'}(am start-foreground-service -n ${quote(component)} -a ${quote(onAction)} 2>&1)
            |case "${'$'}out" in *rror*|*xception*) echo "${'$'}out"; echo "Is Orbit installed and up to date?"; exit 1 ;; esac
            |i=0
            |until grep -q "\"boot\": *\"${'$'}boot\"" "${'$'}info" 2>/dev/null; do
            |  i=${'$'}((i + 1))
            |  if [ ${'$'}i -gt 15 ]; then echo "Orbit did not open the connection. Open Orbit > Settings > Computer access (MCP) to see why, then run this again."; exit 1; fi
            |  sleep 1
            |done
            |echo "Computer access over USB is on. On the computer, run: ${forward(port)}"
            |echo "Then add this MCP server (Streamable HTTP) to your AI tool:"
            |cat "${'$'}info"
            |""".trimMargin()
    }

    private fun quote(s: String) = "'" + s.replace("'", "'\\''") + "'"
}
