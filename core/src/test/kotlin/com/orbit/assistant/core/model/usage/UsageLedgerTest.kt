package com.orbit.assistant.core.model.usage

import com.orbit.assistant.core.model.Usage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.time.Instant
import java.time.ZoneId
import java.util.TimeZone

class UsageLedgerTest {
    @get:Rule val tmp = TemporaryFolder()

    private val hour = UsageLedger.HOUR_MS
    private var clock = 1_000 * hour + 123
    private val file get() = File(tmp.root, "usage/usage.json")
    // \u5199\u51fa\u4e0d\u9760\u540e\u53f0\u5b9a\u65f6:\u6d4b\u8bd5\u91cc\u76f4\u63a5\u8c03 flush
    private fun ledger() = UsageLedger(file, now = { clock }, flushDelayMs = 60_000)

    private val main = UsageSource("p1", "\u670d\u52a1\u5546\u7532", "m1", UsagePurpose.Main)
    private val light = UsageSource("p1", "\u670d\u52a1\u5546\u7532", "m1", UsagePurpose.Light)
    private val other = UsageSource("p2", "\u670d\u52a1\u5546\u4e59", "m9", UsagePurpose.Vision)

    private fun UsageLedger.row(h: Long, s: UsageSource): UsageCounts? =
        snapshot().rows.firstOrNull { it.hour == h && it.key == UsageKey(s.providerId, s.model, s.purpose) }?.counts

    @Test fun sameHourAndKeyAddsUp() {
        val l = ledger()
        l.record(main, Usage(100, 10, 40))
        l.record(main, Usage(50, 5))
        l.record(main, null)
        assertEquals(UsageCounts(150, 15, 40, calls = 3, callsWithoutUsage = 1), l.row(1000, main))
    }

    @Test fun compatibilityRetriesCountAttemptsWithoutDuplicatingFinalUsage() {
        val l = ledger()
        l.record(main, Usage(100, 10, 40), httpAttempts = 2)
        l.record(main, null, httpAttempts = 0)
        assertEquals(UsageCounts(100, 10, 40, calls = 2, callsWithoutUsage = 1), l.row(1000, main))
    }

    @Test fun localFailureWithoutHttpDoesNotCreateAnEmptyUsageRow() {
        val l = ledger()
        l.record(main, null, httpAttempts = 0)
        assertTrue(l.snapshot().rows.isEmpty())
    }

    @Test fun differentPurposeHourOrProviderAreSeparateCells() {
        val l = ledger()
        l.record(main, Usage(1, 1))
        l.record(light, Usage(2, 2))
        l.record(other, Usage(3, 3))
        clock += hour
        l.record(main, Usage(4, 4))
        assertEquals(4, l.snapshot().rows.size)
        assertEquals(UsageCounts(2, 2, 0, 1, 0), l.row(1000, light))
        assertEquals(UsageCounts(4, 4, 0, 1, 0), l.row(1001, main))
        assertEquals(mapOf("p1" to "\u670d\u52a1\u5546\u7532", "p2" to "\u670d\u52a1\u5546\u4e59"), l.snapshot().providerNames)
    }

    @Test fun providerBudgetTotalsAllModelsAndPurposesOnTheLocalCalendarDay() {
        val utc = ZoneId.of("UTC")
        clock = Instant.parse("2026-11-09T12:00:00Z").toEpochMilli()
        val l = UsageLedger(file, now = { clock }, zone = { utc })
        l.record(main, Usage(100, 20, cachedInputTokens = 60))
        l.record(light.copy(model = "m2"), Usage(50, 5))
        l.record(other, Usage(999, 999))
        assertEquals("\u540c\u4e00\u5bb6\u8de8\u6a21\u578b\u3001\u8de8\u7528\u9014\u76f8\u52a0\uff0c\u7f13\u5b58\u8f93\u5165\u4e0d\u91cd\u590d\u8ba1", 175L, l.providerTokensToday("p1"))
        assertEquals(1_998L, l.providerTokensToday("p2"))
        assertEquals(0L, l.providerTokensToday("missing"))

        clock = Instant.parse("2026-11-09T23:59:59Z").toEpochMilli()
        assertEquals(175L, l.providerTokensToday("p1"))
        clock = Instant.parse("2026-11-10T00:00:00Z").toEpochMilli()
        assertEquals("\u672c\u5730\u65e5\u671f\u53d8\u66f4\u540e\u91cd\u65b0\u8ba1\u6570", 0L, l.providerTokensToday("p1"))
        l.record(light, Usage(7, 3))
        assertEquals(10L, l.providerTokensToday("p1"))
    }

    @Test fun proactiveUsageIsLeftOutOfProviderBudgetAndSummedAcrossProvidersOnTheLocalDay() {
        val zone = ZoneId.of("Asia/Shanghai")
        // \u672c\u5730 2026-11-10 23:30
        clock = Instant.parse("2026-11-10T15:30:00Z").toEpochMilli()
        val l = UsageLedger(file, now = { clock }, zone = { zone }, flushDelayMs = 60_000)
        l.record(main, Usage(100, 20))
        l.record(main.copy(purpose = UsagePurpose.Proactive), Usage(40, 2))
        l.record(other.copy(purpose = UsagePurpose.Proactive), Usage(7, 1))
        assertEquals("\u4e3b\u52a8\u80fd\u529b\u4e0d\u5360\u670d\u52a1\u5546\u7684\u6bcf\u65e5\u9884\u7b97", 120L, l.providerTokensToday("p1"))
        assertEquals(0L, l.providerTokensToday("p2"))
        assertEquals("\u5404\u670d\u52a1\u5546\u5408\u8ba1", 50L, l.proactiveTokensToday())
        assertEquals("\u7edf\u8ba1\u91cc\u7167\u6837\u7b97\u8fdb\u53bb", 170L, l.snapshot().rows.sumOf { it.counts.input + it.counts.output })

        // \u672c\u5730\u96f6\u70b9\u540e\u91cd\u65b0\u8ba1\u6570
        clock = Instant.parse("2026-11-10T16:00:00Z").toEpochMilli()
        assertEquals(0L, l.proactiveTokensToday())
        l.record(main.copy(purpose = UsagePurpose.Proactive), Usage(5, 5))
        assertEquals(10L, l.proactiveTokensToday())
        assertEquals(0L, l.providerTokensToday("p1"))

        l.flush()
        val reopened = UsageLedger(file, now = { clock }, zone = { zone })
        assertEquals("\u7528\u9014\u5199\u8fdb\u6587\u4ef6\u3001\u8bfb\u56de\u6765\u8fd8\u662f\u4e3b\u52a8\u80fd\u529b", 10L, reopened.proactiveTokensToday())
        assertEquals(0L, reopened.providerTokensToday("p1"))
    }

    @Test fun proactivePurposeKeyRoundTripsAndUnknownKeysStayOther() {
        assertEquals(UsagePurpose.Proactive, UsagePurpose.of(UsagePurpose.Proactive.key))
        assertEquals("proactive", UsagePurpose.Proactive.key)
        assertEquals(UsagePurpose.Other, UsagePurpose.of("from-a-later-version"))
    }

    @Test fun versionMovesOnEveryRecord() {
        val l = ledger()
        val v = l.version.value
        l.record(main, null)
        l.record(main, null)
        assertEquals(v + 2, l.version.value)
    }

    @Test fun localMidnightSplitsAnHourForTheBudgetButNotForTheChart() {
        val zone = ZoneId.of("Asia/Kolkata")
        clock = Instant.parse("2026-11-10T18:25:00Z").toEpochMilli()
        val l = UsageLedger(file, now = { clock }, zone = { zone }, flushDelayMs = 60_000)
        l.record(main, Usage(100, 10))
        clock = Instant.parse("2026-11-10T18:40:00Z").toEpochMilli()
        assertEquals(0L, l.providerTokensToday("p1"))
        l.record(main, Usage(10_000, 10))
        assertEquals(10_010L, l.providerTokensToday("p1"))
        assertEquals(10_120L, l.snapshot().rows.single().counts.let { it.input + it.output })
        l.flush()
        val reopened = UsageLedger(file, now = { clock }, zone = { zone })
        assertEquals(10_010L, reopened.providerTokensToday("p1"))
        assertEquals(l.snapshot().rows, reopened.snapshot().rows)
    }

    @Test fun dailyBudgetFollowsTheTimeZoneChangedWhileRunning() {
        // \u8fdb\u7a0b\u6ca1\u9000\u51fa\u65f6\u624b\u673a\u6539\u4e86\u65f6\u533a(\u7cfb\u7edf\u4f1a\u6539\u8fdb\u7a0b\u7684\u9ed8\u8ba4\u65f6\u533a):\u300c\u4eca\u5929\u300d\u548c\u62c6\u683c\u90fd\u6309\u6539\u8fc7\u4e4b\u540e\u7684\u65f6\u533a\u7b97,\u4e0d\u6309\u5efa\u8d26\u672c\u65f6\u7684
        val before = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"))
            clock = Instant.parse("2026-11-10T15:30:00Z").toEpochMilli()
            val l = ledger()
            l.record(main, Usage(100, 10))
            clock = Instant.parse("2026-11-10T17:00:00Z").toEpochMilli()
            assertEquals("\u4e0a\u6d77\u5df2\u8fc7\u5348\u591c", 0L, l.providerTokensToday("p1"))
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"))
            assertEquals("\u52a0\u5c14\u5404\u7b54\u8fd8\u662f 11 \u6708 10 \u65e5,15:30Z \u90a3\u7b14\u7b97\u4eca\u5929", 110L, l.providerTokensToday("p1"))
            clock = Instant.parse("2026-11-10T18:25:00Z").toEpochMilli()
            l.record(main, Usage(1_000, 0))
            clock = Instant.parse("2026-11-10T18:40:00Z").toEpochMilli()
            l.record(main, Usage(5, 5))
            assertEquals("\u8fd9\u4e2a\u6574\u70b9\u6309\u52a0\u5c14\u5404\u7b54\u7684\u5348\u591c 18:30Z \u62c6\u5f00", 10L, l.providerTokensToday("p1"))
        } finally {
            TimeZone.setDefault(before)
        }
    }

    @Test fun persistsAcrossInstances() {
        val l = ledger()
        l.record(main, Usage(100, 10, 40))
        l.record(other, null)
        clock += hour
        l.record(light, Usage(7, 3))
        l.flush()
        val back = ledger()
        assertEquals(l.snapshot().rows.toSet(), back.snapshot().rows.toSet())
        assertEquals(l.snapshot().providerNames, back.snapshot().providerNames)
        assertTrue("\u4e34\u65f6\u6587\u4ef6\u4e0d\u7559\u4e0b", !File(file.parentFile, file.name + ".tmp").exists())
    }

    @Test fun flushWritesInBackgroundAfterTheDelay() {
        val l = UsageLedger(file, now = { clock }, flushDelayMs = 10)
        l.record(main, Usage(1, 2))
        val deadline = System.currentTimeMillis() + 5_000
        while (!file.isFile && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertEquals(UsageCounts(1, 2, 0, 1, 0), UsageLedger(file, now = { clock }).row(1000, main))
    }

    @Test fun prunesOlderThanKeepDays() {
        val l = UsageLedger(file, now = { clock }, flushDelayMs = 60_000, keepDays = 2)
        l.record(main, Usage(1, 1))
        clock += 49 * hour
        l.record(main, Usage(2, 2))
        l.flush()
        assertEquals("\u5199\u51fa\u65f6\u4e22\u6389\u4e24\u5929\u4ee5\u524d\u7684", listOf(1049L), l.snapshot().rows.map { it.hour })
        clock += 49 * hour
        val back = UsageLedger(file, now = { clock }, keepDays = 2)
        assertTrue("\u8bfb\u5165\u65f6\u4e5f\u4e22", back.snapshot().rows.isEmpty())
    }

    @Test fun corruptFileStartsEmpty() {
        file.parentFile.mkdirs()
        file.writeText("{not json")
        val l = ledger()
        assertTrue(l.snapshot().rows.isEmpty())
        l.record(main, Usage(1, 1))
        l.flush()
        assertEquals(1, ledger().snapshot().rows.size)
    }

    @Test fun concurrentRecordsAreAllCounted() {
        val l = ledger()
        val threads = 8
        val each = 2_000
        val pool = Executors.newFixedThreadPool(threads)
        val start = CountDownLatch(1)
        val done = CountDownLatch(threads)
        repeat(threads) { t ->
            pool.execute {
                start.await()
                repeat(each) { i ->
                    l.record(if (t % 2 == 0) main else light, if (i % 4 == 0) null else Usage(10, 1, 2))
                    if (i % 500 == 0) l.flush()
                }
                done.countDown()
            }
        }
        start.countDown()
        assertTrue(done.await(30, TimeUnit.SECONDS))
        pool.shutdown()
        val rows = l.snapshot().rows
        assertEquals(threads * each.toLong(), rows.sumOf { it.counts.calls })
        assertEquals(threads * each / 4L, rows.sumOf { it.counts.callsWithoutUsage })
        assertEquals(threads * each * 3 / 4 * 10L, rows.sumOf { it.counts.input })
        l.flush()
        assertEquals(rows.toSet(), ledger().snapshot().rows.toSet())
    }
}
