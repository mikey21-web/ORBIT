package com.orbit.assistant.core.orbit

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

data class OrbitIdentity(
    val userId: String,
    val userScope: String = "personal",
    val sessionId: String = UUID.randomUUID().toString(),
)

data class OrbitEvent(
    val id: String = UUID.randomUUID().toString(),
    val type: String,
    val source: String,
    val target: String? = null,
    val identity: OrbitIdentity,
    val payload: JsonObject,
    val createdAtMs: Long = System.currentTimeMillis(),
    val confidence: String = "observed",
)

class OrbitEventBus {
    private val listeners = CopyOnWriteArrayList<Pair<(OrbitEvent) -> Boolean, (OrbitEvent) -> Unit>>()

    fun subscribe(
        filter: (OrbitEvent) -> Boolean = { true },
        listener: (OrbitEvent) -> Unit,
    ): AutoCloseable {
        val entry = filter to listener
        listeners += entry
        return AutoCloseable { listeners -= entry }
    }

    fun publish(event: OrbitEvent) {
        listeners.forEach { (filter, listener) ->
            if (!filter(event)) return@forEach
            try {
                listener(event)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
            }
        }
    }
}

class OrbitContext(
    val identity: OrbitIdentity,
    val bus: OrbitEventBus = OrbitEventBus(),
) {
    private val devices = LinkedHashMap<String, String>()

    fun registerDevice(id: String, kind: String) {
        devices[id] = kind
        bus.publish(
            OrbitEvent(
                type = "device.registered",
                source = id,
                identity = identity,
                payload = kotlinx.serialization.json.buildJsonObject {
                    put("deviceId", id)
                    put("kind", kind)
                },
            )
        )
    }

    fun devices(): Map<String, String> = devices.toMap()

    fun emit(type: String, source: String, target: String? = null, payload: JsonObject) {
        bus.publish(
            OrbitEvent(
                type = type,
                source = source,
                target = target,
                identity = identity,
                payload = payload,
            )
        )
    }
}
