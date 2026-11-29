package com.orbit.assistant.settings.ui.models

import com.orbit.assistant.R
import com.orbit.assistant.core.model.chatgpt.signInWithChatGpt
import com.orbit.assistant.core.model.ApiKeyText
import com.orbit.assistant.core.model.ModelGroup
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.net.LocalHosts
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.settings.ModelOption
import com.orbit.assistant.settings.ModelOptions
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.settings.ProviderConfig
import com.orbit.assistant.settings.ProviderConnection
import com.orbit.assistant.settings.ProviderPreset
import com.orbit.assistant.settings.ProviderPresets
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.RoleChoice
import com.orbit.assistant.settings.RoleChoices
import com.orbit.assistant.settings.SignInTarget
import com.orbit.assistant.settings.configFor
import com.orbit.assistant.settings.markVerified
import com.orbit.assistant.settings.openRouterAccount
import com.orbit.assistant.settings.rememberModels
import com.orbit.assistant.voice.SpeechChoice
import com.orbit.assistant.voice.SystemCapability
import com.orbit.assistant.voice.model.VoiceCatalogSnapshot

/** \u5217\u6a21\u578b(\u300c\u6d4b\u8bd5\u5e76\u4fdd\u5b58\u300d\u6216\u5237\u65b0\u4e00\u4e2a\u670d\u52a1\u5546)\u7684\u8fdb\u5ea6\u3002 */
sealed interface ListState {
    data object Idle : ListState
    data object Running : ListState
    data class Failed(val message: String) : ListState
}

/** \u7528 ChatGPT \u767b\u5f55\u7684\u8d26\u53f7:[email] \u6765\u81ea\u6838\u5bf9\u8fc7\u7684 ID \u4ee4\u724c(\u53ef\u80fd\u4e3a\u7a7a);\u9000\u51fa\u767b\u5f55\u540e [signedIn] \u4e3a\u5047\u3002 */
data class ChatGptAccount(val email: String, val signedIn: Boolean)

/**
 * \u9664 ChatGPT \u4ee5\u5916\u7528\u8d26\u53f7\u767b\u5f55\u7684\u51e0\u5bb6:xAI / Grok \u8d70\u8bbe\u5907\u7801(\u6d4f\u89c8\u5668\u91cc\u6838\u5bf9\u77ed\u7801),OpenRouter \u8d70\u5b98\u65b9\u7684 PKCE \u6388\u6743(\u672c\u673a\u56de\u8c03\u6362 Key)\u3002
 * ChatGPT \u7684\u767b\u5f55\u53e6\u6709\u4e00\u5957(\u89c1 [ModelSetupViewModel.signInWithChatGpt]),\u754c\u9762\u4e0a\u548c\u5b83\u4eec\u5e76\u6392\u3002
 */
enum class AccountProvider(val target: SignInTarget) {
    Xai(SignInTarget.Xai), OpenRouter(SignInTarget.OpenRouter);

    companion object {
        fun of(target: SignInTarget): AccountProvider? = entries.firstOrNull { it.target == target }
    }
}

/** \u4e00\u5bb6\u8d26\u53f7\u767b\u5f55\u7684\u8d26\u53f7\u3002[label] \u662f\u7ed9\u4eba\u770b\u7684\u8d26\u53f7\u540d(\u90ae\u7bb1\u7b49,\u53ef\u80fd\u4e3a\u7a7a);\u9000\u51fa\u767b\u5f55\u540e [signedIn] \u4e3a\u5047\u3002\u6ca1\u6709\u8fd9\u5bb6\u670d\u52a1\u5546\u65f6\u4e3a null\u3002 */
data class SubscriptionAccount(val label: String, val signedIn: Boolean)

/**
 * \u6b63\u5728\u8fdb\u884c\u6216\u521a\u5931\u8d25\u7684\u8d26\u53f7\u767b\u5f55\u3002\u6ca1\u5728\u767b\u5f55\u3001\u4e5f\u6ca1\u6709\u5931\u8d25\u65f6 [provider] \u4e3a null\u3002
 * \u8bbe\u5907\u7801\u767b\u5f55\u65f6 [userCode] \u662f\u7ed9\u7528\u6237\u770b\u7684\u77ed\u7801,[openUrl] \u662f\u6838\u5bf9\u8fc7\u4e3b\u673a\u7684\u9a8c\u8bc1\u9875,[expiresAtMs] \u662f\u77ed\u7801\u5931\u6548\u7684\u65f6\u95f4\u3002
 */
data class AccountSignInUi(
    val provider: AccountProvider? = null,
    val running: Boolean = false,
    val userCode: String = "",
    val openUrl: String = "",
    val expiresAtMs: Long = 0,
    val failure: String? = null,
)

/**
 * \u7528\u8d26\u53f7\u767b\u5f55\u8981\u7528\u5230\u7684\u7cfb\u7edf\u80fd\u529b:\u5728\u6d4f\u89c8\u5668\u91cc\u6253\u5f00\u6388\u6743\u9875\u3001\u767b\u5f55\u5b8c\u56de\u5230 Orbit\u3001\u672c\u673a\u56de\u8c03\u6536\u5230\u540e\u6d4f\u89c8\u5668\u91cc\u663e\u793a\u7684\u7f51\u9875\u3002
 * \u754c\u9762\u7ed9\u51fa(\u8981 Context);\u6d4b\u8bd5\u91cc\u4e0d\u7ed9,\u5c31\u4e0d\u80fd\u767b\u5f55\u3002
 */
interface SignInBrowser {
    fun open(url: String)
    fun returnToApp()
    /** \u56de\u8c03\u5904\u7406\u5b8c\u4e4b\u540e\u56de\u7ed9\u6d4f\u89c8\u5668\u7684\u7f51\u9875:[failure] \u4e3a null \u662f\u767b\u5f55\u6210\u529f,\u5426\u5219\u662f\u5931\u8d25\u7684\u539f\u56e0(\u548c\u754c\u9762\u4e0a\u540c\u4e00\u53e5)\u3002 */
    fun page(failure: String?): String
}

/**
 * \u300c\u6dfb\u52a0\u670d\u52a1\u5546\u300d\u8868\u5355\u3002[noList] \u4e3a\u771f\u65f6\u4e0a\u6b21\u6d4b\u8bd5\u6ca1\u5217\u51fa\u6a21\u578b\uff0c\u53ef\u586b [model] \u7ee7\u7eed\u914d\u7f6e\u3002
 * [manual] \u4e3a\u771f\u65f6\u4e5f\u663e\u793a\u624b\u586b\u6a21\u578b\u540d\u3002[name] \u662f\u81ea\u5b9a\u4e49\u670d\u52a1\u5546\u7684\u540d\u5b57(\u53ea\u6709\u81ea\u5b9a\u4e49\u624d\u586b,\u53ef\u4e0d\u586b,\u89c1 [providerName])\u3002
 */
data class AddForm(
    val preset: String,
    val kind: ProviderConfig.Kind,
    val baseUrl: String,
    val apiKey: String,
    /**
     * \u6700\u8fd1\u4e00\u6b21\u6539 Key \u7684\u63d0\u793a:\u96f6\u5bbd\u88ab\u53bb\u6389,\u6216\u8fd8\u7559\u7740\u653e\u4e0d\u8fdb\u8bf7\u6c42\u5934\u7684\u5b57\u7b26(\u542b\u6362\u884c)\u3002
     * [ApiKeyText.Notice.IllegalCharacters] \u65f6\u4e0d\u80fd\u6d4b\u8bd5\u3001\u4e5f\u4e0d\u80fd\u4fdd\u5b58\u3002
     */
    val keyNotice: ApiKeyText.Notice = ApiKeyText.Notice.None,
    val test: ListState = ListState.Idle,
    val model: String = "",
    val noList: Boolean = false,
    val name: String = "",
    val manual: Boolean = false,
    val nickname: String = "",
) {
    /** \u663e\u793a\u300c\u6a21\u578b\u540d\u300d\u4e00\u680f:\u6ca1\u5217\u51fa\u6a21\u578b,\u6216\u7528\u6237\u8981\u624b\u586b\u3002 */
    val showModel: Boolean get() = noList || manual

    /** \u586b\u4e86\u7684\u6a21\u578b\u540d;\u6ca1\u663e\u793a\u90a3\u4e00\u680f\u65f6\u4e0d\u7b97\u3002 */
    val typedModel: String get() = if (showModel) model.trim() else ""

    val isCloudflare: Boolean get() = preset == "Cloudflare Workers AI"

    val accountId: String
        get() = if (baseUrl.contains("/accounts/") && !baseUrl.contains("{account_id}")) {
            baseUrl.substringAfter("/accounts/").substringBefore("/").trim()
        } else ""

    val isCustom: Boolean get() = preset == ProviderPresets.custom.label

    /** \u8dd1\u5728\u7528\u6237\u81ea\u5df1\u673a\u5668\u4e0a\u7684\u670d\u52a1(\u89c1 [ProviderPreset.selfHosted]):\u5730\u5740\u9884\u586b\u4e86\u672c\u673a\u7684\u9ed8\u8ba4\u7aef\u53e3,\u8981\u80fd\u6539\u6210\u90a3\u53f0\u673a\u5668\u7684\u3002 */
    val isSelfHosted: Boolean get() = presetFor(preset).selfHosted

    /** \u5730\u5740\u8981\u7528\u6237\u586b\u6216\u6539:\u81ea\u5b9a\u4e49,\u81ea\u5df1\u8dd1\u7684\u670d\u52a1,\u6216\u5730\u5740\u542b\u53c2\u6570\u7684\u9884\u8bbe\u3002Cloudflare \u5355\u72ec\u5c55\u793a Account ID \u8f93\u5165\u9879\u3002 */
    val urlEditable: Boolean get() = (isCustom || isSelfHosted || presetFor(preset).urlEditable) && !isCloudflare

    val urlProblem: String?
        get() = when {
            baseUrl.isBlank() -> tr(R.string.model_need_url)
            !baseUrl.trim().startsWith("http://") && !baseUrl.trim().startsWith("https://") -> tr(R.string.model_url_scheme)
            baseUrl.contains("{account_id}") -> tr(R.string.model_url_account_id)
            else -> null
        }

    /** \u660e\u6587 http \u53c8\u4e0d\u5728\u672c\u673a\u3001\u5c40\u57df\u7f51\u7684\u5730\u5740:\u63d0\u9192\u4e00\u53e5,\u4e0d\u62e6\u7740(\u89c1 [LocalHosts])\u3002 */
    val unencryptedWarning: String?
        get() = if (urlProblem == null && LocalHosts.unencryptedRemote(baseUrl)) tr(R.string.model_url_unencrypted) else null

    /** \u81ea\u5df1\u8dd1\u7684\u670d\u52a1\u548c\u81ea\u5b9a\u4e49\u7684 OpenAI \u517c\u5bb9\u63a5\u53e3(\u591a\u534a\u662f\u672c\u5730\u670d\u52a1)\u53ef\u4ee5\u4e0d\u586b Key,\u5176\u4f59\u90fd\u8981\u3002 */
    val keyRequired: Boolean get() = !isSelfHosted && !(isCustom && kind == ProviderConfig.Kind.OpenAiCompat)

    /** Key \u91cc\u8fd8\u6709\u653e\u4e0d\u8fdb\u8bf7\u6c42\u5934\u7684\u5b57\u7b26:\u4e24\u4e2a\u4fdd\u5b58\u52a8\u4f5c\u90fd\u4e0d\u80fd\u53d1\u8bf7\u6c42\u3001\u4e5f\u4e0d\u80fd\u628a Key \u5b58\u4e0b\u6765\u3002 */
    val keyRejected: Boolean get() = keyNotice == ApiKeyText.Notice.IllegalCharacters

    val canTest: Boolean get() =
        urlProblem == null && !keyRejected && (!keyRequired || apiKey.isNotBlank()) && test != ListState.Running && (!noList || model.isNotBlank())

    /** \u4e0d\u6d4b\u8bd5\u4e5f\u80fd\u5b58:\u5730\u5740\u683c\u5f0f\u5bf9\u3001\u8be5\u6709 Key \u7684\u6709 Key\u3001Key \u653e\u5f97\u8fdb\u8bf7\u6c42\u5934\u3002\u548c [canTest] \u4e0d\u540c,\u4e0d\u770b\u6d4b\u8bd5\u8fdb\u5ea6,\u4e5f\u4e0d\u8981\u6c42\u586b\u6a21\u578b\u540d\u3002 */
    val canSaveUntested: Boolean get() =
        urlProblem == null && !keyRejected && (!keyRequired || apiKey.isNotBlank()) && test != ListState.Running

    /** \u81ea\u5b9a\u4e49\u586b\u7684\u662f\u67d0\u5bb6\u670d\u52a1\u5546\u7684\u5b98\u65b9\u5730\u5740(\u4e3b\u673a\u540d\u5bf9\u5f97\u4e0a,\u89c1 [ProviderPresets.forHost]):\u5efa\u8bae\u6539\u7528\u90a3\u4e2a\u9884\u8bbe\u3002 */
    val suggestedPreset: ProviderPreset? get() = if (isCustom && urlProblem == null) ProviderPresets.forHost(baseUrl) else null

    /** \u5730\u5740\u5c31\u662f [suggestedPreset] \u7684\u90a3\u4e2a\u5730\u5740,\u9009\u7684\u63a5\u53e3\u7c7b\u578b\u5374\u548c\u5b83\u7684\u4e0d\u4e00\u6837:\u7167\u8fd9\u6837\u4e00\u5b9a\u8c03\u4e0d\u901a\u3002 */
    val presetKindMismatch: Boolean
        get() = suggestedPreset?.let { s -> ProviderPresets.forBaseUrl(baseUrl.trim()) == s && kind != s.kind } == true

    /** \u4e3e\u6a21\u578b\u540d\u7684\u4f8b\u5b50\u6309\u54ea\u4e00\u7c7b\u63a5\u53e3:\u5730\u5740\u5bf9\u5f97\u4e0a\u67d0\u4e2a\u9884\u8bbe\u7684\u6309\u90a3\u4e2a\u9884\u8bbe,\u5426\u5219\u6309\u9009\u7684\u63a5\u53e3\u7c7b\u578b\u3002 */
    val exampleKind: ProviderConfig.Kind get() = suggestedPreset?.kind ?: kind

    val defaultName: String
        get() = when {
            isCloudflare && accountId.isNotBlank() -> {
                val shortId = if (accountId.length >= 8) "${accountId.take(4)}…${accountId.takeLast(4)}" else accountId
                "$preset ($shortId)"
            }
            else -> ProviderConnection.nameForUrl(baseUrl)
        }

    /**
     * \u5b58\u6210\u670d\u52a1\u5546\u65f6\u7528\u7684\u540d\u5b57:\u9884\u8bbe\u7528\u9884\u8bbe\u540d,\u81ea\u5b9a\u4e49\u7528\u586b\u7684\u540d\u5b57\u3001\u6ca1\u586b\u7528 [defaultName]\u3002
     * \u670d\u52a1\u5546\u6309\u63a5\u53e3\u7c7b\u578b\u3001\u5730\u5740\u548c\u540d\u5b57\u5f52\u7ec4,\u540c\u4e00\u4e2a\u5730\u5740\u8d77\u4e0d\u540c\u7684\u540d\u5b57\u5c31\u662f\u4e24\u5bb6(\u4f8b\u5982\u540c\u4e00\u4e2a\u4e2d\u8f6c\u7ad9\u7684\u4e24\u4e2a Key)\u3002
     */
    val providerName: String
        get() = when {
            isCustom -> name.trim().ifEmpty { defaultName }
            isCloudflare -> name.trim().ifEmpty { defaultName }
            else -> preset
        }

    /** \u8fd9\u5bb6\u8981\u653e\u4f1a\u8bdd\u53f7\u7684\u8bf7\u6c42\u5934\u540d:\u9009\u7684\u9884\u8bbe\u58f0\u660e\u4e86\u7684\u7528\u5b83;\u81ea\u5b9a\u4e49\u7684\u5730\u5740\u5bf9\u5f97\u4e0a\u67d0\u4e2a\u9884\u8bbe\u4e5f\u7528\u90a3\u4e2a\u9884\u8bbe\u7684\u3002 */
    val sessionHeader: String? get() = presetFor(preset).sessionHeader ?: ProviderPresets.forBaseUrl(baseUrl.trim())?.sessionHeader

    /** \u8fd9\u5bb6\u81ea\u5df1\u7684\u6a21\u578b\u540d\u91cc\u7684\u8bcd(\u89c1 [ProviderPreset.familyTokens]):\u9009\u7684\u9884\u8bbe\u7ed9\u4e86\u7684\u7528\u5b83,\u5426\u5219\u6309\u5730\u5740\u5bf9\u5f97\u4e0a\u7684\u9884\u8bbe\u3002 */
    val familyTokens: List<String> get() = presetFor(preset).familyTokens.ifEmpty { ModelOptions.familyOf(baseUrl) }

    companion object {
        fun of(p: ProviderPreset) = AddForm(p.label, p.kind, p.baseUrl, "")
        fun presetFor(label: String): ProviderPreset = ProviderPresets.all.firstOrNull { it.label == label } ?: ProviderPresets.custom
    }
}

/**
 * \u914d\u7f6e\u6a21\u578b(\u4e0a\u624b\u65f6)\u548c\u8bbe\u7f6e › \u6a21\u578b\u5171\u7528\u7684\u5168\u90e8\u72b6\u6001:\u5df2\u8fde\u63a5\u7684\u670d\u52a1\u5546\u3001\u6dfb\u52a0\u670d\u52a1\u5546\u8868\u5355\u3001\u4e09\u4e2a\u7528\u9014\u3002
 * [providers]\u3001[configs]\u3001[roles] \u662f [ProviderStore] \u7684\u5feb\u7167,[keyed] \u662f\u5b58\u4e86 Key \u7684\u670d\u52a1\u5546 id;
 * [listing] \u662f\u5404\u670d\u52a1\u5546\u5237\u65b0\u5217\u8868\u7684\u8fdb\u5ea6(\u6309\u670d\u52a1\u5546 id)\u3002
 */
data class ModelSetupUi(
    val form: AddForm,
    val formOpen: Boolean = false,
    val providers: List<Provider> = emptyList(),
    val configs: List<ProviderConfig> = emptyList(),
    val roles: RoleChoices = RoleChoices(),
    val groups: List<ModelGroup> = emptyList(),
    val keyed: Set<String> = emptySet(),
    val providerKeyMap: Map<String, List<String>> = emptyMap(),
    val listing: Map<String, ListState> = emptyMap(),
    /** ChatGPT \u670d\u52a1\u5546\u7684\u8d26\u53f7;\u6ca1\u6709\u8fd9\u5bb6\u65f6\u4e3a null\u3002 */
    val chatGptAccount: ChatGptAccount? = null,
    /** \u7528 ChatGPT \u767b\u5f55\u7684\u8fdb\u5ea6\u3002 */
    val chatGptSignIn: ListState = ListState.Idle,
    /** \u7b2c\u4e00\u6b21\u767b\u5f55\u6210\u529f\u540e\u8bf4\u660e\u4e00\u6b21\u300c\u5728\u7528\u4f60\u7684 ChatGPT \u5957\u9910\u300d,\u70b9\u300c\u77e5\u9053\u4e86\u300d\u6536\u8d77\u3002 */
    val chatGptWelcome: Boolean = false,
    /** \u9000\u51fa\u767b\u5f55\u65f6 ChatGPT \u90a3\u8fb9\u6ca1\u786e\u8ba4\u6ce8\u9500(\u672c\u673a\u4ee4\u724c\u5df2\u6e05)\u3002 */
    val chatGptRevokeUnconfirmed: Boolean = false,
    /** \u5df2\u8fde\u63a5\u7684 Grok \u8ba2\u9605;\u6ca1\u6709\u8fd9\u5bb6\u65f6\u4e3a null\u3002 */
    val xaiAccount: SubscriptionAccount? = null,
    /** \u7528 OpenRouter \u8d26\u53f7\u6388\u6743\u8fde\u4e0a\u7684\u90a3\u4e00\u5bb6;\u6ca1\u6709\u65f6\u4e3a null\u3002 */
    val openRouterAccount: SubscriptionAccount? = null,
    /** xAI\u3001OpenRouter \u7684\u767b\u5f55\u8fdb\u5ea6\u3002 */
    val accountSignIn: AccountSignInUi = AccountSignInUi(),
    /** \u521a\u7528\u8d26\u53f7\u767b\u5f55\u6210\u529f\u7684\u670d\u52a1\u5546 id:\u754c\u9762\u6253\u5f00\u5b83\u7684\u8be6\u60c5\u9875(\u770b\u8d26\u53f7\u548c\u6a21\u578b\u3001\u8bbe\u4e3b\u6a21\u578b),\u6253\u5f00\u540e\u6e05\u6389\u3002 */
    val signedInProvider: String? = null,
    /**
     * \u5b58\u4e0b\u670d\u52a1\u5546\u65f6\u7684\u8bf4\u660e:\u8fd8\u6ca1\u6709\u4e3b\u6a21\u578b\u3001\u63a8\u8350\u7684\u90a3\u4e2a\u6ca1\u8bd5\u8c03\u7528\u901a\u8fc7(\u89c1 [ModelSetupViewModel.testAndSave]),
     * \u6216\u8fd9\u5bb6\u662f\u8df3\u8fc7\u6d4b\u8bd5\u5b58\u4e0b\u7684(\u89c1 [ModelSetupViewModel.saveWithoutTest])\u3002\u9009\u4e86\u4e3b\u6a21\u578b\u65f6\u6e05\u6389\u3002
     */
    val probeNote: String? = null,
    /** \u521a\u5b58\u4e0b\u3001\u63a8\u8350\u7684\u6a21\u578b\u6ca1\u8bd5\u901a\u8fc7\u7684\u670d\u52a1\u5546 id:\u754c\u9762\u7ed9\u300c\u9009\u4e3b\u6a21\u578b\u300d\u7684\u5165\u53e3;\u9009\u597d\u4e86\u6e05\u6389\u3002 */
    val pickToProbe: String? = null,
    /**
     * \u9009\u62e9\u9875\u3001\u300c\u7528\u4f5c\u300d\u9762\u677f\u4fdd\u5b58\u6a21\u578b\u7684\u8fdb\u5ea6,\u6309\u670d\u52a1\u5546 id\u3002\u8bbe\u4e3b\u6a21\u578b\u8981\u5148\u8bd5\u8c03\u7528(\u89c1 [ModelSetupViewModel.pick]),
     * \u8fd9\u65f6\u662f [ListState.Running];\u6ca1\u901a\u8fc7\u662f [ListState.Failed]\u3002
     */
    val manualPick: Map<String, ListState> = emptyMap(),
    /** \u670d\u52a1\u5546\u9875\u7684\u6d4b\u8bd5\u8fdb\u5ea6\uff0c\u6309\u670d\u52a1\u5546 id \u548c\u6a21\u578b\u540d\u3002 */
    val retest: Map<Pair<String, String>, ListState> = emptyMap(),
    /** \u8bed\u97f3\u8f6c\u6587\u5b57\u73b0\u5728\u7684\u9009\u62e9,\u548c\u8fd9\u53f0\u624b\u673a\u81ea\u5e26\u8bc6\u522b\u7684\u80fd\u529b(\u7ed9\u7528\u9014\u5361\u7247\u548c\u9009\u62e9\u9875\u7528)\u3002 */
    val speech: SpeechChoice = SpeechChoice.Auto,
    val systemSpeech: SystemCapability = SystemCapability(available = false, onDevice = false),
    /** \u8fc1\u79fb\u540e\u7684\u8bed\u97f3\u76ee\u5f55;null \u8868\u793a\u4ecd\u8d70\u65e7\u8bbe\u7f6e\u3002 */
    val sttCatalog: VoiceCatalogSnapshot? = null,
    /** \u6b63\u5728\u62ff\u4e00\u5c0f\u6bb5\u5f55\u97f3\u8bd5\u8f6c\u7684\u670d\u52a1\u5546 id;\u6ca1\u6709\u65f6\u4e3a null\u3002 */
    val speechTesting: String? = null,
) {
    /** \u8fd8\u6ca1\u6709\u670d\u52a1\u5546\u65f6\u8868\u5355\u603b\u662f\u5c55\u5f00\u3002 */
    val showForm: Boolean get() = formOpen || providers.isEmpty()

    /** \u9009\u597d\u4e86\u4e3b\u6a21\u578b\u5c31\u80fd\u300c\u4e0b\u4e00\u6b65\u300d\u3002 */
    val canNext: Boolean get() = roles.hasMain

    /** \u8fd9\u4e2a\u7528\u9014\u5b9e\u9645\u7528\u7684\u914d\u7f6e(\u300c\u7528\u4e3b\u6a21\u578b\u300d\u65f6\u662f\u4e3b\u6a21\u578b\u7684;\u7ec4\u65f6\u662f\u6392\u5728\u6700\u524d\u7684\u542f\u7528\u6210\u5458)\u3002 */
    fun configFor(role: ModelRole): ProviderConfig? =
        (roles.resolveConfig(role) ?: groups.firstOrNull { it.id == roles.resolveGroup(role) }?.enabledMembers?.firstOrNull()?.configId)
            ?.let { id -> configs.firstOrNull { it.id == id } }

    /** \u914d\u7f6e id \u5bf9\u5e94\u7684\u914d\u7f6e;\u7ec4\u91cc\u7684\u6210\u5458\u3001\u9009\u62e9\u9875\u90fd\u7528\u5b83\u3002 */
    fun configOf(id: String): ProviderConfig? = configs.firstOrNull { it.id == id }

    /** \u7ec4\u80fd\u4e0d\u80fd\u7528\u4e8e\u8fd9\u4e2a\u7528\u9014(\u4e3b\u6a21\u578b\u8981\u6c42\u5168\u5458\u652f\u6301\u5de5\u5177,\u770b\u56fe\u8981\u6c42\u81f3\u5c11\u4e00\u4e2a\u80fd\u770b\u56fe)\u3002 */
    fun usable(group: ModelGroup, role: ModelRole): Boolean =
        group.usableFor(role) { id -> configOf(id)?.capabilities }

    fun providerOf(cfg: ProviderConfig): Provider? = providers.firstOrNull { it.id == cfg.providerId }

    /** \u5bf9\u8bdd\u7528\u9014\u53ef\u9009\u7684\u6a21\u578b\u3002\u670d\u52a1\u5546\u8be6\u60c5\u540c\u65f6\u663e\u793a TTS \u6a21\u578b\u3002 */
    fun options(p: Provider): List<ModelOption> = ModelOptions.ofProvider(p, configs)

    /** \u4e00\u4e2a\u670d\u52a1\u5546\u7684\u5168\u90e8\u6a21\u578b,\u5728\u7528\u7684\u6392\u524d\u9762,\u5176\u4f59\u4fdd\u6301\u539f\u6765\u7684\u987a\u5e8f\u3002 */
    fun sortedOptions(p: Provider): List<ModelOption> = ModelOptions.ofProvider(p, configs, includeTts = true)
        .sortedBy { if (rolesOf(p.id, it.id).isNotEmpty()) 0 else 1 }

    /** \u5b9e\u9645\u5728\u7528\u8fd9\u4e2a\u6a21\u578b\u7684\u7528\u9014(\u542b\u300c\u7528\u4e3b\u6a21\u578b\u300d\u8ddf\u8fc7\u6765\u7684),\u6309\u4e3b\u6a21\u578b\u3001\u770b\u56fe\u3001\u8f7b\u91cf\u7684\u987a\u5e8f\u3002 */
    fun rolesOf(providerId: String, model: String): List<ModelRole> =
        ModelRole.entries.filter { role -> configFor(role)?.let { it.providerId == providerId && it.model == model } == true }

    /** \u5b9e\u9645\u5728\u7528\u8fd9\u4e2a\u670d\u52a1\u5546\u7684\u7528\u9014\u3002 */
    fun rolesOf(p: Provider): List<ModelRole> = ModelRole.entries.filter { configFor(it)?.providerId == p.id }

    /** \u8fd9\u5bb6\u6b63\u5728\u4f7f\u7528\u7684\u5bf9\u8bdd\u6a21\u578b\uff0c\u5305\u62ec\u5404\u7528\u9014\u7684\u5907\u63f4\u3002 */
    fun usedChatModels(p: Provider): List<String> =
        roles.referenced.mapNotNull { id -> configs.firstOrNull { it.id == id && it.providerId == p.id }?.model }
            .distinct().filter { it.isNotBlank() }

    /** \u5728\u7528\u3001\u6ca1\u6709\u6a21\u578b\u5217\u8868\u4e14\u672a\u9a8c\u8bc1\u7684\u624b\u586b\u6a21\u578b\u3002 */
    fun unverified(p: Provider): List<String> = usedChatModels(p).filter(p::untested)

    /**
     * \u8fd9\u5bb6\u662f\u8df3\u8fc7\u6d4b\u8bd5\u76f4\u63a5\u5b58\u4e0b\u7684(\u89c1 [ModelSetupViewModel.saveWithoutTest]):\u65e2\u6ca1\u5217\u8fc7\u6a21\u578b\u3001\u4e5f\u6ca1\u6709\u4e00\u4e2a\u6a21\u578b\u8bd5\u901a\u8fc7\u8fc7\u3002
     * \u670d\u52a1\u5546\u9875\u636e\u6b64\u8bf4\u300c\u8fd8\u6ca1\u6d4b\u8fc7\u300d,\u800c\u4e0d\u662f\u7b3c\u7edf\u7684\u300c\u4e0d\u63d0\u4f9b\u6a21\u578b\u5217\u8868\u300d——\u540e\u8005\u5bf9\u5b83\u662f\u9519\u7684\u3002
     * \u4e4b\u540e\u5217\u8fc7\u4e00\u6b21\u6a21\u578b\u3001\u6216\u8bd5\u901a\u8fc7\u4e00\u6b21\u5c31\u4e0d\u7b97(\u89c1 [ProviderStore.rememberModels]\u3001[ProviderStore.markVerified])\u3002
     */
    fun untested(p: Provider): Boolean = p.savedUntested

    /** \u7528\u8d26\u53f7\u767b\u5f55\u7684\u8fd9\u4e00\u5bb6\u5df2\u7ecf\u9000\u51fa\u4e86\u767b\u5f55(ChatGPT\u3001xAI \u7684\u4ee4\u724c\u6e05\u4e86,OpenRouter \u7684 Key \u5220\u4e86)\u3002 */
    fun signedOut(p: Provider): Boolean = when {
        p.kind == ProviderConfig.Kind.ChatGpt -> chatGptAccount?.signedIn != true
        p.kind == ProviderConfig.Kind.Xai -> xaiAccount?.signedIn != true
        p.signIn != null -> p.id !in keyed
        else -> false
    }

    /** \u8fd9\u4e2a\u7528\u9014\u660e\u786e\u9009\u7684\u662f\u4e0d\u662f\u8fd9\u4e2a\u6a21\u578b(\u300c\u7528\u4e3b\u6a21\u578b\u300d\u4e0d\u7b97)\u3002 */
    fun picked(role: ModelRole, providerId: String, model: String): Boolean {
        val id = (roles[role] as? RoleChoice.Model)?.configId ?: return false
        return configs.firstOrNull { it.id == id }?.let { it.providerId == providerId && it.model == model } == true
    }
}
