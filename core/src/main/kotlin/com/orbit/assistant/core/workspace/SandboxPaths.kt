package com.orbit.assistant.core.workspace

import java.io.File
import java.nio.file.Files

/** \u6a21\u578b\u53ea\u770b\u5230\u6c99\u7bb1\u91cc\u7684\u8def\u5f84;\u8fd9\u91cc\u89c4\u8303\u5316\u5e76\u5224\u65ad\u8d8a\u754c\u3002 */
object SandboxPaths {
    const val WORKSPACE = "/workspace"
    const val SKILLS = "/opt/orbit/skills"
    /** \u5404\u5de5\u4f5c\u533a\u5171\u4eab\u3001\u6c99\u7bb1\u53ef\u5199\u7684 MCP \u5305\u7f13\u5b58(\u53ea\u7ecf\u7ed1\u5b9a\u6302\u8f7d\u7531\u547d\u4ee4\u5199,\u4e0d\u8fdb normalize/isWritable \u7684\u6865\u5206\u4eab)\u3002 */
    const val MCP_CACHE = "/opt/orbit/mcp-cache"

    /** \u5355\u4e2a\u6587\u4ef6\u540d:\u4e0d\u542b\u8def\u5f84\u5206\u9694\u7b26\u3001\u63a7\u5236\u5b57\u7b26\u3001\u683c\u5f0f\u5b57\u7b26(\u6539\u5199\u65b9\u5411\u3001\u96f6\u5bbd\u7b49,\u80fd\u8ba9\u663e\u793a\u7684\u540d\u5b57\u548c\u5b9e\u9645\u7684\u5bf9\u4e0d\u4e0a)\u4e0e\u884c/\u6bb5\u5206\u9694\u7b26\u3002 */
    fun plainName(n: String): Boolean =
        n.isNotEmpty() && '/' !in n && '\\' !in n && n != "." && n != ".." &&
            n.codePoints().noneMatch(::hiddenChar)

    /** \u63a7\u5236\u5b57\u7b26\u3001\u683c\u5f0f\u5b57\u7b26(Cf)\u4e0e U+2028/U+2029\u3002 */
    fun hiddenChar(cp: Int): Boolean =
        Character.isISOControl(cp) || Character.getType(cp) == Character.FORMAT.toInt() || cp == 0x2028 || cp == 0x2029

    /** \u76f8\u5bf9\u8def\u5f84\u4ee5 [cwd] \u4e3a\u57fa;\u89c4\u8303\u5316\u540e\u4e0d\u5728 [WORKSPACE] \u6216 [SKILLS] \u4e0b\u8fd4\u56de null\u3002 */
    fun normalize(path: String, cwd: String = WORKSPACE): String? {
        if (path.isEmpty() || '\u0000' in path) return null
        val parts = ArrayDeque<String>()
        for (seg in (if (path.startsWith("/")) path else "$cwd/$path").split('/')) when (seg) {
            "", "." -> Unit
            ".." -> parts.removeLastOrNull() ?: return null
            else -> parts.addLast(seg)
        }
        val n = "/" + parts.joinToString("/")
        return n.takeIf { under(it, WORKSPACE) || under(it, SKILLS) }
    }

    /** \u53ea\u6709\u5de5\u4f5c\u533a\u53ef\u5199;\u6280\u80fd\u76ee\u5f55\u53ea\u8bfb\u3002 */
    fun isWritable(normalized: String): Boolean = under(normalized, WORKSPACE)

    /**
     * [root] \u4e0b\u7684 [sandboxRel];\u9010\u6bb5\u68c0\u67e5\u7b26\u53f7\u94fe\u63a5:\u6307\u5230 [root] \u5916\u9762\u7684\u3001\u76ee\u6807\u4e0d\u5b58\u5728\u7684(\u5199\u4e0b\u53bb\u4f1a\u843d\u5230\u54ea\u91cc\u770b\u4e0d\u51fa\u6765)\u4e00\u5f8b null,
     * \u6700\u7ec8\u7684 canonicalFile \u4e5f\u5fc5\u987b\u4ecd\u5728 [root] \u4e0b\u3002
     */
    fun resolveHost(root: File, sandboxRel: String): File? {
        val base = root.canonicalFile
        var cur = base
        for (seg in sandboxRel.split('/')) {
            if (seg.isEmpty() || seg == ".") continue
            if (seg == "..") return null
            cur = File(cur, seg)
            val p = cur.toPath()
            if (Files.isSymbolicLink(p)) {
                if (!Files.exists(p)) return null
                cur = cur.canonicalFile
                if (!inside(cur, base)) return null
            }
        }
        return cur.canonicalFile.takeIf { inside(it, base) }
    }

    private fun under(p: String, root: String) = p == root || p.startsWith("$root/")
    private fun inside(f: File, base: File) = f == base || f.path.startsWith(base.path + File.separator)
}
