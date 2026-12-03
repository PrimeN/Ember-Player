package app.ember.tv.player

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.CancellationException

internal enum class MediaAvailability {
    AVAILABLE, MISSING, UNAVAILABLE;

    companion object {
        /** Offline storage and revoked grants should never erase playback history. */
        fun check(context: Context, value: String, open: Boolean = false): MediaAvailability {
            val uri = Uri.parse(value)
            return try {
                when (uri.scheme) {
                    ContentResolver.SCHEME_FILE -> file(uri)
                    ContentResolver.SCHEME_CONTENT -> content(context, uri, open)
                    else -> AVAILABLE
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                UNAVAILABLE
            }
        }

        private fun file(uri: Uri): MediaAvailability {
            val file = File(uri.path ?: return UNAVAILABLE)
            if (file.path.startsWith("/storage/") &&
                Environment.getExternalStorageState(file) !in readableStates) return UNAVAILABLE
            return try {
                val mode = Os.stat(file.path).st_mode
                if (OsConstants.S_ISREG(mode) && file.canRead()) AVAILABLE else UNAVAILABLE
            } catch (failure: ErrnoException) {
                if (failure.errno == OsConstants.ENOENT || failure.errno == OsConstants.ENOTDIR) MISSING else UNAVAILABLE
            }
        }

        private fun content(context: Context, uri: Uri, open: Boolean): MediaAvailability {
            val externalDocuments = uri.authority == "com.android.externalstorage.documents"
            val mediaStore = uri.authority == MediaStore.AUTHORITY &&
                uri.pathSegments.firstOrNull()?.startsWith("picker") != true
            val localProvider = LocalMediaFolders.owns(uri) || mediaStore || externalDocuments
            val volume = if (!localProvider) null else UsbMedia.volume(uri.toString()) ?: if (externalDocuments) {
                runCatching { DocumentsContract.getDocumentId(uri).substringBefore(':') }.getOrNull()?.takeUnless { it == "primary" }
            } else null
            if (volume != null && LocalMediaFolders.volumes(context).none { it.id.equals(volume, ignoreCase = true) }) return UNAVAILABLE
            val resolver = context.contentResolver
            val column = when {
                DocumentsContract.isDocumentUri(context, uri) || LocalMediaFolders.owns(uri) -> DocumentsContract.Document.COLUMN_DOCUMENT_ID
                mediaStore -> MediaStore.MediaColumns._ID
                else -> OpenableColumns.DISPLAY_NAME
            }
            val metadata = try {
                resolver.query(uri, arrayOf(column), null, null, null)?.use { it.moveToFirst() }
            } catch (failure: FileNotFoundException) {
                if (localProvider) return MISSING
                null
            } catch (_: IllegalArgumentException) {
                null
            }
            if (metadata == false) return MISSING
            if (!open && metadata == true && !localProvider) return AVAILABLE
            // An indexed media row can outlive the file backing it.
            val descriptor = try { resolver.openAssetFileDescriptor(uri, "r") }
            catch (_: FileNotFoundException) { return if (localProvider) MISSING else UNAVAILABLE }
            return descriptor?.use { AVAILABLE } ?: UNAVAILABLE
        }

        fun discardMissing(context: Context, uris: Set<String>) {
            if (uris.isEmpty()) return
            DeviceThumbnails.forget(context, uris)
            MediaHistory(context).remove(uris)
            FolderPlaybackHistory(context).remove(uris)
        }

        private val readableStates = setOf(Environment.MEDIA_MOUNTED, Environment.MEDIA_MOUNTED_READ_ONLY)
    }
}
