package com.orbit.assistant.core.agent

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Q3+Q4 \u539f\u578b\u9a8c\u8bc1\uff1a\u5c31\u5730\u5faa\u73af\u4e0e\u5931\u8d25\u8bed\u4e49\u3002
 */
class EachRunnerTest {

    private fun el(ref: String, role: String, name: String): JsonObject = buildJsonObject {
        put("ref", JsonPrimitive(ref))
        put("role", JsonPrimitive(role))
        put("name", JsonPrimitive(name))
    }

    /** Q3\uff1a\u5c31\u5730\u5faa\u73af\uff08\u505a\u4e00\u6761\u5c31\u5730\u79fb\u9664\u4e00\u6761\uff0c\u5217\u8868\u4e0a\u79fb\uff09\u4e0e\u300c\u6253\u5f00→\u8fd4\u56de\u300d\u5bf9\u6267\u884c\u5668\u65e0\u5dee\u522b\uff0ccontentKey \u7167\u5e38\u53bb\u91cd\u3002 */
    @Test
    fun inPlaceRemovalDedupsWhenItemsShiftUp() = runBlocking {
        val list = mutableListOf("A", "B", "C")
        val runner = EachRunner("ViewGroup", null, EachRunner.OnError.Stop)
        val processed = mutableListOf<String>()

        val summary = runner.run(
            read = { list.mapIndexed { i, n -> el("@e$i", "ViewGroup", n) } },
            scroll = { /* \u5c31\u5730\u5faa\u73af\u6ca1\u6709\u6eda\u52a8 */ },
            doItem = { item -> processed += item.name; list.remove(item.name); true },
        )

        assertEquals(listOf("A", "B", "C"), processed)  // \u6bcf\u6761\u6070\u597d\u4e00\u6b21\uff0c\u5c3d\u7ba1\u5217\u8868\u9010\u6761\u4e0a\u79fb
        assertEquals(3, summary.done)
        assertEquals(0, summary.failed)
        assertNull(summary.stoppedAt)
    }

    /** Q4 Stop\uff08\u5b89\u5168\u9ed8\u8ba4\uff09\uff1a\u7b2c\u4e00\u6761\u5931\u8d25\u5c31\u505c\uff0c\u5931\u8d25\u90a3\u6761\u4e0d\u8bb0 done\uff08\u7559\u7ed9\u4e0a\u5c42\u51b3\u5b9a\u91cd\u8bd5\uff09\uff0c\u540e\u9762\u7684\u4e0d\u518d\u505a\u3002 */
    @Test
    fun stopHaltsAtFirstFailure() = runBlocking {
        val items = listOf("A", "B", "C", "D", "E")
        val runner = EachRunner("ViewGroup", null, EachRunner.OnError.Stop)
        val summary = runner.run(
            read = { items.mapIndexed { i, n -> el("@e$i", "ViewGroup", n) } },
            scroll = { },
            doItem = { it.name != "B" },   // B \u5931\u8d25
        )
        assertEquals(1, summary.done)                    // \u53ea\u6709 A
        assertEquals(1, summary.failed)                  // B
        assertEquals("ViewGroup|B", summary.stoppedAt)   // \u505c\u5728 B
        assertEquals(listOf("ViewGroup|A", "ViewGroup|B"), summary.perItem.map { it.contentKey })
    }

    /** Q4 Skip\uff1a\u5931\u8d25\u4e5f\u8bb0 done\u3001\u7ee7\u7eed\u505a\u540e\u9762\u7684\uff0c\u6295\u9012\u7c7b\u300c\u4e00\u6761\u5931\u8d25\u4e0d\u6321\u4e00\u5c4f\u300d\u7528\u8fd9\u4e2a\u3002 */
    @Test
    fun skipContinuesPastFailure() = runBlocking {
        val items = listOf("A", "B", "C", "D", "E")
        val runner = EachRunner("ViewGroup", null, EachRunner.OnError.Skip)
        val summary = runner.run(
            read = { items.mapIndexed { i, n -> el("@e$i", "ViewGroup", n) } },
            scroll = { },
            doItem = { it.name != "B" },
        )
        assertEquals(4, summary.done)                    // A,C,D,E
        assertEquals(1, summary.failed)                  // B
        assertNull(summary.stoppedAt)                    // \u8dd1\u5b8c\uff0c\u6ca1\u505c
        assertEquals(5, summary.perItem.size)
        assertEquals(
            listOf(true, false, true, true, true),
            summary.perItem.map { it.ok },
        )
    }
}
