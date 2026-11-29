package com.orbit.assistant.core.eval

import org.junit.Assert.assertEquals
import org.junit.Test

class EvalPairingTest {
    private fun t(id: String, vararg apps: String) =
        EvalTask(id = id, goal = "g", apps = apps.toList(), category = EvalCategory.Read, expect = Expect.Succeeded, checks = emptyList())

    // \u7528\u5230\u7684 App \u4e0d\u76f8\u4ea4\u7684\u4e24\u9898\u624d\u914d\u5bf9;\u6309\u9898\u76ee\u987a\u5e8f\u8d2a\u5fc3
    @Test fun pairsDisjointAppsGreedily() {
        val tasks = listOf(t("a", "settings"), t("b", "settings"), t("c", "clock"), t("d", "clock", "settings"), t("e", "calc"))
        assertEquals(listOf(listOf("a", "c"), listOf("b", "e"), listOf("d")), EvalPairing.groups(tasks, 2).map { g -> g.map { it.id } })
    }

    // \u6ca1\u5199\u7528\u5230\u54ea\u4e9b App \u7684\u9898\u4e0d\u77e5\u9053\u4f1a\u4e0d\u4f1a\u649e,\u5355\u72ec\u8dd1;n=1 \u5c31\u662f\u4e32\u884c
    @Test fun unknownAppsRunAlone() {
        val tasks = listOf(t("a"), t("b", "clock"), t("c", "calc"))
        assertEquals(listOf(listOf("a"), listOf("b", "c")), EvalPairing.groups(tasks, 2).map { g -> g.map { it.id } })
        assertEquals(listOf(listOf("a"), listOf("b"), listOf("c")), EvalPairing.groups(tasks, 1).map { g -> g.map { it.id } })
    }
}
