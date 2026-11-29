package com.orbit.assistant.cap.sandbox

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.core.cap.sandbox.SandboxPathContract
import com.orbit.assistant.core.cap.sandbox.SandboxPort
import org.junit.runner.RunWith
import java.io.File

/** \u8def\u5f84\u89c4\u5219\u5951\u7ea6\u5728\u771f\u673a\u7684\u6587\u4ef6\u7cfb\u7edf\u4e0a\u8dd1(\u7b26\u53f7\u94fe\u63a5\u3001canonicalFile \u7684\u884c\u4e3a\u4ee5\u5b89\u5353\u4e3a\u51c6)\u3002 */
@RunWith(AndroidJUnit4::class)
class AndroidSandboxPathContractDeviceTest : SandboxPathContract() {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    override fun sandbox(): SandboxPort = AndroidSandbox(context, SandboxState(context))
    override fun outsideDir(): File = File(context.filesDir, "contract-outside").apply { mkdirs() }
}
