package com.orbit.assistant.chat.ui

import com.orbit.assistant.core.workspace.SandboxPaths
import com.orbit.assistant.ui.MarkdownModel

/** \u628a\u56de\u590d\u91cc\u62bd\u51fa\u7684 `/workspace/...` \u5f15\u7528\u8f6c\u6210\u9644\u4ef6\u6e32\u67d3\u6a21\u578b(\u7167\u7247/\u6587\u4ef6\u5206\u597d,\u5927\u5c0f\u7559\u7a7a);\u8d8a\u754c(`..`)\u7684\u5f15\u7528\u4e22\u5f03\u3002 */
fun outputRefsParsed(answer: String): AttachmentMessage.Parsed {
    val items = MarkdownModel.workspaceRefs(answer)
        .filter { SandboxPaths.normalize(it) != null }
        .map { AttachmentMessage.Item(it, size = "") }
    return AttachmentMessage.Parsed(photos = items.filter { it.photo }, files = items.filterNot { it.photo }, words = "")
}
