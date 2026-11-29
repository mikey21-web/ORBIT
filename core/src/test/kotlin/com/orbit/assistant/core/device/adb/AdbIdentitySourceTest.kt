package com.orbit.assistant.core.device.adb

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateCrtKey
import java.security.interfaces.RSAPrivateKey
import java.security.spec.RSAKeyGenParameterSpec
import java.security.spec.RSAPrivateKeySpec

class AdbIdentitySourceTest {
    private class MemKeyStore(var bytes: ByteArray? = null) : AdbKeyStore {
        var writes = 0
        var unreadable = false
        override fun read(): ByteArray? {
            if (unreadable) throw AdbKeyUnreadableException("cannot unwrap")
            return bytes?.copyOf()
        }
        override fun write(pkcs8: ByteArray) { bytes = pkcs8.copyOf(); writes++ }
        override fun clear() { bytes = null; unreadable = false }
    }

    private val crt = TestTls.client.keyPair.private as RSAPrivateCrtKey

    /** \u540c\u4e00\u628a\u94a5\u5319,\u4f46\u5e73\u53f0\u7ed9\u51fa\u7684\u662f\u4e0d\u5e26 CRT \u53c2\u6570\u7684 RSA \u79c1\u94a5(\u7f16\u7801\u91cc\u516c\u5f00\u6307\u6570\u5199 0)\u3002 */
    private fun nonCrt(key: RSAPrivateCrtKey = crt): RSAPrivateKey =
        KeyFactory.getInstance("RSA").generatePrivate(RSAPrivateKeySpec(key.modulus, key.privateExponent)) as RSAPrivateKey

    @Test
    fun generatedKeyRoundTripsToTheIdenticalPublicKey() {
        // \u5347\u7ea7\u524d\u5b58\u4e0b\u7684\u5c31\u662f generate() \u51fa\u6765\u7684\u79c1\u94a5\u7f16\u7801:\u8bfb\u56de\u6765\u8981\u662f\u540c\u4e00\u628a\u516c\u94a5,\u5df2\u914d\u5bf9\u7684\u4e0d\u7528\u91cd\u914d
        repeat(3) {
            val id = AdbIdentity.generate("orbit@x")
            val back = AdbIdentity.fromPkcs8(id.keyPair.private.encoded, "orbit@x")
            assertArrayEquals(id.publicKey.encoded, back.publicKey.encoded)
            assertEquals(id.adbPublicKey, back.adbPublicKey)
            assertArrayEquals(id.certificate.publicKey.encoded, back.certificate.publicKey.encoded)
        }
    }

    @Test
    fun nonCrtPrivateKeyStillParsesToTheSamePublicKey() {
        val key = nonCrt()
        assertFalse(key is RSAPrivateCrtKey)
        val id = AdbIdentity.fromPkcs8(key.encoded, "orbit@x")
        assertEquals(TestTls.client.publicKey, id.publicKey)
        assertEquals(BigInteger.valueOf(65537), id.publicKey.publicExponent)
        id.certificate.verify(TestTls.client.publicKey)
    }

    @Test
    fun publicExponentComesFromTheEncodingWhenTheKeyObjectLacksIt() {
        assertEquals(BigInteger.valueOf(65537), Pkcs8Rsa.publicExponent(crt.encoded))
        // \u4e0d\u5e26 CRT \u7684\u7f16\u7801\u91cc\u6307\u6570\u662f 0:\u5f53\u4f5c\u4e0d\u77e5\u9053
        assertEquals(BigInteger.ZERO, Pkcs8Rsa.publicExponent(nonCrt().encoded))
        assertNull(Pkcs8Rsa.publicExponent(byteArrayOf(0x30, 0x05, 1)))
        // \u5e73\u53f0\u7ed9\u7684\u79c1\u94a5\u4e0d\u5e26 CRT,\u7f16\u7801\u91cc\u5374\u6709\u6307\u6570:\u7528\u7f16\u7801\u91cc\u7684
        assertEquals(BigInteger.valueOf(65537), AdbIdentity.publicExponent(nonCrt(), crt.encoded))
    }

    @Test
    fun exponentThatIsNotF4AndNotStoredIsRejectedNotGuessed() {
        val g = KeyPairGenerator.getInstance("RSA").apply { initialize(RSAKeyGenParameterSpec(2048, BigInteger.valueOf(65539))) }
        val odd = g.generateKeyPair().private as RSAPrivateCrtKey
        val stripped = nonCrt(odd)
        assertThrows(AdbKeyUnreadableException::class.java) { AdbIdentity.fromPkcs8(stripped.encoded, "orbit@x") }
        // \u7f16\u7801\u91cc\u5e26\u7740\u6307\u6570\u7684\u7167\u5e38\u8bfb
        assertEquals(BigInteger.valueOf(65539), AdbIdentity.fromPkcs8(odd.encoded, "orbit@x").publicKey.publicExponent)
    }

    @Test
    fun garbageIsUnreadable() {
        assertThrows(AdbKeyUnreadableException::class.java) { AdbIdentity.fromPkcs8(byteArrayOf(1, 2, 3), "orbit@x") }
    }

    @Test
    fun noKeyStoredCreatesAndStoresOne() {
        val store = MemKeyStore()
        val src = AdbIdentitySource(store, { "orbit@x" })
        assertEquals(AdbKeyState.NotLoaded, src.state)
        val id = src.forConnect()
        assertEquals(AdbKeyState.Created, src.state)
        assertEquals(1, store.writes)
        assertArrayEquals(id.keyPair.private.encoded, store.bytes)
        val again = AdbIdentitySource(store, { "orbit@x" })
        assertEquals(id.publicKey, again.forConnect().publicKey)
        assertEquals(AdbKeyState.Loaded, again.state)
        assertEquals(1, store.writes)
    }

    @Test
    fun unreadableStoredKeyIsReportedAndNeverOverwrittenByConnect() {
        val garbage = byteArrayOf(0x30, 0x03, 2, 1, 0)
        val store = MemKeyStore(garbage)
        val logged = mutableListOf<String>()
        val src = AdbIdentitySource(store, { "orbit@x" }) { msg, _ -> logged += msg }
        assertThrows(AdbKeyUnreadableException::class.java) { src.forConnect() }
        assertThrows(AdbKeyUnreadableException::class.java) { src.forConnect() }
        assertEquals(AdbKeyState.Unreadable, src.state)
        assertNotNull(src.problem)
        assertTrue(logged.isNotEmpty())
        assertArrayEquals(garbage, store.bytes)
        assertEquals(0, store.writes)

        // \u89e3\u4e0d\u5f00(\u5305\u88c5\u5bc6\u94a5\u6ca1\u4e86)\u4e5f\u4e00\u6837
        val locked = MemKeyStore(TestTls.client.keyPair.private.encoded).apply { unreadable = true }
        assertThrows(AdbKeyUnreadableException::class.java) { AdbIdentitySource(locked, { "orbit@x" }).forConnect() }
        assertEquals(0, locked.writes)
    }

    @Test
    fun pairingReplacesAnUnreadableKeyAndConnectThenUsesTheNewOne() {
        val store = MemKeyStore(byteArrayOf(9, 9, 9))
        val src = AdbIdentitySource(store, { "orbit@x" })
        val paired = src.forPairing()
        assertEquals(AdbKeyState.Created, src.state)
        assertNull(src.problem)
        assertArrayEquals(paired.keyPair.private.encoded, store.bytes)
        assertSame(paired, src.forConnect())
    }

    @Test
    fun pairingReusesAReadableKey() {
        val stored = TestTls.client.keyPair.private.encoded
        val store = MemKeyStore(stored)
        val src = AdbIdentitySource(store, { "orbit@x" })
        assertEquals(TestTls.client.publicKey, src.forPairing().publicKey)
        assertEquals(0, store.writes)
    }

    @Test
    fun pairAndConnectInOneProcessShareOneIdentityEvenIfTheStoreFailsLater() {
        val store = MemKeyStore()
        val src = AdbIdentitySource(store, { "orbit@x" })
        val forPair = src.forPairing()
        // \u5b58\u4e0b\u7684\u4e1c\u897f\u4e4b\u540e\u574f\u4e86:\u8fd9\u4e2a\u8fdb\u7a0b\u91cc\u4ecd\u7528\u914d\u5bf9\u65f6\u90a3\u4e00\u628a
        store.unreadable = true
        assertSame(forPair, src.forConnect())
        assertSame(forPair, src.forPairing())
    }

    @Test
    fun forgetClearsTheCacheAndTheStore() {
        val store = MemKeyStore()
        val src = AdbIdentitySource(store, { "orbit@x" })
        val first = src.forConnect()
        src.forget()
        assertNull(store.bytes)
        assertEquals(AdbKeyState.NotLoaded, src.state)
        val second = src.forPairing()
        assertNotEquals(first.publicKey, second.publicKey)
        assertArrayEquals(second.keyPair.private.encoded, store.bytes)
    }
}
