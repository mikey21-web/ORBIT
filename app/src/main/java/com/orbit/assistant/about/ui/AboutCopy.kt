package com.orbit.assistant.about.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.about.CheckStatus
import com.orbit.assistant.about.OrbitLinks
import com.orbit.assistant.about.UpdateState

/** \u5173\u4e8e\u9875\u7684\u6587\u5b57,\u4ee5\u53ca\u300c\u68c0\u67e5\u66f4\u65b0\u300d\u4e00\u884c\u3001\u8bbe\u7f6e\u9996\u9875\u300c\u5173\u4e8e Orbit\u300d\u4e00\u884c\u3001\u4fa7\u680f\u5165\u53e3\u4e0a\u7684\u63d0\u793a\u600e\u4e48\u663e\u793a\u3002 */
object AboutCopy {
    val TITLE: String get() = tr(R.string.settings_about)
    val TAGLINE: String get() = tr(R.string.about_tagline)
    const val BETA = "Beta"

    val CHECK: String get() = tr(R.string.about_check)
    val CHECK_SUB: String get() = tr(R.string.about_check_sub)
    val CHECK_SUB_NEW: String get() = tr(R.string.about_check_sub_new)
    val UP_TO_DATE: String get() = tr(R.string.about_up_to_date)
    val UP_TO_DATE_TOAST: String get() = tr(R.string.about_up_to_date_toast)
    val OFFLINE: String get() = tr(R.string.about_offline)
    val OFFLINE_TOAST: String get() = tr(R.string.about_offline_toast)
    val CHANGELOG: String get() = tr(R.string.about_changelog)
    val CHANGELOG_SUB: String get() = tr(R.string.about_changelog_sub)
    val CHANGELOG_EMPTY: String get() = tr(R.string.about_changelog_empty)
    val CHANGELOG_ALL: String get() = tr(R.string.about_changelog_all)

    val FEEDBACK: String get() = tr(R.string.about_feedback)
    val FEEDBACK_SUB: String get() = tr(R.string.about_feedback_sub)
    val FEEDBACK_SHEET_SUB: String get() = tr(R.string.about_feedback_sheet_sub)
    val FEEDBACK_GITHUB: String get() = tr(R.string.about_feedback_github)
    val FEEDBACK_GITHUB_SUB: String get() = tr(R.string.about_feedback_github_sub)

    val GROUP: String get() = tr(R.string.about_group)
    val GROUP_SUB: String get() = tr(R.string.about_group_sub)
    val GROUP_SHEET_TITLE: String get() = tr(R.string.about_group_sheet_title)
    val GROUP_SHEET_SUB: String get() = tr(R.string.about_group_sheet_sub)
    val GROUP_HINT: String get() = tr(R.string.about_group_hint)
    val SAVE_QR: String get() = tr(R.string.about_save_qr)
    val QR_SAVED: String get() = tr(R.string.about_qr_saved)
    val QR_SAVE_FAILED: String get() = tr(R.string.about_qr_save_failed)

    val FOLLOW: String get() = tr(R.string.about_follow)
    val FOLLOW_SUB: String get() = tr(R.string.about_follow_sub, OrbitLinks.X_HANDLE)

    val DIAGNOSTICS: String get() = tr(R.string.diagnostics_copy)
    val DIAGNOSTICS_SUB: String get() = tr(R.string.diagnostics_copy_sub)
    val DIAGNOSTICS_TITLE: String get() = tr(R.string.diagnostics_title)
    val DIAGNOSTICS_NOTE: String get() = tr(R.string.diagnostics_note)
    val DIAGNOSTICS_COPY: String get() = tr(R.string.diagnostics_copy_button)
    val DIAGNOSTICS_SHARE: String get() = tr(R.string.diagnostics_share)
    val DIAGNOSTICS_COPIED: String get() = tr(R.string.diagnostics_copied)
    val DIAGNOSTICS_LOADING: String get() = tr(R.string.diagnostics_loading)

    val REPO: String get() = tr(R.string.about_repo)
    val REPO_SUB: String get() = tr(R.string.about_repo_sub, OrbitLinks.REPO_LABEL)
    val GUIDE: String get() = tr(R.string.about_guide)
    val GUIDE_SUB: String get() = tr(R.string.about_guide_sub)

    val DATA_NOTE: String get() = tr(R.string.about_data_note)
    val LICENSE_LINK: String get() = tr(R.string.about_license_link)
    val AUTHOR: String get() = tr(R.string.about_author)
    val LICENSE_TITLE: String get() = tr(R.string.about_license_title)

    val UPDATE_DOWNLOAD: String get() = tr(R.string.about_update_download)
    val UPDATE_LATER: String get() = tr(R.string.about_update_later)
    val NO_BROWSER: String get() = tr(R.string.about_no_browser)

    fun version(versionName: String): String = tr(R.string.about_version, versionName)

    fun buildLabel(build: String): String = tr(R.string.about_build, build)

    fun available(version: String): String = tr(R.string.about_available, version)
    fun updateTitle(version: String): String = tr(R.string.about_update_title, version)

    /** \u300c\u5f53\u524d 0.1.0 Beta · 2026-11-05 \u53d1\u5e03\u300d;\u4e0d\u77e5\u9053\u53d1\u5e03\u65e5\u671f\u65f6\u53ea\u5199\u5f53\u524d\u7248\u672c\u3002 */
    fun updateSub(current: String, beta: Boolean, date: String?): String =
        tr(R.string.about_current, current + if (beta) " $BETA" else "") + (date?.let { tr(R.string.about_released_on, it) } ?: "")

    /** \u300c\u68c0\u67e5\u66f4\u65b0\u300d\u4e00\u884c\u53f3\u8fb9:\u6b63\u5728\u67e5\u8f6c\u5708,\u6709\u65b0\u7248\u5199\u7248\u672c\u53f7\u5e26\u7ea2\u70b9,\u67e5\u8fc7\u4e00\u6b21\u5199\u7ed3\u679c;\u4ece\u6ca1\u67e5\u8fc7\u4ec0\u4e48\u90fd\u4e0d\u5199\u3002 */
    data class CheckValue(val text: String?, val dot: Boolean = false, val spinner: Boolean = false, val highlight: Boolean = false)

    fun checkValue(s: UpdateState): CheckValue = when {
        s.status == CheckStatus.Checking -> CheckValue(null, spinner = true)
        s.update != null -> CheckValue(available(s.update.version), dot = true, highlight = true)
        s.status == CheckStatus.Failed -> CheckValue(OFFLINE)
        s.latest != null -> CheckValue(UP_TO_DATE)
        else -> CheckValue(null)
    }

    /** \u8bbe\u7f6e\u9996\u9875\u300c\u5173\u4e8e Orbit\u300d\u4e00\u884c\u53f3\u8fb9:\u6709\u65b0\u7248\u5199\u300cx \u53ef\u66f4\u65b0\u300d\u5e26\u7ea2\u70b9,\u4e0d\u7136\u5199\u5f53\u524d\u7248\u672c\u53f7\u3002 */
    fun settingsValue(updateVersion: String?, versionName: String): CheckValue =
        if (updateVersion != null) CheckValue(available(updateVersion), dot = true, highlight = true)
        else CheckValue(versionName.takeIf { it.isNotEmpty() })

    /** \u4fa7\u680f\u300c\u5173\u4e8e Orbit\u300d\u4e0a\u7684\u7ea2\u70b9\u3002 */
    fun drawerDot(s: UpdateState): Boolean = s.hasUpdate
}
