package com.orbit.assistant.settings.ui.models

import com.orbit.assistant.R
import com.orbit.assistant.core.model.ApiKeyText
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.KeyPoolManager
import com.orbit.assistant.core.model.ListFailure
import com.orbit.assistant.core.model.ModelEndpoint
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.ModelListResult
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.settings.ModelOptions
import com.orbit.assistant.settings.ProbeResult
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.settings.ProviderConfig
import com.orbit.assistant.settings.ProviderPresets
import com.orbit.assistant.settings.connect
import com.orbit.assistant.settings.isMainModel
import com.orbit.assistant.settings.listModels
import com.orbit.assistant.settings.markTyped
import com.orbit.assistant.settings.markVerified
import com.orbit.assistant.settings.probe
import com.orbit.assistant.settings.providerKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import com.orbit.assistant.settings.ui.models.ModelSetupViewModel.ProbeOutcome
import com.orbit.assistant.settings.ui.models.ModelSetupViewModel.Companion.PROBE_TIMEOUT_MS
import com.orbit.assistant.settings.ui.models.ModelSetupViewModel.Companion.MAX_NAME

// \u6a21\u578b\u8bbe\u7f6e:\u6dfb\u52a0\u670d\u52a1\u5546\u8868\u5355\u3001\u6d4b\u8bd5\u4fdd\u5b58\u4e0e\u6a21\u578b\u63a2\u6d4b
fun ModelSetupViewModel.openForm() = _state.update { it.copy(formOpen = true) }

fun ModelSetupViewModel.closeForm() {
    testJob?.cancel()
    _state.update { it.copy(formOpen = false, form = AddForm.of(ProviderPresets.all.first())) }
}

fun ModelSetupViewModel.selectPreset(label: String) {
    val p = AddForm.presetFor(label)
    if (p.label == _state.value.form.preset) return
    val form = _state.value.form
    edit { AddForm.of(p).copy(apiKey = form.apiKey, keyNotice = form.keyNotice) }
}

// \u6362\u4e86\u63a5\u53e3\u7c7b\u578b\u6216\u5730\u5740,\u4e0a\u6b21\u300c\u6ca1\u5217\u51fa\u6a21\u578b\u300d\u5c31\u4e0d\u4f5c\u6570\u4e86,\u8981\u91cd\u65b0\u5217
fun ModelSetupViewModel.setKind(kind: ProviderConfig.Kind) = edit { it.copy(kind = kind, noList = false) }

fun ModelSetupViewModel.setBaseUrl(url: String) = edit { it.copy(baseUrl = url, noList = false) }

fun ModelSetupViewModel.setAccountId(input: String) {
    val trimmed = input.trim()
    val accountId = when {
        trimmed.contains("/accounts/") -> trimmed.substringAfter("/accounts/").substringBefore("/").trim()
        trimmed.contains("dash.cloudflare.com/") -> trimmed.substringAfter("dash.cloudflare.com/").substringBefore("/").trim()
        else -> trimmed
    }
    val newUrl = if (accountId.isBlank()) {
        "https://api.cloudflare.com/client/v4/accounts/{account_id}/ai/v1"
    } else {
        "https://api.cloudflare.com/client/v4/accounts/$accountId/ai/v1"
    }
    setBaseUrl(newUrl)
}

/** \u7c98\u8d34\u6216\u9010\u5b57\u6539 Key:\u53bb\u6389\u96f6\u5bbd;\u6362\u884c\u548c\u5176\u5b83\u653e\u4e0d\u8fdb\u8bf7\u6c42\u5934\u7684\u5b57\u7b26\u539f\u6837\u7559\u4e0b\u5e76\u7acb\u523b\u6807\u51fa\u6765\u3002 */
fun ModelSetupViewModel.setApiKey(key: String) {
    val accepted = ApiKeyText.accept(key)
    edit { it.copy(apiKey = accepted.text, keyNotice = accepted.notice) }
}

fun ModelSetupViewModel.setModel(model: String) = edit { it.copy(model = model) }

/** \u300c\u624b\u52a8\u586b\u5199\u6a21\u578b\u540d\u300d:\u6253\u5f00\u65f6\u663e\u793a\u6a21\u578b\u540d\u4e00\u680f;\u6536\u8d77\u65f6\u6e05\u6389\u586b\u7684(\u6ca1\u5217\u51fa\u6a21\u578b\u65f6\u90a3\u4e00\u680f\u4e00\u76f4\u5728)\u3002 */
fun ModelSetupViewModel.setManual(on: Boolean) = edit { it.copy(manual = on, model = if (on || it.noList) it.model else "") }

// \u6309\u5b57\u7b26(\u7801\u70b9)\u622a,\u4e0d\u628a emoji \u622a\u6210\u534a\u4e2a
fun ModelSetupViewModel.setName(name: String) = edit {
    val n = name.codePointCount(0, name.length)
    it.copy(name = if (n <= MAX_NAME) name else name.substring(0, name.offsetByCodePoints(0, MAX_NAME)))
}

fun ModelSetupViewModel.setNickname(nickname: String) = edit { it.copy(nickname = nicknameInput(nickname)) }

/** \u8f93\u5165\u5907\u6ce8\u65f6\u6309\u5b57\u7b26(\u7801\u70b9)\u622a\u5230 [Provider.MAX_NICKNAME];\u9996\u5c3e\u7a7a\u767d\u5b58\u7684\u65f6\u5019\u624d\u53bb(\u89c1 [Provider.cleanNickname])\u3002 */
internal fun nicknameInput(text: String): String {
    val n = text.codePointCount(0, text.length)
    return if (n <= Provider.MAX_NICKNAME) text else text.substring(0, text.offsetByCodePoints(0, Provider.MAX_NICKNAME))
}

/** \u8fde\u63a5\u4fe1\u606f\u53d8\u4e86:\u8fdb\u884c\u4e2d\u7684\u6d4b\u8bd5\u548c\u4e0a\u6b21\u7684\u5931\u8d25\u539f\u56e0\u4f5c\u5e9f\u3002 */
internal fun ModelSetupViewModel.edit(change: (AddForm) -> AddForm) {
    testJob?.cancel()
    _state.update { it.copy(form = change(it.form).copy(test = ListState.Idle)) }
}

/**
 * \u6d4b\u8bd5\u5e76\u4fdd\u5b58:\u5217\u5f97\u51fa\u6a21\u578b\u5c31\u5b58\u4e0b\u8fd9\u5bb6\u670d\u52a1\u5546\u548c\u5217\u8868(\u5217\u4e0d\u51fa\u65f6\u8bf7\u7528\u6237\u624b\u586b,\u6216 [saveWithoutTest] \u5148\u5b58\u4e0b)\u3002
 * \u5df2\u7ecf\u6709\u4e3b\u6a21\u578b\u65f6\u53ea\u5217\u6a21\u578b\u3001\u4e0d\u53d1\u5bf9\u8bdd\u8bf7\u6c42\u3002\u8fd8\u6ca1\u6709\u4e3b\u6a21\u578b\u65f6(\u9996\u6b21\u4e0a\u624b\u3001\u7b2c\u4e00\u5bb6)\u6311\u4e00\u4e2a\u5019\u9009:\u624b\u586b\u4e86\u6a21\u578b\u540d\u7684\u7528\u5b83,
 * \u5426\u5219\u6309 [ModelOptions.defaultMain],\u518d\u4e0d\u884c\u7528\u7b2c\u4e00\u4e2a\u5bf9\u8bdd\u6a21\u578b(\u6807\u4e3a TTS \u7684\u4e0d\u7b97);\u8ba9\u5b83\u8c03\u7528\u4e00\u6b21\u5de5\u5177(\u89c1 [verifyMain]),
 * \u901a\u4e86\u5f53\u4e3b\u6a21\u578b;\u6ca1\u901a\u8fc7\u670d\u52a1\u5546\u7167\u6837\u5b58\u4e0b\u3001\u4e0d\u5b9a\u4e3b\u6a21\u578b,\u8bf4\u660e\u539f\u56e0\u5e76\u7ed9\u300c\u9009\u4e3b\u6a21\u578b\u300d\u7684\u5165\u53e3([ModelSetupUi.pickToProbe])\u3002
 */
fun ModelSetupViewModel.testAndSave() {
    val f = _state.value.form
    if (!f.canTest) return
    val key = headerKey(f.apiKey) ?: return rejectKey()
    testJob?.cancel()
    _state.update { it.copy(form = it.form.copy(test = ListState.Running), probeNote = null, pickToProbe = null) }
    testJob = scope.launch {
        val baseUrl = f.baseUrl.trim()
        val typed = f.typedModel
        val models = when (val r = listSafely { store.listModels(f.kind, baseUrl, key.ifEmpty { null }, f.sessionHeader) }) {
            is ModelListResult.Ok -> r.models
            is ModelListResult.Failed -> {
                if (r.reason != ListFailure.NotSupported) {
                    _state.update { it.copy(form = it.form.copy(test = ListState.Failed(listMessage(r)), manual = true)) }
                    return@launch
                }
                emptyList()
            }
        }
        if (models.isEmpty()) {
            _state.update { it.copy(form = it.form.copy(test = ListState.Idle, noList = true)) }
            return@launch
        }
        val saved = try {
            withContext(io) {
                store.connect(
                    f.providerName, f.kind, baseUrl, key, models, f.sessionHeader,
                    typed = setOfNotNull(typed.takeIf { it.isNotEmpty() && models.none { model -> model.id == it } }),
                    nickname = f.nickname,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(form = it.form.copy(test = ListState.Failed(listFailureText(e)))) }
            return@launch
        }
        var note: String? = null
        if (!store.roles.value.hasMain) {
            val options = ModelOptions.ofProvider(saved, store.list())
            // \u624b\u586b\u7684\u662f\u5217\u8868\u91cc\u5199\u660e Orbit \u8c03\u4e0d\u4e86\u7684(\u4e0d\u5728 options \u91cc)\u5c31\u4e0d\u8bd5\u5b83
            val candidate = typed.takeIf { t -> t.isNotBlank() && (models.none { it.id == t } || options.any { it.id == t }) }
                ?: ModelOptions.defaultMain(options, f.familyTokens) ?: options.firstOrNull()?.id
            if (candidate != null) {
                val problem = verifyMain(saved, candidate)
                if (problem == null) {
                    withContext(io) { store.provider(saved.id)?.let { use(ModelRole.Main, it, candidate, options) } }
                } else {
                    note = tr(R.string.model_saved_no_main, problem)
                }
            }
        }
        _state.update {
            snapshot(it.copy(
                form = AddForm.of(ProviderPresets.all.first()), formOpen = false,
                probeNote = note, pickToProbe = saved.id.takeIf { note != null },
            ))
        }
    }
}

/**
 * \u4e0d\u6d4b\u8bd5,\u76f4\u63a5\u4fdd\u5b58:\u53ea\u6309\u586b\u7684\u63a5\u53e3\u7c7b\u578b\u3001\u5730\u5740\u548c Key \u5b58\u4e0b\u8fd9\u5bb6\u670d\u52a1\u5546,\u4e0d\u5217\u6a21\u578b\u3001\u4e0d\u8bd5\u8c03\u7528(\u89c1 [AddForm.canSaveUntested])\u3002
 * \u5b58\u4e0b\u7684\u8fd9\u5bb6\u5e26\u7740 [Provider.savedUntested]\uff0c\u670d\u52a1\u5546\u9875\u63d0\u4f9b\u5237\u65b0\u76ee\u5f55\u7684\u5165\u53e3\u3002
 *
 * \u624b\u586b\u4e86\u6a21\u578b\u540d([AddForm.typedModel])\u65f6,\u53ea\u628a\u5b83\u8bb0\u4e3a\u624b\u586b——\u5217\u8868\u91cc\u6ca1\u6709\u5b83\u3001\u6216\u8fd9\u5bb6\u5217\u4e0d\u51fa\u6a21\u578b,\u5237\u65b0\u5217\u8868\u4e5f\u4e0d\u4f1a\u4e22\u3002
 *
 * \u5217\u8868\u53c2\u6570\u7ed9\u7684\u662f\u7a7a\u5217\u8868(\u300c\u5217\u8fc7\u4f46\u4e00\u4e2a\u4e5f\u6ca1\u6709\u300d)\u800c\u4e0d\u662f null:\u8fd9\u6837\u300c\u6ca1\u5217\u51fa\u6a21\u578b\u300d\u8fd9\u4ef6\u4e8b\u548c [Provider.savedUntested]
 * \u4e00\u8d77\u628a\u4e24\u79cd\u60c5\u5f62\u5206\u6e05\u695a\u4e86——\u771f\u7684\u6ca1\u6709\u5217\u8868,\u8fd8\u662f\u8fd9\u6b21\u6ca1\u53bb\u5217\u3002
 */
fun ModelSetupViewModel.saveWithoutTest() {
    val f = _state.value.form
    if (!f.canSaveUntested) return
    val key = headerKey(f.apiKey) ?: return rejectKey()
    testJob?.cancel()
    _state.update { it.copy(form = it.form.copy(test = ListState.Running), probeNote = null, pickToProbe = null) }
    testJob = scope.launch {
        val baseUrl = f.baseUrl.trim()
        val typed = f.typedModel
        try {
            withContext(io) {
                store.connect(
                    f.providerName, f.kind, baseUrl, key.ifEmpty { null }, emptyList(), f.sessionHeader, untested = true,
                    nickname = f.nickname,
                ).also { p -> if (typed.isNotEmpty()) store.markTyped(p.id, typed) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(form = it.form.copy(test = ListState.Failed(listFailureText(e)))) }
            return@launch
        }
        _state.update {
            snapshot(it.copy(
                form = AddForm.of(ProviderPresets.all.first()), formOpen = false,
                probeNote = tr(R.string.model_saved_untested, f.providerName),
            ))
        }
    }
}

/**
 * \u62ff\u53bb\u653e\u8fdb\u8bf7\u6c42\u5934\u7684 Key:\u518d\u6536\u4e00\u6b21(\u96f6\u5bbd\u53bb\u6389),\u9996\u5c3e\u7a7a\u767d\u53bb\u6389\u3002\u6362\u884c\u7b97\u653e\u4e0d\u8fdb\u5934\u3002
 * \u8fd8\u542b\u6709\u653e\u4e0d\u8fdb\u5934\u7684\u5b57\u7b26\u65f6\u4e3a null,\u8c03\u7528\u65b9\u4e0d\u80fd\u53d1\u8bf7\u6c42\u3001\u4e5f\u4e0d\u80fd\u4fdd\u5b58\u3002
 */
internal fun ModelSetupViewModel.headerKey(raw: String): String? {
    val accepted = ApiKeyText.accept(raw)
    if (accepted.notice == ApiKeyText.Notice.IllegalCharacters) return null
    val key = accepted.text.trim()
    if (key.isEmpty()) return ""
    val parsed = KeyPoolManager.shared.parseKeys(key)
    return if (parsed.isNotEmpty() && parsed.all { ApiKeyText.isHeaderLegal(it) }) key else null
}

/** \u8868\u5355\u4e0a\u7684 Key \u653e\u4e0d\u8fdb\u8bf7\u6c42\u5934:\u6807\u7ea2,\u505c\u5728\u8868\u5355\u4e0a,\u4e0d\u53d1\u8bf7\u6c42\u3002 */
internal fun ModelSetupViewModel.rejectKey() {
    _state.update { it.copy(form = it.form.copy(keyNotice = ApiKeyText.Notice.IllegalCharacters, test = ListState.Idle)) }
}

/** \u5217\u6a21\u578b\u3002\u5934\u503c\u4ecd\u8ba9 OkHttp \u629b\u65f6\u6536\u6210\u5931\u8d25\u7ed3\u679c,\u4e0d\u8ba9\u5f02\u5e38\u9003\u51fa\u534f\u7a0b\u628a\u8fdb\u7a0b\u6253\u6389\u3002\u6d88\u606f\u91cc\u4e0d\u5e26\u5934\u7684\u539f\u6587\u3002 */
internal suspend fun ModelSetupViewModel.listSafely(block: suspend () -> ModelListResult): ModelListResult = try {
    withContext(io) { block() }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    listFailure(e)
}

internal fun ModelSetupViewModel.listFailure(e: Exception): ModelListResult.Failed = when (e) {
    is ModelError.IllegalHeader, is IllegalArgumentException -> ModelListResult.Failed(ListFailure.IllegalKey)
    else -> ModelListResult.Failed(ListFailure.of(e), e.message.orEmpty())
}

internal fun ModelSetupViewModel.listMessage(r: ModelListResult.Failed): String =
    if (r.reason == ListFailure.IllegalKey) tr(R.string.model_key_illegal_chars) else r.message

/** \u5217\u6a21\u578b\u4ee5\u5916\u7684\u5931\u8d25\u7ed9\u4eba\u770b\u7684\u4e00\u53e5\u3002\u5934\u503c\u4e0d\u5408\u6cd5\u65f6\u4e0d\u628a\u5f02\u5e38\u539f\u6587(\u53ef\u80fd\u542b Key)\u9732\u51fa\u53bb\u3002 */
internal fun ModelSetupViewModel.listFailureText(e: Exception): String = when (e) {
    is ModelError.IllegalHeader, is IllegalArgumentException -> tr(R.string.model_key_illegal_chars)
    else -> e.message.orEmpty()
}

/**
 * \u8ba9 [model] \u8c03\u7528\u4e00\u6b21\u5de5\u5177,\u548c\u771f\u5b9e\u4efb\u52a1\u8d70\u540c\u4e00\u6761\u5efa\u6a21\u578b\u7684\u8def(\u8bf7\u6c42\u5934\u3001\u4f1a\u8bdd\u53f7\u90fd\u4e00\u6837):Key \u4e0d\u5bf9\u3001\u5c11\u4e86\u670d\u52a1\u5546\u8981\u7684\u8bf7\u6c42\u5934\u3001
 * \u6a21\u578b\u540d\u4e0d\u5bf9\u3001\u6a21\u578b\u4e0d\u4f1a\u8c03\u7528\u5de5\u5177,\u8fd9\u91cc\u5c31\u9732\u51fa\u6765,\u4e0d\u7b49\u5230\u7b2c\u4e00\u4e2a\u4efb\u52a1\u3002\u8d85\u8fc7 [PROBE_TIMEOUT_MS] \u6ca1\u56de\u7b97\u5931\u8d25,\u670d\u52a1\u7aef\u7684\u62a5\u9519\u539f\u6837\u5e26\u4e0a;
 * \u627e\u4e0d\u5230\u6a21\u578b\u65f6\u8bf4\u660e\u662f\u54ea\u4e2a\uff0c\u4ee5\u53ca [exampleKind] \u8fd9\u4e00\u7c7b\u63a5\u53e3\u7684\u6a21\u578b\u540d\u793a\u4f8b\u3002
 */
internal suspend fun ModelSetupViewModel.probeModel(
    kind: ProviderConfig.Kind, baseUrl: String, key: String?, sessionHeader: String?,
    model: String, endpoint: ModelEndpoint?, caps: Capabilities, exampleKind: ProviderConfig.Kind,
    providerId: String = "",
): ProbeOutcome {
    val result = try {
        withContext(io) {
            withTimeout(PROBE_TIMEOUT_MS) {
                store.probe(kind, baseUrl, key, sessionHeader, model, endpoint, caps, providerId)
            }
        }
    } catch (e: TimeoutCancellationException) {
        return ProbeOutcome.Failed(tr(R.string.model_probe_timeout, model, (PROBE_TIMEOUT_MS / 1000).toInt()))
    }
    return when (result) {
        ProbeResult.ToolCalled -> ProbeOutcome.Passed
        ProbeResult.NoToolCall -> ProbeOutcome.NoToolCall(model)
        is ProbeResult.Failed -> when (val e = result.error) {
            is ModelError.ModelNotAvailable -> {
                val detail = e.detail.ifEmpty { e.message.orEmpty() }
                ProbeOutcome.Failed(tr(R.string.model_probe_not_available, model, detail))
            }
            is ModelError.ToolsUnsupported -> ProbeOutcome.Failed(tr(R.string.model_probe_no_tools_pick, model))
            is ModelError.ModelNotFound -> ProbeOutcome.Failed(
                tr(R.string.model_probe_not_found, model, ModelSetupCopy.modelExample(exampleKind)),
            )
            // \u4ee3\u7406\u90a3\u4e00\u6bb5\u7684\u95ee\u9898:\u8bf4\u662f\u4ee3\u7406,\u4e0d\u8bf4\u6210\u6a21\u578b\u6216\u670d\u52a1\u5546\u4e0d\u884c
            is ModelError.Proxy -> ProbeOutcome.Failed(tr(R.string.model_probe_failed, model, proxyReason(e)))
            is ModelError.IllegalHeader -> ProbeOutcome.Failed(tr(R.string.model_key_illegal_chars))
            else -> ProbeOutcome.Failed(tr(R.string.model_probe_failed, model, e.message.orEmpty()))
        }
    }
}

/**
 * \u5df2\u8fde\u4e0a\u7684\u670d\u52a1\u5546\u91cc\u8bd5\u8c03\u7528 [model]:\u7528\u5b58\u7740\u7684 Key\u3001\u8bf7\u6c42\u5934,\u80fd\u529b\u6309\u5df2\u6709\u7684\u914d\u7f6e\u6216\u9884\u8bbe\u3002
 */
internal suspend fun ModelSetupViewModel.probeSaved(p: Provider, model: String): ProbeOutcome {
    val stored = store.provider(p.id)
        ?: return ProbeOutcome.Failed(tr(R.string.model_probe_not_found, model, ModelSetupCopy.modelExample(p.kind)))
    val options = ModelOptions.ofProvider(stored, store.list())
    val caps = options.firstOrNull { it.id == model }?.capabilities ?: ModelOptions.baseOf(stored)
    val listed = stored.models?.firstOrNull { it.id == model }
    val example = ProviderPresets.forHost(stored.baseUrl)?.kind ?: stored.kind
    return probeModel(
        stored.kind, stored.baseUrl, store.providerKey(p.id), stored.sessionHeader, model, listed?.endpoint, caps, example,
        providerId = stored.id,
    )
}

/**
 * \u8bbe\u4e3b\u6a21\u578b\u524d\u7684\u628a\u5173:\u8ba9 [model] \u8c03\u7528\u4e00\u6b21\u5de5\u5177,\u53ea\u56de\u8bdd\u3001\u4e0d\u8c03\u7528\u5de5\u5177\u4e5f\u7b97\u6ca1\u901a\u8fc7(\u4e3b\u6a21\u578b\u8981\u4f1a\u8c03\u7528\u5de5\u5177)\u3002
 * [Provider.verifiedModels] \u53ea\u8bf4\u660e\u56de\u590d\u8fc7,\u4e0d\u4f5c\u4e3a\u8df3\u8fc7\u7684\u4f9d\u636e;\u5df2\u7ecf\u662f\u4e3b\u6a21\u578b\u4e0d\u518d\u6d4b\u3002
 * \u901a\u8fc7\u65f6\u8bb0\u4e3a\u6838\u5b9e\u8fc7\u3002\u8fd4\u56de\u6ca1\u901a\u8fc7\u7684\u539f\u56e0,\u901a\u8fc7\u4e3a null\u3002
 */
internal suspend fun ModelSetupViewModel.verifyMain(p: Provider, model: String): String? {
    // verifiedModels \u53ea\u8bf4\u660e\u56de\u590d\u8fc7(\u8f6c\u5199\u3001\u65e0\u5de5\u5177\u56de\u590d\u4e5f\u7b97),\u4e0d\u80fd\u8bc1\u660e\u4f1a\u8c03\u7528\u5de5\u5177;\u53ea\u6709\u5df2\u7ecf\u662f\u4e3b\u6a21\u578b\u7684\u4e0d\u518d\u6d4b
    if (store.isMainModel(p.id, model)) return null
    return when (val outcome = probeSaved(p, model)) {
        ProbeOutcome.Passed -> {
            withContext(io) { store.markVerified(p.id, model) }
            null
        }
        is ProbeOutcome.NoToolCall -> tr(R.string.model_probe_no_tools_pick, model)
        is ProbeOutcome.Failed -> outcome.message
    }
}

/**
 * \u9009\u62e9\u9875\u91cc\u624b\u586b\u7684\u6a21\u578b\u540d,\u770b\u56fe\u3001\u8f7b\u91cf\u548c\u5907\u63f4\u4e5f\u5148\u8bd5\u8c03\u7528\u8fd9\u4e00\u4e2a(\u4e3b\u6a21\u578b\u8d70 [verifyMain]):\u624b\u586b\u9519\u4e86\u8fd9\u91cc\u5c31\u9732\u51fa\u6765,\u4e0d\u7b49\u5230\u4efb\u52a1\u5931\u8d25\u3002
 * \u53ea\u56de\u8bdd\u3001\u4e0d\u8c03\u7528\u5de5\u5177\u4e5f\u7b97\u6ca1\u901a\u8fc7,\u770b\u56fe\u4f8b\u5916(\u770b\u56fe\u4e0d\u9760\u5de5\u5177)\u3002\u901a\u8fc7(\u542b\u53ea\u56de\u8bdd\u7684\u770b\u56fe)\u65f6\u8bb0\u4e3a\u6838\u5b9e\u8fc7\u3002\u8fd4\u56de\u6ca1\u901a\u8fc7\u7684\u539f\u56e0,\u901a\u8fc7\u4e3a null\u3002
 */
internal suspend fun ModelSetupViewModel.verifyTyped(p: Provider, model: String, role: ModelRole): String? =
    when (val outcome = probeSaved(p, model)) {
        ProbeOutcome.Passed -> {
            withContext(io) { store.markVerified(p.id, model) }
            null
        }
        is ProbeOutcome.NoToolCall -> if (role == ModelRole.Vision) {
            withContext(io) { store.markVerified(p.id, model) }
            null
        } else tr(R.string.model_probe_no_tools_pick, model)
        is ProbeOutcome.Failed -> outcome.message
    }
