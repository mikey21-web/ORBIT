package com.orbit.assistant.cap.web

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.orbit.assistant.core.workspace.WorkspaceFileGate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/**
 * \u4e00\u4e2a\u4efb\u52a1\u5728\u7f51\u9875\u4e0a\u7684\u6587\u4ef6:\u4e0b\u8f7d\u843d\u5230 [workspaceDir](\u672c\u5bf9\u8bdd\u5de5\u4f5c\u533a)\u7684 downloads/,\u4e0a\u4f20\u53ea\u4ea4\u8fd9\u4e2a\u5de5\u4f5c\u533a\u91cc\u7684\u6587\u4ef6\u3002
 * \u4e0a\u4f20\u4e0d\u628a\u5de5\u4f5c\u533a\u6587\u4ef6\u672c\u8eab\u4ea4\u51fa\u53bb:\u7ecf\u5173\u53e3\u590d\u5236\u5230 App \u79c1\u6709\u7684\u4e2d\u8f6c\u533a([UploadStaging]),FileProvider \u53ea\u5f00\u653e\u4e2d\u8f6c\u533a\u3002
 * \u9009\u62e9\u6846\u53d6\u8d70\u540e\u526f\u672c\u7559 [keepMs](\u9875\u9762\u63d0\u4ea4\u8868\u5355\u65f6\u624d\u8bfb),\u4e4b\u540e\u3001\u6216\u4efb\u52a1\u7ed3\u675f\u65f6\u5220\u6389;\u6ca1\u53d6\u8d70\u7684\u9a6c\u4e0a\u5220\u3002
 */
class WebFiles(
    private val context: Context,
    val workspaceDir: File,
    val downloads: WebDownloads,
    gate: WorkspaceFileGate,
    private val scope: CoroutineScope,
    private val keepMs: Long = 10 * 60_000L,
) {
    private val staging = UploadStaging(File(context.cacheDir, UploadStaging.DIR), gate)
    private val live = mutableMapOf<UploadStaging.Staged, Job?>()

    sealed interface Upload {
        class Ok(val uris: List<Uri>, val names: List<String>, val staged: UploadStaging.Staged) : Upload
        /** [error] \u4e3a file_not_found\u3001path_outside_workspace\u3001linked_file \u6216 file_too_large\u3002 */
        class Refused(val error: String, val path: String) : Upload
    }

    fun prepareUpload(paths: List<String>): Upload {
        val staged = when (val r = staging.stage(workspaceDir, paths)) {
            is UploadStaging.Result.Refused -> return Upload.Refused(r.error, r.path)
            is UploadStaging.Result.Ok -> r.staged
        }
        val uris = try {
            staged.files.map { FileProvider.getUriForFile(context, "${context.packageName}.webfiles", it) }
        } catch (e: IllegalArgumentException) {
            staging.delete(staged)
            return Upload.Refused("file_not_found", paths.first())
        }
        synchronized(live) { live[staged] = null }
        return Upload.Ok(uris, staged.files.map { it.name }, staged)
    }

    /** \u4e0a\u4f20\u90a3\u4e00\u4e0b\u7ed3\u675f:\u9009\u62e9\u6846\u53d6\u8d70\u4e86([consumed])\u5c31\u8fc7 [keepMs] \u518d\u5220,\u6ca1\u53d6\u8d70\u9a6c\u4e0a\u5220\u3002 */
    fun release(staged: UploadStaging.Staged, consumed: Boolean) {
        if (!consumed) return drop(staged)
        val job = scope.launch {
            delay(keepMs)
            drop(staged)
        }
        synchronized(live) { if (staged in live) live[staged] = job else job.cancel() }
    }

    private fun drop(staged: UploadStaging.Staged) {
        synchronized(live) { live.remove(staged) }?.cancel()
        staging.delete(staged)
    }

    /** \u4efb\u52a1\u7ed3\u675f:\u8fd8\u7559\u7740\u7684\u526f\u672c\u90fd\u5220\u6389\u3002 */
    fun close() {
        val all = synchronized(live) { live.keys.toList() }
        all.forEach(::drop)
    }

    companion object {
        /** \u542f\u52a8\u65f6\u6e05\u6389\u4e0a\u6b21\u8fdb\u7a0b\u7559\u4e0b\u7684\u526f\u672c\u3002 */
        fun clearStale(context: Context, gate: WorkspaceFileGate) {
            UploadStaging(File(context.cacheDir, UploadStaging.DIR), gate).clear()
        }
    }
}
