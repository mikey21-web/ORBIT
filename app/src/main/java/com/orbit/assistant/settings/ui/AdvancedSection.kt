package com.orbit.assistant.settings.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import com.orbit.assistant.ui.components.OrbitDialog
import com.orbit.assistant.ui.components.OrbitTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import com.orbit.assistant.cap.sandbox.RootfsInstaller
import com.orbit.assistant.cap.sandbox.RuntimePreparer
import com.orbit.assistant.cap.sandbox.SandboxState
import kotlinx.coroutines.launch
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.components.TileTone
import com.orbit.assistant.ui.components.OrbitSwitch
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.cap.sandbox.SandboxDirs
import com.orbit.assistant.cap.sandbox.SandboxUsage
import com.orbit.assistant.cap.sandbox.SandboxUsageReader
import com.orbit.assistant.cap.sandbox.WorkspaceKey
import com.orbit.assistant.cap.sandbox.WorkspaceUsage
import com.orbit.assistant.chat.WorkspaceResolver
import com.orbit.assistant.ui.terminal.TerminalLauncher
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import com.orbit.assistant.chat.ui.ChatCopy
import com.orbit.assistant.memory.ui.Link

/**
 * \u8bbe\u7f6e › \u6587\u4ef6\u4e0e\u8ba1\u7b97\u73af\u5883 \u7684\u6587\u6848(\u7eaf\u51fd\u6570,\u4fbf\u4e8e\u6d4b\u8bd5)\u3002\u8fd0\u884c\u73af\u5883\u5bf9\u7528\u6237\u662f\u770b\u4e0d\u89c1\u7684\u5b9e\u73b0\u7ec6\u8282(\u4ea7\u54c1\u51b3\u5b9a):
 * \u5b57\u9762\u4e0a\u53ea\u8bf4\u300c\u811a\u672c\u300d\u300c\u5904\u7406\u6587\u4ef6\u300d\u300c\u8fd0\u884c\u73af\u5883\u300d,\u4e0d\u51fa\u73b0\u6c99\u7bb1\u3001Linux\u3001PRoot\u3001Alpine \u7b49\u6280\u672f\u540d\u8bcd\u3002
 */
object SandboxCopy {
    val NETWORK_TITLE: String get() = tr(R.string.sandbox_network)
    val NETWORK_SUBTITLE: String get() = tr(R.string.sandbox_network_sub)
    val NETWORK_EXPLAIN: String get() = tr(R.string.sandbox_network_explain)
    val USAGE_TITLE: String get() = tr(R.string.sandbox_usage)
    val USAGE_NOTE: String get() = tr(R.string.sandbox_usage_note)
    val CLEAR: String get() = tr(R.string.sandbox_usage_clear)
    val CLEAR_TITLE: String get() = tr(R.string.sandbox_usage_clear_title)
    val CLEAR_ALL: String get() = tr(R.string.sandbox_usage_clear_all)
    val CLEAR_ALL_TITLE: String get() = tr(R.string.sandbox_usage_clear_all_title)
    val CLEAR_ALL_BODY: String get() = tr(R.string.sandbox_usage_clear_all_body)

    fun clearBody(w: WorkspaceUsage): String = tr(R.string.sandbox_usage_clear_body, workspaceTitle(w))

    /** \u5de5\u4f5c\u533a\u90a3\u4e00\u884c\u7684\u540d\u5b57:\u9879\u76ee\u5de5\u4f5c\u533a\u6807\u660e\u9879\u76ee\u5171\u7528;\u666e\u901a\u5bf9\u8bdd\u7528\u6807\u9898,\u5220\u4e86\u7684\u5199\u660e\u3002 */
    fun workspaceTitle(w: WorkspaceUsage): String {
        val name = w.title?.let(ChatCopy::plainTitle)?.takeIf(String::isNotBlank) ?: tr(R.string.sandbox_usage_deleted_chat)
        return if (w.projectId != null) "${tr(R.string.chat_project_shared)} · $name" else name
    }

    fun usageRows(u: SandboxUsage): List<Pair<String, Long>> = listOf(
        tr(R.string.sandbox_usage_total) to u.total,
        tr(R.string.sandbox_usage_runtime) to u.runtime,
        tr(R.string.sandbox_usage_skills) to u.skills,
        tr(R.string.sandbox_usage_workspaces) to u.workspacesTotal,
    )

    /** \u5b57\u8282\u6570\u6309\u4eba\u770b\u5f97\u61c2\u7684\u5355\u4f4d\u5199\u3002 */
    fun size(bytes: Long): String = when {
        bytes >= 1L shl 30 -> "%.1f GB".format(Locale.ROOT, bytes.toDouble() / (1L shl 30))
        bytes >= 1L shl 20 -> "%.1f MB".format(Locale.ROOT, bytes.toDouble() / (1L shl 20))
        bytes >= 1L shl 10 -> "%.0f KB".format(Locale.ROOT, bytes.toDouble() / (1L shl 10))
        else -> "$bytes B"
    }
    val ISOLATION_UNAVAILABLE: String get() = tr(R.string.sandbox_isolation_unavailable)
    val RESET_TITLE: String get() = tr(R.string.sandbox_reset_title)
    val RESET_BODY: String get() = tr(R.string.sandbox_reset_body)

    /** \u300c\u91cd\u7f6e\u8fd0\u884c\u73af\u5883\u300d\u4e0b\u9762\u7684\u4e00\u884c:\u5e73\u65f6\u8bf4\u660e\u4f1a\u600e\u6837,\u51c6\u5907\u4e2d\u6216\u51c6\u5907\u5931\u8d25\u65f6\u5982\u5b9e\u8bf4\u3002 */
    fun resetSubtitle(s: SandboxStatus): String = when (s) {
        is SandboxStatus.Installing -> tr(R.string.runtime_preparing)
        is SandboxStatus.Broken -> tr(R.string.sandbox_broken, s.reason)
        else -> tr(R.string.sandbox_reset_sub)
    }
}

/**
 * \u63a5\u4e0a\u771f\u5b9e\u72b6\u6001\u7684\u300c\u6587\u4ef6\u4e0e\u8ba1\u7b97\u73af\u5883\u300d\u9875\u5185\u5bb9:\u8054\u7f51\u5f00\u5173\u8bfb\u5199 [SandboxState];\u4ee3\u7406\u7edf\u4e00\u5728\u9ad8\u7ea7\u4e0e\u5176\u4ed6\u9875\u4fee\u6539,\u8fd9\u91cc\u4e0d\u91cd\u590d\u663e\u793a;
 * \u5df2\u7528\u7a7a\u95f4\u8fdb\u9875\u9762\u65f6\u5728\u540e\u53f0\u8bfb\u4e00\u904d,\u6e05\u7406\u7ecf [SandboxUsageReader](\u6709\u4efb\u52a1\u5728\u8dd1\u7684\u5bf9\u8bdd\u4e0d\u6e05);\u91cd\u7f6e\u540e\u9a6c\u4e0a\u5728\u540e\u53f0\u91cd\u65b0\u51c6\u5907\u3002
 */
@Composable
fun AdvancedSettings() {
    val context = LocalContext.current
    val state = remember { SandboxState.get(context) }
    val status by state.status.collectAsState()
    var network by remember { mutableStateOf(state.networkAllowed) }
    val app = context.applicationContext as OrbitApp
    val usageReader = remember {
        SandboxUsageReader(
            SandboxDirs(context),
            { app.conversations.list(includeArchived = true) },
            { app.taskState.activeConversations.value },
            { app.projects.projects.value },
            WorkspaceResolver.resolver(context),
        )
    }
    var usage by remember { mutableStateOf<SandboxUsage?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(reload) {
        usage = withContext(Dispatchers.IO) { runCatching { usageReader.read() }.getOrNull() }
    }
    val scope = rememberCoroutineScope()
    fun clearing(block: suspend () -> Unit) {
        scope.launch {
            runCatching { block() }
            reload++
        }
    }
    AdvancedSection(
        status = status, networkAllowed = network, isolationIssue = state.isolationIssue != null,
        onNetworkChange = { state.networkAllowed = it; network = it },
        usage = usage,
        onOpenTerminal = { w ->
            val pid = w.projectId
            val cid = w.conversationId
            if (pid != null) TerminalLauncher.openWorkspace(context, WorkspaceKey.Project(pid), w.title)
            else if (cid != null) TerminalLauncher.open(context, cid, w.title)
        },
        onClearWorkspace = { w -> clearing { usageReader.clear(w.dirName) } },
        onClearAll = { clearing { usageReader.clearAll() } },
        onReset = {
            scope.launch {
                RootfsInstaller.create(context).reset()
                RuntimePreparer.ensure(context, retryFailed = true)
                reload++
            }
        },
    )
}

/** \u4e0d\u5e26\u72b6\u6001\u7684\u300c\u6587\u4ef6\u4e0e\u8ba1\u7b97\u73af\u5883\u300d\u9875\u5185\u5bb9,\u4fbf\u4e8e\u6d4b\u8bd5\u3002\u4e0d\u652f\u6301\u7684\u8bbe\u5907\u6574\u7ec4\u4e0d\u663e\u793a\u3002 */
@Composable
fun AdvancedSection(
    status: SandboxStatus,
    networkAllowed: Boolean,
    isolationIssue: Boolean,
    onNetworkChange: (Boolean) -> Unit,
    onReset: () -> Unit,
    /** \u5df2\u7528\u7a7a\u95f4;\u8fd8\u6ca1\u8bfb\u51fa\u6765\u4e3a null(\u8fd9\u4e00\u7ec4\u5148\u4e0d\u663e\u793a)\u3002 */
    usage: SandboxUsage? = null,
    onOpenTerminal: (WorkspaceUsage) -> Unit = {},
    onClearWorkspace: (WorkspaceUsage) -> Unit = {},
    onClearAll: () -> Unit = {},
) {
    if (status is SandboxStatus.Unsupported) return
    var confirming by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf<WorkspaceUsage?>(null) }
    var clearingAll by remember { mutableStateOf(false) }

    GroupCard {
        ListRow(OrbitIcons.Link, SandboxCopy.NETWORK_TITLE, first = true) {
            OrbitSwitch(networkAllowed, onNetworkChange, Modifier.testTag("sandbox-network"))
        }
        Note(SandboxCopy.NETWORK_EXPLAIN, if (networkAllowed) OrbitTheme.colors.warn else OrbitTheme.colors.ink3)
        if (isolationIssue) Note(SandboxCopy.ISOLATION_UNAVAILABLE, OrbitTheme.colors.bad)
        ListRow(OrbitIcons.Close, tr(R.string.sandbox_reset), SandboxCopy.resetSubtitle(status), titleColor = OrbitTheme.colors.bad, tone = TileTone.Bad,
            onClick = if (status is SandboxStatus.Installing) null else ({ confirming = true }))
    }

    usage?.let { u -> UsageGroup(u, onOpenTerminal, onClear = { clearing = it }, onClearAll = { clearingAll = true }) }

    clearing?.let { w ->
        OrbitDialog(
            onDismissRequest = { clearing = null },
            title = { Text(SandboxCopy.CLEAR_TITLE) },
            text = { Text(SandboxCopy.clearBody(w)) },
            confirmButton = { TextButton({ clearing = null; onClearWorkspace(w) }) { Text(SandboxCopy.CLEAR, color = OrbitTheme.colors.bad) } },
            dismissButton = { TextButton({ clearing = null }) { Text(tr(R.string.cancel)) } },
        )
    }
    if (clearingAll) {
        OrbitDialog(
            onDismissRequest = { clearingAll = false },
            title = { Text(SandboxCopy.CLEAR_ALL_TITLE) },
            text = { Text(SandboxCopy.CLEAR_ALL_BODY) },
            confirmButton = { TextButton({ clearingAll = false; onClearAll() }) { Text(SandboxCopy.CLEAR, color = OrbitTheme.colors.bad) } },
            dismissButton = { TextButton({ clearingAll = false }) { Text(tr(R.string.cancel)) } },
        )
    }

    if (confirming) {
        OrbitDialog(
            onDismissRequest = { confirming = false },
            title = { Text(SandboxCopy.RESET_TITLE) },
            text = { Text(SandboxCopy.RESET_BODY) },
            confirmButton = { TextButton({ confirming = false; onReset() }) { Text(tr(R.string.reset), color = OrbitTheme.colors.bad) } },
            dismissButton = { TextButton({ confirming = false }) { Text(tr(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Note(text: String, color: Color) {
    Text(text, Modifier.fillMaxWidth().padding(start = 60.dp, end = 16.dp, bottom = 10.dp), style = OrbitType.Hint, color = color)
}

/**
 * \u5df2\u7528\u7a7a\u95f4:\u5408\u8ba1\u3001\u8fd0\u884c\u73af\u5883\u3001\u6280\u80fd\u3001\u5bf9\u8bdd\u7684\u5de5\u4f5c\u533a\u5404\u5360\u591a\u5c11;\u4e0b\u9762\u6309\u5bf9\u8bdd\u5217\u51fa\u5de5\u4f5c\u533a(\u5927\u7684\u5728\u524d),\u70b9\u4e00\u884c\u6e05\u6389\u5b83(\u5148\u786e\u8ba4),
 * \u6709\u4efb\u52a1\u5728\u8dd1\u7684\u5bf9\u8bdd\u5199\u660e\u6682\u65f6\u4e0d\u80fd\u6e05;\u6700\u540e\u4e00\u884c\u6e05\u7a7a\u6240\u6709\u5de5\u4f5c\u533a\u3002
 */
@Composable
private fun UsageGroup(
    u: SandboxUsage,
    onOpenTerminal: (WorkspaceUsage) -> Unit,
    onClear: (WorkspaceUsage) -> Unit,
    onClearAll: () -> Unit,
) {
    val c = OrbitTheme.colors
    GroupLabel(SandboxCopy.USAGE_TITLE)
    GroupCard {
        SandboxCopy.usageRows(u).forEachIndexed { i, (name, bytes) ->
            ListRow(null, name, first = i == 0) { RowValue(SandboxCopy.size(bytes)) }
        }
    }
    if (u.workspaces.isNotEmpty()) {
        GroupCard(Modifier.padding(top = 8.dp)) {
            u.workspaces.forEachIndexed { i, w ->
                ListRow(
                    null, SandboxCopy.workspaceTitle(w), if (w.busy) tr(R.string.sandbox_usage_busy) else null, first = i == 0,
                    onClick = if (w.busy) null else ({ onClear(w) }),
                ) {
                    if (w.conversationId != null || w.projectId != null) {
                        Text(
                            tr(R.string.terminal_open_action),
                            Modifier
                                .clickable { onOpenTerminal(w) }
                                .padding(end = 12.dp)
                                .testTag("sandbox-workspace-terminal"),
                            style = OrbitType.Caption,
                            color = c.accent,
                        )
                    }
                    RowValue(SandboxCopy.size(w.bytes))
                }
            }
            if (u.workspaces.any { !it.busy }) {
                ListRow(null, SandboxCopy.CLEAR_ALL, titleColor = c.bad, onClick = onClearAll)
            }
        }
    }
    Text(SandboxCopy.USAGE_NOTE, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp), style = OrbitType.Hint, color = c.ink3)
}
