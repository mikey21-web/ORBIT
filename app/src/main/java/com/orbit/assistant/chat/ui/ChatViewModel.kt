package com.orbit.assistant.chat.ui

import com.orbit.assistant.R
import com.orbit.assistant.cap.web.KeptPage
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.chat.BranchCopyResult
import com.orbit.assistant.chat.BranchWorkspace
import com.orbit.assistant.chat.ConversationSettings
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.chat.ConversationSummary
import com.orbit.assistant.chat.CurrentChat
import com.orbit.assistant.chat.DeleteBatch
import com.orbit.assistant.chat.DeleteImpact
import com.orbit.assistant.chat.Project
import com.orbit.assistant.chat.ProjectDeleteImpact
import com.orbit.assistant.chat.ProjectStore
import com.orbit.assistant.chat.SharedDraft
import com.orbit.assistant.chat.SharedDraftAttachment
import com.orbit.assistant.chat.SharedDraftStore
import com.orbit.assistant.chat.SharedFile
import com.orbit.assistant.chat.WorkspaceResolver
import com.orbit.assistant.cap.sandbox.AttachmentFailure
import com.orbit.assistant.cap.sandbox.ImportResult
import com.orbit.assistant.core.agent.QuoteMessage
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.learn.memory.MemoryItem
import com.orbit.assistant.core.learn.memory.MemoryNote
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.learn.skills.SkillNote
import com.orbit.assistant.memory.RunNotes
import com.orbit.assistant.settings.ModelChoice
import com.orbit.assistant.settings.Prerequisites
import com.orbit.assistant.takeover.Takeover
import com.orbit.assistant.task.SteerNote
import com.orbit.assistant.task.SteerState
import com.orbit.assistant.task.QueuedFollowUp
import com.orbit.assistant.task.QueuedSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.orbit.assistant.core.assembly.knownTools
import kotlin.coroutines.CoroutineContext
import com.orbit.assistant.chat.ui.ChatReduce.active
import com.orbit.assistant.chat.ui.ChatReduce.reduce
import com.orbit.assistant.chat.ui.ChatReduce.sizeLabel
import com.orbit.assistant.chat.ui.ChatReduce.where
import com.orbit.assistant.chat.ui.ChatReduce.withAttachments
import com.orbit.assistant.files.ui.LibraryAddPlan
import com.orbit.assistant.files.ui.LibraryAttachmentResult
import com.orbit.assistant.files.ui.LibraryFileHandle
import com.orbit.assistant.files.ui.LibraryMergeResult
import com.orbit.assistant.files.ui.LibraryStaged
import com.orbit.assistant.settings.ui.models.refresh
import com.orbit.assistant.ui.ToolLabels

/**
 * \u804a\u5929\u754c\u9762\u7684\u72b6\u6001\u3002\u6b65\u9aa4\u5217\u8868\u6765\u81ea\u8fd0\u884c\u4e8b\u4ef6\u91cc\u5b9e\u9645\u505a\u8fc7\u7684\u4e8b(\u6d3b\u52a8);\u8fdb\u5c55\u90a3\u4e00\u884c\u662f\u6a21\u578b\u8fd9\u4e00\u6b65\u7684\u8bdd,
 * \u7b49\u5f85\u6a21\u578b\u65f6\u4ec5\u663e\u793a\u72b6\u6001\u3002\u8f93\u5165\u6846\u53d1\u7684\u8bdd\u4ea4\u7ed9\u8fd9\u6761\u4f1a\u8bdd\u7684\u524d\u53f0(\u89c1 [DeskChatOps]),\u524d\u53f0\u6d3e\u51fa\u7684\u4efb\u52a1\u5728\u5404\u81ea\u7684\u5b50\u4f1a\u8bdd\u91cc\u8dd1\u3002
 * \u6574\u4e2a\u8fdb\u7a0b\u53ea\u7528\u4e00\u4e2a\u5b9e\u4f8b,\u754c\u9762\u5173\u6389\u518d\u6253\u5f00\u65f6\u6b63\u5728\u8dd1\u7684\u4efb\u52a1\u7684\u6b65\u9aa4\u8fd8\u5728\u3002
 */
class ChatViewModel(
    internal val scope: CoroutineScope,
    taskState: StateFlow<TaskState>,
    internal val takeoverStage: StateFlow<Takeover.Stage>,
    internal val actions: TaskActions,
    internal val store: ConversationStore,
    /**
     * \u670d\u52a1\u8fd8\u6709\u4efb\u52a1(\u8fd9\u4e2a\u5bf9\u8bdd\u4e0a\u4e00\u4e2a\u4efb\u52a1\u8fd8\u5728\u6536\u5c3e,\u6216\u522b\u5904\u5f00\u59cb\u7684\u4efb\u52a1\u5728\u8dd1);\u5e76\u884c\u5173\u7740\u65f6\u65b0\u4efb\u52a1\u7b49\u5b83\u6536\u5b8c\u518d\u4ea4\u7ed9\u670d\u52a1,
     * \u514d\u5f97\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u65b0\u4e00\u53e5\u88ab\u5f53\u6210\u4e0a\u4e00\u4e2a\u4efb\u52a1\u7684\u63d2\u8bdd\u3002\u7b49\u7740\u65f6\u90a3\u6761\u6d88\u606f\u4e0b\u9762\u5199\u300c\u7b49\u524d\u4e00\u4e2a\u4efb\u52a1\u505a\u5b8c\u518d\u5f00\u59cb\u300d\u3002
     */
    internal val serviceBusy: StateFlow<Boolean> = MutableStateFlow(false),
    /** \u5305\u540d\u6362\u6210 App \u663e\u793a\u540d(\u786e\u8ba4\u5361\u7247\u7528)\u3002 */
    internal val appLabel: (String) -> String = { it },
    /**
     * \u5f53\u524d\u4efb\u52a1\u6709\u6ca1\u6709\u865a\u62df\u5c4f\u3002\u5c4f\u5230\u7b2c\u4e00\u6b21\u6253\u5f00 App \u624d\u5efa,\u6ca1\u5efa\u8fc7\u5c4f\u7684\u4efb\u52a1(\u7eaf\u5bf9\u8bdd\u3001\u4e0d\u7528\u624b\u673a\u5c31\u80fd\u7b54)\u4e0d\u51fa\u753b\u4e2d\u753b,
     * \u95ee\u7b54\u548c\u786e\u8ba4\u90fd\u5728\u804a\u5929\u5361\u7247\u91cc\u3002
     */
    internal val screenOpen: StateFlow<Boolean> = MutableStateFlow(false),
    /**
     * \u521a\u7ed3\u675f\u7684\u90a3\u4e2a\u4efb\u52a1\u7684\u8fd0\u884c\u8bb0\u5f55\u7f16\u53f7,\u670d\u52a1\u5728\u62a5\u7ed3\u675f\u4e4b\u524d\u5199\u597d;\u6536\u5230\u7ed3\u675f\u72b6\u6001\u65f6\u6302\u5230\u90a3\u4e00\u95ee\u4e00\u7b54\u4e0a,
     * \u5361\u7247\u4e0a\u5c31\u6709\u300c\u67e5\u770b\u8fc7\u7a0b\u300d\u3002\u4e4b\u540e\u5b83\u518d\u53d8\u4e5f\u4e0d\u6539\u5df2\u7ed3\u675f\u7684\u90a3\u6761\u3002
     */
    internal val endedRunId: StateFlow<String?> = MutableStateFlow(null),
    /**
     * \u5bf9\u8bdd\u91cc\u6b63\u5728\u8dd1\u7684\u90a3\u4e2a\u4efb\u52a1\u7684\u8fd0\u884c\u8bb0\u5f55\u7f16\u53f7(\u4efb\u52a1\u4e00\u5f00\u5934\u5c31\u6709;\u8fd8\u6ca1\u5206\u5230\u65f6\u4e3a null)\u3002\u6309\u5bf9\u8bdd\u53d6,\u548c [endedRunIds] \u4e00\u6837
     * \u4e0d\u770b\u670d\u52a1\u5bf9\u5916\u7684\u300c\u663e\u793a\u4e2d\u7684\u4efb\u52a1\u300d:\u5e76\u884c\u65f6\u90a3\u53ef\u80fd\u662f\u522b\u7684\u5bf9\u8bdd\u7684\u3002\u5728\u8dd1\u65f6\u6302\u4e0a\u5b83,\u300c\u8fd0\u884c\u8fc7\u7a0b\u300d\u5f53\u573a\u5c31\u80fd\u6253\u5f00\u3002
     */
    internal val liveRunId: (conversationId: String) -> String? = { null },
    /** \u6bcf\u4e2a\u5bf9\u8bdd\u6700\u8fd1\u7ed3\u675f\u7684\u4efb\u52a1\u7684\u8fd0\u884c\u8bb0\u5f55\u7f16\u53f7;\u7ed9\u4e86\u5c31\u6309\u5361\u7247\u6240\u5728\u7684\u5bf9\u8bdd\u53d6,\u4e0d\u7528\u4e0a\u9762\u90a3\u4e2a(\u5b83\u53ea\u8ddf\u663e\u793a\u4e2d\u7684\u4efb\u52a1)\u3002 */
    internal val endedRunIds: StateFlow<Map<String, String?>>? = null,
    /** \u5f00\u5173 parallelTasks:\u6253\u5f00\u65f6\u4e0d\u540c\u5bf9\u8bdd\u7684\u4efb\u52a1\u53ef\u4ee5\u540c\u65f6\u8dd1,\u754c\u9762\u53ea\u8ddf\u7740\u5c4f\u4e0a\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u4efb\u52a1\u3002\u754c\u9762\u6ca1\u5728\u8ddf\u4efb\u52a1\u65f6\u91cd\u8bfb\u3002 */
    internal val parallelFlag: () -> Boolean = { false },
    /** \u670d\u52a1\u663e\u793a\u4e2d\u7684\u4efb\u52a1:(\u5bf9\u8bdd, \u72b6\u6001),\u4e24\u8005\u4e00\u8d77\u5199;\u5e76\u884c\u65f6\u7528\u5b83\u4ee3\u66ff [taskState],\u522b\u7684\u5bf9\u8bdd\u7684\u72b6\u6001\u4e0d\u8fdb\u6765\u3002 */
    internal val shownTask: StateFlow<Pair<String, TaskState>?> = MutableStateFlow(null),
    /** \u6b63\u5728\u8dd1\u6216\u6392\u961f\u7684\u4efb\u52a1\u6240\u5728\u7684\u5bf9\u8bdd\u3002 */
    internal val activeConversations: StateFlow<List<String>> = MutableStateFlow(emptyList()),
    /** \u8be5\u5bf9\u8bdd\u6b63\u5728\u8dd1\u7684\u4efb\u52a1\u7684\u539f\u8bdd;\u5207\u8fc7\u53bb\u63a5\u7740\u663e\u793a\u65f6\u7528\u3002 */
    internal val runGoal: (String) -> String? = { null },
    /** \u8be5\u5bf9\u8bdd\u6b63\u5728\u8dd1\u7684\u4efb\u52a1\u81ea\u5df1\u7684\u72b6\u6001(\u4e0d\u8bba\u670d\u52a1\u6b64\u523b\u663e\u793a\u7684\u662f\u8c01);\u5207\u8d70\u540e\u9760\u5b83\u63a5\u7740\u8bb0\u90a3\u4e00\u95ee\u4e00\u7b54\u7684\u6b65\u9aa4\u3002 */
    internal val runState: (String) -> StateFlow<TaskState>? = { null },
    /** \u8be5\u5bf9\u8bdd\u6b63\u5728\u8dd1\u7684\u4efb\u52a1\u81ea\u5df1\u7684\u63a5\u7ba1\u8fdb\u5ea6;\u4e3b\u804a\u5929\u7684\u95ee\u9898\u5361\u66ff\u6b63\u5728\u529e\u7684\u4e00\u4ef6\u4e8b\u753b\u63a5\u7ba1\u6309\u94ae\u65f6\u7528\u3002 */
    internal val runStage: (String) -> StateFlow<Takeover.Stage>? = { null },
    /** \u4efb\u52a1\u7ed3\u675f\u540e\u8865\u4e0a\u7684\u8bb0\u5fc6\u4e0e\u6280\u80fd\u63d0\u793a,\u6309\u8fd0\u884c\u7f16\u53f7\u3002 */
    internal val runNotes: StateFlow<Map<String, RunNotes>> = MutableStateFlow(emptyMap()),
    internal val learning: LearningActions? = null,
    /** \u6b64\u523b\u7684\u8bb0\u5fc6\u6761\u76ee(\u4ece\u52a0\u5bc6\u5b58\u50a8\u8bfb\u51fa);\u63d0\u793a\u7684\u6587\u5b57\u548c\u300c\u7528\u5230\u300d\u7684\u5185\u5bb9\u4ece\u8fd9\u91cc\u73b0\u53d6,\u5bf9\u8bdd\u6587\u4ef6\u91cc\u4e0d\u5b58\u5185\u5bb9\u3002 */
    internal val memoryItems: StateFlow<List<MemoryItem>> = MutableStateFlow(emptyList()),
    /** \u6c99\u7bb1\u662f\u5426\u5c31\u7eea\u3002 */
    internal val sandboxReady: StateFlow<Boolean> = MutableStateFlow(false),
    /** \u5f53\u524d\u4efb\u52a1\u5bfc\u51fa\u7684\u6587\u4ef6;\u4efb\u52a1\u5f00\u59cb\u65f6\u7531\u670d\u52a1\u6e05\u7a7a\u3002 */
    internal val sharedFiles: StateFlow<List<SharedFile>> = MutableStateFlow(emptyList()),
    /** \u5f53\u524d\u4efb\u52a1\u751f\u6210\u5e76\u7559\u5728\u5de5\u4f5c\u533a\u91cc\u7684\u97f3\u9891;\u4efb\u52a1\u5f00\u59cb\u65f6\u7531\u670d\u52a1\u6e05\u7a7a\u3002 */
    internal val generatedAudios: StateFlow<List<com.orbit.assistant.core.chat.GeneratedAudio>> = MutableStateFlow(emptyList()),
    /** \u5f53\u524d\u4efb\u52a1\u751f\u6210\u5e76\u7559\u5728\u5de5\u4f5c\u533a\u91cc\u7684\u56fe;\u4efb\u52a1\u5f00\u59cb\u65f6\u7531\u670d\u52a1\u6e05\u7a7a\u3002 */
    internal val generatedPhotos: StateFlow<List<com.orbit.assistant.core.chat.GeneratedPhoto>> = MutableStateFlow(emptyList()),
    /** \u5f53\u524d\u4efb\u52a1\u751f\u6210\u5e76\u7559\u5728\u5de5\u4f5c\u533a\u91cc\u7684\u89c6\u9891;\u4efb\u52a1\u5f00\u59cb\u65f6\u7531\u670d\u52a1\u6e05\u7a7a\u3002 */
    internal val generatedVideos: StateFlow<List<com.orbit.assistant.core.chat.GeneratedVideo>> = MutableStateFlow(emptyList()),
    /** \u628a\u9009\u4e2d\u7684\u6587\u4ef6(\u5185\u5bb9 URI \u5b57\u7b26\u4e32)\u590d\u5236\u8fdb\u5bf9\u8bdd\u5de5\u4f5c\u533a\u7684 inbox/\u3002 */
    internal val importAttachments: suspend (conversationId: String, uris: List<String>) -> ImportResult = { _, _ -> ImportResult(emptyList(), emptyList()) },
    /** \u8bfb\u51fa\u9009\u4e2d\u6587\u4ef6(\u5185\u5bb9 URI \u5b57\u7b26\u4e32)\u7684\u540d\u5b57\u3001\u5927\u5c0f\u548c\u662f\u4e0d\u662f\u7167\u7247;\u8bfb\u76d8\u7684\u6d3b\u7531\u8c03\u7528\u65b9\u653e\u5230\u540e\u53f0\u7ebf\u7a0b\u3002 */
    internal val describeAttachments: suspend (uris: List<String>) -> List<PendingAttachment> = { uris -> uris.map { PendingAttachment(it, it.substringAfterLast('/'), 0L) } },
    /** \u6b65\u9aa4\u884c\u91cc\u5de5\u5177\u7684\u8bf4\u6cd5\u3002 */
    internal val toolLabels: ToolLabels = ToolLabels(knownTools()),
    /** \u663e\u793a\u4e2d\u7684\u4efb\u52a1\u5b9e\u9645\u505a\u8fc7\u7684\u4e8b(\u8fd0\u884c\u4e8b\u4ef6\u91cc\u7684\u6d3b\u52a8)\u3002 */
    internal val activities: StateFlow<List<RunEvent.Activity>> = MutableStateFlow(emptyList()),
    /** \u663e\u793a\u4e2d\u7684\u4efb\u52a1\u6536\u5230\u7684\u63d2\u8bdd\u548c\u53bb\u5411\u3002 */
    internal val steers: StateFlow<List<SteerNote>> = MutableStateFlow(emptyList()),
    /** \u901a\u8bdd\u91cc\u5728\u7b49\u4e3b\u4eba\u56de\u8bdd\u65f6,\u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u53d1\u7684\u4e0b\u4e00\u53e5\u4ea4\u7ed9\u901a\u8bdd(\u8fd4\u56de true,\u4e0d\u5f00\u4efb\u52a1\u4e5f\u4e0d\u63d2\u8bdd);\u6ca1\u5728\u7b49\u5c31\u8fd4\u56de false\u3002 */
    internal val ownerAnswer: (conversationId: String, text: String) -> Boolean = { _, _ -> false },
    /** \u6574\u4e2a\u8fdb\u7a0b\u7684\u6392\u961f\u961f\u5217;\u8fd9\u91cc\u53ea\u53d6\u5f53\u524d\u5bf9\u8bdd\u3001\u8fd8\u6ca1\u88ab\u670d\u52a1\u53d6\u8d70\u7684\u9879\u3002 */
    private val followUps: StateFlow<List<QueuedFollowUp>> = MutableStateFlow(emptyList()),
    /** \u505c\u6b62\u4e4b\u540e\u6b63\u5728\u5199\u4ea4\u4ee3\u7684\u90a3\u51e0\u6b21\u8fd0\u884c(\u8fd0\u884c\u7f16\u53f7);\u90a3\u4e00\u8f6e\u4e0b\u9762\u663e\u793a\u300c\u6b63\u5728\u6574\u7406\u5df2\u505a\u7684\u4e8b…\u300d\u3002 */
    internal val summarizing: StateFlow<Set<String>> = MutableStateFlow(emptySet()),
    /** \u7b97\u7528\u65f6\u7684\u65f6\u949f(\u6beb\u79d2)\u3002 */
    internal val clock: () -> Long = System::currentTimeMillis,
    /** \u5220\u6389\u4e00\u4e2a\u5bf9\u8bdd\u4f1a\u8fde\u5e26\u4ec0\u4e48(\u89c1 `ConversationDeleter.impact`)\u3002 */
    internal val deletionImpact: (String) -> DeleteImpact = { DeleteImpact(runningTask = false, schedules = 0) },
    /** \u5220\u6389\u4e00\u4e2a\u5bf9\u8bdd\u548c\u5c5e\u4e8e\u5b83\u7684\u4e00\u5207(\u89c1 `ConversationDeleter.delete`)\u3002 */
    internal val removeConversation: suspend (String) -> Unit = {},
    /** \u4efb\u52a1\u7ed3\u675f\u540e\u7559\u5728\u540e\u53f0\u8fd0\u884c\u7684\u90a3\u4e00\u9875(\u5168\u5c40\u81f3\u591a\u4e00\u9875);\u5bf9\u8bdd\u9875\u5728\u5b83\u6765\u81ea\u7684\u90a3\u4e00\u8f6e\u4e0b\u9762\u663e\u793a\u4e00\u884c,\u9876\u680f\u5199\u300c\u540e\u53f0\u4fdd\u6301\u7740 1 \u4e2a\u7f51\u9875\u300d\u3002 */
    val keptPage: StateFlow<KeptPage?> = MutableStateFlow(null),
    /** \u5173\u6389\u7559\u7740\u7684\u90a3\u4e00\u9875(\u7528\u6237\u70b9\u4e86\u90a3\u4e00\u884c\u4e0a\u7684\u300c\u5173\u95ed\u300d)\u3002 */
    private val closeKept: () -> Unit = {},
    /** \u5206\u652f\u65f6\u590d\u5236\u6e90\u5bf9\u8bdd\u5de5\u4f5c\u533a\u7684 inbox/(\u9644\u4ef6);\u6ca1\u6ce8\u5165\u5c31\u53ea\u590d\u5236\u8f6e\u6b21\u3002 */
    internal val branchWorkspace: BranchWorkspace? = null,
    /** \u5206\u652f\u6807\u9898:\u5728\u6e90\u6807\u9898\u6216\u7b2c\u4e00\u53e5\u8bdd\u540e\u9762\u52a0\u672c\u5730\u5316\u540e\u7f00(\u592a\u957f\u65f6\u622a\u65ad);\u9ed8\u8ba4\u539f\u6837\u3002 */
    internal val branchTitle: (String) -> String = { it },
    /** \u7cfb\u7edf\u5206\u4eab\u8349\u7a3f\u7684\u6301\u4e45\u5316;\u5185\u90e8\u56fe\u7247\u6587\u4ef6\u540d\u53d8\u6210\u672c App provider \u7684\u5185\u5bb9\u5730\u5740\u3002 */
    internal val sharedDrafts: SharedDraftStore? = null,
    internal val sharedDraftUri: (SharedDraftAttachment) -> String = { it.fileName },
    /** \u8bfb\u5199\u5bf9\u8bdd\u8bb0\u5f55\u3001\u590d\u5236\u5206\u652f\u5728\u54ea\u513f\u505a\u3002 */
    internal val io: CoroutineContext = Dispatchers.IO,
    /** \u6b63\u5728\u8ddf\u7528\u6237\u5b66\u4e60\u65f6\u4e0d\u53e6\u5f00\u4efb\u52a1\uff0c\u4e5f\u4e0d\u628a\u8fd9\u53e5\u8bdd\u8bb0\u6210\u5df2\u7ecf\u5f00\u59cb\u3002 */
    internal val teaching: () -> Boolean = { false },
    internal val onTeachingBlocked: () -> Unit = {},
    /** \u7528\u6237\u6682\u505c\u4e86 Orbit:\u8fd9\u53e5\u8bdd\u4e0d\u53d1\u51fa\u53bb(\u4e0d\u8fdb\u524d\u53f0\u3001\u4e0d\u5f00\u4efb\u52a1),\u63d0\u793a\u4e00\u58f0\u3002 */
    internal val paused: () -> Boolean = { false },
    internal val onPausedBlocked: () -> Unit = {},
    /** \u6717\u8bfb\u4e00\u6761\u56de\u7b54;\u6ca1\u914d\u7f6e\u58f0\u97f3\u6a21\u578b\u65f6\u4e0d\u505a\u3002 */
    private val speakText: suspend (String) -> Unit = {},
    private val stopVoice: () -> Unit = {},
    private val voicePlayback: StateFlow<com.orbit.assistant.voice.VoicePlayback> =
        MutableStateFlow(com.orbit.assistant.voice.VoicePlayback.Idle),
    private val voiceReady: StateFlow<Boolean> = MutableStateFlow(false),
    /** \u6bcf\u6761\u5b8c\u6210\u7684\u56de\u7b54\u81ea\u52a8\u6717\u8bfb;\u9ed8\u8ba4\u5173\u3002 */
    internal val autoRead: StateFlow<Boolean> = MutableStateFlow(false),
    /** \u64ad\u653e\u5de5\u4f5c\u533a\u91cc\u7684\u4e00\u6bb5\u97f3\u9891(\u5bf9\u8bdd\u7f16\u53f7, \u8def\u5f84);\u9ed8\u8ba4\u4e0d\u505a\u3002 */
    private val playAudio: suspend (String, String) -> Unit = { _, _ -> },
    /** \u7528\u7cfb\u7edf\u64ad\u653e\u5668\u6253\u5f00\u5de5\u4f5c\u533a\u91cc\u7684\u4e00\u6bb5\u89c6\u9891(\u5bf9\u8bdd\u7f16\u53f7, \u8def\u5f84);\u9ed8\u8ba4\u4e0d\u505a\u3002 */
    private val playVideo: suspend (String, String) -> Unit = { _, _ -> },
    /** \u53d6\u5de5\u4f5c\u533a\u4e00\u6bb5\u89c6\u9891\u7684\u9996\u5e27\u5f53\u5c01\u9762(\u5bf9\u8bdd\u7f16\u53f7, \u8def\u5f84);\u53d6\u4e0d\u5230\u65f6\u4e3a null\u3002 */
    private val videoPosterLoader: suspend (String, String) -> android.graphics.Bitmap? = { _, _ -> null },
    private val voiceFailed: (String) -> Unit = {},
    /** \u9879\u76ee\u5206\u7ec4\u5217\u8868\u4e0e\u5220\u9879\u76ee\u5165\u53e3;\u4e3a null \u65f6\u4ec5\u6309\u666e\u901a\u5bf9\u8bdd\u663e\u793a\u3002 */
    internal val projectStore: ProjectStore? = null,
    internal val projectDeletionImpact: (String) -> ProjectDeleteImpact = { ProjectDeleteImpact(0, 0, 0) },
    internal val removeProject: suspend (String) -> Unit = {},
    internal val workspaceResolver: WorkspaceResolver? = null,
    /** \u5bf9\u8bdd\u4e3b\u6a21\u578b\u7684\u53ea\u8bfb\u76ee\u5f55;\u672a\u6ce8\u5165\u65f6(\u65e7\u6d4b\u8bd5/\u9884\u89c8)\u4e0d\u663e\u793a\u6a21\u578b\u5165\u53e3\u3002 */
    internal val mainModels: MainModelCatalog? = null,
    /** \u804a\u5929\u8d70\u524d\u53f0:\u6253\u7684\u5b57\u4ea4\u7ed9\u8fd9\u6761\u4f1a\u8bdd\u7684\u524d\u53f0,\u6d3e\u51fa\u7684\u4efb\u52a1\u6302\u6210\u5361\u7247;\u6ca1\u7ed9\u65f6(\u53ea\u5728\u6d4b\u8bd5\u91cc)\u7167\u65e7\u76f4\u63a5\u5f00\u4efb\u52a1\u3002 */
    desk: DeskChatDeps? = null,
) {
    internal val session = ChatSession(this)
    internal val live = ChatLiveFollow(this, session)
    internal val chats = ChatConversationOps(this, session)
    internal val branching = ChatBranchOps(this, session)
    internal val attaching = ChatAttachmentOps(this, session)
    internal val drafting = ChatDraftOps(this, session)
    internal val sending = ChatSendOps(this, session)
    internal val noting = ChatNoteOps(this, session)
    internal val desking: ChatDesk? = desk?.let { ChatDesk(this, session, it) }

    /** \u63a5\u8fd9\u6761\u4f1a\u8bdd\u7684\u524d\u53f0;\u6ca1\u63a5\u524d\u53f0\u3001\u6216\u8fd9\u662f\u524d\u53f0\u6d3e\u51fa\u7684\u5b50\u4efb\u52a1\u7684\u5bf9\u8bdd\u65f6\u4e3a null(\u7167\u65e7\u76f4\u63a5\u5bf9\u4efb\u52a1\u8bf4,\u89c1 [ChatDesk.handles])\u3002 */
    internal fun deskFor(conversationId: String?): ChatDesk? = desking?.takeIf { it.handles(conversationId) }
    private var autoReadKey by session::autoReadKey
    private val _ui = session._ui
    private val _jump = session._jump
    private val drafts = session.drafts
    private val _deleted = session._deleted
    private val deleting = session.deleting
    private val _branchCopy = session._branchCopy
    private val _deleteBatch = session._deleteBatch

    /** \u9879\u76ee\u5206\u7ec4\u5217\u8868;\u4e3a\u7a7a\u6216\u4e0d\u6ce8\u5165\u65f6\u4e0d\u5c55\u793a\u9879\u76ee\u5206\u7ec4\u3002 */
    val projects: StateFlow<List<Project>> = projectStore?.projects ?: MutableStateFlow(emptyList())
    private val _collapsedProjects = MutableStateFlow<Set<String>>(emptySet())
    val collapsedProjects: StateFlow<Set<String>> = _collapsedProjects.asStateFlow()

    fun toggleProjectCollapsed(projectId: String) {
        _collapsedProjects.update { if (projectId in it) it - projectId else it + projectId }
    }

    /** \u7528\u6237\u5728\u5bf9\u8bdd\u9875\u4e0a\u5173\u6389\u7559\u5728\u540e\u53f0\u7684\u90a3\u4e00\u9875\u3002 */
    fun closeKeptPage() = closeKept()

    /** \u8bf4\u8bdd\u72b6\u6001;\u56de\u7b54\u4e0b\u9762\u7684\u300c\u6717\u8bfb/\u505c\u6b62\u300d\u6309\u5b83\u663e\u793a\u3002 */
    val voice: StateFlow<com.orbit.assistant.voice.VoicePlayback> get() = voicePlayback

    /** \u6709\u6ca1\u6709\u53ef\u7528\u7684\u58f0\u97f3\u6a21\u578b;\u6ca1\u6709\u65f6\u4e0d\u663e\u793a\u6717\u8bfb\u5165\u53e3\u3002 */
    val canSpeak: StateFlow<Boolean> get() = voiceReady

    fun speak(text: String) {
        scope.launch {
            try {
                speakText(text)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                voiceFailed(tr(R.string.task_error, e.message ?: e.javaClass.simpleName))
            }
        }
    }

    fun stopSpeaking() = stopVoice()

    /** \u64ad\u653e\u8fd9\u4e00\u8f6e\u751f\u6210\u7684\u4e00\u6bb5\u97f3\u9891;\u6ca1\u6709\u5bf9\u8bdd\u7f16\u53f7\u65f6\u4e0d\u505a\u3002 */
    fun playAudio(path: String) {
        val id = _ui.value.conversationId ?: return
        scope.launch { playAudio(id, path) }
    }

    /** \u7528\u7cfb\u7edf\u64ad\u653e\u5668\u6253\u5f00\u8fd9\u4e00\u8f6e\u751f\u6210\u7684\u4e00\u6bb5\u89c6\u9891;\u6ca1\u6709\u5bf9\u8bdd\u7f16\u53f7\u65f6\u4e0d\u505a\u3002 */
    fun playVideo(path: String) {
        val id = _ui.value.conversationId ?: return
        scope.launch { playVideo(id, path) }
    }

    /** \u89c6\u9891\u5361\u7247\u7684\u5c01\u9762(\u9996\u5e27);\u53d6\u4e0d\u5230\u8fd4\u56de null\u3002 */
    suspend fun loadVideoPoster(path: String): android.graphics.Bitmap? {
        val id = _ui.value.conversationId ?: return null
        return videoPosterLoader(id, path)
    }

    val ui: StateFlow<ChatUi> = _ui.asStateFlow()
    val jump: StateFlow<ChatJump?> = _jump.asStateFlow()

    /** \u672a\u7269\u5316\u5bf9\u8bdd\u7684\u9009\u62e9\u7531\u8fdb\u7a0b\u7ea7 [ConversationStore] \u4fdd\u5b58\uff1b\u9996\u53e5\u88ab\u6536\u4e0b\u65f6\u624d\u5199\u5165\u65c1\u6587\u4ef6\u3002 */
    private val materializedMainChoices = mutableSetOf<String>()

    internal fun refreshMainModel() {
        val catalog = mainModels
        if (catalog == null) {
            _ui.update { it.copy(mainModel = MainModelUi()) }
            return
        }
        val id = _ui.value.conversationId
        val saved = when {
            store.hasPendingMainChoice(id) -> store.pendingMainChoice(id)
            id != null && (id in materializedMainChoices || store.exists(id)) -> runCatching { store.settings(id).main }.getOrNull()
            else -> null
        }
        val usable = catalog.usable(saved)
        val global = catalog.globalLabel()
        val options = catalog.options()
        val model = MainModelUi(
            available = global != null || options.isNotEmpty() || usable != null,
            override = saved,
            label = if (saved != null && usable != null) catalog.label(usable) else global,
            group = usable?.let(catalog::isGroup) == true,
            fallback = saved != null && usable == null,
            globalLabel = global,
            options = options,
        )
        _ui.update { it.copy(mainModel = model) }
    }

    /** \u9009\u62e9\u53ea\u5f71\u54cd\u4e0b\u4e00\u6b21\u4efb\u52a1\uff1b\u6b63\u5728\u6267\u884c\u7684\u4efb\u52a1\u7ee7\u7eed\u4f7f\u7528\u542f\u52a8\u65f6\u51bb\u7ed3\u7684\u6a21\u578b\u5feb\u7167\u3002 */
    fun chooseMainModel(choice: ModelChoice?) {
        val catalog = mainModels ?: return
        if (choice != null && catalog.usable(choice) == null) return
        val id = _ui.value.conversationId
        if (id != null && (id in materializedMainChoices || store.exists(id))) {
            if (!store.setSettings(id, ConversationSettings(choice))) return
            store.clearPendingMainChoice(id)
        } else {
            store.setPendingMainChoice(id, choice)
        }
        refreshMainModel()
    }

    /** \u524d\u53f0\u6784\u9020\u6a21\u578b\u65f6\u8bfb\u53d6\u8fd9\u4e00\u523b\u7684\u6709\u6548\u9009\u62e9\uff1b\u672a\u843d\u76d8\u7684\u9996\u53e5\u9009\u62e9\u4e5f\u5305\u542b\u5728\u5185\u3002 */
    internal fun effectiveMainModelChoice(id: String?): ModelChoice? =
        if (store.hasPendingMainChoice(id)) store.pendingMainChoice(id)
        else id?.let { runCatching { store.settings(it).main }.getOrNull() }

    /** \u8349\u7a3f\u7f16\u53f7\u786e\u5b9a\u65f6\u7ed1\u5b9a\u9009\u62e9\uff1b\u524d\u53f0\u62d2\u7edd\u540e\u518d\u79fb\u56de null \u952e\u3002 */
    internal fun bindPendingMainModel(id: String) = store.movePendingMainChoice(null, id)

    internal fun unbindPendingMainModel(id: String) = store.movePendingMainChoice(id, null)

    internal fun flushPendingMainModel(id: String) {
        if (!store.hasPendingMainChoice(id)) return
        val choice = store.pendingMainChoice(id)
        if (store.setSettings(id, ConversationSettings(choice))) {
            store.clearPendingMainChoice(id)
            materializedMainChoices += id
        }
    }

    internal fun clearUnnumberedMainChoice() = store.clearPendingMainChoice(null)

    /** \u5c1a\u672a\u53d1\u9001\u7b2c\u4e00\u53e5\u8bdd\u7684\u8349\u7a3f\u4e5f\u80fd\u4ece\u4fa7\u680f\u627e\u56de\u6765;\u5df2\u6709\u5386\u53f2\u7684\u5bf9\u8bdd\u7531\u4fa7\u680f\u6cbf\u7528\u539f\u6807\u9898\u3002 */
    val draftConversations = combine(drafts, _ui) { saved, current ->
        val all = saved + listOfNotNull(current.conversationId?.let { it to current.draft() }).toMap()
        all.filterValues { it.hasContent }.map { (id, draft) ->
            ConversationSummary(id,
                ChatCopy.plainTitle(draft.input).takeIf { it.isNotBlank() }
                    ?: draft.attachments.firstOrNull()?.name ?: tr(R.string.chat_new), 0L,
                projectId = session.projectFor(id) ?: draft.projectId)
        }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    val deleted: StateFlow<Set<String>> = _deleted.asStateFlow()
    val branchCopy: StateFlow<BranchCopyResult?> = _branchCopy.asStateFlow()

    /** \u5c4f\u4e0a\u8fd9\u4e2a\u5bf9\u8bdd\u4ee5\u5916\u3001\u6709\u4efb\u52a1\u5728\u8dd1\u6216\u6392\u961f\u7684\u5bf9\u8bdd(\u9876\u90e8\u300c\u53e6 n \u4e2a\u4efb\u52a1\u8fdb\u884c\u4e2d\u300d)\u3002 */
    val otherRunning: StateFlow<List<String>> = combine(activeConversations, _ui.map { it.conversationId }.distinctUntilChanged()) { active, current ->
        active.filter { it != current }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    init {
        // \u5f00\u5173\u5173\u7740\u65f6\u4e5f\u6309\u72b6\u6001\u5e26\u7684\u5bf9\u8bdd\u8ba4:\u522b\u7684\u5bf9\u8bdd\u7684\u4efb\u52a1(\u60ac\u6d6e\u80f6\u56ca\u3001\u5b9a\u65f6\u4efb\u52a1\u5f00\u59cb\u7684)\u4e0d\u63a5\u5230\u5c4f\u4e0a\u8fd9\u4e2a\u5bf9\u8bdd\u91cc
        scope.launch { taskState.collect { s -> if (!session.parallel()) shownTask.value?.let { live.onShown(it.first, s) } ?: live.onState(s) } }
        scope.launch { shownTask.collect { t -> if (t != null && session.parallel()) live.onShown(t.first, t.second) } }
        // \u6392\u961f\u6761:\u53ea\u663e\u793a\u5f53\u524d\u5bf9\u8bdd\u3001\u660e\u786e\u6392\u961f\u3001\u8fd8\u6ca1\u88ab\u670d\u52a1\u53d6\u8d70\u7684\u9879;fallback \u7531\u7a7f\u63d2\u8bdd\u90a3\u884c SteerState.Next \u8868\u793a\u3002
        // \u548c\u6574\u4e2a ChatUi \u7ec4\u5408(\u4e0d\u53ea\u662f conversationId):\u6362\u5bf9\u8bdd/\u91cd\u5efa ChatUi \u65f6\u5373\u4f7f\u7f16\u53f7\u6ca1\u53d8,\u4e5f\u8981\u628a\u961f\u5217\u8865\u56de\u53bb\u3002
        scope.launch {
            combine(followUps, _ui) { list, ui ->
                val id = ui.conversationId
                if (id == null) emptyList() else list.filter {
                    it.conversationId == id && !it.claimed && it.source == QueuedSource.Explicit
                }
            }.collect { queued -> _ui.update { if (it.queued == queued) it else it.copy(queued = queued) } }
        }
        // \u4e0d\u8bba\u662f\u8c01\u5b58\u8fdb\u5c4f\u4e0a\u8fd9\u4e2a\u5bf9\u8bdd\u7684(\u60ac\u6d6e\u80f6\u56ca\u3001\u5b9a\u65f6\u4efb\u52a1\u3001\u8fd9\u91cc),\u90fd\u6309\u5b58\u4e0b\u7684\u90a3\u4efd\u8865\u4e0a
        scope.launch {
            store.changes.collect { id ->
                if (id == _ui.value.conversationId) {
                    live.syncSaved(id)
                    refreshMainModel()
                }
                // \u5220\u6389\u7684\u5bf9\u8bdd\u53c8\u6709\u4eba\u5f80\u91cc\u5b58\u4e86:\u91cd\u65b0\u5217\u51fa\u6765
                if (id in _deleted.value && id !in deleting && store.turns(id).isNotEmpty()) _deleted.update { it - id }
            }
        }
        // \u5e76\u884c\u65f6\u53ea\u6536\u5c4f\u4e0a\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u4efb\u52a1\u7684\u63a5\u7ba1\u8fdb\u5ea6
        scope.launch {
            takeoverStage.collect { s -> if (session.ownTask()) _ui.update { it.copy(takeoverStage = s) } }
        }
        // \u53ea\u8ba4\u4efb\u52a1\u8fdb\u884c\u4e2d\u65b0\u5217\u51fa\u7684\u6807\u51c6:\u8ba2\u9605\u65f6\u7684\u65e7\u503c\u53ef\u80fd\u662f\u4e0a\u4e00\u4e2a\u4efb\u52a1\u7684
        // \u6709\u6ca1\u6709\u5c4f\u548c\u72b6\u6001\u4e00\u6837\u662f\u6bcf\u4e2a\u4efb\u52a1\u5404\u81ea\u7684:\u5e76\u884c\u65f6\u53ea\u6536\u5c4f\u4e0a\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u4efb\u52a1\u7684
        scope.launch { screenOpen.collect { if (it && session.ownTask()) live.onScreenOpened() } }
        scope.launch { sandboxReady.collect { r -> _ui.update { it.copy(attachEnabled = r) } } }
        scope.launch { sharedFiles.collect { if (session.ownTask()) live.onSharedFiles(it) } }
        scope.launch { autoRead.collect { if (!it) autoReadKey = null } }
        scope.launch { generatedAudios.collect { if (session.ownTask()) live.onAudios(it) } }
        scope.launch { generatedPhotos.collect { if (session.ownTask()) live.onPhotos(it) } }
        scope.launch { generatedVideos.collect { if (session.ownTask()) live.onVideos(it) } }
        scope.launch { runNotes.collect { notes -> _ui.update { ui -> ui.copy(exchanges = ui.exchanges.map { session.withNotes(it, notes) }) } } }
        scope.launch { activities.collect { if (session.ownTask()) live.onActivities(it) } }
        scope.launch { steers.collect { if (session.ownTask()) live.onSteers(it) } }
        // \u4efb\u52a1\u767b\u8bb0\u8fdb\u4efb\u52a1\u5217\u8868(\u539f\u8bdd\u53ef\u4ee5\u53d6\u4e86)\u53ef\u80fd\u665a\u4e8e\u5b83\u7684\u7b2c\u4e00\u4e2a\u72b6\u6001:\u90a3\u65f6\u63a5\u4e0a\u7684\u90a3\u4e00\u95ee\u4e00\u7b54\u8865\u4e0a\u539f\u8bdd
        scope.launch { activeConversations.collect { live.fillGoal() } }
        scope.launch { summarizing.collect { set -> _ui.update { ui -> ui.copy(exchanges = ui.exchanges.map { session.withSummarizing(it, set) }) } } }
        mainModels?.let { catalog -> scope.launch { catalog.changes.collect { refreshMainModel() } } }
        // \u5206\u4eab\u9644\u4ef6\u6709\u79c1\u6709\u526f\u672c,\u53ef\u4ee5\u6062\u590d;\u53ea\u628a\u5f53\u524d\u5bf9\u8bdd\u90a3\u4efd\u653e\u5230\u8f93\u5165\u6846,\u5176\u4f59\u7559\u5728\u5404\u81ea\u8349\u7a3f\u91cc\u3002
        sharedDrafts?.readAll()?.forEach { draft ->
            drafts.update { it + (draft.conversationId to ComposerDraft(input = draft.text,
                attachments = session.sharedAttachments(draft), sharedDraft = draft)) }
        }
        desking?.start()
        val current = store.currentChat() as? CurrentChat.Open
        val pending = sharedDrafts?.readPending()?.takeIf { current != null && it.conversationId == current.id }
        if (current != null && (current.id in drafts.value || pending != null)) {
            _ui.value = session.restoreDraft(_ui.value.rebuildForConversation(conversationId = current.id, exchanges = session.saved(current.id)))
                .copy(pendingSharedDraft = pending)
        }
        refreshMainModel()
    }

    val deleteBatch: StateFlow<DeleteBatch?> = _deleteBatch.asStateFlow()

    /** \u6b63\u5728\u64cd\u4f5c\u7684 App \u6216\u7f51\u7ad9(\u6700\u8fd1\u4e00\u4ef6\u6709\u5bf9\u8c61\u7684\u4e8b);\u9876\u680f\u526f\u6807\u9898\u300c\u6b63\u5728\u64cd\u4f5c …\u300d\u7528\u3002\u6ca1\u6709\u65f6\u4e3a null\u3002 */
    fun livePlace(ex: Exchange): String? =
        ex.activities.lastOrNull { !it.target.isNullOrBlank() }?.target?.let { where(it, appLabel) }

    /** \u8be5\u5bf9\u8bdd\u6b63\u5728\u8dd1\u7684\u4efb\u52a1\u7684\u539f\u8bdd;\u4fa7\u680f\u300c\u8fdb\u884c\u4e2d\u300d\u91cc\u8fd8\u6ca1\u5b58\u8fdb\u5bf9\u8bdd\u5217\u8868\u7684\u90a3\u6761\u7528\u5b83\u5f53\u6807\u9898\u3002 */
    fun runningGoal(conversationId: String): String? = runGoal(conversationId)

    /** \u80fd\u4e0d\u80fd\u6362\u5230\u522b\u7684\u5bf9\u8bdd:\u5e76\u884c\u65f6\u968f\u65f6\u80fd\u6362,\u5426\u5219\u8981\u7b49\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u4efb\u52a1\u7ed3\u675f\u3002 */
    fun canSwitch() = session.parallel() || !session.busy()

    // ChatSession
    fun busy() = session.busy()

    // ChatLiveFollow
    fun refresh() = live.refresh()

    // ChatConversationOps
    fun switchTo(conversationId: String) = chats.switchTo(conversationId)
    fun openWorkflowConversation(conversationId: String) = chats.openWorkflowConversation(conversationId)
    fun openPersonalTask(conversationId: String) = chats.openPersonalTask(conversationId)
    fun openConversationAt(id: String, target: ChatTarget) = chats.openConversationAt(id, target)

    /** \u8fd9\u4e2a\u5bf9\u8bdd\u7684\u8bed\u97f3\u901a\u8bdd\u8bb0\u5f55(\u804a\u5929\u9875\u753b\u901a\u8bdd\u8d77\u6b62\u7ebf\u7528);\u6ca1\u6709\u5bf9\u8bdd\u4e3a\u7a7a\u3002 */
    fun calls(conversationId: String?): kotlinx.coroutines.flow.Flow<List<com.orbit.assistant.chat.ConversationCall>> =
        conversationId?.let(store::observeCalls) ?: kotlinx.coroutines.flow.flowOf(emptyList())
    /** \u524d\u53f0\u6d3e\u8fc7\u7684\u51e0\u4ef6\u4e8b\u5404\u81ea\u4f1a\u8bdd\u8d77\u597d\u7684\u6807\u9898(\u300c\u8fd9\u4e2a\u5bf9\u8bdd\u91cc\u7684\u4e8b\u300d\u7528);\u6ca1\u8d77\u597d\u7684\u4e0d\u5728\u91cc\u9762\u3002 */
    suspend fun deskTaskTitles(ids: List<String>): Map<String, String> =
        kotlinx.coroutines.withContext(io) { ids.mapNotNull { id -> store.title(id)?.let { id to it } }.toMap() }
    fun consumeJump(jump: ChatJump) = chats.consumeJump(jump)
    fun createProject(name: String): Result<Project>? = chats.createProject(name)
    fun renameProject(projectId: String, name: String): Result<Project>? = chats.renameProject(projectId, name)
    fun projectDeleteImpact(projectId: String): ProjectDeleteImpact = chats.projectDeleteImpact(projectId)
    fun deleteProject(projectId: String) = chats.deleteProject(projectId)
    fun openConversation(id: String) = chats.openConversation(id)
    fun newConversation(projectId: String? = null) = chats.newConversation(projectId)
    fun currentRunning(): Boolean = chats.currentRunning()
    fun deleteImpact(id: String): DeleteImpact = chats.deleteImpact(id)
    fun deleteConversation(id: String) = chats.deleteConversation(id)
    fun clearDeleteBatch() = chats.clearDeleteBatch()
    fun deleteConversations(ids: Collection<String>) = chats.deleteConversations(ids)
    fun renameConversation(id: String, title: String) = chats.renameConversation(id, title)
    fun setPinned(id: String, pinned: Boolean) = chats.setPinned(id, pinned)
    fun archiveConversation(id: String): Boolean = chats.archiveConversation(id)
    fun unarchiveConversation(id: String) = chats.unarchiveConversation(id)
    fun unarchiveConversations(ids: Collection<String>) = chats.unarchiveConversations(ids)
    fun archiveConversations(ids: Collection<String>): Int = chats.archiveConversations(ids)

    // ChatBranchOps
    fun branchTurn(key: String): Int? = branching.branchTurn(key)
    fun retryTurn(key: String): Int? = branching.retryTurn(key)
    fun clearBranchCopy() = branching.clearBranchCopy()
    suspend fun branchFrom(throughTurn: Int): String? = branching.branchFrom(throughTurn)
    suspend fun branchBefore(turn: Int): BranchRetry? = branching.branchBefore(turn)

    // ChatAttachmentOps
    fun attach(uris: List<String>, conversationId: String? = _ui.value.conversationId) = attaching.attach(uris, conversationId)
    internal fun importDeviceAttachments(conversationId: String, paths: List<String>, copy: suspend (String, String) -> com.orbit.assistant.core.workspace.DeviceFileImport) = attaching.importDeviceAttachments(conversationId, paths, copy)
    fun libraryTargetConversation(): String = attaching.libraryTargetConversation()

    /** \u5f53\u524d\u4f1a\u8bdd\u7684\u7f16\u53f7;\u8fd8\u662f\u7a7a\u767d\u65b0\u5bf9\u8bdd\u65f6\u5360\u4e0b\u4e00\u6761(\u804a\u5929\u9875\u505c\u5230\u8fd9\u6761\u4e0a),\u7ed9\u901a\u8bdd\u8fd9\u7c7b\u8981\u843d\u8fdb\u5f53\u524d\u4f1a\u8bdd\u7684\u5165\u53e3\u7528\u3002 */
    fun claimConversation(): String = session.draftConversation()
    fun planLibraryAttachments(conversationId: String, sources: List<LibraryFileHandle>): LibraryAddPlan? = attaching.planLibraryAttachments(conversationId, sources)
    fun addLibraryAttachments(conversationId: String, items: List<LibraryStaged>, overLimit: Int = 0): LibraryMergeResult = attaching.addLibraryAttachments(conversationId, items, overLimit)
    fun addLibraryAttachment(conversationId: String, item: PendingAttachment, source: LibraryFileHandle? = null, release: () -> Unit = {}): LibraryAttachmentResult = attaching.addLibraryAttachment(conversationId, item, source, release)
    fun toggleAttachment(item: PendingAttachment): Boolean = attaching.toggleAttachment(item)
    fun removeAttachment(uri: String) = attaching.removeAttachment(uri)
    fun dismissRejected() = attaching.dismissRejected()

    // ChatDraftOps
    fun withDrafts(history: List<ConversationSummary>): List<ConversationSummary> = drafting.withDrafts(history)
    fun input(text: String) = drafting.input(text)
    internal fun saveDraftTexts(): List<String> = drafting.saveDraftTexts()
    internal fun restoreDraftTexts(saved: List<String>) = drafting.restoreDraftTexts(saved)
    fun openSharedDraft(
        prepared: SharedDraft,
        inCurrentConversation: Boolean = false,
        rejected: List<AttachmentFailure> = emptyList(),
        overLimit: Int = 0,
    ): Boolean = drafting.openSharedDraft(prepared, inCurrentConversation, rejected, overLimit)
    fun confirmPendingSharedDraft(): Boolean = drafting.confirmPendingSharedDraft()
    fun cancelPendingSharedDraft() = drafting.cancelPendingSharedDraft()

    // ChatSendOps
    fun quote(from: QuoteMessage.From, text: String) = sending.quote(from, text)
    fun clearQuote() = sending.clearQuote()
    fun send(text: String, check: Prerequisites.Check): Boolean = sending.send(text, check)
    fun startQueued() = sending.startQueued()
    fun cancelQueued(id: String): Boolean = sending.cancelQueued(id)
    fun editQueued(id: String): String? = sending.editQueued(id)
    fun withdrawSteer(messageId: String): Boolean = sending.withdrawSteer(messageId)
    fun editSteer(messageId: String): String? = sending.editSteer(messageId)
    fun dismissBlocked() = sending.dismissBlocked()
    fun cancel() = sending.cancel()
    fun resume() = sending.resume()
    fun takeOver() = sending.takeOver()
    fun handBack() = sending.handBack()
    fun finishedMyself() = sending.finishedMyself()
    fun skip() = sending.skip()
    fun answer(text: String) = sending.answer(text)
    fun approve(key: Int) = sending.approve(key)
    fun decline(key: Int) = sending.decline(key)
    fun expandPip() = sending.expandPip()
    fun attendPip() = sending.attendPip()
    fun collapsePip() = sending.collapsePip()
    fun closePip() = sending.closePip()
    fun reopenPip() = sending.reopenPip()
    fun togglePipSound() = sending.togglePipSound()

    /** \u8ba9\u670d\u52a1\u663e\u793a\u524d\u53f0\u6d3e\u51fa\u7684\u90a3\u4ef6\u4efb\u52a1 [taskId](\u5b83\u7684\u5bf9\u8bdd\u7f16\u53f7\u5c31\u662f\u4efb\u52a1\u7f16\u53f7):\u5c0f\u7a97\u7684\u753b\u9762\u8ddf\u7740\u6362,\u5c4f\u4e0a\u7684\u5bf9\u8bdd\u4e0d\u53d8\u3002 */
    fun showDeskScreen(taskId: String) = actions.show(taskId)

    /** \u524d\u53f0\u6d3e\u51fa\u7684\u90a3\u4ef6\u4efb\u52a1\u5c0f\u7a97\u91cc\u7684\u58f0\u97f3\u5f00\u5173\u3002 */
    fun togglePipSoundIn(taskId: String) = actions.togglePipSoundIn(taskId)

    // ChatDesk
    /** \u804a\u5929\u9875\u5728\u4e0d\u5728\u5c4f\u4e0a:\u5728\u7684\u65f6\u5019\u540e\u53f0\u7684\u6c47\u62a5\u7531\u524d\u53f0\u5728\u9875\u9762\u4e0a\u8bf4\u4e00\u53e5,\u4e0d\u5728\u65f6\u4ea4\u7ed9\u515c\u5e95(\u5199\u56de\u4f1a\u8bdd\u3001\u53d1\u901a\u77e5)\u3002 */
    fun pageShown(shown: Boolean) { desking?.pageShown(shown) }

    /** \u524d\u53f0\u6d3e\u51fa\u7684\u4e00\u4ef6\u5728\u95ee\u95ee\u9898,\u7528\u6237\u5728\u95ee\u9898\u5361\u4e0a\u70b9\u4e86 [words]\u3002 */
    fun answerDeskTask(taskId: String, words: String) { desking?.answer(taskId, words) }

    /** \u8f93\u5165\u6846\u7684\u505c\u6b62\u952e:\u8fd9\u6761\u4f1a\u8bdd\u91cc\u5728\u5e72\u7684\u5168\u505c\u4e0b——\u76f4\u63a5\u8dd1\u7684\u4efb\u52a1\u3001\u524d\u53f0\u6ca1\u56de\u5b8c\u7684\u8bdd\u3001\u524d\u53f0\u6d3e\u51fa\u53bb\u7684\u6bcf\u4e00\u4ef6\u3002 */
    fun stopAll() {
        if (ui.value.composer == ComposerMode.Busy) cancel()
        desking?.stopAll()
    }

    /** \u505c\u4e0b\u524d\u53f0\u6d3e\u51fa\u7684\u4e00\u4ef6\u3002 */
    fun cancelDeskTask(taskId: String) { desking?.cancel(taskId) }

    /** \u6b63\u5728\u529e\u7684\u4e00\u4ef6\u4e8b([taskId] \u5373\u5b83\u8dd1\u7684\u90a3\u4e2a\u5bf9\u8bdd)\u8981\u4f60\u52a8\u624b\u65f6,\u95ee\u9898\u5361\u4e0a\u7684\u6309\u94ae:\u53ea\u4f5c\u7528\u4e8e\u8fd9\u4e00\u4ef6;\u505c\u6b62\u7167\u6837\u7ecf\u7531 Orbit\u3002 */
    internal fun deskNeedOps(taskId: String) = NeedOps(
        cancel = { cancelDeskTask(taskId) }, resume = { actions.resumeIn(taskId) }, takeOver = { actions.takeOverIn(taskId) },
        handBack = { actions.handBackIn(taskId) }, finishedMyself = { actions.finishedMyselfIn(taskId) }, skip = { actions.skipIn(taskId) },
        approve = { actions.approveIn(taskId, it) }, decline = { actions.declineIn(taskId, it) },
    )

    // ChatNoteOps
    fun noteText(note: MemoryNote): String = noting.noteText(note)
    fun undoNote(runId: String, note: MemoryNote) = noting.undoNote(runId, note)
    fun approveNote(runId: String, note: MemoryNote) = noting.approveNote(runId, note)
    fun rejectNote(runId: String, note: MemoryNote) = noting.rejectNote(runId, note)
    fun usedMemoryTexts(ids: List<String>): List<String> = noting.usedMemoryTexts(ids)
    fun viewSkill(note: SkillNote) = noting.viewSkill(note)
    fun restoreSkill(runId: String, note: SkillNote) = noting.restoreSkill(runId, note)
    fun deleteSkill(runId: String, note: SkillNote) = noting.deleteSkill(runId, note)

    companion object {
        const val DONE_LINGER_MS = 3_000L

        internal fun reduce(ex: Exchange, s: TaskState, appLabel: (String) -> String = { it }, toolLabel: (String) -> String = { it }): Exchange =
            ChatReduce.reduce(ex, s, appLabel, toolLabel)

        internal fun withAttachments(text: String, files: List<Pair<String, Long>>): String = ChatReduce.withAttachments(text, files)

        fun sizeLabel(bytes: Long): String = ChatReduce.sizeLabel(bytes)
    }
}
