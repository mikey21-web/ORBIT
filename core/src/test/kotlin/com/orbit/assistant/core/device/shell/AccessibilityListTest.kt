package com.orbit.assistant.core.device.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityListTest {
    private val orbit = PermissionCommands.accessibilityService("com.orbit.assistant")
    private val orbitLong = "com.orbit.assistant/com.orbit.assistant.a11y.OrbitAccessibilityService"
    private val other = "com.example.reader/.ReaderService"
    private val other2 = "org.sample.keys/org.sample.keys.KeyService"

    @Test
    fun emptyOrUnsetValues() {
        listOf(null, "", "   ", "null", "null\n", ":", " : ").forEach { raw ->
            assertEquals("raw=$raw", emptyList<String>(), AccessibilityList.entries(raw))
            assertFalse(AccessibilityList.contains(raw, orbit))
            assertEquals(orbit, AccessibilityList.with(raw, orbit))
            assertEquals("", AccessibilityList.without(raw, orbit))
        }
    }

    @Test
    fun appendKeepsOtherServicesInOrder() {
        assertEquals("$other:$orbit", AccessibilityList.with(other, orbit))
        assertEquals("$other:$other2:$orbit", AccessibilityList.with("$other:$other2\n", orbit))
    }

    @Test
    fun alreadyPresentIsNotDuplicated() {
        assertEquals("$other:$orbit", AccessibilityList.with("$other:$orbit", orbit))
        // 系统里存的是完整类名写法,也算已经有了
        assertEquals("$orbitLong:$other", AccessibilityList.with("$orbitLong:$other", orbit))
        assertTrue(AccessibilityList.contains(orbitLong, orbit))
    }

    @Test
    fun removeKeepsOthersAndHandlesBothSpellings() {
        assertEquals("$other:$other2", AccessibilityList.without("$other:$orbit:$other2", orbit))
        assertEquals(other, AccessibilityList.without("$orbitLong:$other", orbit))
        assertEquals(other, AccessibilityList.without(other, orbit))
        assertEquals("", AccessibilityList.without(orbit, orbit))
    }

    @Test
    fun strayColonsAndSpacesAreCleanedUp() {
        assertEquals("$other:$other2:$orbit", AccessibilityList.with(":$other:: $other2 :", orbit))
        assertEquals("$other:$other2", AccessibilityList.without("$other::$orbit:$other2:", orbit))
    }

    @Test
    fun differentServiceOfSamePackageIsNotConfused() {
        val sibling = "com.orbit.assistant/.a11y.OtherService"
        assertFalse(AccessibilityList.contains(sibling, orbit))
        assertEquals(sibling, AccessibilityList.without("$sibling:$orbit", orbit))
    }
}
