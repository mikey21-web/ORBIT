package com.orbit.assistant.core.self

import com.orbit.assistant.core.prompt.Prompts
import com.orbit.assistant.core.tool.AgentTool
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
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * \u6a21\u578b\u6539 Orbit \u81ea\u5df1\u8bbe\u7f6e\u7684\u552f\u4e00\u5165\u53e3(App \u5b9e\u73b0,\u6838\u5fc3\u53ea\u8ba4\u8fd9\u51e0\u4e2a\u952e)\u3002
 *
 * \u80fd\u6539\u4ec0\u4e48\u7531 App \u5b9a:**\u6a21\u578b\u4e0e Key\u3001\u5220\u9664\u6570\u636e\u4e00\u5f8b\u4e0d\u7ed9**——\u524d\u8005\u7b49\u4e8e\u8ba9\u6a21\u578b\u6362\u6389\u81ea\u5df1\u7684\u8111\u5b50\u3001\u82b1\u7528\u6237\u7684\u94b1,
 * \u540e\u8005\u4e0d\u53ef\u9006\u3002\u7ed9\u7684\u90fd\u662f\u53ef\u9006\u7684\u504f\u597d\u9879\u3002
 *
 * \u7528\u6237\u6ca1\u5f00\u300c\u5141\u8bb8 Orbit \u6539\u81ea\u5df1\u7684\u8bbe\u7f6e\u300d\u65f6\u8fd9\u4e2a\u5de5\u5177\u6839\u672c\u4e0d\u63d0\u4f9b,\u6240\u4ee5\u6a21\u578b\u78b0\u4e0d\u5230\u5b83\u3002
 */
interface SelfConfig {
    /** \u73b0\u5728\u80fd\u6539\u54ea\u4e9b\u9879\u3001\u5404\u81ea\u662f\u4ec0\u4e48\u503c\u3002 */
    fun options(): List<Option>

    /** \u6539\u4e00\u9879;[value] \u5fc5\u987b\u5728 [Option.choices] \u91cc\u3002\u6210\u529f\u8fd4\u56de null,\u5426\u5219\u662f\u4e00\u53e5\u539f\u56e0\u3002 */
    fun set(key: String, value: String): String?

    /** \u4e00\u9879\u8bbe\u7f6e;[label] \u662f\u7ed9\u4eba\u770b\u7684\u540d\u5b57,[value] \u662f\u73b0\u5728\u7684\u503c,[choices] \u662f\u53ef\u9009\u7684\u51e0\u4e2a\u503c(\u7a7a\u7684\u8868\u793a\u81ea\u7531\u6587\u672c)\u3002 */
    data class Option(val key: String, val label: String, val value: String, val choices: List<String> = emptyList())
}

const val SETTINGS_LIST = "settings_list"
const val SETTINGS_SET = "settings_set"

private fun port(ctx: ToolContext): SelfConfig =
    ctx.config.selfConfig ?: error("settings tools are only offered when the user allows it")

/** \u5217\u51fa Orbit \u81ea\u5df1\u80fd\u6539\u7684\u8bbe\u7f6e:\u952e\u3001\u7ed9\u4eba\u770b\u7684\u540d\u5b57\u3001\u73b0\u5728\u7684\u503c\u3001\u53ef\u9009\u503c\u3002\u53ea\u8bfb\u3002 */
internal object SettingsList : AgentTool {
    override val verb = Verb.SettingsList
    override val label = "\u67e5\u770b\u8bbe\u7f6e"
    override val risk = Risk.Read
    override val concurrency = Concurrency.ParallelSafe

    override fun available(ctx: ToolContext) = ctx.config.selfConfig != null

    override val def = ToolDef(SETTINGS_LIST, Prompts.tool(SETTINGS_LIST), emptyMap(), emptyList())

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution = ok {
        putJsonArray("settings") {
            port(ctx).options().forEach { o ->
                addJsonObject {
                    put("key", o.key); put("label", o.label); put("value", o.value)
                    if (o.choices.isNotEmpty()) putJsonArray("choices") { o.choices.forEach { add(it) } }
                }
            }
        }
    }
}

/** \u6539 Orbit \u81ea\u5df1\u7684\u4e00\u9879\u8bbe\u7f6e;\u952e\u548c\u503c\u90fd\u5f97\u6765\u81ea [SettingsList]\u3002 */
internal object SettingsSet : AgentTool {
    override val verb = Verb.SettingsSet
    override val label = "\u6539\u8bbe\u7f6e"
    override val risk = Risk.Write
    /** \u4e0d\u52a8\u5c4f\u5e55:\u6539\u7684\u662f Orbit \u81ea\u5df1\u7684\u8bbe\u7f6e,\u548c\u5f53\u524d\u4efb\u52a1\u7684\u5c4f\u65e0\u5173\u3002 */
    override val offScreen = true

    override fun available(ctx: ToolContext) = ctx.config.selfConfig != null

    override val def = ToolDef(SETTINGS_SET, Prompts.tool(SETTINGS_SET), mapOf(
        "key" to str("The setting key from settings_list."),
        "value" to str("The new value, one of that setting's choices."),
    ), listOf("key", "value"))

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val key = a.str("key") ?: return fail("missing_key", "Give the setting key from settings_list.")
        val value = a.str("value") ?: return fail("missing_value", "Give the new value.")
        val problem = port(ctx).set(key, value)
        if (problem != null) return fail("bad_value", problem)
        return ok {
            put("key", key)
            put("value", port(ctx).options().firstOrNull { it.key == key }?.value ?: value)
        }
    }
}
