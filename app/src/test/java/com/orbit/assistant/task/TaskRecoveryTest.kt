package com.orbit.assistant.task

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import com.orbit.assistant.settings.KeyCipher
import org.junit.Test

class TaskRecoveryTest {
    private class FakeAudio(val modes: MutableMap<String, String>) : AudioPort {
        override fun mode(packageName: String) = modes[packageName] ?: "default"
        override fun mute(packageName: String): Boolean { modes[packageName] = "ignore"; return true }
        override fun setMode(packageName: String, mode: String): Boolean { modes[packageName] = mode; return true }
    }

    // Review Focus 5:\u4e24\u4e2a\u4efb\u52a1\u5404\u81ea\u9759\u97f3\u4e86\u81ea\u5df1\u7684 App,\u8fdb\u7a0b\u88ab\u6740;\u4e0b\u6b21\u542f\u52a8\u4e24\u4efd\u8bb0\u5f55\u90fd\u8981\u6062\u590d
    @Test fun restoresAllMutedPackagesOfAllRuns() {
        val audio = FakeAudio(mutableMapOf("settings.app" to "allow", "clock.app" to "default"))
        val a = MemoryMarker()
        val b = MemoryMarker()
        assertTrue(AudioMute(audio, a).mute("settings.app"))
        assertTrue(AudioMute(audio, b).mute("clock.app"))

        assertTrue(TaskRecovery.restoreRuns(mapOf("run-a" to a, "run-b" to b), audio, live = emptySet()))
        assertEquals("allow", audio.modes["settings.app"])
        assertEquals("default", audio.modes["clock.app"])
        assertNull(a.saved)
        assertNull(b.saved)
    }

    // \u7b2c\u4e8c\u4e2a\u4efb\u52a1\u5f00\u5de5\u65f6\u7684\u6062\u590d\u4e0d\u80fd\u52a8\u8fd8\u5728\u8dd1\u7684\u7b2c\u4e00\u4e2a\u4efb\u52a1\u7684\u9759\u97f3
    @Test fun leavesLiveRunsAlone() {
        val audio = FakeAudio(mutableMapOf("settings.app" to "allow"))
        val a = MemoryMarker()
        AudioMute(audio, a).mute("settings.app")

        assertTrue(TaskRecovery.restoreRuns(mapOf("run-a" to a), audio, live = setOf("run-a")))
        assertEquals("ignore", audio.modes["settings.app"])
        assertFalse(a.saved.isNullOrEmpty())
    }

    @Test fun restoresDuplicateRecordsWithOneWritePerPackageAndUser() {
        val attempts = mutableListOf<Pair<String, String>>()
        val audio = object : AudioPort {
            override fun mode(packageName: String) = error("unexpected read")
            override fun mute(packageName: String) = error("unexpected mute")
            override fun setMode(packageName: String, mode: String): Boolean {
                attempts += packageName to mode
                return packageName != "clock.app@10"
            }
        }
        val modes = mapOf("clock.app" to "default", "clock.app@10" to "deny")
        val records = (1..500).associate { "run-$it" to MemoryMarker().apply { save(modes) } }

        repeat(2) {
            attempts.clear()
            assertFalse(TaskRecovery.restoreRuns(records, audio, live = emptySet()))
            val expected = if (it == 0) modes.toList() else listOf("clock.app@10" to "deny")
            assertEquals(expected, attempts)
            assertTrue(records.values.all { marker -> marker.saved == mapOf("clock.app@10" to "deny") })
        }
    }

    @Test fun restoresDifferentModesInOrderForTheSamePackage() {
        val audio = FakeAudio(mutableMapOf())
        val records = listOf("allow", "deny", "allow").mapIndexed { index, mode ->
            "run-$index" to MemoryMarker().apply { save(mapOf("clock.app" to mode)) }
        }.toMap()

        assertTrue(TaskRecovery.restoreRuns(records, audio, live = emptySet()))
        assertEquals("allow", audio.modes["clock.app"])
        assertTrue(records.values.all { it.saved == null })
    }

    private class XorCipher : KeyCipher {
        override fun encrypt(plain: ByteArray) = plain.map { (it.toInt() xor 0x5a).toByte() }.toByteArray()
        override fun decrypt(data: ByteArray) = encrypt(data)
    }

    // Focus 5 \u7684\u526a\u8d34\u677f\u4e00\u534a:Orbit \u501f\u7740\u526a\u8d34\u677f\u7c98\u8d34\u65f6\u88ab\u6740,\u4e0b\u6b21\u542f\u52a8\u628a\u7528\u6237\u539f\u6765\u7684\u6587\u5b57\u8fd8\u56de\u53bb;\u7559\u5e95\u662f\u52a0\u5bc6\u7684,\u7528\u5b8c\u5373\u5220
    @Test fun restoresClipboardFromEncryptedBackupAfterKill() {
        var stored: String? = null
        val backup = ClipBackup({ stored }, { stored = it }, XorCipher())
        backup.save("\u7528\u6237\u539f\u6765\u7684\u6587\u5b57", "Orbit \u8981\u7c98\u8d34\u7684")
        assertFalse(stored!!.contains("\u7528\u6237\u539f\u6765\u7684\u6587\u5b57"))

        val restored = mutableListOf<Pair<String, String>>()
        assertTrue(TaskRecovery.restoreClip(ClipBackup({ stored }, { stored = it }, XorCipher())) { o, u ->
            restored += o to u
            true
        })
        assertEquals(listOf("\u7528\u6237\u539f\u6765\u7684\u6587\u5b57" to "Orbit \u8981\u7c98\u8d34\u7684"), restored)
        assertNull(stored)
        // \u6ca1\u6709\u7559\u5e95\u5c31\u4ec0\u4e48\u4e5f\u4e0d\u505a
        assertTrue(TaskRecovery.restoreClip(backup) { _, _ -> error("nothing to restore") })
    }

    @Test fun unreadableClipboardKeepsTheEncryptedBackupForAnotherAttempt() {
        var stored: String? = null
        val backup = ClipBackup({ stored }, { stored = it }, XorCipher())
        backup.save("\u7528\u6237\u539f\u6765\u7684\u6587\u5b57", "Orbit \u8981\u7c98\u8d34\u7684")
        assertFalse(TaskRecovery.restoreClip(backup) { _, _ -> false })
        assertTrue(stored != null)
        assertTrue(TaskRecovery.restoreClip(backup) { _, _ -> true })
        assertNull(stored)
    }
}
