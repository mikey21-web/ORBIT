package com.orbit.assistant.core.prompt

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * \u5b89\u5353\u7684\u6b63\u5219\u5f15\u64ce\u6bd4\u7535\u8111\u4e0a\u7684 Java \u4e25:\u6ca1\u8f6c\u4e49\u7684 `{`\u3001`}`(\u4e0d\u662f {n}\u3001{n,m} \u8fd9\u7c7b\u6b21\u6570)\u5728\u7535\u8111\u4e0a\u80fd\u7f16\u8bd1,
 * \u88c5\u5230\u624b\u673a\u4e0a\u4e00\u52a0\u8f7d\u5c31\u629b\u9519\u3002\u8fd9\u91cc\u626b\u6e90\u7801\u91cc\u6240\u6709\u5199\u6b7b\u7684\u6b63\u5219\u5b57\u9762\u91cf,\u628a\u8fd9\u4e00\u7c7b\u6321\u5728\u7535\u8111\u4e0a\u3002
 */
class RegexPortabilityTest {
    private val roots = listOf(File("src/main/kotlin"), File("../app/src/main/java"))
    // \u53ea\u770b\u7d27\u8ddf\u5728\u8c03\u7528\u62ec\u53f7\u540e\u7684\u90a3\u4e2a\u5b57\u9762\u91cf;\u4e09\u5f15\u53f7\u539f\u6837,\u666e\u901a\u5b57\u7b26\u4e32\u6309 Kotlin \u8f6c\u4e49\u8fd8\u539f
    private val call = Regex("""(?:Regex|Pattern\.compile)\(\s*(\"\"\"[\s\S]*?\"\"\"|"(?:[^"\\]|\\.)*")""")
    private val toRegex = Regex("""("(?:[^"\\]|\\.)*")\.toRegex\(""")

    @Test
    fun literalPatternsHaveNoBareBraces() {
        val offenders = roots.filter { it.isDirectory }.flatMap { root ->
            root.walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { f ->
                f.readLines().mapIndexedNotNull { i, line ->
                    val t = line.trim()
                    if (t.startsWith("//") || t.startsWith("*")) return@mapIndexedNotNull null
                    (call.findAll(line) + toRegex.findAll(line)).map { pattern(it.groupValues[1]) }
                        .firstOrNull { hasBareBrace(it) }
                        ?.let { "${f.path}:${i + 1}: $it" }
                }.toList()
            }
        }
        assertTrue("\u6b63\u5219\u91cc\u6709\u6ca1\u8f6c\u4e49\u7684\u82b1\u62ec\u53f7,\u5b89\u5353\u4e0a\u4f1a\u7f16\u8bd1\u5931\u8d25:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun detectorCatchesTheClass() {
        assertTrue(hasBareBrace("""\{\{([a-z0-9_]+)}}"""))
        assertTrue(hasBareBrace("""\{\d+}"""))
        assertTrue(!hasBareBrace("""\{\{([a-z0-9_]+)\}\}"""))
        assertTrue(!hasBareBrace("""\p{L}{1,8}\s{2}[{}]"""))
    }

    private fun pattern(lit: String) =
        if (lit.startsWith("\"\"\"")) lit.removeSurrounding("\"\"\"")
        else lit.removeSurrounding("\"").replace("\\\\", "\u0000").replace("\\\"", "\"").replace("\u0000", "\\")

    /** \u53bb\u6389\u8f6c\u4e49\u7684\u82b1\u62ec\u53f7\u3001\p{…} \u8fd9\u7c7b\u5c5e\u6027\u3001[…] \u5b57\u7b26\u7ec4\u548c {n}/{n,}/{n,m} \u6b21\u6570\u540e,\u8fd8\u5269\u82b1\u62ec\u53f7\u5c31\u7b97\u3002 */
    private fun hasBareBrace(pattern: String): Boolean {
        var p = pattern.replace(Regex("""\$\{[^}]*\}"""), "")
        p = p.replace(Regex("""\\[pP]\{[A-Za-z_=]+\}"""), "")
        p = p.replace(Regex("""\\[{}\\]"""), "")
        p = p.replace(Regex("""\[(?:\\.|[^\]])*]"""), "")
        p = p.replace(Regex("""\{\d+(,\d*)?}"""), "")
        return '{' in p || '}' in p
    }
}
