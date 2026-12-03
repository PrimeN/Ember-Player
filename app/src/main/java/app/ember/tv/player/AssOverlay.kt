package app.ember.tv.player

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.text.TextOutput

internal fun authoredAssEnabled(authoredStyles: Boolean, systemStyle: Boolean): Boolean =
    authoredStyles && !systemStyle

/** libass (NuvioTV's nuvio-libass) for the built-in engine; false if its native library is missing. */
internal fun nativeAssAvailable(): Boolean = runCatching { com.nuvio.tv.libass.Ass().release(); true }.getOrDefault(false)

/**
 * Renders an external script from the video clock without replacing the video source
 * (nuvio-libass's bitmap path): one full-frame picture cue per change.
 */
@OptIn(UnstableApi::class)
internal class AssOverlay(script: String, output: TextOutput, private val onFailure: () -> Unit) : AutoCloseable {
    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("ember-ass").apply { start() }
    private val worker = Handler(thread.looper)
    private val frameToken = Any()
    private val out = output
    @Volatile private var closed = false
    private var ass: com.nuvio.tv.libass.Ass? = null
    private var track: com.nuvio.tv.libass.AssTrack? = null
    private var render: com.nuvio.tv.libass.AssRender? = null
    private var frameSize = Size.UNKNOWN
    private var front: Bitmap? = null
    private var back: Bitmap? = null
    private var showing = false
    private var awaitingPresentation = false
    private var pendingFrame: Pair<Long, Size>? = null

    init {
        NativePlayerFiles.requirePrepared()
        worker.post {
            if (closed) return@post
            useRenderer {
                val library = com.nuvio.tv.libass.Ass().also { ass = it }
                val t = library.createTrack().also { track = it }
                val bytes = script.toByteArray(Charsets.UTF_8)
                t.readBuffer(bytes, 0, bytes.size)
                val r = library.createRender().also { render = it }
                r.setTrack(t)
            }
        }
    }

    fun draw(timeUs: Long, width: Int, height: Int) {
        if (closed || width <= 0 || height <= 0) return
        worker.removeCallbacksAndMessages(frameToken)
        worker.postAtTime({ render(timeUs, Size(width, height)) }, frameToken, SystemClock.uptimeMillis())
    }

    private fun render(timeUs: Long, size: Size) {
        if (closed) return
        if (awaitingPresentation) {
            pendingFrame = timeUs to size
            return
        }
        val r = render ?: return
        useRenderer {
            val scale = minOf(1f, 1080f / size.height)
            val width = (size.width * scale).toInt().coerceAtLeast(1)
            val height = (size.height * scale).toInt().coerceAtLeast(1)
            val resized = size != frameSize
            if (resized) {
                frameSize = size
                r.setStorageSize(size.width, size.height)
                r.setFrameSize(width, height)
            }
            val bitmap = back?.takeIf { it.width == width && it.height == height } ?: run {
                back?.recycle()
                back = null
                Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { back = it }
            }
            bitmap.eraseColor(Color.TRANSPARENT)
            val changed = r.renderFrameBitmap(timeUs / 1000L, bitmap)
            if (changed == 0 && !resized) return@useRenderer
            if (changed < 0 && !showing) return@useRenderer
            val cues = if (changed < 0) emptyList() else {
                back = front
                front = bitmap
                listOf(Cue.Builder()
                    .setBitmap(bitmap)
                    .setPosition(0f).setPositionAnchor(Cue.ANCHOR_TYPE_START)
                    .setLine(0f, Cue.LINE_TYPE_FRACTION).setLineAnchor(Cue.ANCHOR_TYPE_START)
                    .setSize(1f).setBitmapHeight(1f)
                    .build())
            }
            showing = cues.isNotEmpty()
            awaitingPresentation = true
            main.post {
                try {
                    if (!closed) out.onCues(CueGroup(cues, timeUs))
                } finally {
                    // SubtitleEngine uses a software layer, so the previous cue's pixels
                    // are no longer read once the main thread replaces it.
                    worker.post {
                        val next = pendingFrame
                        pendingFrame = null
                        awaitingPresentation = false
                        if (next != null) render(next.first, next.second)
                    }
                }
            }
        }
    }

    private fun useRenderer(action: () -> Unit) {
        try {
            action()
        } catch (_: Exception) {
            main.post { if (!closed) onFailure() }
        } catch (_: LinkageError) {
            main.post { if (!closed) onFailure() }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        worker.removeCallbacksAndMessages(frameToken)
        fun clearAndRelease() {
            out.onCues(CueGroup.EMPTY_TIME_ZERO)
            worker.post {
                try {
                    render?.release(); track?.release(); ass?.release()
                } finally {
                    front?.recycle()
                    back?.recycle()
                    front = null; back = null
                    render = null; track = null; ass = null
                    thread.quitSafely()
                }
            }
        }
        if (Looper.myLooper() == main.looper) clearAndRelease() else main.post { clearAndRelease() }
    }
}
