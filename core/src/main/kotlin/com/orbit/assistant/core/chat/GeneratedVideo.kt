package com.orbit.assistant.core.chat

/**
 * \u4e00\u8f6e\u5bf9\u8bdd\u91cc Orbit \u751f\u6210\u5e76\u7559\u5728\u5de5\u4f5c\u533a\u7684\u4e00\u6bb5\u89c6\u9891\u3002\u8def\u5f84\u662f\u6c99\u7bb1\u8def\u5f84 `/workspace/out/video/…`\uff1b
 * [durationMs]/[width]/[height] \u4ece\u6210\u54c1\u91cc\u8bfb\uff0c\u8bfb\u4e0d\u51fa\u6765\u65f6\u4e3a null / 0\uff1b[prompt] \u662f\u5f53\u65f6\u7684\u63cf\u8ff0\uff08\u53ea\u7ed9\u754c\u9762\u770b\uff09\uff1b
 * [atMs] \u662f\u751f\u6210\u65f6\u523b\u3002\u53ea\u8bb0\u8def\u5f84\uff0c\u4e0d\u628a\u89c6\u9891\u5b57\u8282\u5b58\u8fdb\u5bf9\u8bdd\u6587\u4ef6\u3002
 */
data class GeneratedVideo(
    val path: String,
    val durationMs: Long? = null,
    val width: Int = 0,
    val height: Int = 0,
    val prompt: String? = null,
    val atMs: Long? = null,
)