package com.orbit.assistant.cap.phone.shell

/**
 * \u7cfb\u7edf\u63a5\u53e3\u67e5\u4e0d\u4e86\u54ea\u4e9b\u9875\u9762\u80fd\u63a5\u4e00\u4e2a Intent \u65f6(\u6709\u7684\u7cfb\u7edf\u5728\u5e94\u7528\u8fd9\u4e00\u4fa7\u7684\u67e5\u8be2\u91cc\u53e6\u8bfb\u8bbe\u7f6e,\u5916\u58f3\u8eab\u4efd\u8bfb\u4e0d\u4e86\u5c31\u629b\u9519),
 * \u6539\u95ee `cmd package query-activities`:\u67e5\u8be2\u5728\u7cfb\u7edf\u670d\u52a1\u91cc\u505a,\u53ea\u8ba4\u5916\u58f3\u8eab\u4efd\u3002\u4e0d\u4f9d\u8d56\u5b89\u5353\u7c7b,\u5355\u5143\u6d4b\u8bd5\u76f4\u63a5\u8c03\u3002
 */
internal object ActivityQuery {
    /** \u547d\u4ee4\u53c2\u6570:[action]\u3001\u53ef\u9009 [type]\u3001[uri]\u3001[category],\u9650\u5b9a [packageName] \u65f6\u53ea\u67e5\u8fd9\u4e2a\u5305;[user] \u67e5\u54ea\u4efd\u7528\u6237(\u9ed8\u8ba4\u5f53\u524d\u7528\u6237)\u3002 */
    fun args(action: String, type: String? = null, uri: String? = null, category: String? = null, packageName: String? = null, user: String = "current"): List<String> =
        listOf("cmd", "package", "query-activities", "--brief", "--user", user, "-a", action) +
            listOfNotNull(type?.let { "-t" }, type) + listOfNotNull(uri?.let { "-d" }, uri) +
            listOfNotNull(category?.let { "-c" }, category) + listOfNotNull(packageName?.let { "-p" }, packageName)

    /** \u4ece\u8f93\u51fa\u91cc\u53d6\u51fa\u6bcf\u4e2a\u9875\u9762\u7684 (\u5305\u540d, \u5b8c\u6574\u7c7b\u540d);\u4ee5\u70b9\u5f00\u5934\u7684\u77ed\u7c7b\u540d\u8865\u4e0a\u5305\u540d\u3002 */
    fun parse(output: String): List<Pair<String, String>> = output.lineSequence().mapNotNull { line ->
        val m = COMPONENT.matchEntire(line.trim()) ?: return@mapNotNull null
        val (pkg, cls) = m.destructured
        pkg to if (cls.startsWith(".")) pkg + cls else cls
    }.distinct().toList()

    private val COMPONENT = Regex("""([A-Za-z][\w.]*)/([\w.$]+)""")
}
