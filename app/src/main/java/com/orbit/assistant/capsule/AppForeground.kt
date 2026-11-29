package com.orbit.assistant.capsule

import android.app.Activity
import android.app.Application
import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Orbit \u81ea\u5df1\u7684\u754c\u9762(\u5bf9\u8bdd\u9875\u3001\u7f51\u9875\u63a5\u7ba1\u9875\u7b49\u4efb\u4e00 Activity)\u6b64\u523b\u662f\u5426\u770b\u5f97\u89c1:\u6570\u5df2\u7ecf onStart\u3001\u8fd8\u6ca1 onStop \u7684 Activity\u3002
 * \u8f6c\u5c4f\u8fd9\u7c7b\u91cd\u5efa\u65f6\u65e7\u7684\u5148\u505c\u3001\u65b0\u7684\u518d\u8d77,\u4e2d\u95f4\u4e0d\u7b97\u79bb\u5f00\u524d\u53f0\u3002\u7531 App \u5728\u542f\u52a8\u65f6\u767b\u8bb0,\u53ea\u5728\u4e3b\u7ebf\u7a0b\u56de\u8c03\u3002
 */
class AppForeground : Application.ActivityLifecycleCallbacks {
    private var started = 0
    /** \u56e0\u4e3a\u91cd\u5efa\u800c\u505c\u4e0b\u3001\u65b0\u5b9e\u4f8b\u8fd8\u6ca1\u8d77\u6765\u7684\u4e2a\u6570\u3002 */
    private var recreating = 0
    private val _visible = MutableStateFlow(false)
    val visible: StateFlow<Boolean> = _visible.asStateFlow()

    override fun onActivityStarted(activity: Activity) {
        if (recreating > 0) recreating-- else started++
        _visible.value = started > 0
    }

    override fun onActivityStopped(activity: Activity) {
        if (activity.isChangingConfigurations) recreating++ else started = (started - 1).coerceAtLeast(0)
        _visible.value = started > 0
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
