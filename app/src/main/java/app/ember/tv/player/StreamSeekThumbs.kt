package app.ember.tv.player

import android.content.Context
import android.graphics.Bitmap
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import app.ember.tv.player.nuvio.SeekThumbnails
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Owns thumbnails and network requests for one playback visit. */
@OptIn(UnstableApi::class)
internal class StreamSeekThumbs private constructor(
    private val engine: SeekThumbnails,
    private val transport: NativeHttpTransport,
    private val job: Job,
) {
    fun thumbnail(positionMs: Long): Bitmap? {
        engine.tick.intValue
        return engine.thumbFor(positionMs)
    }

    fun prioritize(positionMs: Long) = engine.notePriority(positionMs)

    fun close() {
        job.cancel()
        engine.stopSession()
        transport.close()
    }

    companion object {
        fun open(
            context: Context,
            scope: CoroutineScope,
            url: String,
            headers: Map<String, String>,
            titleKey: String,
            config: PlaybackConfig,
            persist: Boolean,
            player: () -> ExoPlayer?,
        ): StreamSeekThumbs? {
            if (!supported(url)) return null
            val transport = runCatching { NativeHttpTransport(headers, listOf(url), timing = config.stream) }.getOrNull()
                ?: return null
            val address = runCatching { transport.expose(url) }.getOrElse { transport.close(); return null }
            val engine = SeekThumbnails()
            val job = scope.launch {
                engine.startWhenEligible(context, address, titleKey, player, config.seekThumbnailsUhdHdr, persist)
            }
            return StreamSeekThumbs(engine, transport, job)
        }

        fun supported(url: String): Boolean {
            val parsed = url.toHttpUrlOrNull() ?: return false
            if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return false
            val path = parsed.encodedPath.lowercase()
            return listOf(".m3u", ".m3u8", ".mpd", ".ism", ".isml").none(path::endsWith) &&
                path.split('/').none { it == "manifest" || it.startsWith("manifest(") }
        }

        /** Reject all-but-black frames, including failed HDR decodes that return a black bitmap. */
        fun blank(bitmap: Bitmap): Boolean {
            for (y in 0 until 8) for (x in 0 until 8) {
                val c = bitmap.getPixel(bitmap.width * (2 * x + 1) / 16, bitmap.height * (2 * y + 1) / 16)
                if (((c shr 16 and 0xFF) + (c shr 8 and 0xFF) + (c and 0xFF)) / 3 >= 18) return false
            }
            return true
        }
    }
}
