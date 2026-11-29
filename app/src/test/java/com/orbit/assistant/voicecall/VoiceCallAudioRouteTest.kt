package com.orbit.assistant.voicecall

import com.orbit.assistant.voicecall.RouteDevice.Bluetooth
import com.orbit.assistant.voicecall.RouteDevice.Earpiece
import com.orbit.assistant.voicecall.RouteDevice.Speaker
import com.orbit.assistant.voicecall.RouteDevice.Wired
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * chooseRoute \u5168\u7ec4\u5408:\u53ef\u7528\u8bbe\u5907\u96c6\u5408 × \u662f\u5426\u8bf7\u6c42\u514d\u63d0 × SDK 30/31\u3002
 * \u51b3\u7b56\u7b56\u7565\u4e0e SDK \u65e0\u5173(SDK \u53ea\u51b3\u5b9a\u843d\u5730\u65b9\u5f0f:31+ setCommunicationDevice,\u4ee5\u4e0b speakerphone),
 * \u6240\u4ee5\u6bcf\u4e2a\u96c6\u5408\u5728\u4e24\u4e2a SDK \u4e0a\u5fc5\u987b\u7ed9\u51fa\u540c\u4e00\u7b54\u6848\u3002
 */
class VoiceCallAudioRouteTest {

    private val sdks = listOf(30, 31)

    /** \u5404 SDK \u4e0a\u7b54\u6848\u4e00\u81f4\u65f6,\u4e00\u6b21\u65ad\u8a00\u4e24\u4e2a SDK\u3002 */
    private fun assertRoute(
        expected: RouteDevice,
        available: List<RouteDevice>,
        speakerRequested: Boolean?,
    ) {
        for (sdk in sdks) {
            assertEquals(
                "available=$available speakerRequested=$speakerRequested sdk=$sdk",
                expected,
                chooseRoute(available, sdk, speakerRequested),
            )
        }
    }

    // ---- \u4ec5\u626c\u58f0\u5668 ----

    @Test
    fun speakerOnly_withoutRequest_staysSpeaker() {
        assertRoute(Speaker, listOf(Speaker), speakerRequested = false)
    }

    @Test
    fun speakerOnly_withRequest_staysSpeaker() {
        assertRoute(Speaker, listOf(Speaker), speakerRequested = true)
    }

    // ---- \u542c\u7b52\u5728\u573a ----

    @Test
    fun earpiece_withoutRequest_picksEarpiece() {
        assertRoute(Earpiece, listOf(Speaker, Earpiece), speakerRequested = false)
    }

    @Test
    fun earpiece_withRequest_picksSpeaker() {
        assertRoute(Speaker, listOf(Speaker, Earpiece), speakerRequested = true)
    }

    // ---- \u6709\u7ebf\u5728\u573a(\u4f18\u5148\u4e8e\u542c\u7b52)----

    @Test
    fun wired_withoutRequest_picksWired() {
        assertRoute(Wired, listOf(Speaker, Earpiece, Wired), speakerRequested = false)
    }

    @Test
    fun wired_withRequest_picksSpeaker() {
        assertRoute(Speaker, listOf(Speaker, Earpiece, Wired), speakerRequested = true)
    }

    // ---- \u84dd\u7259\u5728\u573a(\u4f18\u5148\u4e8e\u542c\u7b52)----

    @Test
    fun bluetooth_withoutRequest_picksBluetooth() {
        assertRoute(Bluetooth, listOf(Speaker, Earpiece, Bluetooth), speakerRequested = false)
    }

    @Test
    fun bluetooth_withRequest_picksSpeaker() {
        assertRoute(Speaker, listOf(Speaker, Earpiece, Bluetooth), speakerRequested = true)
    }

    // ---- \u5168\u5728\u573a:\u6709\u7ebf\u4f18\u5148\u4e8e\u84dd\u7259,\u84dd\u7259\u4f18\u5148\u4e8e\u542c\u7b52 ----

    @Test
    fun allPresent_withoutRequest_picksWired() {
        assertRoute(Wired, listOf(Speaker, Earpiece, Wired, Bluetooth), speakerRequested = false)
    }

    @Test
    fun allPresent_withRequest_picksSpeaker() {
        assertRoute(Speaker, listOf(Speaker, Earpiece, Wired, Bluetooth), speakerRequested = true)
    }

    // ---- \u65e0\u79c1\u5bc6\u8bbe\u5907\u7559\u626c\u58f0\u5668(\u5e73\u677f\u5f62\u6001:\u65e0\u542c\u7b52,\u53ea\u6709\u626c\u58f0\u5668)----

    @Test
    fun noPrivateDevice_withoutRequest_staysSpeaker() {
        assertRoute(Speaker, listOf(Speaker), speakerRequested = false)
    }

    @Test
    fun noEarpiece_wiredAndBluetooth_picksWired() {
        assertRoute(Wired, listOf(Speaker, Wired, Bluetooth), speakerRequested = false)
    }

    // ---- \u8fb9\u754c ----

    @Test
    fun emptyAvailable_fallsBackToSpeaker() {
        assertRoute(Speaker, emptyList(), speakerRequested = false)
        assertRoute(Speaker, emptyList(), speakerRequested = true)
    }

    @Test
    fun speakerRequested_butSpeakerUnavailable_fallsBackToPrivate() {
        assertRoute(Earpiece, listOf(Earpiece), speakerRequested = true)
        assertRoute(Wired, listOf(Earpiece, Wired), speakerRequested = true)
    }

    @Test
    fun orderOfAvailableListDoesNotMatter() {
        assertRoute(Wired, listOf(Bluetooth, Wired, Earpiece, Speaker), speakerRequested = false)
        assertRoute(Bluetooth, listOf(Earpiece, Bluetooth, Speaker), speakerRequested = false)
    }

    // ---- \u81ea\u52a8(\u7528\u6237\u8fd8\u6ca1\u8868\u6001):\u8033\u673a\u63a5\u7ba1,\u6ca1\u4eba\u8d34\u8033\u542c\u52a9\u624b,\u8df3\u8fc7\u542c\u7b52 ----

    @Test
    fun auto_withWired_picksWiredOverEverything() {
        assertRoute(Wired, listOf(Speaker, Earpiece, Wired, Bluetooth), speakerRequested = null)
    }

    @Test
    fun auto_withBluetooth_picksBluetooth() {
        assertRoute(Bluetooth, listOf(Speaker, Earpiece, Bluetooth), speakerRequested = null)
    }

    @Test
    fun auto_withEarpieceOnly_staysSpeaker() {
        assertRoute(Speaker, listOf(Speaker, Earpiece), speakerRequested = null)
    }

    @Test
    fun auto_withoutSpeaker_fallsBackToEarpiece() {
        assertRoute(Earpiece, listOf(Earpiece), speakerRequested = null)
    }

    @Test
    fun auto_speakerOnly_staysSpeaker() {
        assertRoute(Speaker, listOf(Speaker), speakerRequested = null)
        assertRoute(Speaker, emptyList(), speakerRequested = null)
    }
}
