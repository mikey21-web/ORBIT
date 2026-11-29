package com.orbit.assistant.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.orbit.assistant.ui.components.OrbitTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.core.search.WebSearchProvider
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.settings.GroundingStatus
import com.orbit.assistant.settings.WebSearchConfig
import com.orbit.assistant.settings.WebSearchEntry
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.OrbitDialog
import com.orbit.assistant.ui.components.OrbitSwitch
import com.orbit.assistant.ui.components.SelectChip
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

/** \u7f51\u9875\u641c\u7d22\u8bbe\u7f6e\u91cc\u8981\u7684\u6587\u5b57;\u4e0d\u78b0\u754c\u9762,\u5355\u6d4b\u76f4\u63a5\u6d4b\u3002 */
internal object WebSearchCopy {
    /** \u670d\u52a1\u5546\u5728\u754c\u9762\u4e0a\u7684\u540d\u5b57:\u54c1\u724c\u540d,\u4e0d\u7ffb\u8bd1\u3002 */
    fun name(p: WebSearchProvider): String = when (p) {
        WebSearchProvider.Google -> "Google Search"
        WebSearchProvider.You -> "You.com"
        WebSearchProvider.Jina -> "Jina"
        WebSearchProvider.Exa -> "Exa"
        WebSearchProvider.DeepSeek -> "DeepSeek"
        WebSearchProvider.SearXNG -> "SearXNG"
    }

    /** \u9009\u4e2d\u8fd9\u4e00\u5bb6\u65f6,\u670d\u52a1\u5546\u4e0b\u9762\u90a3\u4e00\u884c:\u5b83\u600e\u4e48\u7528\u3001\u8981\u586b\u4ec0\u4e48\u3002 */
    fun note(p: WebSearchProvider): String = tr(
        when (p) {
            WebSearchProvider.Google -> R.string.web_search_note_google
            WebSearchProvider.You -> R.string.web_search_note_you
            WebSearchProvider.Jina -> R.string.web_search_note_jina
            WebSearchProvider.Exa -> R.string.web_search_note_exa
            WebSearchProvider.DeepSeek -> R.string.web_search_note_deepseek
            WebSearchProvider.SearXNG -> R.string.web_search_note_searxng
        },
    )

    fun groundingUnavailableMessage(grounding: GroundingStatus): String =
        if (grounding.providerName.isNullOrBlank()) {
            tr(R.string.web_search_google_unavailable_none)
        } else {
            tr(R.string.web_search_google_unavailable_provider, grounding.providerName)
        }

    fun keyLabel(p: WebSearchProvider): String = tr(if (p.keyRequired) R.string.web_search_api_key_required else R.string.web_search_api_key)

    /** \u8981\u586b\u5730\u5740\u7684\u53ea\u6709 SearXNG:\u5b83\u7684\u5b9e\u4f8b\u5730\u5740\u3002 */
    fun endpointLabel(): String = tr(R.string.web_search_searxng_url)

    const val ENDPOINT_PLACEHOLDER = "https://searx.example.org"

    fun problem(
        p: WebSearchProvider,
        why: WebSearchProvider.Problem,
        grounding: GroundingStatus = GroundingStatus(),
    ): String = when (why) {
        WebSearchProvider.Problem.Endpoint -> tr(R.string.web_search_invalid_endpoint)
        WebSearchProvider.Problem.Key -> tr(R.string.web_search_missing_key, name(p))
        WebSearchProvider.Problem.UnsupportedProvider -> groundingUnavailableMessage(grounding)
    }

    /** \u6709\u5bc6\u94a5\u6846\u7684\u90a3\u51e0\u5bb6\u53bb\u54ea\u91cc\u62ff\u5bc6\u94a5(\u5b98\u65b9\u7684\u5bc6\u94a5\u9875);You.com \u4e0d\u586b\u4e5f\u80fd\u7528,\u586b\u4e86\u989d\u5ea6\u66f4\u9ad8\u3002 */
    fun keyPage(p: WebSearchProvider): String? = when (p) {
        WebSearchProvider.You -> "https://you.com/platform/api-keys"
        WebSearchProvider.Jina -> "https://jina.ai/?sui=apikey"
        WebSearchProvider.Exa -> "https://dashboard.exa.ai/api-keys"
        WebSearchProvider.DeepSeek -> "https://platform.deepseek.com/api_keys"
        else -> null
    }

    /** \u9ad8\u7ea7\u4e0e\u5176\u4ed6\u90a3\u4e00\u884c\u53f3\u8fb9:\u5f00\u7740\u65f6\u5199\u7528\u7684\u54ea\u4e00\u5bb6,\u5173\u7740\u5199\u300c\u5173\u95ed\u300d\u3002 */
    fun value(config: WebSearchConfig): String = when {
        !config.enabled -> tr(R.string.state_off)
        config.provider == WebSearchProvider.Google && !config.grounding.available ->
            tr(R.string.web_search_google_unavailable_value)
        else -> name(config.provider)
    }
}

/**
 * \u9ad8\u7ea7\u4e0e\u5176\u4ed6\u91cc\u7684\u7f51\u9875\u641c\u7d22\u8bbe\u7f6e;\u4ecd\u662f\u539f\u6709\u8bbe\u7f6e\u5c42\u7ea7\u4e2d\u7684\u4e00\u4e2a\u5bf9\u8bdd\u6846,\u4e0d\u589e\u52a0\u65b0\u9875\u9762\u3002
 * \u4e0a\u9762\u4e00\u6392\u670d\u52a1\u5546(\u548c\u8bc6\u522b\u8bed\u8a00\u4e00\u6837\u7684\u80f6\u56ca),\u4e0b\u9762\u53ea\u653e\u9009\u4e2d\u90a3\u4e00\u5bb6\u8981\u586b\u7684:\u6258\u7ba1\u7684\u51e0\u5bb6\u53ea\u6709\u5bc6\u94a5(Jina\u3001Exa \u5fc5\u586b),
 * SearXNG \u53ea\u6709\u5b9e\u4f8b\u5730\u5740\u3002
 * \u5404\u5bb6\u586b\u7684\u4e1c\u897f\u5206\u5f00\u8bb0\u7740,\u6765\u56de\u5207\u6362\u4e0d\u4f1a\u4e22\u3001\u4e5f\u4e0d\u4f1a\u4e32\u5230\u522b\u5bb6\u3002
 * \u6ca1\u586b\u597d\u65f6\u300c\u4fdd\u5b58\u300d\u7167\u6837\u80fd\u70b9:\u70b9\u4e86\u4e0d\u4fdd\u5b58,\u628a\u8981\u586b\u7684\u90a3\u4e00\u680f\u6807\u7ea2\u3001\u5199\u660e\u7f3a\u4ec0\u4e48\u5e76\u628a\u5149\u6807\u653e\u8fc7\u53bb;
 * \u4e00\u6253\u5f00\u4e0d\u6807\u7ea2,\u53ea\u6709\u70b9\u8fc7\u4fdd\u5b58\u3001\u6216\u90a3\u4e00\u680f\u586b\u8fc7\u53c8\u6e05\u7a7a\u65f6\u624d\u6807\u3002\u5fc5\u987b\u6709\u5bc6\u94a5\u7684\u90a3\u51e0\u5bb6\u6807\u7740\u300c\u5fc5\u586b\u300d;\u6709\u5bc6\u94a5\u6846\u7684\u90fd\u7ed9\u51fa\u62ff\u5bc6\u94a5\u7684\u94fe\u63a5\u3002
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WebSearchDialog(initial: WebSearchConfig, onDismiss: () -> Unit, onSave: (WebSearchConfig) -> Unit) {
    var enabled by remember(initial) { mutableStateOf(initial.enabled) }
    var provider by remember(initial) { mutableStateOf(initial.provider) }
    val entries = remember(initial) { mutableStateMapOf<WebSearchProvider, WebSearchEntry>().apply { putAll(initial.entries) } }
    val grounding = initial.grounding
    val entry = entries[provider] ?: WebSearchEntry()
    val config = WebSearchConfig(enabled, provider, entries.toMap(), grounding)
    val problem = config.problem
    // \u70b9\u8fc7\u4fdd\u5b58(\u6362\u4e00\u5bb6\u5c31\u91cd\u65b0\u7b97)\u3001\u586b\u8fc7\u7684\u90a3\u51e0\u680f:\u53ea\u6709\u8fd9\u65f6\u624d\u628a\u7f3a\u7684\u6807\u7ea2
    var tried by remember(initial) { mutableStateOf(false) }
    val touched = remember(initial) { mutableStateMapOf<Pair<WebSearchProvider, WebSearchProvider.Problem>, Boolean>() }
    fun shows(why: WebSearchProvider.Problem) = problem == why && (tried || touched[provider to why] == true)
    val endpointFocus = remember { FocusRequester() }
    val keyFocus = remember { FocusRequester() }
    val context = androidx.compose.ui.platform.LocalContext.current
    OrbitDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.web_search_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.web_search_enabled), Modifier.weight(1f))
                    OrbitSwitch(
                        enabled,
                        { next ->
                            if (!enabled && next && grounding.available &&
                                (provider == WebSearchProvider.Google ||
                                    (provider == WebSearchProvider.You && entries[WebSearchProvider.You]?.apiKey.isNullOrBlank()))
                            ) {
                                provider = WebSearchProvider.Google
                                tried = false
                            }
                            enabled = next
                        },
                        Modifier.testTag("web-search-enabled"),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(stringResource(R.string.web_search_google_grounding_toggle))
                        if (grounding.available) {
                            if (provider != WebSearchProvider.Google) {
                                Text(
                                    stringResource(R.string.web_search_note_google),
                                    modifier = Modifier.padding(top = 2.dp),
                                    style = OrbitType.Hint,
                                    color = OrbitTheme.colors.ink3,
                                )
                            }
                        } else {
                            Text(
                                WebSearchCopy.groundingUnavailableMessage(grounding),
                                modifier = Modifier.padding(top = 2.dp).testTag("web-search-grounding-unavailable"),
                                style = OrbitType.Hint,
                                color = OrbitTheme.colors.ink3,
                            )
                        }
                    }
                    OrbitSwitch(
                        checked = enabled && provider == WebSearchProvider.Google,
                        onCheckedChange = { next ->
                            if (next && grounding.available) {
                                enabled = true
                                provider = WebSearchProvider.Google
                                tried = false
                            } else if (!next && provider == WebSearchProvider.Google) {
                                enabled = false
                            }
                        },
                        modifier = Modifier.testTag("web-search-grounding-toggle"),
                        enabled = grounding.available,
                    )
                }
                GroupLabel(stringResource(R.string.web_search_provider), Modifier.padding(top = 8.dp))
                FlowRow(
                    Modifier.fillMaxWidth().testTag("web-search-provider"),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    WebSearchProvider.entries.forEach { p ->
                        val chipEnabled = p != WebSearchProvider.Google || grounding.available
                        SelectChip(
                            WebSearchCopy.name(p),
                            p == provider,
                            { if (chipEnabled) { provider = p; tried = false } },
                            Modifier.testTag("web-search-provider-${p.wire}"),
                            enabled = chipEnabled,
                        )
                    }
                }
                Text(
                    WebSearchCopy.note(provider), Modifier.padding(top = 8.dp).testTag("web-search-note"),
                    style = OrbitType.Hint, color = OrbitTheme.colors.ink3,
                )
                if (shows(WebSearchProvider.Problem.UnsupportedProvider)) {
                    Text(
                        WebSearchCopy.problem(provider, WebSearchProvider.Problem.UnsupportedProvider, grounding),
                        modifier = Modifier.padding(top = 4.dp).testTag("web-search-error"),
                        style = OrbitType.Hint,
                        color = OrbitTheme.colors.bad,
                    )
                }
                if (provider.needsEndpoint) {
                    val error = shows(WebSearchProvider.Problem.Endpoint)
                    OrbitTextField(
                        entry.endpoint, { entries[provider] = entry.copy(endpoint = it); touched[provider to WebSearchProvider.Problem.Endpoint] = true },
                        Modifier.fillMaxWidth().padding(top = 8.dp).focusRequester(endpointFocus).testTag("web-search-endpoint"),
                        singleLine = true, isError = error,
                        label = { Text(WebSearchCopy.endpointLabel()) }, placeholder = { Text(WebSearchCopy.ENDPOINT_PLACEHOLDER) },
                        supportingText = if (error) ({ Text(WebSearchCopy.problem(provider, WebSearchProvider.Problem.Endpoint, grounding)) }) else null,
                    )
                }
                if (provider.takesKey) {
                    val error = shows(WebSearchProvider.Problem.Key)
                    OrbitTextField(
                        entry.apiKey, { entries[provider] = entry.copy(apiKey = it); touched[provider to WebSearchProvider.Problem.Key] = true },
                        Modifier.fillMaxWidth().padding(top = 8.dp).focusRequester(keyFocus).testTag("web-search-key"),
                        singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        isError = error,
                        label = { Text(WebSearchCopy.keyLabel(provider)) },
                        supportingText = if (error) ({ Text(WebSearchCopy.problem(provider, WebSearchProvider.Problem.Key, grounding)) }) else null,
                    )
                    WebSearchCopy.keyPage(provider)?.let { page ->
                        // \u6ca1\u6709\u80fd\u6253\u5f00\u7f51\u9875\u7684\u5e94\u7528\u65f6 openUri \u4f1a\u629b\u9519:\u8fd9\u65f6\u4ec0\u4e48\u90fd\u4e0d\u505a
                        TextButton({ runCatching { com.orbit.assistant.ui.openInBrowser(context, page) } }, Modifier.testTag("web-search-get-key")) { Text(stringResource(R.string.web_search_get_key)) }
                    }
                }
                // \u539f\u6765\u90a3\u6bb5\u8bf4\u660e\u91cc\u8981\u7d27\u7684\u4e24\u70b9:\u5bc6\u94a5\u52a0\u5bc6\u5b58\u5728\u672c\u673a\u3001\u7ed3\u679c\u6309\u4e0d\u53ef\u4fe1\u5185\u5bb9\u5904\u7406
                Text(
                    stringResource(R.string.web_search_privacy), Modifier.padding(top = 8.dp).testTag("web-search-privacy"),
                    style = OrbitType.Hint, color = OrbitTheme.colors.ink3,
                )
            }
        },
        confirmButton = {
            TextButton({
                when (problem) {
                    null -> onSave(config)
                    else -> {
                        tried = true
                        runCatching {
                            when (problem) {
                                WebSearchProvider.Problem.Key -> keyFocus.requestFocus()
                                WebSearchProvider.Problem.Endpoint -> endpointFocus.requestFocus()
                                WebSearchProvider.Problem.UnsupportedProvider -> Unit
                            }
                        }
                    }
                }
            }, Modifier.testTag("web-search-save")) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
