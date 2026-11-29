package com.orbit.assistant.settings

import com.orbit.assistant.core.model.VideoBackend
import com.orbit.assistant.core.model.VideoBackends
import com.orbit.assistant.core.model.VideoCapabilities

/** \u4e00\u5bb6\u80fd\u751f\u6210\u89c6\u9891\u7684\u670d\u52a1\u5546,\u548c\u5b83\u8bf4\u7684\u89c6\u9891\u534f\u8bae\u3002 */
data class VideoProvider(val provider: Provider, val backend: VideoBackend)

/**
 * \u5b58\u7740\u7684\u89c6\u9891\u9009\u62e9\u548c\u73b0\u5728\u7684\u670d\u52a1\u5546\u5bf9\u4e0d\u5bf9\u5f97\u4e0a\u3002
 * \u5bf9\u4e0d\u4e0a([Stale])\u65f6\u4e0d\u6e05\u6389\u9009\u62e9(\u7528\u6237\u628a\u5730\u5740\u6539\u56de\u6765\u5c31\u80fd\u63a5\u7740\u7528),\u4f46\u4efb\u52a1\u91cc\u4e0d\u5efa\u751f\u6210\u7aef\u53e3\u3001\u8bbe\u7f6e\u9875\u8bf4\u660e\u539f\u56e0,\u7edd\u4e0d\u628a\u8bf7\u6c42\u53d1\u7ed9\u4e0d\u8bf4\u8fd9\u79cd\u534f\u8bae\u7684\u5730\u5740\u3002
 */
sealed interface VideoSelection {
    /** \u8fd8\u6ca1\u9009\u670d\u52a1\u5546\u3002 */
    data object None : VideoSelection

    /** \u9009\u4e86\u80fd\u7528\u7684\u670d\u52a1\u5546,\u4f46\u8fd8\u6ca1\u586b\u6a21\u578b\u3002 */
    data class NoModel(val target: VideoProvider) : VideoSelection

    data class Ready(val target: VideoProvider, val model: String, val capabilities: VideoCapabilities) : VideoSelection

    data class Stale(val reason: Reason) : VideoSelection

    enum class Reason {
        /** \u9009\u7684\u670d\u52a1\u5546\u5220\u6389\u4e86\u3002 */
        ProviderRemoved,

        /** \u670d\u52a1\u5546\u8fd8\u5728,\u4f46\u5730\u5740\u6539\u4e86,\u5df2\u7ecf\u4e0d\u8bf4\u5f53\u521d\u9009\u7684\u90a3\u79cd\u89c6\u9891\u534f\u8bae(\u6216\u8fd9\u4e2a\u7248\u672c\u4e0d\u8ba4\u90a3\u79cd\u534f\u8bae)\u3002 */
        NoLongerCompatible,
    }
}

/** \u6309 [VideoBackends] \u7684\u58f0\u660e\u7b5b\u670d\u52a1\u5546\u3001\u6838\u5bf9\u5b58\u7740\u7684\u9009\u62e9;\u7eaf\u51fd\u6570,\u4e0d\u78b0\u5b58\u50a8\u3002 */
object VideoProviders {
    fun compatible(providers: List<Provider>): List<VideoProvider> =
        providers.mapNotNull { p -> VideoBackends.forBaseUrl(p.baseUrl)?.let { VideoProvider(p, it) } }

    /** \u80fd\u751f\u6210\u89c6\u9891\u7684\u670d\u52a1\u5546\u6a21\u677f\u7684\u540d\u5b57(\u6dfb\u52a0\u670d\u52a1\u5546\u65f6\u9009\u5b83\u4eec):\u8bbe\u7f6e\u9875\u5728\u4e00\u5bb6\u90fd\u6ca1\u6709\u65f6\u63d0\u793a\u7528\u6237\u3002 */
    fun presetLabels(): List<String> =
        ProviderPresets.all.filter { VideoBackends.forBaseUrl(it.baseUrl) != null }.map { it.label }.distinct()

    fun resolve(choice: VideoChoice?, providers: List<Provider>): VideoSelection {
        choice ?: return VideoSelection.None
        val provider = providers.firstOrNull { it.id == choice.providerId }
            ?: return VideoSelection.Stale(VideoSelection.Reason.ProviderRemoved)
        val backend = VideoBackends.of(choice.backendId)?.takeIf { it.serves(provider.baseUrl) }
            ?: return VideoSelection.Stale(VideoSelection.Reason.NoLongerCompatible)
        val target = VideoProvider(provider, backend)
        val model = choice.model.trim()
        if (model.isEmpty()) return VideoSelection.NoModel(target)
        return VideoSelection.Ready(target, model, backend.capabilities(model))
    }
}
