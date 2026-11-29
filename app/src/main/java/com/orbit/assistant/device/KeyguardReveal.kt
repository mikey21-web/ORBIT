package com.orbit.assistant.device

/** \u751f\u7269\u8bc6\u522b\u4f18\u5148\u7684\u9501\u5c4f\u9875(\u6ca1\u6709\u5bc6\u7801\u6846\u3001\u4e5f\u6ca1\u6709\u6570\u5b57\u952e\u76d8)\u9700\u8981\u4e00\u6b21\u300c\u7528\u5bc6\u7801\u89e3\u9501\u300d\u7684\u56de\u9000\u70b9\u51fb\u3002 */
internal object KeyguardReveal {
    data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width get() = right - left
        val height get() = bottom - top
        val area get() = width.toLong() * height.toLong()
    }

    data class Candidate(val bounds: Bounds, val clickable: Boolean, val digit: Boolean)

    /**
     * \u4ece SystemUI \u7a97\u53e3\u7684\u5019\u9009\u4e2d\u6311\u4e00\u4e2a\u6700\u53ef\u80fd\u662f\u300c\u5207\u6362\u5230\u51ed\u636e\u8f93\u5165\u300d\u7684\u5927\u9762\u79ef\u70b9\u51fb\u76ee\u6807:
     * \u6392\u9664\u6570\u5b57\u952e\u548c\u4e0d\u53ef\u70b9\u8282\u70b9,\u53ea\u7559\u8986\u76d6\u7a97\u53e3 [minAreaFraction] \u4ee5\u4e0a\u7684\u5927\u76ee\u6807,\u53d6\u5176\u4e2d\u9762\u79ef\u6700\u5927\u8005\u3002
     * \u300c\u4f7f\u7528\u5bc6\u7801\u300d\u8fd9\u7c7b\u5927\u6309\u94ae\u80fd\u88ab\u9009\u4e2d,\u800c\u300c\u53d6\u6d88\u300d\u300c\u7d27\u6025\u547c\u53eb\u300d\u8fd9\u7c7b\u5c0f\u6587\u5b57\u94fe\u63a5\u88ab\u6392\u9664\u3002
     * \u6ca1\u6709\u7b26\u5408\u6761\u4ef6\u7684\u76ee\u6807\u65f6\u8fd4\u56de null——\u5b81\u53ef\u4e0d\u52a8,\u4e5f\u4e0d\u4e71\u70b9\u3002
     */
    fun fallbackTarget(candidates: List<Candidate>, window: Bounds, minAreaFraction: Float): Bounds? {
        if (!valid(window)) return null
        val minArea = window.area * minAreaFraction
        return candidates
            .filter { it.clickable && !it.digit && valid(it.bounds) && inside(it.bounds, window) }
            .filter { it.bounds.area >= minArea }
            .maxByOrNull { it.bounds.area }
            ?.bounds
    }

    fun center(bounds: Bounds): Pair<Int, Int> = (bounds.left + bounds.right) / 2 to (bounds.top + bounds.bottom) / 2

    private fun valid(b: Bounds): Boolean = b.right > b.left && b.bottom > b.top

    private fun inside(b: Bounds, w: Bounds): Boolean = b.left >= w.left && b.top >= w.top &&
        b.right <= w.right && b.bottom <= w.bottom
}
