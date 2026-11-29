package com.orbit.assistant.core.self

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** \u4ee3\u5f00\u5730\u5740\u7684\u89c4\u5219:\u53ea http/https,\u4e0d\u8981\u8d26\u53f7\u5bc6\u7801,\u957f\u5ea6\u6709\u9650;\u4e0e web_navigate \u540c\u4e00\u6761\u57fa\u7840\u89c4\u5219\u3002 */
class SelfUrlPolicyTest {
    @Test fun acceptsWebUrls() {
        assertNull(SelfUrlPolicy.check("https://example.com/a?q=1"))
        assertNull(SelfUrlPolicy.check("http://example.com/"))
    }

    @Test fun refusesNonWebSchemes() {
        for (url in listOf(
            "javascript:alert(1)", "file:///etc/passwd", "content://x/y", "intent://x#Intent;package=a.b;end",
            "data:text/html,hi", "about:blank", "example.com", "",
        )) {
            assertNotNull(url, SelfUrlPolicy.check(url))
        }
    }

    @Test fun refusesCredentialsAndLongUrls() {
        assertTrue(SelfUrlPolicy.check("https://user:pass@example.com/")!!.contains("username or password"))
        assertNotNull(SelfUrlPolicy.check("https://example.com/" + "a".repeat(SelfUrlPolicy.MAX_URL)))
    }

    @Test fun hostIsLowerCaseWithoutWww() {
        assertEquals("example.com", SelfUrlPolicy.host("https://www.Example.com/x"))
    }
}
