package com.orbit.assistant.settings.ui.models

import com.orbit.assistant.R
import com.orbit.assistant.core.model.ListedModel
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.ModelGroup
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.model.OpenAiServiceTier
import com.orbit.assistant.core.net.ProxyFailure
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.settings.ModelContextSettings
import com.orbit.assistant.settings.ModelOption
import com.orbit.assistant.settings.ModelOptions
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.settings.ProviderConfig
import com.orbit.assistant.settings.RoleChoice
import com.orbit.assistant.settings.choose
import com.orbit.assistant.settings.configFor
import com.orbit.assistant.settings.deleteGroup
import com.orbit.assistant.settings.ensureConfig
import com.orbit.assistant.settings.ensureConfigId
import com.orbit.assistant.settings.isMainModel
import com.orbit.assistant.settings.markTyped
import com.orbit.assistant.settings.markVerified
import com.orbit.assistant.settings.moveFallback
import com.orbit.assistant.settings.saveGroup
import com.orbit.assistant.settings.setDailyTokenBudget
import com.orbit.assistant.settings.setFallback
import com.orbit.assistant.settings.setModelContext
import com.orbit.assistant.settings.setModelServiceTier
import com.orbit.assistant.settings.setModelVision
import com.orbit.assistant.settings.setReasoningEffort
import com.orbit.assistant.voice.SpeechChoice
import com.orbit.assistant.voice.TranscribeMethod
import com.orbit.assistant.voice.model.VoiceAccount
import com.orbit.assistant.voice.model.VoiceCapability
import com.orbit.assistant.voice.model.VoiceModelRef
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.orbit.assistant.settings.ui.models.ModelSetupViewModel.ProbeOutcome

// \u6a21\u578b\u8bbe\u7f6e:\u9009\u7528\u9014\u3001\u5907\u7528\u3001\u6a21\u578b\u7ec4\u3001\u8bed\u97f3\u6a21\u578b\u4e0e\u5404\u6a21\u578b\u8bbe\u7f6e
/** \u628a\u8fd9\u5bb6\u9ed8\u8ba4\u7684\u90a3\u4e2a\u6a21\u578b(\u89c1 [ModelOptions.defaultMain])\u8bbe\u4e3a\u4e3b\u6a21\u578b:\u548c [pick] \u4e00\u6837\u5148\u8bd5\u8c03\u7528,\u8fdb\u5ea6\u5728 [ModelSetupUi.manualPick]\u3002 */
fun ModelSetupViewModel.useAsMain(providerId: String) {
    val p = store.provider(providerId) ?: return
    val options = ModelOptions.ofProvider(p, store.list())
    val m = ModelOptions.defaultMain(options) ?: options.firstOrNull()?.id ?: return
    pick(ModelRole.Main, providerId, m)
}

fun ModelSetupViewModel.setReasoningEffort(role: ModelRole, effort: String?) {
    store.setReasoningEffort(role, effort)
    sync()
}

fun ModelSetupViewModel.setModelContext(configId: String, settings: ModelContextSettings): Boolean {
    val saved = store.setModelContext(configId, settings)
    sync()
    return saved
}

fun ModelSetupViewModel.setDailyTokenBudget(providerId: String, limit: Long?): Boolean {
    val saved = store.setDailyTokenBudget(providerId, limit)
    sync()
    return saved
}

fun ModelSetupViewModel.setModelVision(providerId: String, model: String, sees: Boolean) {
    store.setModelVision(providerId, model, sees)
    sync()
}

fun ModelSetupViewModel.setModelServiceTier(providerId: String, model: String, tier: OpenAiServiceTier?): Boolean {
    val saved = store.setModelServiceTier(providerId, model, tier)
    sync()
    return saved
}

/**
 * \u670d\u52a1\u5546\u8be6\u60c5\u300c\u7528\u4f5c\u300d\u91cc\u660e\u786e\u6539\u9009\u7528\u9014\u3002
 * \u4e3b\u6a21\u578b\u548c [pick] \u4e00\u6837\u5148\u8bd5\u8c03\u7528;\u770b\u56fe\u3001\u8f7b\u91cf\u662f\u624b\u586b\u7684(\u5217\u8868\u91cc\u6ca1\u6709)\u65f6\u4e5f\u5148\u8bd5\u8c03\u7528(\u89c1 [verifyTyped])\u3002\u6ca1\u901a\u8fc7\u4e0d\u6539;
 * \u8fdb\u5ea6\u548c\u539f\u56e0\u5728 [ModelSetupUi.manualPick]\u3002\u4fdd\u5b58\u6210\u529f\u540e\u8c03 [onDone]\u3002
 */
fun ModelSetupViewModel.useFromProvider(role: ModelRole, providerId: String, model: String, onDone: () -> Unit = {}) {
    saveModelSelection(
        providerId, model, clearNote = role == ModelRole.Main,
        // \u4e3b\u6a21\u578b\u7167\u6837\u5148\u8bd5\u8c03\u7528;\u770b\u56fe\u3001\u8f7b\u91cf\u53ea\u6709\u624b\u586b\u7684(\u5217\u8868\u91cc\u6ca1\u6709)\u624d\u8bd5,\u5217\u8868\u91cc\u7684\u4e0d\u8bd5
        verify = when {
            role == ModelRole.Main -> { p, name -> verifyMain(p, name) }
            else -> { p, name -> if (listed(p, name)) null else verifyTyped(p, name, role) }
        },
        onPicked = onDone,
    ) { provider, name ->
        val caps = ModelOptions.ofProvider(provider, store.list()).firstOrNull { it.id == name }?.capabilities
            ?: ModelOptions.baseOf(provider)
        if (store.use(role, provider.id, name, caps)) null else tr(R.string.model_context_save_failed)
    }
}

/**
 * \u4fdd\u5b58\u4ece\u5217\u8868\u91cc\u9009\u7684\u5bf9\u8bdd\u6a21\u578b\u3002\u4e3b\u6a21\u578b\u5148\u8bd5\u8c03\u7528\u8fd9\u4e00\u4e2a\u6a21\u578b(\u89c1 [verifyMain]),\u901a\u8fc7\u624d\u6362,
 * \u6ca1\u901a\u8fc7\u539f\u6765\u7684\u4e3b\u6a21\u578b\u4e0d\u52a8;\u770b\u56fe\u3001\u8f7b\u91cf\u4e0d\u8bd5\u8c03\u7528\u3002\u624b\u586b\u7684\u8d70 [pickManual]\u3002
 */
fun ModelSetupViewModel.pick(role: ModelRole, providerId: String, model: String, onPicked: () -> Unit = {}) =
    pickRole(role, providerId, model, onPicked, if (role == ModelRole.Main) { p, name -> verifyMain(p, name) } else null)

/**
 * \u9009\u62e9\u9875\u91cc\u624b\u586b\u7684\u6a21\u578b\u540d:\u4e0d\u8bba\u54ea\u4e2a\u7528\u9014\u90fd\u5148\u8bd5\u8c03\u7528\u4e00\u6b21(\u89c1 [verifyTyped];\u4e3b\u6a21\u578b\u89c1 [verifyMain]),\u901a\u4e86\u624d\u7528,
 * \u5217\u8868\u91cc\u6ca1\u6709\u7684\u8bb0\u4e3a\u624b\u586b;\u6ca1\u901a\u8fc7\u8bf4\u539f\u56e0,\u539f\u6765\u7684\u9009\u62e9\u4e0d\u52a8\u3002
 */
fun ModelSetupViewModel.pickManual(role: ModelRole, providerId: String, model: String, onPicked: () -> Unit = {}) =
    pickRole(role, providerId, model, onPicked) { p, name ->
        if (role == ModelRole.Main) verifyMain(p, name) else verifyTyped(p, name, role)
    }

internal fun ModelSetupViewModel.pickRole(
    role: ModelRole, providerId: String, model: String, onPicked: () -> Unit,
    verify: (suspend (Provider, String) -> String?)?,
) {
    saveModelSelection(providerId, model, clearNote = role == ModelRole.Main, onPicked = onPicked, verify = verify) { provider, name ->
        if (use(role, provider, name, ModelOptions.ofProvider(provider, store.list()))) null
        else tr(R.string.model_context_save_failed)
    }
}

/** \u4fdd\u5b58\u4ece\u5217\u8868\u91cc\u9009\u7684\u5907\u63f4\u6a21\u578b,\u4e00\u822c\u4e0d\u8bd5\u8c03\u7528;\u4e3b\u6a21\u578b\u7684\u5907\u63f4\u4f8b\u5916\u89c1\u4e0b\u3002\u624b\u586b\u7684\u8d70 [pickFallbackManual]\u3002 */
fun ModelSetupViewModel.pickFallback(role: ModelRole, slot: Int, providerId: String, model: String, onPicked: () -> Unit = {}) =
    saveFallback(role, slot, providerId, model, onPicked, verify = if (role != ModelRole.Main) null else { p, name ->
        // \u4e3b\u6a21\u578b\u7684\u5907\u63f4:\u8df3\u8fc7\u6d4b\u8bd5\u5b58\u4e0b\u7684\u90a3\u5bb6\u3001\u6216\u5217\u8868\u91cc\u6ca1\u6709\u7684(\u624b\u586b\u7684),\u5148\u8bd5\u8c03\u7528\u4e00\u6b21
        if (!p.savedUntested && listed(p, name)) null else verifyTyped(p, name, ModelRole.Main)
    })

/**
 * [model] \u5728\u8fd9\u5bb6\u5217\u51fa\u7684\u6a21\u578b\u76ee\u5f55\u91cc,\u4e14 Orbit \u7528\u5f97\u4e0a([ListedModel.usable]:\u76ee\u5f55\u5199\u660e\u53ea\u6709\u522b\u7684\u63a5\u53e3\u7684\u4e0d\u7b97)\u3002
 * \u7528\u4e0d\u4e0a\u7684\u6309\u624b\u586b\u5904\u7406,\u5148\u8bd5\u8c03\u7528——\u76ee\u5f55\u91cc\u6709\u3001Orbit \u4e0d\u4f1a\u8bf4\u7684\u6a21\u578b\u4e0d\u80fd\u88ab\u9759\u9ed8\u8bbe\u6210\u770b\u56fe/\u8f7b\u91cf/\u5907\u63f4\u3002
 */
internal fun ModelSetupViewModel.listed(p: Provider, model: String): Boolean = p.models.orEmpty().any { it.id == model && it.usable }

/** \u5907\u63f4\u91cc\u624b\u586b\u7684\u6a21\u578b\u540d:\u5148\u8bd5\u8c03\u7528\u4e00\u6b21(\u89c1 [verifyTyped]),\u901a\u4e86\u624d\u8bbe\u4e0a;\u6ca1\u901a\u8fc7\u8fd9\u4e00\u4f4d\u4e0d\u52a8\u3002 */
fun ModelSetupViewModel.pickFallbackManual(role: ModelRole, slot: Int, providerId: String, model: String, onPicked: () -> Unit = {}) =
    saveFallback(role, slot, providerId, model, onPicked) { p, name -> verifyTyped(p, name, role) }

/** \u5907\u63f4\u94fe\u91cc\u632a\u4e00\u4f4d(\u4e0a\u79fb/\u4e0b\u79fb),\u89c1 [com.orbit.assistant.settings.moveFallback]\u3002 */
fun ModelSetupViewModel.moveFallback(role: ModelRole, from: Int, to: Int) {
    if (store.moveFallback(role, from, to)) sync()
}

internal fun ModelSetupViewModel.saveFallback(
    role: ModelRole, slot: Int, providerId: String, model: String, onPicked: () -> Unit,
    verify: (suspend (Provider, String) -> String?)?,
) {
    saveModelSelection(providerId, model, clearNote = true, onPicked = onPicked, verify = verify) { provider, name ->
        if (store.configFor(role)?.let { it.providerId == provider.id && it.model == name } == true) {
            return@saveModelSelection tr(if (role == ModelRole.Main) R.string.main_fallback_is_main else R.string.main_fallback_failed)
        }
        val caps = ModelOptions.ofProvider(provider, store.list()).firstOrNull { it.id == name }?.capabilities
            ?: ModelOptions.baseOf(provider)
        val targetCaps = if (role == ModelRole.Vision) caps.copy(vision = true) else caps.copy(toolCalls = true)
        val configId = store.ensureConfigId(provider.id, name, targetCaps)
        if (configId != null && store.setFallback(role, slot, configId)) null
        else tr(R.string.main_fallback_failed)
    }
}

/**
 * \u9009\u62e9\u9875\u3001\u300c\u7528\u4f5c\u300d\u9762\u677f\u4fdd\u5b58\u4e00\u4e2a\u6a21\u578b:\u6709 [verify] \u7684\u5148\u8fc7\u5b83(\u8bbe\u4e3b\u6a21\u578b\u7684\u8bd5\u8c03\u7528),
 * \u518d [save]\u3002\u8fdb\u5ea6\u548c\u539f\u56e0\u8bb0\u5728 [ModelSetupUi.manualPick]\u3002
 */
internal fun ModelSetupViewModel.saveModelSelection(
    providerId: String, model: String, clearNote: Boolean, onPicked: () -> Unit,
    verify: (suspend (Provider, String) -> String?)? = null,
    save: (Provider, String) -> String?,
) {
    val name = model.trim()
    if (name.isEmpty() || _state.value.manualPick[providerId] == ListState.Running) return
    _state.update { it.copy(manualPick = it.manualPick + (providerId to ListState.Running)) }
    scope.launch {
        val problem = try {
            val checked = store.provider(providerId)
            when {
                checked == null -> tr(R.string.model_context_save_failed)
                else -> verify?.invoke(checked, name)
            } ?: withContext(io) {
                val provider = store.provider(providerId) ?: return@withContext tr(R.string.model_context_save_failed)
                val failure = save(provider, name)
                if (failure == null && provider.models.orEmpty().none { it.id == name }) {
                    store.markTyped(providerId, name)
                }
                failure
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            tr(R.string.model_context_save_failed)
        }
        _state.update {
            snapshot(it.copy(
                manualPick = if (problem == null) it.manualPick - providerId
                    else it.manualPick + (providerId to ListState.Failed(problem)),
                probeNote = if (problem == null && clearNote) null else it.probeNote,
                pickToProbe = if (problem == null && clearNote) null else it.pickToProbe,
            ))
        }
        if (problem == null) onPicked()
    }
}

/** \u64a4\u6389\u6307\u5b9a\u89d2\u8272\u7684\u7b2c [slot] \u4f4d\u5907\u63f4\u3002 */
fun ModelSetupViewModel.clearFallback(role: ModelRole, slot: Int) {
    scope.launch {
        withContext(io) { store.setFallback(role, slot, null) }
        sync()
    }
}

/** \u64a4\u6389\u7b2c [slot] \u4f4d\u4e3b\u6a21\u578b\u5907\u63f4(\u9879\u76ee 3)\u3002 */
fun ModelSetupViewModel.clearFallback(slot: Int) = clearFallback(ModelRole.Main, slot)

/** \u770b\u56fe\u3001\u8f7b\u91cf\u7684\u56fa\u5b9a\u9009\u9879:\u300c\u7528\u4e3b\u6a21\u578b\u300d\u6216(\u53ea\u6709\u770b\u56fe)\u300c\u4e0d\u7528\u300d\u3002 */
fun ModelSetupViewModel.choose(role: ModelRole, choice: RoleChoice) {
    scope.launch {
        withContext(io) { store.choose(role, choice) }
        sync()
    }
}

/** \u628a\u67d0\u4e2a\u7528\u9014\u5207\u5230\u4e00\u4e2a\u6a21\u578b\u7ec4;\u7ec4\u4e0d\u53ef\u7528\u65f6\u4e0d\u505a\u3002 */
fun ModelSetupViewModel.chooseGroup(role: ModelRole, groupId: String) {
    scope.launch {
        withContext(io) { store.choose(role, RoleChoice.Group(groupId)) }
        sync()
    }
}

/** \u4fdd\u5b58\u7ec4(\u65b0\u5efa\u6216\u66ff\u6362\u540c id);\u6210\u5458\u914d\u7f6e\u4e0d\u5b58\u5728\u3001\u6216\u4e3b\u6a21\u578b\u7ec4\u4e0d\u6ee1\u8db3\u5168\u5458\u652f\u6301\u5de5\u5177\u65f6\u8fd4\u56de false\u3002 */
suspend fun ModelSetupViewModel.saveGroup(group: ModelGroup): Boolean = withContext(io) { store.saveGroup(group) }

suspend fun ModelSetupViewModel.deleteGroup(groupId: String) = withContext(io) { store.deleteGroup(groupId) }

/** \u7ec4\u7f16\u8f91\u65f6\u628a\u4e00\u4e2a\u300c\u670d\u52a1\u5546 + \u6a21\u578b\u300d\u52a0\u6210\u6210\u5458:\u590d\u7528\u5df2\u6709\u914d\u7f6e,\u6ca1\u6709\u5c31\u6309\u5f53\u524d\u80fd\u529b\u5efa\u4e00\u6761\u3002 */
suspend fun ModelSetupViewModel.ensureConfig(providerId: String, model: String): String? = withContext(io) {
    val p = store.provider(providerId) ?: return@withContext null
    val caps = ModelOptions.ofProvider(p, store.list()).firstOrNull { it.id == model }?.capabilities
        ?: ModelOptions.baseOf(p)
    store.ensureConfig(providerId, model, caps)
}

/** \u9009\u300c\u624b\u673a\u81ea\u5e26\u300d\u6216\u300c\u4e0d\u7528\u300d,\u5f53\u573a\u751f\u6548\u3002 */
fun ModelSetupViewModel.pickSpeech(choice: SpeechChoice) {
    if (choice is SpeechChoice.Provider) return
    if (stt?.migrated == true) {
        when (choice) {
            SpeechChoice.Auto, SpeechChoice.System, SpeechChoice.Off -> {
                if (choice != SpeechChoice.Off) speech?.retrySystem()
                stt.select(choice)
            }
            else -> return
        }
    } else {
        speech?.set(choice)
    }
    _speechProbe.value = emptyMap()
    sync()
}

/** \u8fc1\u79fb\u540e\u7684\u76ee\u5f55\u9009\u62e9\u53ea\u5199\u6a21\u578b\u5f15\u7528,\u4e0d\u8bd5\u8f6c\u3001\u4e0d\u63a2\u6d4b\u534f\u8bae\u3002 */
fun ModelSetupViewModel.pickSttModel(ref: VoiceModelRef, onPicked: () -> Unit = {}) {
    val controller = stt?.takeIf { it.migrated } ?: return
    controller.select(ref)
    _speechProbe.value = emptyMap()
    sync()
    onPicked()
}

/**
 * \u8fc1\u79fb\u540e\u6309\u76ee\u5f55\u5f15\u7528\u76f4\u63a5\u9009\u62e9;\u8fc1\u79fb\u524d\u4e0d\u518d\u62ff\u9759\u97f3\u8bd5\u8f6c\u63a2\u6d4b\u63a5\u53e3,\u76f4\u63a5\u6309\u670d\u52a1\u5546\u7c7b\u578b\u843d\u6210\u663e\u5f0f\u9009\u62e9(\u9ed8\u8ba4\u63a5\u53e3),
 * \u7136\u540e\u8c03 [onPicked]\u3002\u65e7\u9009\u62e9\u7ecf\u8fc1\u79fb\u540e\u4ecd\u5e26\u7740\u663e\u5f0f [TranscribeMethod],\u8fd0\u884c\u65f6\u4e0d\u91cd\u65b0\u63a2\u6d4b\u3002
 */
fun ModelSetupViewModel.pickSpeechModel(providerId: String, model: String, onPicked: () -> Unit = {}) {
    val m = model.trim()
    if (m.isEmpty() || _state.value.speechTesting != null) return
    val migrated = stt?.takeIf { it.migrated }
    if (migrated != null) {
        val snapshot = migrated.catalog.state.value
        val matches = snapshot.models.filter { candidate ->
            candidate.id == m && candidate.stt != null && snapshot.services.any { service ->
                service.id == candidate.serviceId && (
                    service.id == "provider:$providerId" ||
                        (service.account as? VoiceAccount.ExistingProvider)?.providerId == providerId
                    )
            }
        }.map { VoiceModelRef(it.serviceId, it.id, VoiceCapability.STT) }
        if (matches.size == 1) pickSttModel(matches.single(), onPicked)
        return
    }
    val settings = speech ?: return
    val p = store.provider(providerId) ?: return
    // \u8fc1\u79fb\u524d\u6ca1\u6709\u76ee\u5f55\u53ef\u4f9d,\u6309\u670d\u52a1\u5546\u7c7b\u578b\u843d\u6210\u663e\u5f0f\u9009\u62e9;\u9ed8\u8ba4\u63a5\u53e3,\u4e0d\u518d\u8bd5\u8f6c\u63a2\u6d4b
    val method = if (p.kind == ProviderConfig.Kind.Gemini) TranscribeMethod.GeminiInline else TranscribeMethod.AudioTranscriptions
    settings.set(SpeechChoice.Provider(p.id, m, method))
    sync()
    onPicked()
}

internal fun ModelSetupViewModel.proxyReason(e: ModelError.Proxy): String = tr(
    if (e.failure == ProxyFailure.AuthFailed) R.string.net_proxy_auth_failed else R.string.net_proxy_unreachable,
)

/** \u9009\u62e9\u9875\u6253\u5f00\u65f6,\u4e0a\u6b21\u8bd5\u8f6c\u7684\u7ed3\u679c\u4f5c\u5e9f\u3002 */
fun ModelSetupViewModel.clearSpeechProbe() { _speechProbe.value = emptyMap() }

/** \u9009\u62e9\u9875\u3001\u300c\u7528\u4f5c\u300d\u9762\u677f\u6253\u5f00\u65f6\u6e05\u6389\u4e0a\u6b21\u4fdd\u5b58\u7684\u7ed3\u679c;\u8fd8\u5728\u8bd5\u8c03\u7528\u7684\u7559\u7740(\u7ed3\u675f\u65f6\u81ea\u5df1\u66f4\u65b0)\u3002 */
fun ModelSetupViewModel.clearManualPick() = _state.update { it.copy(manualPick = it.manualPick.filterValues { v -> v == ListState.Running }) }

/** \u53ea\u6d4b\u8bd5\u7528\u6237\u5728\u670d\u52a1\u5546\u9875\u786e\u8ba4\u7684\u8fd9\u4e00\u4e2a\u6a21\u578b\u3002 */
fun ModelSetupViewModel.retestModel(providerId: String, model: String) {
    val provider = store.provider(providerId) ?: return
    val key = providerId to model
    if (model !in _state.value.usedChatModels(provider) || _state.value.retest[key] == ListState.Running) return
    _state.update { it.copy(retest = it.retest + (key to ListState.Running)) }
    scope.launch {
        val outcome = probeSaved(provider, model)
        val problem = when {
            outcome is ProbeOutcome.Failed -> outcome.message
            outcome is ProbeOutcome.NoToolCall && store.isMainModel(providerId, model) ->
                tr(R.string.model_probe_no_tools_pick, model)
            else -> null
        }
        if (problem == null) withContext(io) { store.markVerified(providerId, model) }
        _state.update {
            snapshot(it.copy(retest = if (problem == null) it.retest - key else it.retest + (key to ListState.Failed(problem))))
        }
    }
}

internal fun ModelSetupViewModel.use(role: ModelRole, p: Provider, model: String, options: List<ModelOption>): Boolean {
    val caps = options.firstOrNull { it.id == model }?.capabilities ?: ModelOptions.baseOf(p)
    return store.use(role, p.id, model, caps)
}
