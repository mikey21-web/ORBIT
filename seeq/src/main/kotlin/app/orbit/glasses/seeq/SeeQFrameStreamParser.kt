package app.orbit.glasses.seeq

/**
 * Bounded BLE notification reassembler modelled on the vendor's LargeDataParser:
 * 2048-byte assembly buffer, 10-fragment guard and 5000 ms assembly timeout.
 *
 * It resynchronises on the 0xBC marker, extracts one or more length-delimited frames
 * from a byte stream, reports CRC validity but (like the vendor) does not silently
 * drop a frame solely because its CRC is wrong — the caller decides.
 */
class SeeQFrameStreamParser(
    private val maxPayloadBytes: Int = SeeQProtocol.OBSERVED_ASSEMBLY_CAP_BYTES - SeeQProtocol.HEADER_SIZE,
    private val maxFragments: Int = SeeQProtocol.OBSERVED_FRAGMENT_GUARD,
    private val assemblyTimeoutMs: Long = SeeQProtocol.OBSERVED_ASSEMBLY_TIMEOUT_MS
) {
    private var pending = ByteArray(0)
    private var assemblyStartedAtMs = 0L
    private var fragmentCount = 0

    data class Result(val frames: List<SeeQProtocol.Frame>, val discardedBytes: Int)

    @Synchronized
    fun append(chunk: ByteArray, nowMs: Long = System.currentTimeMillis()): Result {
        var discarded = 0
        if (pending.isNotEmpty() && nowMs - assemblyStartedAtMs > assemblyTimeoutMs) {
            discarded += pending.size
            resetAssembly()
        }
        if (chunk.isNotEmpty()) {
            if (pending.isEmpty()) assemblyStartedAtMs = nowMs
            fragmentCount++
            if (fragmentCount > maxFragments) {
                discarded += pending.size + chunk.size
                resetAssembly()
                return Result(emptyList(), discarded)
            }
            pending += chunk
        }

        val frames = mutableListOf<SeeQProtocol.Frame>()
        while (pending.isNotEmpty()) {
            val marker = pending.indexOfFirst { (it.toInt() and 0xFF) == SeeQProtocol.MAGIC }
            if (marker < 0) {
                discarded += pending.size
                resetAssembly()
                break
            }
            if (marker > 0) {
                discarded += marker
                pending = pending.copyOfRange(marker, pending.size)
            }
            if (pending.size < SeeQProtocol.HEADER_SIZE) break

            val length = (pending[2].toInt() and 0xFF) or ((pending[3].toInt() and 0xFF) shl 8)
            if (length > maxPayloadBytes) {
                pending = pending.copyOfRange(1, pending.size)
                discarded++
                continue
            }
            val total = SeeQProtocol.HEADER_SIZE + length
            if (pending.size < total) break

            val candidate = pending.copyOfRange(0, total)
            val decoded = SeeQProtocol.decode(candidate)
            if (decoded != null) {
                frames += decoded
                pending = pending.copyOfRange(total, pending.size)
                if (pending.isEmpty()) resetAssembly()
            } else {
                pending = pending.copyOfRange(1, pending.size)
                discarded++
            }
        }
        return Result(frames, discarded)
    }

    @Synchronized
    fun reset() = resetAssembly()

    private fun resetAssembly() {
        pending = ByteArray(0)
        assemblyStartedAtMs = 0L
        fragmentCount = 0
    }
}
