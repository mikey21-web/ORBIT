package com.orbit.assistant.core.screen.uistate

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class AccuracyTest {
    private fun loc(
        name: String, x: Int = 100, y: Int = 100, ctx: String? = "\u4e0a\u4e00\u9879", role: String = "TextView", rid: String? = null,
        hint: Boolean = false, inList: Boolean = false,
    ) = ElementLocator(role, name, rid, x, y, ctx, hint, inList)

    @Test fun findsSameElementAfterSmallShift() {
        val prev = loc("\u84dd\u7259")
        val after = listOf(loc("WLAN", ctx = null), loc("\u84dd\u7259", y = 150))
        assertEquals(Relocation.Found(1), relocate(prev, listOf(prev), after, 720))
    }

    @Test fun goneWhenNotInNewList() {
        assertEquals(Relocation.Gone, relocate(loc("\u84dd\u7259"), listOf(loc("\u84dd\u7259")), listOf(loc("WLAN")), 720))
    }

    @Test fun ambiguousWhenDuplicatedOrNameless() {
        val prev = loc("\u5220\u9664")
        assertEquals(Relocation.Ambiguous, relocate(prev, listOf(prev), listOf(prev, prev.copy(centerY = 300)), 720))
        assertEquals(Relocation.Ambiguous, relocate(prev, listOf(prev, prev.copy(centerY = 300)), listOf(prev), 720))
        assertEquals(Relocation.Ambiguous, relocate(loc(""), listOf(loc("")), listOf(loc("")), 720))
    }

    @Test fun namelessWithResourceIdCanBeFound() {
        val prev = loc("", rid = "com.x:id/cart")
        assertEquals(Relocation.Found(0), relocate(prev, listOf(prev), listOf(prev.copy(centerX = 120)), 720))
    }

    @Test fun movedWhenContextChangesOrShiftTooFar() {
        val prev = loc("\u52a0\u5165\u8d2d\u7269\u8f66", ctx = "\u5546\u54c1 A")
        assertEquals(Relocation.Moved, relocate(prev, listOf(prev), listOf(prev.copy(context = "\u5546\u54c1 B")), 720))
        // 0.15 × 720 = 108px
        assertEquals(Relocation.Moved, relocate(prev, listOf(prev), listOf(prev.copy(centerY = 100 + 109)), 720))
        assertEquals(Relocation.Found(0), relocate(prev, listOf(prev), listOf(prev.copy(centerY = 100 + 108)), 720))
    }

    // \u9875\u9762\u5176\u4f59\u90e8\u5206\u4e0d\u52a8(\u5e95\u680f\u4e09\u9879),\u53ea\u6709\u76ee\u6807\u81ea\u5df1\u5728\u53d8:\u5012\u8ba1\u65f6\u3001\u8f6e\u64ad\u7684\u9884\u7f6e\u8bcd\u3001\u8f6e\u64ad\u5bfc\u81f4\u7684\u4e0a\u4e0b\u6587\u53d8\u5316
    private val tabs = listOf(loc("\u9996\u9875", 100, 1500, null), loc("\u6d88\u606f", 360, 1500, "\u9996\u9875"), loc("\u6211\u7684", 620, 1500, "\u6d88\u606f"))

    @Test fun sameSpotFoundWhenOnlyItsTextChangedOnAStillPage() {
        val prev = loc("\u8df3\u8fc7 3", 600, 50, ctx = "\u5e7f\u544a", role = "Button", rid = "com.x:id/skip")
        val after = tabs + prev.copy(name = "\u8df3\u8fc7 2")
        assertEquals(Relocation.Found(3), relocate(prev, tabs + prev, after, 720))
    }

    @Test fun countdownOnASparseSplashPageIsFound() {
        // \u5f00\u5c4f\u5e7f\u544a\u9875\u53ea\u6709\u5be5\u5be5\u51e0\u4e2a\u6709\u540d\u5143\u7d20
        val prev = loc("\u8df3\u8fc7 3", 600, 50, ctx = null, role = "TextView", rid = "com.x:id/skip")
        val rest = listOf(loc("\u5e7f\u544a", 600, 1500, "\u8df3\u8fc7 3"), loc("\u6d4f\u89c8\u5668", 360, 1550, "\u5e7f\u544a"))
        assertEquals(Relocation.Found(0), relocate(prev, listOf(prev) + rest, listOf(prev.copy(name = "\u8df3\u8fc7 2")) + rest, 720))
    }

    @Test fun rotatingPlaceholderInSearchBarIsFound() {
        val prev = loc("\u5b9d\u5b89\u79df\u623f", 360, 200, ctx = "\u5b9a\u4f4d", role = "EditText", rid = "com.x:id/search_bar", hint = true)
        val after = tabs + prev.copy(name = "\u5e73\u677f\u7535\u8111")
        assertEquals(Relocation.Found(3), relocate(prev, tabs + prev, after, 720))
    }

    @Test fun differentControlInTheSameSpotIsNeverTaken() {
        // \u540d\u5b57\u53d8\u4e86\u3001\u53bb\u6389\u6570\u5b57\u548c\u7a7a\u767d\u540e\u4e5f\u5bf9\u4e0d\u4e0a:\u662f\u53e6\u4e00\u4e2a\u63a7\u4ef6(\u6216\u540c\u4e00\u63a7\u4ef6\u6362\u4e86\u542b\u4e49),\u4e0d\u80fd\u66ff\u6a21\u578b\u70b9
        val follow = loc("\u5173\u6ce8", 600, 300, role = "Button", rid = "com.x:id/follow")
        assertEquals(Relocation.Gone, relocate(follow, tabs + follow, tabs + follow.copy(name = "\u5df2\u5173\u6ce8"), 720))
        val next = loc("\u4e0b\u4e00\u6b65", 360, 1300, role = "Button", rid = "com.x:id/primary")
        assertEquals(Relocation.Gone, relocate(next, tabs + next, tabs + next.copy(name = "\u786e\u8ba4\u652f\u4ed8"), 720))
        // \u6ca1\u6709\u8d44\u6e90 ID \u65f6\u8fde\u5012\u8ba1\u65f6\u4e5f\u4e0d\u653e\u5bbd
        val skip = loc("\u8df3\u8fc7 3", 600, 50, role = "Button")
        assertEquals(Relocation.Gone, relocate(skip, tabs + skip, tabs + skip.copy(name = "\u8df3\u8fc7 2"), 720))
        // \u65b0\u65e7\u4efb\u4e00\u65b9\u6ca1\u6709\u8d44\u6e90 ID \u4e5f\u4e0d\u653e\u5bbd
        val skipRid = skip.copy(resourceId = "com.x:id/skip")
        assertEquals(Relocation.Gone, relocate(skipRid, tabs + skipRid, tabs + skip.copy(name = "\u8df3\u8fc7 2"), 720))
        // \u4e0d\u662f\u63d0\u793a\u8bed\u7684\u666e\u901a\u6587\u5b57\u6362\u4e86\u4e5f\u4e0d\u7b97
        val plain = loc("\u5b9d\u5b89\u79df\u623f", 360, 200, role = "TextView", rid = "com.x:id/title")
        assertEquals(Relocation.Gone, relocate(plain, tabs + plain, tabs + plain.copy(name = "\u5e73\u677f\u7535\u8111"), 720))
    }

    @Test fun contextChangeInsideAListIsNotRelaxed() {
        val prev = loc("\u8d2d\u4e70", 360, 200, ctx = "\u5546\u54c1 A", role = "Button", inList = true)
        assertEquals(Relocation.Moved, relocate(prev, tabs + prev, tabs + prev.copy(context = "\u5546\u54c1 B"), 720))
    }

    @Test fun contextChangedByCarouselOnAStillPageIsFound() {
        val prev = loc("\u641c\u7d22", 360, 200, ctx = "\u8f6e\u64ad\u56fe A", role = "Button")
        val after = tabs + prev.copy(context = "\u8f6e\u64ad\u56fe B")
        assertEquals(Relocation.Found(3), relocate(prev, tabs + prev, after, 720))
    }

    @Test fun sameSpotNotTrustedWhenThePageScrolledOrChanged() {
        val prev = loc("\u52a0\u5165\u8d2d\u7269\u8f66", 360, 400, ctx = "\u5546\u54c1 A", role = "Button")
        val rows = listOf(loc("\u5546\u54c1 A", 100, 300, null), loc("\u5546\u54c1 B", 100, 500, "\u5546\u54c1 A"), loc("\u5546\u54c1 C", 100, 700, "\u5546\u54c1 B"))
        // \u5217\u8868\u4e0a\u79fb\u4e00\u884c:\u522b\u7684\u5546\u54c1\u7684\u6309\u94ae\u521a\u597d\u632a\u5230\u539f\u4f4d\u7f6e
        val scrolled = rows.map { it.copy(centerY = it.centerY - 200) } + prev.copy(context = "\u5546\u54c1 B")
        assertEquals(Relocation.Moved, relocate(prev, rows + prev, scrolled, 720))
        // \u6362\u4e86\u4e00\u9875:\u540c\u4f4d\u7f6e\u7684\u6309\u94ae\u540d\u5b57\u4e5f\u53d8\u4e86
        val otherPage = listOf(loc("\u8bbe\u7f6e", 100, 300, null), loc("\u5173\u4e8e", 100, 500, "\u8bbe\u7f6e"), prev.copy(name = "\u9000\u51fa\u767b\u5f55"))
        assertEquals(Relocation.Gone, relocate(prev, rows + prev, otherPage, 720))
    }

    /** \u6a21\u62df\u8f93\u5165\u6846:[accepts] \u4e3a false \u65f6\u5199\u5165\u88ab\u5ffd\u7565;[clearable] \u4e3a false \u65f6\u6e05\u7a7a\u88ab\u5ffd\u7565;[format] \u6a21\u62df\u8f93\u5165\u6846\u81ea\u5df1\u6539\u5199\u6587\u5b57\u3002 */
    private class FakeField(
        var text: String?,
        val accepts: Boolean = true,
        val clearable: Boolean = true,
        val writeResult: Boolean = true,
        val format: (String) -> String = { it },
    ) : TextField {
        var writes = 0
        override fun read() = text
        override fun write(text: String): Boolean {
            writes++
            if (text.isEmpty()) { if (clearable && this.text != null) this.text = "" }
            else if (accepts && this.text != null) this.text = format(text)
            return writeResult
        }
    }

    private fun type(f: FakeField, t: String) = runBlocking { typeAndVerify(f, t) }

    @Test fun matchWhenTextLands() {
        assertEquals(Verification.MATCH, type(FakeField(""), "WLAN"))
        assertEquals(Verification.MATCH, type(FakeField("\u65e7\u5185\u5bb9"), "WLAN"))
        // \u53f7\u7801\u5206\u7ec4\u52a0\u7684\u7a7a\u683c\u4e0d\u5f71\u54cd
        assertEquals(Verification.MATCH, type(FakeField("", format = { "138 0013 8000" }), "13800138000"))
    }

    @Test fun retriesOnlyOnceAndOnlyWhenTheTextDidNotLand() {
        val landed = FakeField("")
        assertEquals(Verification.MATCH, type(landed, "WLAN"))
        assertEquals(1, landed.writes)
        val first = object : TextField {
            var writes = 0; var text = ""
            override fun read() = text
            override fun write(text: String): Boolean { writes++; if (writes == 2) this.text = text; return true }
        }
        assertEquals(Verification.MATCH, runBlocking { typeAndVerify(first, "WLAN") })
        assertEquals(2, first.writes)
    }

    @Test fun passwordFieldIsWrittenOnceAndNeverRetried() {
        // \u5bc6\u7801\u6846\u54ea\u6015\u8bfb\u5f97\u51fa\u4e1c\u897f(\u5706\u70b9)\u3001\u5bf9\u4e0d\u4e0a,\u4e5f\u53ea\u5199\u4e00\u6b21
        val f = FakeField("", accepts = false)
        assertEquals(Verification.UNKNOWN, runBlocking { typeAndVerify(f, "pw123456", secret = true) })
        assertEquals(1, f.writes)
    }

    @Test fun ignoredWriteIsNotMatch() {
        val f = FakeField("", accepts = false)
        assertEquals(Verification.MISMATCH, type(f, "WLAN"))
        assertEquals(2, f.writes) // \u91cd\u8bd5\u4e86\u4e00\u6b21
    }

    @Test fun writeReportedFailedIsAFailedAttempt() {
        // \u6846\u91cc\u6587\u5b57\u53d8\u4e86\u4f46\u52a8\u4f5c\u62a5\u5931\u8d25:\u4e0d\u7b97\u6210\u529f,\u91cd\u8bd5\u540e\u4ecd\u6309\u5931\u8d25\u5904\u7406
        assertEquals(Verification.MISMATCH, type(FakeField("", accepts = false, writeResult = false), "WLAN"))
    }

    @Test fun containsIsNotEqual() {
        assertEquals(Verification.MISMATCH, type(FakeField("", format = { "${it}\u8bbe\u7f6e" }), "WLAN"))
    }

    @Test fun baselineAlreadyTargetAndWriteIgnoredIsNotMatch() {
        // \u6e05\u4e0d\u6389\u4e5f\u5199\u4e0d\u8fdb:\u524d\u540e\u4e00\u6837,\u65e0\u4ece\u5224\u65ad
        assertEquals(Verification.UNKNOWN, type(FakeField("WLAN", accepts = false, clearable = false), "WLAN"))
        // \u80fd\u6e05\u7a7a\u4f46\u5199\u4e0d\u8fdb:\u6e05\u7a7a\u540e\u8bfb\u56de\u4e3a\u7a7a,\u5199\u5165\u540e\u4ecd\u4e3a\u7a7a
        assertEquals(Verification.MISMATCH, type(FakeField("WLAN", accepts = false), "WLAN"))
        // \u80fd\u6e05\u7a7a\u4e5f\u80fd\u5199:\u771f\u7684\u5199\u8fdb\u53bb\u4e86
        assertEquals(Verification.MATCH, type(FakeField("WLAN"), "WLAN"))
    }

    @Test fun fieldStuckOnSameTextButAppReactedIsUnknown() {
        // \u6846\u5bf9\u65e0\u969c\u788d\u4e00\u76f4\u62a5\u540c\u4e00\u6bb5\u6587\u5b57(\u5982\u63d0\u793a\u8bed),\u4f46\u754c\u9762\u4e0a\u51fa\u73b0\u4e86\u8054\u60f3\u8bcd:App \u6536\u5230\u4e86\u5b57,\u53ea\u662f\u8bfb\u4e0d\u56de
        fun run(f: FakeField, reacted: Boolean) = runBlocking { typeAndVerify(f, "\u5929\u6c14", reacted = { reacted }) }
        assertEquals(Verification.UNKNOWN, run(FakeField("\u8bf7\u8f93\u5165\u5173\u952e\u8bcd", accepts = false), reacted = true))
        assertEquals(Verification.MISMATCH, run(FakeField("\u8bf7\u8f93\u5165\u5173\u952e\u8bcd", accepts = false), reacted = false))
        // \u6bcf\u6b21\u5199\u5165\u90fd\u5931\u8d25:\u754c\u9762\u518d\u600e\u4e48\u53d8\u4e5f\u4e0d\u662f\u6211\u4eec\u6253\u8fdb\u53bb\u7684
        assertEquals(Verification.MISMATCH, run(FakeField("\u8bf7\u8f93\u5165\u5173\u952e\u8bcd", accepts = false, writeResult = false), reacted = true))
        // \u6846\u91cc\u7684\u5b57\u53d8\u4e86\u4f46\u4e0d\u5bf9:\u4e0d\u662f\u300c\u8bfb\u4e0d\u56de\u300d,\u4ecd\u662f\u6ca1\u6253\u5bf9
        assertEquals(Verification.MISMATCH, run(FakeField("", format = { "${it}\u8bbe\u7f6e" }), reacted = true))
    }

    @Test fun retryUsesTheOtherWriteChannel() {
        val f = object : TextField {
            var text = ""
            var directWrites = 0
            var pasteWrites = 0
            override fun read() = text
            override fun write(text: String): Boolean {
                directWrites++
                return true // \u52a8\u4f5c\u88ab\u63a5\u53d7,\u4f46\u663e\u793a\u6587\u5b57\u6ca1\u53d8
            }
            override fun retry(text: String): Boolean {
                pasteWrites++
                this.text = text
                return true
            }
        }
        assertEquals(Verification.MATCH, runBlocking { typeAndVerify(f, "WLAN") })
        assertEquals(1, f.directWrites)
        assertEquals(1, f.pasteWrites)
    }

    @Test fun unreadableFieldCannotHideARejectedWrite() {
        val f = FakeField(null, writeResult = false)
        assertEquals(Verification.MISMATCH, type(f, "secret"))
        assertEquals(1, f.writes)
        assertEquals(Verification.MISMATCH, runBlocking { typeAndVerify(f, "secret", secret = true) })
    }

    @Test fun unreadableFieldIsUnknown() {
        val f = FakeField(null)
        assertEquals(Verification.UNKNOWN, type(f, "secret"))
        assertEquals(1, f.writes)
    }

    @Test fun emptyTextMeansClear() {
        assertEquals(Verification.MATCH, type(FakeField("\u65e7\u5185\u5bb9"), ""))
        assertEquals(Verification.MISMATCH, type(FakeField("\u65e7\u5185\u5bb9", clearable = false), ""))
    }

    @Test fun labelReadbackIsAmbiguousWithoutChangingTheUsersText() {
        assertEquals(true, ambiguousFieldReadback("Search results", "Search", "results"))
        assertEquals(true, ambiguousFieldReadback("Search\n\tresults", "Search", "results"))
        assertEquals(true, ambiguousFieldReadback("  Search  results  ", "Search", "results"))
        assertEquals(false, ambiguousFieldReadback("Searchresults", "Search", "results"))
        assertEquals(false, ambiguousFieldReadback("Search results", "Search", "Search results"))
        assertEquals(false, ambiguousFieldReadback("Search results", "Search", "result"))
        assertEquals(false, ambiguousFieldReadback("Search results", null, "results"))
        assertEquals(false, ambiguousFieldReadback("Search results", "Search", ""))
        // \u7528\u6237\u6b63\u6587\u6070\u597d\u7b49\u4e8e\u76ee\u6807\u65f6\u7531\u8c03\u7528\u65b9\u4f18\u5148\u6309\u7cbe\u786e\u8bfb\u56de\u5904\u7406,\u4e0d\u8d70\u8fd9\u4e2a\u6b67\u4e49\u5224\u65ad\u3002
        assertEquals(false, ambiguousFieldReadback("results", "Search", "results"))
    }

    @Test fun ambiguousReadbackStopsBeforeTheSecondWrite() {
        val f = object : TextField {
            var writes = 0
            override fun read(): String? = if (writes == 0) "" else null
            override fun write(text: String): Boolean { writes++; return true }
        }
        assertEquals(Verification.UNKNOWN, runBlocking { typeAndVerify(f, "results") })
        assertEquals(1, f.writes)
    }
}
