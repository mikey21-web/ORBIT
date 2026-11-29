package com.orbit.assistant.core.frontdesk

/** \u524d\u53f0\u7684\u4efb\u52a1\u677f:\u628a\u8fd9\u6b21\u5bf9\u8bdd\u6d3e\u8fc7\u7684\u4efb\u52a1\u5217\u6210\u51e0\u884c\u5b57,\u6bcf\u8f6e\u653e\u8fdb\u524d\u53f0\u7684\u4e0a\u4e0b\u6587,\u524d\u53f0\u770b\u7740\u8bf4,\u4e0d\u7528\u81ea\u5df1\u53bb\u67e5\u3002 */
object DeskBoard {
    /** \u6bcf\u4ef6\u4efb\u52a1\u4e00\u884c:\u7f16\u53f7\u3001\u6807\u9898\u3001\u72b6\u6001(\u6392\u961f\u65f6\u5e26\u6392\u7b2c\u51e0)\u3001\u8fdb\u5c55;\u6ca1\u6709\u4efb\u52a1\u65f6\u4e3a null\u3002 */
    fun render(views: List<DeskTaskView>): String? = views.takeIf { it.isNotEmpty() }?.joinToString("\n") { view ->
        val state = when (view.state) {
            DeskTaskPhase.Queued -> view.position?.let { "queued (position $it)" } ?: "queued"
            else -> word(view.state)
        }
        listOfNotNull("- task_id ${view.taskId}", view.title, state, progress(view)).joinToString(" · ")
    }

    /** \u5728\u505a\u3001\u8981\u4f60\u5904\u7406\u7684\u5217\u51fa\u6700\u8fd1\u51e0\u6761\u8fdb\u5c55(\u65e7\u7684\u5728\u524d);\u5176\u4f59\u72b6\u6001\u53ea\u5217\u5f53\u524d\u4e00\u53e5\u3002 */
    private fun progress(view: DeskTaskView): String? = when (view.state) {
        DeskTaskPhase.Running, DeskTaskPhase.NeedsYou -> view.recent.takeIf { it.isNotEmpty() }?.joinToString(" → ") ?: view.line
        else -> view.line
    }

    private fun word(phase: DeskTaskPhase): String = when (phase) {
        DeskTaskPhase.Running -> "running"
        DeskTaskPhase.Queued -> "queued"
        DeskTaskPhase.NeedsYou -> "needs_you"
        DeskTaskPhase.Done -> "done"
        DeskTaskPhase.Failed -> "failed"
        DeskTaskPhase.Cancelled -> "cancelled"
    }
}
