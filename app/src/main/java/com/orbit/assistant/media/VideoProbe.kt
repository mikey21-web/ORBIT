package com.orbit.assistant.media

import android.graphics.Bitmap
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import com.orbit.assistant.core.workspace.GatedFile
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.math.max

/**
 * \u7528 MediaMetadataRetriever \u8bfb\u89c6\u9891\u7684\u5143\u6570\u636e\u548c\u5e27\u3002\u6570\u636e\u76f4\u63a5\u4ece\u5de5\u4f5c\u533a\u95f8\u95e8\u6838\u5b9e\u8fc7\u7684\u53e5\u67c4\u6309\u9700\u8bfb([GatedSource]),
 * \u4e0d\u5148\u628a\u6574\u6bb5\u89c6\u9891\u590d\u5236\u5230\u7f13\u5b58,\u4e5f\u4e0d\u8bfb\u8fdb\u5185\u5b58;\u8c03\u7528\u65b9\u5728\u95f8\u95e8\u7684 shared \u533a\u91cc\u7528\u5b8c\u518d\u5173\u53e5\u67c4\u3002
 */
internal object VideoProbe {
    class Meta(val durationMs: Long?, val width: Int, val height: Int, val hasAudio: Boolean)

    /** \u5728 [g] \u4e0a\u5f00\u4e00\u4e2a retriever,\u7528\u5b8c\u91ca\u653e;\u89e3\u4e0d\u5f00\u65f6\u629b\u51fa retriever \u7684\u5f02\u5e38\u3002 */
    fun <T> open(g: GatedFile, block: (MediaMetadataRetriever) -> T): T {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(GatedSource(g))
            return block(retriever)
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** \u65f6\u957f\u3001\u663e\u793a\u65b9\u5411\u4e0a\u7684\u5bbd\u9ad8(\u5df2\u6309\u65cb\u8f6c\u89d2\u4ea4\u6362)\u3001\u6709\u6ca1\u6709\u97f3\u8f68\u3002 */
    fun meta(r: MediaMetadataRetriever): Meta {
        val duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        val width = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        val height = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        val rotation = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        val (w, h) = if (rotation == 90 || rotation == 270) height to width else width to height
        val hasAudio = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
        return Meta(duration, w, h, hasAudio)
    }

    /** [atMs] \u9644\u8fd1\u7684\u5173\u952e\u5e27,\u957f\u8fb9\u7f29\u5230 [maxSide] \u4ee5\u5185\u7684 JPEG;\u53d6\u4e0d\u5230\u4e3a null\u3002 */
    fun frameJpeg(r: MediaMetadataRetriever, atMs: Long, maxSide: Int): ByteArray? {
        val bitmap = r.getFrameAtTime(atMs.coerceAtLeast(0) * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
        return try { jpeg(bitmap, maxSide) } finally { bitmap.recycle() }
    }

    /** [atMs] \u9644\u8fd1\u7684\u5173\u952e\u5e27,\u957f\u8fb9\u7f29\u5230 [maxSide] \u4ee5\u5185;\u53d6\u4e0d\u5230\u4e3a null\u3002\u8c03\u7528\u65b9\u8d1f\u8d23 recycle\u3002 */
    fun frameBitmap(r: MediaMetadataRetriever, atMs: Long, maxSide: Int): Bitmap? {
        val bitmap = r.getFrameAtTime(atMs.coerceAtLeast(0) * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
        val scaled = scaled(bitmap, maxSide)
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }

    /** \u5728 0..[durationMs] \u4e0a\u5747\u5300\u53d6 [count] \u4e2a\u65f6\u95f4\u70b9;\u4e00\u5e27\u65f6\u53d6\u4e2d\u95f4\u3002 */
    fun sampleTimes(durationMs: Long, count: Int): List<Long> =
        if (count <= 1) listOf(durationMs.coerceAtLeast(0) / 2)
        else List(count) { i -> durationMs.coerceAtLeast(0) * i / (count - 1) }

    private fun jpeg(bitmap: Bitmap, maxSide: Int): ByteArray {
        val scaled = scaled(bitmap, maxSide)
        try {
            return ByteArrayOutputStream().use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 80, out)
                out.toByteArray()
            }
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    private fun scaled(bitmap: Bitmap, maxSide: Int): Bitmap {
        val side = max(bitmap.width, bitmap.height)
        if (side <= maxSide) return bitmap
        val f = maxSide.toDouble() / side
        return Bitmap.createScaledBitmap(bitmap, max(1, (bitmap.width * f).toInt()), max(1, (bitmap.height * f).toInt()), true)
    }

    /** \u6309\u4f4d\u7f6e\u4ece\u95f8\u95e8\u53e5\u67c4\u8bfb;\u5173\u6389 retriever \u4e0d\u5173\u53e5\u67c4(\u53e5\u67c4\u7531\u8c03\u7528\u65b9\u7684 use \u5173)\u3002 */
    private class GatedSource(private val g: GatedFile) : MediaDataSource() {
        override fun getSize(): Long = g.size

        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (size == 0) return 0
            if (position >= g.size) return -1
            val n = g.channel().read(ByteBuffer.wrap(buffer, offset, size), position)
            return if (n <= 0) -1 else n
        }

        override fun close() = Unit
    }
}
