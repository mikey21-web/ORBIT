package com.orbit.assistant.core.general

import com.orbit.assistant.core.learn.memory.Change
import com.orbit.assistant.core.learn.memory.MemoryIndex
import com.orbit.assistant.core.learn.memory.MemoryKind
import com.orbit.assistant.core.learn.memory.MemoryRejected
import com.orbit.assistant.core.learn.memory.MemorySource
import com.orbit.assistant.core.learn.memory.MemoryStore
import com.orbit.assistant.core.prompt.Feedback
import com.orbit.assistant.core.prompt.Prompts
import com.orbit.assistant.core.tool.AgentTool
import com.orbit.assistant.core.tool.ArgError
import com.orbit.assistant.core.tool.Args
import com.orbit.assistant.core.tool.Concurrency
import com.orbit.assistant.core.tool.Risk
import com.orbit.assistant.core.tool.ToolContext
import com.orbit.assistant.core.tool.ToolDef
import com.orbit.assistant.core.tool.ToolExecution
import com.orbit.assistant.core.tool.Verb
import com.orbit.assistant.core.tool.fail
import com.orbit.assistant.core.tool.ok
import com.orbit.assistant.core.tool.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val DIYA_MEMORY_LIMIT = 8

private val DIYA_MEMORY_TOPICS = listOf("general", "contact", "file", "calendar", "notice", "voice", "journal")

internal object DiyaMemory : AgentTool {
    override val verb = Verb.MemorySave
    override val label = "ORBIT memory"
    override val risk = Risk.Read
    override val concurrency = Concurrency.ParallelSafe
    override val def = ToolDef(
        "diya_memory",
        Prompts.tool("diya_memory"),
        mapOf(
            "op" to str("remember to save durable memory, or recall to search saved memory.", listOf("remember", "recall")),
            "topic" to str("Memory category: general, contact, file, calendar, notice, voice, or journal.", DIYA_MEMORY_TOPICS),
            "content" to str("For remember: one sentence in the third person, at most 200 characters."),
            "query" to str("For recall: words to look for, 1-100 characters."),
            "quote" to str("For remember: the user's exact words this memory is based on."),
            "keywords" to buildJsonObject {
                put("type", "array")
                put("description", "Optional, up to 8 search words.")
                put("items", buildJsonObject { put("type", "string") })
            },
        ),
        listOf("op"),
    )

    override fun available(ctx: ToolContext) = ctx.config.memory != null && ctx.config.utterances != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val op = a.str("op")!!
        val topic = a.str("topic") ?: "general"
        if (topic !in DIYA_MEMORY_TOPICS) throw ArgError("topic", "must be one of ${DIYA_MEMORY_TOPICS.joinToString(", ")}")
        val store = ctx.config.memory!!
        return when (op) {
            "recall" -> {
                val query = a.str("query", max = 100)!!
                val found = MemoryIndex(store.items.value).search(query, DIYA_MEMORY_LIMIT)
                ok {
                    put("memories", JsonArray(found.map { (item, _) ->
                        buildJsonObject {
                            put("id", item.id)
                            put("kind", item.kind.name)
                            put("topic", item.keywords.firstOrNull { it in DIYA_MEMORY_TOPICS } ?: "general")
                            put("content", item.content)
                        }
                    }))
                }
            }
            "remember" -> {
                val content = a.str("content", max = MemoryStore.MAX_CONTENT)!!
                val quote = a.str("quote", max = 1000)!!
                val keywords = a.strList("keywords", 0, MemoryStore.MAX_KEYWORDS, itemMax = 30) ?: emptyList()
                val utterances = ctx.config.utterances!!
                if (!utterances.containsMemoryQuote(quote)) {
                    return fail("quote_not_from_user", Feedback["memory.quote_not_from_user"], recoverable = false)
                }
                val allKeywords = (listOf(topic, "diya") + keywords).distinct().take(MemoryStore.MAX_KEYWORDS)
                val added = store.add(
                    MemoryKind.fact,
                    content,
                    allKeywords,
                    MemorySource("user_said", quote.trim(), ctx.config.conversationId, store.clock(), ctx.config.runSpec?.provenance?.origin?.name),
                )
                added.getOrNull()?.let(ctx::noteSaved)
                added.fold(
                    onSuccess = { change ->
                        ok {
                            put("id", (change as Change.Added).item.id)
                            put("topic", topic)
                            put("status", change.item.status.name)
                        }
                    },
                    onFailure = { error ->
                        when ((error as? MemoryRejected)?.code) {
                            "sensitive" -> fail("sensitive", Feedback["memory.sensitive"], recoverable = false)
                            "memory_full" -> fail("memory_full", Feedback["memory.full"], recoverable = false)
                            "unavailable" -> fail("memory_unavailable", Feedback["memory.unavailable"], recoverable = false)
                            "too_long" -> throw ArgError("content", "must be 1-${MemoryStore.MAX_CONTENT} characters")
                            else -> throw error
                        }
                    },
                )
            }
            else -> throw ArgError("op", "must be remember or recall")
        }
    }
}
