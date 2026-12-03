package app.ember.tv.player

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileNotFoundException
import java.util.Locale

/** Shared storage available through Android's media permissions. Folder IDs survive app restarts. */
internal object LocalMediaFolders {
    private const val suffix = ".local-media"
    private const val primary = "primary"
    private const val externalStorage = "com.android.externalstorage.documents"
    private val subtitleExtensions = setOf("srt", "vtt", "ass", "ssa", "ttml", "dfxp", "smi", "sami", "sub", "sup", "idx")

    data class Volume(val id: String, val name: String, val directory: File?, val mediaStore: String)
    data class Entry(val id: String, val name: String, val mime: String, val size: Long = -1,
                     val modified: Long = 0, val indexed: Uri? = null) {
        val directory get() = mime == Document.MIME_TYPE_DIR
    }

    fun authority(context: Context) = context.packageName + suffix
    fun owns(uri: Uri) = uri.scheme == ContentResolver.SCHEME_CONTENT &&
        uri.authority == app.ember.tv.BuildConfig.APPLICATION_ID + suffix

    fun tree(context: Context, id: String): Uri = DocumentsContract.buildTreeDocumentUri(authority(context), id)
    fun storageAlias(uri: Uri): Uri = if (owns(uri)) {
        DocumentsContract.buildDocumentUri(externalStorage, DocumentsContract.getDocumentId(uri))
    } else uri

    @Suppress("DEPRECATION")
    fun volumes(context: Context): List<Volume> {
        val manager = context.getSystemService(StorageManager::class.java) ?: return emptyList()
        return manager.storageVolumes.filter {
            it.state == Environment.MEDIA_MOUNTED || it.state == Environment.MEDIA_MOUNTED_READ_ONLY
        }.mapNotNull { volume ->
            val id = if (volume.isPrimary) primary else volume.uuid?.lowercase(Locale.ROOT) ?: return@mapNotNull null
            val root = if (Build.VERSION.SDK_INT >= 30) volume.directory else
                Environment.getExternalStorageDirectory().takeIf { volume.isPrimary }
            Volume(id, volume.getDescription(context), root, if (volume.isPrimary) MediaStore.VOLUME_EXTERNAL_PRIMARY else id)
        }.distinctBy { it.id }
    }

    fun isRoot(id: String) = id.substringAfter(':').isEmpty()

    fun valid(id: String): Boolean {
        if (':' !in id || id.length > 3500 || id.any { it.isISOControl() || it == '\\' }) return false
        val path = id.substringAfter(':')
        if (path.isEmpty()) return true
        val segments = path.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) return false
        return !segments.first().equals("Android", true) || segments.size == 1 || segments[1].equals("media", true)
    }

    private fun volume(context: Context, id: String): Volume {
        require(valid(id))
        return volumes(context).firstOrNull { it.id == id.substringBefore(':') }
            ?: throw FileNotFoundException("Storage is unavailable")
    }

    private fun path(volume: Volume, id: String): File? {
        val root = volume.directory?.canonicalFile ?: return null
        val file = File(root, id.substringAfter(':'))
        return file.takeIf { it == it.canonicalFile }
    }

    private fun mime(name: String): String? {
        val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream"
        return type.takeIf { MediaFileFormats.media(name, it) || extension in subtitleExtensions }
    }

    private fun readable(context: Context) {
        if (UsbMedia.access(context) == UsbMedia.Access.NONE) throw SecurityException("Enable access to shared media")
    }

    private fun indexed(context: Context, volume: Volume, where: String, args: Array<String>,
                        signal: CancellationSignal?, row: (String, Entry) -> Unit) {
        val collection = MediaStore.Files.getContentUri(volume.mediaStore)
        val columns = arrayOf("_id", "_display_name", "relative_path", "mime_type", "_size", "date_modified", "media_type")
        val visible = if (Build.VERSION.SDK_INT >= 30) " AND is_trashed=0" else ""
        context.contentResolver.query(collection, columns, "($where) AND is_pending=0$visible", args, null, signal)
            ?.use { cursor ->
                while (cursor.moveToNext()) {
                    signal?.throwIfCanceled()
                    val name = cursor.getString(1) ?: continue
                    val parent = cursor.getString(2).orEmpty()
                    val id = volume.id + ":" + parent + name
                    if (!valid(id)) continue
                    val type = cursor.getString(3) ?: mime(name) ?: continue
                    if (!MediaFileFormats.media(name, type) && mime(name) == null) continue
                    val collectionUri = when (cursor.getInt(6)) {
                        MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO -> MediaStore.Video.Media.getContentUri(volume.mediaStore)
                        MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO -> MediaStore.Audio.Media.getContentUri(volume.mediaStore)
                        else -> collection
                    }
                    row(parent, Entry(id, name, type, cursor.getLong(4), cursor.getLong(5) * 1000,
                        ContentUris.withAppendedId(collectionUri, cursor.getLong(0))))
                }
            }
    }

    fun entries(context: Context, id: String, signal: CancellationSignal? = null): List<Entry> {
        readable(context)
        val volume = volume(context, id)
        val dir = path(volume, id)
        val prefix = id + if (isRoot(id)) "" else "/"
        val raw = if (UsbMedia.permitted(context)) dir?.listFiles() else null
        val children = linkedMapOf<String, Entry>()
        raw?.forEach { file ->
            signal?.throwIfCanceled()
            val child = prefix + file.name
            if (!valid(child) || file != file.canonicalFile) return@forEach
            val type = if (file.isDirectory) Document.MIME_TYPE_DIR else if (file.canRead()) mime(file.name) else null
            if (type != null) children[child] = Entry(child, file.name, type, file.length(), file.lastModified())
        }
        // Android 10 and some mounted volumes expose media through the index instead of file paths.
        if (raw == null || Build.VERSION.SDK_INT == 29) {
            val relative = prefix.substringAfter(':')
            val escaped = relative.replace("!", "!!").replace("%", "!%").replace("_", "!_")
            indexed(context, volume, "relative_path LIKE ? ESCAPE '!'", arrayOf("$escaped%"), signal) { parent, file ->
                if (!parent.startsWith(relative)) return@indexed
                val next = parent.removePrefix(relative).substringBefore('/')
                val entry = if (parent == relative) file else Entry(prefix + next, next, Document.MIME_TYPE_DIR)
                if (valid(entry.id)) children.putIfAbsent(entry.id, entry)
            }
            if (raw == null && children.isEmpty() && !isRoot(id)) throw FileNotFoundException("Folder is unavailable")
        }
        return children.values.sortedBy { it.id }
    }

    fun document(context: Context, id: String): Entry {
        readable(context)
        val volume = volume(context, id)
        if (isRoot(id)) return Entry(id, volume.name, Document.MIME_TYPE_DIR)
        val file = if (UsbMedia.permitted(context)) path(volume, id) else null
        if (file?.isDirectory == true) return Entry(id, file.name, Document.MIME_TYPE_DIR, modified = file.lastModified())
        if (file?.isFile == true && file.canRead()) mime(file.name)?.let { return Entry(id, file.name, it, file.length(), file.lastModified()) }
        val relative = id.substringAfter(':')
        val name = relative.substringAfterLast('/')
        val parent = relative.dropLast(name.length)
        var result: Entry? = null
        indexed(context, volume, "relative_path=? AND _display_name=?", arrayOf(parent, name), null) { _, entry -> result = entry }
        return result ?: if (entries(context, id).isNotEmpty()) Entry(id, name, Document.MIME_TYPE_DIR)
            else throw FileNotFoundException("Media is unavailable")
    }

    fun open(context: Context, id: String): ParcelFileDescriptor {
        val entry = document(context, id)
        if (entry.directory) throw FileNotFoundException("Expected a media file")
        entry.indexed?.let { return context.contentResolver.openFileDescriptor(it, "r") ?: throw FileNotFoundException() }
        return ParcelFileDescriptor.open(path(volume(context, id), id) ?: throw FileNotFoundException(),
            ParcelFileDescriptor.MODE_READ_ONLY)
    }
}

/** Only the app can browse. Individual media URIs can be shared with an Android read grant. */
class LocalMediaProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?,
                       sortOrder: String?): Cursor = query(uri, projection, null, null)

    override fun query(uri: Uri, projection: Array<out String>?, queryArgs: Bundle?, cancellationSignal: CancellationSignal?): Cursor {
        val app = checkNotNull(context)
        val id = checkedId(uri)
        val columns = projection?.toList()?.toTypedArray() ?: arrayOf(Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE)
        val children = uri.lastPathSegment == "children"
        val entries = if (children) {
            val offset = queryArgs?.getInt(ContentResolver.QUERY_ARG_OFFSET, 0)?.coerceAtLeast(0) ?: 0
            val limit = queryArgs?.getInt(ContentResolver.QUERY_ARG_LIMIT, Int.MAX_VALUE)?.coerceAtLeast(0) ?: Int.MAX_VALUE
            LocalMediaFolders.entries(app, id, cancellationSignal).drop(offset).take(limit)
        } else listOf(LocalMediaFolders.document(app, id))
        return MatrixCursor(columns).apply {
            if (children) extras = Bundle().apply {
                putStringArray(ContentResolver.EXTRA_HONORED_ARGS, arrayOf(ContentResolver.QUERY_ARG_OFFSET, ContentResolver.QUERY_ARG_LIMIT))
            }
            entries.forEach { entry -> addRow(columns.map { column ->
                when (column) {
                    Document.COLUMN_DOCUMENT_ID -> entry.id
                    Document.COLUMN_DISPLAY_NAME -> entry.name
                    Document.COLUMN_MIME_TYPE -> entry.mime
                    Document.COLUMN_SIZE -> entry.size
                    Document.COLUMN_LAST_MODIFIED -> entry.modified
                    Document.COLUMN_FLAGS -> 0
                    else -> null
                }
            }) }
        }
    }

    private fun checkedId(uri: Uri): String {
        val id = DocumentsContract.getDocumentId(uri)
        val root = DocumentsContract.getTreeDocumentId(uri)
        require(LocalMediaFolders.valid(root) && LocalMediaFolders.valid(id))
        require(id == root || id.startsWith(root + if (LocalMediaFolders.isRoot(root)) "" else "/"))
        return id
    }

    override fun getType(uri: Uri): String {
        val app = checkNotNull(context)
        return if (android.os.Binder.getCallingUid() == android.os.Process.myUid() ||
            app.checkCallingUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED) LocalMediaFolders.document(app, checkedId(uri)).mime
        else "application/octet-stream"
    }
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Read-only media")
        val app = checkNotNull(context)
        val id = checkedId(uri)
        val token = android.os.Binder.clearCallingIdentity()
        try { return LocalMediaFolders.open(app, id) }
        finally { android.os.Binder.restoreCallingIdentity(token) }
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = throw UnsupportedOperationException()
}
