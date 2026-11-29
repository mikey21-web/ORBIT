package com.orbit.assistant.core.device.adb

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.Inet4Address
import java.net.NetworkInterface

class AdbHostsTest {
    @Test
    fun loopbackLiteralsAndExactLocalhostAreOwn() {
        for (host in listOf(
            "127.0.0.1", "127.255.255.254", "127.000.000.001", " 127.0.0.1 ",
            "::1", "[::1]", " [::1%0] ", "0:0:0:0:0:0:0:1",
            "::ffff:127.0.0.1", "[::ffff:127.255.255.254]", "0:0:0:0:0:ffff:7f00:1",
            "localhost", "LOCALHOST.", " localhost ",
        )) {
            assertNotNull(host, AdbHosts.ownAddress(host))
        }
        // localhost \u4e0d\u67e5 hosts/DNS,\u4e5f\u4e0d\u63a5\u53d7\u5b83\u7684\u5b50\u57df;\u56fa\u5b9a\u6210\u8fd9\u4e2a\u5df2\u9a8c\u8bc1\u7684 IPv4 \u56de\u73af\u3002
        assertArrayEquals(byteArrayOf(127, 0, 0, 1), AdbHosts.ownAddress("LOCALHOST.")!!.address)
        val target = AdbHosts.ownSocketAddress("[::1]", 5555)
        assertNotNull(target)
        assertFalse(target!!.isUnresolved)
    }

    @Test
    fun everyAddressOnThisMachineIncludingScopedIpv6IsOwn() {
        val own = runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().flatMap { it.inetAddresses.toList() }
        }.getOrDefault(emptyList())
        for (address in own) {
            // hostAddress \u53ef\u80fd\u5e26 %en0 \u6216 %3;\u4fdd\u7559 scope,\u9a8c\u8bc1\u540e\u518d\u8fde\u63a5\u4e5f\u5fc5\u987b\u662f\u8fd9\u4efd\u5730\u5740\u3002
            assertNotNull(address.hostAddress, AdbHosts.ownAddress(address.hostAddress))
            if (address is Inet4Address) {
                assertNotNull(address.hostAddress, AdbHosts.ownAddress("::ffff:${address.hostAddress}"))
            }
        }
    }

    @Test
    fun lookalikeNamesAndNonCanonicalNumbersAreRejectedWithoutResolution() {
        for (host in listOf(
            "127.evil.com", "127.0.0.1.example.com", "localhost.example.com", "evil.localhost", ".localhost",
            "adb.example.com", "my-phone.local", "127.0.0.1@evil.com", "http://127.0.0.1",
            "127.1", "2130706433", "0x7f000001", "127.0.0.1.", "256.1.1.1", "1..2.3", "1.2.3.4.5",
        )) {
            assertNull(host, AdbHosts.ownAddress(host))
        }
    }

    @Test
    fun otherMachinesAndMappedOrTranslatedRemoteAddressesAreRejected() {
        for (host in listOf(
            "192.0.2.1", "203.0.113.9", "8.8.8.8", "2001:db8::1",
            "::ffff:192.0.2.1", "::ffff:8.8.8.8", "::127.0.0.1", "::ffff:0:127.0.0.1", "64:ff9b::7f00:1",
        )) {
            assertNull(host, AdbHosts.ownAddress(host))
        }
    }

    @Test
    fun malformedIpv6BracketsAndScopesAreRejected() {
        for (host in listOf(
            "", "   ", "[127.0.0.1]", "[::1", "::1]", "[[::1]]", "[ ::1 ]", "::1%", "::1%a%b",
            "::1%interface-that-does-not-exist", "1::2::3", "1:2:3:4:5:6:7:8:9", "1:2:3:4:5:6:7:8::",
            "::ffff:999.0.0.1", ":::1", "127.0.0. 1",
        )) {
            assertNull(host, AdbHosts.ownAddress(host))
        }
    }
}
