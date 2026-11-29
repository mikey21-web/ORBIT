package com.orbit.assistant.record

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.orbit.assistant.core.run.record.Redactor
import com.orbit.assistant.core.run.record.RunMetrics
import com.orbit.assistant.core.run.record.RunMetricsStore
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.run.record.RunRecords
import com.orbit.assistant.core.run.record.RunSink
import com.orbit.assistant.core.run.record.RunSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

private const val TAG = "RunStore"
private const val MAX_WIDTH = 720
private const val JPEG_QUALITY = 70

/**
 * \u8fd0\u884c\u8bb0\u5f55\u843d\u76d8:`files/runs/<yyyyMMdd-HHmmss>-<6\u4f4d>/` \u4e0b run.json(\u6982\u8981)\u3001events.jsonl(\u4e00\u884c\u4e00\u4e2a\u4e8b\u4ef6)\u3001
 * screens/NNNN.jpg(\u8bfb\u5c4f\u753b\u9762)\u3002\u53ea\u4fdd\u7559\u6700\u8fd1 [keep] \u6b21\u3002\u5199\u76d8\u51fa\u9519\u53ea\u8bb0\u65e5\u5fd7,\u4e0d\u5f71\u54cd\u4efb\u52a1\u3002
 * \u6bcf\u6b21\u8fd0\u884c\u7684\u5c0f\u7ed3([RunMetrics])\u53e6\u5b58\u5728 `files/run-metrics.jsonl`([metrics]),\u4e0d\u968f\u8bb0\u5f55\u6e05\u7406\u3002
 */
class RunStore internal constructor(
    filesDir: File,
    private val externalDir: () -> File?,
    private val keep: Int,
    private val clock: () -> Long,
    private val encode: (ByteArray) -> ByteArray?,
) {
    constructor(context: Context, keep: Int = 30) : this(
        context.applicationContext.filesDir,
        { context.applicationContext.getExternalFilesDir(null) },
        keep,
        System::currentTimeMillis,
        ::toJpeg,
    )

    init { require(keep > 0) { "keep must be positive" } }

    private val root = File(filesDir, "runs")

    /** \u6bcf\u6b21\u8fd0\u884c\u7684\u5c0f\u7ed3;\u8fd0\u884c\u8bb0\u5f55\u5173\u4e0a\u65f6\u7531\u5199\u7ebf\u7a0b\u8bb0\u4e00\u4efd(\u89c1 [RunHandle])\u3002 */
    val metrics = RunMetricsStore(File(filesDir, RunMetricsStore.FILE_NAME))

    fun open(goal: String): RunHandle {
        val start = clock()
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(start))
        val suffix = (1..6).map { ALPHABET[Random.nextInt(ALPHABET.length)] }.joinToString("")
        val id = "$stamp-$suffix"
        val dir = File(root, id)
        dir.mkdirs()
        val handle = RunHandle(id, dir, RunSummary(id = id, goal = Redactor.text(goal), startedAtMs = start), encode, metrics::append)
        prune()
        return handle
    }

    /** \u65b0\u7684\u5728\u524d\u3002 */
    fun list(): List<RunSummary> = runDirs().reversed().mapNotNull { d ->
        runCatching { RunEvent.json.decodeFromString(RunSummary.serializer(), File(d, RUN_JSON).readText()) }.getOrNull()
    }

    /** \u4e00\u6b21\u8fd0\u884c\u7684\u6982\u8981;\u8bb0\u5f55\u5df2\u88ab\u6e05\u6389\u6216\u8bfb\u4e0d\u51fa\u4e3a null\u3002 */
    fun summary(runId: String): RunSummary? = dirOf(runId)?.let { d ->
        runCatching { RunEvent.json.decodeFromString(RunSummary.serializer(), File(d, RUN_JSON).readText()) }.getOrNull()
    }

    /** \u53ea\u8bfb\u5730\u4ea4\u7ed9\u6838\u5fc3(\u67e5\u8fd9\u4e2a\u5bf9\u8bdd\u4e4b\u524d\u51e0\u8f6e\u7684\u8bb0\u5f55,\u89c1 history_read);\u5728 IO \u7ebf\u7a0b\u4e0a\u8bfb\u3002 */
    fun reader(): RunRecords = object : RunRecords {
        override suspend fun summary(runId: String) = withContext(Dispatchers.IO) { this@RunStore.summary(runId) }
        override suspend fun events(runId: String) = withContext(Dispatchers.IO) { this@RunStore.events(runId) }
    }

    fun events(runId: String): List<RunEvent> {
        val f = File(dirOf(runId) ?: return emptyList(), EVENTS)
        if (!f.isFile) return emptyList()
        return f.readLines().filter { it.isNotBlank() }.mapNotNull { runCatching { RunEvent.decode(it) }.getOrNull() }
    }

    /** \u4ece\u5df2\u6709 JSONL \u6309\u539f\u987a\u5e8f\u53d6\u7528\u91cf\u5b57\u6bb5\u3002\u65e7\u8bb0\u5f55\u7684\u7a7a\u503c\u3001\u540c\u4e00\u6b65\u7684\u591a\u6b21\u56de\u590d\u548c\u6ca1\u6709\u6b65\u53f7\u7684\u538b\u7f29\u4e8b\u4ef6\u539f\u6837\u4fdd\u7559\u3002 */
    fun usageLog(runId: String): String {
        val dir = dirOf(runId) ?: throw FileNotFoundException("Run is unavailable")
        return File(dir, EVENTS).useLines { lines ->
            buildString {
                for ((index, line) in lines.withIndex()) {
                    if (line.isBlank()) continue
                    val event = try {
                        RunEvent.json.parseToJsonElement(line) as? JsonObject
                    } catch (_: SerializationException) { null }
                    val type = event?.get("type") as? JsonPrimitive
                    if (event == null || type == null) {
                        // \u8fdb\u7a0b\u4e2d\u65ad\u53ef\u80fd\u7559\u4e0b\u4e00\u884c\u6ca1\u5199\u5b8c\u7684\u8bb0\u5f55\u3002\u6807\u51fa\u7f3a\u53e3\uff0c\u4fdd\u7559\u5176\u4f59\u4e8b\u4ef6\u3002
                        appendLine("""{"type":"unreadable_event","line":${index + 1}}""")
                        continue
                    }
                    val fields = USAGE_FIELDS[type.content] ?: continue
                    val metadata = event.filter { (key, value) ->
                        value is JsonPrimitive && (key == "type" || key == "atMs" || key in fields)
                    }
                    appendLine(JsonObject(metadata).toString())
                }
            }.ifEmpty { throw IOException("No run usage events") }
        }
    }

    /**
     * \u8fd0\u884c\u8bb0\u5f55\u5173\u4e0a\u4e4b\u540e\u8865\u8bb0\u4e00\u4e2a\u4e8b\u4ef6(\u4ea4\u51fa\u56de\u7b54\u540e\u5224\u7684\u7ed3\u5c40):\u8ffd\u52a0\u5230 events.jsonl,\u5e76\u8ba1\u5165 run.json \u7684\u6982\u8981\u3002
     * \u8bb0\u5f55\u5df2\u88ab\u6e05\u6389\u6216\u5199\u76d8\u5931\u8d25\u53ea\u8bb0\u65e5\u5fd7,\u4e0d\u5f71\u54cd\u4efb\u52a1\u3002
     */
    @Synchronized
    fun append(runId: String, e: RunEvent) {
        val dir = dirOf(runId) ?: return
        runCatching {
            File(dir, EVENTS).appendText(RunEvent.encode(e) + "\n")
            val summaryFile = File(dir, RUN_JSON)
            val summary = RunEvent.json.decodeFromString(RunSummary.serializer(), summaryFile.readText()).with(e)
            val tmp = File(dir, "$RUN_JSON.tmp")
            tmp.writeText(RunEvent.json.encodeToString(RunSummary.serializer(), summary))
            if (!tmp.renameTo(summaryFile)) error("rename failed")
            if (e is RunEvent.OutcomeJudged) metrics.update(runId) { it.copy(judged = e.outcome) }
        }.onFailure { runCatching { Log.w(TAG, "could not append to run $runId", it) } }
    }

    fun screen(runId: String, id: Int): File? = dirOf(runId)?.let { File(it, screenPath(id)) }?.takeIf { it.isFile }

    /** \u590d\u5236\u5230\u5916\u90e8\u6587\u4ef6\u76ee\u5f55\u7684 runs/ \u4e0b,\u4fbf\u4e8e\u62c9\u5230\u5f00\u53d1\u673a(\u8c03\u8bd5\u7248\u548c\u8bc4\u6d4b\u7528);\u90a3\u8fb9\u540c\u6837\u53ea\u7559\u6700\u8fd1 [keep] \u6b21\u3002 */
    fun mirrorToExternal(runId: String) {
        val ext = File(externalDir() ?: return, "runs")
        if (copyTo(runId, File(ext, runId))) runCatching { dirsIn(ext).dropLast(keep).forEach { it.deleteRecursively() } }
    }

    /** \u628a\u4e00\u6b21\u8fd0\u884c\u7684\u6574\u4e2a\u76ee\u5f55\u590d\u5236\u5230 [dest](\u8bc4\u6d4b\u628a\u6bcf\u9898\u7684\u8bb0\u5f55\u653e\u5230\u81ea\u5df1\u7684\u7ed3\u679c\u76ee\u5f55\u4e0b)\u3002 */
    fun copyTo(runId: String, dest: File): Boolean {
        val src = dirOf(runId) ?: return false
        return runCatching { src.copyRecursively(dest, overwrite = true) }
            .onFailure { runCatching { Log.w(TAG, "could not copy run $runId", it) } }
            .getOrDefault(false)
    }

    /** \u53ea\u63a5\u53d7\u672c\u76ee\u5f55\u4e0b\u771f\u5b9e\u5b58\u5728\u7684\u8fd0\u884c,\u9632\u6b62\u62fc\u51fa\u522b\u7684\u8def\u5f84\u3002 */
    private fun dirOf(runId: String): File? =
        File(root, runId).takeIf { ID_RE.matches(runId) && it.isDirectory }

    private fun runDirs(): List<File> = dirsIn(root)

    private fun dirsIn(parent: File): List<File> =
        parent.listFiles { f -> f.isDirectory && ID_RE.matches(f.name) }.orEmpty().sortedBy { it.name }

    private fun prune() {
        runDirs().dropLast(keep).forEach { it.deleteRecursively() }
    }

    companion object {
        internal const val RUN_JSON = "run.json"
        internal const val EVENTS = "events.jsonl"
        private val USAGE_FIELDS = mapOf(
            "task_started" to setOf("model"),
            "model_reply" to setOf("step", "model", "role", "tool", "inputTokens", "cachedTokens",
                "outputTokens", "repliedAtMs", "latencyMs", "retryWaitMs"),
            "compressed" to setOf("foldedSteps"),
            "model_calls" to setOf("calls", "httpCalls", "unreported", "httpUnreported", "inputTokens", "cachedTokens", "outputTokens"),
            "task_ended" to setOf("outcome", "kind"),
        )
        private const val ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789"
        private val ID_RE = Regex("""\d{8}-\d{6}-[a-z0-9]{6}""")

        internal fun screenPath(id: Int) = "screens/%04d.jpg".format(Locale.US, id)
    }
}

/**
 * \u4e00\u6b21\u8fd0\u884c\u7684\u8bb0\u5f55;\u4efb\u52a1\u7ed3\u675f\u65f6 [close]\u3002
 * \u5199\u76d8\u548c\u538b\u56fe\u90fd\u5728\u4e00\u4e2a\u4e13\u7528\u7ebf\u7a0b\u4e0a\u505a,[event]/[screen] \u53ea\u5165\u961f\u3001\u4ece\u4e0d\u963b\u585e Agent \u5faa\u73af;\u5c0f\u7ed3([RunMetrics])\u4e5f\u5728\u8fd9\u4e2a\u7ebf\u7a0b\u4e0a\u8fb9\u5199\u8fb9\u7b97,
 * \u5199\u5b8c\u6700\u540e\u4e00\u4e2a\u4e8b\u4ef6\u4ea4\u7ed9 [finished](\u8dd1\u8d77\u6765\u8fc7\u7684\u8fd0\u884c\u624d\u6709);
 * \u753b\u9762\u79ef\u538b\u8d85\u8fc7 [MAX_PENDING_FRAMES] \u5f20\u65f6\u4e22\u6700\u65e7\u7684\u3002[close] \u4f1a\u7b49\u961f\u5217\u5199\u5b8c(\u6700\u591a [CLOSE_WAIT_MS])\u3002
 */
class RunHandle internal constructor(
    val runId: String,
    private val dir: File,
    private var summary: RunSummary,
    private val encode: (ByteArray) -> ByteArray?,
    private val finished: (RunMetrics) -> Unit = {},
) : RunSink, Closeable {
    private val lock = Object()
    private val events = ArrayDeque<RunEvent>()
    private val frames = ArrayDeque<Pair<Int, ByteArray>>()
    private var closing = false
    private var sinceSummary = 0
    private val metrics = RunMetrics.Builder(runId)
    private val writer = Thread(::drain, "orbit-run-$runId").apply { isDaemon = true }

    init {
        writeSummary()
        writer.start()
    }

    override fun event(e: RunEvent) {
        synchronized(lock) {
            if (closing) return
            events.addLast(e)
            lock.notifyAll()
        }
    }

    override fun media(mediaId: Int, png: ByteArray) {
        synchronized(lock) {
            if (closing) return
            if (frames.size >= MAX_PENDING_FRAMES) frames.removeFirst()
            frames.addLast(mediaId to png)
            lock.notifyAll()
        }
    }

    override fun close() {
        synchronized(lock) {
            if (closing) return
            closing = true
            lock.notifyAll()
        }
        writer.join(CLOSE_WAIT_MS)
    }

    private fun drain() {
        while (true) {
            var batch: List<RunEvent> = emptyList()
            var frame: Pair<Int, ByteArray>? = null
            var done = false
            synchronized(lock) {
                while (events.isEmpty() && frames.isEmpty() && !closing) lock.wait()
                if (events.isEmpty() && frames.isEmpty()) {
                    writeSummary()
                    done = true
                } else {
                    batch = events.toList().also { events.clear() }
                    // \u4e8b\u4ef6\u4f18\u5148;\u753b\u9762\u4e00\u6b21\u4e00\u5f20,\u4e2d\u95f4\u56de\u6765\u770b\u6709\u6ca1\u6709\u65b0\u4e8b\u4ef6
                    frame = if (batch.isEmpty()) frames.removeFirstOrNull() else null
                }
            }
            if (done) {
                // \u5c0f\u7ed3\u5728\u9501\u5916\u5199:\u5199\u7684\u662f\u53e6\u4e00\u4e2a\u6587\u4ef6,\u4e0d\u6321\u7740\u522b\u7684\u7ebf\u7a0b
                metrics.build()?.let { m -> safely("metrics") { finished(m) } }
                return
            }
            batch.forEach(::write)
            frame?.let { (id, png) -> writeFrame(id, png) }
        }
    }

    private fun write(e: RunEvent) {
        // \u5148\u8ba1\u5165\u6982\u8981\u518d\u8ffd\u52a0,\u5373\u4f7f\u8ffd\u52a0\u5931\u8d25,\u7ed3\u5c40\u4e5f\u4f1a\u5199\u8fdb run.json
        summary = summary.with(e)
        metrics.add(e)
        safely("event") { File(dir, RunStore.EVENTS).appendText(RunEvent.encode(e) + "\n") }
        sinceSummary += 1
        // \u5b9a\u671f\u5237\u65b0\u6982\u8981:\u8fdb\u7a0b\u88ab\u6740\u65f6 run.json \u91cc\u4e5f\u6709\u5927\u81f4\u7684\u6b65\u6570\u548c\u7528\u91cf
        if (e is RunEvent.TaskEnded || sinceSummary >= SUMMARY_EVERY) writeSummary()
    }

    private fun writeFrame(id: Int, png: ByteArray) {
        val jpg = safely("screen") { encode(png) } ?: return
        safely("screen") {
            val f = File(dir, RunStore.screenPath(id))
            f.parentFile?.mkdirs()
            f.writeBytes(jpg)
        }
    }

    private fun writeSummary() {
        sinceSummary = 0
        safely("summary") {
            val tmp = File(dir, "${RunStore.RUN_JSON}.tmp")
            tmp.writeText(RunEvent.json.encodeToString(RunSummary.serializer(), summary))
            if (!tmp.renameTo(File(dir, RunStore.RUN_JSON))) error("rename failed")
        }
    }

    private inline fun <T> safely(what: String, block: () -> T): T? = try {
        block()
    } catch (e: Throwable) {
        runCatching { Log.w(TAG, "could not write run $what", e) }
        null
    }

    internal companion object {
        const val MAX_PENDING_FRAMES = 4
        const val SUMMARY_EVERY = 10
        const val CLOSE_WAIT_MS = 10_000L
    }
}

/** \u5148\u53ea\u8bfb\u5c3a\u5bf8,\u6309 2 \u7684\u5e42\u964d\u91c7\u6837\u89e3\u7801,\u518d\u7f29\u5230\u5bbd ≤ 720,JPEG \u8d28\u91cf 70\u3002 */
private fun toJpeg(png: ByteArray): ByteArray? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(png, 0, png.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= MAX_WIDTH) sample *= 2
    val src = BitmapFactory.decodeByteArray(png, 0, png.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    val scaled = if (src.width <= MAX_WIDTH) src
    else Bitmap.createScaledBitmap(src, MAX_WIDTH, (src.height.toLong() * MAX_WIDTH / src.width).toInt().coerceAtLeast(1), true)
    return try {
        ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            out.toByteArray()
        }
    } finally {
        if (scaled !== src) scaled.recycle()
        src.recycle()
    }
}
