package com.orbit.assistant.core.learn.knowledge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class KnowledgeIndexTest {
    private fun errors(vararg files: Pair<String, String>): List<String> {
        val root = Files.createTempDirectory("kn").toFile().apply { deleteOnExit() }
        files.forEach { (p, t) -> File(root, p).apply { parentFile.mkdirs() }.writeText(t) }
        return KnowledgeIndex.build(root).errors
    }

    private fun assertError(part: String, vararg files: Pair<String, String>) {
        val e = errors(*files)
        assertTrue("expected an error with '$part', got $e", e.any { part in it })
    }

    @Test fun validTreeIndexesAllKinds() {
        val loader = fixtureLoader(mapOf(
            appMd("shop", listOf("com.shop"), sites = listOf("shop.com"), extra = "package_aliases: [\"\u5c0f\u5e97 | com.shop\"]\n"),
            siteMd("shop.com", apps = listOf("shop"), body = "\u770b `references/a.md`", domains = listOf("shop.com", "www.shop.cn")),
            "knowledge/sites/shop.com/references/a.md" to "\u9644\u4ef6",
            skillMd("buy", apps = listOf("shop"), sites = listOf("shop.com"), extra = "terms: [\u8d2d\u7269]\n"),
        ))
        val rows = GuideCatalog.loadBundled(loader).rows
        assertEquals(listOf("app:shop", "site:shop.com", "skill:buy"), rows.map { "${it.kind}:${it.name}" })
        assertEquals(mapOf("\u5c0f\u5e97" to "com.shop"), rows[0].packageAliases)
        assertEquals(listOf("\u8d2d\u7269"), rows[2].terms)
        assertEquals(listOf("shop.com", "shop.cn"), rows[1].domains)
        assertEquals(listOf("references/a.md"), rows[1].files)
    }

    @Test fun requiredFieldsAndLimits() {
        assertError("\u7f3a\u5c11\u5934\u90e8", "knowledge/apps/a/APP.md" to "\u6ca1\u6709\u5934\u90e8")
        assertError("\u5fc5\u987b\u4e0e\u76ee\u5f55\u540d", appMd("a", listOf("p.a")).let { (p, t) -> p.replace("/a/", "/b/") to t })
        assertError("\u7f3a\u5c11 packages", appMd("a", emptyList()))
        assertError("\u4e0d\u8ba4\u5f97\u7684\u952e assistent", appMd("a", listOf("p.a"), extra = "assistent: \u5c0f\u52a9\u624b\n"))
        // \u8fc1\u79fb\u6765\u7684\u5143\u6570\u636e\u952e\u5df2\u53bb\u6389,\u5199\u4e86\u5c31\u62a5
        listOf("risk: read", "status: draft", "updated: 2026-10-24", "verified_on: x")
            .forEach { assertError("\u4e0d\u8ba4\u5f97\u7684\u952e ${it.substringBefore(':')}", appMd("a", listOf("p.a"), extra = "$it\n")) }
        assertError("terms \u53ea\u6709\u6280\u80fd\u80fd\u5199", appMd("a", listOf("p.a"), extra = "terms: [\u8d2d\u7269]\n"))
        assertError("terms \u53ea\u6709\u6280\u80fd\u80fd\u5199", siteMd("a.com").let { (p, t) -> p to t.replace("mode: desktop\n", "mode: desktop\nterms: [\u8d2d\u7269]\n") })
        assertError("description \u8d85\u8fc7", appMd("a", listOf("p.a")).let { (p, t) -> p to t.replace("description: a \u7684\u8bf4\u660e", "description: " + "\u957f".repeat(61)) })
        assertError("\u8d85\u8fc7 2500", appMd("a", listOf("p.a"), body = "\u5b57".repeat(2501)))
        assertError("mode \u53ea\u80fd\u662f", siteMd("a.com").let { (p, t) -> p to t.replace("mode: desktop\n", "") })
        // pace:App \u548c\u7f51\u7ad9\u80fd\u5199,\u53ea\u8ba4 careful;\u6280\u80fd\u4e0d\u80fd\u5199
        assertError("pace \u53ea\u80fd\u662f", siteMd("a.com").let { (p, t) -> p to t.replace("mode: desktop\n", "mode: desktop\npace: slow\n") })
        assertError("pace \u53ea\u80fd\u662f", appMd("a", listOf("p.a"), extra = "pace: slow\n"))
        assertError("pace \u53ea\u6709 App \u548c\u7f51\u7ad9\u80fd\u5199", skillMd("s", extra = "pace: careful\n"))
        assertTrue(errors(appMd("a", listOf("p.a"), extra = "pace: careful\n")).isEmpty())
        val careful = siteMd("a.com").let { (p, t) -> p to t.replace("mode: desktop\n", "mode: desktop\npace: careful\n") }
        assertTrue(errors(careful).isEmpty())
        assertError("\u8981\u5728 domains \u91cc", siteMd("a.com", domains = listOf("b.com")))
        assertError("\u7f3a\u5c11 SKILL.md", "skills/x/notes.md" to "x")
        assertError("links \u91cc\u7684", appMd("a", listOf("p.a"), extra = "links: [\"\u6587\u4ef6 | file:///sdcard/a\"]\n"))
        // \u6280\u80fd\u6b63\u6587\u6ca1\u6709\u4e0a\u9650
        assertTrue(errors(skillMd("long", body = "\u5b57".repeat(5000))).isEmpty())
    }

    @Test fun uniqueNamesPackagesAndDomains() {
        assertError("\u5305\u540d p.a \u88ab\u591a\u4e2a App \u58f0\u660e", appMd("a", listOf("p.a")), appMd("b", listOf("p.a")))
        assertError("\u57df\u540d a.com \u88ab\u591a\u4e2a\u7ad9\u70b9\u58f0\u660e", siteMd("a.com"), siteMd("b.com", domains = listOf("b.com", "a.com")))
        assertError("\u540d\u5b57 dup \u91cd\u590d", appMd("dup", listOf("p.a")), skillMd("dup"))
    }

    @Test fun linksMustExistBothWays() {
        assertError("sites \u91cc\u7684 a.com \u4e0d\u5b58\u5728", appMd("a", listOf("p.a"), sites = listOf("a.com")))
        assertError("apps \u91cc\u7f3a\u5c11 a", appMd("a", listOf("p.a"), sites = listOf("a.com")), siteMd("a.com"))
        assertError("apps \u91cc\u7684 nope \u4e0d\u5b58\u5728", skillMd("s", apps = listOf("nope")))
    }

    @Test fun referencedAttachmentsMustExist() {
        assertError("\u9644\u4ef6 references/x.md \u4e0d\u5b58\u5728", appMd("a", listOf("p.a"), body = "\u8bfb `references/x.md`"))
        // \u70b9\u540d\u53e6\u4e00\u4e2a\u6761\u76ee\u65f6\u5230\u90a3\u4e2a\u6761\u76ee\u91cc\u627e
        assertTrue(errors(appMd("a", listOf("p.a"), body = "\u8bfb `skill:s` \u7684 `references/x.md`"), skillMd("s"), "skills/s/references/x.md" to "x").isEmpty())
        assertError("\u63d0\u5230\u7684 skill:t \u4e0d\u5b58\u5728", appMd("a", listOf("p.a"), body = "\u89c1 skill:t"))
        assertError("\u53ef\u8fd0\u884c\u7684 scripts/run.py \u4e0d\u5b58\u5728", skillMd("s"), "skills/s/scripts/manifest.json" to """[{"file":"scripts/run.py","runnable":true}]""")
    }

    @Test fun localPathsRejectedExceptLicenseFiles() {
        assertTrue(errors(appMd("a", listOf("p.a"), body = "\u89c1 /Users/me/x")).any { "\u672c\u673a\u8def\u5f84" in it })
        assertTrue(errors(appMd("a", listOf("p.a")), "knowledge/apps/a/assets/LICENSE.md" to "/Users/me/x").isEmpty())
    }
}
