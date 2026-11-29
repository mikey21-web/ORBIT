package com.orbit.assistant.chat.ui

import com.orbit.assistant.memory.RunNotes

/** \u754c\u9762\u5bf9\u4efb\u52a1\u670d\u52a1\u80fd\u505a\u7684\u4e8b;\u771f\u673a\u4e0a\u7531 TaskService \u5b9e\u73b0,\u6d4b\u8bd5\u91cc\u6362\u6210\u8bb0\u5f55\u8c03\u7528\u3002 */
interface TaskActions {
    fun start(goal: String, conversationId: String)
    /** \u4efb\u52a1\u8fdb\u884c\u4e2d\u5728\u5b83\u7684\u5bf9\u8bdd\u91cc\u63d2\u7684\u8bdd;[messageId] \u7528\u6765\u8ddf\u8fd9\u53e5\u8bdd\u7684\u53bb\u5411\u3002 */
    fun steer(conversationId: String, messageId: String, text: String) = start(text, conversationId)
    /** \u4efb\u52a1\u8fdb\u884c\u4e2d\u5728\u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u6392\u4e0b\u4e00\u4ef6;\u5148\u6301\u4e45\u5316,\u5931\u8d25\u8fd4\u56de false\u3002[startIfIdle] \u4e3a\u5047\u53ea\u843d\u76d8,\u4e0d\u62a2\u5728\u539f\u8bdd\u4efb\u52a1\u524d\u5f00\u59cb\u3002 */
    fun enqueueFollowUp(conversationId: String, messageId: String, text: String, startIfIdle: Boolean = true): Boolean {
        start(text, conversationId)
        return true
    }
    /** \u53d6\u6d88\u4e00\u6761\u8fd8\u6ca1\u5f00\u59cb\u7684\u6392\u961f;\u5df2\u7ecf\u5f00\u59cb\u5c31\u8fd4\u56de false\u3002 */
    fun cancelFollowUp(conversationId: String, messageId: String): Boolean = false
    /** \u6253\u5f00\u8fd9\u4e2a\u5bf9\u8bdd\u65f6,\u628a\u6392\u5728\u5b83\u4e0b\u9762\u3001\u53c8\u6ca1\u4efb\u52a1\u5728\u8dd1\u7684\u4e0b\u4e00\u4ef6\u53d6\u51fa\u6765\u5f00\u59cb\u3002 */
    fun drainFollowUps(conversationId: String) {}
    fun withdrawSteer(conversationId: String, messageId: String): Boolean = false
    fun cancel()
    fun resume()
    fun takeOver()
    fun handBack()
    fun finishedMyself()
    fun skip()
    fun answer(text: String)
    /** [key] \u662f\u5361\u7247\u6240\u5c5e\u7684\u90a3\u6b21\u7533\u62a5\u3002 */
    fun approve(key: Int)
    fun decline(key: Int)
    /** \u5e76\u884c\u4efb\u52a1\u65f6\u8ba9\u670d\u52a1\u663e\u793a\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u4efb\u52a1(\u53ea\u7ba1\u663e\u793a:\u5bf9\u5916\u7684\u72b6\u6001\u6d41\u8ddf\u7740\u5b83)\u3002 */
    fun show(conversationId: String) {}

    // \u5e76\u884c\u4efb\u52a1\u65f6\u5e94\u7528\u5185\u7684\u6309\u94ae\u5e26\u7740\u5c4f\u4e0a\u7684\u5bf9\u8bdd,\u53ea\u4f5c\u7528\u4e8e\u8be5\u5bf9\u8bdd\u7684\u4efb\u52a1;\u5b83\u5df2\u7ecf\u6ca1\u6709\u4efb\u52a1\u5c31\u4f5c\u5e9f\u3002\u9ed8\u8ba4\u540c\u4e0d\u5e26\u5bf9\u8bdd\u7684\u7248\u672c\u3002
    fun cancelIn(conversationId: String) = cancel()
    fun resumeIn(conversationId: String) = resume()
    fun takeOverIn(conversationId: String) = takeOver()
    fun handBackIn(conversationId: String) = handBack()
    fun finishedMyselfIn(conversationId: String) = finishedMyself()
    fun skipIn(conversationId: String) = skip()
    fun answerIn(conversationId: String, text: String) = answer(text)
    fun approveIn(conversationId: String, key: Int) = approve(key)
    fun declineIn(conversationId: String, key: Int) = decline(key)
    /** \u5207\u6362\u8fd9\u4e2a\u5bf9\u8bdd\u4efb\u52a1\u5f53\u524d App \u7684\u58f0\u97f3(\u6062\u590d/\u518d\u9759\u4e0a);\u6ca1\u6709\u4efb\u52a1\u5c31\u4e0d\u52a8\u3002 */
    fun togglePipSoundIn(conversationId: String) {}
}

/** \u7ed3\u679c\u5361\u7247\u4e0a\u8bb0\u5fc6\u4e0e\u6280\u80fd\u63d0\u793a\u7684\u6309\u94ae;\u771f\u673a\u4e0a\u7531\u8bb0\u5fc6\u5b58\u50a8\u4e0e\u4e2a\u4eba\u6280\u80fd\u5b9e\u73b0(\u8bfb\u5199\u5728\u540e\u53f0\u7ebf\u7a0b),\u6d4b\u8bd5\u91cc\u6362\u6210\u8bb0\u5f55\u8c03\u7528\u3002 */
interface LearningActions {
    suspend fun undo(token: String): Boolean
    suspend fun approve(pendingId: String): Boolean
    /** \u64a4\u9500\u4ee4\u724c\u5df2\u5931\u6548(\u91cd\u542f\u8fc7)\u65f6\u300c\u4e0d\u8981\u300d\u76f4\u63a5\u5220\u6389\u90a3\u6761\u5f85\u6279\u51c6\u7684\u505a\u6cd5\u3002 */
    suspend fun forget(memoryId: String): Boolean
    fun viewSkill(draftId: String)
    suspend fun restoreSkill(name: String)
    suspend fun deleteSkill(name: String)
    /** \u63d0\u793a\u6539\u4e86(\u64a4\u9500\u3001\u6279\u51c6\u540e\u53bb\u6389\u90a3\u4e00\u884c):\u5b58\u8fdb\u5bf9\u8bdd\u5e76\u901a\u77e5\u754c\u9762\u3002 */
    suspend fun save(notes: RunNotes)
}
