package com.orbit.assistant.chat

import com.orbit.assistant.core.agent.AttachmentLines
import com.orbit.assistant.core.agent.QuoteMessage
import com.orbit.assistant.core.agent.AttachedPage

/** \u5df2\u4fdd\u5b58\u6d88\u606f\u91cc\u7684\u6587\u4ef6\u8bb0\u5f55\u3002\u53ea\u8bfb\u5bf9\u8bdd\uff0c\u4e0d\u68c0\u67e5\u6587\u4ef6\u662f\u5426\u4ecd\u53ef\u6253\u5f00\u3002 */
class FileLibrary(private val conversations: ConversationStore) {
    /** \u6bcf\u6b21\u91cd\u65b0\u8bfb\u53d6\uff1b\u8c03\u7528\u65b9\u53ef\u7ed3\u5408 ConversationStore.changes \u5728\u540e\u53f0\u5237\u65b0\u3002 */
    fun list(): List<LibraryFile> = snapshot().files

    /** \u8fd4\u56de\u5df2\u8bfb\u51fa\u7684\u6587\u4ef6\uff0c\u5e76\u6807\u8bb0\u76ee\u5f55\u6216\u4efb\u4e00\u5bf9\u8bdd\u662f\u5426\u8bfb\u53d6\u5931\u8d25\uff1b\u53ef\u518d\u6b21\u8c03\u7528\u91cd\u8bd5\u3002 */
    fun snapshot(): FileLibrarySnapshot {
        val recordsSnapshot = conversations.allRecords()
        val result = mutableListOf<LibraryFile>()
        val outputsByUri = mutableMapOf<String, Int>()
        val inputsByPath = mutableMapOf<Pair<String, String>, Int>()
        for ((conversationId, records) in recordsSnapshot.conversations) {
            records.forEachIndexed { turnIndex, (turn, files) ->
                val source = FileSource(conversationId, turnIndex, turn.runId, turn.atMs)
                val messages = listOf(turn.userText) + turn.steers
                messages.forEachIndexed { messageIndex, text ->
                    val messageSource = source.copy(steerIndex = if (messageIndex == 0) null else messageIndex - 1)
                    AttachmentLines.parse(QuoteMessage.words(AttachedPage.words(text))).files.distinct().forEach { (path, size) ->
                        val occurrence = InputFileSource(messageSource, size)
                        val key = conversationId to path
                        val index = inputsByPath[key]
                        if (index == null) {
                            inputsByPath[key] = result.size
                            result += LibraryFile.Input(path, listOf(occurrence))
                        } else {
                            val existing = result[index] as LibraryFile.Input
                            result[index] = existing.copy(sources = existing.sources + occurrence)
                        }
                    }
                }
                files.forEach { file ->
                    val occurrence = SharedFileSource(source, file)
                    // \u7a7a URI \u65e0\u6cd5\u8bc1\u660e\u662f\u540c\u4e00\u4e2a\u6587\u4ef6\uff1b\u6587\u4ef6\u540d\u3001\u8def\u5f84\u548c\u6458\u8981\u4e5f\u4e0d\u7528\u4e8e\u63a8\u65ad\u8eab\u4efd\u3002
                    val uri = file.uri.takeIf { it.isNotBlank() }
                    val index = uri?.let { outputsByUri[it] }
                    if (index == null) {
                        if (uri != null) outputsByUri[uri] = result.size
                        result += LibraryFile.Output(listOf(occurrence))
                    } else {
                        val existing = result[index] as LibraryFile.Output
                        result[index] = existing.copy(sources = existing.sources + occurrence)
                    }
                }
            }
        }
        return FileLibrarySnapshot(result, recordsSnapshot.hasReadFailures)
    }
}

data class FileLibrarySnapshot(val files: List<LibraryFile>, val hasReadFailures: Boolean)

/** turnIndex \u548c steerIndex \u4ece\u96f6\u5f00\u59cb\uff1bsteerIndex \u4e3a null \u8868\u793a\u8be5\u8f6e\u7684\u9996\u6761\u7528\u6237\u6d88\u606f\u3002 */
data class FileSource(
    val conversationId: String,
    val turnIndex: Int,
    val runId: String?,
    val atMs: Long?,
    val steerIndex: Int? = null,
)

data class InputFileSource(val source: FileSource, val sizeLabel: String)
data class SharedFileSource(val source: FileSource, val file: SharedFile)

sealed interface LibraryFile {
    /** \u540c\u4e00\u5bf9\u8bdd\u7684\u76f8\u540c\u8def\u5f84\u805a\u5408\uff1b\u8def\u5f84\u53ef\u80fd\u88ab\u8986\u76d6\uff0c\u4e0d\u8868\u793a\u5404\u6b21\u5185\u5bb9\u76f8\u540c\u3002 */
    data class Input(val path: String, val sources: List<InputFileSource>) : LibraryFile {
        val name: String get() = path.substringAfterLast('/')
        val latestAtMs: Long? get() = sources.mapNotNull { it.source.atMs }.maxOrNull()
    }

    /** \u76f8\u540c\u975e\u7a7a URI \u7684\u4ea7\u7269\u5408\u5e76\uff1b\u6bcf\u6761\u6765\u6e90\u4fdd\u7559\u5f53\u65f6\u8bb0\u5f55\u7684\u5b8c\u6574\u5143\u6570\u636e\u3002 */
    data class Output(val sources: List<SharedFileSource>) : LibraryFile {
        val latestAtMs: Long? get() = sources.mapNotNull { it.source.atMs }.maxOrNull()
    }
}
