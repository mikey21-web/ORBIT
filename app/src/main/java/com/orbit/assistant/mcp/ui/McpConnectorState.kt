package com.orbit.assistant.mcp.ui

import com.orbit.assistant.core.cap.mcp.McpCatalog
import com.orbit.assistant.core.cap.mcp.McpPreset
import com.orbit.assistant.settings.McpServerConfig
import com.orbit.assistant.settings.McpServerStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** \u5f15\u5bfc\u5f0f\u63a5\u5165\u7684\u8fde\u63a5\u9636\u6bb5\u3002\u76ee\u5f55\u6d4f\u89c8\u4e0e\u8fde\u63a5\u7f16\u6392\u7684\u72b6\u6001\u673a,UI \u53ea\u8bfb\u8fd9\u4efd\u72b6\u6001\u3001\u4e0d\u81ea\u884c\u62fc\u88c5 URL/header/argv\u3002 */
sealed interface McpConnectStage {
    /** \u6b63\u5728\u6d4f\u89c8\u76ee\u5f55(\u6216\u672a\u6253\u5f00\u4efb\u4f55\u9884\u8bbe)\u3002 */
    data object Browsing : McpConnectStage

    /** \u5df2\u6253\u5f00\u67d0\u4e2a\u9884\u8bbe:\u586b\u5b57\u6bb5 / \u6388\u6743 / \u786e\u8ba4 stdio \u5305 / \u7b49\u5f85\u8fde\u63a5\u3002 */
    data class Form(
        val preset: McpPreset,
        val values: Map<String, String>,
        val secretValues: Map<String, String>,
        val connecting: Boolean,
        val needsPackageConsent: Boolean,
        val error: String?,
    ) : McpConnectStage

    /** \u8fde\u63a5\u6210\u529f\u5e76\u542f\u7528;tools \u6765\u81ea\u771f\u5b9e\u5de5\u5177\u76ee\u5f55\u3002 */
    data class Connected(val config: McpServerConfig, val tools: List<String>) : McpConnectStage
}

/**
 * \u628a\u76ee\u5f55\u9884\u8bbe\u7f16\u6392\u6210\u73b0\u6709 [McpServerStore] \u7684\u8fde\u63a5\u8def\u5f84:\u586b\u5b57\u6bb5 →(\u5fc5\u8981\u65f6\u6388\u6743/\u786e\u8ba4\u5305)→ \u8fde\u63a5\u5e76\u8bfb\u53d6\u5de5\u5177\u3002
 * \u79d8\u5bc6\u53ea\u7ecf store \u7684\u52a0\u5bc6\u5b58\u50a8,\u4e0d\u8fdb\u8fd9\u4efd\u72b6\u6001\u4e4b\u5916\u7684\u4efb\u4f55\u65e5\u5fd7\u6216\u666e\u901a\u914d\u7f6e\u3002
 */
class McpConnectorState(
    private val store: McpServerStore,
    private val catalog: McpCatalog,
    private val scope: CoroutineScope,
) {
    private val _stage = MutableStateFlow<McpConnectStage>(McpConnectStage.Browsing)
    val stage: StateFlow<McpConnectStage> = _stage.asStateFlow()

    /** \u8fdb\u884c\u4e2d\u7684\u8fde\u63a5/\u6388\u6743\u4efb\u52a1;\u6d4b\u8bd5\u7528 join \u7b49\u5f85\u843d\u5b9a,UI \u7528 [cancel] \u4e2d\u6b62\u3002 */
    internal var inFlight: Job? = null
        private set

    /** \u6253\u5f00\u9884\u8bbe,\u53ea\u5448\u73b0\u8be5\u9884\u8bbe\u58f0\u660e\u7684\u5b57\u6bb5;stdio \u542b\u5305\u4e14\u5c1a\u672a\u786e\u8ba4\u65f6\u8fdb\u5165\u5f85\u786e\u8ba4\u3002\u91cd\u65b0\u6253\u5f00\u540c\u4e00\u9884\u8bbe\u4fdd\u7559\u672a\u63d0\u4ea4\u7684\u975e\u79d8\u5bc6\u8349\u7a3f,\u79d8\u5bc6\u8349\u7a3f\u4e22\u5f03\u3002 */
    fun openPreset(id: String) {
        cancel()
        val preset = catalog.presets.find { it.id == id } ?: return
        val needsConsent = preset.packageSpec?.let { !store.packageAccepted(it) } == true
        val existing = _stage.value as? McpConnectStage.Form
        _stage.value = if (existing?.preset?.id == id) {
            existing.copy(connecting = false, error = null, needsPackageConsent = needsConsent, secretValues = emptyMap())
        } else {
            McpConnectStage.Form(
                preset = preset,
                values = emptyMap(),
                secretValues = emptyMap(),
                connecting = false,
                needsPackageConsent = needsConsent,
                error = null,
            )
        }
    }

    /** \u66f4\u65b0\u5b57\u6bb5:\u79d8\u5bc6\u5b57\u6bb5\u4e0e\u666e\u901a\u5b57\u6bb5\u5206\u5f00\u5b58\u653e,\u79d8\u5bc6\u6c38\u4e0d\u8fdb\u5165\u666e\u901a\u914d\u7f6e\u3002 */
    fun updateField(id: String, value: String) {
        val form = _stage.value as? McpConnectStage.Form ?: return
        val isSecret = form.preset.fields.any { it.id == id && it.secret }
        _stage.value = if (isSecret) {
            form.copy(secretValues = form.secretValues + (id to value))
        } else {
            form.copy(values = form.values + (id to value))
        }
    }

    /** \u786e\u8ba4 stdio \u5305(\u540d + \u7cbe\u786e\u7248\u672c + \u6765\u6e90)\u540e\u7ee7\u7eed\u8fde\u63a5\u3002 */
    fun confirmPackage() {
        val form = _stage.value as? McpConnectStage.Form ?: return
        form.preset.packageSpec?.let { store.acceptPackage(it) }
        connect()
    }

    /** \u65e0\u8ba4\u8bc1 / API Key / stdio(\u5df2\u786e\u8ba4\u5305)\u7684\u8fde\u63a5\u5165\u53e3\u3002OAuth \u7528 [authorize]\u3002 */
    fun connect() {
        val form = _stage.value as? McpConnectStage.Form ?: return
        val preset = form.preset
        val spec = preset.packageSpec
        if (spec != null && !store.packageAccepted(spec)) {
            _stage.value = form.copy(needsPackageConsent = true, error = null)
            return
        }
        launch(form) {
            store.connectPreset(preset.id, form.values, form.secretValues).fold(
                onSuccess = { result ->
                    store.presetConfig(preset.id, form.values).fold(
                        onSuccess = { config -> McpConnectStage.Connected(config, result.tools) },
                        onFailure = { form.copy(connecting = false, error = it.message) },
                    )
                },
                onFailure = { form.copy(connecting = false, error = it.message) },
            )
        }
    }

    /** OAuth:\u4fdd\u5b58\u914d\u7f6e\u540e\u8d70\u73b0\u6709\u53d1\u73b0/\u6ce8\u518c/PKCE \u6d41\u7a0b;\u56de\u8c03\u62ff\u5230\u4ee4\u724c\u540e\u81ea\u52a8\u8bfb\u53d6\u5de5\u5177\u76ee\u5f55\u3002\u91cd\u8bd5/\u91cd\u65b0\u6388\u6743\u590d\u7528\u540c\u4e00 config id,\u4e0d\u4ea7\u751f\u91cd\u590d\u6761\u76ee\u3002 */
    fun authorize(openBrowser: (String) -> Unit) {
        val form = _stage.value as? McpConnectStage.Form ?: return
        val preset = form.preset
        launch(form) {
            val config = store.presetConfig(preset.id, form.values).getOrElse {
                return@launch form.copy(connecting = false, error = it.message)
            }
            val saved = store.savePreset(config).getOrElse {
                return@launch form.copy(connecting = false, error = it.message)
            }
            store.authorize(saved, openBrowser).getOrElse {
                store.setEnabled(saved.id, false)
                return@launch form.copy(connecting = false, error = it.message)
            }
            store.test(saved).fold(
                onSuccess = { McpConnectStage.Connected(saved, it.tools) },
                onFailure = {
                    store.setEnabled(saved.id, false)
                    form.copy(connecting = false, error = it.message)
                },
            )
        }
    }

    /** \u5931\u8d25\u540e\u91cd\u8bd5:\u8d70\u539f\u9884\u8bbe\u7684\u5f53\u524d\u5b57\u6bb5\u4e0e\u5df2\u786e\u8ba4\u72b6\u6001\u3002 */
    fun retry() = connect()

    /**
     * \u53ea\u66ff\u6362 [secrets] \u4e2d\u975e\u7a7a\u5b57\u6bb5\u7684\u79d8\u5bc6;\u7a7a\u503c\u4fdd\u7559\u539f\u79d8\u5bc6\u3002\u53ea\u5199\u52a0\u5bc6\u5b58\u50a8,\u4e0d\u8fdb\u666e\u901a\u914d\u7f6e\u3002
     * \u672a\u5728\u9884\u8bbe\u5feb\u7167\u91cc\u58f0\u660e\u7684\u5b57\u6bb5\u88ab\u5ffd\u7565,\u9632\u6b62\u628a\u4efb\u610f\u952e\u5199\u6210\u79d8\u5bc6\u3002
     */
    fun replaceSecrets(config: McpServerConfig, secrets: Map<String, String>) {
        val declared = config.presetSnapshot?.fields?.filter { it.secret }?.map { it.id }?.toSet()
        secrets.forEach { (fieldId, value) ->
            if (value.isNotBlank() && (declared == null || fieldId in declared)) {
                store.setSecret(config.id, fieldId, value)
            }
        }
    }

    /** \u53d6\u6d88\u8fdb\u884c\u4e2d\u7684\u8fde\u63a5/\u4e0b\u8f7d;\u8349\u7a3f(\u975e\u79d8\u5bc6\u8f93\u5165)\u4fdd\u7559\u5728 Form \u91cc\u3002 */
    fun cancel() {
        inFlight?.cancel()
        inFlight = null
        val form = _stage.value as? McpConnectStage.Form ?: return
        if (form.connecting) _stage.value = form.copy(connecting = false)
    }

    /** \u8fd4\u56de\u76ee\u5f55\u6d4f\u89c8\u3002 */
    fun close() {
        cancel()
        _stage.value = McpConnectStage.Browsing
    }

    private fun launch(form: McpConnectStage.Form, block: suspend () -> McpConnectStage) {
        inFlight = scope.launch {
            _stage.value = form.copy(connecting = true, error = null)
            val result = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // \u7f3a\u5931\u5fc5\u586b\u5b57\u6bb5\u7b49\u9884\u68c0\u9519\u8bef\u4e5f\u4ee5\u5931\u8d25\u6001\u5448\u73b0,\u4e0d\u5192\u6ce1\u5d29\u6e83\u3002
                form.copy(connecting = false, error = e.message ?: e.javaClass.simpleName)
            }
            _stage.value = if (result is McpConnectStage.Form) {
                // \u8fde\u63a5\u671f\u95f4\u5b57\u6bb5\u4ecd\u53ef\u7f16\u8f91;\u843d\u5b9a\u65f6\u628a\u5f53\u524d\u8349\u7a3f(\u975e\u79d8\u5bc6\u503c + \u79d8\u5bc6\u503c + \u5305\u786e\u8ba4\u6001)\u5e26\u56de\u6765,\u522b\u7528\u70b9\u51fb\u77ac\u95f4\u7684\u65e7\u5feb\u7167\u8986\u76d6\u7f16\u8f91\u3002
                val current = _stage.value as? McpConnectStage.Form
                result.copy(
                    values = current?.values ?: result.values,
                    secretValues = current?.secretValues ?: result.secretValues,
                    needsPackageConsent = current?.needsPackageConsent ?: result.needsPackageConsent,
                )
            } else {
                result
            }
        }
    }
}
