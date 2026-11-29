package com.orbit.assistant.core.export

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** \u6682\u5b58\u76ee\u5f55\u4e0e\u6700\u7ec8\u5305\u4e4b\u95f4\u7684\u90a3\u4e00\u6b65:\u6e05\u5355\u3001\u6821\u9a8c\u548c\u3001zip\u3002 */
object ExportPackage {
    const val MANIFEST = "manifest.json"

    /** \u6682\u5b58\u76ee\u5f55\u91cc\u9664\u6e05\u5355\u4ee5\u5916\u7684\u6761\u76ee,\u6309\u8def\u5f84\u6392\u5e8f;\u94fe\u63a5\u4e0d\u8ddf\u7740\u8d70\u3002 */
    fun contentEntries(root: File): List<ManifestEntry> = files(root)
        .filter { it.relativeTo(root).invariantSeparatorsPath != MANIFEST }
        .map { file ->
            val path = file.relativeTo(root).invariantSeparatorsPath
            ManifestEntry(ExportNames.entryPath(path), file.length(), sha256(file))
        }

    fun writeManifest(root: File, manifest: ExportManifest) {
        root.mkdirs()
        File(root, MANIFEST).writeText(ExportManifestJson.encode(manifest))
    }

    /** \u6682\u5b58\u76ee\u5f55\u6574\u4e2a\u6253\u6210 zip;\u6e05\u5355\u5fc5\u987b\u5df2\u7ecf\u5199\u597d\u3002 */
    fun zip(root: File, out: File) {
        out.parentFile?.mkdirs()
        ZipOutputStream(BufferedOutputStream(FileOutputStream(out))).use { zip ->
            for (file in files(root)) {
                val path = ExportNames.entryPath(file.relativeTo(root).invariantSeparatorsPath)
                zip.putNextEntry(ZipEntry(path))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /** \u5355\u6587\u4ef6\u8f93\u51fa:\u6682\u5b58\u91cc\u9664\u6e05\u5355\u5916\u53ea\u6709\u4e00\u4e2a\u6587\u4ef6\u65f6\u590d\u5236\u5b83\u3002 */
    fun copySingle(root: File, out: File): Boolean {
        val single = files(root).filter { it.relativeTo(root).invariantSeparatorsPath != MANIFEST }
        if (single.size != 1) return false
        out.parentFile?.mkdirs()
        single.single().copyTo(out, overwrite = true)
        return true
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** \u53ea\u6536\u666e\u901a\u6587\u4ef6;\u7b26\u53f7\u94fe\u63a5\u4e0d\u8ddf,\u76ee\u5f55\u4e0d\u9012\u5f52\u8fdb\u53bb\u518d\u7ed5\u56de\u6765\u3002 */
    private fun files(root: File): List<File> {
        if (!root.isDirectory) return emptyList()
        return root.walkTopDown()
            .onEnter { it == root || !Files.isSymbolicLink(it.toPath()) }
            .filter { it.isFile && !Files.isSymbolicLink(it.toPath()) }
            .sortedBy { it.relativeTo(root).invariantSeparatorsPath }
            .toList()
    }
}
