package app.orbit.glasses.seeq

import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Simulated SeeQ device. Uses the actual recovered protocol structures and response
 * layouts — no simplified invented messages. It is transport-agnostic and runs on the JVM.
 *
 * The mock never logs payload contents; it records command IDs only.
 */
class MockSeeQDevice(
    private val fragmentSize: Int = 18,
    private val batteryPercent: Int = 87,
    private val charging: Boolean = true,
    private val capabilitiesSupported: Boolean = true,
    private val dropResponseFor: Int? = null,
    private val corruptResponseFor: Int? = null,
    private val emitNotificationOnConnect: Boolean = true
) : SeeQCommandTransport {

    private val connected = AtomicBoolean(true)
    var onNotification: ((ByteArray) -> Unit)? = null

    /** Command IDs received (no payload values are retained). */
    private val _received = mutableListOf<Int>()
    val received: List<Int> get() = synchronized(_received) { _received.toList() }

    override fun isConnected(): Boolean = connected.get()

    fun disconnect() {
        connected.set(false)
    }

    fun reconnect() {
        connected.set(true)
        if (emitNotificationOnConnect) emitDeviceNotification()
    }

    override fun send(frame: ByteArray) {
        val decoded = SeeQProtocol.decode(frame) ?: return
        synchronized(_received) { _received += decoded.command }
        if (decoded.command == SeeQProtocol.CMD_TEST_PCM) return
        if (decoded.command == dropResponseFor) return

        val response = buildResponse(decoded) ?: return
        deliver(response, corrupt = decoded.command == corruptResponseFor)
    }

    /** Deliver a frame split into BLE-notification-sized chunks. */
    fun deliver(frame: ByteArray, corrupt: Boolean = false) {
        val wire = if (corrupt && frame.size > SeeQProtocol.HEADER_SIZE) {
            frame.clone().also { it[SeeQProtocol.HEADER_SIZE] = (it[SeeQProtocol.HEADER_SIZE] + 1).toByte() }
        } else frame
        if (fragmentSize <= 0 || wire.size <= fragmentSize) {
            onNotification?.invoke(wire)
            return
        }
        var at = 0
        while (at < wire.size) {
            val end = minOf(at + fragmentSize, wire.size)
            onNotification?.invoke(wire.copyOfRange(at, end))
            at = end
        }
    }

    fun emitDeviceNotification(ip: String = "192.168.4.1") {
        val octets = ip.split('.').map { it.toInt() and 0xFF }
        require(octets.size == 4)
        // Frame layout: payload[0] = event, payload[1..4] = IP octets.
        val payload = byteArrayOf(8, octets[0].toByte(), octets[1].toByte(), octets[2].toByte(), octets[3].toByte())
        deliver(SeeQProtocol.encode(SeeQProtocol.RESP_DEVICE_NOTIFY, payload))
    }

    fun emitCorruptNotification() {
        onNotification?.invoke(byteArrayOf(0x00, 0x01, 0x02, 0xBC.toByte(), 0x41))
    }

    private fun buildResponse(request: SeeQProtocol.Frame): ByteArray? = when (request.command) {
        SeeQProtocol.CMD_SYNC_TIME ->
            SeeQProtocol.encode(SeeQProtocol.RESP_SYNC_TIME, byteArrayOf(1))
        SeeQProtocol.CMD_DEVICE_INFO -> {
            val fw = "FW-1.0".toByteArray(StandardCharsets.UTF_8)
            val hw = "HW-2".toByteArray(StandardCharsets.UTF_8)
            val wfw = "WF-3".toByteArray(StandardCharsets.UTF_8)
            val whw = "WH-4".toByteArray(StandardCharsets.UTF_8)
            fun len(v: ByteArray) = byteArrayOf((v.size and 0xFF).toByte(), ((v.size ushr 8) and 0xFF).toByte())
            val payload = byteArrayOf(0) + len(fw) + len(hw) + len(wfw) + len(whw) + fw + hw + wfw + whw
            SeeQProtocol.encode(SeeQProtocol.RESP_DEVICE_INFO, payload)
        }
        SeeQProtocol.CMD_SYNC_BATTERY ->
            SeeQProtocol.encode(SeeQProtocol.RESP_BATTERY, byteArrayOf(batteryPercent.toByte(), if (charging) 1 else 0))
        SeeQProtocol.CMD_WEAR_FUNCTION_SUPPORT -> {
            val payload = if (capabilitiesSupported) {
                byteArrayOf(0, 2, 1, 0, 0x93.toByte(), 0x63, 0xD9.toByte(), 0)
            } else {
                byteArrayOf(0, 1, 1, 0)
            }
            SeeQProtocol.encode(SeeQProtocol.RESP_TOUCH_SUPPORT, payload)
        }
        SeeQProtocol.CMD_VOLUME ->
            SeeQProtocol.encode(
                SeeQProtocol.RESP_VOLUME,
                byteArrayOf(0, 0, 1, 15, 8, 0, 2, 12, 6, 0, 0, 10, 5, 3)
            )
        SeeQProtocol.CMD_SYNC_CLASSIC_BT -> {
            val mac = byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 0xDD.toByte(), 0xEE.toByte(), 0xFF.toByte())
            val name = "SEQ".toByteArray(StandardCharsets.UTF_8)
            SeeQProtocol.encode(SeeQProtocol.RESP_CLASSIC_BT, mac + byteArrayOf(name.size.toByte()) + name)
        }
        SeeQProtocol.CMD_GLASSES_CONTROL -> mockControlResponse(request)
        SeeQProtocol.CMD_CAMERA_STATUS_GET ->
            SeeQProtocol.encode(SeeQProtocol.RESP_CAMERA_STATUS, byteArrayOf(0, 1, 0, 1))
        SeeQProtocol.CMD_HEAD_ANGLE ->
            SeeQProtocol.encode(SeeQProtocol.RESP_HEAD_ANGLE, byteArrayOf(0, 0, 10, 0, 20))
        SeeQProtocol.CMD_GYRO_CONFIG ->
            SeeQProtocol.encode(SeeQProtocol.RESP_GYRO_CONFIG, byteArrayOf(0, 1))
        SeeQProtocol.CMD_HEARTBEAT ->
            SeeQProtocol.encode(SeeQProtocol.CMD_HEARTBEAT, byteArrayOf(1))
        else -> null
    }

    private fun mockControlResponse(request: SeeQProtocol.Frame): ByteArray? {
        val p = request.payload
        if (p.isEmpty()) return null
        // Setting queries and control payloads: mirror the vendor's dataType responses.
        return when {
            p.contentEquals(SeeQRecoveredPayloads.READ_ALBUM_COUNTS) ->
                SeeQControlResponseParser.frame(4, byteArrayOf(12, 0, 3, 0, 1, 0, 1))
            p.contentEquals(SeeQRecoveredPayloads.QUERY_PHOTO_RESOLUTION) ->
                SeeQControlResponseParser.frame(8, byteArrayOf(1, 2))
            p.contentEquals(SeeQRecoveredPayloads.QUERY_VIDEO_RESOLUTION) ->
                SeeQControlResponseParser.frame(8, byteArrayOf(2, 3, 1))
            p.contentEquals(SeeQRecoveredPayloads.QUERY_VIDEO_DIRECTION_OR_DURATION) ->
                SeeQControlResponseParser.frame(2, byteArrayOf(2, 60, 0, 1, 15, 0, 30, 0))
            p.contentEquals(SeeQRecoveredPayloads.TAKE_PHOTO) ->
                SeeQControlResponseParser.frame(1, byteArrayOf(3, 0, 0))
            p.contentEquals(SeeQRecoveredPayloads.START_VIDEO) ->
                SeeQControlResponseParser.frame(1, byteArrayOf(2, 0))
            p.contentEquals(SeeQRecoveredPayloads.START_AUDIO_RECORDING) ->
                SeeQControlResponseParser.frame(1, byteArrayOf(8, 0))
            else -> SeeQControlResponseParser.frame(1, byteArrayOf(p.getOrElse(1) { 0 }, 0))
        }
    }
}
