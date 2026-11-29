package com.orbit.assistant.settings

import com.orbit.assistant.core.cap.phone.OperatingPace
import com.orbit.assistant.core.self.SelfConfig

/**
 * \u6a21\u578b\u80fd\u6539\u7684\u90a3\u51e0\u9879\u8bbe\u7f6e\u3002[FeatureFlags] \u662f\u5b58\u50a8,\u8fd9\u91cc\u53ea\u6311\u53ef\u9006\u7684\u504f\u597d\u4ea4\u7ed9\u6a21\u578b:
 *
 * **\u4e0d\u7ed9\u7684**:\u6a21\u578b\u4e0e Key(\u6362\u6389\u81ea\u5df1\u7684\u8111\u5b50\u3001\u82b1\u7528\u6237\u7684\u94b1)\u3001\u4efb\u4f55\u5220\u9664\u6570\u636e(\u6e05\u5de5\u4f5c\u533a\u3001\u91cd\u7f6e\u8fd0\u884c\u73af\u5883\u3001\u5220\u5bf9\u8bdd)——\u4e0d\u53ef\u9006\u3002
 * **\u4e5f\u4e0d\u7ed9**:\u5bb9\u5668\u7684\u8054\u7f51\u4e0e\u4ee3\u7406——\u6253\u5f00\u540e\u6570\u636e\u53ef\u80fd\u79bb\u5f00\u624b\u673a,\u8fd9\u9053\u7ebf\u8981\u7528\u6237\u81ea\u5df1\u5728\u8bbe\u7f6e\u91cc\u51b3\u5b9a\u3002
 * \u7ed9\u7684\u90fd\u80fd\u968f\u624b\u6539\u56de\u53bb\u3002
 */
class SelfConfigImpl(
    private val flags: FeatureFlags,
) : SelfConfig {
    override fun options(): List<SelfConfig.Option> = listOf(
        SelfConfig.Option(KEY_PACE, "\u64cd\u4f5c\u8282\u594f", flags.operatingPace().name.lowercase(), listOf("fast", "standard", "human")),
        SelfConfig.Option(KEY_MUTE, "\u5e72\u6d3b\u65f6\u628a\u88ab\u64cd\u4f5c\u7684 App \u9759\u97f3", onOff(flags.muteTarget()), ON_OFF),
        SelfConfig.Option(KEY_THEME, "\u5916\u89c2", flags.themeMode().name.lowercase(), listOf("system", "light", "dark")),
        SelfConfig.Option(KEY_ACCENT, "\u5f3a\u8c03\u8272", flags.themeAccent().name.lowercase(), ACCENTS),
        SelfConfig.Option(KEY_CAPSULE, "\u60ac\u6d6e\u80f6\u56ca", flags.capsuleMode().name.lowercase(), listOf("off", "duringtasks", "always")),
        SelfConfig.Option(KEY_KEEP_ON, "\u5e72\u6d3b\u65f6\u5c4f\u5e55\u5e38\u4eae", onOff(flags.keepScreenOn()), ON_OFF),
    )

    override fun set(key: String, value: String): String? {
        val v = value.trim().lowercase()
        fun onOff(): Boolean? = when (v) {
            "on", "true", "yes" -> true
            "off", "false", "no" -> false
            else -> null
        }
        fun bool(write: (Boolean) -> Unit): String? {
            val on = onOff() ?: return ON_OFF_HINT
            write(on)
            return null
        }
        return when (key) {
            KEY_PACE -> {
                val pace = OperatingPace.entries.firstOrNull { it.name.equals(v, true) }
                    ?: return "operating pace is one of fast, standard, human"
                flags.setOperatingPace(pace)
                null
            }
            KEY_MUTE -> bool { flags.setMuteTarget(it) }
            KEY_THEME -> {
                val mode = ThemeMode.entries.firstOrNull { it.name.equals(v, true) }
                    ?: return "appearance is one of system, light, dark"
                flags.setThemeMode(mode)
                null
            }
            KEY_ACCENT -> {
                val accent = ThemeAccent.entries.firstOrNull { it.name.equals(v, true) }
                    ?: return "accent color is one of ${ACCENTS.joinToString(", ")}"
                flags.setThemeAccent(accent)
                null
            }
            KEY_CAPSULE -> {
                val mode = com.orbit.assistant.capsule.CapsuleMode.entries.firstOrNull { it.name.equals(v, true) }
                    ?: return "capsule is one of off, duringtasks, always"
                flags.setCapsuleMode(mode)
                null
            }
            KEY_KEEP_ON -> bool { flags.setKeepScreenOn(it) }
            else -> "there is no such setting"
        }
    }

    private fun onOff(b: Boolean) = if (b) "on" else "off"

    private companion object {
        val ON_OFF = listOf("on", "off")
        const val ON_OFF_HINT = "value is on or off"
        const val KEY_PACE = "operating_pace"
        const val KEY_MUTE = "mute_apps"
        const val KEY_THEME = "appearance"
        const val KEY_ACCENT = "accent_color"
        val ACCENTS = ThemeAccent.entries.map { it.name.lowercase() }
        const val KEY_CAPSULE = "capsule"
        const val KEY_KEEP_ON = "keep_screen_on"
    }
}
