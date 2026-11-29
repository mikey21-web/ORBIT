package com.orbit.assistant.cap.sandbox

import com.orbit.assistant.core.workspace.NioFdSys
import com.orbit.assistant.core.workspace.WorkspaceFileGate

/** JVM \u6d4b\u8bd5\u91cc\u7684\u5173\u53e3(\u6309\u8def\u5f84\u7684\u8fd1\u4f3c;\u624b\u673a\u4e0a\u662f AndroidFdSys.gate)\u3002 */
internal val JVM_GATE = WorkspaceFileGate(NioFdSys)
