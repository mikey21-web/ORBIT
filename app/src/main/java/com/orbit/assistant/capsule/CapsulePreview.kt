package com.orbit.assistant.capsule

import android.graphics.Bitmap
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow

/** \u5361\u7247\u4e0a\u7684\u5c0f\u753b\u9762\u6bcf\u79d2\u6700\u591a\u51e0\u5f20\u3002 */
const val PREVIEW_FPS = 5

/**
 * \u5361\u7247\u5c0f\u753b\u9762\u8981\u63a8\u7684\u5e27:\u6bcf [intervalMs] \u81f3\u591a\u4e00\u5f20,\u4e2d\u95f4\u6765\u7684\u53ea\u7559\u6700\u65b0\u7684;\u548c\u4e0a\u4e00\u5f20\u63a8\u8fc7\u7684\u4e00\u6837([same])\u5c31\u4e0d\u63a8\u3002
 * \u53ea\u5728\u5361\u7247\u5c55\u5f00\u65f6\u6536,\u6536\u8d77\u65f6\u53d6\u6d88,\u4e0d\u6536\u5c31\u4e0d\u63a8\u3002
 */
fun <T : Any> Flow<T>.previewFrames(intervalMs: Long = 1_000L / PREVIEW_FPS, same: (T, T) -> Boolean = { a, b -> a === b }): Flow<T> = flow {
    var last: T? = null
    conflate().collect { f ->
        val prev = last
        if (prev != null && (prev === f || same(prev, f))) return@collect
        last = f
        emit(f)
        delay(intervalMs)
    }
}

/**
 * \u65b0\u7684\u4e00\u5e27\u548c\u4e0a\u4e00\u5f20\u4e00\u6837(\u540c\u4e00\u5f20\u56fe,\u6216\u5c3a\u5bf8\u76f8\u540c\u3001\u50cf\u7d20\u90fd\u76f8\u540c)\u5c31\u4e0d\u63a8:\u7f51\u9875\u753b\u9762\u6bcf\u6b21\u7ed9\u7684\u662f\u65b0\u62f7\u8d1d\u3002
 * \u865a\u62df\u5c4f\u90a3\u8fb9\u65e7\u5e27\u4f1a\u88ab\u56de\u6536,\u6240\u4ee5\u5148\u770b [Bitmap.isRecycled],\u522b\u62ff\u56de\u6536\u4e86\u7684\u56fe\u53bb\u6bd4\u50cf\u7d20\u3002
 */
fun sameFrame(a: Bitmap, b: Bitmap): Boolean =
    a === b || !a.isRecycled && !b.isRecycled && a.width == b.width && a.height == b.height && a.sameAs(b)
