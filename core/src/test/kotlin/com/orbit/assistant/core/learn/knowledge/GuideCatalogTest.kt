package com.orbit.assistant.core.learn.knowledge

import com.orbit.assistant.core.tool.execute
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.cap.sandbox.FakeSandbox
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import com.orbit.assistant.core.tool.FakeScreen
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.URLClassLoader
import java.nio.file.Files
import com.orbit.assistant.core.assembly.toolDispatcher

class GuideCatalogTest {
    /** \u4e00\u4e2a\u5e26\u811a\u672c\u6e05\u5355\u7684\u6280\u80fd,\u653e\u5728\u4e34\u65f6\u76ee\u5f55\u91cc\u5f53\u4f5c\u7c7b\u8def\u5f84;\u6e05\u5355\u91cc\u6709\u4e00\u9879\u6587\u4ef6\u7f3a\u5931(\u6784\u5efa\u671f\u6821\u9a8c\u4f1a\u62e6,\u8fd9\u91cc\u76f4\u63a5\u5199\u7d22\u5f15)\u3002 */
    private val catalog: GuideCatalog by lazy {
        val root = Files.createTempDirectory("skills").toFile()
        File(root, KnowledgeIndex.RESOURCE).apply { parentFile.mkdirs() }.writeText(KnowledgeIndex.encode(listOf(
            IndexEntry(kind = "skill", name = "report", display = "\u62a5\u8868", description = "\u505a\u62a5\u8868",
                files = listOf("scripts/manifest.json", "scripts/tabulate.py", "scripts/fetch.mjs")),
        )))
        val dir = File(root, "skills/report").apply { mkdirs() }
        File(dir, "SKILL.md").writeText("---\nname: report\n---\n\u7528 scripts/tabulate.py \u6c47\u603b\u3002")
        File(dir, "scripts").mkdirs()
        File(dir, "scripts/manifest.json").writeText(
            """[{"file":"scripts/tabulate.py","runnable":true},{"file":"scripts/fetch.mjs","runnable":true,"network":true},{"file":"scripts/missing.py","runnable":true}]""",
        )
        File(dir, "scripts/tabulate.py").writeText("print(1)")
        File(dir, "scripts/fetch.mjs").writeText("1")
        GuideCatalog.loadBundled(URLClassLoader(arrayOf(root.toURI().toURL()), null))
    }

    @Test fun sameNameInTwoKindsIsAmbiguous() {
        val root = Files.createTempDirectory("skills").toFile()
        File(root, KnowledgeIndex.RESOURCE).apply { parentFile.mkdirs() }.writeText(KnowledgeIndex.encode(listOf(
            IndexEntry(kind = "app", name = "phone", display = "\u7535\u8bdd", description = "\u62e8\u53f7"),
            IndexEntry(kind = "skill", name = "phone", display = "\u624b\u673a", description = "\u9009\u624b\u673a"),
        )))
        for (k in listOf("app", "skill")) File(root, KnowledgeIndex.dirOf(k) + "/phone").apply { mkdirs() }.resolve(KnowledgeIndex.fileOf(k)).writeText("---\nname: phone\n---\n$k")
        val c = GuideCatalog.loadBundled(URLClassLoader(arrayOf(root.toURI().toURL()), null))
        assertEquals("ambiguous_skill", (c.view("phone") as GuideView.Failed).error)
        assertTrue((c.view("skill:phone") as GuideView.Found).content.endsWith("skill"))
    }

    @Test fun longAttachmentTruncated() {
        val big = testCatalog(siteMd("big.com", body = "\u770b `references/big.md`"), "knowledge/sites/big.com/references/big.md" to "\u5b57".repeat(VIEW_LIMIT + 500))
        val v = big.view("site:big.com", "references/big.md") as GuideView.Found
        assertEquals("references/big.md", v.file)
        assertTrue(v.truncated)
        assertEquals(VIEW_LIMIT + 500, v.totalChars)
        assertTrue(v.content.startsWith(UNAVAILABLE_TOOLS_NOTE + "\n" + "\u5b57".repeat(VIEW_LIMIT)))
        assertTrue(v.content.endsWith("…(truncated; use file_path to view the other files)"))
        val short = big.view("site:big.com") as GuideView.Found
        assertTrue(!short.truncated && short.totalChars == short.content.length - UNAVAILABLE_TOOLS_NOTE.length - 1)
    }

    @Test fun noteDependsOnSandbox() {
        assertEquals(UNAVAILABLE_TOOLS_NOTE, toolsNote(false))
        assertEquals(SANDBOX_TOOLS_NOTE, toolsNote(true))
        val off = catalog.view("report") as GuideView.Found
        assertTrue(off.content.startsWith(UNAVAILABLE_TOOLS_NOTE))
        val on = catalog.view("report", note = toolsNote(true)) as GuideView.Found
        assertTrue(on.content.startsWith(SANDBOX_TOOLS_NOTE))
        assertEquals("skills/report", catalog.scriptSource(on.info))
        // \u540c\u6b65\u8fdb\u6c99\u7bb1\u7684\u53ea\u6709\u6e05\u5355\u548c\u6e05\u5355\u91cc\u5217\u51fa\u3001\u786e\u5b9e\u5b58\u5728\u7684\u6587\u4ef6
        assertEquals(setOf("skills/report/scripts/manifest.json", "skills/report/scripts/tabulate.py", "skills/report/scripts/fetch.mjs"), catalog.scriptFiles().keys)
    }

    @Test fun skillViewListsScripts() = runTest {
        val sb = FakeSandbox()
        sb.manifests["skills/report"] = listOf(
            ScriptEntry("scripts/tabulate.py", runnable = true),
            ScriptEntry("scripts/fetch.mjs", runnable = true, network = true),
            ScriptEntry("scripts/login.py", runnable = false, reason = "\u9700\u8981\u8d26\u53f7\u6388\u6743"),
        )
        val call = Part.ToolCall("v1", "skill_read", """{"name":"report"}""")
        val r = Json.parseToJsonElement(toolDispatcher(FakeScreen(), skills = catalog, sandbox = sb).execute(call).content.toString()).jsonObject
        assertEquals("skills/report", r["scriptSource"]!!.jsonPrimitive.content)
        val scripts = r["scripts"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("true", "false", "false"), scripts.map { it["runnable"]!!.jsonPrimitive.content })
        assertEquals(ScriptManifest.NEEDS_NETWORK, scripts[1]["reason"]!!.jsonPrimitive.content)
        assertEquals("\u9700\u8981\u8d26\u53f7\u6388\u6743", scripts[2]["reason"]!!.jsonPrimitive.content)
        assertTrue(r["content"]!!.jsonPrimitive.content.startsWith(SANDBOX_TOOLS_NOTE))
        // \u5217\u6e05\u5355\u524d\u5148\u628a\u6280\u80fd\u76ee\u5f55\u6838\u5bf9\u6210\u6253\u5305\u7684\u90a3\u4efd
        assertEquals(1, sb.prepares)
        // \u8fd8\u5728\u51c6\u5907:\u4e0d\u5217\u811a\u672c(\u6e05\u5355\u8981\u7b49\u51c6\u5907\u597d),\u4f46\u5de5\u5177\u5df2\u63d0\u4f9b,\u9644\u6ce8\u6309\u53ef\u8fd0\u884c\u811a\u672c\u7ed9
        sb.status = SandboxStatus.NotInstalled
        val pending = Json.parseToJsonElement(toolDispatcher(FakeScreen(), skills = catalog, sandbox = sb).execute(call).content.toString()).jsonObject
        assertNull(pending["scripts"])
        assertTrue(pending["content"]!!.jsonPrimitive.content.startsWith(SANDBOX_TOOLS_NOTE))
        // \u8bbe\u5907\u4e0d\u652f\u6301:\u6ca1\u6709\u6c99\u7bb1\u5de5\u5177
        sb.status = SandboxStatus.Unsupported("x86")
        val off = Json.parseToJsonElement(toolDispatcher(FakeScreen(), skills = catalog, sandbox = sb).execute(call).content.toString()).jsonObject
        assertNull(off["scripts"])
        assertTrue(off["content"]!!.jsonPrimitive.content.startsWith(UNAVAILABLE_TOOLS_NOTE))
    }
}
