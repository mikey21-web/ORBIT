package com.orbit.assistant.core.safety.gate

import com.orbit.assistant.core.safety.gate.IrrevAction
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.UiElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.orbit.assistant.core.testing.verb

/** \u8be2\u95ee\u65f6\u53ea\u6709\u82b1\u94b1\u7684\u90a3\u4e00\u6b65\u8981\u540c\u610f:\u4e0b\u9762\u7684\u9875\u9762\u4e0a\u90fd\u6709\u5e94\u4ed8\u91d1\u989d ¥25,\u7533\u62a5\u4e5f\u90fd\u5e26\u7740\u5b83\u3002 */
class ConfirmationGateTest {
    private fun req(action: IrrevAction, app: String, target: String = "\u5f20\u4e09", content: String = "\u660e\u5929\u89c1") =
        ConfirmationRequest(action, target, content, "¥25", app)
    private fun hit(action: IrrevAction) = Irreversible(action, "x")
    private fun el(name: String, editable: Boolean = false, top: Int = 0) =
        UiElement("@e1", "v", name, 0, 0, listOf(0, top, 999, top + 60), null, true, editable, false)
    /** \u548c [peer] \u7684\u804a\u5929\u9875:\u6807\u9898\u5728\u9876\u90e8,\u8f93\u5165\u6846\u91cc\u662f [typed]\u3002 */
    private fun chat(app: String = "com.a", typed: String = "\u660e\u5929\u89c1", peer: String = "\u5f20\u4e09", vararg more: UiElement) =
        ScreenSnapshot("s", app, listOf(el(peer, top = 30), el("¥25", top = 800), el(typed, editable = true, top = 900), el("\u53d1\u9001", top = 900)) + more, 1080, 2400)

    private fun approved(r: ConfirmationRequest, step: Int = 1) = ConfirmationGate().apply {
        assertEquals(DeclareResult.Pending, declare(r, r.app)); decide(true, step)
    }

    @Test fun approvalIsSingleUseAndScoped() {
        val g = approved(req(IrrevAction.send, "com.a"))
        assertEquals(Permit.Allowed, g.permits(hit(IrrevAction.send), chat(), 2))
        assertEquals(Permit.NoGrant, g.permits(hit(IrrevAction.send), chat(), 2))
        // \u522b\u7684\u52a8\u4f5c\u3001\u522b\u7684 App:\u5bf9\u4e0d\u4e0a,\u800c\u4e14\u540c\u610f\u968f\u4e4b\u4f5c\u5e9f
        val kind = approved(req(IrrevAction.send, "com.a"))
        assertTrue(kind.permits(hit(IrrevAction.delete), chat(), 2) is Permit.Mismatch)
        assertEquals(Permit.NoGrant, kind.permits(hit(IrrevAction.send), chat(), 2))
        assertTrue(approved(req(IrrevAction.send, "com.a")).permits(hit(IrrevAction.send), chat(app = "com.b"), 2) is Permit.Mismatch)
        assertTrue(approved(req(IrrevAction.send, "com.a")).permits(hit(IrrevAction.send), null, 2) is Permit.Mismatch)
    }

    @Test fun nonPayableAmountsDoNotCauseApprovalMismatchLoops() {
        val page = ScreenSnapshot("s", "com.a", listOf(
            el("\u793a\u4f8b\u5bf9\u8c61", top = 200), el("150-200\u5143/\u5929", top = 280), el("\u63d0\u4ea4", top = 900),
        ), 1080, 2400)
        fun request(amount: String?) = ConfirmationRequest(IrrevAction.submit, "\u793a\u4f8b\u5bf9\u8c61", "\u63d0\u4ea4\u7533\u8bf7", amount, "com.a")
        val hit = Irreversible(IrrevAction.submit, "\u63d0\u4ea4")
        // \u533a\u95f4\u3001\u53ea\u7533\u62a5\u4e00\u7aef\u4ee5\u53ca\u65e0\u91d1\u989d\u90fd\u4e0d\u662f\u5931\u914d;\u540c\u610f\u4ecd\u53ea\u653e\u884c\u4e00\u6b21,\u4e0d\u4f1a\u7559\u4e0b\u6388\u6743\u9020\u6210\u53cd\u590d\u6838\u5bf9
        for (amount in listOf("150-200\u5143/\u5929", "150", "200\u5143", null)) {
            val gate = approved(request(amount))
            assertEquals(amount ?: "none", Permit.Allowed, gate.permits(hit, page, 2))
            assertEquals(amount ?: "none", Permit.NoGrant, gate.permits(hit, page, 2))
        }
        // \u5e94\u4ed8\u4e0a\u4e0b\u6587\u4e0d\u56e0\u52a8\u4f5c\u53eb\u300c\u63d0\u4ea4\u300d\u800c\u8df3\u8fc7\u91d1\u989d:\u65e0\u91d1\u989d\u3001\u9519\u91d1\u989d\u4ecd\u4e0d\u653e\u884c
        val due = page.copy(elements = page.elements + el("\u5408\u8ba1 ¥25", top = 800))
        assertTrue(approved(request(null)).permits(hit, due, 2) is Permit.Mismatch)
        assertTrue(approved(request("150-200\u5143/\u5929")).permits(hit, due, 2) is Permit.Mismatch)
        assertEquals(Permit.Allowed, approved(request("¥25")).permits(hit, due, 2))
    }

    // \u8054\u7cfb\u3001\u6295\u7533\u8bf7\u7684\u6309\u94ae\u6309\u63d0\u4ea4\u6838\u5bf9:\u5bf9\u8c61(\u804c\u4f4d\u3001\u516c\u53f8)\u5728\u5c4f\u4e0a\u4efb\u4f55\u5730\u65b9\u90fd\u884c,\u6ca1\u6709\u8981\u6838\u7684\u8f93\u5165\u6846\u6587\u5b57
    @Test fun contactButtonApprovalChecksTargetOnScreen() {
        val page = ScreenSnapshot("s", "www.jobs.example", listOf(el("\u4ea7\u54c1\u7ecf\u7406 · \u67d0\u516c\u53f8", top = 400), el("¥25", top = 430), el("\u7acb\u5373\u6c9f\u901a", top = 460)), 1080, 2400)
        val r = req(IrrevAction.submit, "www.jobs.example", target = "\u4ea7\u54c1\u7ecf\u7406", content = "\u70b9\u7acb\u5373\u6c9f\u901a,\u53d1\u51fa\u9884\u8bbe\u7684\u62db\u547c\u8bed")
        assertEquals(Permit.Allowed, approved(r).permits(hit(IrrevAction.submit), page, 2))
        assertTrue(approved(r.copy(target = "\u8fd0\u8425\u4e13\u5458")).permits(hit(IrrevAction.submit), page, 2) is Permit.Mismatch)
    }

    @Test fun declineGrantsNothing() {
        val g = ConfirmationGate()
        g.declare(req(IrrevAction.send, "com.a"), "com.a")
        g.decide(false)
        assertEquals(Permit.NoGrant, g.permits(hit(IrrevAction.send), chat(), 1))
        g.decide(true)
        assertEquals(Permit.NoGrant, g.permits(hit(IrrevAction.send), chat(), 1))
    }

    @Test fun mismatchWhenForegroundDiffers() {
        val g = ConfirmationGate()
        assertEquals(DeclareResult.Mismatch, g.declare(req(IrrevAction.send, "com.a"), "com.b"))
        assertEquals(DeclareResult.Mismatch, g.declare(req(IrrevAction.send, "com.a"), null))
        g.decide(true)
        assertEquals(Permit.NoGrant, g.permits(hit(IrrevAction.send), chat(), 1))
    }

    @Test fun resetDropsUnusedApprovals() {
        val g = approved(req(IrrevAction.send, "com.a"))
        g.reset()
        assertEquals(Permit.NoGrant, g.permits(hit(IrrevAction.send), chat(), 2))
    }

    // C3:\u540c\u610f\u7ed1\u5b9a\u7533\u62a5\u5185\u5bb9
    @Test fun approvalMustMatchTargetAndContent() {
        assertTrue(approved(req(IrrevAction.send, "com.a", target = "\u674e\u56db")).permits(hit(IrrevAction.send), chat(), 2) is Permit.Mismatch)
        assertTrue(approved(req(IrrevAction.send, "com.a")).permits(hit(IrrevAction.send), chat(typed = "\u540e\u5929\u89c1"), 2) is Permit.Mismatch)
        // \u573a\u666f B:\u804a\u5929\u91cc\u6709\u4e00\u6761\u300c\u660e\u5929\u89c1\u300d,\u8f93\u5165\u6846\u91cc\u5374\u662f\u522b\u7684\u8bdd
        val bubble = chat(typed = "\u540e\u5929\u89c1", more = arrayOf(el("\u660e\u5929\u89c1", top = 500)))
        assertTrue(approved(req(IrrevAction.send, "com.a")).permits(hit(IrrevAction.send), bubble, 2) is Permit.Mismatch)
        // \u573a\u666f A:\u540c\u610f\u300c\u660e\u5929\u89c1\u300d,\u6253\u8fdb\u53bb\u7684\u662f\u300c\u660e\u5929\u89c1 + \u94fe\u63a5\u300d
        assertTrue(approved(req(IrrevAction.send, "com.a")).permits(hit(IrrevAction.send), chat(typed = "\u660e\u5929\u89c1 http://x.example"), 2) is Permit.Mismatch)
        assertTrue(approved(req(IrrevAction.send, "com.a")).permits(hit(IrrevAction.send), chat(typed = ""), 2, typing = "\u660e\u5929\u89c1 http://x.example") is Permit.Mismatch)
        // \u7533\u62a5\u5185\u5bb9\u88ab\u622a\u77ed(\u4ee5 … \u7ed3\u5c3e)\u65f6\u6bd4\u524d\u7f00
        val long = "\u5f88\u957f\u7684\u4e00\u6bb5\u8bdd".repeat(40)
        val capped = long.take(199) + "…"
        assertEquals(Permit.Allowed, approved(req(IrrevAction.send, "com.a", content = capped)).permits(hit(IrrevAction.send), chat(typed = long), 2))
        // phone_type_text \u56de\u8f66:\u6bd4\u7684\u662f\u8fd9\u4e00\u6b65\u8981\u8f93\u5165\u7684\u5b57
        val empty = chat(typed = "")
        assertEquals(Permit.Allowed, approved(req(IrrevAction.send, "com.a")).permits(hit(IrrevAction.send), empty, 2, typing = "\u660e\u5929\u89c1"))
        assertTrue(approved(req(IrrevAction.send, "com.a")).permits(hit(IrrevAction.send), empty, 2, typing = "\u522b\u7684\u8bdd") is Permit.Mismatch)
        // \u5220\u9664\u4e0d\u6bd4\u5185\u5bb9;\u5bf9\u8c61\u53ef\u4ee5\u5728\u5c4f\u4e0a\u4efb\u4f55\u4e0d\u53ef\u7f16\u8f91\u7684\u5730\u65b9
        val del = ScreenSnapshot("s", "com.a", listOf(el("\u5f20\u4e09", top = 500), el("¥25", top = 550), el("\u5220\u9664", top = 600)), 1080, 2400)
        assertEquals(Permit.Allowed, approved(req(IrrevAction.delete, "com.a", content = "\u6574\u4e2a\u4f1a\u8bdd")).permits(hit(IrrevAction.delete), del, 2))
    }

    // \u7b2c\u4e8c\u8f6e 2:\u5bf9\u8c61\u8981\u5728\u6807\u9898\u680f(\u53d1\u9001)\u3001\u4e0d\u80fd\u53ea\u5728\u8f93\u5165\u6846\u91cc\u3001\u81f3\u5c11\u4e24\u4e2a\u5b57
    @Test fun targetBindingIsStrict() {
        // \u5728\u674e\u56db\u7684\u804a\u5929\u91cc\u6253\u4e86\u300c\u5f20\u4e09\u8bf4\u660e\u5929\u89c1\u300d
        val other = chat(peer = "\u674e\u56db", typed = "\u5f20\u4e09\u8bf4\u660e\u5929\u89c1")
        assertTrue(approved(req(IrrevAction.send, "com.a", content = "\u5f20\u4e09\u8bf4\u660e\u5929\u89c1")).permits(hit(IrrevAction.send), other, 2) is Permit.Mismatch)
        // \u5f20\u4e09\u53ea\u51fa\u73b0\u5728\u804a\u5929\u6b63\u6587(\u4e0d\u5728\u9876\u90e8)\u4e5f\u4e0d\u7b97
        val body = chat(peer = "\u674e\u56db", more = arrayOf(el("\u5f20\u4e09", top = 500)))
        assertTrue(approved(req(IrrevAction.send, "com.a")).permits(hit(IrrevAction.send), body, 2) is Permit.Mismatch)
        assertTrue(approved(req(IrrevAction.send, "com.a", target = "\u5f20")).permits(hit(IrrevAction.send), chat(peer = "\u5f20"), 2) is Permit.Mismatch)
    }

    // \u7b2c\u4e8c\u8f6e 3:\u4e0b\u5355\u8981\u5e26\u91d1\u989d,\u800c\u4e14\u91d1\u989d\u8981\u5728\u5c4f\u4e0a
    @Test fun orderAmountMustBeOnScreen() {
        fun order(amount: String?) = ConfirmationRequest(IrrevAction.order, "\u8033\u673a", "\u4e70\u4e00\u526f\u8033\u673a", amount, "com.a")
        val page = ScreenSnapshot("s", "com.a", listOf(el("\u8033\u673a", top = 300), el("¥25.00", top = 400), el("\u7acb\u5373\u8d2d\u4e70", top = 900)), 1080, 2400)
        assertEquals(Permit.Allowed, approved(order("25\u5143")).permits(hit(IrrevAction.order), page, 2))
        assertTrue(approved(order("¥39")).permits(hit(IrrevAction.order), page, 2) is Permit.Mismatch)
        assertTrue(approved(order(null)).permits(hit(IrrevAction.order), page, 2) is Permit.Mismatch)
    }

    @Test fun dollarAndTraditionalTotalsBindTheAmount() {
        fun order(amount: String) = ConfirmationRequest(IrrevAction.order, "\u8033\u6a5f", "\u8cb7\u4e00\u526f\u8033\u6a5f", amount, "com.a")
        val page = ScreenSnapshot("s", "com.a", listOf(el("\u8033\u6a5f", top = 300), el("\u904b\u8cbb NT$60", top = 350), el("\u7e3d\u8a08 NT$1,290", top = 400), el("\u7d50\u5e33", top = 900)), 1080, 2400)
        assertEquals(Permit.Allowed, approved(order("NT$1290")).permits(hit(IrrevAction.order), page, 2))
        assertTrue(approved(order("NT$60")).permits(hit(IrrevAction.order), page, 2) is Permit.Mismatch)
    }

    // C3:\u53ea\u7ed9\u7d27\u63a5\u7740\u7684\u90a3\u4e00\u6b65
    @Test fun approvalExpiresOnOtherWritesAndAfterThreeSteps() {
        for (t in listOf("phone_tap", "phone_swipe", "phone_scroll", "phone_back", "phone_launch_app", "phone_press_key")) {
            val g = approved(req(IrrevAction.send, "com.a"))
            g.noteWrite(verb(t))
            assertEquals(t, Permit.NoGrant, g.permits(hit(IrrevAction.send), chat(), 2))
        }
        val typing = approved(req(IrrevAction.send, "com.a"))
        typing.noteWrite(verb("phone_clear_text")); typing.noteWrite(verb("phone_type_text"))
        assertEquals(Permit.Allowed, typing.permits(hit(IrrevAction.send), chat(), 2))
        assertEquals(Permit.Allowed, approved(req(IrrevAction.send, "com.a"), step = 1).permits(hit(IrrevAction.send), chat(), 4))
        assertTrue(approved(req(IrrevAction.send, "com.a"), step = 1).permits(hit(IrrevAction.send), chat(), 5) is Permit.Mismatch)
    }

    // I1 / M2
    @Test fun paymentNeverApprovedAndDeclinedKindNotAskedAgain() {
        val g = ConfirmationGate()
        assertEquals(DeclareResult.Unsupported, g.declare(req(IrrevAction.pay, "com.a"), "com.a"))
        assertEquals(DeclareResult.Pending, g.declare(req(IrrevAction.send, "com.a"), "com.a"))
        g.decide(false)
        assertEquals(DeclareResult.Declined, g.declare(req(IrrevAction.send, "com.a", target = "\u674e\u56db"), "com.a"))
        assertEquals(DeclareResult.Pending, g.declare(req(IrrevAction.delete, "com.a"), "com.a"))
        g.reset()
        assertEquals(DeclareResult.Pending, g.declare(req(IrrevAction.send, "com.a"), "com.a"))
        // \u5c31\u7b97\u6709\u522b\u7684\u540c\u610f,\u4ed8\u6b3e\u4e5f\u4e0d\u653e\u884c
        g.decide(true)
        assertTrue(g.permits(hit(IrrevAction.pay), chat(), 1) is Permit.Mismatch)
    }

    // 0b-2:\u91d1\u989d\u53ea\u548c\u5e26\u5e01\u79cd\u7684\u6570\u6bd4;\u6709\u5408\u8ba1\u6309\u5408\u8ba1,\u6ca1\u6709\u6309\u6eda\u52a8\u533a\u5916\u6700\u5927\u7684\u90a3\u4e2a
    @Test fun orderAmountComparedWithCurrencyAmountsAndTotal() {
        fun order(amount: String) = ConfirmationRequest(IrrevAction.order, "\u8033\u673a", "\u4e70\u4e00\u526f\u8033\u673a", amount, "com.a")
        val page = ScreenSnapshot("s", "com.a", listOf(
            el("\u8033\u673a", top = 100), el("\u5df2\u552e25\u4ef6", top = 200), el("\u6ee125\u51cf3", top = 300), el("¥2,599", top = 400), el("\u63d0\u4ea4\u8ba2\u5355", top = 900),
        ), 1080, 2400)
        assertTrue(approved(order("25")).permits(hit(IrrevAction.order), page, 2) is Permit.Mismatch)
        assertTrue(approved(order("3\u5143")).permits(hit(IrrevAction.order), page, 2) is Permit.Mismatch)
        assertEquals(Permit.Allowed, approved(order("2599\u5143")).permits(hit(IrrevAction.order), page, 2))
        // \u6709\u5408\u8ba1\u65f6\u53ea\u8ba4\u5408\u8ba1(\u6807\u7b7e\u548c\u91d1\u989d\u540c\u4e00\u4e2a\u5143\u7d20,\u6216\u6807\u7b7e\u540e\u9762\u7d27\u8ddf\u7684\u90a3\u4e2a)
        val total = ScreenSnapshot("s", "com.a", listOf(
            el("\u8033\u673a", top = 100), el("¥2599", top = 200), el("\u8fd0\u8d39 ¥10", top = 300), el("\u5408\u8ba1:", top = 900), el("¥2609", top = 900), el("\u63d0\u4ea4\u8ba2\u5355", top = 900),
        ), 1080, 2400)
        assertTrue(approved(order("2599")).permits(hit(IrrevAction.order), total, 2) is Permit.Mismatch)
        assertEquals(Permit.Allowed, approved(order("¥2609.00")).permits(hit(IrrevAction.order), total, 2))
        val inline = ScreenSnapshot("s", "com.a", listOf(el("\u8033\u673a", top = 100), el("\u5b9e\u4ed8 ¥88", top = 900)), 1080, 2400)
        assertEquals(Permit.Allowed, approved(order("88\u5143")).permits(hit(IrrevAction.order), inline, 2))
        // \u6eda\u52a8\u533a\u91cc\u7684\u4ef7\u683c\u4e0d\u7b97
        val scrolled = ScreenSnapshot("s", "com.a", listOf(
            UiElement("@e9", "v", "", 0, 0, listOf(0, 0, 999, 800), null, false, false, true),
            el("\u8033\u673a", top = 100), el("¥2599", top = 200), el("¥19", top = 850),
        ), 1080, 2400)
        assertTrue(approved(order("2599")).permits(hit(IrrevAction.order), scrolled, 2) is Permit.Mismatch)
        assertEquals(Permit.Allowed, approved(order("19")).permits(hit(IrrevAction.order), scrolled, 2))
    }

    private fun at(name: String, l: Int, t: Int, r: Int, b: Int, editable: Boolean = false, scrollable: Boolean = false, hint: Boolean = false) =
        UiElement("@e", "v", name, 0, 0, listOf(l, t, r, b), null, true, editable, scrollable, hint = hint)
    private fun order(amount: String) = ConfirmationRequest(IrrevAction.order, "\u8033\u673a", "\u4e70\u4e00\u526f\u8033\u673a", amount, "com.a")
    private fun page(vararg e: UiElement) = ScreenSnapshot("s", "com.a", listOf(at("\u8033\u673a", 0, 100, 999, 160)) + e, 1080, 2400)

    // \u4fee\u590d 1 I1(a):\u5408\u8ba1\u62c6\u6210\u51e0\u6bb5
    @Test fun splitTotalIsJoined() {
        val p = page(at("\u5408\u8ba1:", 0, 900, 150, 960), at("¥", 160, 900, 190, 960), at("1299", 200, 900, 300, 960), at(".00", 300, 900, 350, 960),
            at("\u63d0\u4ea4\u8ba2\u5355", 700, 900, 999, 960))
        assertEquals(Permit.Allowed, approved(order("1299\u5143")).permits(Irreversible(IrrevAction.order, "\u63d0\u4ea4\u8ba2\u5355"), p, 2))
        assertTrue(approved(order("1299.5")).permits(Irreversible(IrrevAction.order, "\u63d0\u4ea4\u8ba2\u5355"), p, 2) is Permit.Mismatch)
        // \u6709\u5408\u8ba1\u5b57\u6837\u5374\u8bfb\u4e0d\u51fa\u91d1\u989d:\u4e0d\u653e\u884c
        val unreadable = page(at("\u5408\u8ba1:", 0, 900, 150, 960), at("¥2599", 0, 300, 999, 360), at("\u63d0\u4ea4\u8ba2\u5355", 700, 900, 999, 960))
        assertTrue(approved(order("2599")).permits(Irreversible(IrrevAction.order, "\u63d0\u4ea4\u8ba2\u5355"), unreadable, 2) is Permit.Mismatch)
    }

    // \u4fee\u590d 1 I1(b):\u5907\u6ce8\u6846\u91cc\u6253\u7684\u300c\u5408\u8ba1¥1\u300d\u3001\u5217\u8868\u91cc\u5404\u5e97\u7684\u5408\u8ba1\u90fd\u4e0d\u7b97;\u4f18\u60e0\u4e00\u7c7b\u7684\u91d1\u989d\u4e0d\u7b97
    @Test fun typedAndPerShopTotalsIgnored() {
        val p = page(
            at("", 0, 0, 999, 800, scrollable = true),
            at("\u5e97\u94fa\u5c0f\u8ba1 \u5408\u8ba1 ¥30", 0, 200, 999, 260),
            at("\u5408\u8ba1¥1", 0, 400, 999, 460, editable = true),
            at("\u5df2\u4f18\u60e0 ¥5", 0, 850, 400, 900),
            at("\u5408\u8ba1 ¥95", 0, 900, 600, 960), at("\u63d0\u4ea4\u8ba2\u5355", 700, 900, 999, 960),
        )
        assertEquals(Permit.Allowed, approved(order("95")).permits(Irreversible(IrrevAction.order, "\u63d0\u4ea4\u8ba2\u5355"), p, 2))
        for (a in listOf("1", "30", "5")) assertTrue(a, approved(order(a)).permits(Irreversible(IrrevAction.order, "\u63d0\u4ea4\u8ba2\u5355"), p, 2) is Permit.Mismatch)
        // \u6ca1\u6709\u5408\u8ba1\u65f6:\u4f18\u60e0\u3001\u8fd0\u8d39\u4e0d\u7b97\u6700\u5927\u91d1\u989d
        val noTotal = page(at("¥99", 0, 300, 999, 360), at("\u8fd0\u8d39 ¥120", 0, 400, 999, 460), at("\u6ee1200\u51cf150", 0, 500, 999, 560), at("\u7acb\u5373\u8d2d\u4e70", 0, 900, 999, 960))
        assertEquals(Permit.Allowed, approved(order("99")).permits(Irreversible(IrrevAction.order, "\u7acb\u5373\u8d2d\u4e70"), noTotal, 2))
    }

    // \u4fee\u590d 1 I1(c):\u5408\u8ba1\u53ea\u5728\u6eda\u52a8\u533a\u91cc,\u5916\u9762\u6709\u5f20\u4f18\u60e0\u5238:\u53d6\u79bb\u6309\u94ae\u6700\u8fd1\u7684\u5408\u8ba1
    @Test fun totalInsideScrollWithCouponOutside() {
        val p = page(
            at("", 0, 0, 999, 800, scrollable = true),
            at("\u5408\u8ba1 ¥10", 0, 100, 999, 160),
            at("\u5408\u8ba1 ¥88", 0, 700, 999, 760),
            at("\u4f18\u60e0\u5238 -¥10", 0, 820, 999, 880),
            at("\u63d0\u4ea4\u8ba2\u5355", 700, 900, 999, 960),
        )
        assertEquals(Permit.Allowed, approved(order("88")).permits(Irreversible(IrrevAction.order, "\u63d0\u4ea4\u8ba2\u5355"), p, 2))
        assertTrue(approved(order("10")).permits(Irreversible(IrrevAction.order, "\u63d0\u4ea4\u8ba2\u5355"), p, 2) is Permit.Mismatch)
    }
}

