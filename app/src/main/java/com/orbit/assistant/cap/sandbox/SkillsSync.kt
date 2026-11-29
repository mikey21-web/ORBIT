package com.orbit.assistant.cap.sandbox

import androidx.annotation.VisibleForTesting
import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import com.orbit.assistant.core.cap.sandbox.RootfsExtractor
import com.orbit.assistant.core.workspace.SandboxError
import com.orbit.assistant.core.workspace.SandboxPaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.security.MessageDigest

/**
 * \u628a\u968f App \u6253\u5305\u7684\u6280\u80fd\u811a\u672c(\u6e05\u5355 + \u6e05\u5355\u5217\u51fa\u7684\u6587\u4ef6)\u540c\u6b65\u5230 `files/sandbox/skills/`,\u6c99\u7bb1\u91cc\u662f `/opt/orbit/skills`\u3002
 * \u8fd9\u4e2a\u76ee\u5f55\u5728\u6c99\u7bb1\u91cc\u5199\u5f97\u52a8(PRoot \u7684\u7ed1\u5b9a\u662f\u53ef\u5199\u7684),\u6240\u4ee5\u6bcf\u6b21\u90fd\u6309\u78c1\u76d8\u4e0a\u5b9e\u9645\u7684\u5185\u5bb9\u6838\u5bf9:\u548c\u6253\u5305\u7684\u4e00\u6a21\u4e00\u6837\u624d\u4e0d\u52a8;
 * \u591a\u51fa\u3001\u7f3a\u5c11\u3001\u6539\u8fc7\u7684\u6587\u4ef6,\u6216\u51fa\u73b0\u94fe\u63a5\u7b49\u975e\u666e\u901a\u6587\u4ef6,\u90fd\u5148\u5728\u65c1\u8fb9\u5199\u4e00\u4efd\u65b0\u7684\u518d\u6574\u4f53\u6362\u4e0a\u3002
 *
 * \u5e76\u884c\u4efb\u52a1:\u540c\u6b65\u7531 [lock] \u4e32\u884c;\u6362\u76ee\u5f55\u7684\u90a3\u4e00\u523b,\u53e6\u4e00\u4e2a\u4efb\u52a1\u91cc\u6b63\u5728\u542f\u52a8\u7684\u811a\u672c\u53ef\u80fd\u627e\u4e0d\u5230\u6587\u4ef6\u800c\u62a5\u9519(\u7167\u5b9e\u8fd4\u56de),
 * \u5df2\u7ecf\u5728\u8dd1\u7684\u89e3\u91ca\u5668\u65e9\u628a\u811a\u672c\u8bfb\u8fdb\u53bb\u4e86,\u4e0d\u53d7\u5f71\u54cd\u3002run_bundled_script \u8dd1\u4e4b\u524d\u8fd8\u4f1a\u518d\u9010\u5b57\u8282\u6838\u5bf9\u4e00\u6b21([matches])\u3002
 */
object SkillsSync {
    private val lock = Mutex()
    private val packaged by lazy { GuideCatalog.loadBundled().scriptFiles() }

    /** \u53ea\u7ed9\u771f\u673a\u6d4b\u8bd5\u7528:\u4e34\u65f6\u52a0\u4e00\u4e2a\u6d4b\u8bd5\u6280\u80fd\u3002\u6b63\u5f0f\u4ee3\u7801\u4e0d\u8bbe\u5b83\u3002 */
    @VisibleForTesting
    @Volatile var extraForTests: Map<String, ByteArray> = emptyMap()

    val bundled: Map<String, ByteArray> get() = if (extraForTests.isEmpty()) packaged else packaged + extraForTests

    /**
     * \u548c\u5b89\u88c5\u3001\u91cd\u7f6e\u7ecf [SandboxTree] \u4e92\u65a5(\u5b89\u88c5\u91cc\u7684\u8fd9\u4e00\u6b65\u5c31\u5728\u5b89\u88c5\u6301\u6709\u7684\u8bb8\u53ef\u91cc\u8dd1);[proceed] \u5728\u62ff\u5230\u8bb8\u53ef\u540e\u518d\u770b\u4e00\u6b21:
     * \u7b49\u8bb8\u53ef\u671f\u95f4\u8fd0\u884c\u73af\u5883\u88ab\u91cd\u7f6e\u4e86(\u4e0d\u518d\u5c31\u7eea)\u5c31\u4e0d\u5199,\u514d\u5f97\u5728\u521a\u5220\u7a7a\u7684\u76ee\u5f55\u91cc\u53c8\u5efa\u51fa\u6280\u80fd\u76ee\u5f55\u3002
     */
    suspend fun sync(dirs: SandboxDirs, files: Map<String, ByteArray> = bundled, proceed: () -> Boolean = { true }) = dirs.tree.shared { lock.withLock {
        withContext(Dispatchers.IO) {
            if (!proceed()) return@withContext
            if (onDisk(dirs)?.let(::hashOf) == hashOf(files)) return@withContext
            val staging = File(dirs.root, "skills.new")
            RootfsExtractor.deleteTree(staging)
            staging.mkdirs()
            for ((rel, bytes) in files) {
                // \u8def\u5f84\u6765\u81ea\u6253\u5305\u7684\u6e05\u5355;\u7167\u6837\u6309\u89c4\u5219\u89e3\u6790,\u4e0d\u8ba9\u5b83\u5199\u5230\u76ee\u5f55\u5916\u9762
                val f = SandboxPaths.resolveHost(staging, rel) ?: continue
                f.parentFile?.mkdirs()
                f.writeBytes(bytes)
            }
            // \u6280\u80fd\u76ee\u5f55\u6c99\u7bb1\u5199\u5f97\u52a8:\u6574\u68f5\u5220\u8981\u6309\u53e5\u67c4\u8d70,\u4e2d\u9014\u88ab\u6362\u6210\u94fe\u63a5\u7684\u76ee\u5f55\u4e0d\u8ddf\u8fdb\u53bb
            dirs.gate.deleteTree(dirs.root, dirs.skills.name)
            check(staging.renameTo(dirs.skills)) { "could not move synced skills into place" }
            // \u65e7\u7248\u672c\u6309\u6807\u8bb0\u6587\u4ef6\u5224\u65ad,\u5df2\u4e0d\u518d\u4f7f\u7528
            File(dirs.root, "skills.sha256").delete()
        }
    } }

    /** [rel] \u5728\u78c1\u76d8\u4e0a(\u7ecf\u5173\u53e3\u8bfb,\u4e0d\u8ddf\u968f\u94fe\u63a5)\u4e0e\u6253\u5305\u7684 [expected] \u9010\u5b57\u8282\u76f8\u540c\u3002 */
    internal fun matches(dirs: SandboxDirs, rel: String, expected: ByteArray): Boolean = try {
        dirs.gate.openRead(dirs.skills, rel).use { g -> g.size == expected.size.toLong() && g.read(0, expected.size).contentEquals(expected) }
    } catch (e: SandboxError) {
        false
    } catch (e: IOException) {
        false
    }

    /** \u76ee\u5f55\u91cc\u6240\u6709\u6587\u4ef6(\u76f8\u5bf9\u8def\u5f84 → \u5185\u5bb9);\u6709\u94fe\u63a5\u3001\u7279\u6b8a\u6587\u4ef6\u3001\u8fc7\u5927\u6216\u8bfb\u4e0d\u4e86\u65f6\u4e3a null(\u4e00\u5f8b\u5f53\u4f5c\u4e0d\u4e00\u81f4)\u3002\u5217\u76ee\u5f55\u53ea\u4e3a\u627e\u540d\u5b57,\u5185\u5bb9\u7ecf\u5173\u53e3\u8bfb\u3002 */
    private fun onDisk(dirs: SandboxDirs): Map<String, ByteArray>? {
        val base = dirs.skills.toPath()
        if (!Files.isDirectory(base, LinkOption.NOFOLLOW_LINKS)) return null
        val out = HashMap<String, ByteArray>()
        var total = 0L
        return try {
            Files.walk(base).use { paths ->
                for (p in paths) {
                    if (p == base || Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)) continue
                    if (!Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)) return null
                    val rel = base.relativize(p).joinToString("/")
                    out[rel] = dirs.gate.openRead(dirs.skills, rel).use { g ->
                        total += g.size
                        if (total > MAX_ON_DISK) return null
                        g.read(0, g.size.toInt())
                    }
                }
            }
            out
        } catch (e: SandboxError) {
            null
        } catch (e: IOException) {
            null
        } catch (e: java.io.UncheckedIOException) {
            null
        }
    }

    /** \u6253\u5305\u7684\u6280\u80fd\u811a\u672c\u8fdc\u5c0f\u4e8e\u6b64;\u6c99\u7bb1\u91cc\u585e\u8fdb\u6765\u7684\u5927\u6587\u4ef6\u4e0d\u8bfb\u8fdb\u5185\u5b58,\u76f4\u63a5\u5f53\u4e0d\u4e00\u81f4\u91cd\u65b0\u540c\u6b65\u3002 */
    private const val MAX_ON_DISK = 64L shl 20

    internal fun hashOf(files: Map<String, ByteArray>): String {
        val md = MessageDigest.getInstance("SHA-256")
        for ((rel, bytes) in files.toSortedMap()) {
            md.update(rel.toByteArray(Charsets.UTF_8)); md.update(0)
            md.update(bytes.size.toString().toByteArray()); md.update(0)
            md.update(bytes)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
