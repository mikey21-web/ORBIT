package app.orbit.glasses.seeq

import java.nio.charset.StandardCharsets

/**
 * Parser for GlassModelControlResponse (response ID 0x41), independently recovered
 * from the decompiled acceptData() method. All layouts are length-validated.
 */
object SeeQControlResponseParser {
    sealed class ControlResponse {
        data class WorkStatus(val workType: Int, val errorCode: Int, val workTypeInProgress: Int) : ControlResponse()
        data class AlbumCounts(val imageCount: Int, val videoCount: Int, val recordCount: Int, val configFileType: Int) : ControlResponse()
        data class P2pIp(val address: String, val vendorBugLastOctetDuplicated: Boolean) : ControlResponse()
        data class VideoSettings(
            val videoAngle: Int, val videoDurationSeconds: Int,
            val dynamicConfiguration: Boolean, val durationChoices: List<Int>
        ) : ControlResponse()
        data class AudioRecordSettings(val durationSeconds: Int) : ControlResponse()
        data class PhotoResolution(val resolution: Int, val aiResolution: Int?) : ControlResponse()
        data class VideoResolution(
            val resolution: Int, val supportedCount: Int,
            val entries: List<ResolutionEntry>
        ) : ControlResponse()
        data class Unknown(val dataType: Int) : ControlResponse()
    }

    data class ResolutionEntry(val width: Int, val height: Int, val fps: Int, val kLevel: Int, val ratio: String)

    private fun u16(b: ByteArray, at: Int): Int =
        (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8)

    fun parse(frame: ByteArray): ControlResponse? {
        if (frame.size < 8) return null
        return when (frame[7].toInt() and 0xFF) {
            1 -> {
                if (frame.size < 9) return null
                val workType = frame[8].toInt() and 0xFF
                if (frame.size < 11) ControlResponse.WorkStatus(workType, 1, 0)
                else ControlResponse.WorkStatus(workType, frame[9].toInt() and 0xFF, frame[10].toInt() and 0xFF)
            }
            2 -> {
                if (frame.size < 12) return null
                val dynamic = (frame[11].toInt() and 0xFF) > 0
                val choices = mutableListOf<Int>()
                if (dynamic) {
                    var at = 12
                    while (at + 1 < frame.size) { choices += u16(frame, at); at += 2 }
                }
                ControlResponse.VideoSettings(
                    frame[8].toInt() and 0xFF, u16(frame, 9), dynamic, choices
                )
            }
            3 -> {
                if (frame.size < 13) return null
                val a = frame[10].toInt() and 0xFF
                val b = frame[11].toInt() and 0xFF
                val c = frame[12].toInt() and 0xFF
                // The APK intentionally/accidentally uses byte 12 twice for the last octet.
                ControlResponse.P2pIp("$a.$b.$c.$c", true)
            }
            4 -> {
                if (frame.size < 15) return null
                ControlResponse.AlbumCounts(
                    u16(frame, 8), u16(frame, 10), u16(frame, 12), frame[14].toInt() and 0xFF
                )
            }
            6 -> if (frame.size < 11) null
                 else ControlResponse.AudioRecordSettings(u16(frame, 9))
            8 -> {
                if (frame.size < 10 || (frame[6].toInt() and 0xFF) != 1) return null
                when (frame[8].toInt() and 0xFF) {
                    1 -> ControlResponse.PhotoResolution(frame[9].toInt() and 0xFF, null)
                    2 -> {
                        val count = frame[10].toInt() and 0xFF
                        val entries = mutableListOf<ResolutionEntry>()
                        var at = 11
                        while (at + 4 < frame.size && entries.size < count) {
                            val w = u16(frame, at)
                            val h = u16(frame, at + 2)
                            val fps = frame[at + 4].toInt() and 0xFF
                            entries += ResolutionEntry(w, h, fps, kLevel(w, h), ratio(w, h))
                            at += 8
                        }
                        ControlResponse.VideoResolution(frame[9].toInt() and 0xFF, count, entries)
                    }
                    3 -> ControlResponse.PhotoResolution(0, frame[9].toInt() and 0xFF)
                    else -> ControlResponse.Unknown(8)
                }
            }
            else -> ControlResponse.Unknown(frame[7].toInt() and 0xFF)
        }
    }

    private fun kLevel(w: Int, h: Int): Int = when {
        w >= 2560 -> 2
        w >= 1920 -> 1
        else -> 0
    }

    private fun ratio(w: Int, h: Int): String {
        if (w == 0 || h == 0) return "unknown"
        val g = gcd(w, h)
        return "${w / g}:${h / g}"
    }

    private fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)

    /**
     * Helper for tests / diagnostics: build a response frame with a valid header.
     * Vendor layout is payload[0] = flag, payload[1] = dataType, then data.
     */
    fun frame(dataType: Int, payload: ByteArray, flag: Int = 1): ByteArray =
        SeeQProtocol.encode(
            SeeQProtocol.RESP_GLASSES_CONTROL,
            byteArrayOf(flag.toByte(), dataType.toByte()) + payload
        )

    /** UTF-8 helper retained for future text-valued control fields. */
    internal fun text(bytes: ByteArray): String = bytes.toString(StandardCharsets.UTF_8)
}
