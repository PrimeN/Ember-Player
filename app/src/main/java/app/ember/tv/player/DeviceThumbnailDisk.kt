package app.ember.tv.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.AtomicFile
import app.ember.tv.data.CacheKind
import app.ember.tv.data.CachePolicy
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/** A bounded, disposable cache. File names contain only hashes, never paths or titles. */
internal object DeviceThumbnailDisk {
    const val DIRECTORY = "local-media-thumbnails"
    private const val MAX_BYTES = 48L * 1024 * 1024
    private const val MAX_FILES = 400
    private const val MAX_ENTRY_BYTES = 512L * 1024

    private fun directory(context: Context) = File(context.cacheDir, DIRECTORY)
    private fun prefix(uri: String) = CachePolicy.digest(uri) + "-"
    private fun entry(context: Context, uri: String, key: String) =
        File(directory(context), prefix(uri) + CachePolicy.digest(key) + ".thumb")

    data class Entry(val preview: BrowserPreview, val at: Long)

    fun read(context: Context, uri: String, key: String): Entry? {
        val file = entry(context, uri, key)
        if (!file.isFile) return null
        val at = file.lastModified()
        if (!CachePolicy.fresh(CacheKind.IMAGES, at) || file.length() !in 8L..MAX_ENTRY_BYTES) {
            file.delete()
            return null
        }
        val preview = runCatching {
            DataInputStream(file.inputStream().buffered()).use { input ->
                val duration = input.readLong()
                BrowserPreview(checkNotNull(BitmapFactory.decodeStream(input)), duration)
            }
        }.getOrNull()
        if (preview == null) file.delete()
        return preview?.let { Entry(it, at) }
    }

    fun encode(preview: BrowserPreview): ByteArray? {
        val bitmap = preview.bitmap ?: return null
        return runCatching {
            val bytes = ByteArrayOutputStream()
            val output = DataOutputStream(bytes)
            output.writeLong(preview.duration)
            val format = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY
                else Bitmap.CompressFormat.JPEG
            check(bitmap.compress(format, 82, output))
            bytes.toByteArray().takeIf { it.size <= MAX_ENTRY_BYTES }
        }.getOrNull()
    }

    fun write(context: Context, uri: String, key: String, bytes: ByteArray) {
        val atomic = AtomicFile(entry(context, uri, key))
        runCatching {
            val stream = atomic.startWrite()
            try {
                stream.write(bytes)
                atomic.finishWrite(stream)
            } catch (failure: Exception) {
                atomic.failWrite(stream)
                throw failure
            }
            prune(context)
        }
    }

    fun forget(context: Context, uris: Set<String>) {
        val hashes = uris.mapTo(hashSetOf(), ::prefix)
        directory(context).listFiles()?.forEach {
            if (it.name.take(65) in hashes) it.delete()
        }
    }

    fun prune(context: Context) {
        val files = directory(context).listFiles()?.filter { it.isFile }.orEmpty()
        var retained = 0
        var bytes = 0L
        for (file in files.sortedByDescending { it.lastModified() }) {
            val length = file.length()
            if (!file.name.endsWith(".thumb") || length !in 8L..MAX_ENTRY_BYTES ||
                !CachePolicy.fresh(CacheKind.IMAGES, file.lastModified()) || retained >= MAX_FILES || bytes + length > MAX_BYTES) {
                file.delete()
            } else {
                retained++
                bytes += length
            }
        }
    }

    fun clear(context: Context) = directory(context).deleteRecursively()
}
