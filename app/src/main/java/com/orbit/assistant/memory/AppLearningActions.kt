package com.orbit.assistant.memory

import android.content.Context
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.chat.ui.LearningActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** \u7ed3\u679c\u5361\u7247\u4e0a\u8bb0\u5fc6\u4e0e\u6280\u80fd\u63d0\u793a\u7684\u6309\u94ae,\u4f5c\u7528\u5728\u8fdb\u7a0b\u5185\u540c\u4e00\u4efd\u8bb0\u5fc6\u4e0e\u4e2a\u4eba\u6280\u80fd([memory])\u4e0a;\u8bfb\u5199\u90fd\u5728\u540e\u53f0\u7ebf\u7a0b\u3002 */
class AppLearningActions(private val context: Context, private val memory: MemoryRuntime) : LearningActions {
    private val store get() = memory.store()
    private val skills get() = memory.skills()

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    override suspend fun undo(token: String) = io { store.undo(token) }
    override suspend fun approve(pendingId: String) = io { store.approve(pendingId) }
    override suspend fun forget(memoryId: String) = io { store.forget(memoryId).isSuccess }
    override fun viewSkill(draftId: String) = memory.requestOpen(MemoryOpen(draftId))
    // \u6062\u590d\u65f6\u6e05\u6389\u65e7\u7ed3\u679c,\u514d\u5f97\u4e0b\u4e00\u6b21\u4e00\u4e0d\u987a\u53c8\u9a6c\u4e0a\u88ab\u505c\u7528
    override suspend fun restoreSkill(name: String) {
        io { skills.update(name) {
            it.copy(status = it.restoredStatus(), outcomes = emptyList())
        } }
    }
    override suspend fun deleteSkill(name: String) = io { skills.remove(name) }
    override suspend fun save(notes: RunNotes) {
        memory.publish(notes)
        io {
            runCatching {
                ConversationStore.shared(context).updateTurn(notes.conversationId, notes.runId) {
                    it.copy(memoryNotes = notes.memoryNotes, usedMemory = notes.usedMemory, skillNotes = notes.skillNotes)
                }
            }
        }
    }
}
