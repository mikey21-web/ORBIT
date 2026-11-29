package com.orbit.assistant.core.learn.teach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TeachRouteTest {
    private val launcher = "com.android.launcher3"

    private fun step(
        id: Int,
        pkg: String?,
        kind: TeachKind,
        node: String? = null,
        title: String? = null,
    ) = TeachStep(
        id = id,
        atMs = id * 1_000L,
        packageName = pkg,
        window = title,
        kind = kind,
        nodeName = node,
        viewId = null,
        insufficient = false,
        sensitiveOmitted = false,
        needsClarification = false,
    )

    private fun fold(
        steps: List<TeachStep>,
        launchers: Set<String> = setOf(launcher),
        browsers: Set<String> = emptySet(),
    ) = TeachRoute.fold(steps, launchers, browsers) { it }

    @Test fun foldsLauncherStepsIntoOneDirectLaunch() {
        val steps = listOf(
            step(0, launcher, TeachKind.Window, title = "\u684c\u9762"),
            step(1, launcher, TeachKind.Click, node = "\u5c0f\u7ea2\u4e66"),
            step(2, "com.xingin.xhs", TeachKind.Window, title = "\u9996\u9875"),
            step(3, "com.xingin.xhs", TeachKind.Click, node = "\u641c\u7d22"),
        )
        val route = fold(steps)
        assertEquals(2, route.steps.size)
        assertTrue(route.steps[0].text.startsWith("\u542f\u52a8"))
        assertTrue(route.steps[1].text.contains("\u70b9\u4e86\u300c\u641c\u7d22\u300d"))
        assertEquals(2, route.folded.size)
        assertTrue(route.folded.any { it.contains("\u5c0f\u7ea2\u4e66") })
        assertEquals(listOf("com.xingin.xhs"), route.apps.map { it.packageName })
        assertFalse(route.apps.single().browser)
    }

    @Test fun appSwitchMidDemoBecomesOneSwitchStep() {
        val steps = listOf(
            step(0, "com.a", TeachKind.Click, node = "\u9996\u9875"),
            step(1, launcher, TeachKind.Window, title = "\u684c\u9762"),
            step(2, launcher, TeachKind.Click, node = "\u5e94\u7528B"),
            step(3, "com.b", TeachKind.Window, title = "\u9996\u9875"),
            step(4, "com.b", TeachKind.Click, node = "\u5f00\u59cb"),
            step(5, launcher, TeachKind.Window, title = "\u684c\u9762"),
            step(6, launcher, TeachKind.Click, node = "\u5e94\u7528A"),
            step(7, "com.a", TeachKind.Click, node = "\u8fd4\u56de"),
        )
        val route = TeachRoute.fold(steps, setOf(launcher), emptySet()) { if (it == "com.a") "A" else "B" }
        assertEquals(listOf("com.a", "com.b"), route.apps.map { it.packageName })
        assertEquals(5, route.steps.size)
        assertTrue(route.steps[0].text.contains("\u70b9\u4e86\u300c\u9996\u9875\u300d"))
        assertEquals("\u6539\u7528 B", route.steps[1].text)
        assertTrue(route.steps[2].text.contains("\u70b9\u4e86\u300c\u5f00\u59cb\u300d"))
        assertEquals("\u56de\u5230 A", route.steps[3].text)
        assertTrue(route.steps[4].text.contains("\u70b9\u4e86\u300c\u8fd4\u56de\u300d"))
        assertEquals(4, route.folded.size)
    }

    @Test fun unknownLauncherLeavesEveryStepUntouched() {
        val steps = listOf(
            step(0, launcher, TeachKind.Window, title = "\u684c\u9762"),
            step(1, launcher, TeachKind.Click, node = "\u5c0f\u7ea2\u4e66"),
            step(2, "com.xingin.xhs", TeachKind.Window, title = "\u9996\u9875"),
        )
        val route = fold(steps, launchers = emptySet())
        assertEquals(3, route.steps.size)
        assertEquals(steps.map { teachLine(it) }, route.steps.map { it.text })
        assertTrue(route.folded.isEmpty())
    }

    @Test fun demoStartedInsideAnAppDoesNotInventALaunchStep() {
        val steps = listOf(
            step(0, "com.xingin.xhs", TeachKind.Window, title = "\u9996\u9875"),
            step(1, "com.xingin.xhs", TeachKind.Click, node = "\u641c\u7d22"),
        )
        val route = fold(steps)
        assertEquals(1, route.steps.size)
        assertTrue(route.steps.none { it.kind == null })
        assertTrue(route.steps.single().text.contains("\u70b9\u4e86\u300c\u641c\u7d22\u300d"))
        assertTrue(route.folded.isEmpty())
    }

    @Test fun windowOnlyPackagesDoNotBecomeTheEntryApp() {
        val steps = listOf(
            step(0, launcher, TeachKind.Window, title = "\u684c\u9762"),
            step(1, launcher, TeachKind.Click, node = "\u5c0f\u7ea2\u4e66"),
            step(2, "com.hihonor.hiboard", TeachKind.Window, title = "\u8d1f\u4e00\u5c4f"),
            step(3, "com.xingin.xhs", TeachKind.Window, title = "\u9996\u9875"),
            step(4, "com.xingin.xhs", TeachKind.Click, node = "\u641c\u7d22"),
        )
        val route = fold(steps)
        assertEquals(listOf("com.xingin.xhs"), route.apps.map { it.packageName })
        assertEquals(2, route.steps.size)
        assertTrue(route.steps[0].text.startsWith("\u542f\u52a8"))
        assertTrue(route.steps[1].text.contains("\u70b9\u4e86\u300c\u641c\u7d22\u300d"))
    }

    @Test fun marksTheDefaultBrowserForThePrompt() {
        val steps = listOf(step(0, "com.browser", TeachKind.Click, node = "\u641c\u7d22"))
        val route = fold(steps, browsers = setOf("com.browser"))
        assertTrue(route.apps.single().browser)
    }

    /** \u53ea\u6709\u7a97\u53e3\u3001\u6ca1\u6709\u70b9\u6309\u7684\u793a\u8303(\u6d4f\u89c8\u5668\u6574\u6bb5\u6536\u4e0d\u5230\u70b9\u51fb)\u6298\u5b8c\u6ca1\u6709\u4efb\u4f55\u771f\u5b9e\u64cd\u4f5c,\u4e5f\u4e0d\u80fd\u51ed\u7a7a\u9020\u51fa App \u5165\u53e3\u3002 */
    @Test fun aWindowOnlyDemoFoldsToNoRealAction() {
        val steps = listOf(
            step(0, launcher, TeachKind.Window, title = "\u684c\u9762"),
            step(1, "com.android.edge", TeachKind.Window, title = "\u65b0\u6807\u7b7e\u9875"),
            step(2, "com.android.edge", TeachKind.Window, title = "\u641c\u7d22\u7ed3\u679c"),
        )
        val route = fold(steps)
        assertTrue(route.steps.none { it.kind != null })
        assertTrue(route.apps.isEmpty())
        assertTrue(route.folded.isNotEmpty())
    }
}
