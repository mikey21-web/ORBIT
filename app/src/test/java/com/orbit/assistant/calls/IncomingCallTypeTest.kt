package com.orbit.assistant.calls

import com.orbit.assistant.settings.FeatureFlagsCapsuleTest.MemoryPrefs
import org.junit.Assert.*
import org.junit.Test

class IncomingCallTypeTest {
    private val number = "13800138000"
    private val ready = CallConfig(enabled = true, autoAnswer = true, audioVerified = true, credentialsConfigured = true,
        incomingScope = IncomingScope.TYPES, allowedCallTypes = setOf(IncomingCallType.PARCEL), allowedIncomingNumbers = setOf(number))

    @Test fun onlyUnambiguousSelectedTypeAllowsAutomaticAnswer() {
        val parcel = IncomingCallType.fromLabel("\u8be5\u53f7\u7801\u5df2\u88ab12\u4f4d\u7528\u6237\u6807\u8bb0\u4e3a“\u5feb\u9012\u7269\u6d41”")
        assertEquals(IncomingCallType.PARCEL, parcel)
        for (word in listOf("\u5916\u5356\u914d\u9001", "\u5feb\u9012\u9001\u9910", "\u914d\u9001", "\u5feb\u9012\u5c0f\u738b", "\u4e3e\u62a5\u5feb\u9012", "")) {
            assertFalse(CallPolicy.callerAllowed(ready, number, type = IncomingCallType.fromLabel(word)))
        }
        assertFalse(CallPolicy.callerAllowed(ready, null, type = parcel))
        assertTrue(CallPolicy.canStartAutoAnswer(ready, ready, number, 8000, type = parcel))
        assertFalse(CallPolicy.canStartAutoAnswer(ready, ready, number, 8001, type = parcel))
        val removed = ready.copy(allowedCallTypes = emptySet())
        assertFalse(CallPolicy.canStartAutoAnswer(removed, ready, number, 200, type = parcel))
        assertFalse(CallPolicy.canStartAutoAnswer(ready, removed, number, 200, type = parcel))
        assertFalse(CallPolicy.callerAllowed(ready.copy(bypassIncomingNumbers = setOf("+86$number")), number, type = parcel))
        assertNull(IncomingCallType.fromLabel("\u5feb\u9012", requireMark = true))
        assertEquals(parcel, IncomingCallType.fromLabel("\u5feb\u9012\uff0824\u4eba\u6807\u8bb0\uff09\uff08\u817e\u8baf\uff09", requireMark = true))
    }

    @Test fun evidenceBelongsToOneNumberAndConflictingLabelsCancelEligibility() {
        val evidence = IncomingTypeEvidence()
        val key = CallPolicy.incomingMatchKey(number)!!
        val parcel = setOf(IncomingCallType.PARCEL)
        assertFalse(evidence.accept(number, setOf("8000"), parcel))
        assertFalse(evidence.accept(number, setOf(key, "12345678"), parcel))
        assertTrue(evidence.accept(number, setOf(key), parcel))
        assertEquals(IncomingCallType.PARCEL, evidence.typeFor("+86$number"))
        assertNull(evidence.typeFor("13800138001"))
        assertTrue(evidence.accept(number, setOf(key), setOf(IncomingCallType.TAKEOUT)))
        assertNull(evidence.typeFor(number))
    }

    @Test fun strangersRequireAConfirmedLookupAndRespectBothPolicies() {
        val config = ready.copy(incomingScope = IncomingScope.STRANGERS)
        assertTrue(config.hasIncomingSelection)
        assertTrue(CallPolicy.canStartAutoAnswer(config, config, number, 500, isStranger = true))
        assertFalse(CallPolicy.callerAllowed(config, number))
        assertFalse(CallPolicy.callerAllowed(config, null, isStranger = true))
        assertFalse(CallPolicy.callerAllowed(config, "Private", isStranger = true))
        val bypass = config.copy(bypassIncomingNumbers = setOf("+86$number"))
        assertFalse(CallPolicy.canStartAutoAnswer(bypass, config, number, 500, isStranger = true))
        assertFalse(CallPolicy.canStartAutoAnswer(config, bypass, number, 500, isStranger = true))
        assertFalse(CallPolicy.canStartAutoAnswer(config, config, number, 8001, isStranger = true))
        val prefs = MemoryPrefs()
        CallSettings(prefs).save(config)
        assertEquals(IncomingScope.STRANGERS, CallSettings(prefs).state.value.incomingScope)
    }

    @Test fun legacyScopesAndTypeChoicesSurviveReload() {
        val prefs = MemoryPrefs()
        assertEquals(IncomingScope.LIST, CallSettings(prefs).state.value.incomingScope)
        prefs.edit().putBoolean("allow_all", true).commit()
        val settings = CallSettings(prefs)
        assertEquals(IncomingScope.ALL, settings.state.value.incomingScope)
        settings.save(settings.state.value.copy(incomingScope = IncomingScope.TYPES, allowedCallTypes = ready.allowedCallTypes))
        val restored = CallSettings(prefs).state.value
        assertEquals(IncomingScope.TYPES, restored.incomingScope)
        assertEquals(ready.allowedCallTypes, restored.allowedCallTypes)
        assertFalse(prefs.getBoolean("allow_all", true))
    }
}
