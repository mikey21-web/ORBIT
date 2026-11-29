package com.orbit.assistant.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApprovalStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun unreadableFileFallsBackToAsking() {
        val f = tmp.root.resolve("a.json").apply { writeText("{not json") }
        assertFalse(ApprovalStore(f).autonomous.value)
    }

    @Test fun olderFilesKeepTheirAutonomousSwitch() {
        // \u65e7\u7248\u672c\u7684\u6587\u4ef6\u91cc\u8fd8\u6709\u5ba1\u6279\u6863\u4f4d\u548c\u957f\u671f\u6388\u6743:\u4e0d\u8ba4\u4e86,\u53ea\u8bfb\u8be2\u95ee / \u81ea\u4e3b
        val f = tmp.root.resolve("a.json").apply {
            writeText("""{"mode":"AUTO","autonomous":true,"grants":[{"action":"send","app":"com.chat","target":"\u5f20\u4e09","element":"\u53d1\u9001"}]}""")
        }
        assertTrue(ApprovalStore(f).autonomous.value)
        ApprovalStore(f).setAutonomous(false)
        assertFalse("mode" in f.readText() || "grants" in f.readText())
    }

    private fun control() = ApprovalControl(ApprovalStore(tmp.root.resolve("a.json")))

    @Test fun autonomousIsOffByDefaultAndSurvivesARestart() {
        val f = tmp.root.resolve("a.json")
        assertFalse(ApprovalStore(f).autonomous.value)
        ApprovalControl(ApprovalStore(f)).setAutonomous(true)
        val again = ApprovalStore(f)
        assertTrue(again.autonomous.value)
        assertFalse(tmp.root.resolve("a.json.tmp").exists())
        ApprovalControl(again).setAutonomous(false)
        assertFalse(ApprovalStore(f).autonomous.value)
    }

    @Test fun runsInAskHaveAGateAndRunsInAutonomousDoNot() {
        val c = control()
        val ask = c.start()
        assertFalse(ask.startedAutonomous)
        assertFalse(ask.autonomous())
        assertNotNull(ask.gate())
        c.setAutonomous(true)
        val auto = c.start()
        assertTrue(auto.startedAutonomous)
        assertTrue(auto.autonomous())
        assertNull(auto.gate())
    }

    @Test fun remoteRunsAlwaysAskAndIgnoreTheSwitch() {
        val c = control()
        c.setAutonomous(true)
        // \u7535\u8111\u7ecf MCP \u4ea4\u6765\u7684\u4efb\u52a1:\u5f00\u5173\u5f00\u7740\u4e5f\u6309\u8be2\u95ee\u5f00\u5de5,\u4e2d\u9014\u6362\u5f00\u5173\u4e5f\u4e0d\u8ddf
        val remote = c.start(alwaysAsk = true)
        assertFalse(remote.startedAutonomous)
        assertFalse(remote.autonomous())
        assertNotNull(remote.gate())
        c.setAutonomous(false)
        c.setAutonomous(true)
        assertFalse(remote.autonomous())
    }

    @Test fun switchingFollowsEveryRunningTask() {
        val c = control()
        val a = c.start()
        val b = c.start()
        c.setAutonomous(true)
        // \u6b63\u5728\u8dd1\u7684\u4efb\u52a1\u4ece\u4e0b\u4e00\u6b65\u8d77\u4ed8\u6b3e\u4e5f\u4e0d\u518d\u95ee;\u5b83\u4eec\u5f00\u5de5\u65f6\u6709\u5173\u5361,\u8fd9\u4e00\u70b9\u4e0d\u53d8
        assertTrue(a.autonomous())
        assertTrue(b.autonomous())
        assertFalse(a.startedAutonomous)
        c.setAutonomous(false)
        assertFalse(a.autonomous())
        assertFalse(b.autonomous())
        // \u7ed3\u675f\u540e\u518d\u6362,\u4e0d\u518d\u78b0\u90a3\u4e2a\u4efb\u52a1;\u4e0b\u4e00\u4e2a\u4efb\u52a1\u6309\u65b0\u7684\u5f00\u5173\u5f00\u5de5
        c.end(a)
        c.setAutonomous(true)
        assertFalse(a.autonomous())
        assertTrue(b.autonomous())
        assertTrue(c.start().startedAutonomous)
    }
}
