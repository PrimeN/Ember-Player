package app.ember.tv.player

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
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
            val collection = uri.pathSegments.firstOrNull()
            val mediaStore = uri.authority == MediaStore.AUTHORITY && collection?.startsWith("picker") != true
            val genericVolume = mediaStore && collection == MediaStore.VOLUME_EXTERNAL
            val owned = LocalMediaFolders.owns(uri)
            val localProvider = owned || mediaStore || externalDocuments
            val volume = when {
                externalDocuments -> runCatching {
                    DocumentsContract.getDocumentId(uri).substringBefore(':').let { if (it == "home") "primary" else it }
                }.getOrNull()
                mediaStore && !genericVolume -> collection
                owned -> runCatching { DocumentsContract.getDocumentId(uri).substringBefore(':') }.getOrNull()
                else -> null
            }
            if (volume != null && !mounted(context, volume)) return UNAVAILABLE
            val resolver = context.contentResolver
            // A generic "external" URI is a view across all volumes. Include recently unmounted
            // volumes so an existing row can identify its real storage even after removal.
            if (genericVolume) {
                val args = Bundle().apply {
                    if (Build.VERSION.SDK_INT >= 30) putBoolean(MediaStore.QUERY_ARG_INCLUDE_RECENTLY_UNMOUNTED_VOLUMES, true)
                }
                val actualVolume = try {
                    resolver.query(uri, arrayOf(MediaStore.MediaColumns.VOLUME_NAME), args, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else return UNAVAILABLE
                    }
                } catch (_: IllegalArgumentException) {
                    null
                } catch (_: FileNotFoundException) {
                    return UNAVAILABLE
                }
                if (actualVolume != null && !mounted(context, actualVolume)) return UNAVAILABLE
                // Without a row, MediaStore cannot distinguish deletion, lost access or unplugging.
                if (!open && actualVolume != null) return AVAILABLE
                return try { resolver.openAssetFileDescriptor(uri, "r")?.use { AVAILABLE } ?: UNAVAILABLE }
                catch (_: FileNotFoundException) { UNAVAILABLE }
            }
            val provenMissing = localProvider && (!(owned || mediaStore) || UsbMedia.permitted(context))
            val column = when {
                owned || DocumentsContract.isDocumentUri(context, uri) -> DocumentsContract.Document.COLUMN_DOCUMENT_ID
                mediaStore -> MediaStore.MediaColumns._ID
                else -> OpenableColumns.DISPLAY_NAME
            }
            if (!open) {
                try {
                    resolver.query(uri, arrayOf(column), null, null, null)?.use {
                        if (it.moveToFirst()) return AVAILABLE
                        return if (provenMissing) MISSING else UNAVAILABLE
                    }
                } catch (_: FileNotFoundException) {
                    return if (provenMissing) MISSING else UNAVAILABLE
                } catch (_: IllegalArgumentException) {
                    // Some document providers only support opening the descriptor.
                }
                return UNAVAILABLE
            }
            return try { resolver.openAssetFileDescriptor(uri, "r")?.use { AVAILABLE } ?: UNAVAILABLE }
            catch (_: FileNotFoundException) {
                if (provenMissing && (volume == null || mounted(context, volume))) MISSING else UNAVAILABLE
            }
        }

        fun treeOffline(context: Context, tree: Uri): Boolean {
            if (!LocalMediaFolders.owns(tree) && tree.authority != "com.android.externalstorage.documents") return false
            val volume = runCatching { DocumentsContract.getTreeDocumentId(tree).substringBefore(':') }.getOrNull()
                ?: return false
            return !mounted(context, if (volume == "home") "primary" else volume)
        }

        private fun mounted(context: Context, volume: String): Boolean {
            if (volume == MediaStore.VOLUME_INTERNAL) return true
            return LocalMediaFolders.volumes(context).any {
                it.id.equals(volume, ignoreCase = true) || it.mediaStore.equals(volume, ignoreCase = true)
            }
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
