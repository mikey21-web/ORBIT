package com.orbit.assistant.plugin

import android.content.ContentResolver
import android.net.Uri
import com.orbit.assistant.BuildConfig
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipFile

/** \u5b89\u88c5\u5931\u8d25\u7684\u539f\u56e0\u7f16\u7801;\u754c\u9762\u636e\u6b64\u663e\u793a\u5bf9\u5e94\u6587\u6848\u3002 */
class PluginInstallException(
    val code: String,
    message: String? = null,
    cause: Throwable? = null,
) : Exception(message ?: code, cause)

object PluginErrors {
    const val INVALID_PACKAGE = "invalid_package"
    const val UNSAFE_PATH = "unsafe_path"
    const val TOO_LARGE = "too_large"
    const val MISSING_MANIFEST = "missing_manifest"
    const val INVALID_MANIFEST = "invalid_manifest"
    const val IO = "io"
}

/**
 * \u628a\u63d2\u4ef6 zip \u5b89\u5168\u5730\u88c5\u8fdb `files/plugins/<id>/`:
 * \u9632 zip-slip/\u7edd\u5bf9\u8def\u5f84/\u53cd\u659c\u6760/\u8d85\u91cf\u89e3\u538b,\u5148\u89e3\u5230 `.staging`,\u6821\u9a8c\u5b8c\u518d\u539f\u5b50\u6362\u5165;
 * \u540c id \u5347\u7ea7\u65f6\u65e7\u76ee\u5f55\u5148\u79fb\u5230 `.trash`,\u6362\u5165\u5931\u8d25\u53ef\u56de\u6eda\u3002
 */
class PluginInstaller(
    private val filesDir: File,
    private val appVersion: String = BuildConfig.VERSION_NAME,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
    private val cacheDir: File = File(filesDir.parentFile ?: filesDir, "cache"),
) {
    private val pluginsDir: File get() = File(filesDir, "plugins")

    /** SAF \u9009\u4e2d\u7684 zip:\u5148\u590d\u5236\u5230\u7f13\u5b58,\u518d\u8d70 [installZip]\u3002\u590d\u5236/\u89e3\u6790\u90fd\u5728\u8c03\u7528\u65b9\u7684 IO \u7ebf\u7a0b\u4e0a\u3002 */
    fun install(uri: Uri, resolver: ContentResolver): Result<PluginRecord> = runCatching {
        val dir = File(cacheDir, "plugin-install").apply { mkdirs() }
        val temp = File(dir, "${UUID.randomUUID()}.zip")
        try {
            val input = resolver.openInputStream(uri)
                ?: throw PluginInstallException(PluginErrors.IO, "cannot open the selected file")
            input.use { from -> temp.outputStream().use { from.copyTo(it) } }
            if (temp.length() > maxBytes) throw PluginInstallException(PluginErrors.TOO_LARGE, "zip is too large")
            installZipOrThrow(temp)
        } finally {
            temp.delete()
        }
    }

    /** \u6d4b\u8bd5\u4e0e\u5185\u90e8\u4f7f\u7528\u7684\u5165\u53e3:\u76f4\u63a5\u88c5\u4e00\u4e2a\u672c\u5730 zip \u6587\u4ef6\u3002 */
    fun installZip(zip: File): Result<PluginRecord> = runCatching { installZipOrThrow(zip) }

    private fun installZipOrThrow(zip: File): PluginRecord {
        pluginsDir.mkdirs()
        val token = UUID.randomUUID().toString()
        val staging = File(File(pluginsDir, STAGING), token)
        val trash = File(File(pluginsDir, TRASH), token)
        var manifest: PluginManifest? = null
        try {
            ZipFile(zip).use { zf ->
                val entries = zf.entries().toList()
                if (entries.isEmpty()) throw PluginInstallException(PluginErrors.MISSING_MANIFEST, "zip is empty")
                if (entries.size > MAX_ENTRIES) throw PluginInstallException(PluginErrors.TOO_LARGE, "too many files")
                for (e in entries) checkName(e.name)
                val manifestEntry = entries.firstOrNull { it.name == MANIFEST }
                    ?: throw PluginInstallException(PluginErrors.MISSING_MANIFEST, "manifest.json missing at the root")
                val text = zf.getInputStream(manifestEntry).use { it.readLimited(MANIFEST_LIMIT) }
                val parsed = try {
                    PluginManifest.parse(text)
                } catch (e: Exception) {
                    throw PluginInstallException(PluginErrors.INVALID_MANIFEST, "manifest.json is not valid", e)
                }
                val problems = parsed.validate(appVersion)
                if (problems.isNotEmpty()) {
                    throw PluginInstallException(problems.first(), "manifest rejected: ${problems.joinToString()}")
                }
                manifest = parsed

                staging.mkdirs()
                val base = staging.canonicalPath + File.separator
                var total = 0L
                for (e in entries) {
                    val name = checkName(e.name)
                    if (e.isDirectory || e.name.endsWith("/")) {
                        File(staging, name).mkdirs()
                        continue
                    }
                    val out = File(staging, name).canonicalFile
                    if (!out.path.startsWith(base)) throw PluginInstallException(PluginErrors.UNSAFE_PATH, "entry escapes the package: ${e.name}")
                    out.parentFile?.mkdirs()
                    zf.getInputStream(e).use { from ->
                        out.outputStream().use { to ->
                            total += copyLimited(from, to, maxBytes - total)
                        }
                    }
                }
            }

            val m = manifest!!
            for (s in m.skills) {
                if (!File(staging, "${s.path}/SKILL.md").isFile) {
                    throw PluginInstallException(PluginErrors.INVALID_MANIFEST, "skill ${s.name} has no SKILL.md")
                }
            }

            val target = File(pluginsDir, m.id)
            val replaced = target.exists()
            if (replaced) {
                trash.parentFile?.mkdirs()
                if (!target.renameTo(trash)) throw PluginInstallException(PluginErrors.IO, "could not move the old version aside")
            }
            if (!staging.renameTo(target)) {
                if (replaced) trash.renameTo(target)
                throw PluginInstallException(PluginErrors.IO, "could not move the new version into place")
            }
            if (trash.exists()) trash.deleteRecursively()
            return PluginRecord(
                id = m.id,
                name = m.name,
                version = m.version,
                enabled = true,
                installedAt = System.currentTimeMillis(),
                skillNames = m.skills.map { it.name },
                description = m.description,
                permissions = m.permissions,
            )
        } finally {
            if (staging.exists()) staging.deleteRecursively()
        }
    }

    /** \u62d2\u7edd\u7edd\u5bf9\u8def\u5f84\u3001\u53cd\u659c\u6760\u3001\u76d8\u7b26\u3001`.`/`..` \u6bb5;\u8fd4\u56de\u53bb\u6389\u7ed3\u5c3e `/` \u7684\u76f8\u5bf9\u8def\u5f84\u3002 */
    private fun checkName(raw: String): String {
        if (raw.isEmpty() || raw.startsWith("/") || raw.startsWith("\\")) {
            throw PluginInstallException(PluginErrors.UNSAFE_PATH, "absolute path: $raw")
        }
        if (raw.contains('\\') || raw.contains(':')) {
            throw PluginInstallException(PluginErrors.UNSAFE_PATH, "unsafe path: $raw")
        }
        val name = raw.removeSuffix("/")
        if (name.isEmpty()) throw PluginInstallException(PluginErrors.UNSAFE_PATH, "empty path")
        val parts = name.split('/')
        if (parts.any { it.isEmpty() || it == "." || it == ".." }) {
            throw PluginInstallException(PluginErrors.UNSAFE_PATH, "path escape: $raw")
        }
        return name
    }

    private fun InputStream.readLimited(limit: Int): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = read(buf)
            if (n < 0) break
            total += n
            if (total > limit) throw PluginInstallException(PluginErrors.TOO_LARGE, "manifest is too large")
            out.write(buf, 0, n)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    /** \u8bfb [remaining] \u5b57\u8282\u4ee5\u5185;\u8d85\u51fa\u629b [PluginErrors.TOO_LARGE]\u3002\u8fd4\u56de\u5b9e\u9645\u8bfb\u53d6\u5b57\u8282\u6570\u3002 */
    private fun copyLimited(input: InputStream, output: java.io.OutputStream, remaining: Long): Long {
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > remaining) throw PluginInstallException(PluginErrors.TOO_LARGE, "package is too large")
            output.write(buf, 0, n)
        }
        return total
    }

    companion object {
        const val DEFAULT_MAX_BYTES = 20L * 1024 * 1024
        const val MANIFEST_LIMIT = 256 * 1024
        const val MAX_ENTRIES = 2000
        const val MANIFEST = "manifest.json"
        private const val STAGING = ".staging"
        private const val TRASH = ".trash"
    }
}
