package com.orbit.assistant.settings.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u8bbe\u7f6e\u641c\u7d22\u7684\u5339\u914d\u3001\u6392\u5e8f\u4e0e\u9ad8\u4eae:\u53ea\u770b\u5df2\u7ecf\u6362\u6210\u5f53\u524d\u8bed\u8a00\u7684\u6807\u9898\u548c\u6240\u5728\u4f4d\u7f6e,\u4e0e\u754c\u9762\u65e0\u5173\u3002 */
class SettingsSearchTest {
    private fun item(id: String, title: String, path: String = "") =
        SettingsSearchItem(SettingsSearchEntry(id, SettingsDestination.Models, 0), title, path)

    private val sample = listOf(
        item("plans", "Scheduled tasks", "Capabilities"),
        item("during_work", "Task running", "Preferences"),
        item("sandbox", "Files & computing environment", "Advanced › Runtime"),
        item("files", "Files", "Capabilities"),
        item("checklists", "Saved checklists", "Data › Saved tasks"),
    )

    private fun ids(query: String, items: List<SettingsSearchItem> = sample) =
        SettingsSearch.search(items, query).map { it.item.entry.id }

    @Test
    fun blankOrUnknownQueryFindsNothing() {
        assertTrue(ids("").isEmpty())
        assertTrue(ids("   ").isEmpty())
        assertTrue(ids("nonexistent").isEmpty())
    }

    @Test
    fun everyWordMustMatchTitleOrPath() {
        assertEquals(listOf("sandbox"), ids("files runtime"))
        assertEquals(listOf("checklists"), ids("checklists data"))
        assertTrue(ids("files preferences").isEmpty())
    }

    @Test
    fun matchingIgnoresCase() {
        assertEquals(listOf("plans"), ids("SCHEDULED"))
    }

    /** \u6807\u9898\u5f00\u5934 > \u6807\u9898\u91cc\u67d0\u4e2a\u8bcd\u5f00\u5934 > \u6807\u9898\u4e2d\u95f4 > \u53ea\u5728\u6240\u5728\u4f4d\u7f6e\u91cc;\u540c\u5206\u65f6\u6807\u9898\u77ed\u7684\u5728\u524d,\u518d\u6309\u767b\u8bb0\u987a\u5e8f\u3002 */
    @Test
    fun titleMatchesRankAbovePathMatches() {
        assertEquals(listOf("files", "sandbox"), ids("files"))
        assertEquals(listOf("during_work", "plans", "checklists"), ids("task"))
        assertEquals(listOf("files", "plans"), ids("capab"))
    }

    @Test
    fun latinAccentsAreOptionalButOtherScriptsAreKept() {
        val vi = listOf(item("lang", "Ngôn ngữ và giao diện"), item("about", "Giới thiệu Orbit"))
        assertEquals(listOf("lang"), ids("ngon ngu", vi))
        assertEquals(listOf("lang"), ids("Ngôn", vi))
        assertEquals(listOf("d"), ids("duong", listOf(item("d", "Đường dẫn"))))
        assertEquals(listOf("dev"), ids("ileri", listOf(item("dev", "İleri düzey"))))
        // \u97e9\u6587\u4e0d\u62c6\u6210\u5b57\u6bcd:\u300c설\u300d\u4e0d\u8be5\u5339\u914d\u300c선\u300d
        assertEquals(listOf("a"), ids("설", listOf(item("a", "설정"), item("b", "선택"))))
    }

    @Test
    fun highlightsEveryMatchedWordInTitleAndPath() {
        val hit = SettingsSearch.search(sample, "comp run").single()
        assertEquals("sandbox", hit.item.entry.id)
        assertEquals(listOf(8..11), hit.titleMatches)
        assertEquals(listOf(11..13), hit.pathMatches)
    }

    @Test
    fun overlappingHighlightsAreMerged() {
        val hit = SettingsSearch.search(listOf(item("a", "Saved checklists")), "check checklists").single()
        assertEquals(listOf(6..15), hit.titleMatches)
        assertTrue(hit.pathMatches.isEmpty())
    }

    @Test
    fun foldingKeepsLengthSoRangesPointIntoTheOriginalText() {
        for (text in listOf("Ngôn ngữ và giao diện", "İleri düzey", "\u8a2d\u5b9aを\u691c\u7d22", "Поиск в настройках", "ابحث في الإعدادات", "설정")) {
            assertEquals(text.length, SettingsSearch.fold(text).length)
        }
    }
}
