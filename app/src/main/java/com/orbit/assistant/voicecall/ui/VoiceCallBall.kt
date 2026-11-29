package com.orbit.assistant.voicecall.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.orbit.assistant.ui.theme.OrbitTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** \u901a\u8bdd\u7403\u7684\u5f62\u6001:\u8fde\u63a5=\u7f51,\u5e73\u65f6=\u7403(\u5b89\u9759\u6162\u8f6c),\u542c/\u8bf4=\u6ce2(\u968f\u771f\u5b9e\u7535\u5e73),\u529e\u4e8b\u4e2d=\u8f68\u9053\u3002 */
enum class VoiceCallShape { Web, Globe, Wave, Orbits }

/** \u9ed8\u8ba4\u70b9\u9635\u989c\u8272:\u8fd1\u5904\u9752\u767d,\u8fdc\u5904\u6df1\u84dd,\u6309\u6295\u5f71\u6df1\u5ea6\u63d2\u503c(\u901a\u8bdd\u9875\u6309\u4e3b\u9898\u53e6\u4f20)\u3002 */
private val NearColor = Color(0xFF8EFAFF)
private val FarColor = Color(0xFF123A72)

/** \u76f8\u673a\u8ddd\u79bb(\u5355\u4f4d\u7403\u534a\u5f84\u7684\u500d\u6570):\u900f\u89c6\u8fd1\u5927\u8fdc\u5c0f\u7684\u5f3a\u5ea6\u3002 */
private const val CAMERA = 3.4f

private const val DEFAULT_DOT_RADIUS = 0.023f

/** \u7535\u5e73\u8fc7\u4e86\u591a\u5c11\u7403\u5c31\u4ece\u73af\u6362\u6210\u6ce2\u3002 */
const val VOICE_WAVE_LEVEL = 0.04f

/**
 * \u81ea\u7ed8 3D \u70b9\u9635\u7403:\u6590\u6ce2\u90a3\u5951\u7403\u9762\u70b9\u4e91\u7ed5 Y \u8f74\u6162\u8f6c + \u8f7b\u5fae X \u503e\u89d2,\u900f\u89c6\u6295\u5f71(\u8fd1\u5927\u8fdc\u5c0f),
 * \u6df1\u5ea6\u660e\u6697(\u8fd1\u9752\u767d → \u8fdc\u6df1\u84dd)\u3002\u5f62\u6001\u968f [shape] \u5728\u56db\u79cd\u4e4b\u95f4\u6e10\u53d8:[level] \u662f\u9a71\u52a8\u6ce2\u5f62\u7684\u771f\u5b9e\u7535\u5e73
 * (0..1,\u53d6\u542c/\u8bf4\u91cc\u5927\u7684\u90a3\u4e2a)\u3002\u6570\u5b66\u5168\u90e8\u81ea\u5199,\u65e0\u5916\u90e8\u5e93;\u5927\u5c0f\u7531\u8c03\u7528\u65b9\u7ed9(dp \u53c2\u6570\u5316)\u3002
 * \u751f\u547d\u5468\u671f\u5916\u505c\u5e27:\u8ddf\u7740 [Lifecycle.State.STARTED] \u8d70,\u4e0d\u53ef\u89c1\u4e00\u5e27\u4e0d\u753b;\u7cfb\u7edf\u5173\u52a8\u753b\u65f6\u9759\u6b62,
 * \u53ea\u968f\u7535\u5e73\u8d77\u4f0f(\u4e0d\u81ea\u5df1\u6446)\u3002
 */
@Composable
fun VoiceCallBall(
    shape: VoiceCallShape,
    level: Float,
    modifier: Modifier = Modifier,
    dotCount: Int = 340,
    /** \u70b9\u7684\u534a\u5f84(\u76f8\u5bf9\u7403\u534a\u5f84);\u5c0f\u5c3a\u5bf8\u7684\u7403\u8981\u653e\u5927\u70b9\u624d\u770b\u5f97\u6e05\u3002 */
    dotRadius: Float = DEFAULT_DOT_RADIUS,
    near: Color = NearColor,
    far: Color = FarColor,
) {
    val reduceMotion = OrbitTheme.reduceMotion
    val ball = remember(dotCount) { DotBall(dotCount) }
    var timeNanos by remember { mutableLongStateOf(0L) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, reduceMotion) {
        if (reduceMotion) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                withFrameNanos { timeNanos = it }
            }
        }
    }
    Canvas(modifier) {
        ball.draw(this, shape, level, if (reduceMotion) 0f else timeNanos / 1e9f, reduceMotion, dotRadius, near, far)
    }
}

/** \u4e00\u4e2a\u70b9:\u7403\u9762\u9759\u6b62\u4f4d\u7f6e\u3001\u521d\u59cb\u65b9\u4f4d\u89d2\u3001\u6240\u5c5e\u8f68\u9053\u4e0e\u8f68\u9053\u76f8\u4f4d\u3002 */
private class Dot(val x: Float, val y: Float, val z: Float, val theta: Float, val orbit: Int, val orbitAngle: Float)

/** \u70b9\u4e91\u4e0e\u6bcf\u5e27\u7684\u6295\u5f71\u8ba1\u7b97;\u51e0\u4f55\u5e38\u91cf\u521d\u59cb\u5316\u4e00\u6b21,\u5e27\u5185\u53ea\u6709\u6570\u5b66,\u6ca1\u6709\u5206\u914d\u3002 */
private class DotBall(count: Int) {
    private val dots: Array<Dot>
    private val webPairs: IntArray
    private val sx: FloatArray
    private val sy: FloatArray
    private val sr: FloatArray
    private val sd: FloatArray
    private val sz: FloatArray
    private val order: IntArray
    private val weights = FloatArray(VoiceCallShape.entries.size)
    private var lastT = -1f
    private var smoothLevel = 0f

    init {
        val golden = PI.toFloat() * (3f - sqrt(5f))
        dots = Array(count) { i ->
            val y = 1f - 2f * (i + 0.5f) / count
            val r = sqrt(1f - y * y)
            val theta = golden * i
            Dot(
                x = r * cos(theta), y = y, z = r * sin(theta), theta = theta,
                orbit = i % ORBIT_COUNT, orbitAngle = (i / ORBIT_COUNT) * (2f * PI.toFloat()) / (count / ORBIT_COUNT),
            )
        }
        // \u7f51\u7684\u8fb9:\u7403\u9762\u4e0a\u5f26\u957f\u5c0f\u4e8e\u9608\u503c\u7684\u70b9\u5bf9,\u521d\u59cb\u5316\u7b97\u4e00\u6b21
        val pairs = ArrayList<Int>(count * 3)
        for (i in dots.indices) for (j in i + 1 until dots.size) {
            val dx = dots[i].x - dots[j].x
            val dy = dots[i].y - dots[j].y
            val dz = dots[i].z - dots[j].z
            if (dx * dx + dy * dy + dz * dz < WEB_CHORD2) {
                pairs.add(i)
                pairs.add(j)
            }
        }
        webPairs = pairs.toIntArray()
        sx = FloatArray(count)
        sy = FloatArray(count)
        sr = FloatArray(count)
        sd = FloatArray(count)
        sz = FloatArray(count)
        order = IntArray(count) { it }
    }

    /** \u8f68\u9053\u9762\u7684\u503e\u89d2\u4e0e\u8f6c\u901f:\u4e09\u6761\u503e\u659c\u8f68\u9053,\u65b9\u5411\u3001\u901f\u5ea6\u5404\u5f02\u3002 */
    private val orbitTiltX = floatArrayOf(0.5f, -0.9f, 1.9f)
    private val orbitTiltY = floatArrayOf(0f, 0.7f, -0.5f)
    private val orbitSpeed = floatArrayOf(0.9f, -0.7f, 1.15f)

    fun draw(
        scope: androidx.compose.ui.graphics.drawscope.DrawScope,
        shape: VoiceCallShape,
        level: Float,
        t: Float,
        static: Boolean,
        dotRadius: Float,
        near: Color,
        far: Color,
    ) {
        val radius = scope.size.minDimension / 2f
        val cx = scope.size.width / 2f
        val cy = scope.size.height / 2f
        val dt = if (lastT < 0f || static) 0f else (t - lastT).coerceIn(0f, 0.05f)
        // \u5f62\u6001\u6743\u91cd\u6e10\u53d8;\u9759\u6b62\u65f6\u76f4\u63a5\u5230\u4f4d
        for (k in weights.indices) {
            val target = if (k == shape.ordinal) 1f else 0f
            weights[k] = when {
                lastT < 0f || static -> target
                else -> weights[k] + (target - weights[k]) * (dt * 8f).coerceAtMost(1f)
            }
        }
        lastT = t
        smoothLevel = if (static) level else smoothLevel + (level - smoothLevel) * (dt * 18f).coerceAtMost(1f)

        val angleY = t * 0.45f
        val cosY = cos(angleY)
        val sinY = sin(angleY)
        val cosT = cos(TILT_X)
        val sinT = sin(TILT_X)
        val w = weights
        // \u5f85\u673a\u7684\u7403\u5b89\u9759\u5730\u547c\u5438\u4e00\u4e0b(\u5f88\u8f7b),\u663e\u5f97\u6709\u751f\u547d\u53c8\u4e0d\u95f9
        val breath = 1f + 0.02f * w[1] * sin(t * 0.7f)
        val n = dots.size
        for (i in 0 until n) {
            val d = dots[i]
            // \u7f51/\u7403\u5171\u7528\u6574\u4e2a\u7403\u9762(\u7403\u5b89\u9759\u6162\u8f6c);\u6ce2\u6cbf\u534a\u5f84\u968f\u7535\u5e73\u8d77\u4f0f;\u8f68\u9053\u6cbf\u503e\u659c\u8f68\u9053\u8dd1
            val wave = 1f + WAVE_AMP * smoothLevel * (0.35f + 0.65f * sin(3f * d.theta + t * 3.5f) * sin(2.5f * d.y + t * 2f))
            val orbitAngle = d.orbitAngle + t * orbitSpeed[d.orbit]
            var ox = cos(orbitAngle)
            var oy = 0f
            var oz = sin(orbitAngle)
            // \u8f68\u9053\u9762:X \u503e\u89d2\u518d Y \u503e\u89d2
            var ty = oy * cos(orbitTiltX[d.orbit]) - oz * sin(orbitTiltX[d.orbit])
            var tz = oy * sin(orbitTiltX[d.orbit]) + oz * cos(orbitTiltX[d.orbit])
            oy = ty
            oz = tz
            val tx = ox * cos(orbitTiltY[d.orbit]) + oz * sin(orbitTiltY[d.orbit])
            tz = -ox * sin(orbitTiltY[d.orbit]) + oz * cos(orbitTiltY[d.orbit])
            ox = tx
            oz = tz

            val bx = (w[0] + w[1]) * d.x + w[2] * d.x * wave + w[3] * ox
            val by = (w[0] + w[1]) * d.y + w[2] * d.y * wave + w[3] * oy
            val bz = (w[0] + w[1]) * d.z + w[2] * d.z * wave + w[3] * oz
            // \u6574\u4f53\u7ed5 Y \u6162\u8f6c + X \u8f7b\u503e
            val rx = bx * cosY + bz * sinY
            val rz1 = -bx * sinY + bz * cosY
            val ry = by * cosT - rz1 * sinT
            val rz = by * sinT + rz1 * cosT
            val persp = CAMERA / (CAMERA - rz)
            sx[i] = cx + rx * radius * persp * BALL_SCALE * breath
            sy[i] = cy + ry * radius * persp * BALL_SCALE * breath
            sr[i] = radius * dotRadius * persp
            sd[i] = ((rz + 1.3f) / 2.6f).coerceIn(0f, 1f)
            sz[i] = rz
        }
        // \u8fdc\u7684\u5148\u753b,\u8fd1\u7684\u76d6\u4e0a\u9762;\u5e27\u95f4\u987a\u5e8f\u51e0\u4e4e\u4e0d\u4e71,\u63d2\u5165\u6392\u5e8f\u5c31\u8fd1 O(n)
        for (i in 1 until n) {
            val v = order[i]
            val vz = sz[v]
            var j = i - 1
            while (j >= 0 && sz[order[j]] > vz) {
                order[j + 1] = order[j]
                j--
            }
            order[j + 1] = v
        }
        // \u7f51\u7684\u8fde\u7ebf\u5728\u70b9\u4e0b\u9762
        val webW = w[0]
        if (webW > 0.01f) {
            for (p in 0 until webPairs.size / 2) {
                val a = webPairs[2 * p]
                val b = webPairs[2 * p + 1]
                val depth = (sd[a] + sd[b]) / 2f
                scope.drawLine(
                    lerp(far, near, depth),
                    androidx.compose.ui.geometry.Offset(sx[a], sy[a]),
                    androidx.compose.ui.geometry.Offset(sx[b], sy[b]),
                    strokeWidth = radius * 0.006f,
                    alpha = webW * (0.05f + 0.3f * depth),
                )
            }
        }
        for (k in 0 until n) {
            val i = order[k]
            val depth = sd[i]
            var alpha = 0.38f + 0.62f * depth
            if (webW > 0.01f) alpha *= 1f - webW * (0.3f + 0.3f * sin(t * 2.4f - dots[i].y * 5f))
            scope.drawCircle(lerp(far, near, depth), sr[i], androidx.compose.ui.geometry.Offset(sx[i], sy[i]), alpha = alpha)
        }
    }

    private companion object {
        const val ORBIT_COUNT = 3
        const val WEB_CHORD2 = 0.09f
        const val WAVE_AMP = 0.26f
        const val TILT_X = 0.32f
        const val BALL_SCALE = 0.82f
    }
}
