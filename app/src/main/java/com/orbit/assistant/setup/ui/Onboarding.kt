package com.orbit.assistant.setup.ui

import android.content.Context
import com.orbit.assistant.settings.ui.models.edit

/** \u9996\u6b21\u4e0a\u624b\u7684\u4e09\u6b65\u3002 */
enum class OnboardingStep { Welcome, Model, Phone }

/**
 * \u9996\u6b21\u6253\u5f00\u65f6\u8d70\u54ea\u51e0\u6b65(\u7eaf\u51fd\u6570,\u4fbf\u4e8e\u6d4b\u8bd5)\u3002\u548c\u624b\u673a\u5f15\u5bfc\u4e00\u6837\u6309\u300c\u770b\u8fc7\u6ca1\u6709\u300d\u5224\u65ad,\u4e0d\u6bcf\u6b21\u90fd\u5f39:
 * - \u6b22\u8fce\u548c\u914d\u7f6e\u6a21\u578b:\u8fd8\u6ca1\u6709\u4e3b\u6a21\u578b\u3001\u4e5f\u6ca1\u5728\u4e0a\u624b\u6d41\u7a0b\u91cc\u914d\u8fc7\u6a21\u578b\u65f6\u624d\u8d70\u3002\u5df2\u7ecf\u914d\u8fc7\u6a21\u578b\u7684(\u5305\u62ec\u8001\u7528\u6237)\u76f4\u63a5\u8df3\u8fc7\u3002
 * - \u624b\u673a\u64cd\u4f5c:\u7cfb\u7edf\u591f\u65b0\u3001\u624b\u673a\u64cd\u4f5c\u8fd8\u6ca1\u5c31\u7eea\u3001\u5f15\u5bfc\u6ca1\u770b\u8fc7\u65f6\u8d70\u3002
 */
object Onboarding {
    data class Inputs(
        val hasMainModel: Boolean,
        val modelSetupDone: Boolean,
        /** \u7cfb\u7edf\u591f\u65b0\u4e14\u624b\u673a\u64cd\u4f5c\u8fd8\u6ca1\u5c31\u7eea\u3002 */
        val phoneNeeded: Boolean,
        val phoneGuideSeen: Boolean,
    )

    fun start(i: Inputs): OnboardingStep? = when {
        !i.hasMainModel && !i.modelSetupDone -> OnboardingStep.Welcome
        i.phoneNeeded && !i.phoneGuideSeen -> OnboardingStep.Phone
        else -> null
    }

    /** [step] \u505a\u5b8c\u540e\u7684\u4e0b\u4e00\u6b65;\u6ca1\u6709\u4e86\u4e3a null(\u8fdb\u5bf9\u8bdd)\u3002 */
    fun next(step: OnboardingStep, i: Inputs): OnboardingStep? = when (step) {
        OnboardingStep.Welcome -> OnboardingStep.Model
        OnboardingStep.Model -> if (i.phoneNeeded && !i.phoneGuideSeen) OnboardingStep.Phone else null
        OnboardingStep.Phone -> null
    }

    /** \u5e95\u90e8\u5206\u9875\u70b9:\u4e09\u6b65\u91cc\u7684\u7b2c\u51e0\u6b65\u3002 */
    fun dot(step: OnboardingStep): Int = step.ordinal
    const val DOTS = 3
}

/** \u4e0a\u624b\u6d41\u7a0b\u91cc\u300c\u914d\u7f6e\u6a21\u578b\u300d\u505a\u5b8c\u6ca1\u6709;\u5b58\u5728\u672c\u673a\u3002 */
class OnboardingState(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun modelSetupDone(): Boolean = prefs.getBoolean(MODEL_DONE, false)

    fun markModelSetupDone() {
        prefs.edit().putBoolean(MODEL_DONE, true).apply()
    }

    private companion object {
        const val PREFS = "onboarding"
        const val MODEL_DONE = "model_setup_done"
    }
}
