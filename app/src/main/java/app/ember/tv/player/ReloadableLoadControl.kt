package app.ember.tv.player

import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource.MediaPeriodId
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.DefaultAllocator
import app.ember.tv.player.nuvio.BitrateAwareLoadControl

/** Uses Launcher's load policy with one allocator and fresh per-source stream settings. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class ReloadableLoadControl(
    initial: PlaybackConfig,
    private val read: () -> PlaybackConfig,
    private val presetBudget: ((String) -> Long)? = null,
    private val plan: (PlaybackConfig) -> StreamPlan,
) : LoadControl {
    private val allocator = DefaultAllocator(false, C.DEFAULT_BUFFER_SEGMENT_SIZE, 0)
    private var delegate = create(initial)
    private var lastWindow: Any? = null

    private fun create(config: PlaybackConfig): BitrateAwareLoadControl {
        val stream = plan(config)
        val custom = config.stream.custom
        val minMs = if (custom) stream.readAheadSeconds.coerceIn(1, stream.aheadSeconds) * 1_000 else when (config.buffer) {
            "normal" -> 30_000
            "huge" -> 60_000
            else -> 50_000
        }
        val refillMs = if (!custom) 5_000 else if (stream.pauseForBuffer) stream.refillSeconds * 1_000 else 500
        val forwardBytes = stream.forwardMiB * 1024L * 1024
        val budget = if (custom) forwardBytes else presetBudget?.invoke(config.buffer) ?: forwardBytes
        return BitrateAwareLoadControl(
            minBufferMs = minMs,
            maxBufferMs = stream.aheadSeconds * 1_000,
            bufferForPlaybackMs = minOf(2_500, minMs),
            bufferForPlaybackAfterRebufferMs = minOf(refillMs, minMs),
            prioritizeTimeOverSizeThresholds = true,
            backBufferDurationMs = BACK_BUFFER_MS,
            retainBackBufferFromKeyframe = true,
            budgetBytes = budget,
            allocator = allocator,
        )
    }

    override fun onPrepared(playerId: PlayerId) {
        delegate = create(read())
        lastWindow = null
        delegate.onPrepared(playerId)
    }

    override fun onTracksSelected(
        parameters: LoadControl.Parameters,
        trackGroups: TrackGroupArray,
        trackSelections: Array<out ExoTrackSelection?>,
    ) {
        delegate.onTracksSelected(parameters, trackGroups, trackSelections)
        val timeline = parameters.timeline
        val index = timeline.getIndexOfPeriod(parameters.mediaPeriodId.periodUid)
        if (index == C.INDEX_UNSET) return
        val window = timeline.getWindow(timeline.getPeriod(index, Timeline.Period()).windowIndex, Timeline.Window())
        if (window.uid == lastWindow) return
        lastWindow = window.uid
        val item = window.mediaItem
        val path = item.localConfiguration?.uri?.path.orEmpty()
        val title = item.mediaMetadata.title?.toString().orEmpty()
        val heavyName = listOf("remux", "2160p", "uhd").any { path.contains(it, true) || title.contains(it, true) }
        val uhdVideo = trackSelections.any {
            val format = it?.selectedFormat
            format != null && (format.width >= 3840 || format.height >= 2160)
        }
        delegate.startCushion.arm(!window.isLive && (heavyName || uhdVideo))
    }

    override fun onStopped(playerId: PlayerId) = delegate.onStopped(playerId)
    override fun onReleased(playerId: PlayerId) = delegate.onReleased(playerId)
    override fun getAllocator() = allocator
    override fun getBackBufferDurationUs(playerId: PlayerId) = BACK_BUFFER_MS * 1_000L
    override fun retainBackBufferFromKeyframe(playerId: PlayerId) = true
    override fun shouldContinueLoading(parameters: LoadControl.Parameters) = delegate.shouldContinueLoading(parameters)
    override fun shouldStartPlayback(parameters: LoadControl.Parameters) = delegate.shouldStartPlayback(parameters)
    override fun shouldContinuePreloading(timeline: Timeline, mediaPeriodId: MediaPeriodId, bufferedDurationUs: Long) =
        delegate.shouldContinuePreloading(timeline, mediaPeriodId, bufferedDurationUs)

    private companion object {
        const val BACK_BUFFER_MS = 5_000
    }
}
