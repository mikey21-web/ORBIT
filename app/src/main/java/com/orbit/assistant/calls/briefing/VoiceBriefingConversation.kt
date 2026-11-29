package com.orbit.assistant.calls.briefing

import com.orbit.assistant.calls.CallTaskBrief
import com.orbit.assistant.calls.VolcRealtimeEvent

/** Control is recognized only from a complete current owner turn, never model text. */
internal object VoiceBriefingAuthorization {
    const val PHRASE = "\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253"
    fun matches(event: VolcRealtimeEvent.UserTranscript): Boolean {
        if (!event.isFinal || !event.isCompleteFinal || !event.isCurrentTurn) return false
        // Ignore only ordinary whitespace and punctuation separating these two exact clauses.
        // Quotes, extra words, negation, conditional statements and quoted examples all fail closed.
        return event.text.trim().matches(Regex("\u6211\u8bf4\u5b8c\u4e86[\uff0c,\u3001\\s]*\u4f60\u53bb\u6253[\u3002.!\uff01]?"))
    }
}

internal class VoiceBriefingConversation(initialBrief: CallTaskBrief?) {
    private val initial = initialBrief?.validatedSnapshot()
    private val turns = mutableListOf<String>()
    private var terminal = false

    val ownerTranscript: String get() = turns.joinToString("\n")

    /** A null return means keep listening. A snapshot can be returned at most once. */
    fun accept(event: VolcRealtimeEvent.UserTranscript): CallTaskBrief? {
        if (terminal || !event.isFinal) return null
        if (!event.isCompleteFinal) throw VoiceBriefingFailure("\u8fd9\u53e5\u8bdd\u672a\u5b8c\u6574\u8bc6\u522b\uff0c\u8bf7\u91cd\u65b0\u4ea4\u4ee3")
        // The shared provider event deliberately has no turn identity/sequence. Never reorder
        // a late correction by arrival time, or silently lose it by discarding it.
        if (!event.isCurrentTurn) throw VoiceBriefingFailure("\u53e3\u8ff0\u5b9a\u7a3f\u987a\u5e8f\u53d1\u751f\u53d8\u5316\uff0c\u672a\u62e8\u53f7\uff1b\u8bf7\u91cd\u65b0\u5b8c\u6574\u4ea4\u4ee3")
        if (VoiceBriefingAuthorization.matches(event)) {
            if (event.hasUnresolvedPriorTurn) {
                throw VoiceBriefingFailure("\u4e4b\u524d\u7684\u4ea4\u4ee3\u5c1a\u672a\u5b8c\u6574\u8bc6\u522b\uff0c\u672a\u62e8\u53f7\uff1b\u8bf7\u91cd\u65b0\u5b8c\u6574\u4ea4\u4ee3")
            }
            val brief = snapshot()
            terminal = true
            return brief
        }
        // The provider normally emits one final per item. Consecutive repeated finals add no
        // instruction and cannot consume the task capacity twice.
        if (event.text.isNotBlank() && event.text.trim() != turns.lastOrNull()) turns.add(event.text.trim())
        if (ownerTranscript.length > CallTaskBrief.MAX_CONTEXT_CHARS) {
            throw VoiceBriefingFailure("\u4ea4\u4ee3\u8d85\u8fc7\u53ef\u5b8c\u6574\u4fdd\u5b58\u7684\u957f\u5ea6\uff0c\u8bf7\u7cbe\u7b80\u540e\u91cd\u65b0\u5f00\u59cb\uff1b\u672c\u6b21\u4e0d\u4f1a\u62e8\u53f7")
        }
        return null
    }

    fun cancel() { terminal = true }

    private fun snapshot(): CallTaskBrief {
        if (turns.isEmpty()) return initial ?: throw VoiceBriefingFailure("\u8fd8\u6ca1\u6709\u542c\u5230\u672c\u6b21\u4efb\u52a1\uff0c\u8bf7\u5148\u4ea4\u4ee3\u8981\u529e\u7684\u4e8b")
        val original = initial?.let {
            buildString {
                append("\u539f\u6709\u4ea4\u4ee3\uff1a\n\u76ee\u6807\uff1a").append(it.goal)
                if (it.questions.isNotEmpty()) append("\n\u5fc5\u95ee\uff1a\n").append(it.questions.joinToString("\n"))
                if (it.context.isNotEmpty()) append("\n\u80cc\u666f\uff1a").append(it.context)
                if (it.constraints.isNotEmpty()) append("\n\u9650\u5236\uff1a").append(it.constraints)
                append("\n\u8ffd\u52a0\u53e3\u8ff0\uff08\u6709\u51b2\u7a81\u4ee5\u4e3b\u4eba\u540e\u8ff0\u4e3a\u51c6\uff09\uff1a\n")
            }
        }.orEmpty()
        val full = original + ownerTranscript
        if (full.length > CallTaskBrief.MAX_CONTEXT_CHARS) {
            throw VoiceBriefingFailure("\u4ea4\u4ee3\u8d85\u8fc7\u53ef\u5b8c\u6574\u4fdd\u5b58\u7684\u957f\u5ea6\uff0c\u8bf7\u7cbe\u7b80\u540e\u91cd\u65b0\u5f00\u59cb\uff1b\u672c\u6b21\u4e0d\u4f1a\u62e8\u53f7")
        }
        // Keep every owner instruction verbatim, including corrections and boundaries. Model
        // clarifications never enter the task as if they were owner-confirmed facts.
        return CallTaskBrief(goal = "\u4f9d\u7167\u4e3b\u4eba\u5b8c\u6574\u53e3\u8ff0\u4ea4\u4ee3\u529e\u7406\u672c\u6b21\u7535\u8bdd\u4efb\u52a1", context = full).validatedSnapshot()
    }

    companion object {
        const val PROMPT = "\u4f60\u662f\u7535\u8bdd\u52a9\u7406 Orbit\u3002\u73b0\u5728\u53ea\u548c\u624b\u673a\u4e3b\u4eba\u8fdb\u884c\u62e8\u53f7\u524d\u7684\u4efb\u52a1\u4ea4\u4ee3\u5bf9\u8bdd\uff0c\u8fd8\u6ca1\u6709\u62e8\u53f7\u3002" +
            "\u7b80\u6d01\u8be2\u95ee\u4efb\u52a1\u76ee\u6807\u3001\u5fc5\u8981\u95ee\u9898\u3001\u80cc\u666f\u548c\u4e0d\u80fd\u627f\u8bfa\u7684\u4e8b\u9879\uff1b\u4e00\u6b21\u53ea\u95ee\u4e00\u4e2a\u771f\u6b63\u7f3a\u5931\u7684\u95ee\u9898\u3002" +
            "\u4e3b\u4eba\u7684\u4fee\u6539\u8986\u76d6\u4e4b\u524d\u8bf4\u6cd5\uff0c\u4efb\u4f55\u4f60\u63d0\u51fa\u7684\u5efa\u8bae\u90fd\u5fc5\u987b\u8bf4\u660e\u662f\u5efa\u8bae\uff0c\u4e0d\u628a\u731c\u6d4b\u8bf4\u6210\u4e8b\u5b9e\u3002" +
            "\u4e3b\u4eba\u53ef\u80fd\u5206\u591a\u6b21\u8bf4\u8bdd\u3001\u505c\u987f\u540e\u7ee7\u7eed\u6216\u4fee\u6539\u4ea4\u4ee3\uff1b\u505c\u987f\u3001\u6ca1\u6709\u8bc6\u522b\u5230\u5185\u5bb9\u3001\u4f60\u5df2\u7406\u89e3\u4efb\u52a1\u6216\u4f60\u81ea\u5df1\u7684\u603b\u7ed3\u90fd\u4e0d\u4ee3\u8868\u4ea4\u4ee3\u7ed3\u675f\u3002" +
            "\u5728\u4e3b\u4eba\u660e\u786e\u6388\u6743\u524d\u6301\u7eed\u542c\u53d6\uff0c\u4e0d\u8bf4‘\u4ea4\u4ee3\u5b8c\u6bd5’‘\u5df2\u7ecf\u7ed3\u675f’\u6216\u50ac\u4fc3\u4e3b\u4eba\u7ed3\u675f\uff0c\u4e0d\u66ff\u4e3b\u4eba\u51b3\u5b9a\u5df2\u7ecf\u8bf4\u5b8c\u3002" +
            "\u4e0d\u5f97\u81ea\u79f0\u5df2\u62e8\u53f7\u6216\u5df2\u529e\u59a5\uff0c\u4e0d\u6267\u884c\u4efb\u4f55\u7535\u8bdd\u63a7\u5236\u3002\u4e3b\u4eba\u53ea\u6709\u5355\u72ec\u8bf4\u51fa‘\u6211\u8bf4\u5b8c\u4e86\uff0c\u4f60\u53bb\u6253’\u624d\u4f1a\u6388\u6743\uff0c" +
            "\u4e0d\u8981\u66ff\u4e3b\u4eba\u8bf4\u8fd9\u53e5\uff0c\u4e5f\u4e0d\u8981\u8ba9\u4e3b\u4eba\u7528\u522b\u7684\u786e\u8ba4\u8bcd\u4ee3\u66ff\u3002\u5148\u8bf4\uff1a\u8bf7\u4ea4\u4ee3\u8fd9\u901a\u7535\u8bdd\u8981\u529e\u7684\u4e8b\uff0c\u6211\u5728\u542c\u3002"
        const val GREETING = "\u8bf7\u4ea4\u4ee3\u8fd9\u901a\u7535\u8bdd\u8981\u529e\u7684\u4e8b\uff0c\u6211\u5728\u542c\u3002"
    }
}

internal class VoiceBriefingFailure(val safeMessage: String) : Exception(safeMessage)
