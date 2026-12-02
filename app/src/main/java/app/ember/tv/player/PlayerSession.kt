package app.ember.tv.player

import app.ember.tv.R

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*

import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import app.ember.tv.player.Kind
import java.util.Locale

@OptIn(UnstableApi::class)
/** Loads a source into the player and starts it. Used for the first episode and every next one. */
internal fun PlayerActivity.start(url: String, title: String, release: String?) {
    clips.cancel()
    touchControls?.cancel()
    closeCaptionAssistance();captionConfig=null;embeddedCaptionText=""
    manualSubtitleJob?.cancel();manualSubtitleJob=null
    nearbySubtitleJob?.cancel();nearbySubtitleJob=null
    cancelRecovery()
    cancelDisplayMatch(restorePlayback = false)
    closeSeekPreviews()
    playbackVisit++
    nuvioGuard.reset(url)
    if (pictureEffectsActive) rebuildStandardForPicture(restoreMedia = false)
    compareOriginal=false;pictureBypassed=false;pictureSignature=null
    val p = player ?: return
    hdr10PlusMetadata = false
    decoderLearned = false
    repeatRange.clear()
    val streamMime = PlaybackErrors.mimeHint(url) ?: PlaybackErrors.adaptiveMime(intent.getStringExtra(PlayRequest.EXTRA_STREAM_MIME))
        .takeIf { url == intent.getStringExtra(PlayRequest.EXTRA_URL) }
    val restoredEdition=intent.getIntExtra(BackgroundAudioService.FORCE_EDITION,-1).takeIf {it in 0..8190}
    intent.removeExtra(BackgroundAudioService.FORCE_EDITION)
    playbackEngine?.configure(EngineSource(
        urls=listOf(url),title=title,key=resumeKey,
        audio=audioUrl,headers=sourceHeaders,filename=release,edition=restoredEdition, mimeType=streamMime, externalHttp=externalHttp,
        audioLanguages=listOfNotNull(showKey()?.let(memory::get)?.audio,java.util.Locale.getDefault().language).distinct(),
        subtitleLanguages=app.ember.tv.data.Subtitles.wanted(prefs.subtitleConfig)))
    val geometry=GeometryMemory.selected(config,resumeKey)
    aspect=geometry?.aspect ?: 0;touchMagnification=geometry?.magnification ?: 1f
    touchControls?.restoreMagnification(touchMagnification)
    applyZoom();applyAspect()
    usbWatch?.close();usbWatch=UsbMedia.watch(this,url){android.widget.Toast.makeText(this,resources.getString(R.string.ui_usb_drive_disconnected),android.widget.Toast.LENGTH_LONG).show();endPlayback()}
    privatePlayback=app.ember.player.PrivateMedia.hidden(url)
    if(privatePlayback){
        if(!app.ember.player.PrivateMedia.unlocked.value){endPlayback();return}
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);platformSession?.release();platformSession=null
    }
    currentUrl = url
    triedAdaptiveManifest = false
    manifestHint = android.net.Uri.parse(url).takeIf {
        streamMime == null && audioUrl == null && it.scheme in setOf("http", "https")
    }?.let(::AdaptiveManifestHint)
    if (subsInitialized)subs.config=subConfigFor(prefs.subtitleConfig)
    if (subsInitialized) {
        subs.startSearch(
            url,
            app.ember.tv.data.Subtitles.Query(
                imdb = item.imdbId,
                movie = item.kind == Kind.MOVIE,
                season = item.season,
                episode = item.episode,
                release = release ?: title,
                hash = null,
                size = null,
            ),
            headers=sourceHeaders,
        )
    }
    subsTouched=false
    if(subsInitialized)restoreManualSubtitle()
    codecs.pcm=false
    codecs.blockedPassthrough = PassthroughHealth.blocked(this)
    codecs.sourceUrl=url;codecs.sourceFilename=release;codecs.manualVideo=userVideoMode!=null
    decoderManager.selectVideoDecoder(userVideoMode ?: if(config.ffmpegVideo=="always")DecoderMode.FFMPEG else DecoderMode.AUTO)
    decoderManager.selectAudioDecoder(userAudioMode ?: DecoderMode.AUTO)
    codecs.ffmpegVideo=decoderManager.videoMode==DecoderMode.FFMPEG
    codecs.preferSoftware=false
    audioPicked = false
    modeApplied = false
    frameCadence = FrameCadence()
    dropped = 0
    audioUnderruns = 0
    streamLoadErrors = 0
    measuredFrameRate = null
    statsCpu.reset()
    app.ember.tv.player.nuvio.DolbyVisionConversionStats.reset()
    loadSpeed = 0
    recoveries = 0
    ioRetries = 0
    p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_AUDIO).build()
    val media = MediaItem.Builder()
        .setUri(url)
        // Live links often have no extension; tell the player when it is HLS or DASH.
        .setMimeType(streamMime)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
        .build()
    val audio = audioUrl
    p.setMediaSource(playbackMediaSource(media))
    p.prepare()
    if (config.seekThumbnails && !privatePlayback) {
        controls.localUri = url.takeIf { fileQueue != null && it.startsWith("content://") }
        if (prefs.networkMediaPreviews && audio == null) {
            val visit = playbackVisit
            controls.streamThumbs = StreamSeekThumbs.open(this, lifecycleScope, url, sourceHeaders,
                "$resumeKey|${release.orEmpty()}", config, app.ember.player.PrivateMedia.historyAllowed(url)) {
                player?.takeIf {
                    playbackVisit == visit && !triedAdaptiveManifest && playbackEngine?.compatibility == null
                }
            }
        }
    }
    userVideoMode?.let { mode -> playbackEngine?.compatibility?.softwareVideo(mode == DecoderMode.FFMPEG || mode == DecoderMode.SOFTWARE) }
    p.playWhenReady = true
    loadMarkers()
}

@OptIn(UnstableApi::class)
internal fun PlayerActivity.playbackMediaSource(media: MediaItem): MediaSource {
    val audio = audioUrl
    val factory = mediaSourceFactory(streamDataSources(media.localConfiguration?.uri?.toString(), hasSeparateAudio = audio != null))
    val source = factory.createMediaSource(media)
    return if (audio == null) source else MergingMediaSource(source, factory.createMediaSource(MediaItem.fromUri(audio)))
}

@OptIn(UnstableApi::class)
internal fun PlayerActivity.rebuildStandardForPicture(restoreMedia: Boolean) {
    val engine = playbackEngine ?: return
    val p = player ?: return
    val standard = engine.standard
    val media = standard.currentMediaItem?.takeIf { restoreMedia }
    val source = media?.let(::playbackMediaSource)
    val position = when {
        standard.isCurrentMediaItemLive && !standard.isCurrentMediaItemSeekable -> C.TIME_UNSET
        engine.isStandardActive -> p.currentPosition
        else -> standard.currentPosition
    }
    val replacement = buildStandardPlayer()
    cancelRecovery()
    engine.replaceStandard(replacement)
    bindStandardPlayer(replacement, p)
    pictureEffectsActive = false
    pictureSignature = null
    if (engine.isStandardActive) {
        hdr10PlusMetadata = false
        videoDecoder = null
        audioDecoder = null
        standardAudioTrack = null
        loudness?.release()
        loudness = null
        nuvioGuard.firstFrame = false
        nuvioGuard.readyAtMs = 0L
    }
    if (source != null) {
        replacement.setMediaSource(source, position)
        if (engine.isStandardActive) replacement.prepare()
    }
}

private fun PlayerActivity.closeSeekPreviews() {
    controls.streamThumbs?.close()
    controls.streamThumbs = null
    controls.localUri = null
    controls.seekPreview = -1f
}

@OptIn(UnstableApi::class)
/**
 * "Stop watching?" with Keep watching focused. The video keeps playing behind it; Back again
 * (or Stop) leaves, so a double press still exits quickly.
 */
internal fun PlayerActivity.askToLeave() {
    if (leaveDialog?.isShowing == true) return
    val p = player ?: return
    val name = controls.title.ifBlank { if (itemInitialized) item.title else "" }
    val where = playbackDuration(p).takeIf { it > 0 }?.let { resources.getString(R.string.ui_of ,time(p.currentPosition),time(it)) }
    leaveDialog = showPlayerActions(resources.getString(R.string.ui_stop_watching), listOf(
        PlayerDialogAction(resources.getString(R.string.ui_keep_watching), Icons.Outlined.PlayArrow) {},
        PlayerDialogAction(resources.getString(R.string.ui_stop), Icons.Outlined.StopCircle, destructive = true) { endPlayback() },
    ), message = listOfNotNull(name.takeIf { it.isNotBlank() }, where).joinToString(" · ").ifBlank { null },
        cancel = { endPlayback() })
}

@OptIn(UnstableApi::class)
/** Save the position, release playback resources and normally close the screen. */
internal fun PlayerActivity.endPlayback(finishActivity: Boolean = true) {
    clips.cancel()
    closeCaptionAssistance();captionConfig=null;embeddedCaptionText=""
    usbWatch?.close();usbWatch=null
    manualSubtitleJob?.cancel();manualSubtitleJob=null
    nearbySubtitleJob?.cancel();nearbySubtitleJob=null
    cancelRecovery()
    cancelDisplayMatch(restorePlayback = false)
    closeSeekPreviews()
    playbackVisit++
    handler.removeCallbacks(saver)
    handler.removeCallbacks(infoUpdater)
    handler.removeCallbacks(hideInfo)
    handler.removeCallbacks(subtitleTicker)
    handler.removeCallbacks(subtitleVideoFrame)
    handler.removeCallbacks(markerTicker)
    handler.removeCallbacks(controlsTicker)
    handler.removeCallbacks(nuvioTicker)
    handler.removeCallbacks(hideControls)
    handler.removeCallbacks(statsTicker)
    outputRoute?.close(); outputRoute=null
    loudness?.let { runCatching { it.release() } }
    loudness = null
    val p = player ?: return
    rememberTracks()
    if (subsInitialized) subs.close()
    if (!ended) {
        savePosition()
    }
    platformSession?.release(); platformSession = null
    decoderManager.detach()
    p.release()
    restoreDisplayPreference()
    decoderManager.assDelay = null
    assHandler?.release()
    assHandler = null
    player = null
    if (finishActivity) finish()
}

@OptIn(UnstableApi::class)
// ---- resume and progress ----
internal fun PlayerActivity.resume(p: ExoPlayer): Boolean {
    val forced=intent.getLongExtra(BackgroundAudioService.FORCE_POSITION,-1L)
    if(forced>=0) {intent.removeExtra(BackgroundAudioService.FORCE_POSITION);p.seekTo(forced.coerceAtMost(p.duration.takeIf {it>0} ?: Long.MAX_VALUE));return true}
    if (startOver) return true
    val saved = positions.resume(resumeKey)
    val duration = playbackDuration(p).takeIf {it>0}
    if(duration==null) {
        if(playbackEngine?.compatibility!=null && saved!=null){p.seekTo(saved.first);return true}
        return false
    }
    when {
        saved != null && PositionStore.canResume(saved.first,duration) -> p.seekTo(saved.first)
        resumeFraction in 0.02f..0.95f -> p.seekTo((duration * resumeFraction).toLong())
    }
    return true
}

@OptIn(UnstableApi::class)
internal fun PlayerActivity.playbackDuration(p: ExoPlayer): Long = p.duration.takeIf {it>0} ?: 0L

@OptIn(UnstableApi::class)
internal fun PlayerActivity.progress(): Float {
    val p = player ?: return 0f
    val d = playbackDuration(p)
    return if (d > 0) (p.currentPosition.toFloat() / d).coerceIn(0f, 1f) else 0f
}

@OptIn(UnstableApi::class)
internal fun PlayerActivity.savePosition() {
    if (privatePlayback || !app.ember.player.PrivateMedia.historyAllowed(currentUrl.orEmpty())) return
    val p = player ?: return
    if (ended) return
    val d = playbackDuration(p)
    if (d <= 0) return
    val pos = p.currentPosition
    positions.put(resumeKey, pos, d)
}

@OptIn(UnstableApi::class)
internal fun PlayerActivity.contentPlaybackAllowed():Boolean = watchProfileId==prefs.currentProfile
