package com.orbit.assistant.cap.phone.shell

import java.lang.reflect.Method

/**
 * \u8ba9 Orbit \u7684\u865a\u62df\u5c4f\u4e00\u76f4\u4eae\u7740\u3002\u5e26 OWN_DISPLAY_GROUP \u5efa\u7684\u5c4f(\u5b89\u5353 13 \u8d77\u7684\u53ef\u4fe1\u5c4f)\u81ea\u6210\u4e00\u4e2a\u663e\u793a\u7ec4,\u6709\u81ea\u5df1\u7684\u606f\u5c4f\u8ba1\u65f6;
 * \u6ce8\u5165\u7684\u8f93\u5165\u4e0d\u7b97\u7528\u6237\u64cd\u4f5c,\u653e\u7740\u4e0d\u7ba1,\u5230\u4e86\u606f\u5c4f\u65f6\u95f4\u8fd9\u7ec4\u5c4f\u5c31\u7761\u4e86:\u753b\u9762\u4e0d\u518d\u5408\u6210\u3001\u622a\u56fe\u4e0d\u53d8\u3001\u70b9\u6309\u6ca1\u53cd\u5e94\u3002
 * \u5c4f\u5728\u7684\u65f6\u5019\u6bcf [PERIOD_MS] \u66ff\u5b83\u62a5\u4e00\u6b21\u7528\u6237\u64cd\u4f5c(\u6bd4\u7cfb\u7edf\u5141\u8bb8\u7684\u6700\u77ed\u606f\u5c4f\u65f6\u95f4\u77ed\u5f97\u591a),\u5c4f\u653e\u6389\u5c31\u505c\u3002
 * [poke] \u62a5\u4e0d\u4e86(\u7cfb\u7edf\u6ca1\u6709\u6309\u5c4f\u62a5\u7684\u63a5\u53e3)\u65f6\u4e0d\u518d\u8bd5,\u5c4f\u7167\u5e38\u7528\u3002
 */
internal class DisplayAwake(
    /** \u66ff\u8fd9\u5757\u5c4f\u62a5\u4e00\u6b21\u7528\u6237\u64cd\u4f5c;\u62a5\u4e0d\u4e86\u8fd4\u56de false\u3002 */
    private val poke: (Int) -> Boolean,
    /** \u9a6c\u4e0a\u8dd1\u4e00\u6b21\u3001\u4e4b\u540e\u6bcf\u9694 [PERIOD_MS] \u8dd1\u4e00\u6b21;\u8fd4\u56de\u505c\u4e0b\u5b83\u7684\u529e\u6cd5\u3002 */
    private val repeat: (Runnable) -> () -> Unit,
) {
    private val running = HashMap<Int, () -> Unit>()
    @Volatile private var unavailable = false

    fun start(displayId: Int) {
        if (unavailable) return
        val cancel = repeat(Runnable { if (!poke(displayId)) giveUp() })
        synchronized(running) { running.put(displayId, cancel) }?.invoke()
        // \u7b2c\u4e00\u6b21\u5c31\u62a5\u4e0d\u4e86\u65f6 giveUp \u53ef\u80fd\u65e9\u4e8e\u767b\u8bb0\u8dd1\u5b8c:\u8865\u505c\u4e00\u6b21
        if (unavailable) stopAll()
    }

    fun stop(displayId: Int) {
        synchronized(running) { running.remove(displayId) }?.invoke()
    }

    fun stopAll() {
        synchronized(running) { running.values.toList().also { running.clear() } }.forEach { it() }
    }

    private fun giveUp() {
        unavailable = true
        stopAll()
    }

    companion object {
        const val PERIOD_MS = 4_000L
        // PowerManager.USER_ACTIVITY_EVENT_TOUCH
        const val EVENT_TOUCH = 2
        // Display.DEFAULT_DISPLAY_GROUP(\u9690\u85cf\u5e38\u91cf)
        private const val DEFAULT_DISPLAY_GROUP = 0

        /**
         * \u8981\u4e0d\u8981\u66ff\u8fd9\u5757\u5c4f\u62a5:\u53ea\u6709\u5b83\u771f\u7684\u81ea\u6210\u4e00\u7ec4\u65f6\u624d\u62a5\u3002\u62a5\u5230\u9ed8\u8ba4\u7ec4(\u7528\u6237\u4e3b\u5c4f\u6240\u5728\u7684\u7ec4)\u4f1a\u8ba9\u7528\u6237\u7684\u4e3b\u5c4f\u4e5f\u4e00\u76f4\u4e0d\u706d\u3002
         * [groupId] \u8bfb\u4e0d\u5230\u4e3a null,\u8fd9\u65f6\u6309\u5efa\u5c4f\u65f6\u5e26\u6ca1\u5e26 [ownGroupFlag] \u7b97\u3002
         */
        fun needed(flags: Int, ownGroupFlag: Int, groupId: Int?): Boolean =
            flags and ownGroupFlag != 0 && groupId != DEFAULT_DISPLAY_GROUP

        /**
         * IPowerManager \u91cc\u6309\u5c4f\u62a5\u7528\u6237\u64cd\u4f5c\u7684\u90a3\u4e2a\u91cd\u8f7d `userActivity(int displayId, long time, int event, int flags)`(\u5b89\u5353 12 \u8d77);
         * \u53ea\u6709\u4e0d\u5e26\u5c4f\u53f7\u7684\u8001\u91cd\u8f7d\u65f6\u4e3a null:\u5b83\u62a5\u7ed9\u9ed8\u8ba4\u7ec4,\u4f1a\u8ba9\u7528\u6237\u7684\u4e3b\u5c4f\u4e0d\u706d,\u4e0d\u7528\u3002
         */
        fun userActivityMethod(cls: Class<*>): Method? = cls.methods.firstOrNull {
            it.name == "userActivity" && it.parameterTypes.contentEquals(PER_DISPLAY)
        }

        private val PER_DISPLAY = arrayOf<Class<*>>(Int::class.javaPrimitiveType!!, Long::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!)
    }
}
