package app.ember.tv.player.nuvio

/**
 * Keeps the buffer topped up. media3 fills to the maximum and then waits until the buffer has fallen to the minimum;
 * with this the player loads again as soon as the buffer is [MARGIN_MS] below the maximum and one download piece
 * below the byte target. Memory limits are checked before this, so it never loads past them.
 */
class BufferTopUp(val maxBufferMs: Int, minBufferMs: Int, pieceBytes: Long = DEFAULT_PIECE_BYTES) {
    val pieceBytes: Long = pieceBytes.coerceAtLeast(MIN_PIECE_BYTES)
    val resumeBelowMs: Int = maxOf(minBufferMs, maxBufferMs - MARGIN_MS)
    private val resumeBelowUs: Long = resumeBelowMs * 1000L

    fun wantsLoading(bufferedDurationUs: Long, allocatedBytes: Long, targetBytes: Long): Boolean {
        if (bufferedDurationUs >= resumeBelowUs || targetBytes <= 0L) return false
        val piece = pieceBytes.coerceAtMost(targetBytes / 4)
        return allocatedBytes + piece <= targetBytes
    }

    fun describe(): String = "aheadMs=$maxBufferMs resumeBelowMs=$resumeBelowMs pieceKb=${pieceBytes / 1024}"

    companion object {
        const val MARGIN_MS = 3_000
        /** Two of the extractor's 1 MB loading steps, when no parallel piece size applies. */
        const val DEFAULT_PIECE_BYTES = 2L * 1024L * 1024L
        private const val MIN_PIECE_BYTES = 64L * 1024L
    }
}
