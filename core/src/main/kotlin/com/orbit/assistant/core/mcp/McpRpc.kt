package com.orbit.assistant.core.mcp

import com.orbit.assistant.core.remote.RemoteAccess
import com.orbit.assistant.core.remote.HttpResponse
import com.orbit.assistant.core.remote.HttpRequest
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.util.Base64

/**
 * MCP \u7684 JSON-RPC \u5904\u7406(Streamable HTTP \u4f20\u8f93,\u53ea\u56de\u5355\u4e2a JSON,\u4e0d\u5f00 SSE \u6d41)\u3002\u4e24\u4ee3\u534f\u8bae\u90fd\u8ba4:
 * \u65b0\u4e00\u4ee3\u6bcf\u4e2a\u8bf7\u6c42\u81ea\u5e26\u7248\u672c\u548c\u5ba2\u6237\u7aef\u80fd\u529b(`_meta` \u91cc\u7684 `io.modelcontextprotocol/…`,\u5e76\u5728 HTTP \u5934\u91cc\u91cd\u590d\u4e00\u904d,\u4e24\u8fb9\u8981\u4e00\u81f4),
 * \u6ca1\u6709\u63e1\u624b\u548c\u4f1a\u8bdd;\u8001\u4e00\u4ee3\u5148 `initialize` \u63e1\u624b\u3002\u670d\u52a1\u7aef\u4e0d\u53d1\u8bf7\u6c42\u3001\u4e0d\u53d1\u901a\u77e5,\u4e5f\u4e0d\u53d1\u4f1a\u8bdd\u7f16\u53f7,\u6240\u4ee5\u8001\u4e00\u4ee3\u4e5f\u662f\u65e0\u72b6\u6001\u7684\u3002
 * \u8fdb\u5230\u8fd9\u91cc\u7684\u8bf7\u6c42\u5df2\u7ecf\u8fc7\u4e86 [RemoteAccess](\u4ee4\u724c\u3001\u6765\u6e90\u3001\u9650\u6d41\u3001\u8def\u5f84)\u3002
 */
class McpRpc(
    private val tools: McpTaskTools,
    private val serverVersion: String,
    /** \u6bcf\u4e2a\u8fc7\u4e86\u95e8\u53e3\u3001\u80fd\u8bfb\u51fa\u6765\u7684\u8bf7\u6c42:\u5bf9\u65b9\u8bf4\u81ea\u5df1\u662f\u54ea\u4e2a\u5ba2\u6237\u7aef(\u6ca1\u8bf4\u65f6\u4e3a\u7a7a)\u3002 */
    private val onRequest: (remote: java.net.InetAddress, clientName: String?) -> Unit = { _, _ -> },
) {
    fun handle(req: HttpRequest): HttpResponse {
        if (req.method != "POST") return transportError(405, "Only POST is supported on this endpoint", mapOf("Allow" to "POST"))
        val type = req.header("content-type")?.substringBefore(';')?.trim()?.lowercase()
        if (type != "application/json") return transportError(415, "Content-Type must be application/json")
        req.header("accept")?.lowercase()?.let { a ->
            if ("application/json" !in a && "*/*" !in a && "application/*" !in a && "text/event-stream" !in a) {
                return transportError(406, "Accept must include application/json")
            }
        }
        val msg = runCatching { json.parseToJsonElement(req.body.toString(Charsets.UTF_8)) }.getOrNull()
            ?: return error(400, null, PARSE_ERROR, "Parse error")
        if (msg is JsonArray) return error(400, null, INVALID_REQUEST, "Batches are not supported")
        if (msg !is JsonObject || (msg["jsonrpc"] as? JsonPrimitive)?.contentOrNull != "2.0") return error(400, null, INVALID_REQUEST, "Not a JSON-RPC 2.0 message")
        val method = (msg["method"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val id = msg["id"]
        // \u5ba2\u6237\u7aef\u53d1\u6765\u7684\u56de\u5e94(\u6211\u4eec\u4e0d\u53d1\u8bf7\u6c42,\u4e0d\u4f1a\u6709)\u548c\u901a\u77e5:\u6536\u4e0b,\u4e0d\u56de\u5185\u5bb9
        if (method == null) return if ("result" in msg || "error" in msg) HttpResponse.empty(202) else error(400, null, INVALID_REQUEST, "Missing method")
        if (id == null) {
            onRequest(req.remote, null)
            return HttpResponse.empty(202)
        }
        if (id !is JsonPrimitive || id is JsonNull || (!id.isString && id.content.toLongOrNull() == null && id.content.toDoubleOrNull() == null)) {
            return error(400, null, INVALID_REQUEST, "id must be a string or a number")
        }
        val params = when (val p = msg["params"]) {
            null, JsonNull -> JsonObject(emptyMap())
            is JsonObject -> p
            else -> return error(400, id, INVALID_PARAMS, "params must be an object")
        }
        val meta = params["_meta"] as? JsonObject
        val bodyVersion = (meta?.get(META_VERSION) as? JsonPrimitive)?.contentOrNull
        return if (bodyVersion != null && method != "initialize") modern(req, id, method, params, meta, bodyVersion)
        else legacy(req, id, method, params)
    }

    /** \u65b0\u4e00\u4ee3:\u7248\u672c\u3001\u65b9\u6cd5\u3001\u5de5\u5177\u540d\u5728\u5934\u91cc\u5404\u5199\u4e00\u904d,\u548c\u6b63\u6587\u5bf9\u4e0d\u4e0a\u5c31\u62d2\u7edd;\u4e0d\u8ba4\u7684\u7248\u672c\u5217\u51fa\u8ba4\u7684\u3002 */
    private fun modern(req: HttpRequest, id: JsonElement, method: String, params: JsonObject, meta: JsonObject, version: String): HttpResponse {
        val headerVersion = req.header("mcp-protocol-version")
        if (headerVersion == null) return error(400, id, HEADER_MISMATCH, "Missing MCP-Protocol-Version header")
        if (headerVersion != version) return error(400, id, HEADER_MISMATCH,
            "Header mismatch: MCP-Protocol-Version '$headerVersion' does not match body '$version'")
        if (version !in MODERN_VERSIONS) return unsupported(id, version)
        val headerMethod = req.header("mcp-method") ?: return error(400, id, HEADER_MISMATCH, "Missing Mcp-Method header")
        if (headerMethod != method) return error(400, id, HEADER_MISMATCH, "Header mismatch: Mcp-Method '$headerMethod' does not match body '$method'")
        if (method == "tools/call") {
            val bodyName = (params["name"] as? JsonPrimitive)?.contentOrNull
            val headerName = req.header("mcp-name")?.let(::decodeHeader) ?: return error(400, id, HEADER_MISMATCH, "Missing Mcp-Name header")
            if (headerName != bodyName) return error(400, id, HEADER_MISMATCH, "Header mismatch: Mcp-Name does not match body")
        }
        if (meta[META_CAPABILITIES] !is JsonObject) return error(400, id, INVALID_PARAMS, "Missing $META_CAPABILITIES in _meta")
        onRequest(req.remote, clientName(meta[META_CLIENT]))
        val result = when (method) {
            "server/discover" -> buildJsonObject {
                putJsonArray("supportedVersions") { (MODERN_VERSIONS + LEGACY_VERSIONS).forEach { add(it) } }
                put("capabilities", capabilities())
                put("instructions", INSTRUCTIONS)
            }
            "ping" -> JsonObject(emptyMap())
            "tools/list" -> buildJsonObject { put("tools", tools.definitions()) }
            "tools/call" -> when (val r = callTool(params)) {
                is Call.Done -> r.result
                is Call.Bad -> return error(400, id, INVALID_PARAMS, r.message)
            }
            else -> return error(404, id, METHOD_NOT_FOUND, "Method not found: $method")
        }
        val complete = buildJsonObject {
            put("resultType", "complete")
            result.forEach { (k, v) -> put(k, v) }
            if (method in CACHEABLE) {
                put("ttlMs", LIST_TTL_MS)
                put("cacheScope", "private")
            }
            putJsonObject("_meta") { put(META_SERVER, serverInfo()) }
        }
        return ok(id, complete)
    }

    /** \u8001\u4e00\u4ee3:\u5148\u63e1\u624b(\u9009\u53cc\u65b9\u90fd\u8ba4\u7684\u7248\u672c),\u4e4b\u540e\u7167\u5e38\u8c03\u7528;\u4e0d\u53d1\u4f1a\u8bdd\u7f16\u53f7\u3002 */
    private fun legacy(req: HttpRequest, id: JsonElement, method: String, params: JsonObject): HttpResponse {
        val headerVersion = req.header("mcp-protocol-version")
        if (headerVersion != null && method != "initialize" && headerVersion !in LEGACY_VERSIONS) {
            // \u5934\u91cc\u5199\u7684\u662f\u65b0\u4e00\u4ee3\u7684\u7248\u672c,\u6b63\u6587\u5374\u6ca1\u5e26\u65b0\u4e00\u4ee3\u5fc5\u6709\u7684 _meta
            return if (headerVersion in MODERN_VERSIONS) error(400, id, INVALID_PARAMS, "Missing _meta.$META_VERSION")
            else unsupported(id, headerVersion)
        }
        val result = when (method) {
            "initialize" -> {
                onRequest(req.remote, clientName(params["clientInfo"]))
                val asked = (params["protocolVersion"] as? JsonPrimitive)?.contentOrNull
                buildJsonObject {
                    put("protocolVersion", if (asked in LEGACY_VERSIONS) asked!! else LEGACY_VERSIONS.first())
                    put("capabilities", capabilities())
                    put("serverInfo", serverInfo())
                    put("instructions", INSTRUCTIONS)
                }
            }
            "ping" -> { onRequest(req.remote, null); JsonObject(emptyMap()) }
            "tools/list" -> { onRequest(req.remote, null); buildJsonObject { put("tools", tools.definitions()) } }
            "tools/call" -> {
                onRequest(req.remote, null)
                when (val r = callTool(params)) {
                    is Call.Done -> r.result
                    is Call.Bad -> return error(200, id, INVALID_PARAMS, r.message)
                }
            }
            else -> return error(200, id, METHOD_NOT_FOUND, "Method not found: $method")
        }
        return ok(id, result)
    }

    private sealed interface Call {
        data class Done(val result: JsonObject) : Call
        data class Bad(val message: String) : Call
    }

    /** \u5de5\u5177\u540d\u4e0d\u8ba4\u5f97\u3001\u53c2\u6570\u4e0d\u662f\u5bf9\u8c61:\u534f\u8bae\u9519\u8bef\u3002\u53c2\u6570\u5185\u5bb9\u4e0d\u5bf9\u3001\u4efb\u52a1\u627e\u4e0d\u5230:\u5de5\u5177\u6267\u884c\u51fa\u9519(isError),\u4ea4\u7ed9\u5bf9\u9762\u7684\u6a21\u578b\u770b\u7740\u6539\u3002 */
    private fun callTool(params: JsonObject): Call {
        val name = (params["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return Call.Bad("params.name must be a string")
        if (!tools.has(name)) return Call.Bad("Unknown tool: $name")
        val args = when (val a = params["arguments"]) {
            null, JsonNull -> JsonObject(emptyMap())
            is JsonObject -> a
            else -> return Call.Bad("params.arguments must be an object")
        }
        val out = try {
            runBlocking { tools.call(name, args) }
        } catch (e: McpTaskTools.ToolError) {
            return Call.Done(toolResult(e.message ?: "error", null, isError = true))
        } catch (e: Exception) {
            return Call.Done(toolResult("Orbit could not do that: ${e.message ?: e::class.simpleName}", null, isError = true))
        }
        return Call.Done(toolResult(out.toString(), out, isError = false))
    }

    private fun toolResult(text: String, structured: JsonObject?, isError: Boolean) = buildJsonObject {
        putJsonArray("content") { add(buildJsonObject { put("type", "text"); put("text", text) }) }
        structured?.let { put("structuredContent", it) }
        put("isError", isError)
    }

    private fun capabilities() = buildJsonObject { putJsonObject("tools") { put("listChanged", false) } }
    private fun serverInfo() = buildJsonObject { put("name", "orbit"); put("title", "Orbit"); put("version", serverVersion) }

    private fun clientName(info: JsonElement?): String? =
        ((info as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull?.take(64)

    private fun unsupported(id: JsonElement?, requested: String) = HttpResponse.json(400, buildJsonObject {
        put("jsonrpc", "2.0")
        id?.let { put("id", it) }
        putJsonObject("error") {
            put("code", UNSUPPORTED_VERSION)
            put("message", "Unsupported protocol version")
            putJsonObject("data") {
                putJsonArray("supported") { (MODERN_VERSIONS + LEGACY_VERSIONS).forEach { add(it) } }
                put("requested", requested)
            }
        }
    }.toString())

    private fun ok(id: JsonElement, result: JsonObject) =
        HttpResponse.json(200, buildJsonObject { put("jsonrpc", "2.0"); put("id", id); put("result", result) }.toString())

    companion object {
        const val PATH = "/mcp"
        const val MODERN = "2026-07-28"
        val MODERN_VERSIONS = listOf(MODERN)
        /** \u65b0\u7684\u5728\u524d;\u63e1\u624b\u65f6\u5bf9\u65b9\u8981\u7684\u4e0d\u8ba4\u5c31\u7ed9\u7b2c\u4e00\u4e2a\u3002 */
        val LEGACY_VERSIONS = listOf("2025-11-25", "2025-06-18", "2025-03-26")

        /**
         * \u65b0\u4e00\u4ee3\u8981\u6c42\u8fd9\u4e9b\u65b9\u6cd5\u7684\u5b8c\u6574\u7ed3\u679c\u5e26\u7f13\u5b58\u63d0\u793a(`ttlMs`\u3001`cacheScope`),\u7f3a\u4e86\u5ba2\u6237\u7aef\u4f1a\u62d2\u6536\u6574\u4e2a\u7ed3\u679c\u3002
         * \u5de5\u5177\u5217\u8868\u8981\u770b\u8fd9\u53f0\u624b\u673a\u63a5\u6ca1\u63a5\u8bbe\u5907\u80fd\u529b,\u4e0d\u662f\u4eba\u4eba\u4e00\u6837,\u6240\u4ee5\u53ea\u8bb8\u540c\u4e00\u4ee4\u724c\u590d\u7528(private),\u65b0\u9c9c 5 \u5206\u949f\u3002
         */
        val CACHEABLE = setOf("server/discover", "tools/list")
        const val LIST_TTL_MS = 300_000L

        const val PARSE_ERROR = -32700
        const val INVALID_REQUEST = -32600
        const val METHOD_NOT_FOUND = -32601
        const val INVALID_PARAMS = -32602
        const val HEADER_MISMATCH = -32020
        const val UNSUPPORTED_VERSION = -32022

        const val META_VERSION = "io.modelcontextprotocol/protocolVersion"
        const val META_CLIENT = "io.modelcontextprotocol/clientInfo"
        const val META_CAPABILITIES = "io.modelcontextprotocol/clientCapabilities"
        const val META_SERVER = "io.modelcontextprotocol/serverInfo"

        const val INSTRUCTIONS = "Orbit is an AI agent running on the user's Android phone. Hand it whole tasks with orbit_run_task " +
            "(it operates the phone's apps and browser itself), then follow them with orbit_wait_task. Answer its questions with orbit_answer. " +
            "Payments, confirmations and steps handed to the user can only be done by the user on the phone."

        private val json = Json { ignoreUnknownKeys = true }

        private fun error(status: Int, id: JsonElement?, code: Int, message: String) = HttpResponse.json(status, buildJsonObject {
            put("jsonrpc", "2.0")
            if (id != null) put("id", id)
            putJsonObject("error") { put("code", code); put("message", message) }
        }.toString())

        /** \u95e8\u53e3\u6321\u4e0b\u7684\u8bf7\u6c42:HTTP \u72b6\u6001\u7801\u8bf4\u660e\u767d,\u6b63\u6587\u662f\u4e0d\u5e26 id \u7684 JSON-RPC \u9519\u8bef\u3002 */
        fun transportError(status: Int, message: String, headers: Map<String, String> = emptyMap()): HttpResponse =
            HttpResponse.json(status, buildJsonObject {
                put("jsonrpc", "2.0")
                putJsonObject("error") { put("code", INVALID_REQUEST); put("message", message) }
            }.toString(), headers)

        /** \u5934\u91cc\u653e\u4e0d\u4e0b\u7684\u503c\u5199\u6210 `=?base64?…?=`,\u6bd4\u8f83\u524d\u5148\u89e3\u5f00\u3002 */
        fun decodeHeader(v: String): String? =
            if (v.startsWith("=?base64?") && v.endsWith("?=") && v.length >= 11) {
                runCatching { String(Base64.getDecoder().decode(v.substring(9, v.length - 2)), Charsets.UTF_8) }.getOrNull()
            } else v
    }
}
