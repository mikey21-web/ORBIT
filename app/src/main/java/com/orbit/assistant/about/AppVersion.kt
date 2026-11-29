package com.orbit.assistant.about

/**
 * \u7248\u672c\u53f7\u6bd4\u8f83,\u6309\u300c\u4e3b.\u6b21.\u4fee\u8ba2[-\u9884\u53d1\u5e03][+\u6784\u5efa]\u300d\u7684\u4e60\u60ef:\u5f00\u5934\u7684 v \u53bb\u6389,\u6570\u5b57\u6bb5\u9010\u4e2a\u6bd4(\u7f3a\u7684\u5f53 0),
 * \u6570\u5b57\u4e00\u6837\u65f6\u6b63\u5f0f\u7248\u6bd4\u5e26\u9884\u53d1\u5e03\u540e\u7f00\u7684\u65b0,\u4e24\u4e2a\u90fd\u5e26\u540e\u7f00\u65f6\u6309\u70b9\u5206\u7684\u5404\u6bb5\u6bd4(\u6570\u5b57\u6309\u5927\u5c0f,\u6587\u5b57\u6309\u5b57\u5178\u5e8f,\u6570\u5b57\u6bb5\u6392\u5728\u6587\u5b57\u6bb5\u524d)\u3002
 * \u6784\u5efa\u540e\u7f00(+ \u4e4b\u540e)\u4e0d\u53c2\u4e0e\u6bd4\u8f83\u3002
 */
object AppVersion {
    fun normalize(v: String): String = v.trim().removePrefix("v").removePrefix("V").trim()

    fun compare(a: String, b: String): Int {
        val (coreA, preA) = split(a)
        val (coreB, preB) = split(b)
        for (i in 0 until maxOf(coreA.size, coreB.size)) {
            val c = coreA.getOrElse(i) { 0 }.compareTo(coreB.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return when {
            preA == null && preB == null -> 0
            preA == null -> 1
            preB == null -> -1
            else -> comparePre(preA, preB)
        }
    }

    /** [candidate] \u6bd4 [current] \u65b0\u3002 */
    fun isNewer(candidate: String, current: String): Boolean = compare(candidate, current) > 0

    private fun split(v: String): Pair<List<Int>, String?> {
        val s = normalize(v).substringBefore('+')
        val core = s.substringBefore('-')
        val pre = if ('-' in s) s.substringAfter('-').takeIf { it.isNotEmpty() } else null
        val parts = core.split('.').map { part -> part.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        return parts to pre
    }

    private fun comparePre(a: String, b: String): Int {
        val pa = a.split('.')
        val pb = b.split('.')
        for (i in 0 until minOf(pa.size, pb.size)) {
            val na = pa[i].toIntOrNull()
            val nb = pb[i].toIntOrNull()
            val c = when {
                na != null && nb != null -> na.compareTo(nb)
                na != null -> -1
                nb != null -> 1
                else -> pa[i].compareTo(pb[i])
            }
            if (c != 0) return c
        }
        return pa.size.compareTo(pb.size)
    }
}
