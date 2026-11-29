package com.orbit.assistant.core.trigger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConditionOutcomeTest {
    @Test fun parsesCheckedResultAndRejectsUnclearReply() {
        assertEquals(ConditionOutcome.Checked(true, "\u627e\u5230\u65b0\u6d88\u606f"),
            ConditionOutcome.parse("""{"met":true,"evidence":"\u627e\u5230\u65b0\u6d88\u606f"}"""))
        assertEquals(ConditionOutcome.Checked(false, null),
            ConditionOutcome.parse("```json\n{\"met\":false}\n```"))
        assertTrue(ConditionOutcome.parse("\u6682\u65f6\u6ca1\u6709") is ConditionOutcome.Error)
        assertTrue(ConditionOutcome.parse("""{"met":"false"}""") is ConditionOutcome.Error)
    }

    @Test fun readsObservedValueForNextComparison() {
        assertEquals(ConditionOutcome.Checked(false, "\u822a\u73ed\u9875\u6700\u4f4e\u4ef7", "\u6700\u4f4e ¥620"),
            ConditionOutcome.parse("""{"met":false,"value":"  \u6700\u4f4e ¥620 ","evidence":"\u822a\u73ed\u9875\u6700\u4f4e\u4ef7"}"""))
        assertEquals("620", (ConditionOutcome.parse("""{"met":true,"value":620}""") as ConditionOutcome.Checked).value)
        assertEquals(null, (ConditionOutcome.parse("""{"met":true,"value":null}""") as ConditionOutcome.Checked).value)
        assertEquals(null, (ConditionOutcome.parse("""{"met":true,"value":"  "}""") as ConditionOutcome.Checked).value)
        val long = ConditionOutcome.parse("""{"met":true,"value":"${"\u4ef7".repeat(200)}"}""") as ConditionOutcome.Checked
        assertEquals(ConditionOutcome.VALUE_MAX, long.value!!.length)
    }

    // evidence \u662f JSON null \u65f6\u5f53\u4f5c\u6ca1\u6709,\u4e0d\u662f\u5b57\u7b26\u4e32 "null"
    @Test fun nullEvidenceIsAbsent() {
        assertEquals(ConditionOutcome.Checked(true, null), ConditionOutcome.parse("""{"met":true,"evidence":null}"""))
    }

    // \u89c2\u6d4b\u503c\u8fdb\u8ba1\u5212\u9875\u548c\u4e0b\u4e00\u6b21\u7684\u63d0\u793a:\u6362\u884c\u3001\u5236\u8868\u5408\u6210\u4e00\u4e2a\u7a7a\u683c,\u53bb\u6389\u65b9\u5411\u63a7\u5236\u7b49\u683c\u5f0f\u5b57\u7b26
    @Test fun observedValueIsFlattenedAndStripped() {
        assertEquals("\u6700\u4f4e ¥620 (\u542b\u7a0e)", (ConditionOutcome.parse("{\"met\":true,\"value\":\"\u6700\u4f4e\\n¥620\\t(\u542b\u7a0e)\"}") as ConditionOutcome.Checked).value)
        assertEquals("620", (ConditionOutcome.parse("{\"met\":true,\"value\":\"\\u202E620\\u200B\"}") as ConditionOutcome.Checked).value)
        assertEquals("\u6700\u4f4e ¥620 \u542b\u7a0e", (ConditionOutcome.parse("{\"met\":true,\"value\":\"\u6700\u4f4e\\u3000¥620\\u2028\u542b\u7a0e\\u00A0\"}") as ConditionOutcome.Checked).value)
        assertEquals(null, (ConditionOutcome.parse("""{"met":true,"value":{"a":1}}""") as ConditionOutcome.Checked).value)
        assertEquals(null, (ConditionOutcome.parse("""{"met":true,"value":[1]}""") as ConditionOutcome.Checked).value)
    }

    // \u6309\u5b57\u7b26\u622a\u65ad:emoji \u4e0d\u4f1a\u88ab\u5207\u6210\u534a\u4e2a
    @Test fun observedValueIsCutByCharactersNotCodeUnits() {
        val v = (ConditionOutcome.parse("{\"met\":true,\"value\":\"${"😀".repeat(100)}\"}") as ConditionOutcome.Checked).value!!
        assertEquals(ConditionOutcome.VALUE_MAX, v.codePointCount(0, v.length))
        assertFalse(Character.isHighSurrogate(v.last()))
    }
}
