package com.orbit.assistant.core.export

/**
 * \u5bfc\u51fa\u6587\u6863\u91cc\u7ed9\u4eba\u770b\u7684\u6587\u5b57\u3002core \u53d6\u4e0d\u5230 Android \u8d44\u6e90,\u7531 app \u7528\u5f53\u524d\u8bed\u8a00\u6784\u9020\u540e\u4f20\u8fdb\u6765;
 * JSON \u540e\u7aef\u5c3d\u91cf\u4e0d\u7528\u8fd9\u4e9b\u6807\u7b7e,\u4fdd\u6301\u673a\u5668\u53ef\u8bfb\u7684\u7a33\u5b9a\u82f1\u6587\u952e\u3002
 */
data class ExportLabels(
    val user: String,
    val orbit: String,
    val steer: String,
    val answer: String,
    val toolSteps: String,
    val attachments: String,
    val screens: String,
    val files: String,
    val quote: String,
    val page: String,
    val exportedAt: String,
    val model: String,
    val unknown: String,
    val warnings: String,
    val truncated: String,
    val missingAsset: String,
    val tooLarge: String,
    val runRecordMissing: String,
    val unverified: String,
    val notDone: String,
    val cancelled: String,
    val toolError: String,
    val step: String,
) {
    companion object {
        /** \u6d4b\u8bd5\u548c\u6ca1\u6709\u672c\u5730\u5316\u65f6\u7684\u82f1\u6587\u515c\u5e95\u3002 */
        val English = ExportLabels(
            user = "User", orbit = "Orbit", steer = "Message during the task", answer = "Answer",
            toolSteps = "Tool steps", attachments = "Attachments", screens = "Screenshots", files = "Files",
            quote = "Quoted", page = "From page", exportedAt = "Exported", model = "Model", unknown = "Unknown",
            warnings = "Warnings", truncated = "truncated, original length %d", missingAsset = "Missing: %s", tooLarge = "Too large: %s", runRecordMissing = "Run record no longer available",
            unverified = "Not verified: %s", notDone = "Not done: %s", cancelled = "Cancelled", toolError = "Error",
            step = "Step %d",
        )
    }
}
