package com.orbit.assistant.settings

import android.content.Context
import com.orbit.assistant.core.run.PauseFlag
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * \u300c\u6682\u505c Orbit\u300d\u7684\u6301\u4e45\u6807\u8bb0,\u6574\u4e2a\u8fdb\u7a0b\u4e00\u4efd\u3002\u8fd9\u662f\u552f\u4e00\u7684\u771f\u76f8\u6765\u6e90:\u4efb\u52a1\u670d\u52a1\u3001\u5b9a\u65f6\u3001\u6e20\u9053\u3001\u7535\u8111\u4ea4\u6765\u7684\u4efb\u52a1\u3001\u5de5\u4f5c\u6d41\u3001
 * \u5185\u7f6e\u52a9\u624b\u7684\u770b\u95e8\u72d7\u4e0e\u4ea4\u63a5\u3001\u81ea\u52a8\u4fee\u590d\u548c\u914d\u5bf9\u901a\u77e5\u90fd\u53ea\u8bfb\u5b83([paused]),\u4e0d\u5404\u81ea\u53e6\u5b58;\u5185\u7f6e\u52a9\u624b\u7684 Paused \u72b6\u6001\u53ea\u662f\u5b83\u7684\u6295\u5f71\u3002
 * \u6539\u5b83\u53ea\u7ecf [set]:\u5148\u540c\u6b65\u5199\u76d8,\u5199\u6210\u4e86\u624d\u66f4\u65b0\u5185\u5b58\u91cc\u7684\u503c,\u6240\u4ee5\u8fdb\u7a0b\u968f\u65f6\u88ab\u6740,\u91cd\u542f\u540e\u8bfb\u5230\u7684\u90fd\u662f\u6700\u540e\u4e00\u6b21\u5199\u6210\u7684\u3002
 * [set] \u4f1a\u7b49\u78c1\u76d8,\u522b\u5728\u4e3b\u7ebf\u7a0b\u4e0a\u8c03(\u6682\u505c\u9875\u7ecf [com.orbit.assistant.task.OrbitPauseControl] \u5207\u5230 IO \u7ebf\u7a0b)\u3002
 */
class OrbitPause internal constructor(initial: Boolean, private val persist: (Boolean) -> Boolean) : PauseFlag {
    private val _state = MutableStateFlow(initial)
    /** \u7ed9\u8981\u8ddf\u7740\u53d8\u7684\u5730\u65b9(\u754c\u9762\u3001\u81ea\u52a8\u4fee\u590d\u7684\u300c\u6b64\u523b\u80fd\u4e0d\u80fd\u52a8\u300d)\u7528\u3002 */
    val state: StateFlow<Boolean> = _state.asStateFlow()

    override fun paused(): Boolean = _state.value

    /** \u5199\u76d8\u5931\u8d25\u8fd4\u56de false,\u5185\u5b58\u91cc\u7684\u503c\u4e0d\u53d8\u3002 */
    @Synchronized
    fun set(paused: Boolean): Boolean {
        if (_state.value == paused) return true
        if (!persist(paused)) return false
        _state.value = paused
        return true
    }

    companion object {
        private const val PREFS = "orbit_pause"
        private const val KEY_PAUSED = "paused"

        @Volatile private var instance: OrbitPause? = null

        fun get(context: Context): OrbitPause = instance ?: synchronized(this) {
            instance ?: run {
                val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                OrbitPause(prefs.getBoolean(KEY_PAUSED, false)) { prefs.edit().putBoolean(KEY_PAUSED, it).commit() }
            }.also { instance = it }
        }
    }
}
