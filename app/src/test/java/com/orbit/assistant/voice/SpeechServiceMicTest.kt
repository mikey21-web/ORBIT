package com.orbit.assistant.voice

import android.Manifest
import android.content.pm.PackageInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** \u8bc6\u522b\u670d\u52a1\u8bf4\u6ca1\u6709\u6743\u9650\u65f6,\u7f3a\u6743\u9650\u7684\u662f\u8c01:\u53ea\u6709\u4e09\u6837\u90fd\u786e\u5b9a\u624d\u8bf4\u662f\u8bc6\u522b\u670d\u52a1\u3002 */
class SpeechServiceMicTest {
    private val mic = Manifest.permission.RECORD_AUDIO
    private val granted = PackageInfo.REQUESTED_PERMISSION_GRANTED

    // \u7533\u8bf7\u4e86\u6ca1\u7ed9\u3001\u7533\u8bf7\u4e86\u7ed9\u4e86\u3001\u6ca1\u7533\u8bf7\u3001\u8bfb\u4e0d\u5168:\u5206\u5f97\u6e05
    @Test fun readsTheRecordPermissionOfAnotherApp() {
        assertEquals(ServiceMic.Missing, SpeechServiceMic.of(arrayOf("a.b.OTHER", mic), intArrayOf(granted, 0)))
        assertEquals(ServiceMic.Granted, SpeechServiceMic.of(arrayOf("a.b.OTHER", mic), intArrayOf(0, granted)))
        // \u6807\u8bb0\u91cc\u8fd8\u6709\u522b\u7684\u4f4d(\u6bd4\u5982\u300c\u6c38\u4e0d\u8fc7\u95ee\u300d),\u53ea\u770b\u300c\u7ed9\u4e86\u6ca1\u6709\u300d\u90a3\u4e00\u4f4d
        assertEquals(ServiceMic.Granted, SpeechServiceMic.of(arrayOf(mic), intArrayOf(granted or 1)))
        assertEquals(ServiceMic.Missing, SpeechServiceMic.of(arrayOf(mic), intArrayOf(1)))
        assertEquals(ServiceMic.NotRequested, SpeechServiceMic.of(arrayOf("a.b.OTHER"), intArrayOf(granted)))
        assertEquals(ServiceMic.NotRequested, SpeechServiceMic.of(null, null))
        assertEquals(ServiceMic.NotRequested, SpeechServiceMic.of(emptyArray(), intArrayOf()))
        // \u7533\u8bf7\u4e86,\u4f46\u6807\u8bb0\u8bfb\u4e0d\u51fa\u6765\u6216\u5bf9\u4e0d\u4e0a:\u4e0d\u4e0b\u7ed3\u8bba
        assertEquals(ServiceMic.Unknown, SpeechServiceMic.of(arrayOf(mic), null))
        assertEquals(ServiceMic.Unknown, SpeechServiceMic.of(arrayOf("a.b.OTHER", mic), intArrayOf(granted)))
    }

    // \u8fd9\u6b21\u7528\u7684\u662f\u54ea\u4e2a\u670d\u52a1:\u70b9\u540d\u7684\u5c31\u662f\u5b83;\u6ca1\u70b9\u540d\u7684\u770b\u7cfb\u7edf\u8bbe\u7684\u9ed8\u8ba4;\u672c\u673a\u8bc6\u522b\u8ba4\u4e0d\u51fa\u6765\u3002\u4e0d\u62ff\u300c\u767b\u8bb0\u7684\u7b2c\u4e00\u4e2a\u300d\u53bb\u731c
    @Test fun theServiceInUseIsTheNamedOneOrTheSystemDefaultNeverAGuess() {
        assertEquals("a.named", SpeechServiceMic.used("a.named", onDevice = false) { "a.default" })
        assertEquals("a.default", SpeechServiceMic.used(null, onDevice = false) { "a.default" })
        assertNull(SpeechServiceMic.used(null, onDevice = false) { null })
        assertNull(SpeechServiceMic.used(null, onDevice = true) { "a.default" })
        assertNull(SpeechServiceMic.used("a.named", onDevice = true) { "a.default" })
    }

    // \u4e09\u6837\u90fd\u786e\u5b9a\u624d\u8ba4\u5b9a\u662f\u8bc6\u522b\u670d\u52a1\u7f3a\u6743\u9650;\u6709\u4e00\u6837\u4e0d\u786e\u5b9a\u5c31\u4e0d\u8bf4
    @Test fun onlyAConfirmedMissingPermissionNamesTheService() {
        val asked = mutableListOf<String>()
        fun missing(self: Boolean, pkg: String?, state: ServiceMic) =
            SpeechServiceMic.missing(self, pkg, { asked += it; state }, { "\u540d\u5b57 of $it" })
        assertEquals(SpeechServiceTarget("a.svc", "\u540d\u5b57 of a.svc"), missing(true, "a.svc", ServiceMic.Missing))
        // \u5b83\u6709\u6743\u9650\u3001\u6ca1\u7533\u8bf7\u3001\u67e5\u4e0d\u5230:\u7167\u539f\u6765\u7684\u8bf4\u6cd5
        assertNull(missing(true, "a.svc", ServiceMic.Granted))
        assertNull(missing(true, "a.svc", ServiceMic.NotRequested))
        assertNull(missing(true, "a.svc", ServiceMic.Unknown))
        // \u8ba4\u4e0d\u51fa\u662f\u54ea\u4e2a\u670d\u52a1:\u4e0d\u67e5\u3001\u4e0d\u8bf4
        asked.clear()
        assertNull(missing(true, null, ServiceMic.Missing))
        assertNull(missing(true, " ", ServiceMic.Missing))
        // Orbit \u81ea\u5df1\u5c31\u6ca1\u6709\u5f55\u97f3\u6743\u9650:\u5148\u89e3\u51b3\u81ea\u5df1\u7684,\u4e0d\u53bb\u8bf4\u522b\u4eba
        assertNull(missing(false, "a.svc", ServiceMic.Missing))
        assertEquals(emptyList<String>(), asked)
    }

    // \u540d\u5b57\u662f\u522b\u7684\u5e94\u7528\u81ea\u5df1\u8d77\u7684:\u53ea\u7559\u4e00\u884c\u3001\u622a\u77ed
    @Test fun theLabelIsFlattenedAndCapped() {
        assertEquals("\u7cfb\u7edf \u8bed\u97f3 \u5f15\u64ce", SpeechServiceMic.clean("  \u7cfb\u7edf\n\u8bed\u97f3\t \u5f15\u64ce "))
        assertEquals(40, SpeechServiceMic.clean("\u957f".repeat(200)).length)
        assertEquals("", SpeechServiceMic.clean(" \n "))
    }
}
