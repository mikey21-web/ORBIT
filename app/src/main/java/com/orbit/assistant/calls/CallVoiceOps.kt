package com.orbit.assistant.calls

import com.orbit.assistant.R
import com.orbit.assistant.voice.cascade.CallUse
import com.orbit.assistant.voice.model.CallEngine
import com.orbit.assistant.voice.model.RealtimeSelectionController
import com.orbit.assistant.voice.model.VoiceErrorCategory
import com.orbit.assistant.voice.model.VoiceModelError
import com.orbit.assistant.voice.model.VoiceModelRef
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.orbit.assistant.calls.CallRuntime.Companion.STANDARD_PROFILE_ID

// \u7535\u8bdd\u8fd0\u884c\u65f6:\u8bed\u97f3\u6863\u6848\u3001\u901a\u8bdd\u8bed\u97f3\u9009\u62e9\u4e0e\u8bd5\u97f3
fun CallRuntime.activeVoiceProfile(): CallVoiceProfile {
    val config = settings.state.value
    if (standardCalls) {
        val ready = cascade.blocker(CallUse.Phone) == null
        return CallVoiceProfile(id = STANDARD_PROFILE_ID, name = STANDARD_PROFILE_ID, credentialsConfigured = ready, connectionTested = ready)
    }
    if (realtimeController.migrated) {
        val ref = realtimeController.callCurrent()
        if (ref != null) {
            return runCatching { realtimeController.callProfile() }.getOrElse {
                CallVoiceProfile(id = ref.modelId, name = ref.modelId, credentialsConfigured = false, connectionTested = false)
            }
        }
        return CallVoiceProfile(id = config.activeVoiceProfileId, name = app.getString(R.string.calls_voice_default_name), credentialsConfigured = false, connectionTested = false)
    }
    return voiceProfiles.get(config.activeVoiceProfileId) ?: CallVoiceProfile(
        id = config.activeVoiceProfileId,
        name = app.getString(R.string.calls_voice_default_name),
        speaker = config.speaker,
        credentialsConfigured = config.credentialsConfigured,
        connectionTested = config.credentialsConfigured,
    )
}

internal suspend fun CallRuntime.loadVoiceProfiles() {
    if (realtimeController.migrated) {
        syncRealtimeState()
        return
    }
    val migrated = withContext(Dispatchers.IO) {
        try {
            voiceProfiles.migrateLegacy(settings.state.value, settings::readLegacyCredentials)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }
    if (!migrated) return
    val config = settings.state.value
    val profile = voiceProfiles.get(config.activeVoiceProfileId)
    val next = config.copy(
        credentialsConfigured = profile?.credentialsConfigured == true,
        audioVerified = profile != null && voiceProfiles.isAudioVerified(profile.id, config.audioMode),
    )
    if (next != config) runCatching { settings.save(next) }
}

/** Mirrors the catalog verification state into [CallSettings] so every gate reads one source. */
internal fun CallRuntime.syncRealtimeState(mode: CallAudioMode = settings.state.value.audioMode) {
    val ref = callVoiceRef()
    runCatching {
        synchronized(settings) {
            settings.mirrorRealtimeState(
                credentialsConfigured = if (standardCalls) cascade.blocker(CallUse.Phone) == null
                else ref?.let { realtimeController.credentialsConfigured(it) } ?: false,
                audioVerified = ref?.let { realtimeController.isAudioVerified(it, mode) } ?: false,
            )
        }
    }
}

/** Legacy connection path uses the plain provider; after migration the catalog creates it. */
internal fun CallRuntime.realtimeProvider(): CallRealtimeProvider =
    if (realtimeController.migrated) realtimeController.callProvider() else ProfileRealtimeProvider()

suspend fun CallRuntime.selectVoiceProfile(id: String): CallActionResult = onMain {
    if (work != null || lockedDial != null) return@onMain fail("\u8bf7\u5148\u7ed3\u675f\u5f53\u524d\u901a\u8bdd\u6216\u9501\u5c4f\u62e8\u51fa\u5b89\u6392")
    if (realtimeController.migrated) {
        val profile = voiceProfiles.get(id) ?: return@onMain fail("\u5b9e\u65f6\u8bed\u97f3\u914d\u7f6e\u4e0d\u5b58\u5728")
        val ref = RealtimeSelectionController.legacyProfileRef(id, profile.model)
        realtimeController.select(ref)
        val config = settings.state.value
        settings.save(config.copy(
            credentialsConfigured = realtimeController.credentialsConfigured(ref),
            audioVerified = realtimeController.isAudioVerified(ref, config.audioMode),
            autoAnswer = false,
        ))
        publish()
        return@onMain ok("\u5df2\u9009\u62e9${profile.name}\uff0c\u81ea\u52a8\u63a5\u542c\u9700\u8981\u91cd\u65b0\u5f00\u542f")
    }
    val profile = voiceProfiles.get(id) ?: return@onMain fail("\u5b9e\u65f6\u8bed\u97f3\u914d\u7f6e\u4e0d\u5b58\u5728")
    settings.save(settings.state.value.copy(
        activeVoiceProfileId = profile.id,
        speaker = profile.speaker,
        credentialsConfigured = profile.credentialsConfigured,
        audioVerified = voiceProfiles.isAudioVerified(profile.id, settings.state.value.audioMode),
        autoAnswer = false,
    ))
    publish()
    ok("\u5df2\u9009\u62e9${profile.name}\uff0c\u81ea\u52a8\u63a5\u542c\u9700\u8981\u91cd\u65b0\u5f00\u542f")
}

/**
 * \u8fc1\u79fb\u540e\u9009\u7535\u8bdd\u7528\u7684\u5b9e\u65f6\u8bed\u97f3:[ref] \u4e3a null \u8ddf\u968f\u300c\u8bed\u97f3\u901a\u8bdd\u300d,\u5426\u5219\u7535\u8bdd\u5355\u72ec\u7528 [ref](\u53ef\u5e26\u7535\u8bdd\u4e13\u7528\u97f3\u8272 [speaker])\u3002
 * \u5b9e\u9645\u7528\u7684\u6a21\u578b\u53d8\u4e86\u5c31\u5173\u6389\u81ea\u52a8\u63a5\u542c,\u8981\u7528\u6237\u5728\u65b0\u6a21\u578b\u4e0a\u91cd\u65b0\u786e\u8ba4;\u51ed\u636e\u4e0e\u9a8c\u8bc1\u955c\u50cf\u7531\u76ee\u5f55\u540c\u6b65\u3002
 */
suspend fun CallRuntime.selectCallVoice(ref: VoiceModelRef?, speaker: String = ""): CallActionResult = onMain {
    if (work != null || lockedDial != null) return@onMain fail("\u8bf7\u5148\u7ed3\u675f\u5f53\u524d\u901a\u8bdd\u6216\u9501\u5c4f\u62e8\u51fa\u5b89\u6392")
    if (!realtimeController.migrated) return@onMain fail("\u5b9e\u65f6\u8bed\u97f3\u914d\u7f6e\u5c1a\u672a\u8fc1\u79fb")
    val before = realtimeController.callCurrent()
    try {
        realtimeController.selectForCalls(ref, speaker)
    } catch (_: VoiceModelError) {
        return@onMain fail("\u5b9e\u65f6\u8bed\u97f3\u6a21\u578b\u4e0d\u5b58\u5728")
    }
    val now = realtimeController.callCurrent()
    val config = settings.state.value
    settings.save(config.copy(
        credentialsConfigured = now?.let { realtimeController.credentialsConfigured(it) } ?: false,
        audioVerified = now?.let { realtimeController.isAudioVerified(it, config.audioMode) } ?: false,
        autoAnswer = config.autoAnswer && now == before,
    ))
    publish()
    ok(if (now == before) "\u7535\u8bdd\u8bed\u97f3\u5df2\u4fdd\u5b58" else "\u7535\u8bdd\u8bed\u97f3\u5df2\u66f4\u6362\uff0c\u81ea\u52a8\u63a5\u542c\u9700\u8981\u91cd\u65b0\u5f00\u542f")
}

/**
 * Phone calls' own engine and listen/speak models ([com.orbit.assistant.voice.model.VoiceCatalogStore.setPhoneVoice]);
 * a null [engine] with no models makes phone calls follow the voice settings again, realtime choice included.
 */
suspend fun CallRuntime.selectPhoneVoice(engine: CallEngine?, stt: VoiceModelRef?, tts: VoiceModelRef?, ttsVoice: String = ""): CallActionResult = onMain {
    if (work != null || lockedDial != null) return@onMain fail("\u8bf7\u5148\u7ed3\u675f\u5f53\u524d\u901a\u8bdd\u6216\u9501\u5c4f\u62e8\u51fa\u5b89\u6392")
    if (!realtimeController.migrated) return@onMain fail("\u5b9e\u65f6\u8bed\u97f3\u914d\u7f6e\u5c1a\u672a\u8fc1\u79fb")
    val before = standardCalls to callVoiceRef()
    realtimeController.catalog.setPhoneVoice(engine, stt, tts, ttsVoice)
    if (engine == null && stt == null && tts == null) realtimeController.selectForCalls(null)
    syncRealtimeState()
    val changed = (standardCalls to callVoiceRef()) != before
    if (changed) settings.save(settings.state.value.copy(autoAnswer = false))
    publish()
    ok(if (changed) "\u7535\u8bdd\u8bed\u97f3\u5df2\u66f4\u6362\uff0c\u81ea\u52a8\u63a5\u542c\u9700\u8981\u91cd\u65b0\u5f00\u542f" else "\u7535\u8bdd\u8bed\u97f3\u5df2\u4fdd\u5b58")
}

suspend fun CallRuntime.saveVoiceProfile(profile: CallVoiceProfile, credentials: VolcRealtimeCredentials? = null): CallActionResult = onMain {
    if (work != null || lockedDial != null) return@onMain fail("\u8bf7\u5148\u7ed3\u675f\u5f53\u524d\u901a\u8bdd\u6216\u9501\u5c4f\u62e8\u51fa\u5b89\u6392")
    if (realtimeController.migrated) {
        val ref = realtimeController.callCurrent() ?: return@onMain fail("\u8bf7\u5148\u9009\u62e9\u5b9e\u65f6\u8bed\u97f3\u6a21\u578b")
        val model = runCatching { realtimeController.model(ref) }.getOrNull()
            ?: return@onMain fail("\u5b9e\u65f6\u8bed\u97f3\u6a21\u578b\u4e0d\u5b58\u5728")
        val binding = model.realtime ?: return@onMain fail("\u5b9e\u65f6\u8bed\u97f3\u6a21\u578b\u4e0d\u652f\u6301\u901a\u8bdd")
        if (binding.speaker != profile.speaker) {
            realtimeController.catalog.upsertModel(model.copy(realtime = binding.copy(speaker = profile.speaker)))
        }
        publish()
        return@onMain ok("\u5b9e\u65f6\u8bed\u97f3\u914d\u7f6e\u5df2\u4fdd\u5b58")
    }
    val previous = voiceProfiles.get(profile.id)
    val saved = withContext(Dispatchers.IO) { voiceProfiles.save(profile, credentials) }
    if (settings.state.value.activeVoiceProfileId == saved.id) {
        val serviceChanged = credentials != null || previous != null &&
            (previous.protocol != saved.protocol || previous.endpoint != saved.endpoint || previous.model != saved.model)
        settings.save(settings.state.value.copy(
            speaker = saved.speaker,
            credentialsConfigured = saved.credentialsConfigured,
            audioVerified = voiceProfiles.isAudioVerified(saved.id, settings.state.value.audioMode),
            autoAnswer = if (serviceChanged) false else settings.state.value.autoAnswer,
        ))
    }
    publish()
    ok("\u5b9e\u65f6\u8bed\u97f3\u914d\u7f6e\u5df2\u4fdd\u5b58")
}

suspend fun CallRuntime.deleteVoiceProfile(id: String): CallActionResult = onMain {
    if (work != null || lockedDial != null) return@onMain fail("\u8bf7\u5148\u7ed3\u675f\u5f53\u524d\u901a\u8bdd\u6216\u9501\u5c4f\u62e8\u51fa\u5b89\u6392")
    if (realtimeController.migrated) return@onMain fail("\u8bf7\u5728\u8bed\u97f3\u6a21\u578b\u76ee\u5f55\u4e2d\u5220\u9664\u5b9e\u65f6\u6a21\u578b")
    withContext(Dispatchers.IO) { voiceProfiles.delete(id, settings.state.value.activeVoiceProfileId) }
    publish()
    ok("\u5b9e\u65f6\u8bed\u97f3\u914d\u7f6e\u5df2\u5220\u9664")
}

suspend fun CallRuntime.testVoiceProfile(id: String): CallActionResult = onMain {
    if (work != null || lockedDial != null) return@onMain fail("\u8bf7\u5148\u7ed3\u675f\u5f53\u524d\u901a\u8bdd\u6216\u9501\u5c4f\u62e8\u51fa\u5b89\u6392")
    if (realtimeController.migrated) {
        val legacy = voiceProfiles.get(id) ?: return@onMain fail("\u5b9e\u65f6\u8bed\u97f3\u914d\u7f6e\u4e0d\u5b58\u5728")
        val ref = RealtimeSelectionController.legacyProfileRef(id, legacy.model)
        val provider = try {
            realtimeController.provider(ref)
        } catch (e: VoiceModelError) {
            return@onMain fail("\u5b9e\u65f6\u8bed\u97f3\u914d\u7f6e\u4e0d\u53ef\u7528\uff0c\u8bf7\u68c0\u67e5\u51ed\u636e")
        }
        realtimeController.markConnectionTested(ref, false)
        publish()
        val result = try {
            val session = provider.connect(CallVoiceProfile(), VolcRealtimeCredentials(), "\u8fde\u63a5\u6d4b\u8bd5\u3002\u4e0d\u8981\u751f\u6210\u8bed\u97f3\u3002")
            session.close()
            realtimeController.markConnectionTested(ref, true)
            if (realtimeController.callCurrent() == ref) publish()
            ok("\u5b9e\u65f6\u8bed\u97f3\u670d\u52a1\u8fde\u63a5\u6210\u529f\uff1b\u624b\u673a\u53cc\u5411\u97f3\u9891\u4ecd\u9700\u901a\u8fc7\u6d4b\u8bd5\u7535\u8bdd\u9a8c\u8bc1")
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            val reason = when ((error as? VoiceModelError)?.category) {
                VoiceErrorCategory.AUTH_FAILED -> "\u51ed\u636e\u6216\u670d\u52a1\u6743\u9650\u65e0\u6548"
                VoiceErrorCategory.RATE_LIMITED -> "\u5b9e\u65f6\u8bed\u97f3\u670d\u52a1\u8bf7\u6c42\u8fc7\u4e8e\u9891\u7e41"
                VoiceErrorCategory.TIMEOUT -> "\u5b9e\u65f6\u8bed\u97f3\u670d\u52a1\u8fde\u63a5\u8d85\u65f6"
                else -> "\u65e0\u6cd5\u8fde\u63a5\u5b9e\u65f6\u8bed\u97f3\u670d\u52a1"
            }
            fail(reason)
        }
        return@onMain result
    }
    val profile = voiceProfiles.get(id) ?: return@onMain fail("\u5b9e\u65f6\u8bed\u97f3\u914d\u7f6e\u4e0d\u5b58\u5728")
    val credentials = voiceProfiles.credentials(id) ?: return@onMain fail("\u8bf7\u5148\u914d\u7f6e\u5b9e\u65f6\u8bed\u97f3\u51ed\u636e")
    voiceProfiles.markConnectionTested(id, false)
    publish()
    try {
        val session = realtimeProvider().connect(profile, credentials, "\u8fde\u63a5\u6d4b\u8bd5\u3002\u4e0d\u8981\u751f\u6210\u8bed\u97f3\u3002")
        session.close()
        voiceProfiles.markConnectionTested(id, true)
        if (settings.state.value.activeVoiceProfileId == id) publish()
        ok("\u5b9e\u65f6\u8bed\u97f3\u670d\u52a1\u8fde\u63a5\u6210\u529f\uff1b\u624b\u673a\u53cc\u5411\u97f3\u9891\u4ecd\u9700\u901a\u8fc7\u6d4b\u8bd5\u7535\u8bdd\u9a8c\u8bc1")
    } catch (error: Exception) {
        if (error is CancellationException) throw error
        val reason = when ((error as? VolcRealtimeException)?.kind) {
            VolcRealtimeException.Kind.AUTH -> "\u51ed\u636e\u6216\u670d\u52a1\u6743\u9650\u65e0\u6548"
            VolcRealtimeException.Kind.RATE_LIMITED -> "\u5b9e\u65f6\u8bed\u97f3\u670d\u52a1\u8bf7\u6c42\u8fc7\u4e8e\u9891\u7e41"
            VolcRealtimeException.Kind.TIMEOUT -> "\u5b9e\u65f6\u8bed\u97f3\u670d\u52a1\u8fde\u63a5\u8d85\u65f6"
            else -> "\u65e0\u6cd5\u8fde\u63a5\u5b9e\u65f6\u8bed\u97f3\u670d\u52a1"
        }
        fail(reason)
    }
}

suspend fun CallRuntime.setAudioVerified(verified: Boolean): CallActionResult = onMain {
    if (work != null || lockedDial != null) return@onMain fail("\u8bf7\u5148\u7ed3\u675f\u5f53\u524d\u901a\u8bdd\u6216\u9501\u5c4f\u62e8\u51fa\u5b89\u6392")
    val config = settings.state.value
    if (realtimeController.migrated) {
        val ref = callVoiceRef() ?: return@onMain fail(if (standardCalls) "\u8bf7\u5148\u9009\u62e9\u901a\u8bdd\u7684\u542c\u5199\u6a21\u578b" else "\u8bf7\u5148\u9009\u62e9\u5b9e\u65f6\u8bed\u97f3\u6a21\u578b")
        realtimeController.markAudioVerified(ref, config.audioMode, verified)
        settings.save(config.copy(audioVerified = verified, autoAnswer = verified && config.autoAnswer))
        publish()
        return@onMain ok(if (verified) "\u5df2\u8bb0\u5f55\u672c\u673a\u53cc\u5411\u97f3\u9891\u9a8c\u8bc1" else "\u5df2\u53d6\u6d88\u53cc\u5411\u97f3\u9891\u9a8c\u8bc1\uff0c\u81ea\u52a8\u63a5\u542c\u5df2\u5173\u95ed")
    }
    val id = config.activeVoiceProfileId
    withContext(Dispatchers.IO) { voiceProfiles.markAudioVerified(id, config.audioMode, verified) }
    settings.save(config.copy(audioVerified = verified, autoAnswer = verified && config.autoAnswer))
    publish()
    ok(if (verified) "\u5df2\u8bb0\u5f55\u672c\u673a\u53cc\u5411\u97f3\u9891\u9a8c\u8bc1" else "\u5df2\u53d6\u6d88\u53cc\u5411\u97f3\u9891\u9a8c\u8bc1\uff0c\u81ea\u52a8\u63a5\u542c\u5df2\u5173\u95ed")
}
