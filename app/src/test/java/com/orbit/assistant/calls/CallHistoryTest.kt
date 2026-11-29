package com.orbit.assistant.calls

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class CallHistoryTest {
    private class MemoryStorage(var records: List<CallRecord> = emptyList()) : CallHistory.Storage {
        var failRead = false
        var failWrite = false

        override fun read(): List<CallRecord> {
            check(!failRead)
            return records
        }

        override fun write(records: List<CallRecord>): Boolean {
            if (failWrite) return false
            this.records = records.toList()
            return true
        }
    }

    private fun record(id: Int) = CallRecord(
        id = id.toString(), number = null, direction = CallDirection.INCOMING,
        startedAtMs = id.toLong(), endedAtMs = id + 1L, result = "\u901a\u8bdd\u5df2\u7ed3\u675f",
        transcript = listOf(CallTranscriptLine("caller", "\u7559\u8a00\u3002\n\u8bf7\u4e8e\u660e\u65e5\u8054\u7cfb\u3002"), CallTranscriptLine("assistant", "\u6211\u4f1a\u8f6c\u544a\u3002")),
    )

    @Test fun handledChangesAndRemovalPersistWithoutRewritingTranscript() = runBlocking {
        val initial = record(1)
        val other = record(2)
        val storage = MemoryStorage(listOf(other, initial))
        val history = CallHistory(storage)
        assertEquals(CallHistory.Result.SAVED, history.setHandled(initial.id, true))
        assertEquals(listOf(other, initial.copy(handled = true)), storage.records)
        val reopened = CallHistory(storage)
        reopened.load()
        assertTrue(reopened.state.value.last().handled)
        assertEquals(CallHistory.Result.SAVED, reopened.setHandled(initial.id, false))
        assertEquals(initial, storage.records.last())
        assertEquals(CallHistory.Result.SAVED, reopened.delete(other.id))
        assertEquals(listOf(initial), reopened.state.value)
        assertEquals(CallHistory.Result.NOT_FOUND, reopened.delete(other.id))
        assertEquals(CallHistory.Result.SAVED, reopened.clear())
        assertTrue(storage.records.isEmpty())
        assertTrue(reopened.state.value.isEmpty())
    }

    @Test fun failedEditsKeepExistingRecordsAndNewCallsRemainVisible() = runBlocking {
        val initial = record(1)
        val newCall = record(2)
        val storage = MemoryStorage(listOf(initial)).apply { failWrite = true }
        val history = CallHistory(storage)
        assertEquals(CallHistory.Result.WRITE_FAILED, history.setHandled(initial.id, true))
        assertEquals(CallHistory.Result.WRITE_FAILED, history.delete(initial.id))
        assertEquals(CallHistory.Result.WRITE_FAILED, history.clear())
        assertEquals(listOf(initial), history.state.value)
        assertEquals(CallHistory.Result.WRITE_FAILED, history.append(newCall))
        assertEquals(listOf(newCall, initial), history.state.value)
        assertEquals(listOf(initial), storage.records)
        assertTrue(history.writeFailed.value)
        storage.failWrite = false
        assertEquals(CallHistory.Result.SAVED, history.setHandled(newCall.id, true))
        assertEquals(listOf(newCall.copy(handled = true), initial), storage.records)
        assertFalse(history.writeFailed.value)
    }

    @Test fun unreadableHistoryIsNotSilentlyReplacedByAppend() = runBlocking {
        val old = record(1)
        val recent = record(2)
        val storage = MemoryStorage(listOf(old)).apply { failRead = true }
        val history = CallHistory(storage)
        assertEquals(CallHistory.Result.WRITE_FAILED, history.append(recent))
        assertEquals(listOf(old), storage.records)
        assertEquals(listOf(recent), history.state.value)
        assertTrue(history.writeFailed.value)
        assertEquals(CallHistory.Result.SAVED, history.clear())
        assertTrue(storage.records.isEmpty())
        assertFalse(history.writeFailed.value)
    }

    @Test fun keepsNewestFiftyCallsAndDecodesLegacyRecordsAsUnhandled() = runBlocking {
        val storage = MemoryStorage()
        val history = CallHistory(storage)
        for (id in 1..51) assertEquals(CallHistory.Result.SAVED, history.append(record(id)))
        assertEquals((51 downTo 2).map(Int::toString), storage.records.map(CallRecord::id))
        val legacy = Json.decodeFromString<CallRecord>(
            """{"id":"legacy","number":null,"direction":"INCOMING","startedAtMs":1,"endedAtMs":2,"result":"\u901a\u8bdd\u5df2\u7ed3\u675f","transcript":[]}""",
        )
        assertFalse(legacy.handled)
        assertNull(legacy.task)
        assertNull(legacy.audioReport)
        assertNull(legacy.summary)
        assertEquals(SummaryStatus.NOT_REQUESTED, legacy.summaryStatus)
    }

    @Test fun summaryAndFollowUpStatusesSurviveSerialization() {
        val original = record(1).copy(summary = CallSummary(
            purpose = "\u8be2\u95ee\u8425\u4e1a\u65f6\u95f4",
            followUpDraft = "\u5173\u4e8e\u521a\u624d\u7684\u7535\u8bdd\uff0c\u8bf7\u95ee\u5468\u4e94\u51e0\u70b9\u8425\u4e1a\uff1f",
            uncertainties = listOf("\u65f6\u95f4\u5c1a\u672a\u786e\u8ba4"),
            actions = listOf(CallFollowUp("\u56de\u590d\u6765\u7535", CallFollowUp.Status.PENDING)),
        ))
        assertEquals(original, Json.decodeFromString<CallRecord>(Json.encodeToString(original)))
        assertEquals(CallFollowUp.Status.UNKNOWN, CallFollowUp("\u5f85\u786e\u8ba4").status)
    }

    @Test fun editedDraftSurvivesReopenAndFailedSavePreservesOriginal() = runBlocking {
        val original = record(1).copy(summary = CallSummary(purpose = "\u8be2\u4ef7", followUpDraft = "\u539f\u8349\u7a3f"), summaryStatus = SummaryStatus.READY)
        val storage = MemoryStorage(listOf(original))
        val history = CallHistory(storage)
        assertEquals(CallHistory.Result.SAVED, history.saveFollowUpDraft(original.id, "  \u4fee\u6539\u540e\u7684\u8ddf\u8fdb\u6d88\u606f  "))
        val reopened = CallHistory(storage)
        reopened.load()
        val expected = original.copy(summary = original.summary!!.copy(followUpDraft = "\u4fee\u6539\u540e\u7684\u8ddf\u8fdb\u6d88\u606f"))
        assertEquals(expected, reopened.state.value.single())
        storage.failWrite = true
        assertEquals(CallHistory.Result.WRITE_FAILED, reopened.saveFollowUpDraft(original.id, "\u4e0d\u80fd\u4e22\u6389\u65e7\u8349\u7a3f"))
        assertEquals(expected, reopened.state.value.single())
        storage.failWrite = false
        reopened.delete(original.id)
        assertEquals(CallHistory.Result.NOT_FOUND, reopened.saveFollowUpDraft(original.id, "\u4e0d\u590d\u6d3b\u5df2\u5220\u9664\u7684\u901a\u8bdd"))
    }

    @Test fun manuallyWrittenDraftPreservesLegacySummaryAndHandlingState() = runBlocking {
        val original = record(1).copy(handled = true, summaryStatus = SummaryStatus.READY,
            summary = CallSummary(purpose = "\u786e\u8ba4\u5e8a\u57ab\u5c3a\u5bf8", actions = listOf(CallFollowUp("\u8865\u5145\u5c3a\u5bf8"))))
        val storage = MemoryStorage(listOf(original))
        val history = CallHistory(storage)
        assertEquals(CallHistory.Result.SAVED, history.saveFollowUpDraft(original.id, "\u8bf7\u8865\u5145\u5e8a\u57ab\u5c3a\u5bf8\u3002"))
        val reopened = CallHistory(storage).also { it.load() }
        assertEquals(original.copy(summary = original.summary!!.copy(followUpDraft = "\u8bf7\u8865\u5145\u5e8a\u57ab\u5c3a\u5bf8\u3002")),
            reopened.state.value.single())
    }

    @Test fun oldSummaryDecodesWithoutDraft() {
        val summary = Json.decodeFromString<CallSummary>("""{"purpose":"\u8be2\u4ef7","actions":[]}""")
        assertNull(summary.followUpDraft)
    }

    @Test fun cancelledSummaryRetryRestoresFailedStatus() = runBlocking {
        val original = record(1).copy(summaryStatus = SummaryStatus.FAILED)
        val storage = MemoryStorage(listOf(original))
        val history = CallHistory(storage)
        val entered = CompletableDeferred<Unit>()
        val retry = launch {
            history.retryFailedSummary(original.id) {
                entered.complete(Unit)
                awaitCancellation()
            }
        }
        entered.await()
        assertEquals(SummaryStatus.PENDING, history.state.value.single().summaryStatus)
        retry.cancelAndJoin()
        assertEquals(original, history.state.value.single())
        assertEquals(listOf(original), storage.records)
    }

    @Test fun cancellationDoesNotReplaceAnAlreadySavedSummary() = runBlocking {
        val original = record(1).copy(summaryStatus = SummaryStatus.FAILED)
        val history = CallHistory(MemoryStorage(listOf(original)))
        val summary = CallSummary(purpose = "\u8be2\u95ee\u8425\u4e1a\u65f6\u95f4")
        val entered = CompletableDeferred<Unit>()
        val retry = launch {
            history.retryFailedSummary(original.id) {
                history.setSummary(original.id, summary, SummaryStatus.READY)
                entered.complete(Unit)
                awaitCancellation()
            }
        }
        entered.await()
        retry.cancelAndJoin()
        assertEquals(original.copy(summary = summary, summaryStatus = SummaryStatus.READY), history.state.value.single())
    }

    @Test fun outgoingTaskRoundTripsWithoutClaimingCompletionOrReusingItOnTheNextCall() = runBlocking {
        val task = CallTaskBrief("\u95ee\u6e05\u670d\u52a1\u65f6\u95f4", listOf("\u5468\u672b\u5f00\u95e8\u5417\uff1f"), "\u95e8\u5e97", "\u4e0d\u9884\u7ea6").validatedSnapshot()
        val report = CallAudioReport(3, 3, CallAudioReport.Turn.TRANSCRIPT_RECEIVED, 2880, 1920, 1920,
            inputFramesAfterLastReply = 50, inputSignalFramesAfterLastReply = 20, recognitionFailures = 1)
        val attempted = record(1).copy(direction = CallDirection.OUTGOING, result = "\u901a\u8bdd\u5df2\u7ed3\u675f", task = task, audioReport = report)
        val decoded = Json.decodeFromString<CallRecord>(Json.encodeToString(attempted))
        assertEquals(task, decoded.task)
        assertEquals(report, decoded.audioReport)
        assertEquals("\u901a\u8bdd\u5df2\u7ed3\u675f", decoded.result)
        assertFalse(decoded.handled)
        assertFalse(decoded.toString().contains(task.goal))

        val storage = MemoryStorage(listOf(decoded))
        val next = record(2).copy(direction = CallDirection.OUTGOING)
        val history = CallHistory(storage)
        assertEquals(CallHistory.Result.SAVED, history.append(next))
        val reopened = CallHistory(storage)
        reopened.load()
        assertNull(reopened.state.value.first().task)
        assertNull(reopened.state.value.first().audioReport)
        assertEquals(task, reopened.state.value.last().task)
    }
}
