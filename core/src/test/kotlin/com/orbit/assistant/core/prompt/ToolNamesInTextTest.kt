package com.orbit.assistant.core.prompt

import com.orbit.assistant.core.assembly.allTools
import com.orbit.assistant.core.assembly.knownToolNames
import com.orbit.assistant.core.assembly.knownTools
import com.orbit.assistant.core.assembly.legacyNames
import com.orbit.assistant.core.learn.knowledge.KnowledgeIndex
import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import com.orbit.assistant.core.tool.Verb
import org.junit.Test
import java.io.File

/**
 * \u968f App \u53d1\u5e03\u7684\u77e5\u8bc6\u3001\u6280\u80fd\u3001\u63d0\u793a\u8bcd\u91cc\u63d0\u5230\u7684\u5de5\u5177\u540d\u90fd\u5f97\u662f\u73b0\u5728\u767b\u8bb0\u7684:
 * \u5e26\u5c4f\u5e55\u524d\u7f00\u7684(phone_…\u3001web_…)\u3001\u6539\u540d\u524d\u7684\u65e7\u540d(browser_…\u3001launch_app \u4e00\u7c7b)\u3001\u53cd\u5f15\u53f7\u91cc\u7684\u65e7\u540d\u90fd\u7b97\u63d0\u5230\u5de5\u5177\u3002
 * \u4e5f\u5b88\u7740\u65e7\u540d\u5bf9\u7167\u8868:\u6bcf\u4e2a\u65e7\u540d\u90fd\u5bf9\u5f97\u4e0a\u73b0\u5728\u7684\u5de5\u5177\u3002
 */
class ToolNamesInTextTest {
    private val roots = listOf("src/main/resources/knowledge", "src/main/resources/skills", "src/main/resources/prompts").map(::File)
    private val known = knownToolNames() + com.orbit.assistant.core.orbit.CodeCoachTool.def.name
    private val legacy = legacyNames()
    private val prefixed = Regex("(?<![A-Za-z0-9_{.=&/-])(?:phone|web|browser)_[a-z0-9_]*[a-z0-9](?![A-Za-z0-9_])")
    private val word = Regex("(?<![A-Za-z0-9_`{.=&/-])[a-z][a-z0-9]*(?:_[a-z0-9]+)+(?![A-Za-z0-9_`}])")
    private val ticked = Regex("`([a-z][a-z0-9_]*)`")

    @Test fun everyToolMentionIsARegisteredTool() {
        val bad = mutableListOf<String>()
        for (root in roots) for (f in root.walkTopDown().filter { it.isFile && it.extension in setOf("md", "json") }) {
            val text = f.readText()
            val mentions = prefixed.findAll(text).map { it.value } +
                word.findAll(text).map { it.value }.filter { legacy.replacements(it).isNotEmpty() } +
                ticked.findAll(text).map { it.groupValues[1] }.filter { legacy.replacements(it).isNotEmpty() }
            mentions.filter { it !in known }.distinct().forEach { bad += "${f.path}: $it" }
        }
        assertTrue("tool names that are not registered:\n" + bad.joinToString("\n"), bad.isEmpty())
    }

    /**
     * \u77e5\u8bc6\u548c\u6280\u80fd\u91cc\u53eb\u6a21\u578b\u53bb\u8dd1\u7684\u4e1c\u897f\u90fd\u5f97\u771f\u6709:\u811a\u672c\u8def\u5f84(`scripts/x.py`\u3001`sites/a.b/scripts/x.py`\u3001\u5355\u5199\u6587\u4ef6\u540d `x.py`)
     * \u8981\u5bf9\u5f97\u4e0a\u6e05\u5355\u91cc\u6807\u4e3a\u53ef\u8fd0\u884c\u7684\u811a\u672c;\u5f53\u6210\u547d\u4ee4\u6765\u7528\u7684\u6807\u8bc6\u7b26(\u53cd\u5f15\u53f7\u91cc\u7684 `a_b` \u524d\u540e\u662f\u300c\u7528 / \u8fd0\u884c / \u8c03\u7528 / command / \u811a\u672c\u300d\u8fd9\u7c7b\u8bf4\u6cd5,
     * \u6216\u5199\u6210 `a_b(` \u8c03\u7528\u7684\u6837\u5b50)\u8981\u662f\u767b\u8bb0\u7684\u5de5\u5177\u3001\u5de5\u5177\u7684\u53c2\u6570\u6216\u5934\u90e8\u7684\u952e\u3002
     */
    @Test fun everyCommandMentionExists() {
        val bad = commandMentions(File("src/main/resources"))
        assertTrue("commands or scripts that do not exist:\n" + bad.joinToString("\n"), bad.isEmpty())
    }

    private fun commandMentions(resources: File): List<String> {
        val runnable = GuideCatalog.loadBundled().runnableScripts()
        val byFileName = runnable.map { it.substringAfterLast('/') }.toSet()
        val allowed = known + allTools().flatMap { it.def.props.keys } + KnowledgeIndex.KEYS
        val bad = mutableListOf<String>()
        for (dir in listOf("knowledge", "skills")) for (f in File(resources, dir).walkTopDown().filter { it.isFile && it.extension == "md" }) {
            val rel = f.relativeTo(resources).invariantSeparatorsPath
            // \u6761\u76ee\u76ee\u5f55,\u548c run_bundled_script \u7684 skill \u53c2\u6570\u540c\u4e00\u5199\u6cd5:skills/documents\u3001skills/documents
            val entry = rel.removePrefix("knowledge/").split('/').take(2).joinToString("/")
            val text = f.readText()
            for (m in scriptPath.findAll(text)) {
                val path = m.value.removePrefix("/opt/orbit/skills/").let { if (it.startsWith("scripts/")) "$entry/$it" else it }
                if (path !in runnable) bad += "$rel: ${m.value}"
            }
            scriptFile.findAll(text).map { it.value }.filter { it !in byFileName }.forEach { bad += "$rel: $it" }
            for (m in tickedIdentifier.findAll(text)) {
                val name = m.groupValues[1]
                if (name in allowed) continue
                val before = text.substring(maxOf(0, m.range.first - 16), m.range.first).split('\n', '\u3002', '\uff1b', ';').last()
                val after = text.substring(m.range.last + 1, minOf(text.length, m.range.last + 9))
                if (callBefore.containsMatchIn(before) || callAfter.containsMatchIn(after)) bad += "$rel: $name"
            }
            called.findAll(text).map { it.groupValues[1] }.filter { it !in known }.forEach { bad += "$rel: $it(" }
        }
        return bad.distinct()
    }

    private val scriptPath = Regex("[A-Za-z0-9_./-]*scripts/[A-Za-z0-9_./-]+\\.(?:py|mjs|js|sh|ts)(?![A-Za-z0-9_])")
    private val scriptFile = Regex("(?<![A-Za-z0-9_./-])[a-z0-9_-]+\\.(?:py|mjs|sh)(?![A-Za-z0-9_])")
    private val tickedIdentifier = Regex("`([a-z][a-z0-9]*(?:_[a-z0-9]+)+)`")
    private val callBefore = Regex("\u7528|\u8dd1|\u8c03\u7528|\u8fd0\u884c|\u6267\u884c|\u901a\u8fc7|\u547d\u4ee4|\u811a\u672c|\u5de5\u5177|\\b(?:run|call|invoke|via|command|script|tool)s?\\b", RegexOption.IGNORE_CASE)
    private val callAfter = Regex("^(?:\\(|\\s*\u7684?(?:\u5de5\u5177|\u547d\u4ee4|\u811a\u672c)|\\s*(?:command|script|tool)s?\\b)", RegexOption.IGNORE_CASE)
    private val called = Regex("(?<![A-Za-z0-9_.`])([a-z][a-z0-9]*(?:_[a-z0-9]+)+)\\(")

    @Test fun legacyTableFollowsTheRule() {
        assertEquals(listOf("phone_tap", "web_tap"), legacy.replacements("tap"))
        assertEquals(listOf("phone_launch_app"), legacy.replacements("launch_app"))
        assertEquals(listOf("web_navigate"), legacy.replacements("browser_navigate"))
        assertEquals(listOf("web_wait_for"), legacy.replacements("browser_wait"))
        // \u540d\u5b57\u6ca1\u53d8\u7684\u4e0d\u5728\u8868\u91cc
        assertTrue(legacy.replacements("finish").isEmpty() && legacy.replacements("run_command").isEmpty())
        // \u6bcf\u4e2a\u65e7\u540d\u90fd\u5bf9\u5f97\u4e0a\u73b0\u5728\u7684\u5de5\u5177,\u540c\u4e00\u4e2a\u65e7\u540d\u5bf9\u4e0a\u7684\u5de5\u5177\u505a\u540c\u4e00\u4ef6\u4e8b;\u62c6\u6210\u77e5\u8bc6\u3001\u6280\u80fd\u4e24\u4e2a\u7684\u9664\u5916
        val split = setOf(setOf(Verb.KnowledgeSearch, Verb.SkillSearch), setOf(Verb.KnowledgeRead, Verb.SkillRead))
        for (old in legacy.names) {
            val now = legacy.replacements(old)
            assertTrue(old, now.isNotEmpty() && now.all { it in known })
            val verbs = now.map { knownTools().verb(it) }.toSet()
            assertTrue(old, verbs.size == 1 || verbs in split)
        }
    }

    @Test fun rewriteChangesOnlyToolMentions() {
        assertEquals("\u7528 `phone_launch_app` \u6253\u5f00,\u518d `phone_tap` / `web_tap` \u6309\u94ae;tap \u4e00\u4e0b", legacy.rewrite("\u7528 `launch_app` \u6253\u5f00,\u518d `tap` \u6309\u94ae;tap \u4e00\u4e0b"))
        assertEquals("\u5148 web_navigate \u518d phone_type_text / web_type_text", legacy.rewrite("\u5148 browser_navigate \u518d type_text"))
        assertEquals("not_a_tool \u4e0e phone_tap \u4e0d\u52a8", legacy.rewrite("not_a_tool \u4e0e phone_tap \u4e0d\u52a8"))
    }
}
