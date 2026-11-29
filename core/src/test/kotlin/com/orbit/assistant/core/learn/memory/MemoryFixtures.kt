package com.orbit.assistant.core.learn.memory

private var fixtureSeq = 0

internal fun mem(
    content: String,
    kind: MemoryKind = MemoryKind.fact,
    keywords: List<String> = emptyList(),
    status: MemoryStatus = MemoryStatus.active,
    pinned: Boolean = false,
    id: String = "m${++fixtureSeq}",
) = MemoryItem(
    id = id, kind = kind, content = content, keywords = keywords,
    source = MemorySource(type = "manual", atMs = 0L), status = status, pinned = pinned,
    createdAt = 0L, updatedAt = 0L,
)

/** \u4e92\u4e0d\u76f8\u5173\u7684\u586b\u5145\u6761\u76ee,\u8ba9\u68c0\u7d22\u7684 IDF \u63a5\u8fd1\u771f\u5b9e\u89c4\u6a21\u3002 */
internal fun distractors(n: Int) = (1..n).map { mem("\u65e0\u5173\u4e8b\u5b9e\u7b2c${it}\u6761:\u7528\u6237\u5468${it % 7}\u53bb\u5065\u8eab\u623f\u953b\u70bc\u8eab\u4f53") }
