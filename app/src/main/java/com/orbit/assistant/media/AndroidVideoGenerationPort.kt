package com.orbit.assistant.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.webkit.MimeTypeMap
import com.orbit.assistant.cap.sandbox.Attachments
import com.orbit.assistant.cap.sandbox.SandboxDirs
import com.orbit.assistant.core.cap.video.VideoTake
import com.orbit.assistant.core.cap.video.VideoError
import com.orbit.assistant.core.cap.video.VideoGenerationPort
import com.orbit.assistant.core.cap.video.VideoGenerationRequest
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.VideoCapabilities
import com.orbit.assistant.core.model.VideoJobStage
import com.orbit.assistant.core.model.VideoModel
import com.orbit.assistant.core.model.VideoModelError
import com.orbit.assistant.core.model.VideoRequest
import com.orbit.assistant.core.workspace.SandboxPaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/**
 * \u89c6\u9891\u751f\u6210\u80fd\u529b\u7684\u624b\u673a\u5b9e\u73b0:\u8c03 VideoModel \u7684\u5f02\u6b65\u4efb\u52a1,\u7ed3\u679c\u8fb9\u4e0b\u8f7d\u8fb9\u5199\u8fdb\u7f13\u5b58,\u518d\u7ecf\u5de5\u4f5c\u533a\u95f8\u95e8\u5199\u8fdb out/video;
 * \u7528 MediaMetadataRetriever \u8bfb\u5c3a\u5bf8/\u65f6\u957f\u5e76\u62bd\u4e00\u5e27\u5f53\u5c01\u9762\u3002\u6240\u6709\u5bf9\u7f51\u7edc/\u78c1\u76d8\u7684\u64cd\u4f5c\u90fd\u5728 IO \u7ebf\u7a0b,\u53d6\u6d88\u65f6\u505c\u4e0b\u8f7d\u5e76\u5220\u6389\u7f13\u5b58\u4e0e\u534a\u622a\u6587\u4ef6\u3002
 */
class AndroidVideoGenerationPort(
    private val context: Context,
    private val conversationId: String,
    private val model: VideoModel,
    private val http: OkHttpClient,
    private val onProgress: suspend (VideoJobStage) -> Unit = {},
    private val onGenerated: (com.orbit.assistant.core.chat.GeneratedVideo) -> Unit = {},
) : VideoGenerationPort {
    override val modelName: String get() = model.name
    override val capabilities: VideoCapabilities get() = model.capabilities
    private val dirs by lazy { SandboxDirs(context) }
    private val workspace: File by lazy { dirs.workspace(com.orbit.assistant.chat.WorkspaceResolver.resolveFor(context, conversationId)) }

    override suspend fun generate(request: VideoGenerationRequest, onStage: suspend (VideoJobStage) -> Unit): VideoTake {
        val first = request.firstFramePath?.let { firstFrame(it) }
        val output = model.generate(
            VideoRequest(request.prompt, request.durationSec, request.aspect, request.resolution, first?.first, first?.second),
        ) { stage ->
            onStage(stage)
            onProgress(stage)
        }
        val cache = withContext(Dispatchers.IO) {
            File(context.cacheDir, CACHE_DIR).apply { mkdirs() }.let { File(it, "gen-${System.nanoTime()}.mp4") }
        }
        try {
            val bytes = output.bytes
            if (bytes != null) withContext(Dispatchers.IO) { cache.writeBytes(bytes) }
            else download(output.url ?: throw VideoModelError.BadResponse("no video bytes or url"), cache)
            val info = withContext(Dispatchers.IO) { probe(cache) }
            val path = store(cache, baseName(request.prompt))
            onGenerated(
                com.orbit.assistant.core.chat.GeneratedVideo(
                    path, info.durationMs, info.width, info.height, request.prompt, System.currentTimeMillis(),
                ),
            )
            return VideoTake(path, info.durationMs, info.width, info.height, info.poster)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { cache.delete() }
        }
    }

    /**
     * \u9996\u5e27\u56fe:\u7ecf\u95f8\u95e8\u8bfb\u51fa\u6765\u3002\u5c0f\u56fe\u539f\u6837\u53d1;\u5927\u56fe(\u6216\u5b57\u8282\u6570\u8d85\u8fc7 [FIRST_FRAME_RAW_MAX])\u7f29\u6210\u957f\u8fb9 [FIRST_FRAME_SIDE] \u7684 JPEG,
     * \u514d\u5f97\u8bf7\u6c42\u4f53\u91cc\u585e\u51e0\u5341 MB \u7684 base64\u3002
     */
    private suspend fun firstFrame(path: String): Pair<ByteArray, String> {
        val rel = relative(path) ?: throw VideoError.Unsupported("first frame must be under ${SandboxPaths.WORKSPACE}")
        val bytes = dirs.tree.shared {
            withContext(Dispatchers.IO) {
                dirs.gate.openRead(workspace, rel).use { g ->
                    if (g.size > FIRST_FRAME_READ_MAX) throw VideoError.TooLarge(g.size)
                    g.read(0, g.size.toInt())
                }
            }
        }
        return withContext(Dispatchers.IO) {
            val (w, h) = runCatching { BitmapImageOps.size(bytes) }.getOrElse { throw VideoError.Unsupported("first frame is not an image Orbit can read") }
            if (w <= 0 || h <= 0) throw VideoError.Unsupported("first frame is not an image Orbit can read")
            if (bytes.size <= FIRST_FRAME_RAW_MAX && maxOf(w, h) <= FIRST_FRAME_SIDE) bytes to imageMime(path)
            else BitmapImageOps.toJpeg(bytes, FIRST_FRAME_SIDE, 90) to "image/jpeg"
        }
    }

    /**
     * \u8fb9\u4e0b\u8fb9\u5199;\u8d85\u8fc7 [MAX_BYTES] \u5c31\u505c\u3002\u4e0b\u8f7d\u5730\u5740\u662f\u670d\u52a1\u5546\u7ed9\u7684\u4e34\u65f6\u7b7e\u540d\u94fe\u63a5:\u4e0d\u5e26\u670d\u52a1\u5546\u7684 Key \u548c\u8bf7\u6c42\u5934,\u4e5f\u4e0d\u5199\u8fdb\u65e5\u5fd7\u6216\u62a5\u9519\u3002
     * \u534f\u7a0b\u4e00\u53d6\u6d88\u5c31\u53d6\u6d88\u8fd9\u6b21\u8bf7\u6c42(\u963b\u585e\u4e2d\u7684\u8bfb\u968f\u4e4b\u629b\u51fa),\u4e0d\u7b49\u8bfb\u5b8c\u3002
     */
    private suspend fun download(url: String, target: File) = coroutineScope {
        val call = http.newCall(Request.Builder().url(url).get().build())
        val cancelOnStop = launch { try { awaitCancellation() } finally { call.cancel() } }
        try {
            withContext(Dispatchers.IO) {
                try {
                    call.execute().use { resp ->
                        if (!resp.isSuccessful) throw ModelError.Server(resp.code, "video download failed")
                        val body = resp.body ?: throw VideoModelError.BadResponse("empty download")
                        if (body.contentLength() > MAX_BYTES) throw VideoError.TooLarge(body.contentLength())
                        body.byteStream().use { input ->
                            target.outputStream().use { out ->
                                val buf = ByteArray(64 * 1024)
                                var total = 0L
                                while (true) {
                                    ensureActive()
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    total += n
                                    if (total > MAX_BYTES) throw VideoError.TooLarge(total)
                                    out.write(buf, 0, n)
                                }
                            }
                        }
                    }
                } catch (e: IOException) {
                    ensureActive()
                    throw ModelError.Network(e)
                }
            }
        } finally {
            cancelOnStop.cancel()
        }
    }

    /** \u5199\u8fdb out/video;\u5199\u5230\u4e00\u534a\u5931\u8d25\u6216\u88ab\u53d6\u6d88\u65f6\u5220\u6389\u8fd9\u4e2a\u534a\u622a\u6587\u4ef6\u3002 */
    private suspend fun store(cache: File, name: String): String = dirs.tree.shared {
        withContext(Dispatchers.IO) {
            val (actual, g) = dirs.gate.createNumbered(workspace, "out/video", name)
            g.use {
                try {
                    cache.inputStream().use { input ->
                        g.output().use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                ensureActive()
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                            }
                        }
                    }
                } catch (e: Throwable) {
                    runCatching { g.delete() }
                    throw e
                }
                "${SandboxPaths.WORKSPACE}/out/video/$actual"
            }
        }
    }

    private class Probe(val durationMs: Long?, val width: Int, val height: Int, val poster: ByteArray?)
    private fun probe(file: File): Probe {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val m = VideoProbe.meta(retriever)
            return Probe(m.durationMs, m.width, m.height, VideoProbe.frameJpeg(retriever, 0, POSTER_SIDE))
        } catch (e: Exception) {
            return Probe(null, 0, 0, null)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun baseName(prompt: String): String {
        val safe = Attachments.safeName(prompt.lineSequence().firstOrNull().orEmpty().take(24)).ifBlank { "video" }
        return if (safe.substringAfterLast('.', "").isEmpty()) "$safe.mp4" else safe
    }

    private fun imageMime(path: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(path.substringAfterLast('.', "").lowercase())
            ?.takeIf { it.startsWith("image/") } ?: "image/jpeg"

    private fun relative(path: String): String? {
        val prefix = SandboxPaths.WORKSPACE + "/"
        val p = path.trim()
        if (!p.startsWith(prefix)) return null
        val rel = p.removePrefix(prefix)
        if (rel.isEmpty() || rel.split('/').any { it.isEmpty() || it == "." || it == ".." }) return null
        return rel
    }

    companion object {
        /** \u751f\u6210\u7ed3\u679c\u7684\u4e0b\u8f7d\u7f13\u5b58\u76ee\u5f55(\u5728 cacheDir \u4e0b);\u542f\u52a8\u65f6\u6e05\u6389\u4e0a\u6b21\u8fdb\u7a0b\u7559\u4e0b\u7684\u3002 */
        const val CACHE_DIR = "video-gen"
        private const val MAX_BYTES = 1024L * 1024 * 1024
        private const val FIRST_FRAME_READ_MAX = 20L * 1024 * 1024
        private const val FIRST_FRAME_RAW_MAX = 4 * 1024 * 1024
        private const val FIRST_FRAME_SIDE = 2048
        private const val POSTER_SIDE = 640
    }
}
