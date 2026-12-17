package tech.printbuddy.mobile.wear.data

/**
 * Source of live MJPEG frames and single JPEG snapshots for a printer camera.
 */
interface WearCameraSource {
    suspend fun streamCamera(printerId: Int, onFrame: suspend (ByteArray) -> Unit)
    suspend fun fetchCameraSnapshot(printerId: Int): ByteArray
    suspend fun getCameraHaSelects(printerId: Int): List<HaSelectState> = emptyList()
    suspend fun chooseHaSelectOption(selectId: Int, option: String): HaSelectState =
        throw UnsupportedOperationException("HA selects not supported")
}

/**
 * Linear single-pass MJPEG frame splitter matching `lib/features/camera/mjpeg_frames.dart`.
 *
 * Cuts everything between JPEG SOI (`FF D8`) and EOI (`FF D9`) without relying on
 * multipart headers, handles markers split across chunk boundaries, and drops any
 * runaway frame exceeding [maxFrameBytes] before resynchronising on the next SOI.
 */
class MjpegFrameSplitter(
    private val maxFrameBytes: Int = DEFAULT_MAX_FRAME_BYTES,
) {
    private var buffer = ByteArray(INITIAL_CAPACITY)
    private var length = 0
    private var inFrame = false
    private var previous = -1

    suspend fun feed(
        chunk: ByteArray,
        count: Int = chunk.size,
        onFrame: suspend (ByteArray) -> Unit,
    ) {
        if (count <= 0) return
        var from = 0
        for (i in 0 until count) {
            val before = if (i == 0) previous else (chunk[i - 1].toInt() and 0xFF)
            val current = chunk[i].toInt() and 0xFF
            if (before != MARKER) continue
            if (!inFrame && current == SOI) {
                inFrame = true
                length = 0
                if (i == 0) {
                    appendByte(MARKER.toByte())
                    from = 0
                } else {
                    from = i - 1
                }
            } else if (inFrame && current == EOI) {
                val sliceLen = (i + 1) - from
                if (length + sliceLen <= maxFrameBytes) {
                    appendSlice(chunk, from, sliceLen)
                    val frame = buffer.copyOf(length)
                    length = 0
                    inFrame = false
                    onFrame(frame)
                } else {
                    length = 0
                    inFrame = false
                }
            }
        }
        if (inFrame) {
            val remaining = count - from
            if (remaining > 0) {
                if (length + remaining > maxFrameBytes) {
                    length = 0
                    inFrame = false
                } else {
                    appendSlice(chunk, from, remaining)
                }
            }
        }
        previous = chunk[count - 1].toInt() and 0xFF
    }

    fun reset() {
        length = 0
        inFrame = false
        previous = -1
    }

    private fun appendByte(b: Byte) {
        ensureCapacity(length + 1)
        buffer[length++] = b
    }

    private fun appendSlice(src: ByteArray, offset: Int, count: Int) {
        ensureCapacity(length + count)
        System.arraycopy(src, offset, buffer, length, count)
        length += count
    }

    private fun ensureCapacity(needed: Int) {
        if (needed <= buffer.size) return
        var next = buffer.size * 2
        while (next < needed) {
            next = (next * 2).coerceAtMost(maxFrameBytes)
            if (next == maxFrameBytes) break
        }
        buffer = buffer.copyOf(next)
    }

    companion object {
        const val DEFAULT_MAX_FRAME_BYTES = 8 * 1024 * 1024
        private const val INITIAL_CAPACITY = 16 * 1024
        private const val MARKER = 0xFF
        private const val SOI = 0xD8
        private const val EOI = 0xD9
    }
}
