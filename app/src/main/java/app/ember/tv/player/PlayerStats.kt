package app.ember.tv.player

import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import androidx.annotation.StringRes
import app.ember.tv.R
import app.ember.tv.player.nuvio.DolbyVisionConversionStats
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import java.util.Locale

// PlayerActivity's playback statistics (Settings > Player > Stats).
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.rate(bits: Long): String = when {
    bits <= 0 -> "—"
    bits >= 1_000_000_000 -> String.format(Locale.US, resources.getString(R.string.ui_2f_gbps), bits / 1e9)
    bits >= 1_000_000 -> String.format(Locale.US, resources.getString(R.string.ui_1f_mbps), bits / 1e6)
    else -> String.format(Locale.US, resources.getString(R.string.ui_d_kbps), bits / 1000)
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.containerName(p: ExoPlayer): String {
    val mime = p.currentMediaItem?.localConfiguration?.mimeType ?: p.videoFormat?.containerMimeType ?: p.audioFormat?.containerMimeType
    val path = p.currentMediaItem?.localConfiguration?.uri?.lastPathSegment.orEmpty().lowercase()
    return when {
        mime == MimeTypes.APPLICATION_M3U8 || path.endsWith(".m3u8") -> "HLS"
        mime == MimeTypes.APPLICATION_MPD || path.endsWith(".mpd") -> "DASH"
        mime == MimeTypes.VIDEO_MATROSKA || path.endsWith(".mkv") -> resources.getString(R.string.ui_matroska_mkv)
        mime == MimeTypes.VIDEO_WEBM || path.endsWith(".webm") -> "WebM"
        mime == MimeTypes.VIDEO_MP2T || path.endsWith(".ts") -> "MPEG-TS"
        path.endsWith(".mov") -> getString(R.string.pl_quicktime_mov)
        mime == MimeTypes.VIDEO_MP4 || path.endsWith(".mp4") || path.endsWith(".m4v") -> "MP4"
        mime != null -> mime.substringAfter('/')
        else -> "—"
    }
}

internal enum class StatsGroup(@StringRes val title: Int) {
    SOURCE(R.string.stats_source),
    VIDEO(R.string.pl_video),
    AUDIO(R.string.pl_audio),
    NETWORK(R.string.ui_network),
    SYSTEM(R.string.stats_system),
}

internal enum class StatsDot { GOOD, WARN, BAD, NONE }

internal data class StatsRow(
    val group: StatsGroup,
    @StringRes val label: Int,
    val value: String,
    val dot: StatsDot,
)

internal class PlaybackCpuSample {
    private var elapsedMs = 0L
    private var cpuMs = 0L

    fun reset() {
        elapsedMs = 0L
    }

    fun percent(): Int? {
        val now = SystemClock.elapsedRealtime()
        val cpu = Process.getElapsedCpuTime()
        val result = if (elapsedMs > 0 && now > elapsedMs) ((cpu - cpuMs) * 100 / (now - elapsedMs)).toInt() else null
        elapsedMs = now
        cpuMs = cpu
        return result
    }
}

/** The display mode describes presentation cadence independently of decoder frame drops. */
internal fun displayCadence(fps: Float, refreshHz: Float): Int? {
    if (!fps.isFinite() || !refreshHz.isFinite() || fps <= 0f || refreshHz <= 0f) return null
    val ratio = refreshHz / fps
    return when {
        kotlin.math.abs(ratio - 2.5f) < .015f -> R.string.stats_cadence_pulldown
        ratio >= .99f && kotlin.math.abs(ratio - kotlin.math.round(ratio)) < .015f -> R.string.stats_cadence_even
        else -> R.string.stats_cadence_mismatch
    }
}

private fun number(value: Float) = String.format(Locale.US, "%.3f", value).trimEnd('0').trimEnd('.')

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.updateStats() {
    val p = player
    if (!advanced || p == null || config.hud == "off") {
        controls.stats = emptyList()
        statsCpu.reset()
        return
    }
    val rows = mutableListOf<StatsRow>()
    fun row(group: StatsGroup, @StringRes label: Int, value: String?, dot: StatsDot = StatsDot.NONE) {
        if (!value.isNullOrBlank()) rows += StatsRow(group, label, value, dot)
    }
    val full = config.hud == "full"
    val compat = playbackEngine?.compatibility
    val live = compat?.liveStats()
    val video = p.videoFormat
    val audio = p.audioFormat
    val mode = window.decorView.display?.mode
    val fps = video?.frameRate?.takeIf { it.isFinite() && it > 0f } ?: measuredFrameRate
    val uri = p.currentMediaItem?.localConfiguration?.uri
    val isNetwork = uri?.scheme in setOf("http", "https", "smb")
    val isStandard = compat == null

    if (full) {
        row(StatsGroup.SOURCE, R.string.stats_server, uri?.host?.takeIf { isNetwork && !privatePlayback })
        row(StatsGroup.SOURCE, R.string.pl_container, containerName(p).takeUnless { it == "—" })
    }
    row(StatsGroup.VIDEO, R.string.ui_engine, getString(if (isStandard) R.string.stats_standard else R.string.ui_compatibility_libmpv))
    video?.let { format ->
        val codec = PlaybackFormats.video(format.sampleMimeType, format.codecs)
        val size = format.width.takeIf { it > 0 && format.height > 0 }?.let { "${format.width}×${format.height}" }
        val rate = fps?.let { number(it) + getString(R.string.ui_fps) }
        row(StatsGroup.VIDEO, R.string.pl_video, listOfNotNull(size, codec).joinToString(" · "))
        row(StatsGroup.VIDEO, R.string.stats_frame_rate, rate)
        val hdr = PlaybackFormats.hdr(format.sampleMimeType, format.codecs, format.colorInfo?.colorTransfer,
            hdr10PlusMetadata && isStandard, !isStandard)
        val dv = DolbyVisionConversionStats.getLastSourceProfile().takeIf { isStandard }
        val hdrLabel = if (dv != null && hdr == R.string.ui_hdr10_pq) {
            getString(R.string.stats_hdr10_base_layer)
        } else getString(hdr)
        row(StatsGroup.VIDEO, R.string.stats_hdr, hdrLabel)
        if (dv != null) row(StatsGroup.VIDEO, R.string.stats_dv_source, getString(R.string.stats_dv_profile, dv))
        if (full) row(StatsGroup.VIDEO, R.string.stats_codec, format.codecs)
    }
    if (full) {
        row(StatsGroup.VIDEO, R.string.stats_decoder, if (isStandard) videoDecoder else live?.hwdec)
        row(StatsGroup.VIDEO, R.string.ui_renderer, live?.renderer)
        row(StatsGroup.VIDEO, R.string.stats_tv_supports, HdrDisplayInfo.read(this).summary)
    }
    if ((isStandard && videoDecoder != null) || (!isStandard && live?.activeRenderer != null)) {
        val decoderCounters = playbackEngine?.standard?.videoDecoderCounters.takeIf { isStandard }
        decoderCounters?.ensureUpdated()
        val drops = live?.dropped ?: maxOf(dropped, decoderCounters?.droppedBufferCount ?: 0)
        row(StatsGroup.VIDEO, R.string.stats_dropped, drops.toString(), if (drops == 0) StatsDot.GOOD else StatsDot.WARN)
    }
    mode?.let {
        row(StatsGroup.VIDEO, R.string.pl_display, "${it.physicalWidth}×${it.physicalHeight} · ${number(it.refreshRate)}${getString(R.string.ui_hz_717dec)}")
        val cadence = fps?.let { rate -> displayCadence(rate * p.playbackParameters.speed, it.refreshRate) }
        if (cadence != null) row(StatsGroup.VIDEO, R.string.stats_cadence, getString(cadence),
            if (cadence == R.string.stats_cadence_even) StatsDot.GOOD else StatsDot.WARN)
    }

    audio?.let {
        val channels = when (it.channelCount) {
            1 -> "1.0"
            2 -> "2.0"
            6 -> "5.1"
            8 -> "7.1"
            else -> it.channelCount.takeIf { count -> count > 0 }?.let { count -> getString(R.string.ui_ch, count.toString()) }
        }
        val hz = it.sampleRate.takeIf { rate -> rate > 0 }?.let { rate -> getString(R.string.ui_hz_648ee5, rate.toString()) }
        row(StatsGroup.AUDIO, R.string.pl_audio, listOfNotNull(Playback.audioName(it), channels, hz).joinToString(" · "))
    }
    if (isStandard && standardAudioTrack != null) {
        val underruns = maxOf(audioUnderruns, statsAudioSink?.nativeAudioTrackUnderrunCount() ?: 0)
        row(StatsGroup.AUDIO, R.string.stats_underruns, underruns.toString(), if (underruns == 0) StatsDot.GOOD else StatsDot.WARN)
        if (full) {
            row(StatsGroup.AUDIO, R.string.stats_route, statsAudioSink?.sampleAudioRoute()?.deviceLabel?.takeUnless { it == "none" })
            row(StatsGroup.AUDIO, R.string.ui_audio_output, getString(if (passthrough()) R.string.pl_passthrough else R.string.pl_decoded))
        }
    } else if (full) row(StatsGroup.AUDIO, R.string.ui_audio_output, live?.audioOut)

    if (isNetwork) {
        val ahead = if (isStandard) p.totalBufferedDuration.coerceAtLeast(0) / 1000.0 else live?.aheadSeconds
        ahead?.let {
            val buffering = p.playbackState == Player.STATE_BUFFERING
            val health = when {
                buffering -> StatsDot.BAD
                it >= 15 -> StatsDot.GOOD
                it < 5 -> StatsDot.WARN
                else -> StatsDot.NONE
            }
            val value = if (buffering) getString(R.string.pl_buffering) else getString(R.string.stats_ahead, it)
            row(StatsGroup.NETWORK, R.string.ui_buffer, value, health)
        }
        val speed = if (isStandard) loadSpeed else live?.speedBps
        speed?.takeIf { it > 0 }?.let { row(StatsGroup.NETWORK, R.string.stats_speed, rate(it)) }
        if (full && isStandard) {
            row(StatsGroup.NETWORK, R.string.stats_load_errors, streamLoadErrors.toString(),
                if (streamLoadErrors == 0) StatsDot.GOOD else StatsDot.WARN)
            if (bandwidth > 0) row(StatsGroup.NETWORK, R.string.stats_estimate, rate(bandwidth))
        }
    }

    if (full) {
        statsCpu.percent()?.let { row(StatsGroup.SYSTEM, R.string.stats_cpu, getString(R.string.stats_percent, it)) }
        val runtime = Runtime.getRuntime()
        val mib = 1024 * 1024L
        row(StatsGroup.SYSTEM, R.string.stats_memory, getString(R.string.stats_heap,
            (runtime.totalMemory() - runtime.freeMemory()) / mib, runtime.maxMemory() / mib))
        val heat = getSystemService(PowerManager::class.java)?.currentThermalStatus
        if (heat != null) {
            val label = when (heat) {
                PowerManager.THERMAL_STATUS_NONE -> R.string.stats_heat_normal
                PowerManager.THERMAL_STATUS_LIGHT, PowerManager.THERMAL_STATUS_MODERATE -> R.string.stats_heat_elevated
                else -> R.string.stats_heat_high
            }
            val dot = when (label) {
                R.string.stats_heat_normal -> StatsDot.GOOD
                R.string.stats_heat_elevated -> StatsDot.WARN
                else -> StatsDot.BAD
            }
            row(StatsGroup.SYSTEM, R.string.stats_heat, getString(label), dot)
        }
        row(StatsGroup.SYSTEM, R.string.stats_device, "${Build.MANUFACTURER} ${Build.MODEL}")
    } else statsCpu.reset()
    controls.stats = rows
}
