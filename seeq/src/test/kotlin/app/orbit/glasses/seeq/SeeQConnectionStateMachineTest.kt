package app.orbit.glasses.seeq

import app.orbit.glasses.seeq.SeeQConnectionStateMachine.Event
import app.orbit.glasses.seeq.SeeQConnectionStateMachine.State
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class SeeQConnectionStateMachineTest {

    private fun readyMachine(): SeeQConnectionStateMachine {
        val m = SeeQConnectionStateMachine()
        m.on(Event.START_SCAN)
        m.on(Event.DEVICE_FOUND)
        m.on(Event.BOND_OK)
        m.on(Event.CONNECTED)
        m.on(Event.SERVICES_OK)
        m.on(Event.HANDSHAKE_OK)
        return m
    }

    @Test
    fun `happy path reaches ready`() {
        val m = readyMachine()
        assertEquals(State.READY, m.state)
        assertTrue(m.transitions.all { it.accepted })
    }

    @Test
    fun `invalid events are ignored`() {
        val m = SeeQConnectionStateMachine()
        m.on(Event.HANDSHAKE_OK)
        assertEquals(State.IDLE, m.state)
        assertFalse(m.transitions.last().accepted)
    }

    @Test
    fun `disconnect enters reconnect and bounded retries end failed`() {
        val m = readyMachine()
        m.on(Event.DISCONNECTED)
        assertEquals(State.RECONNECTING, m.state)
        repeat(5) { m.on(Event.RETRY_TICK); m.on(Event.GATT_FAILED) }
        assertEquals(State.RECONNECTING, m.state)
        m.on(Event.RETRY_TICK)
        assertEquals(State.FAILED, m.state)
        assertEquals("retry budget exhausted", m.lastError)
    }

    @Test
    fun `backoff is exponential and capped`() {
        val r = SeeQConnectionStateMachine(initialBackoffMs = 1_000, maxBackoffMs = 8_000)
        assertEquals(1_000, r.backoffMs())
        r.on(Event.START_SCAN); r.on(Event.DEVICE_FOUND); r.on(Event.BOND_OK); r.on(Event.CONNECTED)
        r.on(Event.SERVICES_OK); r.on(Event.HANDSHAKE_OK); r.on(Event.DISCONNECTED)
        assertEquals(1_000, r.backoffMs())
        r.on(Event.RETRY_TICK)
        assertEquals(2_000, r.backoffMs())
        repeat(5) {
            r.on(Event.GATT_FAILED)
            r.on(Event.RETRY_TICK)
        }
        assertEquals(8_000, r.backoffMs())
    }

    @Test
    fun `user disconnect and adapter off reset to idle`() {
        val m = readyMachine()
        m.on(Event.DISCONNECTED)
        m.on(Event.ADAPTER_OFF)
        assertEquals(State.IDLE, m.state)
        assertEquals(0, m.retryCount)
    }

    @Test
    fun `missing services abort instead of guessing characteristics`() {
        val m = SeeQConnectionStateMachine()
        m.on(Event.START_SCAN); m.on(Event.DEVICE_FOUND); m.on(Event.BOND_OK); m.on(Event.CONNECTED)
        m.on(Event.SERVICES_MISSING)
        assertEquals(State.IDLE, m.state)
        assertEquals("required characteristics missing", m.lastError)
    }
}
