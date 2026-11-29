package com.orbit.assistant.core.export

import java.io.InputStream

/** \u5feb\u7167\u8f93\u5165:app \u4fa7\u628a\u5bf9\u8bdd\u6587\u4ef6\u3001\u8fd0\u884c\u8bb0\u5f55\u548c\u5de5\u4f5c\u533a\u8d44\u4ea7\u6620\u5c04\u6210\u8fd9\u51e0\u7c7b\u8bb0\u5f55\u3002 */
interface ExportSource {
    suspend fun turns(conversationId: String): List<ExportTurnRecord>
    suspend fun run(runId: String): ExportRunRecord?
    suspend fun resolve(request: AssetRequest): ExportAsset?
}

data class ExportTurnRecord(
    val index: Int,
    val userText: String,
    val outcome: String,
    val status: String,
    val note: String? = null,
    val unconfirmed: List<String> = emptyList(),
    val runId: String? = null,
    val atMs: Long? = null,
    val steers: List<String> = emptyList(),
    val interruptedReplies: List<String> = emptyList(),
    val finishedReplies: List<String> = emptyList(),
    val files: List<ExportFileRef> = emptyList(),
)

data class ExportRunRecord(
    val model: String,
    val startedAtMs: Long,
    val steps: List<ToolStep>,
)

/** \u6e32\u67d3\u65f6\u6309\u9700\u6253\u5f00\u8d44\u4ea7\u5b57\u8282;core \u6d4b\u8bd5\u7528\u5185\u5b58\u5b9e\u73b0\u3002 */
interface ExportAssetReader {
    suspend fun open(asset: ExportAsset): InputStream?
}
