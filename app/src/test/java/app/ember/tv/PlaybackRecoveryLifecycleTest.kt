package app.ember.tv

import android.app.Application
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.DrmInitData
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.ExoPlayer
import app.ember.tv.player.*
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.time.Duration

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],application=Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class PlaybackRecoveryLifecycleTest {
    @Test fun audioOutputRetryPreservesPauseAndPosition() {
        val activity=Robolectric.buildActivity(PlayerActivity::class.java).get()
        activity.config=PlaybackConfig()
        val player=ExoPlayer.Builder(activity).build();activity.player=player
        try {
            player.setMediaItem(MediaItem.fromUri("https://example.invalid/film.mp4"));player.seekTo(42000);player.playWhenReady=false
            assertTrue(activity.recover(PlaybackException("Audio output failed",null,PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED)))
            assertEquals(42000,player.currentPosition);assertFalse(player.playWhenReady)
        } finally {activity.player=null;player.release()}
    }
    @Test fun delayedRetryCannotSeekOrResumeANewItem() {
        val activity=Robolectric.buildActivity(PlayerActivity::class.java).get()
        val player=ExoPlayer.Builder(activity).build();activity.player=player
        try {
            player.setMediaItem(MediaItem.fromUri("https://example.invalid/old.mp4"));player.seekTo(42000)
            assertTrue(activity.recover(PlaybackException("Connection lost",null,PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)))
            player.setMediaItem(MediaItem.fromUri("https://example.invalid/new.mp4"));player.seekTo(7000);player.playWhenReady=false
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1501))
            assertEquals(7000,player.currentPosition)
            assertFalse(player.playWhenReady)
        } finally {activity.player=null;player.release()}
    }
    @Test fun retryingTheSameItemPreservesAPauseMadeDuringTheDelay() {
        val activity=Robolectric.buildActivity(PlayerActivity::class.java).get()
        val player=ExoPlayer.Builder(activity).build();activity.player=player
        try {
            player.setMediaItem(MediaItem.fromUri("https://example.invalid/film.mp4"));player.seekTo(42000);player.playWhenReady=true
            assertTrue(activity.recover(PlaybackException("Connection lost",null,PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)))
            player.playWhenReady=false
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1501))
            assertEquals(42000,player.currentPosition);assertFalse(player.playWhenReady)
        } finally {activity.cancelRecovery();activity.player=null;player.release()}
    }

    @Test fun pictureFailureBypassesEffectsOnceAndKeepsThePausedPosition() {
        val activity=Robolectric.buildActivity(PlayerActivity::class.java).get()
        val actual=ExoPlayer.Builder(activity).build()
        val engine=PlaybackEngine(activity,actual,{PlaybackConfig(rememberDecoderChoices=false)}) {}
        val player=engine.player
        activity.player=player
        activity.playbackEngine=engine
        activity.config=PlaybackConfig();activity.pictureEffectsActive=true
        try {
            player.setMediaItem(MediaItem.fromUri("content://media/123"));player.seekTo(42000);player.playWhenReady=false
            val error=PlaybackException("GPU unavailable",null,PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED)
            assertTrue(activity.recoverPicture(error));assertTrue(activity.pictureBypassed)
            assertFalse(activity.pictureEffectsActive)
            assertNotSame(actual,engine.standard)
            assertEquals(42000L,player.currentPosition);assertFalse(player.playWhenReady)
            assertFalse(activity.recoverPicture(error))
            assertFalse(activity.recoverPicture(PlaybackException("Network",null,PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)))
        }finally{activity.player=null;activity.playbackEngine=null;player.release()}
    }

    @Test fun onlyEligibleSdrEnablesEffectsAndTurningThemOffRebuildsAtThePlayhead() {
        val activity = Robolectric.buildActivity(PlayerActivity::class.java).get()
        val actual = ExoPlayer.Builder(activity).build()
        val effectCounts = mutableListOf<Int>()
        val standard = Proxy.newProxyInstance(ExoPlayer::class.java.classLoader, arrayOf(ExoPlayer::class.java)) { _, method, args ->
            if (method.name == "setVideoEffects") effectCounts += (args!![0] as List<*>).size
            try { method.invoke(actual, *(args ?: emptyArray())) }
            catch (error: InvocationTargetException) { throw error.targetException }
        } as ExoPlayer
        activity.config = PlaybackConfig(picture = PictureEnhancement(enabled = true, upscaling = false, brightness = 10))
        val engine = PlaybackEngine(activity, standard, { activity.config.copy(rememberDecoderChoices = false) }) {}
        val player = engine.player
        activity.player = player
        activity.playbackEngine = engine
        val media = MediaItem.fromUri("content://media/123")
        val sdr = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H265).setWidth(1280).setHeight(720)
            .setColorInfo(ColorInfo.Builder().setColorTransfer(C.COLOR_TRANSFER_SDR).build()).build()
        try {
            player.setMediaItem(media)
            player.seekTo(42000)
            player.playbackParameters = PlaybackParameters(1.25f)
            player.volume = .6f
            player.playWhenReady = true
            activity.applyPictureEnhancement(sdr.buildUpon().setColorInfo(
                ColorInfo.Builder().setColorTransfer(C.COLOR_TRANSFER_ST2084).build()).build())
            activity.applyPictureEnhancement(sdr.buildUpon().setCodecs("dvhe.08.06").build())
            activity.applyPictureEnhancement(sdr.buildUpon().setDrmInitData(
                DrmInitData(DrmInitData.SchemeData(C.WIDEVINE_UUID, "video/mp4", byteArrayOf(1)))).build())
            assertTrue(effectCounts.isEmpty())
            assertSame(standard, engine.standard)

            activity.applyPictureEnhancement(sdr)
            assertEquals(listOf(1), effectCounts)
            assertTrue(activity.pictureEffectsActive)
            activity.config = activity.config.copy(picture = activity.config.picture.copy(enabled = false))
            activity.applyPictureEnhancement(sdr)
            val replacement = engine.standard
            assertNotSame(standard, replacement)
            assertFalse(activity.pictureEffectsActive)
            assertEquals(media, player.currentMediaItem)
            assertEquals(42000L, player.currentPosition)
            assertEquals(1.25f, player.playbackParameters.speed, 0f)
            assertEquals(.6f, player.volume, 0f)
            assertTrue(player.playWhenReady)
            activity.applyPictureEnhancement(sdr)
            assertSame(replacement, engine.standard)
            assertEquals(listOf(1), effectCounts)
        } finally {
            activity.player = null
            activity.playbackEngine = null
            player.release()
        }
    }
}
