package app.orbit.glasses.seeq

import app.orbit.glasses.seeq.SeeQControlResponseParser.ControlResponse
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import kotlin.test.assertContentEquals
import java.util.concurrent.TimeoutException
import kotlin.streams.toList

class SeeQProtocolTest {

    private fun hex(bytes: ByteArray) = bytes.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

    @Test
    fun `verified photo frame vector`() {
        val frame = SeeQProtocol.encodeGlassesControl(SeeQRecoveredPayloads.TAKE_PHOTO)
        assertEquals("BC 41 03 00 10 50 02 01 01", hex(frame))
        assertEquals(0x5010, SeeQProtocol.crc16Modbus(byteArrayOf(2, 1, 1)))
    }

    @Test
    fun `crc16 modbus edge cases`() {
        assertEquals(0xFFFF, SeeQProtocol.crc16Modbus(byteArrayOf()))
        val payload = byteArrayOf(2, 1, 2)
        val crc = SeeQProtocol.crc16Modbus(payload)
        val frame = SeeQProtocol.encodeGlassesControl(payload)
        assertEquals((crc and 0xFF).toByte(), frame[4])
        assertEquals(((crc ushr 8) and 0xFF).toByte(), frame[5])
    }

    @Test
    fun `empty payload uses explicit FFFF crc and zero length`() {
        val frame = SeeQProtocol.encode(0x40)
        assertContentEquals(byteArrayOf(0xBC.toByte(), 0x40, 0, 0, -1, -1), frame)
        val decoded = SeeQProtocol.decode(frame)!!
        assertEquals(0x40, decoded.command)
        assertEquals(0, decoded.payload.size)
        assertTrue(decoded.crcValid)
    }

    @Test
    fun `decode rejects malformed frames`() {
        val valid = SeeQProtocol.encodeGlassesControl(SeeQRecoveredPayloads.TAKE_PHOTO)
        assertNull(SeeQProtocol.decode(valid.copyOfRange(0, 5)))
        val badMagic = valid.clone().also { it[0] = 0x00 }
        assertNull(SeeQProtocol.decode(badMagic))
        val truncated = valid.copyOfRange(0, valid.size - 1)
        assertNull(SeeQProtocol.decode(truncated))
        val badLength = valid.clone().also { it[2] = 9 }
        assertNull(SeeQProtocol.decode(badLength))
        val oversized = byteArrayOf(0xBC.toByte(), 0x41.toByte(), -1, -1, 0, 0)
        assertNull(SeeQProtocol.decode(oversized))
    }

    @Test
    fun `decode reports crc validity and can reject corrupt frames`() {
        val frame = SeeQProtocol.encodeGlassesControl(SeeQRecoveredPayloads.TAKE_PHOTO)
        val corrupt = frame.clone().also { it[6] = 0x05 }
        val decoded = SeeQProtocol.decode(corrupt)!!
        assertFalse(decoded.crcValid)
        assertNull(SeeQProtocol.decode(corrupt, rejectBadCrc = true))
        assertEquals(0x41, decoded.command)
    }

    @Test
    fun `all recovered outbound command payloads encode with correct command id`() {
        val cases = listOf(
            SeeQRecoveredPayloads.TAKE_PHOTO, SeeQRecoveredPayloads.START_VIDEO,
            SeeQRecoveredPayloads.START_AUDIO_RECORDING, SeeQRecoveredPayloads.EXIT_AI_MODE,
            SeeQRecoveredPayloads.READ_ALBUM_COUNTS, SeeQRecoveredPayloads.IMPORT_ALBUM_A,
            SeeQRecoveredPayloads.IMPORT_ALBUM_B, SeeQRecoveredPayloads.FILE_DOWNLOAD_COMPLETE,
            SeeQRecoveredPayloads.PREVIEW_IMPORT_A, SeeQRecoveredPayloads.PREVIEW_IMPORT_B,
            SeeQRecoveredPayloads.PREVIEW_CLEANUP, SeeQRecoveredPayloads.RESET_DEVICE_P2P
        )
        cases.forEach {
            val decoded = SeeQProtocol.decode(SeeQProtocol.encodeGlassesControl(it))!!
            assertEquals(0x41, decoded.command)
            assertContentEquals(it, decoded.payload)
        }
    }

    @Test
    fun `corrected ai voice playback payload is 02 mode`() {
        val frame = SeeQProtocol.aiVoicePlaybackFrame(3)
        val decoded = SeeQProtocol.decode(frame)!!
        assertEquals(0x48, decoded.command)
        assertContentEquals(byteArrayOf(0x02, 0x03), decoded.payload)
    }

    @Test
    fun `corrected wifi info req uses 02 length prefix`() {
        val req = SeeQProtocol.encodeWifiInfoReq("http://10.0.0.2:8080/fw.swu")
        assertEquals(0x02, req[0].toInt() and 0xFF)
        assertEquals("http://10.0.0.2:8080/fw.swu".length, req[1].toInt() and 0xFF)
        assertEquals("http://10.0.0.2:8080/fw.swu", String(req.copyOfRange(2, req.size), Charsets.UTF_8))
        val ota = SeeQProtocol.decode(SeeQProtocol.otaUrlFrame("http://10.0.0.2:8080/fw.swu"))!!
        assertEquals(0xFC, ota.command)
        assertThrows(IllegalArgumentException::class.java) { SeeQProtocol.encodeWifiInfoReq("x".repeat(256)) }
    }

    @Test
    fun `sync time payload has nine bcd fields`() {
        val p = SeeQProtocol.buildSyncTimePayload(2026, 11, 23, 14, 5, 9, 1, 5.5f)
        assertEquals(9, p.size)
        assertEquals(((26 / 10) shl 4 or (26 % 10)).toByte(), p[0])
        assertEquals(((11 / 10) shl 4 or (11 % 10)).toByte(), p[1])
        assertEquals(((23 / 10) shl 4 or (23 % 10)).toByte(), p[2])
        assertEquals(((14 / 10) shl 4 or (14 % 10)).toByte(), p[3])
        assertEquals(((5 / 10) shl 4 or (5 % 10)).toByte(), p[4])
        assertEquals(((9 / 10) shl 4 or (9 % 10)).toByte(), p[5])
        assertEquals(1, p[6].toInt())
        assertEquals(1, p[8].toInt())
    }

    @Test
    fun `newly recovered command builders`() {
        assertEquals(0x49, SeeQProtocol.decode(SeeQProtocol.requestOpenBtFrame())!!.command)
        assertContentEquals(byteArrayOf(2, 1), SeeQProtocol.decode(SeeQProtocol.requestOpenBtFrame())!!.payload)
        assertContentEquals(byteArrayOf(2, 1, 1), SeeQProtocol.decode(SeeQProtocol.earphoneCameraStatusSettingFrame(true, false))!!.payload)
        assertContentEquals(byteArrayOf(2, 2, 2), SeeQProtocol.decode(SeeQProtocol.earphoneCameraStatusSettingFrame(false, true))!!.payload)
        assertContentEquals(byteArrayOf(2, 2), SeeQProtocol.decode(SeeQProtocol.speakSoundSwitchFrame(true))!!.payload)
        assertContentEquals(byteArrayOf(2, 1), SeeQProtocol.decode(SeeQProtocol.speakSoundSwitchFrame(false))!!.payload)
        assertTrue(SeeQProtocol.decode(SeeQProtocol.setPushAppMessageOpenFrame())!!.payload
            .contentEquals(byteArrayOf(0xFF.toByte(), 0x9F.toByte())))
        val vol = SeeQProtocol.decode(SeeQProtocol.setVolumeControlFrame(1, 15, 8, 2, 12, 6, 0, 10, 5, 3))!!
        assertEquals(0x51, vol.command)
        assertEquals(14, vol.payload.size)
        assertEquals(8, vol.payload[4].toInt())
        val gyro = SeeQProtocol.decode(SeeQProtocol.gyroAuthorChunk(3, 1, byteArrayOf(9, 8)))!!
        assertEquals(0x55, gyro.command)
        assertContentEquals(byteArrayOf(2, 4, 3, 1, 2, 0, 9, 8), gyro.payload)
        val chat = SeeQProtocol.decode(SeeQProtocol.chatDeepSeekFrame("Hi", 1))!!
        assertEquals(0x5E, chat.command)
        assertEquals(1, chat.payload[0].toInt())
        assertContentEquals("Hi".toByteArray(Charsets.UTF_16LE), chat.payload.copyOfRange(1, chat.payload.size))
    }

    @Test
    fun `response parsers all length validated`() {
        val classic = ByteArray(16).also {
            it[6] = 0xAA.toByte(); it[7] = 0xBB.toByte(); it[8] = 0xCC.toByte()
            it[9] = 0xDD.toByte(); it[10] = 0xEE.toByte(); it[11] = 0xFF.toByte()
            it[12] = 3; it[13] = 'S'.code.toByte(); it[14] = 'E'.code.toByte(); it[15] = 'Q'.code.toByte()
        }
        val info = SeeQProtocol.parseClassicBluetoothInfo(classic)!!
        assertEquals("AA:BB:CC:DD:EE:FF", info.address)
        assertEquals("SEQ", info.name)
        assertNull(SeeQProtocol.parseClassicBluetoothInfo(classic.copyOfRange(0, 12)))

        val battery = ByteArray(8).also { it[6] = 87.toByte(); it[7] = 1 }
        val b = SeeQProtocol.parseBatteryState(battery)!!
        assertEquals(87, b.percent); assertTrue(b.charging)
        assertNull(SeeQProtocol.parseBatteryState(ByteArray(7)))

        val volume = ByteArray(20).also {
            it[8] = 1; it[9] = 15; it[10] = 8
            it[12] = 2; it[13] = 12; it[14] = 6
            it[16] = 0; it[17] = 10; it[18] = 5; it[19] = 3
        }
        val v = SeeQProtocol.parseVolumeLevels(volume)!!
        assertEquals(15, v.maxMusic); assertEquals(6, v.currentCall); assertEquals(3, v.currentType)
        assertNull(SeeQProtocol.parseVolumeLevels(ByteArray(19)))

        val fw = ByteArray(21).also {
            it[7] = 1; it[9] = 2; it[11] = 1; it[13] = 2
            it[15] = 'F'.code.toByte(); it[16] = 'H'.code.toByte(); it[17] = 'W'.code.toByte()
            it[18] = 'W'.code.toByte(); it[19] = 'W'.code.toByte(); it[20] = 'H'.code.toByte()
        }
        val f = SeeQProtocol.parseDeviceFirmwareInfo(fw)!!
        assertEquals("F", f.firmwareVersion); assertEquals("HW", f.hardwareVersion)
        assertEquals("W", f.wifiFirmwareVersion); assertEquals("WH", f.wifiHardwareVersion)
        assertNull(SeeQProtocol.parseDeviceFirmwareInfo(fw.copyOfRange(0, 20)))
    }

    @Test
    fun `capability parser legacy and extended with active low ai bit`() {
        val legacy9 = ByteArray(9).also { it[7] = 2; it[8] = 1 }
        val l9 = SeeQProtocol.parseCapabilities(legacy9)!!
        assertTrue(l9.legacyResponse); assertTrue(l9.wearCheckSupport); assertNull(l9.supportAI)

        val legacy10 = ByteArray(10).also { it[7] = 2; it[8] = 1; it[9] = 0 }
        val l10 = SeeQProtocol.parseCapabilities(legacy10)!!
        assertTrue(l10.legacyResponse); assertTrue(l10.wearCheckSupport)
        assertEquals(0, ByteArray(10).also { it[9] = 1 }.let { SeeQProtocol.parseCapabilities(it)!!.wearCheckSupport.compareTo(false) })

        val ext = ByteArray(13).also {
            it[7] = 2; it[8] = 1; it[9] = 0
            it[10] = 0x93.toByte(); it[11] = 0x63; it[12] = 0xD9.toByte()
        }
        val c = SeeQProtocol.parseCapabilities(ext)!!
        assertFalse(c.legacyResponse)
        assertEquals(2, c.modelId)
        assertTrue(c.translationSupport); assertTrue(c.wearCheckSupport)
        assertTrue(c.volumeControl!!); assertTrue(c.earphone!!); assertTrue(c.supportAI!!) // active-low
        assertTrue(c.gyroSupport!!); assertFalse(c.rotationSupport!!); assertTrue(c.videoDirection!!)
        assertTrue(c.offlineVoice!!); assertTrue(c.videoTimestamp!!); assertTrue(c.videoCut!!)
        assertTrue(c.videoInterpolation!!); assertTrue(c.gyroAuthor!!)
        assertTrue(c.horizontalCorrection!!); assertTrue(c.supportV881!!)
        assertFalse(c.supportResolution!!); assertTrue(c.supportRTChat!!); assertTrue(c.supportLiveReview!!)
        assertNull(SeeQProtocol.parseCapabilities(ByteArray(8)))
    }

    @Test
    fun `device notification events and preview ip`() {
        val temp1 = ByteArray(8).also { it[6] = 1; it[7] = 26 }
        assertEquals(SeeQProtocol.DeviceNotification.Temperature(26, 1), SeeQProtocol.parseDeviceNotification(temp1))
        val temp2 = ByteArray(9).also { it[6] = 11; it[7] = 0x1A; it[8] = 0x01 }
        assertEquals(SeeQProtocol.DeviceNotification.Temperature(282, 2), SeeQProtocol.parseDeviceNotification(temp2))
        val ip = ByteArray(11).also { it[6] = 8; it[7] = 192.toByte(); it[8] = 168.toByte(); it[9] = 4; it[10] = 1 }
        assertEquals(SeeQProtocol.DeviceNotification.PreviewIp("192.168.4.1"), SeeQProtocol.parseDeviceNotification(ip))
        assertEquals("192.168.4.1", SeeQProtocol.extractPreviewIpFromDeviceNotify(ip))
        assertEquals(SeeQProtocol.DeviceNotification.P2pError,
            SeeQProtocol.parseDeviceNotification(ByteArray(7).also { it[6] = 9 }))
        assertEquals(SeeQProtocol.DeviceNotification.Unknown(7),
            SeeQProtocol.parseDeviceNotification(ByteArray(7).also { it[6] = 7 }))
        assertNull(SeeQProtocol.parseDeviceNotification(ByteArray(6)))
        assertEquals("rtsp://192.168.4.1:8554/ch0", SeeQProtocol.rtspPreviewUrl("192.168.4.1"))
    }

    @Test
    fun `wifi credential derivation and media endpoints`() {
        val wifi = SeeQProtocol.deriveWifiCredentials("SeeQ_Model_ABC", "AA:BB:CC:DD:EE:FF")
        assertEquals("ABC_AABBCCDDEEFF", wifi.ssid)
        assertEquals("123456789", wifi.password)
        val long = SeeQProtocol.deriveWifiCredentials("X_ABCD", "00112233445566778899AABBCCDDEEFF")
        assertEquals("ABCD_00112233445566778899", long.ssid)
        assertEquals("http://192.168.4.1/files/media.config", SeeQMediaEndpoints.mediaConfig("192.168.4.1"))
        assertEquals("http://192.168.4.1:80/storage/sd0/C/DCIM/1/vf_list.txt", SeeQMediaEndpoints.videoFileList("192.168.4.1"))
        assertEquals("http://192.168.4.1/files/log/log.list", SeeQMediaEndpoints.logList("192.168.4.1"))
        assertEquals("http://192.168.4.1/files/IMG_0001.jpg", SeeQMediaEndpoints.mediaFile("192.168.4.1", "IMG_0001.jpg"))
        assertThrows(IllegalArgumentException::class.java) { SeeQMediaEndpoints.mediaFile("192.168.4.1", "../secret") }
    }

    @Test
    fun `camera settings enums`() {
        assertEquals(1, SeeQCameraSettingValues.DIRECTION_HORIZONTAL)
        assertEquals(2, SeeQCameraSettingValues.DIRECTION_VERTICAL)
        assertEquals(listOf(15, 30, 60, 180, 540, 720), SeeQCameraSettingValues.VIDEO_DURATION_SECONDS)
        assertEquals(6, SeeQCameraSettingValues.VIDEO_RESOLUTIONS.size)
        val p = SeeQProtocol.decode(SeeQProtocol.setVideoDirectionAndDurationFrame(1, 540))!!
        assertContentEquals(byteArrayOf(2, 2, 1, 0x1C, 0x02), p.payload)
    }

    @Test
    fun `control response parser recovers every recovered layout`() {
        val work = SeeQControlResponseParser.parse(SeeQControlResponseParser.frame(1, byteArrayOf(3, 0, 0)))
        assertEquals(ControlResponse.WorkStatus(3, 0, 0), work)

        val albums = SeeQControlResponseParser.parse(SeeQControlResponseParser.frame(4, byteArrayOf(12, 0, 3, 0, 1, 0, 1)))
        assertEquals(ControlResponse.AlbumCounts(12, 3, 1, 1), albums)

        val settings = SeeQControlResponseParser.parse(
            SeeQControlResponseParser.frame(2, byteArrayOf(2, 60, 0, 1, 15, 0, 30, 0))
        ) as ControlResponse.VideoSettings
        assertEquals(2, settings.videoAngle)
        assertEquals(60, settings.videoDurationSeconds)
        assertEquals(listOf(15, 30), settings.durationChoices)

        val audio = SeeQControlResponseParser.parse(SeeQControlResponseParser.frame(6, byteArrayOf(0, 0x20, 0x07)))
        assertEquals(ControlResponse.AudioRecordSettings(1824), audio)

        val ip = SeeQControlResponseParser.parse(SeeQControlResponseParser.frame(3, byteArrayOf(0, 0, 192.toByte(), 168.toByte(), 4, 1)))
        assertEquals(ControlResponse.P2pIp("192.168.4.4", true), ip)

        val photo = SeeQControlResponseParser.parse(SeeQControlResponseParser.frame(8, byteArrayOf(1, 2)))
        assertEquals(ControlResponse.PhotoResolution(2, null), photo)

        assertNull(SeeQControlResponseParser.parse(ByteArray(4)))
    }
}
