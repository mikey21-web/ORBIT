package com.orbit.assistant.core.script

/**
 * \u6a21\u578b\u6216\u7ad9\u70b9\u547d\u4ee4\u5199\u7684 JS \u6e90\u7801\u7684\u8bcd\u6cd5\u68c0\u67e5\u3002
 *
 * [usesImport]:\u5b57\u7b26\u4e32\u3001\u6ce8\u91ca\u3001\u6b63\u5219\u5b57\u9762\u91cf\u4e4b\u5916\u6709\u6ca1\u6709 `import` \u8fd9\u4e2a\u8bcd(\u52a8\u6001 import \u4f1a\u5728\u5168\u5c40\u4f5c\u7528\u57df\u91cc\u8dd1\u6a21\u5757,\u7ed5\u5f00\u53ea\u8bfb\u5305\u88c5)\u3002
 * `/` \u662f\u9664\u53f7\u8fd8\u662f\u6b63\u5219\u7684\u5f00\u5934,\u6709\u65f6\u53ea\u770b\u8bcd\u6cd5\u5206\u4e0d\u6e05(`)`\u3001`}`\u3001`++` \u4e4b\u540e,\u4ee5\u53ca of/yield/await \u8fd9\u7c7b\u65e2\u53ef\u80fd\u662f\u5173\u952e\u5b57\u4e5f\u53ef\u80fd\u662f\u53d8\u91cf\u540d\u7684\u8bcd\u4e4b\u540e):
 * \u8fd9\u65f6\u4e24\u79cd\u8bfb\u6cd5\u90fd\u8d70\u4e00\u904d,\u4efb\u4f55\u4e00\u79cd\u8bfb\u6cd5\u5728\u4ee3\u7801\u91cc\u8bfb\u5230 import \u90fd\u7b97\u6709\u3002\u8bfb\u6cd5\u6309 (\u4f4d\u7f6e, `/` \u7684\u8bfb\u6cd5, \u62ec\u53f7\u6808) \u53bb\u91cd,\u4e0d\u4f1a\u6210\u500d\u589e\u957f;
 * \u8bfb\u4e0d\u901a\u7684\u8bfb\u6cd5(\u6b63\u5219\u6216\u5b57\u7b26\u4e32\u6ca1\u5408\u4e0a\u5c31\u5230\u884c\u5c3e)\u4f5c\u5e9f\u3002\u5b81\u53ef\u8bef\u62e6,\u4e0d\u6f0f\u3002
 */
object JsSource {
    private enum class Slash { Regex, Divide, Both }

    private data class State(val pos: Int, val slash: Slash, val stack: List<Char>)

    /** \u4e4b\u540e\u7684 `/` \u4e00\u5b9a\u662f\u6b63\u5219\u5f00\u5934\u7684\u5173\u952e\u5b57\u3002 */
    private val BEFORE_EXPRESSION = setOf("return", "typeof", "instanceof", "in", "new", "delete", "void", "throw", "case", "do", "else")
    /** \u53ef\u80fd\u662f\u5173\u952e\u5b57\u4e5f\u53ef\u80fd\u662f\u53d8\u91cf\u540d\u7684\u8bcd:\u4e4b\u540e\u7684 `/` \u4e24\u79cd\u8bfb\u6cd5\u90fd\u8d70\u3002 */
    private val EITHER = setOf("of", "yield", "await", "let", "async", "get", "set", "static")

    fun usesImport(code: String): Boolean {
        val seen = HashSet<State>()
        val work = ArrayDeque<State>()
        work += State(0, Slash.Regex, emptyList())
        while (work.isNotEmpty()) {
            val s = work.removeLast()
            if (!seen.add(s)) continue
            if (Lexer(code, s) { work += it }.run()) return true
        }
        return false
    }

    /** \u4ece [start] \u8d77\u8bfb\u4e00\u6761\u8bfb\u6cd5,\u9047\u5230\u4e24\u53ef\u7684 `/` \u5c31\u628a\u4e24\u79cd\u8bfb\u6cd5\u4ea4\u7ed9 [fork] \u5e76\u505c\u4e0b\u3002\u8bfb\u5230 import \u8fd4\u56de true\u3002 */
    private class Lexer(private val code: String, start: State, private val fork: (State) -> Unit) {
        private var i = start.pos
        private var slash = start.slash
        private val stack = start.stack.toMutableList()
        private val n = code.length

        fun run(): Boolean {
            while (i < n) {
                val c = code[i]
                when {
                    c.isWhitespace() -> i++
                    c == '/' && peek(1) == '/' -> { while (i < n && !lineEnd(code[i])) i++ }
                    c == '/' && peek(1) == '*' -> { val e = code.indexOf("*/", i + 2); i = if (e < 0) n else e + 2 }
                    c == '/' -> when (slash) {
                        Slash.Divide -> { i++; slash = Slash.Regex }
                        Slash.Regex -> { if (!regex()) return false }
                        Slash.Both -> {
                            fork(State(i, Slash.Regex, stack.toList()))
                            fork(State(i, Slash.Divide, stack.toList()))
                            return false
                        }
                    }
                    c == '\'' || c == '"' -> { if (!string(c)) return false; slash = Slash.Divide }
                    c == '`' -> { i++; if (!template()) return false }
                    c == '{' -> { stack += '{'; i++; slash = Slash.Regex }
                    c == '}' -> {
                        i++
                        if (stack.lastOrNull() == '`') { stack.removeAt(stack.lastIndex); if (!template()) return false }
                        else { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex); slash = Slash.Both }
                    }
                    c == ')' -> { i++; slash = Slash.Both }
                    c == ']' -> { i++; slash = Slash.Divide }
                    (c == '+' || c == '-') && peek(1) == c -> { i += 2; slash = Slash.Both }
                    c.isDigit() || (c == '.' && peek(1)?.isDigit() == true) -> { while (i < n && (code[i].isLetterOrDigit() || code[i] == '.' || code[i] == '_')) i++; slash = Slash.Divide }
                    identStart(c) -> {
                        val word = word()
                        if (word == "import") return true
                        slash = when (word) {
                            in BEFORE_EXPRESSION -> Slash.Regex
                            in EITHER -> Slash.Both
                            else -> Slash.Divide
                        }
                    }
                    else -> { i++; slash = Slash.Regex }
                }
            }
            return false
        }

        private fun peek(k: Int): Char? = code.getOrNull(i + k)
        private fun lineEnd(c: Char) = c == '\n' || c == '\r' || c == ' ' || c == ' '
        private fun identStart(c: Char) = c == '$' || c == '_' || c == '\\' || c.isLetter()
        private fun identPart(c: Char) = identStart(c) || c.isDigit() || c == '‌' || c == '‍'

        /** \u4e00\u4e2a\u6807\u8bc6\u7b26;`\uXXXX`\u3001`\u{…}` \u8f6c\u4e49\u89e3\u5f00\u540e\u518d\u6bd4\u3002 */
        private fun word(): String {
            val out = StringBuilder()
            while (i < n && identPart(code[i])) {
                if (code[i] == '\\' && peek(1) == 'u') {
                    val braced = peek(2) == '{'
                    val from = i + if (braced) 3 else 2
                    val to = if (braced) code.indexOf('}', from).takeIf { it > 0 } ?: n else minOf(from + 4, n)
                    code.substring(from, to).toIntOrNull(16)?.let { out.appendCodePoint(it) }
                    i = if (braced) minOf(to + 1, n) else to
                } else out.append(code[i++])
            }
            return out.toString()
        }

        /** \u5b57\u7b26\u4e32\u5b57\u9762\u91cf;\u5230\u884c\u5c3e\u8fd8\u6ca1\u5408\u4e0a(\u4e14\u4e0d\u662f\u7eed\u884c)\u4e3a false\u3002 */
        private fun string(q: Char): Boolean {
            i++
            while (i < n) {
                val c = code[i]
                when {
                    c == '\\' -> i += 2
                    c == q -> { i++; return true }
                    lineEnd(c) -> return false
                    else -> i++
                }
            }
            return false
        }

        /** \u6a21\u677f\u5b57\u7b26\u4e32\u7684\u6587\u5b57\u90e8\u5206,\u4ece\u5f53\u524d\u4f4d\u7f6e\u8bfb\u5230\u53cd\u5f15\u53f7(\u7ed3\u675f)\u6216 `${`(\u538b\u6808,\u56de\u5230\u4ee3\u7801)\u3002 */
        private fun template(): Boolean {
            while (i < n) {
                val c = code[i]
                when {
                    c == '\\' -> i += 2
                    c == '`' -> { i++; slash = Slash.Divide; return true }
                    c == '$' && peek(1) == '{' -> { stack += '`'; i += 2; slash = Slash.Regex; return true }
                    else -> i++
                }
            }
            return false
        }

        /** \u6b63\u5219\u5b57\u9762\u91cf(\u542b\u5b57\u7b26\u7c7b\u91cc\u7684 `/`)\u548c\u6807\u5fd7;\u5230\u884c\u5c3e\u8fd8\u6ca1\u5408\u4e0a\u4e3a false\u3002 */
        private fun regex(): Boolean {
            i++
            var inClass = false
            while (i < n) {
                val c = code[i]
                when {
                    lineEnd(c) -> return false
                    c == '\\' -> i += 2
                    c == '[' -> { inClass = true; i++ }
                    c == ']' -> { inClass = false; i++ }
                    c == '/' && !inClass -> {
                        i++
                        while (i < n && identPart(code[i])) i++
                        slash = Slash.Divide
                        return true
                    }
                    else -> i++
                }
            }
            return false
        }
    }
}
