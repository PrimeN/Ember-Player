package app.ember.tv.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.ByteArrayOutputStream

/** Records the actual manifest type for an opaque URL while Media3 tries progressive extraction. */
@OptIn(UnstableApi::class)
internal class AdaptiveManifestHint(private val source: Uri) {
    @Volatile var mimeType: String? = null
        private set

    fun wrap(factory: DataSource.Factory) = DataSource.Factory {
        val upstream = factory.createDataSource()
        object : DataSource by upstream {
            private var prefix: ByteArrayOutputStream? = null

            override fun open(dataSpec: DataSpec): Long {
                val length = upstream.open(dataSpec)
                prefix = if (dataSpec.uri == source && dataSpec.position == 0L && mimeType == null) {
                    upstream.responseHeaders.entries.firstOrNull { it.key.equals("Content-Type", true) }
                        ?.value?.firstNotNullOfOrNull(PlaybackErrors::adaptiveMime)?.let { mimeType = it }
                    if (mimeType == null) ByteArrayOutputStream() else null
                } else null
                return length
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                val count = upstream.read(buffer, offset, length)
                val capture = prefix
                if (capture != null && count > 0) {
                    capture.write(buffer, offset, minOf(count, MAX_PREFIX - capture.size()))
                    val text = capture.toString(Charsets.UTF_8.name()).trimStart('\uFEFF', ' ', '\r', '\n', '\t')
                    when {
                        text.startsWith("#EXTM3U") -> mimeType = MimeTypes.APPLICATION_M3U8
                        dashRoot.containsMatchIn(text) -> mimeType = MimeTypes.APPLICATION_MPD
                    }
                    if (mimeType != null || capture.size() == MAX_PREFIX) prefix = null
                }
                return count
            }
        }
    }

    private companion object {
        const val MAX_PREFIX = 2048
        val dashRoot = Regex("""(?s)^(?:<\?xml[^>]*\?>\s*)?<MPD(?:\s|>)""")
    }
}
