package com.orbit.assistant.core.tool

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** \u5750\u6807\u5bb9\u5fcd [a,b] \u65f6,\u975e\u6709\u9650\u7684\u4e2d\u70b9\u5e94\u5f53\u62a5\u9519,\u4e0d\u80fd\u9759\u9ed8\u53d8\u6210 0\u3002 */
class ArgsCoordTest {
    private fun args(v: JsonElement) = Args(
        ToolDef("t", "d", mapOf("x" to JsonObject(emptyMap())), emptyList()),
        JsonObject(mapOf("x" to v)),
    )

    @Test fun nonFinitePairsAreRejectedInsteadOfSilentlyBecomingZero() {
        for (pair in listOf(
            JsonArray(listOf(JsonPrimitive("NaN"), JsonPrimitive(10))),
            JsonArray(listOf(JsonPrimitive(10), JsonPrimitive("NaN"))),
            JsonArray(listOf(JsonPrimitive("1e999"), JsonPrimitive("-1e999"))),
        )) assertThrows(ArgError::class.java) { args(pair).coord("x") }
    }

    @Test fun finitePairsStillUseTheirMidpoint() {
        assertEquals(500, args(JsonArray(listOf(JsonPrimitive(400), JsonPrimitive(600)))).coord("x"))
        assertEquals(250, args(JsonPrimitive(250)).coord("x"))
        assertThrows(ArgError::class.java) { args(JsonPrimitive("NaN")).coord("x") }
    }
}
