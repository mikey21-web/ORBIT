package com.orbit.assistant.task.ui

import com.orbit.assistant.core.device.CredentialKind
import com.orbit.assistant.settings.DeviceAccessConfig
import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenOffReadinessTest {
    @Test
    fun bothSwitchesOffMeansPhoneStepsWaitForTheUser() {
        assertEquals(PlanUnlockReadiness.Off, unlockReadiness(DeviceAccessConfig(kind = CredentialKind.Pin), deviceSecure = true))
        assertEquals(PlanUnlockReadiness.Off, unlockReadiness(DeviceAccessConfig(), deviceSecure = false))
    }

    @Test
    fun eitherSwitchAuthorizesScheduledUnlockLikeTheRunDoes() {
        val pin = CredentialKind.Pin
        assertEquals(PlanUnlockReadiness.Ready, unlockReadiness(DeviceAccessConfig(localEnabled = true, kind = pin), deviceSecure = true))
        // \u5b9a\u65f6\u4efb\u52a1\u8fdc\u7a0b\u5f00\u5173\u4e5f\u7b97\u6388\u6743(RunPhoneStage \u7684 taskUnlockAuthorization)
        assertEquals(PlanUnlockReadiness.Ready, unlockReadiness(DeviceAccessConfig(enabled = true, kind = pin), deviceSecure = true))
    }

    @Test
    fun secureLockWithoutASavedCredentialNeedsSetupButASwipeLockDoesNot() {
        assertEquals(PlanUnlockReadiness.NeedsCredential, unlockReadiness(DeviceAccessConfig(localEnabled = true), deviceSecure = true))
        assertEquals(PlanUnlockReadiness.Ready, unlockReadiness(DeviceAccessConfig(localEnabled = true), deviceSecure = false))
    }

    @Test
    fun blockedFlagFollowsThePathTheRunWillTake() {
        val pin = CredentialKind.Pin
        // \u672c\u673a\u5f00\u5173\u5f00\u7740\u8d70\u672c\u673a\u5206\u6d41,\u53ea\u770b\u672c\u673a\u7684\u505c\u7528\u6807\u8bb0
        assertEquals(PlanUnlockReadiness.Blocked,
            unlockReadiness(DeviceAccessConfig(localEnabled = true, kind = pin, localBlocked = true), deviceSecure = true))
        assertEquals(PlanUnlockReadiness.Ready,
            unlockReadiness(DeviceAccessConfig(localEnabled = true, enabled = true, kind = pin, blocked = true), deviceSecure = true))
        // \u53ea\u5f00\u8fdc\u7a0b\u5f00\u5173\u65f6\u770b\u8fdc\u7a0b\u7684\u505c\u7528\u6807\u8bb0
        assertEquals(PlanUnlockReadiness.Blocked,
            unlockReadiness(DeviceAccessConfig(enabled = true, kind = pin, blocked = true), deviceSecure = true))
    }
}
