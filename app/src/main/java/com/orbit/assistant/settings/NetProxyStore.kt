package com.orbit.assistant.settings

import android.content.Context
import com.orbit.assistant.cap.web.WebProxy
import com.orbit.assistant.core.net.NetProxy
import com.orbit.assistant.core.net.ProxyAddress
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * \u8bbe\u7f6e › \u7f51\u7edc\u4ee3\u7406,\u5f62\u5982 `http://[\u7528\u6237:\u5bc6\u7801@]\u4e3b\u673a:\u7aef\u53e3`;\u7a7a\u4e32\u8868\u793a\u4e0d\u7528,\u76f4\u8fde\u3002
 * \u5730\u5740\u91cc\u53ef\u80fd\u5e26\u8d26\u53f7\u5bc6\u7801,\u6240\u4ee5\u548c\u670d\u52a1\u5546\u7684 Key \u4e00\u6837\u7ecf [KeyCipher] \u52a0\u5bc6\u540e\u5355\u72ec\u5b58\u4e00\u4e2a\u6587\u4ef6,\u4e0d\u8fdb\u660e\u6587\u7684\u504f\u597d\u8bbe\u7f6e,\u4e5f\u4e0d\u5199\u8fdb\u65e5\u5fd7\u3002
 *
 * \u8c01\u7528\u5b83:Orbit \u81ea\u5df1\u7684\u8fde\u63a5(\u8c03\u6a21\u578b\u3001\u5217\u6a21\u578b\u3001\u8d26\u53f7\u767b\u5f55\u6362\u4ee4\u724c\u3001\u4e0b\u66f4\u65b0\u3001\u5185\u7f6e\u6d4f\u89c8\u5668)\u7ecf [NetProxy],\u672c\u673a\u548c\u5c40\u57df\u7f51\u5730\u5740\u76f4\u8fde;
 * \u6587\u4ef6\u4e0e\u8ba1\u7b97\u73af\u5883\u91cc\u7684\u547d\u4ee4\u5728\u5141\u8bb8\u8054\u7f51\u65f6\u7ecf\u73af\u5883\u53d8\u91cf\u62ff\u5230\u5b83(\u89c1 `AndroidSandbox`)\u3002
 *
 * \u65e9\u5148\u5b83\u53ea\u7ed9\u5bb9\u5668\u7528,\u5b58\u5728 `container-proxy.bin`(\u53e6\u4e00\u628a\u5bc6\u94a5):\u7b2c\u4e00\u6b21\u8bfb\u65f6\u7528 [legacyCipher] \u89e3\u51fa\u6765\u3001\u6309\u65b0\u7684\u5b58\u597d,\u518d\u5220\u6389\u65e7\u6587\u4ef6\u3002
 */
class NetProxyStore(
    private val dir: File,
    private val cipher: KeyCipher,
    private val legacyCipher: KeyCipher? = null,
    /** \u5b58\u4e86\u65b0\u503c\u4e4b\u540e\u8c03(\u8ba9\u5df2\u5efa\u597d\u7684\u8fde\u63a5\u6309\u65b0\u8bbe\u7f6e\u91cd\u8fde)\u3002 */
    private val onChange: () -> Unit = {},
) {
    private val file = File(dir, FILE)
    private val legacy = File(dir, LEGACY_FILE)
    @Volatile private var cached: String? = null

    /** \u5b58\u7740\u7684\u4ee3\u7406;\u6ca1\u6709\u3001\u6216\u89e3\u4e0d\u5f00(\u6362\u8fc7\u673a\u3001\u5bc6\u94a5\u6ca1\u4e86)\u65f6\u4e3a\u7a7a\u4e32\u3002 */
    @Synchronized fun get(): String {
        cached?.let { return it }
        migrate()
        val stored = runCatching { if (file.isFile) String(cipher.decrypt(file.readBytes()), Charsets.UTF_8) else "" }.getOrDefault("")
        return stored.also { cached = it }
    }

    /** \u5b58\u4e0b [proxy](\u53bb\u6389\u4e24\u5934\u7a7a\u767d);\u7a7a\u7684\u5c31\u5220\u6389\u6587\u4ef6\u3002\u8c03\u7528\u65b9\u5148\u7528 [valid] \u6838\u5bf9\u8fc7\u3002 */
    fun set(proxy: String) {
        synchronized(this) {
            val v = proxy.trim()
            require(valid(v)) { "not a proxy address" }
            if (v.isEmpty()) file.delete() else write(v)
            legacy.delete()
            cached = v
        }
        onChange()
    }

    /** \u65e7\u7248\u53ea\u7ed9\u5bb9\u5668\u7528\u65f6\u5b58\u7684\u90a3\u4e00\u4efd:\u89e3\u5f97\u5f00\u5c31\u6309\u65b0\u7684\u5b58\u597d;\u65b0\u7684\u5df2\u7ecf\u6709\u4e86\u3001\u6216\u89e3\u4e0d\u5f00\u5c31\u4e0d\u52a8\u5b83,\u4e4b\u540e\u5b58\u65b0\u503c\u65f6\u4e00\u5e76\u5220\u6389\u3002 */
    private fun migrate() {
        val old = legacyCipher ?: return
        if (file.isFile || !legacy.isFile) return
        val v = runCatching { String(old.decrypt(legacy.readBytes()), Charsets.UTF_8) }.getOrNull() ?: return
        runCatching {
            if (v.isNotBlank()) write(v.trim())
            legacy.delete()
        }
    }

    private fun write(v: String) {
        dir.mkdirs()
        val tmp = File(dir, "$FILE.tmp")
        tmp.writeBytes(cipher.encrypt(v.toByteArray(Charsets.UTF_8)))
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    companion object {
        private const val FILE = "net-proxy.bin"
        private const val LEGACY_FILE = "container-proxy.bin"
        private const val KEY_ALIAS = "orbit-net-proxy"
        private const val LEGACY_KEY_ALIAS = "orbit-container-proxy"

        /** \u7a7a\u4e32(\u4e0d\u7528),\u6216\u5e26\u534f\u8bae\u3001\u4e3b\u673a\u3001\u7aef\u53e3\u7684\u4ee3\u7406\u5730\u5740(http\u3001https\u3001socks5\u3001socks5h),\u540e\u9762\u4e0d\u5e26\u8def\u5f84\u3002 */
        fun valid(proxy: String): Boolean = ProxyAddress.valid(proxy)

        /** \u7ed9\u4eba\u770b\u7684\u5199\u6cd5:\u4e0d\u5e26\u8d26\u53f7\u5bc6\u7801(\u90a3\u4e00\u884c\u5728\u8bbe\u7f6e\u9875\u4e0a\u968f\u65f6\u770b\u5f97\u5230)\u3002 */
        fun display(proxy: String): String = ProxyAddress.parse(proxy)?.display.orEmpty()

        @Volatile private var instance: NetProxyStore? = null

        /** \u4ea7\u54c1\u91cc\u7684\u90a3\u4e00\u4efd;\u7b2c\u4e00\u6b21\u53d6\u65f6\u628a [NetProxy.shared] \u63a5\u4e0a\u5b83\u3002 */
        fun get(context: Context): NetProxyStore = instance ?: synchronized(this) {
            instance ?: NetProxyStore(
                File(context.applicationContext.filesDir, "settings"), KeystoreKeyCipher(KEY_ALIAS), KeystoreKeyCipher(LEGACY_KEY_ALIAS),
                onChange = { NetProxy.shared.changed(); WebProxy.apply(context.applicationContext) },
            ).also { store ->
                instance = store
                NetProxy.sharedSource = store::get
            }
        }
    }
}
