package com.orbit.assistant.core.cap.web

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** \u77ed\u5199 / \u6574\u6570 / \u516b\u8fdb\u5236 IPv4 \u4e5f\u662f\u672c\u673a\u6216\u5185\u7f51\u5730\u5740,\u4e0d\u80fd\u7ed5\u8fc7\u4e0b\u8f7d\u524d\u7684\u5b57\u9762 IP \u68c0\u67e5\u3002 */
class DownloadShortIpv4Test {
    @Test fun shortIntegerAndOctalIpv4LiteralsAreRefused() {
        for (u in listOf(
            "http://127.1/", "http://2130706433/", "http://0300.0250.0.1/",
            "http://192.168.1/", "http://10.1/", "http://169.254.169.254/",
        )) assertNotNull(u, DownloadAddressPolicy.refusal(u))
    }

    @Test fun ordinaryDomainsAndPublicLiteralsStillPass() {
        for (u in listOf("https://example.com/a.pdf", "http://8.8.8.8/x", "http://172.32.0.1/")) {
            assertNull(u, DownloadAddressPolicy.refusal(u))
        }
    }
}
