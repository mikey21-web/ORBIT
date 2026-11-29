package com.orbit.assistant.core.tool

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** open_link \u7684\u6ce8\u91ca\u8bf4\u62d2\u7edd\u6587\u4ef6\u4e0e\u811a\u672c\u7c7b\u534f\u8bae;\u6d4f\u89c8\u5668\u5185\u90e8\u534f\u8bae\u540c\u6837\u4e0d\u8be5\u4ea4\u7ed9\u7cfb\u7edf\u53bb\u6253\u5f00\u3002 */
class LinkPolicySchemeTest {
    @Test fun browserInternalSchemesAreRefused() {
        for (u in listOf("data:text/html,hello", "about:blank", "blob:https://example.com/abc")) {
            assertNotNull(u, LinkPolicy.check(null, u, null))
        }
    }

    @Test fun ordinaryAppAndWebLinksStillPass() {
        assertNull(LinkPolicy.check(null, "someapp://display/playlist", null))
        assertNull(LinkPolicy.check(null, "https://example.com/a", "com.example.browser"))
    }

    @Test fun previouslyBlockedSchemesStayBlocked() {
        for (u in listOf("intent://x#Intent;end", "file:///sdcard/a", "content://media/1", "javascript:alert(1)")) {
            assertNotNull(u, LinkPolicy.check(null, u, null))
        }
    }
}
