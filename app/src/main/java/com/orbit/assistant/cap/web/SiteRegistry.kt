package com.orbit.assistant.cap.web

import com.orbit.assistant.core.cap.web.WebUrlPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File

/**
 * \u7ad9\u70b9\u767b\u8bb0\u8868\u91cc\u7684\u4e00\u9879:\u4e3b\u673a\u540d\u3001\u6700\u8fd1\u8bbf\u95ee\u65f6\u95f4\u3001\u662f\u5426\u5728 Orbit \u91cc\u5904\u4e8e\u767b\u5f55\u72b6\u6001(\u767b\u5f55\u6838\u5b9e\u8fc7\u3001\u6216\u9875\u9762\u4e0a\u770b\u51fa\u5df2\u767b\u5f55\u65f6\u6253\u4e0a,
 * \u770b\u51fa\u5df2\u9000\u51fa\u65f6\u53bb\u6389)\u3002[challengedAtMs] / [challenge]:\u6700\u8fd1\u4e00\u6b21\u5728\u8fd9\u4e2a\u7f51\u7ad9\u4e0a\u78b0\u5230\u4eba\u673a\u9a8c\u8bc1\u6216\u8bbf\u95ee\u62e6\u622a\u7684\u65f6\u95f4\u4e0e\u79cd\u7c7b
 * (captcha / access_blocked),\u8fd9\u4e2a\u7f51\u7ad9\u7684\u4f1a\u8bdd\u53ef\u80fd\u5df2\u88ab\u7f51\u7ad9\u76ef\u4e0a;\u8fc7\u4e86 [SiteRegistry.CHALLENGE_TTL_MS] \u6216\u6e05\u9664\u8be5\u7ad9\u6570\u636e\u540e\u4e0d\u518d\u7b97\u3002
 */
data class SiteEntry(
    val host: String,
    val lastVisitMs: Long,
    val loggedInByUser: Boolean,
    val challengedAtMs: Long? = null,
    val challenge: String? = null,
) {
    /** \u6b64\u523b([now])\u8fd8\u7b97\u300c\u78b0\u5230\u8fc7\u62e6\u622a\u300d\u3002 */
    fun challenged(now: Long): Boolean = challengedAtMs?.let { now - it < SiteRegistry.CHALLENGE_TTL_MS } == true
}

/**
 * \u7ad9\u70b9\u767b\u8bb0\u8868:\u8bb0\u4e0b Agent \u548c\u7528\u6237\u5728\u5185\u7f6e\u6d4f\u89c8\u5668\u91cc\u8bbf\u95ee\u8fc7\u7684\u7f51\u7ad9\u3002\u7cfb\u7edf\u63a5\u53e3\u5217\u4e0d\u51fa\u6240\u6709\u5b58\u4e86 Cookie \u7684\u7ad9\u70b9,
 * \u6240\u4ee5\u5b83\u662f\u8bbe\u7f6e\u9875\u300c\u7f51\u7ad9\u767b\u5f55\u300d\u80fd\u5c55\u793a\u7684\u552f\u4e00\u6765\u6e90\u3002\u5b58\u5728 App \u79c1\u6709\u76ee\u5f55\u7684\u4e00\u4e2a JSON \u6587\u4ef6\u91cc;
 * \u6587\u4ef6\u574f\u4e86\u65f6\u632a\u5230\u4e00\u8fb9\u7559\u7740(\u4e0d\u62ff\u65b0\u5185\u5bb9\u8986\u76d6),\u4ece\u7a7a\u8868\u91cd\u65b0\u5f00\u59cb\u3002
 */
class SiteRegistry(private val dir: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val file = File(dir, FILE)
    private val sites = LinkedHashMap<String, SiteEntry>()
    private var corrupt = false
    private val _entries = MutableStateFlow<List<SiteEntry>>(emptyList())

    /** \u548c [list] \u76f8\u540c\u7684\u5185\u5bb9,\u53d8\u5316\u65f6\u66f4\u65b0,\u7ed9\u754c\u9762\u7528\u3002 */
    val entries: StateFlow<List<SiteEntry>> = _entries.asStateFlow()

    init {
        load()
        publish()
    }

    @Synchronized
    fun visited(host: String) {
        val h = normalize(host) ?: return
        sites[h] = sites[h]?.copy(lastVisitMs = clock()) ?: SiteEntry(h, clock(), false)
        save()
    }

    /** \u9875\u9762\u4e0a\u770b\u51fa\u7684\u767b\u5f55\u72b6\u6001:\u5df2\u767b\u5f55\u8bb0\u4e0a\u3001\u5df2\u9000\u51fa\u53bb\u6389(\u4f1a\u8bdd\u8fc7\u671f\u4e86),\u770b\u4e0d\u51fa\u4e0d\u52a8\u3002\u8fd4\u56de\u8bb0\u5f55\u662f\u5426\u53d8\u4e86\u3002 */
    @Synchronized
    fun loginObserved(host: String, state: LoginState): Boolean {
        val h = normalize(host) ?: return false
        val want = when (state) { LoginState.SignedIn -> true; LoginState.SignedOut -> false; LoginState.Unknown -> return false }
        val cur = sites[h]
        if ((cur?.loggedInByUser ?: false) == want) return false
        sites[h] = (cur ?: SiteEntry(h, clock(), false)).copy(loggedInByUser = want)
        save()
        return true
    }

    /**
     * \u4eba\u673a\u9a8c\u8bc1\u6216\u8bbf\u95ee\u62e6\u622a\u628a\u4efb\u52a1\u62e6\u4f4f\u4e86([kind]:captcha / access_blocked):\u8bb0\u4e0b\u65f6\u95f4\u4e0e\u79cd\u7c7b\u3002
     * \u540c\u4e00\u79cd\u5728 [CHALLENGE_REFRESH_MS] \u5185\u8bb0\u8fc7\u5c31\u4e0d\u91cd\u5199\u3002
     */
    @Synchronized
    fun challenged(host: String, kind: String) {
        val h = normalize(host) ?: return
        val cur = sites[h]
        if (cur?.challenge == kind && cur.challengedAtMs?.let { clock() - it < CHALLENGE_REFRESH_MS } == true) return
        sites[h] = (cur ?: SiteEntry(h, clock(), false)).copy(challengedAtMs = clock(), challenge = kind)
        save()
    }

    /** \u6b64\u523b\u8fd8\u7b97\u78b0\u5230\u8fc7\u62e6\u622a\u7684\u7f51\u7ad9\u3002 */
    @Synchronized
    fun challengedSites(): Set<String> {
        val now = clock()
        return sites.values.filter { it.challenged(now) }.map { it.host }.toSet()
    }

    @Synchronized
    fun markLoggedIn(host: String) {
        val h = normalize(host) ?: return
        sites[h] = (sites[h] ?: SiteEntry(h, clock(), false)).copy(loggedInByUser = true)
        save()
    }

    /** \u767b\u5f55\u8fc7\u7684\u5728\u524d,\u518d\u6309\u6700\u8fd1\u8bbf\u95ee\u3002 */
    @Synchronized
    fun list(): List<SiteEntry> = sorted()

    @Synchronized
    fun remove(host: String) {
        val h = normalize(host) ?: return
        if (sites.remove(h) != null) save()
    }

    @Synchronized
    fun clear() {
        sites.clear()
        save()
    }

    private fun sorted() = sites.values.sortedWith(compareByDescending<SiteEntry> { it.loggedInByUser }.thenByDescending { it.lastVisitMs })

    private fun publish() {
        _entries.value = sorted()
    }

    private fun load() {
        if (!file.isFile) return
        val parsed = try {
            (Json.parseToJsonElement(file.readText()) as? JsonArray)?.mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                val host = (o["host"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let(::normalize) ?: return@mapNotNull null
                SiteEntry(
                    host, (o["lastVisitMs"] as? JsonPrimitive)?.longOrNull ?: 0L, (o["loggedIn"] as? JsonPrimitive)?.booleanOrNull == true,
                    (o["challengedAt"] as? JsonPrimitive)?.longOrNull, (o["challenge"] as? JsonPrimitive)?.takeIf { it.isString }?.content,
                )
            }
        } catch (e: SerializationException) {
            null
        }
        if (parsed == null) {
            corrupt = true
            return
        }
        parsed.forEach { sites[it.host] = it }
    }

    private fun save() {
        dir.mkdirs()
        if (corrupt) {
            // \u635f\u574f\u7684\u6587\u4ef6\u632a\u5230\u4e00\u8fb9\u7559\u7740,\u4e0d\u62ff\u65b0\u5185\u5bb9\u8986\u76d6\u6389
            file.renameTo(File(dir, "$FILE.corrupt-${clock()}"))
            corrupt = false
        }
        val json = JsonArray(sites.values.map {
            buildJsonObject {
                put("host", it.host); put("lastVisitMs", it.lastVisitMs); put("loggedIn", it.loggedInByUser)
                it.challengedAtMs?.let { t -> put("challengedAt", t) }
                it.challenge?.let { k -> put("challenge", k) }
            }
        }).toString()
        // \u5148\u5199\u4e34\u65f6\u6587\u4ef6\u518d\u6539\u540d,\u5199\u5230\u4e00\u534a\u88ab\u6740\u4e0d\u4f1a\u7559\u4e0b\u534a\u4e2a\u6587\u4ef6
        val tmp = File(dir, "$FILE.tmp")
        tmp.writeText(json)
        if (!tmp.renameTo(file)) {
            file.writeText(json)
            tmp.delete()
        }
        publish()
    }

    companion object {
        /** \u78b0\u5230\u62e6\u622a\u7684\u6807\u8bb0\u4fdd\u7559\u8fd9\u4e48\u4e45(\u4e4b\u540e\u7f51\u7ad9\u591a\u534a\u5df2\u4e0d\u518d\u76ef\u7740\u8fd9\u6b21\u4f1a\u8bdd)\u3002 */
        const val CHALLENGE_TTL_MS = 7L * 24 * 60 * 60 * 1000
        /** \u540c\u4e00\u79cd\u62e6\u622a\u8fd9\u4e48\u4e45\u4e4b\u5185\u518d\u78b0\u5230\u4e0d\u91cd\u5199\u8bb0\u5f55\u3002 */
        const val CHALLENGE_REFRESH_MS = 10L * 60 * 1000
        /** \u7b97\u4f5c\u300c\u7f51\u7ad9\u76ef\u4e0a\u4e86\u8fd9\u6b21\u4f1a\u8bdd\u300d\u7684\u63a5\u7ba1\u539f\u56e0\u3002 */
        val CHALLENGE_KINDS = setOf("captcha", "access_blocked")
        private const val FILE = "sites.json"

        /** \u4e3b\u673a\u540d\u7edf\u4e00\u6210\u5c0f\u5199\u3001\u53bb\u6389 www.;\u4f20\u8fdb\u6765\u7684\u662f\u7f51\u5740\u4e5f\u8ba4\u3002\u4e0d\u50cf\u4e3b\u673a\u540d\u7684\u4e0d\u767b\u8bb0\u3002 */
        private fun normalize(raw: String): String? {
            val s = raw.trim()
            if (s.isEmpty()) return null
            return WebUrlPolicy.host(if (s.contains("://")) s else "https://$s")?.takeIf { h -> h.none { it.isWhitespace() } }
        }
    }
}
