package com.orbit.assistant.proactive

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeAllowStoreTest {
    private fun tempFile() = File(Files.createTempDirectory("allow").toFile(), "proactive-allow.json")

    @Test fun emptyByDefault() = assertEquals(emptySet<String>(), NoticeAllowStore(tempFile()).current())

    @Test fun roundTrip() {
        val f = tempFile()
        val store = NoticeAllowStore(f)
        store.setAllowed("com.tencent.mm", true)
        store.setAllowed("com.example", true)
        store.setAllowed("com.example", false)
        assertEquals(setOf("com.tencent.mm"), store.state.value)
        assertEquals(setOf("com.tencent.mm"), NoticeAllowStore(f).current())
        assertEquals(false, File(f.parentFile, f.name + ".tmp").exists())
    }

    // \u8bfb\u4e0d\u51fa\u6765\u7684\u540d\u5355\u6309\u7a7a\u7684\u7b97(\u5b81\u53ef\u5c11\u8bfb),\u4f46\u8981\u8bf4\u5f97\u51fa\u300c\u8fd9\u662f\u6ca1\u8bfb\u51fa\u6765,\u4e0d\u662f\u7528\u6237\u4e00\u4e2a\u90fd\u6ca1\u9009\u300d:\u522b\u5904\u4e0d\u80fd\u51ed\u5b83\u53bb\u5220\u4e1c\u897f
    @Test fun unreadableFileReadsAsEmptyAndSaysSo() {
        val f = tempFile()
        f.parentFile.mkdirs()
        assertEquals(true, NoticeAllowStore(f).readable)
        for (bad in listOf("{not json", "", """{"version":2,"allowed":["a"]}""")) {
            f.writeText(bad)
            val store = NoticeAllowStore(f)
            assertEquals(bad, emptySet<String>(), store.current())
            assertEquals(bad, false, store.readable)
        }
        // \u771f\u7684\u662f\u7a7a\u7684:\u8bfb\u5f97\u51fa\u6765
        f.writeText("""{"version":1,"allowed":[]}""")
        assertEquals(true, NoticeAllowStore(f).readable)
        // \u7528\u6237\u6539\u4e86\u540d\u5355:\u7167\u5e38\u5199,\u4e4b\u540e\u8bfb\u5f97\u51fa\u6765
        f.writeText("{not json")
        val store = NoticeAllowStore(f)
        store.setAllowed("com.example", true)
        assertEquals(true, store.readable)
        assertEquals(setOf("com.example"), NoticeAllowStore(f).current())
        assertEquals(true, NoticeAllowStore(f).readable)
    }

    // ---- \u540d\u5355\u5199\u4e0d\u4e0b\u53bb(\u5b58\u50a8\u6ee1\u4e86\u4e4b\u7c7b):\u5f80\u5c11\u8bfb\u7684\u4e00\u8fb9\u9760,\u5e76\u5982\u5b9e\u8bf4\u6ca1\u5b58\u4e0b\u6765 ----

    private class Revokes(override var allowRevoked: Set<String> = emptySet()) : AllowRevokes

    /** \u8ba9\u5199\u5165\u5fc5\u5b9a\u51fa\u9519:\u4e34\u65f6\u6587\u4ef6\u7684\u4f4d\u7f6e\u4e0a\u653e\u4e00\u4e2a\u76ee\u5f55(\u4e0d\u7528\u6539\u6743\u9650,\u4e5f\u4e0d\u7528\u771f\u628a\u76d8\u5199\u6ee1)\u3002 */
    private fun breakWrites(f: File) = File(f.parentFile, f.name + ".tmp").mkdir()
    private fun mendWrites(f: File) = File(f.parentFile, f.name + ".tmp").delete()

    @Test fun failedRemovalStillStopsReadingAndIsReported() {
        val f = tempFile()
        val store = NoticeAllowStore(f)
        assertTrue(store.setAllowed("com.chat", true))
        assertTrue(store.setAllowed("com.other", true))
        breakWrites(f)
        // \u4e0d\u629b\u51fa\u53bb;\u8bf4\u6ca1\u5b58\u4e0b\u6765;\u8fd9\u6b21\u8fd0\u884c\u91cc\u5df2\u7ecf\u4e0d\u8bfb\u5b83\u4e86,\u522b\u7684 App \u4e0d\u53d7\u5f71\u54cd
        assertFalse(store.setAllowed("com.chat", false))
        assertEquals(setOf("com.other"), store.current())
        // \u6587\u4ef6\u91cc\u8fd8\u662f\u65e7\u7684:\u53ea\u9760\u5185\u5b58\u7684\u8bdd,\u91cd\u542f\u540e\u53c8\u8bfb\u5b83\u4e86
        assertEquals(setOf("com.chat", "com.other"), NoticeAllowStore(f).current())
        // \u518d\u9009\u4e00\u6b21(\u540d\u5355\u770b\u4e0a\u53bb\u6ca1\u53d8)\u4e5f\u4f1a\u91cd\u5199;\u5199\u5f97\u4e0b\u53bb\u4e86\u5c31\u5b58\u4e0b\u6765
        mendWrites(f)
        assertTrue(store.setAllowed("com.chat", false))
        assertEquals(setOf("com.other"), NoticeAllowStore(f).current())
    }

    @Test fun failedGrantIsNotApplied() {
        val f = tempFile()
        val store = NoticeAllowStore(f)
        assertTrue(store.setAllowed("com.other", true))
        breakWrites(f)
        assertFalse(store.setAllowed("com.chat", true))
        assertEquals(setOf("com.other"), store.current())
        assertEquals(setOf("com.other"), NoticeAllowStore(f).current())
    }

    // \u5df2\u7ecf\u5728\u540d\u5355\u91cc\u7684 App \u518d\u8bbe\u4e00\u6b21(\u53ea\u662f\u6539\u6863\u4f4d):\u540d\u5355\u6ca1\u53d8,\u4e0d\u5199\u6587\u4ef6,\u5199\u4e0d\u4e0b\u53bb\u4e5f\u4e0d\u788d\u4e8b
    @Test fun unchangedListNeedsNoWrite() {
        val f = tempFile()
        val store = NoticeAllowStore(f)
        assertTrue(store.setAllowed("com.chat", true))
        assertTrue(store.setAllowed("com.other", true))
        breakWrites(f)
        assertTrue(store.setAllowed("com.chat", true))
        assertTrue(store.setAllowed("com.none", false))
        // \u6709\u4e00\u4e2a\u300c\u53bb\u6389\u300d\u6ca1\u5b58\u4e0b\u6765\u4e4b\u540e,\u522b\u7684 App \u6539\u6863\u4f4d\u4ecd\u7136\u7b97\u6210(\u5b83\u672c\u6765\u5c31\u5728\u540d\u5355\u91cc,\u6587\u4ef6\u91cc\u4e5f\u5728)
        assertFalse(store.dirty)
        assertFalse(store.setAllowed("com.other", false))
        assertTrue(store.dirty)
        assertTrue(store.setAllowed("com.chat", true))
        assertEquals(setOf("com.chat"), store.current())
        // \u90a3\u4e00\u4e2a\u300c\u53bb\u6389\u300d\u8fd8\u662f\u6ca1\u5199\u6210:\u4ecd\u7136\u8bf4\u5f97\u51fa\u6765(\u9875\u9762\u636e\u6b64\u4e00\u76f4\u63d0\u793a),\u5199\u6210\u4e86\u624d\u4e0d\u8bf4
        assertTrue(store.dirty)
        mendWrites(f)
        assertTrue(store.setAllowed("com.chat", true))
        assertFalse(store.dirty)
        assertEquals(setOf("com.chat"), NoticeAllowStore(f).current())
    }

    // \u6ca1\u5b58\u4e0b\u6765\u7684\u300c\u4e0d\u8bfb\u300d\u8bb0\u5728\u504f\u597d\u91cc:\u91cd\u542f\u540e\u5148\u7167\u529e(\u6587\u4ef6\u91cc\u8fd8\u7559\u7740\u5b83),\u5199\u6210\u4e86\u5c31\u4e0d\u518d\u8bb0
    @Test fun unsavedRemovalSurvivesARestart() {
        val f = tempFile()
        val revokes = Revokes()
        val store = NoticeAllowStore(f)
        assertTrue(AllowEdits.set(store, revokes, "com.chat", true))
        assertTrue(AllowEdits.set(store, revokes, "com.other", true))
        assertTrue(revokes.allowRevoked.isEmpty())
        breakWrites(f)
        assertFalse(AllowEdits.set(store, revokes, "com.chat", false))
        assertEquals(setOf("com.chat"), revokes.allowRevoked)

        // \u91cd\u542f,\u8fd8\u662f\u5199\u4e0d\u4e0b\u53bb:\u6587\u4ef6\u91cc\u6709\u5b83,\u4f46\u5185\u5b58\u91cc\u7684\u540d\u5355\u6ca1\u6709;\u4ecd\u7136\u8bb0\u7740
        val second = NoticeAllowStore(f)
        assertEquals(setOf("com.chat", "com.other"), second.current())
        AllowEdits.replay(second, revokes)
        assertEquals(setOf("com.other"), second.current())
        assertEquals(setOf("com.chat"), revokes.allowRevoked)
        assertTrue(second.dirty)

        // \u518d\u91cd\u542f,\u5199\u5f97\u4e0b\u53bb\u4e86:\u8865\u5199\u8fdb\u6587\u4ef6,\u4e0d\u518d\u8bb0
        mendWrites(f)
        val third = NoticeAllowStore(f)
        AllowEdits.replay(third, revokes)
        assertEquals(setOf("com.other"), third.current())
        assertEquals(setOf("com.other"), NoticeAllowStore(f).current())
        assertTrue(revokes.allowRevoked.isEmpty())
    }

    // \u300c\u4e0d\u8bfb\u300d\u6ca1\u5b58\u4e0b\u6765\u4e4b\u540e\u7528\u6237\u53c8\u628a\u5b83\u9009\u56de\u6765:\u5b58\u6210\u4e86\u624d\u8bfb,\u4e5f\u4e0d\u518d\u8bb0\u7740\u8981\u53bb\u6389\u5b83
    @Test fun grantingAgainClearsTheUnsavedRemoval() {
        val f = tempFile()
        val revokes = Revokes()
        val store = NoticeAllowStore(f)
        AllowEdits.set(store, revokes, "com.chat", true)
        breakWrites(f)
        assertFalse(AllowEdits.set(store, revokes, "com.chat", false))
        // \u8fd8\u5199\u4e0d\u4e0b\u53bb:\u52a0\u4e0d\u56de\u6765,\u4ecd\u7136\u4e0d\u8bfb\u3001\u4ecd\u7136\u8bb0\u7740
        assertFalse(AllowEdits.set(store, revokes, "com.chat", true))
        assertEquals(emptySet<String>(), store.current())
        assertEquals(setOf("com.chat"), revokes.allowRevoked)
        mendWrites(f)
        assertTrue(AllowEdits.set(store, revokes, "com.chat", true))
        assertEquals(setOf("com.chat"), store.current())
        assertTrue(revokes.allowRevoked.isEmpty())
        val next = NoticeAllowStore(f)
        AllowEdits.replay(next, revokes)
        assertEquals(setOf("com.chat"), next.current())
    }
}
