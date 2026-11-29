package com.orbit.assistant.proactive

/**
 * \u9501\u5c4f / \u89e3\u9501\u65f6\u76d1\u542c\u8be5\u505a\u4ec0\u4e48:\u7eaf\u903b\u8f91,[ProactiveRuntime] \u53ea\u7167\u7740\u8fd4\u56de\u7684\u52a8\u4f5c\u505a\u3002
 *
 * \u4e00\u6b21\u300c\u9501\u7740\u300d\u4ece\u7b2c\u4e00\u6b21\u770b\u5230\u9501\u7740\u5f00\u59cb,\u5230\u770b\u5230\u89e3\u9501\u4e3a\u6b62;\u9501\u5c4f\u65f6\u95f4\u53ea\u5728\u8fd9\u4e00\u6bb5\u7684\u5f00\u5934\u8bb0\u4e00\u6b21\u3002
 * \u670d\u52a1\u56e0\u4e3a\u9501\u7740\u800c\u7565\u8fc7\u4e00\u6761\u901a\u77e5\u65f6\u4e5f\u7b97\u770b\u5230\u4e86\u9501\u7740,\u5e76\u4e14\u628a\u9501\u5c4f\u65f6\u95f4\u5f80\u524d\u632a\u5230\u8fd9\u6761\u901a\u77e5\u4e4b\u524d:
 * \u5e7f\u64ad\u665a\u5230\u65f6,\u9501\u5c4f\u540e\u3001\u8bb0\u4e0b\u9501\u5c4f\u65f6\u95f4\u524d\u53d1\u51fa\u7684\u901a\u77e5\u4e5f\u80fd\u5728\u89e3\u9501\u540e\u8865\u4e0a\u3002
 * \u8fdb\u7a0b\u662f\u5728\u9501\u7740\u65f6\u8d77\u6765\u7684:\u6cbf\u7528\u5b58\u7740\u7684\u9501\u5c4f\u65f6\u95f4(\u66f4\u65e9,\u53ea\u4f1a\u591a\u8865,\u91cd\u590d\u7684\u7531\u53bb\u91cd\u6321\u6389)\u3002
 *
 * \u8865\u6536\u662f\u300c\u6b20\u7740\u300d\u7684:\u4e00\u6bb5\u9501\u7740\u5f00\u59cb\u65f6\u3001\u548c [start] \u65f6\u5c31\u6b20\u4e0b\u3002\u7ed9\u51fa [Action.CatchUp] \u53ea\u662f\u8ba9\u8c03\u7528\u65b9\u53bb\u8bfb\u901a\u77e5\u680f,
 * \u8bfb\u6210\u4e86\u3001\u7531\u8c03\u7528\u65b9\u8bf4\u4e00\u58f0([caughtUp])\u624d\u7b97\u8fd8\u4e0a——\u8bfb\u901a\u77e5\u680f\u53ef\u80fd\u5931\u8d25(\u76d1\u542c\u521a\u65ad\u5f00\u3001\u7cfb\u7edf\u629b\u5f02\u5e38),\u90a3\u4e00\u6b21\u7b49\u4e8e\u6ca1\u8865:
 * \u7ed9\u51fa\u52a8\u4f5c\u5c31\u7b97\u8fd8\u4e0a\u7684\u8bdd,\u4e0b\u4e00\u6b21\u9501\u5c4f\u628a\u9501\u5c4f\u65f6\u95f4\u5f80\u540e\u4e00\u632a,\u8fd8\u5728\u901a\u77e5\u680f\u91cc\u7684\u90a3\u6279\u5c31\u843d\u5728\u5b83\u4e4b\u524d,\u518d\u4e5f\u8865\u4e0d\u56de\u6765\u3002
 * \u6b20\u7740\u65f6\u6709\u673a\u4f1a\u5c31\u518d\u8bd5([retry])\u3002
 * \u6b20\u7740\u65f6\u65b0\u7684\u4e00\u6bb5\u9501\u7740\u4e0d\u628a\u9501\u5c4f\u65f6\u95f4\u5f80\u540e\u632a(\u89e3\u9501\u540e\u3001\u76d1\u542c\u8fde\u4e0a\u4e4b\u524d\u53c8\u9501\u4e86,\u90a3\u6b21\u8865\u6536\u8fd8\u6ca1\u505a,\u5f80\u540e\u632a\u5c31\u6f0f\u4e86\u4e2d\u95f4\u53d1\u51fa\u7684\u901a\u77e5);
 * \u7565\u8fc7\u7684\u901a\u77e5\u7167\u6837\u80fd\u628a\u5b83\u5f80\u524d\u632a\u3002
 */
class ProactiveLockPolicy(lockedAtMs: Long) {
    sealed interface Action {
        /** \u628a\u9501\u5c4f\u65f6\u95f4\u5b58\u4e0b\u6765(\u8865\u6536\u6309\u5b83\u7b97)\u3002 */
        data class PersistLockedAt(val atMs: Long) : Action
        /** \u8bf7\u7cfb\u7edf\u89e3\u7ed1\u76d1\u542c(\u53ea\u5728\u8fde\u7740\u65f6\u6709\u610f\u4e49)\u3002 */
        data object Unbind : Action
        /** \u8bf7\u7cfb\u7edf\u91cd\u65b0\u7ed1\u4e0a\u76d1\u542c\u3002 */
        data object Rebind : Action
        /** \u8bfb\u4e00\u904d\u901a\u77e5\u680f,\u8865\u6536\u9501\u5c4f\u671f\u95f4\u53d1\u51fa\u7684\u3002 */
        data object CatchUp : Action
    }

    var lockedAtMs: Long = lockedAtMs
        private set
    var inLockedSpell: Boolean = false
        private set
    /** \u6709\u4e00\u6b21\u8865\u6536\u8fd8\u6ca1\u505a:[lockedAtMs] \u662f\u6700\u65e9\u90a3\u6bb5\u8fd8\u6ca1\u8865\u6536\u7684\u9501\u7740\u7684\u5f00\u5934\u3002 */
    var catchUpOwed: Boolean = true
        private set

    /** \u5f00\u59cb\u770b\u7740\u9501\u5c4f\u72b6\u6001(\u529f\u80fd\u6253\u5f00\u3001\u6216\u8fdb\u7a0b\u8d77\u6765\u65f6\u529f\u80fd\u5f00\u7740)\u3002 */
    fun start(locked: Boolean, connected: Boolean): List<Action> {
        // \u5b58\u7740\u7684\u9501\u5c4f\u65f6\u95f4\u4e4b\u540e\u7684\u8fd8\u6ca1\u8865\u6536\u8fc7
        catchUpOwed = true
        if (locked) {
            inLockedSpell = true
            return if (connected) listOf(Action.Unbind) else emptyList()
        }
        inLockedSpell = false
        return listOf(if (connected) catchUp() else Action.Rebind)
    }

    fun locked(nowMs: Long, connected: Boolean): List<Action> {
        val out = mutableListOf<Action>()
        if (!inLockedSpell) {
            inLockedSpell = true
            // \u4e0a\u4e00\u6b21\u8865\u6536\u8fd8\u6b20\u7740:\u9501\u5c4f\u65f6\u95f4\u7559\u5728\u90a3\u6bb5\u7684\u5f00\u5934
            if (!catchUpOwed) {
                catchUpOwed = true
                lockedAtMs = nowMs
                out += Action.PersistLockedAt(nowMs)
            }
        }
        if (connected) out += Action.Unbind
        return out
    }

    fun unlocked(connected: Boolean): List<Action> {
        if (!inLockedSpell) return emptyList()
        inLockedSpell = false
        // \u6ca1\u89e3\u7ed1\u6210\u529f(\u8fd8\u8fde\u7740)\u5c31\u4e0d\u4f1a\u518d\u6709\u300c\u8fde\u4e0a\u300d,\u76f4\u63a5\u8865\u6536
        return listOf(if (connected) catchUp() else Action.Rebind)
    }

    /** \u670d\u52a1\u8bfb\u5230\u9501\u7740,\u7565\u8fc7\u4e86\u4e00\u6761 [postedAtMs] \u53d1\u51fa\u7684\u901a\u77e5\u3002 */
    fun ignoredWhileLocked(postedAtMs: Long, connected: Boolean): List<Action> {
        val before = postedAtMs - 1
        val out = mutableListOf<Action>()
        if (!inLockedSpell) {
            inLockedSpell = true
            // \u6b20\u7740\u8865\u6536\u65f6\u53ea\u5f80\u524d\u632a
            if (!catchUpOwed || before < lockedAtMs) {
                lockedAtMs = before
                out += Action.PersistLockedAt(before)
            }
            catchUpOwed = true
        } else if (before < lockedAtMs) {
            lockedAtMs = before
            out += Action.PersistLockedAt(before)
        }
        if (connected) out += Action.Unbind
        return out
    }

    /** \u7cfb\u7edf\u628a\u76d1\u542c\u8fde\u4e0a\u4e86:\u9501\u7740\u5c31\u8bf7\u5b83\u89e3\u7ed1,\u6ca1\u9501\u5c31\u8865\u6536\u3002 */
    fun connected(locked: Boolean, nowMs: Long): List<Action> =
        if (locked) locked(nowMs, connected = true) else listOf(catchUp())

    /** \u8ba9\u8c03\u7528\u65b9\u53bb\u8865\u6536;\u8fd8\u6ca1\u8fd8\u4e0a,\u7b49\u5b83\u8bf4\u8bfb\u6210\u4e86([caughtUp])\u3002 */
    private fun catchUp(): Action = Action.CatchUp

    /** \u8c03\u7528\u65b9\u8bfb\u901a\u77e5\u680f\u8bfb\u6210\u4e86(\u8bfb\u51fa\u6765\u662f\u7a7a\u7684\u4e5f\u7b97):\u6b20\u7740\u7684\u8fd8\u4e0a\u4e86\u3002 */
    fun caughtUp() {
        catchUpOwed = false
    }

    /** \u8fd8\u6b20\u7740\u8865\u6536\u3001\u73b0\u5728\u6ca1\u9501\u3001\u76d1\u542c\u8fde\u7740:\u518d\u8bd5\u4e00\u6b21\u3002\u522b\u7684\u60c5\u51b5\u4ec0\u4e48\u90fd\u4e0d\u505a(\u9501\u7740\u7684\u7b49\u89e3\u9501,\u6ca1\u8fde\u4e0a\u7684\u7b49\u8fde\u4e0a,\u90a3\u65f6\u81ea\u4f1a\u8865\u6536)\u3002 */
    fun retry(locked: Boolean, connected: Boolean): List<Action> =
        if (catchUpOwed && !locked && !inLockedSpell && connected) listOf(catchUp()) else emptyList()
}
