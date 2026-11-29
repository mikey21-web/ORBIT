package com.orbit.assistant.about

import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.File
import java.security.MessageDigest

/** \u66f4\u65b0\u5305\u6ca1\u901a\u8fc7\u6821\u9a8c\u65f6\u4e3a\u4ec0\u4e48\u62d2\u7edd;\u754c\u9762\u6309\u8fd9\u4e2a\u7ed9\u51fa\u4e0d\u540c\u7684\u8bf4\u660e\u3002 */
class ApkRejected(val reason: Reason) : Exception(reason.name) {
    enum class Reason {
        /** \u5927\u5c0f\u3001SHA-256 \u5bf9\u4e0d\u4e0a,\u6216\u8005\u6839\u672c\u8bfb\u4e0d\u51fa\u5b89\u88c5\u5305\u3002 */
        Corrupt,
        /** \u4e0d\u662f Orbit,\u6216\u8005\u7248\u672c\u4e0d\u6bd4\u5df2\u88c5\u7684\u65b0\u3002 */
        NotNewer,
        /** \u7b7e\u540d\u8bc1\u4e66\u548c\u5df2\u88c5\u7684 Orbit \u4e0d\u540c\u3002 */
        Signer,
    }
}

/**
 * \u4e0b\u8f7d\u5730\u5740\u53ea\u63a5\u53d7\u5b98\u65b9\u4ed3\u5e93\u7684 HTTPS \u53d1\u5e03\u9644\u4ef6\u3002\u4e4b\u540e\u7684\u8df3\u8f6c(\u5230 GitHub \u7684\u9644\u4ef6\u5b58\u50a8)\u7531\u7cfb\u7edf\u4e0b\u8f7d\u670d\u52a1\u5904\u7406\u3001\u6211\u4eec\u7ba1\u4e0d\u5230,
 * \u6240\u4ee5\u4e0b\u8f7d\u5b8c\u7684\u6587\u4ef6\u4e00\u5f8b\u518d\u9a8c:\u5927\u5c0f\u4e0e SHA-256(\u53d1\u5e03\u5143\u6570\u636e\u7ed9\u4e86\u624d\u9a8c)\u3001\u5305\u540d\u3001\u7248\u672c\u53f7\u3001\u7b7e\u540d\u8bc1\u4e66\u3002
 */
internal object ApkIntegrity {
    private val official = "${OrbitLinks.RELEASES}/download/".toHttpUrl()

    fun requireOfficialUrl(url: String) {
        val parsed = url.toHttpUrl()
        require(parsed.isHttps && parsed.host == official.host && parsed.port == 443)
        require(parsed.username.isEmpty() && parsed.password.isEmpty())
        require(parsed.encodedPath.startsWith(official.encodedPath))
        require(parsed.encodedPath.endsWith(".apk", ignoreCase = true))
    }

    /**
     * \u4e0b\u8f7d\u5730\u5740\u53ea\u80fd\u662f\u5b98\u65b9\u53d1\u5e03\u9644\u4ef6,\u6216\u300c\u5185\u7f6e/\u7528\u6237\u6dfb\u52a0\u7684\u955c\u50cf\u524d\u7f00 + \u5b98\u65b9\u9644\u4ef6\u5730\u5740\u300d\u3002
     * \u955c\u50cf\u672c\u8eab\u4ecd\u7531\u7528\u6237\u4fe1\u4efb;\u4e0b\u8f7d\u5b8c\u7167\u6837\u6821\u9a8c\u5927\u5c0f\u3001\u6458\u8981\u548c\u7b7e\u540d,\u5730\u5740\u653e\u5bbd\u4e0d\u4f1a\u8ba9\u522b\u7684\u5305\u88c5\u8fdb\u6765\u3002
     */
    fun requireTrustedDownloadUrl(url: String, officialUrl: String, mirrors: List<UpdateMirror>) {
        if (url == officialUrl) {
            requireOfficialUrl(url)
            return
        }
        require(mirrors.any { url == it.prefix + officialUrl }) { "not an official or configured mirror URL" }
        val parsed = url.toHttpUrl()
        require(parsed.isHttps)
        require(parsed.username.isEmpty() && parsed.password.isEmpty())
        require(parsed.encodedPath.endsWith(".apk", ignoreCase = true))
    }

    /** \u7ed9\u4e86\u6458\u8981\u5c31\u5fc5\u987b\u662f sha256 \u4e14\u5bf9\u5f97\u4e0a;\u522b\u7684\u5199\u6cd5\u4e5f\u7b97\u5bf9\u4e0d\u4e0a,\u4e0d\u653e\u8fc7\u3002 */
    fun verify(file: File, size: Long?, digest: String?) {
        corruptUnless(file.isFile && file.length() > 0)
        if (size != null) corruptUnless(file.length() == size)
        if (digest != null) {
            corruptUnless(digest.matches(Regex("sha256:[0-9a-fA-F]{64}")))
            corruptUnless(sha256(file).equals(digest.substringAfter(':'), ignoreCase = true))
        }
    }

    fun requireReleaseVersion(archiveVersion: String?, releaseVersion: String) {
        corruptUnless(archiveVersion != null && AppVersion.compare(archiveVersion, releaseVersion) == 0)
    }

    /**
     * \u65b0\u5305\u7684\u7b7e\u540d\u8bc1\u4e66(\u5404\u8bc1\u4e66 SHA-256)\u8981\u548c\u5df2\u88c5\u7684\u4e00\u81f4;\u65b0\u5305\u8f6e\u6362\u8fc7\u7b7e\u540d\u65f6,\u5df2\u88c5\u7684\u8bc1\u4e66\u8981\u5728\u5b83\u7684\u7b7e\u540d\u5386\u53f2\u91cc\u3002
     * \u7cfb\u7edf\u5b89\u88c5\u5668\u4e5f\u4f1a\u62e6,\u8fd9\u91cc\u63d0\u524d\u62e6\u4e0b\u662f\u4e3a\u4e86\u7ed9\u51fa\u8bf4\u5f97\u6e05\u7684\u63d0\u793a\u3002
     */
    fun requireSameSigner(installed: Set<String>, archive: Set<String>, archiveHistory: Set<String>) {
        if (installed.isEmpty() || archive.isEmpty()) throw ApkRejected(ApkRejected.Reason.Signer)
        if (archive != installed && !archiveHistory.containsAll(installed)) throw ApkRejected(ApkRejected.Reason.Signer)
    }

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).hex()

    private fun sha256(file: File): String {
        val sha = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                sha.update(buffer, 0, count)
            }
        }
        return sha.digest().hex()
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

    private fun corruptUnless(ok: Boolean) {
        if (!ok) throw ApkRejected(ApkRejected.Reason.Corrupt)
    }
}
