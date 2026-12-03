package app.ember.tv.player

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.CancellationSignal
import android.os.SystemClock
import android.util.LruCache
import android.util.Size
import app.ember.player.PrivateMedia
import app.ember.tv.data.CacheKind
import app.ember.tv.data.CachePolicy
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.FilterInputStream
import java.io.InputStream
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

internal data class BrowserPreview(val bitmap:Bitmap?=null,val duration:Long=0)

/** Local public previews have a disk cache. Private and remote previews stay in RAM. */
internal object DeviceThumbnails {
    private data class CachedPreview(val preview: BrowserPreview, val at: Long, val uri: String?)
    private val memory=object:LruCache<String,CachedPreview>(8*1024*1024) {
        override fun sizeOf(key:String,value:CachedPreview)=128+(value.preview.bitmap?.allocationByteCount ?: 0)
    }
    private val lock=Any()
    private val gate=Semaphore(2)
    private val generation=AtomicLong()
    fun clear()=synchronized(lock){generation.incrementAndGet();memory.evictAll()}
    fun clearDisk(context: Context): Boolean = synchronized(lock) {
        clear()
        DeviceThumbnailDisk.clear(context)
    }
    fun prune(context: Context) = synchronized(lock) { DeviceThumbnailDisk.prune(context) }
    fun forget(context: Context, uris: Set<String>) {
        if (uris.isEmpty()) return
        synchronized(lock) {
            generation.incrementAndGet()
            memory.snapshot().forEach { (key, entry) -> if (entry.uri in uris) memory.remove(key) }
            DeviceThumbnailDisk.forget(context, uris)
        }
    }

    private fun inMemory(key: String): BrowserPreview? = memory.get(key)?.let {
        if (CachePolicy.fresh(CacheKind.IMAGES, it.at)) it.preview else {
            memory.remove(key)
            null
        }
    }
    fun audio(name:String)=name.substringBefore('?').substringAfterLast('.').lowercase(java.util.Locale.ROOT) in
        setOf("mp3","flac","aac","m4a","ogg","opus","wav","wma","aiff","aif","ac3","eac3","dts","mka","ape","alac","amr")

    private fun read(retriever:MediaMetadataRetriever,audio:Boolean,width:Int):BrowserPreview {
        fun number(key:Int)=runCatching {retriever.extractMetadata(key)?.toLongOrNull()}.getOrNull()
        val duration=number(MediaMetadataRetriever.METADATA_KEY_DURATION)?.coerceAtLeast(0) ?: 0
        if(audio)return BrowserPreview(runCatching {BackgroundArtwork.decode(retriever.embeddedPicture,width)}.getOrNull(),duration)
        val videoWidth=number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
        val videoHeight=number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
        val rotation=number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
        val rotated=rotation==90L || rotation==270L
        val frameWidth=if(rotated)videoHeight else videoWidth
        val frameHeight=if(rotated)videoWidth else videoHeight
        val size=if(frameWidth!=null && frameHeight!=null && frameWidth>0 && frameHeight>0) {
            val scale=width.toDouble()/maxOf(frameWidth,frameHeight)
            Size((frameWidth*scale).roundToInt().coerceAtLeast(1),(frameHeight*scale).roundToInt().coerceAtLeast(1))
        } else Size(width,width*9/16)
        val timeUs=(duration/10).coerceAtMost(30_000L)*1000
        val scaled=sequenceOf(timeUs,0L).distinct().firstNotNullOfOrNull { at ->
            runCatching {retriever.getScaledFrameAtTime(at,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,size.width,size.height)}.getOrNull()
        }
        // Some TV decoders can return a regular frame when scaled extraction is unavailable.
        val frame=scaled ?: if(frameWidth!=null && frameHeight!=null && frameWidth in 1L..1920L &&
            frameHeight in 1L..1920L && frameWidth*frameHeight<=1920L*1080) {
            runCatching {
                val full=retriever.getFrameAtTime(timeUs,MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                full?.let { Bitmap.createScaledBitmap(it,size.width,size.height,true).also { small->if(small!==it)it.recycle() } }
            }.getOrNull()
        } else null
        return BrowserPreview(frame,duration)
    }

    private suspend fun cached(
        key: String, audio: Boolean, allowed: () -> Boolean,
        context: Context? = null, uri: String? = null, load: () -> BrowserPreview,
    ): BrowserPreview = withContext(Dispatchers.IO) {
        if (!allowed()) return@withContext BrowserPreview()
        val visit = generation.get()
        synchronized(lock) {
            if (generation.get() == visit && allowed()) inMemory(key)?.let { return@withContext it }
        }
        gate.withPermit {
            ensureActive()
            if (visit != generation.get() || !allowed()) return@withPermit BrowserPreview()
            synchronized(lock) {
                if (generation.get() == visit && allowed()) inMemory(key)?.let { return@withPermit it }
            }
            val disk = if (context != null && uri != null && !PrivateMedia.hidden(uri)) synchronized(lock) {
                DeviceThumbnailDisk.read(context, uri, key)
            } else null
            val result = disk?.preview ?: try { load() }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { BrowserPreview() }
            val encoded = if (disk == null && context != null && uri != null && !PrivateMedia.hidden(uri))
                DeviceThumbnailDisk.encode(result) else null
            ensureActive()
            synchronized(lock) {
                if (visit != generation.get() || !allowed()) BrowserPreview()
                else {
                    // Empty failures can be retried on a later visit.
                    if (result.bitmap != null || (audio && result.duration > 0)) {
                        memory.put(key, CachedPreview(result, disk?.at ?: System.currentTimeMillis(), uri))
                    }
                    if (encoded != null && context != null && uri != null && !PrivateMedia.hidden(uri))
                        DeviceThumbnailDisk.write(context, uri, key, encoded)
                    result
                }
            }
        }
    }

    suspend fun preview(context:Context,file:DeviceFile,requestedWidth:Int=160,allowed:()->Boolean={true}):BrowserPreview {
        if(file.directory)return BrowserPreview()
        val width=requestedWidth.coerceIn(160,320)
        val audio=file.mime.startsWith("audio/")||audio(file.name)
        val key="${file.uri}|${file.modified}|${file.size}|$width|$audio"
        return cached(key,audio,allowed,context,file.uri.toString()) {
            val preview=runCatching {
                MediaMetadataRetriever().use {retriever->
                    if(file.uri.scheme=="file") retriever.setDataSource(requireNotNull(file.uri.path))
                    else retriever.setDataSource(context,file.uri)
                    read(retriever,audio,width)
                }
            }.getOrDefault(BrowserPreview())
            if (preview.bitmap!=null || audio || file.uri.scheme!="content") preview else {
                val thumbnail=runCatching {context.contentResolver.loadThumbnail(file.uri,Size(width,width),CancellationSignal())}.getOrNull()
                preview.copy(bitmap=thumbnail)
            }
        }
    }
    suspend fun load(context:Context,file:DeviceFile,requestedWidth:Int=160)=preview(context,file,requestedWidth).bitmap

    suspend fun remote(key:String,name:String,source:RemoteMedia,enabled:()->Boolean={true}):BrowserPreview {
        val audio=audio(name)
        return cached("remote:$key",audio,enabled) {
            val bound=PreviewBudget(enabled,generation.get())
            MediaRelay().use {relay->readRemote(relay.register(bound.wrap(source),name),audio,160)}
        }
    }

    suspend fun http(url:String,name:String,enabled:()->Boolean):BrowserPreview {
        if(!enabled()||!StreamSeekThumbs.supported(url))return BrowserPreview()
        val audio=audio(name) || audio(url)
        return cached("http:$url|$audio",audio,enabled) {
            val bound=PreviewBudget(enabled,generation.get())
            NativeHttpTransport(emptyMap(),listOf(url),timing=StreamConfig(connectSeconds=5,readSeconds=5)).use { transport ->
                readRemote(transport.exposePreview(url,name,bound::wrap),audio,320)
            }
        }
    }

    private fun readRemote(address:String,audio:Boolean,width:Int)=MediaMetadataRetriever().use { retriever ->
        retriever.setDataSource(address,emptyMap())
        read(retriever,audio,width)
    }

    private class PreviewBudget(private val enabled:()->Boolean,private val visit:Long) {
        private val budget=AtomicLong(8L*1024*1024)
        private val deadline=SystemClock.elapsedRealtime()+8000
        private fun checkAccess() {
            check(enabled()&&visit==generation.get()&&budget.get()>0&&SystemClock.elapsedRealtime()<deadline){"Preview read limit reached"}
        }
        private fun bound(input:InputStream)=object:FilterInputStream(input) {
            override fun read():Int {val one=ByteArray(1);return if(read(one,0,1)<0)-1 else one[0].toInt() and 255}
            override fun read(bytes:ByteArray,offset:Int,length:Int):Int {
                if(length==0)return 0
                checkAccess()
                val count=budget.getAndUpdate { (it-length).coerceAtLeast(0) }.coerceIn(0,length.toLong()).toInt()
                check(count>0){"Preview read limit reached"}
                val actual=`in`.read(bytes,offset,count)
                budget.addAndGet((count-actual.coerceAtLeast(0)).toLong())
                return actual
            }
        }
        fun wrap(source:RemoteMedia):RemoteMedia = if(source is RemoteHttpMedia) {
            object:RemoteHttpMedia {
                override val length=source.length
                override fun response(range:String?,head:Boolean):RemoteHttpResponse {
                    checkAccess()
                    val response=source.response(range,head)
                    return RemoteHttpResponse(response.code,response.length,response.mime,response.contentRange,
                        response.acceptsRanges,response.body?.let(::bound))
                }
            }
        } else object:RemoteMedia {
            override val length=source.length
            override val mime=source.mime
            override fun open(offset:Long):InputStream {checkAccess();return bound(source.open(offset))}
        }
    }
}
