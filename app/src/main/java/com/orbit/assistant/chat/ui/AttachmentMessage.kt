package com.orbit.assistant.chat.ui

import com.orbit.assistant.R
import com.orbit.assistant.core.agent.AttachmentLines
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.trPlural
import com.orbit.assistant.ui.viewer.ViewerKind
import com.orbit.assistant.ui.viewer.ViewerKinds

/**
 * \u7528\u6237\u7684\u8bdd\u91cc\u5e26\u7684\u9644\u4ef6(\u6d88\u606f\u672b\u5c3e\u6bcf\u4e2a\u9644\u4ef6\u4e00\u884c,\u5199\u6cd5\u89c1 [AttachmentLines]):\u5bf9\u8bdd\u9875\u636e\u6b64\u628a\u9644\u4ef6\u753b\u6210\u7167\u7247\u683c\u5b50\u548c\u6587\u4ef6\u5361\u7247,
 * \u8def\u5f84\u90a3\u51e0\u884c\u4e0d\u7ed9\u7528\u6237\u770b\u3002
 */
object AttachmentMessage {
    /** \u4e00\u4e2a\u9644\u4ef6:\u5de5\u4f5c\u533a\u91cc\u7684\u8def\u5f84\u548c\u5199\u5728\u6d88\u606f\u91cc\u7684\u5927\u5c0f(\u300c2 KB\u300d)\u3002 */
    data class Item(val path: String, val size: String) {
        val name: String get() = path.substringAfterLast('/')
        /** \u6309\u6269\u5c55\u540d\u8ba4\u7167\u7247;\u7167\u7247\u6392\u6210\u683c\u5b50,\u5176\u4f59\u662f\u6587\u4ef6\u5361\u7247\u3002 */
        val photo: Boolean get() = isPhoto(name)
    }

    /** \u62c6\u5f00\u7684\u4e00\u53e5\u8bdd:[photos]\u3001[files] \u6309\u51fa\u73b0\u5148\u540e,[words] \u662f\u9644\u4ef6\u884c\u4ee5\u5916\u7684\u8bdd(\u53bb\u6389\u9996\u5c3e\u7a7a\u767d)\u3002 */
    data class Parsed(val photos: List<Item>, val files: List<Item>, val words: String) {
        val hasAttachments: Boolean get() = photos.isNotEmpty() || files.isNotEmpty()
    }

    fun parse(text: String): Parsed {
        val p = AttachmentLines.parse(text)
        val items = p.files.map { (path, size) -> Item(path, size) }
        return Parsed(items.filter { it.photo }, items.filterNot { it.photo }, p.words)
    }

    /** \u53bb\u6389\u9644\u4ef6\u884c\u540e\u7684\u8bdd;\u53ea\u53d1\u4e86\u9644\u4ef6\u65f6\u662f\u4e00\u53e5\u79f0\u547c([label])\u3002\u6807\u9898\u3001\u4fa7\u680f\u7528\u5b83\u3002 */
    fun plain(text: String): String {
        val p = parse(text)
        return if (!p.hasAttachments) text else p.words.ifEmpty { label(p) }
    }

    /** \u53ea\u53d1\u4e86\u9644\u4ef6\u65f6\u600e\u4e48\u79f0\u547c:\u300c\u7167\u7247\u300d\u300c3 \u5f20\u7167\u7247\u300d\u300c\u5408\u540c.pdf\u300d\u300c\u5408\u540c.pdf \u7b49 2 \u4e2a\u6587\u4ef6\u300d\u300c\u7167\u7247\u548c\u6587\u4ef6\u300d\u3002 */
    fun label(p: Parsed): String = when {
        p.photos.isNotEmpty() && p.files.isNotEmpty() -> tr(R.string.attach_photos_and_files)
        p.photos.size == 1 -> tr(R.string.attach_photo)
        p.photos.isNotEmpty() -> trPlural(R.plurals.attach_n_photos, p.photos.size)
        p.files.size == 1 -> p.files[0].name
        p.files.isNotEmpty() -> tr(R.string.attach_file_and_more, p.files[0].name, p.files.size)
        else -> ""
    }

    fun isPhoto(name: String): Boolean = ViewerKinds.of(null, name) == ViewerKind.Image
}

/** \u7167\u7247\u683c\u5b50\u600e\u4e48\u6392:1 \u5f20\u4e00\u5927\u5f20(\u4fdd\u6301\u6bd4\u4f8b),2 \u5f20\u5e76\u6392,3 \u5f20\u8d77\u4e09\u5217\u3001\u591a\u4e86\u6362\u884c\u3002 */
object PhotoGrid {
    fun columns(count: Int): Int = when {
        count <= 1 -> 1
        count == 2 -> 2
        else -> 3
    }

    fun rows(count: Int): Int = if (count <= 0) 0 else (count + columns(count) - 1) / columns(count)
}

/** \u6587\u4ef6\u5361\u7247\u4e0a\u7684\u7c7b\u578b\u89d2\u6807:\u6269\u5c55\u540d(\u6700\u591a 4 \u4e2a\u5b57\u6bcd)\u548c\u989c\u8272\u5206\u7ec4\u3002 */
object FileBadge {
    enum class Kind { Pdf, Sheet, Doc, Slides, Archive, Other }

    fun text(name: String): String = ext(name).uppercase().take(4).ifEmpty { tr(R.string.attach_files) }

    fun kind(name: String): Kind = when (ext(name)) {
        "pdf" -> Kind.Pdf
        "xls", "xlsx", "csv", "tsv", "numbers", "ods" -> Kind.Sheet
        "doc", "docx", "txt", "md", "rtf", "pages", "odt" -> Kind.Doc
        "ppt", "pptx", "key", "odp" -> Kind.Slides
        "zip", "rar", "7z", "gz", "tar", "tgz" -> Kind.Archive
        else -> Kind.Other
    }

    private fun ext(name: String): String = name.substringAfterLast('.', "").lowercase().filter { it.isLetterOrDigit() }
}

/** \u8f93\u5165\u6846\u4e0a\u65b9\u5f85\u53d1\u7684\u9644\u4ef6:\u6700\u591a [LIMIT] \u4e2a(\u7167\u7247\u548c\u6587\u4ef6\u4e00\u8d77\u7b97),\u540c\u4e00\u4e2a\u5730\u5740\u53ea\u7b97\u4e00\u6b21\u3002 */
object AttachTray {
    const val LIMIT = 9

    /** \u52a0\u8fdb\u6765:\u5df2\u6709\u7684\u8df3\u8fc7,\u8d85\u8fc7\u4e0a\u9650\u7684\u4e0d\u6536;\u8fd4\u56de\u65b0\u7684\u5217\u8868\u548c\u6ca1\u6536\u4e0b\u7684\u4e2a\u6570\u3002 */
    fun add(current: List<PendingAttachment>, items: List<PendingAttachment>): Pair<List<PendingAttachment>, Int> {
        val out = current.toMutableList()
        var dropped = 0
        for (i in items) {
            if (out.any { it.uri == i.uri }) continue
            if (out.size >= LIMIT) dropped++ else out += i
        }
        return out to dropped
    }

    /** \u70b9\u4e00\u4e0b:\u9009\u7740\u7684\u53bb\u6389,\u6ca1\u9009\u7684\u52a0\u4e0a(\u6ee1\u4e86\u4e0d\u52a0,[Toggle.full] \u4e3a\u771f)\u3002 */
    fun toggle(current: List<PendingAttachment>, item: PendingAttachment): Toggle =
        if (current.any { it.uri == item.uri }) Toggle(current.filterNot { it.uri == item.uri }, full = false)
        else if (current.size >= LIMIT) Toggle(current, full = true)
        else Toggle(current + item, full = false)

    data class Toggle(val items: List<PendingAttachment>, val full: Boolean)

    /** \u7167\u7247\u5728\u5f85\u53d1\u91cc\u662f\u7b2c\u51e0\u5f20(\u4ece 1 \u8d77,\u53ea\u6570\u7167\u7247);\u6ca1\u9009\u4e3a null\u3002\u7167\u7247\u683c\u5b50\u53f3\u4e0a\u89d2\u7684\u5e8f\u53f7\u3002 */
    fun order(current: List<PendingAttachment>, uri: String): Int? =
        current.filter { it.photo }.indexOfFirst { it.uri == uri }.takeIf { it >= 0 }?.plus(1)

    /** \u6709\u5b57\u6216\u6709\u9644\u4ef6\u3001\u6ca1\u5728\u590d\u5236\u65f6\u80fd\u53d1\u3002 */
    fun canSend(text: String, items: List<PendingAttachment>, importing: Boolean): Boolean =
        (text.isNotBlank() || items.isNotEmpty()) && !importing
}
