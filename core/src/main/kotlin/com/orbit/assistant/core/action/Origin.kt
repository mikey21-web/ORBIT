package com.orbit.assistant.core.action

/** \u5b50\u6b65\u753b\u9762\u600e\u4e48\u5b58:\u4ea4\u7ed9\u8c03\u7528\u65b9(\u6a21\u578b\u5355\u6b65\u6309\u81ea\u5df1\u7684\u987a\u5e8f\u5b58)\u3001\u754c\u9762\u53d8\u4e86\u624d\u5f53\u573a\u5b58\u3001\u4e0d\u5b58\u3002 */
enum class Frames { Caller, WhenChanged, None }

/** \u88ab\u62e6\u4e0b\u65f6\u7684\u8bf4\u660e\u5199\u7ed9\u8c01\u770b:\u6a21\u578b(\u4e2d\u6587\u8bf4\u660e\u3001\u786e\u8ba4\u6d41\u7a0b)\u3001\u9875\u9762\u811a\u672c(\u811a\u672c\u62ff\u5230\u7684\u9519\u8bef)\u3001\u8c03\u7528\u65b9\u81ea\u5df1\u6309\u4ee3\u7801\u8bf4\u660e\u3002 */
enum class RefusalStyle { Model, Script, Code }

/**
 * \u4e00\u79cd\u6765\u6e90\u548c\u522b\u7684\u6765\u6e90\u6709\u610f\u4e0d\u540c\u7684\u5730\u65b9,\u53ea\u5728\u8fd9\u91cc\u5199;\u6267\u884c\u987a\u5e8f\u672c\u8eab\u5bf9\u6240\u6709\u6765\u6e90\u90fd\u4e00\u6837\u3002
 * [source] \u662f\u8fd0\u884c\u8bb0\u5f55\u91cc\u7684 source\u3002
 */
data class OriginPolicy(
    val source: String,
    /** \u80fd\u7528\u7528\u6237\u7684\u540c\u610f\u653e\u884c\u4ed8\u6b3e;\u5176\u4f59\u6765\u6e90\u78b0\u5230\u4ed8\u6b3e\u5c31\u505c,\u4ea4\u8fd8\u6a21\u578b,\u4ece\u4e0d\u5047\u8bbe\u7528\u6237\u540c\u610f\u8fc7\u3002 */
    val usesGrant: Boolean,
    /** \u6ca1\u914d\u786e\u8ba4\u5173\u5361\u65f6\u4e5f\u5224\u4e0d\u53ef\u9006:\u5b50\u6b65\u547d\u4e2d\u5c31\u505c,\u4e0d\u9760\u5173\u5361\u3002 */
    val judgeWithoutGate: Boolean,
    /** \u627e\u4e0d\u5230\u70b9\u5728\u54ea\u4e2a\u5143\u7d20\u4e0a:true \u4e0d\u6267\u884c;false \u653e\u884c\u4f46\u7559\u75d5\u3002 */
    val refuseUnresolved: Boolean,
    /** \u5b88\u536b\u4e00\u6709\u63d0\u793a\u5c31\u4e0d\u6267\u884c(\u56de\u653e\u7167\u8def\u7ebf\u505a,\u4efb\u4f55\u5f02\u6837\u90fd\u4ea4\u8fd8\u6a21\u578b)\u3002 */
    val stopOnGuardWarning: Boolean,
    /** \u8c03\u7528\u65b9\u8bfb\u5c4f\u4e4b\u524d\u521a\u7b49\u8fc7\u9501\u5c4f\u5173\u5361(\u56de\u653e\u8981\u6309\u7b49\u5b8c\u4e4b\u540e\u7684\u4e00\u5c4f\u6838\u5bf9),\u6267\u884c\u524d\u4e0d\u518d\u7b49\u4e00\u6b21\u3002 */
    val gatedByCaller: Boolean,
    /** \u8bfb\u53ea\u5728\u6240\u5c5e\u7684\u90a3\u6b21\u8c03\u7528\u91cc\u8ba1\u6570,\u6700\u591a\u63d0\u9192\u3001\u4e0d\u53eb\u505c\u4efb\u52a1(\u9875\u9762\u811a\u672c\u91cc\u7684\u8f6e\u8be2\u8bfb)\u3002 */
    val isolatedReads: Boolean,
    /** \u4e0d\u4e3a null \u65f6:\u52a8\u4f5c\u4e00\u65e6\u5f00\u59cb\u5c31\u505a\u5b8c\u5e76\u8bb0\u4e0b(\u4e0d\u53ef\u53d6\u6d88),\u6700\u591a\u7b49\u8fd9\u4e48\u4e45\u3002 */
    val actionCapMs: Long?,
    val frames: Frames,
    /** \u8bb0\u8def\u7ebf\u8981\u7684\u76ee\u6807\u5143\u7d20\u4e0e\u524d\u540e\u951a\u70b9(\u5f00\u7740\u56de\u653e\u65f6)\u3002 */
    val routeTargets: Boolean,
    /** \u88ab\u786e\u8ba4\u5173\u5361\u62e6\u4e0b\u7684\u8fd9\u6b21\u8c03\u7528\u672c\u8eab\u5c31\u662f\u4ea4\u7ed9\u6a21\u578b\u7684\u7ed3\u679c,\u7167\u5e38\u8bb0\u8fdb\u8fd0\u884c\u8bb0\u5f55\u3002 */
    val recordsRefusal: Boolean,
    val refusals: RefusalStyle,
)

/** \u4e00\u6b21\u52a8\u4f5c\u4ece\u54ea\u6765;[step] \u662f\u5b83\u6240\u5728\u7684\u5faa\u73af\u8f6e\u6b21\u3002 */
sealed interface Origin {
    val step: Int
    val policy: OriginPolicy

    /** \u6a21\u578b\u7684\u4e00\u6b21\u5de5\u5177\u8c03\u7528\u3002 */
    data class Model(override val step: Int) : Origin {
        override val policy get() = MODEL
    }

    /** do_steps \u91cc\u7684\u4e00\u6b65\u3002 */
    data class Batch(override val step: Int) : Origin {
        override val policy get() = BATCH
    }

    /** web_script \u91cc\u7684\u4e00\u4e2a `orbit.*` \u52a8\u4f5c\u3002 */
    data class Script(override val step: Int) : Origin {
        override val policy get() = SCRIPT
    }

    /** \u7ecf\u9a8c\u56de\u653e\u7684\u4e00\u6b65(\u4e0d\u8c03\u6a21\u578b)\u3002 */
    data object Replay : Origin {
        override val step = 0
        override val policy get() = REPLAY
    }

    /** MCP \u670d\u52a1\u7aef\u7684\u4f4e\u5c42\u5de5\u5177\u8c03\u7528\uff1b\u6ca1\u6709\u6a21\u578b\uff0c\u4f46\u4ecd\u987b\u7ecf\u8fc7\u540c\u4e00\u6267\u884c\u5165\u53e3\u3002 */
    data class McpTool(override val step: Int) : Origin {
        override val policy get() = MCP_TOOL
    }

    companion object {
        /** \u4e00\u4e2a\u9875\u9762\u811a\u672c\u52a8\u4f5c\u7684\u4e0a\u9650:\u6253\u5f00\u7f51\u5740\u6700\u591a\u7b49 20 \u79d2\u52a0\u8f7d,\u518d\u7559\u4f59\u91cf\u7b49\u9875\u9762\u5b89\u9759\u3002 */
        const val SCRIPT_ACTION_CAP_MS = 40_000L

        // \u53ea\u6709\u6a21\u578b\u5355\u6b65\u80fd\u7ecf\u7528\u6237\u540c\u610f\u653e\u884c\u4ed8\u6b3e;\u5176\u4f59\u6765\u6e90\u78b0\u5230\u4ed8\u6b3e\u5c31\u505c\u4e0b\u4ea4\u8fd8
        private val MODEL = OriginPolicy(
            "model", usesGrant = true, judgeWithoutGate = false, refuseUnresolved = false, stopOnGuardWarning = false,
            gatedByCaller = false, isolatedReads = false, actionCapMs = null, frames = Frames.Caller, routeTargets = true,
            recordsRefusal = true, refusals = RefusalStyle.Model,
        )
        private val BATCH = OriginPolicy(
            "batch", usesGrant = false, judgeWithoutGate = true, refuseUnresolved = true, stopOnGuardWarning = false,
            gatedByCaller = false, isolatedReads = false, actionCapMs = null, frames = Frames.WhenChanged, routeTargets = true,
            recordsRefusal = false, refusals = RefusalStyle.Code,
        )
        // \u811a\u672c\u662f\u7f51\u9875\u4e0a\u7684\u4e00\u6bb5\u7a0b\u5e8f,\u4e0d\u80fd\u4f5c\u4e3a\u8def\u7ebf\u7684\u4e00\u6b65\u56de\u653e
        private val SCRIPT = OriginPolicy(
            "script", usesGrant = false, judgeWithoutGate = true, refuseUnresolved = true, stopOnGuardWarning = false,
            gatedByCaller = false, isolatedReads = true, actionCapMs = SCRIPT_ACTION_CAP_MS, frames = Frames.WhenChanged, routeTargets = false,
            recordsRefusal = false, refusals = RefusalStyle.Script,
        )
        // \u56de\u653e\u4e0e\u6a21\u578b\u5355\u6b65\u4e00\u81f4:\u6ca1\u914d\u786e\u8ba4\u5173\u5361\u65f6\u4e0d\u5224
        private val REPLAY = OriginPolicy(
            "replay", usesGrant = false, judgeWithoutGate = false, refuseUnresolved = true, stopOnGuardWarning = true,
            gatedByCaller = true, isolatedReads = false, actionCapMs = null, frames = Frames.None, routeTargets = true,
            recordsRefusal = false, refusals = RefusalStyle.Code,
        )
        private val MCP_TOOL = OriginPolicy(
            "mcp_tool", usesGrant = false, judgeWithoutGate = true, refuseUnresolved = true, stopOnGuardWarning = true,
            gatedByCaller = false, isolatedReads = false, actionCapMs = null, frames = Frames.None, routeTargets = false,
            recordsRefusal = true, refusals = RefusalStyle.Code,
        )
    }
}

/** \u52a8\u4f5c\u7684\u53d1\u8d77\u8005\u3002\u4fdd\u7559 Origin \u4f5c\u4e3a\u65e7\u8c03\u7528\u65b9\u7684\u540d\u79f0\uff1bRunOrigin \u53ea\u8868\u793a\u8fd9\u6b21\u8fd0\u884c\u4ece\u54ea\u6765\u3002 */
typealias Invoker = Origin
