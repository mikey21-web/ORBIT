package com.orbit.assistant.core.cap.wechat

import com.orbit.assistant.core.capability.PromptEnv
import com.orbit.assistant.core.tool.AgentTool
import com.orbit.assistant.core.tool.ArgError
import com.orbit.assistant.core.tool.Args
import com.orbit.assistant.core.tool.EvidenceLog
import com.orbit.assistant.core.tool.Risk
import com.orbit.assistant.core.tool.ToolConfig
import com.orbit.assistant.core.tool.ToolContext
import com.orbit.assistant.core.tool.ToolIndex
import com.orbit.assistant.core.screen.visual.Shots
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** wechat_send_owner \u5de5\u5177:\u4f9b\u7ed9\u968f\u7aef\u53e3\u6709\u65e0,\u53c2\u6570\u4e0a\u9650\u62d2\u8d85,\u7aef\u53e3\u7ed3\u5c40\u5982\u5b9e\u8fdb\u7ed3\u679c\u3002 */
class WechatOwnerToolTest {
    private class FakePort(var result: WechatOwnerResult) : WechatOwnerPort {
        val sent = mutableListOf<String>()
        override suspend fun send(text: String): WechatOwnerResult {
            sent += text
            return result
        }
    }

    private fun ctx(capability: WechatOwnerCapability): ToolContext {
        val ctx = ToolContext(
            ToolConfig(false, null, false, null, false, false, null, null, null, null, null),
            EvidenceLog(), ToolIndex(capability.tools()), null, Shots(),
        )
        capability.onTaskStart(ctx)
        return ctx
    }

    private fun args(tool: AgentTool, text: String) = Args(tool.def, buildJsonObject { put("text", text) })

    @Test fun noPortOffersNothing() {
        val capability = WechatOwnerCapability(null)
        assertTrue(capability.tools().isEmpty())
        assertTrue(capability.sections(PromptEnv(offered = setOf("wechat_send_owner"), inlineScreen = false)).isEmpty())
    }

    @Test fun toolAndSectionOfferedWithPort() {
        val capability = WechatOwnerCapability(FakePort(WechatOwnerResult(WechatOwnerResult.Status.Delivered)))
        val tool = capability.tools().single()
        assertEquals("wechat_send_owner", tool.name)
        assertEquals(Risk.Write, tool.risk)
        assertTrue(tool.offScreen)
        assertTrue(tool.logged)
        assertTrue(tool.available(ctx(capability)))
        assertFalse(capability.sections(PromptEnv(offered = setOf("wechat_send_owner"), inlineScreen = false)).isEmpty())
        // \u5de5\u5177\u4e0d\u5728\u672c\u4efb\u52a1\u4f9b\u7ed9\u91cc\u65f6\u5b88\u5219\u4e5f\u4e0d\u51fa\u73b0
        assertTrue(capability.sections(PromptEnv(offered = emptySet(), inlineScreen = false)).isEmpty())
    }

    @Test fun overlongTextRejected() {
        val port = FakePort(WechatOwnerResult(WechatOwnerResult.Status.Delivered))
        val capability = WechatOwnerCapability(port)
        val tool = capability.tools().single()
        val ctx = ctx(capability)
        assertThrows(ArgError::class.java) {
            runBlocking { tool.execute(args(tool, "x".repeat(4001)), ctx) }
        }
        assertTrue(port.sent.isEmpty())
    }

    @Test fun unavailableReportedHonestly() = runTest {
        val port = FakePort(WechatOwnerResult(WechatOwnerResult.Status.Unavailable, "\u7ed1\u5b9a\u5df2\u5931\u6548"))
        val capability = WechatOwnerCapability(port)
        val result = capability.tools().single().execute(args(capability.tools().single(), "\u7ed3\u679c\u6b63\u6587"), ctx(capability)).content
        assertEquals(false, result.getValue("ok").jsonPrimitive.content.toBoolean())
        assertEquals("unavailable", result.getValue("status").jsonPrimitive.content)
        assertEquals("\u7ed1\u5b9a\u5df2\u5931\u6548", result.getValue("text").jsonPrimitive.content)
        assertEquals(listOf("\u7ed3\u679c\u6b63\u6587"), port.sent)
    }

    @Test fun deliveredMapsToOk() = runTest {
        val port = FakePort(WechatOwnerResult(WechatOwnerResult.Status.Delivered))
        val capability = WechatOwnerCapability(port)
        val result = capability.tools().single().execute(args(capability.tools().single(), "\u7ed3\u679c\u6b63\u6587"), ctx(capability)).content
        assertEquals(true, result.getValue("ok").jsonPrimitive.content.toBoolean())
        assertEquals("delivered", result.getValue("status").jsonPrimitive.content)
    }
}
