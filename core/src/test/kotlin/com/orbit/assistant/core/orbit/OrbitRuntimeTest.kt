package com.orbit.assistant.core.orbit

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrbitRuntimeTest {
    @Test
    fun `bus delivers filtered events without failing other subscribers`() {
        val identity = OrbitIdentity(userId = "user-1", userScope = "personal")
        val context = OrbitContext(identity)
        val seen = mutableListOf<String>()
        val sub = context.bus.subscribe(filter = { it.type == "device.registered" }) { seen += it.type }
        val badSub = context.bus.subscribe { throw IllegalStateException("subscriber failed") }

        context.registerDevice("phone-1", "phone")
        context.emit(
            type = "task.started",
            source = "phone-1",
            target = "laptop-1",
            payload = buildJsonObject { put("taskId", "task-1") },
        )

        assertEquals(listOf("device.registered"), seen)
        assertEquals(mapOf("phone-1" to "phone"), context.devices())
        var noopSeen = false
        val noopSub = context.bus.subscribe(filter = { it.type == "noop" }) { noopSeen = true }
        context.emit("noop", "test", payload = buildJsonObject { put("ok", true) })
        assertTrue(noopSeen)
        noopSub.close()
        sub.close()
        badSub.close()
    }
}
