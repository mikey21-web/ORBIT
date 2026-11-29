package com.orbit.assistant.cap.sandbox

import android.content.Context
import com.orbit.assistant.core.workspace.SandboxTree

/** \u6c99\u7bb1\u5728\u8fdb\u7a0b\u91cc\u7684\u90a3\u4e00\u4efd\u72b6\u6001\u4e0e\u6811\u9501:\u7531 App \u7ed9\u51fa,\u8bbe\u7f6e\u9875\u3001\u5b89\u88c5\u3001Agent \u770b\u5230\u7684\u662f\u540c\u4e00\u4efd\u3002 */
interface SandboxOwner {
    val sandboxState: SandboxState
    val sandboxTree: SandboxTree

    companion object {
        fun of(context: Context): SandboxOwner = context.applicationContext as? SandboxOwner
            ?: error("the Application (${context.applicationContext.javaClass.name}) must implement SandboxOwner to give the sandbox's shared state")
    }
}
