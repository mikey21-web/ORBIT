package com.orbit.assistant.cap.web

import android.content.Context
import com.orbit.assistant.cap.web.cdp.WebDevtools

/** \u7f51\u9875\u5728\u8fdb\u7a0b\u91cc\u7684\u90a3\u4e00\u4efd DevTools \u4f1a\u8bdd\u5165\u53e3\u3001\u7ad9\u70b9\u767b\u8bb0\u8868\u3001\u6807\u7b7e\u603b\u6570\u4e0a\u9650\u4e0e\u7559\u5728\u540e\u53f0\u7684\u90a3\u4e00\u9875:\u7531 App \u7ed9\u51fa,\u8bbe\u7f6e\u9875\u548c\u5404\u4efb\u52a1\u5171\u7528\u3002 */
interface WebOwner {
    val webDevtools: WebDevtools
    val webSites: SiteRegistry
    /** \u5404\u4efb\u52a1\u7684\u6807\u7b7e\u6c60\u5171\u7528\u7684\u6807\u7b7e\u603b\u6570\u4e0a\u9650\u3002 */
    val tabBudget: TabBudget
    /** \u4efb\u52a1\u7ed3\u675f\u540e\u7559\u5728\u540e\u53f0\u63a5\u7740\u8fd0\u884c\u7684\u90a3\u4e00\u9875(\u5168\u5c40\u81f3\u591a\u4e00\u9875)\u3002 */
    val pageKeeper: PageKeeper

    companion object {
        fun of(context: Context): WebOwner = context.applicationContext as? WebOwner
            ?: error("the Application (${context.applicationContext.javaClass.name}) must implement WebOwner to give the browser's shared state")
    }
}
