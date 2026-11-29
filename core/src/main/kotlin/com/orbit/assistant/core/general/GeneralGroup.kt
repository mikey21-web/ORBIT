package com.orbit.assistant.core.general

import com.orbit.assistant.core.tool.AgentTool

internal object GeneralGroup {
    val tools: List<AgentTool> = listOf(
        Wait, ViewPastScreens, ViewUserScreen, AskUser, RequestConfirmation, HandToUser, HandleObstacle, EndNotDone,
        KnowledgeSearch, KnowledgeRead, SkillSearch, SkillRead, SkillSave, MemorySearch, MemorySave, MemoryEdit, DiyaMemory, SeeqTool, ProfileEdit, HistoryRead, NoticesRead, WebSearchTool, ScheduleTask, SpawnAgent,
        TaskMemorySearch, TaskMemoryTimeline, TaskMemoryStepRead,
        com.orbit.assistant.core.self.SettingsList, com.orbit.assistant.core.self.SettingsSet,
    ) + com.orbit.assistant.core.self.SelfGroup.tools
}
