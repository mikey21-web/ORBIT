package com.orbit.assistant.chat.ui

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Parcelable
import android.os.Process
import com.orbit.assistant.chat.SharedDraftStore

/** \u7cfb\u7edf\u5206\u4eab\u8fdb\u6765\u7684\u5185\u5bb9:\u4e00\u6bb5\u6587\u5b57,\u6216\u5e26\u9644\u8a00\u7684\u4e00\u4e2a\u6216\u591a\u4e2a\u6587\u4ef6;\u5bf9\u4e0d\u4e0a\u3001\u8fc7\u957f\u3001\u975e\u6cd5\u7684\u4e00\u5f8b\u62d2\u6536\u3002 */
internal sealed interface ShareContent {
    data class Text(val text: String) : ShareContent
    data class Files(
        val text: String,
        val uris: List<Uri>,
        val type: String?,
        val clipUris: Set<Uri>,
        val overLimit: Int = 0,
    ) : ShareContent
    data object Rejected : ShareContent
}

internal sealed interface ParsedShare<out U> {
    data class Text(val text: String) : ParsedShare<Nothing>
    data class Files<U>(
        val text: String,
        val uris: List<U>,
        val type: String?,
        val clipUris: Set<U>,
        val overLimit: Int = 0,
    ) : ParsedShare<U>
    data object Rejected : ParsedShare<Nothing>
}

internal fun isShareIntent(intent: Intent): Boolean =
    intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE

/** \u7eaf\u903b\u8f91\u89e3\u6790\u5206\u4eab\u5b57\u6bb5,\u4fbf\u4e8e\u5728 JVM \u5355\u6d4b\u91cc\u8986\u76d6\u5355\u6587\u4ef6\u3001\u591a\u6587\u4ef6\u4e0e\u5404\u7c7b\u5f02\u5e38\u8f93\u5165\u3002 */
internal fun <U> parseShareInput(
    multiple: Boolean,
    type: String?,
    text: String,
    streamUris: List<U>,
    clipUris: List<U>,
    clipItemCount: Int,
    malformedStream: Boolean,
    maxAttachments: Int = AttachTray.LIMIT,
): ParsedShare<U> {
    val normalizedType = type?.substringBefore(';')?.trim()?.lowercase()
    if (text.length > SharedDraftStore.MAX_TEXT_CHARS) return ParsedShare.Rejected
    if (malformedStream) return ParsedShare.Rejected
    if (!multiple) {
        if (clipItemCount > 1) return ParsedShare.Rejected
        val stream = streamUris.singleOrNull()
        val clipUri = clipUris.singleOrNull()
        if (stream != null && clipUri != null && stream != clipUri) return ParsedShare.Rejected
        val uri = stream ?: clipUri
        if (uri == null) {
            return if (normalizedType != "text/plain" || text.isBlank()) ParsedShare.Rejected else ParsedShare.Text(text)
        }
        return ParsedShare.Files(text, listOf(uri), normalizedType, setOfNotNull(clipUri))
    }
    if (streamUris.isNotEmpty() && clipUris.isNotEmpty() && streamUris.toSet() != clipUris.toSet()) {
        return ParsedShare.Rejected
    }
    val allUris = (if (streamUris.isNotEmpty()) streamUris else clipUris).distinct()
    if (allUris.isEmpty()) {
        return if (normalizedType != "text/plain" || text.isBlank()) ParsedShare.Rejected else ParsedShare.Text(text)
    }
    val accepted = allUris.take(maxAttachments)
    val overLimit = (allUris.size - accepted.size).coerceAtLeast(0)
    return ParsedShare.Files(text, accepted, normalizedType, clipUris.toSet(), overLimit)
}

/** \u8bfb\u51fa\u5206\u4eab intent \u7684\u5185\u5bb9;\u4e0d\u662f\u5206\u4eab(ACTION_SEND/ACTION_SEND_MULTIPLE)\u65f6\u4e3a null\u3002 */
internal fun readShare(intent: Intent): ShareContent? {
    val multiple = when (intent.action) {
        Intent.ACTION_SEND -> false
        Intent.ACTION_SEND_MULTIPLE -> true
        else -> return null
    }
    val clip = intent.clipData
    val clipCount = clip?.itemCount ?: 0
    val clipUris = if (clip == null) emptyList() else (0 until clipCount).mapNotNull { clip.getItemAt(it).uri }
    val text = if (!multiple) {
        val item = clip?.takeIf { clipCount == 1 }?.getItemAt(0)
        (intent.getCharSequenceExtra(Intent.EXTRA_TEXT) ?: item?.text)?.toString().orEmpty()
    } else {
        val direct = runCatching { intent.getCharSequenceExtra(Intent.EXTRA_TEXT) }.getOrNull()?.toString()
        val list = if (direct == null) {
            runCatching { intent.getCharSequenceArrayListExtra(Intent.EXTRA_TEXT) }.getOrNull()
                ?.mapNotNull { it?.toString()?.takeIf(String::isNotBlank) }
                ?.takeIf { it.isNotEmpty() }
                ?.joinToString("\n")
        } else null
        val fromClip = if (direct == null && list == null && clip != null) {
            (0 until clipCount).mapNotNull { clip.getItemAt(it).text?.toString()?.takeIf(String::isNotBlank) }
                .takeIf { it.isNotEmpty() }
                ?.joinToString("\n")
        } else null
        direct ?: list ?: fromClip ?: ""
    }
    var malformedStream = false
    val streamUris: List<Uri> = if (!intent.hasExtra(Intent.EXTRA_STREAM)) {
        emptyList()
    } else if (!multiple) {
        val single = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else @Suppress("DEPRECATION") (intent.getParcelableExtra<Parcelable>(Intent.EXTRA_STREAM) as? Uri)
        if (single == null) {
            malformedStream = true
            emptyList()
        } else listOf(single)
    } else {
        val parsed = if (Build.VERSION.SDK_INT >= 33) {
            val raw = runCatching { intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) }.getOrNull()
            raw?.takeIf { it.isNotEmpty() && it.none { u -> u == null } }
        } else {
            @Suppress("DEPRECATION")
            val raw = runCatching { intent.getParcelableArrayListExtra<Parcelable>(Intent.EXTRA_STREAM) }.getOrNull()
            raw?.takeIf { it.isNotEmpty() && it.all { p -> p is Uri } }?.map { it as Uri }
        }
        if (parsed == null) {
            malformedStream = true
            emptyList()
        } else parsed
    }
    return when (val parsed = parseShareInput(multiple, intent.type, text, streamUris, clipUris, clipCount, malformedStream)) {
        ParsedShare.Rejected -> ShareContent.Rejected
        is ParsedShare.Text -> ShareContent.Text(parsed.text)
        is ParsedShare.Files -> ShareContent.Files(parsed.text, parsed.uris, parsed.type, parsed.clipUris, parsed.overLimit)
    }
}

/** \u68c0\u67e5\u5206\u4eab\u65b9\u7684\u8bfb\u53d6\u6743\uff0c\u907f\u514d\u7528 Orbit \u7684\u76f8\u518c\u6216\u6587\u4ef6\u5939\u6743\u9650\u4ee3\u8bfb\u4efb\u610f URI\u3002 */
internal fun Activity.shareCanRead(intent: Intent, uri: Uri, clipUris: Set<Uri>): Boolean {
    if (uri.scheme != "content") return false
    val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
    return runCatching {
        if (Build.VERSION.SDK_INT >= 35) {
            caller?.let { return@runCatching it.checkContentUriPermission(uri, read) == PackageManager.PERMISSION_GRANTED }
        }
        // \u65e7\u7cfb\u7edf\u65e0\u6cd5\u67e5\u8be2\u542f\u52a8\u65b9\uff0c\u53ea\u63a5\u53d7\u5e26\u6709\u8bfb\u53d6\u6807\u5fd7\u3001\u5e76\u4e14 Orbit \u786e\u5b9e\u6709 URI \u6388\u6743\u7684\u5185\u5bb9\u3002
        (intent.flags and read) != 0 && (uri in clipUris || intent.data == uri) &&
            checkUriPermission(uri, Process.myPid(), Process.myUid(), read) == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)
}
