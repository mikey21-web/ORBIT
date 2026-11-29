package com.orbit.assistant.voicecall

import com.orbit.assistant.core.frontdesk.DeskTaskPhase
import com.orbit.assistant.core.frontdesk.DeskTaskView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * \u901a\u8bdd\u9875\u5bf9\u8bdd\u6d41\u91cc\u7684\u4e00\u6761:\u4e00\u53e5\u8bdd(\u4f60/Orbit,\u8bf4\u5230\u4e00\u534a\u7684\u662f partial),\u6216\u4e00\u5f20\u529e\u4e8b\u6b65\u9aa4\u5361\u3002
 * \u901a\u8bdd\u9875\u53ea\u653e\u8fd9\u4e00\u901a\u91cc\u7684;\u6574\u6761\u5bf9\u8bdd\u5728\u804a\u5929\u9875,\u4e4b\u524d\u7684\u901a\u8bdd\u5728\u300c\u901a\u8bdd\u8bb0\u5f55\u300d\u91cc\u3002
 */
sealed interface VoiceCallFeedItem {
    val id: Long

    data class Said(
        override val id: Long,
        val speaker: Speaker,
        val text: String,
        val partial: Boolean,
    ) : VoiceCallFeedItem

    /** \u524d\u53f0\u6d3e\u51fa\u7684\u4e00\u4ef6\u4efb\u52a1:\u6b65\u9aa4\u6309\u51fa\u73b0\u987a\u5e8f\u6392,\u6700\u540e\u4e00\u6761\u662f\u5f53\u524d\u8fd9\u6b65;[phase] \u662f\u4efb\u52a1\u6b64\u523b\u6240\u5904\u7684\u9636\u6bb5\u3002 */
    data class Task(
        override val id: Long,
        val taskId: String,
        val title: String,
        val steps: List<String>,
        val phase: DeskTaskPhase,
    ) : VoiceCallFeedItem {
        /** \u8fd8\u6ca1\u6536\u5c3e(\u5728\u505a\u3001\u6392\u961f\u3001\u7b49\u4f60\u5904\u7406)\u3002 */
        val running: Boolean get() = phase == DeskTaskPhase.Running || phase == DeskTaskPhase.Queued || phase == DeskTaskPhase.NeedsYou
    }

    enum class Speaker { User, Orbit }
}

/**
 * \u901a\u8bdd\u9875\u7684\u5bf9\u8bdd\u6d41:\u628a\u4f1a\u8bdd\u7684\u8f6c\u5199(\u542b\u8bf4\u5230\u4e00\u534a\u7684)\u548c\u524d\u53f0\u6d3e\u51fa\u7684\u4efb\u52a1\u6392\u6210\u4e00\u5217,\u7ed9\u9875\u9762\u76f4\u63a5\u753b\u6c14\u6ce1\u3002
 * \u53ea\u7ba1\u663e\u793a,\u4e0d\u5199\u5b58\u50a8(\u5199\u56de\u804a\u5929\u662f [VoiceCallTranscript] \u7684\u4e8b)\u3002\u5404\u56de\u8c03\u53ef\u80fd\u6765\u81ea\u4e0d\u540c\u7ebf\u7a0b,\u5185\u90e8\u52a0\u9501\u3002
 *
 * - \u4f60\u8bf4\u7684:partial \u6bb5\u843d\u66ff\u6362\u540c\u4e00\u6761,final \u843d\u5b9a\u3002
 * - Orbit \u8bf4\u7684:\u8349\u7a3f\u9010\u6bb5\u66ff\u6362\u540c\u4e00\u6761,final(\u6216\u88ab\u6253\u65ad\u65f6\u7684 non-final)\u843d\u5b9a\u3002
 * - \u529e\u4e8b:\u524d\u53f0\u6d3e\u51fa\u7684\u6bcf\u4ef6\u4efb\u52a1\u4e00\u5f20\u5361,\u89c1 [onTasks]\u3002
 */
class VoiceCallFeed(private val maxItems: Int = MAX_ITEMS) {
    private val _items = MutableStateFlow<List<VoiceCallFeedItem>>(emptyList())
    val items: StateFlow<List<VoiceCallFeedItem>> = _items

    private val lock = Any()
    private var nextId = 0L
    /** \u7b2c\u4e00\u6b21\u6536\u5230\u4efb\u52a1\u677f\u65f6\u5df2\u6536\u5c3e\u7684\u4efb\u52a1\u7f16\u53f7(\u4e4b\u524d\u6d3e\u7684,\u4e0d\u4e0a\u5361);\u8fd8\u6ca1\u6536\u5230\u8fc7\u65f6\u4e3a null\u3002 */
    private var ignored: Set<String>? = null
    // recent \u53ea\u6709 3 \u6761,\u6536\u96c6\u65b9\u5408\u5e76\u4e22\u4e2d\u95f4\u5feb\u7167\u65f6\u4f1a\u6eda\u8fc7\u4e2d\u95f4\u6b65\u9aa4;\u5feb\u7167\u81ea\u5e26\u7684\u5168\u7a0b steps \u624d\u662f\u5b8c\u6574\u8d26\u76ee\u3002
    private fun steps(view: DeskTaskView) =
        (view.steps.map { it.text } + view.recent + listOfNotNull(view.line)).distinct()

    fun onUser(text: String, isFinal: Boolean) = said(VoiceCallFeedItem.Speaker.User, text, partial = !isFinal)

    fun onAssistantDraft(text: String) = said(VoiceCallFeedItem.Speaker.Orbit, text, partial = true)

    /** \u52a9\u624b\u4e00\u6bb5\u8bdd\u843d\u5b9a;\u88ab\u6253\u65ad\u7684(isFinal=false)\u4e5f\u843d\u5b9a,\u8bf4\u5230\u54ea\u7b97\u54ea\u3002 */
    @Suppress("UNUSED_PARAMETER")
    fun onAssistant(text: String, isFinal: Boolean) = said(VoiceCallFeedItem.Speaker.Orbit, text, partial = false)

    /**
     * \u524d\u53f0\u8fd9\u6b21\u5bf9\u8bdd\u7684\u4efb\u52a1\u677f:\u6bcf\u4ef6\u4efb\u52a1\u4e00\u5f20\u5361(\u6309\u4efb\u52a1\u7f16\u53f7),\u7b2c\u4e00\u6b21\u51fa\u73b0\u65f6\u6392\u5230\u5bf9\u8bdd\u6d41\u672b\u5c3e,
     * \u4e4b\u540e\u6bcf\u51fa\u73b0\u4e00\u53e5\u65b0\u8fdb\u5c55\u52a0\u4e00\u6b65\u3001\u9636\u6bb5\u8ddf\u7740\u53d8\u3002\u7b2c\u4e00\u6b21\u6536\u5230\u65f6\u5df2\u7ecf\u6536\u5c3e\u7684\u662f\u4e4b\u524d\u6d3e\u7684\u65e7\u4efb\u52a1,\u4e0d\u4e0a\u5361\u3002
     */
    fun onTasks(views: List<DeskTaskView>) {
        synchronized(lock) {
            val baseline = ignored ?: views.filter { it.state in ENDED }.map { it.taskId }.toSet().also { ignored = it }
            var current = _items.value
            // \u8fd9\u901a\u91cc\u4e0a\u8fc7\u5361\u7684\u7167\u6837\u8ddf\u7740\u53d8;\u6ca1\u5361\u53c8\u5df2\u6536\u5c3e\u7684\u662f\u66f4\u65e9\u7684,\u4e0d\u4e0a\u5361
            for (view in views.filter { it.taskId !in baseline || hasCard(current, it.taskId) }) current = withTask(current, view)
            if (current !== _items.value) publish(current)
        }
    }

    private fun hasCard(current: List<VoiceCallFeedItem>, taskId: String) =
        current.any { it is VoiceCallFeedItem.Task && it.taskId == taskId }

    private fun withTask(current: List<VoiceCallFeedItem>, view: DeskTaskView): List<VoiceCallFeedItem> {
        val seen = steps(view)
        val index = current.indexOfFirst { it is VoiceCallFeedItem.Task && it.taskId == view.taskId }
        if (index < 0) return current + VoiceCallFeedItem.Task(nextId++, view.taskId, view.title, seen, view.state)
        val card = current[index] as VoiceCallFeedItem.Task
        val steps = card.steps + seen.filter { it !in card.steps }
        if (steps == card.steps && view.state == card.phase) return current
        return current.toMutableList().also { it[index] = card.copy(steps = steps, phase = view.state) }
    }

    private fun said(speaker: VoiceCallFeedItem.Speaker, text: String, partial: Boolean) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        synchronized(lock) {
            val current = _items.value
            val index = current.indexOfLast { it is VoiceCallFeedItem.Said && it.speaker == speaker && it.partial }
            publish(
                if (index >= 0) {
                    val item = current[index] as VoiceCallFeedItem.Said
                    current.toMutableList().also { it[index] = item.copy(text = clean, partial = partial) }
                } else {
                    current + VoiceCallFeedItem.Said(nextId++, speaker, clean, partial)
                },
            )
        }
    }

    /** \u8d85\u8fc7 [maxItems] \u6761\u65f6\u53ea\u7559\u6700\u65b0\u7684(\u6574\u6bb5\u90fd\u5728\u804a\u5929\u9875\u91cc)\u3002 */
    private fun publish(items: List<VoiceCallFeedItem>) {
        _items.value = if (items.size > maxItems) items.takeLast(maxItems) else items
    }

    companion object {
        const val MAX_ITEMS = 80

        private val ENDED = setOf(DeskTaskPhase.Done, DeskTaskPhase.Failed, DeskTaskPhase.Cancelled)
    }
}
