package com.orbit.assistant.calls.instructions

import org.junit.Assert.*
import org.junit.Test

class CallInstructionStoreTest {
    private class Backend : CallInstructionBackend {
        var value: String? = null
        var writable = true
        override fun read() = value
        override fun write(value: String): Boolean {
            if (writable) this.value = value
            return writable
        }
    }
    private fun rule(id: String = "a", expiry: Long? = null) =
        CallInstruction(id, "\u9001\u8d27", "\u5feb\u9012\u6765\u7535", "\u53ea\u8be2\u95ee\u5305\u88f9\u653e\u7f6e\u5730\u70b9\uff0c\u4e0d\u63d0\u4f9b\u95e8\u7981", expiresAtMs = expiry)

    @Test fun explicitRulesSurviveRecreationAndExpireWithoutBeingDeleted() {
        val backend = Backend()
        val first = CallInstructionStore(backend, { 100L })
        first.save(rule(expiry = 200L))
        assertTrue(first.promptSnapshot().contains("\u5305\u88f9"))
        val afterRestart = CallInstructionStore(backend, { 200L })
        assertEquals("", afterRestart.promptSnapshot())
        assertEquals(1, afterRestart.items.value.size)
    }

    @Test fun failedSaveCannotBecomeAnActiveInstruction() {
        val backend = Backend()
        val store = CallInstructionStore(backend)
        store.save(rule())
        backend.writable = false
        assertThrows(IllegalStateException::class.java) { store.save(rule().copy(response = "\u4fee\u6539\u540e\u7684\u4ea4\u4ee3")) }
        assertFalse(store.promptSnapshot().contains("\u4fee\u6539\u540e\u7684\u4ea4\u4ee3"))
        assertNotNull(store.error.value)
    }

    @Test fun unreadableStorageIsNotReplacedWithEmptyRules() {
        val backend = Backend().apply { value = "bad json" }
        val store = CallInstructionStore(backend)
        assertFalse(store.load())
        assertThrows(IllegalStateException::class.java) { store.save(rule()) }
        assertEquals("bad json", backend.value)
    }

    @Test fun disabledAndDeletedRulesCannotReachTheNextCall() {
        val store = CallInstructionStore(Backend())
        store.save(rule())
        store.setEnabled("a", false)
        assertEquals("", store.promptSnapshot())
        store.setEnabled("a", true)
        assertTrue(store.promptSnapshot().isNotEmpty())
        store.remove("a")
        assertEquals("", store.promptSnapshot())
    }
}
