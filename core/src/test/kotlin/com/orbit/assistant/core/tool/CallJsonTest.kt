package com.orbit.assistant.core.tool

import com.orbit.assistant.core.screen.observation.Place
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** \u8c03\u7528\u53c2\u6570\u4e0e\u300c\u5728\u54ea\u300d\u7684\u7eaf\u903b\u8f91:\u574f\u53c2\u6570\u6309\u7a7a\u5bf9\u8c61\u5904\u7406,\u7ad9\u70b9\u53ea\u4ece\u6210\u529f\u7684\u7f51\u9875\u8bfb\u53d6\u7ed3\u679c\u91cc\u63a8\u3002 */
class CallJsonTest {
    @Test fun parseArgsReturnsAnObjectOrAnEmptyOne() {
        assertEquals(1, (parseArgs("""{"a":1}""")["a"] as JsonPrimitive).content.toInt())
        assertEquals(emptyMap<String, kotlinx.serialization.json.JsonElement>(), parseArgs(""))
        assertEquals(emptyMap<String, kotlinx.serialization.json.JsonElement>(), parseArgs("   "))
        assertEquals(emptyMap<String, kotlinx.serialization.json.JsonElement>(), parseArgs("{broken"))
        assertEquals(emptyMap<String, kotlinx.serialization.json.JsonElement>(), parseArgs("[1,2]"))
        assertEquals(emptyMap<String, kotlinx.serialization.json.JsonElement>(), parseArgs("\"text\""))
        assertEquals(emptyMap<String, kotlinx.serialization.json.JsonElement>(), parseArgs("null"))
    }

    @Test fun placeOfPrefersTheOuterFieldsAndFallsBackToScreen() {
        val screen = buildJsonObject { put("currentApp", "com.screen.app"); put("currentSite", "screen.example") }
        assertEquals(Place.app("com.outer.app"), placeOf(buildJsonObject {
            put("currentApp", "com.outer.app"); put("screen", screen)
        }))
        assertEquals(Place.app("com.screen.app"), placeOf(buildJsonObject { put("screen", screen) }))
        // App \u5148\u4e8e Site,\u5373\u4f7f\u7ad9\u70b9\u5199\u5728\u5916\u5c42\u3001App \u53ea\u5199\u5728 screen \u91cc
        assertEquals(Place.app("com.screen.app"), placeOf(buildJsonObject {
            put("currentSite", "outer.example"); put("screen", screen)
        }))
        assertEquals(Place.site("screen.example"), placeOf(buildJsonObject {
            put("screen", buildJsonObject { put("currentSite", "screen.example") })
        }))
        assertNull(placeOf(JsonObject(emptyMap())))
    }

    @Test fun placeAfterUsesTheUrlOnlyForSuccessfulSiteVerbs() {
        val ok = buildJsonObject { put("ok", true); put("url", "https://WWW.Example.COM/a?b=1") }
        assertEquals(Place.site("example.com"), placeAfter(Verb.Observe, ok))
        assertEquals(Place.site("example.com"), placeAfter(Verb.Navigate, ok))
        assertEquals(Place.site("example.com"), placeAfter(Verb.ReadPage, ok))
        assertNull(placeAfter(Verb.Wait, ok))
        assertNull(placeAfter(Verb.Observe, buildJsonObject { put("ok", false); put("url", "https://example.com") }))
        assertNull(placeAfter(Verb.Observe, buildJsonObject { put("url", "https://example.com") }))
        assertNull(placeAfter(Verb.Observe, ok - "url"))
    }

    @Test fun placeAfterKeepsAnExplicitPlace() {
        val both = buildJsonObject {
            put("currentApp", "com.tencent.mm")
            put("ok", true)
            put("url", "https://example.com")
        }
        assertEquals(Place.app("com.tencent.mm"), placeAfter(Verb.Observe, both))
    }

    private operator fun JsonObject.minus(key: String) = JsonObject(filterKeys { it != key })
}
