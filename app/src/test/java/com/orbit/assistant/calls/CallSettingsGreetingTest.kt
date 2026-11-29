package com.orbit.assistant.calls

import com.orbit.assistant.settings.FeatureFlagsCapsuleTest.MemoryPrefs
import org.junit.Assert.assertEquals
import org.junit.Test

class CallSettingsGreetingTest {
    @Test fun customAndExplicitlyEmptyGreetingsSurviveReopeningSettings() {
        val prefs = MemoryPrefs()
        val settings = CallSettings(prefs)
        assertEquals(CallPolicy.DEFAULT_GREETING, settings.state.value.greeting)

        settings.save(settings.state.value.copy(greeting = "\u4f60\u597d", systemPrompt = "\u4f60\u597d"))
        assertEquals("\u4f60\u597d", prefs.getString("greeting", null))
        val reopened = CallSettings(prefs)
        assertEquals("\u4f60\u597d", reopened.state.value.greeting)
        assertEquals("\u4f60\u597d", reopened.state.value.systemPrompt)

        reopened.save(reopened.state.value.copy(greeting = ""))
        assertEquals("", prefs.getString("greeting", null))
        val cleared = CallSettings(prefs).state.value
        assertEquals("", cleared.greeting)
        assertEquals("\u4f60\u597d", cleared.systemPrompt)
    }
}
