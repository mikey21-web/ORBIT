package app.orbit.glasses.seeq

/**
 * Transport-agnostic connection lifecycle for ORBIT. Mirrors the recovered vendor
 * phases (scan 12 s, bond, connect, discover, init) but uses bounded exponential
 * backoff instead of the vendor's fixed ~300 s reconnect loop.
 *
 * This class performs no I/O; Android BLE code drives it with events.
 */
class SeeQConnectionStateMachine(
    private val initialBackoffMs: Long = 1_000L,
    private val maxBackoffMs: Long = 300_000L,
    private val maxRetries: Int = 5
) {
    enum class State { IDLE, SCANNING, FOUND, BONDING, CONNECTING, DISCOVERING, INITIALISING, READY, RECONNECTING, FAILED }

    enum class Event {
        START_SCAN, SCAN_TIMEOUT, DEVICE_FOUND, BOND_OK, BOND_FAILED,
        CONNECTED, GATT_FAILED, SERVICES_OK, SERVICES_MISSING,
        HANDSHAKE_OK, HANDSHAKE_FAILED, DISCONNECTED, RETRY_TICK,
        USER_DISCONNECT, ADAPTER_OFF
    }

    data class Transition(val from: State, val to: State, val event: Event, val accepted: Boolean)

    var state: State = State.IDLE
        private set
    var retryCount: Int = 0
        private set
    var lastError: String? = null
        private set
    private val history = mutableListOf<Transition>()
    val transitions: List<Transition> get() = history.toList()

    fun on(event: Event): Transition {
        val from = state
        val to = when (event) {
            Event.START_SCAN -> if (state == State.IDLE || state == State.FAILED) State.SCANNING else state
            Event.SCAN_TIMEOUT -> if (state == State.SCANNING) State.IDLE else state
            Event.DEVICE_FOUND -> if (state == State.SCANNING) State.FOUND else state
            Event.BOND_OK, Event.BOND_FAILED -> {
                lastError = if (event == Event.BOND_FAILED) "bond failed" else null
                if (state == State.FOUND) if (event == Event.BOND_OK) State.CONNECTING else State.IDLE else state
            }
            Event.CONNECTED -> if (state == State.CONNECTING) State.DISCOVERING else state
            Event.GATT_FAILED -> {
                lastError = "gatt failed"
                if (state == State.CONNECTING || state == State.DISCOVERING) State.RECONNECTING else state
            }
            Event.SERVICES_OK -> if (state == State.DISCOVERING) State.INITIALISING else state
            Event.SERVICES_MISSING -> {
                lastError = "required characteristics missing"
                if (state == State.DISCOVERING) State.IDLE else state
            }
            Event.HANDSHAKE_OK -> if (state == State.INITIALISING) State.READY else state
            Event.HANDSHAKE_FAILED -> {
                lastError = "handshake failed"
                if (state == State.INITIALISING) State.RECONNECTING else state
            }
            Event.DISCONNECTED -> if (state == State.READY) {
                retryCount = 0
                State.RECONNECTING
            } else state
            Event.RETRY_TICK -> when {
                state != State.RECONNECTING -> state
                retryCount < maxRetries -> { retryCount++; State.CONNECTING }
                else -> { lastError = "retry budget exhausted"; State.FAILED }
            }
            Event.USER_DISCONNECT, Event.ADAPTER_OFF -> {
                lastError = if (event == Event.ADAPTER_OFF) "adapter off" else null
                retryCount = 0
                State.IDLE
            }
        }
        state = to
        val accepted = to != from || event == Event.RETRY_TICK
        history += Transition(from, to, event, accepted)
        return history.last()
    }

    /** Bounded exponential backoff: 1s, 2s, 4s … capped at the vendor-scale 300 s. */
    fun backoffMs(): Long = minOf(maxBackoffMs, initialBackoffMs shl minOf(retryCount, 30))

    fun reset() {
        state = State.IDLE
        retryCount = 0
        lastError = null
        history.clear()
    }
}
