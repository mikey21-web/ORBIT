package com.orbit.assistant.task

import com.orbit.assistant.cap.phone.shell.AppAudioKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u9759\u97f3\u89c4\u5219:\u542f\u52a8\u524d\u9759\u3001\u4e2d\u9014\u5192\u51fa\u7684\u65b0 App \u9759\u4e00\u6b21\u3001\u53e6\u4e00\u4efd\u5355\u72ec\u9759\u3001\u6536\u5c3e\u5168\u8fd8\u539f\u3001\u6ca1\u9759\u6210\u7167\u5b9e\u8bb0\u4e0b\u3002 */
class AppMuterTest {
    /** \u8bb0\u4e0b\u6bcf\u4e00\u6b21\u5199 PLAY_AUDIO \u7684\u5047\u5916\u58f3;\u952e\u662f [AppAudioKey]\u3002 */
    private class FakeAudio : AudioPort {
        val modes = mutableMapOf<String, String>()
        val mutes = mutableListOf<String>()
        val failing = mutableSetOf<String>()
        override fun mode(packageName: String) = if (packageName in failing) null else modes[packageName] ?: "default"
        override fun mute(packageName: String): Boolean {
            if (packageName in failing) return false
            mutes += packageName
            modes[packageName] = "ignore"
            return true
        }
        override fun setMode(packageName: String, mode: String): Boolean {
            if (packageName in failing) return false
            modes[packageName] = mode
            return true
        }
    }

    private val audio = FakeAudio()
    private val store = MemoryMarker()
    private val record = AudioMute(audio, store)
    private var enabled = true
    private val onMain = mutableSetOf<String>()
    private val failed = mutableListOf<String>()
    private val muter = AppMuter(
        record,
        enabled = { enabled },
        mutable = { it != "orbit.self" && it != "system.ui" },
        onMainScreen = { pkg, user -> AppAudioKey.of(pkg, user) in onMain },
        failed = { failed += it },
    )

    @Test fun mutesBeforeLaunchAndDoesNotMuteAgainOnceOpened() {
        muter.beforeOpen("video.app", null)
        // \u542f\u52a8\u8fd8\u6ca1\u53d1\u51fa,\u5df2\u7ecf\u9759\u4e0a\u4e86
        assertEquals(listOf("video.app"), audio.mutes)
        muter.opened("video.app", null)
        assertEquals(listOf("video.app"), audio.mutes)
        assertTrue(failed.isEmpty())
    }

    @Test fun refusedLaunchRestoresTheEarlyMute() {
        audio.modes["video.app"] = "allow"
        muter.beforeOpen("video.app", null)
        muter.notOpened("video.app", null)
        assertEquals("allow", audio.modes["video.app"])
        assertNull(store.saved)
        // \u5df2\u7ecf\u5f00\u51fa\u6765\u8fc7\u7684,\u542f\u52a8\u88ab\u62d2\u4e0d\u8fd8\u539f(\u5b83\u8fd8\u5728\u5c4f\u4e0a)
        muter.beforeOpen("music.app", null)
        muter.opened("music.app", null)
        muter.notOpened("music.app", null)
        assertEquals("ignore", audio.modes["music.app"])
    }

    @Test fun earlyMuteFailureIsReportedOnlyWhenTheAppOpens() {
        audio.failing += "video.app"
        muter.beforeOpen("video.app", null)
        assertTrue(failed.isEmpty())
        muter.opened("video.app", null)
        assertEquals(listOf("video.app"), failed)
    }

    @Test fun newPackageMidTaskIsMutedOnce() {
        muter.beforeOpen("feed.app", null)
        muter.opened("feed.app", null)
        // \u4ece\u76ee\u6807 App \u91cc\u70b9\u5f00\u7684\u53e6\u4e00\u4e2a App:\u7b2c\u4e00\u6b21\u770b\u5230\u5c31\u9759,\u4e4b\u540e\u518d\u770b\u5230\u4e0d\u91cd\u590d
        muter.opened("player.app", null)
        muter.opened("player.app", null)
        muter.opened("feed.app", null)
        assertEquals(listOf("feed.app", "player.app"), audio.mutes)
    }

    @Test fun copyInAnotherUserIsMutedSeparately() {
        muter.beforeOpen("chat.app", 10)
        muter.opened("chat.app", 10)
        assertEquals(listOf("chat.app@10"), audio.mutes)
        assertFalse("chat.app" in audio.modes)
        // \u672c\u6765\u90a3\u4efd\u5192\u51fa\u6765\u65f6\u53e6\u9759\u4e00\u6b21
        muter.opened("chat.app", null)
        assertEquals(listOf("chat.app@10", "chat.app"), audio.mutes)
    }

    @Test fun restoreAllAtEndCoversEarlyAndMidTaskMutes() {
        audio.modes["feed.app"] = "allow"
        audio.modes["chat.app@10"] = "deny"
        muter.beforeOpen("feed.app", null)
        muter.opened("feed.app", null)
        muter.opened("player.app", null)
        muter.opened("chat.app", 10)
        assertTrue(record.restoreAll())
        assertEquals("allow", audio.modes["feed.app"])
        assertEquals("default", audio.modes["player.app"])
        assertEquals("deny", audio.modes["chat.app@10"])
        assertNull(store.saved)
    }

    @Test fun neverTouchesOwnOrSystemOrMainScreenApps() {
        muter.opened("orbit.self", null)
        muter.opened("system.ui", null)
        onMain += "maps.app"
        muter.beforeOpen("maps.app", null)
        assertTrue(audio.mutes.isEmpty())
        // \u7528\u6237\u5728\u4e3b\u5c4f\u4e0a\u770b\u5f97\u89c1\u7684:\u4e0d\u9759,\u7167\u5b9e\u8bb0\u4e0b\u53ef\u80fd\u51fa\u58f0
        muter.opened("maps.app", null)
        assertTrue(audio.mutes.isEmpty())
        assertEquals(listOf("maps.app"), failed)
    }

    @Test fun switchedOffMeansNothingIsMuted() {
        enabled = false
        muter.beforeOpen("video.app", null)
        muter.opened("video.app", null)
        assertTrue(audio.mutes.isEmpty())
        assertTrue(failed.isEmpty())
    }

    @Test fun midTaskFailureIsNoted() {
        audio.failing += "player.app"
        muter.opened("player.app", null)
        assertEquals(listOf("player.app"), failed)
    }

    @Test fun releaseForTakeoverThenMuteAgain() {
        audio.modes["video.app"] = "allow"
        muter.opened("video.app", null)
        assertTrue(muter.release("video.app", null))
        assertEquals("allow", audio.modes["video.app"])
        muter.opened("video.app", null)
        assertEquals("ignore", audio.modes["video.app"])
        assertTrue(record.restoreAll())
        assertEquals("allow", audio.modes["video.app"])
    }

    @Test fun manualUnmuteKeepsSoundUntilTaskEnd() {
        audio.modes["video.app"] = "allow"
        muter.opened("video.app", null)
        assertTrue(muter.unmute("video.app", null))
        assertEquals("allow", audio.modes["video.app"])
        // \u7528\u6237\u660e\u786e\u8981\u6709\u58f0:\u518d\u6b21\u6253\u5f00\u3001\u91cd\u65b0\u5192\u51fa\u548c\u63d0\u524d\u9759\u97f3\u90fd\u4e0d\u80fd\u6539\u56de\u53bb
        muter.opened("video.app", null)
        muter.beforeOpen("video.app", null)
        assertEquals(listOf("video.app"), audio.mutes)
        assertNull(store.saved)
        // \u5df2\u7ecf\u6ca1\u6709\u5f85\u6062\u590d\u7684\u9759\u97f3,\u4efb\u52a1\u6536\u5c3e\u4e5f\u4e0d\u4f1a\u628a\u7528\u6237\u7684\u9009\u62e9\u64a4\u9500
        assertTrue(record.restoreAll())
        assertEquals("allow", audio.modes["video.app"])
    }

    @Test fun manualMuteAgainRestoresAutomaticMutingAndTaskEndRestore() {
        audio.modes["video.app"] = "allow"
        muter.opened("video.app", null)
        assertTrue(muter.unmute("video.app", null))
        assertTrue(muter.muteAgain("video.app", null))
        assertEquals("ignore", audio.modes["video.app"])
        // \u56de\u5230\u81ea\u52a8\u7ba1\u7406:\u518d\u5192\u51fa\u6765\u4e0d\u91cd\u590d\u9759
        muter.opened("video.app", null)
        assertEquals(listOf("video.app", "video.app"), audio.mutes)
        // \u518d\u9759\u4e0a\u4ecd\u8d70\u53f0\u8d26,\u6536\u5c3e\u628a\u539f\u6a21\u5f0f\u8fd8\u56de\u53bb
        assertTrue(record.restoreAll())
        assertEquals("allow", audio.modes["video.app"])
        assertNull(store.saved)
    }

    @Test fun manualMuteAgainMutesEvenWhenVisibleOnMainScreen() {
        audio.modes["maps.app"] = "allow"
        onMain += "maps.app"
        muter.opened("maps.app", null)
        assertTrue(failed.isNotEmpty())
        assertTrue(muter.unmute("maps.app", null))
        // \u7528\u6237\u663e\u5f0f\u518d\u9759:\u4e0d\u53d7\u4e3b\u5c4f\u53ef\u89c1\u6027\u5224\u5b9a\u62e6,\u4e0e unmute \u7684\u663e\u5f0f\u4f18\u5148\u5bf9\u79f0
        assertTrue(muter.muteAgain("maps.app", null))
        assertEquals("ignore", audio.modes["maps.app"])
    }

    @Test fun failedManualMuteAgainKeepsRestoreStateForRetry() {
        audio.modes["video.app"] = "allow"
        muter.opened("video.app", null)
        assertTrue(muter.unmute("video.app", null))
        audio.failing += "video.app"
        assertFalse(muter.muteAgain("video.app", null))
        assertTrue("video.app" in muter.userUnmuted.value)
        audio.failing -= "video.app"
        assertTrue(muter.muteAgain("video.app", null))
        assertTrue(muter.userUnmuted.value.isEmpty())
    }

    @Test fun userUnmutedFlowTracksManualToggles() {
        audio.modes["video.app"] = "allow"
        muter.opened("video.app", null)
        assertTrue(muter.userUnmuted.value.isEmpty())
        assertTrue(muter.unmute("video.app", null))
        assertEquals(setOf("video.app"), muter.userUnmuted.value)
        assertTrue(muter.muteAgain("video.app", null))
        assertTrue(muter.userUnmuted.value.isEmpty())
    }

    @Test fun manualUnmuteSurvivesTakeoverCycles() {
        audio.modes["video.app"] = "allow"
        muter.opened("video.app", null)
        assertTrue(muter.unmute("video.app", null))
        // \u540e\u7eed\u63a5\u7ba1\u4ea4\u56de\u4ecd\u4f1a\u8c03\u7528 opened;\u7528\u6237\u8fd9\u6b21\u4efb\u52a1\u91cc\u7684\u9009\u62e9\u7ee7\u7eed\u6709\u6548
        assertTrue(muter.release("video.app", null))
        muter.opened("video.app", null)
        assertTrue(muter.release("video.app", null))
        muter.opened("video.app", null)
        assertEquals(listOf("video.app"), audio.mutes)
        assertEquals("allow", audio.modes["video.app"])
    }

    @Test fun manualUnmuteWithoutLedgerAlsoSkipsFutureAutomaticMute() {
        assertTrue(muter.unmute("video.app", 10))
        muter.beforeOpen("video.app", 10)
        muter.opened("video.app", 10)
        assertTrue(audio.mutes.isEmpty())
        assertTrue(failed.isEmpty())
    }

    @Test fun failedManualUnmuteKeepsLedgerAndRepeatedClickRetries() {
        audio.modes["video.app"] = "allow"
        muter.beforeOpen("video.app", null)
        audio.failing += "video.app"
        assertFalse(muter.unmute("video.app", null))
        assertEquals("ignore", audio.modes["video.app"])
        assertEquals(mapOf("video.app" to "allow"), store.saved)
        // \u542f\u52a8\u88ab\u62d2\u4ecd\u53ef\u6309 early \u8bb0\u5f55\u91cd\u8bd5;\u7528\u6237\u518d\u70b9\u4e00\u6b21\u4e5f\u540c\u6837\u80fd\u6062\u590d
        audio.failing -= "video.app"
        assertTrue(muter.unmute("video.app", null))
        assertEquals("allow", audio.modes["video.app"])
        assertNull(store.saved)
    }

    @Test fun failedManualUnmuteRemainsCoveredByTaskEndRestore() {
        audio.modes["video.app"] = "allow"
        muter.opened("video.app", null)
        audio.failing += "video.app"
        assertFalse(muter.unmute("video.app", null))
        audio.failing -= "video.app"
        assertTrue(record.restoreAll())
        assertEquals("allow", audio.modes["video.app"])
        assertNull(store.saved)
    }

    @Test fun audioKeyRoundTrips() {
        assertEquals("a.app", AppAudioKey.of("a.app", null))
        assertEquals("a.app@999", AppAudioKey.of("a.app", 999))
        assertEquals("a.app" to null, AppAudioKey.parse("a.app"))
        assertEquals("a.app" to 999, AppAudioKey.parse("a.app@999"))
        assertNull(AppAudioKey.parse("a app; rm"))
    }
}
