package com.orbit.assistant.plugin

import com.orbit.assistant.BuildConfig
import com.orbit.assistant.core.tool.PluginToolSpec
import com.orbit.assistant.core.learn.skills.PluginSkills
import com.orbit.assistant.core.tool.Risk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.File

/**
 * \u5df2\u5b89\u88c5\u63d2\u4ef6\u4e0e\u542f\u7528\u72b6\u6001\u7684\u552f\u4e00\u5165\u53e3\u3002\u78c1\u76d8\u5e03\u5c40\u89c1 `PluginInstaller`:
 * `files/plugins/<id>/` \u662f\u5305\u5185\u5bb9,`files/plugins/registry.json` \u53ea\u5b58\u5b89\u88c5\u4fe1\u606f\u4e0e\u542f\u505c\u5f00\u5173\u3002
 * \u542f\u52a8\u65f6\u6309\u76ee\u5f55\u91cc\u7684 manifest \u5bf9\u8d26,\u76ee\u5f55\u6d88\u5931\u7684\u8bb0\u5f55\u81ea\u52a8\u4e22\u5f03\u3002
 */
class PluginRegistry(
    private val filesDir: File,
    private val scope: CoroutineScope,
    private val appVersion: String = BuildConfig.VERSION_NAME,
    private val log: (String, Throwable?) -> Unit = { _, _ -> },
) {
    private val root = File(filesDir, "plugins")
    private val file = File(root, REGISTRY)
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
    private val lock = Any()
    private val _plugins = MutableStateFlow<List<PluginRecord>>(emptyList())

    val plugins: StateFlow<List<PluginRecord>> = _plugins.asStateFlow()

    private val skills = PluginSkillsProvider({ _plugins.value }, root, log)

    /** \u7ed9\u6280\u80fd\u76ee\u5f55\u7528\u7684\u53ea\u8bfb\u6765\u6e90:\u6bcf\u6b21\u67e5\u627e\u73b0\u8bfb\u542f\u505c\u72b6\u6001\u3002 */
    val skillsProvider: PluginSkills get() = skills

    init {
        reload()
    }

    /** \u4efb\u52a1\u5f00\u59cb\u65f6\u56fa\u5b9a\u4e00\u4efd,\u672c\u6b21\u4efb\u52a1\u91cc\u542f\u7528/\u505c\u7528\u4ece\u4e0b\u4e00\u6b21\u4efb\u52a1\u751f\u6548\u3002 */
    fun skillsSnapshot(): PluginSkills = skills.snapshot()

    fun enabledPlugins(): List<PluginRecord> = _plugins.value.filter { it.enabled }

    fun record(id: String): PluginRecord? = _plugins.value.firstOrNull { it.id == id }

    fun manifest(id: String): PluginManifest? {
        if (!PluginManifest.ID.matches(id)) return null
        return runCatching { PluginManifest.parse(File(File(root, id), PluginInstaller.MANIFEST).readText()) }
            .onFailure { log("could not read manifest of $id", it) }
            .getOrNull()
    }

    /** \u542f\u7528\u63d2\u4ef6\u7684\u5de5\u5177\u89c4\u683c(\u540d\u5b57\u62fc\u6210 `plugin_<id\u53bb\u70b9>_<\u5de5\u5177\u540d>`);\u811a\u672c\u76ee\u5f55\u662f\u63d2\u4ef6\u76ee\u5f55\u3002 */
    fun toolSpecs(): List<PluginToolSpec> = enabledPlugins().flatMap { record ->
        val m = manifest(record.id) ?: return@flatMap emptyList<PluginToolSpec>()
        val dir = pluginDir(record.id) ?: return@flatMap emptyList<PluginToolSpec>()
        m.tools.map { tool ->
            PluginToolSpec(
                name = "plugin_${record.id.replace('.', '_')}_${tool.name}",
                description = tool.description,
                scriptPath = tool.script ?: "",
                scriptDir = dir,
                inputSchema = tool.inputSchema ?: JsonObject(emptyMap()),
                timeoutSec = tool.timeoutSec,
                risk = tool.risk.toRisk(),
            )
        }.distinctBy { it.name }
    }

    /** \u91cd\u65b0\u626b\u76ee\u5f55\u5bf9\u8d26;\u542f\u52a8\u65f6\u548c\u5b89\u88c5\u540e\u8c03\u7528\u3002 */
    fun reload() = synchronized(lock) {
        root.mkdirs()
        val stored = readRegistry()
        val known = stored.associateBy { it.id }
        val found = mutableListOf<PluginRecord>()
        val dirs = root.listFiles()
            ?.filter { it.isDirectory && it.name != STAGING && it.name != TRASH }
            .orEmpty()
            .sortedBy { it.name }
        for (dir in dirs) {
            val manifest = runCatching { PluginManifest.parse(File(dir, PluginInstaller.MANIFEST).readText()) }
                .onFailure { log("could not read ${dir.name}/manifest.json", it) }
                .getOrNull() ?: continue
            // \u76ee\u5f55\u540d\u5fc5\u987b\u548c manifest id \u4e00\u81f4,\u907f\u514d\u8bfb\u5230\u522b\u7684\u63d2\u4ef6\u7684\u6570\u636e
            if (manifest.id != dir.name) {
                log("ignoring ${dir.name}: manifest id is ${manifest.id}", null)
                continue
            }
            if (manifest.validate(appVersion).isNotEmpty()) continue
            val old = known[manifest.id]
            found += PluginRecord(
                id = manifest.id,
                name = manifest.name,
                version = manifest.version,
                enabled = old?.enabled ?: true,
                installedAt = old?.installedAt ?: dir.lastModified(),
                skillNames = manifest.skills.map { it.name },
                description = manifest.description,
                permissions = manifest.permissions,
            )
        }
        val next = found.sortedBy { it.name.lowercase() }
        _plugins.value = next
        if (next != stored) writeRegistry(next)
    }

    fun reloadAsync(): Job = scope.launch(Dispatchers.IO) { reload() }

    /** \u5b89\u88c5\u5668\u6210\u529f\u628a\u76ee\u5f55\u6362\u5165\u540e\u767b\u8bb0;\u540c id \u5347\u7ea7\u4fdd\u7559\u539f\u6765\u7684\u542f\u7528\u72b6\u6001\u548c\u5b89\u88c5\u65f6\u95f4\u3002 */
    fun install(record: PluginRecord) = synchronized(lock) {
        val old = _plugins.value.firstOrNull { it.id == record.id }
        val merged = record.copy(
            enabled = old?.enabled ?: true,
            installedAt = old?.installedAt ?: record.installedAt,
        )
        val next = (_plugins.value.filter { it.id != merged.id } + merged).sortedBy { it.name.lowercase() }
        _plugins.value = next
        writeRegistry(next)
    }

    fun setEnabled(id: String, enabled: Boolean) = synchronized(lock) {
        val next = _plugins.value.map { if (it.id == id) it.copy(enabled = enabled) else it }
        _plugins.value = next
        writeRegistry(next)
    }

    /** \u5220\u63d2\u4ef6\u76ee\u5f55\u4e0e\u6ce8\u518c\u8868\u9879;\u7528\u6237\u5bf9\u8bdd/\u8bb0\u5fc6\u4e0d\u53d7\u5f71\u54cd\u3002 */
    fun uninstall(id: String): Boolean = synchronized(lock) {
        if (!PluginManifest.ID.matches(id)) return@synchronized false
        val next = _plugins.value.filter { it.id != id }
        if (next.size == _plugins.value.size) return@synchronized false
        File(root, id).deleteRecursively()
        _plugins.value = next
        writeRegistry(next)
        true
    }

    fun pluginDir(id: String): File? =
        if (PluginManifest.ID.matches(id) && _plugins.value.any { it.id == id }) File(root, id) else null

    private fun readRegistry(): List<PluginRecord> {
        if (!file.isFile) return emptyList()
        return runCatching { json.decodeFromString<RegistryFile>(file.readText()).plugins }
            .onFailure { log("could not read $REGISTRY", it) }
            .getOrDefault(emptyList())
    }

    private fun writeRegistry(records: List<PluginRecord>) {
        root.mkdirs()
        val tmp = File(root, "$REGISTRY.tmp")
        tmp.writeText(json.encodeToString(RegistryFile(plugins = records)))
        if (!tmp.renameTo(file)) {
            file.delete()
            check(tmp.renameTo(file)) { "cannot write $REGISTRY" }
        }
    }

    @Serializable
    private data class RegistryFile(val schema: Int = 1, val plugins: List<PluginRecord> = emptyList())

    private companion object {
        const val REGISTRY = "registry.json"
        const val STAGING = ".staging"
        const val TRASH = ".trash"
    }
}

/** \u63d2\u4ef6\u5de5\u5177\u58f0\u660e\u7684\u98ce\u9669\u7b49\u7ea7(manifest \u91cc\u7684\u5b57\u7b26\u4e32)\u6620\u5c04\u5230 core \u7684 [Risk];\u4e0d\u8ba4\u8bc6\u7684\u6309\u53ea\u8bfb\u7b97\u3002 */
private fun String?.toRisk(): Risk = when (this?.lowercase()) {
    "write" -> Risk.Write
    "external" -> Risk.External
    else -> Risk.Read
}
