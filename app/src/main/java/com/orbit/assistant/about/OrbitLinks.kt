package com.orbit.assistant.about

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import java.net.URLEncoder

/** Orbit \u5bf9\u5916\u7684\u5730\u5740\u90fd\u5728\u8fd9\u91cc:\u4ed3\u5e93\u3001\u95ee\u9898\u3001\u68c0\u67e5\u66f4\u65b0\u7528\u7684\u4e24\u4e2a\u6765\u6e90\u3002\u6362\u5730\u5740\u53ea\u6539\u8fd9\u4e00\u5904\u3002 */
object OrbitLinks {
    const val REPO = "https://github.com/mikey21-web/ORBIT"
    const val REPO_LABEL = "github.com/mikey21-web/ORBIT"
    const val README = "$REPO#readme"
    const val RELEASES = "$REPO/releases"
    const val NEW_ISSUE = "$REPO/issues/new"
    const val X = "https://x.com/orbit"
    const val X_HANDLE = "@orbit"
    /** \u68c0\u67e5\u66f4\u65b0\u53ea\u95ee GitHub \u53d1\u5e03\u9875(\u4e0d\u767b\u5f55,\u6bcf\u5c0f\u65f6\u6709\u6b21\u6570\u9650\u5236)\u3002 */
    const val LATEST_RELEASE_API = "https://api.github.com/repos/mikey21-web/ORBIT/releases/latest"

    /** \u53cd\u9988\u65f6\u9884\u5148\u586b\u8fdb\u95ee\u9898\u6a21\u677f\u7684\u8bbe\u5907\u4e0e\u7248\u672c\u4fe1\u606f\u3002 */
    data class Device(
        val manufacturer: String,
        val model: String,
        val androidRelease: String,
        val sdk: Int,
        val versionName: String,
        val build: String,
    )

    /** \u9884\u5148\u586b\u597d\u7684\u95ee\u9898\u6b63\u6587:\u673a\u578b\u3001\u5b89\u5353\u7248\u672c\u3001Orbit \u7248\u672c\u4e09\u884c,\u4e0b\u9762\u7559\u7a7a\u51e0\u6bb5\u7ed9\u7528\u6237\u5199\u3002 */
    fun issueBody(d: Device): String {
        val model = if (d.model.startsWith(d.manufacturer, ignoreCase = true)) d.model else "${d.manufacturer} ${d.model}"
        return buildString {
            append(tr(R.string.issue_body, model.trim(), d.androidRelease, d.sdk, d.versionName, d.build))
        }
    }

    /** \u65b0\u5efa\u95ee\u9898\u7684\u5730\u5740,\u6807\u9898\u7559\u7a7a\u3001\u6b63\u6587\u9884\u5148\u586b\u597d;\u53c2\u6570\u6309 URL \u7f16\u7801(\u7a7a\u683c\u5199\u6210 %20)\u3002 */
    fun issueUrl(d: Device): String = "$NEW_ISSUE?title=&body=${encode(issueBody(d))}"

    private fun encode(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
}
