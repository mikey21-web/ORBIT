package com.orbit.assistant.media

import android.content.Context
import android.webkit.MimeTypeMap
import com.orbit.assistant.cap.sandbox.SandboxDirs
import com.orbit.assistant.cap.sandbox.WorkspaceKey
import com.orbit.assistant.core.cap.transcribe.TranscribeError
import com.orbit.assistant.core.cap.transcribe.TranscribePort
import com.orbit.assistant.core.cap.transcribe.Transcript
import com.orbit.assistant.core.model.ClientHeaders
import com.orbit.assistant.core.model.ModelSession
import com.orbit.assistant.core.workspace.SandboxPaths
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.providerKey
import com.orbit.assistant.voice.SpeechChoice
import com.orbit.assistant.voice.SpeechEngineSpec
import com.orbit.assistant.voice.Transcriber
import com.orbit.assistant.voice.model.ResolvedAccount
import com.orbit.assistant.voice.model.ResolvedVoiceModel
import com.orbit.assistant.voice.model.SttSelectionController
import com.orbit.assistant.voice.model.VoiceModelEnvironment
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * \u8f6c\u5199\u80fd\u529b\u7684\u624b\u673a\u5b9e\u73b0:\u4ece\u5de5\u4f5c\u533a\u7ecf\u6587\u4ef6\u95f8\u95e8\u8bfb\u97f3\u9891\u3002
 * \u8fc1\u79fb\u540e\u53ea\u4f7f\u7528\u76ee\u5f55\u91cc\u5f53\u524d\u6279\u91cf STT \u7684\u663e\u5f0f\u534f\u8bae;\u7cfb\u7edf\u8bc6\u522b\u548c\u6d41\u5f0f ASR \u4ecd\u4e0d\u63a5\u6587\u4ef6\u3002
 */
class AndroidTranscribePort(
    private val context: Context,
    private val conversationId: String,
    private val choice: SpeechChoice.Provider?,
    private val stt: SttSelectionController = VoiceModelEnvironment.get(context).stt,
    private val readFile: (suspend (String) -> ByteArray)? = null,
    private val resolveWorkspace: (String) -> WorkspaceKey = WorkspaceKey::Conversation,
) : TranscribePort {
    private val dirs by lazy { SandboxDirs(context) }
    private val workspace: File by lazy { dirs.workspace(resolveWorkspace(conversationId)) }

    override suspend fun transcribe(path: String, language: String?): Transcript {
        val migrated = stt.migrated
        val batch = if (migrated) stt.batchModel() else null
        if (migrated && batch == null) {
            throw TranscribeError.Unsupported("the selected STT model cannot transcribe files; choose a batch speech model")
        }
        val bytes = readFile?.invoke(path) ?: readAudio(path)
        if (migrated) return transcribeMigrated(requireNotNull(batch), bytes, path, language)
        return transcribeLegacy(requireNotNull(choice), bytes, path, language)
    }

    private suspend fun transcribeMigrated(
        model: ResolvedVoiceModel,
        bytes: ByteArray,
        path: String,
        language: String?,
    ): Transcript {
        val spec = stt.spec(model) as? SpeechEngineSpec.Provider
            ?: throw TranscribeError.Unsupported("the selected STT model cannot transcribe files")
        val headers = (model.account as? ResolvedAccount.ExistingProvider)?.headers
            ?: ClientHeaders.of("Orbit", spec.provider.sessionHeader, ModelSession.fresh())
        val transcriber = Transcriber(ProviderStore.modelHttp, headers)
        val text = transcriber.transcribe(
            spec.provider,
            model.account.credentials.apiKey.ifBlank { null },
            model.model.id,
            spec.method,
            bytes,
            language,
            mimeOf(path.substringAfterLast('.', "")),
            path.substringAfterLast('/'),
        )
        return Transcript(text, language)
    }

    private suspend fun transcribeLegacy(
        choice: SpeechChoice.Provider,
        bytes: ByteArray,
        path: String,
        language: String?,
    ): Transcript {
        val store = ProviderStore.get(context)
        val provider = store.provider(choice.providerId) ?: throw TranscribeError.Unsupported("the configured speech provider was removed")
        if (!Transcriber.supports(provider)) throw TranscribeError.Unsupported("this provider cannot transcribe files; choose a provider speech model in Settings › Speech to text")
        val transcriber = Transcriber(ProviderStore.modelHttp, ClientHeaders.of("Orbit", provider.sessionHeader, ModelSession.fresh()))
        val text = transcriber.transcribe(
            provider, store.providerKey(provider.id), choice.model, choice.method, bytes, language,
            mimeOf(path.substringAfterLast('.', "")), path.substringAfterLast('/'),
        )
        return Transcript(text, language)
    }

    private suspend fun readAudio(path: String): ByteArray {
        val rel = relative(path) ?: throw TranscribeError.Unsupported("the path must be under ${SandboxPaths.WORKSPACE}")
        return dirs.tree.shared {
            withContext(Dispatchers.IO) {
                dirs.gate.openRead(workspace, rel).use { g ->
                    if (g.size > MAX_AUDIO_BYTES) throw TranscribeError.TooLarge(g.size)
                    g.read(0, g.size.toInt())
                }
            }
        }
    }

    private fun relative(path: String): String? {
        val prefix = SandboxPaths.WORKSPACE + "/"
        val p = path.trim()
        if (!p.startsWith(prefix)) return null
        val rel = p.removePrefix(prefix)
        if (rel.isEmpty() || rel.split('/').any { it.isEmpty() || it == "." || it == ".." }) return null
        return rel
    }

    private fun mimeOf(ext: String): String {
        val e = ext.lowercase()
        return when (e) {
            "m4a", "mp4" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            "ogg" -> "audio/ogg"
            "opus" -> "audio/opus"
            "amr" -> "audio/amr"
            "aac" -> "audio/aac"
            "flac" -> "audio/flac"
            "webm" -> "audio/webm"
            "wav" -> "audio/wav"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(e)?.takeIf { it.startsWith("audio/") } ?: "audio/wav"
        }
    }

    private companion object {
        const val MAX_AUDIO_BYTES = 25L * 1024 * 1024
    }
}
