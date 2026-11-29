package com.orbit.assistant.plugin

import com.orbit.assistant.core.tool.ScriptRunner
import java.io.File

/**
 * \u63d0\u793a\u8bcd\u94a9\u5b50:\u628a\u62fc\u597d\u7684\u7cfb\u7edf\u63d0\u793a\u8bcd\u4f9d\u6b21\u8fc7\u6bcf\u4e2a\u542f\u7528\u4e86 `promptTransform` \u7684\u63d2\u4ef6\u811a\u672c(stdin \u8fdb\u539f\u63d0\u793a\u8bcd\u3001stdout \u51fa\u6539\u5199\u540e)\u3002
 * \u5355\u4e2a\u811a\u672c 3 \u79d2\u8d85\u65f6\u6216\u975e\u96f6\u9000\u51fa\u5c31\u7528\u539f\u63d0\u793a\u8bcd\u7ee7\u7eed;`ORBIT_MODEL` \u8fdb\u811a\u672c\u73af\u5883,\u6309\u6a21\u578b\u4f5c\u7528\u57df\u3002\u7ed3\u679c\u6309(\u5185\u5bb9 + \u6a21\u578b)\u7f13\u5b58\u3002
 */
class PluginPromptHook(
    private val registry: PluginRegistry,
    private val runner: ScriptRunner,
    private val modelName: () -> String,
    private val env: () -> Map<String, String> = { emptyMap() },
    private val timeoutMs: Long = 3000,
) {
    private val cache = mutableMapOf<String, String>()

    suspend fun transform(prompt: String): String {
        val key = "$prompt\u0000${modelName()}"
        cache[key]?.let { return it }
        var out = prompt
        for (record in registry.enabledPlugins()) {
            val m = registry.manifest(record.id) ?: continue
            val scriptPath = m.promptTransform ?: continue
            val dir = registry.pluginDir(record.id) ?: continue
            val result = runner.runStdin(File(dir, scriptPath), out, env() + ("ORBIT_MODEL" to modelName()), timeoutMs)
            if (!result.timedOut && result.exitCode == 0) out = result.stdout
        }
        cache[key] = out
        return out
    }
}
