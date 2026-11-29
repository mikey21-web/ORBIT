package com.orbit.assistant.cap.phone.a11y

/** \u524d\u53f0\u6362\u6210\u4e86\u522b\u7684\u5305,\u7b97\u4e0d\u7b97\u300c\u88ab\u5207\u8d70\u300d\u3002 */
internal object AppSwitch {
    /** [byTarget]:\u65b0\u524d\u53f0\u5728\u76ee\u6807 App \u81ea\u5df1\u7684\u4efb\u52a1\u91cc,\u662f\u5b83\u6253\u5f00\u7684(\u5982\u5206\u4eab\u5230\u53e6\u4e00\u4e2a App),\u63aa\u8f9e\u4e0a\u4e0d\u5f53\u6210\u6253\u65ad\u3002 */
    data class Switch(val packageName: String, val byTarget: Boolean)

    /**
     * \u4e0d\u7b97\u88ab\u5207\u8d70:\u7cfb\u7edf\u7684\u9009\u62e9\u5668\u3001\u6587\u4ef6/\u7167\u7247\u9009\u62e9\u5668\u3001\u6743\u9650\u6846([partOfTask]),\u4ee5\u53ca\u76ee\u6807 App \u5728\u81ea\u5df1\u7684\u4efb\u52a1\u91cc
     * \u6253\u5f00\u7684\u7cfb\u7edf\u8bbe\u7f6e\u9875\u9762([settingsPage],\u5982\u7531\u7cfb\u7edf\u8bbe\u7f6e\u63d0\u4f9b\u7684\u57ce\u5e02\u9009\u62e9\u9875)\u3002\u76ee\u6807\u4efb\u52a1\u91cc\u7684\u5176\u4ed6 App
     * (\u5305\u62ec\u9884\u88c5\u7684\u6d4f\u89c8\u5668\u3001\u5e94\u7528\u5546\u5e97)\u4ecd\u62a5,\u4f46\u6807 byTarget\u3002
     * [sameTask] \u53ea\u5728\u5305\u540d\u4e0d\u540c\u3001\u53c8\u4e0d\u662f\u9009\u62e9\u5668\u65f6\u624d\u67e5\u3002
     * \u5305\u540d\u76f8\u540c\u65f6\u53ea\u770b [otherCopy]:\u540c\u4e00\u4e2a App \u88c5\u4e86\u4e24\u4efd(\u5206\u8eab\u3001\u5de5\u4f5c\u8d44\u6599),\u6700\u4e0a\u9762\u6362\u6210\u4e86\u4e0d\u662f\u76ee\u6807\u7684\u90a3\u4e00\u4efd,\u4e5f\u7b97\u88ab\u5207\u8d70\u3002
     */
    fun switchedTo(
        target: String?,
        current: String?,
        sameTask: () -> Boolean,
        partOfTask: Set<String>,
        settingsPage: (String) -> Boolean,
        otherCopy: () -> Boolean = { false },
    ): Switch? {
        if (target != null && current == target) return if (otherCopy()) Switch(current, byTarget = false) else null
        if (target == null || current == null || current in partOfTask) return null
        if (!sameTask()) return Switch(current, byTarget = false)
        return if (settingsPage(current)) null else Switch(current, byTarget = true)
    }
}
