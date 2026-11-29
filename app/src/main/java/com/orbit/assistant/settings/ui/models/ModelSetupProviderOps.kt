package com.orbit.assistant.settings.ui.models

import com.orbit.assistant.core.model.ListFailure
import com.orbit.assistant.core.model.ListedModel
import com.orbit.assistant.core.model.ModelListResult
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.settings.ProviderConfig
import com.orbit.assistant.settings.accountSession
import com.orbit.assistant.settings.addProviderKey
import com.orbit.assistant.settings.chatGptSession
import com.orbit.assistant.settings.hasKey
import com.orbit.assistant.settings.listModels
import com.orbit.assistant.settings.rememberModels
import com.orbit.assistant.settings.removeProvider
import com.orbit.assistant.settings.removeProviderKey
import com.orbit.assistant.settings.setProviderNickname
import com.orbit.assistant.settings.signOutAccount
import com.orbit.assistant.settings.signOutChatGpt
import com.orbit.assistant.settings.updateProviderKey
import com.orbit.assistant.voice.model.VoiceModelRef
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.orbit.assistant.chat.ui.isActive

// \u6a21\u578b\u8bbe\u7f6e:\u5237\u65b0\u5217\u8868\u3001\u6362 Key\u3001\u6539\u5907\u6ce8\u4e0e\u79fb\u9664\u670d\u52a1\u5546
/** \u6539\u8fd9\u5bb6\u7684\u5907\u6ce8(\u89c1 [com.orbit.assistant.settings.Provider.nickname]);\u7a7a\u7684\u5c31\u662f\u53bb\u6389\u3002 */
fun ModelSetupViewModel.renameProvider(providerId: String, nickname: String?) {
    store.setProviderNickname(providerId, nickname)
    sync()
}

/** \u91cd\u65b0\u5217\u4e00\u6b21\u8fd9\u4e2a\u670d\u52a1\u5546\u7684\u6a21\u578b\u5e76\u8bb0\u4e0b;\u5931\u8d25\u65f6\u8bb0\u4e0b\u539f\u56e0\u3002 */
fun ModelSetupViewModel.refresh(providerId: String) {
    val p = store.provider(providerId) ?: return
    if (refreshJobs[providerId]?.isActive == true) return
    _state.update { it.copy(listing = it.listing + (providerId to ListState.Running)) }
    refreshJobs[providerId] = scope.launch {
        val r = listSafely { store.listModels(p) }
        val models: List<ListedModel>? = when (r) {
            is ModelListResult.Ok -> r.models
            is ModelListResult.Failed -> if (r.reason == ListFailure.NotSupported) emptyList() else null
        }
        if (models != null) withContext(io) { store.rememberModels(p.id, models) }
        val after = if (r is ModelListResult.Failed && models == null) ListState.Failed(listMessage(r)) else ListState.Idle
        _state.update { snapshot(it.copy(listing = it.listing + (providerId to after))) }
    }
}

/** \u9009\u62e9\u9875\u3001\u670d\u52a1\u5546\u9875\u6253\u5f00\u65f6:\u8fd8\u6ca1\u8bb0\u4f4f\u5217\u8868\u7684\u670d\u52a1\u5546\u5217\u4e00\u6b21\u3002 */
fun ModelSetupViewModel.ensureListed() {
    _state.value.providers.filter { it.models == null && _state.value.listing[it.id] == null && listable(it) }.forEach { refresh(it.id) }
}

/** \u9000\u51fa\u4e86\u767b\u5f55\u7684\u5217\u4e0d\u4e86\u6a21\u578b,\u7b49\u518d\u767b\u5f55\u3002 */
internal fun ModelSetupViewModel.listable(p: Provider) = if (p.signIn != null) store.hasKey(p.id) else when (p.kind) {
    ProviderConfig.Kind.ChatGpt -> store.chatGptSession(p.id)?.signedIn == true
    ProviderConfig.Kind.Xai -> store.accountSession(p.id)?.signedIn == true
    else -> true
}

/**
 * \u6362 Key,\u7136\u540e\u7528\u65b0 Key \u91cd\u65b0\u5217\u4e00\u6b21\u6a21\u578b\u3002\u96f6\u5bbd\u5148\u53bb\u6389;\u6362\u884c\u548c\u5176\u5b83\u653e\u4e0d\u8fdb\u8bf7\u6c42\u5934\u7684\u5b57\u7b26\u4e0d\u4fdd\u5b58\u3001\u4e0d\u5217\u6a21\u578b\u3002
 */
fun ModelSetupViewModel.changeKey(providerId: String, apiKey: String) {
    val k = headerKey(apiKey) ?: return
    if (k.isEmpty()) return
    scope.launch {
        try {
            withContext(io) { store.updateProviderKey(providerId, k) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(listing = it.listing + (providerId to ListState.Failed(listFailureText(e)))) }
            return@launch
        }
        refreshJobs.remove(providerId)?.cancel()
        refresh(providerId)
        sync()
    }
}

fun ModelSetupViewModel.addProviderKey(providerId: String, apiKey: String) {
    val k = headerKey(apiKey) ?: return
    if (k.isEmpty()) return
    scope.launch {
        try {
            withContext(io) { store.addProviderKey(providerId, k) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(listing = it.listing + (providerId to ListState.Failed(listFailureText(e)))) }
            return@launch
        }
        refreshJobs.remove(providerId)?.cancel()
        refresh(providerId)
        sync()
    }
}

fun ModelSetupViewModel.removeProviderKey(providerId: String, keyToRemove: String) {
    scope.launch {
        try {
            withContext(io) { store.removeProviderKey(providerId, keyToRemove) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(listing = it.listing + (providerId to ListState.Failed(listFailureText(e)))) }
            return@launch
        }
        refreshJobs.remove(providerId)?.cancel()
        refresh(providerId)
        sync()
    }
}

/** \u5220\u670d\u52a1\u5546\u524d\u9884\u89c8\u5b83\u540d\u4e0b\u7684\u8bed\u97f3\u6a21\u578b\u80fd\u529b\u5f15\u7528;\u5220\u9664\u9762\u677f\u9760\u5b83\u8bf4\u6e05\u5f71\u54cd\u3002 */
fun ModelSetupViewModel.providerVoiceUsage(providerId: String): List<com.orbit.assistant.voice.model.VoiceModelRef> =
    voiceAccounts?.providerVoiceUsage(providerId) ?: emptyList()

/** \u5220\u6389\u670d\u52a1\u5546\u548c\u5b83\u7684 Key;\u7528\u7740\u5b83\u7684\u7528\u9014\u9000\u56de\u9ed8\u8ba4,\u4f9d\u8d56\u5b83\u7684\u8bed\u97f3\u6a21\u578b\u4e00\u5e76\u6e05\u6389\u3002 */
fun ModelSetupViewModel.removeProvider(providerId: String) {
    scope.launch {
        withContext(io) {
            // ChatGPT \u7684\u5148\u5728\u670d\u52a1\u7aef\u6ce8\u9500\u767b\u5f55,\u518d\u5220
            when (store.provider(providerId)?.kind) {
                ProviderConfig.Kind.ChatGpt -> store.signOutChatGpt(providerId)
                ProviderConfig.Kind.Xai -> store.signOutAccount(providerId)
                else -> Unit
            }
            // OpenRouter \u6388\u6743\u6765\u7684 Key \u968f\u670d\u52a1\u5546\u4e00\u8d77\u5220;OpenRouter \u90a3\u8fb9\u7684 Key \u8981\u7528\u6237\u81ea\u5df1\u5230 Keys \u9875\u9762\u5220
            store.removeProvider(providerId)
            voiceAccounts?.deleteProviderWithVoiceUsage(providerId)
        }
        _state.update { snapshot(it.copy(listing = it.listing - providerId)) }
    }
}
