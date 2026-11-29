package com.orbit.assistant.cap.phone.shell.adb

import android.content.Context
import android.net.ssl.SSLSockets
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import com.orbit.assistant.core.device.adb.AdbIdentity
import com.orbit.assistant.core.device.adb.AdbIdentitySource
import com.orbit.assistant.core.device.adb.AdbKeyStore
import com.orbit.assistant.core.device.adb.AdbTls
import com.orbit.assistant.core.device.adb.KeyingMaterialExporter
import com.orbit.assistant.core.device.adb.WrappedKeyFile
import java.io.File
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.net.ssl.SSLException

/** Android \u4e0a\u7684 adb \u8eab\u4efd\u4e0e TLS:\u94a5\u5319\u7528 Keystore \u91cc\u7684 AES \u5bc6\u94a5\u5305\u88c5\u540e\u653e\u5728 App \u79c1\u6709\u76ee\u5f55;\u5bfc\u51fa\u5bc6\u94a5\u8d70\u5e73\u53f0 TLS\u3002 */
object AndroidAdb {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val WRAP_ALIAS = "orbit_adb_key_wrap"
    private const val TAG = "OrbitAdbKey"

    // \u8bbe\u5907\u7aef\u5bfc\u51fa\u65f6\u4e0d\u5e26 context;TLS 1.3 \u91cc\u7a7a context \u4e0e\u4e0d\u5e26 context \u7684\u7ed3\u679c\u76f8\u540c(RFC 8446 §7.5)
    // \u5e73\u53f0\u5bfc\u51fa\u63a5\u53e3\u8981 Android 12;\u5185\u7f6e shell \u672c\u8eab\u4e5f\u53ea\u5728 12 \u8d77\u542f\u7528
    val exporter = KeyingMaterialExporter { socket, label, length ->
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) throw SSLException("keying material export needs Android 12")
        SSLSockets.exportKeyingMaterial(socket, label, ByteArray(0), length) ?: throw SSLException("keying material export failed")
    }

    @Volatile private var source: AdbIdentitySource? = null

    /** \u672c\u8fdb\u7a0b\u552f\u4e00\u7684\u4e00\u4efd\u8eab\u4efd\u6765\u6e90:\u914d\u5bf9\u548c\u8fde\u63a5\u90fd\u4ece\u8fd9\u91cc\u62ff,\u62ff\u5230\u7684\u662f\u540c\u4e00\u628a\u94a5\u5319\u3002 */
    fun identities(context: Context): AdbIdentitySource = source ?: synchronized(this) {
        source ?: AdbIdentitySource(keyStore(context), { "orbit@${Build.MODEL}" }) { msg, e -> Log.w(TAG, msg, e) }.also { source = it }
    }

    /** \u8fde\u63a5\u7528\u7684\u8eab\u4efd;\u5b58\u7740\u7684\u94a5\u5319\u8bfb\u4e0d\u51fa\u65f6\u629b [com.orbit.assistant.core.device.adb.AdbKeyUnreadableException]\u3002 */
    fun identity(context: Context): AdbIdentity = identities(context).forConnect()

    /** \u914d\u5bf9\u7528\u7684\u8eab\u4efd:\u5b58\u7740\u7684\u94a5\u5319\u8bfb\u4e0d\u51fa\u65f6\u6362\u4e00\u628a\u65b0\u7684(\u89c1 [AdbIdentitySource.forPairing])\u3002 */
    fun pairingIdentity(context: Context): AdbIdentity = identities(context).forPairing()

    fun tls(identity: AdbIdentity) = AdbTls(identity, exporter)

    /** \u5220\u9664\u94a5\u5319\u548c\u672c\u8fdb\u7a0b\u91cc\u7684\u7f13\u5b58(\u300c\u89e3\u9664\u914d\u5bf9\u300d\u7528);\u8bbe\u5907\u90a3\u8fb9\u7684\u6388\u6743\u8bb0\u5f55\u8981\u7531\u7528\u6237\u5728\u7cfb\u7edf\u8bbe\u7f6e\u91cc\u64a4\u9500\u3002 */
    fun forget(context: Context) = identities(context).forget()

    /** \u94a5\u5319\u6587\u4ef6 + \u5305\u88c5\u5b83\u7684 Keystore \u5bc6\u94a5:\u6e05\u6389\u65f6\u4e24\u6837\u4e00\u8d77\u5220\u3002 */
    private fun keyStore(context: Context): AdbKeyStore {
        val file = WrappedKeyFile(File(context.applicationContext.noBackupFilesDir, "adb/adbkey.bin")) { wrappingKey() }
        return object : AdbKeyStore by file {
            override fun clear() {
                file.clear()
                runCatching { KeyStore.getInstance(KEYSTORE).apply { load(null) }.deleteEntry(WRAP_ALIAS) }
            }
        }
    }

    private fun wrappingKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(WRAP_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(WRAP_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }
}
