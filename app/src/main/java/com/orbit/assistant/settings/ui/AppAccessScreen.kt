package com.orbit.assistant.settings.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.R
import com.orbit.assistant.cap.phone.a11y.launchableApps
import com.orbit.assistant.core.device.access.*
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.settings.modelFor
import com.orbit.assistant.ui.components.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.orbit.assistant.settings.ui.models.refresh

/** \u5206\u7c7b\u540d\u53ea\u5728\u754c\u9762\u4e0a\u51fa\u73b0,core \u91cc\u4e0d\u5b58\u4e2d\u6587;\u5206\u7c7b\u672c\u8eab\u662f AI \u5224\u65ad\u7684\u7528\u9014,\u4e0d\u6539\u53d8\u6743\u9650\u3002 */
@Composable
private fun AppCategory.title(): String = stringResource(
    when (this) {
        AppCategory.Finance -> R.string.appaccess_category_finance
        AppCategory.Social -> R.string.appaccess_category_social
        AppCategory.Game -> R.string.appaccess_category_game
        AppCategory.Shopping -> R.string.appaccess_category_shopping
        AppCategory.Productivity -> R.string.appaccess_category_productivity
        AppCategory.Media -> R.string.appaccess_category_media
        AppCategory.Other -> R.string.appaccess_category_other
        AppCategory.Unknown -> R.string.appaccess_category_unknown
    },
)

/** \u8981\u663e\u793a\u7ed9\u7528\u6237\u7684\u5931\u8d25:\u754c\u9762\u8bed\u8a00\u7684\u4e00\u53e5\u8bdd,\u540e\u9762\u53ef\u4ee5\u5e26\u4e0a\u539f\u59cb\u8bf4\u660e\u65b9\u4fbf\u6392\u67e5\u3002 */
private class Failure(val message: Int, val detail: String? = null)

/**
 * \u5206\u7c7b\u65f6\u8ba9\u6a21\u578b\u7528\u754c\u9762\u7684\u8bed\u8a00\u5199\u7406\u7531:\u540c\u4e00\u4e2a\u5e94\u7528\u6362\u8bed\u8a00\u540e\u65e7\u7406\u7531\u4ecd\u662f\u65e7\u8bed\u8a00,\u8fd9\u6ca1\u5173\u7cfb,\u4e0b\u6b21\u5206\u7c7b\u4f1a\u8986\u76d6\u3002
 * \u4e2d\u6587\u6309\u6587\u5b57\u4f53\u7cfb\u5206,\u548c\u8d44\u6e90\u76ee\u5f55(values-zh / values-b+zh+Hant)\u4e00\u81f4\u3002
 */
internal fun classifierLanguage(locale: java.util.Locale): String = when {
    locale.script == "Hant" || locale.country in setOf("TW", "HK", "MO") -> "Traditional Chinese"
    locale.language == "zh" -> "Simplified Chinese"
    else -> locale.getDisplayLanguage(java.util.Locale.ENGLISH)
}

@Composable
fun AppAccessScreen(onBack: () -> Unit, classifyApps: Boolean = true) {
    val app = LocalContext.current.applicationContext as OrbitApp
    val store = app.appAccess
    val state by store.state.collectAsState()
    val scope = rememberCoroutineScope()
    val language = classifierLanguage(LocalConfiguration.current.locales[0])
    var apps by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<Failure?>(null) }
    var confirmingClassify by remember { mutableStateOf(false) }
    var recommending by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<String?>(null) }
    DisposableEffect(store) { val protection = store.protectUi(); onDispose { protection.close() } }

    // \u63a8\u8350\u53ea\u542b\u8fd8\u5728\u5141\u8bb8\u8303\u56f4\u5185\u7684\u91d1\u878d\u5e94\u7528:\u5df2\u7ecf\u7981\u7528\u7684\u4e0d\u518d\u91cd\u590d\u51fa\u73b0\u3002
    val recommended = apps.filter { (pkg, _) ->
        state.classifications[pkg]?.category == AppCategory.Finance && pkg !in state.blocked
    }

    fun save(action: () -> Unit) {
        runCatching(action).onFailure { failure = Failure(R.string.appaccess_error_save, it.message) }
    }
    suspend fun loadApps() {
        apps = withContext(Dispatchers.IO) { launchableApps(app.packageManager, app.packageName) }
    }
    suspend fun refresh(classifyNow: Boolean) {
        busy = true
        failure = null
        try {
            loadApps()
            if (!classifyNow || !classifyApps) return
            val latest = store.current()
            if (!latest.available) return
            val pending = apps.filter { latest.classifications[it.first] == null }
            if (pending.isEmpty()) return
            val model = app.providers.modelFor(ModelRole.Light) ?: app.providers.modelFor(ModelRole.Main)
            if (model == null) {
                failure = Failure(R.string.appaccess_error_no_model)
                return
            }
            val classifier = AppClassifier(model, app.providers.modelFor(ModelRole.Main), language)
            for (batch in pending.chunked(30)) {
                val classified = withContext(Dispatchers.IO) { classifier.classify(batch) }
                save {
                    store.classify(batch.associate { it.first to (classified[it.first] ?: AppClassification(AppCategory.Unknown)) })
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure = Failure(R.string.appaccess_error_refresh, e.message)
        } finally {
            busy = false
        }
    }
    // \u6253\u5f00\u9875\u9762\u53ea\u8bfb\u53d6\u672c\u673a\u5e94\u7528\u6e05\u5355,\u4e0d\u628a\u4efb\u4f55\u5185\u5bb9\u53d1\u7ed9\u6a21\u578b\u3002\u5206\u7c7b\u8981\u7528\u6237\u70b9\u5237\u65b0\u5e76\u786e\u8ba4\u540e\u624d\u505a\u3002
    LaunchedEffect(Unit) {
        try {
            loadApps()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure = Failure(R.string.appaccess_error_load, e.message)
        }
    }

    PageScaffold(stringResource(R.string.appaccess_title), onBack) {
        Text(stringResource(R.string.appaccess_intro))
        Text(stringResource(R.string.appaccess_privacy))
        failure?.let { f ->
            val detail = f.detail?.takeIf { it.isNotBlank() }
            Text(
                if (detail == null) stringResource(f.message) else "${stringResource(f.message)} — $detail",
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (!state.available) {
            Text(stringResource(R.string.appaccess_unavailable))
            TextButton({ save { store.reset() } }) { Text(stringResource(R.string.appaccess_reset)) }
        } else {
            OrbitTextField(
                search, { search = it },
                label = { Text(stringResource(R.string.appaccess_search)) }, singleLine = true,
            )
            TextButton({
                if (busy) return@TextButton
                val pending = apps.filter { state.classifications[it.first] == null }
                if (classifyApps && pending.isNotEmpty()) confirmingClassify = true else scope.launch { refresh(false) }
            }, enabled = !busy) { Text(stringResource(if (busy) R.string.appaccess_refreshing else R.string.appaccess_refresh)) }
            TextButton({ recommending = true }) {
                Text(
                    if (recommended.isEmpty()) stringResource(R.string.appaccess_recommend)
                    else stringResource(R.string.appaccess_recommend_count, recommended.size),
                )
            }
            TextButton({ save { store.allowAll() } }) { Text(stringResource(R.string.appaccess_allow_all)) }
            AppCategory.entries.forEach { category ->
                val rows = apps.filter { (pkg, label) ->
                    (state.classifications[pkg]?.category ?: AppCategory.Unknown) == category &&
                        (pkg.contains(search, true) || label.contains(search, true))
                }
                if (rows.isNotEmpty()) {
                    GroupLabel("${category.title()} · ${rows.size}")
                    if (category == AppCategory.Game || category == AppCategory.Social) Text(stringResource(R.string.appaccess_risk_note))
                    GroupCard {
                        rows.forEachIndexed { index, (pkg, label) ->
                            val classification = state.classifications[pkg]
                            val detail = when {
                                classification == null -> null
                                classification.manual -> stringResource(R.string.appaccess_category_manual)
                                else -> classification.reason.ifBlank { null }
                            }
                            ListRow(null, label, pkg, first = index == 0, detail = detail, onClick = { editing = pkg }) {
                                Text(stringResource(if (pkg in state.blocked) R.string.appaccess_blocked else R.string.appaccess_allowed))
                                Switch(pkg !in state.blocked, { allowed -> save { store.setBlocked(pkg, !allowed) } })
                            }
                            if (pkg in state.shareAllowed) {
                                TextButton({ save { store.setShareAllowed(pkg, false) } }) {
                                    Text(stringResource(R.string.appaccess_revoke_share, label))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (confirmingClassify) {
        OrbitDialog(
            onDismissRequest = { confirmingClassify = false },
            title = { Text(stringResource(R.string.appaccess_send_title)) },
            text = { Text(stringResource(R.string.appaccess_send_body)) },
            confirmButton = { TextButton({
                confirmingClassify = false
                scope.launch { refresh(true) }
            }) { Text(stringResource(R.string.appaccess_send_confirm)) } },
            dismissButton = { TextButton({ confirmingClassify = false }) { Text(stringResource(R.string.appaccess_cancel)) } },
        )
    }
    if (recommending) {
        OrbitDialog(
            onDismissRequest = { recommending = false },
            title = { Text(stringResource(R.string.appaccess_recommend_title)) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.appaccess_recommend_body))
                    if (recommended.isEmpty()) {
                        Text(stringResource(R.string.appaccess_recommend_empty), Modifier.padding(top = 12.dp))
                    }
                    recommended.forEach { (pkg, label) ->
                        Row(
                            Modifier.fillMaxWidth().padding(top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) { Text(label) }
                            TextButton({ save { store.blockPackages(setOf(pkg)) } }) { Text(stringResource(R.string.appaccess_block)) }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    { save { store.blockPackages(recommended.map { it.first }.toSet()) }; recommending = false },
                    enabled = recommended.isNotEmpty(),
                ) { Text(stringResource(R.string.appaccess_block_all)) }
            },
            dismissButton = { TextButton({ recommending = false }) { Text(stringResource(R.string.appaccess_cancel)) } },
        )
    }
    editing?.let { pkg ->
        OrbitDialog(onDismissRequest = { editing = null }, title = { Text(stringResource(R.string.appaccess_edit_category)) }, text = {
            Column { AppCategory.entries.forEach { category ->
                TextButton({
                    save { store.classify(mapOf(pkg to AppClassification(category, "", manual = true))) }
                    editing = null
                }) { Text(category.title()) }
            } }
        }, confirmButton = { TextButton({ editing = null }) { Text(stringResource(R.string.appaccess_cancel)) } })
    }
}
