package com.orbit.assistant.core.device.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairingScreenTest {
    private fun read(vararg texts: String) = PairingScreen.read(texts.toList())

    @Test
    fun readsCodeAndPortFromATypicalPairingWindow() {
        val r = read("Pair with device", "Wi-Fi pairing code", "482 913", "IP address & Port", "192.168.1.23:37145", "Cancel")
        assertEquals(PairingScreenReading("482913", 37145), r)
    }

    @Test
    fun codeMustBeTheWholeTextExactlySixDigits() {
        assertEquals("123456", read("123456").code)
        assertEquals("123456", read("  12 34 56 ").code)
        assertEquals("123456", read("123 456").code)
        assertNull(read("12345").code)
        assertNull(read("1234567").code)
        assertNull(read("\u4ee3\u7801 123456").code)
        assertNull(read("123-456").code)
        assertNull(read("20241024").code)
        assertNull(read("12:30").code)
        assertNull(read("13").code)
    }

    @Test
    fun ignoresVersionNumbersTimesAndOtherNumbers() {
        val r = read("Android 13", "12:30", "Version 13.0.1", "100%", "482913", "Build 1234567", "10.0.0.5:5555")
        assertEquals(PairingScreenReading("482913", 5555), r)
    }

    @Test
    fun twoDifferentCodesOnOneWindowAreAmbiguous() {
        assertNull(read("111111", "222222", "10.0.0.2:40000").code)
        // \u540c\u4e00\u4e2a\u7801\u51fa\u73b0\u4e24\u6b21(\u6bd4\u5982\u6807\u9898\u548c\u6b63\u6587)\u4e0d\u7b97\u6b67\u4e49
        assertEquals("111111", read("111111", "111 111").code)
    }

    @Test
    fun portPatterns() {
        assertEquals(37000, read("192.168.0.4:37000").port)
        assertEquals(37000, read("IP \u5730\u5740\u548c\u7aef\u53e3\n192.168.0.4:37000").port)
        assertEquals(41001, read("[fe80::1c2d:3eff:fe4f:5a6b]:41001").port)
        assertEquals(41001, read("[fe80::1%wlan0]:41001").port)
        assertEquals(1, read("10.0.0.1:1").port)
        assertEquals(65535, read("10.0.0.1:65535").port)
        assertNull(read("10.0.0.1:0").port)
        assertNull(read("10.0.0.1:65536").port)
        assertNull(read("10.0.0.1:123456").port)
        assertNull(read("300.1.1.1:4000").port)
        assertNull(read("12:30").port)
        assertNull(read("1.2.3:4000").port)
        assertNull(read("fe80::1:4000").port)
        assertNull(read("v1.2.3.4:5000a").port)
    }

    @Test
    fun twoDifferentPortsOnOneWindowAreAmbiguous() {
        assertNull(read("192.168.0.4:37000", "192.168.0.4:41000").port)
        assertEquals(37000, read("192.168.0.4:37000", "192.168.0.4:37000").port)
    }

    @Test
    fun nothingToRead() {
        assertEquals(PairingScreenReading(null, null), read())
        assertEquals(PairingScreenReading(null, null), read("", "  ", "Wireless debugging"))
    }

    @Test
    fun attemptsOnlyWithAPortAndANewCode() {
        val both = PairingScreenReading("482913", 37145)
        val codeOnly = PairingScreenReading("482913", null)
        val idle = BuiltinShellStatus.NotPaired
        assertEquals(PairingAttempt("482913", 37145), PairingScreen.attempt(both, portFound = false, status = idle, tried = emptySet()))
        // \u5c4f\u4e0a\u6ca1\u8bfb\u5230\u7aef\u53e3:\u5df2\u7ecf\u627e\u5230\u914d\u5bf9\u7a97\u53e3\u65f6\u7528\u627e\u5230\u7684\u90a3\u4e2a
        assertEquals(PairingAttempt("482913", null), PairingScreen.attempt(codeOnly, portFound = true, status = idle, tried = emptySet()))
        assertNull(PairingScreen.attempt(codeOnly, portFound = false, status = idle, tried = emptySet()))
        assertNull(PairingScreen.attempt(PairingScreenReading(null, 37145), portFound = true, status = idle, tried = emptySet()))
        // \u8bd5\u8fc7\u7684\u7801(\u6bd4\u5982\u7801\u4e0d\u5bf9)\u4e0d\u518d\u8bd5,\u6362\u4e86\u65b0\u7801\u624d\u8bd5
        val wrong = BuiltinShellStatus.Failed(BuiltinShellFailure.WrongCode)
        assertNull(PairingScreen.attempt(both, portFound = true, status = wrong, tried = setOf("482913")))
        assertEquals(
            PairingAttempt("555666", 37145),
            PairingScreen.attempt(both.copy(code = "555666"), portFound = true, status = wrong, tried = setOf("482913")),
        )
    }

    @Test
    fun noAttemptWhilePairingOrDone() {
        val both = PairingScreenReading("482913", 37145)
        listOf(BuiltinShellStatus.Connecting, BuiltinShellStatus.Running, BuiltinShellStatus.Failed(BuiltinShellFailure.HelperStartFailed))
            .forEach { assertNull(it.toString(), PairingScreen.attempt(both, portFound = true, status = it, tried = emptySet())) }
        assertEquals(
            PairingAttempt("482913", 37145),
            PairingScreen.attempt(both, portFound = true, status = BuiltinShellStatus.Failed(BuiltinShellFailure.AuthorizationRevoked), tried = emptySet()),
        )
    }

    @Test
    fun pausedFlagSuppressesAutoPairingEvenWhenStatusIsNotPaired() {
        val reading = PairingScreenReading(code = "123456", port = 37000)
        assertNull(PairingScreen.attempt(reading, portFound = true, status = BuiltinShellStatus.Paused, tried = emptySet()))
        assertNull(PairingScreen.attempt(reading, portFound = true, status = BuiltinShellStatus.NotPaired, tried = emptySet(), paused = true))
    }
}
