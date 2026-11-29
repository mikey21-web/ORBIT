package com.orbit.assistant.settings

import org.junit.Assert.assertEquals
import org.junit.Test

/** \u5355\u6587\u4ef6\u4e0e\u5de5\u4f5c\u533a\u4e24\u9053\u5b58\u50a8\u9650\u989d:\u9ed8\u8ba4\u4e0e\u5386\u53f2\u5199\u6b7b\u503c\u4e00\u81f4,\u53ea\u8ba4\u6863\u4f4d\u5185\u7684\u503c\u3002 */
class FeatureFlagsStorageLimitsTest {
    @Test fun defaultsMatchLegacyConstantsAndKeepOnlyKnownTiers() {
        val prefs = FeatureFlagsCapsuleTest.MemoryPrefs()
        val flags = FeatureFlags(prefs)
        assertEquals(com.orbit.assistant.cap.sandbox.Attachments.MAX_BYTES, flags.attachmentMaxBytes())
        assertEquals(com.orbit.assistant.cap.sandbox.Attachments.WORKSPACE_MAX, flags.workspaceMaxBytes())
        flags.setAttachmentMaxMb(1024)
        assertEquals(1024, flags.attachmentMaxMb())
        assertEquals(1024L shl 20, flags.attachmentMaxBytes())
        // \u4e0d\u5728\u51e0\u6863\u91cc\u7684(\u624b\u6539\u7684\u3001\u4ee5\u540e\u53bb\u6389\u7684\u4e00\u6863)\u6309\u9ed8\u8ba4\u7b97
        flags.setAttachmentMaxMb(300)
        assertEquals(200, flags.attachmentMaxMb())
        prefs.edit().putInt("attachment_file_limit_mb", 7).commit()
        assertEquals(200, flags.attachmentMaxMb())
        flags.setWorkspaceMaxGb(16)
        assertEquals(16, flags.workspaceMaxGb())
        assertEquals(16L shl 30, flags.workspaceMaxBytes())
        flags.setWorkspaceMaxGb(6)
        assertEquals(4, flags.workspaceMaxGb())
        prefs.edit().putInt("workspace_limit_gb", 3).commit()
        assertEquals(4, flags.workspaceMaxGb())
    }
}
