package com.orbit.assistant.core.device.adb

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket

class LocalPortScanTest {
    @Test
    fun parsesTheSystemPortRangeOrFallsBack() {
        assertEquals(32768..60999, LocalPortScan.parseRange("32768\t60999\n"))
        assertEquals(40000..40000, LocalPortScan.parseRange(" 40000 40000 "))
        val fallback = LocalPortScan.FALLBACK_RANGE
        assertEquals(30000..65535, fallback)
        for (bad in listOf(null, "", "abc", "32768", "1 2 3", "60999 32768", "80 9000", "32768 70000")) {
            assertEquals(bad, fallback, LocalPortScan.parseRange(bad))
        }
    }

    /** \u6bcf\u6b21\u626b\u63cf\u3001\u6838\u5bf9\u90fd\u8ba9\u5047\u65f6\u949f\u5f80\u524d\u8d70:\u7528\u5b8c\u9884\u7b97\u5c31\u505c,\u4e0d\u626b\u4e0b\u4e00\u4e2a\u5730\u5740\u3001\u4e0d\u6838\u5bf9\u5269\u4e0b\u7684\u7aef\u53e3\u3002 */
    private class SlowScanner(val clock: LongArray, val sweepMs: Long, val probeMs: Long, val open: List<Int>) : LocalPortScanner {
        val swept = mutableListOf<String>()
        val probed = mutableListOf<Int>()
        val ranges = mutableListOf<IntRange>()
        var skip: Set<Int> = emptySet()
        override suspend fun openPorts(host: String, ports: IntRange, skip: Set<Int>, budgetMs: Long): List<Int> {
            if (swept.lastOrNull() != host) swept += host
            ranges += ports
            this.skip = skip
            clock[0] += minOf(sweepMs, budgetMs)
            return open.filter { it in ports && it !in skip }
        }
        override fun speaksAdbTls(host: String, port: Int, timeoutMs: Int): Boolean {
            probed += port
            clock[0] += probeMs
            return false
        }
    }

    @Test
    fun timeCapStopsProbingAndSkipsTheNextHost() = runTest {
        val clock = longArrayOf(0)
        val scanner = SlowScanner(clock, sweepMs = 6_000, probeMs = 1_500, open = listOf(40001, 40002, 40003, 40004, 40005))
        val scan = LocalPortScan(scanner, { listOf("127.0.0.1", "192.0.2.10") }, range = { 40000..40005 }, budgetMs = 10_000, now = { clock[0] })
        val r = scan.scan(emptySet())
        assertEquals(listOf("127.0.0.1"), scanner.swept)
        // 6 s \u626b\u63cf + 3 \u6b21 1.5 s \u6838\u5bf9\u5c31\u5230 10.5 s,\u5269\u4e0b\u7684\u4e0d\u518d\u6838\u5bf9
        assertEquals(listOf(40001, 40002, 40003), scanner.probed)
        assertEquals(ScanResult(emptyList(), open = 5, adb = 0), r)
        assertTrue(clock[0] <= 10_500)
    }

    @Test
    fun bothHostsScannedWithinBudgetWhenNothingAnswers() = runTest {
        val clock = longArrayOf(0)
        val scanner = SlowScanner(clock, sweepMs = 2_000, probeMs = 10, open = listOf(40001))
        val r = LocalPortScan(scanner, { listOf("127.0.0.1", "192.0.2.10", "127.0.0.1") }, range = { 40000..40005 }, now = { clock[0] }).scan(emptySet())
        assertEquals(listOf("127.0.0.1", "192.0.2.10"), scanner.swept)
        assertEquals(2, r.open)
        assertEquals(0, r.adb)
    }

    @Test
    fun usesTheGivenRangeAndSkipsTriedAndOwnPorts() = runTest {
        val clock = longArrayOf(0)
        val scanner = SlowScanner(clock, sweepMs = 1, probeMs = 1, open = listOf(40001, 40002, 40003))
        val scan = LocalPortScan(scanner, { listOf("127.0.0.1") }, range = { 32768..60999 }, ownPorts = { setOf(40002) }, now = { clock[0] })
        scan.scan(setOf(40001))
        // \u5206\u6bb5\u626b,\u5404\u6bb5\u9996\u5c3e\u76f8\u63a5\u3001\u4e0d\u91cd\u4e0d\u6f0f,\u6b63\u597d\u76d6\u4f4f\u7ed9\u5b9a\u7684\u8303\u56f4
        assertEquals((32768..60999).toList(), scanner.ranges.flatMap { it.toList() })
        assertTrue(scanner.ranges.all { it.count() <= LocalPortScan.PORT_BATCH_SIZE })
        assertEquals(setOf(40001, 40002), scanner.skip)
        assertEquals(listOf(40003), scanner.probed)
    }

    /** \u626b\u5f97\u6162\u65f6\u4e00\u53e3\u6c14\u626b\u5b8c\u6574\u6bb5\u4f1a\u628a\u9884\u7b97\u82b1\u5149:\u65e9\u5c31\u5f00\u7740\u7684 adbd \u8981\u5728\u626b\u5b8c\u5b83\u90a3\u4e00\u6bb5\u540e\u9a6c\u4e0a\u6838\u5bf9,\u4e0d\u7b49\u540e\u9762\u7684\u6bb5\u3002 */
    @Test
    fun anEarlyAdbdIsVerifiedBeforeTheWholeRangeUsesTheBudget() = runTest {
        var now = 0L
        val verified = mutableListOf<Int>()
        val scanner = object : LocalPortScanner {
            // \u6bcf\u626b\u4e00\u4e2a\u7aef\u53e3\u82b1 1 ms,\u9884\u7b97\u7528\u5b8c\u5c31\u505c
            override suspend fun openPorts(host: String, ports: IntRange, skip: Set<Int>, budgetMs: Long): List<Int> {
                val scanned = minOf(ports.count().toLong(), budgetMs).toInt()
                now += scanned
                return listOf(44339).filter { it in ports.first until ports.first + scanned && it !in skip }
            }
            override fun speaksAdbTls(host: String, port: Int, timeoutMs: Int): Boolean {
                verified += port
                now += 50
                return port == 44339
            }
        }
        val r = LocalPortScan(scanner, { listOf("127.0.0.1") }, range = { 40000..60000 }, budgetMs = 10_000, now = { now })
            .scan(emptySet())
        assertEquals(listOf(44339), verified)
        assertEquals(listOf(AdbEndpoint("127.0.0.1", 44339)), r.endpoints)
        assertTrue(now <= 10_000)
    }

    /** \u4e00\u6bb5\u91cc\u6838\u5bf9\u51fa adbd \u5c31\u505c:\u4e0d\u626b\u540e\u9762\u7684\u6bb5,\u4e5f\u4e0d\u626b\u4e0b\u4e00\u4e2a\u5730\u5740\u3002 */
    @Test
    fun scanningStopsAfterTheBatchThatFindsAdbd() = runTest {
        val swept = mutableListOf<IntRange>()
        val scanner = object : LocalPortScanner {
            override suspend fun openPorts(host: String, ports: IntRange, skip: Set<Int>, budgetMs: Long): List<Int> {
                swept += ports
                return listOf(40500, 41500, 50000).filter { it in ports }
            }
            override fun speaksAdbTls(host: String, port: Int, timeoutMs: Int) = port != 50000
        }
        val r = LocalPortScan(scanner, { listOf("127.0.0.1", "192.0.2.10") }, range = { 40000..60000 }).scan(emptySet())
        assertEquals(listOf(40000..41023), swept)
        assertEquals(listOf(AdbEndpoint("127.0.0.1", 40500)), r.endpoints)
        assertEquals(ScanResult(listOf(AdbEndpoint("127.0.0.1", 40500)), open = 1, adb = 1), r)
    }

    /** \u7aef\u53e3\u4e00\u76f4\u626b\u4e0d\u5b8c\u4e5f\u6709\u754c:\u9884\u7b97\u7528\u5b8c\u5c31\u505c,\u4e0d\u518d\u5f00\u65b0\u7684\u4e00\u6bb5\u3002 */
    @Test
    fun batchesStopWhenTheBudgetRunsOut() = runTest {
        val clock = longArrayOf(0)
        val scanner = SlowScanner(clock, sweepMs = 3_000, probeMs = 1, open = emptyList())
        val r = LocalPortScan(scanner, { listOf("127.0.0.1", "192.0.2.10") }, range = { 30000..65535 }, budgetMs = 10_000, now = { clock[0] })
            .scan(emptySet())
        assertEquals(4, scanner.ranges.size)
        assertEquals(listOf("127.0.0.1"), scanner.swept)
        assertEquals(ScanResult(emptyList(), 0, 0), r)
        assertEquals(10_000, clock[0])
    }

    @Test
    fun theLastPortOfTheRangeIsScannedWithoutOverflow() = runTest {
        val clock = longArrayOf(0)
        val scanner = SlowScanner(clock, sweepMs = 1, probeMs = 1, open = listOf(65535))
        LocalPortScan(scanner, { listOf("127.0.0.1") }, range = { 65000..65535 }, now = { clock[0] }).scan(emptySet())
        assertEquals(listOf(65000..65535), scanner.ranges)
        assertEquals(listOf(65535), scanner.probed)
    }

    @Test
    fun ownListeningPortsAreTracked() {
        OwnListeningPorts.add(45678)
        assertTrue(45678 in OwnListeningPorts.snapshot())
        OwnListeningPorts.remove(45678)
        assertFalse(45678 in OwnListeningPorts.snapshot())
    }

    /** \u771f socket:\u5728\u4e00\u5c0f\u6bb5\u7aef\u53e3\u91cc\u626b\u51fa\u5047 adbd \u548c\u4e00\u4e2a\u4e0d\u8bf4 adb \u7684\u670d\u52a1,\u53ea\u6709 adbd \u56de STLS\u3002 */
    @Test
    fun nioScannerFindsOpenPortsAndOnlyAdbdAnswersStls() = runBlocking {
        FakeAdbd(emptyList()).use { adbd ->
            ServerSocket(0, 4, InetAddress.getLoopbackAddress()).use { other ->
                val scanner = NioPortScanner()
                val lo = minOf(adbd.port, other.localPort)
                val hi = maxOf(adbd.port, other.localPort)
                // \u8303\u56f4\u592a\u5927\u65f6\u53ea\u626b\u4e24\u4e2a\u7aef\u53e3\u9644\u8fd1
                val ports = if (hi - lo > 2_000) listOf(lo..lo, hi..hi) else listOf(lo..hi)
                val open = ports.flatMap { scanner.openPorts("127.0.0.1", it, emptySet(), 5_000) }
                assertTrue(open.toString(), adbd.port in open && other.localPort in open)
                assertTrue(scanner.speaksAdbTls("127.0.0.1", adbd.port, 1_000))
                assertFalse(scanner.speaksAdbTls("127.0.0.1", other.localPort, 300))
                assertTrue(scanner.openPorts("127.0.0.1", adbd.port..adbd.port, setOf(adbd.port), 1_000).isEmpty())
            }
        }
    }

    @Test
    fun nioScannerRejectsNonLocalHostsInsteadOfResolvingOrConnecting() = runBlocking {
        val scanner = NioPortScanner()
        for (host in listOf("127.evil.com", "127.0.0.1.example.com", "192.0.2.1")) {
            assertTrue(host, scanner.openPorts(host, 40000..40001, emptySet(), 50).isEmpty())
            assertFalse(host, scanner.speaksAdbTls(host, 40000, 50))
        }
    }
}
