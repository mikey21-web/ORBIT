package com.orbit.assistant.media

import android.content.Context
import android.graphics.BitmapFactory
import com.orbit.assistant.cap.image.ImageExporter
import com.orbit.assistant.cap.sandbox.Attachments
import com.orbit.assistant.cap.sandbox.SandboxDirs
import com.orbit.assistant.core.cap.image.ImagePort
import com.orbit.assistant.core.cap.image.SavedImage
import com.orbit.assistant.core.cap.image.StoredImage
import com.orbit.assistant.core.chat.GeneratedPhoto
import com.orbit.assistant.core.model.GeneratedImage
import com.orbit.assistant.core.model.ImageCapabilities
import com.orbit.assistant.core.model.ImageError
import com.orbit.assistant.core.model.ImageModel
import com.orbit.assistant.core.model.ImageReference
import com.orbit.assistant.core.model.ImageRequest
import com.orbit.assistant.core.model.ImageResponse
import com.orbit.assistant.core.workspace.SandboxPaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/**
 * \u56fe\u7247\u80fd\u529b\u7684\u624b\u673a\u5b9e\u73b0:\u6a21\u578b\u8c03\u7528\u76f4\u63a5\u7528 [model];\u4ea7\u7269\u7ecf\u5de5\u4f5c\u533a\u6587\u4ef6\u95f8\u95e8\u5199\u8fdb `out/images/`;
 * \u5b58\u76f8\u518c\u8d70 [ImageExporter](MediaStore Pictures/Orbit,\u4e0d\u9700\u8981\u5b58\u50a8\u6743\u9650)\u3002
 * [onGenerated]/[onSaved] \u628a\u7ed3\u679c\u4ea4\u7ed9\u4efb\u52a1,\u804a\u5929\u91cc\u636e\u6b64\u51fa\u73b0\u7167\u7247\u683c\u5b50\u4e0e\u300c\u5df2\u5b58\u5165\u76f8\u518c\u300d\u5361\u7247\u3002
 */
class AndroidImagePort(
    private val context: Context,
    private val conversationId: String,
    private val model: ImageModel,
    override val capabilities: ImageCapabilities,
    private val onGenerated: (GeneratedPhoto) -> Unit = {},
    private val onSaved: (SavedImage) -> Unit = {},
) : ImagePort {
    override val modelName: String get() = model.name

    private val dirs by lazy { SandboxDirs(context) }
    private val workspace: File by lazy { dirs.workspace(com.orbit.assistant.chat.WorkspaceResolver.resolveFor(context, conversationId)) }

    override suspend fun generate(request: ImageRequest): ImageResponse = model.generate(request)

    override suspend fun readReference(path: String): ImageReference {
        val rel = relative(path) ?: throw ImageError.Unsupported("the path must be under ${SandboxPaths.WORKSPACE}")
        return dirs.tree.shared {
            withContext(Dispatchers.IO) {
                dirs.gate.openRead(workspace, rel).use { g ->
                    if (g.size > MAX_REFERENCE_BYTES) throw ImageError.TooLarge(g.size)
                    val bytes = g.read(0, g.size.toInt())
                    val mime = imageMime(bytes) ?: throw ImageError.BadImage("$path is not a PNG, JPEG or WebP image")
                    ImageReference(bytes, mime)
                }
            }
        }
    }

    override suspend fun store(image: GeneratedImage, nameHint: String?, prompt: String): StoredImage {
        val name = baseName(nameHint, prompt, image.mime)
        return dirs.tree.shared {
            withContext(Dispatchers.IO) {
                val (actual, g) = dirs.gate.createNumbered(workspace, DIRECTORY, name)
                try {
                    g.write(image.bytes)
                    val path = "${SandboxPaths.WORKSPACE}/$DIRECTORY/$actual"
                    onGenerated(GeneratedPhoto(path, image.width, image.height, prompt, System.currentTimeMillis()))
                    StoredImage(path, image.bytes.size, image.width, image.height)
                } finally {
                    g.close()
                }
            }
        }
    }

    override suspend fun saveToGallery(path: String, name: String?): SavedImage {
        val rel = relative(path) ?: throw ImageError.Unsupported("the path must be under ${SandboxPaths.WORKSPACE}")
        return dirs.tree.shared {
            withContext(Dispatchers.IO) {
                val bytes = dirs.gate.openRead(workspace, rel).use { g ->
                    if (g.size > MAX_GALLERY_BYTES) throw ImageError.TooLarge(g.size)
                    g.read(0, g.size.toInt())
                }
                val mime = imageMime(bytes) ?: throw ImageError.BadImage("$path is not a PNG, JPEG or WebP image")
                val saved = ImageExporter(context).save(bytes, mime, name ?: path.substringAfterLast('/'))
                onSaved(saved)
                saved
            }
        }
    }

    /** `/workspace/...` → \u5de5\u4f5c\u533a\u91cc\u7684\u76f8\u5bf9\u8def\u5f84;\u8d8a\u754c\u3001\u7a7a\u6bb5\u3001`.`\u3001`..` \u90fd\u4e0d\u6536\u3002 */
    private fun relative(path: String): String? {
        val prefix = SandboxPaths.WORKSPACE + "/"
        val p = path.trim()
        if (!p.startsWith(prefix)) return null
        val rel = p.removePrefix(prefix)
        if (rel.isEmpty()) return null
        if (rel.split('/').any { it.isEmpty() || it == "." || it == ".." }) return null
        return rel
    }

    /** \u6587\u4ef6\u540d\u63d0\u793a:\u53bb\u6389\u8def\u5f84\u5206\u9694\u7b26\u7b49\u5371\u9669\u5b57\u7b26,\u6ca1\u6709\u6269\u5c55\u540d\u65f6\u6309\u56fe\u7247\u7c7b\u578b\u8865\u4e0a\u3002 */
    private fun baseName(hint: String?, prompt: String, mime: String): String {
        val raw = hint?.takeIf { it.isNotBlank() } ?: prompt.lineSequence().firstOrNull().orEmpty().take(24)
        val safe = Attachments.safeName(raw).ifBlank { "image" }
        return if (safe.substringAfterLast('.', "").isEmpty()) "$safe.${extensionOf(mime)}" else safe
    }

    private fun imageMime(bytes: ByteArray): String? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        return opts.outMimeType?.takeIf { it.startsWith("image/") && (opts.outWidth > 0 || opts.outHeight > 0) }
    }

    private fun extensionOf(mime: String): String = when (mime.substringAfter('/', "").lowercase()) {
        "jpeg", "jpg" -> "jpg"
        "webp" -> "webp"
        "gif" -> "gif"
        else -> "png"
    }

    private companion object {
        const val DIRECTORY = "out/images"
        const val MAX_REFERENCE_BYTES = 10L * 1024 * 1024
        const val MAX_GALLERY_BYTES = 20L * 1024 * 1024
    }
}
