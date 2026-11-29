package com.orbit.assistant.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** \u8bbe\u7f6e › \u7f51\u7edc\u4ee3\u7406:\u53ef\u80fd\u5e26\u8d26\u53f7\u5bc6\u7801,\u52a0\u5bc6\u5b58\u6210\u6587\u4ef6\u3001\u4e0d\u843d\u660e\u6587;\u5730\u5740\u5148\u6838\u5bf9\u518d\u5b58;\u7ed9\u4eba\u770b\u7684\u5199\u6cd5\u4e0d\u5e26\u8d26\u53f7\u5bc6\u7801;\u65e7\u7248\u53ea\u7ed9\u5bb9\u5668\u7528\u65f6\u5b58\u7684\u90a3\u4efd\u7167\u6837\u63a5\u4e0a\u3002 */
class NetProxyStoreTest {
    private val dir: File = Files.createTempDirectory("proxy").toFile()

    /** \u6d4b\u8bd5\u7528\u7684\u300c\u52a0\u5bc6\u300d:\u9010\u5b57\u8282\u53d6\u53cd,\u591f\u770b\u51fa\u6587\u4ef6\u91cc\u4e0d\u662f\u539f\u6587\u3002 */
    private val cipher = object : KeyCipher {
        override fun encrypt(plain: ByteArray) = ByteArray(plain.size) { plain[it].toInt().inv().toByte() }
        override fun decrypt(data: ByteArray) = encrypt(data)
    }

    @Test fun storedEncryptedAndReadBack() {
        val proxy = "http://alice:s3cret@10.0.0.2:8080"
        NetProxyStore(dir, cipher).set(proxy)
        val file = File(dir, "net-proxy.bin")
        assertTrue(file.isFile)
        val raw = String(file.readBytes(), Charsets.ISO_8859_1)
        assertFalse("\u6587\u4ef6\u91cc\u4e0d\u662f\u660e\u6587", raw.contains("s3cret") || raw.contains("alice"))
        // \u65b0\u5f00\u4e00\u4efd(\u50cf\u91cd\u542f\u4e4b\u540e)\u7167\u6837\u8bfb\u5f97\u51fa\u6765
        assertEquals(proxy, NetProxyStore(dir, cipher).get())
    }

    @Test fun emptyRemovesTheFile() {
        val store = NetProxyStore(dir, cipher)
        store.set("socks5://127.0.0.1:1080")
        store.set("  ")
        assertEquals("", store.get())
        assertFalse(File(dir, "net-proxy.bin").exists())
        assertEquals("", NetProxyStore(dir, cipher).get())
    }

    /** \u89e3\u4e0d\u5f00(\u5bc6\u94a5\u6ca1\u4e86)\u5f53\u6ca1\u8bbe,\u4e0d\u8ba9\u547d\u4ee4\u5e26\u7740\u4e71\u7801\u53bb\u8fde\u3002 */
    @Test fun unreadableCountsAsNotSet() {
        File(dir, "net-proxy.bin").writeBytes(byteArrayOf(1, 2, 3))
        val broken = object : KeyCipher {
            override fun encrypt(plain: ByteArray) = plain
            override fun decrypt(data: ByteArray): ByteArray = throw IllegalStateException("key gone")
        }
        assertEquals("", NetProxyStore(dir, broken).get())
    }

    @Test fun onlyProxyAddressesAreAccepted() {
        for (ok in listOf("", "http://127.0.0.1:7890", "https://proxy.example.com:443", "socks5h://u:p@[::1]:1080", "HTTP://host:80/")) {
            assertTrue(ok, NetProxyStore.valid(ok))
        }
        for (bad in listOf("127.0.0.1:7890", "ftp://h:21", "http://host", "http://host:0", "http://host:70000", "http://h:80/path", "http://h :80", "http://h:80?x=1")) {
            assertFalse(bad, NetProxyStore.valid(bad))
        }
    }

    @Test fun displayLeavesOutCredentials() {
        assertEquals("http://10.0.0.2:8080", NetProxyStore.display("http://alice:s3cret@10.0.0.2:8080"))
        assertEquals("socks5://127.0.0.1:1080", NetProxyStore.display("socks5://127.0.0.1:1080"))
    }

    /** \u53e6\u4e00\u628a\u300c\u5bc6\u94a5\u300d:\u6309\u5b57\u8282\u52a0\u4e00,\u548c [cipher] \u89e3\u4e0d\u901a\u3002 */
    private val legacyCipher = object : KeyCipher {
        override fun encrypt(plain: ByteArray) = ByteArray(plain.size) { (plain[it] + 1).toByte() }
        override fun decrypt(data: ByteArray) = ByteArray(data.size) { (data[it] - 1).toByte() }
    }

    /** \u65e7\u7248\u53ea\u7ed9\u5bb9\u5668\u7528\u65f6\u5b58\u7684\u4ee3\u7406:\u5347\u7ea7\u540e\u7167\u6837\u8bfb\u5f97\u51fa,\u6539\u5b58\u6210\u65b0\u6587\u4ef6\u3001\u5220\u6389\u65e7\u7684,\u4e4b\u540e\u53ea\u8ba4\u65b0\u7684\u3002 */
    @Test fun containerOnlySettingIsCarriedOver() {
        val old = File(dir, "container-proxy.bin")
        old.writeBytes(legacyCipher.encrypt("socks5://bob:pw@10.0.0.9:1080".toByteArray()))
        var changes = 0
        val store = NetProxyStore(dir, cipher, legacyCipher) { changes++ }
        assertEquals("socks5://bob:pw@10.0.0.9:1080", store.get())
        assertFalse(old.exists())
        assertTrue(File(dir, "net-proxy.bin").isFile)
        assertEquals("\u8bfb\u7684\u65f6\u5019\u4e0d\u7b97\u6539\u4e86\u8bbe\u7f6e", 0, changes)
        // \u91cd\u542f\u540e(\u6ca1\u6709\u65e7\u6587\u4ef6\u4e86)\u7167\u6837\u662f\u8fd9\u4e00\u4e2a
        assertEquals("socks5://bob:pw@10.0.0.9:1080", NetProxyStore(dir, cipher, legacyCipher).get())
        store.set("http://127.0.0.1:7890")
        assertEquals(1, changes)
    }

    /** \u65b0\u7684\u5df2\u7ecf\u6709\u4e86:\u65e7\u6587\u4ef6\u4e0d\u8986\u76d6\u5b83\u3002 */
    @Test fun newSettingWinsOverLeftoverLegacyFile() {
        NetProxyStore(dir, cipher).set("http://10.0.0.2:8080")
        File(dir, "container-proxy.bin").writeBytes(legacyCipher.encrypt("http://old:1".toByteArray()))
        assertEquals("http://10.0.0.2:8080", NetProxyStore(dir, cipher, legacyCipher).get())
    }

    /** \u65e7\u6587\u4ef6\u89e3\u4e0d\u5f00:\u5f53\u6ca1\u8bbe,\u4e0d\u62a5\u9519\u3002 */
    @Test fun unreadableLegacyFileCountsAsNotSet() {
        File(dir, "container-proxy.bin").writeBytes(byteArrayOf(9, 9))
        val broken = object : KeyCipher {
            override fun encrypt(plain: ByteArray) = plain
            override fun decrypt(data: ByteArray): ByteArray = throw IllegalStateException("key gone")
        }
        assertEquals("", NetProxyStore(dir, cipher, broken).get())
    }
}
