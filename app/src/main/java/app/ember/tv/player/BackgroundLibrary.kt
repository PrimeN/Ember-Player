package app.ember.tv.player

import app.ember.tv.R

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.*
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class BackgroundLibrary(private val context:android.content.Context,private val items:()->List<MediaItem>):MediaLibrarySession.Callback {
    private val packages=context.applicationContext.packageManager
    override fun onConnect(session:MediaSession,controller:MediaSession.ControllerInfo):MediaSession.ConnectionResult {
        val automotive=(session.isAutoCompanionController(controller)||session.isAutomotiveController(controller))&&
            packages.getPackagesForUid(controller.uid)?.contains(controller.packageName)==true
        val ownApp=controller.uid==android.os.Process.myUid()
        if(!controller.isTrusted&&!ownApp&&!automotive)return MediaSession.ConnectionResult.reject()
        val result=MediaSession.ConnectionResult.AcceptedResultBuilder(session)
        // Untrusted defaults are read-only, even after an explicit connection is accepted.
        if(automotive||ownApp)result.setAvailablePlayerCommands(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS)
            .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS)
        else result.setAvailablePlayerCommands(
            androidx.media3.common.Player.Commands.Builder().addAll(
                androidx.media3.common.Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                androidx.media3.common.Player.COMMAND_GET_TIMELINE,
                androidx.media3.common.Player.COMMAND_GET_METADATA,
            ).build()
        ).setAvailableSessionCommands(SessionCommands.EMPTY)
        return result.build()
    }
    private val root get()=MediaItem.Builder().setMediaId(ROOT).setMediaMetadata(MediaMetadata.Builder()
        .setTitle(context.getString(R.string.ui_current_playback)).setIsBrowsable(true).setIsPlayable(false).setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).build()).build()
    override fun onGetLibraryRoot(session:MediaLibrarySession,browser:MediaSession.ControllerInfo,params:LibraryParams?):ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(LibraryResult.ofItem(root,params))
    override fun onGetItem(session:MediaLibrarySession,browser:MediaSession.ControllerInfo,mediaId:String):ListenableFuture<LibraryResult<MediaItem>> {
        val item=if(mediaId==ROOT)root else items().firstOrNull {it.mediaId==mediaId}
        return Futures.immediateFuture(if(item==null)LibraryResult.ofError(SessionError.ERROR_BAD_VALUE) else LibraryResult.ofItem(item,null))
    }
    override fun onGetChildren(session:MediaLibrarySession,browser:MediaSession.ControllerInfo,parentId:String,page:Int,pageSize:Int,params:LibraryParams?):ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        if(parentId!=ROOT||page<0||pageSize<1)return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
        val values=items();val start=(page.toLong()*pageSize).coerceAtMost(values.size.toLong()).toInt()
        val end=(start.toLong()+pageSize).coerceAtMost(values.size.toLong()).toInt()
        return Futures.immediateFuture(LibraryResult.ofItemList(values.subList(start,end),params))
    }
    override fun onAddMediaItems(session:MediaSession,controller:MediaSession.ControllerInfo,mediaItems:List<MediaItem>):ListenableFuture<List<MediaItem>> {
        return try {Futures.immediateFuture(resolve(mediaItems,session.player.currentMediaItem?.mediaId))}catch(e:IllegalArgumentException){Futures.immediateFailedFuture(e)}
    }
    override fun onSearch(session:MediaLibrarySession,browser:MediaSession.ControllerInfo,query:String,params:LibraryParams?):ListenableFuture<LibraryResult<Void>> {
        session.notifySearchResultChanged(browser,query,search(query).size,params)
        return Futures.immediateFuture(LibraryResult.ofVoid())
    }
    override fun onGetSearchResult(session:MediaLibrarySession,browser:MediaSession.ControllerInfo,query:String,page:Int,pageSize:Int,params:LibraryParams?):ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        if(page<0||pageSize<1)return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
        val values=search(query);val start=(page.toLong()*pageSize).coerceAtMost(values.size.toLong()).toInt()
        val end=(start.toLong()+pageSize).coerceAtMost(values.size.toLong()).toInt()
        return Futures.immediateFuture(LibraryResult.ofItemList(values.subList(start,end),params))
    }
    internal fun search(query:String)=items().filter {MediaSearch.matches(it.mediaMetadata.title,query)}
    internal fun resolve(mediaItems:List<MediaItem>,currentMediaId:String?=null):List<MediaItem> {
        val query=mediaItems.singleOrNull()?.requestMetadata?.searchQuery
        if(query!=null) {
            val found=if(query.isBlank())items().firstOrNull {it.mediaId==currentMediaId} ?: items().firstOrNull()
                else search(query).firstOrNull()
            require(found!=null){"No matching item in the active queue."}
            return listOf(found)
        }
        val allowed=items().associateBy {it.mediaId}
        require(mediaItems.isNotEmpty()&&mediaItems.all {it.mediaId in allowed}){"Choose an item from the active queue."}
        return mediaItems.map {allowed.getValue(it.mediaId)}
    }
    companion object {const val ROOT="current-playback"}
}
