package com.orbit.assistant.task

import android.graphics.Bitmap
import com.orbit.assistant.chat.SharedFile
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.remote.RemoteSteer
import com.orbit.assistant.takeover.Takeover
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn

/**
 * \u4efb\u52a1\u8fdb\u884c\u4e2d\u7528\u6237\u5728\u540c\u4e00\u5bf9\u8bdd\u91cc\u63d2\u7684\u8bdd:[Pending] \u521a\u53d1\u51fa\u3001\u8fd8\u6ca1\u9001\u5230\u4efb\u52a1,[Received] \u4efb\u52a1\u7684\u6536\u4ef6\u7bb1\u5df2\u6536\u4e0b(\u4e0b\u4e00\u6b65\u5c31\u5904\u7406),
 * [Joined] \u5df2\u4ea4\u7ed9\u5f53\u524d\u4efb\u52a1\u7684\u6a21\u578b,[Next] \u4efb\u52a1\u5df2\u6536\u5c3e\u3001\u4f5c\u4e3a\u4e0b\u4e00\u4ef6\u4e8b,[Cancelled] \u505c\u6b62\u6216\u5f53\u524d\u4efb\u52a1\u6536\u5c3e\u65f6\u6ca1\u7528\u4e0a\u7684\u8fdc\u7a0b\u63d2\u8bdd,[Withdrawn] \u7528\u6237\u5df2\u64a4\u56de\u3002
 */
enum class SteerState { Pending, Received, Joined, Next, Cancelled, Withdrawn }

/** \u8fd8\u6ca1\u4ea4\u7ed9\u6a21\u578b\u7684\u63d2\u8bdd(\u4efb\u52a1\u5c31\u6b64\u6536\u5c3e\u65f6\u4f5c\u4e3a\u4e0b\u4e00\u4ef6\u4e8b,\u505c\u6b62\u65f6\u4f5c\u5e9f)\u3002 */
val SteerState.unconsumed: Boolean get() = this == SteerState.Pending || this == SteerState.Received

/**
 * [interrupted] \u662f\u8fd9\u53e5\u63d2\u8bdd\u64a4\u6389\u7684\u90a3\u6bb5\u56de\u590d\u91cc\u7528\u6237\u5df2\u7ecf\u770b\u5230\u7684\u5b57;[finished] \u662f\u8fd9\u53e5\u63d2\u8bdd\u4ea4\u7ed9\u6a21\u578b\u4e4b\u524d\u3001\u5df2\u7ecf\u8bf4\u5b8c\u663e\u793a\u51fa\u6765\u7684\u56de\u590d\u3002
 * \u4e24\u8005\u90fd\u663e\u793a\u5728\u63d2\u8bdd\u4e0a\u65b9;\u6ca1\u6709\u65f6\u4e3a null\u3002
 */
data class SteerNote(
    val id: String, val text: String, val state: SteerState, val interrupted: String? = null, val finished: String? = null,
    val remote: Boolean = false,
)

/** \u7535\u8111\u53ea\u770b\u5230\u81ea\u5df1\u8ffd\u52a0\u7684\u6d88\u606f\u53bb\u5411,\u4e0d\u5e26\u624b\u673a\u4e0a\u63d2\u7684\u8bdd\u6216\u6b63\u6587;\u8fdc\u7a0b\u63d2\u8bdd\u64a4\u4e0d\u56de(`RunInbox.withdrawSteer`),[SteerState.Withdrawn] \u53ea\u4e3a\u7a77\u4e3e,\u6309\u6ca1\u7528\u4e0a\u62a5\u3002 */
internal fun remoteSteers(notes: List<SteerNote>, finished: Boolean = false): List<RemoteSteer> = notes.filter { it.remote }.map {
    RemoteSteer(it.id, when (it.state) {
        SteerState.Pending, SteerState.Received -> if (finished) "not_applied" else "received"
        SteerState.Joined -> "joined"
        SteerState.Next, SteerState.Cancelled, SteerState.Withdrawn -> "not_applied"
    })
}

/**
 * \u8fd0\u884c\u4e8b\u4ef6\u91cc\u63d2\u8bdd\u4ea4\u7ed9\u6a21\u578b\u7684\u5148\u540e:`reply_interrupted`([interrupted])\u6216 `reply_finished_before_steer`([finished])\u5148\u5230,
 * \u7d27\u63a5\u7740\u8fd9\u4e00\u6279\u63d2\u8bdd\u9010\u53e5 `steer_received`,\u90a3\u6bb5\u5b57\u53ea\u6302\u5230\u5176\u4e2d\u7b2c\u4e00\u53e5\u4e0a([joined])\u3002
 */
class SteerJoin {
    @Volatile private var cut: String? = null
    @Volatile private var done: String? = null

    fun interrupted(text: String) { cut = text }

    fun finished(text: String) { done = text }

    /** [id] \u8fd9\u53e5\u5df2\u4ea4\u7ed9\u6a21\u578b:\u6807\u6210 [SteerState.Joined],\u6709\u521a\u8bb0\u4e0b\u7684\u90a3\u6bb5\u5b57\u5c31\u6302\u4e0a(\u7528\u8fc7\u5373\u6e05)\u3002 */
    fun joined(notes: List<SteerNote>, id: String): List<SteerNote> {
        val c = cut.also { cut = null }
        val d = done.also { done = null }
        return notes.map {
            if (it.id == id) it.copy(state = SteerState.Joined, interrupted = c ?: it.interrupted, finished = d ?: it.finished) else it
        }
    }
}

/** \u8fdb\u7a0b\u5185 TaskCenter \u7684\u5c55\u793a\u72b6\u6001\uff0c\u7531 App \u5bb9\u5668\u6301\u6709\uff0cService \u53ea\u662f\u5199\u5165\u5b83\u7684\u5bbf\u4e3b\u3002 */
class TaskCenterState {
    val shownLock = Any()
    @Volatile var shownRun: TaskRun? = null

    val _runs = MutableStateFlow<List<TaskRun>>(emptyList())
    val runs: StateFlow<List<TaskRun>> = _runs.asStateFlow()
    val _activeConversations = MutableStateFlow<List<String>>(emptyList())
    val activeConversations: StateFlow<List<String>> = _activeConversations.asStateFlow()
    val _shownTask = MutableStateFlow<Pair<String, TaskState>?>(null)
    val shownTask: StateFlow<Pair<String, TaskState>?> = _shownTask.asStateFlow()
    fun run(conversationId: String): TaskRun? = _runs.value.firstOrNull { it.conversationId == conversationId }
    fun show(conversationId: String) { run(conversationId)?.show() }

    @Volatile var secondDisplayFailed = false
    val _parallelLimit = MutableStateFlow(ParallelLimit(1, null))
    val parallelLimit: StateFlow<ParallelLimit> = _parallelLimit.asStateFlow()
    fun markSecondDisplayFailed() {
        secondDisplayFailed = true
        _parallelLimit.value = ParallelLimit(1, ParallelCapability.SECOND_DISPLAY_FAILED)
    }

    val _state = MutableStateFlow<TaskState>(TaskState.Idle)
    val state: StateFlow<TaskState> = _state.asStateFlow()
    val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()
    val _takeoverStage = MutableStateFlow(Takeover.Stage.None)
    val takeoverStage: StateFlow<Takeover.Stage> = _takeoverStage.asStateFlow()
    val _conversationId = MutableStateFlow<String?>(null)
    val conversationId: StateFlow<String?> = _conversationId.asStateFlow()
    val _runId = MutableStateFlow<String?>(null)
    val _sharedFiles = MutableStateFlow<List<SharedFile>>(emptyList())
    val sharedFiles: StateFlow<List<SharedFile>> = _sharedFiles.asStateFlow()
    /** \u663e\u793a\u4e2d\u7684\u4efb\u52a1\u5230\u6b64\u523b\u751f\u6210\u7684\u97f3\u9891;\u7ed3\u675f\u65f6\u968f\u8fd9\u4e00\u8f6e\u5b58\u8fdb\u5bf9\u8bdd\u3002 */
    val _audios = MutableStateFlow<List<com.orbit.assistant.core.chat.GeneratedAudio>>(emptyList())
    val audios: StateFlow<List<com.orbit.assistant.core.chat.GeneratedAudio>> = _audios.asStateFlow()
    /** \u663e\u793a\u4e2d\u7684\u4efb\u52a1\u5230\u6b64\u523b\u751f\u6210\u7684\u56fe;\u7ed3\u675f\u65f6\u968f\u8fd9\u4e00\u8f6e\u5b58\u8fdb\u5bf9\u8bdd\u3002 */
    val _photos = MutableStateFlow<List<com.orbit.assistant.core.chat.GeneratedPhoto>>(emptyList())
    val photos: StateFlow<List<com.orbit.assistant.core.chat.GeneratedPhoto>> = _photos.asStateFlow()
    /** \u663e\u793a\u4e2d\u7684\u4efb\u52a1\u5230\u6b64\u523b\u751f\u6210\u7684\u89c6\u9891;\u7ed3\u675f\u65f6\u968f\u8fd9\u4e00\u8f6e\u5b58\u8fdb\u5bf9\u8bdd\u3002 */
    val _videos = MutableStateFlow<List<com.orbit.assistant.core.chat.GeneratedVideo>>(emptyList())
    val videos: StateFlow<List<com.orbit.assistant.core.chat.GeneratedVideo>> = _videos.asStateFlow()
    val _endedRunId = MutableStateFlow<String?>(null)
    val endedRunId: StateFlow<String?> = _endedRunId.asStateFlow()
    val _endedRunIds = MutableStateFlow<Map<String, String?>>(emptyMap())
    val endedRunIds: StateFlow<Map<String, String?>> = _endedRunIds.asStateFlow()
    /** \u663e\u793a\u4e2d\u7684\u4efb\u52a1\u5230\u6b64\u523b\u7684\u6d3b\u52a8(\u5b9e\u9645\u505a\u8fc7\u7684\u4e8b,\u6765\u81ea\u8fd0\u884c\u4e8b\u4ef6)\u3002 */
    val _activities = MutableStateFlow<List<RunEvent.Activity>>(emptyList())
    val activities: StateFlow<List<RunEvent.Activity>> = _activities.asStateFlow()
    /** \u663e\u793a\u4e2d\u7684\u4efb\u52a1\u6536\u5230\u7684\u63d2\u8bdd\u548c\u5b83\u4eec\u7684\u53bb\u5411\u3002 */
    val _steers = MutableStateFlow<List<SteerNote>>(emptyList())
    val steers: StateFlow<List<SteerNote>> = _steers.asStateFlow()
    /** \u505c\u6b62\u4e4b\u540e\u6b63\u5728\u5199\u4ea4\u4ee3\u7684\u90a3\u51e0\u6b21\u8fd0\u884c(\u8fd0\u884c\u7f16\u53f7);\u5199\u597d\u8bb0\u8fdb\u5bf9\u8bdd\u3001\u6216\u5199\u4e0d\u6210,\u5c31\u62ff\u6389\u3002 */
    val _summarizing = MutableStateFlow<Set<String>>(emptySet())
    val summarizing: StateFlow<Set<String>> = _summarizing.asStateFlow()
    val _frames = MutableStateFlow<Bitmap?>(null)
    val frames: StateFlow<Bitmap?> = _frames.asStateFlow()
    /** \u663e\u793a\u4e2d\u4efb\u52a1\u7684\u5c0f\u7a97\u8f93\u5165\u53e3:\u53ea\u6709\u5efa\u4e86\u865a\u62df\u5c4f\u3001\u5f00\u7740\u300c\u76f4\u63a5\u64cd\u4f5c\u300d\u5f00\u5173\u65f6\u624d\u6709,\u5c4f\u91ca\u653e\u540e\u56de\u5230 null\u3002 */
    val _pipInput = MutableStateFlow<com.orbit.assistant.cap.phone.display.PipInput?>(null)
    val pipInput: StateFlow<com.orbit.assistant.cap.phone.display.PipInput?> = _pipInput.asStateFlow()
    /** \u663e\u793a\u4e2d\u4efb\u52a1\u7684\u5c0f\u7a97\u76ee\u6807\u58f0\u97f3\u662f\u5426\u88ab\u7528\u6237\u6062\u590d\u8fc7:\u6309\u94ae\u636e\u6b64\u663e\u793a\u300c\u6062\u590d\u58f0\u97f3\u300d\u6216\u300c\u9759\u97f3\u300d\u3002 */
    val _pipSoundOn = MutableStateFlow(false)
    val pipSoundOn: StateFlow<Boolean> = _pipSoundOn.asStateFlow()
}

/** \u6b64\u523b\u6709\u865a\u62df\u5c4f(\u6216\u5f00\u7740\u7f51\u9875)\u7684\u4efb\u52a1\u6240\u5728\u7684\u4f1a\u8bdd;\u6ca1\u4eba\u770b\u65f6\u4e0d\u8ddf\u3002\u901a\u8bdd\u9875\u7684\u4efb\u52a1\u5361\u636e\u6b64\u663e\u793a\u300c\u770b\u753b\u9762\u300d\u3002 */
@OptIn(ExperimentalCoroutinesApi::class)
fun TaskCenterState.screenConversations(scope: CoroutineScope): StateFlow<Set<String>> =
    runs.flatMapLatest { list ->
        if (list.isEmpty()) flowOf(emptySet())
        else combine(list.map { run ->
            combine(run.displayId, run.webOpen) { display, web -> run.conversationId.takeIf { display >= 0 || web } }
        }) { ids -> ids.filterNotNull().toSet() }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptySet())
