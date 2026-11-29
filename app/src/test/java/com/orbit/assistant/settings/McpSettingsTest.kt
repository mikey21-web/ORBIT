package com.orbit.assistant.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.crypto.KeyGenerator

class McpSettingsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private fun settings() = McpSettings(tmp.root, AesGcmKeyCipher { key })

    @Test fun offByDefaultAndTheSwitchSurvivesARestart() {
        assertFalse(settings().enabled.value)
        assertEquals(McpSettings.DEFAULT_PORT, settings().port)
        settings().setEnabled(true)
        assertTrue(settings().enabled.value)
        settings().setEnabled(false)
        assertFalse(settings().enabled.value)
    }

    @Test fun historyConsentIsOffForOldSettingsAndPersistsIndependently() {
        val original = settings()
        original.setEnabled(true)
        assertFalse(original.historyEnabled.value)
        original.setHistoryEnabled(true)
        assertTrue(settings().historyEnabled.value)
        original.setEnabled(false)
        assertTrue(settings().historyEnabled.value)
        original.setHistoryEnabled(false)
        assertFalse(settings().historyEnabled.value)
        assertFalse(settings().enabled.value)
    }

    @Test fun unreadableFileMeansOff() {
        tmp.root.resolve("mcp.json").writeText("{oops")
        assertFalse(settings().enabled.value)
    }

    @Test fun tokenIsRandomStableAndStoredEncrypted() {
        val token = settings().token()
        assertTrue(token.length >= 40)
        assertEquals(token, settings().token())
        // \u6587\u4ef6\u91cc\u662f\u5bc6\u6587,\u8bfb\u4e0d\u51fa\u539f\u6587
        val raw = tmp.root.resolve("mcp-token.bin").readBytes()
        assertFalse(String(raw, Charsets.ISO_8859_1).contains(token))
        // \u6362\u4e00\u4e2a\u94a5\u5319(\u6bd4\u5982\u91cd\u88c5\u540e\u94a5\u5319\u5e93\u6ca1\u4e86)\u5c31\u8bfb\u4e0d\u51fa\u65e7\u4ee4\u724c,\u53e6\u751f\u6210\u4e00\u4e2a
        val other = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        assertNotEquals(token, McpSettings(tmp.root, AesGcmKeyCipher { other }).token())
    }

    @Test fun regenerateReplacesTheToken() {
        val s = settings()
        val old = s.token()
        val fresh = s.regenerate()
        assertNotEquals(old, fresh)
        assertEquals(fresh, s.token())
        assertEquals(fresh, settings().token())
    }

    @Test fun portChangePersistsAndReloads() {
        val s = settings()
        assertEquals(McpSettings.DEFAULT_PORT, s.port)
        s.setPort(9123)
        assertEquals(9123, s.port)
        // \u91cd\u8bfb(\u4e0b\u6b21\u542f\u52a8)\u7167\u65e7,\u5f00\u5173\u7b49\u522b\u7684\u8bbe\u7f6e\u4e0d\u53d7\u5f71\u54cd
        s.setEnabled(true)
        val reloaded = settings()
        assertEquals(9123, reloaded.port)
        assertTrue(reloaded.enabled.value)
    }

    @Test fun portOutsideRangeIsRejected() {
        val s = settings()
        for (bad in listOf(1023, 65536, 0, -1)) {
            try {
                s.setPort(bad); fail("port $bad should be rejected")
            } catch (_: IllegalArgumentException) {}
        }
        assertEquals(McpSettings.DEFAULT_PORT, s.port)
        assertEquals(McpSettings.DEFAULT_PORT, settings().port)
    }

    @Test fun handEditedPortInFileStillRead() {
        // \u6539\u52a8\u524d\u53ea\u80fd\u624b\u5de5\u7f16\u8f91 mcp.json \u91cc\u7684 port;\u8fd9\u79cd\u5b58\u91cf\u914d\u7f6e\u7ee7\u7eed\u6309\u5b83\u8bfb
        tmp.root.resolve("mcp.json").writeText("""{"enabled":false,"port":9123,"historyEnabled":false}""")
        assertEquals(9123, settings().port)
    }
}
