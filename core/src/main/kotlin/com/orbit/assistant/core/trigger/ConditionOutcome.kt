package com.orbit.assistant.core.trigger

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** \u6761\u4ef6\u68c0\u67e5\u7684\u673a\u5668\u7ed3\u679c\uff1b\u65e0\u6cd5\u89e3\u6790\u548c\u6267\u884c\u5931\u8d25\u90fd\u4e0d\u80fd\u5f53\u6210\u6761\u4ef6\u4e0d\u6210\u7acb\u3002 */
sealed interface ConditionOutcome {
    /** [value] \u662f\u4e0b\u6b21\u62ff\u6765\u6bd4\u7684\u5173\u952e\u503c(\u5982\u300c\u6700\u4f4e ¥620\u300d),\u68c0\u67e5\u6ca1\u7ed9\u65f6\u4e3a null\u3002 */
    data class Checked(val met: Boolean, val evidence: String?, val value: String? = null) : ConditionOutcome
    data class Error(val reason: String) : ConditionOutcome

    companion object {
        const val VALUE_MAX = 80
        private const val EVIDENCE_MAX = 500

        fun parse(answer: String): ConditionOutcome {
            val raw = answer.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val body = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
                ?: return Error("\u6761\u4ef6\u68c0\u67e5\u6ca1\u6709\u8fd4\u56de\u53ef\u8bfb\u53d6\u7684\u7ed3\u679c")
            val met = (body["met"] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
                ?: return Error("\u6761\u4ef6\u68c0\u67e5\u7ed3\u679c\u7f3a\u5c11 met \u72b6\u6001")
            val evidence = text(body["evidence"])?.take(EVIDENCE_MAX)
            val value = text(body["value"])?.let(::normalize)?.ifEmpty { null }
            return Checked(met, evidence, value)
        }

        /** \u5b57\u7b26\u4e32\u3001\u6570\u5b57\u3001\u5e03\u5c14\u7167\u539f\u6837\u53d6;JSON null\u3001\u5bf9\u8c61\u3001\u6570\u7ec4\u5f53\u4f5c\u6ca1\u6709\u3002 */
        private fun text(e: JsonElement?): String? = (e as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content

        private val FORMAT = Regex("\\p{Cf}")
        // \u5b89\u5353\u7684\u6b63\u5219(ICU)\u4e0d\u8ba4 (?U) \u8fd9\u7c7b\u5185\u8054\u6807\u8bb0;\u7528 \p{Z} \u6536\u5168\u89d2\u7a7a\u683c\u3001\u4e0d\u6362\u884c\u7a7a\u683c\u548c\u884c/\u6bb5\u5206\u9694\u7b26
        private val BLANK = Regex("[\\s\\p{Cc}\\p{Z}]+")

        /** \u89c2\u6d4b\u503c\u4f1a\u8fdb\u8ba1\u5212\u9875\u548c\u4e0b\u4e00\u6b21\u7684\u68c0\u67e5\u6307\u4ee4:\u53bb\u6389\u683c\u5f0f\u5b57\u7b26,\u7a7a\u767d\u4e0e\u63a7\u5236\u5b57\u7b26\u5408\u6210\u4e00\u4e2a\u7a7a\u683c,\u6309\u5b57\u7b26(\u7801\u70b9)\u622a\u5230 [VALUE_MAX]\u3002 */
        private fun normalize(raw: String): String {
            val flat = raw.replace(FORMAT, "").replace(BLANK, " ").trim()
            if (flat.codePointCount(0, flat.length) <= VALUE_MAX) return flat
            return flat.substring(0, flat.offsetByCodePoints(0, VALUE_MAX)).trimEnd()
        }
    }
}
