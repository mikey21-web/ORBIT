package com.orbit.assistant.settings.ui.models

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.settings.ProviderConfig
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.ui.components.ButtonKind
import com.orbit.assistant.ui.components.ButtonSize
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.components.ValueTone
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.openInBrowser

/** \u300c\u6dfb\u52a0\u6a21\u578b\u300d\u91cc\u300c\u7528\u8d26\u53f7\u767b\u5f55\u300d\u90a3\u4e00\u7ec4\u7684\u4e09\u5bb6\u3002ChatGPT \u7684\u767b\u5f55\u53e6\u6709\u4e00\u5957,xAI\u3001OpenRouter \u5bf9\u5e94 [AccountProvider]\u3002 */
enum class SignInKind(val account: AccountProvider?, val label: String, val tag: String) {
    ChatGpt(null, "ChatGPT", "chatgpt"),
    Xai(AccountProvider.Xai, "xAI / Grok", "xai"),
    OpenRouter(AccountProvider.OpenRouter, "OpenRouter", "openrouter");

    /** \u300c\u6539\u7528 API Key\u300d\u65f6\u9009\u7684\u9884\u8bbe;ChatGPT \u6ca1\u6709\u8fd9\u4e00\u9879\u3002 */
    val keyPreset: String? get() = when (this) {
        ChatGpt -> null
        Xai -> "xAI"
        OpenRouter -> "OpenRouter"
    }

    companion object {
        fun of(account: AccountProvider): SignInKind = entries.first { it.account == account }
    }
}

/** \u8fd9\u4e00\u5bb6\u5728\u8d26\u53f7\u767b\u5f55\u91cc\u7684\u6837\u5b50:\u5df2\u767b\u5f55\u7684\u670d\u52a1\u5546 id(\u6ca1\u6709\u6216\u5df2\u9000\u51fa\u4e3a null)\u3001\u6b63\u5728\u767b\u5f55\u3001\u5931\u8d25\u7684\u539f\u56e0\u3002 */
internal fun ModelSetupUi.signInState(kind: SignInKind): Triple<String?, Boolean, String?> = when (kind) {
    SignInKind.ChatGpt -> Triple(
        providers.firstOrNull { it.kind == ProviderConfig.Kind.ChatGpt }?.id?.takeIf { chatGptAccount?.signedIn == true },
        chatGptSignIn == ListState.Running,
        (chatGptSignIn as? ListState.Failed)?.message,
    )
    else -> {
        val signedIn = if (kind == SignInKind.Xai) xaiAccount?.signedIn == true else openRouterAccount?.signedIn == true
        val id = providers.firstOrNull {
            if (kind == SignInKind.Xai) it.kind == ProviderConfig.Kind.Xai
            else it.signIn == ProviderStore.OPENROUTER_SIGN_IN
        }?.id
        val mine = accountSignIn.provider == kind.account
        Triple(id?.takeIf { signedIn }, mine && accountSignIn.running, accountSignIn.failure?.takeIf { mine })
    }
}

/**
 * \u300c\u7528\u8d26\u53f7\u767b\u5f55 · \u4e0d\u7528\u586b Key\u300d:ChatGPT\u3001xAI / Grok\u3001OpenRouter \u5404\u4e00\u884c\u3002\u5df2\u767b\u5f55\u7684\u5199\u300c\u5df2\u767b\u5f55\u300d,\u70b9\u8fdb\u670d\u52a1\u5546\u8be6\u60c5;
 * \u6ca1\u767b\u5f55\u7684\u70b9\u5f00\u8bf4\u660e\u9762\u677f([onOpen]),\u5728\u9762\u677f\u91cc\u624d\u5f00\u59cb\u767b\u5f55\u3002\u6b63\u5728\u767b\u5f55\u7684\u5199\u300c\u767b\u5f55\u4e2d…\u300d,\u70b9\u5f00\u770b\u8fdb\u5ea6\u3002
 */
@Composable
internal fun AccountSignInGroup(ui: ModelSetupUi, onOpen: (SignInKind) -> Unit, openProvider: (String) -> Unit) {
    GroupLabel(ModelsCopy.SIGN_IN_GROUP)
    GroupCard {
        SignInKind.entries.forEachIndexed { i, kind ->
            val (signedIn, running, _) = ui.signInState(kind)
            Box(Modifier.testTag("signin-${kind.tag}")) {
                ListRow(
                    null, kind.label, ModelsCopy.signInRowLine(kind), first = i == 0,
                    onClick = { if (signedIn != null) openProvider(signedIn) else onOpen(kind) },
                ) {
                    when {
                        running -> RowValue(ModelsCopy.SIGN_IN_RUNNING)
                        signedIn != null -> RowValue(ModelsCopy.CHATGPT_SIGNED_IN, ValueTone.Ok, Modifier.testTag("signin-${kind.tag}-signed-in"))
                        else -> RowChevron()
                    }
                }
            }
        }
    }
}

/** \u767b\u5f55\u9762\u677f\u7684\u52a8\u4f5c:\u5f00\u59cb\u3001\u53d6\u6d88\u3001\u6539\u7528 API Key(\u9009\u597d\u90a3\u5bb6\u7684\u9884\u8bbe\u3001\u6253\u5f00\u586b Key \u7684\u8868\u5355)\u3001\u5173\u6389\u3002 */
class SignInSheetActions(
    val start: (SignInKind) -> Unit = {},
    val cancel: (SignInKind) -> Unit = {},
    val useApiKey: (SignInKind) -> Unit = {},
    val dismiss: () -> Unit = {},
)

/**
 * \u4e00\u5bb6\u8d26\u53f7\u767b\u5f55\u7684\u9762\u677f\u3002\u5148\u8bf4\u660e\u4f1a\u53d1\u751f\u4ec0\u4e48(\u548c\u98ce\u9669),\u70b9\u300c\u7ee7\u7eed\u767b\u5f55\u300d\u624d\u5f00\u59cb;\u767b\u5f55\u4e2d:xAI \u663e\u793a\u77ed\u7801(\u590d\u5236\u5e76\u91cd\u65b0\u6253\u5f00\u786e\u8ba4\u9875)\u3001
 * \u522b\u7684\u5199\u300c\u5728\u6d4f\u89c8\u5668\u91cc\u5b8c\u6210\u300d,\u90fd\u53ef\u4ee5\u53d6\u6d88;\u5931\u8d25\u5728\u9762\u677f\u91cc\u8bf4\u539f\u56e0,\u53ef\u4ee5\u518d\u8bd5\u3002\u6210\u529f\u540e\u7531\u9875\u9762\u5173\u6389\u9762\u677f\u3001\u6253\u5f00\u8be6\u60c5\u3002
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SignInSheet(ui: ModelSetupUi, kind: SignInKind, actions: SignInSheetActions) {
    val c = OrbitTheme.colors
    ModalBottomSheet(
        onDismissRequest = actions.dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        shape = OrbitShapes.SheetTop,
    ) {
        SignInSheetBody(ui, kind, actions)
    }
}

/** \u9762\u677f\u91cc\u7684\u5185\u5bb9(\u4e0d\u5e26\u9762\u677f\u672c\u8eab,\u4fbf\u4e8e\u6d4b\u8bd5)\u3002 */
@Composable
internal fun SignInSheetBody(ui: ModelSetupUi, kind: SignInKind, actions: SignInSheetActions) {
    val (_, running, failure) = ui.signInState(kind)
    val code = ui.accountSignIn.userCode.takeIf { running && kind == SignInKind.Xai && it.isNotBlank() }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 20.dp).testTag("signin-sheet-${kind.tag}")) {
        when {
            code != null -> DeviceCodeBody(ui.accountSignIn, code) { actions.cancel(kind) }
            // \u540c\u4e00\u65f6\u523b\u53ea\u6709\u4e00\u6b21\u767b\u5f55:\u522b\u5bb6\u6b63\u5728\u767b\u5f55\u65f6\u8fd9\u91cc\u4e0d\u80fd\u5f00\u59cb
            else -> IntroBody(kind, running, failure, busy = !running && (ui.chatGptSignIn == ListState.Running || ui.accountSignIn.running), actions)
        }
    }
}

@Composable
private fun IntroBody(kind: SignInKind, running: Boolean, failure: String?, busy: Boolean, actions: SignInSheetActions) {
    val c = OrbitTheme.colors
    Text(ModelsCopy.signInTitle(kind), Modifier.fillMaxWidth(), style = OrbitType.Title, color = c.ink, textAlign = TextAlign.Center)
    Text(ModelsCopy.signInBody(kind), Modifier.padding(top = 10.dp), style = OrbitType.Caption, color = c.ink2)
    ModelsCopy.signInRisk(kind)?.let { Note(it, c.warnSoft, c.warn, Modifier.testTag("signin-risk")) }
    ModelsCopy.signInInfo(kind)?.let { Note(it, c.fill, c.ink2) }
    OrbitButton(
        ModelsCopy.signInStart(kind), { actions.start(kind) },
        Modifier.fillMaxWidth().padding(top = 16.dp).testTag("signin-start"), enabled = !running && !busy,
    )
    if (busy) Text(ModelsCopy.SIGN_IN_BUSY, Modifier.padding(top = 10.dp).testTag("signin-busy"), style = OrbitType.Caption, color = c.ink2)
    if (running) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(ModelsCopy.signInWaiting(kind), Modifier.weight(1f), style = OrbitType.Caption, color = c.ink2)
            Text(
                ModelSetupCopy.CANCEL,
                Modifier.clickable { actions.cancel(kind) }.padding(start = 12.dp, top = 4.dp, bottom = 4.dp).testTag("signin-cancel"),
                style = OrbitType.Caption, color = c.accent,
            )
        }
    }
    failure?.let {
        Text(it, Modifier.padding(top = 10.dp).testTag("signin-failed"), style = OrbitType.Caption, color = c.bad)
    }
    if (kind.keyPreset != null && !running) {
        OrbitButton(
            ModelsCopy.SIGN_IN_USE_KEY, { actions.useApiKey(kind) },
            Modifier.fillMaxWidth().padding(top = 4.dp).testTag("signin-use-key"), kind = ButtonKind.Text, size = ButtonSize.Medium,
        )
    }
}

/** xAI \u8bbe\u5907\u7801:\u548c\u6d4f\u89c8\u5668\u786e\u8ba4\u9875\u4e0a\u4e00\u6837\u7684\u77ed\u7801\u3001\u6709\u6548\u671f;\u590d\u5236\u5e76\u91cd\u65b0\u6253\u5f00\u786e\u8ba4\u9875;\u7b49\u5f85\u4e2d\u53ef\u4ee5\u53d6\u6d88\u3002 */
@Composable
private fun DeviceCodeBody(s: AccountSignInUi, code: String, cancel: () -> Unit) {
    val c = OrbitTheme.colors
    val context = LocalContext.current
    Text(ModelsCopy.XAI_CODE_TITLE, Modifier.fillMaxWidth(), style = OrbitType.Title, color = c.ink, textAlign = TextAlign.Center)
    Text(
        ModelsCopy.XAI_CODE_BODY, Modifier.fillMaxWidth().padding(top = 10.dp),
        style = OrbitType.Caption, color = c.ink2, textAlign = TextAlign.Center,
    )
    Text(
        code, Modifier.fillMaxWidth().padding(top = 16.dp).testTag("signin-code"),
        fontFamily = FontFamily.Monospace, style = OrbitType.Display, letterSpacing = 4.sp,
        fontWeight = FontWeight.SemiBold, color = c.ink, textAlign = TextAlign.Center,
    )
    if (s.expiresAtMs > 0) {
        val minutes = ((s.expiresAtMs - System.currentTimeMillis()) / 60_000).coerceAtLeast(1)
        Text(ModelsCopy.codeValid(minutes.toInt()), Modifier.fillMaxWidth().padding(top = 4.dp), style = OrbitType.Hint, color = c.ink3, textAlign = TextAlign.Center)
    }
    OrbitButton(
        ModelsCopy.XAI_CODE_COPY_REOPEN, { copyAndReopen(context, code, s.openUrl) },
        Modifier.fillMaxWidth().padding(top = 16.dp).testTag("signin-copy-reopen"), kind = ButtonKind.Tonal,
    )
    Text(
        ModelsCopy.XAI_CODE_WAITING, Modifier.fillMaxWidth().padding(top = 14.dp),
        style = OrbitType.Caption, color = c.ink2, textAlign = TextAlign.Center,
    )
    OrbitButton(
        ModelSetupCopy.CANCEL, cancel, Modifier.fillMaxWidth().padding(top = 4.dp).testTag("signin-cancel"),
        kind = ButtonKind.Text, size = ButtonSize.Medium,
    )
}

@Composable
private fun Note(text: String, bg: Color, fg: Color, modifier: Modifier = Modifier) {
    Text(
        text, modifier.fillMaxWidth().padding(top = 12.dp).background(bg, OrbitShapes.Chip).padding(horizontal = 12.dp, vertical = 10.dp),
        style = OrbitType.Hint, color = fg,
    )
}

private fun copyAndReopen(context: Context, code: String, url: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("code", code))
    Toast.makeText(context, tr(R.string.account_signin_copied), Toast.LENGTH_SHORT).show()
    if (url.isNotBlank()) com.orbit.assistant.ui.openInSystemBrowser(context, url)
}
