package com.orbit.assistant.settings

/** \u754c\u9762\u914d\u8272:\u8ddf\u968f\u7cfb\u7edf(\u9ed8\u8ba4)\u3001\u4e00\u76f4\u6d45\u8272\u3001\u4e00\u76f4\u6df1\u8272\u3002 */
enum class ThemeMode {
    System, Light, Dark;

    companion object {
        fun parse(s: String?): ThemeMode = entries.firstOrNull { it.name == s } ?: System
    }
}
