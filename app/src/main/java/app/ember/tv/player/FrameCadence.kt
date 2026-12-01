package app.ember.tv.player

import app.ember.tv.player.nuvio.FrameRateUtils
import kotlin.math.abs

/** Runs on the video renderer thread. Use presentation timestamps when the container has no rate. */
internal class FrameCadence {
    private var previousUs = Long.MIN_VALUE
    private var intervals = 0
    private var totalUs = 0L
    private var delivered = false

    fun sample(presentationUs: Long): Float? {
        if (delivered) return null
        val previous = previousUs
        previousUs = presentationUs
        if (previous == Long.MIN_VALUE) return null
        val elapsed = presentationUs - previous
        if (elapsed == 0L) return null
        if (elapsed !in 8_000L..50_000L || intervals > 0 && abs(elapsed - totalUs / intervals) > 1_500L) {
            intervals = 0
            totalUs = 0L
            return null
        }
        intervals++
        totalUs += elapsed
        if (intervals < 24) return null
        val durationUs = totalUs.toFloat() / intervals
        val fps = FrameRateUtils.snapProbeRateByFrameDuration(1_000_000f / durationUs, durationUs)
        if (!FrameRateUtils.isNearStandardRate(fps)) {
            intervals = 0
            totalUs = 0L
            return null
        }
        delivered = true
        return fps
    }
}
