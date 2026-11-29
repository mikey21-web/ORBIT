package com.orbit.assistant.skills

import com.orbit.assistant.core.learn.knowledge.FrontMatter
import com.orbit.assistant.core.learn.skills.PersonalSkills
import com.orbit.assistant.core.learn.skills.SkillDrafter
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
internal data class MarketEntry(val name: String, val display: String, val description: String, val sha256: String)

@Serializable
private data class MarketIndex(val version: Int, val skills: List<MarketEntry>)

/** One public GitHub repository; the catalog cannot supply arbitrary URLs or executable files. */
internal class SkillMarket(private val http: OkHttpClient = client) {
    companion object {
        // \u5b98\u65b9\u6280\u80fd\u5e02\u573a\u4ed3\u5e93\u8fd8\u6ca1\u5b9a;\u9ed8\u8ba4\u7559\u7a7a,\u7528\u6237\u81ea\u5df1\u586b owner/repository,\u4e0d\u6307\u5411\u4efb\u4f55\u4e2a\u4eba\u6d4b\u8bd5\u4ed3\u5e93\u3002
        const val DEFAULT_REPO = ""
        private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .callTimeout(15, TimeUnit.SECONDS).build()
        private val repoPattern = Regex("[A-Za-z0-9][A-Za-z0-9-]{0,38}/[A-Za-z0-9_][A-Za-z0-9_.-]{0,99}")
        fun validRepo(value: String) = repoPattern.matches(value)
        private val hash = Regex("[0-9a-f]{64}")
        private val json = Json { ignoreUnknownKeys = true }
    }

    fun list(repo: String): List<MarketEntry> {
        val doc = json.decodeFromString<MarketIndex>(read(repo, "index.json", 128 * 1024))
        require(doc.version == 1 && doc.skills.size <= 100 && doc.skills.distinctBy { it.name }.size == doc.skills.size)
        require(doc.skills.all { e ->
            e.name.length <= 64 && PersonalSkills.NAME.matches(e.name) && e.display.isNotBlank() &&
                e.display.length <= 80 && e.description.isNotBlank() && e.description.length <= 300 && hash.matches(e.sha256)
        })
        return doc.skills
    }

    fun preview(repo: String, entry: MarketEntry): String {
        require(PersonalSkills.NAME.matches(entry.name))
        val text = read(repo, "skills/${entry.name}/SKILL.md", 4 * SkillDrafter.MAX_CHARS)
        val (fields, _) = FrontMatter.parse(text)
        require(text.length <= SkillDrafter.MAX_CHARS && PersonalSkills.fingerprint(text) == entry.sha256 &&
            fields["name"] == entry.name && fields["display"] == entry.display && fields["description"] == entry.description)
        return text
    }

    private fun read(repo: String, path: String, limit: Int): String {
        require(validRepo(repo))
        val request = Request.Builder().url("https://raw.githubusercontent.com/$repo/main/$path").build()
        return http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val source = response.body?.source() ?: throw IOException("Empty response")
            require(!source.request(limit.toLong() + 1))
            source.readByteArray().decodeToString(throwOnInvalidSequence = true)
        }
    }
}
