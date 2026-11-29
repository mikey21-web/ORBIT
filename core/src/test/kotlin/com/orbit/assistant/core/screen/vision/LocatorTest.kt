package com.orbit.assistant.core.screen.vision

import com.orbit.assistant.core.screen.uistate.ScreenFamily
import com.orbit.assistant.core.agent.FakeModel
import com.orbit.assistant.core.model.ModelError
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Base64

internal val FRAME_A: ByteArray = JvmTestImageOps.encode(100, 200) { x, _ -> if (x < 50) 30 else 200 }
internal val FRAME_B: ByteArray = JvmTestImageOps.encode(100, 200) { _, y -> if (y < 100) 30 else 200 }
internal val BLACK: ByteArray = JvmTestImageOps.encode(100, 200) { _, _ -> 0 }

internal fun uiEl(ref: String, name: String, bounds: List<Int>, res: String? = null) =
    UiElement(ref, "button", name, 0, 0, bounds, res, true, false, false)

/** \u622a\u56fe\u6309 [shots] \u4f9d\u6b21\u7ed9,\u7ed9\u5b8c\u540e\u4e00\u76f4\u7ed9\u6700\u540e\u4e00\u5f20;[peek] \u8fd4\u56de [elements]\u3002 */
internal class LocScreen(
    var elements: List<UiElement> = emptyList(),
    vararg shots: ByteArray?,
    var secure: Boolean = false,
    var hasWindow: Boolean = true,
    var captureError: String? = null,
) : ScreenPort {
    var peekFails = false
    var width = 1080
    var height = 2400
    private val queue = ArrayDeque(shots.toList().ifEmpty { listOf(FRAME_A) })
    var peeks = 0
    val taps = mutableListOf<String>()
    fun show(vararg next: ByteArray?) { queue.clear(); queue.addAll(next.toList()) }
    private fun read(id: String) = ScreenSnapshot(id, if (hasWindow) "com.android.settings" else null, elements, width, height,
        hasWindow = hasWindow, captureError = captureError)
    override suspend fun snapshot() = read("s")
    override suspend fun peek(): ScreenSnapshot {
        if (peekFails) throw IllegalStateException("unreadable")
        peeks++; return read("p$peeks")
    }
    override suspend fun screenshotPng(): ByteArray? {
        if (captureError != null) return null
        return if (queue.size > 1) queue.removeFirst() else queue.firstOrNull()
    }
    override suspend fun isProtected() = secure
    override suspend fun tapRef(ref: String, snapshotId: String): ActionResult { taps += "ref $ref"; return ActionResult.Ok(changed = true) }
    override suspend fun tapXY(x: Int, y: Int): ActionResult { taps += "$x,$y"; return ActionResult.Ok(changed = true) }
    override suspend fun typeText(ref: String?, snapshotId: String?, text: String) = ActionResult.Ok()
    override suspend fun clearText(ref: String?, snapshotId: String?) = ActionResult.Ok()
    override suspend fun scroll(ref: String?, snapshotId: String?, down: Boolean) = ActionResult.Ok()
    override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long) = ActionResult.Ok()
    override suspend fun back(): ActionResult { taps += "phone_back"; return ActionResult.Ok(changed = true) }
    override suspend fun pressKey(keyCode: Int) = ActionResult.Ok()
    override suspend fun openApp(packageName: String, cold: Boolean) = ActionResult.Ok()
    override suspend fun waitStable(timeoutMs: Long) = true
    override suspend fun listApps() = listOf("com.android.settings" to "\u8bbe\u7f6e")
}

internal fun says(vararg replies: Any) = FakeModel(*replies.map { if (it is String) ModelReply(listOf(Part.Text(it)), StopReason.EndTurn, null) else it }.toTypedArray())

class LocatorTest {
    private val wlan = uiEl("@e1", "WLAN", listOf(0, 100, 999, 160))
    private fun locator(screen: ScreenPort, model: FakeModel, registry: LocateRegistry = LocateRegistry()) =
        Locator(screen, VisionService(model, JvmTestImageOps), registry, ScreenFamily("phone", "p"))

    private fun found(r: LocateResult) = r as? LocateResult.Found ?: throw AssertionError("expected Found, got $r")
    private fun notFound(r: LocateResult) = r as? LocateResult.NotFound ?: throw AssertionError("expected NotFound, got $r")

    @Test fun treePathUniqueExactMatch() = runTest {
        // \u5d4c\u5957\u3001\u540c\u4e2d\u5fc3\u7684\u540c\u540d\u5143\u7d20\u7b97\u4e00\u4e2a
        val inner = uiEl("@e2", "wlan", listOf(10, 110, 989, 150))
        val m = says()
        val reg = LocateRegistry()
        val r = found(locator(LocScreen(listOf(wlan, inner, uiEl("@e3", "WLAN \u8bbe\u7f6e\u8bf4\u660e", listOf(0, 300, 999, 360)))), m, reg).locate("WLAN \u90a3\u4e00\u884c", " W LAN "))
        assertEquals("elements", r.source)
        assertEquals(500 to 130, r.x to r.y)
        assertArrayEquals(intArrayOf(0, 100, 999, 160), r.box)
        assertEquals("@v1", r.ref); assertTrue(r.snapshotId.startsWith("loc_"))
        assertTrue("\u6ca1\u6709\u8d70\u89c6\u89c9", m.requests.isEmpty())
        val (p, hash) = reg.get(r.ref, r.snapshotId)!!
        assertEquals(Point(500, 130), p); assertEquals(JvmTestImageOps.aHash(FRAME_A), hash)
        // \u8d44\u6e90 ID \u4e5f\u8ba4
        val byId = found(locator(LocScreen(listOf(uiEl("@e9", "", listOf(0, 0, 100, 100), res = "com.x:id/Wifi_Switch"))), says()).locate("\u5f00\u5173", "com.x:id/wifi_switch"))
        assertEquals(50 to 50, byId.x to byId.y)
    }

    @Test fun treePathAmbiguousFallsToVision() = runTest {
        val twice = listOf(wlan, uiEl("@e2", "WLAN", listOf(0, 500, 999, 560)))
        val m = says("""{"bbox_2d":[0,100,1000,161],"seen":"WLAN"}""", "\u662f")
        val r = found(locator(LocScreen(twice), m).locate("\u9876\u4e0a\u90a3\u4e2a WLAN", "WLAN"))
        assertEquals("vision", r.source)
        assertEquals("WLAN", r.seen)
        assertEquals(2, m.requests.size)
        // \u7b2c\u4e00\u6b21\u95ee:\u622a\u56fe 2 + \u63cf\u8ff0\u548c\u539f\u6587
        val text = (m.requests[0].single().parts[0] as Part.Text).text
        assertTrue(text, "\u9876\u4e0a\u90a3\u4e2a WLAN" in text && "\"WLAN\"" in text)
    }

    @Test fun treePathSkippedWhenScreenMoved() = runTest {
        val s = LocScreen(listOf(wlan), FRAME_A, FRAME_B)
        val m = says("""{"bbox_2d":[0,100,1000,161],"seen":"WLAN"}""", "yes")
        val r = found(locator(s, m).locate("WLAN", "WLAN"))
        assertEquals("vision", r.source)
    }

    @Test fun rejectsMalformedBoxes() = runTest {
        for (reply in listOf(
            """{"bbox_2d":[0.1,0.2,0.3,0.4],"seen":"x"}""",
            """{"bbox_2d":[0,0,100,100]} {"bbox_2d":[200,200,300,300]}""",
            """{"bbox_2d":[300,0,100,100]}""",
            """{"bbox_2d":[0,0,1001,100]}""",
            "\u6211\u5728\u5c4f\u5e55\u4e0a\u6ca1\u6709\u770b\u5230\u5b83",
            "null",
            "```json\nnull\n```",
            // \u53ea\u6709\u4e00\u4e2a bbox_2d \u952e,\u4f46\u7ed9\u4e86\u4e24\u7ec4\u56db\u4e2a\u6570
            """{"bbox_2d":[0,0,100,100],"other":[200,200,300,300]}""",
        )) {
            val m = says(reply, "\u662f")
            val r = notFound(locator(LocScreen(), m).locate("\u67d0\u4e2a\u56fe\u6807", null))
            assertEquals(reply, "not_found", r.reason)
            assertEquals(reply, 2, m.requests.size)
        }
    }

    @Test fun visionLocateRetriesOnceOnNotFounded() = runTest {
        // \u7b2c\u4e00\u6b21\u6846\u9009\u7ed9\u51fa\u574f\u6846(not_found)\uff0c\u91cd\u8bd5\u4e00\u6b21\u5c31\u547d\u4e2d——\u6a21\u578b\u5b9a\u4f4d\u672c\u8eab\u4f1a\u6296\uff0c\u4e00\u6b21\u77ac\u6001\u5931\u8d25\u4e0d\u8be5\u76f4\u63a5\u5224\u6b7b
        val m = says(
            """{"bbox_2d":[0.1,0.2,0.3,0.4],"seen":"x"}""",
            """{"bbox_2d":[0,100,1000,161],"seen":"WLAN"}""",
            "\u662f",
        )
        val r = found(locator(LocScreen(), m).locate("WLAN", null))
        assertEquals("vision", r.source)
        assertEquals(3, m.requests.size)
    }

    @Test fun visionLocateRetriesOnceOnNotConfirmed() = runTest {
        val m = says(
            """{"bbox_2d":[0,100,1000,161],"seen":"WLAN"}""", "\u5426",
            """{"bbox_2d":[0,100,1000,161],"seen":"WLAN"}""", "\u662f",
        )
        val r = found(locator(LocScreen(), m).locate("WLAN", null))
        assertEquals("vision", r.source)
        assertEquals(4, m.requests.size)
    }

    @Test fun scalesTo999() = runTest {
        val r = found(locator(LocScreen(), says("```json\n{\"bbox_2d\": [500, 0, 1000, 1000]}\n```", "Yes.")).locate("\u53f3\u534a\u8fb9", null))
        assertArrayEquals(intArrayOf(500, 0, 999, 999), r.box)
        assertEquals(750 to 500, r.x to r.y)
        assertEquals(null, r.seen)
        // \u6ca1\u6838\u5bf9\u8fc7\u540d\u5b57:\u63d0\u9192\u5148\u770b seen
        assertNotNull(r.note)
    }

    @Test fun nameMismatchOnSeen() = runTest {
        val r = notFound(locator(LocScreen(), says("""{"bbox_2d":[0,100,1000,161],"seen":"\u84dd\u7259"}""")).locate("WLAN", "WLAN"))
        assertEquals("name_mismatch", r.reason)
        assertTrue(r.message, "\u84dd\u7259" in r.message)
        // \u4e92\u76f8\u5305\u542b\u4e0d\u7b97\u5bf9\u4e0d\u4e0a
        found(locator(LocScreen(), says("""{"bbox_2d":[0,100,1000,161],"seen":"WLAN \u5df2\u8fde\u63a5"}""", "\u662f")).locate("WLAN", "WLAN"))
    }

    @Test fun nameMismatchOnElementAtCenter() = runTest {
        val bt = uiEl("@e1", "\u84dd\u7259", listOf(0, 100, 999, 160))
        val r = notFound(locator(LocScreen(listOf(bt)), says("""{"bbox_2d":[0,100,1000,161],"seen":"WLAN"}""")).locate("WLAN", "WLAN"))
        assertEquals("name_mismatch", r.reason)
        assertTrue(r.message, "\u84dd\u7259" in r.message)
        // \u9762\u79ef\u8d85\u8fc7\u534a\u5c4f\u7684\u5bb9\u5668\u4e0d\u7b97\u300c\u90a3\u4e00\u70b9\u4e0a\u7684\u5143\u7d20\u300d
        val root = uiEl("@e1", "\u8bbe\u7f6e", listOf(0, 0, 999, 999))
        found(locator(LocScreen(listOf(root)), says("""{"bbox_2d":[0,100,1000,161],"seen":"WLAN"}""", "\u662f")).locate("WLAN", "WLAN"))
    }

    @Test fun notConfirmedUnlessYes() = runTest {
        val box = """{"bbox_2d":[0,100,1000,161],"seen":"WLAN"}"""
        for (answer in listOf("\u5426", "\u4e0d\u662f", "\u53ef\u80fd\u662f", "No", "yesterday")) {
            val r = notFound(locator(LocScreen(), says(box, answer, box, answer)).locate("WLAN", null))
            assertEquals(answer, "not_confirmed", r.reason)
        }
        for (answer in listOf("\u662f", "\u662f\u7684", "Yes", " yes, it is")) {
            found(locator(LocScreen(), says(box, answer)).locate("WLAN", null))
        }
        // \u590d\u770b\u7528\u7684\u662f\u753b\u4e86\u7ea2\u6846\u7684\u56fe,\u95ee\u7684\u662f target
        val m = says(box, "\u662f")
        found(locator(LocScreen(), m).locate("WLAN \u5f00\u5173", null))
        val confirm = m.requests[1].single()
        assertTrue(m.system!!, "\"WLAN \u5f00\u5173\"" in m.system!!)
        val framed = Base64.getDecoder().decode((confirm.parts.last() as Part.Image).pngBase64)
        assertTrue(JvmTestImageOps.decode(framed).px.any { (it.toInt() and 0xFF) == 255 })
    }

    @Test fun protectedContent() = runTest {
        for (s in listOf(LocScreen(secure = true), LocScreen(emptyList(), BLACK, secure = true))) {
            val m = says()
            val r = notFound(locator(s, m).locate("WLAN", "WLAN"))
            assertEquals("protected_content", r.reason)
            assertTrue("\u53d7\u4fdd\u62a4\u7684\u753b\u9762\u4e0d\u4ea4\u7ed9\u89c6\u89c9\u6a21\u578b", m.requests.isEmpty())
            try {
                locator(s, m).describe("\u770b\u770b")
                fail("expected protected")
            } catch (e: ScreenUnavailable) {
                assertEquals("protected_content", e.reason)
            }
            assertTrue(m.requests.isEmpty())
        }
        // \u8fd8\u6ca1\u5f00 App(\u865a\u62df\u5c4f\u6ca1\u5efa):\u622a\u4e0d\u5230\u56fe,\u8bf4\u6e05\u695a,\u4e0d\u662f\u51fa\u9519
        val none = LocScreen(emptyList(), null, hasWindow = false)
        assertEquals("no_app_open", notFound(locator(none, says()).locate("WLAN", null)).reason)
        try {
            locator(none, says()).describe("\u770b\u770b"); fail("expected no_app_open")
        } catch (e: ScreenUnavailable) {
            assertEquals("no_app_open", e.reason)
        }
    }

    @Test fun paymentPageCanBeSentToVision() = runTest {
        val pages = listOf(
            listOf(uiEl("@e1", "\u786e\u8ba4\u652f\u4ed8", listOf(0, 800, 999, 900))),
            listOf(uiEl("@e1", "\u5b9e\u4ed8 ¥39.90", listOf(0, 600, 600, 660)), uiEl("@e2", "\u652f\u4ed8\u65b9\u5f0f", listOf(0, 700, 999, 760))),
        )
        for (els in pages) {
            assertNull(locator(LocScreen(els), says()).visionBlocker())
        }
        // \u5546\u54c1\u9875\u4e0a\u7684\u4ef7\u683c\u4e0d\u7b97\u4ed8\u6b3e\u9875
        found(locator(LocScreen(listOf(uiEl("@e1", "¥39.90", listOf(0, 600, 600, 660)), uiEl("@e2", "\u7acb\u5373\u8d2d\u4e70", listOf(0, 900, 999, 999)))),
            says("""{"bbox_2d":[0,900,1000,1000]}""", "\u662f")).locate("\u8d2d\u4e70\u6309\u94ae", null))
        // \u8bfb\u4e0d\u5230\u5c4f\u5c31\u65e0\u4ece\u786e\u8ba4,\u4e0d\u4f20
        val m = says()
        val r = notFound(locator(LocScreen().apply { peekFails = true }, m).locate("\u56fe\u6807", null))
        assertEquals("vision_unavailable", r.reason)
        assertTrue(m.requests.isEmpty())
    }

    @Test fun treeMatchNeedsOnScreenElement() = runTest {
        // \u5c4f\u5916\u7684\u5143\u7d20\u88ab\u538b\u5230\u8fb9\u4e0a\u3001\u9762\u79ef\u4e3a 0:\u4e0d\u7b97\u547d\u4e2d,\u6539\u8d70\u89c6\u89c9
        val m = says("""{"bbox_2d":[0,100,1000,161],"seen":"WLAN"}""", "\u662f")
        val r = found(locator(LocScreen(listOf(uiEl("@e1", "WLAN", listOf(0, 999, 999, 999)))), m).locate("WLAN", "WLAN"))
        assertEquals("vision", r.source)
        // \u6070\u597d\u534a\u5c4f\u7684\u5143\u7d20\u4e0d\u7b97\u300c\u90a3\u4e00\u70b9\u4e0a\u7684\u5143\u7d20\u300d
        val half = uiEl("@e1", "\u84dd\u7259", listOf(0, 0, 998, 500))
        found(locator(LocScreen(listOf(half)), says("""{"bbox_2d":[0,100,1000,161],"seen":"WLAN"}""", "\u662f")).locate("WLAN", "WLAN"))
    }

    @Test fun visionErrorIsVisionFailed() = runTest {
        assertEquals("vision_unavailable", notFound(locator(LocScreen(), says(ModelError.Network())).locate("WLAN", null)).reason)
        val box = """{"bbox_2d":[0,100,1000,161],"seen":"WLAN"}"""
        assertEquals("vision_unavailable", notFound(locator(LocScreen(), says(box, ModelError.Server(500))).locate("WLAN", null)).reason)
    }

    @Test fun describeSendsTaskAndScreenshot() = runTest {
        val m = says("[\u5c4f\u5e55] \u8bbe\u7f6e\u9996\u9875")
        assertEquals("[\u5c4f\u5e55] \u8bbe\u7f6e\u9996\u9875", locator(LocScreen(), m).describe("\u6253\u5f00 WLAN"))
        val msg = m.requests.single().single()
        assertEquals("What I want to do now: \u6253\u5f00 WLAN", (msg.parts[0] as Part.Text).text)
        assertTrue(msg.parts[1] is Part.Image)
        assertTrue(m.system!!, "[\u53ef\u4ea4\u4e92\u5143\u7d20]" in m.system!!)
    }

    /** \u5b9a\u4f4d\u51c6\u5ea6\u6ca1\u9a8c\u8bc1\u8fc7\u7684\u770b\u56fe\u6a21\u578b\u3002 */
    private fun unverified(vararg replies: String) = FakeModel(
        *replies.map { ModelReply(listOf(Part.Text(it)), StopReason.EndTurn, null) }.toTypedArray(), groundingVerified = false)

    /** \u6811\u591f\u7528\u7684\u4e00\u5c4f:\u516b\u4e2a\u6709\u540d\u5b57\u7684\u6309\u94ae,\u90fd\u4e0d\u5728\u8981\u627e\u7684\u6846\u91cc\u3002 */
    private fun adequate() = LocScreen((1..8).map { uiEl("@e$it", "\u8bbe\u7f6e\u9879$it", listOf(0, 300 + it * 70, 999, 360 + it * 70)) })

    @Test fun verifiedConfirmationCannotCertifyUnverifiedCoordinates() = runTest {
        val box = ModelReply(listOf(Part.Text("""{"bbox_2d":[0,100,1000,161],"seen":"WLAN"}""")), StopReason.EndTurn, null)
        val primary = FakeModel(box, ModelError.Auth(), box, ModelError.Auth(), groundingVerified = false)
        val backup = says("\u662f", "\u662f")
        val service = VisionService(primary, JvmTestImageOps, listOf(backup))
        found(Locator(adequate(), service, LocateRegistry(), ScreenFamily("phone", "p")).locate("WLAN \u90a3\u4e00\u884c", null))
        assertEquals(4, primary.requests.size)
        assertEquals(2, backup.requests.size)
    }

    @Test fun unusedUnverifiedBackupDoesNotDowngradeVerifiedCoordinates() = runTest {
        val primary = says("""{"bbox_2d":[0,100,1000,161],"seen":"WLAN"}""", "\u662f")
        val backup = unverified()
        val service = VisionService(primary, JvmTestImageOps, listOf(backup))
        found(Locator(adequate(), service, LocateRegistry(), ScreenFamily("phone", "p")).locate("WLAN \u90a3\u4e00\u884c", null))
        assertEquals(2, primary.requests.size)
        assertTrue(backup.requests.isEmpty())
    }

    @Test fun unverifiedVisionBoxNeedsSecondConsistentLook() = runTest {
        val box = """{"bbox_2d":[0,100,1000,161],"seen":"WLAN"}"""
        // \u518d\u6846\u4e00\u6b21\u3001\u770b\u5230\u7684\u4e00\u81f4\u3001\u4e24\u6b21\u590d\u770b\u90fd\u786e\u8ba4:\u4ea4\u51fa\u53bb
        val m = unverified(box, "\u662f", """{"bbox_2d":[10,105,990,158],"seen":"WLAN"}""", "\u662f")
        val r = found(locator(adequate(), m).locate("WLAN \u90a3\u4e00\u884c", null))
        assertFalse(r.unverified)
        assertEquals("vision", r.source); assertEquals(4, m.requests.size)
        // \u70b9\u6309\u7b2c\u4e00\u6b21\u7684\u6846\u7b97
        assertEquals(500 to 131, r.x to r.y)
        // \u7b2c\u4e8c\u6b21\u770b\u5230\u7684\u5b57\u4e0d\u4e00\u6837\u3001\u6846\u5230\u4e86\u522b\u5904\u3001\u7b2c\u4e8c\u6b21\u590d\u770b\u4e0d\u786e\u8ba4\u3001\u7b2c\u4e00\u6b21\u5c31\u6ca1\u7ed9 seen:\u90fd\u4e0d\u4ea4\u51fa\u53bb,\u63d0\u793a\u7528 phone_describe
        for (second in listOf(
            listOf("""{"bbox_2d":[0,100,1000,161],"seen":"\u84dd\u7259"}""", "\u662f"),
            listOf("""{"bbox_2d":[0,500,1000,561],"seen":"WLAN"}""", "\u662f"),
            listOf(box, "\u5426"),
            listOf("null"),
        )) {
            val bad = notFound(locator(adequate(), unverified(box, "\u662f", *second.toTypedArray())).locate("WLAN \u90a3\u4e00\u884c", null))
            assertEquals("$second", "unverified_grounding", bad.reason)
            assertTrue(bad.message, "phone_describe" in bad.message)
        }
        val noSeen = notFound(locator(adequate(), unverified("""{"bbox_2d":[0,100,1000,161]}""", "\u662f", box, "\u662f")).locate("WLAN \u90a3\u4e00\u884c", null))
        assertEquals("unverified_grounding", noSeen.reason)
    }

    @Test fun unusableTreeLetsAnUnbackedVisionBoxThroughMarkedUnverified() = runTest {
        // \u6811\u91cc\u4ec0\u4e48\u90fd\u6ca1\u6709(App \u81ea\u5df1\u753b\u754c\u9762):\u6ca1\u4e1c\u897f\u53ef\u5bf9\u7167,\u4e00\u6b21\u6846\u52a0\u4e00\u6b21\u590d\u770b\u5c31\u4ea4\u51fa\u53bb,\u6807\u660e\u6ca1\u4f50\u8bc1
        val m = unverified("""{"bbox_2d":[0,880,1000,940],"seen":"\u8f93\u5165\u6846"}""", "\u662f")
        val r = found(locator(LocScreen(), m).locate("\u5e95\u90e8\u7684\u8f93\u5165\u6846", null))
        assertTrue(r.unverified)
        assertEquals(2, m.requests.size)
        assertTrue(r.note!!, "no_effect" in r.note!!)
        // \u590d\u770b\u4e0d\u786e\u8ba4\u7684\u7167\u65e7\u4e0d\u4ea4
        assertEquals("not_confirmed", notFound(locator(LocScreen(), unverified("""{"bbox_2d":[0,880,1000,940]}""", "\u5426", """{"bbox_2d":[0,880,1000,940]}""", "\u5426")).locate("\u8f93\u5165\u6846", null)).reason)
    }

    @Test fun partialTreeNeedsBackingOnlyWhenTheTargetIsInIt() = runTest {
        // \u63a7\u4ef6\u5927\u591a\u6ca1\u540d\u5b57:\u7f3a\u4e86\u4e00\u5757
        val blank = (1..4).map { UiElement("@b$it", "button", "", 0, 0, listOf(0, 500 + it * 80, 200, 560 + it * 80), null, true, false, false) }
        val partial = blank + uiEl("@e9", "\u53d1\u9001\u6d88\u606f", listOf(800, 900, 999, 960))
        val box = """{"bbox_2d":[0,100,1000,161],"seen":"\u53d1\u9001"}"""
        // \u8981\u627e\u7684\u5b57\u5728\u6811\u91cc(\u53ea\u662f\u6846\u6ca1\u843d\u5728\u5b83\u4e0a\u9762):\u7167\u65e7\u8981\u518d\u770b\u4e00\u6b21
        assertEquals("unverified_grounding", notFound(locator(LocScreen(partial), unverified(box, "\u662f", "null")).locate("\u53d1\u9001\u6309\u94ae", "\u53d1\u9001")).reason)
        // \u8981\u627e\u7684\u4e0d\u5728\u6811\u91cc:\u6ca1\u4e1c\u897f\u53ef\u5bf9\u7167
        val r = found(locator(LocScreen(partial), unverified("""{"bbox_2d":[0,100,1000,161],"seen":"\u8868\u60c5"}""", "\u662f")).locate("\u8868\u60c5\u6309\u94ae", "\u8868\u60c5"))
        assertTrue(r.unverified)
    }

    @Test fun unverifiedVisionBoxBackedByTreeLabel() = runTest {
        // \u6846\u4e2d\u5fc3\u90a3\u4e2a\u5143\u7d20\u7684\u540d\u5b57\u5c31\u662f\u8981\u627e\u7684\u5b57:\u4e00\u6b21\u590d\u770b\u5c31\u591f(\u63a7\u4ef6\u6811\u91cc\u6709\u4e24\u4e2a\u540c\u540d,\u4e0d\u8d70\u7cbe\u786e\u5339\u914d)
        val dup = uiEl("@e2", "WLAN", listOf(0, 600, 999, 660))
        val m = unverified("""{"bbox_2d":[0,100,1000,161],"seen":"WLAN"}""", "\u662f")
        val r = found(locator(LocScreen(listOf(wlan, dup)), m).locate("WLAN", "WLAN"))
        assertEquals("vision", r.source); assertEquals(2, m.requests.size)
        // \u63a7\u4ef6\u6811\u7cbe\u786e\u5339\u914d\u7167\u65e7\u4e0d\u95ee\u770b\u56fe\u6a21\u578b
        val tree = unverified()
        assertEquals("elements", found(locator(LocScreen(listOf(wlan)), tree).locate("WLAN", "WLAN")).source)
        assertEquals(0, tree.requests.size)
    }
}
