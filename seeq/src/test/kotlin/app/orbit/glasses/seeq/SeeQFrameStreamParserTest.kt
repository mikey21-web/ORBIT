package app.orbit.glasses.seeq

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import kotlin.test.assertContentEquals
import java.util.concurrent.TimeoutException

class SeeQFrameStreamParserTest {

    private val photo = SeeQProtocol.encodeGlassesControl(SeeQRecoveredPayloads.TAKE_PHOTO)
    private val video = SeeQProtocol.encodeGlassesControl(SeeQRecoveredPayloads.START_VIDEO)

    @Test
    fun `split notification reassembles frame`() {
        val parser = SeeQFrameStreamParser()
        assertTrue(parser.append(photo.copyOfRange(0, 4), 1_000).frames.isEmpty())
        val parsed = parser.append(photo.copyOfRange(4, photo.size), 1_100).frames.single()
        assertEquals(0x41, parsed.command)
        assertTrue(parsed.crcValid)
        assertContentEquals(SeeQRecoveredPayloads.TAKE_PHOTO, parsed.payload)
    }

    @Test
    fun `multiple frames in one notification`() {
        val parser = SeeQFrameStreamParser()
        val result = parser.append(photo + video, 1_000)
        assertEquals(2, result.frames.size)
        assertContentEquals(SeeQRecoveredPayloads.TAKE_PHOTO, result.frames[0].payload)
        assertContentEquals(SeeQRecoveredPayloads.START_VIDEO, result.frames[1].payload)
    }

    @Test
    fun `partial frame then next chunk with header split across chunks`() {
        val parser = SeeQFrameStreamParser()
        assertTrue(parser.append(photo.copyOfRange(0, 2), 100).frames.isEmpty())
        assertTrue(parser.append(photo.copyOfRange(2, 7), 150).frames.isEmpty())
        assertEquals(1, parser.append(photo.copyOfRange(7, photo.size), 200).frames.size)
    }

    @Test
    fun `timeout discards partial assembly`() {
        val parser = SeeQFrameStreamParser(assemblyTimeoutMs = 100)
        parser.append(photo.copyOfRange(0, 4), 1_000)
        val result = parser.append(photo.copyOfRange(4, photo.size), 2_000)
        assertTrue(result.frames.isEmpty())
        assertTrue(result.discardedBytes > 0)
    }

    @Test
    fun `fragment guard drops stream after ten fragments`() {
        val big = SeeQProtocol.encode(0x41, ByteArray(500))
        val parser = SeeQFrameStreamParser()
        repeat(10) { parser.append(big.copyOfRange(0, 4), 100L + it) }
        val r = parser.append(big.copyOfRange(0, 4), 200)
        assertTrue(r.frames.isEmpty())
        assertTrue(r.discardedBytes > 0)
    }

    @Test
    fun `resynchronises on magic byte after garbage`() {
        val parser = SeeQFrameStreamParser()
        val result = parser.append(byteArrayOf(0x11, 0x22) + photo, 1_000)
        assertEquals(1, result.frames.size)
        assertEquals(2, result.discardedBytes)
    }

    @Test
    fun `corrupt crc frame is reported not silently dropped`() {
        val corrupt = photo.clone().also { it[SeeQProtocol.HEADER_SIZE] = 0x09 }
        val parser = SeeQFrameStreamParser()
        val frame = parser.append(corrupt, 1_000).frames.single()
        assertFalse(frame.crcValid)
    }

    @Test
    fun `oversized declared length resynchronises without stalling`() {
        val parser = SeeQFrameStreamParser(maxPayloadBytes = 32)
        val bogus = byteArrayOf(0xBC.toByte(), 0x41.toByte(), 0xFF.toByte(), 0x7F, 0, 0)
        val result = parser.append(bogus + photo, 1_000)
        assertEquals(1, result.frames.size)
    }

    @Test
    fun `reset clears all assembly state`() {
        val parser = SeeQFrameStreamParser()
        parser.append(photo.copyOfRange(0, 3), 100)
        parser.reset()
        assertEquals(1, parser.append(photo, 200).frames.size)
    }
}
