package com.orbit.assistant.browser

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.webkit.URLUtil
import com.orbit.assistant.cap.web.WebTab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** \u6d4f\u89c8\u5668\u4e0b\u8f7d\u5217\u8868\u91cc\u7684\u4e00\u9879:[status] \u662f\u7cfb\u7edf DownloadManager \u7684\u72b6\u6001\u7801\u3002 */
data class BrowserDownload(
    val id: Long,
    val title: String,
    val status: Int,
    val soFar: Long,
    val total: Long,
    val mime: String?,
    val reason: Int,
    val updatedAt: Long = 0,
) {
    /** \u8fd8\u5728\u6392\u961f\u3001\u4e0b\u8f7d\u6216\u6682\u505c\u3002 */
    val running: Boolean
        get() = status == DownloadManager.STATUS_PENDING || status == DownloadManager.STATUS_RUNNING || status == DownloadManager.STATUS_PAUSED
    val done: Boolean get() = status == DownloadManager.STATUS_SUCCESSFUL
    val failed: Boolean get() = status == DownloadManager.STATUS_FAILED

    /** \u77e5\u9053\u603b\u5927\u5c0f\u65f6\u7684\u8fdb\u5ea6\u767e\u5206\u6bd4\u3002 */
    val percent: Int?
        get() = if (running && total > 0) ((soFar * 100) / total).toInt().coerceIn(0, 100) else null
}

/**
 * \u7528\u6237\u6d4f\u89c8\u5668\u91cc\u7684\u4e0b\u8f7d:\u533f\u540d\u8bf7\u6c42\u4ea4\u7ed9\u7cfb\u7edf [DownloadManager]\uff0c\u9700\u8981 Cookie \u7684\u8bf7\u6c42\u7531\u5e94\u7528\u4e0b\u8f7d\u5230\u7cfb\u7edf\u300c\u4e0b\u8f7d\u300d\u76ee\u5f55\u3002
 * \u4e0b\u8f7d\u7684\u94fe\u63a5\u53ea\u6536 http/https(blob:\u3001data: \u8fd9\u7c7b\u7f51\u9875\u81ea\u5df1\u751f\u6210\u7684\u94fe\u63a5\u7cfb\u7edf\u4e0b\u8f7d\u4e0d\u4e86,\u5f00\u59cb\u5931\u8d25)\u3002
 * User-Agent \u4ece\u6807\u7b7e\u5e26\u8fc7\u53bb\uff1bCookie \u53ea\u968f\u540c\u6e90\u8bf7\u6c42\u53d1\u9001\uff0c\u4ea4\u7ed9\u7cfb\u7edf\u7684\u4e0b\u8f7d\u4e0d\u5e26\u767b\u5f55\u6001\u3002
 * \u53ea\u5217\u6d4f\u89c8\u5668\u81ea\u5df1\u6392\u961f\u7684\u4e0b\u8f7d(\u8bb0\u4e0b id),\u4e0d\u4f1a\u628a\u5173\u4e8e\u9875\u7684\u66f4\u65b0\u5305\u7b49\u522b\u7684\u4e0b\u8f7d\u6df7\u8fdb\u6765\u3002
 */
class BrowserDownloads(context: Context, dir: File) {
    private val app = context.applicationContext
    private val manager = app.getSystemService(DownloadManager::class.java)
    private val ids = DownloadIds(File(dir, IDS_FILE))
    private val authenticated by lazy { AuthenticatedBrowserDownloads(app) }

    /** \u5f00\u59cb\u4e0b\u8f7d;\u8fd4\u56de\u4fdd\u5b58\u7684\u6587\u4ef6\u540d\u3002\u94fe\u63a5\u4e0d\u652f\u6301\u3001\u5f00\u59cb\u5931\u8d25\u6216\u7cfb\u7edf\u6ca1\u6709\u4e0b\u8f7d\u670d\u52a1\u65f6\u4e3a null\u3002 */
    suspend fun enqueue(url: String, userAgent: String, contentDisposition: String?, mime: String?): String? {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return null
        val suggested = DownloadNames.sanitize(URLUtil.guessFileName(url, contentDisposition, mime))
        val needsCookies = withContext(Dispatchers.Main.immediate) {
            runCatching { !WebTab.cookieManager().getCookie(url).isNullOrBlank() }.getOrNull()
        } ?: return null
        if (needsCookies) return authenticated.enqueue(url, userAgent, suggested, mime)
        val m = manager ?: return null
        val name = DownloadNames.unique(suggested, existingNames(m))
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle(name)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
        mime?.takeIf { it.isNotBlank() }?.let(request::setMimeType)
        userAgent.takeIf { it.isNotBlank() }?.let { request.addRequestHeader("User-Agent", it) }
        val id = runCatching { m.enqueue(request) }.getOrNull() ?: return null
        ids.add(id)
        return name
    }

    /** \u6d4f\u89c8\u5668\u81ea\u5df1\u7684\u4e0b\u8f7d,\u6700\u65b0\u7684\u5728\u524d,\u81f3\u591a [limit] \u6761\u3002 */
    suspend fun list(limit: Int = LIMIT): List<BrowserDownload> = withContext(Dispatchers.IO) {
        val secured = authenticated.list()
        val m = manager ?: return@withContext secured.sortedByDescending { it.updatedAt }.take(limit)
        val wanted = ids.all()
        if (wanted.isEmpty()) return@withContext secured.sortedByDescending { it.updatedAt }.take(limit)
        val system = runCatching {
            m.query(DownloadManager.Query().setFilterById(*wanted)).use { c ->
                val id = c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
                val title = c.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)
                val status = c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
                val soFar = c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                val total = c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                val mime = c.getColumnIndexOrThrow(DownloadManager.COLUMN_MEDIA_TYPE)
                val reason = c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)
                val modified = c.getColumnIndexOrThrow(DownloadManager.COLUMN_LAST_MODIFIED_TIMESTAMP)
                val out = ArrayList<BrowserDownload>()
                while (c.moveToNext()) {
                    out += BrowserDownload(
                        id = c.getLong(id),
                        title = c.getString(title).orEmpty().ifBlank { DOWNLOAD },
                        status = c.getInt(status),
                        soFar = c.getLong(soFar).coerceAtLeast(0),
                        total = c.getLong(total),
                        mime = c.getString(mime),
                        reason = c.getInt(reason),
                        updatedAt = c.getLong(modified),
                    )
                }
                ids.pruneMissing(wanted, out.map { it.id }.toSet())
                out.sortedByDescending { it.id }.take(limit)
            }
        }.getOrDefault(emptyList())
        (system + secured).sortedByDescending { it.updatedAt }.take(limit)
    }

    /** \u53d6\u6d88\u4e0b\u8f7d\u6216\u5220\u6389\u8bb0\u5f55(\u7cfb\u7edf\u4f1a\u628a\u5df2\u4e0b\u8f7d\u7684\u6587\u4ef6\u4e00\u8d77\u5220\u6389)\u3002 */
    fun remove(id: Long) {
        if (id < 0) return authenticated.remove(id)
        runCatching { manager?.remove(id) }
        ids.remove(id)
    }

    /** \u5df2\u4e0b\u8f7d\u6587\u4ef6\u7684 content:// \u5730\u5740;\u6ca1\u6709\u5b8c\u6210\u65f6\u4e3a null\u3002 */
    fun contentUri(id: Long): Uri? =
        if (id < 0) authenticated.uri(id) else runCatching { manager?.getUriForDownloadedFile(id) }.getOrNull()

    private fun existingNames(m: DownloadManager): Set<String> {
        val names = HashSet<String>()
        runCatching {
            m.query(DownloadManager.Query()).use { c ->
                val i = c.getColumnIndex(DownloadManager.COLUMN_TITLE)
                if (i >= 0) while (c.moveToNext()) c.getString(i)?.let(names::add)
            }
        }
        return names
    }

    companion object {
        const val LIMIT = 50
        private const val IDS_FILE = "browser_download_ids.txt"
        private const val DOWNLOAD = "download"
    }
}

/** \u6d4f\u89c8\u5668\u81ea\u5df1\u6392\u961f\u7684\u4e0b\u8f7d id,\u53ea\u5217\u8fd9\u4e9b,\u4e0d\u4f1a\u6df7\u8fdb\u66f4\u65b0\u5305\u7b49\u522b\u7684\u4e0b\u8f7d\u3002\u5b58\u5728 App \u79c1\u6709\u76ee\u5f55\u7684\u4e00\u4e2a\u5c0f\u6587\u4ef6\u91cc\u3002 */
internal class DownloadIds(private val file: File, private val limit: Int = 200) {
    private val ids = LinkedHashSet<Long>()

    init {
        runCatching {
            if (file.isFile) file.readLines().mapNotNull { it.trim().toLongOrNull() }.forEach { ids += it }
        }
    }

    @Synchronized
    fun add(id: Long) {
        ids += id
        while (ids.size > limit) ids.remove(ids.first())
        save()
    }

    @Synchronized
    fun remove(id: Long) {
        if (ids.remove(id)) save()
    }

    @Synchronized
    fun pruneMissing(queried: LongArray, found: Set<Long>) {
        if (ids.removeAll(queried.filterNot(found::contains).toSet())) save()
    }

    @Synchronized
    fun all(): LongArray = ids.toLongArray()

    private fun save() {
        runCatching {
            file.parentFile?.mkdirs()
            // \u5148\u5199\u4e34\u65f6\u6587\u4ef6\u518d\u6539\u540d,\u5199\u5230\u4e00\u534a\u88ab\u6740\u4e0d\u4f1a\u7559\u4e0b\u534a\u4e2a\u6587\u4ef6
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(ids.joinToString("\n"))
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText())
                tmp.delete()
            }
        }
    }
}

/** \u4e0b\u8f7d\u6587\u4ef6\u540d:\u53bb\u6389\u8def\u5f84\u5206\u9694\u7b26\u548c\u7cfb\u7edf\u4e0d\u8ba4\u7684\u5b57\u7b26,\u592a\u957f\u65f6\u622a\u77ed(\u4fdd\u7559\u6269\u5c55\u540d);\u91cd\u540d\u65f6\u52a0\u300c (2)\u300d\u3002 */
object DownloadNames {
    private const val MAX = 100
    private const val BAD = "/\\:*?\"<>|"

    fun sanitize(raw: String): String {
        val cleaned = raw.map { if (it.isISOControl() || it in BAD) '_' else it }.joinToString("").trim().trimEnd('.')
        val name = cleaned.ifEmpty { "download" }
        return truncate(name)
    }

    fun unique(name: String, taken: Set<String>): String {
        if (name !in taken) return name
        val dot = name.lastIndexOf('.')
        val ext = if (dot > 0) name.substring(dot) else ""
        val base = if (ext.isEmpty()) name else name.dropLast(ext.length)
        var i = 2
        while (true) {
            val candidate = "$base ($i)$ext"
            if (candidate !in taken) return candidate
            i++
        }
    }

    private fun truncate(name: String): String {
        if (name.length <= MAX) return name
        val dot = name.lastIndexOf('.')
        val ext = if (dot in 1 until name.length && name.length - dot <= 10) name.substring(dot) else ""
        val base = if (ext.isEmpty()) name else name.dropLast(ext.length)
        return base.take(MAX - ext.length) + ext
    }
}
