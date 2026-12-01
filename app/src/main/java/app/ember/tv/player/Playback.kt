package app.ember.tv.player

import app.ember.tv.R

import android.app.Activity
import android.content.Context
import android.media.AudioFormat
import android.os.Build
import android.view.Display
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import android.os.Handler
import android.os.Looper
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.text.TextRenderer
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioOffloadSupport
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import kotlinx.serialization.Serializable
import java.util.Locale

/** Settings > Player: how the built-in player decodes, outputs and shows video and audio. */
@Serializable
data class PlaybackConfig(
    /** Send Dolby and DTS audio untouched to the receiver or soundbar (bitstream). */
    val passthrough: Boolean = true,
    /** "auto": trust what the HDMI link reports. "manual": use [formats], for receivers behind ARC/eARC that under-report. */
    val passthroughMode: String = "auto",
    /** Manual passthrough formats: ac3, eac3, eac3joc (DD+ Atmos), dts, dtshd, truehd. */
    val formats: Set<String> = setOf("ac3", "eac3", "eac3joc", "dts", "dtshd", "truehd"),
    /** Software audio (FFmpeg/MPEG-H): "on" (when needed), "prefer" (first), "off" (device only). */
    val ffmpeg: String = "on",
    /**
     * Software video decoding: "fallback" when the device's
     * decoder fails (default), "always" (e.g. emulators and virtual machines), "off".
     */
    val ffmpegVideo: String = "fallback",
    /** Legacy layout preference, retained for old backups. New choices use [playerInterface]. */
    val playerLook: String = "advanced",
    /** Explicit Basic, Ember Modern or Ember X controls, independent of the launcher interface. */
    val playerInterface: String? = null,
    /** Tunneled playback: video and audio synced by the hardware. Better A/V sync on some TVs; breaks on others. */
    val tunneling: Boolean = false,
    /** Display refresh rate: "off", "seamless" (only if the switch has no blackout), "always" (match the video). */
    val frameRate: String = "always",
    /** Also switch the display resolution to the video's (otherwise the TV or projector keeps its own and scales). */
    val matchResolution: Boolean = false,
    /** Buffer: "normal", "large" (4K remuxes), "huge" (very high bitrates; needs plenty of memory). */
    val buffer: String = "large",
    /** Audio track at start: "quality" (Atmos/lossless first), "language" (TV language, then quality), "default" (the file's default). */
    val audioPick: String = "quality",
    /** Show the info panel (codec, HDR, audio output) for a few seconds when playback starts. */
    val infoOnStart: Boolean = false,
    /**
     * Dolby Vision: "auto" uses it only when the screen reports Dolby Vision (otherwise the HDR10
     * picture inside the file is played), "always" lets the TV or box handle it, "hdr10" never uses it.
     */
    val dolbyVision: String = "auto",
    /** Sound timing (lip sync) in ms: positive plays the sound later than the picture, negative earlier. */
    val audioDelayMs: Int = 0,
    /** Chapter-derived intro and recap markers: "button" (show Skip), "auto" (skip by itself) or "off". */
    val skipIntro: String = "button",
    /** Retained only to read existing backup/configuration records; no network lookup is performed. */
    val introDb: Boolean = false,
    /** With a resume point: "ask" (Resume or Start over), "resume" or "start" (always from the beginning). */
    val resume: String = "ask",
    /** Shows start the next episode with the audio language and subtitles chosen last time. */
    val rememberTracks: Boolean = true,
    /** Keep playing in a small window when you press Home (where the TV supports picture-in-picture). */
    val pip: Boolean = false,
    /** Back during a video asks "Stop watching?" first; Back again (or Stop) leaves. */
    val confirmExit: Boolean = false,
    /** After leaving a video, Ember Home offers "Back to …" (Play key or Quick settings) for a few hours. */
    val quickReturn: Boolean = true,
    /** The key for "Back to …" on Home: "play" (Play or Play/Pause) or "back" (Back twice quickly). */
    val returnKey: String = "play",
    /** Picture on screen (player Options > Video > Zoom): "fit", "crop", "stretch". */
    val zoom: String = "fit",
    /** Playback stats over the video: "off", "simple", "full". */
    val hud: String = "off",
    /** Both engines keep Ember controls; Automatic uses compatibility only where needed. */
    val engine: String = "auto",
    val deband: Boolean = false,
    val interpolation: Boolean = false,
    /** Compatibility engine: off (default), auto for interlaced frames, or always. */
    val deinterlacing: String = "off",
    val scaler: String = "bilinear",
    val decoderRules: DecoderRules = DecoderRules(),
    val rememberDecoderChoices: Boolean = true,
    val bluetoothDelayMs: Int? = null,
    val seekMode: String = "precise",
    val audioEffects: AudioEffects = AudioEffects(),
    val quickShortcuts: List<String> = PlayerShortcuts.defaults,
    val touch: TouchControlsConfig = TouchControlsConfig(),
    val backgroundAudio:Boolean=false,
    val picture:PictureEnhancement=PictureEnhancement(),
    val hdrOutput:HdrOutput=HdrOutput(),
    val compatibilityDecoder:String="auto",
    val hi10pFallback:Boolean=true,
    val pictureProfiles:List<PictureProfile> = emptyList(),
    val mediaPictureProfiles:Map<String,String> = emptyMap(),
    val stream:StreamConfig=StreamConfig(),
    val renderer:String="auto",
    val mediaGeometry:Map<String,VideoGeometry> = emptyMap(),
    val keepSurround: Boolean = true,
    val surroundEngine: Boolean = false,
    val seekThumbnails: Boolean = true,
    val seekThumbnailsUhdHdr: Boolean = false,
    val compatibilityRenderer: String = renderer,
)

@OptIn(UnstableApi::class)
object Playback {
    val FORMAT_LABELS = listOf(
        "ac3" to "Dolby Digital",
        "eac3" to "Dolby Digital Plus",
        "eac3joc" to "DD+ Atmos",
        "dts" to "DTS",
        "dtshd" to "DTS-HD / DTS:X",
        "truehd" to "Dolby TrueHD / Atmos",
    )

    private fun encoding(id: String): Int? = when (id) {
        "ac3" -> AudioFormat.ENCODING_AC3
        "eac3" -> AudioFormat.ENCODING_E_AC3
        "eac3joc" -> AudioFormat.ENCODING_E_AC3_JOC
        "dts" -> AudioFormat.ENCODING_DTS
        "dtshd" -> AudioFormat.ENCODING_DTS_HD
        "truehd" -> AudioFormat.ENCODING_DOLBY_TRUEHD
        else -> null
    }

    /** Which decoders to use; changed while playing when a decoder fails, then the player retries. */
    class CodecChoice {
        @Volatile var sourceUrl: String = ""
        @Volatile var sourceFilename: String? = null
        @Volatile var manualVideo = false
        @Volatile internal var decoderHealth: DecoderHealth? = null
        /** Decode Dolby Vision as its HDR10 (HEVC) base layer. */
        @Volatile var dvAsHevc: Boolean = false
        /** Try software video decoders first (only sensible up to 1080p). */
        @Volatile var preferSoftware: Boolean = false
        @Volatile var pcm: Boolean = false
        /** #422: formats whose passthrough keeps failing on this TV ([PassthroughHealth]). */
        @Volatile var blockedPassthrough: Set<String> = emptySet()
        /** Let FFmpeg decode the video: after the TV's decoder failed, or always when set so. */
        @Volatile var ffmpegVideo: Boolean = false
    }

    /** True when the screen (or the receiver in between) reports Dolby Vision. */
    @Suppress("DEPRECATION")
    fun screenHasDolbyVision(activity: Activity): Boolean = runCatching {
        activity.windowManager.defaultDisplay.hdrCapabilities?.supportedHdrTypes
            ?.contains(Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION) == true
    }.getOrDefault(false)

    /** Sound timing shared with the audio output, changeable while playing. */
    class AudioDelay {
        @Volatile var us: Long = 0
    }

    /** User settings restrict encoded output. Media3 still decides what the current device supports. */
    internal class AudioOutputPolicy(config: PlaybackConfig, private val choice: CodecChoice) {
        private val passthrough = config.passthrough
        private val soundbar = config.passthroughMode == "soundbar"
        private val manualEncodings = when (config.passthroughMode) {
            "manual" -> config.formats.mapNotNull(::encoding).toSet()
            // #423: what ARC carries; DTS-HD and DTS:X go as their DTS core (see [adjust]).
            "soundbar" -> SOUNDBAR_ENCODINGS
            else -> null
        }

        /**
         * #423: with a soundbar, DTS-HD and DTS:X are checked as their DTS core, which the sink
         * sends when the TV doesn't report DTS-HD. (#422: DTS-HD that keeps failing is decoded.)
         */
        fun adjust(format: Format): Format {
            val mime = format.sampleMimeType ?: return format
            if (mime != MimeTypes.AUDIO_DTS_HD && mime != MimeTypes.AUDIO_DTS_X) return format
            if (!soundbar || "dts" in choice.blockedPassthrough) return format
            return format.buildUpon().setSampleMimeType(MimeTypes.AUDIO_DTS).setCodecs(null).build()
        }

        fun permits(format: Format): Boolean {
            if (format.sampleMimeType == MimeTypes.AUDIO_RAW) return true
            if (!passthrough || choice.pcm) return false
            val own = format.sampleMimeType?.let { MimeTypes.getEncoding(it, format.codecs) }
            if (own != null && PassthroughHealth.id(own) in choice.blockedPassthrough) return false
            val sent = adjust(format)
            val mime = sent.sampleMimeType ?: return false
            val encoding = MimeTypes.getEncoding(mime, sent.codecs)
            if (PassthroughHealth.id(encoding) in choice.blockedPassthrough) return false
            val encodings = manualEncodings ?: return true
            return encoding in encodings || soundbar && encoding == AudioFormat.ENCODING_DTS_HD
        }
    }

    /** #423: Dolby Digital, DD+ (with Atmos) and DTS, the formats ARC carries. */
    private val SOUNDBAR_ENCODINGS = setOf(AudioFormat.ENCODING_AC3, AudioFormat.ENCODING_E_AC3, AudioFormat.ENCODING_E_AC3_JOC, AudioFormat.ENCODING_DTS)

    /** #421: formats FFmpeg decodes when they aren't passed through; some TVs' own DTS decoders give only stereo. */
    internal val SURROUND_BY_FFMPEG = setOf(MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD, MimeTypes.AUDIO_DTS_EXPRESS, MimeTypes.AUDIO_DTS_X, MimeTypes.AUDIO_TRUEHD)

    /**
     * Shifts the audio clock that the picture follows: reporting the position [AudioDelay.us] ahead
     * shows each frame earlier, so the sound lands later relative to the picture (and the reverse).
     * Works for decoded and passthrough audio alike.
     */
    private class DelayedSink(sink: AudioSink, private val delay: AudioDelay, private val output: AudioOutputPolicy) : androidx.media3.exoplayer.audio.ForwardingAudioSink(sink) {
        override fun supportsFormat(format: Format): Boolean =
            output.permits(format) && super.supportsFormat(output.adjust(format))

        override fun getFormatSupport(format: Format): Int =
            if (output.permits(format)) super.getFormatSupport(output.adjust(format)) else AudioSink.SINK_FORMAT_UNSUPPORTED

        override fun getFormatOffloadSupport(format: Format): AudioOffloadSupport =
            if (output.permits(format)) super.getFormatOffloadSupport(output.adjust(format)) else AudioOffloadSupport.DEFAULT_UNSUPPORTED

        override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
            val p = super.getCurrentPositionUs(sourceEnded)
            return if (p == AudioSink.CURRENT_POSITION_NOT_SET) p else maxOf(0L, p + delay.us)
        }
    }

    /**
     * Renderers of Nuvio's engine: its FFmpeg audio decoders (TrueHD, DTS, AC3, E-AC3, FLAC, ALAC,
     * MP3, AAC, Opus, Vorbis), libgav1 for AV1, and passthrough control.
     */
    class Renderers(
        context: Context,
        private val c: PlaybackConfig,
        private val delay: AudioDelay = AudioDelay(),
        private val codecs: CodecChoice = CodecChoice(),
        private val manager: DecoderManager = DecoderManager(),
        private val effects: AudioEffectState = AudioEffectState(),
        private val nativeSubtitles: Boolean = false,
    ) : DefaultRenderersFactory(context) {
        internal var playbackAudioSink: app.ember.tv.player.nuvio.PlaybackSpeedAwareAudioSink? = null
            private set

        init {
            setExtensionRendererMode(
                when (c.ffmpeg) {
                    "prefer" -> EXTENSION_RENDERER_MODE_PREFER
                    else -> EXTENSION_RENDERER_MODE_ON
                },
            )
            // Lets Dolby Vision fall back to the HEVC (HDR10) layer, and any codec to a second decoder.
            setEnableDecoderFallback(true)
        }

        override fun createRenderers(
            eventHandler: Handler,
            videoRendererEventListener: VideoRendererEventListener,
            audioRendererEventListener: androidx.media3.exoplayer.audio.AudioRendererEventListener,
            textRendererOutput: TextOutput,
            metadataRendererOutput: androidx.media3.exoplayer.metadata.MetadataOutput,
        ): Array<Renderer> = super.createRenderers(
            eventHandler, videoRendererEventListener, audioRendererEventListener, textRendererOutput, metadataRendererOutput,
        ).map { renderer ->
            val enabled = when (renderer.trackType) {
                C.TRACK_TYPE_AUDIO -> c.ffmpeg != "off" || renderer is androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
                C.TRACK_TYPE_VIDEO -> c.ffmpegVideo != "off" || renderer is androidx.media3.exoplayer.video.MediaCodecVideoRenderer
                else -> true
            }
            // Engine switching retains renderer indexes even when software decoding is disabled.
            if (enabled) renderer else object : androidx.media3.exoplayer.ForwardingRenderer(renderer), androidx.media3.exoplayer.RendererCapabilities {
                override fun getCapabilities(): androidx.media3.exoplayer.RendererCapabilities = this
                override fun supportsFormat(format: Format) = androidx.media3.exoplayer.RendererCapabilities.create(C.FORMAT_UNSUPPORTED_TYPE)
                override fun supportsMixedMimeTypeAdaptation() = androidx.media3.exoplayer.RendererCapabilities.ADAPTIVE_NOT_SUPPORTED
            }
        }.toTypedArray()

        /**
         * #421: with Keep surround, DTS and TrueHD that must be decoded skip the TV's own decoders
         * (some fold 5.1 to stereo) and go to FFmpeg. Passthrough doesn't ask the selector, so it is
         * unchanged; an explicit decoder choice in the player wins.
         */
        override fun buildAudioRenderers(
            context: Context,
            extensionRendererMode: Int,
            mediaCodecSelector: MediaCodecSelector,
            enableDecoderFallback: Boolean,
            audioSink: AudioSink,
            eventHandler: Handler,
            eventListener: androidx.media3.exoplayer.audio.AudioRendererEventListener,
            out: ArrayList<Renderer>,
        ) {
            val selector = MediaCodecSelector { mime, secure, tunneling ->
                val list = mediaCodecSelector.getDecoderInfos(mime, secure, tunneling)
                when (manager.audioMode) {
                    DecoderMode.FFMPEG -> emptyList()
                    DecoderMode.HARDWARE -> list.filter { it.hardwareAccelerated }
                    DecoderMode.SOFTWARE -> list.filter { it.softwareOnly }
                    else -> if (c.keepSurround && c.ffmpeg != "off" && mime in SURROUND_BY_FFMPEG) emptyList() else list
                }
            }
            val start = out.size
            super.buildAudioRenderers(context, extensionRendererMode, selector, enableDecoderFallback, audioSink, eventHandler, eventListener, out)
            val iamf = androidx.media3.decoder.iamf.IamfAudioRenderer.Builder(audioSink)
                .setEventHandlerAndListener(eventHandler, eventListener)
                .build()
            out.add(if (extensionRendererMode == EXTENSION_RENDERER_MODE_PREFER) start else out.size, iamf)
            // Nuvio: the platform audio renderer decodes to PCM when the sink must (speed not 1x on a bitstream).
            val sink = audioSink as? app.ember.tv.player.nuvio.PlaybackSpeedAwareAudioSink ?: return
            val index = (start until out.size).firstOrNull { out[it] is androidx.media3.exoplayer.audio.MediaCodecAudioRenderer } ?: return
            out[index] = app.ember.tv.player.nuvio.PlaybackSpeedAwareAudioRenderer(
                rendererContext = context, codecAdapterFactory = getCodecAdapterFactory(), mediaCodecSelector = selector,
                enableDecoderFallback = enableDecoderFallback, eventHandler = eventHandler, eventListener = eventListener,
                playbackSpeedAwareAudioSink = sink,
            )
        }

        /** The extension decoders (libgav1) follow the factory's mode. The platform renderer additionally
         * validates the DV profile before offering an HDR10 base layer, and respects that mode.
         */
        override fun buildVideoRenderers(
            context: Context,
            extensionRendererMode: Int,
            mediaCodecSelector: MediaCodecSelector,
            enableDecoderFallback: Boolean,
            eventHandler: Handler,
            eventListener: VideoRendererEventListener,
            allowedVideoJoiningTimeMs: Long,
            out: ArrayList<Renderer>,
        ) {
            val start = out.size
            super.buildVideoRenderers(context,EXTENSION_RENDERER_MODE_ON,mediaCodecSelector,enableDecoderFallback,eventHandler,eventListener,allowedVideoJoiningTimeMs,out)
            for(i in start until out.size) if(out[i] is androidx.media3.exoplayer.video.MediaCodecVideoRenderer) {
                // Nuvio Arc's renderer: repairs decode-order times (AVI, XviD/DivX, VC-1) and over-declared H.264 levels.
                out[i] = object : app.ember.tv.player.nuvio.DecodeOrderPtsVideoRenderer(
                    androidx.media3.exoplayer.video.MediaCodecVideoRenderer.Builder(context).setMediaCodecSelector(mediaCodecSelector)
                        .setAllowedJoiningTimeMs(allowedVideoJoiningTimeMs).setEnableDecoderFallback(true)
                        .setEventHandler(eventHandler).setEventListener(eventListener).setMaxDroppedFramesToNotify(50)) {
                    override fun getDecoderInfos(selector: MediaCodecSelector, format: Format, secure: Boolean): List<androidx.media3.exoplayer.mediacodec.MediaCodecInfo> {
                        // A file without colour labels (common in DV MKV) leaves it to the HEVC decoder, which reads them from the stream.
                        val list = if(codecs.dvAsHevc && format.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION) {
                            if(!DolbyVisionPolicy.hdr10Base(format)) emptyList()
                            else selector.getDecoderInfos(MimeTypes.VIDEO_H265,secure,false)
                        } else super.getDecoderInfos(selector,format,secure)
                        val preference = if (codecs.manualVideo) "inherit" else c.decoderRules.preference(codecs.sourceUrl, format.sampleMimeType, codecs.sourceFilename)
                        val hint=if(c.rememberDecoderChoices && !codecs.manualVideo && manager.videoMode==DecoderMode.AUTO && preference in setOf("inherit","auto"))codecs.decoderHealth?.hint(format) else null
                        if(hint?.software==true && c.ffmpegVideo!="off" && DecoderHealth.softwareSafe(format))return list.filter { it.softwareOnly }.ifEmpty { list }
                        val preferred=hint?.takeUnless {it.software}?.name
                        val ordered = when (preference) {
                            "hardware" -> list.sortedBy { !it.hardwareAccelerated }
                            "software" -> list.sortedBy { !it.softwareOnly }
                            // NuvioTV: software decoders only when no hardware decoder takes this exact format.
                            else -> if(preferred==null)app.ember.tv.player.nuvio.hardwareFirstVideoDecoders(format,list) else list.sortedBy {it.name!=preferred}
                        }
                        return when(manager.videoMode) {
                            DecoderMode.HARDWARE -> list.filter { it.hardwareAccelerated }
                            DecoderMode.SOFTWARE -> list.filter { it.softwareOnly }
                            DecoderMode.FFMPEG -> list.filter { it.softwareOnly }
                            else -> ordered
                        }
                    }
                }
            }
        }

        /** Embedded subtitles follow the delay and speed set on the player (Nuvio's offset renderer). */
        override fun buildTextRenderers(
            context: Context,
            output: TextOutput,
            outputLooper: Looper,
            extensionRendererMode: Int,
            out: ArrayList<Renderer>,
        ) {
            val start = out.size
            super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, out)
            // Nuvio: PGS and VobSub reach the renderer undecoded and are decoded as they fall due.
            app.ember.tv.player.nuvio.RenderTimeSubtitles.enableRenderTimeDecoding(out, start)
            for (i in start until out.size) out[i] = SubtitleOffsetRenderer(out[i], manager)
        }

        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink {
            val b = DefaultAudioSink.Builder(context)
                .setAudioProcessors(arrayOf(AudioEffectProcessor(effects)))
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            // Nuvio's PlaybackSpeedAwareAudioSink outside Ember's delay and output policy.
            val platform = b.build()
            // Nuvio Arc's surround engine, only when chosen: off, the sound path is exactly as before.
            val output = if (c.surroundEngine && c.passthrough && !c.tunneling && !codecs.pcm)
                app.ember.tv.player.nuvio.iec.IecPassthroughAudioSink(platform) else platform
            return app.ember.tv.player.nuvio.PlaybackSpeedAwareAudioSink(
                DelayedSink(output, delay, AudioOutputPolicy(c, codecs)),
                initialForcePcm = codecs.pcm,
            ).also { playbackAudioSink = it }
        }
    }

    internal fun mediaSources(
        factory: androidx.media3.datasource.DataSource.Factory,
        ass: com.nuvio.tv.libass.media.AssHandler? = null,
        configure: (androidx.media3.extractor.ExtractorsFactory) -> androidx.media3.extractor.ExtractorsFactory = { it },
    ): androidx.media3.exoplayer.source.DefaultMediaSourceFactory {
        val extractors = extractors(configure)
        val hls = app.ember.tv.player.nuvio.HlsParameterSetInitDataSource.Factory(factory)
        val sources = if (ass == null) androidx.media3.exoplayer.source.DefaultMediaSourceFactory(hls, extractors)
        else {
            val parsers = assParsers(ass)
            androidx.media3.exoplayer.source.DefaultMediaSourceFactory(hls, extractors.withAssMkvSupport(parsers, ass))
                .setSubtitleParserFactory(parsers)
        }
        return sources.setLoadErrorHandlingPolicy(app.ember.tv.player.nuvio.PlayerLoadErrorHandlingPolicy())
    }

    internal fun extractors(
        configure: (androidx.media3.extractor.ExtractorsFactory) -> androidx.media3.extractor.ExtractorsFactory,
    ): androidx.media3.extractor.ExtractorsFactory {
        val defaults = androidx.media3.extractor.DefaultExtractorsFactory()
            .setTsExtractorFlags(androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory.FLAG_ENABLE_HDMV_DTS_AUDIO_STREAMS)
            .setTsExtractorTimestampSearchBytes(1500 * 188)
        return configure(app.ember.tv.player.nuvio.AviTrackFormatExtractorsFactory(defaults))
    }

    fun loadControl(c: PlaybackConfig, context: Context, read: () -> PlaybackConfig = { c }): androidx.media3.exoplayer.LoadControl =
        ReloadableLoadControl(c, read, presetBudget = { preset ->
            val manager = context.getSystemService(android.app.ActivityManager::class.java)
            val memory = android.app.ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
            PlaybackBuffer.bytes(preset, Runtime.getRuntime().maxMemory(), manager.isLowRamDevice || memory.lowMemory).toLong()
        }) { StreamConfig.plan(context, it) }

    // ---- audio track choice ----

    /** Higher is better: object audio and lossless first, then lossy surround, then stereo. */
    fun audioScore(f: Format, soundbar: Boolean = false): Int {
        val mime = f.sampleMimeType.orEmpty()
        val codecs = f.codecs.orEmpty()
        val base = when {
            // #423: a soundbar on ARC can't take TrueHD or lossless PCM surround; a DD+, DTS or DD track keeps 5.1 there.
            soundbar && (mime == MimeTypes.AUDIO_TRUEHD || mime == MimeTypes.AUDIO_FLAC || mime == MimeTypes.AUDIO_RAW || mime == MimeTypes.AUDIO_ALAC) -> 45
            mime == MimeTypes.AUDIO_TRUEHD -> 90
            mime == MimeTypes.AUDIO_E_AC3_JOC || codecs.contains("ec+3") -> 88
            mime == MimeTypes.AUDIO_DTS_X -> 86
            mime == MimeTypes.AUDIO_DTS_HD -> 84
            mime == MimeTypes.AUDIO_FLAC || mime == MimeTypes.AUDIO_RAW || mime == MimeTypes.AUDIO_ALAC -> 80
            mime == MimeTypes.AUDIO_DTS -> 60
            mime == MimeTypes.AUDIO_E_AC3 -> 55
            mime == MimeTypes.AUDIO_AC3 -> 50
            mime == MimeTypes.AUDIO_OPUS -> 40
            mime == MimeTypes.AUDIO_AAC -> 30
            else -> 20
        }
        val label = (f.label.orEmpty()).lowercase()
        val commentary = if ("comment" in label) -100 else 0
        return base * 10 + f.channelCount.coerceIn(0, 9) + commentary
    }

    /** Picks the audio track to start with, or null to keep the player's choice. */
    /** [language]: the show's remembered audio language, which wins over the setting when the file has it. */
    fun bestAudio(tracks: Tracks, c: PlaybackConfig, language: String? = null): TrackSelectionOverride? {
        if (c.audioPick == "default" && language == null) return null
        val groups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        val options = groups.flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it, true) }.map { g to it } }
        if (options.size < 2) return null
        val lang = Locale.getDefault().language
        val remembered = language?.let { want ->
            options.filter { (g, i) -> g.getTrackFormat(i).language?.substringBefore('-')?.lowercase() == want.substringBefore('-').lowercase() }
        }.orEmpty()
        val pool = if (remembered.isNotEmpty()) remembered else if (c.audioPick == "language") {
            options.filter { (g, i) -> g.getTrackFormat(i).language?.startsWith(lang) == true }.ifEmpty { options }
        } else {
            options
        }
        val soundbar = c.passthrough && c.passthroughMode == "soundbar"
        val (g, i) = pool.maxByOrNull { (g, i) -> audioScore(g.getTrackFormat(i), soundbar) } ?: return null
        return TrackSelectionOverride(g.mediaTrackGroup, i)
    }

    // ---- display mode (refresh rate and resolution) ----

    /**
     * Picks a display mode for the video: a refresh rate that is a whole multiple of the frame rate
     * (23.976 → 23.976 or 47.95 Hz; 25 → 50 Hz), at the current resolution unless [matchResolution].
     * Returns null when nothing better than the current mode exists.
     */
    fun modeFor(display: Display, fps: Float, width: Int, height: Int, matchResolution: Boolean, seamlessOnly: Boolean = false): Display.Mode? =
        modeFor(display.mode, display.supportedModes.toList(), fps, width, height, matchResolution, seamlessOnly)

    /** [seamlessOnly]: only refresh rates the display can switch to without a blank screen, at the current resolution. */
    internal fun modeFor(current: Display.Mode, available: List<Display.Mode>, fps: Float, width: Int, height: Int, matchResolution: Boolean, seamlessOnly: Boolean = false): Display.Mode? {
        if (!fps.isFinite() || fps <= 0f) return null
        val seamlessRates = if (android.os.Build.VERSION.SDK_INT >= 31) current.alternativeRefreshRates.toList() else emptyList()
        val modes = available.filter { mode -> !seamlessOnly ||
            mode.physicalWidth == current.physicalWidth && mode.physicalHeight == current.physicalHeight &&
            (mode.modeId == current.modeId || seamlessRates.any { kotlin.math.abs(it - mode.refreshRate) < .01f }) }
        val sameSize = if (matchResolution && width > 0 && height > 0) {
            // Smallest mode that holds the video, e.g. 1080p for 1080p video, 2160p for 4K.
            val fits = modes.filter { it.physicalWidth >= width * 0.95 && it.physicalHeight >= height * 0.95 }
            val minW = fits.minOfOrNull { it.physicalWidth } ?: current.physicalWidth
            modes.filter { it.physicalWidth == minW }
        } else {
            modes.filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
        }
        fun multiple(rate: Float): Int? {
            val k = Math.round(rate / fps)
            return if (k >= 1 && kotlin.math.abs(rate - k * fps) < 0.02f * k) k else null
        }
        val best = sameSize.mapNotNull { m -> multiple(m.refreshRate)?.let { k -> m to k } }
            .minByOrNull { (_, k) -> k } // the lowest multiple: 24 Hz beats 48 Hz beats 120 Hz
            ?.first
            ?: return if (matchResolution) sameSize.maxByOrNull { it.refreshRate }?.takeIf { it.modeId != current.modeId } else null
        return best.takeIf { it.modeId != current.modeId }
    }

    /** True when a different mode was asked for. */
    fun applyMode(activity: Activity, mode: Display.Mode?): Boolean {
        mode ?: return false
        val lp = activity.window.attributes
        if (lp.preferredDisplayModeId == mode.modeId) return false
        lp.preferredDisplayModeId = mode.modeId
        activity.window.attributes = lp
        return true
    }

    // ---- info panel ----

    fun describeVideo(resources:android.content.res.Resources,f: Format?, decoder: String?, hdr10Plus: Boolean = false, unknown: Boolean = false): String {
        f ?: return resources.getString(R.string.ui_video_none)
        val codec = PlaybackFormats.video(f.sampleMimeType, f.codecs)
        val hdr = resources.getString(PlaybackFormats.hdr(f.sampleMimeType, f.codecs, f.colorInfo?.colorTransfer, hdr10Plus, unknown))
        val fps = if (f.frameRate > 0) String.format(Locale.US, "%.3f fps", f.frameRate).replace(".000", "") else null
        val rate = f.bitrate.takeIf { it > 0 }?.let { String.format(Locale.US, "%.1f Mbps", it / 1_000_000.0) }
        return resources.getString(R.string.ui_video ,listOfNotNull(codec, "${f.width}×${f.height}", fps, hdr, rate).joinToString(" · ")) +
            (decoder?.let {resources.getString(R.string.ui_decoder ,it)} ?: "")
    }

    /** A sound format's name, e.g. "Dolby TrueHD" or "DTS-HD". */
    fun audioName(f: Format): String = when (f.sampleMimeType) {
        MimeTypes.AUDIO_TRUEHD -> "Dolby TrueHD"
        MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Digital Plus Atmos"
        MimeTypes.AUDIO_E_AC3 -> "Dolby Digital Plus"
        MimeTypes.AUDIO_AC3 -> "Dolby Digital"
        MimeTypes.AUDIO_DTS_X -> "DTS:X"
        MimeTypes.AUDIO_DTS_HD -> "DTS-HD"
        MimeTypes.AUDIO_DTS -> "DTS"
        MimeTypes.AUDIO_AAC -> "AAC"
        MimeTypes.AUDIO_FLAC -> "FLAC"
        MimeTypes.AUDIO_OPUS -> "Opus"
        else -> PlaybackFormats.audio(f.sampleMimeType) ?: f.sampleMimeType ?: "?"
    }

    fun describeAudio(resources:android.content.res.Resources,f: Format?, decoder: String?, passthrough: Boolean = false): String {
        f ?: return resources.getString(R.string.ui_audio_none)
        val mime = f.sampleMimeType
        val codec = when (mime) {
            MimeTypes.AUDIO_TRUEHD -> "Dolby TrueHD"
            MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Digital Plus Atmos"
            MimeTypes.AUDIO_E_AC3 -> "Dolby Digital Plus"
            MimeTypes.AUDIO_AC3 -> "Dolby Digital"
            MimeTypes.AUDIO_DTS_X -> "DTS:X"
            MimeTypes.AUDIO_DTS_HD -> "DTS-HD"
            MimeTypes.AUDIO_DTS -> "DTS"
            MimeTypes.AUDIO_AAC -> "AAC"
            MimeTypes.AUDIO_FLAC -> "FLAC"
            MimeTypes.AUDIO_OPUS -> "Opus"
            else -> PlaybackFormats.audio(mime) ?: mime ?: "?"
        }
        val output = when {
            passthrough -> resources.getString(R.string.ui_passthrough_bitstream_to_receiver)
            decoder != null && decoder.contains("ffmpeg", true) -> resources.getString(R.string.ui_decoded_by_ffmpeg_to_pcm)
            decoder != null -> resources.getString(R.string.ui_decoded_by_to_pcm ,decoder)
            else -> null
        }
        val ch = when (f.channelCount) {
            8 -> "7.1"
            6 -> "5.1"
            2 -> "2.0"
            1 -> resources.getString(R.string.ui_mono_68caaf)
            else -> if (f.channelCount > 0) "${f.channelCount} ch" else null
        }
        return resources.getString(R.string.ui_audio_0a429f ,listOfNotNull(codec, ch, f.language?.uppercase(), f.label).joinToString(" · ")) +
            (output?.let { "\n  $it" } ?: "")
    }
}
