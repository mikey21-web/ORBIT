package com.orbit.assistant.core.testing

import com.orbit.assistant.core.agent.ContextBuilder
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.ToolSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import java.io.File
import java.security.MessageDigest

/**
 * \u300c\u6a21\u578b\u770b\u5230\u4e86\u4ec0\u4e48\u300d\u7684\u5feb\u7167:\u6bcf\u6b21\u8bf7\u6c42\u7684\u7cfb\u7edf\u63d0\u793a\u8bcd(\u6458\u8981)\u3001\u5de5\u5177\u5217\u8868\u3001\u9010\u6761\u6d88\u606f(\u89d2\u8272\u3001\u4e0a\u4e0b\u6587\u79cd\u7c7b\u4e0e\u6765\u6e90\u3001\u9996\u884c\u3001\u5168\u6587\u6458\u8981)\u3002
 * \u9996\u884c\u4fbf\u4e8e\u770b\u5dee\u5f02,\u6458\u8981\u4fdd\u8bc1\u4efb\u4f55\u4e00\u4e2a\u5b57\u53d8\u4e86\u90fd\u4f1a\u88ab\u53d1\u73b0\u3002\u7cfb\u7edf\u63d0\u793a\u8bcd\u548c\u5de5\u5177\u5217\u8868\u53ea\u5728\u53d8\u4e86\u65f6\u8bb0\u3002
 *
 * \u91d1\u6837\u6587\u4ef6\u5728 core/src/test/resources/loop-snapshots/;\u91cd\u65b0\u751f\u6210:
 *   ./gradlew :core:test --tests '*LoopScenarioTest' -PupdateSnapshots
 */
object LoopSnapshot {
    private val dir = File(System.getProperty("orbit.snapshotDir") ?: "src/test/resources/loop-snapshots")
    private val update = System.getProperty("orbit.updateSnapshots") == "true"

    /** \u548c\u91d1\u6837\u6bd4\u5bf9;\u5f00\u4e86\u91cd\u65b0\u751f\u6210\u5c31\u76f4\u63a5\u5199\u5165\u3002 */
    fun check(name: String, actual: String) {
        val file = File(dir, "$name.txt")
        if (update) {
            file.parentFile.mkdirs()
            file.writeText(actual)
            return
        }
        if (!file.exists()) fail("\u6ca1\u6709\u91d1\u6837 ${file.path};\u7528 ./gradlew :core:test --tests '*LoopScenarioTest' -PupdateSnapshots \u751f\u6210")
        assertEquals("\u5feb\u7167 $name \u53d8\u4e86;\u786e\u8ba4\u662f\u6709\u610f\u7684\u6539\u52a8\u540e\u7528 -PupdateSnapshots \u91cd\u65b0\u751f\u6210", file.readText(), actual)
    }

    /** \u4e00\u4e2a\u573a\u666f\u7684\u5feb\u7167:\u7ed3\u5c40,\u7136\u540e\u5404\u4e2a\u6a21\u578b(\u4e3b\u6a21\u578b\u3001\u8f85\u52a9\u89d2\u8272)\u6536\u5230\u7684\u8bf7\u6c42\u3002 */
    fun render(outcome: String, models: List<Pair<String, FakeChatModel>>): String = buildString {
        appendLine("outcome: " + outcome.replace("\n", "⏎"))
        for ((role, m) in models) {
            var system: String? = null
            var tools: List<ToolSpec>? = null
            var previous: List<Message> = emptyList()
            m.requests.forEachIndexed { i, r ->
                appendLine()
                appendLine("## $role #${i + 1}")
                if (r.system != system) {
                    appendLine("system: len=${r.system.length} #${hash(r.system)} | ${oneLine(r.system, 80)}")
                    system = r.system
                }
                if (r.tools != tools) {
                    appendLine("tools: #${hash(r.tools.joinToString("\n") { it.name + "\n" + it.description + "\n" + it.parametersJsonSchema })} ${r.toolNames}")
                    tools = r.tools
                }
                // \u548c\u4e0a\u4e00\u6b21\u8bf7\u6c42\u76f8\u540c\u7684\u5f00\u5934\u53ea\u8bb0\u6761\u6570:\u8bf7\u6c42\u524d\u7f00\u9010\u6b65\u53ea\u589e,\u53d8\u4e86(\u538b\u7f29\u3001\u88c1\u526a)\u5c31\u4f1a\u4ece\u53d8\u7684\u90a3\u6761\u8d77\u5168\u90e8\u5217\u51fa
                val same = r.messages.zip(previous).takeWhile { (a, b) -> a == b }.size
                if (same > 0) appendLine("… $same messages unchanged")
                r.messages.drop(same).forEach { append(message(it)) }
                previous = r.messages
            }
        }
    }

    private fun message(m: Message): String = buildString {
        appendLine("${m.role.name.lowercase()}:")
        for (p in m.parts) appendLine("  " + part(p))
    }

    private fun part(p: Part): String = when (p) {
        is Part.Text -> {
            val kind = ContextBuilder.kindOf(p.text)
            if (kind == null) "text #${hash(p.text)} | ${oneLine(p.text, 120)}"
            else {
                val source = p.text.substringAfter(" source=\"").substringBefore('"')
                val body = p.text.substringAfter(">\n")
                "ctx:${kind.wire} source=\"$source\" #${hash(p.text)} | ${oneLine(body, 120)}"
            }
        }
        is Part.Thinking -> "thinking #${hash(p.text)} | ${oneLine(p.text, 80)}"
        is Part.ToolCall -> "call ${p.id} ${p.name} ${oneLine(p.argsJson, 160)}" + (p.opaque?.let { " opaque" } ?: "")
        is Part.ToolResult -> "result ${p.callId}${if (p.isError) " error" else ""} #${hash(p.content)} | ${oneLine(p.content, 200)}"
        is Part.Image -> "image ${p.mime} ${p.width}x${p.height} shot=${p.screenshotId} #${hash(p.pngBase64)}"
    }

    private fun oneLine(s: String, max: Int): String {
        val first = s.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().trim()
        val more = s.trim().contains('\n')
        val clipped = if (first.length > max) first.take(max) + "…" else first
        return if (more && clipped == first) "$clipped ⏎…" else clipped
    }

    private fun hash(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8)).take(4).joinToString("") { "%02x".format(it) }
}
