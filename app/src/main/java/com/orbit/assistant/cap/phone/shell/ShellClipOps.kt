package com.orbit.assistant.cap.phone.shell

import android.app.AppOpsManager
import android.content.ClipData
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.PersistableBundle
import android.os.Process
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.CLIP_LABEL
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.OPSTR_READ_CLIPBOARD
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.READ_CLIPBOARD_IN_BACKGROUND
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.EXTRA_IS_SENSITIVE
import com.orbit.assistant.cap.phone.shell.ShellService.Companion.EXTRA_SUPPRESS_CLIPBOARD_OVERLAY

// \u52a9\u624b\u670d\u52a1:\u526a\u8d34\u677f\u8bfb\u5199\u4fdd\u62a4\u4e0e\u8bbe\u5907\u6587\u4ef6\u7b56\u7565
/** \u526a\u8d34\u677f\u6b64\u523b\u662f\u4e0d\u662f Orbit \u653e\u8fdb\u53bb\u7684 [ours];\u8bfb\u4e0d\u5230(\u6709\u5185\u5bb9\u4f46\u53d6\u4e0d\u5230)\u65f6\u4e0d\u5f53\u6210\u7a7a\u7684\u3002 */
internal fun ShellService.nowState(ours: String?): ShellClip.Now {
    val now = clipboard.primaryClip
    return when (ShellClip.read(now != null, clipboard.hasPrimaryClip(), clipboard.primaryClipDescription != null)) {
        ShellClip.Read.Empty -> ShellClip.Now.Empty
        ShellClip.Read.Unreadable -> ShellClip.Now.Unreadable
        ShellClip.Read.Has -> {
            val ourClip = now!!.description.label == CLIP_LABEL && now.itemCount == 1 && ours != null &&
                now.getItemAt(0).text?.toString() == ours
            if (ourClip) ShellClip.Now.Ours else ShellClip.Now.Other
        }
    }
}

/** shell \u8981\u6709\u540e\u53f0\u8bfb\u526a\u8d34\u677f\u7684\u6743\u9650\u3001\u4e14\u8bfb\u526a\u8d34\u677f\u7684\u6743\u9650\u64cd\u4f5c\u6ca1\u88ab\u5173\u6389,\u624d\u7b97\u8bfb\u5f97\u5230\u3002 */
internal fun ShellService.canReadClipboard(): Boolean = runCatching {
    val granted = context.checkPermission(READ_CLIPBOARD_IN_BACKGROUND, Process.myPid(), Process.myUid()) ==
        PackageManager.PERMISSION_GRANTED
    val ops = context.getSystemService(AppOpsManager::class.java)
    granted && ops.unsafeCheckOpNoThrow(OPSTR_READ_CLIPBOARD, Process.myUid(), ShellContext.SHELL_PACKAGE) ==
        AppOpsManager.MODE_ALLOWED
}.getOrDefault(false)

internal fun ShellService.suppressOverlay(clip: ClipData): ClipData {
    val extras = clip.description.extras?.let { PersistableBundle(it) } ?: PersistableBundle()
    extras.putBoolean(EXTRA_SUPPRESS_CLIPBOARD_OVERLAY, true)
    clip.description.extras = extras
    return clip
}

/**
 * Orbit \u7c98\u8d34\u7684\u5185\u5bb9(\u53ef\u80fd\u662f\u5730\u5740\u3001\u624b\u673a\u53f7\u7b49)\u6807\u6210\u654f\u611f:\u7cfb\u7edf\u548c\u8f93\u5165\u6cd5\u7684\u526a\u8d34\u677f\u9884\u89c8\u3001\u5386\u53f2\u4e0d\u663e\u793a\u539f\u6587\u3002
 * \u53ea\u6807 Orbit \u81ea\u5df1\u653e\u8fdb\u53bb\u7684,\u8fd8\u539f\u7528\u6237\u7684\u526a\u8d34\u677f\u65f6\u4fdd\u6301\u539f\u6837\u3002
 */
internal fun ShellService.markSensitive(clip: ClipData): ClipData {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return clip
    val extras = clip.description.extras?.let { PersistableBundle(it) } ?: PersistableBundle()
    extras.putBoolean(EXTRA_IS_SENSITIVE, true)
    clip.description.extras = extras
    return clip
}

internal inline fun ShellService.deviceFileCall(block: (DeviceFilePolicy) -> Bundle): Bundle = asCallAudioShell {
    val snapshot = filePolicy ?: return@asCallAudioShell Bundle().apply { putString("status", "policy_unsynced") }
    val response = block(snapshot.policy)
    synchronized(filePolicyLock) {
        if (filePolicy !== snapshot) {
            response.getParcelable<ParcelFileDescriptor>("fd")?.close()
            Bundle().apply { putString("status", "policy_changed") }
        } else {
            response.getParcelable<ParcelFileDescriptor>("fd")?.let { returnedCallPipes.set(listOf(it)) }
            response
        }
    }
}
