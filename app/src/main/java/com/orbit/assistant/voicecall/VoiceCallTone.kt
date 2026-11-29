package com.orbit.assistant.voicecall

import com.orbit.assistant.calls.VolcRealtimeClient
import kotlin.math.sin

/**
 * \u63a5\u901a\u63d0\u793a\u97f3:\u672c\u5730\u5408\u6210\u7684 [FIRST_TONE_HZ]Hz\u3001[SECOND_TONE_HZ]Hz \u6b63\u5f26\u5404 [TONE_MS] \u6beb\u79d2,
 * \u7ebf\u6027\u6de1\u5165\u6de1\u51fa\u907f\u514d\u7206\u97f3\u3002\u76f4\u63a5\u5199\u64ad\u653e\u8f68,\u4e0d\u8fdb\u64ad\u653e\u961f\u5217\u3001\u4e0d\u8ba1\u5165\u7535\u5e73\u3002
 */
object VoiceCallTone {
    const val TONE_MS = 65
    const val FIRST_TONE_HZ = 720
    const val SECOND_TONE_HZ = 960
    private const val FADE_MS = 5
    private const val AMPLITUDE = 0.35 * Short.MAX_VALUE

    /** \u8fd4\u56de 16 \u4f4d\u5355\u58f0\u9053\u5c0f\u7aef PCM:\u4e24\u6bb5\u5404 [TONE_MS] \u6beb\u79d2\u3002 */
    fun connectTonePcm(sampleRate: Int = VolcRealtimeClient.OUTPUT_SAMPLE_RATE): ByteArray {
        require(sampleRate > 0) { "sampleRate must be positive" }
        val segmentSamples = sampleRate * TONE_MS / 1000
        val fadeSamples = minOf(sampleRate * FADE_MS / 1000, segmentSamples / 2)
        val pcm = ByteArray(segmentSamples * 2 * 2)
        synth(pcm, 0, segmentSamples, FIRST_TONE_HZ, sampleRate, fadeSamples)
        synth(pcm, segmentSamples, segmentSamples, SECOND_TONE_HZ, sampleRate, fadeSamples)
        return pcm
    }

    private fun synth(pcm: ByteArray, offsetSamples: Int, count: Int, hz: Int, sampleRate: Int, fadeSamples: Int) {
        for (i in 0 until count) {
            val envelope = when {
                fadeSamples <= 0 -> 1.0
                i < fadeSamples -> i.toDouble() / fadeSamples
                i >= count - fadeSamples -> (count - 1 - i).toDouble() / fadeSamples
                else -> 1.0
            }
            val sample = (AMPLITUDE * envelope * sin(2.0 * Math.PI * hz * i / sampleRate)).toInt()
            val at = (offsetSamples + i) * 2
            pcm[at] = (sample and 0xFF).toByte()
            pcm[at + 1] = (sample shr 8 and 0xFF).toByte()
        }
    }
}
