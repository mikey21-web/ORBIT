package com.orbit.assistant.cap.sandbox

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import android.content.Context
import android.os.Build
import com.orbit.assistant.core.cap.sandbox.SandboxStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption

enum class InstallStep { Check, Extract, Configure, Skills, Done }

/**
 * \u6c99\u7bb1\u72b6\u6001\u3002\u5b89\u88c5\u8fdb\u5ea6\u8bb0\u5728 `files/sandbox/state.json`(\u91cd\u7f6e\u65f6\u968f\u6574\u4e2a\u76ee\u5f55\u5220\u6389);
 * \u8054\u7f51\u5f00\u5173\u662f\u7528\u6237\u8bbe\u7f6e,\u8bb0\u5728 `files/sandbox-settings.json`,\u91cd\u7f6e\u540e\u4fdd\u7559\u3002
 *
 * \u53ea\u6709\u8bb0\u5f55\u91cc\u300c\u5b8c\u6210\u5230 Done\u300d\u4e14\u6839\u6587\u4ef6\u7cfb\u7edf\u91cc\u6709 /bin/sh \u624d\u7b97\u5c31\u7eea;\u88c5\u5230\u4e00\u534a(\u5305\u62ec\u8fdb\u7a0b\u5728\u5b89\u88c5\u4e2d\u88ab\u6740)\u4e00\u5f8b\u662f Broken,
 * \u4e0b\u6b21\u4ece\u8bb0\u5f55\u7684\u90a3\u4e00\u6b65\u4e4b\u540e\u7ee7\u7eed\u3002
 */
class SandboxState internal constructor(
    private val dirs: SandboxDirs,
    private val settingsFile: File,
    private val abis: () -> List<String>,
) {
    constructor(context: Context) : this(
        SandboxDirs(context), File(context.filesDir, "sandbox-settings.json"), { Build.SUPPORTED_ABIS.toList() },
    )

    private val recordFile get() = File(dirs.root, "state.json")
    private var installing: SandboxStatus.Installing? = null
    private val _status = MutableStateFlow(read())
    val status: StateFlow<SandboxStatus> = _status.asStateFlow()

    /** \u300c\u5141\u8bb8\u6c99\u7bb1\u8054\u7f51\u300d,\u9ed8\u8ba4\u5f00(\u672c\u5730\u5b9a\u5236:\u5f00\u7bb1\u5373\u53ef\u8054\u7f51,\u65e0\u9700\u53bb\u8bbe\u7f6e\u91cc\u624b\u52a8\u5f00)\u3002 */
    var networkAllowed: Boolean
        get() = settings()["networkAllowed"]?.jsonPrimitive?.booleanOrNull ?: true
        set(value) { putSetting("networkAllowed", JsonPrimitive(value)); refresh() }

    /** \u65ad\u7f51\u8fc7\u6ee4\u5668\u88c5\u4e0d\u4e0a\u65f6\u7684\u539f\u56e0(\u542f\u52a8\u5668\u81ea\u68c0\u5f97\u51fa);\u4e0d\u6321\u5b89\u88c5,\u4f46\u65ad\u7f51\u65f6\u547d\u4ee4\u4f1a\u88ab\u62d2\u7edd\u3002 */
    val isolationIssue: String? get() = record()["isolationIssue"]?.jsonPrimitive?.contentOrNull

    val installedVersion: String? get() = record()["version"]?.jsonPrimitive?.contentOrNull

    @Synchronized
    fun completedStep(): InstallStep? =
        record()["completedStep"]?.jsonPrimitive?.contentOrNull?.let { n -> InstallStep.entries.firstOrNull { it.name == n } }

    /** \u8bb0\u4e0b\u300c\u5b8c\u6210\u5230 [s]\u300d\u5e76\u6e05\u6389\u4e0a\u6b21\u7684\u5931\u8d25\u539f\u56e0;Done \u65f6\u5199\u7248\u672c\u4e0e\u5b8c\u6210\u65f6\u95f4\u3002 */
    @Synchronized
    fun markStep(s: InstallStep) = markStep(s, null)

    @Synchronized
    internal fun markStep(s: InstallStep, version: String?) {
        val r = record().toMutableMap()
        r["completedStep"] = JsonPrimitive(s.name)
        r.remove("broken")
        if (s == InstallStep.Done) {
            version?.let { r["version"] = JsonPrimitive(it) }
            r["doneAt"] = JsonPrimitive(System.currentTimeMillis())
            installing = null
        }
        writeJson(recordFile, JsonObject(r))
        refresh()
    }

    @Synchronized
    internal fun installing(step: String, percent: Int) {
        installing = SandboxStatus.Installing(percent, step)
        refresh()
    }

    @Synchronized
    internal fun markBroken(reason: String) {
        installing = null
        writeJson(recordFile, JsonObject(record() + ("broken" to JsonPrimitive(reason))))
        refresh()
    }

    @Synchronized
    internal fun recordIsolation(issue: String?) {
        val r = record().toMutableMap()
        if (issue == null) r.remove("isolationIssue") else r["isolationIssue"] = JsonPrimitive(issue)
        writeJson(recordFile, JsonObject(r))
    }

    /** \u91cd\u7f6e\u5f00\u59cb:\u5148\u5220\u5b89\u88c5\u8bb0\u5f55\u3001\u663e\u793a\u300c\u91cd\u7f6e\u300d,\u5220\u5230\u4e00\u534a\u88ab\u6740\u4e5f\u4e0d\u4f1a\u518d\u663e\u793a\u5c31\u7eea\u3002 */
    @Synchronized
    internal fun resetting() {
        Files.deleteIfExists(recordFile.toPath())
        installing(tr(R.string.sandbox_resetting), 0)
    }

    /** \u5b89\u88c5\u6216\u91cd\u7f6e\u7ed3\u675f(\u4e0d\u8bba\u6210\u8d25):\u64a4\u6389\u8fdb\u884c\u4e2d\u7684\u72b6\u6001,\u6309\u8bb0\u5f55\u91cd\u65b0\u7b97\u3002 */
    @Synchronized
    internal fun cleared() {
        installing = null
        refresh()
    }

    @Synchronized
    fun refresh() { _status.value = read() }

    private fun read(): SandboxStatus {
        if ("arm64-v8a" !in abis()) return SandboxStatus.Unsupported(tr(R.string.install_unsupported))
        installing?.let { return it }
        val r = record()
        val step = r["completedStep"]?.jsonPrimitive?.contentOrNull
        val broken = r["broken"]?.jsonPrimitive?.contentOrNull
        // Alpine \u7684 /bin/sh \u662f\u6307\u5411 /bin/busybox \u7684\u7edd\u5bf9\u94fe\u63a5,\u5728\u5bbf\u4e3b\u4e0a\u89e3\u6790\u4e0d\u5230:\u53ea\u770b\u94fe\u63a5\u672c\u8eab
        val hasShell = Files.exists(File(dirs.rootfs, "bin/sh").toPath(), LinkOption.NOFOLLOW_LINKS)
        return when {
            step == InstallStep.Done.name && hasShell -> SandboxStatus.Ready(network = networkAllowed)
            step == InstallStep.Done.name -> SandboxStatus.Broken(tr(R.string.sandbox_incomplete))
            broken != null -> SandboxStatus.Broken(broken)
            step != null -> SandboxStatus.Broken(tr(R.string.sandbox_not_finished))
            else -> SandboxStatus.NotInstalled
        }
    }

    private fun record(): Map<String, JsonElement> = readJson(recordFile)
    private fun settings(): Map<String, JsonElement> = readJson(settingsFile)

    @Synchronized
    private fun putSetting(key: String, value: JsonPrimitive) = writeJson(settingsFile, JsonObject(settings() + (key to value)))

    companion object {
        /** \u8fdb\u7a0b\u91cc\u90a3\u4e00\u4efd(App \u7ed9\u51fa):\u5b89\u88c5\u670d\u52a1\u66f4\u65b0\u7684\u72b6\u6001,\u8bbe\u7f6e\u9875\u4e0e Agent \u770b\u5230\u7684\u662f\u540c\u4e00\u4efd\u3002 */
        fun get(context: Context): SandboxState = SandboxOwner.of(context).sandboxState

        private fun readJson(f: File): Map<String, JsonElement> =
            runCatching { Json.parseToJsonElement(f.readText()).jsonObject }.getOrNull() ?: emptyMap()

        /** \u5148\u5199\u4e34\u65f6\u6587\u4ef6\u518d\u6539\u540d,\u5199\u5230\u4e00\u534a\u88ab\u6740\u4e0d\u4f1a\u7559\u4e0b\u574f\u6587\u4ef6\u3002 */
        private fun writeJson(f: File, o: JsonObject) {
            f.parentFile?.mkdirs()
            val tmp = File(f.path + ".tmp")
            // \u843d\u76d8\u540e\u518d\u6539\u540d:\u65ad\u7535\u6216\u88ab\u6740\u65f6\u8981\u4e48\u662f\u65e7\u8bb0\u5f55\u3001\u8981\u4e48\u662f\u65b0\u8bb0\u5f55
            java.io.FileOutputStream(tmp).use { out -> out.write(o.toString().toByteArray()); out.fd.sync() }
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }
    }
}
