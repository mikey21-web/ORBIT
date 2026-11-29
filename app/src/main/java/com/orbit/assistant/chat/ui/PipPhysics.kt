package com.orbit.assistant.chat.ui

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow

/**
 * \u753b\u4e2d\u753b\u5c0f\u7a97\u7684\u624b\u52bf\u7269\u7406,\u5355\u4f4d\u662f\u50cf\u7d20\u548c\u79d2,\u4e0e\u754c\u9762\u65e0\u5173\u4ee5\u4fbf\u6d4b\u8bd5\u3002
 * \u677e\u624b\u65f6\u6309\u901f\u5ea6\u6295\u5c04\u843d\u70b9(\u50cf\u5217\u8868\u60ef\u6027\u6eda\u52a8\u51cf\u901f\u5230\u505c),\u518d\u627e\u6700\u8fd1\u7684\u89d2;
 * \u5f52\u4f4d\u7528\u4e34\u754c\u963b\u5c3c\u5f39\u7c27(\u963b\u5c3c\u6bd4 1\u3001\u54cd\u5e94 0.4 \u79d2):\u4e0d\u56de\u5f39,\u5e76\u80fd\u4ece\u5f53\u524d\u901f\u5ea6\u63a5\u7740\u8d70,\u968f\u65f6\u53ef\u6253\u65ad\u3002
 */
object PipPhysics {
    enum class Corner { TopStart, TopEnd, BottomStart, BottomEnd }

    /**
     * \u5c0f\u7a97\u53ef\u505c\u7684\u533a\u57df:[width]×[height] \u662f\u6574\u5757\u753b\u9762,[pipWidth]×[pipHeight] \u662f\u5c0f\u7a97\u5f53\u524d\u5927\u5c0f;
     * [top]/[bottom] \u662f\u8981\u8ba9\u5f00\u7684\u9876\u680f\u548c\u8f93\u5165\u6846\u9ad8\u5ea6,[margin] \u662f\u79bb\u8fb9\u7684\u8ddd\u79bb\u3002
     */
    data class Bounds(
        val width: Float,
        val height: Float,
        val pipWidth: Float,
        val pipHeight: Float,
        val margin: Float,
        val top: Float,
        val bottom: Float,
    ) {
        /** \u5730\u65b9\u4e0d\u591f(\u7a97\u53e3\u592a\u7a84\u6216\u592a\u77ee,\u6bd4\u5982\u952e\u76d8\u5f39\u51fa)\u65f6\u5b81\u53ef\u9760\u5de6\u4e0a,\u4e5f\u4e0d\u94bb\u5230\u9876\u680f\u4e0b\u9762\u3002 */
        fun position(c: Corner): Pair<Float, Float> {
            val left = margin
            val right = maxOf(left, width - pipWidth - margin)
            val upper = top + margin
            val lower = maxOf(upper, height - pipHeight - bottom - margin)
            return when (c) {
                Corner.TopStart -> left to upper
                Corner.TopEnd -> right to upper
                Corner.BottomStart -> left to lower
                Corner.BottomEnd -> right to lower
            }
        }
    }

    private const val DECELERATION = 0.998f

    /**
     * \u5c0f\u7a97\u8981\u79bb\u5c4f\u5e55\u4e0a\u4e0b\u8fb9\u591a\u8fdc\u3002[collapsedShare] \u4e3a 1 \u662f\u6536\u8d77\u7684\u5c0f\u7a97:\u8ba9\u5f00\u9876\u680f\u548c\u8f93\u5165\u680f([collapsedTop]/[collapsedBottom]);
     * \u4e3a 0 \u662f\u5c55\u5f00\u7684\u5927\u7a97:\u53ea\u8ba9\u5f00\u7cfb\u7edf\u680f([safeTop]/[safeBottom])——\u8fd9\u65f6\u6574\u5757\u80cc\u666f\u5df2\u7ecf\u538b\u6697,\u9876\u680f\u548c\u8f93\u5165\u680f\u672c\u6765\u4e5f\u70b9\u4e0d\u5230,
     * \u5c0f\u7a97\u53ef\u4ee5\u653e\u5230\u6574\u5c4f,\u4e0d\u518d\u53ea\u80fd\u5728\u4e2d\u95f4\u4e00\u5c0f\u5757\u91cc\u632a\u3002\u4e4b\u95f4\u6309\u6bd4\u4f8b\u63d2\u503c,\u5c55\u5f00\u6536\u8d77\u65f6\u8ddf\u7740\u6162\u6162\u632a\u3002
     */
    fun restingInsets(
        collapsedTop: Float, collapsedBottom: Float,
        safeTop: Float, safeBottom: Float, collapsedShare: Float,
    ): Pair<Float, Float> {
        val s = collapsedShare.coerceIn(0f, 1f)
        fun at(safe: Float, collapsed: Float) = safe + (collapsed - safe) * s
        return at(safeTop, collapsedTop) to at(safeBottom, collapsedBottom)
    }

    /** \u4ee5 [velocity](\u50cf\u7d20/\u79d2)\u7529\u51fa\u540e,\u6309\u6bcf\u6beb\u79d2\u8870\u51cf\u5230 0.998 \u500d\u7684\u51cf\u901f,\u6700\u7ec8\u8fd8\u80fd\u6ed1\u591a\u8fdc\u3002 */
    fun project(velocity: Float): Float = (velocity / 1000f) * DECELERATION / (1f - DECELERATION)

    /** \u4ece ([x],[y]) \u4ee5\u901f\u5ea6 ([vx],[vy]) \u677e\u624b\u540e\u5e94\u5438\u9644\u7684\u89d2\u3002 */
    fun snapCorner(x: Float, y: Float, vx: Float, vy: Float, bounds: Bounds): Corner {
        val px = x + project(vx)
        val py = y + project(vy)
        return Corner.entries.minBy { c ->
            val (cx, cy) = bounds.position(c)
            hypot(cx - px, cy - py)
        }
    }

    /** \u4e00\u7ef4\u5f39\u7c27\u7684\u72b6\u6001:\u4f4d\u7f6e\u4e0e\u901f\u5ea6\u3002 */
    data class Motion(val position: Float, val velocity: Float)

    class Spring(response: Float = 0.4f, dampingRatio: Float = 1f) {
        private val stiffness = (2 * PI / response).pow(2).toFloat()
        private val damping = (4 * PI * dampingRatio / response).toFloat()

        /** \u524d\u8fdb [dt] \u79d2(\u534a\u9690\u5f0f\u6b27\u62c9;\u5355\u5e27\u6700\u957f\u6309 32 \u6beb\u79d2\u7b97,\u6389\u5e27\u65f6\u4e0d\u81f3\u4e8e\u53d1\u6563)\u3002 */
        fun step(m: Motion, target: Float, dt: Float): Motion {
            val t = dt.coerceIn(0f, MAX_DT)
            val v = m.velocity + (-stiffness * (m.position - target) - damping * m.velocity) * t
            return Motion(m.position + v * t, v)
        }

        fun settled(m: Motion, target: Float) = abs(m.position - target) < REST_DISTANCE && abs(m.velocity) < REST_VELOCITY
    }

    private const val MAX_DT = 0.032f
    private const val REST_DISTANCE = 0.5f
    private const val REST_VELOCITY = 5f
}
