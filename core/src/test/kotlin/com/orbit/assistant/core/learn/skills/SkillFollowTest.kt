package com.orbit.assistant.core.learn.skills

import com.orbit.assistant.core.assembly.knownTools
import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import com.orbit.assistant.core.learn.knowledge.SkillPlaces
import com.orbit.assistant.core.screen.observation.Place
import com.orbit.assistant.core.run.record.RunEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u7167\u7740\u505a\u4e86\u624d\u7b97\uff0c\u58f0\u660e\u4e86\u5730\u70b9\u65f6\u5fc5\u987b\u6709\u53d1\u751f\u5728\u8be5\u5730\u70b9\u7684\u6210\u529f\u52a8\u4f5c\u3002 */
class SkillFollowTest {
    private val tools = knownTools()
    private fun read(name: String, at: Long) = RunEvent.SkillUsed(at, name, "viewed")
    private fun act(at: Long, tool: String = "phone_tap", ok: Boolean = true) =
        RunEvent.ToolResult(at, 1, tool, if (ok) """{"ok":true}""" else """{"ok":false}""", ok, null)
    private fun saw(at: Long, place: Place) = RunEvent.Observed(at, 1, "\u754c\u9762", place = place)
    private fun followed(events: List<RunEvent>, places: Map<String, SkillPlaces> = emptyMap()) =
        SkillFollow.followed(events, events.filterIsInstance<RunEvent.SkillUsed>(), tools) { places[it] }

    @Test fun readThenActedCountsWhenNoAppsAreDeclared() {
        assertEquals(setOf("s"), followed(listOf(read("s", 10), act(20))))
    }

    @Test fun readingAfterTheWorkOrOnlyFailedActionsDoNotCount() {
        assertTrue(followed(listOf(act(5), read("s", 10))).isEmpty())
        assertTrue(followed(listOf(read("s", 10), act(20, ok = false))).isEmpty())
        // \u8bfb\u5c4f\u3001\u67e5\u6280\u80fd\u4e0d\u662f\u52a8\u624b
        assertTrue(followed(listOf(read("s", 10), act(20, tool = "phone_observe"), act(21, tool = "skill_read"))).isEmpty())
    }

    @Test fun actionMustMatchDeclaredAppAfterReading() {
        val wechat = mapOf("s" to SkillPlaces(packages = setOf("com.tencent.mm")))
        val inWechat = act(20).copy(resultJson = """{"ok":true,"actionApp":"com.tencent.mm"}""")
        assertEquals(setOf("s"), followed(listOf(read("s", 10), inWechat), wechat))
        assertTrue(followed(listOf(read("s", 10), act(20), saw(21, Place.app("com.tencent.mm"))), wechat).isEmpty())
        // \u8fdb\u5fae\u4fe1\u662f\u5728\u8bfb\u6280\u80fd\u4e4b\u524d,\u8bfb\u5b8c\u4ee5\u540e\u5728\u522b\u5904\u52a8\u624b
        assertTrue(followed(listOf(saw(5, Place.app("com.tencent.mm")), read("s", 10), act(20)), wechat).isEmpty())
    }

    @Test fun visitingSkillAppDoesNotAttributeAnActionInAnotherApp() {
        val wechat = mapOf("s" to SkillPlaces(packages = setOf("com.tencent.mm")))
        val unrelated = act(20).copy(resultJson = """{"ok":true,"screen":{"currentApp":"com.android.settings"}}""")
        assertTrue(followed(listOf(read("s", 10), saw(15, Place.app("com.tencent.mm")), unrelated), wechat).isEmpty())
    }

    @Test fun declaredSiteMatchesSubdomainsAndPages() {
        val bili = mapOf("s" to SkillPlaces(domains = setOf("bilibili.com")))
        val page = act(20, "web_navigate").copy(resultJson = """{"ok":true,"url":"https://m.bilibili.com/video/1"}""")
        assertEquals(setOf("s"), followed(listOf(read("s", 10), page), bili))
        val unrelated = page.copy(resultJson = """{"ok":true,"url":"https://notbilibili.com/video/1"}""")
        assertTrue(followed(listOf(read("s", 10), unrelated), bili).isEmpty())
    }

    @Test fun eachSkillIsJudgedOnItsOwn() {
        val places = mapOf("wx" to SkillPlaces(packages = setOf("com.tencent.mm")), "dy" to SkillPlaces(packages = setOf("com.ss.android.ugc.aweme")))
        val tap = act(20).copy(resultJson = """{"ok":true,"actionApp":"com.tencent.mm","screen":{"currentApp":"com.ss.android.ugc.aweme"}}""")
        val events = listOf(read("dy", 10), read("wx", 11), tap)
        assertEquals(setOf("wx"), followed(events, places))
    }

    // \u754c\u9762\u4e00\u4e2a\u5b57\u4e5f\u8bfb\u4e0d\u51fa\u6765\u65f6\u6ca1\u6709\u8bfb\u5c4f\u8bb0\u5f55:\u8c03\u7528\u7ed3\u679c\u91cc\u62a5\u7684 currentApp / currentSite \u7167\u6837\u7b97\u8fdb\u8fc7
    @Test fun currentAppInToolResultsCountsAsVisiting() {
        val wechat = mapOf("s" to SkillPlaces(packages = setOf("com.tencent.mm")))
        val result = RunEvent.ToolResult(20, 1, "phone_tap", """{"ok":true,"screen":{"currentApp":"com.tencent.mm","full":false}}""", true, null)
        assertEquals(setOf("s"), followed(listOf(read("s", 10), result), wechat))
        val bili = mapOf("s" to SkillPlaces(domains = setOf("bilibili.com")))
        val page = RunEvent.ToolResult(20, 1, "web_navigate", """{"ok":true,"currentSite":"m.bilibili.com"}""", true, null)
        assertEquals(setOf("s"), followed(listOf(read("s", 10), page), bili))
        // \u8bfb\u6280\u80fd\u4e4b\u524d\u7684\u7ed3\u679c\u4e0d\u7b97
        assertTrue(followed(listOf(result.copy(atMs = 5), read("s", 10), act(20)), wechat).isEmpty())
    }

    // \u6280\u80fd\u5934\u90e8\u5199\u7684\u53ef\u80fd\u662f\u77e5\u8bc6\u540d\u3001\u522b\u540d\u3001\u663e\u793a\u540d(\u624b\u5199\u7684),\u4e5f\u53ef\u80fd\u662f\u5305\u540d(\u81ea\u5b66\u7684):\u8ba4\u5f97\u51fa\u7684\u90fd\u6362\u6210\u5305\u540d\u3001\u57df\u540d
    @Test fun catalogResolvesKnowledgeNamesAliasesAndKeepsRawPackages() {
        val skills = InMemoryPersonalSkills(
            personalSkill("by-name", extraMeta = "apps: [\"wechat\"]\nsites: [\"bilibili.com\"]\n"),
            personalSkill("by-alias", extraMeta = "apps: [\"\u5fae\u4fe1\", \"WeChat\"]\n"),
            personalSkill("by-package", extraMeta = "apps: [com.example.app]\n"),
            personalSkill("unknown", extraMeta = "apps: [\"\u4e00\u4e2a\u4e0d\u5b58\u5728\u7684 App\", \"wechatt\"]\n"),
            personalSkill("plain"),
        )
        val catalog = GuideCatalog.withPersonal(GuideCatalog.loadBundled(), skills)
        val byName = catalog.skillPlaces("by-name")!!
        assertTrue("com.tencent.mm" in byName.packages)
        assertTrue("bilibili.com" in byName.domains)
        assertEquals(setOf("com.tencent.mm"), catalog.skillPlaces("by-alias")!!.packages)
        assertTrue("com.example.app" in catalog.skillPlaces("by-package")!!.packages)
        // \u8ba4\u4e0d\u51fa\u6765\u3001\u4e5f\u4e0d\u50cf\u5305\u540d\u7684\u4e0d\u7b97\u5199\u4e86:\u4e0d\u7136\u8fd9\u4efd\u6280\u80fd\u6c38\u8fdc\u8ba4\u4e0d\u51fa\u7167\u7740\u505a\u4e86
        assertEquals(false, catalog.skillPlaces("unknown")!!.declared)
        assertEquals(false, catalog.skillPlaces("plain")!!.declared)
        assertNull(catalog.skillPlaces("missing"))
    }

    // App \u548c\u7f51\u7ad9\u77e5\u8bc6\u4e92\u76f8\u767b\u8bb0\u7684\u4e00\u8d77\u7b97:\u6280\u80fd\u5199\u4e86\u7f51\u7ad9,\u4efb\u52a1\u5728\u5b83\u7684 App \u91cc\u505a,\u4e5f\u7b97\u7167\u7740\u505a\u4e86
    @Test fun appAndSiteKnowledgeAreLinked() {
        val skills = InMemoryPersonalSkills(personalSkill("bili", extraMeta = "sites: [\"bilibili.com\"]\n"))
        val places = GuideCatalog.withPersonal(GuideCatalog.loadBundled(), skills).skillPlaces("bili")!!
        val biliApp = GuideCatalog.loadBundled().rows.first { it.name == "bilibili" && it.packages.isNotEmpty() }.packages.first()
        assertTrue(biliApp in places.packages)
        val events = listOf(read("bili", 10), act(20).copy(resultJson = """{"ok":true,"actionApp":"$biliApp"}"""))
        assertEquals(setOf("bili"), SkillFollow.followed(events, events.filterIsInstance<RunEvent.SkillUsed>(), tools) { places })
    }
}
