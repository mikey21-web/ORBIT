package com.orbit.assistant.core.action

import com.orbit.assistant.core.safety.gate.ConfirmationRequest
import com.orbit.assistant.core.safety.guard.GuardVerdict
import com.orbit.assistant.core.tool.ToolExecution
import kotlinx.serialization.json.JsonObject

/** \u8c03\u7528\u65b9\u5728\u6267\u884c\u5165\u53e3\u91cc\u63d2\u7684\u51e0\u5904(\u53ea\u6709\u6a21\u578b\u5355\u6b65\u7528):\u7b49\u7528\u6237\u7684\u7ed3\u5c40\u3001\u4ea4\u7ed9\u6a21\u578b\u524d\u7684\u6700\u540e\u52a0\u5de5\u3002 */
interface FollowUp {
    /** \u6267\u884c\u4e4b\u540e\u3001\u5b88\u536b\u6838\u5bf9\u4e4b\u524d:\u8981\u7b49\u7528\u6237\u7684\u7ed3\u5c40(\u786e\u8ba4\u3001\u8ffd\u95ee\u3001\u63a5\u7ba1)\u6362\u6210\u6700\u7ec8\u7ed3\u679c;\u8fd4\u56de null \u8868\u793a\u4efb\u52a1\u5c31\u6b64\u53d6\u6d88\u3002 */
    suspend fun resolve(exec: ToolExecution): ToolExecution? = exec

    /** \u5b88\u536b\u6838\u5bf9\u4e4b\u540e\u3001\u8bb0\u5f55\u4e4b\u524d:\u8fd4\u56de\u6700\u7ec8\u7ed3\u679c\u548c\u4ea4\u7ed9\u6a21\u578b(\u4e5f\u8bb0\u8fdb\u8fd0\u884c\u8bb0\u5f55)\u7684\u5185\u5bb9\u3002 */
    suspend fun present(exec: ToolExecution, verdicts: List<GuardVerdict>): Presented = Presented(exec, exec.content)

    /** \u88ab\u786e\u8ba4\u5173\u5361\u62e6\u4e0b:\u8bf4\u660e\u4ea4\u7ed9\u6a21\u578b\u4e4b\u540e\u3001\u8bb0\u8fdb\u8fd0\u884c\u8bb0\u5f55\u4e4b\u524d\u3002 */
    fun refused(content: JsonObject) {}

    /**
     * \u4e0d\u5728\u5c4f\u4e0a\u3001\u5de5\u5177\u58f0\u660e\u8981\u95ee\u7684\u4e00\u6b65([request] \u662f\u7ed9\u7528\u6237\u770b\u7684\u7533\u62a5):\u5f53\u573a\u95ee\u7528\u6237,\u8fd4\u56de\u7528\u6237\u7684\u51b3\u5b9a(\u540c\u610f\u65f6 ok \u4e3a true,
     * \u540c\u610f\u5df2\u8bb0\u8fdb\u786e\u8ba4\u5173\u5361);\u95ee\u4e0d\u4e86\u4eba\u4e3a null(\u8fd9\u4e00\u6b65\u5c31\u4e0d\u505a)\u3002
     */
    suspend fun approve(request: ConfirmationRequest): ToolExecution? = null

    companion object {
        val NONE = object : FollowUp {}
    }
}

data class Presented(val exec: ToolExecution, val content: JsonObject)
