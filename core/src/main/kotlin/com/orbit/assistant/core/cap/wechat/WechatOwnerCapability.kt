package com.orbit.assistant.core.cap.wechat

import com.orbit.assistant.core.capability.Capability
import com.orbit.assistant.core.capability.CapabilityKey
import com.orbit.assistant.core.capability.CapabilityStatus
import com.orbit.assistant.core.capability.PromptEnv
import com.orbit.assistant.core.prompt.Prompts
import com.orbit.assistant.core.tool.AgentTool
import com.orbit.assistant.core.tool.Args
import com.orbit.assistant.core.tool.Risk
import com.orbit.assistant.core.tool.ToolContext
import com.orbit.assistant.core.tool.ToolDef
import com.orbit.assistant.core.tool.ToolExecution
import com.orbit.assistant.core.tool.Verb
import com.orbit.assistant.core.tool.str
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put


fun interface WechatOwnerPort {
    suspend fun send(text: String): WechatOwnerResult
}


data class WechatOwnerResult(val status: Status, val message: String? = null) {
    enum class Status { Delivered, Uncertain, Failed, Unavailable }
}


private class GatePattern(val verb: Regex, val target: Regex, val negation: Regex)


private val GATE_PATTERNS = listOf(
    GatePattern(
        verb = Regex("\u53D1\u9001|\u53D1\u5230|\u53D1\u7ED9|\u63A8\u9001|\u63A8\u7ED9|\u63A8\u5230|\u8F6C\u53D1|\u4F20\u7ED9|\u53D1"),
        target = Regex("\u6211\u7684?\u5FAE\u4FE1"),
        negation = Regex("\u4E0D|\u522B|\u65E0\u9700"),
    ),
    GatePattern(
        verb = Regex("\\b(?:send|deliver|forward|push)\\b", RegexOption.IGNORE_CASE),
        target = Regex("\\bmy wechat\\b", RegexOption.IGNORE_CASE),
        negation = Regex("\\b(?:don't|do not|never)\\b", RegexOption.IGNORE_CASE),
    ),
)


fun explicitWechatOwnerRequest(goal: String): Boolean = GATE_PATTERNS.any { p ->
    val verb = p.verb.find(goal) ?: return@any false
    if (!p.target.containsMatchIn(goal)) return@any false
    p.negation.find(goal)?.let { it.range.first < verb.range.first } != true
}


internal class WechatOwnerCapability(private val port: WechatOwnerPort?) : Capability {
    override val id: String = WECHAT_OWNER

    override fun status(): CapabilityStatus =
        if (port != null) CapabilityStatus.Available else CapabilityStatus.Unavailable("owner push channel not bound")

    override fun tools(): List<AgentTool> = if (port == null) emptyList() else wechatOwnerAgentTools

    override fun sections(env: PromptEnv): List<String> =
        if (port != null && env.isOpen(id) && SEND_OWNER in env.offered) listOf(SECTION) else emptyList()

    override fun onTaskStart(ctx: ToolContext) {
        port?.let { ctx[KEY] = it }
    }

    companion object {
        const val WECHAT_OWNER = "wechat_owner"
        const val SEND_OWNER = "wechat_send_owner"
        
        const val TEXT_MAX = 4000
        val KEY = CapabilityKey<WechatOwnerPort>(WECHAT_OWNER)

        
        private const val SECTION = "WeChat owner push: the user explicitly asked for this task's result to be sent to their bound WeChat chat. " +
            "Call wechat_send_owner once, when the task is done, with only the final result and any honest uncertainty. " +
            "A delivered status means the channel accepted the text, not that the owner has read it. " +
            "If delivery fails or is uncertain, report exactly that and never resend on your own. " +
            "Never use the WeChat app or a browser chat as a substitute for this tool."
    }
}


internal val wechatOwnerAgentTools: List<AgentTool> = listOf(WechatSendOwner())

private class WechatSendOwner : AgentTool {
    override val capability = WechatOwnerCapability.WECHAT_OWNER
    override val verb = Verb.WechatSendOwner
    override val risk = Risk.Write
    override val offScreen = true
    override val logged = true
    override val def = ToolDef(
        WechatOwnerCapability.SEND_OWNER,
        Prompts.tool(WechatOwnerCapability.SEND_OWNER),
        mapOf("text" to str("Final result text to deliver to the owner's bound WeChat chat.")),
        listOf("text"),
    )

    
    override fun available(ctx: ToolContext) = ctx[WechatOwnerCapability.KEY] != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val port = ctx[WechatOwnerCapability.KEY]
            ?: return ToolExecution(buildJsonObject {
                put("ok", false)
                put("error", "wechat_owner_unavailable")
                put("status", WechatOwnerResult.Status.Unavailable.name.lowercase())
            })
        val text = a.str("text", min = 1, max = WechatOwnerCapability.TEXT_MAX)!!
        val result = port.send(text)
        return ToolExecution(buildJsonObject {
            put("ok", result.status == WechatOwnerResult.Status.Delivered)
            put("status", result.status.name.lowercase())
            result.message?.let { put("text", it) }
        })
    }
}
