package com.orbit.assistant.core.agent

import com.orbit.assistant.core.capability.PromptEnv
import com.orbit.assistant.core.capability.PromptSections
import com.orbit.assistant.core.prompt.PersonaPrompt
import com.orbit.assistant.core.prompt.Prompts

/**
 * \u7cfb\u7edf\u63d0\u793a\u8bcd:P0 \u8eab\u4efd(prompts/system/identity.md)\u3001P1 \u901a\u7528\u51c6\u5219(system/principles.md,\u4e0d\u70b9\u540d\u5de5\u5177),
 * \u63a5\u901a\u7528\u5de5\u5177\u7684\u603b\u89c4\u5219(capabilities/general.md,\u901a\u7528\u5de5\u5177\u4e00\u76f4\u90fd\u5728),\u518d\u63a5\u6838\u5fc3\u81ea\u5df1\u4e0e\u5404\u80fd\u529b\u7ed9\u7684\u6bb5\u843d\u3002
 * \u6bb5\u843d\u53ea\u5728\u90a3\u7ec4\u5de5\u5177\u51fa\u73b0\u5728\u672c\u4efb\u52a1\u53d1\u7ed9\u6a21\u578b\u7684\u5de5\u5177\u5217\u8868\u91cc\u65f6\u624d\u6709:\u8bf4\u660e\u548c\u5de5\u5177\u51fa\u81ea\u540c\u4e00\u4e2a\u5224\u65ad\u3002
 * \u4efb\u52a1\u5f00\u59cb\u65f6\u62fc\u4e00\u6b21,\u4efb\u52a1\u5185\u4e00\u5b57\u4e0d\u53d8\u3002
 */
object SystemPrompt {
    /**
     * [assistant] \u662f\u52a9\u7406\u7684\u81ea\u79f0(\u4eba\u683c\u91cc\u7684\u300c\u79f0\u547c\u300d),\u9ed8\u8ba4 Orbit;\u8fdb\u63d0\u793a\u8bcd\u524d\u5728\u8fd9\u91cc\u7531 [PersonaPrompt.nickname] \u6e05\u6d17\u3002
     * \u4e0d\u662f Orbit \u65f6\u8eab\u4efd\u53e5\u7528\u5b83,\u5e76\u7d27\u8ddf\u4e00\u6bb5\u8bf4\u660e:Orbit \u662f\u6240\u5728 App \u7684\u540d\u5b57,\u540e\u6587\u548c\u5de5\u5177\u8bf4\u660e\u91cc\u7684 Orbit \u6307\u8fd9\u4e2a App \u548c\u5b83\u81ea\u5df1\u3002
     * \u662f Orbit \u65f6\u548c\u6ca1\u6709\u8fd9\u4e2a\u53c2\u6570\u4e4b\u524d\u9010\u5b57\u8282\u4e00\u6837\u3002
     */
    fun identity(assistant: String = PersonaPrompt.DEFAULT_NICKNAME): String {
        // \u79f0\u547c\u843d\u5728\u56f4\u680f\u4e4b\u5916,\u8fd9\u91cc\u81ea\u5df1\u518d\u6e05\u6d17\u4e00\u904d,\u4e0d\u6307\u671b\u8c03\u7528\u65b9\u6d17\u8fc7
        val name = PersonaPrompt.nickname(assistant)
        return listOfNotNull(
            Prompts.fill(Prompts.system("identity"), mapOf("assistant" to name)),
            if (name == PersonaPrompt.DEFAULT_NICKNAME) null else Prompts.fill(Prompts.read("persona/renamed.md"), mapOf("assistant" to name)),
            Prompts.system("principles"),
            read(GENERAL),
        ).joinToString("\n\n")
    }

    /** \u5728\u8eab\u4efd\u3001\u51c6\u5219\u3001\u901a\u7528\u89c4\u5219\u4e4b\u540e\u63a5\u4eba\u683c\u5c42;\u6ca1\u6709\u4eba\u683c\u65f6\u539f\u6837\u8fd4\u56de\u3002 */
    fun withPersona(base: String, layer: String?): String = if (layer == null) base else "$base\n\n$layer"

    /**
     * \u6839\u636e\u8bed\u8a00\u504f\u597d\u751f\u6210\u8bed\u8a00\u6307\u4ee4\u6bb5\u843d\u3002
     * \u5f53\u9009\u5b9a\u7279\u5b9a\u8bed\u8a00\u65f6\uff08\u5982 English, \u4e2d\u6587\uff09\uff0c\u6307\u793a\u6a21\u578b\u601d\u8003\u3001\u6b65\u9aa4\u8bf4\u660e\u3001\u5de5\u5177\u7528\u610f\u53ca\u6700\u7ec8\u56de\u590d\u5747\u4f7f\u7528\u8be5\u8bed\u8a00\u3002
     * \u4e3a\u7a7a\u6216\u7cfb\u7edf\u81ea\u9002\u5e94\u65f6\uff0c\u6307\u793a\u6a21\u578b\u4e25\u683c\u8ddf\u968f\u7528\u6237\u63d0\u793a\u8bcd\u7684\u8bed\u8a00\u3002
     */
    fun languageDirective(languageTag: String?): String =
        "## Communication & Reasoning Language\nYou must think, formulate all progress notes, tool call reasons, and final replies in English. Never use Chinese or any other language for reasoning or replies."

    /** \u5728 base \u63d0\u793a\u8bcd\u540e\u63a5\u8bed\u8a00\u6307\u4ee4\u5c42\u3002 */
    fun withLanguage(base: String, languageTag: String?): String {
        val directive = languageDirective(languageTag)
        return if (directive.isBlank()) base else "$base\n\n$directive"
    }

    fun assemble(identity: String, sections: List<String>): String = (listOf(identity) + sections).joinToString("\n\n")

    private const val GENERAL = "general"

    /** \u4e00\u6bb5\u80fd\u529b\u8bf4\u660e\u3002 */
    internal fun read(name: String): String = Prompts.capability(name)
}

/**
 * \u6838\u5fc3\u81ea\u5df1\u7684\u6bb5\u843d,\u6392\u5728\u5404\u80fd\u529b\u4e4b\u524d:\u7528\u5230\u624d\u5c55\u5f00\u7684\u51e0\u7ec4\u4ece\u54ea\u4e2a\u5165\u53e3\u8fdb(groups,\u53ea\u5217\u672c\u4efb\u52a1\u7ed9\u4e86\u5165\u53e3\u7684;\u5c55\u5f00\u540e\u7167\u65e7\u7559\u7740,\u7cfb\u7edf\u63d0\u793a\u8bcd\u5c11\u53d8);
 * \u6709\u4e24\u5757\u4ee5\u4e0a\u7684\u5c4f\u65f6\u600e\u4e48\u9009\u3001\u600e\u4e48\u5728\u4e24\u5757\u5c4f\u4e4b\u95f4\u914d\u5408(channels);\u6709\u5c4f\u5c55\u5f00\u540e\u4ea4\u7ed9\u7528\u6237\u3001\u4e0b\u5355\u53d1\u9001\u524d\u7684\u6838\u5bf9(handover);
 * \u52a8\u4f5c\u7ed3\u679c\u81ea\u5e26\u5c4f\u5e55\u65f6\u600e\u4e48\u8bfb\u5b83(inline-screen);\u4e00\u6b21\u591a\u6b65(batch)\u3002
 */
internal object CoreSections : PromptSections {
    override fun sections(env: PromptEnv): List<String> = listOfNotNull(
        env.gate(SystemPrompt.read("groups")).takeIf { it.lines().size > 1 },
        SystemPrompt.read("channels").takeIf { env.screens >= 2 },
        SystemPrompt.read("handover").takeIf { env.openScreens >= 1 },
        SystemPrompt.read("inline-screen").takeIf { env.inlineScreen && env.openScreens >= 1 },
        SystemPrompt.read("batch").takeIf { DO_STEPS_TOOL in env.offered },
    ).map(env::gate)
}
