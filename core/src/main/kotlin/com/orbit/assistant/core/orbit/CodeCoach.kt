package com.orbit.assistant.core.orbit

import com.orbit.assistant.core.prompt.Prompts
import com.orbit.assistant.core.tool.AgentTool
import com.orbit.assistant.core.tool.Args
import com.orbit.assistant.core.tool.Concurrency
import com.orbit.assistant.core.tool.Risk
import com.orbit.assistant.core.tool.ToolContext
import com.orbit.assistant.core.tool.ToolDef
import com.orbit.assistant.core.tool.ToolExecution
import com.orbit.assistant.core.tool.Verb
import com.orbit.assistant.core.tool.ok
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class CodeLine(val number: Int, val text: String, val plain: String)

data class CodeIssue(
    val line: Int,
    val token: String,
    val problem: String,
    val kidReason: String,
    val fix: String,
)

data class CodeCoachResult(
    val lines: List<CodeLine>,
    val issues: List<CodeIssue>,
    val guide: List<String>,
)

object CodeCoach {
    fun analyze(code: String, language: String = "python"): CodeCoachResult {
        val rawLines = code.replace("\r\n", "\n").lines()
        val lines = rawLines.mapIndexed { i, text -> CodeLine(i + 1, text, plain(text, language)) }
        val issues = mutableListOf<CodeIssue>()
        val stack = ArrayDeque<Char>()

        rawLines.forEachIndexed { i, raw ->
            val n = i + 1
            val trimmed = raw.trim()
            if (raw.contains('\t')) {
                issues += CodeIssue(n, "tab", "A tab is hiding here.",
                    "Tabs and spaces look the same but the computer counts them differently.",
                    "Use spaces only, two or four on every line.")
            }
            if (language == "python" && isBlock(trimmed) && !trimmed.endsWith(":")) {
                issues += CodeIssue(n, "colon", "This line forgot its colon.",
                    "A colon is the little door that opens the repeated or conditional block.",
                    "Add ':' at the end of the line.")
            }
            if (Regex("""\bif\s*\([^)]*(?<![=!<>])=(?!=)""").containsMatchIn(trimmed)) {
                issues += CodeIssue(n, "=", "This compares with one equals sign.",
                    "One equals sign means 'put this value in'. Comparison needs two.",
                    "Use '==' to ask if two things are equal.")
            }
            if (language == "python" && Regex("""\bif\s+[^=!<>]+\s*=\s*[^=]""").containsMatchIn(trimmed)) {
                issues += CodeIssue(n, "=", "This uses assignment inside a question.",
                    "The if line asks a question; assignment is an order.",
                    "Use '==' inside if.")
            }
            if (trimmed.contains("range(len(") && trimmed.contains("-1")) {
                issues += CodeIssue(n, "-1", "This may skip the last item.",
                    "range stops before the last number, so taking one more away can miss an item.",
                    "Use range(len(items)) unless you truly need to skip one.")
            }
            raw.forEach { ch ->
                when (ch) {
                    '(', '[', '{' -> stack.addLast(ch)
                    ')', ']', '}' -> if (stack.isEmpty() || !matches(stack.removeLast(), ch)) {
                        issues += CodeIssue(n, ch.toString(), "This closing bracket has no matching opening bracket.",
                            "Brackets must be opened and closed in pairs, like left and right hands.",
                            "Check the bracket before this one.")
                    }
                }
            }
        }
        if (stack.isNotEmpty()) {
            issues += CodeIssue(rawLines.size, stack.last().toString(), "A bracket was left open.",
                "The computer is still waiting for the other half of this pair.",
                "Add the matching closing bracket.")
        }

        val guide = mutableListOf<String>()
        issues.take(3).forEach { issue ->
            guide += "Line ${issue.line}: ${issue.problem}"
            guide += issue.token.split(Regex("(?<=.)(?=.)")).mapIndexed { index, ch ->
                "${index + 1}. Say and type '$ch'"
            }
            guide += "Then write: ${issue.fix}"
        }
        return CodeCoachResult(lines, issues, guide)
    }

    private fun isBlock(s: String): Boolean =
        listOf("if ", "for ", "while ", "def ", "class ", "else", "elif ", "try", "except").any {
            s.startsWith(it)
        }

    private fun matches(open: Char, close: Char): Boolean =
        (open == '(' && close == ')') || (open == '[' && close == ']') || (open == '{' && close == '}')

    private fun plain(line: String, language: String): String {
        val s = line.trim()
        if (s.isEmpty()) return "Blank line: a breathing space; the computer ignores it."
        if (s.startsWith("//") || s.startsWith("#")) return "A note for humans; the computer ignores it."
        return when {
            s.startsWith("if ") || s.startsWith("if(") -> "Ask a yes/no question; only the matching lines run."
            s.startsWith("for ") || s.startsWith("while ") -> "Repeat these lines again and again."
            s.startsWith("def ") || s.startsWith("fun ") || s.startsWith("function ") -> "Make a reusable recipe."
            s.startsWith("return ") -> "Send this answer back to whoever called the recipe."
            s.startsWith("print") || s.startsWith("console.") -> "Show this text to the user."
            s.contains("=") && !s.contains("==") -> "Put a value into a named box."
            language == "python" && s.startsWith("import ") -> "Bring in a tool kit from somewhere else."
            else -> "Do this step."
        }
    }
}

internal object CodeCoachTool : AgentTool {
    override val verb: Verb = Verb.Diagnose
    override val label: String = "Code interview coach"
    override val risk: Risk = Risk.Read
    override val concurrency: Concurrency = Concurrency.Serial
    override val def: ToolDef = ToolDef(
        "code_coach",
        Prompts.tool("code_coach"),
        mapOf(
            "code" to buildJsonObject {
                put("type", "string")
                put("description", "Code to inspect, with line breaks preserved.")
            },
            "language" to buildJsonObject {
                put("type", "string")
                put("description", "python, kotlin, java, javascript, or other.")
            },
            "mode" to buildJsonObject {
                put("type", "string")
                put("description", "explain, find_bug, or guide.")
            },
        ),
        listOf("code")
    )

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val code = a.str("code", max = 20_000)!!
        val language = a.str("language") ?: "python"
        val mode = a.str("mode") ?: "find_bug"
        val result = CodeCoach.analyze(code, language)
        return ok {
            put("mode", mode)
            put("lines", JsonArray(result.lines.map { line ->
                buildJsonObject {
                    put("number", line.number)
                    put("code", line.text)
                    put("plain", line.plain)
                }
            }))
            put("issues", JsonArray(result.issues.map { issue ->
                buildJsonObject {
                    put("line", issue.line)
                    put("token", issue.token)
                    put("problem", issue.problem)
                    put("kidReason", issue.kidReason)
                    put("fix", issue.fix)
                }
            }))
            put("guide", JsonArray(result.guide.map { buildJsonObject { put("step", it) } }))
        }
    }
}
