package com.orbit.assistant.core.learn.knowledge

import org.junit.Assert.assertTrue
import java.io.File
import java.net.URLClassLoader
import java.nio.file.Files

/** \u4e34\u65f6\u8d44\u6e90\u76ee\u5f55:\u5199\u5165 [files](\u76f8\u5bf9\u8def\u5f84 → \u5185\u5bb9),\u6309\u6784\u5efa\u65f6\u540c\u6837\u7684\u89c4\u5219\u6821\u9a8c\u5e76\u751f\u6210\u7d22\u5f15,\u8fd4\u56de\u4ee5\u5b83\u4e3a\u7c7b\u8def\u5f84\u7684\u52a0\u8f7d\u5668\u3002 */
fun fixtureLoader(files: Map<String, String>): ClassLoader {
    val root = Files.createTempDirectory("kn").toFile().apply { deleteOnExit() }
    files.forEach { (p, t) -> File(root, p).apply { parentFile.mkdirs() }.writeText(t) }
    val r = KnowledgeIndex.build(root)
    assertTrue(r.errors.toString(), r.errors.isEmpty())
    File(root, KnowledgeIndex.RESOURCE).apply { parentFile.mkdirs() }.writeText(KnowledgeIndex.encode(r.entries))
    return URLClassLoader(arrayOf(root.toURI().toURL()), null)
}

fun testCatalog(vararg files: Pair<String, String>): GuideCatalog = GuideCatalog.loadBundled(fixtureLoader(mapOf(*files)))

private fun list(xs: List<String>) = xs.joinToString(", ", "[", "]") { "\"$it\"" }

fun appMd(name: String, packages: List<String>, sites: List<String> = emptyList(), body: String = "\u6b63\u6587$name", extra: String = "") =
    "knowledge/apps/$name/APP.md" to "---\nname: $name\ndisplay: $name\npackages: ${list(packages)}\nsites: ${list(sites)}\nopen: $name\n" +
        "description: $name \u7684\u8bf4\u660e\n$extra---\n$body\n"

fun siteMd(name: String, apps: List<String> = emptyList(), body: String = "\u6b63\u6587$name", domains: List<String> = listOf(name)) =
    "knowledge/sites/$name/SITE.md" to "---\nname: $name\ndisplay: $name\ndomains: ${list(domains)}\napps: ${list(apps)}\nopen: $name\n" +
        "mode: desktop\ndescription: $name \u7684\u8bf4\u660e\n---\n$body\n"

fun skillMd(name: String, display: String = name, apps: List<String> = emptyList(), sites: List<String> = emptyList(), body: String = "## \u505a\u6cd5\n\n\u6b63\u6587$name", extra: String = "") =
    "skills/$name/SKILL.md" to "---\nname: $name\ndisplay: $display\ndescription: $name \u7684\u8bf4\u660e\napps: ${list(apps)}\nsites: ${list(sites)}\n" +
        "$extra---\n$body\n"
