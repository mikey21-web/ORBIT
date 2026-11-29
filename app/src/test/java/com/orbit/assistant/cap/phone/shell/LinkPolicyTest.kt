package com.orbit.assistant.cap.phone.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** \u5916\u58f3\u4fa7\u518d\u67e5\u4e00\u6b21\u94fe\u63a5:\u548c :core \u5206\u53d1\u5668\u540c\u4e00\u7ec4\u7528\u4f8b,\u7ed5\u8fc7\u5206\u53d1\u5668\u76f4\u63a5\u8c03 startView \u7684\u4e5f\u62e6\u5f97\u4f4f\u3002 */
class LinkPolicyTest {
    private val invalid = ShellService.START_INVALID_LINK

    @Test fun rejectsBlockedSchemes() {
        for (u in listOf("intent://x#Intent;end", "file:///sdcard/a", "content://media/1", "javascript:alert(1)")) {
            assertEquals(u, invalid, ShellLinks.refuse(null, u, "com.x.y"))
        }
    }

    @Test fun communicationLinksAllowed() {
        for (u in listOf("tel:10086", "sms:10086", "smsto:10086", "mailto:a@b.c", "mms:1", "sip:a@b.c", "geo:0,0")) {
            assertNull(ShellLinks.refuse(null, u, "com.example.app"))
        }
    }

    @Test fun httpRequiresPackage() {
        assertEquals(invalid, ShellLinks.refuse(null, "https://example.com", null))
        assertNull(ShellLinks.refuse(null, "https://example.com", "com.example.app"))
    }

    @Test fun unknownSettingsActionRejected() {
        assertEquals(invalid, ShellLinks.refuse("android.settings.SOME_VENDOR_PAGE", null, null))
        assertEquals(invalid, ShellLinks.refuse("android.intent.action.CALL", "tel:1", null))
        assertNull(ShellLinks.refuse("android.settings.WIFI_SETTINGS", null, null))
    }

    @Test fun appDetailsNeedsPackageUri() {
        val a = "android.settings.APPLICATION_DETAILS_SETTINGS"
        assertEquals(invalid, ShellLinks.refuse(a, null, null))
        assertEquals(invalid, ShellLinks.refuse(a, "https://x.com", null))
        assertNull(ShellLinks.refuse(a, "package:com.x.y", null))
    }

    @Test fun paymentLinksAllowed() {
        assertNull(ShellLinks.refuse(null, "someapp://cashier?id=1", "com.example.app"))
        assertNull(ShellLinks.refuse(null, "someapp://wxpay/1", "com.example.app"))
    }

    @Test fun inUseWhenAnyCandidateHasATaskOnTheMainScreen() {
        val main = setOf("com.a", "com.b")
        assertEquals(true, ShellLinks.inUse(listOf("com.c", "com.b"), main))
        assertEquals(false, ShellLinks.inUse(listOf("com.c"), main))
        // \u89e3\u6790\u4e0d\u51fa\u5305\u540d\u65f6\u770b\u4e0d\u6e05,\u6309\u5728\u7528\u5904\u7406
        assertEquals(true, ShellLinks.inUse(emptyList(), main))
    }
}
