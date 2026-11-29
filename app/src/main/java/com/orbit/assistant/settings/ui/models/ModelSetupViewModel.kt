package com.orbit.assistant.settings.ui.models

import com.orbit.assistant.settings.ChatGptSignIns
import com.orbit.assistant.settings.ProviderPresets
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.SignInTarget
import com.orbit.assistant.settings.accountSession
import com.orbit.assistant.settings.chatGptProvider
import com.orbit.assistant.settings.chatGptSession
import com.orbit.assistant.settings.hasKey
import com.orbit.assistant.settings.openRouterAccount
import com.orbit.assistant.settings.providerKeys
import com.orbit.assistant.settings.xaiProvider
import com.orbit.assistant.voice.SpeechChoice
import com.orbit.assistant.voice.SpeechSettings
import com.orbit.assistant.voice.SystemCapability
import com.orbit.assistant.voice.model.SttSelectionController
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * \u914d\u7f6e\u6a21\u578b\u7684\u72b6\u6001\u4e0e\u52a8\u4f5c\u3002\u6dfb\u52a0\u670d\u52a1\u5546\u65f6\u300c\u6d4b\u8bd5\u5e76\u4fdd\u5b58\u300d\u5217\u51fa\u6a21\u578b\u5c31\u5b58\u4e0b\u8fd9\u5bb6;\u8fd8\u6ca1\u6709\u4e3b\u6a21\u578b\u65f6\u518d\u8ba9\u63a8\u8350\u7684\u4e00\u4e2a\u8bd5\u8c03\u7528,\u901a\u4e86\u624d\u5f53\u4e3b\u6a21\u578b\u3002
 * \u6539\u4e86\u670d\u52a1\u5546\u3001\u5730\u5740\u6216 Key,\u8fdb\u884c\u4e2d\u7684\u6d4b\u8bd5\u4f5c\u5e9f\u3002\u7528\u9014:\u4ece\u6240\u6709\u5df2\u8fde\u63a5\u670d\u52a1\u5546\u8bb0\u4f4f\u7684\u6a21\u578b\u91cc\u9009;\u4e3b\u6a21\u578b\u8981\u5148\u8bd5\u8c03\u7528\u901a\u8fc7
 * (\u8bd5\u901a\u8fc7\u8fc7\u7684\u4e0d\u518d\u8bd5),\u770b\u56fe\u3001\u8f7b\u91cf\u3001\u5907\u63f4\u9009\u4e2d\u5373\u751f\u6548;\u770b\u56fe\u8fd8\u53ef\u4ee5\u300c\u7528\u4e3b\u6a21\u578b\u300d\u300c\u4e0d\u7528\u300d,\u8f7b\u91cf\u53ef\u4ee5\u300c\u7528\u4e3b\u6a21\u578b\u300d\u3002
 * \u9996\u6b21\u4e0a\u624b\u548c\u8bbe\u7f6e › \u6a21\u578b\u5171\u7528\u3002
 */
class ModelSetupViewModel(
    internal val store: ProviderStore,
    internal val scope: CoroutineScope,
    internal val io: CoroutineDispatcher = Dispatchers.IO,
    internal val browser: SignInBrowser? = null,
    /** \u767b\u5f55\u8dd1\u5728\u54ea:\u754c\u9762\u7ed9\u7684\u662f App \u90a3\u4e00\u4efd(\u9000\u5230\u540e\u53f0\u3001\u754c\u9762\u91cd\u5efa\u90fd\u4e0d\u65ad,\u671f\u95f4\u5f00\u524d\u53f0\u670d\u52a1);\u6d4b\u8bd5\u91cc\u5c31\u7528 [scope]\u3002 */
    internal val signIns: ChatGptSignIns = ChatGptSignIns(scope),
    /** \u8bed\u97f3\u8f6c\u6587\u5b57\u7684\u9009\u62e9;\u6d4b\u8bd5\u548c\u4e0a\u624b\u6d41\u7a0b\u4e0d\u4f20,\u5361\u7247\u5c31\u4e0d\u51fa\u73b0\u3002 */
    internal val speech: SpeechSettings? = null,
    internal val systemSpeech: () -> SystemCapability = { SystemCapability(available = false, onDevice = false) },
    internal val stt: SttSelectionController? = null,
    /** \u7edf\u4e00\u8bed\u97f3\u76ee\u5f55\u7684\u8d26\u53f7\u7ba1\u7406:\u5220\u9664\u670d\u52a1\u5546\u65f6\u4e00\u5e76\u6e05\u6389\u4f9d\u8d56\u5b83\u7684\u8bed\u97f3\u6a21\u578b;\u6d4b\u8bd5\u548c\u4e0a\u624b\u6d41\u7a0b\u53ef\u4e0d\u4f20\u3002 */
    internal val voiceAccounts: com.orbit.assistant.voice.model.VoiceAccountManager? = null,
) {
    internal val _state = MutableStateFlow(snapshot(ModelSetupUi(AddForm.of(ProviderPresets.all.first()))))
    val state: StateFlow<ModelSetupUi> = _state.asStateFlow()

    internal val _speechProbe = MutableStateFlow<Map<String, String>>(emptyMap())

    /** \u670d\u52a1\u5546 id -> \u9009\u5b83\u7684\u8bed\u97f3\u6a21\u578b\u65f6\u8bd5\u8f6c\u6ca1\u901a\u8fc7\u7684\u539f\u56e0(\u7528\u73b0\u6709\u7684\u8bf4\u6cd5);\u9009\u901a\u4e86\u6216\u91cd\u65b0\u9009\u65f6\u6e05\u6389\u3002 */
    val speechProbe: StateFlow<Map<String, String>> = _speechProbe.asStateFlow()

    internal var testJob: Job? = null
    internal val refreshJobs = mutableMapOf<String, Job>()

    init {
        // \u522b\u5904(\u5f00\u53d1\u8005\u9009\u9879\u7b49)\u6539\u4e86\u5b58\u50a8\u65f6\u8ddf\u7740\u66f4\u65b0
        scope.launch { merge(store.providers, store.configs, store.roles, store.groups).collect { sync() } }
        speech?.let { s -> scope.launch { s.choice.collect { sync() } } }
        stt?.let { controller -> scope.launch { controller.catalog.state.collect { sync() } } }
        // \u767b\u5f55\u5728\u522b\u5904\u7ed3\u675f(\u901a\u77e5\u4e0a\u53d6\u6d88\u4e86)\u6216\u754c\u9762\u91cd\u5efa\u524d\u5c31\u5f00\u59cb\u4e86:\u8ddf\u7740\u5b83\u7684\u8fdb\u5ea6
        scope.launch {
            signIns.running.collect { running ->
                val prompt = signIns.devicePrompt
                val target = signIns.target
                _state.update {
                    when {
                        running && target == SignInTarget.ChatGpt && it.chatGptSignIn == ListState.Idle ->
                            it.copy(chatGptSignIn = ListState.Running)
                        !running && it.chatGptSignIn == ListState.Running -> snapshot(it.copy(chatGptSignIn = ListState.Idle))
                        running && AccountProvider.of(target) != null -> it.copy(
                            accountSignIn = it.accountSignIn.copy(
                                provider = AccountProvider.of(target),
                                running = true,
                                userCode = prompt?.userCode ?: it.accountSignIn.userCode,
                                openUrl = prompt?.openUrl ?: it.accountSignIn.openUrl,
                                expiresAtMs = prompt?.expiresAtMs ?: it.accountSignIn.expiresAtMs,
                            ),
                        )
                        !running && it.accountSignIn.running -> snapshot(it.copy(accountSignIn = AccountSignInUi()))
                        else -> it
                    }
                }
            }
        }
        // \u8bbe\u5907\u7801\u7684\u77ed\u7801\u53ef\u80fd\u5728\u754c\u9762\u91cd\u5efa\u4e4b\u540e\u624d\u6765
        scope.launch {
            signIns.device.collect { prompt ->
                if (prompt == null) return@collect
                val provider = AccountProvider.of(signIns.target) ?: return@collect
                _state.update {
                    it.copy(accountSignIn = it.accountSignIn.copy(
                        provider = provider, running = true,
                        userCode = prompt.userCode, openUrl = prompt.openUrl, expiresAtMs = prompt.expiresAtMs,
                    ))
                }
            }
        }
        // \u8d26\u53f7\u767b\u5f55\u7684\u7ed3\u679c\u4ea4\u7ed9\u73b0\u5728\u8fd9\u4e2a\u754c\u9762(\u767b\u5f55\u53ef\u80fd\u662f\u91cd\u5efa\u524d\u7684\u90a3\u4e2a\u754c\u9762\u5f00\u59cb\u7684)
        scope.launch {
            signIns.outcome.collect { o ->
                if (o == null) return@collect
                val provider = AccountProvider.of(o.target) ?: return@collect
                _state.update {
                    if (o.providerId != null) snapshot(it.copy(accountSignIn = AccountSignInUi(), formOpen = false, signedInProvider = o.providerId))
                    else it.copy(accountSignIn = AccountSignInUi(provider = provider, failure = o.failure))
                }
                signIns.consumeOutcome(o)
            }
        }
    }

    internal fun snapshot(ui: ModelSetupUi): ModelSetupUi {
        val providers = store.providers.value
        return ui.copy(
            providers = providers, configs = store.configs.value, roles = store.roles.value, groups = store.groups.value,
            keyed = providers.filter { store.hasKey(it.id) }.map { it.id }.toSet(),
            providerKeyMap = providers.associate { it.id to store.providerKeys(it.id) },
            chatGptAccount = store.chatGptProvider()?.let { p ->
                store.chatGptSession(p.id).let { ChatGptAccount(it?.email.orEmpty(), it?.signedIn == true) }
            },
            xaiAccount = store.xaiProvider()?.let { p ->
                store.accountSession(p.id).let { SubscriptionAccount(it?.label.orEmpty(), it?.signedIn == true) }
            },
            openRouterAccount = store.openRouterAccount()?.let { p -> SubscriptionAccount("", store.hasKey(p.id)) },
            speech = speech?.choice?.value ?: SpeechChoice.Auto,
            systemSpeech = systemSpeech(),
            sttCatalog = stt?.takeIf { it.migrated }?.catalog?.state?.value,
        )
    }

    internal fun sync() = _state.update(::snapshot)

    // ---------- \u6dfb\u52a0\u670d\u52a1\u5546 ----------

    /**
     * \u8bd5\u8c03\u7528\u7684\u7ed3\u8bba:\u901a\u8fc7\u3001[model] \u6ca1\u8c03\u7528\u5de5\u5177\u3001\u5931\u8d25([message] \u662f\u7ed9\u4eba\u770b\u7684\u539f\u56e0)\u3002
     */
    internal sealed interface ProbeOutcome {
        data object Passed : ProbeOutcome
        data class NoToolCall(val model: String) : ProbeOutcome
        data class Failed(val message: String) : ProbeOutcome
    }

    companion object {
        /** \u7528\u6237\u6307\u5b9a\u6a21\u578b\u7684\u8bd5\u8c03\u7528\u6700\u591a\u7b49\u591a\u4e45\u3002 */
        const val PROBE_TIMEOUT_MS = 20_000L

        /** \u81ea\u5b9a\u4e49\u670d\u52a1\u5546\u7684\u540d\u5b57\u6700\u591a\u51e0\u4e2a\u5b57(\u670d\u52a1\u5546\u5217\u8868\u4e00\u884c\u653e\u5f97\u4e0b)\u3002 */
        const val MAX_NAME = 32
    }
}
