package com.orbit.assistant.task

import android.graphics.Bitmap
import com.orbit.assistant.cap.phone.display.PipInput
import com.orbit.assistant.chat.SharedFile
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.chat.GeneratedAudio
import com.orbit.assistant.core.chat.GeneratedPhoto
import com.orbit.assistant.core.cap.image.SavedImage
import com.orbit.assistant.core.chat.GeneratedVideo
import com.orbit.assistant.core.model.SavedAudio
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.takeover.Takeover
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * \u4e00\u4e2a\u4efb\u52a1\u7684\u754c\u9762\u53ef\u89c1\u72b6\u6001\uff1a14 \u4e2a [Mirrored] \u72b6\u6001\u6d41 + \u53d1\u5e03\u9501 + \u7ed3\u675f\u6807\u5fd7\u3002
 * \u539f TaskRun \u91cc\u7684\u72b6\u6001\u673a\u6574\u4f53\u642c\u5230\u8fd9\u91cc\uff1b[shownRef] \u66ff\u4ee3\u539f `service.taskState.shownRun === this@TaskRun` \u7684\u5224\u65ad\u3002
 * \u5b57\u6bb5\u7528 [internal] \u66b4\u9732\u7ed9\u540c\u6a21\u5757\u7684 TaskRun \u53ca\u5176\u62c6\u51fa\u7684\u5b50\u5bf9\u8c61\u76f4\u63a5\u8bfb\u5199\uff08\u8fd9\u662f\u7eaf\u79fb\u52a8\uff0c\u4e0d\u5f15\u5165\u65b0\u7684\u5c01\u88c5\uff09\u3002
 */
internal class TaskRunState(
    private val service: TaskService,
    private val conversationId: String,
    private val env: TaskEnvironment,
    private val shownRef: () -> Boolean,
) {
    internal inner class Mirrored<T>(initial: T, private val shown: MutableStateFlow<T>) {
        private val own = MutableStateFlow(initial)
        val flow: StateFlow<T> = own.asStateFlow()
        var value: T
            get() = own.value
            set(v) {
                synchronized(service.taskState.shownLock) {
                    own.value = v
                    if (shownRef()) shown.value = v
                }
            }
        fun copyOut() { shown.value = own.value }
    }

    internal val _runId = Mirrored<String?>(null, service.taskState._runId)
    internal val _sharedFiles = Mirrored<List<SharedFile>>(emptyList(), service.taskState._sharedFiles)
    internal val _audios = Mirrored<List<GeneratedAudio>>(emptyList(), service.taskState._audios)
    internal val _photos = Mirrored<List<GeneratedPhoto>>(emptyList(), service.taskState._photos)
    internal val _videos = Mirrored<List<GeneratedVideo>>(emptyList(), service.taskState._videos)
    internal val _state = Mirrored<TaskState>(TaskState.Running(0, TaskService.PREPARING), service.taskState._state)
    /** \u540c\u4e00\u72b6\u6001\u5e26\u4e0a\u5bf9\u8bdd\u7f16\u53f7,\u548c [_state] \u4e00\u8d77\u5199:\u754c\u9762\u636e\u6b64\u53ea\u6536\u5c4f\u4e0a\u90a3\u4e2a\u5bf9\u8bdd\u7684\u72b6\u6001\u3002 */
    internal val _tagged = Mirrored<Pair<String, TaskState>?>(conversationId to _state.value, service.taskState._shownTask)
    internal val _takeoverStage = Mirrored(Takeover.Stage.None, service.taskState._takeoverStage)
    internal val _frames = Mirrored<Bitmap?>(null, service.taskState._frames)
    /** \u4e2a\u4eba\u52a9\u624b\u7684\u7f29\u7565\u56fe\u53ea\u6536\u672c\u4efb\u52a1\u83b7\u51c6\u5c55\u793a\u7684\u624b\u673a\u753b\u9762\u3002 */
    internal val _phoneFrames = MutableStateFlow<Bitmap?>(null)
    internal val _activities = Mirrored<List<RunEvent.Activity>>(emptyList(), service.taskState._activities)
    /** \u6d3b\u52a8\u53ea\u8ffd\u52a0;\u53d1\u5e03\u7684\u662f\u524d n \u6761\u7684\u53ea\u8bfb\u89c6\u56fe,\u6bcf\u6765\u4e00\u6761\u4e0d\u590d\u5236\u5df2\u6709\u7684\u3002 */
    internal val activityLog = ArrayList<RunEvent.Activity>()
    internal val _steers = Mirrored<List<SteerNote>>(emptyList(), service.taskState._steers)
    internal val _displayId = Mirrored(-1, env.agentDisplayId)
    /** \u5c0f\u7a97\u76f4\u63a5\u64cd\u4f5c\u7684\u53e3\u5b50:\u5c4f\u5efa\u597d\u624d\u6709,\u91ca\u653e\u65f6\u6e05\u7a7a\u3002 */
    internal val _pipInput = Mirrored<PipInput?>(null, service.taskState._pipInput)
    /** \u5c0f\u7a97\u76ee\u6807 App \u7684\u58f0\u97f3\u88ab\u7528\u6237\u6062\u590d\u8fc7(\u6309\u94ae\u8f6c\u5411\u300c\u9759\u97f3\u300d);\u8ddf\u7740\u771f\u5b9e\u97f3\u9891\u8bb0\u5f55\u8d70,\u624b\u673a\u4fa7\u6e05\u6389\u65f6\u56de\u5230 false\u3002 */
    internal val _pipSoundOn = Mirrored(false, service.taskState._pipSoundOn)
    /** \u865a\u62df\u5c4f\u4e0a\u6253\u5f00\u8fc7 App:\u753b\u4e2d\u753b\u636e\u6b64\u624d\u51fa\u6765(\u53ea\u5efa\u4e86\u7a7a\u5c4f\u3001\u6ca1\u6253\u5f00\u8fc7 App \u65f6\u6ca1\u6709\u753b\u9762)\u3002 */
    internal val _appShown = Mirrored(false, env.agentAppShown)
    /** \u6b63\u5728\u7528\u5185\u7f6e\u6d4f\u89c8\u5668:\u753b\u4e2d\u753b\u6539\u663e\u793a\u7f51\u9875\u753b\u9762\u3002 */
    internal val _webOpen = Mirrored(false, env.webScreenOpen)

    val state: StateFlow<TaskState> = _state.flow
    val runId: StateFlow<String?> = _runId.flow
    /** \u672c\u4efb\u52a1\u5bfc\u51fa\u7684\u6587\u4ef6;\u7ed3\u675f\u65f6\u968f\u8fd9\u4e00\u8f6e\u5b58\u8fdb\u5bf9\u8bdd\u3002 */
    val sharedFiles: StateFlow<List<SharedFile>> = _sharedFiles.flow
    /** \u672c\u4efb\u52a1\u751f\u6210\u5e76\u7559\u5728\u5de5\u4f5c\u533a\u91cc\u7684\u97f3\u9891;\u7ed3\u675f\u65f6\u968f\u8fd9\u4e00\u8f6e\u5b58\u8fdb\u5bf9\u8bdd\u3002 */
    val audios: StateFlow<List<GeneratedAudio>> = _audios.flow
    /** \u672c\u4efb\u52a1\u751f\u6210\u5e76\u7559\u5728\u5de5\u4f5c\u533a\u91cc\u7684\u56fe;\u7ed3\u675f\u65f6\u968f\u8fd9\u4e00\u8f6e\u5b58\u8fdb\u5bf9\u8bdd\u3002 */
    val photos: StateFlow<List<GeneratedPhoto>> = _photos.flow
    /** \u672c\u4efb\u52a1\u751f\u6210\u5e76\u7559\u5728\u5de5\u4f5c\u533a\u91cc\u7684\u89c6\u9891;\u7ed3\u675f\u65f6\u968f\u8fd9\u4e00\u8f6e\u5b58\u8fdb\u5bf9\u8bdd\u3002 */
    val videos: StateFlow<List<GeneratedVideo>> = _videos.flow
    val takeoverStage: StateFlow<Takeover.Stage> = _takeoverStage.flow
    val frames: StateFlow<Bitmap?> = _frames.flow
    val phoneFrames: StateFlow<Bitmap?> = _phoneFrames.asStateFlow()
    /** \u672c\u4efb\u52a1\u5230\u6b64\u523b\u7684\u6d3b\u52a8(\u5b9e\u9645\u505a\u8fc7\u7684\u4e8b);\u60ac\u6d6e\u80f6\u56ca\u7684\u5361\u7247\u6309\u4efb\u52a1\u53d6,\u4e0d\u53ea\u770b\u663e\u793a\u4e2d\u7684\u90a3\u4e2a\u3002 */
    val activities: StateFlow<List<RunEvent.Activity>> = _activities.flow
    /** \u672c\u4efb\u52a1\u7684\u865a\u62df\u5c4f\u7f16\u53f7;\u5c4f\u5230\u7528\u5230\u7cfb\u7edf\u547d\u4ee4\u3001\u4e8b\u4ef6\u5de5\u5177\u6216\u7b2c\u4e00\u6b21\u6253\u5f00 App \u65f6\u624d\u5efa,\u4e4b\u524d\u548c\u91ca\u653e\u4e4b\u540e\u4e3a -1\u3002 */
    val displayId: StateFlow<Int> = _displayId.flow
    val pipInput: StateFlow<PipInput?> = _pipInput.flow
    val pipSoundOn: StateFlow<Boolean> = _pipSoundOn.flow
    val webOpen: StateFlow<Boolean> = _webOpen.flow
    /** \u672c\u4efb\u52a1\u8fdb\u884c\u4e2d\u63d2\u7684\u8bdd\u548c\u5b83\u4eec\u7684\u53bb\u5411;\u60ac\u6d6e\u80f6\u56ca\u7684\u5bf9\u8bdd\u5361\u7247\u6309\u4efb\u52a1\u53d6\u3002 */
    val steers: StateFlow<List<SteerNote>> = _steers.flow

    /** \u5e26\u5bf9\u8bdd\u7f16\u53f7\u7684\u90a3\u4efd\u5148\u5199:\u6536\u4e0d\u5e26\u7f16\u53f7\u7684\u72b6\u6001\u65f6\u8bfb\u5230\u7684\u7f16\u53f7\u5c31\u5df2\u7ecf\u662f\u8fd9\u4e2a\u4efb\u52a1\u7684\u3002 */
    private val mirrored = listOf(_runId, _sharedFiles, _audios, _photos, _videos, _tagged, _state, _takeoverStage, _frames, _displayId, _pipInput, _pipSoundOn, _appShown, _webOpen, _activities, _steers)

    /** \u53d1\u5e03\u4e0e\u6536\u5c3e\u4e92\u65a5;[ended] \u4e4b\u540e\u4e0d\u518d\u5199\u72b6\u6001,\u8fdf\u5230\u7684\u53d1\u5e03\u4e0d\u80fd\u76d6\u6389\u7ec8\u6001\u6216\u91cd\u65b0\u62ff\u9501\u3002 */
    internal val publishLock = Any()
    internal var ended = false

    internal fun setState(s: TaskState) = synchronized(service.taskState.shownLock) {
        _tagged.value = conversationId to s
        _state.value = s
    }

    /** \u6210\u4e3a\u663e\u793a\u4e2d\u7684\u4efb\u52a1\u65f6,\u628a\u81ea\u5df1\u7684\u5404\u9879\u6284\u5230\u670d\u52a1\u5bf9\u5916\u7684\u6d41\u3002 */
    internal fun copyOut() = synchronized(service.taskState.shownLock) {
        mirrored.forEach { it.copyOut() }
    }

    /** \u6b64\u523b\u8981\u663e\u793a\u7684\u72b6\u6001;\u5df2\u6536\u5c3e\u65f6\u4e3a\u7a7a,\u4e0d\u518d\u91cd\u753b\u901a\u77e5\u3002 */
    internal fun shownState(): TaskState? = synchronized(publishLock) { if (ended) null else _state.value }

    internal fun logView(n: Int): List<RunEvent.Activity> = object : AbstractList<RunEvent.Activity>() {
        override val size = n
        override fun get(index: Int): RunEvent.Activity = synchronized(activityLog) { activityLog[index] }
    }

    /** \u6c99\u7bb1\u5bfc\u51fa\u4e86\u4e00\u4e2a\u6587\u4ef6(share_file \u6216 `orbit share`)\u3002 */
    fun addShared(f: SharedFile) = synchronized(service.taskState.shownLock) { _sharedFiles.value = _sharedFiles.value + f }

    /** \u97f3\u9891\u80fd\u529b\u751f\u6210\u4e86\u4e00\u6bb5\u97f3\u9891(\u5199\u8fdb\u5de5\u4f5c\u533a\u65f6\u7531\u7aef\u53e3\u56de\u8c03)\u3002 */
    fun addAudio(a: GeneratedAudio) = synchronized(service.taskState.shownLock) {
        _audios.value = _audios.value + a
    }

    /** \u89c6\u9891\u80fd\u529b\u751f\u6210\u4e86\u4e00\u6bb5\u89c6\u9891(\u5199\u8fdb\u5de5\u4f5c\u533a\u65f6\u7531\u7aef\u53e3\u56de\u8c03)\u3002 */
    fun addVideo(v: GeneratedVideo) = synchronized(service.taskState.shownLock) {
        _videos.value = _videos.value + v
    }

    /** \u97f3\u9891\u80fd\u529b\u628a\u4e00\u6bb5\u97f3\u9891\u5b58\u8fdb\u4e86\u97f3\u4e50\u5e93:\u5f53\u4f5c\u8fd9\u4e00\u8f6e\u5bfc\u51fa\u7684\u6587\u4ef6,\u804a\u5929\u91cc\u51fa\u73b0\u5361\u7247\u3002 */
    fun addSavedAudio(s: SavedAudio) {
        addShared(SharedFile(s.savedAs.substringAfterLast('/'), s.bytes, s.savedAs, s.uri))
    }

    /** \u56fe\u7247\u80fd\u529b\u751f\u6210\u4e86\u4e00\u5f20\u56fe(\u5199\u8fdb\u5de5\u4f5c\u533a\u65f6\u7531\u7aef\u53e3\u56de\u8c03)\u3002 */
    fun addPhoto(p: GeneratedPhoto) = synchronized(service.taskState.shownLock) {
        _photos.value = _photos.value + p
    }

    /** \u56fe\u7247\u80fd\u529b\u628a\u4e00\u5f20\u56fe\u5b58\u8fdb\u4e86\u76f8\u518c:\u5f53\u4f5c\u8fd9\u4e00\u8f6e\u5bfc\u51fa\u7684\u6587\u4ef6,\u804a\u5929\u91cc\u51fa\u73b0\u300c\u5df2\u5b58\u5165\u76f8\u518c\u300d\u7684\u5361\u7247\u3002 */
    fun addSaved(s: SavedImage) {
        addShared(SharedFile(s.savedAs.substringAfterLast('/'), s.bytes, s.savedAs, s.uri))
    }

    fun clearTakeoverStage() { _takeoverStage.value = Takeover.Stage.None }

    fun draftText(): String? = (_state.value as? TaskState.Running)?.preview?.takeIf(String::isNotBlank)

    fun hasStopMaterial(draft: String?): Boolean = synchronized(activityLog) { activityLog.isNotEmpty() } || !draft.isNullOrBlank()
}
