package com.orbit.assistant.about

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** \u4e00\u4e2a\u53d1\u5e03\u7684\u7248\u672c:\u7248\u672c\u53f7(\u4e0d\u5e26 v)\u3001\u6807\u9898\u3001\u66f4\u65b0\u8bf4\u660e(Markdown)\u3001\u53d1\u5e03\u65e5\u671f\u3001\u53d1\u5e03\u9875\u3001APK \u76f4\u94fe\u3002 */
data class ReleaseInfo(
    val version: String,
    val name: String,
    /** \u66f4\u65b0\u8bf4\u660e\u3002 */
    val notes: String,
    /** \u53d1\u5e03\u65e5\u671f yyyy-MM-dd;\u6765\u6e90\u6ca1\u5199\u65f6\u4e3a\u7a7a\u3002 */
    val date: String?,
    val pageUrl: String,
    val apkUrl: String?,
    /** APK \u9644\u4ef6\u7684\u5b57\u8282\u6570;\u63a5\u53e3\u6ca1\u7ed9\u65f6\u4e3a\u7a7a\u3002 */
    val apkSize: Long? = null,
    /** APK \u9644\u4ef6\u7684\u6458\u8981,\u5f62\u5982 `sha256:<hex>`;\u8f83\u65e9\u7684\u9644\u4ef6\u6ca1\u6709,\u8fd9\u65f6\u53ea\u9760\u5305\u540d\u3001\u7248\u672c\u53f7\u548c\u7b7e\u540d\u628a\u5173\u3002 */
    val apkDigest: String? = null,
    /** \u5df2\u8bfb\u5230\u9644\u4ef6\u5217\u8868\uff0c\u7a7a\u7684 apkUrl \u8868\u793a\u5217\u8868\u91cc\u6ca1\u6709\u517c\u5bb9\u5305\u3002 */
    val apkListKnown: Boolean = false,
) {
    /** \u300c\u4ece GitHub \u4e0b\u8f7d\u300d\u6253\u5f00\u7684\u5730\u5740:\u6709 APK \u76f4\u94fe\u5c31\u4e0b APK,\u6ca1\u6709\u5c31\u6253\u5f00\u53d1\u5e03\u9875\u3002 */
    val downloadUrl: String get() = apkUrl ?: pageUrl
}

/**
 * \u8bfb GitHub \u53d1\u5e03\u9875\u63a5\u53e3(releases/latest)\u7684\u7248\u672c\u4fe1\u606f:tag_name\u3001name\u3001body\u3001published_at\u3001html_url,
 * \u4ee5\u53ca assets \u91cc\u9002\u5408\u672c\u673a\u7684 APK \u7684 browser_download_url(\u89c1 [pickApk])\u3002
 */
object Releases {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * \u53d1\u5e03\u91cc\u9664\u4e86\u5168\u67b6\u6784\u7684 `Orbit-v<\u7248\u672c>.apk`,\u8fd8\u53ef\u80fd\u6709\u53ea\u5e26\u67d0\u4e2a\u67b6\u6784\u539f\u751f\u5e93\u7684\u5305,\u540d\u5b57\u4ee5 `-<\u540e\u7f00>.apk` \u7ed3\u5c3e\u3002
     * \u952e\u662f Android \u7684 ABI \u540d,\u503c\u662f\u9644\u4ef6\u540d\u540e\u7f00\u3002
     */
    private val ABI_APK_SUFFIX = mapOf("arm64-v8a" to "arm64")

    /** \u53d1\u5e03\u91cc\u7684\u4e00\u4e2a\u9644\u4ef6\u3002\u68c0\u67e5\u66f4\u65b0\u8d70\u53d1\u5e03\u9875\u515c\u5e95\u65f6,\u9644\u4ef6\u4fe1\u606f\u4ece\u7f51\u9875\u91cc\u8bfb\u51fa\u6765,\u5b57\u6bb5\u548c API \u7684\u4e00\u81f4\u3002 */
    internal data class ReleaseAsset(val name: String, val url: String, val size: Long? = null, val digest: String? = null)

    /** [deviceAbis] \u662f\u672c\u673a\u652f\u6301\u7684 ABI,\u6309\u504f\u597d\u6392\u5e8f(Build.SUPPORTED_ABIS);\u4e3a\u7a7a\u65f6\u53ea\u53d6\u5168\u67b6\u6784\u5305\u3002 */
    fun fromGitHub(text: String, deviceAbis: List<String> = emptyList()): ReleaseInfo {
        val o = json.parseToJsonElement(text).jsonObject
        val tag = o.str("tag_name") ?: error("no tag_name")
        val body = o.str("body").orEmpty()
        val assets = (o["assets"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.toAsset() }
        val apk = pickAsset(assets.orEmpty(), deviceAbis)
        val version = AppVersion.normalize(tag)
        return ReleaseInfo(
            version = version,
            name = o.str("name")?.takeIf { it.isNotBlank() } ?: version,
            notes = body.trim(),
            date = o.str("published_at")?.take(10)?.takeIf { it.length == 10 },
            pageUrl = o.str("html_url") ?: "${OrbitLinks.RELEASES}/tag/$tag",
            apkUrl = apk?.url,
            apkSize = apk?.size,
            apkDigest = apk?.digest,
            apkListKnown = assets != null,
        )
    }

    /**
     * \u4ece\u53d1\u5e03\u9875\u515c\u5e95\u67e5\u5230\u7684\u7248\u672c:\u53ea\u6709 tag,\u66f4\u65b0\u8bf4\u660e\u4e3a\u7a7a(\u8bf4\u660e\u53ea\u5728 API \u91cc)\u3002
     * [assets] \u4e3a null \u8868\u793a\u9644\u4ef6\u9875\u65e0\u6cd5\u8bfb\u53d6\uff0c\u6b64\u65f6\u6309 Orbit \u7684\u56fa\u5b9a\u547d\u540d\u63a8\u6d4b\u5168\u67b6\u6784\u5305\u5730\u5740\u3002
     * \u5df2\u8bfb\u53d6\u9644\u4ef6\u9875\u65f6\uff0c\u53ea\u63d0\u4f9b\u5217\u8868\u91cc\u4e0e\u8bbe\u5907\u517c\u5bb9\u7684\u5305\u3002
     */
    internal fun fromPage(tag: String, assets: List<ReleaseAsset>?, deviceAbis: List<String>, releasesUrl: String): ReleaseInfo {
        val base = releasesUrl.trimEnd('/')
        val apk = assets?.let { pickAsset(it, deviceAbis) }
        val version = AppVersion.normalize(tag)
        return ReleaseInfo(
            version = version,
            name = version,
            notes = "",
            date = null,
            pageUrl = "$base/tag/$tag",
            apkUrl = apk?.url ?: if (assets == null) "$base/download/$tag/Orbit-$tag.apk" else null,
            apkSize = apk?.size,
            apkDigest = apk?.digest,
            apkListKnown = assets != null,
        )
    }

    /**
     * \u672c\u673a\u652f\u6301\u67d0\u4e2a\u67b6\u6784\u3001\u53d1\u5e03\u91cc\u53c8\u6709\u8fd9\u4e2a\u67b6\u6784\u7684\u4e13\u7528\u5305\u65f6\u53d6\u4e13\u7528\u5305(\u66f4\u5c0f);\u5426\u5219\u53d6\u5168\u67b6\u6784\u5305\u3002
     * \u53ea\u6709\u522b\u7684\u67b6\u6784\u7684\u4e13\u7528\u5305\u65f6\u4e0d\u53d6(\u88c5\u4e0d\u4e0a),\u8fd9\u65f6\u6253\u5f00\u53d1\u5e03\u9875\u3002
     */
    internal fun pickAsset(assets: List<ReleaseAsset>, deviceAbis: List<String>): ReleaseAsset? {
        val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        fun named(suffix: String) = apks.firstOrNull { it.name.endsWith("-$suffix.apk", ignoreCase = true) }
        val forDevice = deviceAbis.firstNotNullOfOrNull { abi -> ABI_APK_SUFFIX[abi]?.let(::named) }
        val universal = apks.firstOrNull { a -> ABI_APK_SUFFIX.values.none { a.name.endsWith("-$it.apk", ignoreCase = true) } }
        return forDevice ?: universal
    }

    /** \u6bd4\u8f83\u5df2\u9009 APK \u5bf9\u672c\u673a\u7684\u9002\u914d\u7a0b\u5ea6\uff0c\u4e0e\u9644\u4ef6\u9009\u62e9\u4f7f\u7528\u76f8\u540c\u7684 ABI \u4f18\u5148\u987a\u5e8f\u3002 */
    internal fun apkPreference(url: String?, deviceAbis: List<String>): Int {
        if (url == null) return 0
        val name = url.substringBefore('?').substringBefore('#').substringAfterLast('/')
        val suffix = ABI_APK_SUFFIX.values.firstOrNull { name.endsWith("-$it.apk", ignoreCase = true) }
            ?: return 1
        val index = deviceAbis.indexOfFirst { ABI_APK_SUFFIX[it] == suffix }
        return if (index < 0) 0 else deviceAbis.size - index + 1
    }

    private fun JsonObject.toAsset(): ReleaseAsset? {
        val name = str("name") ?: return null
        val url = str("browser_download_url") ?: return null
        return ReleaseAsset(name, url, strOrNumber("size")?.toLongOrNull(), str("digest"))
    }

    /** \u5b58\u76d8\u7528:\u8bb0\u4e0b\u6700\u8fd1\u4e00\u6b21\u67e5\u5230\u7684\u7248\u672c,\u4e0b\u6b21\u6253\u5f00 App \u65f6\u7ea2\u70b9\u8fd8\u5728\u3002 */
    fun toJson(r: ReleaseInfo): JsonObject = buildJsonObject {
        put("version", r.version)
        put("name", r.name)
        put("notes", r.notes)
        r.date?.let { put("date", it) }
        put("pageUrl", r.pageUrl)
        r.apkUrl?.let { put("apkUrl", it) }
        r.apkSize?.let { put("apkSize", it) }
        r.apkDigest?.let { put("apkDigest", it) }
        if (r.apkListKnown) put("apkListKnown", true)
    }

    fun fromJson(o: JsonObject): ReleaseInfo? = runCatching {
        ReleaseInfo(
            version = o.str("version")!!, name = o.str("name") ?: o.str("version")!!, notes = o.str("notes").orEmpty(),
            date = o.str("date"), pageUrl = o.str("pageUrl") ?: OrbitLinks.RELEASES, apkUrl = o.str("apkUrl"),
            apkSize = o.strOrNumber("apkSize")?.toLongOrNull(), apkDigest = o.str("apkDigest"),
            apkListKnown = (o["apkListKnown"] as? JsonPrimitive)?.booleanOrNull == true,
        )
    }.getOrNull()

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.strOrNumber(key: String): String? = (this[key] as? JsonPrimitive)?.content
}
