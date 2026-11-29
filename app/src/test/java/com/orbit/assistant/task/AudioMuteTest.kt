package com.orbit.assistant.task

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryMarker : MarkerStore {
    var saved: Map<String, String?>? = null
    override fun load() = saved
    override fun save(values: Map<String, String?>) { saved = values }
    override fun clear() { saved = null }
}

class AudioMuteTest {
    private class FakeAudio(val modes: MutableMap<String, String>) : AudioPort {
        var online = true
        override fun mode(packageName: String) = if (online) modes[packageName] ?: "default" else null
        override fun mute(packageName: String): Boolean = online.also { if (it) modes[packageName] = "ignore" }
        override fun setMode(packageName: String, mode: String): Boolean = online.also { if (it) modes[packageName] = mode }
    }

    @Test
    fun restoresPriorModesAfterCrash() {
        val audio = FakeAudio(mutableMapOf("a.app" to "allow"))
        val store = MemoryMarker()
        val mute = AudioMute(audio, store)
        assertTrue(mute.mute("a.app"))
        assertTrue(mute.mute("b.app"))
        assertTrue(mute.mute("a.app")) // \u518d\u6b21\u9759\u97f3\u4e0d\u80fd\u628a ignore \u8bb0\u6210\u539f\u503c
        assertEquals("ignore", audio.modes["a.app"])

        // \u8fdb\u7a0b\u5d29\u6e83:\u65b0\u5b9e\u4f8b\u6309\u6301\u4e45\u5316\u8bb0\u5f55\u6062\u590d
        assertTrue(AudioMute(audio, store).restoreAll())
        assertEquals("allow", audio.modes["a.app"])
        assertEquals("default", audio.modes["b.app"])
        assertNull(store.saved)
    }

    @Test
    fun unreadableModeMeansNotMuted() {
        val audio = FakeAudio(mutableMapOf()).apply { online = false }
        val store = MemoryMarker()
        assertFalse(AudioMute(audio, store).mute("a.app"))
        assertNull(store.saved)
    }

    @Test
    fun failedRestoreKeepsRecord() {
        val audio = FakeAudio(mutableMapOf("a.app" to "allow"))
        val store = MemoryMarker()
        AudioMute(audio, store).mute("a.app")
        audio.online = false
        assertFalse(AudioMute(audio, store).restoreAll())
        assertEquals(mapOf("a.app" to "allow"), store.saved)
    }

    @Test
    fun restoreOneForTakeoverThenMuteAgain() {
        val audio = FakeAudio(mutableMapOf("a.app" to "allow"))
        val store = MemoryMarker()
        val mute = AudioMute(audio, store)
        mute.mute("a.app")
        mute.mute("b.app")
        assertTrue(mute.restore("a.app"))
        assertEquals("allow", audio.modes["a.app"])
        assertEquals("ignore", audio.modes["b.app"])
        assertEquals(mapOf("b.app" to "default"), store.saved)
        // \u4ea4\u8fd8\u540e\u91cd\u65b0\u9759\u97f3,\u539f\u503c\u4ecd\u662f allow
        assertTrue(mute.mute("a.app"))
        assertTrue(mute.restoreAll())
        assertEquals("allow", audio.modes["a.app"])
    }
}
