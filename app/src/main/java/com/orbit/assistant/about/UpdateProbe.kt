package com.orbit.assistant.about

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * \u4ece\u4e00\u4e2a\u6765\u6e90\u67e5\u6700\u65b0\u7248\u672c\u3002[source] \u662f\u955c\u50cf\u524d\u7f00(\u7a7a\u4e32\u8868\u793a\u76f4\u8fde GitHub),\u5b8c\u6574\u8bf7\u6c42\u5730\u5740\u662f `source + \u5b98\u65b9\u5730\u5740`\u3002
 *
 * \u5148\u95ee GitHub API(\u4fe1\u606f\u6700\u5168,\u5e26\u66f4\u65b0\u8bf4\u660e\u3001\u5927\u5c0f\u548c\u6458\u8981);\u955c\u50cf\u4e0d\u652f\u6301 API \u65f6\u9000\u5230\u53d1\u5e03\u9875:
 * \u4ece `/releases/latest` \u7684\u8df3\u8f6c\u6216\u9875\u9762\u91cc\u53d6\u6700\u65b0 tag,\u518d\u4ece `/releases/expanded_assets/<tag>` \u8bfb\u51fa APK \u6587\u4ef6\u540d\u548c SHA-256\u3002
 * \u4e24\u6761\u90fd\u8d70\u4e0d\u901a\u5c31\u7b97\u8fd9\u4e2a\u6765\u6e90\u6ca1\u67e5\u5230,\u7531 [UpdateChecker] \u6362\u4e0b\u4e00\u4e2a\u6765\u6e90\u3002
 *
 * \u8bf7\u6c42\u7528 OkHttp \u7684\u5f02\u6b65\u63a5\u53e3,\u54cd\u5e94\u4f53\u8bfb\u53d6\u671f\u95f4\u4e5f\u4fdd\u6301\u53ef\u53d6\u6d88\u3002
 */
internal object UpdateProbe {
    private const val MAX_METADATA_BYTES = 2L * 1024 * 1024

    /** \u53d1\u5e03\u9875\u91cc\u7684\u6700\u65b0\u7248\u672c\u94fe\u63a5\u3002\u811a\u672c\u91cc\u62fc\u63a5\u51fa\u6765\u7684 `releases/tag/' + ...` \u4e0d\u4f1a\u5339\u914d\u3002 */
    private val TAG = Regex("""releases/tag/([A-Za-z0-9._+-]+)""")

    /** \u9644\u4ef6\u884c\u91cc\u7684 APK \u6587\u4ef6\u540d;\u53ea\u53d6\u6587\u4ef6\u540d,\u4e0b\u8f7d\u5730\u5740\u7edf\u4e00\u6309\u5b98\u65b9\u4ed3\u5e93\u62fc\u3002 */
    private val APK = Regex("""releases/download/[^"'\s<>]+?/([^"'/\s<>]+\.apk)""", RegexOption.IGNORE_CASE)

    private val DIGEST = Regex("""sha256:[0-9a-fA-F]{64}""")
    private val ROW = Regex("<li\\b", RegexOption.IGNORE_CASE)

    suspend fun fetch(
        client: OkHttpClient,
        source: String,
        apiUrl: String,
        releasesUrl: String,
        deviceAbis: List<String>,
        userAgent: String,
    ): ReleaseInfo? {
        var apiFailure: Throwable? = null
        val api = try {
            get(client, source + apiUrl, userAgent, json = true)
        } catch (e: CancellationException) {
            throw e
        } catch (_: MetadataTooLarge) {
            return null
        } catch (e: Exception) {
            apiFailure = e
            null
        }
        if (api != null) {
            try {
                Releases.fromGitHub(api, deviceAbis)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }?.let { return it }
        }
        // \u76f4\u8fde\u65f6 API \u5df2\u7ecf\u7ed9\u4e86\u660e\u786e\u56de\u5e94(\u6bd4\u5982\u9650\u6d41 403):GitHub \u662f\u901a\u7684,\u8fd9\u6b21\u5c31\u662f\u6ca1\u67e5\u5230,\u4e0d\u518d\u591a\u6253\u4e00\u6b21\u7f51\u9875\u3002
        // \u955c\u50cf\u7684 403 \u901a\u5e38\u53ea\u662f\u300c\u4e0d\u4ee3\u7406 API\u300d,\u8fd8\u8981\u8bd5\u53d1\u5e03\u9875\u3002
        if (source.isEmpty() && apiFailure is HttpFailure) return null

        val base = releasesUrl.trimEnd('/')
        val tag = try {
            latestTag(client, source + base + "/latest", userAgent)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return null
        val assetsPage = try {
            get(client, source + base + "/expanded_assets/$tag", userAgent, json = false)
        } catch (e: CancellationException) {
            throw e
        } catch (_: MetadataTooLarge) {
            return null
        } catch (_: Exception) {
            null
        }
        val assets = assetsPage?.takeIf(String::isNotBlank)?.let { parseAssets(it, tag, base) }
        return Releases.fromPage(tag, assets, deviceAbis, base)
    }

    private val testClient by lazy { UpdateChecker.defaultClient() }

    /** \u7ed9\u300c\u6d4b\u8bd5\u955c\u50cf\u300d\u7528:\u6574\u6b21\u6d4b\u8bd5\u9650\u65f6,\u5e76\u590d\u7528\u5ba2\u6237\u7aef\u3002 */
    suspend fun test(
        prefix: String,
        client: OkHttpClient = testClient,
        apiUrl: String = OrbitLinks.LATEST_RELEASE_API,
        releasesUrl: String = OrbitLinks.RELEASES,
        timeoutMs: Long = 12_000L,
    ): ReleaseInfo? = withTimeoutOrNull(timeoutMs) {
        try {
            fetch(client, prefix, apiUrl, releasesUrl, emptyList(), "Orbit")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /**
     * \u6700\u65b0 tag:\u6709\u7684\u955c\u50cf\u628a `/releases/latest` \u539f\u6837\u8df3\u8f6c,`Location` \u91cc\u5c31\u5e26\u7740 tag;
     * \u6709\u7684\u955c\u50cf\u81ea\u5df1\u8ddf\u5230\u5e95,\u8fd4\u56de 200 \u7684\u53d1\u5e03\u9875,\u518d\u4ece\u9875\u9762\u91cc\u627e\u3002\u4e24\u79cd\u90fd\u8ba4\u3002
     */
    private suspend fun latestTag(client: OkHttpClient, url: String, userAgent: String): String? {
        val noRedirect = client.newBuilder().followRedirects(false).build()
        val request = Request.Builder().url(url).header("User-Agent", userAgent).build()
        return execute(noRedirect, request) { resp ->
            if (resp.code in 300..399) resp.header("Location")?.let(::tagIn)
            else if (!resp.isSuccessful) null
            else tagIn(resp.readMetadata())
        }
    }

    private fun tagIn(text: String): String? = TAG.find(text)?.groupValues?.get(1)

    private suspend fun get(client: OkHttpClient, url: String, userAgent: String, json: Boolean): String {
        val builder = Request.Builder().url(url).header("User-Agent", userAgent)
        if (json) {
            builder.header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
        }
        return execute(client, builder.build()) { resp ->
            if (!resp.isSuccessful) throw HttpFailure(resp.code)
            resp.readMetadata()
        }
    }

    /** \u5df2\u77e5\u957f\u5ea6\u53ef\u4ee5\u63d0\u524d\u62d2\u7edd\uff0c\u5b9e\u9645\u8bfb\u53d6\u4e0a\u9650\u4e5f\u8986\u76d6\u5206\u5757\u548c\u89e3\u538b\u540e\u7684\u54cd\u5e94\u3002 */
    private fun Response.readMetadata(): String {
        val metadata = body ?: throw IOException("empty body")
        if (metadata.contentLength() > MAX_METADATA_BYTES || metadata.source().request(MAX_METADATA_BYTES + 1)) {
            throw MetadataTooLarge()
        }
        return metadata.string()
    }

    private suspend fun <T> execute(client: OkHttpClient, request: Request, read: (Response) -> T): T =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        val result = response.use(read)
                        continuation.resume(result)
                    } catch (e: Exception) {
                        continuation.resumeWithException(e)
                    }
                }
            })
        }

    /**
     * \u4ece GitHub \u7684\u9644\u4ef6\u5217\u8868\u7f51\u9875\u91cc\u8bfb APK:\u6bcf\u4e00\u884c\u4e00\u4e2a\u9644\u4ef6,\u884c\u5185\u6709\u4e0b\u8f7d\u8def\u5f84\u548c `sha256:...`\u3002
     * \u7f51\u9875\u7ed3\u6784\u53d8\u4e86\u5c31\u9000\u56de\u5168\u6587\u627e\u6587\u4ef6\u540d(\u8fd9\u65f6\u6ca1\u6709\u6458\u8981,\u5b89\u88c5\u524d\u4ecd\u4f1a\u9a8c\u7b7e\u540d)\u3002
     */
    private fun parseAssets(html: String, tag: String, base: String): List<Releases.ReleaseAsset> {
        val byName = LinkedHashMap<String, String?>()
        for (row in ROW.split(html).drop(1)) {
            val name = APK.find(row)?.groupValues?.get(1) ?: continue
            val digests = DIGEST.findAll(row).map { it.value }.distinct().toList()
            if (name !in byName) byName[name] = digests.singleOrNull()
            if (byName.size >= 32) break
        }
        if (byName.isEmpty()) {
            APK.findAll(html).forEach { match ->
                val name = match.groupValues[1]
                if (name !in byName) byName[name] = null
            }
        }
        return byName.map { (name, digest) ->
            Releases.ReleaseAsset(name, "$base/download/$tag/$name", null, digest)
        }
    }

    private class HttpFailure(val code: Int) : IOException("HTTP $code")
    private class MetadataTooLarge : IOException("update metadata exceeds $MAX_METADATA_BYTES bytes")
}
