package com.orbit.assistant.cap.phone.display

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * \u7528\u5230\u65f6\u624d\u5efa\u7684\u865a\u62df\u5c4f:\u4efb\u52a1\u7b2c\u4e00\u6b21\u6253\u5f00 App\u3001\u6216\u7b2c\u4e00\u6b21\u7528\u7cfb\u7edf\u547d\u4ee4\u3001\u4e8b\u4ef6\u5de5\u5177\u65f6\u7531 [get] \u5efa\u597d,\u4e4b\u540e\u4e00\u76f4\u662f\u540c\u4e00\u5757;\u7eaf\u5bf9\u8bdd\u7684\u4efb\u52a1\u4ece\u5934\u5230\u5c3e\u4e0d\u5efa\u3002
 * [width]\u3001[height] \u662f\u5c06\u8981\u5efa\u7684\u5c4f\u7684\u5c3a\u5bf8,\u5c4f\u8fd8\u6ca1\u5efa\u65f6\u8bfb\u5c4f\u7528\u5b83\u4eec\u62a5\u5c3a\u5bf8\u3002
 * \u6cdb\u578b\u53ea\u4e3a\u8ba9\u5355\u5143\u6d4b\u8bd5\u80fd\u6362\u6210\u5047\u5bf9\u8c61,\u4ea7\u54c1\u91cc\u662f [LazyAgentDisplay]\u3002
 */
class LazyDisplay<T : Any>(width: Int, height: Int, private val sizeOf: ((T) -> Pair<Int, Int>)? = null, private val create: suspend () -> T) {
    private val initialWidth = width
    private val initialHeight = height
    val width: Int get() = made?.let { sizeOf?.invoke(it)?.first } ?: initialWidth
    val height: Int get() = made?.let { sizeOf?.invoke(it)?.second } ?: initialHeight
    private val lock = Mutex()
    @Volatile private var made: T? = null

    /** \u5df2\u7ecf\u5efa\u597d\u7684\u5c4f;\u8fd8\u6ca1\u5efa\u65f6\u4e3a null\u3002\u4e0d\u4f1a\u53bb\u5efa\u3002 */
    val current: T? get() = made

    /** \u53d6\u5c4f,\u7b2c\u4e00\u6b21\u8c03\u7528\u65f6\u5efa;\u5efa\u5931\u8d25\u629b\u51fa,\u4e0b\u6b21\u518d\u8c03\u4f1a\u91cd\u8bd5\u3002 */
    suspend fun get(): T = made ?: lock.withLock { made ?: create().also { made = it } }
}

typealias LazyAgentDisplay = LazyDisplay<AgentDisplay>
