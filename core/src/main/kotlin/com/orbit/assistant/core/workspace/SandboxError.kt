package com.orbit.assistant.core.workspace

/** \u6c99\u7bb1\u5b9e\u73b0\u62a5\u7ed9\u5de5\u5177\u5c42\u7684\u5df2\u77e5\u9519\u8bef;[code] \u539f\u6837\u6210\u4e3a\u5de5\u5177\u7ed3\u679c\u7684 error(\u5982 sandbox_network_isolation_unavailable)\u3002 */
class SandboxError(val code: String, message: String, val recoverable: Boolean = false) : Exception(message)
