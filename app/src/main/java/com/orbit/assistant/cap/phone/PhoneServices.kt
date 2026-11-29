package com.orbit.assistant.cap.phone

import android.content.Context
import com.orbit.assistant.cap.phone.setup.BuiltinShellManager
import com.orbit.assistant.cap.phone.setup.BuiltinShellRecovery
import com.orbit.assistant.cap.phone.setup.PairingCoordinator
import com.orbit.assistant.cap.phone.setup.PhoneSetupPrompt
import com.orbit.assistant.cap.phone.shell.BuiltinShellConnection
import com.orbit.assistant.cap.phone.shell.HelperHub
import com.orbit.assistant.cap.phone.shell.SharedShell
import com.orbit.assistant.core.device.shell.BuiltinShellControl
import com.orbit.assistant.settings.RecoverySettings

/**
 * \u624b\u673a\u80fd\u529b\u5728 Orbit \u8fdb\u7a0b\u91cc\u7684\u670d\u52a1,\u7531 App \u5efa\u4e00\u4efd\u3001\u7ecf [Owner] \u7ed9\u51fa:\u5185\u7f6e\u52a9\u624b(\u4ea4\u63a5\u843d\u70b9\u3001\u914d\u5bf9\u4e0e\u770b\u95e8\u72d7\u3001
 * \u81ea\u52a8\u6062\u590d\u4e0e\u6388\u6743)\u3001\u4efb\u52a1\u548c\u542f\u52a8\u6062\u590d\u5171\u7528\u7684\u90a3\u6761 shell \u8fde\u63a5\u3001\u914d\u5bf9\u6d41\u7a0b\u3001\u300c\u53bb\u8bbe\u7f6e\u300d\u63d0\u793a\u3002
 * \u52a9\u624b\u8fdb\u7a0b(HelperMain\u3001ShellService)\u8dd1\u5728 shell \u8eab\u4efd\u4e0b,\u6ca1\u6709 App \u5bf9\u8c61,\u4e0d\u7ecf\u8fd9\u91cc\u3002
 */
class PhoneServices(context: Context) {
    private val app = context.applicationContext

    /** \u52a9\u624b\u4ea4\u6765 Binder \u7684\u843d\u70b9:\u52a9\u624b\u53ea\u8ba4\u4e00\u4e2a\u8fdb\u7a0b\u91cc\u7684\u4e00\u4e2a\u843d\u70b9\u3002 */
    val hub = HelperHub(app)

    /** Opt-in incoming SMS login and process-wide single-attempt admission. */
    val smsLogin by lazy { com.orbit.assistant.cap.phone.sms.SmsLoginRuntime(app) }

    /** \u914d\u5bf9\u3001\u7ecf adbd \u8d77\u52a9\u624b\u3001\u770b\u95e8\u72d7\u3002 */
    val shellManager = BuiltinShellManager(app, hub) { recoverySettings.consent.value }

    /** \u5185\u7f6e\u52a9\u624b\u672c\u8eab(\u72b6\u6001\u3001\u914d\u5bf9\u3001\u91cd\u8bd5\u3001\u89e3\u9664\u914d\u5bf9)\u3002 */
    val shellControl: BuiltinShellControl get() = shellManager.engine

    /** \u81ea\u52a8\u6062\u590d\u4e0e\u6388\u6743\u5f00\u5173\u7684\u8bbe\u7f6e\u3002 */
    val recoverySettings: RecoverySettings by lazy { RecoverySettings(RecoverySettings.prefs(app)) }

    /** \u81ea\u52a8\u6062\u590d\u4e0e\u90a3\u51e0\u9879\u6388\u6743\u5f00\u5173\u3002 */
    val recovery: BuiltinShellRecovery by lazy { BuiltinShellRecovery(app, shellManager.commandRunner, recoverySettings, shellControl) }

    /** \u4efb\u52a1\u4e0e\u542f\u52a8\u6062\u590d\u5171\u7528\u7684\u90a3\u6761 shell \u8fde\u63a5\u3002 */
    val sharedShell = SharedShell { BuiltinShellConnection(hub) { shellManager.need() } }

    /** \u4e00\u6b21\u914d\u5bf9\u7684\u5168\u8fc7\u7a0b\u3002 */
    val pairing: PairingCoordinator by lazy { PairingCoordinator(app, shellControl) }

    /** \u4efb\u52a1\u8981\u7528\u624b\u673a\u3001\u52a9\u624b\u5374\u6ca1\u5728\u8fd0\u884c\u65f6\u7684\u63d0\u793a\u3002 */
    val setupPrompt = PhoneSetupPrompt(app)

    /** \u7ed9\u51fa\u8fdb\u7a0b\u91cc\u90a3\u4e00\u4efd\u7684 Application\u3002 */
    interface Owner {
        val phone: PhoneServices
    }

    companion object {
        fun of(context: Context): PhoneServices = (context.applicationContext as? Owner)?.phone
            ?: error("the Application (${context.applicationContext.javaClass.name}) must implement PhoneServices.Owner to give the phone's shared services")
    }
}
