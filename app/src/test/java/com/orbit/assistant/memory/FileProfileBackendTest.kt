package com.orbit.assistant.memory

import com.orbit.assistant.core.learn.memory.ProfileEntry
import com.orbit.assistant.core.learn.memory.ProfileStatus
import com.orbit.assistant.settings.KeyCipher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileProfileBackendTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun encryptedRoundTripKeepsSupersededHistory() {
        val cipher = object : KeyCipher {
            override fun encrypt(plain: ByteArray) = plain.reversedArray()
            override fun decrypt(data: ByteArray) = data.reversedArray()
        }
        val file = File(tmp.root, "memory/profile.bin")
        val store = FileProfileBackend(file, cipher)
        val rows = listOf(ProfileEntry("1", "\u7528\u6237\u559c\u6b22\u5b89\u9759\u7684\u9152\u5e97\u3002", 1, ProfileStatus.superseded, 2),
            ProfileEntry("2", "\u7528\u6237\u559c\u6b22\u4ea4\u901a\u4fbf\u5229\u7684\u9152\u5e97\u3002", 2, ProfileStatus.active))
        store.write(rows)
        assertFalse(file.readText().contains("\u7528\u6237\u559c\u6b22"))
        assertEquals(rows, FileProfileBackend(file, cipher).read())
    }
}
