package app.orbit.glasses.seeq

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import app.orbit.glasses.seeq.SeeQControlResponseParser.ControlResponse
import java.util.concurrent.TimeoutException

class SeeQCommandQueueMockTest {

    private fun setup(
        drop: Int? = null, corrupt: Int? = null, fragment: Int = 18
    ): Pair<MockSeeQDevice, SeeQCommandQueue> {
        lateinit var queue: SeeQCommandQueue
        val device = MockSeeQDevice(
            fragmentSize = fragment, dropResponseFor = drop, corruptResponseFor = corrupt,
            emitNotificationOnConnect = false
        )
        queue = SeeQCommandQueue(device, defaultTimeoutMs = 400, maxRetries = 1)
        device.onNotification = { bytes -> queue.onNotification(bytes) }
        return device to queue
    }

    @Test
    fun `full startup handshake using real protocol structures`() {
        val (device, queue) = setup()
        val time = queue.submit(SeeQProtocol.CMD_SYNC_TIME, SeeQProtocol.buildSyncTimePayload(0, 0, 0, 0, 0, 0, 1, 0f)).get(2, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals(SeeQProtocol.RESP_SYNC_TIME, time.command)
        val info = queue.submit(SeeQProtocol.CMD_DEVICE_INFO, byteArrayOf(0, 0)).get(2, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals("FW-1.0", SeeQProtocol.parseDeviceFirmwareInfo(info.toByteArray())!!.firmwareVersion)
        val battery = queue.submit(SeeQProtocol.CMD_SYNC_BATTERY, byteArrayOf(0, 0)).get(2, java.util.concurrent.TimeUnit.SECONDS)
        val b = SeeQProtocol.parseBatteryState(battery.toByteArray())!!
        assertEquals(87, b.percent)
        val caps = queue.submit(SeeQProtocol.CMD_WEAR_FUNCTION_SUPPORT, byteArrayOf(1, 0)).get(2, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals(2, SeeQProtocol.parseCapabilities(caps.toByteArray())!!.modelId)
        val volume = queue.submit(SeeQProtocol.CMD_VOLUME, byteArrayOf(1)).get(2, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals(15, SeeQProtocol.parseVolumeLevels(volume.toByteArray())!!.maxMusic)
        assertTrue(device.received.containsAll(
            listOf(0x40, 0x43, 0x42, 0x47, 0x51)
        ))
        queue.close()
    }

    @Test
    fun `camera photo workflow returns parsed work status`() {
        val (_, queue) = setup()
        val frame = queue.submit(SeeQProtocol.CMD_GLASSES_CONTROL, SeeQRecoveredPayloads.TAKE_PHOTO)
            .get(2, java.util.concurrent.TimeUnit.SECONDS)
        val status = SeeQControlResponseParser.parse(frame.toByteArray()) as ControlResponse.WorkStatus
        assertEquals(3, status.workType)
        assertEquals(0, status.errorCode)
        queue.close()
    }

    @Test
    fun `settings queries return dynamic video durations and album counts`() {
        val (_, queue) = setup()
        val video = queue.submit(SeeQProtocol.CMD_GLASSES_CONTROL, SeeQRecoveredPayloads.QUERY_VIDEO_DIRECTION_OR_DURATION)
            .get(2, java.util.concurrent.TimeUnit.SECONDS)
        val settings = SeeQControlResponseParser.parse(video.toByteArray()) as ControlResponse.VideoSettings
        assertEquals(listOf(15, 30), settings.durationChoices)
        val albums = queue.submit(SeeQProtocol.CMD_GLASSES_CONTROL, SeeQRecoveredPayloads.READ_ALBUM_COUNTS)
            .get(2, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals(ControlResponse.AlbumCounts(12, 3, 1, 1),             SeeQControlResponseParser.parse(albums.toByteArray()))
        queue.close()
    }

    @Test
    fun `serialized queue sends one command at a time`() {
        val (device, queue) = setup(fragment = 0)
        val futures = (1..6).map { queue.submit(SeeQProtocol.CMD_HEARTBEAT, byteArrayOf(it.toByte(), 1)) }
        futures.forEach { assertNotNull(it.get(3, java.util.concurrent.TimeUnit.SECONDS)) }
        assertEquals(6, device.received.size)
        assertEquals(1, device.received.distinct().size) // all six are the same heartbeat command
        assertNull(queue.pendingCommand)
        queue.close()
    }

    @Test
    fun `timeout retries bounded number of times then fails`() {
        val (device, queue) = setup(drop = SeeQProtocol.CMD_SYNC_BATTERY)
        val future = queue.submit(SeeQProtocol.CMD_SYNC_BATTERY, byteArrayOf(0, 0), timeoutMs = 120)
        val error = assertThrows(java.util.concurrent.ExecutionException::class.java) {
            future.get(3, java.util.concurrent.TimeUnit.SECONDS)
        }
        assertTrue(error.cause is TimeoutException)
        assertEquals(2, device.received.count { it == SeeQProtocol.CMD_SYNC_BATTERY })
        assertEquals(2, queue.timedOutCommands)
        queue.close()
    }

    @Test
    fun `unmatched and duplicate responses are counted`() {
        val (_, queue) = setup(fragment = 0)
        val unsolicited = SeeQProtocol.encode(SeeQProtocol.RESP_BATTERY, byteArrayOf(50, 0))
        queue.onNotification(unsolicited)
        assertEquals(1, queue.unmatchedResponses)

        val future = queue.submit(SeeQProtocol.CMD_SYNC_BATTERY, byteArrayOf(0, 0))
        queue.onNotification(SeeQProtocol.encode(SeeQProtocol.RESP_BATTERY, byteArrayOf(55, 0)))
        assertNotNull(future.get(2, java.util.concurrent.TimeUnit.SECONDS))
        queue.onNotification(SeeQProtocol.encode(SeeQProtocol.RESP_BATTERY, byteArrayOf(56, 0)))
        assertEquals(3, queue.unmatchedResponses) // unsolicited + mock's own reply + injected duplicate
        queue.close()
    }

    @Test
    fun `persistent notification listener receives device events`() {
        val (device, queue) = setup(fragment = 0)
        val events = mutableListOf<SeeQProtocol.DeviceNotification>()
        val listener: (SeeQProtocol.Frame) -> Unit = { frame ->
            SeeQProtocol.parseDeviceNotification(frame.toByteArray())?.let { events += it }
        }
        queue.addPersistentListener(SeeQProtocol.PERSISTENT_NOTIFY_KEY, listener)
        device.emitDeviceNotification("10.20.30.40")
        assertEquals(listOf(SeeQProtocol.DeviceNotification.PreviewIp("10.20.30.40")), events)
        queue.removePersistentListener(SeeQProtocol.PERSISTENT_NOTIFY_KEY, listener)
        device.emitDeviceNotification("10.20.30.41")
        assertEquals(1, events.size)
        queue.close()
    }

    @Test
    fun `corrupt response still delivered but flagged`() {
        val (_, queue) = setup(corrupt = SeeQProtocol.CMD_SYNC_BATTERY, fragment = 0)
        val frame = queue.submit(SeeQProtocol.CMD_SYNC_BATTERY, byteArrayOf(0, 0))
            .get(2, java.util.concurrent.TimeUnit.SECONDS)
        assertFalse(frame.crcValid)
        queue.close()
    }

    @Test
    fun `disconnect cancels pending operations`() {
        val device = MockSeeQDevice(dropResponseFor = SeeQProtocol.CMD_SYNC_BATTERY, emitNotificationOnConnect = false)
        val queue = SeeQCommandQueue(device, defaultTimeoutMs = 5_000, maxRetries = 3)
        device.onNotification = { }
        val future = queue.submit(SeeQProtocol.CMD_SYNC_BATTERY, byteArrayOf(0, 0))
        Thread.sleep(120)
        device.disconnect()
        queue.cancelAll("device disconnected")
        val error = assertThrows(java.util.concurrent.ExecutionException::class.java) {
            future.get(2, java.util.concurrent.TimeUnit.SECONDS)
        }
        assertTrue(error.cause is IllegalStateException)
        queue.close()
    }

    @Test
    fun `mock never simulates factory test command`() {
        val (device, queue) = setup()
        queue.submit(SeeQProtocol.CMD_TEST_PCM, byteArrayOf(2, 3, 0))
        Thread.sleep(160)
        assertTrue(device.received.contains(SeeQProtocol.CMD_TEST_PCM))
        assertEquals(1, device.received.count { it == SeeQProtocol.CMD_TEST_PCM })
        queue.close()
    }
}
