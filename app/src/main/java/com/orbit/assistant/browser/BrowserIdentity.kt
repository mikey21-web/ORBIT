package com.orbit.assistant.browser

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.File

/**
 * \u6d4f\u89c8\u5668\u9875\u7528\u624b\u673a\u7248\u8fd8\u662f\u7535\u8111\u7248\u7f51\u9875:
 * - \u7528\u6237\u81ea\u5df1\u6d4f\u89c8\u9ed8\u8ba4\u624b\u673a\u7248;\u5728\u300c\u66f4\u591a\u300d\u91cc\u6362\u6210\u7535\u8111\u7248\u7684\u7f51\u7ad9\u8bb0\u5728 [UserSiteModes],\u4e0b\u6b21\u4e5f\u7528\u7535\u8111\u7248;
 * - \u300c\u7ed9 Orbit \u767b\u5f55\u300d(\u4ece\u5e38\u7528\u7f51\u7ad9\u6253\u5f00\u8fd8\u6ca1\u767b\u5f55\u7684\u7f51\u7ad9)\u65f6\u6574\u4e2a\u6807\u7b7e\u7167 Orbit \u529e\u4e8b\u65f6\u7684\u8eab\u4efd\u8d70([agentMobile]),
 *   \u767b\u5f55\u7559\u4e0b\u7684 Cookie \u548c Orbit \u529e\u4e8b\u65f6\u770b\u5230\u7684\u7f51\u7ad9\u662f\u540c\u4e00\u7248,Orbit \u90a3\u8fb9\u4e5f\u662f\u767b\u5f55\u7684\u3002
 * Agent \u81ea\u5df1\u7684\u6807\u7b7e\u4e0d\u770b\u8fd9\u91cc,\u6309\u7ad9\u70b9\u8bb0\u4f4f\u7684\u90a3\u4efd\u7167\u65e7(\u9ed8\u8ba4\u7535\u8111\u7248)\u3002
 */
object BrowserIdentity {
    /** \u8fd4\u56de true \u7528\u624b\u673a\u7248\u3002 */
    fun mobile(loginForOrbit: Boolean, agentMobile: Boolean, userDesktop: Boolean): Boolean =
        if (loginForOrbit) agentMobile else !userDesktop

    /** \u4ece\u5e38\u7528\u7f51\u7ad9\u6253\u5f00:\u8fd8\u6ca1\u767b\u5f55\u7684\u8d70\u300c\u7ed9 Orbit \u767b\u5f55\u300d\u3002 */
    fun loginFlow(site: FavoriteSite): Boolean = !site.loggedIn
}

/**
 * \u7528\u6237\u5728\u6d4f\u89c8\u5668\u9875\u91cc\u6362\u6210\u7535\u8111\u7248\u7684\u7f51\u7ad9(\u9ed8\u8ba4\u624b\u673a\u7248)\u3002\u6309\u4e3b\u673a\u540d\u8bb0,\u53bb\u6389\u5f00\u5934\u7684 www.;\u5b50\u57df\u540d\u8ddf\u7740\u4e0a\u7ea7\u8d70
 * (\u8bb0\u4e86 example.com,m.example.com \u4e5f\u7528\u7535\u8111\u7248)\u3002\u548c Agent \u7684\u90a3\u4efd\u5206\u5f00\u5b58,\u4e92\u4e0d\u5f71\u54cd\u3002
 * \u5b58\u5728 App \u79c1\u6709\u76ee\u5f55\u7684\u4e00\u4e2a JSON \u6587\u4ef6\u91cc,\u574f\u4e86\u5c31\u4ece\u7a7a\u8868\u5f00\u59cb\u3002
 */
class UserSiteModes(dir: File) {
    private val file = File(dir, FILE)
    private val desktop = LinkedHashSet<String>()

    init {
        runCatching {
            if (file.isFile) {
                (Json.parseToJsonElement(file.readText()) as? JsonArray)?.forEach { e ->
                    (e as? JsonPrimitive)?.contentOrNull?.let(::key)?.let { desktop += it }
                }
            }
        }
    }

    @Synchronized
    fun isDesktop(host: String?): Boolean {
        var h = host?.let(::key) ?: return false
        while (true) {
            if (h in desktop) return true
            val dot = h.indexOf('.')
            if (dot < 0) return false
            h = h.substring(dot + 1)
        }
    }

    /** \u8bb0\u4e0b\u8fd9\u4e2a\u7f51\u7ad9\u7528\u54ea\u4e00\u7248;\u6362\u56de\u624b\u673a\u7248\u65f6\u8fde\u4e0a\u7ea7\u57df\u540d\u7684\u8bb0\u5f55\u4e00\u8d77\u53bb\u6389,\u5426\u5219\u8fd8\u4f1a\u8ddf\u7740\u4e0a\u7ea7\u8d70\u3002 */
    @Synchronized
    fun set(host: String, desktop: Boolean) {
        val k = key(host) ?: return
        if (desktop) this.desktop += k
        else this.desktop.removeAll { k == it || k.endsWith(".$it") }
        save()
    }

    private fun save() {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            tmp.writeText(JsonArray(desktop.map(::JsonPrimitive)).toString())
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText())
                tmp.delete()
            }
        }
    }

    private companion object {
        const val FILE = "browser_site_modes.json"

        fun key(host: String): String? =
            host.trim().trimEnd('.').lowercase().removePrefix("www.").takeIf { it.isNotEmpty() && ' ' !in it && '/' !in it }
    }
}
