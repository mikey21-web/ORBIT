package com.orbit.assistant.cap.phone.shell

import com.orbit.assistant.core.tool.LinkPolicy

/** \u5916\u58f3\u670d\u52a1\u6253\u5f00\u94fe\u63a5\u524d\u7684\u4e24\u9879\u5224\u65ad,\u4e0d\u4f9d\u8d56\u5b89\u5353\u7c7b,\u5355\u5143\u6d4b\u8bd5\u76f4\u63a5\u8c03\u3002 */
internal object ShellLinks {
    /** \u94fe\u63a5\u4e0d\u5141\u8bb8\u6253\u5f00\u65f6\u8fd4\u56de [ShellService.START_INVALID_LINK],\u5141\u8bb8\u4e3a null\u3002\u5206\u53d1\u5668\u5df2\u67e5\u8fc7,\u8fd9\u91cc\u518d\u67e5\u4e00\u6b21\u3002 */
    fun refuse(action: String?, uri: String?, pkg: String?): Int? =
        if (LinkPolicy.check(action, uri, pkg) != null) ShellService.START_INVALID_LINK else null

    /** \u80fd\u6253\u5f00\u94fe\u63a5\u7684 App \u91cc\u6709\u4e00\u4e2a\u5728\u4e3b\u5c4f\u6709\u4efb\u52a1\u5c31\u7b97\u5728\u7528;\u4e00\u4e2a\u90fd\u89e3\u6790\u4e0d\u51fa\u65f6\u770b\u4e0d\u6e05,\u4e5f\u6309\u5728\u7528\u5904\u7406\u3002 */
    fun inUse(candidates: List<String>, onMainScreen: Set<String>): Boolean =
        candidates.isEmpty() || candidates.any { it in onMainScreen }
}
