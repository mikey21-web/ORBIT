package com.orbit.assistant.capsule

import com.orbit.assistant.cap.phone.a11y.OverlayArea
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CapsuleDockTest {
    // 1000×2000 \u7684\u5c4f\u5e55,\u72b6\u6001\u680f 80,\u5e95\u90e8\u624b\u52bf\u6761 40;\u770b\u5f97\u89c1\u7684\u80f6\u56ca\u79bb\u8fb9 30,\u79bb\u4e0a\u4e0b 20,\u9634\u5f71\u8fb9 10
    private val area = DockArea.of(OverlayArea(1000, 2000, insetTop = 80, insetBottom = 40), margin = 30, gap = 20, room = 10)

    @Test fun areaAvoidsBarsAndKeepsMargins() {
        assertEquals(DockArea(1000, left = 20, top = 90, right = 980, bottom = 1950, edgeLeft = -10, edgeRight = 1010), area)
    }

    @Test fun fractionAndYRoundTrip() {
        assertEquals(90, CapsuleDocking.y(0f, area, 100))
        assertEquals(1850, CapsuleDocking.y(1f, area, 100))
        assertEquals(970, CapsuleDocking.y(0.5f, area, 100))
        assertEquals(0.5f, CapsuleDocking.fraction(970, area, 100), 0.001f)
        // \u8d85\u51fa\u8303\u56f4\u7684\u5939\u4f4f
        assertEquals(0f, CapsuleDocking.fraction(-500, area, 100))
        assertEquals(1f, CapsuleDocking.fraction(5000, area, 100))
        assertEquals(90, CapsuleDocking.y(-3f, area, 100))
    }

    @Test fun sameFractionAfterRotation() {
        val landscape = DockArea.of(OverlayArea(2000, 1000, insetLeft = 80, insetTop = 40), margin = 30, gap = 20, room = 10)
        val f = CapsuleDocking.fraction(CapsuleDocking.y(0.25f, area, 100), area, 100)
        val y = CapsuleDocking.y(f, landscape, 100)
        // \u6a2a\u5c4f:\u4e0a 50\u3001\u4e0b 990,\u8303\u56f4 840 \u7684\u56db\u5206\u4e4b\u4e00
        assertEquals(50 + 210, y)
        // \u5218\u6d77\u5728\u5de6\u8fb9:\u5de6\u8fb9\u505c\u9760\u65f6\u8ba9\u5f00\u5b83
        assertEquals(100, CapsuleDocking.dockedX(DockSide.Left, landscape, 200))
        assertEquals(1780, CapsuleDocking.dockedX(DockSide.Right, landscape, 200))
    }

    @Test fun tallerWindowMovesUpToFit() {
        // \u5361\u7247 600 \u9ad8,\u4ece\u80f6\u56ca\u7684\u9ad8\u5ea6\u5f80\u4e0b\u653e\u4e0d\u4e0b
        assertEquals(1950 - 600, CapsuleDocking.fitY(CapsuleDocking.y(1f, area, 100), area, 600))
        assertEquals(500, CapsuleDocking.fitY(500, area, 600))
        // \u6bd4\u6574\u4e2a\u8303\u56f4\u8fd8\u9ad8:\u8d34\u7740\u9876
        assertEquals(90, CapsuleDocking.fitY(500, area, 5000))
    }

    @Test fun dragStopsAtTheScreenEdge() {
        assertEquals(-10, CapsuleDocking.dragX(-300, area, 200))
        assertEquals(1010 - 200, CapsuleDocking.dragX(5000, area, 200))
        assertEquals(400, CapsuleDocking.dragX(400, area, 200))
    }

    @Test fun releaseSnapsToTheNearestSide() {
        assertEquals(CapsuleDock(DockSide.Left, 0f), CapsuleDocking.release(250, 90, 200, 100, area))
        assertEquals(DockSide.Right, CapsuleDocking.release(450, 500, 200, 100, area).side)
        assertEquals(DockSide.Left, CapsuleDocking.release(380, 500, 200, 100, area).side)
        assertEquals(20, CapsuleDocking.dockedX(DockSide.Left, area, 200))
        assertEquals(780, CapsuleDocking.dockedX(DockSide.Right, area, 200))
        // \u5218\u6d77\u5728\u5de6\u8fb9\u65f6\u4e24\u4fa7\u8ba9\u5f00\u7684\u5bbd\u5ea6\u4e0d\u540c:\u5de6\u8fb9 100,\u53f3\u8fb9 20
        val lopsided = DockArea.of(OverlayArea(2000, 1000, insetLeft = 80, insetTop = 40), margin = 30, gap = 20, room = 10)
        assertEquals(100, CapsuleDocking.edgeOffset(DockSide.Left, lopsided))
        assertEquals(20, CapsuleDocking.edgeOffset(DockSide.Right, lopsided))
    }

    @Test fun keyboardPushesTheRangeUp() {
        // \u8f93\u5165\u6cd5\u4e0a\u8fb9\u5728 1200:\u770b\u5f97\u89c1\u7684\u90e8\u5206\u79bb\u5b83 20
        val up = area.above(1200, gap = 20, room = 10)
        assertEquals(1190, up.bottom)
        assertEquals(1190 - 600, CapsuleDocking.fitY(CapsuleDocking.y(1f, area, 100), up, 600))
        assertEquals(area, area.above(null, 20, 10))
        // \u8f93\u5165\u6cd5\u6bd4\u53ef\u6446\u8303\u56f4\u8fd8\u9ad8:\u4e0d\u8d8a\u8fc7\u9876
        assertEquals(area.top, area.above(10, 20, 10).bottom)
    }

    @Test fun keyboardDragSavesTheReleaseHeightInTheFullArea() {
        val up = area.above(1200, gap = 20, room = 10)
        val releaseY = 900
        val dock = CapsuleDocking.release(450, releaseY, 200, 100, up, fractionArea = area)

        // \u677e\u624b\u6bd4\u4f8b\u6309\u5b8c\u6574\u533a\u57df\u8bb0;\u8d34\u8fb9\u52a8\u753b\u7ed3\u675f\u540e\u7684 place \u4ecd\u8fd8\u539f\u5230\u677e\u624b\u9ad8\u5ea6,\u65e0\u52a8\u753b\u76f4\u63a5 place \u4e5f\u4e00\u6837
        assertEquals((releaseY - area.top) / (area.bottom - area.top - 100).toFloat(), dock.fraction, 0.0001f)
        assertEquals(releaseY, CapsuleDocking.y(dock.fraction, area, 100))
        assertEquals(releaseY, CapsuleDocking.fitY(CapsuleDocking.y(dock.fraction, area, 100), up, 100))
        // \u8f93\u5165\u6cd5\u6536\u8d77\u540e\u4ecd\u56de\u8fd9\u4e2a\u9ad8\u5ea6
        assertEquals(releaseY, CapsuleDocking.fitY(CapsuleDocking.y(dock.fraction, area, 100), area, 100))

        // \u8f6c\u5c4f\u4ecd\u4f7f\u7528\u540c\u4e00\u4e2a\u5b8c\u6574\u533a\u57df\u6bd4\u4f8b,\u518d\u6309\u65b0\u65b9\u5411\u7684\u8f93\u5165\u6cd5\u8303\u56f4\u5939\u4f4f
        val landscape = DockArea.of(OverlayArea(2000, 1000, insetLeft = 80, insetTop = 40), margin = 30, gap = 20, room = 10)
        val landscapeUp = landscape.above(600, gap = 20, room = 10)
        val rotatedY = CapsuleDocking.y(dock.fraction, landscape, 100)
        assertEquals(rotatedY, CapsuleDocking.fitY(rotatedY, landscapeUp, 100))
    }

    @Test fun cardKeepsTheTallestImeOfThisRound() {
        val jump = 300
        // \u8f93\u5165\u6cd5\u5f39\u51fa:\u4e0a\u8fb9 1200,\u8bb0\u4e0b\u6765
        assertEquals(1200, CapsuleDocking.tallestImeTop(null, 1200, jump))
        // \u6253\u62fc\u97f3\u591a\u51fa\u4e00\u884c\u5019\u9009(\u952e\u76d8\u53d8\u9ad8,\u4e0a\u8fb9\u5230\u4e86 1120):\u9a6c\u4e0a\u8ddf,\u5361\u7247\u4e0d\u7559\u5728\u8f93\u5165\u6cd5\u540e\u9762
        assertEquals(1120, CapsuleDocking.tallestImeTop(1200, 1120, jump))
        // \u5019\u9009\u884c\u6536\u56de\u53bb(\u4e0a\u8fb9\u56de\u5230 1200):\u53ea\u77ee\u4e86\u4e00\u884c,\u4e0d\u8ddf
        assertEquals(1120, CapsuleDocking.tallestImeTop(1120, 1200, jump))
        // \u6362\u6210\u65c1\u8fb9\u9ad8\u4e00\u70b9\u7684\u8f93\u5165\u6cd5(\u77ee\u4e0d\u5230\u4e00\u4e2a\u95e8\u69db):\u4e5f\u4e0d\u8ddf
        assertEquals(1120, CapsuleDocking.tallestImeTop(1120, 1400, jump))
        // \u6362\u6210\u8868\u60c5\u9762\u677f\u518d\u6362\u56de\u6765\u8fd9\u79cd\u4e00\u4e0b\u77ee\u5f88\u591a:\u8ddf,\u5361\u7247\u8fd8\u539f
        assertEquals(1500, CapsuleDocking.tallestImeTop(1120, 1500, jump))
        // \u6536\u8d77:\u6e05\u6389,\u4e0b\u6b21\u5f39\u51fa\u91cd\u65b0\u8bb0
        assertNull(CapsuleDocking.tallestImeTop(1500, null, jump))
    }

    // ---------- \u5361\u7247 ----------

    /** \u6700\u9ad8\u7684\u5361\u7247(\u770b\u5f97\u89c1 1160 \u9ad8)\u8fde\u540c\u4e0a\u4e0b\u9634\u5f71\u8fb9\u7684\u7a97\u53e3\u9ad8\u3002 */
    private val full = 1160 + 20

    @Test fun cardCapIsAShareOfTheScreen() {
        // 2000 \u9ad8\u7684\u5c4f\u5e55:\u6700\u9ad8 58%,\u653e\u5f97\u4e0b\u5c31\u662f\u5b83(\u5bf9\u8bdd\u5361\u7247\u5c31\u8fd9\u4e48\u9ad8,\u4efb\u52a1\u5361\u7247\u6700\u591a\u8fd9\u4e48\u9ad8)
        assertEquals(1160, CardDocking.maxHeight(2000, area, room = 10))
        // \u8f93\u5165\u6cd5\u5f39\u51fa(\u4e0a\u8fb9 1200):\u6536\u5230\u5b83\u4e0a\u9762,\u4e2d\u95f4\u90a3\u6bb5\u53d8\u77ee
        val up = area.above(1200, gap = 20, room = 10)
        assertEquals(1190 - 90 - 20, CardDocking.maxHeight(2000, up, room = 10))
        // \u6a2a\u5c4f:\u6309\u6a2a\u5c4f\u7684\u9ad8\u5ea6\u7b97
        val landscape = DockArea.of(OverlayArea(2000, 1000, insetLeft = 80, insetTop = 40), margin = 30, gap = 20, room = 10)
        assertEquals(580, CardDocking.maxHeight(1000, landscape, room = 10))
    }

    @Test fun cardTopFollowsItsFraction() {
        // \u4e0a\u8fb9\u5728 90..(1950 - \u6700\u9ad8\u7684\u5361\u7247) \u4e4b\u95f4\u6309\u6bd4\u4f8b\u6446:\u6700\u9ad8\u7684\u5361\u7247\u6b63\u4e2d\u3001\u9876\u3001\u5e95
        assertEquals(90 + 340, CardDocking.y(0.5f, area, area, full, full))
        assertEquals(90, CardDocking.y(0f, area, area, full, full))
        assertEquals(1950 - full, CardDocking.y(1f, area, area, full, full))
        // \u8f6c\u5c4f\u540e\u540c\u4e00\u4e2a\u6bd4\u4f8b
        val landscape = DockArea.of(OverlayArea(2000, 1000, insetLeft = 80, insetTop = 40), margin = 30, gap = 20, room = 10)
        assertEquals(50 + 170, CardDocking.y(0.5f, landscape, landscape, 600, 600))
    }

    @Test fun shorterTaskCardSharesTheTopWithTheChatCard() {
        // \u4efb\u52a1\u5361\u7247\u6309\u5185\u5bb9\u53ea\u6709 500 \u9ad8:\u4e0a\u8fb9\u548c\u540c\u4e00\u6bd4\u4f8b\u7684\u5bf9\u8bdd\u5361\u7247\u4e00\u6837,\u5f80\u4e0b\u77ed\u4e00\u622a
        for (f in listOf(0f, 0.3f, 0.5f, 1f)) {
            assertEquals(CardDocking.y(f, area, area, full, full), CardDocking.y(f, area, area, full, 500))
        }
        // \u4ee5\u524d\u6309\u56fa\u5b9a\u9ad8\u5361\u7247\u8bb0\u7684\u6bd4\u4f8b\u5f53\u4f5c\u4e0a\u8fb9\u7684\u6bd4\u4f8b\u8bfb:\u5bf9\u8bdd\u5361\u7247\u6446\u56de\u539f\u5904
        assertEquals(CapsuleDocking.y(0.7f, area, full), CardDocking.y(0.7f, area, area, full, full))
    }

    @Test fun switchingCardsKeepsTheTopAndShiftsUpOnlyWhenItOverflows() {
        val top = CardDocking.y(1f, area, area, full, 500)
        // \u4efb\u52a1\u5361\u7247\u6362\u6210\u5bf9\u8bdd\u5361\u7247:\u653e\u5f97\u4e0b,\u4e0a\u8fb9\u4e0d\u52a8,\u5f80\u4e0b\u957f
        assertEquals(top, CardDocking.y(1f, area, area, full, full))
        // \u8f93\u5165\u6cd5\u5f39\u51fa(\u4e0a\u8fb9 1200):\u77ed\u7684\u5361\u7247\u653e\u5f97\u4e0b\u5c31\u4e0d\u52a8,\u5bf9\u8bdd\u5361\u7247(\u6536\u77ee\u5230 1100 + \u9634\u5f71\u8fb9)\u5f80\u4e0a\u632a\u5230\u521a\u597d\u653e\u4e0b
        val up = area.above(1200, gap = 20, room = 10)
        val shortTop = CardDocking.y(0f, area, up, full, 500)
        assertEquals(90, shortTop)
        assertEquals(90 + 204, CardDocking.y(0.3f, area, up, full, 500))
        assertEquals(1190 - 700, CardDocking.y(1f, area, up, full, 700))
        assertEquals(90, CardDocking.y(0.5f, area, up, full, 1100))
    }

    @Test fun cardDragStaysOnScreenAndRemembersTheTopFraction() {
        assertEquals(90, CardDocking.dragY(430, -1000f, area, area, full, full))
        assertEquals(1950 - full, CardDocking.dragY(430, 2000f, area, area, full, full))
        assertEquals(530, CardDocking.dragY(430, 100f, area, area, full, full))
        // \u77ed\u7684\u4efb\u52a1\u5361\u7247\u5f80\u4e0b\u62d6\u5230\u5e95:\u4e0a\u8fb9\u505c\u5728\u5bf9\u8bdd\u5361\u7247\u4e5f\u653e\u5f97\u4e0b\u7684\u5730\u65b9,\u8bb0\u4e0b\u7684\u6bd4\u4f8b\u4e0d\u51fa\u8303\u56f4
        assertEquals(1950 - full, CardDocking.dragY(430, 2000f, area, area, full, 500))
        assertEquals(1f, CardDocking.release(1950 - full, area, full))
        assertEquals(0.5f, CardDocking.release(430, area, full), 0.001f)
        // \u6309\u6ca1\u8ba9\u8f93\u5165\u6cd5\u7684\u8303\u56f4\u8bb0:\u8f93\u5165\u6cd5\u6536\u8d77\u540e\u8fd8\u5728\u539f\u5904,\u6362\u6210\u522b\u7684\u9ad8\u5ea6\u4e0a\u8fb9\u4e5f\u4e00\u6837
        assertEquals(430, CardDocking.y(CardDocking.release(430, area, full), area, area, full, full))
        assertEquals(430, CardDocking.y(CardDocking.release(430, area, full), area, area, full, 500))
        // \u8f93\u5165\u6cd5\u5f39\u51fa\u65f6\u62d6:\u6574\u5f20\u4e0d\u51fa\u5b83\u4e0a\u9762
        val up = area.above(1200, gap = 20, room = 10)
        assertEquals(1190 - 500, CardDocking.dragY(430, 2000f, area, up, full, 500))
    }
}
