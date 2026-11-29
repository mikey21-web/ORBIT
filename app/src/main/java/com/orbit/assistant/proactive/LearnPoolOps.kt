package com.orbit.assistant.proactive

import com.orbit.assistant.core.proactive.ContactPool
import com.orbit.assistant.core.proactive.TopicPool
import com.orbit.assistant.core.model.usage.ProactiveBudget
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.job

// \u5b66\u4e60:\u4e3b\u9898\u6c60\u4e0e\u8054\u7cfb\u4eba\u6c60\u7684\u8bfb\u5199\u3001\u989d\u5ea6\u4e0e\u72b6\u6001\u53d1\u5e03
/** \u8bdd\u9898\u6c60\u6ca1\u8bfb\u51fa\u6765\u65f6\u8bfb\u4e00\u6b21;\u8bfb\u4e0d\u51fa\u6765(\u5bc6\u94a5\u5e93\u4e00\u65f6\u4e0d\u53ef\u7528\u3001IO)\u4e3a null,\u4e0b\u6b21\u518d\u8bd5,\u7edd\u4e0d\u62ff\u7a7a\u6c60\u53bb\u76d6\u6587\u4ef6\u3002 */
internal fun LearnRunner.loadedPool(): TopicPool? {
    pool?.let { return it }
    return try {
        TopicPool(store.load()).also {
            pool = it
            savedTopics = it.all().mapTo(HashSet()) { t -> t.id }
            topicsFlow.value = it.all()
            topicsBlockedFlow.value = it.blockedCount
            purgeTopics(it, purges.topicPurges)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log("learn pool unavailable: ${e.javaClass.simpleName}")
        null
    }
}

/** \u8054\u7cfb\u4eba\u6ca1\u8bfb\u51fa\u6765\u65f6\u8bfb\u4e00\u6b21;\u8bfb\u4e0d\u51fa\u6765\u4e3a null,\u4e0b\u6b21\u518d\u8bd5,\u7edd\u4e0d\u62ff\u7a7a\u7684\u53bb\u76d6\u6587\u4ef6\u3002 */
internal fun LearnRunner.loadedContacts(): ContactPool? {
    contactPool?.let { return it }
    return try {
        ContactPool(contactStore.load()).also {
            contactPool = it
            contactsFlow.value = ContactsView(it.all(), it.blockedCount)
            purgeContacts(it, purges.contactPurges)
            // \u4ee5\u524d\u6309\u901a\u77e5\u952e\u5b58\u4e0b\u6765\u7684:\u540c\u540d\u7684\u5e76\u6210\u4e00\u6761(\u8981\u5728\u4e0a\u9762\u8865\u505a\u5b8c\u8bb0\u7740\u7684\u5220\u9664\u4e4b\u540e,\u90a3\u4e9b\u8bb0\u7684\u662f\u4ee5\u524d\u7684 id)
            if (it.adoptIdentities()) saveContacts(it)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log("learn contacts unavailable: ${e.javaClass.simpleName}")
        null
    }
}

/** \u5b58\u4e0a\u4e86\u8fd4\u56de true\u3002 */
internal fun LearnRunner.saveContacts(c: ContactPool): Boolean {
    contactsFlow.value = ContactsView(c.all(), c.blockedCount)
    return try {
        contactStore.save(c.data())
        // \u505a\u8fc7\u7684\u8865\u5220\u8fd9\u4e0b\u843d\u76d8\u4e86
        if (contactPurgesApplied.isNotEmpty()) {
            purges.contactPurges = purges.contactPurges - contactPurgesApplied
            contactPurgesApplied = emptySet()
        }
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log("learn contacts save failed: ${e.javaClass.simpleName}")
        false
    }
}

/** \u5b58\u4e0a\u4e86\u8fd4\u56de true\u3002 */
internal fun LearnRunner.save(p: TopicPool): Boolean {
    topicsFlow.value = p.all()
    topicsBlockedFlow.value = p.blockedCount
    return try {
        store.save(p.data())
        savedTopics = p.all().mapTo(HashSet()) { it.id }
        // \u505a\u8fc7\u7684\u8865\u5220\u8fd9\u4e0b\u843d\u76d8\u4e86
        if (topicPurgesApplied.isNotEmpty()) {
            purges.topicPurges = purges.topicPurges - topicPurgesApplied
            topicPurgesApplied = emptySet()
        }
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // \u5b58\u4e0d\u4e0b\u4e5f\u4e0d\u4e22\u5185\u5b58\u91cc\u7684,\u4e0b\u6b21\u6709\u6539\u52a8\u65f6\u518d\u5b58
        log("learn pool save failed: ${e.javaClass.simpleName}")
        false
    }
}

internal fun LearnRunner.budgetLeft(now: Long): Boolean = budgetOutDay != dayOf(now) &&
    // \u5f52\u7eb3\u6309\u6574\u4efd\u9884\u7b97\u7b97(\u5224\u5b9a\u53ea\u7528\u5176\u4e2d\u4e00\u90e8\u5206,\u89c1 [ProactiveBudget.triageExhausted])
    ProactiveBudget.exhausted(hooks.tokensToday(), hooks.callsToday(), budgetLimit()) == null

internal fun LearnRunner.dayOf(ms: Long): Long = Instant.ofEpochMilli(ms).atZone(zone()).toLocalDate().toEpochDay()

internal fun LearnRunner.stopRequest() {
    val job = inFlight ?: return
    inFlight = null
    notesApp = null
    dayInFlight = null
    spanInFlight = null
    job.cancel()
    buffer.abort()
    log("learn request cancelled")
    slot.release(this)
    slot.wakeOthers(this)
}

internal fun LearnRunner.stopAndPublish(s: LearnStatus) {
    stopRequest()
    publish(s)
}

internal fun LearnRunner.bump(pkg: String, f: (LearnFeed) -> LearnFeed) {
    feed[pkg] = f(feed[pkg] ?: LearnFeed())
    publish(status)
}

internal fun LearnRunner.publish(s: LearnStatus) {
    status = s
    val summary = buffer.state.value
    mutable.value = LearnState(s, summary.total, summary.pending, lastDistilledAtMs, HashMap(feed), journal?.size ?: 0, journal?.packages().orEmpty())
}
