package com.orbit.assistant.core.agent

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Q1 \u539f\u578b\u9a8c\u8bc1\uff1a\u7a33\u5b9a\u952e\uff08contentKey = role|name\uff09\u80fd\u5426\u8de8\u5feb\u7167\u300c\u8ba4\u540c\u4e00\u6761\u3001\u8df3\u8fc7\u5df2\u505a\u300d\u3002
 *
 * \u5143\u7d20\u7ed3\u6784\u7167\u771f\u5b9e\u8bfb\u5c4f\u7ed3\u679c\uff08ref/role/name/center/bounds\uff09\uff0c\u8fd9\u91cc\u53ea\u8bfb ref/role/name——center/bounds
 * \u5c5e\u4e8e\u771f\u6b63\u70b9\u6309\u65f6\u7684\u5b9a\u4f4d\uff0c\u4e0d\u53c2\u4e0e\u53bb\u91cd\u952e\u3002\u5feb\u7167\u95f4\u7684\u300c\u91cd\u6392 ref\u300d\u7167\u771f\u5b9e\u884c\u4e3a\u6a21\u62df\uff08ref \u6bcf\u6b21\u8bfb\u5c4f\u90fd\u91cd\u65b0\u5206\u914d\uff09\u3002
 */
class EachCursorTest {

    private val cursor = EachCursor()

    private fun el(ref: String, role: String, name: String): JsonObject = buildJsonObject {
        put("ref", JsonPrimitive(ref))
        put("role", JsonPrimitive(role))
        put("name", JsonPrimitive(name))
    }

    /** \u540c\u4e00\u4e2a\u5217\u8868\u8bfb\u4e86\u4e24\u6b21\uff1aref \u5168\u90e8\u91cd\u6392\uff0c\u4f46 contentKey \u8de8\u5feb\u7167\u4e00\u81f4\u3002 */
    @Test
    fun refsChangeAcrossSnapshotsButContentKeysStayStable() {
        val first = cursor.match(
            listOf(el("@e1", "ViewGroup", "Java\u5de5\u7a0b\u5e08"), el("@e2", "ViewGroup", "\u4ea7\u54c1\u7ecf\u7406"), el("@e3", "ViewGroup", "\u8fd0\u8425")),
            role = "ViewGroup", text = null,
        )
        val second = cursor.match(
            listOf(el("@e9", "ViewGroup", "Java\u5de5\u7a0b\u5e08"), el("@e4", "ViewGroup", "\u4ea7\u54c1\u7ecf\u7406"), el("@e7", "ViewGroup", "\u8fd0\u8425")),
            role = "ViewGroup", text = null,
        )
        // ref \u53d8\u4e86\uff08\u8fd9\u6b63\u662f\u4e0d\u80fd\u7528 ref \u5f53\u952e\u7684\u539f\u56e0\uff09
        assertEquals(listOf("@e1", "@e2", "@e3"), first.map { it.ref })
        assertEquals(listOf("@e9", "@e4", "@e7"), second.map { it.ref })
        // \u4f46\u7a33\u5b9a\u952e\u8de8\u5feb\u7167\u4e00\u81f4
        assertEquals(first.map { it.contentKey }, second.map { it.contentKey })
        assertEquals(listOf("ViewGroup|Java\u5de5\u7a0b\u5e08", "ViewGroup|\u4ea7\u54c1\u7ecf\u7406", "ViewGroup|\u8fd0\u8425"), first.map { it.contentKey })
    }

    /** \u540c\u540d\u6761\u76ee\u5728\u540c\u4e00\u5feb\u7167\u91cc\u7528 ordinal \u533a\u5206\uff0c\u4e0d\u91cd\u4e0d\u6f0f\u3002 */
    @Test
    fun identicalNamesGetOrdinalWithinSnapshot() {
        val items = cursor.match(
            listOf(el("@e1", "ViewGroup", "\u8fd0\u8425"), el("@e2", "ViewGroup", "\u8fd0\u8425"), el("@e3", "ViewGroup", "\u4ea7\u54c1\u7ecf\u7406")),
            role = "ViewGroup", text = null,
        )
        // contentKey \u76f8\u540c\uff08\u8bf4\u660e\u5185\u5bb9\u4e0d\u53ef\u533a\u5206\uff09\uff0cordinal \u662f\u540c\u4e00\u5c4f\u5185\u533a\u5206\u5b83\u4eec\u7684\u552f\u4e00\u529e\u6cd5
        assertEquals(listOf("ViewGroup|\u8fd0\u8425", "ViewGroup|\u8fd0\u8425", "ViewGroup|\u4ea7\u54c1\u7ecf\u7406"), items.map { it.contentKey })
        assertEquals(listOf(0, 1, 0), items.map { it.ordinal })
    }

    /** \u6309\u6587\u5b57\u7b5b\u9009\u6761\u76ee\uff1a\u53ea\u5339\u914d\u540d\u5b57\u91cc\u5e26\u5173\u952e\u5b57\u7684\uff0c\u5176\u4f59\u5ffd\u7565\u3002 */
    @Test
    fun matchFiltersByText() {
        val items = cursor.match(
            listOf(el("@e1", "Button", "\u6253\u62db\u547c"), el("@e2", "ViewGroup", "Java\u5de5\u7a0b\u5e08 · \u6253\u62db\u547c"), el("@e3", "Button", "\u6253\u62db\u547c")),
            role = "Button", text = "\u6253\u62db\u547c",
        )
        assertEquals(listOf("@e1", "@e3"), items.map { it.ref })
        assertEquals(listOf(0, 1), items.map { it.ordinal })
    }

    /** \u70b9\u6309\u8981\u843d\u5728\u53ef\u70b9\u7956\u5148\u4e0a\uff1aactionRef \u4f18\u5148\u4e8e\u81ea\u8eab ref\uff08\u547d\u4e2d\u975e\u53ef\u70b9\u7684\u6587\u5b57\u8282\u70b9\u65f6\uff0cref \u662f\u4e0d\u53ef\u70b9\u7684\u90a3\u4e2a\uff09\u3002 */
    @Test
    fun actionRefPreferredOverOwnRef() {
        val items = cursor.match(
            listOf(buildJsonObject {
                put("ref", JsonPrimitive("@t1"))
                put("actionRef", JsonPrimitive("@e1"))
                put("role", JsonPrimitive("TextView"))
                put("name", JsonPrimitive("\u6253\u62db\u547c"))
            }),
            role = null, text = null,
        )
        assertEquals(listOf("@e1"), items.map { it.ref })
    }
}
