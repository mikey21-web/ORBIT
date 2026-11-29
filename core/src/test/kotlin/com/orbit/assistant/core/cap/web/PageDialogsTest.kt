package com.orbit.assistant.core.cap.web

import com.orbit.assistant.core.screen.uistate.PageDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageDialogsTest {
    private class Reply : DialogReply {
        val said = mutableListOf<String>()
        override fun accept(text: String?) { said += "accept:${text ?: "-"}" }
        override fun dismiss() { said += "dismiss" }
    }

    @Test fun dialogStaysPendingUntilAnswered() {
        val d = PageDialogs()
        val r = Reply()
        val confirm = PageDialog(PageDialog.CONFIRM, "\u786e\u5b9a\u5220\u9664\u5417?")
        d.open(confirm, r)
        // \u6ca1\u4eba\u56de\u8bdd\u5c31\u4e00\u76f4\u6302\u7740,\u4e0d\u81ea\u52a8\u786e\u5b9a
        assertEquals(confirm, d.current)
        assertTrue(r.said.isEmpty())
        assertEquals(DialogAnswer.Answered(confirm, accepted = true, textIgnored = false), d.answer(true, null))
        assertEquals(listOf("accept:-"), r.said)
        assertNull(d.current)
        assertEquals(DialogAnswer.NoDialog, d.answer(true, null))
        assertEquals("\u53ea\u56de\u4e00\u6b21", 1, r.said.size)
    }

    @Test fun promptTakesTextOrItsDefault() {
        val d = PageDialogs()
        val r = Reply()
        d.open(PageDialog(PageDialog.PROMPT, "\u540d\u5b57", defaultText = "\u8bbf\u5ba2"), r)
        d.answer(true, "\u5c0f\u660e")
        d.open(PageDialog(PageDialog.PROMPT, "\u540d\u5b57", defaultText = "\u8bbf\u5ba2"), r)
        d.answer(true, null)
        assertEquals(listOf("accept:\u5c0f\u660e", "accept:\u8bbf\u5ba2"), r.said)
    }

    @Test fun textOnANonPromptOrADismissIsReportedUnused() {
        val d = PageDialogs()
        val r = Reply()
        d.open(PageDialog(PageDialog.ALERT, "hi"), r)
        assertEquals(true, (d.answer(true, "x") as DialogAnswer.Answered).textIgnored)
        d.open(PageDialog(PageDialog.PROMPT, "\u540d\u5b57"), r)
        assertEquals(true, (d.answer(false, "x") as DialogAnswer.Answered).textIgnored)
        assertEquals(listOf("accept:-", "dismiss"), r.said)
    }

    @Test fun aNewerDialogDismissesTheOlderOneAndCloseDismissesWhatIsLeft() {
        val d = PageDialogs()
        val first = Reply(); val second = Reply()
        d.open(PageDialog(PageDialog.CONFIRM, "\u4e00"), first)
        d.open(PageDialog(PageDialog.BEFORE_UNLOAD, "\u4e8c"), second)
        assertEquals(listOf("dismiss"), first.said)
        assertEquals("\u4e8c", d.current?.message)
        d.close()
        assertEquals(listOf("dismiss"), second.said)
        assertNull(d.current)
    }
}
