package com.orbit.assistant.cap.phone.shell

/**
 * \u6536\u5c3e\u65f6\u632a\u5230\u4e3b\u5c4f\u540e\u9762\u7684\u4efb\u52a1,\u7b49\u5b83\u4eec\u771f\u7684\u9000\u5230\u7528\u6237\u770b\u4e0d\u89c1\u7684\u5730\u65b9(\u7eaf\u903b\u8f91,\u4e0d\u78b0\u7cfb\u7edf\u63a5\u53e3,\u5355\u5143\u6d4b\u8bd5\u76f4\u63a5\u6d4b)\u3002
 *
 * \u632a\u8fc7\u53bb\u4ee5\u540e\u7cfb\u7edf\u8981\u653e\u4e00\u6bb5 TO_BACK \u8fc7\u6e21,\u8fd9\u671f\u95f4 TaskInfo.isVisible \u4ecd\u662f true,\u4e0d\u80fd\u62ff\u67d0\u4e00\u6b21\u8bfb\u5230\u7684\u300c\u770b\u5f97\u89c1\u300d\u5f53\u5931\u8d25,
 * \u6240\u4ee5\u9694 [POLL_MS] \u770b\u4e00\u6b21:\u90fd\u770b\u4e0d\u89c1\u4e86\u5c31\u5b9a\u4e0b\u6765;\u8fd8\u770b\u5f97\u89c1\u7684\u6bcf\u9694 [REORDER_EVERY_MS] \u518d\u6392\u4e00\u6b21\u5230\u6700\u540e\u9762;
 * \u5230 [TIMEOUT_MS] \u8fd8\u770b\u5f97\u89c1\u7684\u4e0d\u80fd\u7559\u5728\u7528\u6237\u773c\u524d,\u4ea4\u7ed9\u9000\u8def([Plan.Done.fallback]):\u632a\u56de Orbit \u7684\u5c4f\u968f\u5c4f\u5173\u6389,\u632a\u4e0d\u56de\u518d\u76f4\u63a5\u5173\u6389
 * (\u548c\u632a\u8fc7\u53bb\u53c8\u51fa\u58f0\u7684\u540c\u4e00\u6761\u8def),\u7ed3\u679c\u91cc\u8bb0\u6210\u6ca1\u7559\u4e0b\u3002\u5df2\u7ecf\u4e0d\u5728\u4e3b\u5c4f\u7684(\u88ab\u522b\u7684\u4efb\u52a1\u62ff\u53bb\u7528\u4e86,\u6216\u5df2\u7ecf\u5173\u4e86)\u4e0d\u518d\u7ba1,\u4e5f\u4e0d\u7b97\u7559\u4e0b\u3002
 */
object SettleBehind {
    const val TIMEOUT_MS = 2_000L
    const val REORDER_EVERY_MS = 750L
    const val POLL_MS = 100L

    /** \u4e00\u4e2a\u632a\u8fc7\u53bb\u7684\u4efb\u52a1\u6b64\u523b\u7684\u6837\u5b50:[onMain] \u8fd8\u5728\u4e3b\u5c4f\u4e0a;[visible] \u5728\u4e3b\u5c4f\u770b\u5f97\u89c1(\u8bfb\u4e0d\u5230 isVisible \u65f6\u8c03\u7528\u65b9\u6309\u300c\u662f\u4e0d\u662f\u4e3b\u5c4f\u6700\u4e0a\u9762\u300d\u7ed9)\u3002 */
    data class Seen(val id: Int, val onMain: Boolean, val visible: Boolean)

    sealed interface Plan {
        /** \u8fd8\u5728\u8fc7\u6e21:[reorder] \u662f\u8fd9\u4e00\u8f6e\u8981\u518d\u6392\u5230\u6700\u540e\u9762\u7684(\u53ef\u80fd\u4e3a\u7a7a),[gone] \u4ece\u6b64\u4e0d\u518d\u8ddf;\u8fc7 [POLL_MS] \u518d\u770b\u3002 */
        data class Wait(val reorder: Set<Int>, val gone: Set<Int>) : Plan

        /** \u5b9a\u4e86:[kept] \u7559\u5728\u4e3b\u5c4f\u540e\u9762;[fallback] \u8d85\u65f6\u8fd8\u770b\u5f97\u89c1,\u8d70\u9000\u8def;[gone] \u5df2\u4e0d\u5728\u4e3b\u5c4f\u3002 */
        data class Done(val kept: Set<Int>, val fallback: Set<Int>, val gone: Set<Int>) : Plan
    }

    /**
     * \u8fd9\u4e00\u8f6e\u600e\u4e48\u529e\u3002[moved] \u662f\u8fd8\u5728\u8ddf\u7684\u4efb\u52a1,[seen] \u662f\u5b83\u4eec\u6b64\u523b\u7684\u6837\u5b50(\u6ca1\u5217\u51fa\u7684\u5f53\u4f5c\u5df2\u4e0d\u5728\u4e3b\u5c4f),
     * [elapsedMs] \u662f\u4ece\u5f00\u59cb\u7b49\u8d77\u8fc7\u4e86\u591a\u4e45,[sinceReorderMs] \u662f\u79bb\u4e0a\u6b21\u518d\u6392\u8fc7\u4e86\u591a\u4e45(\u8fd8\u6ca1\u6392\u8fc7\u4e3a null)\u3002
     */
    fun plan(moved: Set<Int>, seen: List<Seen>, elapsedMs: Long, sinceReorderMs: Long?): Plan {
        val byId = seen.associateBy { it.id }
        val gone = moved.filterTo(LinkedHashSet()) { byId[it]?.onMain != true }
        val front = moved.filterTo(LinkedHashSet()) { byId[it]?.let { s -> s.onMain && s.visible } == true }
        val behind = moved - gone - front
        if (front.isEmpty()) return Plan.Done(behind, emptySet(), gone)
        if (elapsedMs >= TIMEOUT_MS) return Plan.Done(behind, front, gone)
        val due = sinceReorderMs == null || sinceReorderMs >= REORDER_EVERY_MS
        return Plan.Wait(if (due) front else emptySet(), gone)
    }

    /**
     * \u7b49\u5b8c\u4ee5\u540e\u3001\u56de\u5230\u9501\u91cc\u518d\u5b9a\u4e00\u6b21(\u7b49\u7684\u65f6\u5019\u4e0d\u5360\u9501,\u8fd9\u6bb5\u65f6\u95f4\u91cc\u4efb\u52a1\u53ef\u80fd\u88ab\u522b\u7684\u4efb\u52a1\u62ff\u8d70)\u3002[moved] \u662f\u632a\u8fc7\u53bb\u7684\u5168\u90e8,
     * [fallback] \u662f\u7b49\u5230\u8d85\u65f6\u8fd8\u770b\u5f97\u89c1\u7684,[seen] \u662f\u6b64\u523b\u4e3b\u5c4f\u4e0a\u7684\u6837\u5b50:\u4e0d\u5728\u4e3b\u5c4f\u7684\u4e0d\u518d\u7b97\u7559\u4e0b;\u8d70\u9000\u8def\u7684\u53ea\u9650\u8d85\u65f6\u90a3\u51e0\u4e2a\u3001\u6b64\u523b\u4ecd\u770b\u5f97\u89c1\u7684;
     * \u539f\u672c\u5df2\u9000\u5230\u540e\u9762\u3001\u6b64\u523b\u53c8\u770b\u5f97\u89c1\u7684\u662f\u7528\u6237\u81ea\u5df1\u70b9\u5f00\u7684,\u7167\u7559\u4e0d\u52a8\u3002
     */
    fun closeOut(moved: Set<Int>, fallback: Set<Int>, seen: List<Seen>): Plan.Done {
        val byId = seen.associateBy { it.id }
        val gone = moved.filterTo(LinkedHashSet()) { byId[it]?.onMain != true }
        val front = (fallback intersect moved).filterTo(LinkedHashSet()) { byId[it]?.let { s -> s.onMain && s.visible } == true }
        return Plan.Done(moved - gone - front, front, gone)
    }
}
