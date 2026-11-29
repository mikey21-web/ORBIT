package com.orbit.assistant.settings

/**
 * \u5f3a\u8c03\u8272(\u4e3b\u6309\u94ae\u3001\u9009\u4e2d\u3001\u5f00\u5173\u3001\u7528\u6237\u6d88\u606f\u3001\u94fe\u63a5):\u9ed8\u8ba4\u84dd\u8272,\u548c\u6df1\u6d45\u8272([ThemeMode])\u4efb\u610f\u642d\u914d\u3002
 * \u4e0d\u63d0\u4f9b\u7eff\u3001\u6a59\u3001\u7ea2:\u5b83\u4eec\u5df2\u7ecf\u8868\u793a\u6210\u529f\u3001\u9700\u8981\u4f60\u3001\u51fa\u9519\u3002\u5404\u8272\u7684\u53d6\u503c\u89c1 `ui/theme/Colors.kt` \u7684 `palette`\u3002
 */
enum class ThemeAccent {
    Blue, Indigo, Purple, Pink, Teal, Graphite;

    companion object {
        fun parse(s: String?): ThemeAccent = entries.firstOrNull { it.name == s } ?: Blue
    }
}
