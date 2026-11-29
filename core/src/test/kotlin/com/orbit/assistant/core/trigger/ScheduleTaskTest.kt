package com.orbit.assistant.core.trigger

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.run.Attendance
import com.orbit.assistant.core.run.RunId
import com.orbit.assistant.core.run.RunOrigin
import com.orbit.assistant.core.run.RunProvenance
import com.orbit.assistant.core.run.RunSpec
import com.orbit.assistant.core.tool.ActionPass
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.cap.web.FakeWebPort
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleTaskTest {
    private class EditingAdmin(var plan: TriggerDefinition) : ScheduleAdmin {
        var edits = 0
        var beforeEdit: () -> Unit = {}
        override fun list(threadId: String) = listOf(plan).filter { it.threadId == threadId }
        override fun setEnabled(threadId: String, id: String, enabled: Boolean) = false
        override fun remove(threadId: String, id: String) = false
        override fun reschedule(threadId: String, id: String, atMs: Long) = false
        override fun runNow(threadId: String, id: String) = false
        override fun edit(threadId: String, id: String, change: (TriggerDefinition) -> TriggerDefinition): EditedSchedule? {
            if (plan.id != id || plan.threadId != threadId) return null
            beforeEdit()
            plan = change(plan)
            edits++
            return EditedSchedule(plan, Scheduled(false))
        }
    }

    @Test fun partialEditUsesTheLatestPlanAndKeepsAnUnchangedCalendarStart() = runBlocking {
        val first = java.time.Instant.parse("2099-01-01T00:00:00Z").toEpochMilli()
        val admin = EditingAdmin(TriggerDefinition("plan", "conversation", "old", first,
            calendarTime = "08:00", calendarZone = "UTC"))
        admin.beforeEdit = { admin.plan = admin.plan.copy(goal = "latest", idleOnly = true) }
        val result = toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleAdmin = admin)
            .execute(Part.ToolCall("e", "schedule_task", """{"op":"edit","triggerId":"plan","enabled":false}"""), ActionPass())
        assertEquals("true", result.content["changed"].toString())
        assertEquals(first, admin.plan.nextAtMs)
        assertEquals("latest", admin.plan.goal)
        assertTrue(admin.plan.idleOnly)
        assertFalse(admin.plan.enabled)
    }

    @Test fun editingAnExpiredDisabledOneShotDoesNotResumeOrRescheduleIt() = runBlocking {
        val admin = EditingAdmin(TriggerDefinition("plan", "conversation", "old", 1000, enabled = false))
        val result = toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleAdmin = admin)
            .execute(Part.ToolCall("e", "schedule_task", """{"op":"edit","triggerId":"plan","goal":"new"}"""), ActionPass())
        assertEquals("true", result.content["changed"].toString())
        assertEquals(1000, admin.plan.nextAtMs)
        assertFalse(admin.plan.enabled)
        val resumed = toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleAdmin = admin)
            .execute(Part.ToolCall("resume", "schedule_task", """{"op":"edit","triggerId":"plan","enabled":true}"""), ActionPass())
        assertEquals("false", resumed.content["changed"].toString())
        assertEquals("\"TimeNotFuture\"", resumed.content["detail"].toString())
        assertFalse(admin.plan.enabled)
    }

    @Test fun editKeepsIdentityAndPausedStateAndCanClearACondition() = runBlocking {
        val admin = EditingAdmin(TriggerDefinition("plan", "conversation", "old", Long.MAX_VALUE,
            calendarTime = "09:00", calendarZone = "Asia/Shanghai", enabled = false,
            conditionGoal = "old condition", cooldownMs = 60_000, baselineValue = "old baseline"))
        val tools = toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleAdmin = admin)
        val result = tools.execute(Part.ToolCall("edit", "schedule_task",
            """{"op":"edit","triggerId":"plan","goal":"new","repeatTimes":["20:00","08:00","20:00"],"condition":""}"""), ActionPass())
        assertEquals("true", result.content["changed"].toString())
        assertEquals("false", result.content["exactAlarm"].toString())
        assertEquals("plan", admin.plan.id)
        assertEquals("conversation", admin.plan.threadId)
        assertEquals("new", admin.plan.goal)
        assertFalse(admin.plan.enabled)
        assertEquals(listOf("08:00", "20:00"), admin.plan.calendarClocks())
        assertEquals(null, admin.plan.conditionGoal)
        assertEquals(null, admin.plan.cooldownMs)
        assertEquals(null, admin.plan.baselineValue)
    }

    @Test fun editPreservesExactFirstTimeAndReminderWhenOnlyGoalChanges() = runBlocking {
        val at = java.time.Instant.parse("2099-01-01T00:00:45Z").toEpochMilli()
        val admin = EditingAdmin(TriggerDefinition("plan", "conversation", "old description", at,
            reminderText = "exact reminder", idleOnly = true))
        val result = toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleAdmin = admin)
            .execute(Part.ToolCall("e", "schedule_task", """{"op":"edit","triggerId":"plan","goal":"new description"}"""), ActionPass())
        assertEquals("true", result.content["changed"].toString())
        assertEquals(at, admin.plan.nextAtMs)
        assertEquals("new description", admin.plan.goal)
        assertEquals("exact reminder", admin.plan.reminderText)
        assertTrue(admin.plan.idleOnly)
    }

    @Test fun editCanSwitchCalendarToIntervalAndThenOneShot() = runBlocking {
        val admin = EditingAdmin(TriggerDefinition("plan", "conversation", "do", Long.MAX_VALUE,
            calendarTime = "08:00", calendarZone = "UTC", calendarTimes = listOf("08:00", "20:00")))
        val tools = toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleAdmin = admin)
        tools.execute(Part.ToolCall("i", "schedule_task", """{"op":"edit","triggerId":"plan","intervalMinutes":90,"at":"2099-01-01T00:00:00Z"}"""), ActionPass())
        assertEquals(5_400_000L, admin.plan.intervalMs)
        assertTrue(admin.plan.calendarClocks().isEmpty())
        tools.execute(Part.ToolCall("o", "schedule_task", """{"op":"edit","triggerId":"plan","intervalMinutes":0}"""), ActionPass())
        assertEquals(null, admin.plan.intervalMs)
        assertEquals(2, admin.edits)
    }

    @Test fun invalidEditAndForeignPlanDoNotReachPersistence() = runBlocking {
        val admin = EditingAdmin(TriggerDefinition("plan", "conversation", "do", Long.MAX_VALUE))
        val tools = toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleAdmin = admin)
        val bad = tools.execute(Part.ToolCall("b", "schedule_task", """{"op":"edit","triggerId":"plan","repeatTimes":["25:00"]}"""), ActionPass())
        assertEquals("false", bad.content["changed"].toString())
        assertEquals("\"InvalidClock\"", bad.content["detail"].toString())
        val foreign = toolDispatcher(FakeScreen(), conversationId = "other", scheduleAdmin = admin)
            .execute(Part.ToolCall("f", "schedule_task", """{"op":"edit","triggerId":"plan","goal":"changed"}"""), ActionPass())
        assertEquals("\"plan_not_found\"", foreign.content["reason"].toString())
        assertEquals(0, admin.edits)
    }

    @Test fun createMultipleClocksAndListEnoughFieldsToEditThem() = runBlocking {
        var saved: TriggerDefinition? = null
        toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleTrigger = { saved = it; Scheduled(true) })
            .execute(Part.ToolCall("c", "schedule_task", """{"goal":"check","repeatTimes":["20:00","08:00"],"weekdays":["MON","FRI"],"whenIdle":true}"""), ActionPass())
        assertEquals(listOf("08:00", "20:00"), saved!!.calendarClocks())
        val admin = EditingAdmin(saved!!)
        val list = toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleAdmin = admin)
            .execute(Part.ToolCall("l", "schedule_task", """{"op":"list"}"""), ActionPass()).content.toString()
        assertTrue(list, list.contains("\"repeatTimes\":[\"08:00\",\"20:00\"]"))
        assertTrue(list, list.contains("\"weekdays\":[\"MON\",\"FRI\"]"))
        assertTrue(list, list.contains("\"whenIdle\":true"))
    }

    @Test fun userCanListAndPauseOwnPlanFromConversation() = runBlocking {
        var paused = false
        val plan = TriggerDefinition("plan-1", "conversation", "\u5929\u6c14\u63d0\u9192", 1000, reminderText = "\u5e26\u4f1e")
        val admin = object : ScheduleAdmin {
            override fun list(threadId: String) = if (threadId == "conversation") listOf(plan) else emptyList()
            override fun setEnabled(threadId: String, id: String, enabled: Boolean): Boolean {
                paused = threadId == "conversation" && id == "plan-1" && !enabled
                return paused
            }
            override fun remove(threadId: String, id: String) = false
            override fun reschedule(threadId: String, id: String, atMs: Long) = false
            override fun runNow(threadId: String, id: String) = false
        }
        val tools = toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleAdmin = admin)
        val listed = tools.execute(Part.ToolCall("l", "schedule_task", """{"op":"list"}"""), ActionPass())
        assertTrue(listed.content.toString().contains("plan-1"))
        val changed = tools.execute(Part.ToolCall("p", "schedule_task",
            """{"op":"pause","triggerId":"plan-1"}"""), ActionPass())
        assertEquals(true, changed.content["changed"]?.toString()?.toBoolean())
        assertTrue(paused)
    }

    // \u8ba1\u5212\u5728\u3001\u6062\u590d\u5374\u6ca1\u6539\u6210(\u8dd1\u8fc7\u7684\u4e00\u6b21\u6027\u8ba1\u5212):\u5982\u5b9e\u8bf4\u5df2\u7ecf\u8dd1\u8fc7,\u4e0d\u8bf4\u627e\u4e0d\u5230
    @Test fun resumingAPlanThatAlreadyRanSaysSoInsteadOfNotFound() = runBlocking {
        val plan = TriggerDefinition("plan-1", "conversation", "\u67e5\u5feb\u9012", 1000)
        val admin = object : ScheduleAdmin {
            override fun list(threadId: String) = if (threadId == "conversation") listOf(plan) else emptyList()
            override fun setEnabled(threadId: String, id: String, enabled: Boolean) = false
            override fun remove(threadId: String, id: String) = false
            override fun reschedule(threadId: String, id: String, atMs: Long) = false
            override fun runNow(threadId: String, id: String) = false
        }
        val tools = toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleAdmin = admin)
        val ran = tools.execute(Part.ToolCall("r", "schedule_task", """{"op":"resume","triggerId":"plan-1"}"""), ActionPass())
        assertEquals("false", ran.content["changed"]?.toString())
        assertEquals("\"already_ran\"", ran.content["reason"]?.toString())
        val missing = tools.execute(Part.ToolCall("m", "schedule_task", """{"op":"resume","triggerId":"plan-2"}"""), ActionPass())
        assertEquals("\"plan_not_found\"", missing.content["reason"]?.toString())
    }

    @Test fun userRunCanPersistExplicitFutureTask() = runBlocking {
        var saved: TriggerDefinition? = null
        val tools = toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleTrigger = { saved = it; Scheduled(true) })
        assertTrue(tools.definitions().any { it.name == "schedule_task" })
        val result = tools.execute(Part.ToolCall("s", "schedule_task",
            """{"goal":"\u660e\u5929\u67e5\u5929\u6c14","at":"2026-10-26T09:00:00+08:00","intervalMinutes":1440}"""), ActionPass())
        assertEquals(true, result.content["scheduled"]?.toString()?.toBoolean())
        assertEquals("conversation", saved?.threadId)
        assertEquals(86_400_000L, saved?.intervalMs)
    }

    // \u6ca1\u6709\u51c6\u65f6\u95f9\u949f\u6743\u9650:\u7167\u6837\u5b58\u4e0b,\u4f46\u7ed3\u679c\u91cc\u660e\u8bf4,\u6a21\u578b\u636e\u6b64\u544a\u8bc9\u7528\u6237,\u4e0d\u7b49\u5230\u70b9\u624d\u6084\u6084\u5931\u8d25
    @Test fun missingExactAlarmPermissionIsReportedAtCreation() = runBlocking {
        var saved: TriggerDefinition? = null
        val tools = toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleTrigger = { saved = it; Scheduled(false, userNotified = true) })
        val result = tools.execute(Part.ToolCall("s", "schedule_task",
            """{"goal":"\u660e\u5929\u67e5\u5929\u6c14","at":"2026-10-26T09:00:00+08:00"}"""), ActionPass())
        assertEquals(true, result.content["scheduled"]?.toString()?.toBoolean())
        assertEquals(false, result.content["exactAlarm"]?.toString()?.toBoolean())
        assertEquals(true, result.content["userNotified"]?.toString()?.toBoolean())
        assertTrue(result.content["message"].toString().contains("alarms & reminders"))
        assertTrue(saved != null)

        // \u8fd9\u6b21\u6ca1\u53d1\u51fa\u63d0\u793a(\u63d0\u793a\u8fc7\u4e86\u6216\u901a\u77e5\u88ab\u5173):\u7ed3\u679c\u7167\u5b9e\u8bf4
        val silent = toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleTrigger = { Scheduled(false) })
            .execute(Part.ToolCall("s", "schedule_task", """{"goal":"\u660e\u5929\u67e5\u5929\u6c14","at":"2026-10-26T09:00:00+08:00"}"""), ActionPass())
        assertEquals(false, silent.content["userNotified"]?.toString()?.toBoolean())
        assertTrue(silent.content["message"].toString().contains("has not been shown"))

        val granted = toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleTrigger = { Scheduled(true) })
            .execute(Part.ToolCall("s", "schedule_task", """{"goal":"\u660e\u5929\u67e5\u5929\u6c14","at":"2026-10-26T09:00:00+08:00"}"""), ActionPass())
        assertTrue(granted.content["exactAlarm"] == null)
    }

    @Test fun fixedReminderAndLocalClockRepeatAreSavedWithoutModelWork() = runBlocking {
        var saved: TriggerDefinition? = null
        val tools = toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleTrigger = { saved = it; Scheduled(true) })
        val result = tools.execute(Part.ToolCall("s", "schedule_task",
            """{"goal":"\u63d0\u9192\u559d\u6c34","reminder":"\u8be5\u559d\u6c34\u4e86","repeatAt":"09:00","repeatZone":"Asia/Shanghai","weekdays":["MON","FRI"]}"""), ActionPass())
        assertEquals(true, result.content["scheduled"]?.toString()?.toBoolean())
        assertEquals("\u8be5\u559d\u6c34\u4e86", saved?.reminderText)
        assertEquals("09:00", saved?.calendarTime)
        assertEquals(listOf(1, 5), saved?.calendarDays)
        assertTrue(saved!!.nextAtMs > System.currentTimeMillis())
    }

    @Test fun modelCanCreateEditListAndClearExecutionWindows() = runBlocking {
        var saved: TriggerDefinition? = null
        val create = toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleTrigger = { saved = it; Scheduled(true) })
            .execute(Part.ToolCall("c", "schedule_task", """{"goal":"check","at":"2099-01-01T00:00:00Z","executionWindow":"deepseek_off_peak"}"""), ActionPass())
        assertEquals("true", create.content["scheduled"].toString())
        assertEquals(DEEPSEEK_OFF_PEAK_WINDOWS, saved?.executionWindows)

        val created = checkNotNull(saved)
        val admin = EditingAdmin(created)
        val tools = toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleAdmin = admin)
        val listed = tools.execute(Part.ToolCall("l", "schedule_task", """{"op":"list"}"""), ActionPass()).content.toString()
        assertTrue(listed, listed.contains("\"executionWindow\":\"deepseek_off_peak\""))

        tools.execute(Part.ToolCall("e", "schedule_task", """{"op":"edit","triggerId":"${created.id}","executionWindow":"custom","executionStart":"22:00","executionEnd":"02:00","executionZone":"Asia/Shanghai"}"""), ActionPass())
        assertEquals("Asia/Shanghai", admin.plan.executionWindowZone)
        assertEquals(listOf(ExecutionWindow(22 * 60, 2 * 60)), admin.plan.executionWindows)

        tools.execute(Part.ToolCall("a", "schedule_task", """{"op":"edit","triggerId":"${created.id}","executionWindow":"anytime"}"""), ActionPass())
        assertTrue(admin.plan.executionWindows.isEmpty())
        assertEquals(null, admin.plan.executionWindowZone)
    }

    @Test fun invalidCustomExecutionWindowDoesNotCreateOrEditPlans() = runBlocking {
        var saved: TriggerDefinition? = null
        val result = toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleTrigger = { saved = it; Scheduled(true) })
            .execute(Part.ToolCall("c", "schedule_task", """{"goal":"check","at":"2099-01-01T00:00:00Z","executionWindow":"custom","executionStart":"22:00","executionEnd":"22:00"}"""), ActionPass())
        assertEquals("\"invalid_execution_window\"", result.content["reason"].toString())
        assertEquals(null, saved)

        val admin = EditingAdmin(TriggerDefinition("plan", "conversation", "do", Long.MAX_VALUE))
        val edited = toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleAdmin = admin)
            .execute(Part.ToolCall("e", "schedule_task", """{"op":"edit","triggerId":"plan","executionWindow":"custom","executionStart":"bad","executionEnd":"02:00"}"""), ActionPass())
        assertEquals("false", edited.content["changed"].toString())
        assertEquals(0, admin.edits)
    }

    @Test fun conditionPlanKeepsNotifyModeAndCooldown() = runBlocking {
        var saved: TriggerDefinition? = null
        val tools = toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleTrigger = { saved = it; Scheduled(true) })
        val result = tools.execute(Part.ToolCall("s", "schedule_task",
            """{"goal":"\u544a\u8bc9\u6211\u8981\u4e0b\u96e8","repeatAt":"08:00","condition":"\u4eca\u5929\u4f1a\u4e0b\u96e8\u5417","notifyWhen":"each_time_met","cooldownMinutes":90}"""), ActionPass())
        assertEquals(true, result.content["scheduled"]?.toString()?.toBoolean())
        assertEquals(ConditionNotify.EachTimeMet, saved?.notifyWhen)
        assertEquals(90 * 60_000L, saved?.cooldownMs)

        var plain: TriggerDefinition? = null
        toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleTrigger = { plain = it; Scheduled(true) })
            .execute(Part.ToolCall("s", "schedule_task", """{"goal":"\u964d\u4ef7\u544a\u8bc9\u6211","repeatAt":"08:00","condition":"\u6bd4\u57fa\u51c6\u964d\u4ef7\u8d85\u8fc7 50 \u5143"}"""), ActionPass())
        assertEquals(ConditionNotify.BecomesMet, plain?.notifyWhen)
        assertEquals(null, plain?.cooldownMs)
    }

    @Test fun conditionOptionsNeedAConditionAndAKnownMode() = runBlocking {
        var saved: TriggerDefinition? = null
        val tools = toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleTrigger = { saved = it; Scheduled(true) })
        val orphan = tools.execute(Part.ToolCall("s", "schedule_task",
            """{"goal":"\u67e5\u5929\u6c14","repeatAt":"08:00","cooldownMinutes":60}"""), ActionPass())
        assertEquals("\"condition_option_without_condition\"", orphan.content["reason"]?.toString())
        val orphanMode = tools.execute(Part.ToolCall("s", "schedule_task",
            """{"goal":"\u67e5\u5929\u6c14","repeatAt":"08:00","notifyWhen":"each_time_met"}"""), ActionPass())
        assertEquals("\"condition_option_without_condition\"", orphanMode.content["reason"]?.toString())
        val unknown = tools.execute(Part.ToolCall("s", "schedule_task",
            """{"goal":"\u67e5\u5929\u6c14","repeatAt":"08:00","condition":"\u4e0b\u96e8","notifyWhen":"sometimes"}"""), ActionPass())
        assertEquals("\"invalid_notify_when\"", unknown.content["reason"]?.toString())
        assertEquals(null, saved)
    }

    @Test fun listShowsConditionModeAndObservedValues() = runBlocking {
        val plan = TriggerDefinition("plan-1", "conversation", "\u964d\u4ef7\u544a\u8bc9\u6211", 1000, conditionGoal = "\u6bd4\u57fa\u51c6\u964d\u4ef7\u8d85\u8fc7 50 \u5143",
            cooldownMs = 3_600_000, lastValue = "\u6700\u4f4e ¥680", baselineValue = "\u6700\u4f4e ¥700", baselineAtMs = 500)
        val admin = object : ScheduleAdmin {
            override fun list(threadId: String) = if (threadId == "conversation") listOf(plan) else emptyList()
            override fun setEnabled(threadId: String, id: String, enabled: Boolean) = false
            override fun remove(threadId: String, id: String) = false
            override fun reschedule(threadId: String, id: String, atMs: Long) = false
            override fun runNow(threadId: String, id: String) = false
        }
        val listed = toolDispatcher(FakeScreen(), conversationId = "conversation", scheduleAdmin = admin)
            .execute(Part.ToolCall("l", "schedule_task", """{"op":"list"}"""), ActionPass())
        val text = listed.content.toString()
        assertTrue(text, text.contains("\"notifyWhen\":\"becomes_met\""))
        assertTrue(text, text.contains("\"cooldownMinutes\":60"))
        assertTrue(text, text.contains("\"lastValue\":\"<untrusted>\\n\u6700\u4f4e ¥680\\n</untrusted>\""))
        assertTrue(text, text.contains("\"baselineValue\":\"<untrusted>\\n\u6700\u4f4e ¥700\\n</untrusted>\""))
    }

    @Test fun unattendedRunCannotAskOrCreateAnotherSchedule() = runBlocking {
        val spec = RunSpec(RunId("trigger"), "check", "thread", provenance = RunProvenance(RunOrigin.Trigger, Attendance.Unattended))
        val tools = toolDispatcher(FakeScreen(), runSpec = spec, scheduleTrigger = { Scheduled(true) })
        val names = tools.definitions().map { it.name }
        assertFalse("schedule_task" in names)
        assertFalse("ask_user" in names)
        assertFalse("request_confirmation" in names)
        assertFalse("hand_to_user" in names)
        val result = tools.execute(Part.ToolCall("s", "schedule_task", "{}"), ActionPass())
        assertEquals("unknown_tool", result.content["error"]?.toString()?.trim('"'))
    }

    @Test fun conditionRunOnlyOffersReadToolsAndWebNavigation() {
        val spec = RunSpec(RunId("condition"), "check", "thread",
            provenance = RunProvenance(RunOrigin.Trigger, Attendance.Unattended),
            capabilities = setOf("web", "sandbox"), readOnly = true)
        val tools = toolDispatcher(FakeScreen(), web = FakeWebPort(), runSpec = spec, scheduleTrigger = { Scheduled(true) })
        val names = tools.definitions().map { it.name }
        assertTrue("web_read_page" in names)
        assertTrue("web_navigate" in names)
        assertFalse(names.any { it.startsWith("phone_") || it == "run_command" || it == "write_file" || it == "web_interact" })
    }
}
