package app.orbit.glasses.seeq

import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

/**
 * ORBIT independent implementation of the Pebble SeeQ / Oudmon large-data protocol.
 *
 * All constants and layouts in this file were independently verified against the
 * JADX-decompiled APK (case `pebble-seeq`, evidence E-009). This module only encodes
 * and decodes bytes: it never connects to or transmits to hardware.
 *
 * SAFETY: command 0xF2 (factory/test) is defined for documentation completeness and
 * MUST NOT be transmitted during routine validation.
 */
object SeeQProtocol {
    // ---- GATT identifiers (LargeDataHandler.java:84-86) -----------------------
    const val SERVICE_LARGE_DATA = "de5bf728-d711-4e47-af26-65e3012a5dc7"
    const val CHARACTERISTIC_NOTIFY = "de5bf729-d711-4e47-af26-65e3012a5dc7"
    const val CHARACTERISTIC_WRITE = "de5bf72a-d711-4e47-af26-65e3012a5dc7"

    // Secondary Nordic-UART family present in the APK; usage not yet proven.
    const val SERVICE_SMALL_DATA = "6e40fff0-b5a3-f393-e0a9-e50e24dcca9e"
    const val CHARACTERISTIC_SMALL_WRITE = "6e400002-b5a3-f393-e0a9-e50e24dcca9e"
    const val CHARACTERISTIC_SMALL_NOTIFY = "6e400003-b5a3-f393-e0a9-e50e24dcca9e"
    const val CCCD_UUID = "00002902-0000-1000-8000-00805f9b34fb"

    // ---- Frame structure ----------------------------------------------------
    const val MAGIC = 0xBC
    const val HEADER_SIZE = 6
    const val MAX_PAYLOAD_BYTES = 0xFFFF
    const val OBSERVED_ASSEMBLY_CAP_BYTES = 2048
    const val OBSERVED_FRAGMENT_GUARD = 10
    const val OBSERVED_ASSEMBLY_TIMEOUT_MS = 5_000L

    // ---- Command IDs (app -> glasses) ---------------------------------------
    const val CMD_SYNC_CLASSIC_BT = 0x2E
    const val CMD_SYNC_TIME = 0x40
    const val CMD_GLASSES_CONTROL = 0x41
    const val CMD_SYNC_BATTERY = 0x42
    const val CMD_DEVICE_INFO = 0x43
    const val CMD_AI_VOICE_WAKE = 0x44
    const val CMD_HEARTBEAT = 0x45
    const val CMD_WEAR_CHECK = 0x46
    const val CMD_WEAR_FUNCTION_SUPPORT = 0x47
    const val CMD_AI_VOICE_PLAY = 0x48
    const val CMD_OPEN_BT = 0x49
    const val CMD_CAMERA_STATUS_GET = 0x4A
    const val CMD_SHORTHAND = 0x4B
    const val CMD_HEAD_ANGLE = 0x4C
    const val CMD_PUSH_MESSAGE = 0x4F
    const val CMD_VOLUME = 0x51
    const val CMD_SPEAK_SOUND_SWITCH = 0x52
    const val CMD_GYRO_CONFIG = 0x53
    const val CMD_DEVICE_SWITCH_STATUS = 0x54
    const val CMD_GYRO_AUTHOR = 0x55
    const val CMD_CHAT_RESPONSE = 0x56
    const val CMD_CHAT_QUESTION = 0x5D
    const val CMD_CHAT_DEEPSEEK = 0x5E
    const val CMD_PUSH_APP_MESSAGE_OPEN = 0x60
    const val CMD_OTA_URL_TO_SOC = 0xFC
    const val CMD_PICTURE_THUMBNAILS = 0xFD
    const val CMD_TEST_PCM = 0xF2 // SAFETY: test/diagnostic only

    // ---- Response IDs (glasses -> app) --------------------------------------
    const val RESP_CLASSIC_BT = 0x2E
    const val RESP_SYNC_TIME = 0x40
    const val RESP_GLASSES_CONTROL = 0x41
    const val RESP_BATTERY = 0x42
    const val RESP_DEVICE_INFO = 0x43
    const val RESP_AI_VOICE = 0x44
    const val RESP_WEAR = 0x46
    const val RESP_TOUCH_SUPPORT = 0x47
    const val RESP_AI_VOICE_PLAY_STATUS = 0x48
    const val RESP_CAMERA_STATUS = 0x4A
    const val RESP_SHORTHAND = 0x4B
    const val RESP_HEAD_ANGLE = 0x4C
    const val RESP_VOLUME = 0x51
    const val RESP_GYRO_CONFIG = 0x53
    const val RESP_DEVICE_SWITCH_STATUS = 0x54
    const val RESP_GYRO_AUTHOR = 0x55
    const val RESP_CHAT_GPT = 0x56
    const val RESP_AI_CHAT_AUDIO = 0x59
    const val RESP_CHAT_GPT_QUESTION = 0x5D
    const val RESP_DEVICE_NOTIFY = 0x73
    const val RESP_PICTURE_THUMBNAILS = 0xFD
    const val RESP_FACTORY_TEST = 0xF2

    /** Persistent-response key registered in LargeDataHandler.noClearMap. */
    const val PERSISTENT_NOTIFY_KEY = 0x73

    data class Frame(
        val command: Int,
        val payload: ByteArray,
        val crcValid: Boolean,
        val declaredLength: Int
    ) {
        /** Full frame bytes as received/encoded, rebuilt deterministically. */
        fun toByteArray(): ByteArray = encode(command, payload)
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Frame) return false
            return command == other.command && crcValid == other.crcValid &&
                declaredLength == other.declaredLength && payload.contentEquals(other.payload)
        }
        override fun hashCode(): Int =
            (((command * 31 + crcValid.hashCode()) * 31 + declaredLength) * 31) + payload.contentHashCode()
    }

    /** CRC16/MODBUS: init FFFF, reflected polynomial A001, little-endian serialisation. */
    fun crc16Modbus(bytes: ByteArray): Int {
        var crc = 0xFFFF
        for (byte in bytes) {
            crc = crc xor (byte.toInt() and 0xFF)
            repeat(8) {
                crc = if ((crc and 1) != 0) (crc ushr 1) xor 0xA001 else crc ushr 1
            }
        }
        return crc and 0xFFFF
    }

    /**
     * Mirrors LargeDataHandler.addHeader(). For an empty payload the APK leaves the
     * length field at zero and writes 0xFFFF into the CRC field explicitly; this is
     * numerically identical to CRC16(empty), and is reproduced here.
     */
    fun encode(command: Int, payload: ByteArray = byteArrayOf()): ByteArray {
        require(command in 0..0xFF) { "command out of byte range: $command" }
        require(payload.size <= MAX_PAYLOAD_BYTES) { "payload too large: ${payload.size}" }
        val crc = crc16Modbus(payload)
        return ByteArray(HEADER_SIZE + payload.size).also { out ->
            out[0] = MAGIC.toByte()
            out[1] = command.toByte()
            out[2] = (payload.size and 0xFF).toByte()
            out[3] = ((payload.size ushr 8) and 0xFF).toByte()
            out[4] = (crc and 0xFF).toByte()
            out[5] = ((crc ushr 8) and 0xFF).toByte()
            payload.copyInto(out, HEADER_SIZE)
        }
    }

    fun encodeGlassesControl(payload: ByteArray): ByteArray = encode(CMD_GLASSES_CONTROL, payload)

    /** Strict frame parse. Length must match exactly; CRC validity is reported. */
    fun decode(frameBytes: ByteArray, rejectBadCrc: Boolean = false): Frame? {
        if (frameBytes.size < HEADER_SIZE) return null
        if ((frameBytes[0].toInt() and 0xFF) != MAGIC) return null
        val length = u16(frameBytes, 2)
        if (frameBytes.size != HEADER_SIZE + length) return null
        val expectedCrc = u16(frameBytes, 4)
        val payload = frameBytes.copyOfRange(HEADER_SIZE, frameBytes.size)
        val crcValid = crc16Modbus(payload) == expectedCrc
        if (rejectBadCrc && !crcValid) return null
        return Frame(frameBytes[1].toInt() and 0xFF, payload, crcValid, length)
    }

    private fun u16(bytes: ByteArray, at: Int): Int =
        (bytes[at].toInt() and 0xFF) or ((bytes[at + 1].toInt() and 0xFF) shl 8)

    // ---- Verified request builders ------------------------------------------
    fun requestClassicBluetoothFrame(): ByteArray = encode(CMD_SYNC_CLASSIC_BT, byteArrayOf(0))
    fun requestTimeFrame(
        year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int,
        languageCode: Int, timezoneHours: Float
    ): ByteArray = encode(CMD_SYNC_TIME, buildSyncTimePayload(year, month, day, hour, minute, second, languageCode, timezoneHours))
    fun requestDeviceInfoFrame(): ByteArray = encode(CMD_DEVICE_INFO, byteArrayOf(0, 0))
    fun requestBatteryFrame(): ByteArray = encode(CMD_SYNC_BATTERY, byteArrayOf(0, 0))
    fun requestWearFunctionSupportFrame(): ByteArray = encode(CMD_WEAR_FUNCTION_SUPPORT, byteArrayOf(1, 0))
    fun requestVolumeControlFrame(): ByteArray = encode(CMD_VOLUME, byteArrayOf(1))
    fun requestCameraStatusFrame(): ByteArray = encode(CMD_CAMERA_STATUS_GET, byteArrayOf(1))
    fun requestHeadAngleFrame(): ByteArray = encode(CMD_HEAD_ANGLE, byteArrayOf(1))
    fun requestGyroConfigFrame(mode: Int): ByteArray = encode(CMD_GYRO_CONFIG, byteArrayOf(1, mode.toByte()))
    fun requestPictureThumbnailsFrame(index: Int): ByteArray =
        encode(CMD_PICTURE_THUMBNAILS, byteArrayOf(1, (index and 0xFF).toByte(), ((index ushr 8) and 0xFF).toByte()))
    fun requestHeartbeatFrame(value: Int): ByteArray = encode(CMD_HEARTBEAT, byteArrayOf(value.toByte(), 1))
    fun requestOpenBtFrame(): ByteArray = encode(CMD_OPEN_BT, byteArrayOf(2, 1))

    /** CORRECTION (E-009): APK sends [0x02, mode], not [mode, 0x00]. */
    fun aiVoicePlaybackFrame(mode: Int): ByteArray =
        encode(CMD_AI_VOICE_PLAY, byteArrayOf(0x02, mode.toByte()))

    fun aiVoiceWakeFrame(enabled: Boolean, value: Boolean): ByteArray =
        if (enabled) encode(CMD_AI_VOICE_WAKE, byteArrayOf(2, if (value) 1 else 0))
        else encode(CMD_AI_VOICE_WAKE, byteArrayOf(1, 0))

    fun wearCheckFrame(enabled: Boolean, on: Boolean): ByteArray =
        if (enabled) encode(CMD_WEAR_CHECK, byteArrayOf(2, if (on) 1 else 0))
        else encode(CMD_WEAR_CHECK, byteArrayOf(1, 0))

    fun deviceSwitchStatusFrame(set: Boolean, id: Int, enable: Boolean): ByteArray =
        if (set) encode(CMD_DEVICE_SWITCH_STATUS, byteArrayOf(2, (id and 0xFF).toByte(), if (enable) 1 else 2))
        else encode(CMD_DEVICE_SWITCH_STATUS, byteArrayOf(1, (id and 0xFF).toByte(), 0))

    /** RecordSettingActivity camera setting writes through command 0x41. */
    fun setPhotoResolutionFrame(value: Int): ByteArray =
        encodeGlassesControl(byteArrayOf(0x02, 0x08, 0x01, value.toByte()))

    fun setVideoResolutionFrame(value: Int): ByteArray =
        encodeGlassesControl(byteArrayOf(0x02, 0x08, 0x02, value.toByte()))

    fun setVideoDirectionAndDurationFrame(direction: Int, durationSeconds: Int): ByteArray {
        require(direction in 0..0xFF && durationSeconds in 0..0xFFFF)
        return encodeGlassesControl(byteArrayOf(
            0x02, 0x02, direction.toByte(),
            (durationSeconds and 0xFF).toByte(), ((durationSeconds ushr 8) and 0xFF).toByte()
        ))
    }

    fun setHeadAngleFrame(angle: Int, a: Int, b: Int): ByteArray =
        encode(CMD_HEAD_ANGLE, byteArrayOf(2, angle.toByte(), (a and 0xFF).toByte(), (b and 0xFF).toByte()))

    fun setVolumeControlFrame(
        minMusic: Int, maxMusic: Int, curMusic: Int,
        minCall: Int, maxCall: Int, curCall: Int,
        minSystem: Int, maxSystem: Int, curSystem: Int, currentType: Int
    ): ByteArray {
        fun b(v: Int) = (v and 0xFF).toByte()
        return encode(CMD_VOLUME, byteArrayOf(
            2, 1, b(minMusic), b(maxMusic), b(curMusic),
            2, b(minCall), b(maxCall), b(curCall),
            3, b(minSystem), b(maxSystem), b(curSystem), b(currentType)
        ))
    }

    fun earphoneCameraStatusSettingFrame(cameraOn: Boolean, rotationOn: Boolean): ByteArray {
        val payload = byteArrayOf(2, 2, 1)
        if (cameraOn) payload[1] = 1
        if (rotationOn) payload[2] = 2
        return encode(CMD_CAMERA_STATUS_GET, payload)
    }

    fun speakSoundSwitchFrame(on: Boolean): ByteArray =
        encode(CMD_SPEAK_SOUND_SWITCH, byteArrayOf(2, if (on) 2 else 1))

    fun setPushAppMessageOpenFrame(): ByteArray =
        encode(CMD_PUSH_APP_MESSAGE_OPEN, byteArrayOf(0xFF.toByte(), 0x9F.toByte()))

    /** Notification relay transport. Never log payload contents. */
    fun pushMessageFrame(bytes: ByteArray): ByteArray = encode(CMD_PUSH_MESSAGE, bytes)

    /** Gyro authorisation chunk builder (payload body inside command 0x55). */
    fun gyroAuthorChunk(total: Int, index: Int, chunk: ByteArray): ByteArray =
        encode(CMD_GYRO_AUTHOR, byteArrayOf(
            2, 4, (total and 0xFF).toByte(), (index and 0xFF).toByte(),
            (chunk.size and 0xFF).toByte(), ((chunk.size ushr 8) and 0xFF).toByte()
        ) + chunk)

    fun gyroAuthorRequest(mode: Int): ByteArray = encode(CMD_GYRO_AUTHOR, byteArrayOf(1, mode.toByte()))

    /** DeepSeek/ChatGPT text: UTF-16LE with a one-byte stream marker. */
    fun chatDeepSeekFrame(text: String, marker: Int): ByteArray {
        require(marker in 0..2)
        val utf16 = text.toByteArray(Charset.forName("UTF-16LE"))
        return encode(CMD_CHAT_DEEPSEEK, byteArrayOf(marker.toByte()) + utf16)
    }

    /**
     * CORRECTION (E-009): WifiInfoReq stores {0x02, (byte) text.length} + UTF-8.
     * It is used by writeIpToSoc(0xFC) for the local OTA HTTP URL, not for Wi-Fi credentials.
     */
    fun encodeWifiInfoReq(text: String): ByteArray {
        val utf8 = text.toByteArray(StandardCharsets.UTF_8)
        require(text.length <= 0xFF) { "WifiInfoReq length byte overflow: ${text.length}" }
        return byteArrayOf(0x02, text.length.toByte()) + utf8
    }

    fun otaUrlFrame(url: String): ByteArray = encode(CMD_OTA_URL_TO_SOC, encodeWifiInfoReq(url))

    /** SyncTime payload: 6 BCD fields + language + timezone + 1 (9 bytes). */
    fun buildSyncTimePayload(
        year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int,
        languageCode: Int, timezoneHours: Float
    ): ByteArray {
        fun bcd(v: Int): Int = (((v / 10) % 10) shl 4) or (v % 10)
        val tz = (((timezoneHours + 24f) % 24f) * 2f + 1f).toInt() and 0xFF
        return byteArrayOf(
            bcd(year % 2000).toByte(), bcd(month).toByte(), bcd(day).toByte(),
            bcd(hour).toByte(), bcd(minute).toByte(), bcd(second).toByte(),
            languageCode.toByte(), tz.toByte(), 1
        )
    }

    // ---- Response parsers (all length-validated) -----------------------------
    data class ClassicBluetoothInfo(val address: String, val name: String)

    fun parseClassicBluetoothInfo(loadData: ByteArray): ClassicBluetoothInfo? {
        if (loadData.size < 13) return null
        val address = loadData.copyOfRange(6, 12).joinToString(":") { "%02X".format(it.toInt() and 0xFF) }
        val nameLength = loadData[12].toInt() and 0xFF
        if (loadData.size < 13 + nameLength) return null
        val name = loadData.copyOfRange(13, 13 + nameLength).toString(StandardCharsets.UTF_8)
        return ClassicBluetoothInfo(address, name)
    }

    data class DeviceFirmwareInfo(
        val firmwareVersion: String, val hardwareVersion: String,
        val wifiFirmwareVersion: String, val wifiHardwareVersion: String
    )

    fun parseDeviceFirmwareInfo(loadData: ByteArray): DeviceFirmwareInfo? {
        if (loadData.size < 15) return null
        val lengths = listOf(u16(loadData, 7), u16(loadData, 9), u16(loadData, 11), u16(loadData, 13))
        var cursor = 15
        val values = ArrayList<String>(4)
        for (length in lengths) {
            if (cursor + length > loadData.size) return null
            values += loadData.copyOfRange(cursor, cursor + length).toString(StandardCharsets.UTF_8)
            cursor += length
        }
        return DeviceFirmwareInfo(values[0], values[1], values[2], values[3])
    }

    data class BatteryState(val percent: Int, val charging: Boolean)

    fun parseBatteryState(loadData: ByteArray): BatteryState? {
        if (loadData.size <= 7) return null
        return BatteryState(loadData[6].toInt() and 0xFF, (loadData[7].toInt() and 0xFF) == 1)
    }

    data class VolumeLevels(
        val minMusic: Int, val maxMusic: Int, val currentMusic: Int,
        val minCall: Int, val maxCall: Int, val currentCall: Int,
        val minSystem: Int, val maxSystem: Int, val currentSystem: Int,
        val currentType: Int
    )

    fun parseVolumeLevels(loadData: ByteArray): VolumeLevels? {
        if (loadData.size <= 19) return null
        fun u(i: Int) = loadData[i].toInt() and 0xFF
        return VolumeLevels(
            u(8), u(9), u(10), u(12), u(13), u(14), u(16), u(17), u(18), u(19)
        )
    }

    data class Capabilities(
        val modelId: Int,
        val translationSupport: Boolean,
        val wearCheckSupport: Boolean,
        val legacyResponse: Boolean,
        val volumeControl: Boolean?,
        val earphone: Boolean?,
        val supportAI: Boolean?,
        val gyroSupport: Boolean?,
        val rotationSupport: Boolean?,
        val videoDirection: Boolean?,
        val offlineVoice: Boolean?,
        val videoTimestamp: Boolean?,
        val videoCut: Boolean?,
        val videoInterpolation: Boolean?,
        val gyroAuthor: Boolean?,
        val horizontalCorrection: Boolean?,
        val supportV881: Boolean?,
        val supportResolution: Boolean?,
        val supportRTChat: Boolean?,
        val supportLiveReview: Boolean?
    )

    /**
     * Mirrors the three length branches of GlassesTouchSupportRsp.acceptData().
     * CORRECTION (E-009): supportAI is active-low ((b & 4) == 0).
     */
    fun parseCapabilities(loadData: ByteArray): Capabilities? {
        if (loadData.size <= 8) return null
        val model = loadData[7].toInt() and 0xFF
        val translation = (loadData[8].toInt() and 0xFF) == 1
        val legacy = loadData.size <= 10
        val wear = if (legacy && loadData.size <= 9) true
                   else (loadData[9].toInt() and 0xFF) == 0
        if (legacy) {
            return Capabilities(model, translation, wear, true,
                null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null)
        }
        fun flag(index: Int, mask: Int): Boolean? =
            if (loadData.size > index) ((loadData[index].toInt() and 0xFF) and mask) != 0 else null
        val b10 = loadData[10].toInt() and 0xFF
        val ai = if (loadData.size > 10) (b10 and 0x04) == 0 else null
        return Capabilities(
            modelId = model,
            translationSupport = translation,
            wearCheckSupport = wear,
            legacyResponse = false,
            volumeControl = flag(10, 0x01),
            earphone = flag(10, 0x02),
            supportAI = ai,
            gyroSupport = flag(10, 0x10),
            rotationSupport = flag(10, 0x20),
            videoDirection = flag(10, 0x80),
            offlineVoice = flag(11, 0x01),
            videoTimestamp = flag(11, 0x02),
            videoCut = flag(11, 0x20),
            videoInterpolation = flag(11, 0x40),
            gyroAuthor = flag(12, 0x01),
            horizontalCorrection = flag(12, 0x10),
            supportV881 = flag(12, 0x08),
            supportResolution = flag(12, 0x20),
            supportRTChat = flag(12, 0x40),
            supportLiveReview = flag(12, 0x80)
        )
    }

    data class WifiCredentials(val ssid: String, val password: String)

    fun deriveWifiCredentials(bluetoothDeviceName: String, bluetoothMac: String): WifiCredentials {
        val namePart = bluetoothDeviceName.substringAfterLast('_')
        val macPart = bluetoothMac.replace(":", "").let { if (it.length > 20) it.substring(0, 20) else it }
        return WifiCredentials("${namePart}_$macPart", "123456789")
    }

    sealed class DeviceNotification {
        data class Temperature(val value: Int, val encodedBytes: Int) : DeviceNotification()
        data class PreviewIp(val address: String) : DeviceNotification()
        object P2pError : DeviceNotification()
        data class Unknown(val eventCode: Int) : DeviceNotification()
    }

    fun parseDeviceNotification(loadData: ByteArray): DeviceNotification? {
        if (loadData.size <= 6) return null
        return when (loadData[6].toInt() and 0xFF) {
            1 -> if (loadData.size > 7) DeviceNotification.Temperature(loadData[7].toInt() and 0xFF, 1) else null
            11 -> if (loadData.size > 8) DeviceNotification.Temperature(u16(loadData, 7), 2) else null
            8 -> extractPreviewIpFromDeviceNotify(loadData)?.let { DeviceNotification.PreviewIp(it) }
            9 -> DeviceNotification.P2pError
            else -> DeviceNotification.Unknown(loadData[6].toInt() and 0xFF)
        }
    }

    fun extractPreviewIpFromDeviceNotify(loadData: ByteArray): String? {
        if (loadData.size <= 10) return null
        return listOf(7, 8, 9, 10).joinToString(".") { (loadData[it].toInt() and 0xFF).toString() }
    }

    fun rtspPreviewUrl(ip: String): String = "rtsp://$ip:8554/ch0"
}

/** Recovered control payloads under command 0x41. These are app-side facts. */
object SeeQRecoveredPayloads {
    val QUERY_VIDEO_DIRECTION_OR_DURATION = byteArrayOf(0x01, 0x02)
    val QUERY_ADDITIONAL_SETTING = byteArrayOf(0x01, 0x06)
    val QUERY_PHOTO_RESOLUTION = byteArrayOf(0x01, 0x08, 0x01)
    val QUERY_VIDEO_RESOLUTION = byteArrayOf(0x01, 0x08, 0x02)

    val TAKE_PHOTO = byteArrayOf(0x02, 0x01, 0x01)
    val START_VIDEO = byteArrayOf(0x02, 0x01, 0x02)
    val START_AUDIO_RECORDING = byteArrayOf(0x02, 0x01, 0x08)
    val EXIT_AI_MODE = byteArrayOf(0x02, 0x01, 0x0B)
    val READ_ALBUM_COUNTS = byteArrayOf(0x02, 0x04)
    val IMPORT_ALBUM_A = byteArrayOf(0x02, 0x01, 0x04, 0x01)
    val IMPORT_ALBUM_B = byteArrayOf(0x02, 0x01, 0x04, 0x02)
    val FILE_DOWNLOAD_COMPLETE = byteArrayOf(0x02, 0x01, 0x09)
    val PREVIEW_IMPORT_A = byteArrayOf(0x02, 0x01, 0x14, 0x01)
    val PREVIEW_IMPORT_B = byteArrayOf(0x02, 0x01, 0x14, 0x02)
    val PREVIEW_CLEANUP = byteArrayOf(0x02, 0x01, 0x15, 0x01)
    val RESET_DEVICE_P2P = byteArrayOf(0x02, 0x01, 0x0F)

    fun frame(payload: ByteArray): ByteArray = SeeQProtocol.encodeGlassesControl(payload)
}

object SeeQCameraSettingValues {
    const val DIRECTION_HORIZONTAL = 1
    const val DIRECTION_VERTICAL = 2
    const val PHOTO_ULTRA_HD = 1
    const val PHOTO_DEFAULT = 2
    val VIDEO_DURATION_SECONDS = listOf(15, 30, 60, 180, 540, 720)
    val AUDIO_RECORD_LIMIT_SECONDS = listOf(1_800, 3_600, 7_200)
    val VIDEO_RESOLUTIONS = listOf(
        1 to "2.5K/30fps 4:3", 2 to "2.5K/30fps 3:4", 3 to "1080P/60fps 16:9",
        4 to "1080P/30fps 16:9", 5 to "2.5K/30fps 16:9", 6 to "2.5K/30fps 9:16"
    )
}

object SeeQMediaEndpoints {
    const val MEDIA_CONFIG_FILE = "media.config"
    const val VIDEO_FILE_LIST = "vf_list.txt"
    const val LOG_LIST_FILE = "log.list"
    fun mediaConfig(ip: String) = "http://$ip/files/$MEDIA_CONFIG_FILE"
    fun videoFileList(ip: String) = "http://$ip:80/storage/sd0/C/DCIM/1/$VIDEO_FILE_LIST"
    fun logList(ip: String) = "http://$ip/files/log/$LOG_LIST_FILE"
    fun mediaFile(ip: String, fileName: String, logs: Boolean = false): String {
        require(fileName.isNotBlank() && !fileName.contains("..") &&
            !fileName.contains('/') && !fileName.contains('\\')) { "unsafe filename" }
        return "http://$ip${if (logs) "/files/log/" else "/files/"}$fileName"
    }
}
