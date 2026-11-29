package com.orbit.assistant.core.trigger

/** \u672c\u673a\u7528\u6237\u7684\u8ba1\u5212\u7ba1\u7406\uff1b\u5bbf\u4e3b\u8d1f\u8d23\u6301\u4e45\u5316\u548c\u91cd\u65b0\u5e03\u7f6e\u95f9\u949f\u3002 */
interface ScheduleAdmin {
    fun list(threadId: String): List<TriggerDefinition>
    fun setEnabled(threadId: String, id: String, enabled: Boolean): Boolean
    fun remove(threadId: String, id: String): Boolean
    fun reschedule(threadId: String, id: String, atMs: Long): Boolean
    fun runNow(threadId: String, id: String): Boolean
    /** \u4fdd\u5b58\u5b8c\u6574\u7f16\u8f91\u540e\u7684\u540c\u4e00\u8ba1\u5212\uff1b\u5bbf\u4e3b\u518d\u6b21\u6838\u5bf9\u5f53\u524d\u5f52\u5c5e\uff0c\u4e14\u4fdd\u7559\u6700\u65b0\u6267\u884c\u8d26\u672c\u3002 */
    fun edit(threadId: String, id: String, change: (TriggerDefinition) -> TriggerDefinition): EditedSchedule? = null
}

data class EditedSchedule(val plan: TriggerDefinition, val scheduled: Scheduled)

/**
 * \u5b58\u4e0b\u4e00\u4e2a\u5b9a\u65f6\u4efb\u52a1\u4e4b\u540e\u7684\u60c5\u51b5:[onTime] \u4e3a false \u8868\u793a\u7cfb\u7edf\u6ca1\u51c6\u8bb8\u51c6\u65f6\u95f9\u949f(\u5230\u70b9\u53ef\u80fd\u4e0d\u51c6\u65f6\u6216\u8d77\u4e0d\u6765);
 * \u8fd9\u65f6 [userNotified] \u8bf4\u8fd9\u6b21\u6709\u6ca1\u6709\u771f\u7684\u7ed9\u7528\u6237\u53d1\u51fa\u53bb\u5f00\u542f\u7684\u63d0\u793a\u3002
 */
data class Scheduled(val onTime: Boolean, val userNotified: Boolean = false)
