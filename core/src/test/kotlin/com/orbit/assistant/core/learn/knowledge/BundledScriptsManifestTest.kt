package com.orbit.assistant.core.learn.knowledge

import com.orbit.assistant.core.cap.sandbox.SANDBOX_PACKAGES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** \u6253\u5305\u7684\u77e5\u8bc6\u4e0e\u6280\u80fd\u6587\u6863\u91cc\u63d0\u5230\u7684\u811a\u672c\u4e0e\u5404\u81ea\u76ee\u5f55\u7684 `scripts/manifest.json` \u5bf9\u5f97\u4e0a\u3002 */
class BundledScriptsManifestTest {
    /** \u8d44\u6e90\u6839\u76ee\u5f55(\u5176\u4e0b\u662f knowledge/apps\u3001knowledge/sites\u3001skills)\u3002 */
    private val root = File(GuideCatalog::class.java.classLoader.getResource(KnowledgeIndex.RESOURCE)!!.toURI()).parentFile.parentFile

    /** \u6587\u4ef6\u6240\u5728\u7684\u6761\u76ee\u76ee\u5f55,\u5982 `knowledge/sites/zhihu.com`\u3001`skills/research`\u3002 */
    private fun entryDir(rel: String): String = rel.split('/').let { p -> p.take(if (p[0] == "knowledge") 3 else 2).joinToString("/") }

    private fun entryFiles(): Sequence<File> = sequenceOf("knowledge/apps", "knowledge/sites", "skills")
        .flatMap { File(root, it).walkTopDown().filter(File::isFile) }
    private val ref = Regex("scripts/[A-Za-z0-9_./-]+\\.(py|sh|js|ts|mjs)")

    /** \u6761\u76ee\u76ee\u5f55 → \u6e05\u5355;\u6e05\u5355\u6587\u4ef6\u8bfb\u4e0d\u61c2\u65f6\u8fd9\u91cc\u5c31\u5931\u8d25\u3002 */
    private val manifests: Map<String, List<ScriptEntry>> by lazy {
        entryFiles().filter { it.name == "manifest.json" && it.parentFile.name == "scripts" }.associate { f ->
            val dir = f.parentFile.parentFile.relativeTo(root).invariantSeparatorsPath
            val text = f.readText()
            val entries = ScriptManifest.parse(text)
            assertTrue("$dir: manifest is empty or unreadable", entries.isNotEmpty())
            // parse \u4f1a\u4e22\u6389\u4e0d\u5b89\u5168\u7684\u8def\u5f84;\u8fd9\u91cc\u8981\u6c42\u4e00\u9879\u90fd\u6ca1\u4e22
            assertEquals("$dir: every entry must be a safe relative path", Regex("\"file\"").findAll(text).count(), entries.size)
            dir to entries
        }
    }

    /** \u6761\u76ee\u76ee\u5f55 → \u6587\u6863\u91cc\u63d0\u5230\u7684\u811a\u672c(LICENSE \u5f00\u5934\u7684\u8bb8\u53ef\u8bc1\u6587\u4ef6\u4e0d\u7b97)\u3002 */
    private fun references(): Map<String, Set<String>> {
        val out = mutableMapOf<String, MutableSet<String>>()
        entryFiles().filter { it.extension == "md" && !it.name.startsWith("LICENSE") }.forEach { f ->
            val dir = entryDir(f.relativeTo(root).invariantSeparatorsPath)
            ref.findAll(f.readText()).forEach { out.getOrPut(dir) { mutableSetOf() } += it.value }
        }
        return out
    }

    @Test fun everyReferencedScriptHasManifestEntry() {
        val refs = references()
        // \u63d0\u5230\u811a\u672c\u7684\u76ee\u5f55\u548c\u6709\u6e05\u5355\u7684\u76ee\u5f55\u662f\u540c\u4e00\u6279
        assertEquals(manifests.keys, refs.keys)
        for ((dir, scripts) in refs) {
            val listed = manifests[dir]?.map { it.file }.orEmpty()
            for (s in scripts) assertTrue("$dir mentions $s but its scripts/manifest.json does not list it", s in listed)
        }
        // \u53cd\u8fc7\u6765:\u6e05\u5355\u91cc\u5217\u7684\u811a\u672c\u90fd\u662f\u6587\u6863\u91cc\u63d0\u5230\u7684
        for ((dir, entries) in manifests) {
            for (e in entries) assertTrue("$dir lists ${e.file} that no document mentions", e.file in refs[dir].orEmpty())
        }
    }

    @Test fun runnableScriptsExist() {
        val runnable = manifests.flatMap { (dir, es) -> es.filter { it.runnable }.map { dir to it } }
        // \u968f\u5305\u7684\u811a\u672c\u6587\u4ef6(\u7d22\u5f15\u91cc\u5404\u76ee\u5f55 scripts/ \u4e0b\u9664\u6e05\u5355\u5916\u7684\u9644\u4ef6)\u6b63\u597d\u662f\u6e05\u5355\u91cc\u6807\u4e3a\u53ef\u8fd0\u884c\u7684\u90a3\u4e9b
        val shipped = GuideCatalog.loadBundled().rows.flatMap { r ->
            r.files.filter { it.startsWith("scripts/") && it != "scripts/manifest.json" }.map { "${KnowledgeIndex.dirOf(r.kind)}/${r.name}" to it }
        }.toSet()
        assertEquals(shipped, runnable.map { (dir, e) -> dir to e.file }.toSet())
        for ((dir, e) in runnable) {
            val f = File(root, "$dir/${e.file}")
            assertTrue("$dir/${e.file} is marked runnable but missing", f.isFile)
            assertNotNull("$dir/${e.file}: no interpreter for this type", ScriptManifest.interpreterFor(e.file))
            val head = f.readLines().take(3).joinToString("\n")
            assertTrue("$dir/${e.file} needs --help", "Usage:" in f.readText())
        }
        // \u4e0d\u53ef\u8fd0\u884c\u7684\u7ed9\u51fa\u539f\u56e0;\u8981\u8d26\u53f7\u6388\u6743\u7684\u7edf\u4e00\u8bf4\u6cd5
        for ((dir, es) in manifests) for (e in es.filter { !it.runnable }) {
            assertTrue("$dir/${e.file} has no reason", !e.reason.isNullOrBlank())
            if ("auth" in e.needs) assertEquals("$dir/${e.file}", AUTH_REASON, e.reason)
        }
        // \u811a\u672c\u76ee\u5f55\u91cc\u53ea\u6709\u6e05\u5355\u548c\u6807\u4e3a\u53ef\u8fd0\u884c\u7684\u6587\u4ef6
        for ((dir, es) in manifests) {
            val files = File(root, "$dir/scripts").listFiles()!!.map { "scripts/${it.name}" }.toSet()
            assertEquals(dir, es.filter { it.runnable }.map { it.file }.toSet() + "scripts/manifest.json", files)
        }
    }

    /** \u6bcf\u4e2a\u968f\u5305\u7684\u811a\u672c\u90fd\u6709\u6d4b\u8bd5\u771f\u7684\u8dd1\u5b83:\u67d0\u4e2a\u6d4b\u8bd5\u6587\u4ef6\u91cc\u540c\u65f6\u51fa\u73b0\u5b83\u7684\u76ee\u5f55(run_bundled_script \u7684 source)\u548c\u811a\u672c\u8def\u5f84\u3002 */
    @Test fun everyShippedScriptHasATest() {
        val catalog = GuideCatalog.loadBundled()
        val tests = listOf("src/test", "../app/src/test", "../app/src/androidTest").map(::File)
            .flatMap { d -> d.walkTopDown().filter { it.isFile && it.extension == "kt" && it.name != "BundledScriptsManifestTest.kt" }.toList() }
            .map { it.readText() }
        assertTrue("no test sources found", tests.isNotEmpty())
        val shipped = catalog.runnableScripts()
        assertEquals(shipped, catalog.scriptFiles().keys.filter { !it.endsWith("manifest.json") }.toSet())
        for (path in shipped) {
            val script = "scripts/" + path.substringAfter("/scripts/")
            val skill = path.substringBefore("/scripts/")
            assertTrue("$path has no test that runs it", tests.any { "\"$skill\"" in it && "\"$script\"" in it })
        }
    }

    @Test fun manifestNeedsAreInstalled() {
        for ((dir, es) in manifests) for (e in es) {
            // \u8054\u7f51\u4e0e\u5426:needs \u91cc\u7684 net \u4e0e network \u5b57\u6bb5\u4e00\u81f4(run_bundled_script \u6309 network \u62e6)
            assertEquals("$dir/${e.file}: needs 'net' must match network", "net" in e.needs, e.network)
            if (!e.runnable) continue
            for (n in e.needs) {
                assertTrue("$dir/${e.file}: runnable scripts may only need apk: packages or net, not $n", n == "net" || n.startsWith("apk:"))
                if (n.startsWith("apk:")) assertTrue("$dir/${e.file} needs $n, which SANDBOX_PACKAGES lacks", n.removePrefix("apk:") in SANDBOX_PACKAGES)
            }
        }
    }

    private companion object {
        const val AUTH_REASON = "\u9700\u8981\u8d26\u53f7\u6388\u6743,Orbit \u6682\u4e0d\u652f\u6301"
    }
}
