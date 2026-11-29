package com.orbit.assistant.core.learn.knowledge

import com.orbit.assistant.core.agent.KNOWLEDGE_BODY_LIMIT
import com.orbit.assistant.core.agent.TokenEstimate
import com.orbit.assistant.core.agent.KNOWLEDGE_TRUNCATED_HINT
import com.orbit.assistant.core.agent.clipKnowledge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.agent.GuideRecommender
import com.orbit.assistant.core.cap.sandbox.FakeSandbox
import com.orbit.assistant.core.tool.FakeScreen
import java.io.File
import com.orbit.assistant.core.assembly.toolDispatcher

/** \u968f App \u6253\u5305\u7684\u77e5\u8bc6\u4e0e\u6280\u80fd:\u6784\u5efa\u671f\u6821\u9a8c\u5728\u6d4b\u8bd5\u91cc\u518d\u8dd1\u4e00\u904d,\u5e76\u6838\u5bf9\u8fd0\u884c\u65f6\u8bfb\u5230\u7684\u5185\u5bb9\u3002 */
class BundledKnowledgeTest {
    private val bundled by lazy { KnowledgeStore.loadBundled() }
    private val catalog by lazy { GuideCatalog.loadBundled() }
    private val resources = File("src/main/resources")

    @Test fun bundledTreesPassValidationAndIndexIsCurrent() {
        val r = KnowledgeIndex.build(resources)
        assertTrue(r.errors.joinToString("\n"), r.errors.isEmpty())
        assertEquals(mapOf("app" to 49, "site" to 29, "skill" to 6), r.entries.groupingBy { it.kind }.eachCount())
        // \u7c7b\u8def\u5f84\u4e0a\u7684\u7d22\u5f15\u5c31\u662f\u6309\u5f53\u524d\u6587\u4ef6\u751f\u6210\u7684\u90a3\u4efd
        assertEquals(r.entries, catalog.rows)
    }

    @Test fun sitePaceFollowsTheSiteKnowledge() {
        assertEquals("careful", catalog.sitePace("www.zhipin.com"))
        assertEquals(null, catalog.sitePace("example.com"))
    }

    // App \u7684 pace \u6309\u5305\u540d\u67e5 App \u77e5\u8bc6:\u9650\u5236\u6d4f\u89c8\u5feb\u6162\u7684\u90a3\u51e0\u4e2a\u5185\u7f6e App \u662f careful,\u522b\u7684\u6ca1\u6709\u8bf4\u6cd5
    @Test fun appPaceFollowsTheAppKnowledgeByPackage() {
        val careful = listOf("xiaohongshu", "wechat", "douyin", "kuaishou", "weibo", "boss-zhipin", "xianyu", "xiaoheihe", "instagram", "tiktok")
        val apps = catalog.rows.filter { it.kind == KnowledgeIndex.APP }
        for (name in careful) {
            val row = apps.single { it.name == name }
            row.packages.forEach { assertEquals(name, "careful", catalog.appPace(it)) }
        }
        apps.filter { it.name !in careful }.flatMap { it.packages }.forEach { assertEquals(it, null, catalog.appPace(it)) }
        assertEquals(null, catalog.appPace("com.example.unknown"))
        // carefulApps \u7ed9\u8bbe\u7f6e\u91cc\u6309\u5e94\u7528\u64cd\u4f5c\u8282\u594f\u5217\u8868\u5f53\u521d\u59cb\u5185\u5bb9:\u6070\u597d\u662f\u8fd9\u4e9b App \u7684\u5168\u90e8\u5305\u540d
        val carefulPkgs = careful.mapNotNull { n -> apps.singleOrNull { it.name == n } }.flatMap { it.packages }.sorted()
        assertEquals(carefulPkgs, catalog.carefulApps())
    }

    @Test fun everyEntryHasABody() {
        assertEquals(78, bundled.size)
        assertTrue(bundled.all { !it.body.isNullOrBlank() && it.body!!.length <= KnowledgeIndex.BODY_LIMIT })
        assertTrue(bundled.map { it.name }.containsAll(listOf("wechat", "xianyu", "android-settings", "github.com", "zhihu.com", "weixin.sogou.com")))
    }

    @Test fun onlyDocumentsAndManifestListedScripts() {
        val roots = listOf("knowledge/apps", "knowledge/sites", "skills").map { File(resources, it) }
        val others = roots.flatMap { r -> r.walkTopDown().filter { it.isFile && it.extension !in setOf("md", "json") }.toList() }
        assertTrue(others.toString(), others.all { it.parentFile.name == "scripts" && File(it.parentFile, "manifest.json").isFile })
        // \u82f1\u6587\u526f\u672c\u4e0d\u518d\u968f App \u6253\u5305
        assertTrue(roots.none { r -> r.walkTopDown().any { it.name.endsWith(".en.md") } })
    }

    @Test fun aliasMapsToItsOwnPackage() {
        val store = KnowledgeStore(bundled)
        assertEquals("com.taobao.idlefish", store.packageFor("\u95f2\u9c7c"))
        assertEquals("com.tencent.mm", store.packageFor("\u5fae\u4fe1"))
    }

    @Test fun longBodyTruncatedWithHint() {
        // \u4e0a\u9650\u6309 token:\u622a\u540e\u8fde\u540c\u622a\u65ad\u8bf4\u660e\u4e0d\u8d85\u8fc7\u4e0a\u9650,\u4e14\u51e0\u4e4e\u7528\u6ee1
        val clipped = clipKnowledge("\u5b57".repeat(KNOWLEDGE_BODY_LIMIT * 2))
        assertTrue(clipped.startsWith("\u5b57".repeat(KNOWLEDGE_BODY_LIMIT)))
        assertTrue(clipped.endsWith("\n" + KNOWLEDGE_TRUNCATED_HINT))
        assertTrue("${TokenEstimate.of(clipped)}", TokenEstimate.of(clipped) in KNOWLEDGE_BODY_LIMIT - 5..KNOWLEDGE_BODY_LIMIT)
        assertEquals("\u77ed", clipKnowledge("\u77ed"))
    }

    @Test fun findSkillsMatchesTaskSkill() {
        val hits = catalog.find("\u53d1\u6d88\u606f")
        assertTrue(hits.size <= 10)
        assertTrue(hits.any { it.kind == "skill" && it.name == "messaging" })
        assertTrue(catalog.find("\u5fae\u4fe1", kind = "app").all { it.kind == "app" })
        assertTrue("wechat" in catalog.items.single { it.kind == "skill" && it.name == "messaging" }.apps)
        assertTrue("zhihu.com" in catalog.items.single { it.kind == "skill" && it.name == "info-research" }.sites)
    }

    @Test fun skillViewReturnsAttachment() {
        val v = catalog.view("site:weixin.sogou.com", "references/article-links.md") as GuideView.Found
        assertEquals("references/article-links.md", v.file)
        assertTrue(v.content.isNotBlank() && !v.truncated)
        val app = catalog.view("wechat") as GuideView.Found
        assertEquals("APP.md", app.file)
        assertTrue(app.content.contains("\u5fae\u4fe1"))
        assertTrue(app.content.startsWith(UNAVAILABLE_TOOLS_NOTE + "\n"))
        assertFalse(app.content.contains("\n---\n"))
        val site = catalog.view("site:weixin.sogou.com") as GuideView.Found
        assertTrue("references/article-links.md" in site.info.files)
        assertTrue((catalog.view("weixin.sogou.com", "references/article-links.md") as GuideView.Found).content.isNotBlank())
        assertEquals("SKILL.md", (catalog.view("skill:messaging") as GuideView.Found).file)
    }

    @Test fun onlyAppSiteAndSkillKindsAnywhere() {
        assertEquals(setOf("app", "site", "skill"), catalog.rows.map { it.kind }.toSet())
        val defs = toolDispatcher(FakeScreen(), skills = catalog, sandbox = FakeSandbox()).definitions().joinToString("\n")
        val index = File(GuideCatalog::class.java.classLoader.getResource(KnowledgeIndex.RESOURCE)!!.toURI()).readText()
        val lines = GuideRecommender.index(catalog, "\u5e2e\u6211\u56de\u6d88\u606f,\u987a\u4fbf\u67e5\u4e0b\u5929\u6c14").orEmpty()
        for (text in listOf(defs, index, lines)) for (old in listOf("domain:", "domains/", "domain/", "\"domain\"", "device:", "devices/", "\"base\"")) {
            assertFalse("found $old", text.contains(old))
        }
        assertTrue(lines.contains("- skill:"))
        assertTrue(catalog.scriptFiles().keys.all { it.substringBefore('/') in setOf("apps", "sites", "skills") })
    }

    @Test fun skillViewUnknownIsError() {
        assertEquals("skill_not_found", (catalog.view("nope-nothing") as GuideView.Failed).error)
        assertEquals("skill_not_found", (catalog.view("site:wechat") as GuideView.Failed).error)
        assertEquals("file_not_found", (catalog.view("app:wechat", "../x.md") as GuideView.Failed).error)
    }

    @Test fun skillsAreNeverInjectedByTaskMatch() {
        val hit = KnowledgeStore(bundled).matchTask("\u5e2e\u6211\u53d1\u5fae\u4fe1", 10)
        assertTrue(hit.all { e -> catalog.items.any { it.kind in setOf("app", "site") && it.name == e.name } })
    }


    @Test fun singleAsciiLetterDoesNotMatchEveryName() {
        assertTrue(catalog.find("a").isEmpty())
        assertTrue(catalog.find("z").isEmpty())
        assertTrue(catalog.find("\u5fae\u4fe1", kind = "app").any { it.name == "wechat" })
        assertTrue(catalog.find("\u5fae").any { it.name == "wechat" })
    }
}

