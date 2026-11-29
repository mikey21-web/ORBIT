package com.orbit.assistant.cap.sandbox

import com.orbit.assistant.runAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.learn.knowledge.ScriptManifest
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import com.orbit.assistant.core.screen.uistate.ScreenPort
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.lang.reflect.Proxy
import com.orbit.assistant.core.device.access.AppAccessPolicy
import com.orbit.assistant.core.assembly.toolDispatcher

/**
 * \u968f App \u6253\u5305\u7684\u53ef\u8fd0\u884c\u811a\u672c\u5728\u771f\u6c99\u7bb1\u91cc\u7ecf run_bundled_script \u8dd1\u4e00\u904d(\u548c\u6a21\u578b\u7528\u7684\u662f\u540c\u4e00\u6761\u8def)\u3002
 * \u9700\u8981\u6c99\u7bb1\u5df2\u88c5\u597d;\u6ca1\u88c5\u5c31\u8df3\u8fc7\u3002
 */
@RunWith(AndroidJUnit4::class)
class SkillScriptsDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val ws = "skill-scripts-device-test"
    private val sb = AndroidSandbox(context, SandboxState.get(context))

    /** run_bundled_script \u4e0d\u78b0\u5c4f\u5e55;\u4efb\u4f55\u5c4f\u5e55\u8c03\u7528\u90fd\u7b97\u6d4b\u8bd5\u5199\u9519\u4e86\u3002appAccess \u662f\u53ea\u8bfb\u7684\u8bbf\u95ee\u63a7\u5236\u914d\u7f6e,\u4e0d\u7b97\u78b0\u5c4f\u5e55\u3002 */
    private val noScreen = Proxy.newProxyInstance(ScreenPort::class.java.classLoader, arrayOf(ScreenPort::class.java)) { _, m, _ ->
        when (m.name) {
            "getAppAccess" -> AppAccessPolicy.ALLOW
            else -> throw AssertionError("screen not expected: ${m.name}")
        }
    } as ScreenPort
    private val tools = toolDispatcher(noScreen, sandbox = sb, workspace = { ws })

    @Before fun setUp() {
        assumeTrue("sandbox not installed", sb.status() is SandboxStatus.Ready)
        SandboxDirs(context).workspace(WorkspaceKey.Conversation(ws)).apply { deleteRecursively(); mkdirs() }
    }

    private fun runScript(skill: String, script: String, vararg args: String): JsonObject = runBlocking {
        tools.runAction(Part.ToolCall("c", "run_bundled_script", buildJsonObject {
            put("source", skill); put("script", script); put("args", JsonArray(args.map(::JsonPrimitive)))
        }.toString())).content
    }

    private fun JsonObject.s(k: String) = this[k]?.jsonPrimitive?.content

    private fun assertRan(r: JsonObject) {
        assertEquals(r.toString(), "true", r.s("ok"))
        assertEquals(r.toString(), "0", r.s("exitCode"))
    }

    /** \u4e24\u9875\u3001\u6bcf\u9875\u4e00\u884c\u6587\u5b57\u7684\u6700\u5c0f PDF(Helvetica,\u65e0\u538b\u7f29),\u7531\u6d4b\u8bd5\u5f53\u573a\u751f\u6210\u3002 */
    private fun samplePdf(vararg pages: String): ByteArray {
        val objs = mutableListOf<String>()
        val kids = pages.indices.joinToString(" ") { "${3 + it * 2} 0 R" }
        objs += "<< /Type /Catalog /Pages 2 0 R >>"
        objs += "<< /Type /Pages /Kids [$kids] /Count ${pages.size} >>"
        val font = 3 + pages.size * 2
        pages.forEachIndexed { i, text ->
            val stream = "BT /F1 18 Tf 72 720 Td ($text) Tj ET"
            objs += "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 $font 0 R >> >> /Contents ${4 + i * 2} 0 R >>"
            objs += "<< /Length ${stream.length} >>\nstream\n$stream\nendstream"
        }
        objs += "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"
        val out = StringBuilder("%PDF-1.4\n")
        val offsets = objs.mapIndexed { i, o -> out.length.also { out.append("${i + 1} 0 obj\n$o\nendobj\n") } }
        val xref = out.length
        out.append("xref\n0 ${objs.size + 1}\n0000000000 65535 f \n")
        offsets.forEach { out.append(String.format("%010d 00000 n \n", it)) }
        out.append("trailer\n<< /Size ${objs.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
        return out.toString().toByteArray(Charsets.US_ASCII)
    }

    @Test fun extractPdfGetsText() {
        File(SandboxDirs(context).workspace(WorkspaceKey.Conversation(ws)), "inbox/sample.pdf").apply { parentFile!!.mkdirs() }
            .writeBytes(samplePdf("Hello from Orbit page one", "Second page text"))
        val r = runScript("skills/documents", "scripts/extract_pdf.py", "inbox/sample.pdf")
        assertRan(r)
        assertTrue(r.toString(), r.s("output")!!.contains("--- page 1 ---\nHello from Orbit page one"))
        assertTrue(r.toString(), r.s("output")!!.contains("Second page text"))
        val meta = runScript("skills/documents", "scripts/extract_pdf.py", "inbox/sample.pdf", "--metadata")
        assertRan(meta)
        assertTrue(meta.toString(), meta.s("output")!!.contains("\"pages\": 2"))
    }
}
