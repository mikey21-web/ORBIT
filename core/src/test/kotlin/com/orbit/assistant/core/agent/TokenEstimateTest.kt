package com.orbit.assistant.core.agent

import com.orbit.assistant.core.model.Author
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.Role
import org.junit.Assert.assertEquals
import org.junit.Test

class TokenEstimateTest {
    @Test fun hanAndLatin() {
        // 8 \u4e2a\u975e\u6c49\u5b57\u5b57\u7b26 / 4 = 2;4 \u4e2a\u6c49\u5b57 × 0.75 = 3
        assertEquals(5, TokenEstimate.of(listOf(Message(Role.User, listOf(Part.Text("abcdefgh\u6253\u5f00\u8bbe\u7f6e")), Author.Orbit))))
        // \u5de5\u5177\u8c03\u7528\u7684\u540d\u5b57\u4e0e\u53c2\u6570\u3001\u5de5\u5177\u7ed3\u679c\u90fd\u8ba1\u5165
        val call = Part.ToolCall("c1", "tap", "{}")
        val result = Part.ToolResult("c1", "12345678", isError = false)
        assertEquals(4, TokenEstimate.of(listOf(Message(Role.Assistant, listOf(call), Author.Orbit), Message(Role.Tool, listOf(result), Author.Orbit))))
        assertEquals(0, TokenEstimate.of(emptyList()))
    }

    @Test fun imagesCountFixed() {
        val big = "A".repeat(400_000)
        assertEquals(1000, TokenEstimate.of(listOf(Message(Role.User, listOf(Part.Image(big)), Author.Orbit))))
        assertEquals(2001, TokenEstimate.of(listOf(Message(Role.User, listOf(Part.Image("x"), Part.Text("abcd"), Part.Image("y")), Author.Orbit))))
    }

    @Test fun cjkPunctuationFullWidthKanaHangulCountAsWide() {
        // \u300c\u3002\u300d\u300c\uff0c\u300d\u300c\uff21\u300d\u3001\u5047\u540d\u3001\u8c1a\u6587\u5404 0.75:8 \u4e2a → 6
        assertEquals(6, TokenEstimate.of("\u3002\uff0c\uff21あアカ한글"))
        assertEquals(1, TokenEstimate.of("abcd"))
    }

    @Test fun imagesWithSizeCountByPixels() {
        // \u539f\u5206\u8fa8\u7387 1224×2700 \u4e0e\u538b\u7f29\u540e 580×1280(\u957f\u8fb9 1280)
        val (w, h) = com.orbit.assistant.core.screen.vision.ModelImage.scaled(1224, 2700)
        assertEquals(580 to 1280, w to h)
        assertEquals(4407, TokenEstimate.of(listOf(Message(Role.User, listOf(Part.Image("x", width = 1224, height = 2700)), Author.Orbit))))
        assertEquals(990, TokenEstimate.of(listOf(Message(Role.User, listOf(Part.Image("x", width = w, height = h)), Author.Orbit))))
    }
}
