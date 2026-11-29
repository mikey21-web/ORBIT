package com.orbit.assistant.core.capability

import com.orbit.assistant.core.screen.uistate.ScreenFamily
import com.orbit.assistant.core.screen.uistate.Surface
import com.orbit.assistant.core.safety.guard.OffScreenGuard
import com.orbit.assistant.core.learn.knowledge.BundledScripts
import com.orbit.assistant.core.screen.observation.Look
import com.orbit.assistant.core.tool.AgentTool
import com.orbit.assistant.core.tool.ToolContext
import com.orbit.assistant.core.tool.ToolExecution
import com.orbit.assistant.core.tool.Verb
import kotlinx.serialization.json.JsonObject

/** \u80fd\u529b\u6b64\u523b\u80fd\u4e0d\u80fd\u7528\u3002 */
sealed interface CapabilityStatus {
    data object Available : CapabilityStatus
    /** \u80fd\u7528,\u4f46\u8fd8\u7f3a\u70b9\u4ec0\u4e48(\u8fd0\u884c\u73af\u5883\u5728\u51c6\u5907\u3001\u4e00\u90e8\u5206\u529f\u80fd\u6ca1\u6709)\u3002 */
    data class Degraded(val reason: String) : CapabilityStatus
    data class Unavailable(val reason: String) : CapabilityStatus
}

/**
 * \u62fc\u7cfb\u7edf\u63d0\u793a\u8bcd\u65f6\u5404\u7ec4\u6bb5\u843d\u770b\u5f97\u5230\u7684:\u672c\u4efb\u52a1\u53d1\u7ed9\u6a21\u578b\u7684\u5de5\u5177\u540d\u4e0e\u5f00\u5173;
 * [screens] \u662f\u672c\u4efb\u52a1\u53d1\u7ed9\u6a21\u578b\u7684\u5de5\u5177\u91cc\u6709\u51e0\u79cd\u5c4f\u5e55(\u624b\u673a\u3001\u7f51\u9875……,\u6536\u7740\u7684\u53ea\u7ed9\u4e86\u5165\u53e3\u4e5f\u7b97)\u3002
 */
class PromptEnv(
    val offered: Set<String>, val inlineScreen: Boolean, val screens: Int = 1,
    /** \u5c55\u5f00\u4e86\u7684\u80fd\u529b(\u4e0d\u6536\u7684\u4e5f\u5728\u5185);null \u662f\u5f53\u5168\u90fd\u5c55\u5f00\u4e86\u3002\u6536\u7740\u7684\u80fd\u529b\u4e0d\u7ed9\u81ea\u5df1\u7684\u6bb5\u843d\u3002 */
    val open: Set<String>? = null,
    /** [screens] \u91cc\u5df2\u5c55\u5f00\u7684\u90a3\u51e0\u5757\u5c4f\u3002 */
    val openScreens: Int = screens,
) {
    /** \u80fd\u529b [id] \u5df2\u5c55\u5f00(\u6216\u4e0d\u6536)\u3002 */
    fun isOpen(id: String): Boolean = open == null || id in open

    /**
     * \u6bb5\u843d\u91cc\u53ea\u5728\u67d0\u4e9b\u5de5\u5177\u63d0\u4f9b\u65f6\u624d\u6210\u7acb\u7684\u4e00\u884c,\u884c\u9996\u5199 `<!-- needs: \u5de5\u5177\u540d, … -->`:\u90a3\u4e9b\u5de5\u5177\u90fd\u5728\u672c\u4efb\u52a1\u7684\u5de5\u5177\u5217\u8868\u91cc\u624d\u7559\u4e0b(\u53bb\u6389\u6807\u8bb0),
     * \u5426\u5219\u6574\u884c\u4e0d\u8981\u3002\u6ca1\u6709\u6807\u8bb0\u7684\u884c\u539f\u6837\u7559\u7740\u3002
     */
    fun gate(text: String): String = text.lines().mapNotNull { line ->
        val m = NEEDS.find(line) ?: return@mapNotNull line
        val tools = m.groupValues[2].split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (tools.all { it in offered }) m.groupValues[1] + m.groupValues[3] else null
    }.joinToString("\n")

    private companion object {
        val NEEDS = Regex("^(\\s*)<!-- needs: ([a-z0-9_, ]+) -->\\s?(.*)$")
    }
}

/** \u7cfb\u7edf\u63d0\u793a\u8bcd\u91cc\u7684\u4e00\u7ec4\u6bb5\u843d;\u80fd\u529b\u5404\u7ed9\u4e00\u7ec4,\u6838\u5fc3\u81ea\u5df1\u4e5f\u6709\u3002 */
internal fun interface PromptSections {
    fun sections(env: PromptEnv): List<String>
}

/**
 * \u4e00\u79cd\u80fd\u529b(\u624b\u673a\u3001\u7f51\u9875\u3001\u6c99\u7bb1……):\u81ea\u5df1\u7684\u5de5\u5177\u3001\u7cfb\u7edf\u63d0\u793a\u8bcd\u91cc\u7684\u6bb5\u843d\u3001\u5c4f\u5e55\u4e0e\u5b88\u536b\u3002
 * \u6838\u5fc3\u53ea\u7ecf\u8fd9\u4e2a\u63a5\u53e3\u8ba4\u8bc6\u80fd\u529b;\u4e00\u4e2a\u4efb\u52a1\u4e00\u4efd\u5b9e\u4f8b,\u7aef\u53e3\u5728\u6784\u9020\u65f6\u7ed9\u3002
 */
internal interface Capability : PromptSections {
    val id: String

    fun status(): CapabilityStatus

    /** \u8fd9\u4e00\u7ec4\u5de5\u5177\u7528\u5230\u624d\u5c55\u5f00(\u89c1 [com.orbit.assistant.core.tool.ToolGroups]):\u5f00\u5c40\u53ea\u6709\u5165\u53e3\u5de5\u5177;\u4e0d\u6536\u7684\u4e00\u76f4\u5168\u5728\u3002 */
    val folds: Boolean get() = false

    /** \u7aef\u53e3\u53ef\u7528\u6027\u4f1a\u968f\u5916\u90e8\u9009\u62e9\u53d8\u5316\u65f6,\u76ee\u5f55\u4e0e\u6267\u884c\u6bcf\u6b21\u90fd\u91cd\u65b0\u68c0\u67e5;\u666e\u901a\u80fd\u529b\u4ecd\u51bb\u7ed3\u5f00\u5c40\u76ee\u5f55\u3002 */
    val dynamicAvailability: Boolean get() = false

    /** \u6309\u8fd9\u6b21\u7684\u8bdd([task])\u5f00\u5c40\u5c31\u5c55\u5f00\u8fd9\u4e00\u7ec4(\u4e00\u5b9a\u7528\u5f97\u4e0a\u65f6);\u9ed8\u8ba4\u4e0d\u5c55\u5f00\u3002 */
    fun preload(task: String): Boolean = false

    /** \u7528\u6237\u7684\u4e00\u53e5\u8bdd([text])\u53bb\u6389\u548c\u672c\u80fd\u529b\u6709\u5173\u7684\u8bf4\u660e(\u6d4f\u89c8\u5668\u9875\u7684\u9875\u9762\u8bf4\u660e\u8fd9\u7c7b)\u540e,\u7528\u6237\u81ea\u5df1\u6253\u7684\u5b57;\u6ca1\u6709\u8fd9\u7c7b\u8bf4\u660e\u7684\u539f\u6837\u8fd4\u56de\u3002 */
    fun userWords(text: String): String = text

    /** \u672c\u80fd\u529b\u53ef\u80fd\u63d0\u4f9b\u7684\u5168\u90e8\u5de5\u5177;\u672c\u4efb\u52a1\u80fd\u4e0d\u80fd\u7528\u7531\u5404\u5de5\u5177\u81ea\u5df1\u770b\u4e0a\u4e0b\u6587\u3002 */
    fun tools(): List<AgentTool>

    /** \u6709\u5c4f\u5e55\u7684\u80fd\u529b\u7ed9\u51fa\u5b83\u7684\u4e00\u5957\u5c4f\u5e55\u5de5\u5177\u7684\u6837\u5b50(\u6ca1\u63a5\u7aef\u53e3\u65f6\u4e5f\u7ed9)\u3002 */
    val family: ScreenFamily? get() = null

    /** \u63a5\u4e0a\u4e86\u7aef\u53e3\u7684\u5c4f\u5e55;\u6ca1\u6709\u4e3a null\u3002\u672c\u80fd\u529b\u90a3\u4e00\u5957\u5c4f\u5e55\u5de5\u5177\u53ea\u4f5c\u7528\u5728\u5b83\u4e0a\u9762\u3002 */
    val surface: Surface? get() = null

    /** \u80fd\u8dd1\u6280\u80fd\u811a\u672c\u65f6\u7ed9\u51fa\u3002 */
    val scripts: BundledScripts? get() = null

    /** \u672c\u4efb\u52a1\u5f00\u59cb:\u628a\u5de5\u5177\u8981\u7528\u7684\u7aef\u53e3\u4e0e\u72b6\u6001\u653e\u8fdb\u5de5\u5177\u4e0a\u4e0b\u6587\u3002 */
    fun onTaskStart(ctx: ToolContext) {}

    /** \u4efb\u52a1\u91cc\u7528\u6237\u7b54\u8fc7\u8bdd(\u56de\u7b54\u4e86\u8ffd\u95ee\u3001\u4ea4\u56de\u4e86\u63a5\u7ba1)\u3002 */
    fun onUserAnswered(ctx: ToolContext) {}

    /**
     * \u5728\u672c\u80fd\u529b\u7684\u5c4f\u4e0a\u8981\u505a\u4e00\u6b21\u5bf9\u5916\u52a8\u4f5c(\u53d1\u9001\u3001\u63d0\u4ea4,\u89c1 [com.orbit.assistant.core.action.OutwardPacing])\u4e86;[site] \u662f\u5b83\u6240\u5728\u7684\u7f51\u7ad9\u6216 App\u3002
     * \u505a\u5b8c\u540e\u4e00\u5b9a\u63a5\u7740 [onOutwardEnd]([done]:\u505a\u6210\u4e86)\u3002
     */
    fun onOutwardStart(ctx: ToolContext, site: String) {}

    fun onOutwardEnd(ctx: ToolContext, site: String, done: Boolean) {}

    /**
     * \u672c\u80fd\u529b\u7684\u5c4f\u4e0a\u8981\u505a\u4e00\u4e2a\u6539\u52a8\u5c4f\u5e55\u7684\u52a8\u4f5c([verb])\u4e86:\u6309\u672c\u80fd\u529b\u7684\u8282\u594f\u5148\u505c\u4e00\u4f1a\u513f(\u89c1 [com.orbit.assistant.core.action.ActionExecutor],
     * \u5355\u6b65\u3001\u4e00\u6279\u91cc\u7684\u6bcf\u4e00\u6b65\u90fd\u7ecf\u8fd9\u91cc)\u3002[outward]:\u8fd9\u4e00\u6b65\u662f\u5bf9\u5916\u52a8\u4f5c(\u53d1\u9001\u3001\u63d0\u4ea4)\u3002\u9ed8\u8ba4\u4e0d\u505c\u3002
     */
    suspend fun beforeWrite(ctx: ToolContext, verb: Verb?, outward: Boolean): Paced = Paced.NONE

    /** \u90a3\u4e2a\u52a8\u4f5c\u505a\u5b8c\u4e86([result] \u662f\u5b83\u7684\u7ed3\u679c);[beforeWrite] \u505c\u4e0b\u6ca1\u505a\u7684\u4e0d\u8c03\u3002 */
    fun afterWrite(ctx: ToolContext, verb: Verb?, result: JsonObject) {}

    /** \u4e0d\u52a8\u5c4f\u5e55\u7684\u5de5\u5177\u7684\u5b88\u536b,\u6bcf\u4e2a\u4efb\u52a1\u4e00\u4efd;\u6ca1\u6709\u4e3a null\u3002 */
    fun guard(): OffScreenGuard? = null

    /**
     * \u6838\u67e5\u524d\u518d\u770b\u4e00\u773c\u8fd9\u4e2a\u80fd\u529b\u6b64\u523b\u7684\u6837\u5b50(\u4e0d\u6539\u6a21\u578b\u624b\u91cc\u7684\u4efb\u4f55\u4e1c\u897f);[withImage] \u65f6\u8fde\u540c\u4e00\u5e27\u753b\u9762\u3002\u6ca1\u6709\u53ef\u770b\u7684\u4e3a null\u3002
     */
    suspend fun freshLook(ctx: ToolContext, withImage: Boolean): Look? = null
}

/**
 * \u6539\u52a8\u5c4f\u5e55\u7684\u52a8\u4f5c\u4e4b\u524d\u6309\u80fd\u529b\u7684\u8282\u594f\u505c\u7684\u7ed3\u679c:\u505c\u4e86 [waitMs](\u7b97\u8fdb\u8fd9\u6b21\u8c03\u7528\u7684\u7b49\u5f85),\u505c\u7559\u91cc\u8f7b\u8f7b\u6eda\u4e86 [idleScrolls] \u4e0b(\u53ea\u8fdb\u8fd0\u884c\u8bb0\u5f55);
 * [stop] \u4e0d\u4e3a null \u65f6\u8fd9\u4e2a\u52a8\u4f5c\u4e0d\u505a,\u5b83\u5c31\u662f\u8fd9\u6b21\u8c03\u7528\u7684\u7ed3\u679c(\u5230\u4e86\u5c4f\u6570\u4e0a\u9650\u3001\u505c\u7559\u4e2d\u7528\u6237\u63d2\u4e86\u8bdd)\u3002
 */
internal class Paced(val waitMs: Long = 0, val idleScrolls: Int = 0, val stop: ToolExecution? = null) {
    companion object {
        val NONE = Paced()
    }
}

/** \u80fd\u529b\u653e\u8fdb\u5de5\u5177\u4e0a\u4e0b\u6587\u7684\u4e1c\u897f\u7684\u952e;\u6838\u5fc3\u4e0d\u8ba4\u8bc6\u91cc\u9762\u662f\u4ec0\u4e48\u3002 */
class CapabilityKey<T : Any>(val name: String)
