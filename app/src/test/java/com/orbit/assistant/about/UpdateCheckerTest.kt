package com.orbit.assistant.about

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withContext
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdateCheckerTest {
    @get:Rule val tmp = TemporaryFolder()

    private val server = MockWebServer()
    private var github: MockResponse = MockResponse().setResponseCode(500)
    private val hits = java.util.Collections.synchronizedList(mutableListOf<String>())
    private var clock = 1_000_000_000L

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                hits += request.path.orEmpty()
                return github
            }
        }
        server.start()
    }

    @After
    fun stop() = server.shutdown()

    private fun checker(current: String = "0.1.0", mirrors: MirrorSettings = MirrorSettings.OFF, abis: List<String> = emptyList()) = UpdateChecker(
        tmp.root.resolve("update.json"), current,
        releaseApi = server.url("/api").toString(),
        releasesUrl = server.url("/releases").toString(),
        mirrorSettings = { mirrors },
        now = { clock },
        deviceAbis = abis,
    )

    private fun release(tag: String, notes: String = "- \u65b0\u4e1c\u897f") =
        MockResponse().setBody("""{"tag_name":"$tag","name":"Orbit $tag","body":"$notes","html_url":"https://github.com/mikey21-web/ORBIT/releases/tag/$tag","assets":[]}""")

    @Test
    fun newerReleaseFromGitHubShowsUpdate() = runTest {
        github = release("v0.2.0")
        val c = checker()
        c.check(manual = true)
        val s = c.state.value
        assertEquals(CheckStatus.Done, s.status)
        assertEquals("0.2.0", s.update?.version)
        assertTrue(s.hasUpdate)
        assertEquals(1, s.manualRounds)
        assertEquals(listOf("/api"), hits)
        val req = server.takeRequest()
        assertEquals("application/vnd.github+json", req.getHeader("Accept"))
        assertTrue(req.getHeader("User-Agent")!!.startsWith("Orbit/"))
    }

    @Test
    fun sameVersionIsUpToDate() = runTest {
        github = release("v0.1.0")
        val c = checker()
        c.check(manual = true)
        assertEquals(CheckStatus.Done, c.state.value.status)
        assertNull(c.state.value.update)
        assertEquals("0.1.0", c.state.value.latest?.version)
    }

    /** GitHub \u9650\u6d41(403)\u5c31\u662f\u8fd9\u6b21\u6ca1\u67e5\u5230:\u53ea\u95ee GitHub \u4e00\u6b21,\u4e0d\u53bb\u522b\u5904\u627e\u3002 */
    @Test
    fun gitHubRateLimitIsAFailure() = runTest {
        github = MockResponse().setResponseCode(403).setBody("""{"message":"API rate limit exceeded"}""")
        val c = checker()
        c.check(manual = true)
        assertEquals(listOf("/api"), hits)
        assertEquals(CheckStatus.Failed, c.state.value.status)
        assertNull(c.state.value.update)
    }

    /** \u5f00\u4e86\u955c\u50cf\u540e,\u955c\u50cf\u548c\u5b98\u65b9\u5e76\u884c\u95ee;\u5b98\u65b9\u5931\u8d25\u3001\u955c\u50cf\u6210\u529f\u65f6\u7167\u6837\u62ff\u5230\u65b0\u7248\u672c\u3002 */
    @Test
    fun enabledMirrorIsQueriedInParallelAndCanWin() = runTest {
        val mirror = UpdateMirror("m", "Mirror", server.url("/mirror/").toString())
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                hits += request.path.orEmpty()
                return if (request.path.orEmpty().contains("/mirror/")) release("v0.2.0")
                else MockResponse().setResponseCode(500)
            }
        }
        val c = checker(mirrors = MirrorSettings(enabled = true, mirrors = listOf(mirror)))
        c.check(manual = true)
        assertEquals(CheckStatus.Done, c.state.value.status)
        assertEquals("0.2.0", c.state.value.update?.version)
        assertTrue(hits.any { it.contains("/mirror/") })
    }

    @Test
    fun slowerGitHubReleaseBeatsOlderMirror() = runTest {
        val mirror = UpdateMirror("m", "Mirror", server.url("/mirror/").toString())
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.path.orEmpty().contains("/mirror/")) release("v0.2.0")
                else release("v0.3.0").setBodyDelay(300, java.util.concurrent.TimeUnit.MILLISECONDS)
        }
        val c = checker(mirrors = MirrorSettings(enabled = true, mirrors = listOf(mirror)))
        c.check(manual = true)
        assertEquals("0.3.0", c.state.value.update?.version)
    }

    /** \u540c\u7248\u672c\u5148\u7531\u955c\u50cf\u7ed9\u51fa\u8bf4\u660e\u3001\u5b98\u65b9\u540e\u5230:\u4ee5\u5b98\u65b9\u7684\u8bf4\u660e\u4e3a\u51c6\u3002 */
    @Test
    fun officialNotesReplaceMirrorNotesForSameVersion() = runTest {
        val mirror = UpdateMirror("m", "Mirror", server.url("/mirror/").toString())
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.path.orEmpty().contains("/mirror/")) release("v0.2.0", "mirror notes")
                else release("v0.2.0", "official notes").setBodyDelay(300, java.util.concurrent.TimeUnit.MILLISECONDS)
        }
        val c = checker(mirrors = MirrorSettings(enabled = true, mirrors = listOf(mirror)))
        c.check(manual = true)
        assertEquals("0.2.0", c.state.value.latest?.version)
        assertEquals("official notes", c.state.value.latest?.notes)
    }

    @Test
    fun fastResultIsShownAndPersistedBeforeSlowerNewerResult() = runTest {
        val mirror = UpdateMirror("m", "Mirror", server.url("/mirror/").toString())
        val releaseSlow = java.util.concurrent.CountDownLatch(1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.path.orEmpty().contains("/mirror/")) release("v0.2.0")
                else {
                    check(releaseSlow.await(5, java.util.concurrent.TimeUnit.SECONDS))
                    release("v0.3.0")
                }
        }
        val c = checker(mirrors = MirrorSettings(enabled = true, mirrors = listOf(mirror)))
        val checking = async(Dispatchers.Default) { c.check(manual = true) }
        try {
            withContext(Dispatchers.Default) { withTimeout(3_000) { while (c.state.value.manualRounds == 0) delay(10) } }
            assertEquals(CheckStatus.Done, c.state.value.status)
            assertEquals("0.2.0", c.state.value.update?.version)
            // \u7b49\u5f85\u9996\u6b21\u5199\u76d8\u5b8c\u6210\uff0c\u518d\u7528\u53e6\u4e00\u4e2a\u5b9e\u4f8b\u9a8c\u8bc1\u68c0\u67e5\u4ecd\u5728\u8fdb\u884c\u65f6\u53ef\u6062\u590d\u3002
            withContext(Dispatchers.Default) {
                withTimeout(3_000) { while (!tmp.root.resolve("update.json").exists()) delay(10) }
            }
            val reopened = checker()
            reopened.load()
            assertEquals("0.2.0", reopened.state.value.update?.version)
        } finally {
            releaseSlow.countDown()
        }
        checking.await()
        assertEquals("0.3.0", c.state.value.update?.version)
        assertEquals(1, c.state.value.manualRounds)
        val reopened = checker()
        reopened.load()
        assertEquals("0.3.0", reopened.state.value.update?.version)
    }

    @Test
    fun slowerOlderSourceCannotReplaceFastNewerRelease() = runTest {
        val mirror = UpdateMirror("m", "Mirror", server.url("/mirror/").toString())
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.path.orEmpty().contains("/mirror/"))
                    release("v0.2.0").setBodyDelay(300, java.util.concurrent.TimeUnit.MILLISECONDS)
                else release("v0.3.0")
        }
        val c = checker(mirrors = MirrorSettings(enabled = true, mirrors = listOf(mirror)))
        c.check(manual = true)
        assertEquals("0.3.0", c.state.value.latest?.version)
        assertEquals(1, c.state.value.manualRounds)
        val reopened = checker()
        reopened.load()
        assertEquals("0.3.0", reopened.state.value.latest?.version)
    }

    @Test
    fun upToDateFastResultWaitsForOtherSources() = runTest {
        val mirror = UpdateMirror("m", "Mirror", server.url("/mirror/").toString())
        val slowStarted = java.util.concurrent.CountDownLatch(1)
        val releaseSlow = java.util.concurrent.CountDownLatch(1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.path.orEmpty().contains("/mirror/")) release("v0.1.0")
                else {
                    slowStarted.countDown()
                    check(releaseSlow.await(5, java.util.concurrent.TimeUnit.SECONDS))
                    release("v0.2.0")
                }
        }
        val c = checker(mirrors = MirrorSettings(enabled = true, mirrors = listOf(mirror)))
        val checking = async(Dispatchers.Default) { c.check(manual = true) }
        try {
            withContext(Dispatchers.Default) {
                check(slowStarted.await(3, java.util.concurrent.TimeUnit.SECONDS))
                withTimeout(3_000) { while (c.state.value.latest == null) delay(10) }
            }
            assertEquals(CheckStatus.Checking, c.state.value.status)
            assertEquals(0, c.state.value.manualRounds)
        } finally {
            releaseSlow.countDown()
        }
        checking.await()
        assertEquals("0.2.0", c.state.value.update?.version)
        assertEquals(1, c.state.value.manualRounds)
    }

    @Test
    fun sameVersionPreservesNotesAndOnlyReusesIntegrityForSameApk() = runTest {
        fun metadata(url: String, notes: String, integrity: String) = MockResponse().setBody(
            """{"tag_name":"v0.2.0","body":"$notes","assets":[{"name":"Orbit.apk","browser_download_url":"$url"$integrity}]}"""
        )
        val c = checker()
        github = metadata("https://example.com/a.apk", "release notes", ",\"size\":123,\"digest\":\"sha256:abc\"")
        c.check(manual = true)
        github = metadata("https://example.com/a.apk", "", "")
        c.check(manual = true)
        assertEquals("release notes", c.state.value.latest?.notes)
        assertEquals(123L, c.state.value.latest?.apkSize)
        assertEquals("sha256:abc", c.state.value.latest?.apkDigest)
        github = metadata("https://example.com/b.apk", "", "")
        c.check(manual = true)
        assertEquals("release notes", c.state.value.latest?.notes)
        assertEquals("https://example.com/a.apk", c.state.value.latest?.apkUrl)
        assertEquals(123L, c.state.value.latest?.apkSize)
        assertEquals("sha256:abc", c.state.value.latest?.apkDigest)
        val reopened = checker()
        reopened.load()
        assertEquals(c.state.value.latest, reopened.state.value.latest)
    }

    @Test
    fun moreCompleteAttachmentReplacesDifferentUrl() = runTest {
        val c = checker()
        github = MockResponse().setBody(
            """{"tag_name":"v0.2.0","assets":[{"name":"Orbit.apk","browser_download_url":"https://example.com/a.apk","size":456}]}"""
        )
        c.check(manual = true)
        github = MockResponse().setBody(
            """{"tag_name":"v0.2.0","assets":[{"name":"Orbit.apk","browser_download_url":"https://example.com/b.apk","size":123,"digest":"sha256:other"}]}"""
        )
        c.check(manual = true)
        assertEquals("https://example.com/b.apk", c.state.value.latest?.apkUrl)
        assertEquals(123L, c.state.value.latest?.apkSize)
        assertEquals("sha256:other", c.state.value.latest?.apkDigest)
    }

    @Test
    fun fallbackUniversalAndOfficialArchitectureMergeInBothOrders() = runTest {
        val mirror = UpdateMirror("m", "Mirror", server.url("/mirror/").toString())
        var officialAvailable = false
        var fallbackAvailable = true
        val architectureUrl = "https://example.com/Orbit-v0.2.0-arm64.apk"
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/mirror/") && path.endsWith("/api") -> MockResponse().setResponseCode(403)
                    path.contains("/mirror/") && path.endsWith("/releases/latest") && fallbackAvailable ->
                        MockResponse().setResponseCode(302).setHeader("Location", "/releases/tag/v0.2.0")
                    path.contains("/mirror/") && path.endsWith("/releases/expanded_assets/v0.2.0") ->
                        MockResponse().setBody("")
                    path == "/api" && officialAvailable -> MockResponse().setBody(
                        """{"tag_name":"v0.2.0","body":"notes","assets":[{"name":"Orbit-v0.2.0-arm64.apk","browser_download_url":"$architectureUrl","size":123,"digest":"sha256:abc"}]}"""
                    )
                    else -> MockResponse().setResponseCode(500)
                }
            }
        }
        val settings = MirrorSettings(enabled = true, mirrors = listOf(mirror))
        val c = checker(mirrors = settings, abis = listOf("arm64-v8a"))
        c.check(manual = true)
        assertTrue(c.state.value.latest!!.apkUrl!!.endsWith("/Orbit-v0.2.0.apk"))

        officialAvailable = true
        fallbackAvailable = false
        c.check(manual = true)
        assertEquals(architectureUrl, c.state.value.latest?.apkUrl)
        assertEquals(123L, c.state.value.latest?.apkSize)
        assertEquals("sha256:abc", c.state.value.latest?.apkDigest)

        officialAvailable = false
        fallbackAvailable = true
        c.check(manual = true)
        assertEquals(architectureUrl, c.state.value.latest?.apkUrl)
        assertEquals(123L, c.state.value.latest?.apkSize)
        assertEquals("sha256:abc", c.state.value.latest?.apkDigest)
        val reopened = checker(abis = listOf("arm64-v8a"))
        reopened.load()
        assertEquals(c.state.value.latest, reopened.state.value.latest)
    }

    @Test
    fun publishedIncompatibleAssetsReplaceTheCachedGuessedUrl() = runTest {
        val mirror = UpdateMirror("m", "Mirror", server.url("/mirror/").toString())
        var assetsAvailable = false
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.endsWith("/api") -> MockResponse().setResponseCode(403)
                    path.endsWith("/releases/latest") ->
                        MockResponse().setResponseCode(302).setHeader("Location", "/releases/tag/v0.2.0")
                    assetsAvailable -> MockResponse().setBody(
                        """<ul><li><a href="/releases/download/v0.2.0/Orbit-v0.2.0-arm64.apk">arm64</a></li></ul>""",
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        val settings = MirrorSettings(enabled = true, mirrors = listOf(mirror))
        checker(mirrors = settings).apply {
            check(manual = true)
            assertNotNull(state.value.update?.apkUrl)
        }
        val restarted = checker(mirrors = settings)
        assetsAvailable = true
        restarted.check(manual = true)
        assertNotNull(restarted.state.value.update)
        assertNull(restarted.state.value.update?.apkUrl)
        assetsAvailable = false
        restarted.check(manual = true)
        assertNull(restarted.state.value.update?.apkUrl)
    }

    @Test
    fun switchingToArchitectureDoesNotReuseUniversalIntegrity() = runTest {
        val c = checker(abis = listOf("arm64-v8a"))
        github = MockResponse().setBody(
            """{"tag_name":"v0.2.0","assets":[{"name":"Orbit-v0.2.0.apk","browser_download_url":"https://example.com/Orbit-v0.2.0.apk","size":456,"digest":"sha256:universal"}]}"""
        )
        c.check(manual = true)
        github = MockResponse().setBody(
            """{"tag_name":"v0.2.0","assets":[{"name":"Orbit-v0.2.0-arm64.apk","browser_download_url":"https://example.com/Orbit-v0.2.0-arm64.apk"}]}"""
        )
        c.check(manual = true)
        assertEquals("https://example.com/Orbit-v0.2.0.apk", c.state.value.latest?.apkUrl)
        assertEquals("sha256:universal", c.state.value.latest?.apkDigest)
        github = MockResponse().setBody(
            """{"tag_name":"v0.2.0","assets":[{"name":"Orbit-v0.2.0-arm64.apk","browser_download_url":"https://example.com/Orbit-v0.2.0-arm64.apk","size":123,"digest":"sha256:arm64"}]}"""
        )
        c.check(manual = true)
        assertEquals("https://example.com/Orbit-v0.2.0-arm64.apk", c.state.value.latest?.apkUrl)
        assertEquals(123L, c.state.value.latest?.apkSize)
        assertEquals("sha256:arm64", c.state.value.latest?.apkDigest)
    }

    @Test
    fun officialRollbackReplacesPersistedUpdate() = runTest {
        val c = checker()
        github = release("v0.3.0")
        c.check(manual = true)
        val restarted = checker()
        restarted.load()
        github = release("v0.1.0")
        restarted.check(manual = true)
        assertEquals(CheckStatus.Done, restarted.state.value.status)
        assertEquals("0.1.0", restarted.state.value.latest?.version)
        assertNull(restarted.state.value.update)
        val reopened = checker()
        reopened.load()
        assertEquals("0.1.0", reopened.state.value.latest?.version)
        assertNull(reopened.state.value.update)
    }

    @Test
    fun officialCorrectsHigherMirrorInEitherArrivalOrder() = runTest {
        val mirror = UpdateMirror("m", "Mirror", server.url("/mirror/").toString())
        val settings = MirrorSettings(enabled = true, mirrors = listOf(mirror))
        for (slowOfficial in listOf(true, false)) {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val isMirror = request.path.orEmpty().contains("/mirror/")
                    val response = release(if (isMirror) "v9.0.0" else "v0.2.0")
                    return if (isMirror != slowOfficial) response.setBodyDelay(250, java.util.concurrent.TimeUnit.MILLISECONDS) else response
                }
            }
            val c = checker(mirrors = settings)
            c.check(manual = true)
            assertEquals("0.2.0", c.state.value.latest?.version)
            val reopened = checker()
            reopened.load()
            assertEquals("0.2.0", reopened.state.value.latest?.version)
        }
    }

    @Test
    fun officialDigestWinsAndSurvivesMirrorAndRestart() = runTest {
        val mirror = UpdateMirror("m", "Mirror", server.url("/mirror/").toString())
        val settings = MirrorSettings(enabled = true, mirrors = listOf(mirror))
        fun metadata(digest: String) = MockResponse().setBody(
            """{"tag_name":"v0.2.0","assets":[{"name":"Orbit.apk","browser_download_url":"https://example.com/Orbit.apk","size":123,"digest":"sha256:$digest"}]}"""
        )
        var officialAvailable = true
        var slowOfficial = true
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val isMirror = request.path.orEmpty().contains("/mirror/")
                if (!isMirror && !officialAvailable) return MockResponse().setResponseCode(500)
                val response = metadata(if (isMirror) "mirror" else "official")
                return if (isMirror != slowOfficial) response.setBodyDelay(250, java.util.concurrent.TimeUnit.MILLISECONDS) else response
            }
        }
        for (slow in listOf(true, false)) {
            slowOfficial = slow
            val c = checker(mirrors = settings)
            c.check(manual = true)
            assertEquals("sha256:official", c.state.value.latest?.apkDigest)
        }
        officialAvailable = false
        val restarted = checker(mirrors = settings)
        restarted.check(manual = true)
        assertEquals("sha256:official", restarted.state.value.latest?.apkDigest)
        val reopened = checker()
        reopened.load()
        assertEquals("sha256:official", reopened.state.value.latest?.apkDigest)
    }

    @Test
    fun officialCorrectsPersistedMirrorAfterRestart() = runTest {
        val mirror = UpdateMirror("m", "Mirror", server.url("/mirror/").toString())
        var officialAvailable = false
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path.orEmpty().contains("/mirror/") -> release("v9.0.0")
                officialAvailable -> release("v0.1.0")
                else -> MockResponse().setResponseCode(500)
            }
        }
        val settings = MirrorSettings(enabled = true, mirrors = listOf(mirror))
        checker(mirrors = settings).check(manual = true)
        val restarted = checker(mirrors = settings)
        restarted.load()
        assertEquals("9.0.0", restarted.state.value.update?.version)
        officialAvailable = true
        restarted.check(manual = true)
        assertEquals("0.1.0", restarted.state.value.latest?.version)
        assertNull(restarted.state.value.update)
        val reopened = checker()
        reopened.load()
        assertEquals("0.1.0", reopened.state.value.latest?.version)
    }

    @Test
    fun failedOfficialAndOlderMirrorKeepPersistedUpdate() = runTest {
        github = release("v0.3.0")
        checker().check(manual = true)
        val mirror = UpdateMirror("m", "Mirror", server.url("/mirror/").toString())
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.path.orEmpty().contains("/mirror/")) release("v0.2.0")
                else MockResponse().setResponseCode(500)
        }
        val c = checker(mirrors = MirrorSettings(enabled = true, mirrors = listOf(mirror)))
        c.check(manual = true)
        assertEquals("0.3.0", c.state.value.update?.version)
        val reopened = checker()
        reopened.load()
        assertEquals("0.3.0", reopened.state.value.update?.version)
    }

    @Test
    fun officialWithoutDigestDoesNotInheritMirrorDigest() = runTest {
        val mirror = UpdateMirror("m", "Mirror", server.url("/mirror/").toString())
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val isMirror = request.path.orEmpty().contains("/mirror/")
                val digest = if (isMirror) ",\"digest\":\"sha256:mirror\"" else ""
                val response = MockResponse().setBody(
                    """{"tag_name":"v0.2.0","assets":[{"name":"Orbit.apk","browser_download_url":"https://example.com/Orbit.apk"$digest}]}"""
                )
                return if (!isMirror) response.setBodyDelay(250, java.util.concurrent.TimeUnit.MILLISECONDS) else response
            }
        }
        val c = checker(mirrors = MirrorSettings(enabled = true, mirrors = listOf(mirror)))
        c.check(manual = true)
        assertNull(c.state.value.latest?.apkDigest)
        val reopened = checker()
        reopened.load()
        assertNull(reopened.state.value.latest?.apkDigest)
    }

    @Test
    fun legacyRecordHasUnknownAuthorityUntilOfficialRefresh() = runTest {
        val url = "https://example.com/Orbit.apk"
        github = MockResponse().setBody(
            """{"tag_name":"v0.2.0","assets":[{"name":"Orbit.apk","browser_download_url":"$url","digest":"sha256:legacy"}]}"""
        )
        checker().check(manual = true)
        val file = tmp.root.resolve("update.json")
        val record = kotlinx.serialization.json.Json.parseToJsonElement(file.readText()) as kotlinx.serialization.json.JsonObject
        file.writeText(kotlinx.serialization.json.JsonObject(record - "latestOfficial").toString())

        github = MockResponse().setBody(
            """{"tag_name":"v0.2.0","assets":[{"name":"Orbit.apk","browser_download_url":"$url"}]}"""
        )
        val migrated = checker()
        migrated.load()
        assertEquals("0.2.0", migrated.state.value.latest?.version)
        assertNull(migrated.state.value.latest?.apkDigest)
        migrated.check(manual = true)
        assertNull(migrated.state.value.latest?.apkDigest)

        val mirror = UpdateMirror("m", "Mirror", server.url("/mirror/").toString())
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.path.orEmpty().contains("/mirror/")) MockResponse().setBody(
                    """{"tag_name":"v0.2.0","assets":[{"name":"Orbit.apk","browser_download_url":"$url","digest":"sha256:mirror"}]}"""
                ) else MockResponse().setResponseCode(500)
        }
        val restarted = checker(mirrors = MirrorSettings(enabled = true, mirrors = listOf(mirror)))
        restarted.check(manual = true)
        assertNull(restarted.state.value.latest?.apkDigest)
    }

    @Test
    fun sameVersionPrefersGitHubMetadata() = runTest {
        val mirror = UpdateMirror("m", "Mirror", server.url("/mirror/").toString())
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.path.orEmpty().contains("/mirror/"))
                    MockResponse().setBody("""{"tag_name":"v0.2.0","name":"Mirror","assets":[]}""")
                else release("v0.2.0").setBodyDelay(200, java.util.concurrent.TimeUnit.MILLISECONDS)
        }
        val c = checker(mirrors = MirrorSettings(enabled = true, mirrors = listOf(mirror)))
        c.check(manual = true)
        assertEquals("Orbit v0.2.0", c.state.value.latest?.name)
    }

    /** \u5173\u6389\u955c\u50cf\u65f6\u4e00\u4e2a\u955c\u50cf\u8bf7\u6c42\u90fd\u4e0d\u53d1\u3002 */
    @Test
    fun disabledMirrorsAreNotContacted() = runTest {
        github = release("v0.2.0")
        val mirror = UpdateMirror("m", "Mirror", server.url("/mirror/").toString())
        val c = checker(mirrors = MirrorSettings(enabled = false, mirrors = listOf(mirror)))
        c.check(manual = true)
        assertEquals(listOf("/api"), hits)
    }

    @Test
    fun manualFailureIsReported() = runTest {
        val c = checker()
        c.check(manual = true)
        assertEquals(CheckStatus.Failed, c.state.value.status)
        assertEquals(1, c.state.value.manualRounds)
        assertNull(c.state.value.update)
    }

    /** \u81ea\u52a8\u68c0\u67e5\u5931\u8d25\u4e0d\u6539\u754c\u9762\u4e0a\u7684\u72b6\u6001;\u6bcf\u6b21\u6253\u5f00\u90fd\u67e5,\u53ea\u6321\u4f4f\u4e24\u5206\u949f\u5185\u8fde\u7740\u6765\u7684\u3002 */
    @Test
    fun autoCheckIsSilentAndRunsOnEveryOpenButNotInBursts() = runTest {
        val c = checker()
        assertTrue(c.autoCheck())
        assertEquals(CheckStatus.Idle, c.state.value.status)
        assertEquals(0, c.state.value.manualRounds)
        val before = hits.size
        clock += UpdateSchedule.MIN_GAP_MS - 1
        assertFalse(c.autoCheck())
        assertEquals(before, hits.size)
        clock += 1
        github = release("v0.2.0")
        assertTrue(c.autoCheck())
        assertEquals("0.2.0", c.state.value.update?.version)
        assertEquals(CheckStatus.Idle, c.state.value.status)
    }

    /** \u67e5\u5230\u7684\u7248\u672c\u5b58\u76d8:\u91cd\u5f00 App \u4e0d\u8054\u7f51\u4e5f\u6709\u7ea2\u70b9;\u88c5\u4e0a\u65b0\u7248\u540e\u7ea2\u70b9\u6d88\u5931;\u4e0a\u6b21\u81ea\u52a8\u68c0\u67e5\u7684\u65f6\u95f4\u4e5f\u8bb0\u7740\u3002 */
    @Test
    fun foundUpdateSurvivesRestart() = runTest {
        github = release("v0.2.0")
        checker().autoCheck()
        github = MockResponse().setResponseCode(500)

        val again = checker()
        again.load()
        assertEquals("0.2.0", again.state.value.update?.version)
        assertFalse("just checked", again.autoCheck())

        val upgraded = checker(current = "0.2.0")
        upgraded.load()
        assertNull(upgraded.state.value.update)
        assertNotNull(upgraded.state.value.latest)
    }

    /** \u540c\u65f6\u8fdb\u6765\u7684\u4e24\u6b21\u81ea\u52a8\u68c0\u67e5(\u67e5\u8fd8\u6ca1\u5b8c)\u53ea\u771f\u7684\u67e5\u4e00\u6b21;\u9694\u5341\u5206\u949f\u518d\u6253\u5f00\u7167\u6837\u67e5\u3002 */
    @Test
    fun concurrentAutoChecksHitGitHubOnce() = runTest {
        github = release("v0.2.0")
        val c = checker()
        val ran = listOf(async { c.autoCheck() }, async { c.autoCheck() }).awaitAll()
        assertEquals(1, ran.count { it })
        assertEquals(1, hits.size)
        clock += 10 * 60 * 1000L
        assertTrue(c.autoCheck())
        assertEquals(2, hits.size)
    }

    @Test
    fun scheduleRules() {
        assertTrue(UpdateSchedule.due(null, 5))
        assertFalse(UpdateSchedule.due(1_000, 1_000 + UpdateSchedule.MIN_GAP_MS - 1))
        assertTrue(UpdateSchedule.due(1_000, 1_000 + UpdateSchedule.MIN_GAP_MS))
        assertTrue("clock moved back", UpdateSchedule.due(10_000, 5_000))
    }
}
