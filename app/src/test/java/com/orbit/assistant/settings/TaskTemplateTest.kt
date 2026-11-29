package com.orbit.assistant.settings

import org.junit.Assert.*
import org.junit.Test

class TaskTemplateTest {
    @Test fun repeatedNamesShareOneValueInFirstAppearanceOrder() {
        val prompt = "\u67e5\u770b{{ \u8054\u7cfb\u4eba }}\u5728{{\u65f6\u95f4\u8303\u56f4}}\u7684\u6d88\u606f\uff0c\u7ed9{{\u8054\u7cfb\u4eba}}\u5199\u56de\u590d\u3002"
        assertEquals(listOf("\u8054\u7cfb\u4eba", "\u65f6\u95f4\u8303\u56f4"), TaskTemplate.fields(prompt))
        assertEquals("\u67e5\u770b\u5c0f\u738b\u5728\u4eca\u5929\u7684\u6d88\u606f\uff0c\u7ed9\u5c0f\u738b\u5199\u56de\u590d\u3002", TaskTemplate.render(prompt,
            mapOf("\u8054\u7cfb\u4eba" to " \u5c0f\u738b ", "\u65f6\u95f4\u8303\u56f4" to "\u4eca\u5929")))
    }

    @Test fun missingOrBlankValuesCannotProduceADraft() {
        assertNull(TaskTemplate.render("{{\u5bf9\u8c61}}\uff1a{{\u5185\u5bb9}}", mapOf("\u5bf9\u8c61" to "\u540c\u5b66")))
        assertNull(TaskTemplate.render("{{\u5bf9\u8c61}}\uff1a{{\u5185\u5bb9}}", mapOf("\u5bf9\u8c61" to "\u540c\u5b66", "\u5185\u5bb9" to " \n ")))
    }

    @Test fun valuesAreLiteralAndNeverRecursivelyExpanded() {
        val value = "\u7b2c\u4e00\u884c\n{{\u53e6\u4e00\u4e2a\u5b57\u6bb5}} \\$1 \\\u8def\u5f84"
        assertEquals(value + " / \u5b8c\u6210", TaskTemplate.render("{{\u5185\u5bb9}} / {{\u53e6\u4e00\u4e2a\u5b57\u6bb5}}",
            mapOf("\u5185\u5bb9" to value, "\u53e6\u4e00\u4e2a\u5b57\u6bb5" to "\u5b8c\u6210")))
    }

    @Test fun ordinaryTextAndInvalidMarkersRemainLiteral() {
        val text = "JSON: {\"a\":1}; {{}}; {{  }}; {{\u672a\u95ed\u5408; {{\u8de8\n\u884c}}"
        assertTrue(TaskTemplate.fields(text).isEmpty())
        assertEquals(text, TaskTemplate.render(text, emptyMap()))
    }

    @Test fun limitsBoundTheFormAndRequireValidNames() {
        val prompt = (1..TaskTemplate.MAX_FIELDS + 1).joinToString { "{{\u5b57\u6bb5$it}}" }
        assertNull(TaskTemplate.render(prompt, (1..13).associate { "\u5b57\u6bb5$it" to "\u503c" }))
        assertTrue(TaskTemplate.validName("\u8054\u7cfb\u4eba"))
        assertFalse(TaskTemplate.validName(" "))
        assertFalse(TaskTemplate.validName("\u540d\u5b57\n\u5185\u5bb9"))
        assertFalse(TaskTemplate.validName("{\u540d\u5b57}"))
        assertFalse(TaskTemplate.validName("\u540d".repeat(41)))
    }
}
