package com.orbit.assistant.core.agent

import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.Part

/** \u4e00\u6b21\u8bf7\u6c42\u91cc\u53bb\u6389\u6bcf\u6b65\u63a5\u5728\u672b\u5c3e\u7684\u8fd0\u884c\u65f6\u72b6\u6001,\u4fbf\u4e8e\u6309\u65e7\u7684\u4f4d\u7f6e\u770b\u5de5\u5177\u7ed3\u679c\u4e0e\u63d0\u793a\u3002 */
internal fun List<Message>.withoutRuntime(): List<Message> = map(ContextBuilder::withoutRuntimeState).filter { it.parts.isNotEmpty() }

/** \u6d88\u606f\u7684\u6587\u5b57(\u4e0d\u542b\u8fd0\u884c\u65f6\u72b6\u6001):\u4e0a\u4e0b\u6587\u62c6\u6389\u5916\u58f3\u53ea\u7559\u6b63\u6587,\u5176\u4f59\u539f\u6837\u3002 */
internal fun Message.plainText(): String = ContextBuilder.withoutRuntimeState(this).let { m ->
    ContextBuilder.bodyOf(m) ?: m.parts.filterIsInstance<Part.Text>().joinToString("") { it.text }
}

/** \u67d0\u79cd\u4e0a\u4e0b\u6587\u7684\u6b63\u6587,\u6309\u51fa\u73b0\u987a\u5e8f\u3002 */
internal fun List<Message>.contextBodies(vararg kinds: ContextKind): List<String> =
    withoutRuntime().filter { ContextBuilder.kindOf(it) in kinds }.mapNotNull { ContextBuilder.bodyOf(it) }

/** \u4e00\u6b21\u8bf7\u6c42\u91cc\u7684\u8fd0\u884c\u65f6\u72b6\u6001\u6b63\u6587,\u6309\u51fa\u73b0\u987a\u5e8f\u3002 */
internal fun List<Message>.runtimeStates(): List<String> = flatMap { it.parts }.filterIsInstance<Part.Text>()
    .filter { ContextBuilder.kindOf(it.text) == ContextKind.RuntimeState }
    .map { ContextBuilder.bodyOf(com.orbit.assistant.core.model.Message(com.orbit.assistant.core.model.Role.User, listOf(it), com.orbit.assistant.core.model.Author.Orbit))!! }
