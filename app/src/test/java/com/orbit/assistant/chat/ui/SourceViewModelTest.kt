package com.orbit.assistant.chat.ui

import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.safety.verify.AnswerSource
import com.orbit.assistant.record.RunStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SourceViewModelTest {
    @get:Rule val tmp = TemporaryFolder()
    private val store by lazy { RunStore(tmp.root.resolve("files"), { null }, 30, { 1L }) { it } }

    @Test fun mapsSavedSourceToObservedTextAndScreenshot() {
        val run = store.open("\u770b\u9875\u9762")
        run.event(RunEvent.Observed(1, 2, "\u9875\u9762\u4e0a\u663e\u793a\u4f59\u989d 10 \u5143", id = 7, title = "\u4f59\u989d"))
        run.media(3, byteArrayOf(1, 2, 3))
        run.event(RunEvent.Sources(2, listOf(AnswerSource(7, "read", "com.example.bank", "\u4f59\u989d", 2, listOf(3)))))
        run.close()
        val vm = SourceViewModel(store, run.runId, null) { "\u94f6\u884c" }
        val item = vm.load().entries.single()
        assertEquals("\u94f6\u884c", item.place)
        assertEquals("\u9875\u9762\u4e0a\u663e\u793a\u4f59\u989d 10 \u5143", item.text)
        assertEquals(listOf(3), item.screenshots)
        assertTrue(vm.screen(3)?.isFile == true)
    }

    @Test fun oldAnswerKeepsLegacyTextWhenThereIsNoRun() {
        val page = SourceViewModel(store, null, "\u539f\u59cb\u4f9d\u636e").load()
        assertEquals("\u539f\u59cb\u4f9d\u636e", page.legacyText)
        assertEquals(emptyList<SourceEntry>(), page.entries)
        assertNull(SourceViewModel(store, null, null).screen(1))
    }
}
