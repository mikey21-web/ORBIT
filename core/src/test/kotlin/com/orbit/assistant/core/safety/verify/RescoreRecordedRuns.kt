package com.orbit.assistant.core.safety.verify

import com.orbit.assistant.core.run.record.RunEvent
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.ZoneId

/**
 * \u79bb\u7ebf\u91cd\u7b97:\u7528\u73b0\u5728\u7684 [Grounding] \u91cd\u65b0\u6838\u5bf9\u5f55\u4e0b\u6765\u7684\u8fd0\u884c(\u4e0d\u8c03\u6a21\u578b)\u3002\u6ca1\u8bbe\u76ee\u5f55\u65f6\u8df3\u8fc7\u3002
 *
 *   ORBIT_RESCORE_DIR=/path/to/runs ./gradlew :core:test --tests '*RescoreRecordedRuns*' --rerun
 *
 * \u9012\u5f52\u627e\u76ee\u5f55\u4e0b\u6240\u6709 events.jsonl;\u6bcf\u6b21\u6838\u67e5(verifier \u4e8b\u4ef6)\u6309 [RecordedVerifications] \u914d\u4e0a\u5b83\u6838\u7684\u90a3\u6b21 finish(\u4e0d\u8bba\u5148\u540e)\u53d6\u56de\u7b54,
 * \u8bc1\u636e\u7528\u6838\u67e5\u4e4b\u524d\u7684\u5168\u90e8\u8bfb\u5c4f\u6587\u5b57\u548c\u5de5\u5177\u7ed3\u679c\u91cc\u7684\u5168\u90e8\u5b57\u7b26\u4e32(\u4e0d\u542b\u90a3\u6b21 finish \u81ea\u5df1\u7684),\u76f8\u5bf9\u65e5\u671f\u6309\u90a3\u6b21\u6838\u67e5\u7684\u65f6\u523b\u6362\u7b97(\u65f6\u533a\u53d6
 * ORBIT_RESCORE_ZONE,\u6ca1\u8bbe\u7528\u672c\u673a\u7684)\u3002\u7ed3\u679c\u5199\u5230 <\u76ee\u5f55>/rescore.tsv:\u8fd0\u884c\u3001\u5f53\u65f6\u7684\u7ed3\u8bba\u4e0e\u7406\u7531\u3001\u73b0\u5728\u7684\u515c\u5e95\u7ed3\u8bba\u3001\u627e\u4e0d\u5230\u7684\u4e8b\u5b9e\u3002
 */
class RescoreRecordedRuns {
    @Test fun rescore() {
        val dir = (System.getenv("ORBIT_RESCORE_DIR") ?: System.getProperty("orbit.rescore.dir"))?.let(::File)
        assumeTrue("ORBIT_RESCORE_DIR not set", dir != null && dir.isDirectory)
        val zone = System.getenv("ORBIT_RESCORE_ZONE")?.let(ZoneId::of) ?: ZoneId.systemDefault()
        val rows = mutableListOf("run\tthen\tthen_reason\tnow\tnot_found")
        dir!!.walk().filter { it.name == "events.jsonl" }.sorted().forEach { f ->
            val events = f.readLines().mapNotNull { runCatching { RunEvent.decode(it) }.getOrNull() }
            val goal = events.filterIsInstance<RunEvent.TaskStarted>().firstOrNull()?.goal.orEmpty()
            for ((i, fi) in RecordedVerifications.pairs(events)) {
                val e = events[i] as RunEvent.Verifier
                val answer = RecordedVerifications.answer(events, fi) ?: continue
                val g = Grounding.check(goal, answer, RecordedVerifications.sources(events, i, fi),
                    java.time.Instant.ofEpochMilli(e.atMs).atZone(zone).toLocalDate())
                val now = when (g.found) { true -> "found"; false -> "not_found"; null -> "nothing_checkable" }
                val thenReason = RecordedVerifications.arg(e.detailJson, "reason").orEmpty()
                rows += listOf(f.parentFile.name, e.verdict, thenReason, now, g.unmatched.joinToString(" | ") { "${it.kind}:${it.text}" })
                    .joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ') }
            }
        }
        File(dir, "rescore.tsv").writeText(rows.joinToString("\n") + "\n")
        println(rows.joinToString("\n"))
    }
}
