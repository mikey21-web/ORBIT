package com.orbit.assistant.core.learn.knowledge

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SiteCommandsTest {
    companion object {
        /** \u6d4b\u8bd5\u7528\u7684\u4e00\u6761\u7ad9\u70b9\u547d\u4ee4(\u53ea\u5728\u6d4b\u8bd5\u91cc\u6709)\u3002 */
        const val FIXTURE = """/* orbit-command
name: list_items
description: \u5217\u51fa\u7ed3\u679c\u9875\u4e0a\u7684\u6761\u76ee
arg: limit integer - \u6700\u591a\u51e0\u6761
arg: query string required - \u53ea\u8981\u6807\u9898\u91cc\u6709\u8fd9\u6bb5\u5b57\u7684
returns: [{title, url}]
*/
const rows = [...document.querySelectorAll('li a')].map(a => ({ title: a.textContent.trim(), url: a.href }));
return rows.filter(r => r.title.includes(args.query)).slice(0, args.limit || 20);
"""
        val files = arrayOf(siteMd("shop.test", domains = listOf("shop.test")), "knowledge/sites/shop.test/scripts/list_items.js" to FIXTURE)
    }

    private fun errors(vararg files: Pair<String, String>): List<String> {
        val root = Files.createTempDirectory("kn").toFile().apply { deleteOnExit() }
        files.forEach { (p, t) -> File(root, p).apply { parentFile.mkdirs() }.writeText(t) }
        return KnowledgeIndex.build(root).errors
    }

    private fun assertError(part: String, vararg files: Pair<String, String>) {
        val e = errors(*files)
        assertTrue("expected an error with '$part', got $e", e.any { part in it })
    }

    @Test fun headerParses() {
        val p = SiteCommandFile.parse("scripts/list_items.js", FIXTURE)
        assertEquals(emptyList<String>(), p.errors)
        val d = p.decl!!
        assertEquals("list_items", d.name)
        assertEquals(listOf(CommandArg("limit", "integer", false, "\u6700\u591a\u51e0\u6761"), CommandArg("query", "string", true, "\u53ea\u8981\u6807\u9898\u91cc\u6709\u8fd9\u6bb5\u5b57\u7684")), d.args)
        assertEquals("[{title, url}]", d.returns)
        assertTrue(p.body.startsWith("const rows"))
        assertEquals("- list_items(limit?: integer, query: string): \u5217\u51fa\u7ed3\u679c\u9875\u4e0a\u7684\u6761\u76ee. Returns [{title, url}]. Arguments: limit \u6700\u591a\u51e0\u6761; query \u53ea\u8981\u6807\u9898\u91cc\u6709\u8fd9\u6bb5\u5b57\u7684", SiteCommandFile.line(d))
    }

    @Test fun badHeadersAreRejected() {
        fun errs(text: String, file: String = "scripts/list_items.js") = SiteCommandFile.parse(file, text).errors
        assertTrue(errs(FIXTURE, "scripts/other.js").any { "\u5fc5\u987b\u4e0e\u6587\u4ef6\u540d" in it })
        assertTrue(errs(FIXTURE.replace("returns: [{title, url}]\n", "")).any { "\u7f3a\u5c11 returns" in it })
        assertTrue(errs(FIXTURE.replace("arg: limit integer", "arg: limit int")).any { "arg \u5199\u4f5c" in it })
        assertTrue(errs(FIXTURE.replace("name: list_items", "name: list_items\ncolor: red")).any { "\u4e0d\u8ba4\u5f97\u7684\u952e color" in it })
        assertTrue(errs(FIXTURE.replace("limit integer", "query integer")).any { "\u91cd\u590d" in it })
        assertTrue(errs("const x = 1;").any { "\u5934\u90e8" in it })
        assertTrue(errs(FIXTURE.substringBefore("*/") + "*/\n").any { "\u6b63\u6587\u4e3a\u7a7a" in it })
        for (bad in listOf("\nawait import('x');", "\nawait import/**/('x');", "\nawait import\n('x');"))
            assertTrue(bad, errs(FIXTURE + bad).any { "\u4e0d\u80fd\u7528 import" in it })
        assertTrue(errs(FIXTURE + "\n// import('x') \u53ea\u662f\u6ce8\u91ca\nconst s = 'import';").isEmpty())
    }

    @Test fun argsAreCheckedAgainstTheDeclaration() {
        val d = SiteCommandFile.parse("scripts/list_items.js", FIXTURE).decl!!
        fun check(s: String) = SiteCommandFile.checkArgs(d, Json.parseToJsonElement(s).jsonObject)
        assertNull(check("""{"query":"shoe"}"""))
        assertNull(check("""{"query":"shoe","limit":5}"""))
        assertTrue(check("{}")!!.contains("needs 'query'"))
        assertTrue(check("""{"query":"shoe","limit":"5"}""")!!.contains("integer"))
        assertTrue(check("""{"query":"shoe","limit":1.5}""")!!.contains("integer"))
        assertTrue(check("""{"query":"shoe","color":"red"}""")!!.contains("not an argument"))
        assertTrue(check("""{"query":3}""")!!.contains("string"))
    }

    @Test fun indexLoadsCommandsAndCatalogOffersThemByHost() {
        val catalog = testCatalog(*files)
        assertTrue(catalog.hasSiteCommands())
        val cmds = catalog.siteCommands("www.shop.test")
        assertEquals(listOf("list_items"), cmds.map { it.decl.name })
        assertEquals("shop.test", cmds.single().site)
        assertTrue(cmds.single().body.startsWith("const rows"))
        assertEquals(cmds, catalog.siteCommands("m.shop.test"))
        assertEquals(emptyList<SiteCommand>(), catalog.siteCommands("other.test"))
        assertFalse(testCatalog(siteMd("plain.test")).hasSiteCommands())
        val entry = KnowledgeStore.loadBundled(fixtureLoader(mapOf(*files))).single()
        assertEquals(listOf("list_items"), entry.commands.map { it.name })
    }

    @Test fun mostSpecificSiteWinsForCommandsAndKnowledgeAlike() {
        val parent = siteMd("example.test")
        val child = siteMd("shop.example.test")
        val script = "knowledge/sites/example.test/scripts/list_items.js" to FIXTURE
        val files = arrayOf(parent, child, script)
        val catalog = testCatalog(*files)
        // \u5b50\u7ad9\u70b9\u6709\u81ea\u5df1\u7684\u77e5\u8bc6:\u547d\u4ee4\u6309\u5b83\u8ba4,\u7236\u7ad9\u70b9\u7684\u547d\u4ee4\u4e0d\u501f\u7528
        assertEquals(emptyList<SiteCommand>(), catalog.siteCommands("shop.example.test"))
        assertEquals(listOf("list_items"), catalog.siteCommands("www.example.test").map { it.decl.name })
        val store = KnowledgeStore(KnowledgeStore.loadBundled(fixtureLoader(mapOf(*files))))
        assertEquals("shop.example.test", store.byDomain("a.shop.example.test")!!.name)
        assertEquals("example.test", store.byDomain("other.example.test")!!.name)
        assertEquals(12, SiteMatch.score("www.example.test", listOf("test", "example.test")))
        assertNull(SiteMatch.score("example.org", listOf("example.test")))
    }

    @Test fun scriptsFolderRules() {
        assertError("\u6ca1\u6709\u7ad9\u70b9\u547d\u4ee4\u5934\u90e8", siteMd("shop.test"), "knowledge/sites/shop.test/scripts/helper.js" to "module.exports = 1")
        assertError("\u65e2\u5217\u5728", siteMd("shop.test"), "knowledge/sites/shop.test/scripts/list_items.js" to FIXTURE,
            "knowledge/sites/shop.test/scripts/manifest.json" to """[{"file":"scripts/list_items.js","runnable":true}]""")
        assertError("\u53ea\u80fd\u5199\u5728\u7ad9\u70b9\u77e5\u8bc6\u91cc", skillMd("buy"), "skills/buy/scripts/list_items.js" to FIXTURE)
        assertError("scripts/list_items.js: \u7f3a\u5c11 description", siteMd("shop.test"), "knowledge/sites/shop.test/scripts/list_items.js" to FIXTURE.replace("description: \u5217\u51fa\u7ed3\u679c\u9875\u4e0a\u7684\u6761\u76ee\n", ""))
        // \u6c99\u7bb1\u811a\u672c\u7167\u65e7:\u5217\u5728\u6e05\u5355\u91cc\u7684 .js \u4e0d\u5f53\u7ad9\u70b9\u547d\u4ee4
        assertEquals(emptyList<String>(), errors(siteMd("shop.test"), "knowledge/sites/shop.test/scripts/tool.js" to "console.log(1)",
            "knowledge/sites/shop.test/scripts/manifest.json" to """[{"file":"scripts/tool.js","runnable":true}]"""))
    }
}
