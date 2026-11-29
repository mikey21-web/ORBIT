package com.orbit.assistant.cap.web

/**
 * \u9875\u9762\u5206\u6bb5\u4ea4\u56de\u7684 blob \u5185\u5bb9(base64)\u3002\u9875\u9762\u62a5\u7684\u957f\u5ea6\u3001\u6bcf\u6bb5\u957f\u5ea6\u3001\u7d2f\u8ba1\u957f\u5ea6\u90fd\u4e0d\u4fe1:
 * \u62a5\u7684\u957f\u5ea6\u8d85\u8fc7 [maxBytes] \u6362\u7b97\u6210 base64 \u7684\u4e0a\u9650(\u6bcf 3 \u5b57\u8282 4 \u4e2a\u5b57,\u53e6\u52a0\u586b\u5145\u4f59\u91cf)\u5c31\u5728\u5206\u914d\u4e4b\u524d\u62d2\u6389;
 * \u4e0d\u6309\u62a5\u7684\u957f\u5ea6\u9884\u5148\u5206\u914d;\u6bcf\u6bb5\u81f3\u591a [chunk] \u4e2a\u5b57,\u7d2f\u8ba1\u4e0d\u8d85\u8fc7\u62a5\u7684\u957f\u5ea6\u3002
 */
internal class BlobChunks(private val declared: Int, private val maxBytes: Long, private val chunk: Int = CHUNK) {
    sealed interface Outcome {
        class Ok(val bytes: ByteArray) : Outcome
        class Failed(val error: String) : Outcome
    }

    private val sb = StringBuilder()

    /** \u62a5\u7684\u957f\u5ea6\u80fd\u4e0d\u80fd\u6536;\u4e0d\u80fd\u65f6\u7ed9\u539f\u56e0\u3002 */
    fun refusal(): String? = when {
        declared < 0 -> UNREADABLE
        declared > maxBase64(maxBytes) -> WebDownloads.TOO_LARGE
        else -> null
    }

    val received: Int get() = sb.length
    val complete: Boolean get() = sb.length >= declared

    /** \u6536\u4e0b\u4e00\u6bb5;\u8d85\u957f\u3001\u8d85\u51fa\u62a5\u7684\u957f\u5ea6\u65f6\u4e3a\u5931\u8d25\u539f\u56e0\u3002 */
    fun add(part: String): String? {
        if (part.length > chunk) return UNREADABLE
        if (sb.length.toLong() + part.length > declared) return UNREADABLE
        sb.append(part)
        return null
    }

    fun finish(): Outcome {
        val bytes = runCatching { java.util.Base64.getDecoder().decode(sb.toString()) }.getOrNull() ?: return Outcome.Failed(UNREADABLE)
        if (bytes.size > maxBytes) return Outcome.Failed(WebDownloads.TOO_LARGE)
        return Outcome.Ok(bytes)
    }

    companion object {
        /** \u4e0e page.js \u7684 BLOB_CHUNK \u4e00\u81f4\u3002 */
        const val CHUNK = 1 shl 20
        const val UNREADABLE = "unreadable"

        fun maxBase64(maxBytes: Long): Long = maxBytes * 4 / 3 + 8
    }
}
