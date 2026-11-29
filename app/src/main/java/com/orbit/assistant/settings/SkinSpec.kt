package com.orbit.assistant.settings

/** \u80cc\u666f\u56fe\u7247\u7684\u6a21\u7cca\u7a0b\u5ea6\u3002 */
enum class SkinBlur {
    Off, Light, Strong;

    companion object {
        fun parse(s: String?): SkinBlur = entries.firstOrNull { it.name == s } ?: Light
    }
}

/**
 * \u80cc\u666f\u56fe\u7247(\u76ae\u80a4)\u7684\u8bbe\u7f6e\u3002\u56fe\u7247\u672c\u8eab\u5728 `files/skin/`(\u89c1 `ui/theme/SkinImage.kt`),\u8fd9\u91cc\u53ea\u662f\u600e\u4e48\u663e\u793a\u5b83\u3002
 *
 * - [version]:0 \u662f\u6ca1\u6709\u56fe(\u7eaf\u8272\u5e95),\u6bcf\u6362\u4e00\u5f20\u56fe\u6362\u4e00\u4e2a\u65b0\u503c,\u754c\u9762\u636e\u6b64\u91cd\u65b0\u8bfb\u56fe\u3002
 * - [scrim]:\u76d6\u5728\u56fe\u4e0a\u7684\u9875\u9762\u5e95\u8272\u906e\u7f69,\u767e\u5206\u6bd4,\u9650\u5b9a\u5728 [MIN_SCRIM]–[MAX_SCRIM],\u6587\u5b57\u9760\u5b83\u770b\u5f97\u6e05\u3002
 * - [focus]:\u56fe\u7247\u88c1\u526a\u65f6\u9732\u51fa\u7684\u4f4d\u7f6e,-1 \u6700\u4e0a\u30010 \u5c45\u4e2d\u30011 \u6700\u4e0b\u3002
 * - [accentFromImage] \u6253\u5f00\u4e14\u5bfc\u5165\u65f6\u53d6\u5230\u4e86\u989c\u8272([hue],\u8272\u76f8 0–360)\u65f6,\u5f3a\u8c03\u8272\u8ddf\u7740\u56fe\u7247\u8d70,\u4e0d\u7528\u8bbe\u7f6e\u91cc\u9009\u7684\u3002
 */
data class SkinSpec(
    val version: Long = 0L,
    val scrim: Int = DEFAULT_SCRIM,
    val blur: SkinBlur = SkinBlur.Light,
    val focus: Float = 0f,
    val accentFromImage: Boolean = true,
    val hue: Float? = null,
) {
    val active: Boolean get() = version != 0L

    /** \u6b64\u523b\u8981\u7528\u56fe\u7247\u7684\u989c\u8272\u505a\u5f3a\u8c03\u8272\u65f6\u662f\u5b83\u7684\u8272\u76f8,\u5426\u5219\u4e3a null\u3002 */
    val accentHue: Float? get() = hue.takeIf { active && accentFromImage }

    companion object {
        const val MIN_SCRIM = 75
        const val MAX_SCRIM = 92
        const val DEFAULT_SCRIM = 82
    }
}
