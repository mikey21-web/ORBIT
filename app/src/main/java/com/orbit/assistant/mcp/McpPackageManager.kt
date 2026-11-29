package com.orbit.assistant.mcp

import com.orbit.assistant.core.cap.mcp.McpPackageSpec
import com.orbit.assistant.core.cap.sandbox.SandboxPort
import com.orbit.assistant.core.workspace.SandboxError
import com.orbit.assistant.core.workspace.SandboxPaths

/**
 * stdio \u5305\u7684\u5b89\u88c5\u4e0e\u7f13\u5b58:\u5b89\u88c5\u5230\u5de5\u4f5c\u533a\u53d7\u63a7\u7f13\u5b58,\u8fd4\u56de\u5b89\u88c5\u540e\u53ef\u6267\u884c\u6587\u4ef6\u6240\u5728\u76ee\u5f55\u7684 argv \u524d\u7f00,
 * \u4e0d\u6267\u884c MCP \u670d\u52a1\u672c\u8eab\u3002\u8c03\u7528\u65b9\u628a\u524d\u7f00\u4e0e\u9884\u8bbe\u58f0\u660e\u7684 argv \u62fc\u6210\u6700\u7ec8\u547d\u4ee4\u3002
 *
 * \u5b89\u5168:\u672a\u786e\u8ba4\u6216\u672a\u7f13\u5b58\u65f6\u4e0d\u4e0b\u8f7d;\u5b89\u88c5\u53ea\u5728 [confirmed] \u65f6\u8fdb\u884c;\u6210\u529f\u540e\u539f\u5b50\u5199\u5165\u6210\u529f\u6807\u8bb0,\u4e2d\u65ad/\u5931\u8d25\u4e0d\u7559\u6807\u8bb0\u3001
 * \u53ef\u91cd\u8bd5;\u79d8\u5bc6\u53ea\u7ecf Task 5 \u7684\u73af\u5883\u53d8\u91cf\u8fdb\u8fdb\u7a0b,\u7edd\u4e0d\u8fdb\u5165\u8fd9\u91cc\u751f\u6210\u7684 argv\u3002
 */
interface McpPackageProvisioner {
    /**
     * \u786e\u4fdd [spec] \u5df2\u88c5\u8fdb\u5171\u4eab\u5305\u7f13\u5b58\u7684 [workspace] \u89c6\u56fe,\u8fd4\u56de argv \u524d\u7f00(\u5355\u5143\u7d20:\u53ef\u6267\u884c\u6587\u4ef6\u76ee\u5f55,\u5982
     * `/opt/orbit/mcp-cache/npm-<\u540d>-<\u7248\u672c>/node_modules/.bin`)\u3002\u672a\u7f13\u5b58\u4e14 [confirmed] \u4e3a false \u65f6\u629b
     * `mcp_package_consent`;\u4e0b\u8f7d/\u5b89\u88c5\u5931\u8d25\u629b\u53ef\u91cd\u8bd5\u7684 `mcp_package_install_failed`\u3002
     */
    suspend fun prepare(workspace: String, spec: McpPackageSpec, confirmed: Boolean): List<String>
}

class McpPackageManager(
    private val port: SandboxPort,
    private val networkAllowed: () -> Boolean = { port.networkAllowed() },
) : McpPackageProvisioner {

    override suspend fun prepare(workspace: String, spec: McpPackageSpec, confirmed: Boolean): List<String> {
        val cache = cacheDir(spec)
        val marker = "$cache/.ok"
        if (probe(workspace, listOf("test", "-f", marker))) return prefix(spec, cache)
        if (!confirmed) throw consentError(spec)
        requireSupported(spec)
        if (!networkAllowed()) {
            throw SandboxError("mcp_package_network", "The sandbox has no network access, so this package cannot be installed. Turn on network access and try again.", recoverable = true)
        }
        val result = port.run(workspace, installArgv(spec, cache), null, INSTALL_TIMEOUT_MS) { }
        if (result.exitCode != 0) {
            runCatching { port.run(workspace, listOf("rm", "-rf", cache), null, CLEANUP_TIMEOUT_MS) {} }
            throw SandboxError(
                "mcp_package_install_failed",
                "Installing ${spec.name} ${spec.version} failed: " + result.output.trim().takeLast(400),
                recoverable = true,
            )
        }
        port.run(workspace, listOf("mkdir", "-p", cache), null, CLEANUP_TIMEOUT_MS) {}
        port.run(workspace, listOf("touch", marker), null, CLEANUP_TIMEOUT_MS) {}
        return prefix(spec, cache)
    }

    private suspend fun probe(workspace: String, argv: List<String>): Boolean =
        port.run(workspace, argv, null, PROBE_TIMEOUT_MS) {}.exitCode == 0

    private fun prefix(spec: McpPackageSpec, cache: String): List<String> = when (spec.ecosystem) {
        "npm" -> listOf("$cache/node_modules/.bin")
        "pypi" -> listOf("$cache/bin")
        else -> emptyList()
    }

    private fun installArgv(spec: McpPackageSpec, cache: String): List<String> = when (spec.ecosystem) {
        "npm" -> listOf("npm", "install", "${spec.name}@${spec.version}", "--ignore-scripts", "--no-audit", "--no-fund", "--no-save", "--prefix", cache)
        "pypi" -> listOf("python3", "-m", "pip", "install", "${spec.name}==${spec.version}", "--only-binary=:all:", "--prefix", cache)
        else -> emptyList()
    }

    private fun requireSupported(spec: McpPackageSpec) {
        if (spec.ecosystem !in setOf("npm", "pypi")) {
            throw SandboxError("mcp_package_unsupported", "Packages from ${spec.ecosystem} are not supported for stdio servers.", recoverable = false)
        }
    }

    private fun consentError(spec: McpPackageSpec): SandboxError = SandboxError(
        "mcp_package_consent",
        "This stdio server needs to install ${spec.name} ${spec.version} from ${spec.source}. Confirm to download and install it.",
        recoverable = true,
    )

    private fun cacheDir(spec: McpPackageSpec): String {
        val safe = spec.name.map { if (it.isLetterOrDigit() || it == '.' || it == '-' || it == '_') it else '_' }.joinToString("")
        return "${SandboxPaths.MCP_CACHE}/${spec.ecosystem}-$safe-${spec.version}"
    }

    private companion object {
        const val PROBE_TIMEOUT_MS = 15_000L
        const val CLEANUP_TIMEOUT_MS = 30_000L
        const val INSTALL_TIMEOUT_MS = 5 * 60_000L
    }
}
