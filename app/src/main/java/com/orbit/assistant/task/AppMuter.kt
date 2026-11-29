package com.orbit.assistant.task

import com.orbit.assistant.cap.phone.shell.AppAudioKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * \u4efb\u52a1\u671f\u95f4\u8ba9 Orbit \u5c4f\u4e0a\u7684 App \u4e0d\u51fa\u58f0\u3002PLAY_AUDIO \u6309\u300c\u5305 + \u7528\u6237\u300d\u8bbe([AppAudioKey]),\u672c\u6765\u90a3\u4efd\u548c\u53e6\u4e00\u4efd(\u5206\u8eab\u3001\u5de5\u4f5c\u8d44\u6599)\u5206\u5f00\u9759\u3002
 *
 * - [beforeOpen]:Orbit \u8981\u542f\u52a8\u67d0\u4e2a App \u65f6,\u53d1\u51fa\u542f\u52a8\u4e4b\u524d\u5148\u9759\u4e0a,\u5f00\u5934\u51e0\u79d2\u5c31\u6ca1\u58f0;\u8fd9\u4e00\u6b65\u5931\u8d25\u5148\u4e0d\u62a5,\u7b49\u5b83\u771f\u5f00\u51fa\u6765\u518d\u8bd5\u3002
 * - [opened]:Orbit \u5c4f\u4e0a\u5192\u51fa\u4e00\u4e2a App(\u542f\u52a8\u7684\u76ee\u6807,\u6216\u4ece\u522b\u7684 App \u91cc\u70b9\u5f00\u3001\u53e6\u4e00\u4efd\u9876\u4e0a\u6765\u7684):\u6ca1\u9759\u8fc7\u5c31\u9759,\u9759\u4e0d\u4e86\u8bb0\u6210\u300c\u53ef\u80fd\u51fa\u58f0\u300d\u3002
 * - [notOpened]:\u542f\u52a8\u88ab\u62d2(\u6ca1\u88c5\u3001\u7528\u6237\u6b63\u7528\u7740…),\u63d0\u524d\u9759\u4e0a\u53c8\u6ca1\u5f00\u51fa\u6765\u7684\u90a3\u4e2a\u9a6c\u4e0a\u8fd8\u539f,\u4e0d\u8ba9\u5b83\u5728\u4efb\u52a1\u671f\u95f4\u767d\u767d\u6ca1\u58f0\u3002
 * - [release]:\u7528\u6237\u63a5\u7ba1\u65f6\u628a\u8fd9\u4e2a App \u7684\u58f0\u97f3\u8fd8\u56de\u53bb;\u4e4b\u540e\u518d [opened] \u53c8\u4f1a\u9759\u4e0a\u3002
 * - [unmute]:\u7528\u6237\u660e\u786e\u6062\u590d\u58f0\u97f3;\u8fd9\u6b21\u4efb\u52a1\u91cc\u4e4b\u540e\u4e0d\u518d\u81ea\u52a8\u9759\u5b83,\u5373\u4f7f\u63a5\u7ba1\u4ea4\u56de\u4e5f\u4fdd\u6301\u6709\u58f0\u3002
 * - [muteAgain]:\u7528\u6237\u660e\u786e\u518d\u9759\u4e0a([unmute] \u7684\u53cd\u5411);\u4e0d\u8d70\u81ea\u52a8\u9759\u97f3\u7684\u5224\u5b9a,\u9759\u4e0a\u540e\u56de\u5230\u81ea\u52a8\u7ba1\u7406\u3002
 *
 * \u4e0d\u78b0\u7684:Orbit \u81ea\u5df1;\u6ca1\u6709\u684c\u9762\u5165\u53e3\u7684\u7cfb\u7edf\u5305(\u7cfb\u7edf\u754c\u9762\u3001\u9009\u62e9\u6846\u3001\u6743\u9650\u6846\u8fd9\u4e00\u7c7b,\u9759\u4e86\u4f1a\u8fde\u5e26\u7cfb\u7edf\u7684\u58f0\u97f3);
 * \u7528\u6237\u6b64\u523b\u5728\u4e3b\u5c4f\u4e0a\u770b\u5f97\u89c1\u7684(\u9759\u97f3\u6309\u5305\u4f5c\u7528,\u9759\u4e86\u7528\u6237\u624b\u4e0a\u7684\u4e5f\u6ca1\u58f0)\u3002\u8bbe\u7f6e\u91cc\u5173\u6389\u9759\u97f3\u65f6\u4e00\u4e2a\u4e5f\u4e0d\u9759\u3002
 * \u6536\u5c3e\u65f6\u7531 [AudioMute.restoreAll] \u4e00\u8d77\u8fd8\u539f,\u5305\u62ec\u4efb\u52a1\u4e2d\u9014\u9759\u4e0a\u7684\u3002
 */
class AppMuter(
    private val audio: AudioMute,
    /** \u8bbe\u7f6e › \u4efb\u52a1\u8fd0\u884c\u7684\u300c\u6253\u5f00\u7684 App \u9759\u97f3\u300d;\u6bcf\u6b21\u73b0\u8bfb,\u4efb\u52a1\u4e2d\u9014\u5173\u6389\u4e5f\u7b97\u6570\u3002 */
    private val enabled: () -> Boolean,
    /** \u8fd9\u4e2a\u5305\u80fd\u4e0d\u80fd\u9759(\u89c1\u7c7b\u8bf4\u660e\u7684\u300c\u4e0d\u78b0\u7684\u300d\u524d\u4e24\u6761)\u3002 */
    private val mutable: (packageName: String) -> Boolean,
    /** \u8fd9\u4e2a\u5305([user] \u90a3\u4efd,null \u4e3a\u672c\u6765\u90a3\u4efd)\u6b64\u523b\u5728\u4e3b\u5c4f\u4e0a\u770b\u5f97\u89c1\u3002 */
    private val onMainScreen: (packageName: String, user: Int?) -> Boolean,
    /** \u5e94\u8be5\u9759\u5374\u6ca1\u9759\u6210:\u4efb\u52a1\u8fdb\u5ea6\u4e0a\u63d0\u793a\u300c\u8be5 App \u53ef\u80fd\u4f1a\u51fa\u58f0\u300d\u3002 */
    private val failed: (packageName: String) -> Unit,
) {
    /** \u8fd9\u6b21\u4efb\u52a1\u91cc\u5df2\u9759\u4e0a(\u8fd8\u6ca1\u8fd8\u539f)\u7684\u952e\u3002 */
    private val muted = HashSet<String>()

    /** \u542f\u52a8\u524d\u9759\u4e0a\u3001\u8fd8\u6ca1\u89c1\u5b83\u5f00\u51fa\u6765\u7684\u952e:\u542f\u52a8\u88ab\u62d2\u65f6\u636e\u6b64\u8fd8\u539f\u3002 */
    private val early = HashSet<String>()

    /** \u7528\u6237\u660e\u786e\u6062\u590d\u8fc7\u58f0\u97f3\u7684\u952e;\u8fd9\u6b21\u4efb\u52a1\u91cc\u4e0d\u518d\u81ea\u52a8\u9759\u5b83\u3002 */
    private val unmuted = HashSet<String>()

    /** \u7528\u6237\u660e\u786e\u6062\u590d\u8fc7\u58f0\u97f3\u3001\u8fd8\u6ca1\u518d\u9759\u4e0a\u7684\u952e;\u5c0f\u7a97\u7684\u58f0\u97f3\u6309\u94ae\u636e\u6b64\u663e\u793a\u65b9\u5411,\u53ea\u53cd\u6620\u771f\u5b9e\u97f3\u9891\u8bb0\u5f55\u3002 */
    private val _userUnmuted = MutableStateFlow<Set<String>>(emptySet())
    val userUnmuted: StateFlow<Set<String>> = _userUnmuted.asStateFlow()

    @Synchronized
    fun beforeOpen(packageName: String, user: Int?) {
        val key = AppAudioKey.of(packageName, user)
        if (key in muted || key in unmuted || !wanted(packageName) || onMainScreen(packageName, user)) return
        if (audio.mute(key)) {
            muted += key
            early += key
        }
    }

    @Synchronized
    fun opened(packageName: String, user: Int?) {
        val key = AppAudioKey.of(packageName, user)
        early -= key
        if (key in muted || key in unmuted || !wanted(packageName)) return
        // \u7528\u6237\u5728\u4e3b\u5c4f\u4e0a\u6b63\u7528\u7740\u5b83:\u4e0d\u9759,\u7167\u5b9e\u8bf4\u5b83\u53ef\u80fd\u51fa\u58f0
        if (onMainScreen(packageName, user) || !audio.mute(key)) {
            failed(packageName)
            return
        }
        muted += key
    }

    @Synchronized
    fun notOpened(packageName: String, user: Int?) {
        val key = AppAudioKey.of(packageName, user)
        if (!early.remove(key)) return
        if (audio.restore(key)) muted -= key
    }

    /** \u8fd8\u539f\u4e00\u4e2a App \u7684\u58f0\u97f3(\u7528\u6237\u63a5\u7ba1);\u8fd8\u539f\u4e0d\u4e86\u8fd4\u56de false,\u7559\u5728\u8bb0\u5f55\u91cc\u6536\u5c3e\u65f6\u518d\u8bd5\u3002 */
    @Synchronized
    fun release(packageName: String, user: Int?): Boolean {
        val key = AppAudioKey.of(packageName, user)
        early -= key
        if (!audio.restore(key)) return false
        muted -= key
        return true
    }

    /**
     * \u7528\u6237\u660e\u786e\u6062\u590d\u58f0\u97f3\u3002\u6210\u529f\u540e\u672c\u6b21\u4efb\u52a1\u4e0d\u518d\u81ea\u52a8\u9759\u5b83;\u5931\u8d25\u65f6\u4fdd\u7559\u9759\u97f3\u4e0e\u6301\u4e45\u5316\u8bb0\u5f55,
     * \u91cd\u590d\u70b9\u51fb\u53ef\u4ee5\u91cd\u8bd5,\u4efb\u52a1\u6536\u5c3e\u7684 restoreAll \u4e5f\u4ecd\u80fd\u6062\u590d\u3002
     */
    @Synchronized
    fun unmute(packageName: String, user: Int?): Boolean {
        val key = AppAudioKey.of(packageName, user)
        if (!audio.restore(key)) return false
        early -= key
        muted -= key
        unmuted += key
        _userUnmuted.value = unmuted.toSet()
        return true
    }

    /**
     * \u7528\u6237\u660e\u786e\u518d\u9759\u4e0a(\u5c0f\u7a97\u7684\u53cd\u5411\u64cd\u4f5c)\u3002\u4e0d\u8d70\u81ea\u52a8\u9759\u97f3\u7684\u5224\u5b9a:\u663e\u5f0f\u610f\u56fe\u4f18\u5148,\u4e3b\u5c4f\u4e0a\u770b\u5f97\u89c1\u7684\u4e5f\u9759\u3002
     * \u6210\u529f\u540e\u56de\u5230\u81ea\u52a8\u7ba1\u7406,\u4e0e\u9759\u97f3\u53f0\u8d26\u4e00\u81f4\u3001\u6536\u5c3e\u7167\u5e38\u8fd8\u539f;\u5931\u8d25\u4fdd\u7559\u6062\u590d\u72b6\u6001\u53ef\u91cd\u8bd5\u3002
     */
    @Synchronized
    fun muteAgain(packageName: String, user: Int?): Boolean {
        val key = AppAudioKey.of(packageName, user)
        if (!audio.mute(key)) return false
        early -= key
        unmuted -= key
        muted += key
        _userUnmuted.value = unmuted.toSet()
        return true
    }

    private fun wanted(packageName: String) = enabled() && mutable(packageName)
}
