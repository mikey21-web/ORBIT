package com.orbit.assistant.files.ui

import com.orbit.assistant.chat.FileSource
import com.orbit.assistant.chat.SharedFile

/** \u6587\u4ef6\u5e93\u591a\u9009:key \u53ea\u7531\u6765\u6e90\u8eab\u4efd\u51b3\u5b9a,\u5237\u65b0\u7d22\u5f15\u540e\u4ecd\u80fd\u5bf9\u4e0a\u3002 */
internal object LibrarySelection {
    fun inputKey(conversationId: String, path: String): String = "in:$conversationId:$path"

    /** \u6709 URI \u7684\u4ea7\u7269\u6309 URI \u5408\u5e76;\u6ca1\u6709 URI \u7684\u53ea\u80fd\u7528\u6765\u6e90\u4f4d\u7f6e\u533a\u5206\u3002 */
    fun outputKey(file: SharedFile, source: FileSource): String =
        if (file.uri.isNotBlank()) "out:uri:${file.uri}"
        else "out:src:${source.conversationId}:${source.turnIndex}:${source.runId}:${source.steerIndex}:${file.savedAs}:${file.size}"

    fun toggle(selected: Set<String>, key: String): Set<String> =
        if (key in selected) selected - key else selected + key

    /** \u5168\u9009\u53ea\u4f5c\u7528\u4e8e\u5f53\u524d\u7b5b\u9009\u51fa\u6765\u7684\u884c;\u8fd9\u4e9b\u884c\u90fd\u9009\u7740\u65f6\u53d6\u6d88\u5b83\u4eec\u3002 */
    fun toggleAll(selected: Set<String>, visible: List<String>): Set<String> {
        val keys = visible.toSet()
        return if (keys.isNotEmpty() && keys.all { it in selected }) selected - keys else selected + keys
    }

    /** \u5237\u65b0\u540e\u53bb\u6389\u5df2\u7ecf\u4e0d\u5b58\u5728\u7684\u884c\u3002 */
    fun prune(selected: Collection<String>, valid: Collection<String>): Set<String> {
        val keys = valid.toSet()
        return selected.filterTo(mutableSetOf()) { it in keys }
    }
}
