package com.orbit.assistant.personal

import android.content.res.Configuration
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.core.personal.PersonalMessage
import com.orbit.assistant.core.personal.PersonalTask
import com.orbit.assistant.core.personal.PersonalSystemException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class PersonalSystemTextTest {
    @Test fun stopErrorsTranslateKnownFailuresAndPreserveOtherMessages() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        fun context(locale: Locale) = base.createConfigurationContext(Configuration(base.resources.configuration).apply { setLocale(locale) })
        val english = context(Locale.ENGLISH)
        val chinese = context(Locale.SIMPLIFIED_CHINESE)
        val known = PersonalSystemException("stop_not_ready", "\u4efb\u52a1\u8fd8\u672a\u5c31\u7eea\u6216\u5df2\u7ecf\u7ed3\u675f\uff0c\u8bf7\u67e5\u770b\u4efb\u52a1\u8be6\u60c5\u3002")
        assertNotEquals(personalStopErrorText(english, known), personalStopErrorText(chinese, known))
        assertEquals(known.message, personalStopErrorText(chinese, known))
        assertNotEquals(personalStopErrorText(english, Exception()), personalStopErrorText(chinese, Exception()))
        assertEquals("external error", personalStopErrorText(english, Exception("external error")))
    }

    @Test fun taskAmendmentLocalizesOnlyTheSystemPrefix() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        fun context(locale: Locale) = base.createConfigurationContext(Configuration(base.resources.configuration).apply { setLocale(locale) })
        val english = context(Locale.ENGLISH)
        val chinese = context(Locale.SIMPLIFIED_CHINESE)
        val task = PersonalTask("task", "conversation", "title", "goal", "source", 0,
            detail = "\u8865\u5145\uff1a\u8865\u5145\uff1a\u7528\u6237\u539f\u6587", detailSystemType = "task_amendment")
        assertEquals("Additional instruction: \u8865\u5145\uff1a\u7528\u6237\u539f\u6587", task.displayDetail(english))
        assertEquals("\u8865\u5145\uff1a\u8865\u5145\uff1a\u7528\u6237\u539f\u6587", task.displayDetail(chinese))
        assertEquals(task.detail, task.copy(detailSystemType = null).displayDetail(english))
        assertEquals("\u5916\u90e8\u5185\u5bb9", task.copy(detail = "\u5916\u90e8\u5185\u5bb9", detailSystemType = null).displayDetail(english))
    }

    @Test fun systemMessagesFollowLanguageWithoutChangingUnmarkedText() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        fun context(locale: Locale) = base.createConfigurationContext(Configuration(base.resources.configuration).apply { setLocale(locale) })
        val english = context(Locale.ENGLISH)
        val chinese = context(Locale.SIMPLIFIED_CHINESE)
        val text = "\u8fd9\u6b21\u56de\u590d\u8d85\u65f6\u4e86\u3002\u5df2\u6709\u4efb\u52a1\u4e0d\u4f1a\u56e0\u6b64\u91cd\u505a\uff0c\u4f60\u53ef\u4ee5\u7ee7\u7eed\u53d1\u6d88\u606f\u3002"
        val message = PersonalMessage("id", "assistant", text, 0, systemType = "timeout")
        assertNotEquals(message.displayText(english), message.displayText(chinese))
        assertEquals(text, message.displayText(chinese))
        assertEquals(text, message.copy(systemType = null).displayText(english))
        assertEquals(text, message.copy(systemType = "future_type").displayText(english))
        assertEquals(text, message.text)

        val task = PersonalTask("task", "conversation", "title", "goal", "source", 0,
            detail = "\u7b49\u5f85\u5f00\u59cb", result = "\u771f\u5b9e\u7ed3\u679c", detailSystemType = "waiting")
        assertNotEquals(task.displayDetail(english), task.displayDetail(chinese))
        assertEquals("\u771f\u5b9e\u7ed3\u679c", task.displayResult(english))
        val cancelled = task.copy(result = "\u5df2\u53d6\u6d88", resultSystemType = "task_cancelled")
        assertNotEquals(cancelled.displayResult(english), cancelled.displayResult(chinese))
        assertEquals("\u5df2\u53d6\u6d88", cancelled.copy(resultSystemType = null).displayResult(english))
        assertEquals("\u7b49\u5f85\u5f00\u59cb", task.detail)
    }
}
