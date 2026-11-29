package com.orbit.assistant.about

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Response
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * \u68c0\u67e5\u66f4\u65b0\u7684\u4e09\u79cd\u6765\u6e90:GitHub API;\u955c\u50cf\u628a `/releases/latest` \u8df3\u8f6c(302);\u955c\u50cf\u81ea\u5df1\u8ddf\u5230\u53d1\u5e03\u9875(200)\u3002
 * \u53d1\u5e03\u9875\u515c\u5e95\u65f6\u4ece\u9644\u4ef6\u9875\u8bfb APK \u6587\u4ef6\u540d\u548c sha256\u3002
 */
class UpdateProbeTest {
    private val server = MockWebServer()
    private lateinit var api: String
    private lateinit var releases: String
    private lateinit var mirror: String

    @Before fun start() {
        server.start()
        api = server.url("/api").toString()
        releases = server.url("/releases").toString()
        mirror = server.url("/mirror/").toString()
    }

    @After fun stop() = server.shutdown()

    private fun dispatcher(block: (String) -> MockResponse) = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse = block(request.path.orEmpty())
    }

    private val digest = "sha256:" + "a".repeat(64)

    private fun assetsPage(vararg apks: Pair<String, String?>) = buildString {
        append("<ul>")
        for ((name, sha) in apks) {
            append("<li><a href=\"/mikey21-web/ORBIT/releases/download/v0.3.0/$name\">$name</a>")
            sha?.let { append("<span>sha256:$it</span>") }
            append("</li>")
        }
        append("</ul>")
    }

    @Test fun readsReleaseFromGitHubApi() = runTest {
        server.dispatcher = dispatcher {
            MockResponse().setBody(
                """{"tag_name":"v0.3.0","name":"Orbit 0.3.0","body":"- \u65b0\u4e1c\u897f","published_at":"2026-11-01T00:00:00Z",
                   "html_url":"https://github.com/mikey21-web/ORBIT/releases/tag/v0.3.0",
                   "assets":[{"name":"Orbit-v0.3.0.apk","browser_download_url":"https://github.com/mikey21-web/ORBIT/releases/download/v0.3.0/Orbit-v0.3.0.apk","size":123,"digest":"$digest"}]}""",
            )
        }
        val found = UpdateProbe.fetch(UpdateChecker.defaultClient(), "", api, releases, emptyList(), "Orbit/test")
        assertNotNull(found)
        assertEquals("0.3.0", found!!.version)
        assertEquals("https://github.com/mikey21-web/ORBIT/releases/download/v0.3.0/Orbit-v0.3.0.apk", found.apkUrl)
        assertEquals(123L, found.apkSize)
        assertEquals(digest, found.apkDigest)
    }

    @Test fun rejectsOversizedMetadataWithoutAContentLength() = runTest {
        val metadata = """{"tag_name":"v0.3.0","assets":[]}"""
        server.enqueue(MockResponse().setChunkedBody(metadata.padEnd(2 * 1024 * 1024 + 1), 8192))
        val found = UpdateProbe.fetch(UpdateChecker.defaultClient(), mirror, api, releases, emptyList(), "Orbit/test")
        assertNull(found)
        assertEquals(1, server.requestCount)
    }

    @Test fun rejectsOversizedReleaseAndAssetPages() = runTest {
        val releasePage = """<a href="/releases/tag/v0.3.0">latest</a>"""
        server.dispatcher = dispatcher { path ->
            when {
                path.endsWith("/api") -> MockResponse().setResponseCode(403)
                path.endsWith("/latest") -> MockResponse().setBody(releasePage.padEnd(2 * 1024 * 1024 + 1))
                else -> MockResponse().setResponseCode(404)
            }
        }
        assertNull(UpdateProbe.fetch(UpdateChecker.defaultClient(), mirror, api, releases, emptyList(), "Orbit/test"))
        server.dispatcher = dispatcher { path ->
            when {
                path.endsWith("/api") -> MockResponse().setResponseCode(403)
                path.endsWith("/latest") -> MockResponse().setBody(releasePage)
                else -> MockResponse().setBody(assetsPage("Orbit-v0.3.0.apk" to null).padEnd(2 * 1024 * 1024 + 1))
            }
        }
        assertNull(UpdateProbe.fetch(UpdateChecker.defaultClient(), mirror, api, releases, emptyList(), "Orbit/test"))
    }

    /** \u955c\u50cf\u4e0d\u4ee3\u7406 API(403)\u65f6\u9000\u5230\u53d1\u5e03\u9875:302 \u7684 Location \u91cc\u53d6 tag,\u518d\u4ece\u9644\u4ef6\u9875\u53d6\u6587\u4ef6\u540d\u548c\u6458\u8981\u3002 */
    @Test fun mirrorApi403FallsBackToRedirectingReleasePage() = runTest {
        server.dispatcher = dispatcher { path ->
            when {
                path.endsWith("/api") -> MockResponse().setResponseCode(403)
                path.endsWith("/releases/latest") ->
                    MockResponse().setResponseCode(302)
                        .setHeader("Location", "https://github.com/mikey21-web/ORBIT/releases/tag/v0.3.0")
                path.endsWith("/expanded_assets/v0.3.0") ->
                    MockResponse().setBody(assetsPage(
                        "Orbit-v0.3.0-arm64.apk" to "b".repeat(64),
                        "Orbit-v0.3.0.apk" to "a".repeat(64),
                    ))
                else -> MockResponse().setResponseCode(404)
            }
        }
        // \u955c\u50cf\u8bbe\u7f6e\u4e0b API \u7684 403 \u53ea\u8bf4\u660e\u5b83\u4e0d\u4ee3\u7406 API,\u8fd8\u8981\u7ee7\u7eed\u8bd5\u53d1\u5e03\u9875\u3002
        val found = UpdateProbe.fetch(UpdateChecker.defaultClient(), mirror, api, releases, listOf("arm64-v8a"), "Orbit/test")
        assertNotNull(found)
        assertEquals("0.3.0", found!!.version)
        assertEquals(releases.trimEnd('/') + "/download/v0.3.0/Orbit-v0.3.0-arm64.apk", found.apkUrl)
        assertEquals("sha256:" + "b".repeat(64), found.apkDigest)
        assertTrue(found.pageUrl.endsWith("/tag/v0.3.0"))
    }

    /** \u6709\u7684\u955c\u50cf\u81ea\u5df1\u8ddf\u5230\u5e95:`/releases/latest` \u76f4\u63a5\u8fd4\u56de 200 \u7684\u53d1\u5e03\u9875\u3002 */
    @Test fun mirrorServingLatestPageDirectlyIsRead() = runTest {
        server.dispatcher = dispatcher { path ->
            when {
                path.endsWith("/api") -> MockResponse().setResponseCode(403)
                path.endsWith("/releases/latest") -> MockResponse().setBody(
                    "<html><a href=\"/mikey21-web/ORBIT/releases/tag/v0.4.0\">latest</a></html>",
                )
                path.endsWith("/expanded_assets/v0.4.0") -> MockResponse().setBody(assetsPage("Orbit-v0.4.0.apk" to "c".repeat(64)))
                else -> MockResponse().setResponseCode(404)
            }
        }
        val found = UpdateProbe.fetch(UpdateChecker.defaultClient(), mirror, api, releases, emptyList(), "Orbit/test")
        assertEquals("0.4.0", found?.version)
        assertEquals("sha256:" + "c".repeat(64), found?.apkDigest)
    }

    /** \u9644\u4ef6\u9875\u8bfb\u4e0d\u5230\u65f6\u6309\u56fa\u5b9a\u547d\u540d\u62fc\u51fa\u5168\u67b6\u6784\u5305\u5730\u5740,\u81f3\u5c11\u4e0b\u8f7d\u65f6\u8fd8\u80fd\u8bd5\u3002 */
    @Test fun missingAssetPageStillProducesTheUniversalApkUrl() = runTest {
        server.dispatcher = dispatcher { path ->
            when {
                path.endsWith("/api") -> MockResponse().setResponseCode(403)
                path.endsWith("/releases/latest") ->
                    MockResponse().setResponseCode(302).setHeader("Location", "https://github.com/mikey21-web/ORBIT/releases/tag/v0.5.0")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val found = UpdateProbe.fetch(UpdateChecker.defaultClient(), mirror, api, releases, emptyList(), "Orbit/test")
        assertEquals("0.5.0", found?.version)
        assertEquals(releases.trimEnd('/') + "/download/v0.5.0/Orbit-v0.5.0.apk", found?.apkUrl)
        assertNull(found?.apkDigest)
    }

    @Test fun publishedAssetsWithoutACompatibleApkOnlyOfferTheReleasePage() = runTest {
        for (assets in listOf(assetsPage("Orbit-v0.3.0-arm64.apk" to null), assetsPage())) {
            server.dispatcher = dispatcher { path ->
                when {
                    path.endsWith("/api") -> MockResponse().setResponseCode(403)
                    path.endsWith("/releases/latest") ->
                        MockResponse().setResponseCode(302).setHeader("Location", "/releases/tag/v0.3.0")
                    else -> MockResponse().setBody(assets)
                }
            }
            val found = UpdateProbe.fetch(UpdateChecker.defaultClient(), mirror, api, releases, listOf("x86_64"), "Orbit/test")
            assertEquals("0.3.0", found?.version)
            assertEquals("$releases/tag/v0.3.0", found?.pageUrl)
            assertNull(found?.apkUrl)
        }
    }

    /** \u76f4\u8fde GitHub \u65f6 API \u660e\u786e\u56de\u4e86 HTTP \u9519\u8bef(\u9650\u6d41\u7b49),\u5c31\u8ba4\u8fd9\u4e00\u6b21\u6ca1\u67e5\u5230,\u4e0d\u518d\u591a\u6253\u4e00\u4e2a\u7f51\u9875\u8bf7\u6c42\u3002 */
    @Test fun directGitHubApiFailureDoesNotFetchTheReleasePage() = runTest {
        var requests = 0
        server.dispatcher = dispatcher {
            requests++
            MockResponse().setResponseCode(500)
        }
        assertNull(UpdateProbe.fetch(UpdateChecker.defaultClient(), "", api, releases, emptyList(), "Orbit/test"))
        assertEquals(1, requests)
    }

    /** \u7f51\u7edc\u9519\u8bef(\u4e0d\u662f HTTP \u56de\u5e94)\u65f6\u76f4\u8fde\u4e5f\u9000\u5230\u53d1\u5e03\u9875:GitHub \u672c\u8eab\u53ef\u80fd\u53ea\u662f API \u4e0d\u901a\u3002 */
    @Test fun directNetworkFailureFallsBackToReleasePage() = runTest {
        server.dispatcher = dispatcher { path ->
            when {
                path.endsWith("/api") -> MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AT_START)
                path.endsWith("/releases/latest") ->
                    MockResponse().setResponseCode(302).setHeader("Location", "https://github.com/mikey21-web/ORBIT/releases/tag/v0.6.0")
                path.endsWith("/expanded_assets/v0.6.0") -> MockResponse().setBody(assetsPage("Orbit-v0.6.0.apk" to null))
                else -> MockResponse().setResponseCode(404)
            }
        }
        val found = UpdateProbe.fetch(UpdateChecker.defaultClient(), "", api, releases, emptyList(), "Orbit/test")
        assertEquals("0.6.0", found?.version)
        assertNull(found?.apkDigest)
    }

    @Test fun cancellationInterruptsSlowResponseBody() = runBlocking {
        val headersReceived = CountDownLatch(1)
        val client = OkHttpClient.Builder().eventListener(object : EventListener() {
            override fun responseHeadersEnd(call: Call, response: Response) {
                headersReceived.countDown()
            }
        }).build()
        server.enqueue(MockResponse().setBody("""{"tag_name":"v0.3.0","assets":[]}""")
            .setBodyDelay(3, TimeUnit.SECONDS))
        val job = launch(Dispatchers.IO) {
            UpdateProbe.fetch(client, "", api, releases, emptyList(), "Orbit/test")
        }
        assertTrue(withContext(Dispatchers.IO) { headersReceived.await(2, TimeUnit.SECONDS) })
        delay(200) // \u54cd\u5e94\u5934\u5df2\u5230,\u54cd\u5e94\u4f53\u4ecd\u5728\u7b49\u5f85,\u8ba9\u8bfb\u53d6\u8fdb\u5165\u963b\u585e\u72b6\u6001\u3002
        withTimeout(1_000) { job.cancelAndJoin() }
        assertTrue(job.isCancelled)
    }

    @Test fun mirrorTestLimitsTheWholeProbe() = runBlocking {
        val latestStarted = CountDownLatch(1)
        server.dispatcher = dispatcher { path ->
            if (path.endsWith("/api")) {
                MockResponse().setResponseCode(403).setHeadersDelay(150, TimeUnit.MILLISECONDS)
            } else {
                latestStarted.countDown()
                MockResponse().setBody("<a href=\"/releases/tag/v0.3.0\">latest</a>")
                    .setBodyDelay(2, TimeUnit.SECONDS)
            }
        }
        val start = System.nanoTime()
        val result = UpdateProbe.test(mirror, OkHttpClient(), api, releases, timeoutMs = 500)
        val elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
        assertTrue(latestStarted.await(1, TimeUnit.SECONDS))
        assertNull(result)
        assertTrue("probe took ${elapsed}ms", elapsed < 1500)
    }

    @Test fun allSourcesFailingMeansNoResult() = runTest {
        server.dispatcher = dispatcher { MockResponse().setResponseCode(500) }
        assertNull(UpdateProbe.fetch(UpdateChecker.defaultClient(), mirror, api, releases, emptyList(), "Orbit/test"))
    }
}
