package com.orbit.assistant.chat

import kotlinx.serialization.Serializable

/** \u5bfc\u51fa\u5230\u300c\u4e0b\u8f7d/Orbit\u300d\u7684\u4e00\u4e2a\u6587\u4ef6,\u5728\u5bf9\u8bdd\u91cc\u663e\u793a\u6210\u6587\u4ef6\u5361\u7247\u3002[uri] \u662f MediaStore \u7684\u5185\u5bb9 URI,\u7528\u6765\u6253\u5f00\u3002 */
@Serializable
data class SharedFile(val name: String, val size: Long, val savedAs: String, val uri: String, val sha256: String? = null)
