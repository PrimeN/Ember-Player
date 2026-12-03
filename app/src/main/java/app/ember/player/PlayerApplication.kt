package app.ember.player

import android.app.Application
import app.ember.tv.data.*
import coil.ImageLoader
import coil.ImageLoaderFactory
import kotlinx.coroutines.*

class PlayerApplication:Application(),ImageLoaderFactory {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        androidx.media3.common.NuvioEngineConfig.set(
            androidx.media3.common.NuvioEngineConfig.Builder()
                .setAllocationMode(androidx.media3.common.NuvioEngineConfig.AllocationMode.NATIVE_OFF_HEAP)
                .build()
        )
        PrivateMedia.install(this)
        scope.launch {LegacyCrashLog.clear(this@PlayerApplication)}
        scope.launch {runCatching {app.ember.tv.player.NativePlayerFiles.await(this@PlayerApplication)}}
        Net.init(this)
        CacheManagement.init(this)
        scope.launch { app.ember.tv.player.DeviceThumbnails.prune(this@PlayerApplication) }
        if (app.ember.tv.BuildConfig.GITHUB_UPDATER) scope.launch { PlayerUpdater.clearPreviousDownloads(this@PlayerApplication) }
        scope.launch {app.ember.tv.player.PlaybackStateRetention.prune(this@PlayerApplication)}
        scope.launch {ApiKeys.init(this@PlayerApplication)}
        app.ember.tv.player.MediaLibraryScanner.request(this)
    }
    override fun newImageLoader()=ImageLoader.Builder(this)
        .okHttpClient {Net.artworkClient()}.allowRgb565(true)
        .memoryCache {coil.memory.MemoryCache.Builder(this).maxSizePercent(.12).build()}
        .diskCache {coil.disk.DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(128L*1024*1024).build()}
        .build()
    override fun onTrimMemory(level:Int) {
        super.onTrimMemory(level)
        app.ember.tv.ui.RuntimeBudgets.trim(level)
        if(app.ember.tv.ui.RuntimeBudgets.pressureLevel(level))CacheManagement.trimMemory()
    }
}
