package com.orbit.assistant.cap.web.cdp

import com.orbit.assistant.core.cap.web.cdp.CdpTargetInfo

/** \u6807\u7b7e\u4e0e DevTools \u76ee\u6807\u7684\u5bf9\u5e94:\u5148\u5728\u6807\u7b7e\u91cc\u5199\u4e0b\u6807\u8bb0,\u518d\u9010\u4e2a\u5019\u9009\u76ee\u6807\u6c42\u503c\u627e\u5b83\u3002 */
object TargetMatch {
    /** \u9875\u9762\u91cc\u653e\u6807\u8bb0\u7684\u5168\u5c40\u53d8\u91cf\u540d;\u627e\u5230\u540e\u5220\u6389\u3002 */
    const val KEY = "__orbitDevtoolsMark"

    fun markScript(marker: String): String = "window['$KEY']='$marker';1"
    const val READ_SCRIPT = "window['$KEY']||''"
    const val CLEAR_SCRIPT = "delete window['$KEY'];1"

    /**
     * \u8981\u9010\u4e2a\u8bd5\u7684\u76ee\u6807:\u53ea\u8981\u9875\u9762\u3001\u6ca1\u88ab\u522b\u7684\u5ba2\u6237\u7aef\u8fde\u7740(\u6709 webSocketDebuggerUrl)\u3001\u4e0d\u662f\u522b\u7684\u6807\u7b7e\u5df2\u8ba4\u9886\u7684;
     * \u7f51\u5740\u548c\u6807\u7b7e\u5f53\u524d\u7f51\u5740\u76f8\u540c\u7684\u6392\u524d\u9762(\u591a\u534a\u5c31\u662f\u5b83)\u3002
     */
    fun candidates(targets: List<CdpTargetInfo>, claimed: Set<String>, tabUrl: String?): List<CdpTargetInfo> =
        targets.filter { it.type == "page" && it.webSocketDebuggerUrl != null && it.id !in claimed }
            .sortedBy { if (!tabUrl.isNullOrEmpty() && it.url == tabUrl) 0 else 1 }

    fun isMarker(value: String?, marker: String): Boolean = marker.isNotEmpty() && value == marker
}
