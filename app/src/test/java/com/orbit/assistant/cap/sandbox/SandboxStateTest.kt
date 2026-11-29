package com.orbit.assistant.cap.sandbox

import org.junit.Rule
import com.orbit.assistant.i18n.ChineseTexts
import com.orbit.assistant.core.workspace.SandboxTree
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SandboxStateTest {
    @get:Rule val texts = ChineseTexts()

    private val tmp: File = Files.createTempDirectory("sandbox-state").toFile()
    private val dirs = SandboxDirs(File(tmp, "files/sandbox"), File(tmp, "cache/proot-tmp"), File(tmp, "lib"), JVM_GATE, SandboxTree())
    private fun state(abis: List<String> = listOf("arm64-v8a")) = SandboxState(dirs, File(tmp, "files/sandbox-settings.json")) { abis }

    @Test
    fun networkDefaultsOn() {
        val s = state()
        assertTrue(s.networkAllowed)
        assertEquals(SandboxStatus.NotInstalled, s.status.value)
        s.networkAllowed = false
        assertFalse("persisted", state().networkAllowed)
    }

    @Test
    fun notArm64IsUnsupported() {
        assertTrue(state(listOf("x86_64")).status.value is SandboxStatus.Unsupported)
    }

    @Test
    fun unfinishedInstallIsNotReady() {
        val s = state()
        assertNull(s.completedStep())
        s.markStep(InstallStep.Extract)
        // \u8fdb\u7a0b\u5728\u5b89\u88c5\u4e2d\u9014\u88ab\u6740:\u91cd\u65b0\u8bfb\u53d6\u65f6\u4e0d\u80fd\u662f\u5c31\u7eea
        val again = state()
        assertEquals(InstallStep.Extract, again.completedStep())
        assertTrue(again.status.value is SandboxStatus.Broken)
    }
}
