package com.orbit.assistant.settings.ui

import com.orbit.assistant.R
import com.orbit.assistant.settings.ui.SettingsDestination.Page

/**
 * \u8bbe\u7f6e\u641c\u7d22\u80fd\u627e\u5230\u7684\u9875\u9762\u3002\u987a\u5e8f\u5c31\u662f\u540c\u5206\u65f6\u7684\u5148\u540e,\u6309\u8bbe\u7f6e\u9996\u9875\u4ece\u4e0a\u5230\u4e0b\u3001\u518d\u5230\u5404\u7ea7\u5b50\u9875\u6392\u3002
 *
 * \u52a0\u4e86\u65b0\u7684\u8bbe\u7f6e\u5b50\u9875([SettingsPage]),\u5728\u8fd9\u91cc\u767b\u8bb0\u4e00\u6761,\u6216\u8005\u5728 [unindexedPages] \u5199\u660e\u4e3a\u4ec0\u4e48\u4e0d\u767b\u8bb0;
 * `SettingsSearchIndexTest` \u4f1a\u6838\u5bf9\u4e24\u8fb9\u3002\u6761\u76ee\u7684\u6807\u9898\u548c\u6240\u5728\u4f4d\u7f6e\u90fd\u7528\u8bbe\u7f6e\u91cc\u90a3\u4e00\u884c\u3001\u90a3\u4e00\u7ec4\u672c\u6765\u7684\u5b57\u7b26\u4e32\u8d44\u6e90,
 * \u6240\u4ee5 13 \u79cd\u754c\u9762\u8bed\u8a00\u81ea\u52a8\u8ddf\u4e0a,\u4e0d\u53e6\u5199\u5173\u952e\u8bcd\u3002
 */
internal object SettingsSearchIndex {
    private val MODEL = R.string.settings_model
    private val CAPABILITIES = R.string.settings_capabilities
    private val PREFERENCES = R.string.settings_preferences
    private val DATA = R.string.settings_data
    private val ADVANCED = R.string.settings_advanced

    val entries: List<SettingsSearchEntry> = listOf(
        SettingsSearchEntry("models", SettingsDestination.Models, MODEL),

        SettingsSearchEntry("phone_ops", Page(SettingsPage.PhoneOps), R.string.settings_phone_ops, listOf(CAPABILITIES)),
        SettingsSearchEntry("pause", Page(SettingsPage.Pause), R.string.pause_title, listOf(CAPABILITIES)),
        SettingsSearchEntry("plans", SettingsDestination.Plans, R.string.drawer_plans, listOf(CAPABILITIES)),
        SettingsSearchEntry("files", SettingsDestination.Files, R.string.file_library_title, listOf(CAPABILITIES)),
        SettingsSearchEntry("wechat", Page(SettingsPage.Wechat), R.string.wechat_title, listOf(CAPABILITIES)),
        SettingsSearchEntry("proactive", Page(SettingsPage.Proactive), R.string.proactive_title, listOf(CAPABILITIES)),
        SettingsSearchEntry("personal", SettingsDestination.Personal, R.string.drawer_personal, listOf(CAPABILITIES), SettingsRequirement.PersonalStart),

        SettingsSearchEntry("during_work", Page(SettingsPage.DuringWork), R.string.settings_during_work, listOf(PREFERENCES)),
        SettingsSearchEntry("app_pace", Page(SettingsPage.AppPace), R.string.settings_pace_per_app, listOf(PREFERENCES, R.string.settings_during_work)),
        SettingsSearchEntry("capsule", Page(SettingsPage.Capsule), R.string.capsule_settings_title, listOf(PREFERENCES)),
        SettingsSearchEntry("language", Page(SettingsPage.Language), R.string.settings_language_appearance, listOf(PREFERENCES)),
        SettingsSearchEntry("personas", SettingsDestination.Personas, R.string.persona_title, listOf(PREFERENCES), SettingsRequirement.Personas),
        SettingsSearchEntry("notifications", Page(SettingsPage.Notifications), R.string.notifications_title, listOf(PREFERENCES)),

        SettingsSearchEntry("memory", SettingsDestination.Memory, R.string.memory_and_skills, listOf(DATA), SettingsRequirement.Memory),
        SettingsSearchEntry("backup", Page(SettingsPage.Backup), R.string.backup_title, listOf(DATA)),
        SettingsSearchEntry("auto_archive", SettingsDestination.AutoArchive, R.string.settings_auto_archive, listOf(DATA)),
        SettingsSearchEntry("recommendations", Page(SettingsPage.Recommendations), R.string.recommendations_title, listOf(DATA)),
        SettingsSearchEntry("checklists", Page(SettingsPage.Checklists), R.string.checklists_title, listOf(DATA, R.string.recommendations_title)),
        SettingsSearchEntry("workflows", Page(SettingsPage.Workflows), R.string.workflows_title, listOf(DATA, R.string.recommendations_title)),
        SettingsSearchEntry("app_access", Page(SettingsPage.AppAccess), R.string.appaccess_title, listOf(DATA)),
        SettingsSearchEntry("sms_login", Page(SettingsPage.SmsLogin), R.string.sms_login_title, listOf(DATA)),

        SettingsSearchEntry("advanced", Page(SettingsPage.Advanced), ADVANCED),
        SettingsSearchEntry("computer_access", Page(SettingsPage.ComputerAccess), R.string.mcp_title, listOf(ADVANCED, R.string.settings_extensions)),
        SettingsSearchEntry("mcp_servers", Page(SettingsPage.McpServers), R.string.mcp_servers_title, listOf(ADVANCED, R.string.settings_extensions), SettingsRequirement.McpServers),
        SettingsSearchEntry("plugins", Page(SettingsPage.Plugins), R.string.plugins_title, listOf(ADVANCED, R.string.settings_extensions)),
        SettingsSearchEntry("root", Page(SettingsPage.Root), R.string.phone_root_group, listOf(ADVANCED, R.string.settings_extensions), SettingsRequirement.Root),
        SettingsSearchEntry("env_vars", Page(SettingsPage.EnvVars), R.string.env_vars_title, listOf(ADVANCED)),
        SettingsSearchEntry("sandbox", Page(SettingsPage.Sandbox), R.string.settings_sandbox, listOf(ADVANCED, R.string.settings_runtime), SettingsRequirement.Sandbox),
        SettingsSearchEntry("recovery", Page(SettingsPage.Recovery), R.string.settings_recovery, listOf(ADVANCED, R.string.settings_maintenance), SettingsRequirement.Recovery),
        SettingsSearchEntry("self_check", Page(SettingsPage.SelfCheck), R.string.selfcheck_title, listOf(ADVANCED, R.string.settings_recovery), SettingsRequirement.Recovery),
        SettingsSearchEntry("developer", Page(SettingsPage.Developer), R.string.settings_developer, listOf(ADVANCED, R.string.settings_developer_group), SettingsRequirement.Developer),
        SettingsSearchEntry("device_directories", Page(SettingsPage.DeviceDirectories), R.string.device_dirs_entry, listOf(ADVANCED, R.string.settings_developer), SettingsRequirement.Developer),
        SettingsSearchEntry("run_stats", Page(SettingsPage.RunStats), R.string.metrics_title, listOf(ADVANCED, R.string.settings_developer), SettingsRequirement.Developer),

        SettingsSearchEntry("orbit_systems", SettingsDestination.OrbitSystems, R.string.settings_orbit_systems, listOf(ADVANCED)),

        SettingsSearchEntry("about", SettingsDestination.About, R.string.settings_about),
    )

    /** \u8bbe\u7f6e\u91cc\u6709\u3001\u4f46\u4e0d\u8fdb\u641c\u7d22\u7684\u5b50\u9875,\u548c\u4e0d\u767b\u8bb0\u7684\u539f\u56e0\u3002 */
    val unindexedPages: Map<SettingsPage, String> = mapOf(
        SettingsPage.Home to "\u8bbe\u7f6e\u9996\u9875\u672c\u8eab,\u641c\u7d22\u6846\u5c31\u5728\u8fd9\u4e00\u9875",
        SettingsPage.Calls to "\u8bbe\u7f6e\u9996\u9875\u5df2\u6ca1\u6709\u8fd9\u4e00\u884c,\u901a\u8bdd\u8bbe\u7f6e\u4ece\u300c\u5b9e\u65f6\u8bed\u97f3\u300d\u8fdb\u5165;\u641c\u7d22\u4e0d\u53e6\u5f00\u4e00\u6761\u5230\u4e0d\u4e86\u7684\u65e7\u8def",
    )

    /** \u5728 [have] \u8fd9\u4e9b\u80fd\u529b\u4e0b\u8bbe\u7f6e\u91cc\u770b\u5f97\u5230\u7684\u6761\u76ee\u3002 */
    fun available(have: Set<SettingsRequirement>): List<SettingsSearchEntry> =
        entries.filter { e -> e.requires.let { it == null || it in have } }

    /** \u6309\u5f53\u524d\u754c\u9762\u8bed\u8a00\u53d6\u5b57([text] \u7531\u5b57\u7b26\u4e32\u8d44\u6e90\u7f16\u53f7\u53d6\u5b57)\u3002 */
    fun resolve(entries: List<SettingsSearchEntry>, text: (Int) -> String): List<SettingsSearchItem> =
        entries.map { e -> SettingsSearchItem(e, text(e.title), e.path.joinToString(PATH_SEPARATOR) { text(it) }) }

    private const val PATH_SEPARATOR = " › "
}
