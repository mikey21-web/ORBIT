package com.orbit.assistant.settings

import com.orbit.assistant.core.action.ApprovalSettings
import com.orbit.assistant.core.safety.gate.ConfirmationGate

/**
 * \u4e00\u4e2a\u4efb\u52a1\u81ea\u5df1\u7684\u5ba1\u6279\u8bbe\u7f6e:\u81ea\u4e3b\u4e0e\u5426\u662f\u5f00\u5de5\u65f6\u53d6\u5168\u5c40\u7684,\u4e4b\u540e\u8ddf\u7740\u5f00\u53d1\u8005\u9009\u9879\u91cc\u7684\u300c\u81ea\u4e3b\u6a21\u5f0f\u300d\u53d8([set])\u3002
 * \u8be2\u95ee\u65f6\u53ea\u6709\u4ed8\u6b3e\u5148\u95ee;\u81ea\u4e3b\u65f6\u8fde\u4ed8\u6b3e\u4e5f\u4e0d\u95ee\u3002
 */
class RunApproval(startAutonomous: Boolean) : ApprovalSettings {
    /** \u5f00\u5de5\u65f6\u5c31\u662f\u81ea\u4e3b:\u8fd9\u4e2a\u4efb\u52a1\u6ca1\u6709\u786e\u8ba4\u5173\u5361,\u4e5f\u4e0d\u7ed9 request_confirmation;\u4e2d\u9014\u5173\u6389\u81ea\u4e3b\u7559\u7ed9\u4e0b\u4e00\u4e2a\u4efb\u52a1\u3002 */
    val startedAutonomous: Boolean = startAutonomous
    @Volatile private var auto = startAutonomous

    override fun autonomous(): Boolean = auto

    fun set(autonomous: Boolean) {
        auto = autonomous
    }

    /** \u8fd9\u4e2a\u4efb\u52a1(\u548c\u5b83\u7684\u5b50\u4efb\u52a1)\u7528\u7684\u4ed8\u6b3e\u786e\u8ba4\u5173\u5361:\u5f00\u5de5\u65f6\u662f\u8be2\u95ee\u624d\u6709,\u6bcf\u6b21\u4e00\u4efd\u65b0\u7684\u3002 */
    fun gate(): ConfirmationGate? = if (startedAutonomous) null else ConfirmationGate()
}

/**
 * \u8be2\u95ee / \u81ea\u4e3b\u662f\u4e00\u4e2a\u5168\u5c40\u5f00\u5173,\u5b58\u5728 [ApprovalStore.autonomous],\u9ed8\u8ba4\u8be2\u95ee\u3002\u6bcf\u4e2a\u4efb\u52a1\u5f00\u5de5\u65f6\u62ff\u4e00\u4efd\u81ea\u5df1\u7684([start]);
 * \u6362\u5f00\u5173([setAutonomous]):\u5b58\u4e0b\u6765\u7ba1\u4e4b\u540e\u7684\u4efb\u52a1,\u6b63\u5728\u8dd1\u7684\u4efb\u52a1\u4e5f\u8ddf\u7740\u6362(\u4ece\u8be2\u95ee\u6362\u6210\u81ea\u4e3b,\u4e0b\u4e00\u6b65\u8d77\u4ed8\u6b3e\u4e5f\u4e0d\u518d\u95ee)\u3002
 */
class ApprovalControl(private val store: ApprovalStore) {
    private val runs = mutableSetOf<RunApproval>()

    /**
     * [alwaysAsk] \u4e3a true \u7684\u4efb\u52a1\u4e0d\u7ba1\u5f00\u5173,\u4e00\u5f8b\u6309\u8be2\u95ee\u5f00\u5de5\u3001\u4e5f\u4e0d\u8ddf\u7740\u5f00\u5173\u53d8\u3002\u4e24\u79cd:
     * - \u7535\u8111\u7ecf MCP \u4ea4\u6765\u7684\u4efb\u52a1:\u4ed8\u6b3e\u8fd9\u4e00\u6b65\u5728\u8fd9\u7c7b\u4efb\u52a1\u91cc\u6c38\u8fdc\u4e0d\u505a(\u5ba1\u6279\u5224\u5b9a\u5bf9\u975e\u624b\u673a\u53d1\u8d77\u7684\u4e00\u5f8b\u62d2\u7edd),\u8fdc\u7aef\u6ca1\u6709\u529e\u6cd5\u8ba9\u5b83\u653e\u884c\u3002
     * - \u5bf9\u8bdd\u91cc\u6709\u901a\u77e5\u63d0\u9192\u7684\u4efb\u52a1(\u89c1 [com.orbit.assistant.core.agent.NoticeTurn]):\u5bf9\u8bdd\u91cc\u5e26\u7740\u522b\u4eba\u5199\u7684\u5b57,\u4ed8\u6b3e\u7167\u6837\u5148\u95ee\u7528\u6237\u3002
     */
    @Synchronized fun start(alwaysAsk: Boolean = false): RunApproval =
        if (alwaysAsk) RunApproval(false) else RunApproval(store.autonomous.value).also { runs += it }

    @Synchronized fun end(run: RunApproval) {
        runs -= run
    }

    @Synchronized fun setAutonomous(on: Boolean) {
        store.setAutonomous(on)
        runs.forEach { it.set(on) }
    }
}
