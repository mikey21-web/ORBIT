package com.orbit.assistant.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.core.assembly.legacyNames
import com.orbit.assistant.core.tool.LegacyNames
import com.orbit.assistant.core.tool.ToolIndex

/**
 * \u5de5\u5177\u5728\u754c\u9762\u4e0a\u7684\u8bf4\u6cd5:\u5de5\u5177\u58f0\u660e\u91cc\u7684 label(\u4e2d\u6587)\u6309\u754c\u9762\u8bed\u8a00\u6362\u6210\u5bf9\u5e94\u7684\u8d44\u6e90;\u6ca1\u6709 label \u7684\u539f\u6837\u663e\u793a\u5de5\u5177\u540d\u3002
 * \u6539\u540d\u524d\u7684\u8fd0\u884c\u8bb0\u5f55\u91cc\u7684\u65e7\u540d\u6309 [legacy] \u8ba4\u6210\u73b0\u5728\u7684\u5de5\u5177\u3002
 */
class ToolLabels(private val tools: ToolIndex, private val legacy: LegacyNames = legacyNames()) {
    fun label(tool: String): String {
        // \u6ca1\u58f0\u660e label \u7684\u5de5\u5177\u7528\u5de5\u5177\u540d\u515c\u5e95\u67e5\u8868(\u67e5\u4e0d\u5230\u4ecd\u663e\u793a\u5de5\u5177\u540d),\u58f0\u660e\u4e86\u7684\u7167\u65e7\u6309\u58f0\u660e\u6587\u6848\u67e5\u3002
        val declared = (tools[tool] ?: legacy.resolve(tool)?.let { tools[it] })?.label ?: tool
        return TOOL_LABELS[declared]?.let { tr(it) } ?: declared
    }

    companion object {
        /** \u5de5\u5177\u58f0\u660e\u91cc\u7684 label → \u754c\u9762\u6587\u5b57;\u4e2d\u6587\u8d44\u6e90\u4e0e label \u4e00\u5b57\u4e0d\u5dee(ToolLabelsTest \u6838\u5bf9\u6bcf\u4e2a\u5de5\u5177\u90fd\u6709)\u3002 */
        val TOOL_LABELS: Map<String, Int> = mapOf(
            "\u77ed\u4fe1\u9a8c\u8bc1\u7801\u767b\u5f55" to R.string.sms_login_tool,
            "\u67e5\u770b\u5df2\u88c5\u7684 App" to R.string.tool_list_apps,
            "\u6253\u5f00 App" to R.string.tool_open_app,
            "\u5206\u4eab\u6587\u5b57\u5230 App" to R.string.tool_share_text,
            "\u5206\u4eab\u97f3\u9891\u5230 App" to R.string.tool_share_audio,
            "\u5206\u4eab\u56fe\u7247\u5230 App" to R.string.tool_share_image,
            "\u751f\u6210\u8bed\u97f3" to R.string.tool_audio_generate,
            "\u4fdd\u5b58\u97f3\u9891" to R.string.tool_audio_save,
            "\u8f6c\u5199\u97f3\u9891" to R.string.tool_audio_transcribe,
            "\u8bf4\u8bdd" to R.string.tool_speak,
            "\u5206\u4eab\u89c6\u9891\u5230 App" to R.string.tool_share_video,
            "\u751f\u6210\u89c6\u9891" to R.string.tool_video_generate,
            "\u770b\u89c6\u9891" to R.string.tool_video_frames,
            "\u67e5\u770b\u89c6\u9891\u4fe1\u606f" to R.string.tool_video_info,
            "\u4fdd\u5b58\u89c6\u9891" to R.string.tool_video_save,
            "\u8bbe\u95f9\u949f" to R.string.tool_set_alarm,
            "\u8bbe\u8ba1\u65f6\u5668" to R.string.tool_set_timer,
            "\u67e5\u770b\u95f9\u949f" to R.string.tool_show_alarms,
            "\u6dfb\u52a0\u65e5\u7a0b" to R.string.tool_add_calendar_event,
            "\u6279\u91cf\u6dfb\u52a0\u65e5\u7a0b" to R.string.tool_calendar_bulk_insert,
            "\u62e8\u6eda\u8f6e" to R.string.tool_set_wheel,
            "\u6eda\u52a8\u67e5\u627e" to R.string.tool_scroll_find,
            "\u7b49\u5f85\u754c\u9762\u6761\u4ef6" to R.string.tool_wait_condition,
            "\u7b49\u5f85\u754c\u9762\u4e8b\u4ef6" to R.string.tool_wait_event,
            "\u63d0\u53d6\u754c\u9762\u6570\u636e" to R.string.tool_extract,
            "\u68c0\u67e5\u5f39\u7a97" to R.string.tool_check_dialog,
            "\u591a\u70b9\u624b\u52bf" to R.string.tool_gesture,
            "\u7cfb\u7edf\u547d\u4ee4" to R.string.tool_shell,
            "root \u547d\u4ee4" to R.string.tool_root,
            "\u901a\u8bdd\u72b6\u6001" to R.string.calls_tool_state,
            "\u62e8\u6253\u7535\u8bdd" to R.string.calls_tool_dial,
            "AI \u63a5\u542c" to R.string.calls_answer,
            "\u6302\u65ad\u7535\u8bdd" to R.string.calls_tool_hangup,
            "\u4eba\u5de5\u63a5\u7ba1" to R.string.calls_takeover,
            "\u67e5\u627e\u754c\u9762\u63a7\u4ef6" to R.string.tool_find_element,
            "\u91c7\u96c6\u591a\u5c4f\u5185\u5bb9" to R.string.tool_collect,
            "\u8fde\u7eed\u64cd\u4f5c\u624b\u673a" to R.string.tool_phone_run,
            "\u67e5\u770b\u8bbe\u5907\u6587\u4ef6" to R.string.tool_list_device_files,
            "\u641c\u7d22\u8bbe\u5907\u6587\u4ef6" to R.string.tool_search_device_files,
            "\u590d\u5236\u8bbe\u5907\u6587\u4ef6" to R.string.tool_copy_device_file,
            "\u5904\u7406\u6587\u4ef6" to R.string.tool_process_files,
            "\u8fd0\u884c\u81ea\u5e26\u811a\u672c" to R.string.tool_run_script,
            "\u8bfb\u6587\u4ef6" to R.string.tool_read_file,
            "\u770b\u56fe" to R.string.tool_view_image,
            "\u5199\u6587\u4ef6" to R.string.tool_write_file,
            "\u641c\u7d22\u6587\u4ef6" to R.string.tool_search_files,
            "\u5bfc\u51fa\u6587\u4ef6" to R.string.tool_export_file,
            "\u67e5\u770b\u6388\u6743\u6587\u4ef6\u5939" to R.string.tool_list_folder_files,
            "\u751f\u6210\u56fe\u7247" to R.string.tool_image_generate,
            "\u4fee\u6539\u56fe\u7247" to R.string.tool_image_edit,
            "\u4fdd\u5b58\u56fe\u7247" to R.string.tool_image_save,
            "\u6253\u5f00\u7f51\u9875" to R.string.tool_open_page,
            "\u641c\u7d22\u7f51\u9875" to R.string.web_search_action,
            "\u5207\u6362\u7f51\u9875\u6807\u7b7e" to R.string.tool_switch_tab,
            "\u5207\u6362\u7f51\u9875\u7248\u672c" to R.string.tool_switch_version,
            "\u4fdd\u6301\u7f51\u9875\u5f00\u7740" to R.string.tool_keep_page,
            "\u5b9a\u4e0b App \u505a\u5b8c\u540e\u7559\u7740\u8fd8\u662f\u5173\u6389" to R.string.tool_app_after_task,
            "\u8bfb\u7f51\u9875" to R.string.tool_read_page,
            "\u67e5\u770b\u4e0b\u8f7d" to R.string.tool_downloads,
            "\u67e5\u770b\u7f51\u9875\u6536\u5230\u7684\u6570\u636e" to R.string.tool_network,
            "\u7b49\u7f51\u9875\u53d8\u5316" to R.string.tool_wait_page,
            "\u8bfb\u53d6\u7f51\u9875\u6570\u636e" to R.string.tool_read_script,
            "\u8fd0\u884c\u7ad9\u70b9\u547d\u4ee4" to R.string.tool_site_command,
            "\u4e0a\u4f20\u6587\u4ef6" to R.string.tool_upload,
            "\u9047\u5230\u969c\u788d" to R.string.tool_obstacle,
            "\u67e5\u627e App/\u7f51\u7ad9\u77e5\u8bc6" to R.string.tool_find_knowledge,
            "\u67e5\u627e\u6280\u80fd" to R.string.tool_find_skill,
            "\u67e5\u770b App/\u7f51\u7ad9\u77e5\u8bc6" to R.string.tool_read_knowledge,
            "\u67e5\u770b\u6280\u80fd" to R.string.tool_read_skill,
            "\u4fdd\u5b58\u6280\u80fd" to R.string.tool_save_skill,
            "\u67e5\u627e\u8bb0\u5fc6" to R.string.tool_memory_search,
            "\u5199\u5165\u8bb0\u5fc6" to R.string.tool_memory_save,
            "\u4fee\u6539\u8bb0\u5fc6" to R.string.tool_memory_edit,
            "\u67e5\u770b\u8bbe\u7f6e" to R.string.tool_list_settings,
            "\u6539\u8bbe\u7f6e" to R.string.tool_set_setting,
            "\u67e5\u770b\u81ea\u8eab\u72b6\u6001" to R.string.tool_orbit_status,
            "\u6253\u5f00 Orbit \u7684\u9875\u9762" to R.string.tool_orbit_open_screen,
            "\u6253\u5f00\u6587\u4ef6" to R.string.tool_orbit_open_file,
            "\u53d1\u901a\u77e5" to R.string.tool_orbit_notify,
            "\u590d\u5236\u6587\u5b57" to R.string.tool_orbit_copy,
            "\u5728\u6d4f\u89c8\u5668\u91cc\u6253\u5f00" to R.string.tool_orbit_open_in_browser,
            "\u5728\u6d4f\u89c8\u5668\u91cc\u641c\u7d22" to R.string.tool_orbit_search_in_browser,
            "\u67e5\u770b\u7f51\u7ad9\u767b\u5f55" to R.string.tool_orbit_sites,
            "\u67e5\u770b\u6b63\u5728\u770b\u7684\u7f51\u9875" to R.string.tool_orbit_user_page,
            "\u8bf7\u4f60\u767b\u5f55\u7f51\u7ad9" to R.string.tool_orbit_login_site,
            "\u6838\u5bf9\u767b\u5f55" to R.string.tool_orbit_confirm_login,
            "\u5e38\u7528\u7f51\u7ad9" to R.string.tool_orbit_favorites,
            "\u8bf4\u660e\u6ca1\u529e\u6210\u7684\u539f\u56e0" to R.string.tool_explain_failure,
            "\u95ee\u4f60\u4e00\u4e2a\u95ee\u9898" to R.string.tool_ask_user,
            "\u8bf7\u4f60\u63a5\u624b" to R.string.tool_takeover,
            "\u8bf7\u4f60\u540c\u610f" to R.string.tool_confirm,
            "\u7b49\u5f85" to R.string.tool_wait,
            "\u68c0\u67e5\u5c4f\u5e55" to R.string.tool_diagnose,
            "\u8fd4\u56de" to R.string.tool_back,
            "\u6309\u952e" to R.string.tool_press_key,
            "\u770b\u5c4f\u5e55" to R.string.tool_observe,
            "\u8bfb\u53d6\u754c\u9762\u5143\u7d20" to R.string.tool_list_elements,
            "\u622a\u56fe" to R.string.tool_screenshot,
            "\u6eda\u52a8" to R.string.tool_scroll,
            "\u6ed1\u52a8" to R.string.tool_swipe,
            "\u70b9\u51fb" to R.string.tool_tap,
            "\u8f93\u5165\u6587\u5b57" to R.string.tool_type,
            "\u6e05\u7a7a\u8f93\u5165\u6846" to R.string.tool_clear,
            "wechat_send_owner" to R.string.tool_wechat_owner,
        )
    }
}
