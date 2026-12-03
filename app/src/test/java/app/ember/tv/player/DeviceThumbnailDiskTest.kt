package app.ember.tv.player

import android.app.Application
import android.graphics.Bitmap
import app.ember.tv.data.CacheKind
import app.ember.tv.data.CachePolicy
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DeviceThumbnailDiskTest {
    @Test fun persistsPreviewsRemovesEveryVariantAndExpiresOldFiles() {
        val app = RuntimeEnvironment.getApplication()
        val first = "file:///media/first.mp4"
        val second = "file:///media/second.mp4"
        val bitmap = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888)
        val encoded = checkNotNull(DeviceThumbnailDisk.encode(BrowserPreview(bitmap, 125_000L)))
        bitmap.recycle()
        DeviceThumbnailDisk.write(app, first, "160", encoded)
        DeviceThumbnailDisk.write(app, first, "320", encoded)
        DeviceThumbnailDisk.write(app, second, "160", encoded)

        DeviceThumbnails.clear()
        val preview = checkNotNull(DeviceThumbnailDisk.read(app, first, "160")).preview
        assertEquals(125_000L, preview.duration)
        assertEquals(160, preview.bitmap?.width)
        preview.bitmap?.recycle()

        DeviceThumbnails.forget(app, setOf(first))
        assertNull(DeviceThumbnailDisk.read(app, first, "160"))
        assertNull(DeviceThumbnailDisk.read(app, first, "320"))
        val remaining = File(app.cacheDir, DeviceThumbnailDisk.DIRECTORY).listFiles()!!.single()
        assertTrue(remaining.setLastModified(System.currentTimeMillis() - CachePolicy.config.millis(CacheKind.IMAGES) - 60_000))
        DeviceThumbnails.prune(app)
        assertFalse(remaining.exists())
        assertNull(DeviceThumbnailDisk.read(app, second, "160"))
    }
}
