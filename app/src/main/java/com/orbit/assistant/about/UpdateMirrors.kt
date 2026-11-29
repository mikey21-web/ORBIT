package com.orbit.assistant.about

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * \u4e00\u4e2a GitHub \u4e0b\u8f7d\u955c\u50cf\u3002[prefix] \u5f62\u5982 `https://ghfast.top/`,\u5b8c\u6574\u5730\u5740\u662f prefix + \u5b98\u65b9\u9644\u4ef6\u5730\u5740\u3002
 * \u7528\u6237\u53ef\u6539\u540d\u3001\u6539\u5730\u5740\u3001\u8c03\u987a\u5e8f\u3001\u589e\u5220;GitHub \u5b98\u65b9\u59cb\u7ec8\u6392\u5728\u6700\u540e\u515c\u5e95,\u4e0d\u5728\u8fd9\u4e2a\u5217\u8868\u91cc\u3002
 */
@Serializable
data class UpdateMirror(val id: String, val name: String, val prefix: String)

/** \u66f4\u65b0\u8d70\u7684\u955c\u50cf\u8bbe\u7f6e:\u603b\u5f00\u5173\u548c\u6309\u987a\u5e8f\u5c1d\u8bd5\u7684\u5217\u8868\u3002 */
@Serializable
data class MirrorSettings(val enabled: Boolean = false, val mirrors: List<UpdateMirror> = emptyList()) {
    companion object {
        val OFF = MirrorSettings()
    }
}

/** \u4fdd\u5b58\u955c\u50cf\u5217\u8868\u6ca1\u901a\u8fc7\u65f6\u7684\u539f\u56e0\u3002\u754c\u9762\u53ea\u5728\u5199\u5165\u6210\u529f\u540e\u6539\u5217\u8868\u3002 */
enum class UpdateMirrorError { InvalidName, InvalidPrefix, Duplicate, TooMany, SaveFailed, Unreadable }

/**
 * \u7528\u6237\u53ef\u7ba1\u7406\u7684\u66f4\u65b0\u955c\u50cf\u5217\u8868\u3002\u6587\u4ef6\u8fd8\u4e0d\u5b58\u5728\u65f6\u5199\u5165 [UpdateMirrors.PRESETS] \u4e00\u6b21;
 * \u4e4b\u540e\u7528\u6237\u7684\u589e\u5220\u6539\u3001\u6392\u5e8f\u5c31\u662f\u8fd9\u4efd\u5217\u8868\u672c\u8eab,\u5347\u7ea7 App \u4e0d\u4f1a\u628a\u7528\u6237\u6539\u8fc7\u7684\u987a\u5e8f\u76d6\u6389\u3002
 * \u8bfb\u4e0d\u51fa\u6765\u65f6\u4e0d\u8986\u76d6\u539f\u6587\u4ef6,\u8981\u7b49\u7528\u6237\u660e\u786e\u6062\u590d\u9ed8\u8ba4\u3002
 */
class UpdateMirrorStore(
    private val file: File,
    private val ids: () -> String = { UUID.randomUUID().toString() },
) {
    private val _mirrors = MutableStateFlow<List<UpdateMirror>>(emptyList())
    private val _enabled = MutableStateFlow(false)
    private val _unreadable = MutableStateFlow(false)
    private var loaded = false
    private var attempted = false

    val mirrors: StateFlow<List<UpdateMirror>> = _mirrors.asStateFlow()
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    /** \u5df2\u6709\u6587\u4ef6\u8bfb\u4e0d\u51fa\u6765\u3002\u6b64\u65f6\u4e0d\u80fd\u589e\u5220\u6539,\u907f\u514d\u7528\u7a7a\u5217\u8868\u76d6\u6389\u8fd8\u6ca1\u8bfb\u5230\u7684\u5185\u5bb9\u3002 */
    val unreadable: StateFlow<Boolean> = _unreadable.asStateFlow()

    @Synchronized
    fun ensureLoaded() {
        if (loaded || attempted) return
        attempted = true
        when (val read = read()) {
            Read.Missing -> {
                val seeded = presets()
                // \u5199\u4e0d\u8fdb\u53bb\u4e5f\u5148\u628a\u9884\u8bbe\u653e\u8fdb\u5185\u5b58:\u4e0b\u8f7d\u548c\u68c0\u67e5\u66f4\u65b0\u7167\u6837\u80fd\u7528,\u4e0b\u6b21\u6539\u52a8\u518d\u5199\u3002
                write(false, seeded)
                publish(false, seeded)
            }
            is Read.Ok -> publish(read.enabled, read.mirrors)
            Read.Failed -> {
                _mirrors.value = emptyList()
                _enabled.value = false
                _unreadable.value = true
                loaded = true
            }
        }
    }

    /** \u4e0b\u8f7d\u548c\u68c0\u67e5\u66f4\u65b0\u53d6\u8fd9\u4e00\u4efd:\u5f00\u5173\u548c\u5217\u8868\u4e00\u8d77\u8bfb,\u4fdd\u8bc1\u662f\u540c\u4e00\u6b21\u8bbe\u7f6e\u3002 */
    @Synchronized
    fun snapshot(): MirrorSettings {
        ensureLoaded()
        return MirrorSettings(_enabled.value, _mirrors.value)
    }

    @Synchronized
    fun setEnabled(on: Boolean): UpdateMirrorError? {
        guard()?.let { return it }
        if (_enabled.value == on) return null
        return commit(on, _mirrors.value)
    }

    @Synchronized
    fun add(name: String, prefix: String): UpdateMirrorError? {
        guard()?.let { return it }
        val prefixValue = UpdateMirrors.normalizePrefix(prefix) ?: return UpdateMirrorError.InvalidPrefix
        val nameValue = displayName(name, prefixValue) ?: return UpdateMirrorError.InvalidName
        if (_mirrors.value.size >= UpdateMirrors.MAX) return UpdateMirrorError.TooMany
        if (_mirrors.value.any { it.prefix.equals(prefixValue, ignoreCase = true) }) return UpdateMirrorError.Duplicate
        return commit(_enabled.value, _mirrors.value + UpdateMirror(ids(), nameValue, prefixValue))
    }

    @Synchronized
    fun update(id: String, name: String, prefix: String): UpdateMirrorError? {
        guard()?.let { return it }
        val prefixValue = UpdateMirrors.normalizePrefix(prefix) ?: return UpdateMirrorError.InvalidPrefix
        val nameValue = displayName(name, prefixValue) ?: return UpdateMirrorError.InvalidName
        val index = _mirrors.value.indexOfFirst { it.id == id }
        if (index < 0) return null
        if (_mirrors.value.anyIndexed { i, m -> i != index && m.prefix.equals(prefixValue, ignoreCase = true) }) {
            return UpdateMirrorError.Duplicate
        }
        return commit(
            _enabled.value,
            _mirrors.value.mapIndexed { i, mirror -> if (i == index) mirror.copy(name = nameValue, prefix = prefixValue) else mirror },
        )
    }

    @Synchronized
    fun delete(id: String): UpdateMirrorError? {
        guard()?.let { return it }
        if (_mirrors.value.none { it.id == id }) return null
        return commit(_enabled.value, _mirrors.value.filterNot { it.id == id })
    }

    /** \u6309\u62d6\u52a8\u5f00\u59cb\u65f6\u770b\u5230\u7684\u5b8c\u6574 ID \u5217\u8868\u6392\u5e8f,\u907f\u514d\u5e76\u53d1\u589e\u5220\u65f6\u4e22\u5931\u955c\u50cf\u3002 */
    @Synchronized
    fun reorder(ids: List<String>): UpdateMirrorError? {
        guard()?.let { return it }
        val current = _mirrors.value
        if (ids.size != current.size || ids.toSet() != current.map { it.id }.toSet()) return UpdateMirrorError.SaveFailed
        val byId = current.associateBy { it.id }
        val reordered = ids.map { byId.getValue(it) }
        return if (reordered == current) null else commit(_enabled.value, reordered)
    }

    /** \u7528\u6237\u660e\u786e\u8981\u56de\u9884\u8bbe\u65f6\u8c03\u7528;\u8bfb\u4e0d\u51fa\u6765\u7684\u65e7\u6587\u4ef6\u4e5f\u5728\u8fd9\u91cc\u88ab\u6362\u6389\u3002 */
    @Synchronized
    fun resetDefaults(): UpdateMirrorError? = commit(_enabled.value, presets())

    private fun presets() = UpdateMirrors.PRESETS.map { UpdateMirror(ids(), it.name, it.prefix) }

    private fun guard(): UpdateMirrorError? {
        ensureLoaded()
        return if (_unreadable.value) UpdateMirrorError.Unreadable else null
    }

    private fun publish(enabled: Boolean, mirrors: List<UpdateMirror>) {
        _enabled.value = enabled
        _mirrors.value = mirrors
        _unreadable.value = false
        loaded = true
    }

    private fun commit(enabled: Boolean, mirrors: List<UpdateMirror>): UpdateMirrorError? {
        if (!write(enabled, mirrors)) return UpdateMirrorError.SaveFailed
        publish(enabled, mirrors)
        return null
    }

    private fun read(): Read {
        if (!file.exists()) return Read.Missing
        if (!file.isFile) return Read.Failed
        return try {
            val o = Json.parseToJsonElement(file.readText()) as? JsonObject ?: return Read.Failed
            val enabled = (o["enabled"] as? JsonPrimitive)?.booleanOrNull ?: false
            val array = o["mirrors"] as? JsonArray ?: JsonArray(emptyList())
            val mirrors = array.mapNotNull { element ->
                val m = element as? JsonObject ?: return@mapNotNull null
                val id = text(m, "id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val name = text(m, "name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val prefix = text(m, "prefix")?.let(UpdateMirrors::normalizePrefix) ?: return@mapNotNull null
                UpdateMirror(id, name, prefix)
            }.distinctBy { it.id }
            Read.Ok(enabled, mirrors)
        } catch (_: SerializationException) {
            Read.Failed
        } catch (_: IOException) {
            Read.Failed
        }
    }

    private fun write(enabled: Boolean, mirrors: List<UpdateMirror>): Boolean {
        val parent = file.parentFile ?: return false
        if (!parent.isDirectory && !parent.mkdirs()) return false
        return try {
            val json = storageJson.encodeToString(MirrorSettings(enabled, mirrors))
            // \u5148\u5199\u4e34\u65f6\u6587\u4ef6\u518d\u6539\u540d,\u5199\u5230\u4e00\u534a\u88ab\u6740\u4e0d\u4f1a\u7559\u4e0b\u534a\u4e2a\u6587\u4ef6\u3002\u76ee\u6807\u5df2\u5b58\u5728\u65f6\u6539\u540d\u4f1a\u5931\u8d25,\u8fd9\u65f6\u518d\u8986\u76d6\u5199\u3002
            val tmp = File(parent, "${file.name}.tmp")
            tmp.writeText(json)
            if (!tmp.renameTo(file)) {
                file.writeText(json)
                tmp.delete()
            }
            file.isFile
        } catch (_: IOException) {
            false
        }
    }

    private sealed interface Read {
        data object Missing : Read
        data class Ok(val enabled: Boolean, val mirrors: List<UpdateMirror>) : Read
        data object Failed : Read
    }

    /** \u7a7a\u540d\u5b57\u7528\u4e3b\u673a\u540d;\u592a\u957f\u8fd4\u56de\u7a7a(\u8c03\u7528\u65b9\u62a5 [UpdateMirrorError.InvalidName])\u3002 */
    private fun displayName(name: String, prefix: String): String? {
        val trimmed = name.trim()
        if (trimmed.codePointCount(0, trimmed.length) > UpdateMirrors.NAME_MAX) return null
        return trimmed.ifEmpty { UpdateMirrors.host(prefix) }
    }

    companion object {
        const val FILE = "update-mirrors.json"
        private val storageJson = Json { encodeDefaults = true }

        private fun text(o: JsonObject, key: String) = (o[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

        private inline fun <T> List<T>.anyIndexed(predicate: (Int, T) -> Boolean): Boolean =
            indices.any { predicate(it, this[it]) }
    }
}

/** \u955c\u50cf\u5730\u5740\u7684\u89c4\u5219\u3001\u9884\u8bbe,\u4ee5\u53ca\u4e00\u6b21\u66f4\u65b0\u8981\u5c1d\u8bd5\u7684\u5b8c\u6574\u5730\u5740\u5217\u8868\u3002 */
object UpdateMirrors {
    /** \u518d\u591a\u4f1a\u8ba9\u4e00\u6b21\u68c0\u67e5\u540c\u65f6\u6253\u51fa\u53bb\u592a\u591a\u8bf7\u6c42\u3002 */
    const val MAX = 8
    const val NAME_MAX = 40

    /**
     * \u9884\u8bbe:2026-11-15 \u5b9e\u6d4b\u80fd\u4e0b\u8f7d Orbit \u53d1\u5e03\u9644\u4ef6\u7684\u670d\u52a1\u3002\u5730\u5740\u53ea\u4fdd\u7559\u534f\u8bae\u3001\u4e3b\u673a\u548c\u8def\u5f84,\u672b\u5c3e\u8865\u659c\u6760;
     * \u5b8c\u6574\u4e0b\u8f7d\u5730\u5740\u662f `prefix + https://github.com/...`\u3002\u524d\u4e24\u4e2a\u8fd8\u80fd\u7528\u4e8e\u68c0\u67e5\u66f4\u65b0(\u4e00\u4e2a\u8d70 API,\u4e00\u4e2a\u8d70\u53d1\u5e03\u9875)\u3002
     */
    val PRESETS = listOf(
        UpdateMirror("preset-gh-proxy", "GH-Proxy", "https://gh-proxy.com/"),
        UpdateMirror("preset-ghfast", "GhFast", "https://ghfast.top/"),
        UpdateMirror("preset-ghproxy-net", "GhProxy.net", "https://ghproxy.net/"),
    )

    /**
     * \u628a\u7528\u6237\u8f93\u5165\u7684\u955c\u50cf\u5730\u5740\u89c4\u8303\u6210 `https://\u4e3b\u673a[:\u7aef\u53e3][/\u8def\u5f84]/`:
     * \u53ea\u63a5\u53d7 HTTPS,\u4e0d\u5e26\u8d26\u53f7\u5bc6\u7801\u3001\u67e5\u8be2\u4e32\u548c\u7247\u6bb5;\u4e0d\u5408\u6cd5\u65f6\u8fd4\u56de\u7a7a\u3002
     */
    fun normalizePrefix(raw: String): String? {
        val url = raw.trim().toHttpUrlOrNull() ?: return null
        if (!url.isHttps) return null
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
        if (url.query != null || url.fragment != null) return null
        if (url.host.isBlank()) return null
        val base = url.newBuilder().query(null).fragment(null).build().toString()
        return base.trimEnd('/') + "/"
    }

    fun host(prefix: String): String = prefix.toHttpUrlOrNull()?.host.orEmpty()

    /**
     * \u4e00\u6b21\u66f4\u65b0\u6309\u987a\u5e8f\u5c1d\u8bd5\u7684\u5b8c\u6574\u5730\u5740:\u7528\u6237\u955c\u50cf(\u5f00\u542f\u65f6,\u6309\u5217\u8868\u987a\u5e8f)\u5728\u524d,GitHub \u5b98\u65b9\u6c38\u8fdc\u6700\u540e\u3002
     * \u5173\u95ed\u955c\u50cf\u6216\u5217\u8868\u4e3a\u7a7a\u65f6\u53ea\u6709\u5b98\u65b9\u5730\u5740\u3002
     */
    fun candidates(officialUrl: String, settings: MirrorSettings): List<String> = buildList {
        if (settings.enabled) settings.mirrors.forEach { add(it.prefix + officialUrl) }
        add(officialUrl)
    }.distinct()
}
