package com.orbit.assistant.core.screen.uistate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RefStabilizerTest {
    private var port = 0

    /** \u7aef\u53e3\u6bcf\u6b21\u8bfb\u5c4f\u90fd\u4ece @e1 \u91cd\u65b0\u7f16\u53f7\u3001snapshotId \u968f\u673a,\u548c\u771f\u7aef\u53e3\u4e00\u6837\u3002 */
    private fun shot(vararg els: Triple<String, Int, Int>, pkg: String = "com.x", width: Int = 1000, height: Int = 2000, list: Boolean = false,
                     rid: (String) -> String? = { null }): ScreenSnapshot {
        port++
        val items = els.mapIndexed { i, (name, x, y) ->
            UiElement("@e${i + 1}", "button", name, x, y, listOf(0, 0, 10, 10), rid(name), true, false, false)
        }
        // list:\u9876\u90e8\u4ee5\u4e0b\u662f\u4e00\u4e2a\u53ef\u6eda\u52a8\u5217\u8868,\u9876\u90e8(y < 100 \u50cf\u7d20)\u7684\u5143\u7d20\u4e0d\u5728\u5217\u8868\u91cc
        val pane = UiElement("@e${items.size + 1}", "list", "", width / 2, height / 2, listOf(0, 100, 999, 999), null, false, false, true)
        return ScreenSnapshot("port$port", pkg, if (list) items + pane else items, width, height)
    }

    private fun el(name: String, x: Int = 500, y: Int = 500) = Triple(name, x, y)
    private fun ModelSnapshot.ref(name: String) = elements.single { it.name == name }.ref
    private fun ModelSnapshot.refs(name: String) = elements.filter { it.name == name }.map { it.ref }

    @Test fun snapshotIdsCarryThePrefix() {
        val st = RefStabilizer("w")
        val a = st.next(shot(el("\u641c\u7d22", 500, 100)))
        assertEquals("w1", a.snapshotId)
        assertTrue(st.resolve(a.ref("\u641c\u7d22"), "w1") is Resolved.Current)
        // \u522b\u7684\u524d\u7f00\u7684\u540c\u53f7\u7f16\u53f7\u4e0d\u662f\u8fd9\u5757\u5c4f\u7684
        assertEquals(Resolved.Stale(StaleCause.SnapshotUnknown), st.resolve(a.ref("\u641c\u7d22"), "p1"))
    }

    @Test fun unchangedElementKeepsRef() {
        val st = RefStabilizer()
        val a = st.next(shot(el("\u641c\u7d22", 500, 100), el("\u8fd4\u56de", 50, 100)))
        val b = st.next(shot(el("\u8fd4\u56de", 50, 100), el("\u65b0\u7684", 300, 300), el("\u641c\u7d22", 500, 100)))
        assertEquals("s1", a.snapshotId); assertEquals("s2", b.snapshotId)
        assertEquals(a.ref("\u641c\u7d22"), b.ref("\u641c\u7d22"))
        assertEquals(a.ref("\u8fd4\u56de"), b.ref("\u8fd4\u56de"))
        // \u6a21\u578b\u7f16\u53f7\u6620\u5c04\u5230\u8fd9\u4e00\u5c4f\u7684\u7aef\u53e3\u7f16\u53f7
        assertEquals("@e3", b.toPort[b.ref("\u641c\u7d22")])
        assertEquals("@e1", b.toPort[b.ref("\u8fd4\u56de")])
        assertEquals("@e3", b.ref("\u65b0\u7684"))
    }

    @Test fun movedWithin15PercentKeepsRef() {
        val st = RefStabilizer()
        val a = st.next(shot(el("\u786e\u5b9a", 500, 500)))
        val b = st.next(shot(el("\u786e\u5b9a", 500, 640))) // 140 ≤ \u5c4f\u5bbd 1000 \u7684 15%
        assertEquals(a.ref("\u786e\u5b9a"), b.ref("\u786e\u5b9a"))
    }

    @Test fun movedFartherGetsNewRef() {
        val st = RefStabilizer()
        val a = st.next(shot(el("\u786e\u5b9a", 500, 500)))
        val b = st.next(shot(el("\u786e\u5b9a", 500, 700)))
        assertNotEquals(a.ref("\u786e\u5b9a"), b.ref("\u786e\u5b9a"))
    }

    @Test fun keyIncludesResourceId() {
        val st = RefStabilizer()
        val a = st.next(shot(el("\u786e\u5b9a"), rid = { "a:id/ok" }))
        val b = st.next(shot(el("\u786e\u5b9a"), rid = { "a:id/other" }))
        assertNotEquals(a.ref("\u786e\u5b9a"), b.ref("\u786e\u5b9a"))
    }

    @Test fun duplicateKeysNeverKeepRefs() {
        val st = RefStabilizer()
        val a = st.next(shot(el("\u5173\u6ce8", 800, 300), el("\u5173\u6ce8", 800, 600), el("\u6807\u9898", 500, 50)))
        // \u6eda\u52a8\u4e00\u884c\u4e4b\u540e\u540c\u4e00\u4f4d\u7f6e\u5df2\u7ecf\u662f\u53e6\u4e00\u884c\u7684\u300c\u5173\u6ce8\u300d
        val b = st.next(shot(el("\u5173\u6ce8", 800, 300), el("\u5173\u6ce8", 800, 600), el("\u6807\u9898", 500, 50)))
        val old = a.refs("\u5173\u6ce8").toSet()
        assertTrue(b.refs("\u5173\u6ce8").none { it in old })
        assertEquals(2, b.refs("\u5173\u6ce8").toSet().size)
        assertEquals(a.ref("\u6807\u9898"), b.ref("\u6807\u9898"))
        // \u4e00\u8fb9\u552f\u4e00\u3001\u53e6\u4e00\u8fb9\u91cd\u590d,\u4e5f\u4e0d\u6cbf\u7528
        val c = st.next(shot(el("\u5173\u6ce8", 800, 300)))
        assertTrue(c.ref("\u5173\u6ce8") !in b.refs("\u5173\u6ce8"))
        val d = st.next(shot(el("\u5173\u6ce8", 800, 300), el("\u5173\u6ce8", 800, 600)))
        assertTrue(d.refs("\u5173\u6ce8").none { it == c.ref("\u5173\u6ce8") })
    }

    @Test fun unnamedElementsWithoutResourceIdNeverKeepRefs() {
        val st = RefStabilizer()
        val a = st.next(shot(el("", 500, 500)))
        val b = st.next(shot(el("", 500, 500)))
        assertNotEquals(a.elements.single().ref, b.elements.single().ref)
    }

    @Test fun retiredRefNeverReused() {
        val st = RefStabilizer()
        val a = st.next(shot(el("\u4e00", 100, 100), el("\u4e8c", 200, 200), el("\u4e09", 300, 300)))
        assertEquals("@e3", a.ref("\u4e09"))
        val b = st.next(shot(el("\u4e00", 100, 100), el("\u4e8c", 200, 200)))
        val c = st.next(shot(el("\u4e00", 100, 100), el("\u4e8c", 200, 200), el("\u56db", 300, 300), el("\u4e09", 300, 300)))
        assertTrue(b.elements.none { it.ref == "@e3" })
        assertNotEquals("@e3", c.ref("\u56db"))
        assertNotEquals("@e3", c.ref("\u4e09")) // \u9000\u5f79\u540e\u91cd\u65b0\u51fa\u73b0\u4e5f\u662f\u65b0\u7f16\u53f7
        val all = c.elements.map { it.ref }
        assertEquals(all.size, all.toSet().size)
    }

    @Test fun currentSnapshotResolvesWithoutRelocation() {
        val st = RefStabilizer()
        val a = st.next(shot(el("\u4e00", 100, 100), el("\u4e8c", 200, 200)))
        val r = st.resolve(a.ref("\u4e8c"), "s1") as Resolved.Current
        assertEquals("@e2", r.portRef); assertEquals(a.port.snapshotId, r.portSnapshotId); assertFalse(r.relocated)
    }

    @Test fun olderSnapshotRefStillCurrentIsRelocated() {
        val st = RefStabilizer()
        val a = st.next(shot(el("\u4e00", 100, 100), el("\u4e8c", 200, 200)))
        val b = st.next(shot(el("\u4e00", 100, 100), el("\u4e8c", 200, 260), el("\u96f6", 50, 900)))
        val r = st.resolve(a.ref("\u4e8c"), "s1") as Resolved.Current
        assertEquals("@e2", r.portRef)
        assertEquals(b.port.snapshotId, r.portSnapshotId)
        assertTrue(r.relocated)
    }

    @Test fun retiredRefIsStale() {
        val st = RefStabilizer()
        val a = st.next(shot(el("\u4e00", 100, 100), el("\u4e8c", 200, 200)))
        st.next(shot(el("\u4e8c", 200, 200)))
        assertEquals(Resolved.Stale(StaleCause.RefRetired), st.resolve(a.ref("\u4e00"), "s1"))
        assertEquals(Resolved.Stale(StaleCause.RefRetired), st.resolve(a.ref("\u4e00"), "s2"))
    }

    @Test fun refNotInGivenSnapshotOrUnknownSnapshotIsStale() {
        val st = RefStabilizer()
        st.next(shot(el("\u4e00", 100, 100)))
        val b = st.next(shot(el("\u4e00", 100, 100), el("\u4e8c", 200, 200)))
        // @e2 \u662f\u7b2c\u4e8c\u5c4f\u624d\u6709\u7684:\u914d\u7b2c\u4e00\u5c4f\u7684 snapshotId \u4e0d\u6210\u7acb
        assertEquals(Resolved.Stale(StaleCause.RefNotInSnapshot), st.resolve(b.ref("\u4e8c"), "s1"))
        assertEquals(Resolved.Stale(StaleCause.SnapshotUnknown), st.resolve(b.ref("\u4e00"), "s9"))
        assertEquals(Resolved.Stale(StaleCause.SnapshotUnknown), st.resolve(b.ref("\u4e00"), "port2"))
        assertEquals(Resolved.Stale(StaleCause.RefRetired), st.resolve("@e99", "s2"))
    }

    @Test fun evictedSnapshotTakesPriorityOverRefState() {
        val st = RefStabilizer()
        val a = st.next(shot(el("\u4e00", 100, 100), el("\u4e8c", 200, 200), el("\u65e7", 300, 300)))
        val retired = a.ref("\u65e7")
        st.next(shot(el("\u4e00", 100, 100), el("\u4e8c", 200, 200)))
        repeat(18) { st.next(shot(el("\u4e00", 100, 100), el("\u4e8c", 200, 200))) }
        // s1 \u662f\u4ecd\u4fdd\u7559\u7684\u6700\u65e7\u4e00\u5c4f:\u8fd8\u80fd\u533a\u5206\u7f16\u53f7\u72b6\u6001,\u6b63\u5e38\u65e7\u7f16\u53f7\u4e5f\u4ecd\u80fd\u7ffb\u8bd1\u3002
        assertTrue(st.resolve(a.ref("\u4e8c"), "s1") is Resolved.Current)
        assertEquals(Resolved.Stale(StaleCause.RefRetired), st.resolve(retired, "s1"))
        assertEquals(Resolved.Stale(StaleCause.RefRetired), st.resolve("@e99", "s1"))
        st.next(shot(el("\u4e00", 100, 100), el("\u4e8c", 200, 200)))
        // s1 \u88ab\u88c1\u6389\u540e\u65e0\u6cd5\u77e5\u9053\u5f53\u65f6\u6709\u54ea\u4e9b\u7f16\u53f7:snapshot_unknown \u4f18\u5148\u4e8e\u672a\u77e5/\u9000\u5f79\u7f16\u53f7\u3002
        assertEquals(Resolved.Stale(StaleCause.SnapshotUnknown), st.resolve(retired, "s1"))
        assertEquals(Resolved.Stale(StaleCause.SnapshotUnknown), st.resolve("@e99", "s1"))
    }

    @Test fun singleSameNameNewRowGetsNewRef() {
        // \u5217\u8868\u91cc\u53ea\u6709\u4e00\u4e2a\u300c\u5173\u6ce8\u300d;\u6eda\u52a8\u540e\u53e6\u4e00\u884c\u7684\u300c\u5173\u6ce8\u300d\u632a\u5230\u9644\u8fd1:\u524d\u9762\u7684\u7528\u6237\u540d\u6362\u4e86,\u4e0d\u662f\u540c\u4e00\u4e2a
        val st = RefStabilizer()
        val a = st.next(shot(el("\u5f20\u4e09", 300, 500), el("\u5173\u6ce8", 800, 500)))
        val b = st.next(shot(el("\u674e\u56db", 300, 520), el("\u5173\u6ce8", 800, 520)))
        assertNotEquals(a.ref("\u5173\u6ce8"), b.ref("\u5173\u6ce8"))
    }

    @Test fun listItemKeptOnlyInPlaceOnUnscrolledPage() {
        val st = RefStabilizer()
        val a = st.next(shot(el("\u6807\u9898", 500, 50), el("\u641c\u7d22", 900, 50), el("\u5173\u6ce8", 800, 500), list = true))
        val b = st.next(shot(el("\u6807\u9898", 500, 50), el("\u641c\u7d22", 900, 50), el("\u5173\u6ce8", 800, 500), list = true))
        assertEquals(a.ref("\u5173\u6ce8"), b.ref("\u5173\u6ce8"))
        // \u4e0a\u4e0b\u6587\u76f8\u540c\u3001\u632a\u4e86\u4e0d\u5230 15%,\u4f46\u5728\u5217\u8868\u91cc:\u53ef\u80fd\u5df2\u7ecf\u6eda\u5230\u53e6\u4e00\u884c,\u4e0d\u6cbf\u7528
        val c = st.next(shot(el("\u6807\u9898", 500, 50), el("\u641c\u7d22", 900, 50), el("\u5173\u6ce8", 800, 600), list = true))
        assertNotEquals(b.ref("\u5173\u6ce8"), c.ref("\u5173\u6ce8"))
        assertEquals(b.ref("\u6807\u9898"), c.ref("\u6807\u9898"))
    }

    @Test fun sameButtonNewDialogGetsNewRef() {
        val st = RefStabilizer()
        val a = st.next(shot(el("\u5220\u9664\u8fd9\u6761\u8bb0\u5f55?", 500, 900), el("\u786e\u5b9a", 500, 1100)))
        val b = st.next(shot(el("\u9000\u51fa\u767b\u5f55?", 500, 900), el("\u786e\u5b9a", 500, 1100)))
        assertNotEquals(a.ref("\u786e\u5b9a"), b.ref("\u786e\u5b9a"))
    }

    @Test fun chatSwitchSendGetsNewRef() {
        val st = RefStabilizer()
        val a = st.next(shot(el("\u5f20\u4e09", 500, 60), el("\u5728\u5417", 300, 800), el("\u53d1\u9001", 900, 1900)))
        val b = st.next(shot(el("\u674e\u56db", 500, 60), el("\u660e\u5929\u89c1", 300, 800), el("\u53d1\u9001", 900, 1900)))
        assertNotEquals(a.ref("\u53d1\u9001"), b.ref("\u53d1\u9001"))
    }

    @Test fun foregroundAppChangeGivesAllNewRefs() {
        val st = RefStabilizer()
        val a = st.next(shot(el("\u641c\u7d22", 500, 100), el("\u8fd4\u56de", 50, 100)))
        val b = st.next(shot(el("\u641c\u7d22", 500, 100), el("\u8fd4\u56de", 50, 100), pkg = "com.y"))
        assertTrue(b.elements.none { e -> a.elements.any { it.ref == e.ref } })
    }

    @Test fun shiftLimitUsesShortSide() {
        // \u6a2a\u5c4f:\u5bbd 2000\u3001\u9ad8 1000,\u4e0a\u9650\u662f 150 \u800c\u4e0d\u662f 300
        val st = RefStabilizer()
        val a = st.next(shot(el("\u786e\u5b9a", 500, 300), width = 2000, height = 1000))
        val b = st.next(shot(el("\u786e\u5b9a", 500, 500), width = 2000, height = 1000))
        assertNotEquals(a.ref("\u786e\u5b9a"), b.ref("\u786e\u5b9a"))
    }

    @Test fun cumulativeShiftFromOldSnapshotIsStale() {
        // \u6bcf\u5c4f\u632a 100(\u90fd\u5728 150 \u4ee5\u5185,\u7f16\u53f7\u6cbf\u7528),\u4f46\u4ece\u7b2c\u4e00\u5c4f\u7b97\u8d77\u5df2\u632a\u4e86 300
        val st = RefStabilizer()
        val a = st.next(shot(el("\u786e\u5b9a", 500, 500)))
        st.next(shot(el("\u786e\u5b9a", 500, 600)))
        st.next(shot(el("\u786e\u5b9a", 500, 700)))
        val d = st.next(shot(el("\u786e\u5b9a", 500, 800)))
        assertEquals(a.ref("\u786e\u5b9a"), d.ref("\u786e\u5b9a"))
        assertEquals(Resolved.Stale(StaleCause.ElementMoved), st.resolve(a.ref("\u786e\u5b9a"), "s1"))
        assertTrue(st.resolve(a.ref("\u786e\u5b9a"), "s3") is Resolved.Current)
    }
}
