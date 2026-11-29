package com.orbit.assistant.core.learn.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileStoreTest {
    private class Backend : ProfileBackend {
        var rows = emptyList<ProfileEntry>()
        override fun read() = rows
        override fun write(entries: List<ProfileEntry>) { rows = entries }
    }

    @Test fun addReplaceDeleteAndFrozenSnapshot() {
        val db = Backend()
        var next = 0
        val store = ProfileStore(db, { 100L }, { (++next).toString() }, capacity = 2)
        assertTrue(store.add("\u7528\u6237\u559c\u6b22\u5b89\u9759\u7684\u9152\u5e97\u3002") is ProfileChange.Applied)
        val frozen = store.snapshot()
        assertTrue(store.replace("\u5b89\u9759", "\u4ea4\u901a\u4fbf\u5229") is ProfileChange.Applied)
        assertEquals("\u7528\u6237\u559c\u6b22\u5b89\u9759\u7684\u9152\u5e97\u3002", frozen.single().text)
        assertEquals("\u7528\u6237\u559c\u6b22\u4ea4\u901a\u4fbf\u5229\u7684\u9152\u5e97\u3002", store.snapshot().single().text)
        assertEquals(ProfileStatus.superseded, db.rows.first().status)
        assertTrue(store.delete("\u4ea4\u901a\u4fbf\u5229") is ProfileChange.Applied)
        assertTrue(store.snapshot().isEmpty())
    }

    @Test fun fullAndAmbiguousNeverEvict() {
        val db = Backend()
        var next = 0
        val store = ProfileStore(db, { 1L }, { (++next).toString() }, capacity = 2)
        store.add("\u7528\u6237\u559c\u6b22\u6e05\u6de1\u7684\u996d\u83dc\u3002")
        store.add("\u7528\u6237\u559c\u6b22\u6e05\u6de1\u7684\u996e\u6599\u3002")
        val full = store.add("\u7528\u6237\u4e0d\u5403\u8fa3\u3002") as ProfileChange.Rejected
        assertEquals("profile_full", full.code)
        assertEquals(2, full.existing.size)
        assertEquals("match_not_unique", (store.replace("\u6e05\u6de1", "\u54b8") as ProfileChange.Rejected).code)
        assertEquals(2, store.snapshot().size)
    }
}
