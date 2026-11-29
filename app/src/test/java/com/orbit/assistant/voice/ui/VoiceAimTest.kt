package com.orbit.assistant.voice.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceAimTest {
    // \u300c\u5728\u542c\u300d\u5361\u7247\u5728\u6839\u5e03\u5c40\u91cc y 400..600,\u8f93\u5165\u680f\u5728\u5b83\u4e0b\u9762(\u624b\u6307\u4ece y 680 \u6309\u4e0b)
    private val card = Rect(20f, 400f, 1060f, 600f)
    private val down = 680f
    private fun aim(y: Float, card: Rect = this.card) = voiceAim(Offset(500f, y), card, down - y, cancelLiftPx = 80f, sendLiftPx = 32f)

    @Test fun stayingOnTheBarFills() = assertEquals(VoiceAim.Fill, aim(670f))

    @Test fun betweenBarAndCardFills() = assertEquals(VoiceAim.Fill, aim(620f))

    @Test fun insideTheCardSends() {
        assertEquals(VoiceAim.Send, aim(590f))
        assertEquals(VoiceAim.Send, aim(500f))
        assertEquals(VoiceAim.Send, aim(400f))
    }

    @Test fun aboveTheCardCancels() = assertEquals(VoiceAim.Cancel, aim(399f))

    @Test fun cardRightAboveTheFingerNeedsALiftBeforeSending() {
        // \u5361\u7247\u8d34\u7740\u624b\u6307:\u7a0d\u5fae\u4e00\u52a8\u4e0d\u7b97\u76f4\u63a5\u53d1\u9001
        val close = Rect(20f, 400f, 1060f, 670f)
        assertEquals(VoiceAim.Fill, aim(660f, close))
        assertEquals(VoiceAim.Send, aim(640f, close))
    }

    @Test fun beforeTheCardIsPlacedOnlyTheLiftCounts() {
        assertEquals(VoiceAim.Fill, aim(620f, Rect.Zero))
        assertEquals(VoiceAim.Cancel, aim(590f, Rect.Zero))
    }
}
