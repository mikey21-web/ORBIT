package com.orbit.assistant.chat.ui
import com.orbit.assistant.core.learn.memory.MemoryNote
import com.orbit.assistant.core.learn.skills.SkillNote
import com.orbit.assistant.memory.RunNotes
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** \u4efb\u52a1\u7ed3\u675f\u540e\u7684\u8bb0\u5fc6\u4e0e\u6280\u80fd\u63d0\u793a:\u64a4\u9500\u3001\u6279\u51c6\u3001\u6062\u590d\u3001\u5220\u9664\u3002 */
internal class ChatNoteOps(private val vm: ChatViewModel, private val session: ChatSession) {
    private val _ui = session._ui
    private val ui get() = vm.ui
    private val scope = vm.scope
    private val learning = vm.learning
    private val memoryItems = vm.memoryItems

    /** \u63d0\u793a\u8fd9\u4e00\u884c\u7684\u6587\u5b57,\u5185\u5bb9\u4ece\u6b64\u523b\u7684\u8bb0\u5fc6\u91cc\u53d6;\u90a3\u6761\u5df2\u7ecf\u5220\u6389\u65f6\u5199\u300c\u4e00\u6761\u5df2\u5220\u9664\u7684\u8bb0\u5fc6\u300d\u3002 */
    fun noteText(note: MemoryNote): String = note.text(memoryItems.value.find { it.id == note.memoryId })

    /** \u64a4\u9500\u8fd9\u6761\u8bb0\u5fc6\u6539\u52a8;\u4ee4\u724c\u5df2\u5931\u6548(\u91cd\u542f\u8fc7)\u65f6\u53ea\u628a\u300c\u64a4\u9500\u300d\u53bb\u6389\u3002 */
    fun undoNote(runId: String, note: MemoryNote) {
        val token = note.undoToken ?: return
        scope.launch {
            val ok = learning?.undo(token) ?: false
            editNotes(runId) { ex -> ex.copy(memoryNotes = if (ok) ex.memoryNotes - note else ex.memoryNotes.map { if (it == note) it.copy(undoToken = null) else it }) }
        }
    }

    /** \u505a\u6cd5:\u300c\u597d\u300d\u6279\u51c6\u3002 */
    fun approveNote(runId: String, note: MemoryNote) {
        val id = note.pendingId ?: return
        scope.launch {
            learning?.approve(id)
            editNotes(runId) { ex -> ex.copy(memoryNotes = ex.memoryNotes - note) }
        }
    }

    /** \u505a\u6cd5:\u300c\u4e0d\u8981\u300d\u64a4\u9500\u8fd9\u6b21\u65b0\u589e;\u4ee4\u724c\u6ca1\u4e86\u5c31\u76f4\u63a5\u5220\u6389\u90a3\u6761\u3002 */
    fun rejectNote(runId: String, note: MemoryNote) {
        scope.launch {
            val undone = note.undoToken?.let { learning?.undo(it) } ?: false
            if (!undone) note.pendingId?.let { learning?.forget(it) }
            editNotes(runId) { ex -> ex.copy(memoryNotes = ex.memoryNotes - note) }
        }
    }

    /** \u300c\u7528\u5230 n \u6761\u8bb0\u5fc6\u300d\u70b9\u5f00\u65f6\u7684\u5185\u5bb9;\u5df2\u5220\u6389\u7684\u4e0d\u5217\u3002 */
    fun usedMemoryTexts(ids: List<String>): List<String> {
        val byId = memoryItems.value.associateBy { it.id }
        return ids.mapNotNull { byId[it]?.content }
    }

    fun viewSkill(note: SkillNote) { note.draftId?.let { learning?.viewSkill(it) } }

    fun restoreSkill(runId: String, note: SkillNote) {
        val name = note.suspended ?: return
        scope.launch {
            learning?.restoreSkill(name)
            editNotes(runId) { ex -> ex.copy(skillNotes = ex.skillNotes - note) }
        }
    }

    fun deleteSkill(runId: String, note: SkillNote) {
        val name = note.suspended ?: return
        scope.launch {
            learning?.deleteSkill(name)
            editNotes(runId) { ex -> ex.copy(skillNotes = ex.skillNotes - note) }
        }
    }

    private suspend fun editNotes(runId: String, change: (Exchange) -> Exchange) {
        var saved: Exchange? = null
        _ui.update { ui ->
            ui.copy(exchanges = ui.exchanges.map { if (it.runId == runId) change(it).also { e -> saved = e } else it })
        }
        val ex = saved ?: return
        val conversation = _ui.value.conversationId ?: return
        learning?.save(RunNotes(conversation, runId, ex.memoryNotes, ex.usedMemory, ex.skillNotes))
    }
}
