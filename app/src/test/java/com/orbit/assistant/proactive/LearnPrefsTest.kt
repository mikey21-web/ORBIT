package com.orbit.assistant.proactive

import com.orbit.assistant.core.proactive.TriageConsent
import com.orbit.assistant.settings.FeatureFlagsCapsuleTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnPrefsTest {
    // \u6ca1\u540c\u610f\u8fc7;\u654f\u611f\u7c7b\u63a8\u65ad\u9ed8\u8ba4\u5173;\u8c03\u6210\u300c\u4f4e\u300d\u7684 App \u9ed8\u8ba4\u6ca1\u6709
    @Test fun defaultsAreOff() {
        val p = ProactivePrefs(FeatureFlagsCapsuleTest.MemoryPrefs())
        assertNull(p.consent)
        assertFalse(p.learnSensitive)
        assertFalse(p.learnDigest)
        assertEquals(emptySet<String>(), p.learnOptOut)
    }

    @Test fun switchesAndTiersSurvive() {
        val raw = FeatureFlagsCapsuleTest.MemoryPrefs()
        val p = ProactivePrefs(raw)
        p.learnSensitive = true
        p.learnOptOut = setOf("com.tencent.mm")
        val back = ProactivePrefs(raw)
        assertTrue(back.learnSensitive)
        assertEquals(setOf("com.tencent.mm"), back.learnOptOut)
    }

    // \u5224\u5b9a\u548c\u5f52\u7eb3\u5171\u7528\u7684\u90a3\u4e00\u4efd\u540c\u610f:\u8bb0\u4e0b\u3001\u8bfb\u56de\u3001\u6e05\u6389
    @Test fun consentSurvivesAndCanBeCleared() {
        val raw = FeatureFlagsCapsuleTest.MemoryPrefs()
        val p = ProactivePrefs(raw)
        p.consent = TriageConsent("p1", "m1")
        assertEquals(TriageConsent("p1", "m1"), ProactivePrefs(raw).consent)
        p.consent = null
        assertNull(ProactivePrefs(raw).consent)
    }

    // \u6ca1\u505a\u6210\u7684\u5220\u9664\u8981\u8bb0\u5230\u4e0b\u4e00\u6b21\u8fdb\u7a0b\u91cc
    @Test fun pendingPurgesSurvive() {
        val raw = FeatureFlagsCapsuleTest.MemoryPrefs()
        val p = ProactivePrefs(raw)
        assertEquals(emptySet<String>(), p.topicPurges)
        assertEquals(emptySet<String>(), p.contactPurges)
        assertEquals(emptySet<String>(), p.digestPurges)
        // \u8bb0\u7740\u7684\u5408\u5e76(\u4e24\u4e2a\u8bdd\u9898 id,\u4e2d\u95f4\u4e00\u4e2a >)\u4e5f\u539f\u6837\u5b58\u3001\u539f\u6837\u8bfb
        val merge = ":merge:k0123456789ab>kba9876543210"
        p.topicPurges = setOf(LearnRunner.PURGE_SENSITIVE, "com.chat", merge)
        p.contactPurges = setOf("com.chat", merge)
        p.digestPurges = setOf("com.chat", "com.shop")
        val back = ProactivePrefs(raw)
        assertEquals(setOf(LearnRunner.PURGE_SENSITIVE, "com.chat", merge), back.topicPurges)
        assertEquals(setOf("com.chat", merge), back.contactPurges)
        assertEquals(setOf("com.chat", "com.shop"), back.digestPurges)
        back.topicPurges = emptySet()
        assertEquals(emptySet<String>(), ProactivePrefs(raw).topicPurges)
    }

    // \u8bdd\u9898\u3001\u8054\u7cfb\u4eba\u4e0a\u8bb0\u7740\u7684\u8981\u7167\u5148\u540e\u8865\u505a:\u5148\u540e\u4e5f\u5f97\u5b58\u4e0b\u6765(\u504f\u597d\u91cc\u7684\u5b57\u7b26\u4e32\u96c6\u5408\u81ea\u5df1\u4e0d\u4fdd\u5148\u540e)
    @Test fun pendingPurgesKeepTheirOrder() {
        val raw = FeatureFlagsCapsuleTest.MemoryPrefs()
        val p = ProactivePrefs(raw)
        val marks = (0 until 40).map { ":topic:k%012d".format((it * 7919) % 1000) } + listOf("com.chat", ":merge:kaaaaaaaaaaaa>kbbbbbbbbbbbb")
        var set = emptySet<String>()
        for (m in marks) { set = set - m + m; p.topicPurges = set }
        assertEquals(marks, ProactivePrefs(raw).topicPurges.toList())
        // \u5212\u6389\u51e0\u4e2a\u4e4b\u540e\u5269\u4e0b\u7684\u5148\u540e\u4e0d\u53d8
        val struck = setOf(marks[3], marks[17])
        p.topicPurges = p.topicPurges - struck
        assertEquals(marks - struck, ProactivePrefs(raw).topicPurges.toList())
        // \u53ea\u8ba4\u96c6\u5408\u7684\u65e7\u7248\u672c\u5199\u7684(\u6ca1\u6709\u5148\u540e\u90a3\u4e00\u9879):\u7167\u5e38\u8bfb\u5f97\u51fa\u6765,\u53ea\u662f\u4e0d\u5206\u5148\u540e
        val old = FeatureFlagsCapsuleTest.MemoryPrefs()
        old.edit().putStringSet("learn_purge_topics", setOf("com.a", ":topic:k1")).commit()
        assertEquals(setOf("com.a", ":topic:k1"), ProactivePrefs(old).topicPurges)
        // \u65e7\u7248\u672c\u540e\u6765\u53c8\u6539\u8fc7\u96c6\u5408\u3001\u5148\u540e\u90a3\u4e00\u9879\u5bf9\u4e0d\u4e0a\u4e86:\u53ea\u8ba4\u96c6\u5408
        raw.edit().putStringSet("learn_purge_topics", setOf("com.z")).commit()
        assertEquals(setOf("com.z"), ProactivePrefs(raw).topicPurges)
    }

    // \u4e00\u6b21\u5408\u5e76\u4e24\u4efd\u90fd\u8981\u8bb0:\u4e00\u6b21\u5199\u4e0a,\u6392\u5728\u5404\u81ea\u7684\u672b\u5c3e
    @Test fun aMergeIsRecordedOnBothListsAtOnce() {
        val raw = FeatureFlagsCapsuleTest.MemoryPrefs()
        val p = ProactivePrefs(raw)
        p.topicPurges = setOf(":topic:k1")
        p.contactPurges = setOf("com.chat")
        val merge = ":merge:k0123456789ab>kba9876543210"
        p.addToTopicsAndContacts(merge)
        val back = ProactivePrefs(raw)
        assertEquals(listOf(":topic:k1", merge), back.topicPurges.toList())
        assertEquals(listOf("com.chat", merge), back.contactPurges.toList())
    }
}
