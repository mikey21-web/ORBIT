package com.orbit.assistant.about

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApkIntegrityTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun acceptsOfficialApk() {
        ApkIntegrity.requireOfficialUrl("https://github.com/mikey21-web/ORBIT/releases/download/v0.2.0/Orbit.apk")
    }

    @Test fun rejectsUntrustedDownloads() {
        for (url in listOf(
            "http://github.com/mikey21-web/ORBIT/releases/download/v0.2.0/Orbit.apk",
            "https://github.com.evil.test/mikey21-web/ORBIT/releases/download/v0.2.0/Orbit.apk",
            "https://github.com/other/Orbit/releases/download/v0.2.0/Orbit.apk",
            "https://github.com/mikey21-web/ORBIT/releases/download/../../other.apk",
            "https://github.com/mikey21-web/ORBIT/releases/download/%2e%2e/%2E%2e/%2e%2e/%2e%2e/other/x.apk",
            "https://objects.githubusercontent.com/mikey21-web/ORBIT/releases/download/v0.2.0/Orbit.apk",
            "https://github.com/mikey21-web/ORBIT/releases/download/v0.2.0/Orbit.zip",
            "https://github.com/mikey21-web/ORBIT/releases/tag/v0.2.0",
            "https://user:pass@github.com/mikey21-web/ORBIT/releases/download/v0.2.0/Orbit.apk",
            "https://github.com:8443/mikey21-web/ORBIT/releases/download/v0.2.0/Orbit.apk",
        )) rejects { ApkIntegrity.requireOfficialUrl(url) }
    }

    /** \u4e0b\u8f7d\u5730\u5740\u53ea\u4fe1 GitHub \u5b98\u65b9,\u6216\u300c\u955c\u50cf\u524d\u7f00 + \u5b98\u65b9\u5730\u5740\u300d\u8fd9\u4e2a\u7cbe\u786e\u5f62\u5f0f;\u522b\u7684\u4e3b\u673a\u3001\u8def\u5f84\u548c\u53c2\u6570\u90fd\u4e0d\u884c\u3002 */
    @Test fun acceptsOnlyOfficialOrConfiguredMirrorUrls() {
        val official = "https://github.com/mikey21-web/ORBIT/releases/download/v0.2.0/Orbit.apk"
        val mirrors = listOf(UpdateMirror("m", "GhFast", "https://ghfast.top/"))
        ApkIntegrity.requireTrustedDownloadUrl(official, official, mirrors)
        ApkIntegrity.requireTrustedDownloadUrl("https://ghfast.top/$official", official, mirrors)
        for ((url, allowed) in listOf(
            "https://ghfast.top/$official" to emptyList(),
            "http://ghfast.top/$official" to mirrors,
            "https://evil.test/$official" to mirrors,
            "https://ghfast.top/$official?x=1" to mirrors,
            "https://user:pass@ghfast.top/$official" to mirrors,
            "https://ghfast.top/https://github.com/mikey21-web/ORBIT/releases/download/v0.2.0/other.apk" to mirrors,
            "https://ghfast.top/https://github.com/mikey21-web/ORBIT/releases/tag/v0.2.0" to mirrors,
        )) {
            rejects { ApkIntegrity.requireTrustedDownloadUrl(url, official, allowed) }
        }
    }

    @Test fun verifiesSizeAndDigestAndRejectsPartialOrModifiedFiles() {
        val file = temp.newFile().apply { writeText("abc") }
        val digest = "sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        ApkIntegrity.verify(file, 3, digest)
        ApkIntegrity.verify(file, null, null) // \u517c\u5bb9\u6ca1\u6709\u9644\u4ef6\u6458\u8981\u7684\u65e7\u53d1\u5e03\u5143\u6570\u636e\u3002
        rejects { ApkIntegrity.verify(file, 4, digest) }
        rejects { ApkIntegrity.verify(file, 3, "sha256:bad") }
        rejects { ApkIntegrity.verify(file, 3, "md5:" + "0".repeat(64)) }
        file.writeText("abd")
        rejects { ApkIntegrity.verify(file, 3, digest) }
        file.writeText("")
        rejects { ApkIntegrity.verify(file, null, null) }
    }

    @Test fun archiveVersionMustMatchRelease() {
        ApkIntegrity.requireReleaseVersion("0.3.0", "v0.3.0")
        rejects { ApkIntegrity.requireReleaseVersion("0.2.0", "v0.3.0") }
        rejects { ApkIntegrity.requireReleaseVersion(null, "v0.3.0") }
    }

    @Test fun signerMustMatchInstalledOrCarryItInHistory() {
        ApkIntegrity.requireSameSigner(setOf("a"), setOf("a"), setOf("a"))
        // \u65b0\u5305\u8f6e\u6362\u5230\u65b0\u8bc1\u4e66,\u65e7\u8bc1\u4e66\u5728\u7b7e\u540d\u5386\u53f2\u91cc
        ApkIntegrity.requireSameSigner(setOf("a"), setOf("b"), setOf("a", "b"))
        for ((installed, archive, history) in listOf(
            Triple(setOf("a"), setOf("b"), setOf("b")),
            Triple(setOf("a"), emptySet(), emptySet()),
            Triple(emptySet(), setOf("a"), setOf("a")),
            Triple(setOf("a", "b"), setOf("a"), emptySet()),
        )) {
            try {
                ApkIntegrity.requireSameSigner(installed, archive, history)
                throw AssertionError("\u7b7e\u540d\u4e0d\u540c\u5e94\u62d2\u7edd: $installed / $archive")
            } catch (e: ApkRejected) {
                assertEquals(ApkRejected.Reason.Signer, e.reason)
            }
        }
    }

    @Test fun progressHandlesUnknownSizeAndLargeApks() {
        assertNull(ApkDownloadState(bytes = 10).percent)
        assertEquals(50, ApkDownloadState(bytes = 3_000_000_000, total = 6_000_000_000).percent)
        assertEquals(100, ApkDownloadState(bytes = 101, total = 100).percent)
    }

    private fun rejects(block: () -> Unit) {
        try {
            block()
        } catch (_: IllegalArgumentException) {
            return
        } catch (e: ApkRejected) {
            assertEquals(ApkRejected.Reason.Corrupt, e.reason)
            return
        }
        throw AssertionError("\u5e94\u62d2\u7edd\u4e0d\u53ef\u4fe1\u6216\u4e0d\u5b8c\u6574\u7684 APK")
    }
}
