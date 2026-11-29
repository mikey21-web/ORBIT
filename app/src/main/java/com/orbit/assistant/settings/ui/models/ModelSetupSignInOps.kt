package com.orbit.assistant.settings.ui.models

import com.orbit.assistant.R
import com.orbit.assistant.core.model.chatgpt.ChatGptAuth
import com.orbit.assistant.core.model.chatgpt.SignInException
import com.orbit.assistant.core.model.chatgpt.SignInFailure
import com.orbit.assistant.core.model.chatgpt.signInWithChatGpt
import com.orbit.assistant.core.model.ModelListResult
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.model.oauth.AccountSignInException
import com.orbit.assistant.core.model.oauth.AccountSignInFailure
import com.orbit.assistant.core.model.oauth.DeviceChallenge
import com.orbit.assistant.core.model.oauth.OpenRouterAuth
import com.orbit.assistant.core.model.oauth.XaiAuth
import com.orbit.assistant.core.model.oauth.signInWithOpenRouter
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.settings.AccountOutcome
import com.orbit.assistant.settings.DevicePrompt
import com.orbit.assistant.settings.ModelOptions
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.settings.ProviderConfig
import com.orbit.assistant.settings.chatGptProvider
import com.orbit.assistant.settings.chatGptRegistration
import com.orbit.assistant.settings.chatGptSession
import com.orbit.assistant.settings.connectAccount
import com.orbit.assistant.settings.connectChatGpt
import com.orbit.assistant.settings.connectOpenRouter
import com.orbit.assistant.settings.listModels
import com.orbit.assistant.settings.openRouterAccount
import com.orbit.assistant.settings.rememberChatGptClient
import com.orbit.assistant.settings.signOutAccount
import com.orbit.assistant.settings.signOutChatGpt
import com.orbit.assistant.settings.signOutOpenRouter
import com.orbit.assistant.settings.xaiProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// \u6a21\u578b\u8bbe\u7f6e:ChatGPT \u4e0e\u8d26\u53f7\u767b\u5f55\u3001\u9000\u51fa
/**
 * \u6253\u5f00\u6d4f\u89c8\u5668\u767b\u5f55 ChatGPT,\u56de\u8c03\u540e\u6362\u4ee4\u724c\u3001\u6838\u5bf9,\u5217\u51fa\u6a21\u578b,\u5b58\u6210(\u6216\u66f4\u65b0)ChatGPT \u670d\u52a1\u5546,\u56de\u5230 Orbit\u3002
 * \u8fd8\u6ca1\u6709\u4e3b\u6a21\u578b\u65f6\u9009\u5b83\u7684\u4e00\u4e2a\u6a21\u578b\u4e3a\u4e3b\u6a21\u578b\u3002\u7b2c\u4e00\u6b21\u6ce8\u518c\u6210\u529f\u540e\u8bf4\u660e\u4e00\u6b21\u5728\u7528\u5957\u9910\u989d\u5ea6\u3002\u5931\u8d25\u8bf4\u539f\u56e0(\u5e76\u8bb0\u4e0b\u7ed9\u8bca\u65ad\u4fe1\u606f)\u3002
 * \u8dd1\u5728 [signIns] \u91cc:\u7528\u6237\u5728\u6d4f\u89c8\u5668\u91cc\u767b\u5f55\u65f6 Orbit \u5728\u540e\u53f0,\u4e0d\u80fd\u8ddf\u7740\u754c\u9762\u8d70\u3002
 */
fun ModelSetupViewModel.signInWithChatGpt() {
    val browser = browser ?: return
    if (_state.value.chatGptSignIn == ListState.Running || signIns.running.value) return
    _state.update { it.copy(chatGptSignIn = ListState.Running, chatGptRevokeUnconfirmed = false) }
    signIns.start {
        val (listProblem, first) = try {
            withContext(io) {
                val (hostId, clientId) = store.chatGptRegistration()
                val existing = store.chatGptProvider()
                val session = signInWithChatGpt(
                    store.chatGptAuth, hostId, clientId, existing?.let { store.chatGptSession(it.id) },
                    openBrowser = browser::open, onRegistered = store::rememberChatGptClient,
                    page = { e -> browser.page(e?.let { ModelsCopy.chatGptFailure(it.reason, it.code) }) },
                )
                val listed = store.listModels(ProviderConfig.Kind.ChatGpt, ChatGptAuth.API_BASE, session.accessToken)
                val p = store.connectChatGpt(session, (listed as? ModelListResult.Ok)?.models ?: existing?.models.orEmpty())
                if (!store.roles.value.hasMain) {
                    val options = ModelOptions.ofProvider(p, store.list())
                    (ModelOptions.defaultMain(options) ?: options.firstOrNull()?.id)?.let { m -> use(ModelRole.Main, p, m, options) }
                }
                (listed as? ModelListResult.Failed)?.message to (clientId == null)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val failure = e as? SignInException ?: SignInException(SignInFailure.Network, e.message.orEmpty(), e)
            signIns.recordFailure(failure)
            browser.returnToApp()
            _state.update { it.copy(chatGptSignIn = ListState.Failed(ModelsCopy.chatGptFailure(failure.reason, failure.code))) }
            return@start
        }
        browser.returnToApp()
        val id = store.chatGptProvider()?.id
        _state.update {
            snapshot(it.copy(
                chatGptSignIn = ListState.Idle, chatGptWelcome = first, formOpen = false,
                listing = if (listProblem != null && id != null) it.listing + (id to ListState.Failed(listProblem)) else it.listing - id.orEmpty(),
            ))
        }
    }
}

/** \u653e\u5f03\u6b63\u5728\u8fdb\u884c\u7684\u767b\u5f55(\u672c\u673a\u56de\u8c03\u968f\u4e4b\u5173\u6389)\u3002 */
fun ModelSetupViewModel.cancelChatGptSignIn() {
    signIns.cancel()
    _state.update { it.copy(chatGptSignIn = ListState.Idle) }
}

fun ModelSetupViewModel.dismissChatGptWelcome() = _state.update { it.copy(chatGptWelcome = false) }

/**
 * \u7528\u8d26\u53f7\u767b\u5f55 xAI \u6216 OpenRouter:xAI \u5728\u6d4f\u89c8\u5668\u91cc\u6253\u5f00\u6838\u5bf9\u8fc7\u7684\u9a8c\u8bc1\u9875\u3001\u754c\u9762\u7559\u4e0b\u77ed\u7801,\u7b49\u7528\u6237\u786e\u8ba4;
 * OpenRouter \u6253\u5f00\u6388\u6743\u9875,\u540c\u610f\u540e\u56de\u5230\u672c\u673a\u56de\u8c03\u3001\u6362\u5230\u4e00\u628a\u5c5e\u4e8e\u7528\u6237\u7684 Key\u3002
 * \u6210\u529f\u540e\u5217\u51fa\u6a21\u578b\u3001\u5b58\u4e0b\u8fd9\u4e00\u5bb6,\u8fd8\u6ca1\u6709\u4e3b\u6a21\u578b\u65f6\u9009\u4e00\u4e2a,\u518d\u6253\u5f00\u5b83\u7684\u8be6\u60c5\u9875([ModelSetupUi.signedInProvider])\u3002
 * \u5931\u8d25\u53ea\u8bf4\u7c7b\u522b\u548c\u9519\u8bef\u4ee3\u7801(\u5e76\u8bb0\u4e0b\u7ed9\u8bca\u65ad\u4fe1\u606f)\u3002\u548c ChatGPT \u4e00\u6837\u8dd1\u5728 [signIns] \u91cc:\u7528\u6237\u5728\u6d4f\u89c8\u5668\u91cc\u65f6 Orbit \u5728\u540e\u53f0\u3002
 */
fun ModelSetupViewModel.signInWithAccount(provider: AccountProvider) {
    val browser = browser ?: return
    if (signIns.running.value || _state.value.accountSignIn.running || _state.value.chatGptSignIn == ListState.Running) return
    _state.update { it.copy(accountSignIn = AccountSignInUi(provider = provider, running = true)) }
    val started = signIns.start(
        target = provider.target,
        noticeTitle = tr(R.string.account_signin_notif_title),
        noticeBody = tr(R.string.account_signin_notif_body),
    ) {
        try {
            val (p, failed) = withContext(io) {
                val (p, listed) = when (provider) {
                    AccountProvider.Xai -> connectXai(browser)
                    AccountProvider.OpenRouter -> connectOpenRouter(browser)
                }
                if (!store.roles.value.hasMain) {
                    val options = ModelOptions.ofProvider(p, store.list())
                    (ModelOptions.defaultMain(options) ?: options.firstOrNull()?.id)?.let { m -> use(ModelRole.Main, p, m, options) }
                }
                p to (listed as? ModelListResult.Failed)
            }
            browser.returnToApp()
            _state.update {
                it.copy(listing = if (failed != null) it.listing + (p.id to ListState.Failed(failed.message)) else it.listing - p.id)
            }
            signIns.finishAccount(AccountOutcome(provider.target, providerId = p.id))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val failure = e as? AccountSignInException ?: AccountSignInException(AccountSignInFailure.Network, cause = e)
            signIns.recordAccountFailure(provider.name, failure.reason.name, failure.code)
            browser.returnToApp()
            signIns.finishAccount(AccountOutcome(provider.target, failure = ModelsCopy.accountFailure(failure)))
        }
    }
    if (!started) _state.update { it.copy(accountSignIn = AccountSignInUi()) }
}

/** xAI \u8bbe\u5907\u7801\u767b\u5f55,\u5217\u51fa\u6a21\u578b,\u5b58\u6210(\u6216\u66f4\u65b0)\u90a3\u4e00\u5bb6\u3002 */
internal suspend fun ModelSetupViewModel.connectXai(browser: SignInBrowser): Pair<Provider, ModelListResult> {
    val session = store.xaiAuth.signIn(openBrowser = browser::open, onChallenge = ::publishDevice)
    val existing = store.xaiProvider()
    val listed = store.listModels(ProviderConfig.Kind.Xai, session.apiBase.ifBlank { XaiAuth.API_BASE }, session.accessToken)
    return store.connectAccount(session, (listed as? ModelListResult.Ok)?.models ?: existing?.models.orEmpty()) to listed
}

/** OpenRouter \u6388\u6743\u6362 Key,\u5217\u51fa\u6a21\u578b,\u6309 OpenRouter \u9884\u8bbe\u5b58\u4e0b(\u6216\u66f4\u65b0)\u90a3\u4e00\u5bb6\u3002 */
internal suspend fun ModelSetupViewModel.connectOpenRouter(browser: SignInBrowser): Pair<Provider, ModelListResult> {
    val key = signInWithOpenRouter(store.openRouterAuth, browser::open, page = { e -> browser.page(e?.let(ModelsCopy::accountFailure)) })
    val existing = store.openRouterAccount()
    val listed = store.listModels(ProviderConfig.Kind.OpenAiCompat, OpenRouterAuth.API_BASE, key)
    return store.connectOpenRouter(key, (listed as? ModelListResult.Ok)?.models ?: existing?.models.orEmpty()) to listed
}

/** \u628a\u77ed\u7801\u7559\u5728\u754c\u9762\u4e0a\u3002\u6253\u5f00\u6d4f\u89c8\u5668\u7531\u767b\u5f55\u6d41\u7a0b\u81ea\u5df1\u505a,\u8fd9\u91cc\u4e0d\u518d\u5f00\u4e00\u6b21\u3002 */
internal fun ModelSetupViewModel.publishDevice(c: DeviceChallenge) {
    val openUrl = c.verificationUriComplete ?: c.verificationUri
    val expiresAt = System.currentTimeMillis() + c.expiresInSec * 1000
    // \u754c\u9762\u7ecf signIns.device \u63a5\u7740\u663e\u793a(\u91cd\u5efa\u540e\u7684\u754c\u9762\u4e5f\u6536\u5f97\u5230)
    signIns.showDevice(DevicePrompt(c.userCode, openUrl, expiresAt))
}

fun ModelSetupViewModel.cancelAccountSignIn() {
    signIns.cancel()
    _state.update { it.copy(accountSignIn = AccountSignInUi()) }
}

fun ModelSetupViewModel.dismissAccountFailure() = _state.update { it.copy(accountSignIn = AccountSignInUi()) }

/** \u8be6\u60c5\u9875\u6253\u5f00\u8fc7\u4e86\u3002 */
fun ModelSetupViewModel.signedInShown() = _state.update { it.copy(signedInProvider = null) }

/** \u9000\u51fa\u8d26\u53f7\u767b\u5f55:xAI \u6e05\u672c\u673a\u4ee4\u724c,OpenRouter \u5220\u672c\u673a\u7684 Key;\u670d\u52a1\u5546\u548c\u7528\u9014\u7559\u7740,\u518d\u767b\u5f55\u63a5\u7740\u7528\u3002 */
fun ModelSetupViewModel.signOutAccount(providerId: String) {
    scope.launch {
        withContext(io) {
            val p = store.provider(providerId) ?: return@withContext
            if (p.kind == ProviderConfig.Kind.Xai) store.signOutAccount(providerId) else store.signOutOpenRouter(providerId)
        }
        _state.update { snapshot(it.copy(listing = it.listing - providerId)) }
    }
}

/** \u9000\u51fa ChatGPT \u767b\u5f55:\u670d\u52a1\u7aef\u6ce8\u9500\u3001\u672c\u673a\u6e05\u4ee4\u724c;\u670d\u52a1\u5546\u548c\u7528\u9014\u4e0d\u52a8,\u518d\u767b\u5f55\u5c31\u80fd\u63a5\u7740\u7528\u3002 */
fun ModelSetupViewModel.signOutChatGpt(providerId: String) {
    scope.launch {
        val revoked = withContext(io) { store.signOutChatGpt(providerId) }
        _state.update { snapshot(it.copy(chatGptRevokeUnconfirmed = !revoked, listing = it.listing - providerId)) }
    }
}
