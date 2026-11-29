package com.orbit.assistant.cap.phone.shell

import java.io.File

/**
 * \u88ab Orbit \u9759\u97f3\u7684 App → \u9759\u97f3\u524d\u7684 PLAY_AUDIO \u6a21\u5f0f,\u540c\u65f6\u843d\u5728\u6587\u4ef6\u91cc:\u5185\u7f6e\u52a9\u624b\u8fdb\u7a0b\u5728\u9759\u97f3\u4e2d\u88ab\u6740\u3001
 * \u624b\u673a\u91cd\u542f\u540e,\u4e0b\u6b21\u542f\u52a8\u9760\u8fd9\u4efd\u8bb0\u5f55\u628a\u58f0\u97f3\u8fd8\u56de\u53bb\u3002\u9759\u97f3\u65f6\u8bb0\u3001\u6062\u590d\u6210\u529f\u540e\u5220;\u6587\u4ef6\u8bfb\u5199\u5931\u8d25\u65f6\u9000\u56de\u53ea\u5728\u5185\u5b58\u91cc\u8bb0\u3002
 * \u53ea\u6709\u8bb0\u5f55\u91cc\u7684\u5305\u4f1a\u88ab\u6062\u590d,\u522b\u4eba\u8bbe\u7684\u503c\u4e00\u6982\u4e0d\u78b0\u3002\u8bb0\u5f55\u7684\u952e\u89c1 [AppAudioKey]:\u53e6\u4e00\u4efd\u7528\u6237\u91cc\u7684\u90a3\u4efd\u5355\u72ec\u4e00\u9879\u3002
 */
class AudioMuteLedger(private val file: File?) {
    private val modes = LinkedHashMap<String, String>()

    init {
        val text = runCatching { file?.takeIf { it.isFile }?.readText() }.getOrNull().orEmpty()
        modes.putAll(parse(text))
    }

    fun contains(packageName: String): Boolean = packageName in modes
    operator fun get(packageName: String): String? = modes[packageName]
    fun packages(): List<String> = modes.keys.toList()

    fun put(packageName: String, mode: String) {
        modes[packageName] = mode
        save()
    }

    fun remove(packageName: String) {
        if (modes.remove(packageName) != null) save()
    }

    /** \u628a\u8bb0\u5f55\u91cc\u7684\u6bcf\u4e2a\u5305\u6062\u590d\u6210 [restoreMode];[write] \u8fd4\u56de true \u624d\u5220\u8bb0\u5f55,\u5931\u8d25\u7684\u7559\u7740\u4e0b\u6b21\u518d\u8bd5\u3002\u8fd4\u56de\u662f\u5426\u5168\u90e8\u6062\u590d\u3002 */
    fun restoreAll(write: (packageName: String, mode: String) -> Boolean): Boolean {
        packages().forEach { pkg -> if (write(pkg, restoreMode(modes.getValue(pkg)))) remove(pkg) }
        return modes.isEmpty()
    }

    private fun save() {
        val f = file ?: return
        runCatching {
            if (modes.isEmpty()) {
                f.delete()
            } else {
                val tmp = File(f.parentFile, f.name + ".tmp")
                tmp.writeText(format(modes))
                if (!tmp.renameTo(f)) error("rename failed")
            }
        }
    }

    companion object {
        private val LINE = Regex("""([A-Za-z0-9_.]+(?:@[0-9]+)?) ([a-z_]+)""")

        /**
         * \u6062\u590d\u65f6\u5199\u56de\u7684\u6a21\u5f0f\u3002\u539f\u6765\u660e\u786e\u662f allow/ignore/deny \u7b49\u7684\u7167\u539f\u6837\u5199\u56de;\u6ca1\u8bbe\u7f6e\u8fc7(\u89e3\u6790\u51fa default)\u7684\u5199 allow:
         * \u5b89\u5353\u91cc\u97f3\u9891\u7cfb\u7edf\u53ea\u8ba4 PLAY_AUDIO \u4e3a allow \u624d\u653e\u58f0\u97f3,\u663e\u5f0f\u7684 default \u4f1a\u8ba9 App \u4e00\u76f4\u6ca1\u58f0\u97f3,
         * \u800c\u6ca1\u8bbe\u7f6e\u8fc7\u65f6\u7cfb\u7edf\u53d6\u7684\u9ed8\u8ba4\u503c\u672c\u6765\u5c31\u662f allow,\u5199 allow \u540e `appops get` \u4e5f\u56de\u5230\u300c\u6ca1\u8bbe\u7f6e\u300d\u3002
         * \u8bb0\u5f55\u91cc\u51fa\u73b0 default \u53ea\u6709\u4e24\u79cd\u6765\u6e90:\u9759\u97f3\u524d\u6ca1\u8bbe\u7f6e\u8fc7,\u6216\u65e7\u7248\u672c\u5199\u574f\u540e\u53c8\u88ab\u8bb0\u4e0b,\u4e24\u79cd\u6539\u6210 allow \u90fd\u4e0d\u4f1a\u8bef\u4f24\u3002
         */
        fun restoreMode(prior: String?): String = if (prior.isNullOrEmpty() || prior == "default") "allow" else prior

        /** `appops get <pkg> PLAY_AUDIO` \u7684\u8f93\u51fa:"PLAY_AUDIO: ignore; time=..." → "ignore";"No operations." → null(\u6ca1\u8bbe\u7f6e\u8fc7)\u3002 */
        fun parseSetMode(output: String): String? = Regex("""PLAY_AUDIO:\s*([a-z_]+)""").find(output)?.groupValues?.get(1)

        /** \u56de\u8bfb\u65f6\u533a\u5206\u672a\u8bbe\u7f6e(\u9ed8\u8ba4 allow)\u4e0e\u663e\u5f0f\u7684 default\u3002 */
        internal fun readMode(output: String): String? = parseSetMode(output)
            ?: Regex("""(?m)^Default mode: ([a-z_]+)$""").find(output)?.groupValues?.get(1)
            ?: "allow".takeIf { output.trim() == "No operations." }

        internal fun format(modes: Map<String, String>): String = modes.entries.joinToString("") { "${it.key} ${it.value}\n" }

        internal fun parse(text: String): Map<String, String> =
            text.lineSequence().mapNotNull { LINE.matchEntire(it.trim())?.destructured }
                .associate { (pkg, mode) -> pkg to mode }
    }
}

/**
 * \u4e00\u9879\u9759\u97f3\u7684\u952e\u3002PLAY_AUDIO \u6309\u300c\u5305 + \u7528\u6237\u300d\u5206\u5f00\u8bbe:\u672c\u6765\u90a3\u4efd(Orbit \u6240\u5728\u7528\u6237\u91cc\u7684)\u5c31\u662f\u5305\u540d,
 * \u88c5\u5728\u53e6\u4e00\u4efd\u7528\u6237\u91cc\u7684\u90a3\u4efd(\u5206\u8eab\u3001\u5de5\u4f5c\u8d44\u6599)\u662f\u300c\u5305\u540d@\u7528\u6237\u7f16\u53f7\u300d,\u4e24\u4efd\u5404\u8bb0\u5404\u7684\u539f\u503c\u3001\u5404\u81ea\u6062\u590d\u3002
 */
object AppAudioKey {
    private val KEY = Regex("""([A-Za-z0-9_.]+)(?:@([0-9]+))?""")

    /** [user] \u4e3a\u7a7a\u662f\u672c\u6765\u90a3\u4efd\u3002 */
    fun of(packageName: String, user: Int?): String = if (user == null) packageName else "$packageName@$user"

    /** \u62c6\u56de(\u5305\u540d, \u7528\u6237);\u672c\u6765\u90a3\u4efd\u7528\u6237\u4e3a\u7a7a\u3002\u4e0d\u5408\u683c\u5f0f\u7684\u4e3a null\u3002 */
    fun parse(key: String): Pair<String, Int?>? =
        KEY.matchEntire(key)?.destructured?.let { (pkg, user) -> pkg to user.takeIf { it.isNotEmpty() }?.toIntOrNull() }
}
