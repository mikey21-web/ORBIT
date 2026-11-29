package com.orbit.assistant.chat

import com.orbit.assistant.settings.FeatureFlags
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** \u7cfb\u7edf\u5206\u4eab\u9644\u4ef6\u7684\u79c1\u6709\u526f\u672c;[fileName] \u53ea\u7531\u672c App \u751f\u6210,\u4e0d\u4fdd\u7559\u5916\u90e8\u8def\u5f84\u3002 */
data class SharedDraftAttachment(val fileName: String, val name: String, val size: Long, val photo: Boolean = true)

/** \u4e00\u4e2a\u5bf9\u8bdd\u91cc\u5c1a\u672a\u53d1\u9001\u7684\u5206\u4eab\u5185\u5bb9\u3002\u53ea\u4fdd\u5b58\u8349\u7a3f,\u4e0d\u5305\u542b\u4efb\u4f55\u6267\u884c\u72b6\u6001\u3002 */
data class SharedDraft(
    val conversationId: String,
    val text: String,
    val attachments: List<SharedDraftAttachment> = emptyList(),
) {
    constructor(conversationId: String, text: String, attachment: SharedDraftAttachment?) :
        this(conversationId, text, listOfNotNull(attachment))

    /** \u517c\u5bb9\u5355\u9644\u4ef6\u8bfb\u53d6;\u6ca1\u6709\u9644\u4ef6\u65f6\u4e3a null\u3002 */
    val attachment: SharedDraftAttachment? get() = attachments.firstOrNull()
}

/**
 * \u7cfb\u7edf\u5206\u4eab\u8349\u7a3f\u6309\u5bf9\u8bdd\u4fdd\u5b58\u7684\u843d\u76d8\u70b9\u3002\u5bf9\u8bdd\u7f16\u53f7\u7531\u5bf9\u8bdd\u9875\u51b3\u5b9a;\u8fd9\u91cc\u53ea\u8d1f\u8d23\u8ba9\u8349\u7a3f\u8de8\u8fdb\u7a0b\u5b58\u4e0b\u6765\u3002
 * \u5143\u6570\u636e\u5148\u5199\u4e34\u65f6\u6587\u4ef6\u518d\u6539\u540d;\u9644\u4ef6\u5728\u5199\u5165\u5143\u6570\u636e\u524d\u5df2\u5b8c\u6574\u590d\u5236,\u5916\u90e8 URI \u6388\u6743\u4e4b\u540e\u5931\u6548\u4e5f\u80fd\u7ee7\u7eed\u7f16\u8f91\u548c\u53d1\u9001\u3002
 */
class SharedDraftStore(private val dir: File) {
    private val metadata: File get() = File(dir, METADATA)
    private val importingAttachments = mutableMapOf<String, Int>()

    @Synchronized
    fun read(): SharedDraft? = readAll().lastOrNull()

    @Synchronized
    fun readAll(): List<SharedDraft> {
        val (drafts, pending) = readState()
        if (drafts.isEmpty() && pending == null && metadata.exists()) metadata.delete()
        return drafts
    }

    @Synchronized
    fun readPending(): SharedDraft? = readState().second

    /** \u4fdd\u5b58\u5f85\u7528\u6237\u786e\u8ba4\u66ff\u6362\u7684\u540e\u53f0\u5206\u4eab\u8349\u7a3f;\u8fdb\u7a0b\u5728\u786e\u8ba4\u5f39\u7a97\u671f\u95f4\u88ab\u56de\u6536\u91cd\u5efa\u65f6\u53ef\u6062\u590d\u3002 */
    @Synchronized
    fun savePending(draft: SharedDraft): Boolean {
        if (!valid(draft)) return false
        val (oldDrafts, oldPending) = readState()
        return write(oldDrafts, draft, oldDrafts, oldPending)
    }

    @Synchronized
    fun clearPending() {
        val (oldDrafts, oldPending) = readState()
        if (oldPending == null) return
        write(oldDrafts, null, oldDrafts, oldPending)
    }

    /** \u5bfc\u5165\u5de5\u4f5c\u533a\u671f\u95f4\u4fdd\u7559\u6587\u4ef6\u526f\u672c\uff0c\u5373\u4f7f\u540c\u4f1a\u8bdd\u6536\u5230\u65b0\u5206\u4eab\u3002 */
    @Synchronized
    fun setImporting(fileName: String?, active: Boolean) {
        if (fileName.isNullOrEmpty()) return
        setImporting(listOf(fileName), active)
    }

    /** \u5bfc\u5165\u5de5\u4f5c\u533a\u671f\u95f4\u4fdd\u7559\u591a\u4e2a\u6587\u4ef6\u526f\u672c\uff0c\u5373\u4f7f\u540c\u4f1a\u8bdd\u6536\u5230\u65b0\u5206\u4eab\u3002 */
    @Synchronized
    fun setImporting(fileNames: Collection<String>, active: Boolean) {
        for (fileName in fileNames) {
            if (fileName.isEmpty()) continue
            if (active) {
                importingAttachments[fileName] = (importingAttachments[fileName] ?: 0) + 1
            } else {
                val next = (importingAttachments[fileName] ?: 0) - 1
                if (next <= 0) {
                    importingAttachments.remove(fileName)
                    discardFile(fileName)
                } else {
                    importingAttachments[fileName] = next
                }
            }
        }
    }

    /** \u4fdd\u5b58\u524d\u8981\u6c42\u6240\u6709\u9644\u4ef6\u5df2\u7ecf\u662f\u672c\u76ee\u5f55\u91cc\u7684\u5b8c\u6574\u666e\u901a\u6587\u4ef6;\u5931\u8d25\u65f6\u4e0d\u6539\u65e7\u8349\u7a3f\u3002 */
    @Synchronized
    fun save(draft: SharedDraft): Boolean {
        if (!valid(draft)) return false
        val (old, oldPending) = readState()
        val next = if (old.any { it.conversationId == draft.conversationId }) {
            old.map { if (it.conversationId == draft.conversationId) draft else it }
        } else old + draft
        val nextPending = oldPending?.takeUnless { it.conversationId == draft.conversationId }
        return write(next, nextPending, old, oldPending)
    }

    /** \u53d1\u9001\u6216\u5220\u9664\u53ea\u6e05\u7406\u6240\u5c5e\u5bf9\u8bdd,\u5176\u4ed6\u4f1a\u8bdd\u7684\u5206\u4eab\u9644\u4ef6\u7ee7\u7eed\u53ef\u7528\u3002 */
    @Synchronized
    fun clear(conversationId: String) {
        val (old, oldPending) = readState()
        val next = old.filterNot { it.conversationId == conversationId }
        val nextPending = oldPending?.takeUnless { it.conversationId == conversationId }
        if (next.size == old.size && nextPending == oldPending) return
        write(next, nextPending, old, oldPending)
    }

    /** \u79fb\u9664\u67d0\u4e2a\u9644\u4ef6([fileName] \u975e\u7a7a)\u6216\u8be5\u5bf9\u8bdd\u7684\u5168\u90e8\u5171\u4eab\u9644\u4ef6([fileName] \u4e3a\u7a7a)\u3002 */
    @Synchronized
    fun removeAttachment(conversationId: String, fileName: String? = null) {
        val old = readState().first.firstOrNull { it.conversationId == conversationId } ?: return
        if (old.attachments.isEmpty()) return
        val remaining = if (fileName == null) emptyList() else old.attachments.filterNot { it.fileName == fileName }
        if (remaining.size == old.attachments.size) return
        if (remaining.isEmpty() && old.text.isBlank()) clear(conversationId) else save(old.copy(attachments = remaining))
    }

    /** \u5c1a\u672a\u7ed1\u5230\u5bf9\u8bdd\u7684\u526f\u672c\u53d6\u6d88\u65f6\u5220\u9664;\u5df2\u7ecf\u4fdd\u5b58\u6210\u529f\u7684\u540c\u4e00\u6587\u4ef6\u4e0d\u80fd\u5220\u3002 */
    @Synchronized
    fun discard(attachment: SharedDraftAttachment?) {
        attachment?.let { discardFile(it.fileName) }
    }

    /** \u6279\u91cf\u6e05\u7406\u5c1a\u672a\u7ed1\u5230\u5bf9\u8bdd\u7684\u9644\u4ef6\u526f\u672c;\u5df2\u4fdd\u5b58\u6216\u5bfc\u5165\u4e2d\u7684\u6587\u4ef6\u4e0d\u52a8\u3002 */
    @Synchronized
    fun discard(attachments: Collection<SharedDraftAttachment>) {
        attachments.forEach { discardFile(it.fileName) }
    }

    private fun discardFile(fileName: String) {
        val (drafts, pending) = readState()
        if (fileName in importingAttachments ||
            drafts.any { d -> d.attachments.any { it.fileName == fileName } } ||
            pending?.attachments?.any { it.fileName == fileName } == true
        ) return
        attachmentFile(fileName)?.delete()
    }

    /** \u6e05\u6389\u590d\u5236\u4e2d\u65ad\u7684\u4e34\u65f6\u6587\u4ef6\u3001\u6ca1\u6765\u5f97\u53ca\u7ed1\u5230\u5bf9\u8bdd\u7684\u526f\u672c\u548c\u635f\u574f\u7684\u5143\u6570\u636e\u3002 */
    @Synchronized
    fun cleanup() {
        val (drafts, pending) = readState()
        if (drafts.isEmpty() && pending == null && metadata.exists()) metadata.delete()
        val retained = retainedFiles(drafts, pending)
        dir.listFiles()?.forEach { f ->
            if (f.name == METADATA || f.name in retained) return@forEach
            if (f.isFile) f.delete()
        }
    }

    private fun retainedFiles(drafts: List<SharedDraft>, pending: SharedDraft?): Set<String> =
        (drafts.flatMap { d -> d.attachments.map(SharedDraftAttachment::fileName) } +
            pending?.attachments.orEmpty().map(SharedDraftAttachment::fileName) +
            importingAttachments.keys).toSet()

    private fun encodeAttachment(attachment: SharedDraftAttachment): JsonObject = buildJsonObject {
        put("file", attachment.fileName)
        put("name", attachment.name)
        put("size", attachment.size)
        put("photo", attachment.photo)
    }

    private fun encodeDraft(draft: SharedDraft): JsonObject = buildJsonObject {
        put("conversation", draft.conversationId)
        put("text", draft.text)
        if (draft.attachments.isNotEmpty()) {
            put("attachments", JsonArray(draft.attachments.map(::encodeAttachment)))
        }
    }

    private fun write(
        drafts: List<SharedDraft>,
        pending: SharedDraft?,
        oldDrafts: List<SharedDraft>,
        oldPending: SharedDraft?,
    ): Boolean {
        dir.mkdirs()
        if (drafts.isEmpty() && pending == null) {
            if (metadata.exists() && !metadata.delete()) return false
        } else {
            val json = buildJsonObject {
                put("drafts", JsonArray(drafts.map(::encodeDraft)))
                pending?.let { put("pending", encodeDraft(it)) }
            }.toString()
            val tmp = File(dir, "$METADATA.tmp")
            val written = runCatching {
                tmp.writeText(json)
                Files.move(tmp.toPath(), metadata.toPath(), StandardCopyOption.REPLACE_EXISTING)
                metadata.isFile && metadata.readText() == json
            }.getOrDefault(false)
            if (!written) {
                tmp.delete()
                return false
            }
        }
        val retained = retainedFiles(drafts, pending)
        (oldDrafts.flatMap { d -> d.attachments.map(SharedDraftAttachment::fileName) } +
            oldPending?.attachments.orEmpty().map(SharedDraftAttachment::fileName))
            .filterNot { it in retained }
            .forEach { attachmentFile(it)?.delete() }
        return true
    }

    fun attachmentFile(fileName: String): File? {
        if (!fileName.matches(FILE)) return null
        val f = File(dir, fileName)
        return f.takeIf { runCatching { it.canonicalFile.parentFile == dir.canonicalFile }.getOrDefault(false) }
    }

    private fun decodeAttachment(fields: JsonObject, requirePhoto: Boolean): SharedDraftAttachment? {
        fun string(obj: JsonObject, key: String) = (obj[key] as? JsonPrimitive)?.contentOrNull
        val photo = if (requirePhoto) {
            string(fields, "photo")?.toBooleanStrictOrNull() ?: return null
        } else true
        return SharedDraftAttachment(
            string(fields, "file") ?: return null,
            string(fields, "name") ?: return null,
            string(fields, "size")?.toLongOrNull() ?: return null,
            photo,
        )
    }

    private fun decodeDraft(o: JsonObject): SharedDraft? {
        fun string(obj: JsonObject, key: String) = (obj[key] as? JsonPrimitive)?.contentOrNull
        val attachments = when {
            "attachments" in o -> {
                val arr = o["attachments"] as? JsonArray ?: return null
                arr.map { element ->
                    val fields = element as? JsonObject ?: return null
                    decodeAttachment(fields, requirePhoto = true) ?: return null
                }
            }
            // \u517c\u5bb9\u65e7\u7248\u5355\u9644\u4ef6\u683c\u5f0f(attachment)\u53ca\u66f4\u65e9\u7684\u5355\u56fe\u7247\u683c\u5f0f(image,\u65e0 photo \u6807\u8bb0)\u3002
            "attachment" in o || "image" in o -> {
                val encoded = o["attachment"] ?: o["image"]
                val fields = encoded as? JsonObject ?: return null
                listOf(decodeAttachment(fields, requirePhoto = "attachment" in o) ?: return null)
            }
            else -> emptyList()
        }
        return SharedDraft(
            string(o, "conversation") ?: return null,
            string(o, "text") ?: return null,
            attachments,
        ).takeIf(::valid)
    }

    private fun readState(): Pair<List<SharedDraft>, SharedDraft?> = runCatching {
        val root = Json.parseToJsonElement(metadata.readText()) as? JsonObject ?: return emptyList<SharedDraft>() to null
        // \u517c\u5bb9\u539f\u6765\u53ea\u6709\u4e00\u4efd\u5206\u4eab\u8349\u7a3f\u7684\u6587\u4ef6\u3002
        val entries = (root["drafts"] as? JsonArray)?.toList() ?: listOf(root)
        val drafts = entries.mapNotNull { (it as? JsonObject)?.let(::decodeDraft) }
        val pending = (root["pending"] as? JsonObject)?.let(::decodeDraft)
        drafts to pending
    }.getOrDefault(emptyList<SharedDraft>() to null)

    private fun valid(draft: SharedDraft): Boolean {
        if (!draft.conversationId.matches(ID) || draft.text.length > MAX_TEXT_CHARS) return false
        if (draft.text.isBlank() && draft.attachments.isEmpty()) return false
        if (draft.attachments.size > MAX_ATTACHMENTS) return false
        val seen = mutableSetOf<String>()
        return draft.attachments.all { attachment ->
            if (!seen.add(attachment.fileName)) return@all false
            val file = attachmentFile(attachment.fileName)?.takeIf { it.isFile } ?: return@all false
            attachment.name.isNotBlank() && attachment.name.length <= 240 && attachment.size >= 0 &&
                attachment.size <= MAX_ATTACHMENT_BYTES && file.length() == attachment.size
        }
    }

    companion object {
        // \u65b0\u5bfc\u5165\u6309\u5f53\u524d\u6863\u4f4d\u68c0\u67e5;\u5df2\u4fdd\u5b58\u8349\u7a3f\u6309\u652f\u6301\u7684\u6700\u9ad8\u6863\u4f4d\u6821\u9a8c,\u8c03\u4f4e\u8bbe\u7f6e\u540e\u4e5f\u4e0d\u4e22\u9644\u4ef6\u3002
        private val MAX_ATTACHMENT_BYTES = FeatureFlags.ATTACHMENT_FILE_LIMIT_MB.max().toLong() shl 20
        const val MAX_TEXT_CHARS = 100_000
        const val MAX_ATTACHMENTS = 9
        private const val METADATA = "draft.json"
        private val ID = Regex("[A-Za-z0-9_-]{1,80}")
        private val FILE = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,159}")
    }
}
