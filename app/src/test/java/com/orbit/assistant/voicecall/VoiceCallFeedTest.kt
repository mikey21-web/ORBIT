package com.orbit.assistant.voicecall

import com.orbit.assistant.voicecall.VoiceCallFeedItem.Said
import com.orbit.assistant.voicecall.VoiceCallFeedItem.Speaker
import com.orbit.assistant.voicecall.VoiceCallFeedItem.Task
import com.orbit.assistant.core.frontdesk.DeskStep
import com.orbit.assistant.core.frontdesk.DeskTaskPhase
import com.orbit.assistant.core.frontdesk.DeskTaskView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCallFeedTest {

    private fun VoiceCallFeed.said() = items.value.filterIsInstance<Said>().map { Triple(it.speaker, it.text, it.partial) }

    @Test fun `partial user speech is replaced in place and settles on final`() {
        val feed = VoiceCallFeed()
        feed.onUser("\u5e2e\u6211", isFinal = false)
        feed.onUser("\u5e2e\u6211\u67e5\u5929\u6c14", isFinal = false)
        assertEquals(listOf(Triple(Speaker.User, "\u5e2e\u6211\u67e5\u5929\u6c14", true)), feed.said())
        feed.onUser("\u5e2e\u6211\u67e5\u5929\u6c14\u3002", isFinal = true)
        assertEquals(listOf(Triple(Speaker.User, "\u5e2e\u6211\u67e5\u5929\u6c14\u3002", false)), feed.said())
        feed.onUser("\u518d\u5b9a\u4e2a\u95f9\u949f", isFinal = true)
        assertEquals(2, feed.items.value.size)
    }

    @Test fun `assistant draft grows in one bubble and an interruption keeps what was said`() {
        val feed = VoiceCallFeed()
        feed.onUser("\u5929\u6c14", isFinal = true)
        feed.onAssistantDraft("\u597d\u7684,")
        feed.onAssistantDraft("\u597d\u7684,\u6211\u770b")
        assertEquals(Triple(Speaker.Orbit, "\u597d\u7684,\u6211\u770b", true), feed.said().last())
        feed.onAssistant("\u597d\u7684,\u6211\u770b", isFinal = false)
        assertEquals(Triple(Speaker.Orbit, "\u597d\u7684,\u6211\u770b", false), feed.said().last())
        feed.onAssistantDraft("\u660e\u5929\u591a\u4e91")
        assertEquals("\u88ab\u6253\u65ad\u540e\u7684\u65b0\u4e00\u6bb5\u53e6\u8d77\u4e00\u6761", 3, feed.items.value.size)
    }

    @Test fun `blank text is ignored`() {
        val feed = VoiceCallFeed()
        feed.onUser("  ", isFinal = true)
        feed.onAssistant("", isFinal = true)
        assertTrue(feed.items.value.isEmpty())
    }

    private fun view(
        id: String,
        phase: DeskTaskPhase,
        line: String?,
        recent: List<String> = emptyList(),
        steps: List<String> = emptyList(),
    ) = DeskTaskView(id, "\u6807\u9898$id", phase, line, null, recent, steps = steps.map { DeskStep(it, 0L) })

    @Test fun `each desk task gets one card that collects its progress`() {
        val feed = VoiceCallFeed()
        // \u6253\u5f00\u901a\u8bdd\u65f6\u5df2\u7ecf\u6536\u5c3e\u7684\u662f\u4e4b\u524d\u6d3e\u7684,\u4e0d\u4e0a\u5361;\u8fd8\u5728\u505a\u7684\u7167\u5e38\u4e0a\u5361\u3002
        feed.onTasks(listOf(view("old", DeskTaskPhase.Done, "\u4e0a\u6b21\u529e\u5b8c\u4e86"), view("t0", DeskTaskPhase.Running, "\u6253\u5f00\u65e5\u5386")))
        assertEquals(listOf("t0"), feed.items.value.filterIsInstance<Task>().map { it.taskId })
        feed.onTasks(
            listOf(
                view("old", DeskTaskPhase.Done, "\u4e0a\u6b21\u529e\u5b8c\u4e86"),
                view("t0", DeskTaskPhase.Running, "\u8bfb\u65e5\u7a0b", listOf("\u6253\u5f00\u65e5\u5386", "\u8bfb\u65e5\u7a0b")),
                view("t1", DeskTaskPhase.Queued, null),
            ),
        )
        var cards = feed.items.value.filterIsInstance<Task>()
        assertEquals(listOf("t0", "t1"), cards.map { it.taskId })
        assertEquals(listOf("\u6253\u5f00\u65e5\u5386", "\u8bfb\u65e5\u7a0b"), cards[0].steps)
        assertTrue(cards[1].running)
        feed.onTasks(listOf(view("t0", DeskTaskPhase.Done, "\u529e\u5b8c\u4e86", listOf("\u6253\u5f00\u65e5\u5386", "\u8bfb\u65e5\u7a0b")), view("t1", DeskTaskPhase.Running, "\u6253\u5f00\u5929\u6c14")))
        cards = feed.items.value.filterIsInstance<Task>()
        assertEquals(listOf("\u6253\u5f00\u65e5\u5386", "\u8bfb\u65e5\u7a0b", "\u529e\u5b8c\u4e86"), cards[0].steps)
        assertFalse(cards[0].running)
        assertEquals("\u6807\u9898t0", cards[0].title)
        assertEquals(listOf("\u6253\u5f00\u5929\u6c14"), cards[1].steps)
        assertEquals("\u540c\u4e00\u4ef6\u4efb\u52a1\u4e0d\u91cd\u590d\u5f00\u5361", 2, cards.size)
    }

    @Test fun `a new call starts empty and a task that ended before it gets no card`() {
        val feed = VoiceCallFeed()
        assertTrue(feed.items.value.isEmpty())
        // \u6253\u5f00\u901a\u8bdd\u65f6\u4efb\u52a1\u677f\u4e0a\u5df2\u6536\u5c3e\u7684\u662f\u4e4b\u524d\u6d3e\u7684:\u4e0d\u4e0a\u5361;\u4e4b\u540e\u65b0\u6d3e\u7684\u624d\u4e0a\u5361
        feed.onTasks(listOf(view("old", DeskTaskPhase.Done, "\u8ba2\u597d\u4e86")))
        assertTrue(feed.items.value.isEmpty())
        feed.onTasks(listOf(view("old", DeskTaskPhase.Done, "\u8ba2\u597d\u4e86"), view("t1", DeskTaskPhase.Running, "\u6253\u5f00\u5929\u6c14")))
        assertEquals(listOf("t1"), feed.items.value.filterIsInstance<Task>().map { it.taskId })
    }

    @Test fun `a step that scrolled out of the recent window is still kept from the full history`() {
        val feed = VoiceCallFeed()
        feed.onTasks(listOf(view("t0", DeskTaskPhase.Running, "b", recent = listOf("a", "b"), steps = listOf("a", "b"))))
        // \u6536\u96c6\u65b9\u5408\u5e76\u4e86\u4e24\u6279\u8fdb\u5c55:recent \u7a97\u53e3(3 \u6761)\u5df2\u6eda\u8fc7 c,\u4f46\u5feb\u7167\u7684\u5168\u7a0b steps \u8fd8\u5e26\u7740
        feed.onTasks(
            listOf(
                view(
                    "t0", DeskTaskPhase.Running, "f",
                    recent = listOf("d", "e", "f"),
                    steps = listOf("a", "b", "c", "d", "e", "f"),
                ),
            ),
        )
        val task = feed.items.value.single() as Task
        assertEquals(listOf("a", "b", "c", "d", "e", "f"), task.steps)
    }

    @Test fun `a task first seen mid-run seeds its card with the steps it already has`() {
        val feed = VoiceCallFeed()
        feed.onTasks(listOf(view("t0", DeskTaskPhase.Running, "c", recent = listOf("c"), steps = listOf("a", "b", "c"))))
        val task = feed.items.value.single() as Task
        assertEquals(listOf("a", "b", "c"), task.steps)
    }

    @Test fun `a repeated update with no new lines adds no step`() {
        val feed = VoiceCallFeed()
        val snapshot = listOf(view("t0", DeskTaskPhase.Running, "\u6253\u5f00\u5929\u6c14", recent = listOf("\u6253\u5f00\u5929\u6c14"), steps = listOf("\u6253\u5f00\u5929\u6c14")))
        feed.onTasks(snapshot)
        feed.onTasks(snapshot)
        val task = feed.items.value.single() as Task
        assertEquals(listOf("\u6253\u5f00\u5929\u6c14"), task.steps)
        assertTrue(task.running)
    }

    @Test fun `the feed keeps only the latest items`() {
        val feed = VoiceCallFeed(maxItems = 3)
        repeat(5) { feed.onUser("\u7b2c$it \u53e5", isFinal = true) }
        assertEquals(listOf("\u7b2c2 \u53e5", "\u7b2c3 \u53e5", "\u7b2c4 \u53e5"), feed.said().map { it.second })
    }
}
