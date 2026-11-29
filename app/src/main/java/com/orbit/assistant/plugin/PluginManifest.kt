package com.orbit.assistant.plugin

import com.orbit.assistant.BuildConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** \u63d2\u4ef6 manifest(Schema 1);P1a \u53ea\u63a5\u53d7\u6280\u80fd,P1b/P2/P3 \u518d\u9010\u6b65\u653e\u5f00\u5de5\u5177\u3001\u9875\u9762\u4e0e\u8bbe\u7f6e\u3002 */
@Serializable
data class PluginManifest(
    val schema: Int = 0,
    val id: String = "",
    val name: String = "",
    val version: String = "",
    val kind: String = KIND_CAPABILITY,
    val minApp: String? = null,
    val author: String? = null,
    val description: String? = null,
    val permissions: List<String> = emptyList(),
    val tools: List<PluginToolDecl> = emptyList(),
    val skills: List<PluginSkillDecl> = emptyList(),
    val pages: List<PluginPageDecl> = emptyList(),
    val settings: List<PluginSettingDecl> = emptyList(),
    val promptTransform: String? = null,
) {
    /**
     * \u6821\u9a8c manifest;\u8fd4\u56de\u95ee\u9898\u7f16\u7801(\u7a7a\u8868\u793a\u901a\u8fc7)\u3002P1a \u7684 fail closed:\u53ea\u63a5\u53d7\u53ea\u5e26\u6280\u80fd\u7684\u63d2\u4ef6,
     * \u4efb\u4f55\u6743\u9650\u3001\u5de5\u5177\u3001\u9875\u9762\u6216\u8bbe\u7f6e\u90fd\u62d2\u7edd\u5b89\u88c5\u3002[currentAppVersion] \u7528\u4e8e `minApp` \u6bd4\u8f83\u3002
     */
    fun validate(currentAppVersion: String = BuildConfig.VERSION_NAME): List<String> = buildList {
        if (schema != SCHEMA) add(ERR_SCHEMA)
        if (!ID.matches(id)) add(ERR_ID)
        if (name.isBlank()) add(ERR_NAME)
        if (!SemVer.isValid(version)) add(ERR_VERSION)
        if (kind != KIND_CAPABILITY) add(ERR_KIND)
        minApp?.let {
            if (!SemVer.isValid(it)) add(ERR_MIN_APP)
            else if (SemVer.compare(it, currentAppVersion) > 0) add(ERR_MIN_APP_TOO_HIGH)
        }
        for (p in permissions) if (p !in ALLOWED_PLUGIN_PERMISSIONS) add(ERR_INVALID_PERMISSION)
        if (pages.isNotEmpty() || settings.isNotEmpty()) add(ERR_ONLY_SKILLS)
        val toolNames = mutableSetOf<String>()
        for (t in tools) {
            if (!validScriptPath(t.script)) add(ERR_SCRIPT_NOT_SH)
            if (!toolNames.add(t.name)) add(ERR_TOOL)
        }
        if (promptTransform != null && !validScriptPath(promptTransform)) add(ERR_INVALID_PROMPT_TRANSFORM)
        val seen = mutableSetOf<String>()
        for (s in skills) {
            if (!SKILL_NAME.matches(s.name) || !seen.add(s.name)) add(ERR_SKILL)
            // \u6280\u80fd\u76ee\u5f55\u53ea\u80fd\u662f\u5305\u5185 skills/<name>,\u4e0d\u5141\u8bb8 ..\u3001\u7edd\u5bf9\u8def\u5f84\u6216\u522b\u540d
            if (s.path != "skills/${s.name}" || s.path.contains("..")) add(ERR_SKILL_PATH)
        }
    }

    companion object {
        const val SCHEMA = 1
        const val KIND_CAPABILITY = "capability"

        /** \u5168\u5c40\u552f\u4e00\u7684\u63d2\u4ef6 id;\u540c\u65f6\u7528\u4f5c `files/plugins/<id>/` \u76ee\u5f55\u540d,\u6b63\u5219\u4fdd\u8bc1\u62fc\u4e0d\u51fa\u8def\u5f84\u3002 */
        val ID = Regex("^[a-z0-9]+(\\.[a-z0-9_-]+)+$")
        val SKILL_NAME = Regex("^[a-z0-9]+(?:-[a-z0-9]+)*$")

        const val ERR_SCHEMA = "schema_unsupported"
        const val ERR_ID = "invalid_id"
        const val ERR_NAME = "missing_name"
        const val ERR_VERSION = "invalid_version"
        const val ERR_KIND = "unsupported_kind"
        const val ERR_MIN_APP = "invalid_min_app"
        const val ERR_MIN_APP_TOO_HIGH = "app_too_old"
        const val ERR_PERMISSIONS = "permissions_unsupported"
        const val ERR_ONLY_SKILLS = "only_skills_supported"
        const val ERR_SCRIPT_NOT_SH = "script_not_sh"
        const val ERR_INVALID_PERMISSION = "invalid_permission"
        const val ERR_INVALID_PROMPT_TRANSFORM = "invalid_prompt_transform"
        const val ERR_TOOL = "invalid_tool"
        const val ERR_SKILL = "invalid_skill"
        const val ERR_SKILL_PATH = "invalid_skill_path"

        private val json = Json { ignoreUnknownKeys = true }

        /** \u672a\u77e5\u5b57\u6bb5\u5ffd\u7565(\u5411\u524d\u517c\u5bb9);\u683c\u5f0f\u9519\u8bef\u629b [kotlinx.serialization.SerializationException]\u3002 */
        fun parse(text: String): PluginManifest = json.decodeFromString(text)
    }
}

@Serializable
data class PluginToolDecl(
    val name: String = "",
    val description: String = "",
    val script: String? = null,
    val timeoutSec: Int = 60,
    val risk: String? = null,
    val annotations: Map<String, Boolean> = emptyMap(),
    val maxCostUnits: Int? = null,
    val inputSchema: JsonObject? = null,
)

@Serializable
data class PluginSkillDecl(val name: String = "", val path: String = "", val display: String? = null)

@Serializable
data class PluginPageDecl(val id: String = "", val entry: String = "", val title: String? = null)

@Serializable
data class PluginSettingDecl(val key: String = "", val type: String = "string", val label: String? = null)

/** \u6ce8\u518c\u8868\u91cc\u7684\u4e00\u6761;manifest \u662f\u5185\u5bb9\u771f\u6e90,\u8fd9\u91cc\u5b58\u542f\u7528\u72b6\u6001\u4e0e\u5b89\u88c5\u4fe1\u606f\u3002 */
@Serializable
data class PluginRecord(
    val id: String,
    val name: String,
    val version: String,
    val enabled: Boolean = true,
    val installedAt: Long = 0,
    val skillNames: List<String> = emptyList(),
    val description: String? = null,
    val permissions: List<String> = emptyList(),
)

/** \u8bed\u4e49\u5316\u7248\u672c\u7684\u89e3\u6790\u4e0e\u6bd4\u8f83(\u53ea\u7528\u4e8e `minApp`)\u3002 */
internal object SemVer {
    private val RE = Regex(
        "^(0|[1-9]\\d*)\\.(0|[1-9]\\d*)\\.(0|[1-9]\\d*)" +
            "(?:-((?:0|[1-9]\\d*|\\d*[A-Za-z-][0-9A-Za-z-]*)(?:\\.(?:0|[1-9]\\d*|\\d*[A-Za-z-][0-9A-Za-z-]*))*))?" +
            "(?:\\+[0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*)?$",
    )

    fun isValid(version: String): Boolean = RE.matches(version)

    /** -1/0/1;\u6784\u5efa\u5143\u6570\u636e\u4e0d\u53c2\u4e0e\u6bd4\u8f83,\u9884\u53d1\u5e03\u7248\u672c\u4f4e\u4e8e\u540c\u7248\u672c\u6b63\u5f0f\u7248\u3002 */
    fun compare(a: String, b: String): Int {
        val (ac, ap) = parts(a) ?: return a.compareTo(b)
        val (bc, bp) = parts(b) ?: return a.compareTo(b)
        for (i in 0 until 3) ac[i].compareTo(bc[i]).let { if (it != 0) return it.sign() }
        if (ap == null && bp == null) return 0
        if (ap == null) return 1
        if (bp == null) return -1
        val ai = ap.split('.')
        val bi = bp.split('.')
        for (i in 0 until minOf(ai.size, bi.size)) {
            val x = ai[i]
            val y = bi[i]
            val xn = x.toIntOrNull()
            val yn = y.toIntOrNull()
            val c = when {
                xn != null && yn != null -> xn.compareTo(yn)
                xn != null -> -1
                yn != null -> 1
                else -> x.compareTo(y)
            }
            if (c != 0) return c.sign()
        }
        return ai.size.compareTo(bi.size).sign()
    }

    private fun parts(version: String): Pair<List<Int>, String?>? {
        val m = RE.matchEntire(version) ?: return null
        return listOf(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) to
            m.groupValues[4].takeIf { it.isNotEmpty() }
    }

    private fun Int.sign(): Int = if (this < 0) -1 else if (this > 0) 1 else 0
}

/** \u63d2\u4ef6\u811a\u672c\u76ee\u524d\u80fd\u58f0\u660e\u7684\u6743\u9650\u767d\u540d\u5355;\u4e0d\u5728\u8fd9\u91cc\u7684\u4e00\u5f8b\u62d2\u88c5\u3002 */
private val ALLOWED_PLUGIN_PERMISSIONS = setOf("run-scripts", "rewrite-prompt")

/** \u811a\u672c\u8def\u5f84\u5fc5\u987b\u843d\u5728\u63d2\u4ef6\u5305\u5185\u4e14\u662f `.sh`:\u975e\u7a7a\u3001\u4ee5 `.sh` \u7ed3\u5c3e\u3001\u975e\u7edd\u5bf9\u8def\u5f84\u3001\u65e0\u53cd\u659c\u6760\u3001\u4e0d\u542b `..` \u6216\u7a7a\u6bb5\u3002 */
private fun validScriptPath(p: String?): Boolean =
    p != null && p.endsWith(".sh") && !p.startsWith("/") && !p.contains('\\') &&
        p.split('/').none { it == ".." || it.isEmpty() }
