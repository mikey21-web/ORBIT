package com.orbit.assistant.cap.web

import android.content.Context
import android.webkit.WebViewDatabase

/** \u7ad9\u70b9\u767b\u8bb0\u8868\u7684\u8bbe\u7f6e\u9875\u64cd\u4f5c;\u767b\u8bb0\u8868\u662f\u8fdb\u7a0b\u91cc\u90a3\u4e00\u4efd(App \u7ed9\u51fa,\u8bbe\u7f6e\u9875\u548c\u6807\u7b7e\u6c60\u5171\u7528)\u3002 */
object WebSites {
    fun registry(context: Context): SiteRegistry = WebOwner.of(context).webSites

    /** \u8bbe\u7f6e\u9875\u7528\u7684\u9000\u51fa\u64cd\u4f5c:orbit \u7f51\u9875\u914d\u7f6e\u7684 Cookie \u4e0e\u7f51\u9875\u5b58\u50a8\u3002\u4e3b\u7ebf\u7a0b\u8c03\u7528\u3002 */
    fun login(context: Context): WebLogin = WebLogin(WebTab.cookieManager(), WebTab.webStorage(), registry(context))

    /**
     * \u8bbe\u7f6e\u9875\u7684\u300c\u5168\u90e8\u9000\u51fa\u5e76\u6e05\u9664\u7f51\u9875\u6570\u636e\u300d:\u6ca1\u6709\u5f00\u7740\u7684\u6807\u7b7e\u4e5f\u8981\u6e05\u7f13\u5b58,\u6240\u4ee5\u4e34\u65f6\u5f00\u4e00\u4e2a\u540c\u914d\u7f6e\u7684\u770b\u4e0d\u89c1\u7684\u6807\u7b7e\u6765\u6e05,\u7528\u5b8c\u5373\u5173\u3002\u4e3b\u7ebf\u7a0b\u8c03\u7528\u3002
     */
    fun logoutAll(context: Context) {
        val tmp = WebTab(context.applicationContext, "clear", "settings")
        try {
            login(context).logoutAll(listOf(tmp.view), WebViewDatabase.getInstance(context))
        } finally {
            tmp.destroy()
        }
    }
}
