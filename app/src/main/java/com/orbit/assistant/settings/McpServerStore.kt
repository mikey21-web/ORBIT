package com.orbit.assistant.settings

import com.orbit.assistant.BuildConfig
import com.orbit.assistant.core.cap.mcp.HttpMcpEndpoint
import com.orbit.assistant.core.cap.mcp.LegacySseMcpEndpoint
import com.orbit.assistant.core.cap.mcp.McpCatalog
import com.orbit.assistant.core.cap.mcp.McpOAuth
import com.orbit.assistant.core.cap.mcp.McpOAuthException
import com.orbit.assistant.core.cap.mcp.McpOAuthTokens
import com.orbit.assistant.core.cap.mcp.McpPackageSpec
import com.orbit.assistant.core.cap.mcp.McpPreset
import com.orbit.assistant.core.cap.mcp.McpPresetResolver
import com.orbit.assistant.core.cap.mcp.McpStdioLauncher
import com.orbit.assistant.core.cap.mcp.StdioMcpEndpoint
import com.orbit.assistant.core.cap.mcp.parseStdioCommand
import com.orbit.assistant.core.cap.mcp.McpClientException
import com.orbit.assistant.core.cap.mcp.McpConnection
import com.orbit.assistant.core.cap.mcp.McpTrust
import com.orbit.assistant.core.net.LocalHosts
import com.orbit.assistant.core.net.NetProxy
import com.orbit.assistant.core.model.oauth.LoopbackCallback
import com.orbit.assistant.core.run.ResourceScope
import com.orbit.assistant.core.workspace.SandboxError
import com.orbit.assistant.mcp.McpPackageConsent
import com.orbit.assistant.mcp.McpPackageProvisioner
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.Closeable
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** \u5916\u90e8 MCP server \u7684\u4e00\u6761\u914d\u7f6e;token \u4e0d\u5728\u8fd9\u4e2a\u5bf9\u8c61\u91cc,\u5355\u72ec\u52a0\u5bc6\u5b58\u3002 */
@Serializable
data class McpServerConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    /** restricted | trust-annotations */
    val trust: String = "restricted",
    val timeoutSec: Int = 60,
    val previewChars: Int = 4000,
    val maxCostUnits: Long? = null,
    val allowLocalHttp: Boolean = false,
    /** streamable-http | http-sse(2024-11-05 \u65e7\u7248) | stdio(\u6c99\u7bb1\u91cc\u7684\u672c\u5730\u8fdb\u7a0b) */
    val transport: String = "streamable-http",
    /** stdio \u7684\u547d\u4ee4\u884c;\u4e0d\u7ecf\u8fc7 shell,\u6309 argv \u76f4\u63a5\u6267\u884c\u3002 */
    val command: String = "",
    /** token | oauth(token \u662f\u624b\u52a8 Bearer/\u81ea\u5b9a\u4e49\u5934;oauth \u8d70 OAuth 2.1 \u767b\u5f55) */
    val auth: String = "token",
    /** \u53ea\u66b4\u9732\u8fd9\u4e9b\u5de5\u5177;null \u8868\u793a\u5168\u90e8\u3002 */
    val allowedTools: List<String>? = null,
    /** \u975e\u5bc6\u7684\u81ea\u5b9a\u4e49\u8bf7\u6c42\u5934;Authorization \u53e6\u5b58\u3002 */
    val headers: Map<String, String> = emptyMap(),
    /** \u9884\u8bbe id(\u6765\u81ea\u76ee\u5f55);null \u8868\u793a\u81ea\u5b9a\u4e49\u914d\u7f6e\u3002 */
    val presetId: String? = null,
    /** \u65e0\u79d8\u5bc6\u7684\u8fde\u63a5\u5feb\u7167;\u76ee\u5f55\u66f4\u65b0\u4e0d\u6539\u53d8\u5df2\u6709\u914d\u7f6e\u7684\u5730\u5740\u3001transport\u3001\u8ba4\u8bc1\u76ee\u7684\u5730\u6216\u547d\u4ee4\u3002 */
    val presetSnapshot: McpPreset? = null,
    /** \u53ea\u5b58\u975e\u79d8\u5bc6\u5b57\u6bb5\u503c;\u79d8\u5bc6\u5b57\u6bb5\u8d70 [McpFieldSecrets]\u3002 */
    val fieldValues: Map<String, String> = emptyMap(),
)

data class McpHealth(val ok: Boolean, val message: String?, val tools: List<String>, val atMs: Long)

data class McpConnections(
    val connections: List<McpConnection>,
    val close: () -> Unit,
    val failures: List<Pair<String, String>> = emptyList(),
)

data class McpTestResult(val serverName: String?, val instructions: String?, val tools: List<String>)

/**
 * \u5916\u90e8 MCP server \u7684\u8bbe\u7f6e:\u914d\u7f6e\u5b58 `files/settings/mcp-servers.json`,token \u7528 [KeyCipher] \u52a0\u5bc6\u53e6\u5b58\u3002
 * [connectionsFor] \u5728\u4efb\u52a1\u5f00\u59cb\u65f6\u8fde\u63a5\u6240\u6709\u542f\u7528\u9879(\u6574\u6bb5\u6709\u603b\u65f6\u9650),\u5931\u8d25\u3001\u8d85\u65f6\u7684\u4e0d\u5f71\u54cd\u5176\u4ed6\u4efb\u52a1/\u5176\u4ed6 server\u3002
 */
class McpServerStore(
    private val dir: File,
    private val cipher: KeyCipher,
    private val http: OkHttpClient = NetProxy.shared.client(
        OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(70, TimeUnit.SECONDS),
    ),
    /** stdio server \u53ea\u80fd\u7531\u6c99\u7bb1\u542f\u52a8;\u4e3a null \u65f6 stdio \u914d\u7f6e\u4f1a\u62a5\u4e0d\u53ef\u7528\u3002 */
    private val stdio: McpStdioLauncher? = null,
    /** \u5185\u7f6e\u9884\u8bbe\u76ee\u5f55;\u6d4b\u8bd5\u6ce8\u5165\u4e34\u65f6\u76ee\u5f55,App \u8d44\u4ea7\u52a0\u8f7d\u5728\u522b\u5904\u63a5\u7ebf\u3002UI \u7528\u540c\u4e00\u4efd\u5b9e\u4f8b\u53d6\u76ee\u5f55\u3002 */
    val catalog: McpCatalog = McpCatalog.Empty,
    /** stdio \u9884\u8bbe\u542b\u5305\u65f6\u7684\u5b89\u88c5/\u7f13\u5b58;\u4e3a null \u65f6\u8fd9\u7c7b\u9884\u8bbe\u62a5\u4e0d\u53ef\u7528\u3002 */
    private val packageProvisioner: McpPackageProvisioner? = null,
    /** stdio \u5305\u4e0b\u8f7d\u786e\u8ba4;\u5df2\u786e\u8ba4\u7684\u300c\u5305\u540d + \u7cbe\u786e\u7248\u672c + \u6765\u6e90\u300d\u6301\u4e45\u5316,\u91cd\u88c5 App \u540e\u4ecd\u6709\u6548,\u4e0d\u9700\u91cd\u590d\u786e\u8ba4\u3002 */
    val packageConsent: McpPackageConsent = McpPackageConsent(File(dir, "mcp-package-consent.json")),
) {
    private val file = File(dir, "mcp-servers.json")
    private val secretsFile = File(dir, "mcp-server-secrets.bin")
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private val _servers = MutableStateFlow(loadServers())
    val servers: StateFlow<List<McpServerConfig>> = _servers.asStateFlow()
    private val oauth = McpOAuth(http)
    private val tokenJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val fieldSecrets = McpFieldSecrets(::loadSecrets, ::saveSecrets)
    private val resolver = McpPresetResolver()
    private val _health = MutableStateFlow<Map<String, McpHealth>>(emptyMap())
    /** \u6700\u8fd1\u4e00\u6b21\u8fde\u63a5/\u6d4b\u8bd5\u7684\u7ed3\u679c;\u53ea\u5728\u8fdb\u7a0b\u5185,\u4e0d\u843d\u76d8\u3002 */
    val health: StateFlow<Map<String, McpHealth>> = _health.asStateFlow()

    @Synchronized fun add(name: String, url: String, token: String? = null): Result<McpServerConfig> =
        add(McpServerConfig(name = name.trim(), url = url.trim()), token)

    @Synchronized fun add(config: McpServerConfig, token: String? = null): Result<McpServerConfig> {
        validate(config)?.let { return Result.failure(IllegalArgumentException(it)) }
        val next = _servers.value + config
        saveConfigs(next)
        _servers.value = next
        if (!token.isNullOrBlank()) setToken(config.id, token)
        return Result.success(config)
    }

    @Synchronized fun update(config: McpServerConfig): Result<McpServerConfig> {
        validate(config)?.let { return Result.failure(IllegalArgumentException(it)) }
        val next = _servers.value.map { if (it.id == config.id) config else it }
        saveConfigs(next)
        _servers.value = next
        return Result.success(config)
    }

    @Synchronized fun remove(id: String) {
        val next = _servers.value.filterNot { it.id == id }
        saveConfigs(next)
        _servers.value = next
        val secrets = loadSecrets().toMutableMap()
        val hadToken = secrets.remove(id) != null
        val hadOAuth = secrets.remove("oauth:$id") != null
        if (hadToken || hadOAuth) saveSecrets(secrets)
        fieldSecrets.clear(id)
    }

    @Synchronized fun setEnabled(id: String, enabled: Boolean) {
        val next = _servers.value.map { if (it.id == id) it.copy(enabled = enabled) else it }
        saveConfigs(next)
        _servers.value = next
    }

    @Synchronized fun token(id: String): String? = loadSecrets()[id]

    @Synchronized fun setToken(id: String, token: String?) {
        val secrets = loadSecrets().toMutableMap()
        if (token.isNullOrBlank()) secrets.remove(id) else secrets[id] = token.trim()
        saveSecrets(secrets)
    }

    @Synchronized fun secret(configId: String, fieldId: String): String? = fieldSecrets.get(configId, fieldId)

    @Synchronized fun setSecret(configId: String, fieldId: String, value: String?) = fieldSecrets.set(configId, fieldId, value)

    @Synchronized fun secrets(configId: String): Map<String, String> = fieldSecrets.all(configId)

    /** Build a config from a catalog preset and its non-secret field values. Secrets are supplied later. */
    fun presetConfig(presetId: String, values: Map<String, String>): Result<McpServerConfig> {
        val preset = catalog.presets.find { it.id == presetId }
            ?: return Result.failure(IllegalArgumentException("unknown MCP preset $presetId"))
        val secretIds = preset.fields.filter { it.secret }.map { it.id }.toSet()
        val leaked = secretIds.intersect(values.keys)
        if (leaked.isNotEmpty()) {
            return Result.failure(IllegalArgumentException("secret fields must be supplied separately: ${leaked.sorted().joinToString()}"))
        }
        val resolved = resolver.resolveStructure(preset, values)
        val nonSecret = preset.fields.filter { !it.secret }.map { it.id }.toSet()
        return Result.success(
            McpServerConfig(
                name = preset.name,
                url = resolved.url,
                transport = preset.transport,
                command = resolved.argv.joinToString(" "),
                auth = preset.auth,
                headers = preset.headers,
                presetId = preset.id,
                presetSnapshot = preset,
                fieldValues = values.filterKeys { it in nonSecret },
            ),
        )
    }

    /**
     * \u6309\u9884\u8bbe id \u65b0\u589e\u6216\u66ff\u6362:\u91cd\u8bd5/\u91cd\u65b0\u6388\u6743\u65f6\u590d\u7528\u5df2\u6709\u914d\u7f6e id,\u4e0d\u4ea7\u751f\u91cd\u590d\u6761\u76ee(\u79d8\u5bc6\u4ecd\u5f52\u540c\u4e00 config id)\u3002
     * \u590d\u7528 id \u4e5f\u907f\u514d\u540c\u4e00\u9884\u8bbe\u53cd\u590d\u6dfb\u52a0\u540e\u51fa\u73b0\u591a\u4e2a disabled \u526f\u672c\u3002
     */
    @Synchronized fun savePreset(config: McpServerConfig): Result<McpServerConfig> {
        validate(config)?.let { return Result.failure(IllegalArgumentException(it)) }
        val existing = config.presetId?.let { pid -> _servers.value.firstOrNull { it.presetId == pid } }
        val effective = if (existing != null) config.copy(id = existing.id) else config
        val next = if (existing != null) _servers.value.map { if (it.id == existing.id) effective else it } else _servers.value + effective
        saveConfigs(next)
        _servers.value = next
        if (existing != null) dropStaleSecrets(existing, effective)
        return Result.success(effective)
    }

    /**
     * \u76ee\u5f55\u91cc\u9884\u8bbe\u6362\u4e86\u5f62\u6001(\u5982\u672c\u5730\u5305 → \u5b98\u65b9\u8fdc\u7a0b OAuth)\u540e\u6309\u540c\u4e00 id \u66ff\u6362:\u65b0\u5feb\u7167\u4e0d\u58f0\u660e\u7684\u5b57\u6bb5\u79d8\u5bc6\u5220\u6389,
     * \u5426\u5219 resolver \u4f1a\u6c38\u8fdc\u62a5\u300c\u672a\u77e5\u5b57\u6bb5\u300d;\u8fde\u63a5\u76ee\u6807(\u5730\u5740/\u4f20\u8f93/\u8ba4\u8bc1)\u53d8\u4e86,\u53d1\u7ed9\u65e7\u76ee\u6807\u7684\u4ee4\u724c\u4e5f\u4e00\u5e76\u4f5c\u5e9f\u3002
     */
    private fun dropStaleSecrets(old: McpServerConfig, new: McpServerConfig) {
        val declared = new.presetSnapshot?.fields?.map { it.id }?.toSet() ?: return
        (fieldSecrets.all(new.id).keys - declared).forEach { fieldSecrets.set(new.id, it, null) }
        val sameTarget = old.url == new.url && old.command == new.command &&
            old.transport == new.transport && old.auth == new.auth
        if (!sameTarget) {
            setToken(new.id, null)
            clearOAuth(new.id)
        }
    }

    /**
     * Connect a preset for the first time: save its config and secrets, then run the normal
     * connection test. On failure the config is kept but disabled, so the user can edit and retry.
     */
    suspend fun connectPreset(
        presetId: String,
        values: Map<String, String>,
        secrets: Map<String, String>,
    ): Result<McpTestResult> {
        val config = presetConfig(presetId, values).getOrElse { return Result.failure(it) }
        val saved = savePreset(config).getOrElse { return Result.failure(it) }
        // \u53ea\u5199\u8be5\u9884\u8bbe\u58f0\u660e\u7684\u79d8\u5bc6\u5b57\u6bb5(\u975e\u7a7a);\u672a\u77e5\u5b57\u6bb5\u4e0d\u843d\u8fdb\u52a0\u5bc6\u5b58\u50a8,\u907f\u514d resolver \u6c38\u4e45\u62a5\u300c\u672a\u77e5\u5b57\u6bb5\u300d\u3002
        val declared = saved.presetSnapshot?.fields?.filter { it.secret }?.map { it.id }?.toSet()
        secrets.forEach { (fieldId, value) ->
            if (value.isNotBlank() && (declared == null || fieldId in declared)) setSecret(saved.id, fieldId, value)
        }
        val result = test(saved)
        if (result.isFailure) setEnabled(saved.id, false)
        return result
    }

    /** Resolve a saved preset config from its snapshot plus current field secrets (never the live catalog). */
    private fun resolvedPreset(config: McpServerConfig): com.orbit.assistant.core.cap.mcp.ResolvedMcpPreset? {
        val snapshot = config.presetSnapshot ?: return null
        return resolver.resolve(snapshot, config.fieldValues + fieldSecrets.all(config.id))
    }

    /** \u628a provisioner \u8fd4\u56de\u7684\u53ef\u6267\u884c\u76ee\u5f55\u524d\u7f00\u548c\u9884\u8bbe\u58f0\u660e\u7684 argv(\u9996\u4e2a\u5143\u7d20\u662f\u53ef\u6267\u884c\u540d)\u62fc\u6210\u6700\u7ec8 argv\u3002 */
    private fun composeArgv(prefix: List<String>, command: List<String>): List<String> =
        if (prefix.isEmpty() || command.isEmpty()) command
        else listOf(prefix.first() + "/" + command.first()) + command.drop(1)

    /** UI \u5728\u7528\u6237\u786e\u8ba4\u4e0b\u8f7d\u540e\u8c03\u7528;\u7ed1\u5b9a\u5305\u540d + \u7cbe\u786e\u7248\u672c + \u6765\u6e90\u3002 */
    fun acceptPackage(spec: McpPackageSpec) = packageConsent.accept(spec)

    /** \u8be5\u5305(\u540d + \u7cbe\u786e\u7248\u672c + \u6765\u6e90)\u662f\u5426\u5df2\u786e\u8ba4\u3002 */
    fun packageAccepted(spec: McpPackageSpec): Boolean = packageConsent.accepted(spec)

    fun validate(config: McpServerConfig): String? {
        if (config.name.isBlank()) return "name is required"
        config.presetSnapshot?.let { snapshot ->
            val secretIds = snapshot.fields.filter { it.secret }.map { it.id }.toSet()
            val leaked = secretIds.intersect(config.fieldValues.keys)
            if (leaked.isNotEmpty()) return "secret fields must not be stored in plain field values: ${leaked.sorted().joinToString()}"
            val declared = snapshot.fields.map { it.id }.toSet()
            val undeclared = config.fieldValues.keys - declared
            if (undeclared.isNotEmpty()) return "undeclared field values: ${undeclared.sorted().joinToString()}"
        } ?: run {
            if (config.fieldValues.isNotEmpty()) return "field values require a preset snapshot"
        }
        if (config.transport == "stdio") {
            if (config.command.isBlank()) return "command is required"
            if (config.command.length > 4000) return "command is too long"
            if (config.command.any { it == '\n' || it == '\u0000' }) return "command must be one line"
            return null
        }
        val url = config.url.toHttpUrlOrNull() ?: return "invalid URL"
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return "URL must not contain user info"
        if (isBlockedHost(url.host)) return "this host is not allowed"
        if (url.scheme == "http") {
            if (!config.allowLocalHttp) return "HTTP is only allowed for local/private servers after enabling it"
            if (!isLocalHost(url.host)) return "HTTP is only allowed for local/private hosts"
        } else if (url.scheme != "https") {
            return "URL must be https (or http for a local server)"
        }
        return null
    }

    suspend fun test(config: McpServerConfig, workspace: String = SETTINGS_WORKSPACE): Result<McpTestResult> {
        validate(config)?.let { return Result.failure(IllegalArgumentException(it)) }
        val headers = try {
            authHeaders(config)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _health.update { it + (config.id to healthFailure(e)) }
            return Result.failure(e)
        }
        val endpoint = open(config, headers, workspace).getOrElse { e ->
            _health.update { it + (config.id to healthFailure(e)) }
            return Result.failure(e)
        }
        return try {
            val name = when (endpoint) {
                is HttpMcpEndpoint -> endpoint.serverName
                is LegacySseMcpEndpoint -> endpoint.serverName
                is StdioMcpEndpoint -> endpoint.serverName
                else -> null
            }
            val instructions = when (endpoint) {
                is HttpMcpEndpoint -> endpoint.instructions
                is LegacySseMcpEndpoint -> endpoint.instructions
                is StdioMcpEndpoint -> endpoint.instructions
                else -> null
            }
            val result = McpTestResult(name, instructions, endpoint.tools().map { it.name })
            _health.update { it + (config.id to McpHealth(true, null, result.tools, System.currentTimeMillis())) }
            Result.success(result)
        } finally {
            (endpoint as? Closeable)?.close()
        }
    }

    /** \u5237\u65b0\u6240\u6709\u542f\u7528 server \u7684\u72b6\u6001(\u5e76\u884c)\u3002 */
    suspend fun testAll() = coroutineScope {
        _servers.value.filter { it.enabled }.map { config -> async { test(config) } }.awaitAll()
    }

    /**
     * \u4efb\u52a1\u5f00\u5934\u7528:\u8fde\u4e0a\u7684\u5f52 [owner](\u4efb\u52a1\u7684 [ResourceScope]),\u4efb\u52a1\u6536\u5c3e\u5173\u4f5c\u7528\u57df\u65f6\u4e00\u8d77\u5173\u6389;
     * \u53d6\u6d88\u843d\u5728\u8fde\u63a5\u4e2d\u9014\u6216\u521a\u8fde\u4e0a\u3001\u8fd8\u6ca1\u4ea4\u56de\u65f6\u4e5f\u4e0d\u6f0f(stdio server \u7684\u8fdb\u7a0b\u548c\u6c99\u7bb1\u79df\u7ea6\u8ddf\u7740\u653e\u6389)\u3002
     */
    suspend fun connectionsFor(
        owner: ResourceScope,
        resultStore: com.orbit.assistant.core.cap.mcp.McpResultStore? = null,
        workspace: String = SETTINGS_WORKSPACE,
        budgetMs: Long = CONNECT_BUDGET_MS,
    ): McpConnections = owner.acquire(Dispatchers.IO, { c: McpConnections -> c.close() }) { connections(resultStore, workspace, budgetMs) }

    /**
     * \u5e76\u884c\u8fde\u63a5\u6240\u6709\u542f\u7528\u9879;\u5355\u4e2a\u5931\u8d25\u53ea\u8bb0\u5f55,\u4e0d\u629b\u3002\u6574\u6bb5\u6700\u591a\u7b49 [budgetMs]:\u5230\u70b9\u8fd8\u6ca1\u8fde\u4e0a\u7684\u8fd9\u6b21\u4e0d\u63a5,
     * \u8bb0\u6210\u5931\u8d25(\u5065\u5eb7\u72b6\u6001\u91cc\u5199\u660e\u8d85\u65f6),\u4e0d\u62d6\u4f4f\u4efb\u52a1\u5f00\u5934;\u5df2\u7ecf\u8fde\u4e0a\u7684\u7167\u5e38\u7528\u3002\u88ab\u53d6\u6d88\u65f6\u8fde\u4e0a\u7684\u4e5f\u5173\u6389\u518d\u629b\u3002
     */
    suspend fun connections(
        resultStore: com.orbit.assistant.core.cap.mcp.McpResultStore? = null,
        workspace: String = SETTINGS_WORKSPACE,
        budgetMs: Long = CONNECT_BUDGET_MS,
    ): McpConnections {
        val enabled = _servers.value.filter { it.enabled }
        val done = ConcurrentHashMap<String, Result<McpConnection>>()
        try {
            withTimeoutOrNull(budgetMs) {
                coroutineScope {
                    enabled.map { config -> async { done[config.id] = attempt(config, resultStore, workspace) } }.awaitAll()
                }
            }
        } catch (e: Throwable) {
            done.values.forEach { r -> r.getOrNull()?.let { (it.endpoint as? Closeable)?.let { c -> runCatching { c.close() } } } }
            throw e
        }
        val late = "did not connect within ${(budgetMs + 999) / 1000} s; skipped for this task"
        val attempts = enabled.map { config ->
            config to (done[config.id] ?: Result.failure<McpConnection>(McpClientException(late)).also {
                _health.update { h -> h + (config.id to McpHealth(false, late, emptyList(), System.currentTimeMillis())) }
            })
        }
        val connected = attempts.mapNotNull { (c, r) -> r.getOrNull()?.let { c to it } }
        val failures = attempts.mapNotNull { (c, r) -> r.exceptionOrNull()?.let { c.id to (it.message ?: it.javaClass.simpleName) } }
        val closed = java.util.concurrent.atomic.AtomicBoolean(false)
        return McpConnections(
            connections = connected.map { it.second },
            // \u4efb\u52a1\u6536\u5c3e\u548c\u5b83\u7684 ResourceScope \u90fd\u4f1a\u5173;\u53ea\u5173\u4e00\u6b21
            close = {
                if (closed.compareAndSet(false, true)) connected.forEach { (it.second.endpoint as? Closeable)?.let { c -> runCatching { c.close() } } }
            },
            failures = failures,
        )
    }

    /** \u8fde\u4e00\u4e2a server \u5e76\u8bb0\u4e0b\u5065\u5eb7\u72b6\u6001\u3002 */
    private suspend fun attempt(
        config: McpServerConfig,
        resultStore: com.orbit.assistant.core.cap.mcp.McpResultStore?,
        workspace: String,
    ): Result<McpConnection> {
        val result = try {
            open(config, if (config.transport == "stdio") emptyMap() else authHeaders(config), workspace)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
        val connection: Result<McpConnection> = result.map { endpoint ->
            McpConnection(
                endpoint = endpoint,
                resultStore = resultStore,
                maxCostUnits = config.maxCostUnits,
                previewChars = config.previewChars,
                trust = if (config.trust == "trust-annotations") McpTrust.TrustAnnotations else McpTrust.Restricted,
                allowedTools = config.allowedTools?.toSet(),
                displayName = config.name,
            )
        }
        _health.update {
            it + (config.id to connection.fold(
                onSuccess = { c -> McpHealth(true, null, c.endpoint.tools().map { t -> t.name }, System.currentTimeMillis()) },
                onFailure = { e -> McpHealth(false, e.message ?: e.javaClass.simpleName, emptyList(), System.currentTimeMillis()) },
            ))
        }
        return connection
    }

    private suspend fun open(
        config: McpServerConfig,
        headers: Map<String, String>,
        workspace: String,
    ): Result<com.orbit.assistant.core.cap.mcp.McpEndpoint> = try {
        when (config.transport) {
            "stdio" -> {
                val launcher = stdio ?: throw IllegalStateException("stdio MCP servers are not available on this build")
                val resolved = if (config.presetId != null) resolvedPreset(config) else null
                val spec = config.presetSnapshot?.packageSpec
                val argv = if (spec != null) {
                    val provisioner = packageProvisioner
                        ?: throw SandboxError("mcp_package_unavailable", "Package installation is not available on this device.", recoverable = true)
                    composeArgv(
                        provisioner.prepare(workspace, spec, packageConsent.accepted(spec)),
                        resolved?.argv ?: emptyList(),
                    )
                } else {
                    resolved?.argv ?: parseStdioCommand(config.command)
                }
                val environment = resolved?.environment ?: emptyMap()
                StdioMcpEndpoint.connect(
                    serverId = config.id, command = argv, launcher = launcher, workspace = workspace,
                    environment = environment, timeoutSec = config.timeoutSec,
                    clientName = "Orbit", clientVersion = BuildConfig.VERSION_NAME,
                ).map { it as com.orbit.assistant.core.cap.mcp.McpEndpoint }
            }
            "http-sse" -> LegacySseMcpEndpoint.connect(
                serverId = config.id, url = config.url, http = http,
                headers = headers, timeoutSec = config.timeoutSec,
                clientName = "Orbit", clientVersion = BuildConfig.VERSION_NAME,
            ).map { it as com.orbit.assistant.core.cap.mcp.McpEndpoint }
            else -> HttpMcpEndpoint.connect(
                serverId = config.id, url = config.url, http = http,
                headers = headers, timeoutSec = config.timeoutSec,
                clientName = "Orbit", clientVersion = BuildConfig.VERSION_NAME,
            ).map { it as com.orbit.assistant.core.cap.mcp.McpEndpoint }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private suspend fun authHeaders(config: McpServerConfig): Map<String, String> {
        if (config.transport == "stdio") return emptyMap()
        // Preset with declared fields: resolve Bearer, secret headers and non-secret headers from
        // the saved snapshot + current secrets, so no secret ever lives in the plain config.
        if (config.auth == "fields") {
            return resolvedPreset(config)?.headers ?: config.headers
        }
        return buildMap {
            putAll(config.headers)
            if (config.auth == "oauth") {
                var tokens = oauthTokens(config.id) ?: throw McpOAuthException("oauth_login_required")
                if (!tokens.isFresh()) {
                    tokens = oauth.refresh(tokens)
                    setOAuthTokens(config.id, tokens)
                }
                put("Authorization", "Bearer ${tokens.accessToken}")
            } else if (config.auth == "token") {
                token(config.id)?.let { put("Authorization", "Bearer $it") }
            }
        }
    }

    @Synchronized fun oauthTokens(id: String): McpOAuthTokens? =
        loadSecrets()["oauth:$id"]?.let { runCatching { tokenJson.decodeFromString<McpOAuthTokens>(it) }.getOrNull() }

    @Synchronized fun setOAuthTokens(id: String, tokens: McpOAuthTokens) {
        val secrets = loadSecrets().toMutableMap()
        secrets["oauth:$id"] = tokenJson.encodeToString(tokens)
        saveSecrets(secrets)
    }

    @Synchronized fun clearOAuth(id: String) {
        val secrets = loadSecrets().toMutableMap()
        if (secrets.remove("oauth:$id") != null) saveSecrets(secrets)
    }

    /**
     * OAuth 2.1 \u767b\u5f55:\u53d1\u73b0\u6388\u6743\u670d\u52a1\u5668 → \u52a8\u6001\u6ce8\u518c\u672c\u673a\u56de\u8c03 → \u6253\u5f00\u6d4f\u89c8\u5668 → \u7b49\u56de\u8c03\u6362\u4ee4\u724c\u3002
     * [openBrowser] \u5728\u767b\u5f55\u5f00\u59cb\u65f6\u8c03\u7528\u4e00\u6b21(\u7531 UI \u6253\u5f00\u7cfb\u7edf\u6d4f\u89c8\u5668);\u6574\u4e2a\u6d41\u7a0b\u6700\u591a\u7b49 5 \u5206\u949f\u3002
     */
    suspend fun authorize(config: McpServerConfig, openBrowser: (String) -> Unit): Result<McpOAuthTokens> {
        validate(config)?.let { return Result.failure(IllegalArgumentException(it)) }
        val serverUrl = config.url.toHttpUrlOrNull() ?: return Result.failure(IllegalArgumentException("invalid URL"))
        return try {
            Result.success(LoopbackCallback.open().use { callback ->
                val server = oauth.discover(serverUrl)
                val redirect = callback.redirectUri(LoopbackCallback.HOST)
                val registration = oauth.register(server, redirect)
                val attempt = oauth.newAttempt(redirect)
                openBrowser(oauth.authorizeUrl(server, registration, attempt, server.resource))
                var tokens: McpOAuthTokens? = null
                var failure: Exception? = null
                callback.await(
                    timeoutMs = 5 * 60_000L,
                    accept = { it["state"] == attempt.state },
                ) { params ->
                    try {
                        val error = oauth.readCallbackError(params, attempt)
                        if (error != null) {
                            failure = error
                            oauthPage(false)
                        } else {
                            tokens = oauth.exchange(server, registration, oauth.readCode(params, attempt), attempt, server.resource)
                            tokens?.let { setOAuthTokens(config.id, it) }
                            oauthPage(true)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failure = e
                        oauthPage(false)
                    }
                } ?: throw McpOAuthException("oauth_timeout")
                failure?.let { throw it }
                tokens ?: throw McpOAuthException("oauth_no_token")
            })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun healthFailure(e: Throwable): McpHealth =
        McpHealth(false, e.message ?: e.javaClass.simpleName, emptyList(), System.currentTimeMillis())

    private fun oauthPage(ok: Boolean): String = if (ok) {
        "<html><body><h3>Orbit: \u767b\u5f55\u6210\u529f</h3><p>Sign-in complete. You can return to Orbit.</p></body></html>"
    } else {
        "<html><body><h3>Orbit: \u767b\u5f55\u5931\u8d25</h3><p>Sign-in failed. Return to Orbit and try again.</p></body></html>"
    }

    private fun loadServers(): List<McpServerConfig> = runCatching {
        if (!file.isFile) emptyList()
        else json.decodeFromString<List<McpServerConfig>>(file.readText())
    }.getOrDefault(emptyList())

    private fun saveConfigs(configs: List<McpServerConfig>) = atomicWrite(file) { json.encodeToString(configs) }

    private fun loadSecrets(): Map<String, String> = runCatching {
        if (!secretsFile.isFile) emptyMap()
        else {
            val text = String(cipher.decrypt(secretsFile.readBytes()), Charsets.UTF_8)
            val obj = Json.parseToJsonElement(text).jsonObject
            obj.entries.associate { (k, v) -> k to v.jsonPrimitive.content }
        }
    }.getOrDefault(emptyMap())

    private fun saveSecrets(secrets: Map<String, String>) {
        val text = JsonObject(secrets.mapValues { JsonPrimitive(it.value) }).toString()
        atomicWriteBytes(secretsFile) { cipher.encrypt(text.toByteArray(Charsets.UTF_8)) }
    }

    private fun atomicWrite(target: File, text: () -> String) {
        atomicWriteBytes(target) { text().toByteArray(Charsets.UTF_8) }
    }

    private fun atomicWriteBytes(target: File, bytes: () -> ByteArray) {
        dir.mkdirs()
        val tmp = File(target.path + ".tmp")
        tmp.writeBytes(bytes())
        Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    private fun isLocalHost(host: String): Boolean = LocalHosts.isPrivateOrMesh(host)

    companion object {
        /** \u8bbe\u7f6e\u9875\u6d4b\u8bd5 stdio server \u65f6\u7528\u7684\u6c99\u7bb1\u5de5\u4f5c\u533a;\u4efb\u52a1\u91cc\u7528\u5bf9\u8bdd ID\u3002 */
        const val SETTINGS_WORKSPACE = "mcp-settings"
        /**
         * \u4efb\u52a1\u5f00\u5934\u8fde\u63a5\u5916\u90e8 server \u6700\u591a\u7b49\u8fd9\u4e48\u4e45(\u6240\u6709 server \u4e00\u8d77\u7b97)\u3002\u5355\u4e2a server \u81ea\u5df1\u7684\u8d85\u65f6\u53ef\u4ee5\u957f\u5230\u51e0\u5206\u949f,
         * \u90a3\u662f\u7ed9\u5de5\u5177\u8c03\u7528\u7684;\u5f00\u5934\u53ea\u662f\u63e1\u624b,\u6162\u7684\u8fd9\u6b21\u5148\u4e0d\u63a5,\u4e0d\u8ba9\u4efb\u52a1\u4e00\u76f4\u505c\u5728\u300c\u51c6\u5907\u4e2d\u300d\u3002\u6c99\u7bb1\u91cc\u7684 stdio server \u8981\u8d77 PRoot,\u7559\u5f97\u5bbd\u4e00\u70b9\u3002
         */
        const val CONNECT_BUDGET_MS = 15_000L
    }

    private fun isBlockedHost(host: String): Boolean =
        host == "169.254.169.254" || host == "metadata.google.internal" ||
            host.startsWith("169.254.") || host == "0.0.0.0" || host == "::" || host == "[::]" ||
            host.startsWith("fd00:ec2:") || host.startsWith("fe80:")
}
