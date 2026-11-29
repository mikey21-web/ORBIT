package com.orbit.assistant.core.testing

import com.orbit.assistant.core.model.ToolSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import java.io.File
import java.security.MessageDigest

/**
 * \u63d0\u793a\u8bcd\u8868\u9762\u7684\u91d1\u6837:\u5168\u6587\u5199\u51fa(\u4e0d\u662f\u6458\u8981),\u5ba1\u6539\u52a8\u65f6\u76f4\u63a5\u770b\u5f97\u5230\u5dee\u5728\u54ea\u3002
 * \u91d1\u6837\u5728 core/src/test/resources/prompt-surface/;\u91cd\u65b0\u751f\u6210:
 *   ./gradlew :core:test --tests '*PromptSurface*' -PupdateSnapshots
 */
object PromptSurface {
    private val dir = File(System.getProperty("orbit.promptSurfaceDir") ?: "src/test/resources/prompt-surface")
    private val update = System.getProperty("orbit.updateSnapshots") == "true"

    fun check(name: String, actual: String) {
        val file = File(dir, "$name.txt")
        if (update) {
            file.parentFile.mkdirs()
            file.writeText(actual)
            return
        }
        if (!file.exists()) fail("\u6ca1\u6709\u91d1\u6837 ${file.path};\u7528 ./gradlew :core:test --tests '*PromptSurface*' -PupdateSnapshots \u751f\u6210")
        assertEquals("\u63d0\u793a\u8bcd\u8868\u9762 $name \u53d8\u4e86;\u786e\u8ba4\u662f\u6709\u610f\u7684\u6539\u52a8\u540e\u7528 -PupdateSnapshots \u91cd\u65b0\u751f\u6210", file.readText(), actual)
    }

    /** \u4e00\u79cd\u80fd\u529b\u7ec4\u5408:\u7cfb\u7edf\u63d0\u793a\u8bcd\u5168\u6587,\u518d\u5217\u53d1\u7ed9\u6a21\u578b\u7684\u5de5\u5177(\u540d\u5b57 + \u5b9a\u4e49\u6458\u8981,\u5b9a\u4e49\u5168\u6587\u5728 tools \u91cc)\u3002 */
    fun system(system: String, tools: List<ToolSpec>): String = buildString {
        appendLine(system)
        appendLine()
        appendLine("==== tools (${tools.size}) ====")
        tools.forEach { appendLine("${it.name} #${hash(spec(it))}") }
    }

    /** \u4e00\u6b21\u8bf7\u6c42\u7684\u5168\u8c8c:\u7cfb\u7edf\u63d0\u793a\u8bcd\u5168\u6587,\u518d\u6309\u53d1\u7ed9\u6a21\u578b\u7684\u987a\u5e8f\u5217\u6bcf\u4e2a\u5de5\u5177\u7684\u5b9a\u4e49\u5168\u6587\u3002 */
    fun layer(system: String, tools: List<ToolSpec>): String = buildString {
        appendLine(system)
        appendLine()
        appendLine("==== tools (${tools.size}) ====")
        tools.forEach { append(spec(it)); appendLine() }
    }

    fun tools(all: List<ToolSpec>): String = buildString {
        all.forEach { append(spec(it)); appendLine() }
    }

    private fun spec(t: ToolSpec) = "## ${t.name}\n${t.description}\n${t.parametersJsonSchema}\n"

    /** \u5185\u90e8\u89d2\u8272(\u6807\u51c6\u3001\u6838\u67e5\u3001\u63cf\u8ff0\u3001\u5b9a\u4f4d\u7b49)\u7684\u63d0\u793a\u8bcd\u5168\u6587\u3002 */
    fun roles(): String = buildString {
        for (name in ROLES) {
            appendLine("## $name")
            appendLine(role(name))
        }
    }

    private val ROLES = listOf("describe", "intent_gate", "task_stages", "locate", "memory_extract", "route_match", "skill_draft", "app_knowledge", "app_knowledge_input", "verifier", "stop_summary", "notice_triage", "notice_learn")

    private fun role(name: String): String =
        checkNotNull(PromptSurface::class.java.getResourceAsStream("/prompts/roles/$name.md")) { "missing role prompt $name" }
            .bufferedReader(Charsets.UTF_8).use { it.readText() }

    /** \u4e00\u7ec4\u300c\u6807\u7b7e → \u53d1\u7ed9\u6a21\u578b\u7684\u5b57\u300d\u9010\u6761\u5199\u51fa\u3002 */
    fun entries(items: List<Pair<String, String>>): String = buildString {
        items.forEach { (k, v) -> appendLine("### $k"); appendLine(v) }
    }

    fun hash(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8)).take(6).joinToString("") { "%02x".format(it) }
}
