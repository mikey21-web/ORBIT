package com.orbit.assistant.files.ui

import com.orbit.assistant.chat.FileSource
import org.junit.Assert.assertEquals
import org.junit.Test
import com.orbit.assistant.chat.ui.ChatTarget

class FileLibraryTargetTest {
    private val source = FileSource("a", turnIndex = 3, runId = "run", atMs = 10L)

    @Test fun inputFileJumpsToTheMessageThatAttachedIt() {
        assertEquals(ChatTarget.Message(3, null), fileLibraryTarget(source, input = true))
        assertEquals(ChatTarget.Message(3, 1), fileLibraryTarget(source.copy(steerIndex = 1), input = true))
    }

    @Test fun outputFileJumpsToTheTurnFileCard() {
        assertEquals(ChatTarget.Files(3), fileLibraryTarget(source, input = false))
        // \u4ea7\u7269\u5361\u7247\u5c5e\u4e8e\u6574\u8f6e,\u4e0d\u8ddf\u968f\u67d0\u6b21\u63d2\u8bdd
        assertEquals(ChatTarget.Files(3), fileLibraryTarget(source.copy(steerIndex = 1), input = false))
    }
}
