package com.orbit.assistant.cap.phone.a11y

import com.orbit.assistant.settings.AppAccessStore
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** \u4e3b\u52a8\u5206\u4eab\u6d6e\u5c42\u7684\u4e09\u4e2a\u9009\u62e9\u53ea\u6309\u7ea6\u5b9a\u52a8\u6743\u9650:\u53d6\u6d88\u4e0d\u52a8\u3001\u53ea\u5206\u4eab\u4e0d\u89e3\u9664\u7981\u7528\u3001\u5141\u8bb8\u6b64\u5e94\u7528\u6e05\u6389\u5206\u4eab\u8bb8\u53ef\u3002 */
class ShareChoiceTest {
    @get:Rule val temp = TemporaryFolder()
    private fun store() = AppAccessStore(java.io.File(temp.root, "access.json"))

    @Test fun allowingShareOnlyKeepsTheAppBlocked() {
        val store = store()
        store.setBlocked("app", true)
        assertTrue(applyShareChoice(1, "app", store))
        assertTrue(store.current().canShare("app"))
        assertEquals("app_blocked", store.current().denial("app")?.code)
    }

    @Test fun removingFromBlocklistRestoresCallsAndDropsTheShareGrant() {
        val store = store()
        store.setBlocked("app", true)
        store.setShareAllowed("app", true)
        assertTrue(applyShareChoice(2, "app", store))
        assertNull(store.current().denial("app"))
        // \u72ec\u7acb\u5206\u4eab\u8bb8\u53ef\u88ab\u6e05\u6389:\u4ee5\u540e\u5b83\u662f\u666e\u901a\u5e94\u7528,\u4e0d\u518d\u9700\u8981\u5355\u72ec\u6388\u6743
        assertTrue(store.current().shareAllowed.isEmpty())
        assertTrue(store.current().canShare("app"))
    }

    @Test fun cancellingChangesNothing() {
        val store = store()
        store.setBlocked("app", true)
        val before = store.current()
        assertFalse(applyShareChoice(0, "app", store))
        assertFalse(applyShareChoice(7, "app", store))
        assertEquals(before.blocked, store.current().blocked)
        assertEquals(before.shareAllowed, store.current().shareAllowed)
        assertEquals(before.revision, store.current().revision)
    }
}
