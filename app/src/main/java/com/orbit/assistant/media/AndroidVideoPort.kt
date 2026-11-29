package com.orbit.assistant.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.webkit.MimeTypeMap
import com.orbit.assistant.cap.sandbox.SandboxDirs
import com.orbit.assistant.core.cap.video.SavedVideo
import com.orbit.assistant.core.cap.video.VideoError
import com.orbit.assistant.core.cap.video.VideoFrame
import com.orbit.assistant.core.cap.video.VideoInfo
import com.orbit.assistant.core.cap.video.VideoPort
import com.orbit.assistant.core.workspace.SandboxPaths
import com.orbit.assistant.core.workspace.GatedFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/**
 * \u89c6\u9891\u80fd\u529b\u7684\u624b\u673a\u5b9e\u73b0:\u8bfb\u5de5\u4f5c\u533a\u89c6\u9891\u7684\u5143\u6570\u636e/\u62bd\u5e27\u7528 MediaMetadataRetriever([VideoProbe]),\u5b58\u5f71\u7247\u5e93\u8d70 [VideoExporter]\u3002
 * \u4e3a\u4e86\u907f\u514d\u300c\u68c0\u67e5\u5b8c\u518d\u6309\u8def\u5f84\u7528\u300d\u88ab\u6c99\u7bb1\u91cc\u6362\u6389,\u89e3\u7801\u76f4\u63a5\u8bfb\u5de5\u4f5c\u533a\u95f8\u95e8\u6838\u5b9e\u8fc7\u7684\u90a3\u4e2a\u53e5\u67c4;\u4e0d\u590d\u5236\u5230\u7f13\u5b58,\u4e5f\u4e0d\u6574\u6bb5\u8bfb\u8fdb\u5185\u5b58\u3002
 */
class AndroidVideoPort(
    private val context: Context,
    private val conversationId: String,
) : VideoPort {
    private val dirs by lazy { SandboxDirs(context) }
    private val workspace: File by lazy { dirs.workspace(com.orbit.assistant.chat.WorkspaceResolver.resolveFor(context, conversationId)) }

    override suspend fun info(path: String): VideoInfo = probe(path) { g, r ->
        val m = VideoProbe.meta(r)
        VideoInfo(path, m.durationMs, m.width, m.height, mimeOf(path.substringAfterLast('.', "")), g.size, m.hasAudio)
    }

    override suspend fun frames(path: String, count: Int): List<VideoFrame> {
        val job = currentCoroutineContext()[Job]
        return probe(path) { _, r ->
            val duration = VideoProbe.meta(r).durationMs ?: 0L
            VideoProbe.sampleTimes(duration, count).mapNotNull { atMs ->
                job?.ensureActive()
                VideoProbe.frameJpeg(r, atMs, FRAME_SIDE)?.let { VideoFrame(atMs, it) }
            }
        }
    }

    /** \u804a\u5929\u5361\u7247\u7684\u5c01\u9762:\u5f00\u5934\u9644\u8fd1\u4e00\u5e27,\u957f\u8fb9 [maxSide] \u4ee5\u5185;\u8bfb\u4e0d\u51fa\u6765\u4e3a null\u3002 */
    suspend fun poster(path: String, maxSide: Int): Bitmap? =
        runCatching { probe(path) { _, r -> VideoProbe.frameBitmap(r, 0, maxSide) } }
            .getOrElse { if (it is CancellationException) throw it else null }

    override suspend fun saveToMovies(path: String, name: String?): SavedVideo {
        val rel = relative(path) ?: throw VideoError.Unsupported("the path must be under ${SandboxPaths.WORKSPACE}")
        return dirs.tree.shared {
            withContext(Dispatchers.IO) {
                dirs.gate.openRead(workspace, rel).use { g ->
                    if (g.size > MAX_BYTES) throw VideoError.TooLarge(g.size)
                    val mime = mimeOf(path.substringAfterLast('.', ""))
                    VideoExporter(context).save(g.input(), mime, name ?: path.substringAfterLast('/'))
                }
            }
        }
    }

    /** \u7ecf\u5de5\u4f5c\u533a\u95f8\u95e8\u6253\u5f00 [path],\u5728\u540c\u4e00\u4e2a\u53e5\u67c4\u4e0a\u89e3\u7801\u3002 */
    private suspend fun <T> probe(path: String, block: (GatedFile, MediaMetadataRetriever) -> T): T {
        val rel = relative(path) ?: throw VideoError.Unsupported("the path must be under ${SandboxPaths.WORKSPACE}")
        return dirs.tree.shared {
            withContext(Dispatchers.IO) {
                dirs.gate.openRead(workspace, rel).use { g ->
                    try {
                        VideoProbe.open(g) { r -> block(g, r) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: VideoError) {
                        throw e
                    } catch (e: Exception) {
                        throw VideoError.BadVideo(e.message ?: "cannot decode this video")
                    }
                }
            }
        }
    }

    private fun relative(path: String): String? {
        val prefix = SandboxPaths.WORKSPACE + "/"
        val p = path.trim()
        if (!p.startsWith(prefix)) return null
        val rel = p.removePrefix(prefix)
        if (rel.isEmpty() || rel.split('/').any { it.isEmpty() || it == "." || it == ".." }) return null
        return rel
    }

    private fun mimeOf(ext: String): String = when (ext.lowercase()) {
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        "3gp" -> "video/3gpp"
        "m4v" -> "video/x-m4v"
        else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.lowercase())?.takeIf { it.startsWith("video/") } ?: "video/mp4"
    }

    companion object {
        /** \u5b58\u3001\u5206\u4eab\u4e00\u6bb5\u5de5\u4f5c\u533a\u89c6\u9891\u7684\u4e0a\u9650\u3002 */
        const val MAX_BYTES = 1024L * 1024 * 1024
        /** \u7ed9\u6a21\u578b\u770b\u7684\u5e27\u957f\u8fb9\u3002 */
        private const val FRAME_SIDE = 1280
    }
}
