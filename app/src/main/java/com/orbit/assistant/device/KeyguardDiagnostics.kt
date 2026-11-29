package com.orbit.assistant.device

import com.orbit.assistant.core.device.CredentialKind

/** \u9501\u5c4f\u8bc6\u522b\u8bca\u65ad\u53ea\u4fdd\u7559\u7cfb\u7edf\u63a7\u4ef6\u7684\u6280\u672f\u5c5e\u6027;\u8d44\u6e90\u540d\u548c\u7c7b\u540d\u4e5f\u9650\u5236\u5b57\u7b26\u4e0e\u957f\u5ea6,\u4e0d\u63a5\u7eb3\u5c4f\u4e0a\u6587\u5b57\u3002 */
internal object KeyguardDiagnostics {
    fun name(value: CharSequence?): String = value?.toString().orEmpty().take(160).map { c ->
        if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "_.\$:/-") c else '_'
    }.joinToString("").ifEmpty { "unknown" }

    fun window(
        index: Int,
        focused: Boolean,
        passwordNodes: Int,
        digits: Int,
        padKeys: Int,
        pinLayout: Boolean,
    ): String = "window[index=$index,focused=$focused,password_nodes=$passwordNodes,digits=$digits," +
        "pad_keys=$padKeys,pin_layout=$pinLayout]"

    fun windowInfo(
        index: Int,
        type: Int,
        packageName: CharSequence?,
        focused: Boolean,
        active: Boolean,
    ): String = "window_info[index=$index,type=$type,package=${name(packageName)},focused=$focused,active=$active]"

    fun field(
        id: CharSequence?,
        className: CharSequence?,
        editable: Boolean,
        numeric: Boolean,
        untyped: Boolean,
        digitPad: Boolean,
        focused: Boolean,
        match: CredentialKind?,
    ): String = "field[id=${name(id)},class=${name(className)},editable=$editable,numeric=$numeric," +
        "untyped=$untyped,digit_pad=$digitPad,focused=$focused,match=${match?.name?.lowercase() ?: "none"}]"
}
