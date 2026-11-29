package com.orbit.assistant.calls

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.telecom.TelecomManager
import com.orbit.assistant.shell.IOrbitShell

/** Manages Orbit's own Telecom registration and ongoing-call permission. */
internal class CallTelecomAccess(private val context: Context) {
    private val telecom get() = context.getSystemService(TelecomManager::class.java)
    private val journal = context.getSharedPreferences("orbit_call_access", Context.MODE_PRIVATE)
    private val pkg = context.packageName.also { check(it.matches(Regex("[A-Za-z0-9_.]+"))) }
    private val user = Process.myUid() / 100_000
    private val boot get() = Settings.Global.getString(context.contentResolver, Settings.Global.BOOT_COUNT)
    @Volatile private var currentBootPrepared = false

    val supported: Boolean
        get() = Build.VERSION.SDK_INT >= 31 && user == 0 &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)

    fun hasPhonePermissions(): Boolean = listOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.CALL_PHONE)
        .all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    fun ready(): Boolean {
        if (!supported || !hasPhonePermissions()) return false
        val preparedHere = currentBootPrepared || boot?.let { it == journal.getString(PREPARED, null) } == true
        return preparedHere && managePermission()
    }

    /** Set up on an earlier boot and never undone: Android dropped it at restart, the user still wants it. */
    fun preparedOnEarlierBoot(): Boolean =
        preparedOnEarlierBoot(journal.getString(PREPARED, null), boot, currentBootPrepared)

    private fun managePermission(): Boolean = Build.VERSION.SDK_INT >= 31 &&
        runCatching { telecom?.hasManageOngoingCallsPermission() == true }.getOrDefault(false)

    private fun packageManagePermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.MANAGE_ONGOING_CALLS) == PackageManager.PERMISSION_GRANTED

    fun prepare(shell: IOrbitShell): String? {
        if (!supported) return "\u7535\u8bdd\u4f34\u4fa3\u6a21\u5f0f\u9700\u8981 Android 12 \u53ca\u4ee5\u4e0a\u3001\u4e3b\u7528\u6237\u53ca\u8fd0\u8425\u5546\u901a\u8bdd\u529f\u80fd"
        if (!hasPhonePermissions()) return "\u8bf7\u5728 Orbit \u7684\u7cfb\u7edf\u6743\u9650\u4e2d\u5141\u8bb8\u7535\u8bdd\u6743\u9650"
        val original = readOp(shell) ?: return "\u65e0\u6cd5\u8bfb\u56de\u7535\u8bdd\u6743\u9650\u72b6\u6001"
        val systemDialer = runCatching { telecom?.defaultDialerPackage }.getOrNull()
            ?: return "\u65e0\u6cd5\u8bfb\u56de\u7cfb\u7edf\u9ed8\u8ba4\u62e8\u53f7\u5668"
        val restoreOp = journal.getString(PREVIOUS_OP, null)
        if (original != "allow") {
            if (!journal.edit().putString(PREVIOUS_OP, original).commit()) return "\u65e0\u6cd5\u4fdd\u5b58\u7535\u8bdd\u6743\u9650\u8fd8\u539f\u4fe1\u606f"
            val change = command(shell, "cmd appops set --user $user $pkg MANAGE_ONGOING_CALLS allow")
            val readBack = if (change == CallTelecomCommandOutcome.OK) readOp(shell) else null
            val failure = if (original == "default" && readBack == "default") {
                prepareDefaultPermission(shell)
            } else {
                change.verificationFailure(readBack, readBack == "allow" && managePermission())
            }
            if (failure != null) {
                rollback(shell)
                return failure
            }
        } else if (!managePermission()) {
            return "\u6b64\u7cfb\u7edf\u4e0d\u5141\u8bb8 Orbit \u7ba1\u7406\u8fd0\u8425\u5546\u901a\u8bdd"
        }
        // No public API lists this test override. Reuse external setup when the allow was
        // already granted independently; only remove a registration made by this runtime.
        if (original != "allow" || restoreOp != null || journal.getBoolean(COMPANION, false)) {
            if (!journal.edit().putBoolean(COMPANION, true).commit()) {
                rollback(shell)
                return "\u65e0\u6cd5\u4fdd\u5b58\u7535\u8bdd\u4f34\u4fa3\u8fd8\u539f\u4fe1\u606f"
            }
            if (command(shell, "cmd telecom add-or-remove-call-companion-app $pkg 1") != CallTelecomCommandOutcome.OK) {
                rollback(shell)
                return "\u6b64\u7cfb\u7edf\u672a\u63a5\u53d7\u7535\u8bdd\u4f34\u4fa3\u6ce8\u518c"
            }
        }
        if (runCatching { telecom?.defaultDialerPackage }.getOrNull() != systemDialer) {
            rollback(shell)
            return "\u7cfb\u7edf\u9ed8\u8ba4\u62e8\u53f7\u5668\u53d1\u751f\u53d8\u5316\uff0c\u5df2\u505c\u6b62\u914d\u7f6e"
        }
        if (!journal.edit().putString(PREPARED, boot).commit()) {
            rollback(shell)
            return "\u65e0\u6cd5\u4fdd\u5b58\u7535\u8bdd\u4f34\u4fa3\u914d\u7f6e"
        }
        currentBootPrepared = true
        return null
    }

    private fun prepareDefaultPermission(shell: IOrbitShell): String? {
        // In default mode Android can use the package's grant. Some builds keep the app-op
        // at default after appops set while accepting the grant through Package Manager.
        if (!packageManagePermission()) {
            if (!journal.edit().putBoolean(OWNS_PACKAGE_PERMISSION, true).commit()) return "\u65e0\u6cd5\u4fdd\u5b58\u7535\u8bdd\u6743\u9650\u8fd8\u539f\u4fe1\u606f"
            if (command(shell, "pm grant --user $user $pkg ${Manifest.permission.MANAGE_ONGOING_CALLS}") !=
                CallTelecomCommandOutcome.OK
            ) return "\u7cfb\u7edf\u672a\u63a5\u53d7\u7ba1\u7406\u901a\u8bdd\u6743\u9650\u7684\u76f4\u63a5\u6388\u6743"
        }
        return CallTelecomCommandOutcome.OK.verificationFailure("default", managePermission())
    }

    fun rollback(shell: IOrbitShell?): Boolean {
        currentBootPrepared = false
        val disabled = journal.edit().remove(PREPARED).commit()
        val ownsPackagePermission = journal.getBoolean(OWNS_PACKAGE_PERMISSION, false)
        if (!journal.getBoolean(COMPANION, false) && !journal.contains(PREVIOUS_OP) && !ownsPackagePermission) return disabled
        if (shell == null) return false
        var restored = disabled
        if (journal.getBoolean(COMPANION, false)) {
            if (command(shell, "cmd telecom add-or-remove-call-companion-app $pkg 0") == CallTelecomCommandOutcome.OK) {
                if (!journal.edit().remove(COMPANION).commit()) restored = false
            } else restored = false
        }
        val original = journal.getString(PREVIOUS_OP, null)
        if (original != null) {
            val current = readOp(shell)
            val normalized = if (original == "errored") "deny" else original
            // If the user changed the mode themselves after prepare, keep that newer choice.
            val reverted = current != null && (current != "allow" ||
                (command(shell, "cmd appops set --user $user $pkg MANAGE_ONGOING_CALLS $normalized") == CallTelecomCommandOutcome.OK &&
                    readOp(shell) == original))
            if (reverted) {
                if (!journal.edit().remove(PREVIOUS_OP).commit()) restored = false
            } else restored = false
        }
        if (ownsPackagePermission) {
            val revoked = !packageManagePermission() ||
                (command(shell, "pm revoke --user $user $pkg ${Manifest.permission.MANAGE_ONGOING_CALLS}") ==
                    CallTelecomCommandOutcome.OK && !packageManagePermission())
            if (!revoked || !journal.edit().remove(OWNS_PACKAGE_PERMISSION).commit()) restored = false
        }
        return restored
    }

    private fun readOp(shell: IOrbitShell): String? =
        runCatching { shell.runCommand("cmd appops get --user $user $pkg MANAGE_ONGOING_CALLS") }
            .getOrNull()?.takeIf { it.getInt("exitCode", -1) == 0 }?.getString("output")
            ?.let(CallPolicy::previousAppOpMode)

    private fun command(shell: IOrbitShell, command: String): CallTelecomCommandOutcome {
        val result = runCatching { shell.runCommand(command) }.getOrNull() ?: return CallTelecomCommandOutcome.FAILED
        return CallTelecomCommandOutcome.classify(result.getInt("exitCode", -1), result.getString("output").orEmpty())
    }

    private companion object {
        const val PREPARED = "prepared_boot"
        const val PREVIOUS_OP = "previous_call_op"
        const val COMPANION = "owns_companion"
        const val OWNS_PACKAGE_PERMISSION = "owns_package_call_permission"
    }
}

/** Only a fixed diagnostic leaves this classifier; shell output is never retained or displayed. */
internal enum class CallTelecomCommandOutcome {
    OK,
    FAILED,
    SHELL_APP_OPS_DENIED;

    val appOpsFailureMessage: String
        get() = when (this) {
            SHELL_APP_OPS_DENIED -> "\u7cfb\u7edf\u9650\u5236 ADB \u4fee\u6539\u901a\u8bdd\u7ba1\u7406\u6743\u9650\uff08\u7f3a\u5c11 MANAGE_APP_OPS_MODES\uff09\uff0c\u65e0\u6cd5\u542f\u7528\u7535\u8bdd\u4f34\u4fa3"
            else -> "\u7cfb\u7edf\u672a\u6388\u4e88\u7ba1\u7406\u901a\u8bdd\u6743\u9650"
        }

    /** Report the verified post-command state, never raw shell output or a guessed permission. */
    fun verificationFailure(readBack: String?, telecomGranted: Boolean): String? = when {
        this != OK -> appOpsFailureMessage
        readBack == "default" && telecomGranted -> null
        readBack in setOf("default", "ignore", "deny", "errored", "foreground") ->
            "\u5df2\u5c1d\u8bd5\u6388\u6743\uff0c\u4f46\u7cfb\u7edf\u8bfb\u56de\u7684\u901a\u8bdd\u7ba1\u7406\u6743\u9650\u4ecd\u4e3a $readBack\uff0c\u65e0\u6cd5\u542f\u7528\u7535\u8bdd\u4f34\u4fa3"
        readBack != "allow" -> "\u6388\u6743\u547d\u4ee4\u5df2\u6267\u884c\uff0c\u4f46\u65e0\u6cd5\u8bfb\u56de\u901a\u8bdd\u7ba1\u7406\u6743\u9650\u72b6\u6001\uff0c\u8bf7\u91cd\u8bd5"
        !telecomGranted -> "\u901a\u8bdd\u7ba1\u7406\u6743\u9650\u5df2\u8bfb\u56de allow\uff0c\u4f46\u7cfb\u7edf\u901a\u8bdd\u670d\u52a1\u4ecd\u672a\u6388\u6743\uff0c\u65e0\u6cd5\u542f\u7528\u7535\u8bdd\u4f34\u4fa3"
        else -> null
    }

    companion object {
        private val shellAppOpsDenied = Regex(
            """(?im)^\h*(?:java\.lang\.)?SecurityException:\h*uid\h+2000\h+does not have\h+android\.permission\.MANAGE_APP_OPS_MODES\b""",
        )
        private val commandError = Regex(
            """(?im)^\s*(unknown command|error[: ]|command\[.*]\s*:\s*error|exception|permission denial|securityexception)""",
        )

        fun classify(exitCode: Int, output: String): CallTelecomCommandOutcome = when {
            shellAppOpsDenied.containsMatchIn(output) -> SHELL_APP_OPS_DENIED
            exitCode != 0 || commandError.containsMatchIn(output) -> FAILED
            else -> OK
        }
    }
}

/** A setup record from another boot, and none made in this one. */
internal fun preparedOnEarlierBoot(saved: String?, boot: String?, preparedThisBoot: Boolean): Boolean =
    !preparedThisBoot && saved != null && saved != boot
