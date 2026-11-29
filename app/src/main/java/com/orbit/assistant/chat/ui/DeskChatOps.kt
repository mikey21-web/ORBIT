package com.orbit.assistant.chat.ui

import com.orbit.assistant.R
import com.orbit.assistant.chat.RetryAttachmentStatus
import com.orbit.assistant.core.agent.DeskTurn
import com.orbit.assistant.core.agent.Turn
import com.orbit.assistant.core.agent.UserWords
import com.orbit.assistant.core.frontdesk.DESK_RESULT_MAX_CHARS
import com.orbit.assistant.core.frontdesk.DeskBrain
import com.orbit.assistant.core.frontdesk.DeskEvent
import com.orbit.assistant.core.frontdesk.DeskReport
import com.orbit.assistant.core.frontdesk.DeskSurface
import com.orbit.assistant.core.frontdesk.DeskToolExecutor
import com.orbit.assistant.core.frontdesk.DeskTools
import com.orbit.assistant.core.frontdesk.DeskWords
import com.orbit.assistant.core.frontdesk.FrontDesk
import com.orbit.assistant.core.frontdesk.ReplyContext
import com.orbit.assistant.frontdesk.DeskNotifier
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.settings.ModelChoice
import com.orbit.assistant.settings.Problem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** \u804a\u5929\u9875\u63a5\u524d\u53f0\u8981\u7684\u4e09\u6837\u4e1c\u897f,\u7531 app \u88c5\u914d,\u6d4b\u8bd5\u6362\u6210\u5047\u7684\u3002 */
class DeskChatDeps(
    /** \u8fd9\u6761\u4f1a\u8bdd\u5e38\u9a7b\u7684\u524d\u53f0;\u7b2c\u4e00\u6b21\u8981\u65f6\u4f1a\u8bfb\u4f1a\u8bdd\u8bb0\u5f55,\u5728 io \u4e0a\u8c03\u3002 */
    val desk: (conversationId: String) -> FrontDesk,
    /** \u804a\u5929\u9875\u7528\u7684\u524d\u53f0\u5de5\u5177\u6267\u884c\u5668;[DeskWords] \u7531\u804a\u5929\u9875\u7ed9(\u6838\u5bf9\u8fd9\u6bb5\u786e\u5b9e\u662f\u7528\u6237\u5728\u8fd9\u6761\u4f1a\u8bdd\u91cc\u6253\u8fc7\u7684,\u4ea4\u51fa\u6240\u5728\u7684\u6574\u53e5)\u3002 */
    val executor: (conversationId: String, words: DeskWords) -> DeskToolExecutor,
    /**
     * \u6309\u6b64\u523b\u8bbe\u7f6e\u91cc\u7684\u6a21\u578b\u65b0\u9020\u4e00\u4e2a\u8fd9\u6761\u4f1a\u8bdd\u7684\u6587\u5b57\u524d\u53f0;\u6ca1\u914d\u6a21\u578b\u65f6\u4e3a null(\u53d1\u51fa\u53bb\u62e6\u4e0b,\u5f15\u5bfc\u53bb\u6a21\u578b\u8bbe\u7f6e)\u3002
     * \u6bcf\u4e00\u8f6e(\u56de\u8bdd\u3001\u6c47\u62a5)\u90fd\u65b0\u9020\u4e00\u4e2a,\u6240\u4ee5\u8bbe\u7f6e\u91cc\u6362\u4e86\u6a21\u578b,\u4e0b\u4e00\u53e5\u5c31\u7528\u65b0\u7684\u3002
     */
    val brain: (conversationId: String, mainOverride: ModelChoice?) -> DeskBrain?,
    /** \u7ed9\u8fd8\u6ca1\u6709\u6807\u9898\u3001\u4e5f\u8fd8\u6ca1\u5b58\u8fc7\u4e00\u8f6e\u7684\u4f1a\u8bdd\u6309\u7b2c\u4e00\u53e5\u8bdd\u8d77\u6807\u9898(\u89c1 [com.orbit.assistant.chat.ConversationTitler.ensure])\u3002 */
    val title: suspend (conversationId: String, first: String) -> Unit = { _, _ -> },
)

/**
 * \u804a\u5929\u9875\u548c\u524d\u53f0\u4e4b\u95f4\u7684\u4e00\u5c42,\u8ddf\u7740\u5c4f\u4e0a\u7684\u4f1a\u8bdd:\u6536\u8fd9\u6761\u4f1a\u8bdd\u7684\u4efb\u52a1\u677f(\u5361\u7247\u548c\u300c\u5728\u529e\u300d\u6761\u770b\u5b83);
 * \u9875\u9762\u5f00\u7740\u65f6\u63a5\u4e0a\u8fd9\u6761\u4f1a\u8bdd\u7684\u524d\u53f0,\u540e\u53f0\u7684\u6c47\u62a5\u7531\u8fd9\u91cc\u8bf4;\u9875\u9762\u4e0d\u5728\u65f6\u4e0d\u63a5,\u6c47\u62a5\u4ea4\u7ed9\u515c\u5e95(\u5199\u56de\u4f1a\u8bdd\u3001\u53d1\u901a\u77e5),\u8fd9\u91cc\u4e0d\u53e6\u505a\u8282\u6d41\u3002
 */
internal class ChatDesk(private val vm: ChatViewModel, private val session: ChatSession, private val deps: DeskChatDeps) {
    private val _ui = session._ui
    private val lines = HashMap<String, DeskChatOps>()
    private val shown = MutableStateFlow(false)
    private val children = ConcurrentHashMap<String, Boolean>()

    /** \u804a\u5929\u9875\u5728\u4e0d\u5728\u5c4f\u4e0a(\u754c\u9762\u6309\u751f\u547d\u5468\u671f\u62a5);\u9ed8\u8ba4\u4e0d\u5728,\u6c47\u62a5\u90fd\u4ea4\u7ed9\u515c\u5e95\u3002 */
    fun pageShown(value: Boolean) {
        shown.value = value
    }

    /** \u9875\u9762\u5f00\u7740,\u800c\u4e14\u5c4f\u4e0a\u5c31\u662f\u8fd9\u6761\u4f1a\u8bdd\u3002 */
    fun showing(conversationId: String) = shown.value && _ui.value.conversationId == conversationId

    /**
     * \u8fd9\u6761\u4f1a\u8bdd\u7531\u524d\u53f0\u63a5\u3002\u524d\u53f0\u6d3e\u51fa\u53bb\u7684\u5b50\u4efb\u52a1\u7684\u5bf9\u8bdd([com.orbit.assistant.chat.ConversationStore.deskParent])\u4e0d\u53e6\u8d77\u524d\u53f0:
     * \u5728\u90a3\u91cc\u6253\u7684\u5b57\u7167\u65e7\u76f4\u63a5\u5bf9\u5b83\u7684\u4efb\u52a1\u8bf4(\u5728\u8dd1\u65f6\u63d2\u8bdd\u3001\u7b49\u56de\u7b54\u65f6\u56de\u7b54\u3001\u7a7a\u7740\u65f6\u5f00\u65b0\u7684\u4e00\u4ef6)\u3002\u8fd8\u6ca1\u6709\u7f16\u53f7\u7684\u65b0\u5bf9\u8bdd\u7531\u524d\u53f0\u63a5\u3002
     * \u662f\u4e0d\u662f\u5b50\u5bf9\u8bdd\u5728\u6d3e\u51fa\u65f6\u5c31\u5b9a\u4e86,\u8bb0\u4e00\u6b21\u3002
     */
    fun handles(conversationId: String?): Boolean =
        conversationId == null || !children.getOrPut(conversationId) { vm.store.deskParent(conversationId) != null }

    /** \u8fd9\u6761\u4f1a\u8bdd\u7684\u524d\u53f0\u5165\u53e3;\u540c\u4e00\u6761\u4f1a\u8bdd\u4e00\u76f4\u662f\u540c\u4e00\u4e2a(\u5b83\u8bb0\u7740\u8fd9\u6761\u4f1a\u8bdd\u7684\u524d\u53f0\u8bf4\u8fc7\u7684\u8bdd)\u3002 */
    fun line(conversationId: String): DeskChatOps = synchronized(lines) {
        lines.getOrPut(conversationId) { DeskChatOps(conversationId, vm, session, deps, this) }
    }

    /** \u95ee\u9898\u5361\u4e0a\u70b9\u4e86\u4e00\u4e2a\u9009\u9879:\u539f\u8bdd\u76f4\u63a5\u56de\u7ed9\u5c4f\u4e0a\u8fd9\u6761\u4f1a\u8bdd\u6d3e\u51fa\u7684\u4efb\u52a1 [taskId],\u4e0d\u7ecf\u524d\u53f0\u6a21\u578b\u3002 */
    fun answer(taskId: String, words: String) {
        val id = _ui.value.conversationId ?: return
        vm.scope.launch(vm.io) { deps.desk(id).answer(taskId, words) }
    }

    /** \u8fdb\u5ea6\u6761\u6216\u95ee\u9898\u5361\u4e0a\u70b9\u4e86\u505c\u6b62:\u505c\u4e0b\u5c4f\u4e0a\u8fd9\u6761\u4f1a\u8bdd\u6d3e\u51fa\u7684\u4efb\u52a1 [taskId]\u3002 */
    fun cancel(taskId: String) {
        val id = _ui.value.conversationId ?: return
        vm.scope.launch(vm.io) { deps.desk(id).cancel(taskId) }
    }

    /** \u8f93\u5165\u6846\u7684\u505c\u6b62\u952e:\u505c\u4e0b\u5c4f\u4e0a\u8fd9\u6761\u4f1a\u8bdd\u91cc\u524d\u53f0\u8fd8\u6ca1\u56de\u5b8c\u7684\u8bdd,\u548c\u5b83\u6d3e\u51fa\u53bb\u3001\u8fd8\u5728\u8dd1\u7684\u6bcf\u4e00\u4ef6\u3002 */
    fun stopAll() {
        val id = _ui.value.conversationId ?: return
        line(id).stopReplies()
        _ui.value.deskTasks.forEach { cancel(it.taskId) }
    }

    fun start() {
        vm.scope.launch {
            combine(_ui.map { it.conversationId }.distinctUntilChanged(), shown) { id, s -> id to s }
                .distinctUntilChanged()
                .collectLatest { (id, s) -> if (id != null) follow(id, s) }
        }
        // \u4f1a\u8bdd\u5220\u6389\u4e86:\u5b83\u7684\u524d\u53f0\u5165\u53e3\u4e00\u5e76\u4e22\u6389(\u524d\u53f0\u672c\u8eab\u7531\u524d\u53f0\u767b\u8bb0\u5904\u6536\u6389,\u540e\u53f0\u4efb\u52a1\u4e0d\u78b0)
        vm.scope.launch { vm.store.deletions.collect { id -> synchronized(lines) { lines.remove(id) }; children.remove(id) } }
    }

    private suspend fun follow(id: String, attach: Boolean) = coroutineScope {
        // \u5b50\u4efb\u52a1\u7684\u5bf9\u8bdd\u4e0d\u9020\u524d\u53f0,\u4e5f\u4e0d\u63a5\u4e0a
        if (!withContext(vm.io) { handles(id) }) return@coroutineScope
        val desk = withContext(vm.io) { deps.desk(id) }
        val surface = line(id)
        var handle: AutoCloseable? = null
        try {
            // \u9875\u9762\u5f00\u7740\u624d\u63a5\u4e0a\u524d\u53f0;\u522b\u7684\u5165\u53e3(\u6bd4\u5982\u901a\u8bdd)\u6b63\u63a5\u7740\u65f6\u4e0d\u62a2,\u5b83\u65ad\u5f00\u3001\u7a7a\u51fa\u6765\u4e86\u518d\u63a5\u56de
            if (attach) launch { desk.attached.collect { if (it == null) handle = desk.attach(surface) } }
            // \u548c\u754c\u9762\u72b6\u6001\u4e00\u8d77\u770b:\u6362\u5bf9\u8bdd\u91cd\u5efa\u754c\u9762\u65f6\u4efb\u52a1\u677f\u6e05\u7a7a\u4e86,\u7f16\u53f7\u6ca1\u53d8\u4e5f\u8981\u8865\u56de\u53bb
            combine(desk.active, _ui) { views, _ -> views }.collect { views ->
                _ui.update { if (it.conversationId == id && it.deskTasks != views) it.copy(deskTasks = views) else it }
            }
        } finally {
            handle?.close()
        }
    }
}

/**
 * \u804a\u5929\u9875\u91cc\u4e00\u6761\u4f1a\u8bdd\u7684\u524d\u53f0:\u7528\u6237\u6253\u7684\u5b57\u4ea4\u7ed9\u8fd9\u6761\u4f1a\u8bdd\u7684\u6587\u5b57\u524d\u53f0,\u5b83\u7684\u56de\u8bdd\u4e00\u6bb5\u4e00\u6bb5\u6d41\u8fdb\u90a3\u4e00\u95ee\u4e00\u7b54([Exchange.deskReply]),
 * \u6d3e\u51fa\u7684\u4efb\u52a1\u6302\u6210\u540c\u4e00\u8f6e\u4e0b\u9762\u7684\u5361\u7247([Exchange.deskTasks]);\u6bcf\u4e00\u8f6e\u5b58\u6210 `status = desk` \u7684\u4e00\u8f6e,\u5e26\u8fd9\u4e00\u8f6e\u6d3e\u51fa\u7684\u4efb\u52a1\u3002
 * \u540e\u53f0\u6709\u8be5\u8bf4\u7684\u53d8\u5316\u3001\u9875\u9762\u6b63\u5f00\u7740\u8fd9\u6761\u4f1a\u8bdd\u65f6,\u7531\u524d\u53f0\u8bf4\u4e00\u53e5,\u5b58\u6210\u4e00\u884c `desk_report`;\u9875\u9762\u4e0d\u5728\u65f6\u8fd4\u56de false,\u4ea4\u7ed9\u515c\u5e95\u3002
 *
 * \u56de\u8bdd\u548c\u6c47\u62a5\u4e00\u6761\u4e00\u6761\u6765(\u524d\u4e00\u53e5\u56de\u5b8c\u624d\u56de\u4e0b\u4e00\u53e5):\u524d\u53f0\u8fd8\u5728\u56de\u7684\u65f6\u5019\u8f93\u5165\u6846\u7167\u6837\u80fd\u53d1,\u53d1\u51fa\u53bb\u7684\u6392\u5728\u540e\u9762,\u6d3e\u5355\u4e0d\u4f1a\u56e0\u4e3a\u62a2\u8bdd\u4e22\u6389\u3002
 * \u524d\u53f0\u4ea4\u7ed9\u540e\u53f0\u7684\u539f\u8bdd\u8981\u6838\u5bf9:\u662f\u7528\u6237\u5728\u8fd9\u6761\u4f1a\u8bdd\u91cc\u8bf4\u8fc7\u7684\u8bdd(\u8fd9\u4e00\u53e5\u6216\u4e4b\u524d\u7684,\u6574\u53e5\u6216\u5176\u4e2d\u4e00\u6bb5)\u624d\u8ba4,\u4ea4\u7ed9\u540e\u53f0\u7684\u662f\u90a3\u4e00\u6574\u53e5;
 * \u53d6\u6d88\u53ea\u8ba4\u7528\u6237\u6b63\u5728\u56de\u7684\u8fd9\u4e00\u53e5\u3002\u6c47\u62a5\u7684\u4e00\u8f6e\u4e0d\u662f\u7528\u6237\u5f00\u7684\u53e3,\u524d\u53f0\u7684\u5de5\u5177\u4e00\u6982\u4e0d\u8ba4\u539f\u8bdd(\u53ea\u80fd\u628a\u4e8b\u8bf4\u7ed9\u7528\u6237\u542c)\u3002
 *
 * \u524d\u53f0\u8ddf\u7740\u4f1a\u8bdd\u8d70:\u6bcf\u4e00\u8f6e\u90fd\u6309\u6b64\u523b\u7684\u6a21\u578b\u65b0\u9020\u524d\u53f0,\u7528\u8fd9\u6761\u4f1a\u8bdd\u5b58\u4e0b\u7684\u8f6e\u6b21\u57ab\u4e0a(\u548c\u901a\u8bdd\u6253\u5f00\u65f6\u540c\u4e00\u6761\u8def),
 * \u6240\u4ee5\u901a\u8bdd\u91cc\u5199\u8fdb\u6765\u7684\u8f6e\u6b21\u3001\u9875\u9762\u4e0d\u5728\u65f6\u515c\u5e95\u5199\u4e0b\u7684\u6c47\u62a5\u3001\u8bbe\u7f6e\u91cc\u6362\u7684\u6a21\u578b,\u4e0b\u4e00\u53e5\u90fd\u5df2\u7ecf\u7b97\u4e0a;\u901a\u8bdd\u91cc\u8bf4\u8fc7\u7684\u8bdd\u4e5f\u8ba4\u4f5c\u7528\u6237\u7684\u539f\u8bdd\u3002
 * \u5e26\u9644\u4ef6\u7684\u4e00\u53e5\u4e0d\u7ecf\u524d\u53f0\u6a21\u578b,\u76f4\u63a5\u6d3e\u6210\u4e00\u4ef6\u65b0\u4efb\u52a1([sendFiles])\u3002
 */
internal class DeskChatOps(
    private val conversationId: String,
    private val vm: ChatViewModel,
    session: ChatSession,
    private val deps: DeskChatDeps,
    private val page: ChatDesk,
) : DeskSurface {
    private val _ui = session._ui
    private val turns = Mutex()
    private var executor: DeskToolExecutor? = null

    /** \u6c47\u62a5\u4e00\u8f6e\u7528\u7684\u6267\u884c\u5668:\u4e0d\u8ba4\u4efb\u4f55\u539f\u8bdd(\u89c1 [DeskWords.None])\u3002 */
    private var reportExecutor: DeskToolExecutor? = null

    /** \u8fd9\u6761\u4f1a\u8bdd\u91cc\u7528\u6237\u8bf4\u8fc7\u7684\u8bdd:\u5b58\u4e0b\u7684(\u6bcf\u4e00\u8f6e\u524d\u91cd\u8bfb,\u5305\u62ec\u901a\u8bdd\u91cc\u8bf4\u7684)\u548c\u8fd9\u6b21\u6253\u5f00\u540e\u53d1\u7684\u3002 */
    private val said = CopyOnWriteArrayList<String>()

    /** \u524d\u53f0\u6b63\u5728\u56de\u7684\u8fd9\u4e00\u53e5(\u7528\u6237\u81ea\u5df1\u8bf4\u7684\u90e8\u5206);\u4e0d\u5728\u56de\u8bdd\u65f6\u4e3a null\u3002\u53d6\u6d88\u53ea\u8ba4\u5b83\u3002 */
    @Volatile private var current: String? = null

    /** \u8fd8\u6ca1\u56de\u5b8c\u7684\u8bdd(\u542b\u6c47\u62a5\u3001\u6392\u961f\u56de\u590d)\u548c\u9644\u4ef6\u6d3e\u53d1;\u8f93\u5165\u6846\u7684\u505c\u6b62\u952e\u4e00\u8d77\u505c\u6389\u3002 */
    private val replies = java.util.concurrent.ConcurrentHashMap.newKeySet<Job>()

    private class Stopped : CancellationException("Chat stopped")

    /** \u505c\u4e0b\u8fd9\u6761\u4f1a\u8bdd\u7684\u524d\u53f0\u5de5\u4f5c,\u4e0d\u53d6\u6d88\u5e38\u9a7b\u524d\u53f0\u7684\u6c47\u62a5\u6295\u9012\u5faa\u73af\u3002 */
    fun stopReplies() { replies.toList().forEach { it.cancel(Stopped()) } }

    private fun <T : Job> tracked(job: T): T = job.also {
        replies += job
        job.invokeOnCompletion { replies -= job }
    }

    /** \u9644\u4ef6\u8fd8\u5728\u5bfc\u5165\u5f53\u524d\u4f1a\u8bdd\u3001\u5c1a\u672a\u6d3e\u7ed9\u5b50\u4efb\u52a1\u65f6\u4e5f\u5c5e\u4e8e\u8fd9\u6b21\u53d1\u9001\u3002 */
    fun trackAttachmentImport(job: Job) { tracked(job) }

    /** \u8d77\u6807\u9898\u8fd9\u4ef6\u4e8b\u8fd9\u6761\u5165\u53e3\u505a\u8fc7\u6ca1\u6709\u3002 */
    @Volatile private var named = false

    /** \u804a\u5929\u9875\u7ed9\u6267\u884c\u5668\u7684\u539f\u8bdd\u6838\u5bf9:\u843d\u5728\u7528\u6237\u8bf4\u8fc7\u7684\u54ea\u4e00\u53e5\u91cc(\u5148\u770b\u6b63\u5728\u56de\u7684\u8fd9\u4e00\u53e5,\u518d\u4ece\u8fd1\u5f80\u8fdc),\u4ea4\u51fa\u90a3\u4e00\u6574\u53e5\u3002 */
    private val words = object : DeskWords {
        override fun said(fragment: String): String? {
            val w = fragment.trim().ifEmpty { return null }
            current?.takeIf { w in it }?.let { return it }
            return said.lastOrNull { w in it }
        }

        override fun saidNow(fragment: String): String? {
            val w = fragment.trim().ifEmpty { return null }
            return current?.takeIf { w in it }
        }
    }

    /**
     * \u628a [text](\u5df2\u5e26\u4e0a\u5f15\u7528)\u4ea4\u7ed9\u524d\u53f0:\u9a6c\u4e0a\u52a0\u4e00\u884c\u7528\u6237\u6c14\u6ce1\u548c\u300c\u5728\u60f3\u300d,\u56de\u8bdd\u5728\u540e\u53f0\u6d41\u8fdb\u6765\u3002
     * \u6ca1\u914d\u6a21\u578b\u65f6\u4e0d\u53d1,\u754c\u9762\u4e0a\u62e6\u4e0b\u5e76\u5f15\u5bfc\u53bb\u6a21\u578b\u8bbe\u7f6e,\u8fd4\u56de false\u3002
     */
    fun send(text: String): Boolean {
        val brain = deps.brain(conversationId, vm.effectiveMainModelChoice(conversationId))
        if (brain == null) {
            _ui.update { it.copy(blocked = listOf(Problem.NoModel)) }
            return false
        }
        remember(text)
        vm.flushPendingMainModel(conversationId)
        name(text)
        val runId = newRunId()
        val startedAt = vm.clock()
        val row = Exchange(text, emptyList(), ExchangeStatus.Working, live = true, runId = runId, startedAt = startedAt, deskReply = "")
        _ui.update {
            if (it.conversationId != null && it.conversationId != conversationId) it
            else it.copy(conversationId = conversationId, exchanges = it.exchanges + row, blocked = null)
        }
        val job = vm.scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val replyContext = currentCoroutineContext()
            // \u5148\u6309\u53d1\u9001\u987a\u5e8f\u6392\u4e0a\u961f;\u505c\u6b62\u53ea\u53d6\u6d88\u56de\u8bdd,\u4e0d\u53d6\u6d88\u7b49\u5f85\u843d\u5e93\u7684\u4f4d\u7f6e\u3002
            withContext(NonCancellable) {
                turns.withLock {
                    var answering = false
                    try {
                        // \u6a21\u578b\u4ecd\u5728\u539f\u6765\u7684\u53ef\u53d6\u6d88\u4e0a\u4e0b\u6587\u91cc\u8fd0\u884c\u3002
                        withContext(replyContext) {
                            answering = true
                            answer(brain, text, runId, startedAt)
                        }
                    } catch (e: CancellationException) {
                        if (!answering) {
                            persist(Turn(text, "", DeskTurn.STATUS, runId = runId, atMs = startedAt))
                        }
                        throw e
                    }
                }
            }
        }
        replies += job
        job.invokeOnCompletion { cause ->
            replies -= job
            // \u505c\u5728\u6392\u961f\u91cc\u3001\u8fd8\u6ca1\u5f00\u59cb\u56de\u7684\u4e00\u53e5:\u8fd9\u4e00\u8f6e\u4e5f\u6536\u5c3e,\u4e0d\u4e00\u76f4\u8f6c\u5708
            if (cause != null) update(runId) { if (it.status == ExchangeStatus.Working) it.copy(status = ExchangeStatus.Done(it.deskReply.orEmpty(), null)) else it }
        }
        return true
    }

    /**
     * \u5e26\u7740\u9644\u4ef6\u53d1\u6765\u7684\u4e00\u53e5:[goal] \u662f [text] \u52a0\u4e0a\u6587\u4ef6\u884c,\u6587\u4ef6\u5df2\u5728\u8fd9\u6761\u4f1a\u8bdd\u7684\u5de5\u4f5c\u533a\u91cc(\u6c14\u6ce1\u548c\u300c\u91cd\u65b0\u95ee\u300d\u770b\u7684\u662f\u8fd9\u91cc)\u3002
     * \u4e0d\u7ecf\u524d\u53f0\u6a21\u578b(\u524d\u53f0\u7684\u5de5\u5177\u4e0d\u6536\u6587\u4ef6),\u76f4\u63a5\u6d3e\u6210\u4e00\u4ef6\u65b0\u7684\u540e\u53f0\u4efb\u52a1:\u6587\u4ef6\u590d\u5236\u8fdb\u5b83\u7684\u5b50\u4f1a\u8bdd,\u5361\u7247\u6302\u5728\u8fd9\u4e00\u8f6e\u4e0b\u9762\u3002
     * \u6709\u6ca1\u6709\u4efb\u52a1\u5728\u8dd1\u90fd\u4e00\u6837,\u8f93\u5165\u6846\u4e0d\u56e0\u6b64\u53d8\u5fd9\u3002[title] \u662f\u5361\u7247\u4e0a\u7684\u6807\u9898\u3002
     */
    fun sendFiles(text: String, goal: String, files: List<Pair<String, Long>>, title: String) {
        val typed = remember(text)
        vm.flushPendingMainModel(conversationId)
        name(text)
        val runId = newRunId()
        val startedAt = vm.clock()
        val row = Exchange(goal, emptyList(), ExchangeStatus.Working, live = true, runId = runId, startedAt = startedAt, deskReply = "")
        _ui.update {
            if (it.conversationId != null && it.conversationId != conversationId) it
            else it.copy(conversationId = conversationId, exchanges = it.exchanges + row, blocked = null)
        }
        // \u53d1\u9001\u8fd4\u56de\u524d\u5c31\u8fdb\u5165 finally \u7684\u4fdd\u62a4\u8303\u56f4,\u7d27\u63a5\u7740\u70b9\u505c\u6b62\u4e5f\u4f1a\u4fdd\u5b58\u7528\u6237\u8fd9\u4e00\u53e5\u3002
        tracked(vm.scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var tasks = emptyList<String>()
            var failure: String? = null
            try {
                currentCoroutineContext().ensureActive()
                val result = try {
                    executor(words).dispatchWithFiles(typed, title) { child -> copyFiles(child, files)?.let { ChatReduce.withAttachments(text, it) } }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                val status = result?.string("status")
                val taskId = result?.string("task_id")?.takeIf { status == "started" || status == "queued" }
                failure = if (taskId == null) result?.string("reason") ?: status ?: "dispatch_error" else null
                tasks = listOfNotNull(taskId)
            } finally {
                withContext(NonCancellable) {
                    update(runId) { it.copy(deskTasks = tasks, status = failure?.let(ExchangeStatus::Failed) ?: ExchangeStatus.Done("", null)) }
                    // \u505c\u6b62\u9644\u4ef6\u51c6\u5907\u4e5f\u8981\u6536\u5c3e;\u5df2\u7ecf\u6d3e\u51fa\u7684\u4efb\u52a1\u7f16\u53f7\u4e0d\u80fd\u56e0\u7b49\u5f85\u56de\u8bdd\u9501\u800c\u4e22\u6389\u3002
                    turns.withLock { persist(Turn(goal, "", DeskTurn.STATUS, note = failure, runId = runId, atMs = startedAt, deskTasks = tasks)) }
                }
            }
        })
    }

    /** \u628a\u8fd9\u6761\u4f1a\u8bdd\u5de5\u4f5c\u533a\u91cc\u7684\u6587\u4ef6\u590d\u5236\u8fdb\u5b50\u4f1a\u8bdd [child] \u7684\u5de5\u4f5c\u533a;\u6709\u4e00\u4e2a\u6ca1\u590d\u5236\u6210\u5c31\u6574\u4ef6\u4e0d\u6d3e(\u8fd4\u56de null)\u3002 */
    private suspend fun copyFiles(child: String, files: List<Pair<String, Long>>): List<Pair<String, Long>>? {
        val workspace = vm.branchWorkspace ?: return null
        val copied = workspace.copyInboxForRetry(conversationId, child, files.map { it.first })
        if (copied.size != files.size || copied.any { it.status != RetryAttachmentStatus.COPIED || it.sizeBytes == null }) return null
        return copied.map { it.path to it.sizeBytes!! }
    }

    /**
     * \u9875\u9762\u5f00\u7740\u8fd9\u6761\u4f1a\u8bdd\u65f6\u8bf4\u4e00\u53e5\u6c47\u62a5\u3002\u5f00\u59cb\u3001\u6392\u961f\u3001\u8fdb\u5ea6\u5728\u8fdb\u5ea6\u6761\u91cc\u5b9e\u65f6\u770b\u5f97\u5230,\u8981\u4f60\u5904\u7406\u5728\u5bf9\u8bdd\u91cc\u6709\u95ee\u9898\u5361,\u90fd\u4e0d\u53e6\u8bf4\u4e00\u53e5;
     * \u529e\u597d\u4e86\u628a\u540e\u53f0\u7684\u5b8c\u6574\u7ed3\u679c\u539f\u6587\u5199\u6210\u4e00\u884c\u6c47\u62a5,\u4e0d\u7ecf\u524d\u53f0\u6a21\u578b\u8f6c\u8ff0;\u6ca1\u529e\u6210\u7531\u524d\u53f0\u8bf4(\u539f\u56e0\u548c\u4e0b\u4e00\u6b65),\u5199\u6210\u4e00\u884c\u6c47\u62a5\u3002
     * \u9875\u9762\u4e0d\u5728\u3001\u6ca1\u914d\u6a21\u578b\u3001\u524d\u53f0\u4ec0\u4e48\u4e5f\u6ca1\u8bf4\u65f6\u8fd4\u56de false(\u4ea4\u7ed9\u515c\u5e95);\u524d\u53f0\u8bf4\u5931\u8d25\u65f6\u53bb\u6389\u8fd9\u4e00\u884c\u3001\u629b\u51fa,\u4e5f\u4ea4\u7ed9\u515c\u5e95\u3002
     * \u505c\u6b62\u952e\u53ea\u505c\u524d\u53f0\u8bf4\u7684\u90a3\u4e00\u53e5:\u8bf4\u51fa\u4e00\u90e8\u5206\u7684\u5199\u4e0b,\u4e00\u4e2a\u5b57\u6ca1\u8bf4\u7684\u4ea4\u7ed9\u515c\u5e95;\u529e\u597d\u4e86\u7684\u7ed3\u679c\u539f\u6587\u4e0d\u7ecf\u6a21\u578b,\u4e0d\u968f\u505c\u6b62\u53d6\u6d88\u3002
     */
    override suspend fun deliver(report: DeskReport): Boolean {
        if (!page.showing(conversationId)) return false
        when (val event = report.event) {
            is DeskEvent.Started, is DeskEvent.Queued, is DeskEvent.Progress,
            is DeskEvent.NeedsAnswer, is DeskEvent.NeedsAction -> return true
            // \u7b49\u56de\u8bdd\u9501\u65f6\u88ab\u505c\u6389\u4f1a\u8ba9\u7ed3\u679c\u65e2\u4e0d\u8fdb\u5bf9\u8bdd\u4e5f\u4e0d\u4ea4\u515c\u5e95,\u6240\u4ee5\u4e0d\u8fdb [replies]
            is DeskEvent.Succeeded -> return turns.withLock { result(event.taskId, DeskNotifier.rowText(report).orEmpty()) }
            else -> Unit
        }
        return supervisorScope {
            var kept = false
            // \u5355\u6761\u6c47\u62a5\u72ec\u7acb\u53d6\u6d88,\u4e0d\u80fd\u628a FrontDesk \u5e38\u9a7b\u7684\u6295\u9012\u534f\u7a0b\u4e5f\u505c\u6389\u3002
            val reply = tracked(async(start = CoroutineStart.LAZY) { notice(report) { kept = true } })
            try {
                reply.await()
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                if (e is Stopped) kept else throw e
            }
        }
    }

    /** \u6ca1\u529e\u6210\u3001\u53d6\u6d88\u4e86\u7531\u524d\u53f0\u8bf4\u4e00\u53e5;\u505c\u6b62\u65f6\u8bf4\u51fa\u4e00\u90e8\u5206\u5c31\u5199\u4e0b\u5e76\u8c03 [kept]\u3002 */
    private suspend fun notice(report: DeskReport, kept: () -> Unit): Boolean {
        val brain = deps.brain(conversationId, vm.effectiveMainModelChoice(conversationId)) ?: return false
        return turns.withLock {
            if (!page.showing(conversationId)) return@withLock false
            val taskId = report.event.taskId
            val runId = newRunId()
            val startedAt = vm.clock()
            _ui.update {
                if (it.conversationId != conversationId) it
                else it.copy(exchanges = it.exchanges + Exchange("", emptyList(), ExchangeStatus.Working, live = true, runId = runId,
                    startedAt = startedAt, deskReply = "", deskTasks = listOf(taskId)))
            }
            val reply = StringBuilder()
            val tasks = mutableListOf(taskId)
            try {
                prepare(brain)
                brain.notice(noticeText(report), context(runId, reply, tasks, executor(DeskWords.None)))
            } catch (e: CancellationException) {
                val text = reply.toString()
                if (e is Stopped && text.isNotBlank()) {
                    withContext(NonCancellable) {
                        update(runId) { it.copy(deskReply = text, status = ExchangeStatus.Done(text, null)) }
                        persist(Turn("", text, DeskTurn.REPORT_STATUS, runId = runId, atMs = startedAt, deskTasks = tasks))
                    }
                    kept()
                } else remove(runId)
                throw e
            } catch (e: Throwable) {
                remove(runId)
                throw e
            }
            val text = reply.toString()
            if (text.isBlank() && tasks.size == 1) {
                remove(runId)
                return@withLock false
            }
            kept()
            withContext(NonCancellable) {
                update(runId) { it.copy(deskReply = text, status = ExchangeStatus.Done(text, null)) }
                persist(Turn("", text, DeskTurn.REPORT_STATUS, runId = runId, atMs = startedAt, deskTasks = tasks))
            }
            true
        }
    }

    /** \u529e\u597d\u4e86\u7684\u7ed3\u679c\u539f\u6587\u5199\u6210\u4e00\u884c\u6c47\u62a5(\u9875\u9762\u6362\u8d70\u4e86\u5c31\u4e0d\u5199,\u8fd4\u56de false \u4ea4\u7ed9\u515c\u5e95)\u3002 */
    private suspend fun result(taskId: String, text: String): Boolean {
        if (!page.showing(conversationId) || text.isBlank()) return false
        val runId = newRunId()
        val at = vm.clock()
        _ui.update {
            if (it.conversationId != conversationId) it
            else it.copy(exchanges = it.exchanges + Exchange("", emptyList(), ExchangeStatus.Done(text, null), live = true, runId = runId,
                startedAt = at, deskReply = text, deskTasks = listOf(taskId)))
        }
        withContext(NonCancellable) {
            persist(Turn("", text, DeskTurn.REPORT_STATUS, runId = runId, atMs = at, deskTasks = listOf(taskId)))
        }
        return true
    }

    private suspend fun answer(brain: DeskBrain, text: String, runId: String, startedAt: Long) {
        val reply = StringBuilder()
        val tasks = mutableListOf<String>()
        var failure: String? = null
        try {
            prepare(brain)
            current = UserWords.saidToDesk(text).ifBlank { null }
            brain.reply(text, context(runId, reply, tasks, executor(words)))
        } catch (e: CancellationException) {
            current = null
            // \u88ab\u505c\u4e0b:\u5df2\u7ecf\u8bf4\u51fa\u6765\u7684\u7559\u7740,\u8fd9\u4e00\u8f6e\u6536\u5c3e
            val spoken = reply.toString()
            update(runId) { it.copy(deskReply = spoken, status = ExchangeStatus.Done(spoken, null)) }
            // \u6d3e\u51fa\u53bb\u7684\u4efb\u52a1\u5f97\u8bb0\u8fdb\u8fd9\u4e00\u8f6e,\u4e0b\u6b21\u6253\u5f00\u4f1a\u8bdd\u624d\u63a5\u5f97\u56de\u6765
            withContext(NonCancellable) { persist(Turn(text, reply.toString(), DeskTurn.STATUS, runId = runId, atMs = startedAt, deskTasks = tasks)) }
            throw e
        } catch (e: Exception) {
            failure = e.message ?: e::class.simpleName ?: "error"
        }
        current = null
        val spoken = reply.toString()
        update(runId) {
            it.copy(deskReply = spoken, status = failure?.let(ExchangeStatus::Failed) ?: ExchangeStatus.Done(spoken, null))
        }
        persist(Turn(text, spoken, DeskTurn.STATUS, note = failure, runId = runId, atMs = startedAt, deskTasks = tasks))
    }

    private fun context(runId: String, reply: StringBuilder, tasks: MutableList<String>, exec: DeskToolExecutor) = object : ReplyContext {
        override suspend fun say(delta: String) {
            reply.append(delta)
            val now = reply.toString()
            update(runId) { it.copy(deskReply = now) }
        }

        override suspend fun callTool(name: String, arguments: JsonObject): JsonObject {
            val result = exec.execute(name, arguments)
            val status = result.string("status")
            val taskId = result.string("task_id")
            if (name == DeskTools.DISPATCH && taskId != null && (status == "started" || status == "queued")) {
                tasks += taskId
                update(runId) { it.copy(deskTasks = it.deskTasks + taskId) }
            } else if (name != DeskTools.DISPATCH && status == "ok") {
                toolLabel(name, arguments.string("task_id"))?.let { label -> update(runId) { it.copy(deskTool = label) } }
            }
            return result
        }
    }

    /**
     * \u6bcf\u4e00\u8f6e\u56de\u8bdd\u3001\u6c47\u62a5\u524d:\u91cd\u8bfb\u8fd9\u6761\u4f1a\u8bdd\u5b58\u4e0b\u7684\u8f6e\u6b21(\u522b\u7684\u5165\u53e3\u5199\u8fdb\u6765\u7684\u4e5f\u5728),\u57ab\u7ed9\u8fd9\u4e00\u8f6e\u65b0\u9020\u7684\u524d\u53f0,\u8bb0\u4e0b\u5176\u4e2d\u7528\u6237\u8bf4\u8fc7\u7684\u8bdd\u3002
     */
    private suspend fun prepare(brain: DeskBrain) {
        val prior = withContext(vm.io) { runCatching { vm.store.turns(conversationId) }.getOrDefault(emptyList()) }
        said.addAllAbsent(prior.map { UserWords.saidToDesk(it.userText) }.filter { it.isNotBlank() })
        brain.seed(prior)
    }

    /** \u548c\u524d\u53f0\u5171\u7528\u8d26\u672c\u7684\u5de5\u5177\u6267\u884c\u5668:[check] \u662f\u7528\u6237\u5f00\u53e3\u7684\u4e00\u8f6e\u7528\u7684 [words],\u6216\u6c47\u62a5\u4e00\u8f6e\u7528\u7684 [DeskWords.None];\u5404\u5efa\u4e00\u6b21\u3002 */
    private suspend fun executor(check: DeskWords): DeskToolExecutor {
        val report = check === DeskWords.None
        synchronized(this) { if (report) reportExecutor else executor }?.let { return it }
        val made = withContext(vm.io) { deps.executor(conversationId, check) }
        return synchronized(this) {
            if (report) reportExecutor ?: made.also { reportExecutor = it } else executor ?: made.also { executor = it }
        }
    }

    /**
     * \u8bb0\u4e0b\u7528\u6237\u8fd9\u53e5\u91cc\u4ed6\u81ea\u5df1\u8bf4\u7684\u8bdd([UserWords.saidToDesk]):\u5f15\u7684 Orbit \u7684\u56de\u7b54\u3001\u5c4f\u5e55\u548c\u9875\u9762\u7684\u8bf4\u660e\u3001\u9644\u4ef6\u884c\u90fd\u4e0d\u8bb0,
     * \u524d\u53f0\u62ff\u5b83\u4eec\u6d3e\u5355\u6838\u5bf9\u4e0d\u8fc7\u3002\u8fd4\u56de\u8bb0\u4e0b\u7684\u90a3\u4efd(\u53ef\u80fd\u4e3a\u7a7a)\u3002
     */
    private fun remember(text: String): String =
        UserWords.saidToDesk(text).also { if (it.isNotBlank()) said += it }

    /** \u7ed9\u524d\u53f0\u7684\u4e00\u6761\u6c47\u62a5:\u5e26\u4e0a\u4efb\u52a1\u7f16\u53f7(\u5b83\u8981\u63a5\u7740\u56de\u8bdd\u3001\u8865\u8bdd\u65f6\u7528),\u540e\u9762\u662f\u8fd9\u4ef6\u4efb\u52a1\u8fd9\u6b21\u7684\u53d8\u5316\u3002 */
    private fun noticeText(report: DeskReport) =
        "task_id ${report.event.taskId} · " + tr(R.string.desk_report_line, report.title, DeskNotifier.line(report.event).take(DESK_RESULT_MAX_CHARS))

    /** \u524d\u53f0\u7ed9\u5df2\u6709\u4efb\u52a1\u8865\u8bdd\u3001\u56de\u8bdd\u3001\u53d6\u6d88\u540e,\u90a3\u4e00\u884c\u4e0a\u7684\u5c0f\u6807\u7b7e\u3002 */
    private fun toolLabel(name: String, taskId: String?): String? {
        val title = _ui.value.deskTasks.firstOrNull { it.taskId == taskId }?.title.orEmpty()
        return when (name) {
            DeskTools.ADD -> tr(R.string.desk_tool_added, title)
            DeskTools.ANSWER -> tr(R.string.desk_tool_answered, title)
            DeskTools.CANCEL -> tr(R.string.desk_tool_cancelled, title)
            else -> null
        }
    }

    private fun update(runId: String, change: (Exchange) -> Exchange) = _ui.update { ui ->
        if (ui.conversationId != conversationId) ui
        else ui.copy(exchanges = ui.exchanges.map { if (it.runId == runId) change(it) else it })
    }

    private fun remove(runId: String) = _ui.update { ui ->
        if (ui.conversationId != conversationId) ui else ui.copy(exchanges = ui.exchanges.filterNot { it.runId == runId })
    }

    /**
     * \u8fd9\u6761\u5165\u53e3\u53d1\u51fa\u7684\u7b2c\u4e00\u53e5:\u8bf7\u6a21\u578b\u7ed9\u4f1a\u8bdd\u8d77\u6807\u9898(\u4f1a\u8bdd\u5df2\u6709\u6807\u9898\u3001\u5df2\u5b58\u8fc7\u8f6e\u6b21\u7684\u7531 ensure \u81ea\u5df1\u8df3\u8fc7)\u3002
     * \u548c\u56de\u8bdd\u5e76\u884c,\u8fd9\u4e00\u8f6e\u843d\u5e93\u524d\u5c31\u5df2\u7ecf\u67e5\u8fc7\u300c\u8fd8\u6ca1\u5b58\u8fc7\u8f6e\u6b21\u300d;\u53ea\u8bd5\u4e00\u6b21,\u540e\u9762\u7684\u8bdd\u4e0d\u518d\u8d77\u3002
     */
    private fun name(first: String) {
        if (named) return
        named = true
        vm.scope.launch(vm.io) {
            try {
                deps.title(conversationId, first)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // \u8d77\u4e0d\u51fa\u6807\u9898\u5c31\u4e0d\u8bb0,\u754c\u9762\u7167\u65e7\u7528\u7b2c\u4e00\u53e5\u8bdd
            }
        }
    }

    private suspend fun persist(turn: Turn) {
        withContext(vm.io) { runCatching { vm.store.append(conversationId, turn) } }
    }

    private fun newRunId() = DeskTurn.RUN_PREFIX + UUID.randomUUID()

    private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull

    companion object {
        /** \u524d\u53f0\u90a3\u4e00\u8f6e\u7684\u7f16\u53f7\u524d\u7f00(\u89c1 [DeskTurn.RUN_PREFIX]):\u53ea\u7528\u6765\u8ba4\u8fd9\u4e00\u8f6e,\u6ca1\u6709\u8fd0\u884c\u8bb0\u5f55\u53ef\u770b\u3002 */
        const val RUN_PREFIX = DeskTurn.RUN_PREFIX
    }
}
