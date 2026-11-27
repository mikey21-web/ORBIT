package com.orbit.assistant.core.orbit

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

interface DevicePort {
    val id: String
    val kind: String
    fun isAvailable(): Boolean
    fun send(event: OrbitEvent)
}

class MockDevicePort(
    override val id: String,
    override val kind: String,
    private val available: Boolean = true,
) : DevicePort {
    val received = mutableListOf<OrbitEvent>()
    override fun isAvailable(): Boolean = available
    override fun send(event: OrbitEvent) {
        if (available) received += event
    }
}

class DeviceRegistry {
    private val ports = LinkedHashMap<String, DevicePort>()

    fun register(port: DevicePort) {
        ports[port.id] = port
    }

    fun remove(id: String) {
        ports.remove(id)
    }

    fun get(id: String): DevicePort? = ports[id]

    fun all(): List<DevicePort> = ports.values.toList()

    fun available(): List<DevicePort> = ports.values.filter { it.isAvailable() }
}

class CrossDeviceHandoff(
    private val registry: DeviceRegistry,
    private val bus: OrbitEventBus,
) {
    private val active = LinkedHashMap<String, String>()

    fun start(taskId: String, from: String, to: String, payload: JsonObject) {
        val target = registry.get(to) ?: throw IllegalArgumentException("unknown device: $to")
        active[taskId] = to
        val event = OrbitEvent(
            type = "handoff.started",
            source = from,
            target = to,
            identity = OrbitIdentity(userId = "orbit-local"),
            payload = buildJsonObject {
                put("taskId", taskId)
                put("payload", payload)
            },
        )
        target.send(event)
        bus.publish(event)
    }

    fun location(taskId: String): String? = active[taskId]

    fun complete(taskId: String, source: String) {
        val device = active.remove(taskId) ?: return
        bus.publish(
            OrbitEvent(
                type = "handoff.completed",
                source = source,
                target = device,
                identity = OrbitIdentity(userId = "orbit-local"),
                payload = buildJsonObject { put("taskId", taskId) },
            )
        )
    }
}
