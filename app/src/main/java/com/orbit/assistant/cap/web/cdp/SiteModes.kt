package com.orbit.assistant.cap.web.cdp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.File

/**
 * \u54ea\u4e9b\u7f51\u7ad9\u6539\u7528\u624b\u673a\u7248\u7f51\u9875(\u9ed8\u8ba4\u90fd\u662f\u684c\u9762\u7248)\u3002\u6309\u4e3b\u673a\u540d\u8bb0,\u53bb\u6389\u5f00\u5934\u7684 www.;\u5b50\u57df\u540d\u8ddf\u7740\u4e0a\u7ea7\u8d70
 * (\u8bb0\u4e86 example.com,m.example.com \u4e5f\u7528\u624b\u673a\u7248)\u3002\u5b58\u5728 App \u79c1\u6709\u76ee\u5f55\u7684\u4e00\u4e2a JSON \u6587\u4ef6\u91cc,\u574f\u4e86\u5c31\u4ece\u7a7a\u8868\u5f00\u59cb\u3002
 */
class SiteModes(dir: File) {
    private val file = File(dir, FILE)
    private val mobile = LinkedHashSet<String>()

    init {
        runCatching {
            if (file.isFile) {
                (Json.parseToJsonElement(file.readText()) as? JsonArray)?.forEach { e ->
                    (e as? JsonPrimitive)?.contentOrNull?.let(::key)?.let { mobile += it }
                }
            }
        }
    }

    @Synchronized
    fun isMobile(host: String?): Boolean {
        var h = host?.let(::key) ?: return false
        while (true) {
            if (h in mobile) return true
            val dot = h.indexOf('.')
            if (dot < 0) return false
            h = h.substring(dot + 1)
        }
    }

    /** \u8bb0\u4e0b\u8fd9\u4e2a\u7f51\u7ad9\u7528\u54ea\u4e00\u7248;\u6539\u6210\u684c\u9762\u7248\u65f6\u8fde\u4e0a\u7ea7\u57df\u540d\u7684\u8bb0\u5f55\u4e00\u8d77\u53bb\u6389,\u5426\u5219\u8fd8\u4f1a\u8ddf\u7740\u4e0a\u7ea7\u8d70\u3002 */
    @Synchronized
    fun set(host: String, mobile: Boolean) {
        val k = key(host) ?: return
        if (mobile) this.mobile += k
        else this.mobile.removeAll { k == it || k.endsWith(".$it") }
        save()
    }

    @Synchronized
    fun mobileSites(): List<String> = mobile.toList()

    private fun save() {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            tmp.writeText(JsonArray(mobile.map(::JsonPrimitive)).toString())
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText())
                tmp.delete()
            }
        }
    }

    private companion object {
        const val FILE = "site_modes.json"

        fun key(host: String): String? =
            host.trim().trimEnd('.').lowercase().removePrefix("www.").takeIf { it.isNotEmpty() && ' ' !in it && '/' !in it }
    }
}
