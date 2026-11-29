package com.orbit.assistant.settings.ui

import com.orbit.assistant.R
import androidx.compose.ui.res.stringResource
import com.orbit.assistant.ui.components.keepsKeyboard
import com.orbit.assistant.about.Diagnostics
import com.orbit.assistant.about.DiagnosticsCollector
import com.orbit.assistant.about.setupInputs
import android.content.ClipData
import android.content.ClipboardManager
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import com.orbit.assistant.ui.components.OrbitDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import com.orbit.assistant.ui.components.OrbitTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.orbit.assistant.core.device.shell.BuiltinShellFailure
import com.orbit.assistant.core.device.shell.BuiltinShellFix
import com.orbit.assistant.core.device.shell.BuiltinShellStatus
import com.orbit.assistant.core.device.shell.HelperRestart
import com.orbit.assistant.core.device.shell.PairingCode
import com.orbit.assistant.core.device.shell.PairingNotifyIssue
import com.orbit.assistant.core.device.shell.PhoneSetupFlow
import com.orbit.assistant.core.device.shell.SetupPhase
import com.orbit.assistant.core.device.shell.SetupStep
import com.orbit.assistant.core.device.shell.SetupView
import com.orbit.assistant.core.device.shell.StepMark
import com.orbit.assistant.settings.SystemStatus
import com.orbit.assistant.cap.phone.PhoneServices
import com.orbit.assistant.ui.components.PageBackground
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.TopBar
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.components.ValueTone
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.components.TileTone
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.ButtonKind
import com.orbit.assistant.ui.components.ButtonSize
import com.orbit.assistant.ui.components.cardSurface
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.ProgressDots
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitRadius
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.orbit.assistant.chat.ui.StepRow
import com.orbit.assistant.memory.ui.Link
import com.orbit.assistant.settings.ui.models.refresh
import com.orbit.assistant.setup.ui.Onboarding
import com.orbit.assistant.setup.ui.OnboardingStep
import com.orbit.assistant.ui.DiagnosticsSheet

/** \u7528\u6237\u786e\u8ba4\u505a\u597d\u7684\u51e0\u6b65,\u8f6c\u5c4f\u3001\u8fdb\u540e\u53f0\u540e\u8fd8\u5728\u3002 */
private val StepSetSaver = Saver<Set<SetupStep>, String>(
    save = { set -> set.joinToString(",") { it.name } },
    restore = { s -> s.split(',').mapNotNull { n -> SetupStep.entries.firstOrNull { it.name == n } }.toSet() },
)

/**
 * \u300c\u8bbe\u7f6e\u624b\u673a\u64cd\u4f5c\u300d\u5f15\u5bfc\u9875:\u63a5\u4e0a\u5b9e\u65f6\u72b6\u6001\u3002\u6bcf\u4e00\u6b65\u6309\u7cfb\u7edf\u5f00\u5173\u81ea\u52a8\u6253\u52fe,\u8bfb\u4e0d\u5230\u6216\u8bfb\u4e0d\u51c6\u65f6\u7528\u6237\u70b9\u300c\u6211\u5df2\u7ecf\u6253\u5f00\u4e86,\u4e0b\u4e00\u6b65\u300d;
 * \u70b9\u6e05\u5355\u91cc\u524d\u9762\u7684\u67d0\u4e00\u6b65\u53ef\u4ee5\u56de\u53bb\u91cd\u505a\u3002\u505c\u5728\u914d\u5bf9\u4e00\u6b65\u65f6\u5f00\u59cb\u627e\u914d\u5bf9\u7a97\u53e3:\u65e0\u969c\u788d\u5f00\u7740\u5c31\u7531 Orbit \u81ea\u5df1\u8bfb\u914d\u5bf9\u7801,\u5426\u5219\u53d1\u5e26\u8f93\u5165\u6846\u7684\u901a\u77e5\u3002
 * [repair] \u662f\u4ece\u8bbe\u7f6e\u9875\u300c\u91cd\u65b0\u914d\u5bf9\u300d\u8fdb\u6765\u7684\u3002
 */
@Composable
fun PhoneSetupScreen(status: SystemStatus, repair: Boolean, onFix: (Fix) -> Unit, onboarding: Boolean = false, onClose: () -> Unit) {
    val context = LocalContext.current
    val phone = remember { PhoneServices.of(context) }
    val pairing = phone.pairing
    val discovery by phone.shellControl.pairingDiscovery.collectAsState()
    val scanning by phone.shellManager.scanningPorts.collectAsState()
    val shell = status.builtinShell
    var repairStarted by rememberSaveable { mutableStateOf(false) }
    if (repair && !repairStarted) { repairStarted = true; pairing.startRepair() }
    val repairing by pairing.repairing.collectAsState()
    var confirmed by rememberSaveable(stateSaver = StepSetSaver) { mutableStateOf(emptySet<SetupStep>()) }
    var revisit by rememberSaveable { mutableStateOf<SetupStep?>(null) }
    var askedNotifications by rememberSaveable { mutableStateOf(false) }
    var accessibilitySkipped by rememberSaveable { mutableStateOf(false) }

    var diagnosticsOpen by rememberSaveable { mutableStateOf(false) }
    var usbAsked by rememberSaveable { mutableStateOf(false) }
    var stalledMs by remember { mutableLongStateOf(0L) }

    val inputs = status.setupInputs(discovery, repairing, accessibilitySkipped, confirmed, revisit, stalledMs, usbAsked)
    val view = PhoneSetupFlow.view(inputs)
    // \u505c\u5728\u540c\u4e00\u5904\u6ca1\u6709\u8fdb\u5c55\u65f6\u8ba1\u65f6,\u6362\u4e86\u5730\u65b9\u4ece\u5934\u7b97;\u5230\u4e86\u65f6\u9650\u5c31\u4e0d\u7528\u518d\u6570
    val stallPoint = PhoneSetupFlow.stallPoint(view)
    LaunchedEffect(stallPoint) {
        stalledMs = 0L
        if (stallPoint == null) return@LaunchedEffect
        val start = SystemClock.elapsedRealtime()
        while (stalledMs < PhoneSetupFlow.STALL_MS) {
            delay(1_000L)
            stalledMs = SystemClock.elapsedRealtime() - start
        }
    }
    // \u300c\u6539\u7528\u7535\u8111\u542f\u52a8\u300d\u51fa\u73b0\u8fc7\u5c31\u7559\u7740,\u4e0d\u56e0\u4e3a\u53c8\u5f00\u59cb\u8fde\u63a5\u800c\u6536\u56de
    LaunchedEffect(view.usbFallback) { if (view.usbFallback) usbAsked = true }
    // \u56de\u53bb\u91cd\u505a\u7684\u90a3\u4e00\u6b65:\u8bfb\u5230\u5b83\u4ece\u5173\u7740\u53d8\u6210\u5f00\u7740,\u5c31\u81ea\u52a8\u56de\u5230\u539f\u6765\u7684\u6b65\u9aa4,\u4e0d\u7528\u518d\u70b9
    val revisitDetected = revisit?.let { PhoneSetupFlow.detected(it, inputs) }
    var revisitSawOff by rememberSaveable(revisit) { mutableStateOf(false) }
    LaunchedEffect(revisit, revisitDetected) {
        if (revisitDetected == false) revisitSawOff = true
        else if (revisitDetected == true && revisitSawOff) revisit = null
    }
    // \u5f00\u59cb\u8fde\u63a5\u6216\u5df2\u7ecf\u6210\u529f:\u4ee5\u52a9\u624b\u4e3a\u51c6,\u4e0d\u518d\u505c\u5728\u56de\u5934\u7684\u90a3\u4e00\u6b65
    LaunchedEffect(view.phase) { if (view.phase == SetupPhase.Working || view.phase == SetupPhase.Success) revisit = null }
    // \u5230\u4e86\u914d\u5bf9\u4e00\u6b65:\u5f00\u59cb\u627e\u914d\u5bf9\u7a97\u53e3;\u901a\u77e5\u6ca1\u5141\u8bb8\u5c31\u5728\u8fd9\u65f6\u8bf7\u6c42(\u914d\u5bf9\u7801\u8981\u586b\u5728\u901a\u77e5\u91cc)\u3002
    // \u300c\u914d\u5bf9\u300d\u901a\u77e5\u88ab\u5173\u6389\u8981\u53bb\u7cfb\u7edf\u8bbe\u7f6e\u91cc\u5f00,\u4e0d\u81ea\u52a8\u8df3\u8fc7\u53bb,\u9875\u9762\u4e0a\u7ed9\u6309\u94ae
    LaunchedEffect(view.current) {
        if (view.current == SetupStep.PairingCode) pairing.begin()
    }
    // \u505c\u5728\u914d\u5bf9\u4e00\u6b65\u65f6\u79bb\u5f00\u5f15\u5bfc\u9875,\u591a\u534a\u662f\u81ea\u5df1\u5207\u53bb\u7cfb\u7edf\u8bbe\u7f6e\u6253\u5f00\u914d\u5bf9\u7a97\u53e3(\u4e0d\u4e00\u5b9a\u70b9\u300c\u53bb\u65e0\u7ebf\u8c03\u8bd5\u300d):\u4ece\u8fd9\u65f6\u8d77\u518d\u770b 10 \u5206\u949f,
    // \u514d\u5f97\u5f15\u5bfc\u9875\u653e\u4e45\u4e86,\u8bfb\u914d\u5bf9\u7801\u3001\u5f39\u586b\u7801\u901a\u77e5\u90fd\u5df2\u7ecf\u505c\u4e86
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (view.current == SetupStep.PairingCode) pairing.begin()
    }
    // \u8d70\u5230\u914d\u5bf9\u4e00\u6b65\u540e\u65e0\u969c\u788d\u88ab\u7cfb\u7edf\u65ad\u5f00:\u4e0d\u9000\u56de\u65e0\u969c\u788d\u4e00\u6b65,
    // \u548c\u8df3\u8fc7\u4e00\u6837\u7559\u5728\u914d\u5bf9\u4e00\u6b65\u3001\u6539\u8bf4\u5728\u901a\u77e5\u91cc\u586b;\u53c8\u8fde\u4e0a\u4e86\u7167\u6837\u81ea\u5df1\u8bfb
    LaunchedEffect(view.current) {
        if (view.current == SetupStep.PairingCode) accessibilitySkipped = true
    }
    val notificationsOff = view.notifyIssue == PairingNotifyIssue.NotificationsOff
    LaunchedEffect(notificationsOff) {
        if (notificationsOff && !askedNotifications) {
            askedNotifications = true
            onFix(Fix.AllowNotifications)
        }
    }
    LaunchedEffect(view.phase) { if (view.phase == SetupPhase.Success) phone.setupPrompt.clear() }
    // \u6253\u5f00\u5f15\u5bfc\u9875\u65f6\u628a\u300c\u7528\u7535\u8111\u542f\u52a8\u300d\u7684\u811a\u672c\u5907\u597d(\u52a9\u624b\u4e0d\u5728\u65f6\u5e26\u65b0\u53e3\u4ee4)
    LaunchedEffect(Unit) { phone.shellManager.usbScript.refresh() }
    val usbCommand = remember { phone.shellManager.usbScript.command() }

    val copyUsbCommand = {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(PhoneSetupCopy.USB_TITLE, usbCommand))
        Toast.makeText(context, PhoneSetupCopy.USB_COPIED, Toast.LENGTH_SHORT).show()
    }
    // \u6ca1\u914d\u597d\u5c31\u4e0d\u8bbe\u7f6e\u4e86:\u64a4\u6389\u914d\u5bf9\u901a\u77e5\u3001\u4e0d\u518d\u627e\u914d\u5bf9\u7a97\u53e3(\u586b\u7801\u901a\u77e5\u4e00\u5230\u914d\u5bf9\u4e00\u6b65\u5c31\u653e\u8fdb\u901a\u77e5\u680f,\u4e0d\u64a4\u4f1a\u6302\u7740;end \u4e5f\u7ed3\u675f\u91cd\u65b0\u914d\u5bf9)\u3002
    // \u6b63\u5728\u914d\u5bf9\u3001\u8fde\u63a5\u65f6\u8ba9\u5b83\u505a\u5b8c,\u914d\u597d\u4e86\u7559\u7740\u300c\u914d\u5bf9\u6210\u529f\u300d
    val close = {
        if (view.phase == SetupPhase.Guide || view.phase == SetupPhase.Failed) pairing.end() else pairing.cancelRepair()
        onClose()
    }
    BackHandler(onBack = close)
    PhoneSetupContent(
        view = view,
        onStepAction = { step ->
            when (step) {
                SetupStep.DeveloperOptions -> onFix(Fix.OpenAboutPhone)
                SetupStep.UsbDebugging -> onFix(Fix.OpenUsbDebugging)
                SetupStep.Accessibility -> onFix(Fix.OpenAccessibility)
                SetupStep.WirelessDebugging -> onFix(Fix.OpenDeveloperOptions)
                SetupStep.PairingCode -> { pairing.begin(); onFix(Fix.OpenWirelessDebugging) }
                SetupStep.Connect -> Unit
            }
        },
        onFailureFix = { fix ->
            when (fix) {
                BuiltinShellFix.Retry -> onFix(Fix.RetryPhoneHelper)
                BuiltinShellFix.RePair -> { pairing.begin(); onFix(Fix.OpenWirelessDebugging) }
                BuiltinShellFix.OpenWifi -> onFix(Fix.OpenWifi)
                BuiltinShellFix.OpenWirelessDebugging -> onFix(Fix.OpenWirelessDebugging)
                BuiltinShellFix.RunUsbCommand -> copyUsbCommand()
            }
        },
        onAllowNotifications = { onFix(Fix.AllowNotifications) },
        onOpenPairingChannel = { onFix(Fix.OpenPairingChannel) },
        headsUpLowered = status.notificationsAllowed && (status.attentionLowered || status.resultLowered),
        onOpenHeadsUp = { onFix(if (status.attentionLowered) Fix.OpenAttentionChannel else Fix.OpenResultChannel) },
        onConfirmStep = { step -> confirmed = confirmed + step; revisit = null },
        onSubmit = { code, port -> pairing.submit(code, port) },
        onClose = close,
        onAppInfo = { onFix(Fix.OpenAppInfo) },
        onSkipAccessibility = { accessibilitySkipped = true; revisit = null },
        onRevisit = { step -> revisit = step },
        onboarding = onboarding,
        onDiagnostics = { diagnosticsOpen = true },
        scanning = scanning,
        onConnectPort = { port ->
            phone.pairing.scope.launch {
                phone.sharedShell.reconnect()
                phone.shellManager.connectWithPort(port)
            }
        },
        usbCommand = usbCommand,
        onAskUsb = { usbAsked = true },
        onCopyUsbCommand = copyUsbCommand,
    )
    // \u5361\u5728\u54ea\u4e00\u6b65\u90fd\u80fd\u628a\u8bca\u65ad\u4fe1\u606f\u53d1\u7ed9\u4f5c\u8005:\u7528\u7684\u662f\u5f15\u5bfc\u9875\u6b64\u523b\u7684\u8f93\u5165,\u7528\u6237\u786e\u8ba4\u8fc7\u7684\u6b65\u9aa4\u4e5f\u5728\u91cc\u9762
    if (diagnosticsOpen) {
        DiagnosticsSheet(load = { Diagnostics.render(DiagnosticsCollector.collect(context, status, inputs)) }, onDismiss = { diagnosticsOpen = false })
    }
}

/**
 * \u4e0d\u5e26\u72b6\u6001\u7684\u5f15\u5bfc\u9875,\u4fbf\u4e8e\u6d4b\u8bd5\u3002\u6b65\u9aa4\u662f\u4e00\u5f20\u7f16\u53f7\u6e05\u5355:\u505a\u5b8c\u7684\u6253\u52fe,\u5f53\u524d\u4e00\u6b65\u4eae\u8d77\u5e76\u5e26\u6309\u94ae,\u540e\u9762\u7684\u53d8\u7070\u3002
 * \u8bfb\u5f00\u5173\u7684\u51e0\u6b65\u90fd\u6709 [onConfirmStep](\u300c\u6211\u5df2\u7ecf\u6253\u5f00\u4e86,\u4e0b\u4e00\u6b65\u300d);\u505a\u5b8c\u7684\u6b65\u9aa4\u53ef\u4ee5\u70b9,[onRevisit] \u56de\u53bb\u91cd\u505a,\u4f20 null \u662f\u56de\u5230\u539f\u6765\u7684\u6b65\u9aa4\u3002
 * [onboarding] \u4e3a\u771f\u65f6\u662f\u9996\u6b21\u4e0a\u624b\u7684\u6700\u540e\u4e00\u6b65,\u5e95\u90e8\u591a\u4e00\u6392\u5206\u9875\u70b9\u3002[onSubmit] \u6536\u5230\u7684\u7801\u5df2\u7ecf\u6821\u9a8c\u8fc7\u662f 6 \u4f4d\u6570\u5b57\u3002
 * \u914d\u5bf9\u4e00\u6b65\u901a\u77e5\u53d1\u4e0d\u51fa\u6765\u65f6([SetupView.needsNotifications]),\u5148\u4fee\u901a\u77e5\u662f\u4e3b\u6309\u94ae:[onAllowNotifications] \u6216 [onOpenPairingChannel]\u3002
 * [onDiagnostics] \u4e0d\u4e3a\u7a7a\u65f6\u5e95\u90e8\u603b\u6709\u300c\u590d\u5236\u8bca\u65ad\u4fe1\u606f\u300d,\u5931\u8d25\u65f6\u51fa\u9519\u7684\u90a3\u4e00\u6b65\u91cc\u4e5f\u6709\u4e00\u4e2a\u3002
 * \u9664\u4e86\u6210\u529f,\u54ea\u4e2a\u9636\u6bb5\u5e95\u90e8\u90fd\u6709\u300c\u7a0d\u540e\u518d\u8bf4\u300d,\u8fd4\u56de\u4e5f\u603b\u80fd\u79bb\u5f00:\u4e0d\u628a\u7528\u6237\u56f0\u5728\u8fd9\u4e00\u9875\u3002
 * [scanning] \u4e3a\u771f\u65f6\u8fde\u63a5\u4e00\u6b65\u8bf4\u660e\u6b63\u5728\u672c\u673a\u627e\u7aef\u53e3;\u8fde\u4e0d\u4e0a\u65f6 [onConnectPort] \u6536\u7528\u6237\u586b\u7684\u65e0\u7ebf\u8c03\u8bd5\u7aef\u53e3(\u5df2\u6821\u9a8c 1–65535)\u3002
 * [usbCommand] \u4e0d\u4e3a\u7a7a\u65f6\u624d\u6709\u300c\u6539\u7528\u7535\u8111\u542f\u52a8\u300d:\u5e73\u65f6\u4e0d\u51fa\u73b0,\u53ea\u5728\u65e0\u7ebf\u8c03\u8bd5\u4e00\u6b65\u6709\u4e00\u884c\u300c\u627e\u4e0d\u5230\u65e0\u7ebf\u8c03\u8bd5?\u300d([onAskUsb]);
 * [SetupView.usbFallback] \u4e3a\u771f\u65f6,\u5728\u5f53\u524d\u8fd9\u4e00\u6b65\u91cc\u7ed9\u4e00\u5f20\u5361\u7247,\u662f\u4e00\u53e5\u8bf4\u660e\u3001\u547d\u4ee4\u548c\u590d\u5236\u6309\u94ae([onCopyUsbCommand])\u3002
 * [SetupPhase.Unavailable] \u65f6\u8fd9\u4e2a\u73af\u5883\u8bbe\u7f6e\u4e0d\u4e86\u624b\u673a\u64cd\u4f5c:\u53ea\u6709\u4e00\u5f20\u8bf4\u660e\u5361\u7247\u548c\u300c\u77e5\u9053\u4e86\u300d,\u4e0d\u5217\u6b65\u9aa4\u3002
 */
@Composable
fun PhoneSetupContent(
    view: SetupView,
    onStepAction: (SetupStep) -> Unit,
    onFailureFix: (BuiltinShellFix) -> Unit,
    onAllowNotifications: () -> Unit,
    onConfirmStep: (SetupStep) -> Unit,
    onSubmit: (code: String, port: Int?) -> Unit,
    onClose: () -> Unit,
    headsUpLowered: Boolean = false,
    onOpenHeadsUp: () -> Unit = {},
    onAppInfo: () -> Unit = {},
    onSkipAccessibility: () -> Unit = {},
    onRevisit: (SetupStep?) -> Unit = {},
    onboarding: Boolean = false,
    onOpenPairingChannel: () -> Unit = {},
    onDiagnostics: (() -> Unit)? = null,
    scanning: Boolean = false,
    onConnectPort: ((Int) -> Unit)? = null,
    usbCommand: String? = null,
    onAskUsb: () -> Unit = {},
    onCopyUsbCommand: () -> Unit = {},
) {
    val canRevisit = view.phase == SetupPhase.Guide || view.phase == SetupPhase.Failed
    fun revisitable(step: SetupStep) = canRevisit && step != view.current && step in PhoneSetupFlow.REVISITABLE &&
        view.marks.getValue(step) in setOf(StepMark.Done, StepMark.Skipped, StepMark.Failed)
    val c = OrbitTheme.colors
    PageBackground {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars)) {
            TopBar(PhoneSetupCopy.BAR_TITLE, OrbitIcons.Back, onClose, stringResource(R.string.back))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                if (view.phase == SetupPhase.Unavailable) {
                    // \u8fd9\u4e2a\u73af\u5883\u6ca1\u6709\u80fd\u8d77\u52a9\u624b\u7684\u8def:\u53ea\u8bf4\u660e,\u4e0d\u5217\u8d70\u4e0d\u901a\u7684\u6b65\u9aa4
                    GroupCard {
                        Column(Modifier.padding(16.dp).testTag("setup-unavailable")) {
                            Text(PhoneSetupCopy.UNAVAILABLE, style = OrbitType.Body, fontWeight = FontWeight.SemiBold, color = c.ink)
                            Text(
                                PhoneSetupCopy.UNAVAILABLE_REASON, Modifier.padding(top = 8.dp),
                                style = OrbitType.Body, color = c.ink2,
                            )
                        }
                    }
                } else {
                    if (view.phase == SetupPhase.Success) {
                        Text(
                            PhoneSetupCopy.SUCCESS_LINE, Modifier.padding(top = 4.dp, bottom = 16.dp).testTag("setup-success"),
                            style = OrbitType.Body, fontWeight = FontWeight.SemiBold, color = c.ok,
                        )
                    } else {
                        Text(
                            PhoneSetupCopy.INTRO, Modifier.padding(top = 4.dp, bottom = 16.dp),
                            style = OrbitType.Body, color = c.ink2,
                        )
                    }
                    GroupCard {
                        SetupStep.entries.forEach { step ->
                            StepRow(
                                step, view.marks.getValue(step), current = step == view.current, first = step.ordinal == 0,
                                onClick = if (revisitable(step)) ({ onRevisit(step) }) else null,
                            ) {
                                if (step == view.current) CurrentStepBody(
                                    step, view, onStepAction, onFailureFix, onAllowNotifications, onOpenPairingChannel, headsUpLowered, onOpenHeadsUp,
                                    onConfirmStep, onSubmit, onAppInfo, onSkipAccessibility, onRevisit, onDiagnostics, onConnectPort,
                                )
                                val working = step == SetupStep.Connect && view.phase == SetupPhase.Working
                                if (working) WorkingLine(scanning)
                                if (usbCommand != null && (step == view.current || working)) {
                                    if (view.usbFallback) UsbStartCard(view.restart, usbCommand, onCopyUsbCommand)
                                    else if (step == SetupStep.WirelessDebugging) LinkText(PhoneSetupCopy.USB_ASK, "setup-usb-ask", onAskUsb)
                                }
                            }
                        }
                    }
                    if (SetupStep.entries.any(::revisitable)) FooterNote(PhoneSetupCopy.REVISIT_NOTE)
                    if (view.phase != SetupPhase.Success) FooterNote(PhoneSetupCopy.SKIP_NOTE)
                }
            }
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)) {
                if (view.phase == SetupPhase.Success) {
                    Text(
                        PhoneSetupCopy.successNote(view.restart), Modifier.fillMaxWidth().padding(bottom = 10.dp),
                        style = OrbitType.Caption, color = c.ink3, textAlign = TextAlign.Center,
                    )
                }
                if (onboarding) ProgressDots(Onboarding.DOTS, Onboarding.dot(OnboardingStep.Phone), Modifier.padding(bottom = 8.dp))
                when (view.phase) {
                    SetupPhase.Success -> OrbitButton(
                        if (onboarding) PhoneSetupCopy.START_USING else PhoneSetupCopy.SUCCESS_DONE, onClose,
                        Modifier.fillMaxWidth().testTag("setup-done"),
                    )
                    SetupPhase.Unavailable -> OrbitButton(stringResource(R.string.ok_got_it), onClose, Modifier.fillMaxWidth().testTag("setup-got-it"))
                    // \u6b63\u5728\u8fde\u63a5\u3001\u8fde\u4e0d\u4e0a\u65f6\u4e5f\u80fd\u5148\u79bb\u5f00,\u4e4b\u540e\u5728\u8bbe\u7f6e\u91cc\u63a5\u7740\u5f04
                    SetupPhase.Guide, SetupPhase.Working, SetupPhase.Failed -> OrbitButton(
                        PhoneSetupCopy.LATER, onClose, Modifier.fillMaxWidth().testTag("setup-later"),
                        kind = ButtonKind.Text, size = ButtonSize.Medium,
                    )
                }
                onDiagnostics?.let {
                    OrbitButton(
                        PhoneSetupCopy.DIAGNOSTICS, it, Modifier.fillMaxWidth().testTag("setup-diagnostics"),
                        kind = ButtonKind.Text, size = ButtonSize.Small,
                    )
                }
            }
        }
    }
}

/**
 * \u53e6\u4e00\u6761\u8def:\u7528\u7535\u8111\u7ecf USB \u6570\u636e\u7ebf\u8d77\u52a9\u624b\u3002\u653e\u5728\u5f53\u524d\u8fd9\u4e00\u6b65\u91cc,\u548c\u8fd9\u4e00\u6b65\u7684\u5176\u4ed6\u63d0\u793a\u4e00\u6837\u662f\u4e00\u5757\u6d45\u8272\u5e95:\u6807\u9898\u3001\u4e00\u53e5\u8bf4\u660e\u3001\u547d\u4ee4\u548c\u590d\u5236\u6309\u94ae\u3002
 * \u52a9\u624b\u672c\u6765\u5c31\u662f\u8fd9\u6837\u8d77\u7684([HelperRestart.UsbCommand])\u65f6,\u6807\u9898\u8bf4\u300c\u518d\u8fd0\u884c\u4e00\u6b21\u300d\u3002
 */
@Composable
private fun UsbStartCard(restart: HelperRestart, command: String, onCopy: () -> Unit) {
    val c = OrbitTheme.colors
    val (title, body) = PhoneSetupCopy.usbCard(restart)
    Column(Modifier.padding(top = 10.dp).fillMaxWidth().background(c.accentSoft, OrbitShapes.Chip).padding(12.dp).testTag("setup-usb")) {
        Text(title, style = OrbitType.Body.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
        Text(body, Modifier.padding(top = 2.dp), style = OrbitType.Caption, color = c.ink2)
        Text(
            command, Modifier.padding(top = 8.dp).fillMaxWidth().background(c.fill, OrbitShapes.Tile).padding(10.dp).testTag("setup-usb-command"),
            fontFamily = FontFamily.Monospace, style = OrbitType.Hint, color = c.ink,
        )
        PillButton(PhoneSetupCopy.USB_COPY, primary = false, tag = "setup-usb-copy", onClick = onCopy)
    }
}

@Composable
private fun StepRow(step: SetupStep, mark: StepMark, current: Boolean, first: Boolean, onClick: (() -> Unit)?, body: @Composable () -> Unit) {
    val copy = PhoneSetupCopy.step(step)
    val c = OrbitTheme.colors
    Box(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).testTag("setup-step-${step.name}")) {
        if (!first) Box(Modifier.padding(start = 58.dp).fillMaxWidth().height(0.5.dp).background(c.hair))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            StepBadge(step.ordinal + 1, mark)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        copy.title, Modifier.weight(1f), style = OrbitType.Body,
                        fontWeight = if (mark == StepMark.Current || mark == StepMark.Failed) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (mark == StepMark.Todo || mark == StepMark.Skipped) c.ink3 else c.ink,
                    )
                    if (mark == StepMark.Done) RowValue(copy.done, ValueTone.Ok)
                    if (mark == StepMark.Skipped) RowValue(PhoneSetupCopy.ACCESSIBILITY_SKIPPED)
                }
                if (!current) Text(copy.brief, Modifier.padding(top = 2.dp), style = OrbitType.Caption, color = if (mark == StepMark.Todo) c.ink3 else c.ink2)
                body()
            }
        }
    }
}

@Composable
private fun StepBadge(n: Int, mark: StepMark) {
    val c = OrbitTheme.colors
    val bg = when (mark) {
        StepMark.Done -> c.ok
        StepMark.Current -> c.accent
        StepMark.Failed -> c.bad
        StepMark.Todo, StepMark.Skipped -> c.greySoft
    }
    Box(Modifier.size(28.dp).background(bg, CircleShape), contentAlignment = Alignment.Center) {
        when (mark) {
            StepMark.Done -> Icon(OrbitIcons.Check, null, Modifier.size(15.dp), tint = c.onAccent)
            StepMark.Failed -> Icon(OrbitIcons.Exclaim, null, Modifier.size(15.dp), tint = c.onAccent)
            else -> Text("$n", style = OrbitType.Caption.copy(fontWeight = FontWeight.Bold), color = if (mark == StepMark.Todo || mark == StepMark.Skipped) c.ink3 else c.onAccent)
        }
    }
}

@Composable
private fun CurrentStepBody(
    step: SetupStep,
    view: SetupView,
    onStepAction: (SetupStep) -> Unit,
    onFailureFix: (BuiltinShellFix) -> Unit,
    onAllowNotifications: () -> Unit,
    onOpenPairingChannel: () -> Unit,
    headsUpLowered: Boolean,
    onOpenHeadsUp: () -> Unit,
    onConfirmStep: (SetupStep) -> Unit,
    onSubmit: (String, Int?) -> Unit,
    onAppInfo: () -> Unit,
    onSkipAccessibility: () -> Unit,
    onRevisit: (SetupStep?) -> Unit,
    onDiagnostics: (() -> Unit)?,
    onConnectPort: ((Int) -> Unit)?,
) {
    val copy = PhoneSetupCopy.step(step)
    Text(copy.body, Modifier.padding(top = 2.dp), style = OrbitType.Caption, color = OrbitTheme.colors.ink2)
    view.failure?.let { f ->
        val fc = PhoneSetupCopy.failure(f.reason)
        Column(
            Modifier.padding(top = 10.dp).fillMaxWidth().background(OrbitTheme.colors.badSoft, OrbitShapes.Chip).padding(12.dp),
        ) {
            Text(fc.title, style = OrbitType.Body.copy(fontWeight = FontWeight.SemiBold), color = OrbitTheme.colors.bad)
            Text(fc.body, Modifier.padding(top = 2.dp), style = OrbitType.Caption, color = OrbitTheme.colors.ink2)
        }
        // \u8981\u518d\u8fd0\u884c USB \u547d\u4ee4\u65f6,\u4e0b\u9762\u7684\u5361\u7247\u91cc\u5c31\u6709\u547d\u4ee4\u548c\u590d\u5236\u6309\u94ae,\u4e0d\u518d\u91cd\u590d\u4e00\u4e2a
        if (f.fix != BuiltinShellFix.RunUsbCommand || !view.usbFallback) {
            PillButton(PhoneSetupCopy.fixLabel(f.fix), primary = true, tag = "setup-fix") { onFailureFix(f.fix) }
        }
        // \u81ea\u52a8\u627e\u4e0d\u5230\u7aef\u53e3:\u8ba9\u7528\u6237\u7167\u7740\u300c\u65e0\u7ebf\u8c03\u8bd5\u300d\u9875\u9762\u586b
        if (step == SetupStep.Connect && f.reason == BuiltinShellFailure.ConnectFailed) onConnectPort?.let { ConnectPort(it) }
        if (view.phase == SetupPhase.Failed) onDiagnostics?.let { LinkText(PhoneSetupCopy.DIAGNOSTICS, "setup-diagnostics-failed", it) }
    }
    // \u6ca1\u6210\u529f\u65f6\u6700\u53ef\u80fd\u7684\u539f\u56e0\u5728\u524d\u9762\u54ea\u4e00\u6b65:\u8bf4\u6e05\u695a,\u7ed9\u56de\u53bb\u7684\u6309\u94ae
    view.suspect?.let { s ->
        Text(
            PhoneSetupCopy.suspect(s),
            Modifier.padding(top = 10.dp).fillMaxWidth().background(OrbitTheme.colors.warnSoft, OrbitShapes.Chip).padding(12.dp)
                .testTag("setup-suspect"),
            style = OrbitType.Caption, color = OrbitTheme.colors.ink,
        )
        PillButton(PhoneSetupCopy.goBackTo(s.step), primary = view.failure == null, tag = "setup-suspect-back") { onRevisit(s.step) }
    }
    // \u6ca1\u6709\u65e0\u969c\u788d\u65f6\u914d\u5bf9\u7801\u53ea\u80fd\u586b\u5728\u901a\u77e5\u91cc:\u901a\u77e5\u53d1\u4e0d\u51fa\u6765\u5c31\u5148\u4fee\u5b83,\u8fd9\u662f\u8fd9\u4e00\u6b65\u7684\u4e3b\u6309\u94ae
    val fixNotificationsFirst = step == SetupStep.PairingCode && view.needsNotifications && !view.autoRead
    if (step == SetupStep.PairingCode) {
        when (view.notifyIssue) {
            PairingNotifyIssue.NotificationsOff -> {
                Text(PhoneSetupCopy.NEED_NOTIFICATIONS, Modifier.padding(top = 8.dp), style = OrbitType.Caption, color = OrbitTheme.colors.warn)
                PillButton(PhoneSetupCopy.ALLOW_NOTIFICATIONS, primary = fixNotificationsFirst, tag = "setup-notify-fix") { onAllowNotifications() }
            }
            PairingNotifyIssue.ChannelOff -> {
                Text(PhoneSetupCopy.PAIRING_CHANNEL_OFF, Modifier.padding(top = 8.dp), style = OrbitType.Caption, color = OrbitTheme.colors.warn)
                PillButton(PhoneSetupCopy.OPEN_PAIRING_CHANNEL, primary = fixNotificationsFirst, tag = "setup-notify-fix") { onOpenPairingChannel() }
            }
            // \u4e0d\u5f39\u51fa\u4e5f\u80fd\u4e0b\u62c9\u53bb\u586b:\u53ea\u63d0\u9192,\u4e0d\u62a2\u4e3b\u6309\u94ae;\u65e0\u969c\u788d\u5f00\u7740\u65f6\u7528\u4e0d\u4e0a\u901a\u77e5,\u4e0d\u63d0
            PairingNotifyIssue.NotHeadsUp -> if (!view.autoRead) {
                Text(
                    PhoneSetupCopy.PAIRING_LOWERED,
                    Modifier.padding(top = 10.dp).fillMaxWidth().background(OrbitTheme.colors.warnSoft, OrbitShapes.Chip).padding(12.dp)
                        .testTag("setup-pairing-lowered"),
                    style = OrbitType.Caption, color = OrbitTheme.colors.ink,
                )
                PillButton(PhoneSetupCopy.OPEN_HEADS_UP, primary = false, tag = "setup-pairing-lowered-open") { onOpenPairingChannel() }
            }
            null -> Unit
        }
        if (headsUpLowered && !view.needsNotifications) {
            Column(
                Modifier.padding(top = 10.dp).fillMaxWidth().background(OrbitTheme.colors.warnSoft, OrbitShapes.Chip).padding(12.dp)
                    .testTag("setup-heads-up"),
            ) {
                Text(PhoneSetupCopy.HEADS_UP_LOWERED, style = OrbitType.Body.copy(fontWeight = FontWeight.SemiBold), color = OrbitTheme.colors.warn)
            }
            PillButton(PhoneSetupCopy.OPEN_HEADS_UP, primary = false, tag = "setup-heads-up-open") { onOpenHeadsUp() }
        }
        if (view.autoRead) AutoReadHint() else NotifyGuide()
        if (view.portFound && !view.autoRead) Text(PhoneSetupCopy.PORT_FOUND, Modifier.padding(top = 8.dp), style = OrbitType.Caption, color = OrbitTheme.colors.ok)
    }
    // \u65e0\u969c\u788d\u4e00\u6b65\u63a8\u8350\u8df3\u8fc7:\u914d\u5bf9\u540e Orbit \u81ea\u5df1\u6253\u5f00,\u4e5f\u4e0d\u4f1a\u88ab\u300c\u53d7\u9650\u5236\u7684\u8bbe\u7f6e\u300d\u62e6\u4f4f
    val a11y = step == SetupStep.Accessibility
    if (a11y) PillButton(PhoneSetupCopy.ACCESSIBILITY_SKIP, primary = true, tag = "setup-skip-a11y", onClick = onSkipAccessibility)
    if (view.failure == null && copy.action != null) {
        PillButton(copy.action, primary = !a11y && !fixNotificationsFirst, tag = "setup-action") { onStepAction(step) }
    }
    if (a11y && view.showAppInfo) PillButton(PhoneSetupCopy.APP_INFO, primary = false, tag = "setup-app-info", onClick = onAppInfo)
    // \u8bfb\u5230\u7684\u5f00\u5173\u53ea\u662f\u53c2\u8003:\u7528\u6237\u8bf4\u6253\u5f00\u4e86\u5c31\u5f80\u4e0b\u8d70,\u54ea\u4e00\u6b65\u90fd\u4e0d\u4f1a\u5361\u6b7b
    if (step in PhoneSetupFlow.CONFIRMABLE) PillButton(PhoneSetupCopy.TURNED_ON_NEXT, primary = false, tag = "setup-confirm") { onConfirmStep(step) }
    if (step == SetupStep.PairingCode) ManualCode(askPort = !view.portFound, onSubmit = onSubmit)
    if (view.revisiting) LinkText(PhoneSetupCopy.REVISIT_BACK, "setup-revisit-back") { onRevisit(null) }
}

@Composable
private fun LinkText(text: String, tag: String?, onClick: () -> Unit) {
    Text(
        text, Modifier.padding(top = 6.dp).clickable(onClick = onClick).padding(vertical = 4.dp).then(if (tag != null) Modifier.testTag(tag) else Modifier),
        style = OrbitType.Caption, color = OrbitTheme.colors.accent,
    )
}

/** \u65e0\u969c\u788d\u5f00\u7740:\u53bb\u7cfb\u7edf\u8bbe\u7f6e\u524d\u8bf4\u4e00\u53e5,Orbit \u4f1a\u81ea\u5df1\u8bfb\u914d\u5bf9\u7801\u3002 */
@Composable
private fun AutoReadHint() {
    val c = OrbitTheme.colors
    Row(
        Modifier.padding(top = 10.dp).fillMaxWidth().background(c.okSoft, OrbitShapes.Chip)
            .padding(12.dp).testTag("setup-pairing-hint"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(OrbitIcons.Check, null, Modifier.size(20.dp), tint = c.ok)
        Column {
            Text(PhoneSetupCopy.AUTO_READ_HINT, style = OrbitType.Body.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
            // \u6709\u7684\u7cfb\u7edf\u4e00\u8fdb\u8bbe\u7f6e\u5c31\u505c\u6389 Orbit \u7684\u65e0\u969c\u788d\u3001\u51bb\u7ed3\u540e\u53f0:\u8bfb\u4e0d\u5230\u65f6\u586b\u7801\u901a\u77e5\u5df2\u7ecf\u5728\u901a\u77e5\u680f\u91cc\u4e86
            Text(PhoneSetupCopy.AUTO_READ_FALLBACK, Modifier.padding(top = 4.dp), style = OrbitType.Caption, color = c.ink2)
        }
    }
}

/** \u65e0\u969c\u788d\u6ca1\u5f00:\u7528\u4e09\u884c\u7f16\u53f7\u5c0f\u56fe\u793a\u8bf4\u6e05\u695a\u914d\u5bf9\u7801\u600e\u4e48\u586b\u8fdb\u901a\u77e5,\u4e0d\u7528\u79bb\u5f00\u914d\u5bf9\u7a97\u53e3\u3002 */
@Composable
private fun NotifyGuide() {
    val c = OrbitTheme.colors
    val icons = listOf(OrbitIcons.Phone, OrbitIcons.Bell, OrbitIcons.Key)
    Column(
        Modifier.padding(top = 10.dp).fillMaxWidth().background(c.accentSoft, OrbitShapes.Chip)
            .padding(12.dp).testTag("setup-pairing-guide"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PhoneSetupCopy.NOTIFY_GUIDE.forEachIndexed { i, line ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(22.dp).background(c.accent, CircleShape), contentAlignment = Alignment.Center) {
                    Text("${i + 1}", style = OrbitType.Hint.copy(fontWeight = FontWeight.Bold), color = c.onAccent)
                }
                Icon(icons[i], null, Modifier.size(18.dp), tint = c.accent)
                Text(line, Modifier.weight(1f), style = OrbitType.Body.copy(fontWeight = FontWeight.Medium), color = c.ink)
            }
        }
    }
}

/** \u901a\u77e5\u6ca1\u5f39\u51fa\u6765\u65f6\u7684\u515c\u5e95:\u5728 App \u91cc\u76f4\u63a5\u586b\u7801(\u627e\u4e0d\u5230\u914d\u5bf9\u7a97\u53e3\u65f6\u8fde\u5e26\u586b\u7aef\u53e3)\u3002 */
@Composable
private fun ManualCode(askPort: Boolean, onSubmit: (String, Int?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var code by rememberSaveable { mutableStateOf("") }
    var port by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Text(
        PhoneSetupCopy.MANUAL_TOGGLE, Modifier.padding(top = 8.dp).clickable { open = !open }.padding(vertical = 4.dp).testTag("setup-manual"),
        style = OrbitType.Caption, color = OrbitTheme.colors.accent,
    )
    if (!open) return
    Text(PhoneSetupCopy.MANUAL_HINT, style = OrbitType.Hint, color = OrbitTheme.colors.ink3)
    OrbitTextField(
        code, { code = it; error = null }, Modifier.fillMaxWidth().padding(top = 6.dp).keepsKeyboard().testTag("setup-code"),
        label = { Text(PhoneSetupCopy.CODE_LABEL) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
    )
    if (askPort) {
        OrbitTextField(
            port, { port = it; error = null }, Modifier.fillMaxWidth().padding(top = 6.dp).keepsKeyboard().testTag("setup-port"),
            label = { Text(PhoneSetupCopy.PORT_LABEL) }, supportingText = { Text(PhoneSetupCopy.PORT_HINT) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
    }
    error?.let { Text(it, Modifier.padding(top = 4.dp), style = OrbitType.Hint, color = OrbitTheme.colors.bad) }
    PillButton(PhoneSetupCopy.SUBMIT, primary = true, tag = "setup-submit") {
        val c = PairingCode.normalize(code)
        val p = if (askPort && port.isNotBlank()) PairingCode.port(port) else null
        error = when {
            c == null -> PhoneSetupCopy.CODE_INVALID
            askPort && port.isNotBlank() && p == null -> PhoneSetupCopy.PORT_INVALID
            else -> null
        }
        if (error == null && c != null) onSubmit(c, p)
    }
}

/** \u7528\u6237\u586b\u7684\u65e0\u7ebf\u8c03\u8bd5\u7aef\u53e3:\u53ef\u80fd\u6574\u6bb5\u7c98\u4e86\u300cIP \u5730\u5740\u548c\u7aef\u53e3\u300d(\u53d6\u6700\u540e\u4e00\u4e2a\u5192\u53f7\u540e\u9762)\u3001\u5e26\u7a7a\u683c\u6216\u5168\u89d2\u6570\u5b57;\u4e0d\u5728 1–65535 \u4e3a null\u3002 */
internal object ConnectPortInput {
    fun parse(text: String): Int? {
        val tail = text.substringAfterLast(':').substringAfterLast('\uff1a')
        val digits = tail.filterNot { it.isWhitespace() }.map { c -> if (c in '\uff10'..'\uff19') '0' + (c - '\uff10') else c }.joinToString("")
        return PairingCode.port(digits)
    }
}

/** \u8fde\u4e0d\u4e0a\u65f6\u7684\u515c\u5e95:\u586b\u300c\u65e0\u7ebf\u8c03\u8bd5\u300d\u9875\u9762\u4e0a\u7684\u7aef\u53e3,\u70b9\u300c\u8fde\u63a5\u300d\u3002 */
@Composable
private fun ConnectPort(onConnect: (Int) -> Unit) {
    var port by rememberSaveable { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    OrbitTextField(
        port, { port = it; invalid = false }, Modifier.fillMaxWidth().padding(top = 10.dp).keepsKeyboard().testTag("setup-connect-port"),
        label = { Text(PhoneSetupCopy.CONNECT_PORT_LABEL) },
        supportingText = { Text(if (invalid) PhoneSetupCopy.PORT_INVALID else PhoneSetupCopy.CONNECT_PORT_HINT, color = if (invalid) OrbitTheme.colors.bad else OrbitTheme.colors.ink3) },
        singleLine = true, isError = invalid,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    PillButton(PhoneSetupCopy.CONNECT_PORT_SUBMIT, primary = false, tag = "setup-connect-port-submit") {
        val p = ConnectPortInput.parse(port)
        invalid = p == null
        if (p != null) onConnect(p)
    }
}

@Composable
private fun WorkingLine(scanning: Boolean) {
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CircularProgressIndicator(Modifier.size(16.dp), color = OrbitTheme.colors.accent, strokeWidth = 2.dp)
        Text(
            if (scanning) PhoneSetupCopy.SCANNING_PORTS else PhoneSetupCopy.WORKING, Modifier.testTag("setup-working"),
            style = OrbitType.Caption, color = OrbitTheme.colors.ink2,
        )
    }
}

@Composable
private fun PillButton(text: String, primary: Boolean, tag: String? = null, onClick: () -> Unit) {
    OrbitButton(
        text, onClick, Modifier.padding(top = 10.dp).then(if (tag != null) Modifier.testTag(tag) else Modifier),
        kind = if (primary) ButtonKind.Primary else ButtonKind.Tonal, size = ButtonSize.Small,
    )
}

// ---------- \u8bbe\u7f6e\u9875\u300c\u9ad8\u7ea7\u300d ----------

/** \u300c\u9ad8\u7ea7\u300d\u5206\u7ec4\u91cc\u5185\u7f6e\u52a9\u624b\u7684\u4e09\u884c:\u72b6\u6001\u3001\u91cd\u65b0\u914d\u5bf9\u3001\u89e3\u9664\u914d\u5bf9(\u8981\u786e\u8ba4)\u3002\u6ca1\u914d\u5bf9\u8fc7\u65f6\u4e0d\u80fd\u89e3\u9664\u3002 */
@Composable
fun PhoneHelperSection(status: BuiltinShellStatus, onRepair: () -> Unit, onUnpair: () -> Unit, usbDebugging: Boolean = true) {
    var confirming by remember { mutableStateOf(false) }
    GroupCard {
        val (value, tone) = PhoneSetupCopy.statusValue(status)
        ListRow(OrbitIcons.Phone, PhoneSetupCopy.ROW_TITLE, PhoneSetupCopy.statusLine(status, usbDebugging), first = true) {
            RowValue(value, tone)
        }
        ListRow(OrbitIcons.Link, PhoneSetupCopy.REPAIR, note = PhoneSetupCopy.REPAIR_SUBTITLE, onClick = onRepair) {
            RowChevron()
        }
        val paired = status != BuiltinShellStatus.NotPaired
        ListRow(
            OrbitIcons.Close, PhoneSetupCopy.UNPAIR,
            titleColor = if (paired) OrbitTheme.colors.bad else OrbitTheme.colors.ink3, tone = if (paired) TileTone.Bad else TileTone.Neutral, onClick = if (paired) ({ confirming = true }) else null,
        )
    }
    if (confirming) {
        OrbitDialog(
            onDismissRequest = { confirming = false },
            title = { Text(PhoneSetupCopy.UNPAIR_TITLE) },
            text = { Text(PhoneSetupCopy.UNPAIR_BODY) },
            confirmButton = { TextButton({ confirming = false; onUnpair() }) { Text(PhoneSetupCopy.UNPAIR_CONFIRM, color = OrbitTheme.colors.bad) } },
            dismissButton = { TextButton({ confirming = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

// ---------- \u5bf9\u8bdd\u9875 ----------

/** \u4efb\u52a1\u8981\u7528\u624b\u673a\u800c\u624b\u673a\u64cd\u4f5c\u6ca1\u51c6\u5907\u597d\u65f6,\u4efb\u52a1\u5361\u7247\u4e0b\u9762\u7684\u4e00\u884c\u3002 */
@Composable
fun PhoneSetupLine(onOpen: () -> Unit) {
    val shape = OrbitShapes.Card
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp).cardSurface(OrbitTheme.colors, shape)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(PhoneSetupCopy.DEGRADED_LINE, Modifier.weight(1f), style = OrbitType.Caption, color = OrbitTheme.colors.ink2)
        Text(
            PhoneSetupCopy.DEGRADED_ACTION, Modifier.clickable(onClick = onOpen).padding(4.dp).testTag("phone-setup-open"),
            style = OrbitType.Body.copy(fontWeight = FontWeight.SemiBold), color = OrbitTheme.colors.accent,
        )
    }
}
