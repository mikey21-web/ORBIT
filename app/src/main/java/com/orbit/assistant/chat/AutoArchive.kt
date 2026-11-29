package com.orbit.assistant.chat

/**
 * \u81ea\u52a8\u5f52\u6863:\u592a\u4e45\u6ca1\u6709\u65b0\u6d88\u606f\u7684\u5bf9\u8bdd\u6536\u8fdb\u5f52\u6863(\u548c\u624b\u52a8\u5f52\u6863\u4e00\u6837,\u968f\u65f6\u80fd\u5728\u5f52\u6863\u89c6\u56fe\u91cc\u6062\u590d)\u3002
 * \u9ed8\u8ba4\u5173\u95ed,\u5929\u6570\u5728 \u8bbe\u7f6e › \u6211\u7684\u6570\u636e › \u81ea\u52a8\u5f52\u6863\u5bf9\u8bdd \u91cc\u9009\u3002
 */
object AutoArchive {
    /** \u53ef\u9009\u7684\u300c\u591a\u4e45\u6ca1\u65b0\u6d88\u606f\u5c31\u5f52\u6863\u300d\u5929\u6570;0 \u8868\u793a\u5173\u95ed\u3002 */
    val DAYS = listOf(0, 7, 30, 90, 180)

    /** \u591a\u4e45\u6ca1\u65b0\u6d88\u606f\u7b97\u300c\u592a\u4e45\u300d:\u4ece [days] \u5929\u524d\u8fd9\u4e00\u523b\u7b97\u8d77\u3002 */
    fun cutoff(days: Int, now: Long): Long = now - days * DAY_MS

    /**
     * \u4ece [all] \u91cc\u6311\u51fa\u8fd9\u6b21\u8be5\u5f52\u6863\u7684:\u8fd8\u6ca1\u5f52\u6863\u3001\u6ca1\u7f6e\u9876\u3001\u6700\u540e\u6539\u52a8\u65e9\u4e8e [cutoff],
     * \u800c\u4e14\u6700\u8fd1\u6ca1\u6709\u624b\u52a8\u53d6\u6d88\u5f52\u6863(\u624b\u52a8\u6062\u590d\u7684\u5bf9\u8bdd\u5728 [cutoff] \u4e4b\u524d\u6062\u590d\u7684\u624d\u7b97\u53c8\u9759\u4e0b\u6765\u4e86)\u3002
     * [keep] \u91cc\u7684\u4e0d\u52a8(\u5728\u8dd1\u7684\u4efb\u52a1\u3001\u7528\u6237\u6b64\u523b\u5728\u770b\u7684\u5bf9\u8bdd)\u3002
     */
    fun candidates(all: List<ConversationSummary>, cutoff: Long, keep: Set<String> = emptySet()): List<String> =
        all.asSequence()
            .filter { it.archivedAt == null && it.pinnedAt == null }
            .filter { it.updatedAt < cutoff }
            .filter { it.restoredAt == null || it.restoredAt < cutoff }
            .filter { it.id !in keep }
            .map { it.id }
            .toList()

    /**
     * \u6309\u8bbe\u7f6e\u8dd1\u4e00\u6b21,\u8fd4\u56de\u5f52\u6863\u4e86\u51e0\u4e2a\u3002\u6309\u6d88\u606f\u65f6\u95f4\u5224\u65ad\uff1b\u7f3a\u5c11\u65f6\u95f4\u7684\u65e7\u8bb0\u5f55\u56de\u9000\u5230\u6587\u4ef6\u65f6\u95f4;
     * \u4e4b\u540e\u518d\u6709\u65b0\u7684\u4e00\u8f6e\u5199\u8fdb\u6765,\u548c\u624b\u52a8\u5f52\u6863\u4e00\u6837\u4f1a\u81ea\u52a8\u53d6\u6d88\u5f52\u6863(\u89c1 [ConversationStore.append])\u3002
     */
    fun run(
        store: ConversationStore,
        days: Int,
        running: Collection<String> = emptyList(),
        currentId: String? = null,
        now: Long = System.currentTimeMillis(),
        isRunning: (String) -> Boolean = { false },
    ): Int {
        if (days <= 0) return 0
        val keep = running.toSet() + listOfNotNull(currentId)
        val cutoff = cutoff(days, now)
        return store.autoArchiveCandidates().asSequence()
            .filter { it.id !in keep }
            .count { store.archiveIfStillEligible(it, cutoff, at = now, isRunning = isRunning) }
    }

    private const val DAY_MS = 24L * 60 * 60 * 1000
}
