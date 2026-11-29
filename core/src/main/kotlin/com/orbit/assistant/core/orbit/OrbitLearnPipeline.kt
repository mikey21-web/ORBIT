package com.orbit.assistant.core.orbit

import com.orbit.assistant.core.learn.skills.PersonalSkill
import com.orbit.assistant.core.learn.skills.PersonalSkills
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.UUID

data class RepoInspection(
    val owner: String,
    val name: String,
    val description: String,
    val license: String,
    val defaultBranch: String,
    val files: List<String>,
    val buildSystems: List<String>,
)

data class SkillDraft(
    val id: String,
    val repoUrl: String,
    val skillName: String,
    val markdown: String,
    val license: String,
    val risk: String,
    val summary: String,
)

data class SkillTestResult(val passed: Boolean, val detail: String)

interface SkillTestRunner {
    fun test(markdown: String): SkillTestResult
}

class MockSkillTestRunner : SkillTestRunner {
    override fun test(markdown: String): SkillTestResult = SkillTestResult(
        passed = markdown.length < 20_000,
        detail = "static review only; no code executed",
    )
}

class InMemoryPersonalSkills : PersonalSkills {
    private val active = LinkedHashMap<String, PersonalSkill>()
    private val pending = LinkedHashMap<String, PersonalSkill>()

    override fun list(): List<PersonalSkill> = active.values.toList()
    override fun get(name: String): PersonalSkill? = active[name]
    override fun put(s: PersonalSkill) { active[s.name] = s }
    override fun remove(name: String) { active.remove(name) }

    override fun update(name: String, transform: (PersonalSkill) -> PersonalSkill?): PersonalSkill? {
        val current = active[name] ?: return null
        val next = transform(current) ?: return null
        active[name] = next
        return next
    }

    override fun pending(): List<PersonalSkill> = pending.values.toList()
    override fun drafts(): Map<String, PersonalSkill> = pending.toMap()
    override fun putPending(id: String, s: PersonalSkill) { pending[id] = s }

    override fun approve(id: String, editedMarkdown: String?): PersonalSkill? {
        val draft = pending.remove(id) ?: return null
        val approved = draft.copy(
            markdown = editedMarkdown ?: draft.markdown,
            status = com.orbit.assistant.core.learn.skills.SkillStatus.trial,
        )
        active[approved.name] = approved
        return approved
    }

    override fun reject(id: String) { pending.remove(id) }
}

class OrbitLearnPipeline(
    private val http: OkHttpClient = OkHttpClient(),
    private val apiBase: String = "https://api.github.com",
    private val rawBase: String = "https://raw.githubusercontent.com",
    private val skillDir: File = File("skills/orbit-learn"),
    private val runner: SkillTestRunner = MockSkillTestRunner(),
    private val skills: PersonalSkills = InMemoryPersonalSkills(),
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val drafts = LinkedHashMap<String, SkillDraft>()
    private val tests = LinkedHashMap<String, SkillTestResult>()

    fun inspect(input: String): RepoInspection {
        val (owner, repo) = parseRepo(input)
        val repoJson = getJson("$apiBase/repos/$owner/$repo")
        val fullName = repoJson["full_name"]?.jsonPrimitive?.content ?: "$owner/$repo"
        val description = repoJson["description"]?.jsonPrimitive?.content.orEmpty()
        val branch = repoJson["default_branch"]?.jsonPrimitive?.content ?: "main"
        val license = runCatching {
            getJson("$apiBase/repos/$owner/$repo/license")["license"]?.jsonObject?.get("spdx_id")?.jsonPrimitive?.content
        }.getOrNull() ?: "unknown"
        val treeJson = runCatching { getJson("$apiBase/repos/$owner/$repo/git/trees/$branch?recursive=1") }.getOrNull()
        val files = treeJson?.get("tree")?.jsonArray?.mapNotNull {
            it.jsonObject["path"]?.jsonPrimitive?.content
        }.orEmpty()
        val buildFiles = setOf("build.gradle.kts", "build.gradle", "pom.xml", "pyproject.toml", "package.json", "Cargo.toml", "go.mod")
        return RepoInspection(
            owner = owner,
            name = repo,
            description = description,
            license = license,
            defaultBranch = branch,
            files = files,
            buildSystems = files.filter { buildFiles.contains(File(it).name) }.distinct(),
        ).copy(owner = fullName.substringBefore('/', owner))
    }

    fun draft(inspection: RepoInspection): SkillDraft {
        val skillName = "learned-" + inspection.name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(32)
        val risk = when (inspection.license.lowercase()) {
            "mit", "apache-2.0", "bsd-2-clause", "bsd-3-clause" -> "review-required"
            else -> "license-review-required"
        }
        val markdown = buildString {
            appendLine("---")
            appendLine("name: $skillName")
            appendLine("description: Skill learned from ${inspection.owner}/${inspection.name}")
            appendLine("source: imported")
            appendLine("---")
            appendLine()
            appendLine("# ${inspection.name}")
            appendLine()
            appendLine(inspection.description.ifBlank { "Repository: ${inspection.owner}/${inspection.name}" })
            appendLine()
            appendLine("License: ${inspection.license}. Build files: ${inspection.buildSystems.joinToString(", ")}.")
            appendLine()
            appendLine("This skill is a review artifact. No code was executed and no privileges were granted.")
            appendLine()
            appendLine("## Entry")
            appendLine("User asks to use the learned ${inspection.name} capability.")
            appendLine()
            appendLine("## Steps")
            appendLine("1. Confirm the user wants this learned capability.")
            appendLine("2. Use only approved tools and report evidence.")
            appendLine()
            appendLine("## Common mistakes")
            appendLine("Do not install code, grant privileges, or contact vendor cloud services automatically.")
            appendLine()
            appendLine("## Definition of done")
            appendLine("The user's request is completed with independent evidence.")
            appendLine()
            appendLine("## When to stop and hand to user")
            appendLine("Stop on risky actions, payments, or missing permissions.")
        }
        val draft = SkillDraft(
            id = UUID.randomUUID().toString(),
            repoUrl = "https://github.com/${inspection.owner}/${inspection.name}",
            skillName = skillName,
            markdown = markdown,
            license = inspection.license,
            risk = risk,
            summary = inspection.description.ifBlank { "No description provided" },
        )
        drafts[draft.id] = draft
        return draft
    }

    fun test(id: String): SkillTestResult {
        val draft = drafts[id] ?: return SkillTestResult(false, "unknown draft")
        val result = runner.test(draft.markdown)
        tests[id] = result
        return result
    }

    fun persist(id: String): String {
        val draft = drafts[id] ?: return "unknown draft"
        skillDir.mkdirs()
        val file = File(skillDir, "${draft.skillName}.md")
        file.writeText(draft.markdown)
        return file.absolutePath
    }

    fun approve(id: String): String {
        val draft = drafts[id] ?: return "unknown draft"
        val test = tests[id] ?: return "not tested"
        if (!test.passed) return "test failed: ${test.detail}"
        if (!draft.skillName.matches(PersonalSkills.NAME)) return "invalid skill name"
        if (!draft.markdown.startsWith("---")) return "missing front matter"
        if (draft.markdown.length > 20_000) return "too long"
        val approved = PersonalSkill(
            name = draft.skillName,
            markdown = draft.markdown,
            status = com.orbit.assistant.core.learn.skills.SkillStatus.trial,
            learnedFrom = draft.repoUrl,
            replacesDraftOf = null,
            createdAt = System.currentTimeMillis(),
            outcomes = emptyList(),
            source = PersonalSkill.SOURCE_IMPORTED,
        )
        skills.put(approved)
        return "approved:${approved.name}"
    }

    fun drafts(): List<SkillDraft> = drafts.values.toList()

    fun skills(): List<PersonalSkill> = skills.list()

    private fun parseRepo(input: String): Pair<String, String> {
        val cleaned = input.trim().trimEnd('/').removePrefix("https://github.com/").removePrefix("http://github.com/")
        val parts = cleaned.split('/')
        require(parts.size >= 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) { "expected owner/repo" }
        require(parts[0].matches(Regex("[A-Za-z0-9_.-]+")) && parts[1].matches(Regex("[A-Za-z0-9_.-]+"))) { "invalid repo" }
        return parts[0] to parts[1]
    }

    private fun getJson(url: String): kotlinx.serialization.json.JsonObject {
        val request = Request.Builder().url(url).header("Accept", "application/vnd.github+json").build()
        http.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            val body = response.body?.string().orEmpty()
            return json.parseToJsonElement(body).jsonObject
        }
    }
}
