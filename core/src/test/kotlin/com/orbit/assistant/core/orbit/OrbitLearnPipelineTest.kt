package com.orbit.assistant.core.orbit

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrbitLearnPipelineTest {
    @Test
    fun `inspects github repo and produces review gated skill`() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""{"full_name":"owner/repo","description":"A useful library","default_branch":"main"}"""))
        server.enqueue(MockResponse().setBody("""{"license":{"spdx_id":"MIT"}}"""))
        server.enqueue(MockResponse().setBody("""{"tree":[{"path":"README.md"},{"path":"build.gradle.kts"},{"path":"src/Main.kt"}]}"""))
        server.start()
        try {
            val pipeline = OrbitLearnPipeline(
                apiBase = server.url("/").toString().trimEnd('/'),
                rawBase = server.url("/").toString().trimEnd('/'),
            )

            val inspection = pipeline.inspect("https://github.com/owner/repo")
            assertEquals("owner", inspection.owner)
            assertEquals("MIT", inspection.license)
            assertEquals(listOf("build.gradle.kts"), inspection.buildSystems)

            val draft = pipeline.draft(inspection)
            assertEquals("review-required", draft.risk)
            assertTrue(draft.markdown.contains("No code was executed"))

            val test = pipeline.test(draft.id)
            assertTrue(test.passed)

            val path = pipeline.persist(draft.id)
            assertTrue(path.endsWith("${draft.skillName}.md"))

            val approved = pipeline.approve(draft.id)
            assertEquals("approved:${draft.skillName}", approved)
            assertEquals(1, pipeline.skills().size)
            assertEquals(1, pipeline.drafts().size)
        } finally {
            server.shutdown()
        }
    }
}
