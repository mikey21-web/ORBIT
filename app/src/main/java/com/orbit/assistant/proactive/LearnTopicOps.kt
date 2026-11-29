package com.orbit.assistant.proactive

import com.orbit.assistant.core.proactive.ContactPool
import com.orbit.assistant.core.proactive.ContactRelation
import com.orbit.assistant.core.proactive.DigestPool
import com.orbit.assistant.core.proactive.SpanKind
import com.orbit.assistant.core.proactive.TopicPool
import kotlinx.coroutines.CancellationException
import com.orbit.assistant.proactive.LearnRunner.Companion.PURGE_SENSITIVE
import com.orbit.assistant.proactive.LearnRunner.Companion.MARK_ALL
import com.orbit.assistant.proactive.LearnRunner.Companion.MARK_TOPIC
import com.orbit.assistant.proactive.LearnRunner.Companion.MARK_CONTACT
import com.orbit.assistant.proactive.LearnRunner.Companion.MARK_MERGE
import com.orbit.assistant.proactive.LearnRunner.Companion.MERGE_INTO
import com.orbit.assistant.proactive.LearnRunner.Companion.MARK_NOTE
import com.orbit.assistant.proactive.LearnRunner.Companion.MARK_DAY
import com.orbit.assistant.proactive.LearnRunner.Companion.MARK_WEEK
import com.orbit.assistant.proactive.LearnRunner.Companion.MARK_MONTH

// \u5b66\u4e60:\u4e3b\u9898\u4e0e\u8054\u7cfb\u4eba\u7684\u5220\u6539\u5408\u5e76\u3001\u6e05\u9664\u4e0e\u5220\u9664\u8bb0\u5f55
internal fun LearnRunner.deleteTopic(id: String) {
    val p = loadedPool() ?: return
    if (p.delete(id)) {
        // \u5148\u8bb0\u4e0b\u6765\u518d\u5b58:\u6ca1\u5b58\u4e0a\u3001\u8fdb\u7a0b\u53c8\u6ca1\u4e86\u7684,\u4e0b\u6b21\u8bfb\u51fa\u6765\u65f6\u8865\u505a(\u89c1 [LearnPurges])
        val mark = MARK_TOPIC + id
        purges.topicPurges = purges.topicPurges - mark + mark
        topicPurgesApplied = topicPurgesApplied + mark
        topicsGone(setOf(id))
        save(p)
        dropBroken()
    }
}

/**
 * \u628a\u8bdd\u9898 [fromId] \u5e76\u8fdb [intoId](\u7528\u6237\u5728\u8bdd\u9898\u9875\u4e0a\u505a\u7684;\u89c4\u5219\u89c1 [TopicPool.merge]):\u4e8b\u4ef6\u4e0a\u3001\u8054\u7cfb\u4eba\u4e0a\u6307\u7740 [fromId] \u7684\u6539\u6307 [intoId]\u3002
 * \u4e0d\u8d70\u5220\u9664\u90a3\u6761\u8def:\u5e76\u6389\u7684\u540d\u5b57\u4e0d\u8fdb\u300c\u4e0d\u518d\u8bb0\u5f55\u300d,\u8fde\u63a5\u4e5f\u4e0d\u4e22\u3002
 *
 * \u548c\u5220\u9664\u4e00\u6837\u5148\u8bb0\u4e0b\u6765\u518d\u5b58(\u89c1 [LearnPurges]),\u5b58\u4e0a\u4e86\u624d\u5212\u6389;\u6ca1\u5b58\u4e0a\u3001\u8fdb\u7a0b\u53c8\u6ca1\u4e86\u7684,\u4e0b\u6b21\u8bfb\u51fa\u6765\u65f6\u7167\u8bb0\u4e0b\u7684\u5148\u540e\u8865\u505a:
 * - \u8bdd\u9898\u90a3\u4efd:\u4e0d\u8865\u505a\u7684\u8bdd,\u6587\u4ef6\u91cc\u4e24\u4e2a\u8bdd\u9898\u90fd\u8fd8\u5728\u3002\u7528\u6237\u5e76\u5b8c\u63a5\u7740\u628a\u5e76\u597d\u7684\u90a3\u4e2a\u5220\u4e86(\u5220\u9664\u662f\u8bb0\u7740\u7684\u3001\u4f1a\u8865\u505a),
 *   \u8865\u505a\u65f6\u6587\u4ef6\u91cc\u6ca1\u6709\u8fd9\u6b21\u5408\u5e76,\u5e76\u6389\u7684\u90a3\u4e2a\u5c31\u5e26\u7740\u5b83\u7684\u8bc1\u636e\u56de\u6765\u4e86,\u540d\u5b57\u4e5f\u4e0d\u5728\u300c\u4e0d\u518d\u8bb0\u5f55\u300d\u91cc\u3002
 * - \u8054\u7cfb\u4eba\u90a3\u4efd:\u8fd9\u4f1a\u513f\u8bfb\u4e0d\u51fa\u6765\u3001\u6216\u6539\u4e86\u6ca1\u5b58\u4e0a\u7684,\u6587\u4ef6\u91cc\u8fde\u7740\u7684\u8fd8\u662f\u5e76\u6389\u7684\u90a3\u4e2a id;\u7b49\u8bdd\u9898\u90a3\u4efd\u5b58\u4e0a\u4e86,
 *   \u4e0b\u6b21\u6574\u7406\u5c31\u628a\u8fd9\u4e9b\u8fde\u63a5\u5f53\u6210\u6307\u7740\u7a7a\u5904\u7684\u53bb\u6389\u4e86\u3002
 * \u8fd9\u4e00\u7b14\u4e24\u4efd\u4e00\u6b21\u8bb0\u4e0a([LearnPurges.addToTopicsAndContacts]):\u53ea\u8bb0\u4e0a\u8bdd\u9898\u90a3\u4e00\u534a\u7684\u8bdd,\u8865\u505a\u65f6\u8054\u7cfb\u4eba\u4e0a\u7684\u8fde\u63a5\u5c31\u4e22\u4e86\u3002
 *
 * \u8bb0\u53f7\u91cc\u53ea\u6709\u4e24\u4e2a id,\u8865\u505a\u65f6\u4e24\u4e2a\u8bdd\u9898\u90fd\u5f97\u5728\u6587\u4ef6\u91cc\u3002\u6709\u4e00\u4e2a\u8fd8\u4e0d\u5728\u6587\u4ef6\u91cc(\u521a\u5f52\u7eb3\u51fa\u6765\u3001\u6ca1\u5b58\u4e0a\u7684)\u65f6\u5148\u5b58\u4e00\u6b21,\u8fd8\u5b58\u4e0d\u4e0a\u5c31\u4e0d\u5e76——
 * \u5e76\u4e86\u4e5f\u8bb0\u4e0d\u4f4f:\u8fdb\u7a0b\u4e00\u6ca1,\u76ee\u6807\u4e0d\u5728\u6587\u4ef6\u91cc,\u8fd9\u6b21\u5408\u5e76\u8865\u4e0d\u56de\u6765,\u5e76\u6389\u7684\u90a3\u4e2a\u53c8\u56de\u6765\u4e86\u3002\u5408\u5e76\u5206\u4e0d\u5f00,\u5b58\u4e0d\u4e0b\u7684\u65f6\u5019\u5b81\u53ef\u4e0d\u505a\u3002
 *
 * \u5148\u5b58\u8054\u7cfb\u4eba\u518d\u5b58\u8bdd\u9898:\u4e2d\u9014\u8fdb\u7a0b\u6ca1\u4e86,\u8054\u7cfb\u4eba\u4e0a\u8fde\u7740\u7684\u662f\u8fd8\u5728\u7684\u90a3\u4e2a\u8bdd\u9898\u3002
 */
internal fun LearnRunner.mergeTopic(fromId: String, intoId: String) {
    val p = loadedPool() ?: return
    if (p[fromId] == null || p[intoId] == null || fromId == intoId) return
    if ((fromId !in savedTopics || intoId !in savedTopics) && !save(p)) {
        log("learn merge not done: topic not saved")
        return
    }
    if (!p.merge(fromId, intoId)) return
    val mark = MARK_MERGE + fromId + MERGE_INTO + intoId
    purges.addToTopicsAndContacts(mark)
    topicPurgesApplied = topicPurgesApplied + mark
    buffer.remapTopic(fromId, intoId)
    val c = contactPool
    if (c == null) {
        // \u8054\u7cfb\u4eba\u8fd8\u6ca1\u8bfb\u51fa\u6765:\u8bfb\u51fa\u6765\u7684\u90a3\u4e00\u523b\u628a\u8bb0\u7740\u7684(\u8fde\u540c\u8fd9\u4e00\u9879)\u505a\u6389;\u8bfb\u4e0d\u51fa\u6765\u5c31\u7559\u5230\u8bfb\u5f97\u51fa\u6765\u65f6
        loadedContacts()
    } else {
        c.remapTopic(fromId, intoId)
        contactPurgesApplied = contactPurgesApplied + mark
        saveContacts(c)
    }
    save(p)
}

/** \u8bb0\u7740\u7684\u4e00\u6b21\u5408\u5e76:\u5e76\u6389\u7684\u8bdd\u9898 id\u3001\u5e76\u8fdb\u53bb\u7684 id;\u4e0d\u662f\u5408\u5e76\u7684\u8bb0\u53f7\u3001\u5199\u5f97\u4e0d\u5bf9\u7684\u4e3a null\u3002 */
internal fun LearnRunner.mergeIn(mark: String): Pair<String, String>? {
    if (!mark.startsWith(MARK_MERGE)) return null
    val ids = mark.removePrefix(MARK_MERGE).split(MERGE_INTO)
    return if (ids.size == 2 && ids[0].isNotEmpty() && ids[1].isNotEmpty()) ids[0] to ids[1] else null
}

/**
 * \u6e05\u7a7a\u5168\u90e8:\u8bdd\u9898\u548c\u8054\u7cfb\u4eba(\u8054\u7cfb\u4eba\u4e0d\u8bb0\u8fdb\u300c\u4e0d\u518d\u8bb0\u5f55\u300d,\u662f\u91cd\u6765)\u3002\u54ea\u4e00\u4efd\u8bfb\u4e0d\u51fa\u6765,\u5c31\u628a\u5b83\u7684\u6587\u4ef6\u6574\u4efd\u5220\u6389:
 * \u6e05\u7a7a\u4e0d\u80fd\u56e0\u4e3a\u8bfb\u4e0d\u51fa\u6765\u5c31\u4ec0\u4e48\u90fd\u6ca1\u505a(\u8054\u7cfb\u4eba\u90a3\u4efd\u8fd9\u6837\u5220\u65f6,\u300c\u4e0d\u518d\u8bb0\u5f55\u300d\u7684\u540d\u5355\u4e5f\u6ca1\u4e86:\u8bfb\u4e0d\u51fa\u6765,\u7559\u4e0d\u4f4f)\u3002
 * \u8bfb\u5f97\u51fa\u6765\u7684\u7167\u5e38\u6e05\u3001\u5b58,\u53e6\u5b58\u7684\u65e7\u6587\u4ef6\u4e00\u5e76\u5220\u3002
 */
internal fun LearnRunner.clearAll() {
    // \u6b63\u5728\u53d1\u7684\u90a3\u4e00\u6279\u53d6\u6d88,\u7f13\u51b2\u91cc\u6ca1\u53d1\u7684\u4e5f\u6e05\u6389:\u4e0d\u7136\u56de\u590d\u56de\u6765\u53c8\u628a\u521a\u6e05\u7a7a\u7684\u52a0\u56de\u53bb,\u5269\u4e0b\u7684\u901a\u77e5\u6587\u5b57\u8fc7\u540e\u8fd8\u4f1a\u53d1\u7ed9\u6a21\u578b
    stopRequest()
    buffer.clear()
    val p = loadedPool()
    val topicsCleared: Boolean
    if (p != null) {
        topicsGone(p.all().map { it.id }.toSet())
        p.clear()
        // \u6e05\u7a7a\u4e86\u5374\u6ca1\u5b58\u4e0a:\u6587\u4ef6\u91cc\u8fd8\u662f\u65e7\u7684,\u4e0b\u6b21\u542f\u52a8\u53c8\u8bfb\u56de\u6765\u4e86\u3002\u90a3\u5c31\u628a\u6587\u4ef6\u5220\u6389
        topicsCleared = save(p) || wipe("topics") { store.wipe() }
    } else {
        topicsCleared = wipe("topics") { store.wipe() }
        pool = TopicPool()
        topicsFlow.value = emptyList()
        topicsBlockedFlow.value = 0
    }
    val c = loadedContacts()
    val contactsCleared: Boolean
    if (c != null) {
        // \u5185\u5b58\u91cc\u672c\u6765\u5c31\u662f\u7a7a\u7684\u4e5f\u7167\u5b58:\u53ef\u80fd\u662f\u4e4b\u524d\u5220\u4e86\u5374\u6ca1\u5b58\u4e0a,\u6587\u4ef6\u91cc\u8fd8\u662f\u65e7\u7684——\u8fd9\u65f6\u8df3\u8fc7\u4e0d\u5b58,
        // \u4e0b\u9762\u53c8\u628a\u8bb0\u7740\u7684\u5f85\u5220\u5212\u6389,\u65e7\u7684\u8054\u7cfb\u4eba\u4e0b\u6b21\u542f\u52a8\u5c31\u56de\u6765\u4e86
        c.clear()
        contactsCleared = saveContacts(c) || wipe("contacts") { contactStore.wipe() }
    } else {
        contactsCleared = wipe("contacts") { contactStore.wipe() }
        contactPool = ContactPool()
        contactsFlow.value = ContactsView()
    }
    dropBroken()
    // \u6e05\u7a7a\u4e86\u3001\u843d\u4e86\u76d8\u7684,\u6ca1\u6709\u8fd8\u8981\u8865\u505a\u7684\u5220\u9664\u3002\u65e2\u6ca1\u5b58\u4e0a\u4e5f\u6ca1\u5220\u6389\u7684(\u6587\u4ef6\u91cc\u8fd8\u662f\u65e7\u7684):\u8bb0\u4e00\u4e2a\u300c\u5168\u6e05\u300d,
    // \u5185\u5b58\u91cc\u5df2\u7ecf\u662f\u7a7a\u7684\u4e86,\u4e0b\u6b21\u5b58\u4e0a\u65f6\u5212\u6389;\u5728\u90a3\u4e4b\u524d\u8fdb\u7a0b\u6ca1\u4e86\u7684,\u4e0b\u6b21\u8bfb\u51fa\u6765\u65f6\u7167\u5b83\u6e05\u7a7a(\u89c1 purgeTopics\u3001purgeContacts)
    purges.topicPurges = if (topicsCleared) emptySet() else setOf(MARK_ALL)
    topicPurgesApplied = purges.topicPurges
    purges.contactPurges = if (contactsCleared) emptySet() else setOf(MARK_ALL)
    contactPurgesApplied = purges.contactPurges
    // \u901a\u77e5\u539f\u6587\u548c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u4e5f\u6e05\u6389(\u5220\u4e0d\u6389\u7684,\u5b83\u4eec\u5404\u81ea\u8bb0\u7740,\u89c1 dropJournal\u3001dropDigest)
    dropJournal()
    dropDigest()
    if (host != null) evaluate()
}

/** \u5173\u6389\u300c\u654f\u611f\u7c7b\u63a8\u65ad\u300d\u5e76\u9009\u4e86\u5220\u9664:\u5220\u6389\u6807\u4e86\u654f\u611f\u7684\u8bdd\u9898,\u53bb\u6389\u8054\u7cfb\u4eba\u4e0a\u300c\u4f34\u4fa3\u300d\u7684\u7968\u3002\u5f53\u65f6\u8bfb\u4e0d\u51fa\u6765\u7684\u90a3\u4e00\u4efd\u8bb0\u4e0b\u6765,\u8bfb\u5f97\u51fa\u6765\u65f6\u8865\u505a\u3002 */
internal fun LearnRunner.deleteSensitive() = purge(PURGE_SENSITIVE)

/** \u6e05\u6389\u67d0\u4e2a App \u7684:\u8bdd\u9898\u4e0a\u5b83\u7684\u8bc1\u636e,\u548c\u5b83\u7684\u8054\u7cfb\u4eba(\u540c\u6837\u4e0d\u8bb0\u8fdb\u300c\u4e0d\u518d\u8bb0\u5f55\u300d)\u3002\u5f53\u65f6\u8bfb\u4e0d\u51fa\u6765\u7684\u90a3\u4e00\u4efd\u8bb0\u4e0b\u6765,\u8bfb\u5f97\u51fa\u6765\u65f6\u8865\u505a\u3002 */
internal fun LearnRunner.clearApp(packageName: String) = purge(packageName)

/** \u5220\u6389\u4e00\u4e2a\u8054\u7cfb\u4eba:\u540c\u4e00\u4e2a\u4f1a\u8bdd\u4ee5\u540e\u4e5f\u4e0d\u518d\u8bb0\u3002 */
internal fun LearnRunner.deleteContact(id: String) {
    loadedContacts()?.let {
        if (it.delete(id)) {
            val mark = MARK_CONTACT + id
            purges.contactPurges = purges.contactPurges + mark
            contactPurgesApplied = contactPurgesApplied + mark
            saveContacts(it)
            dropBroken()
        }
    }
}

/** \u7528\u6237\u8bbe\u5173\u7cfb;null \u662f\u4ea4\u56de\u7ed9 Orbit \u5224\u65ad\u3002 */
internal fun LearnRunner.setContactRelation(id: String, relation: ContactRelation?) {
    loadedContacts()?.let { if (it.setRelation(id, relation)) saveContacts(it) }
}

/** \u91cd\u65b0\u5141\u8bb8\u5220\u6389\u8fc7\u7684\u8bdd\u9898(\u4e00\u6b21\u5168\u90e8)\u3002 */
internal fun LearnRunner.allowDeletedTopics() {
    loadedPool()?.let { if (it.allowAgain()) save(it) }
}

/** \u91cd\u65b0\u5141\u8bb8\u5220\u6389\u8fc7\u7684\u8054\u7cfb\u4eba(\u4e00\u6b21\u5168\u90e8)\u3002 */
internal fun LearnRunner.allowDeletedContacts() {
    loadedContacts()?.let { if (it.allowAgain()) saveContacts(it) }
}

/**
 * [what] \u662f [PURGE_SENSITIVE] \u6216\u4e00\u4e2a\u5305\u540d:\u4e24\u4efd\u91cc\u5404\u5220\u4e00\u904d\u3002\u5148\u8bb0\u8fdb [purges] \u518d\u505a,\u5220\u8fc7\u7684\u90a3\u4efd\u5b58\u4e0a\u4e86\u624d\u5212\u6389:
 * \u6240\u4ee5\u5f53\u65f6\u8bfb\u4e0d\u51fa\u6765\u7684\u3001\u5220\u4e86\u5374\u6ca1\u5b58\u4e0a\u5c31\u6ca1\u4e86\u8fdb\u7a0b\u7684,\u4e0b\u6b21\u8bfb\u51fa\u6765\u65f6([loadedPool]\u3001[loadedContacts])\u90fd\u4f1a\u8865\u505a\u3002
 * \u5b58\u4e0a\u4e4b\u540e\u5c31\u4e0d\u518d\u8bb0\u7740,\u4e0d\u4f1a\u8fc7\u540e\u518d\u505a\u4e00\u904d\u3001\u628a\u8fd9\u4e4b\u540e\u65b0\u6512\u7684\u4e5f\u5220\u6389\u3002
 */
internal fun LearnRunner.purge(what: String) {
    if (what != PURGE_SENSITIVE) {
        // \u8fd9\u4e2a App \u6b63\u5728\u53d1\u7684\u90a3\u4e00\u6279(\u5f52\u7eb3\u8bdd\u9898\u7684\u3001\u5206\u6bb5\u5f52\u7eb3\u7684)\u53d6\u6d88,\u7f13\u51b2\u91cc\u5b83\u8fd8\u6ca1\u53d1\u7684\u4e5f\u53bb\u6389:
        // \u4e0d\u7136\u56de\u590d\u56de\u6765\u53c8\u628a\u521a\u6e05\u6389\u7684\u8bdd\u9898\u3001\u8054\u7cfb\u4eba\u52a0\u56de\u53bb,\u5269\u4e0b\u7684\u901a\u77e5\u6587\u5b57\u8fc7\u540e\u8fd8\u4f1a\u53d1\u7ed9\u6a21\u578b
        if (notesApp == what || buffer.sending().firstOrNull()?.packageName == what) stopRequest()
        buffer.purge { it != what }
        // \u300c\u6e05\u6389\u8fd9\u4e2a App \u7684\u300d\u4e5f\u6e05\u901a\u77e5\u539f\u6587\u91cc\u5b83\u7684\u90a3\u4e9b\u6bb5;\u65e5\u5fd7\u8fd9\u65f6\u8bfb\u4e0d\u51fa\u6765\u5c31\u6574\u4efd\u5220(\u539f\u6587\u4e0d\u7559\u7740\u7b49\u4ee5\u540e\u8865\u5220)\u3002
        // \u5f00\u5173\u5173\u7740\u65f6\u65e5\u5fd7\u672c\u6765\u5c31\u5220\u6389\u4e86
        if (on() && digest()) {
            if (loadedJournal() == null) {
                // \u6574\u4efd\u5220;\u5220\u4e0d\u6389\u7684\u8bdd dropJournal \u8bb0\u7740,\u8bfb\u5f97\u51fa\u6765\u65f6\u8865\u505a
                dropJournal()
            } else {
                journalRemove(setOf(what))
            }
        }
        // \u53e5\u5b50\u548c\u5404\u7ea7\u5f52\u7eb3:\u5f00\u5173\u5173\u7740\u65f6\u4e5f\u8fd8\u7559\u7740,\u6240\u4ee5\u7167\u6837\u6e05\u3002\u8fd9\u65f6\u8bfb\u4e0d\u51fa\u6765(\u5bc6\u94a5\u5e93\u4e00\u65f6\u4e0d\u53ef\u7528)\u7684,\u4e0d\u6574\u4efd\u5220——
        // \u91cc\u9762\u6709\u7559\u4e24\u5e74\u7684\u6708\u5f52\u7eb3;\u8bb0\u4e0b\u6765,\u8bfb\u5f97\u51fa\u6765\u65f6\u8865\u505a(\u89c1 loadedDigest)
        digestRemove(setOf(what), stopRequests = true)
    }
    purges.addToTopicsAndContacts(what)
    // \u8fd9\u4e00\u6b21\u624d\u8bfb\u51fa\u6765\u7684,\u8bfb\u51fa\u6765\u7684\u90a3\u4e00\u523b\u5df2\u7ecf\u628a\u8bb0\u7740\u7684(\u8fde\u540c\u8fd9\u4e00\u9879)\u505a\u6389\u4e86
    val hadTopics = pool != null
    val p = loadedPool()
    if (p != null && hadTopics) purgeTopics(p, setOf(what))
    val hadContacts = contactPool != null
    val c = loadedContacts()
    if (c != null && hadContacts) purgeContacts(c, setOf(what))
    dropBroken()
}

internal fun LearnRunner.purgeTopics(p: TopicPool, what: Set<String>) {
    if (what.isEmpty()) return
    val gone = HashSet<String>()
    // \u7167\u8bb0\u4e0b\u7684\u5148\u540e\u505a(\u89c1 [LearnPurges]):\u5e76\u5b8c\u624d\u5220\u7684,\u5220\u7684\u662f\u5e76\u597d\u7684\u90a3\u4e2a,\u5e76\u8fdb\u8fc7\u5b83\u7684\u540d\u5b57\u8981\u8ddf\u7740\u8fdb\u300c\u4e0d\u518d\u8bb0\u5f55\u300d;
    // \u5148\u5220\u4e86\u4e00\u4e2a\u540d\u5b57\u3001\u540e\u6765\u53c8\u628a\u540c\u540d\u7684\u53e6\u4e00\u4e2a\u5e76\u8fdb\u522b\u7684,\u8fd9\u4e2a\u540d\u5b57\u7b97\u5e76\u6389\u7684\u3002\u5df2\u7ecf\u5b58\u4e0a\u4e86\u7684\u518d\u505a\u4e00\u904d\u4ec0\u4e48\u90fd\u4e0d\u4f1a\u53d8:
    // \u5e76\u6389\u3001\u5220\u6389\u7684\u90a3\u4e2a id \u4e0d\u5728\u4e86,id \u4e5f\u4e0d\u4f1a\u518d\u53d1\u7ed9\u522b\u7684\u8bdd\u9898
    for (w in what) when {
        w == MARK_ALL -> { gone += p.all().map { it.id }; p.clear() }
        w == PURGE_SENSITIVE -> gone += p.deleteSensitive()
        w.startsWith(MARK_MERGE) -> mergeIn(w)?.let { (from, into) -> p.merge(from, into) }
        w.startsWith(MARK_TOPIC) -> w.removePrefix(MARK_TOPIC).let { if (p.delete(it)) gone += it }
        // \u522b\u7684\u8bb0\u53f7\u4e0d\u662f\u8bdd\u9898\u6c60\u7684\u4e8b(\u4e5f\u4e0d\u80fd\u5f53\u5305\u540d\u53bb\u6e05)
        w.startsWith(":") -> {}
        else -> gone += p.clearApp(w)
    }
    topicPurgesApplied = topicPurgesApplied + what
    topicsGone(gone)
    save(p)
}

internal fun LearnRunner.purgeContacts(c: ContactPool, what: Set<String>) {
    if (what.isEmpty()) return
    // \u7167\u8bb0\u4e0b\u7684\u5148\u540e\u505a\u3002\u8bb0\u7740\u7684\u5408\u5e76:\u8fde\u7740\u5e76\u6389\u7684\u90a3\u4e2a\u8bdd\u9898\u7684,\u6539\u8fde\u5e76\u8fdb\u53bb\u7684\u90a3\u4e2a
    for (w in what) when {
        w == MARK_ALL -> c.clear()
        w == PURGE_SENSITIVE -> c.deleteSensitive()
        w.startsWith(MARK_MERGE) -> mergeIn(w)?.let { (from, into) -> c.remapTopic(from, into) }
        // \u4e0d\u5728\u4e86\u4e5f\u8981\u8bb0\u8fdb\u300c\u4e0d\u518d\u8bb0\u5f55\u300d(\u89c1 [ContactPool.forget])
        w.startsWith(MARK_CONTACT) -> c.forget(w.removePrefix(MARK_CONTACT))
        w.startsWith(":") -> {}
        else -> c.clearApp(w)
    }
    contactPurgesApplied = contactPurgesApplied + what
    saveContacts(c)
}

/**
 * \u5728\u5f52\u7eb3\u90a3\u4efd\u4e0a\u7167 [marks] \u5220\u4e00\u904d(\u5305\u540d:\u53bb\u6389\u8fd9\u4e2a App \u7684;\u8bb0\u53f7:\u5355\u5220\u7684\u90a3\u4e00\u53e5\u3001\u90a3\u4e00\u5929\u3001\u90a3\u4e00\u5468\u3001\u90a3\u4e2a\u6708)\u3002
 * \u8fd4\u56de\u5176\u4e2d\u771f\u5220\u6389\u4e86\u4e1c\u897f\u7684\u51e0\u9879\u3002
 */
internal fun LearnRunner.applyDigestPurges(d: DigestPool, marks: Set<String>): Set<String> = marks.filterTo(HashSet()) { w ->
    when {
        w == MARK_ALL -> d.clear()
        w.startsWith(MARK_NOTE) -> d.delete(w.removePrefix(MARK_NOTE))
        w.startsWith(MARK_DAY) -> w.removePrefix(MARK_DAY).toLongOrNull()?.let(d::deleteDay) ?: false
        w.startsWith(MARK_WEEK) -> w.removePrefix(MARK_WEEK).toLongOrNull()?.let { d.deleteSpan(SpanKind.Week, it) } ?: false
        w.startsWith(MARK_MONTH) -> w.removePrefix(MARK_MONTH).toLongOrNull()?.let { d.deleteSpan(SpanKind.Month, it) } ?: false
        w.startsWith(":") -> false
        else -> d.removePackages { it != w }
    }
}

/**
 * \u4ece\u5f52\u7eb3\u90a3\u4efd\u91cc\u5220\u4e1c\u897f([marks] \u7684\u5199\u6cd5\u89c1 [applyDigestPurges])\u3002\u5220\u6389\u4e86\u4ec0\u4e48\u5c31\u5148\u8bb0\u8fdb [purges] \u518d\u5b58,\u5b58\u4e0a\u4e86\u624d\u5212\u6389(\u89c1 [saveDigest]):
 * \u6ca1\u5b58\u4e0a\u3001\u8fdb\u7a0b\u53c8\u6ca1\u4e86\u7684,\u4e0b\u6b21\u8bfb\u51fa\u6765\u65f6\u8865\u505a([loadedDigest])\u3002\u8fd9\u65f6\u8bfb\u4e0d\u51fa\u6765\u7684\u6574\u4e2a\u8bb0\u4e0b\u6765,\u8bfb\u5f97\u51fa\u6765\u65f6\u8865\u505a\u3002
 * \u4ec0\u4e48\u90fd\u6ca1\u5220\u6389\u3001\u4f46\u5176\u4e2d\u6709\u4e0a\u56de\u6ca1\u5b58\u4e0a\u7684:\u518d\u5b58\u4e00\u6b21\u3002[stopRequests]:\u5220\u6389\u4e86\u4e1c\u897f\u5c31\u53d6\u6d88\u5728\u505a\u7684\u5f53\u65e5(\u5468\u3001\u6708)\u5f52\u7eb3\u3002
 */
internal fun LearnRunner.digestRemove(marks: Set<String>, stopRequests: Boolean = false) {
    if (marks.isEmpty()) return
    val pending = purges.digestPurges
    val d = loadedDigest()
    if (d == null) {
        if (!pending.containsAll(marks)) purges.digestPurges = pending + marks
        return
    }
    val done = applyDigestPurges(d, marks)
    if (done.isNotEmpty()) {
        if (stopRequests && (dayInFlight != null || spanInFlight != null)) stopRequest()
        if (!purges.digestPurges.containsAll(done)) purges.digestPurges = purges.digestPurges + done
        digestPurgesApplied = digestPurgesApplied + done
        saveDigest(d)
    } else if (marks.any { it in purges.digestPurges }) {
        saveDigest(d)
    }
}

/** \u7528\u6237\u5220\u4e86\u4e1c\u897f:\u4e24\u4efd\u53e6\u5b58\u7684\u65e7\u6587\u4ef6\u90fd\u5220\u6389(\u8bfb\u4e0d\u51fa\u6765\u7684\u526f\u672c\u91cc\u53ef\u80fd\u8fd8\u6709\u521a\u5220\u7684)\u3002\u5220\u4e0d\u6389\u53ea\u8bb0\u4e00\u7b14\u3002 */
internal fun LearnRunner.dropBroken() {
    wipe("topics copies") { store.dropBroken() }
    wipe("contacts copies") { contactStore.dropBroken() }
}

/** \u5220\u6389\u4e86\u8fd4\u56de true;\u5220\u4e0d\u6389\u53ea\u8bb0\u4e00\u7b14,\u8fd4\u56de false\u3002 */
internal inline fun LearnRunner.wipe(what: String, block: () -> Unit): Boolean =
    try {
        block()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log("learn could not delete $what: ${e.javaClass.simpleName}")
        false
    }
