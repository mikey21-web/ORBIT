package com.orbit.assistant.core.selfcheck

import java.net.URLEncoder
import java.util.Locale

/**
 * \u628a\u4e00\u6b21\u81ea\u68c0\u5199\u6210\u7eaf\u6587\u5b57\u62a5\u544a:\u62ac\u5934\u662f\u7248\u672c\u548c\u8bbe\u5907\u4e8b\u5b9e,\u4e0b\u9762\u6bcf\u9879\u4e00\u884c\u300c\u7f16\u53f7 \u540d\u5b57: \u7ed3\u8bba — \u4e8b\u5b9e\u300d,\u82f1\u6587\u952e,\u8c01\u90fd\u770b\u5f97\u61c2\u3002
 * \u53ea\u5199 [DeviceFacts] \u548c\u5404\u9879\u7684 [CheckResult.detail],\u4e0d\u5199\u8d26\u53f7\u3001App \u5217\u8868\u3001\u7528\u6237\u7684\u5185\u5bb9\u3001\u5e8f\u5217\u53f7;
 * \u6700\u540e\u6574\u6bb5\u4ea4\u7ed9 [sanitize](App \u91cc\u662f\u300c\u590d\u5236\u8bca\u65ad\u4fe1\u606f\u300d\u90a3\u4e00\u5957\u8131\u654f),\u6bcf\u4e00\u9879\u7684\u4e8b\u5b9e\u5148\u538b\u6210\u4e00\u884c\u3001\u622a\u77ed\u3002
 */
object SelfCheckReport {
    const val HEADER = "Orbit self-check"
    private const val MAX_DETAIL = 200

    fun render(state: SelfCheckState, sanitize: (String) -> String = { it }): String = sanitize(buildString {
        val f = state.facts
        appendLine("$HEADER ${f?.appVersion ?: "?"} (build ${f?.appBuild ?: "?"})")
        if (f != null) {
            appendLine("Device: ${f.modelName}, Android ${f.androidRelease} (SDK ${f.sdk}), ${f.abis.firstOrNull() ?: "unknown ABI"}, RAM ${gb(f.ramBytes)}, ${f.screenWidth}x${f.screenHeight}")
            appendLine("Wireless debugging: ${when (f.wirelessDebugging) { true -> "present"; false -> "missing"; null -> "unknown" }}")
            f.developerOptionsPage?.let { appendLine("Developer options page: ${if (it) "present" else "missing"}") }
            if (f.phoneControlUnavailable) appendLine("Phone control: unavailable in this environment")
        } else {
            appendLine("Device: unknown")
        }
        appendLine(summary(state))
        appendLine()
        for (r in state.results) appendLine(line(r))
    }.trimEnd() + "\n")

    /** \u4e00\u9879\u4e00\u884c:`8 stays alive: FAIL — frames stopped after 6 s`\u3002 */
    fun line(r: CheckResult): String {
        val detail = oneLine(r.detail)
        return "${r.check.number} ${r.check.key}: ${label(r.status)}" + if (detail.isEmpty()) "" else " — $detail"
    }

    fun label(s: CheckStatus): String = when (s) {
        CheckStatus.Pending -> "PENDING"
        CheckStatus.Running -> "RUNNING"
        CheckStatus.Pass -> "PASS"
        CheckStatus.Partial -> "PARTIAL"
        CheckStatus.Fail -> "FAIL"
        CheckStatus.Skipped -> "SKIPPED"
    }

    private fun summary(s: SelfCheckState): String {
        val n = s.results.groupingBy { it.status }.eachCount()
        fun c(st: CheckStatus) = n[st] ?: 0
        val counts = "${c(CheckStatus.Pass)} pass, ${c(CheckStatus.Partial)} partial, ${c(CheckStatus.Fail)} fail, ${c(CheckStatus.Skipped)} skipped"
        val secs = (s.elapsedMs + 500) / 1000
        return if (s.phase == SelfCheckState.Phase.Cancelled) "Result: cancelled after $secs s; $counts" else "Result: $counts in $secs s"
    }

    private fun oneLine(s: String): String {
        val flat = s.replace(Regex("\\s+"), " ").trim()
        return if (flat.length <= MAX_DETAIL) flat else flat.take(MAX_DETAIL - 1) + "…"
    }

    private fun gb(bytes: Long): String =
        if (bytes <= 0) "unknown" else String.format(Locale.ROOT, "%.1f GB", bytes / (1024.0 * 1024 * 1024))

    /** \u53cd\u9988\u95ee\u9898\u7684\u6807\u9898:`[\u517c\u5bb9\u6027] Android <\u7248\u672c> <\u578b\u53f7>`,\u578b\u53f7\u5c31\u662f\u7cfb\u7edf\u7ed9\u7684\u90a3\u4e2a(\u4e0d\u53e6\u52a0\u5382\u5546\u540d)\u3002 */
    fun issueTitle(f: DeviceFacts?): String =
        if (f == null) "[\u517c\u5bb9\u6027]" else "[\u517c\u5bb9\u6027] Android ${f.androidRelease} ${f.model.trim()}".trim()

    /**
     * \u65b0\u5efa\u95ee\u9898\u7684\u5730\u5740:\u9009\u597d\u8bbe\u5907\u53cd\u9988\u7684\u6a21\u677f,\u53ea\u9884\u586b\u6807\u9898\u3002\u62a5\u544a\u592a\u957f,\u4e0d\u653e\u8fdb\u5730\u5740\u91cc(\u5730\u5740\u6709\u957f\u5ea6\u4e0a\u9650),\u7531\u7528\u6237\u7c98\u8d34\u3002
     * [newIssue] \u662f\u4ed3\u5e93\u7684\u65b0\u5efa\u95ee\u9898\u5730\u5740\u3002
     */
    fun issueUrl(newIssue: String, f: DeviceFacts?): String =
        "$newIssue?template=$ISSUE_TEMPLATE&title=${encode(issueTitle(f))}"

    const val ISSUE_TEMPLATE = "device-report.yml"

    private fun encode(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
}
