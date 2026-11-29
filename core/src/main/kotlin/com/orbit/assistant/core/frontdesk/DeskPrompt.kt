package com.orbit.assistant.core.frontdesk

import com.orbit.assistant.core.prompt.PersonaPrompt
import com.orbit.assistant.core.prompt.Prompts

/**
 * \u524d\u53f0\u7528\u7684\u4eba\u683c,\u548c\u540e\u53f0\u4efb\u52a1\u540c\u4e00\u5957:[assistant] \u662f\u52a9\u7406\u7684\u79f0\u547c(\u9ed8\u8ba4 Orbit),[layer] \u662f\u62fc\u597d\u7684\u4eba\u683c\u5c42
 * ([PersonaPrompt.layer],\u6ca1\u9009\u4eba\u683c\u6216\u5168\u9ed8\u8ba4\u65f6\u4e3a null)\u3002
 */
data class DeskPersona(val assistant: String = PersonaPrompt.DEFAULT_NICKNAME, val layer: String? = null)

/**
 * \u524d\u53f0\u7684\u7cfb\u7edf\u63d0\u793a\u8bcd:\u548c\u7528\u6237\u672c\u4eba\u8bf4\u8bdd\u4e00\u4efd,\u5728\u7535\u8bdd\u91cc\u66ff\u4e3b\u4eba\u8bf4\u8bdd\u4e00\u4efd\u3002
 * \u53e3\u8bed\u573a\u666f(\u8bed\u97f3\u901a\u8bdd\u3001\u7535\u8bdd)\u5728\u6700\u524d\u9762\u52a0 [LlmBrain.SPOKEN_STYLE];
 * \u7535\u8bdd\u7248\u628a\u672c\u6b21\u4efb\u52a1\u7b80\u62a5\u548c\u901a\u8bdd\u89c4\u5219\u539f\u6837\u586b\u8fdb\u53bb,\u91cc\u9762\u5373\u4f7f\u5e26 {{…}} \u4e5f\u6309\u539f\u6587\u4fdd\u7559\u3002
 */
object DeskPrompt {
    /**
     * \u548c\u7528\u6237\u672c\u4eba\u8bf4\u8bdd\u7684\u524d\u53f0\u63d0\u793a\u8bcd;[spoken] \u4e3a\u771f\u65f6\u8981\u6c42\u6309\u6717\u8bfb\u7684\u65b9\u5f0f\u5199\u56de\u590d\u3002\u5206\u5c42\u548c\u540e\u53f0\u4e00\u6837:
     * \u89d2\u8272\u8bf4\u660e(\u79f0\u547c\u8fdb\u7b2c\u4e00\u53e5)→ \u6539\u4e86\u79f0\u547c\u65f6\u7684\u8bf4\u660e(`persona/renamed.md`)→ \u4eba\u683c\u5c42\u3002
     * \u540c\u4e00\u5957\u4eba\u683c\u9010\u5b57\u8282\u4e00\u6837;\u9ed8\u8ba4\u4eba\u683c\u65f6\u6ca1\u6709\u540e\u4e24\u5c42\u3002
     */
    fun user(spoken: Boolean, persona: DeskPersona = DeskPersona()): String {
        // \u79f0\u547c\u843d\u5728\u4eba\u683c\u56f4\u680f\u4e4b\u5916,\u8fd9\u91cc\u81ea\u5df1\u518d\u6e05\u6d17\u4e00\u904d,\u4e0d\u6307\u671b\u8c03\u7528\u65b9\u6d17\u8fc7
        val name = PersonaPrompt.nickname(persona.assistant)
        val body = listOfNotNull(
            Prompts.fill(Prompts.role("front_desk"), mapOf("assistant" to name)),
            if (name == PersonaPrompt.DEFAULT_NICKNAME) null else Prompts.fill(Prompts.read("persona/renamed.md"), mapOf("assistant" to name)),
            persona.layer,
        ).joinToString("\n\n")
        return if (spoken) LlmBrain.SPOKEN_STYLE + "\n\n" + body else body
    }

    /** \u7535\u8bdd\u91cc\u7684\u524d\u53f0\u63d0\u793a\u8bcd:[brief] \u662f\u8fd9\u901a\u7535\u8bdd\u7684\u4efb\u52a1\u7b80\u62a5,[policy] \u662f\u901a\u8bdd\u89c4\u5219,\u90fd\u9010\u5b57\u586b\u5165\u3002 */
    fun phone(brief: String, policy: String): String =
        LlmBrain.SPOKEN_STYLE + "\n\n" +
            Prompts.fill(Prompts.role("front_desk_phone"), mapOf("brief" to brief, "policy" to policy))
}
