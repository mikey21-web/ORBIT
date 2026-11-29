package com.orbit.assistant.about

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import com.orbit.assistant.core.net.NetProxy
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** \u624b\u52a8\u68c0\u67e5\u66f4\u65b0\u8fd9\u4e00\u6b21\u7684\u7ed3\u679c;\u81ea\u52a8\u68c0\u67e5\u4e0d\u6539\u5b83(\u5931\u8d25\u65f6\u4e0d\u6253\u6270)\u3002 */
enum class CheckStatus { Idle, Checking, Done, Failed }

/**
 * \u68c0\u67e5\u66f4\u65b0\u7684\u72b6\u6001\u3002[latest] \u662f\u6700\u8fd1\u4e00\u6b21\u67e5\u5230\u7684\u7248\u672c(\u66f4\u65b0\u8bb0\u5f55\u7528),[update] \u662f\u6bd4\u5f53\u524d\u65b0\u7684\u90a3\u4e2a(\u6709\u5b83\u624d\u6709\u7ea2\u70b9)\u3002
 * [manualRounds] \u6bcf\u5b8c\u6210\u4e00\u6b21\u624b\u52a8\u68c0\u67e5\u52a0\u4e00,\u9875\u9762\u636e\u6b64\u7ed9\u51fa\u300c\u5df2\u662f\u6700\u65b0\u300d\u300c\u8fde\u4e0d\u4e0a\u300d\u4e4b\u7c7b\u7684\u63d0\u793a\u3002
 */
data class UpdateState(
    val latest: ReleaseInfo? = null,
    val update: ReleaseInfo? = null,
    val status: CheckStatus = CheckStatus.Idle,
    val manualRounds: Int = 0,
) {
    val hasUpdate: Boolean get() = update != null
}

/**
 * \u6bcf\u6b21\u6253\u5f00 App \u90fd\u81ea\u52a8\u67e5\u4e00\u6b21,\u53ea\u6321\u4f4f\u8fde\u7740\u6765\u7684:\u79bb\u4e0a\u6b21\u81ea\u52a8\u68c0\u67e5\u4e0d\u5230 [MIN_GAP_MS](\u6765\u56de\u5207\u51e0\u4e0b\u3001\u65cb\u8f6c\u5c4f\u5e55)\u4e0d\u518d\u67e5\u3002
 * \u4e0a\u6b21\u65f6\u95f4\u6bd4\u73b0\u5728\u8fd8\u665a(\u6539\u8fc7\u7cfb\u7edf\u65f6\u95f4)\u4e5f\u7b97\u5230\u671f\u3002
 */
object UpdateSchedule {
    const val MIN_GAP_MS = 2 * 60 * 1000L

    fun due(lastAttempt: Long?, now: Long): Boolean = lastAttempt == null || now - lastAttempt >= MIN_GAP_MS || now < lastAttempt
}

/**
 * \u68c0\u67e5\u66f4\u65b0,\u6ca1\u6709\u81ea\u5df1\u7684\u670d\u52a1\u5668:\u76f4\u8fde GitHub \u53d1\u5e03\u9875\u63a5\u53e3,\u5f00\u4e86\u955c\u50cf\u65f6\u4e5f\u6309\u7528\u6237\u7684\u987a\u5e8f\u95ee\u955c\u50cf;
 * \u8fde\u4e0d\u4e0a\u3001\u9650\u6d41\u3001\u8bfb\u4e0d\u61c2\u90fd\u7b97\u8fd9\u6b21\u6ca1\u67e5\u5230\u3002\u955c\u50cf\u4e0d\u652f\u6301 API \u65f6\u9000\u5230\u53d1\u5e03\u9875\u53d6 tag \u548c\u9644\u4ef6\u4fe1\u606f\u3002
 * \u67e5\u5230\u7684\u7248\u672c\u548c\u4e0a\u6b21\u81ea\u52a8\u68c0\u67e5\u7684\u65f6\u95f4\u5b58\u5728 [file],App \u91cd\u5f00\u540e\u7ea2\u70b9\u8fd8\u5728;\u88c5\u4e86\u65b0\u7248\u540e\u5f53\u524d\u7248\u672c\u4e0d\u518d\u843d\u540e,\u7ea2\u70b9\u81ea\u7136\u6d88\u5931\u3002
 * \u8fd9\u91cc\u53ea\u68c0\u67e5\u7248\u672c\uff1b\u7528\u6237\u4e3b\u52a8\u4e0b\u8f7d\u3001\u5b89\u88c5\u7531 [ApkUpdater] \u5904\u7406\u3002
 */
class UpdateChecker(
    private val file: File,
    private val currentVersion: String,
    private val client: OkHttpClient = defaultClient(),
    private val releaseApi: String = OrbitLinks.LATEST_RELEASE_API,
    private val releasesUrl: String = OrbitLinks.RELEASES,
    /** \u5f53\u524d\u7684\u955c\u50cf\u8bbe\u7f6e;\u6bcf\u6b21\u68c0\u67e5\u53d6\u4e00\u6b21,\u7528\u6237\u5728\u68c0\u67e5\u9014\u4e2d\u6539\u4e86\u987a\u5e8f\u4e5f\u4e0d\u5f71\u54cd\u8fd9\u4e00\u6b21\u3002 */
    private val mirrorSettings: () -> MirrorSettings = { MirrorSettings.OFF },
    private val now: () -> Long = System::currentTimeMillis,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    /** \u672c\u673a\u652f\u6301\u7684 ABI(Build.SUPPORTED_ABIS),\u7528\u6765\u6311\u53d1\u5e03\u91cc\u5408\u9002\u7684 APK;\u4e3a\u7a7a\u65f6\u53d6\u5168\u67b6\u6784\u5305\u3002 */
    private val deviceAbis: List<String> = emptyList(),
) {
    private val _state = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val mutex = Mutex()
    private var lastAttempt: Long? = null
    private var loaded = false
    // \u8bb0\u5f55\u5f53\u524d\u7ed3\u679c\u7684\u6765\u6e90\uff0c\u8de8\u91cd\u542f\u4e5f\u4e0d\u80fd\u628a\u955c\u50cf\u6458\u8981\u5f53\u4f5c\u5b98\u65b9\u6458\u8981\u3002
    private var latestOfficial = false

    /** \u6bcf\u6b21\u6253\u5f00 App \u65f6\u8c03:\u5230\u671f\u5c31\u5728\u540e\u53f0\u67e5\u4e00\u6b21,\u5931\u8d25\u4e0d\u542d\u58f0\u3002 */
    fun autoCheckInBackground() = scope.launch { autoCheck() }

    /** \u7528\u6237\u70b9\u4e86\u300c\u68c0\u67e5\u66f4\u65b0\u300d\u3002 */
    fun checkInBackground() {
        scope.launch { check(manual = true) }
    }

    /** \u8bfb\u51fa\u5b58\u7740\u7684\u7ed3\u679c(\u53ea\u8bfb\u4e00\u6b21),\u7ea2\u70b9\u4e0d\u7528\u7b49\u8054\u7f51\u3002 */
    suspend fun load() = mutex.withLock { loadLocked() }

    /**
     * \u5230\u671f\u5c31\u67e5\u4e00\u6b21,\u8fd4\u56de\u8fd9\u6b21\u6709\u6ca1\u6709\u771f\u7684\u53bb\u67e5\u3002\u5f00\u67e5\u524d\u5148\u8bb0\u4e0b\u8fd9\u6b21\u7684\u65f6\u95f4:\u540c\u65f6\u8fdb\u6765\u7684\u7b2c\u4e8c\u6b21(\u67e5\u8fd8\u6ca1\u5b8c)\u770b\u5230\u7684\u662f\u521a\u8bb0\u7684\u65f6\u95f4,
     * \u4e0d\u4f1a\u518d\u67e5\u4e00\u904d\u3002
     */
    suspend fun autoCheck(): Boolean {
        val due = mutex.withLock {
            loadLocked()
            UpdateSchedule.due(lastAttempt, now()).also { if (it) lastAttempt = now() }
        }
        if (due) check(manual = false)
        return due
    }

    suspend fun check(manual: Boolean) {
        mutex.withLock {
            loadLocked()
            if (manual) _state.update { it.copy(status = CheckStatus.Checking) }
            var foundAny = false
            var officialFound = false
            var manualCompleted = false
            fun completeManual(status: CheckStatus) {
                if (manual && !manualCompleted) {
                    manualCompleted = true
                    _state.update { it.copy(status = status, manualRounds = it.manualRounds + 1) }
                }
            }
            try {
                fetchLatest(mirrorSettings()) { found, official ->
                    foundAny = true
                    if (official) {
                        officialFound = true
                        val previous = _state.value.latest
                        val result = if (previous != null && AppVersion.compare(found.version, previous.version) == 0) {
                            mergeRelease(previous, found, previousOfficial = latestOfficial, candidateOfficial = true)
                        } else found
                        latestOfficial = true
                        _state.update { it.withLatest(result) }
                    } else if (!officialFound) {
                        val previous = _state.value.latest
                        val comparison = previous?.let { AppVersion.compare(found.version, it.version) } ?: 1
                        if (comparison > 0) {
                            latestOfficial = false
                            _state.update { it.withLatest(found) }
                        } else if (comparison == 0 && previous != null) {
                            val result = mergeRelease(previous, found, previousOfficial = latestOfficial, candidateOfficial = false)
                            _state.update { it.withLatest(result) }
                        }
                    }
                    if (_state.value.hasUpdate) completeManual(CheckStatus.Done)
                    save()
                }
                completeManual(if (foundAny) CheckStatus.Done else CheckStatus.Failed)
            } finally {
                // \u53d6\u6d88\u68c0\u67e5\u4e5f\u8981\u6e05\u9664\u624b\u52a8\u7b49\u5f85\u72b6\u6001\uff0c\u907f\u514d\u754c\u9762\u4e00\u76f4\u8f6c\u5708\u3002
                completeManual(if (foundAny) CheckStatus.Done else CheckStatus.Failed)
                save()
            }
        }
    }

    /** \u5404\u6765\u6e90\u5e76\u884c\u67e5\u8be2\uff0c\u7ed3\u679c\u6309\u5230\u8fbe\u987a\u5e8f\u4ea4\u7ed9\u540c\u4e00\u4e2a\u534f\u7a0b\u5904\u7406\u3002 */
    private suspend fun fetchLatest(settings: MirrorSettings, onResult: (ReleaseInfo, Boolean) -> Unit) = coroutineScope {
        val sources = buildList {
            add("")
            if (settings.enabled) settings.mirrors.forEach { add(it.prefix) }
        }
        val results = Channel<Pair<ReleaseInfo?, Boolean>>(sources.size)
        sources.forEach { source ->
            launch(Dispatchers.IO) {
                val found = withTimeoutOrNull(PROBE_TIMEOUT_MS) {
                    try {
                        UpdateProbe.fetch(client, source, releaseApi, releasesUrl, deviceAbis, "Orbit/$currentVersion")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }
                results.send(found to source.isEmpty())
            }
        }
        repeat(sources.size) {
            val (found, official) = results.receive()
            if (found != null) onResult(found, official)
        }
    }

    /** \u540c\u7248\u672c\u8865\u5168\u7f3a\u5931\u4fe1\u606f\uff1b\u6821\u9a8c\u6570\u636e\u53ea\u5c5e\u4e8e\u5176\u5bf9\u5e94\u7684 APK \u5730\u5740\u3002 */
    private fun mergeRelease(previous: ReleaseInfo, candidate: ReleaseInfo, previousOfficial: Boolean, candidateOfficial: Boolean): ReleaseInfo {
        val clearsGuess = candidate.apkListKnown && candidate.apkUrl == null &&
            !previous.apkListKnown && previous.apkSize == null && previous.apkDigest == null
        if (previousOfficial && !candidateOfficial) {
            return if (clearsGuess) previous.copy(apkUrl = null, apkListKnown = true) else previous
        }
        val previousPreference = Releases.apkPreference(previous.apkUrl, deviceAbis)
        val candidatePreference = Releases.apkPreference(candidate.apkUrl, deviceAbis)
        fun completeness(release: ReleaseInfo) = (if (release.apkDigest != null) 2 else 0) + (if (release.apkSize != null) 1 else 0)
        val selected = when {
            candidateOfficial && !previousOfficial && candidate.apkUrl != null -> candidate
            clearsGuess -> candidate
            previous.apkListKnown && previous.apkUrl == null && !candidate.apkListKnown -> previous
            candidate.apkUrl == null -> previous
            previous.apkUrl == null -> candidate
            candidatePreference == 0 && previousPreference > 0 -> previous
            previousPreference == 0 && candidatePreference > 0 -> candidate
            completeness(candidate) != completeness(previous) -> if (completeness(candidate) > completeness(previous)) candidate else previous
            candidatePreference != previousPreference -> if (candidatePreference > previousPreference) candidate else previous
            else -> candidate
        }
        val other = if (selected === previous) candidate else previous
        val sameApk = selected.apkUrl != null && selected.apkUrl == other.apkUrl
        val trustedSelected = !candidateOfficial || previousOfficial || selected === candidate
        val trustedOther = !candidateOfficial || previousOfficial || other === candidate
        return candidate.copy(
            name = candidate.name.takeUnless { it.isBlank() || it == candidate.version } ?: previous.name,
            // \u5b98\u65b9\u7ed3\u679c\u4f18\u5148:\u955c\u50cf\u4ee3\u7406 API \u65f6\u53ef\u80fd\u7ed9\u51fa\u7f13\u5b58\u6216\u9519\u8bef\u7684\u8bf4\u660e,\u7531\u5b98\u65b9\u8986\u76d6\u3002
            notes = if (candidateOfficial && !previousOfficial) {
                candidate.notes.ifBlank { previous.notes }
            } else {
                previous.notes.ifBlank { candidate.notes }
            },
            date = candidate.date ?: previous.date,
            apkUrl = selected.apkUrl,
            apkListKnown = selected.apkListKnown,
            apkSize = selected.apkUrl?.let { candidate.apkSize.takeIf { candidateOfficial && candidate.apkUrl == selected.apkUrl } ?: selected.apkSize.takeIf { trustedSelected } ?: other.apkSize.takeIf { sameApk && trustedOther } },
            apkDigest = selected.apkUrl?.let { candidate.apkDigest.takeIf { candidateOfficial && candidate.apkUrl == selected.apkUrl } ?: selected.apkDigest.takeIf { trustedSelected } ?: other.apkDigest.takeIf { sameApk && trustedOther } },
        )
    }

    private fun UpdateState.withLatest(r: ReleaseInfo?): UpdateState =
        copy(latest = r, update = r?.takeIf { AppVersion.isNewer(it.version, currentVersion) })

    private fun loadLocked() {
        if (loaded) return
        loaded = true
        val o = runCatching { Json.parseToJsonElement(file.readText()).jsonObject }.getOrNull() ?: return
        lastAttempt = (o["lastAttempt"] as? JsonPrimitive)?.longOrNull
        latestOfficial = (o["latestOfficial"] as? JsonPrimitive)?.content == "true"
        val latest = (o["latest"] as? JsonObject)?.let(Releases::fromJson)?.let {
            // \u65e7\u8bb0\u5f55\u6ca1\u6709\u6765\u6e90\uff0c\u4e0d\u80fd\u5c06\u5176\u6821\u9a8c\u6570\u636e\u89c6\u4f5c\u53ef\u4fe1\u7684\u5b98\u65b9\u6570\u636e\u3002
            if (o["latestOfficial"] == null) it.copy(apkSize = null, apkDigest = null) else it
        }
        _state.update { it.withLatest(latest) }
    }

    private fun save() {
        val o = buildJsonObject {
            lastAttempt?.let { put("lastAttempt", it) }
            _state.value.latest?.let {
                put("latest", Releases.toJson(it))
                put("latestOfficial", latestOfficial)
            }
        }
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            tmp.writeText(o.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(o.toString())
                tmp.delete()
            }
        }
    }

    companion object {
        /** \u4e00\u4e2a\u6765\u6e90\u6700\u591a\u82b1\u8fd9\u4e48\u4e45(\u955c\u50cf\u53ef\u80fd\u8981\u8d70\u300cAPI → \u53d1\u5e03\u9875 → \u9644\u4ef6\u9875\u300d\u4e09\u6b21\u8bf7\u6c42);\u5404\u8def\u5e76\u884c,\u4e0d\u4f1a\u53e0\u52a0\u3002 */
        private const val PROBE_TIMEOUT_MS = 12_000L

        /** \u6709\u7684\u7f51\u7edc\u8fde GitHub \u65f6\u5feb\u65f6\u6162:\u8d85\u65f6\u653e\u77ed,\u5931\u8d25\u5c31\u6362\u5907\u7528\u6765\u6e90\u3002\u8d70\u8bbe\u7f6e › \u7f51\u7edc\u4ee3\u7406\u548c\u66f4\u65b0\u955c\u50cf\u3002 */
        fun defaultClient(): OkHttpClient = NetProxy.shared.client(OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS))
    }
}
