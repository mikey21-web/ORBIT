package com.orbit.assistant.voice

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/** \u624b\u673a\u4e0a\u767b\u8bb0\u7684\u4e00\u4e2a\u8bed\u97f3\u5408\u6210\u5f15\u64ce\u3002 */
data class SystemTtsEngineInfo(
    val packageName: String,
    val label: String,
    val isDefault: Boolean = false,
)

/** \u5f15\u64ce\u63d0\u4f9b\u7684\u4e00\u4e2a\u97f3\u8272;[name] \u662f [android.speech.tts.Voice.getName],\u5b58\u8fdb\u8bbe\u7f6e\u7684\u5c31\u662f\u5b83\u3002 */
data class SystemTtsVoiceInfo(
    val name: String,
    val locale: Locale? = null,
    val displayName: String = name,
)

/**
 * \u5217\u51fa\u624b\u673a\u4e0a\u7684\u8bed\u97f3\u5408\u6210\u5f15\u64ce\u548c\u67d0\u4e2a\u5f15\u64ce\u7684\u97f3\u8272,\u53ea\u7528\u516c\u5f00\u63a5\u53e3:\u5f15\u64ce\u6309 [TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE]
 * \u67e5\u670d\u52a1(\u6e05\u5355\u7684 `<queries>` \u91cc\u767b\u8bb0\u4e86\u8fd9\u4e2a action),\u97f3\u8272\u7528 [TextToSpeech.getVoices]\u3002\u4e0d\u8ba4\u4efb\u4f55\u5177\u4f53\u5382\u5546\u7684\u5305\u540d\u3002
 */
object SystemTtsDiscovery {
    /** \u7b49\u5f15\u64ce\u521d\u59cb\u5316\u7684\u4e0a\u9650;\u51b7\u542f\u52a8\u7684\u5f15\u64ce\u8981\u5148\u62c9\u8d77\u8fdb\u7a0b\u3002 */
    const val VOICES_TIMEOUT_MS = 5_000L

    /** \u5df2\u88c5\u7684\u5f15\u64ce,\u9ed8\u8ba4\u5f15\u64ce\u5728\u524d,\u5176\u4f59\u6309\u540d\u5b57\u6392\u3002\u67e5\u4e0d\u5230\u65f6\u4e3a\u7a7a\u3002 */
    suspend fun engines(context: Context): List<SystemTtsEngineInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val intent = Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE)
        val services = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentServices(intent, 0)
            }
        } catch (e: RuntimeException) {
            emptyList()
        }
        val defaultPackage = try {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.TTS_DEFAULT_SYNTH)
        } catch (e: RuntimeException) {
            null
        }
        val engines = services.mapNotNull { info ->
            val pkg = info.serviceInfo?.packageName ?: return@mapNotNull null
            val label = runCatching { info.loadLabel(pm).toString() }.getOrNull()?.takeIf { it.isNotBlank() } ?: pkg
            SystemTtsEngineInfo(pkg, label, isDefault = pkg == defaultPackage)
        }.distinctBy { it.packageName }
        sortEngines(engines)
    }

    internal fun sortEngines(engines: List<SystemTtsEngineInfo>): List<SystemTtsEngineInfo> =
        engines.sortedWith(compareByDescending<SystemTtsEngineInfo> { it.isDefault }.thenBy { it.label.lowercase() })

    /**
     * [enginePackage] \u7684\u97f3\u8272(\u7a7a = \u9ed8\u8ba4\u5f15\u64ce);\u53ea\u5217\u5df2\u7ecf\u88c5\u597d\u6570\u636e\u7684,\u548c [preferred] \u540c\u8bed\u8a00\u7684\u5728\u524d\u3002
     * \u5f15\u64ce\u6ca1\u88c5\u3001\u521d\u59cb\u5316\u5931\u8d25\u6216\u8d85\u65f6\u90fd\u8fd4\u56de\u7a7a\u8868,\u67e5\u5b8c\u4e00\u5b9a shutdown\u3002
     */
    suspend fun voices(context: Context, enginePackage: String, preferred: Locale?): List<SystemTtsVoiceInfo> =
        withContext(Dispatchers.Main) {
            val ready = CompletableDeferred<Int>()
            val listener = TextToSpeech.OnInitListener { ready.complete(it) }
            val tts = try {
                if (enginePackage.isBlank()) TextToSpeech(context.applicationContext, listener)
                else TextToSpeech(context.applicationContext, listener, enginePackage)
            } catch (e: RuntimeException) {
                return@withContext emptyList()
            }
            try {
                val status = withTimeoutOrNull(VOICES_TIMEOUT_MS) { ready.await() }
                if (status != TextToSpeech.SUCCESS) return@withContext emptyList()
                val voices = try {
                    tts.voices.orEmpty().filterNot { it.notInstalled() }.map { v ->
                        val language = v.locale?.displayName?.takeIf { it.isNotBlank() }
                        SystemTtsVoiceInfo(v.name, v.locale, if (language != null) "$language · ${v.name}" else v.name)
                    }
                } catch (e: RuntimeException) {
                    emptyList()
                }
                sortVoices(voices, preferred)
            } finally {
                runCatching { tts.shutdown() }
            }
        }

    internal fun sortVoices(voices: List<SystemTtsVoiceInfo>, preferred: Locale?): List<SystemTtsVoiceInfo> =
        voices.sortedWith(
            compareByDescending<SystemTtsVoiceInfo> { preferred != null && it.locale?.language == preferred.language }
                .thenBy { it.displayName.lowercase() },
        )
}
