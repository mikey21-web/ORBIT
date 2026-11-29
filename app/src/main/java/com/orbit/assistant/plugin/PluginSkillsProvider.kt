package com.orbit.assistant.plugin

import com.orbit.assistant.core.learn.knowledge.FrontMatter
import com.orbit.assistant.core.learn.knowledge.GuideInfo
import com.orbit.assistant.core.learn.skills.PLUGIN_KIND
import com.orbit.assistant.core.learn.skills.PluginSkills
import java.io.File

/**
 * \u4ece `files/plugins/<id>/skills/<name>/SKILL.md` \u8bfb\u5df2\u542f\u7528\u63d2\u4ef6\u7684\u6280\u80fd\u3002
 * \u6280\u80fd\u540d\u662f `<pluginId>/<name>`;\u574f\u6389\u7684\u6280\u80fd\u8df3\u8fc7,\u4e0d\u8ba9\u6574\u4e2a\u63d2\u4ef6\u6d88\u5931\u3002
 * [plugins] \u6bcf\u6b21\u8c03\u7528\u73b0\u53d6,\u505c\u7528\u540e\u4e0b\u4e00\u6b21\u67e5\u627e\u5c31\u770b\u4e0d\u5230;\u4efb\u52a1\u5f00\u59cb\u65f6\u53ef\u7528 [snapshot] \u56fa\u5b9a\u4e00\u4efd\u3002
 */
class PluginSkillsProvider(
    private val plugins: () -> List<PluginRecord>,
    private val root: File,
    private val log: (String, Throwable?) -> Unit = { _, _ -> },
) : PluginSkills {

    private class SkillRef(val pluginId: String, val info: GuideInfo, val markdown: File)

    override fun entries(): List<GuideInfo> = load().map { it.info }

    override fun read(info: GuideInfo, file: String): String? =
        load().firstOrNull { it.info.name == info.name }?.let { readFile(it, file) }

    /** \u4efb\u52a1\u5f00\u59cb\u65f6\u7684\u56fa\u5b9a\u5feb\u7167:\u672c\u6b21\u4efb\u52a1\u91cc\u542f\u7528/\u505c\u7528\u4ece\u4e0b\u4e00\u6b21\u4efb\u52a1\u751f\u6548\u3002 */
    fun snapshot(): PluginSkills {
        val refs = load()
        return object : PluginSkills {
            override fun entries(): List<GuideInfo> = refs.map { it.info }
            override fun read(info: GuideInfo, file: String): String? =
                refs.firstOrNull { it.info.name == info.name }?.let { readFile(it, file) }
        }
    }

    private fun load(): List<SkillRef> {
        val out = mutableListOf<SkillRef>()
        for (record in plugins().filter { it.enabled }) {
            val dir = File(root, record.id)
            val manifest = runCatching { PluginManifest.parse(File(dir, "manifest.json").readText()) }
                .onFailure { log("could not read manifest of ${record.id}", it) }
                .getOrNull() ?: continue
            for (skill in manifest.skills) {
                runCatching { ref(record, dir, skill) }
                    .onFailure { log("could not load skill ${record.id}/${skill.name}", it) }
                    .getOrNull()?.let { out += it }
            }
        }
        return out
    }

    private fun ref(record: PluginRecord, pluginDir: File, skill: PluginSkillDecl): SkillRef? {
        if (!PluginManifest.SKILL_NAME.matches(skill.name)) return null
        if (skill.path != "skills/${skill.name}" || skill.path.contains("..")) return null
        val base = pluginDir.canonicalFile
        val dir = File(base, skill.path).canonicalFile
        if (!dir.path.startsWith(base.path + File.separator)) return null
        val markdown = File(dir, SKILL_FILE)
        if (!markdown.isFile) return null
        // \u9632\u7b26\u53f7\u94fe\u63a5\u628a SKILL.md \u6307\u5230\u63d2\u4ef6\u76ee\u5f55\u5916
        if (!markdown.canonicalFile.path.startsWith(dir.path + File.separator)) return null
        val (meta, body) = FrontMatter.parse(markdown.readText())
        if (body.isBlank()) return null
        fun one(key: String) = (meta[key] as? String)?.takeIf { it.isNotEmpty() }
        fun many(key: String) = (meta[key] as? List<*>)?.filterIsInstance<String>() ?: listOfNotNull(one(key))
        val apps = many("apps")
        val domains = many("domains")
        return SkillRef(
            pluginId = record.id,
            info = GuideInfo(
                kind = PLUGIN_KIND,
                name = "${record.id}/${skill.name}",
                display = skill.display?.takeIf { it.isNotEmpty() } ?: one("display") ?: skill.name,
                description = one("description").orEmpty(),
                aliases = many("aliases"),
                terms = apps + domains,
                files = listOf(SKILL_FILE),
                apps = apps,
                sites = many("sites") + domains,
            ),
            markdown = markdown,
        )
    }

    private fun readFile(ref: SkillRef, file: String): String? {
        if (file != SKILL_FILE) return null
        return runCatching {
            FrontMatter.parse(ref.markdown.readText()).second.takeIf { it.isNotBlank() }
        }.onFailure { log("could not read ${ref.info.name}", it) }.getOrNull()
    }

    private companion object {
        const val SKILL_FILE = "SKILL.md"
    }
}
