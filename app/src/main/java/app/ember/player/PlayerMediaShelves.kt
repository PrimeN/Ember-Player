package app.ember.player

import app.ember.tv.R
import app.ember.tv.ui.TvTokens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ember.tv.player.*
import app.ember.tv.ui.Focusable
import app.ember.tv.ui.Fg
import app.ember.tv.ui.Mute
import kotlinx.coroutines.*

/** Density is based on available media space and respects enlarged system text. */
internal fun playerLibraryColumns(width:Float,television:Boolean)=when {
    television->when {width>=1000->8;width>=820->7;else->6}
    width>=1100->10
    width>=840->8
    width>=600->6
    width>=340->3
    else->2
}

@Composable
internal fun RowScope.PlayerVideos(activity:MediaFilesActivity,version:Int,query:String,searching:Boolean,grid:Boolean,filter:PlayerLibraryFilter,sort:PlayerLibrarySort,play:(QueueMedia)->Unit,
    background:BackgroundNowPlaying?,casting:CastingState?,notice:String?,folders:(String?)->Unit,catalogRevision:Int=0,library:PlayerLibraryRepository=activity.library,phone:Boolean=false,addFiles:(()->Unit)?=null,shortcuts:((PlayerLibraryDestination)->Unit)?=null,bottomPadding:Dp=0.dp,flatFiles:Boolean=false) {
    val uiResources=androidx.compose.ui.platform.LocalResources.current

    var snapshot by remember(query) {mutableStateOf(library.peek(query) ?: PlayerLibrarySnapshot(emptyList()))}
    var checkedIndex by remember(query) { mutableIntStateOf(-1) }
    var savedFolders by remember {mutableStateOf(emptyList<DeviceFolder>())}
    var busy by remember(query) {mutableStateOf(library.peek(query)==null)}
    var error by remember {mutableStateOf<String?>(null)}
    var expanded by rememberSaveable(query,sort.id,filter.id) {mutableStateOf<String?>(null)}
    val actualFilter=expanded?.let(PlayerLibraryFilter::from) ?: filter
    var offsets by rememberSaveable(query,sort.id,actualFilter.id) {mutableStateOf(listOf(0))}
    val listState=rememberSaveable(query,sort.id,actualFilter.id,saver=androidx.compose.foundation.lazy.LazyListState.Saver) {androidx.compose.foundation.lazy.LazyListState()}
    val scan by MediaLibraryScanner.state.collectAsState()
    val playlistRevision by SavedPlaylists.membershipRevision.collectAsState()
    val savedKeys by produceState(emptySet<String>(), version, playlistRevision) {
        value = withContext(Dispatchers.IO) {
            SavedPlaylists(activity).read().asSequence().flatMap { it.entries.asSequence() }
                .distinctBy { it.identity ?: it.uri }.map { it.identity ?: QueueMedia(it.uri, it.title).key }.toSet()
        }
    }
    LaunchedEffect(query,version,catalogRevision,scan.revision) {
        error=null
        try {
            delay(if(query.isBlank())0 else 180)
            val loaded=withContext(Dispatchers.IO){library.load(query,catalogRevision){ensureActive()}}
            snapshot=loaded.first;savedFolders=loaded.second.filterNot {PrivateMedia.hidden(it.uri)}
            checkedIndex = if (scan.result == ScanResult.COMPLETE) scan.revision else -1
        }
        catch(e:CancellationException){throw e}
        catch(_:Exception){error=uiResources.getString(R.string.ui_could_not_load_saved_media)}
        finally {busy=false}
    }
    BackHandler(enabled=expanded!=null&&!searching){expanded=null}
    val home=!flatFiles&&!searching&&filter==PlayerLibraryFilter.ALL&&query.isBlank()&&expanded==null&&offsets.size==1
    val offset = offsets.last()
    var verified by remember(query, offset, sort, actualFilter, home) { mutableStateOf<VerifiedLibraryPage?>(null) }
    LaunchedEffect(snapshot, version, offset, sort, actualFilter, home, catalogRevision, scan.revision, checkedIndex) {
        verified = withContext(Dispatchers.IO) {
            val scope = this
            val missing = mutableSetOf<String>()
            fun excluded(uri: String): Boolean {
                scope.ensureActive()
                if (PrivateMedia.hidden(uri)) return true
                val indexed = checkedIndex == scan.revision && uri in snapshot.catalog.uris
                val state = library.availability(activity, uri, scan.revision, indexed)
                if (state == MediaAvailability.MISSING) missing.add(uri)
                return state != MediaAvailability.AVAILABLE
            }
            val page = snapshot.page(offset, sort, actualFilter, ::excluded)
            val continuing = if (home) snapshot.continuing.filterNot { excluded(it.media.uri) } else emptyList()
            scope.ensureActive()
            MediaAvailability.discardMissing(activity, missing)
            VerifiedLibraryPage(snapshot, page, continuing)
        }
    }
    val page = verified?.page ?: PlayerLibraryPage(emptyList(), null, snapshot.indexUnavailable)
    val visible = page.entries.filterNot { PrivateMedia.hidden(it.media.uri) }
    val filtered = visible
    val emptyLibrary = query.isBlank() && (snapshot.entries.isEmpty() ||
        (actualFilter == PlayerLibraryFilter.ALL && offset == 0 && verified != null && visible.isEmpty()))
    val continuing = verified?.continuing.orEmpty().filterNot { PrivateMedia.hidden(it.media.uri) }
    val loading = busy || verified == null || (visible.isEmpty() && verified?.snapshot !== snapshot)
    // Keep an empty loading list from resetting the restored library scroll position.
    val activeListState = if (loading && visible.isEmpty()) rememberLazyListState() else listState
    val artworkVersion = version + scan.revision
    val unwatched=visible.filterNot {it.watched}
    val television=LocalPlayerTelevision.current
    val tablet = shortcuts != null && !television && !phone
    val density = LocalDensity.current
    val fontScale = density.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
        val columns=playerLibraryColumns(maxWidth.value/fontScale,television)
        val gap = if (television) TvPosterGap else 12.dp
        val cardWidth = if (television) {
            with(density) { tvPosterWidth(maxWidth, columns) }
        } else ((maxWidth-gap*(columns-1))/columns).coerceAtLeast(72.dp)
        val resumeWidth = when {
            television -> (maxWidth - TvPosterInset - gap * 3) / 3.25f
            tablet && maxWidth >= 900.dp -> (maxWidth - gap * 3) / 4
            tablet && maxWidth >= 600.dp -> (maxWidth - gap * 2) / 3
            phone || tablet -> maxWidth * .84f
            maxWidth >= 600.dp -> ((maxWidth - gap * 4) / 5).coerceAtLeast(160.dp)
            else -> 248.dp
        }
        LazyColumn(Modifier.fillMaxSize().testTag("library-media"),state=activeListState,contentPadding=PaddingValues(top=8.dp,bottom=20.dp+bottomPadding),verticalArrangement=Arrangement.spacedBy(if (television) 12.dp else 20.dp)) {
            background?.let {playing->item {PlayerAction(uiResources.getString(R.string.ui_label_value ,if(playing.playing)uiResources.getString(R.string.ui_playing) else uiResources.getString(R.string.ui_paused),playing.title),Icons.Outlined.Headphones,Modifier.fillMaxWidth()) {
                activity.startActivity(Intent(activity,ResumeBackgroundAudioActivity::class.java).putExtra(BackgroundAudioService.EXTRA_ID,playing.id))
            }}}
            casting?.let {value->item {PlayerAction(uiResources.getString(R.string.ui_receiver_a3878e ,value.receiver),Icons.Outlined.Cast,Modifier.fillMaxWidth()){activity.startActivity(Intent(activity,CastActivity::class.java))}}}
            if(loading)item {LinearProgressIndicator(Modifier.fillMaxWidth().testTag("library-loading"),color=MaterialTheme.colorScheme.primary)}
            if(home) {
                if(continuing.isNotEmpty())item {
                    if (phone || tablet || television) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ShelfHeading(uiResources.getString(R.string.ui_continue_watching)) {
                                expanded = PlayerLibraryFilter.CONTINUING.id
                            }
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(gap),
                                contentPadding = PaddingValues(if (television) 4.dp else 0.dp),
                            ) {
                                items(continuing, key = { it.media.key }) { entry ->
                                    val modifier = Modifier.width(resumeWidth)
                                    if (television) TvResumeCard(entry, modifier, artworkVersion, entry.key in savedKeys) { play(entry.media) }
                                    else TouchResumeCard(entry, modifier, artworkVersion, entry.key in savedKeys) { play(entry.media) }
                                }
                            }
                        }
                    } else LibraryShelf(uiResources.getString(R.string.ui_continue_watching),continuing,resumeWidth,gap,false,artworkVersion,savedKeys,play){expanded=PlayerLibraryFilter.CONTINUING.id}
                }
                if (shortcuts != null && (!phone || !emptyLibrary)) item(key = "library-shortcuts") { LibraryShortcuts(shortcuts) }
                if (visible.isNotEmpty()) {
                    val heading = if(sort==PlayerLibrarySort.MODIFIED&&visible.any {it.modified>0})
                        uiResources.getString(R.string.ui_recently_modified) else uiResources.getString(R.string.ui_your_videos)
                    if (grid) item {
                        LibraryShelf(heading,visible,cardWidth,gap,true,artworkVersion,savedKeys,play) { expanded=PlayerLibraryFilter.ALL.id }
                    } else {
                        item { ShelfHeading(heading) { expanded=PlayerLibraryFilter.ALL.id } }
                        items(visible, key = { it.key }) { LibraryMediaListRow(it, play) }
                    }
                }
                if(grid&&savedFolders.isNotEmpty()&&!television)item {
                    ShelfHeading(uiResources.getString(R.string.ui_your_folders)){folders(null)}
                    LazyRow(horizontalArrangement=Arrangement.spacedBy(gap),contentPadding=PaddingValues(3.dp)) {
                        items(savedFolders,key={it.uri}) {folder->
                            LibraryFolderCard(folder,visible.firstOrNull {sameDocumentTree(it.media.uri,folder.uri)}?.media,
                                Modifier.width(if(maxWidth>=600.dp)(maxWidth-gap*3)/4 else 184.dp),artworkVersion){folders(folder.uri)}
                        }
                    }
                }
                if(grid&&unwatched.isNotEmpty())item {LibraryShelf(uiResources.getString(R.string.ui_unwatched),unwatched,cardWidth,gap,true,artworkVersion,savedKeys,play){expanded=PlayerLibraryFilter.UNWATCHED.id}}
            } else {
                if (shortcuts != null && !searching && query.isBlank() && expanded == null) item { LibraryShortcuts(shortcuts) }
                item {Text(if(searching||query.isNotBlank())uiResources.getString(R.string.ui_search_results) else uiResources.getString(actualFilter.label),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics {heading()})}
                if(grid)items(filtered.chunked(columns),key={row->row.joinToString {it.media.key}}) {row->
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(gap)) {
                        row.forEach {entry->PlayerMediaCard(entry,Modifier.weight(1f),artworkVersion,portrait=true,saved=entry.key in savedKeys){play(entry.media)}}
                        repeat(columns-row.size){Spacer(Modifier.weight(1f))}
                    }
                } else items(filtered,key={it.media.key}) { LibraryMediaListRow(it, play) }
            }
            if(filtered.isEmpty()&&!loading)item {
                if ((phone || tablet || television) && emptyLibrary && !searching && !page.indexUnavailable && error == null) {
                    LibraryWelcome(uiResources.getString(R.string.ui_open_a_file_or_add_a_media_folder_to), addFiles) { folders(null) }
                } else PlayerSection(if(emptyLibrary)uiResources.getString(R.string.ui_your_media_ready_to_play) else uiResources.getString(R.string.ui_no_matching_media)) {
                    Text(if(page.indexUnavailable)uiResources.getString(R.string.ui_the_saved_folder_index_is_unavailable_check_folder_access)
                        else if(emptyLibrary)uiResources.getString(R.string.ui_open_a_file_or_add_a_media_folder_to)
                        else uiResources.getString(R.string.ui_try_another_filename_or_media_filter),color=MaterialTheme.colorScheme.onSurfaceVariant)
                    PlayerAction(uiResources.getString(R.string.ui_media_folders),Icons.Outlined.CreateNewFolder){folders(null)}
                }
            }
            if(offsets.size>1||page.next!=null)item {app.ember.tv.ui.ButtonRow {
                if(offsets.size>1)PlayerAction(uiResources.getString(R.string.ui_previous_page),enabled=!busy){offsets=offsets.dropLast(1)}
                page.next?.let {next->PlayerAction(uiResources.getString(R.string.ui_next_page),enabled=!busy){offsets=offsets+next}}
            }}
            notice?.let {item {PlayerErrorText(it)}}
            error?.let {item {PlayerErrorText(it)}}
        }
    }
}

private data class VerifiedLibraryPage(val snapshot: PlayerLibrarySnapshot, val page: PlayerLibraryPage, val continuing: List<PlayerLibraryMedia>)

@Composable
private fun LibraryMediaListRow(entry: PlayerLibraryMedia, play: (QueueMedia) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        PlayerNavigationRow(entry.media.title,
            if (entry.duration > 0) "${playerMediaTime(entry.position)} / ${playerMediaTime(entry.duration)}" else "",
            Icons.Outlined.Movie, Modifier.weight(1f)) { play(entry.media) }
        LibraryPlaylistAction(entry.media)
    }
}

private val TvPosterInset = 5.dp
internal val TvPosterGap = 10.dp

internal fun Density.tvPosterWidth(width: Dp, fullColumns: Int): Dp {
    val room = width.roundToPx() - TvPosterInset.roundToPx() - TvPosterGap.roundToPx() * fullColumns
    return (room / (fullColumns + .25f)).toInt().coerceAtLeast(1).toDp()
}

private fun sameDocumentTree(media:String,folder:String):Boolean=runCatching {
    val source=Uri.parse(media);val root=Uri.parse(folder)
    source.authority==root.authority && android.provider.DocumentsContract.getTreeDocumentId(source)==android.provider.DocumentsContract.getTreeDocumentId(root)
}.getOrDefault(false)

@Composable
internal fun LibraryShelf(title:String,entries:List<PlayerLibraryMedia>,width:androidx.compose.ui.unit.Dp,gap:androidx.compose.ui.unit.Dp,portrait:Boolean,version:Int,savedKeys:Set<String>,play:(QueueMedia)->Unit,all:()->Unit) {
    val television = LocalPlayerTelevision.current
    Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
        ShelfHeading(title,all)
        LazyRow(horizontalArrangement=Arrangement.spacedBy(gap),
            contentPadding=if(television)PaddingValues(horizontal=TvPosterInset,vertical=6.dp) else PaddingValues(3.dp)) {
            items(entries,key={it.media.key}) {entry->
                PlayerMediaCard(entry,Modifier.width(width),version,portrait,saved=entry.key in savedKeys){play(entry.media)}
            }
        }
    }
}

@Composable
private fun ShelfHeading(title:String,all:()->Unit) {
    val uiResources=androidx.compose.ui.platform.LocalResources.current

    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Text(title,Modifier.weight(1f).semantics {heading()},style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
        if(LocalPlayerTelevision.current)Focusable(all,Modifier.size(36.dp).semantics {contentDescription=uiResources.getString(R.string.ui_see_all ,title)},radius=TvTokens.Shape.Pill,
            container=Color.Transparent,focusedContainer=MaterialTheme.colorScheme.primary,focusedContent=MaterialTheme.colorScheme.onPrimary,outline=false,focusedScale=1f) {
            Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){Icon(Icons.AutoMirrored.Outlined.ArrowForward,null,Modifier.size(20.dp))}
        } else PlayerIconAction(uiResources.getString(R.string.ui_see_all ,title),Icons.AutoMirrored.Outlined.ArrowForward,onClick=all)
    }
}

@Composable
private fun TouchResumeCard(entry: PlayerLibraryMedia, modifier: Modifier, version: Int, saved: Boolean, play: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val playLabel = stringResource(R.string.ui_play_9507b9, entry.media.title)
    var playlist by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Focusable(play, Modifier.fillMaxWidth().semantics { contentDescription = playLabel },
            onLongClick = { playlist = true }, radius = TvTokens.Shape.Large,
            container = scheme.surfaceVariant, card = true) {
            ResumeCardArtwork(entry, version, saved)
        }
        Text(entry.media.title, style = MaterialTheme.typography.titleSmall, maxLines = 2,
            overflow = TextOverflow.Ellipsis)
    }
    if (playlist) PlaylistPicker(LocalContext.current, listOf(entry.media)) { playlist = false }
}

@Composable
private fun TvResumeCard(entry: PlayerLibraryMedia, modifier: Modifier, version: Int, saved: Boolean, play: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val playLabel = stringResource(R.string.ui_play_9507b9, entry.media.title)
    var playlist by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Focusable(
            play,
            Modifier.fillMaxWidth().semantics { contentDescription = playLabel },
            onLongClick = { playlist = true },
            radius = 16,
            container = scheme.surfaceVariant,
            card = true,
            focusedScale = 1.025f,
        ) {
            ResumeCardArtwork(entry, version, saved)
        }
        Text(entry.media.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            "${playerMediaTime(entry.position)} / ${playerMediaTime(entry.duration)}",
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = scheme.onSurfaceVariant, maxLines = 1,
        )
    }
    if (playlist) PlaylistPicker(LocalContext.current, listOf(entry.media)) { playlist = false }
}

@Composable
private fun ResumeCardArtwork(
    entry: PlayerLibraryMedia,
    version: Int,
    saved: Boolean,
) {
    val television = LocalPlayerTelevision.current
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9), contentAlignment = Alignment.Center) {
        PlayerMediaArtwork(entry.media, version, Modifier.fillMaxSize(), showPlaceholderIcon = false)
        Surface(
            shape = CircleShape,
            color = Color.Black.copy(alpha = if (television) .55f else .65f),
            contentColor = Color.White,
            border = if (television) BorderStroke(1.dp, Color.White.copy(alpha = .75f)) else null,
        ) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.PlayArrow, null, Modifier.size(if (television) 26.dp else 24.dp))
            }
        }
        MediaCornerMarks(entry.watched, saved, Modifier.align(Alignment.TopStart))
        MediaProgressStrip(entry.progress, Modifier.align(Alignment.BottomStart), landscape=true)
    }
}

@Composable
internal fun PlayerMediaCard(entry:PlayerLibraryMedia,modifier:Modifier,version:Int,portrait:Boolean=false,saved:Boolean=false,play:()->Unit) {
    val scheme=MaterialTheme.colorScheme
    val television=LocalPlayerTelevision.current
    var previewDuration by remember(entry.key,version){mutableLongStateOf(0L)}
    val duration=entry.duration.takeIf {it>0} ?: previewDuration
    var playlist by remember { mutableStateOf(false) }
    val progress=entry.progress.takeIf {entry.position>0 && entry.duration>0 && !entry.watched}
    if(portrait) {
        BoxWithConstraints(modifier) {
            val titleSize=if(maxWidth<120.dp)12.sp else 13.sp
            Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(if (television) 3.dp else 6.dp)) {
                Focusable(play,Modifier.fillMaxWidth().semantics {contentDescription=entry.media.title},
                    onLongClick={playlist=true},container=scheme.surfaceVariant,card=true) {
                    Box(Modifier.fillMaxWidth().aspectRatio(2f/3).testTag("library-poster")) {
                        PlayerMediaArtwork(entry.media,version,Modifier.fillMaxSize()){previewDuration=it}
                        MediaCornerMarks(entry.watched,saved,Modifier.align(Alignment.TopStart))
                        progress?.let {MediaProgressStrip(it,Modifier.align(Alignment.BottomStart))}
                    }
                }
                Text(entry.media.title,style=MaterialTheme.typography.bodySmall,fontSize=titleSize,color=Fg,
                    maxLines=1,overflow=TextOverflow.Ellipsis)
                // Keep the rows aligned while asynchronous duration metadata loads.
                Text(if(duration>0)playerMediaTime(duration) else "",style=MaterialTheme.typography.bodySmall,
                    fontSize=TvTokens.Type.Caption.sp,color=Mute,maxLines=1)
            }
        }
    } else {
        Focusable(play,modifier,container=scheme.surface,card=true,focusedScale=1.025f) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f/9)) {
                PlayerMediaArtwork(entry.media,version,Modifier.fillMaxSize()){previewDuration=it}
                LibraryPlaylistAction(entry.media,Modifier.align(Alignment.TopStart)
                    .background(scheme.surface.copy(alpha=.9f),RoundedCornerShape(TvTokens.Shape.Panel.dp)))
                MediaCornerMarks(entry.watched,saved,Modifier.align(Alignment.TopEnd))
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent,Color.Black.copy(alpha=.8f))))
                    .padding(start=8.dp,end=8.dp,top=8.dp,bottom=if(progress!=null)12.dp else 8.dp),
                    verticalArrangement=Arrangement.spacedBy(3.dp)) {
                    Text(entry.media.title,style=if(television)MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodySmall,
                        color=Color.White,maxLines=1,overflow=TextOverflow.Ellipsis)
                    if(entry.continuing)Text("${playerMediaTime(entry.position)} / ${playerMediaTime(entry.duration)}",
                        style=MaterialTheme.typography.labelSmall.copy(fontFeatureSettings="tnum"),color=Color.White,maxLines=1)
                }
                progress?.let {MediaProgressStrip(it,Modifier.align(Alignment.BottomStart),landscape=true)}
            }
        }
    }
    if(playlist)PlaylistPicker(LocalContext.current,listOf(entry.media)){playlist=false}
}

@Composable
private fun MediaCornerMarks(watched:Boolean,saved:Boolean,modifier:Modifier=Modifier) {
    if(!watched&&!saved)return
    val scheme=MaterialTheme.colorScheme
    Row(modifier.padding(5.dp),horizontalArrangement=Arrangement.spacedBy(3.dp)) {
        if(watched)MediaCornerMark(Icons.Outlined.Check,Color(0xE6252B32),Color.White,stringResource(R.string.ui_watched))
        if(saved)MediaCornerMark(Icons.Filled.Bookmark,scheme.primary,scheme.onPrimary,stringResource(R.string.player_saved_to_playlist))
    }
}

@Composable
private fun MediaCornerMark(icon:androidx.compose.ui.graphics.vector.ImageVector,fill:Color,ink:Color,label:String) {
    Box(Modifier.size(18.dp).background(fill,CircleShape).semantics {contentDescription=label},contentAlignment=Alignment.Center) {
        Icon(icon,null,Modifier.size(12.dp),tint=ink)
    }
}

@Composable
private fun MediaProgressStrip(progress:Float,modifier:Modifier=Modifier,landscape:Boolean=false) {
    val shape=if(landscape)Modifier.padding(horizontal=8.dp,vertical=6.dp).clip(CircleShape) else Modifier
    Box(modifier.fillMaxWidth().then(shape).height(if(landscape)3.dp else 5.dp)
        .background(if(landscape)Color(0x55FFFFFF) else Color(0x66000000))
        .semantics {progressBarRangeInfo=androidx.compose.ui.semantics.ProgressBarRangeInfo(progress,0f..1f)}) {
        Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
    }
}

@Composable
private fun LibraryFolderCard(folder:DeviceFolder,media:QueueMedia?,modifier:Modifier,version:Int,open:()->Unit) {
    val scheme=MaterialTheme.colorScheme
    Focusable(open,modifier,container=scheme.primaryContainer,focusedContainer=scheme.primaryContainer,card=true,focusedScale=1.025f) {
        Box(Modifier.fillMaxWidth().aspectRatio(2.6f),contentAlignment=Alignment.Center) {
            if(media!=null)PlayerMediaArtwork(media,version,Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(scheme.primaryContainer.copy(alpha=.9f),scheme.surface.copy(alpha=.85f)))))
            Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Folder,null,Modifier.size(24.dp),tint=scheme.onPrimaryContainer)
                Text(folder.name,style=MaterialTheme.typography.titleSmall,color=scheme.onPrimaryContainer,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun PlayerMediaArtwork(media:QueueMedia,version:Int,modifier:Modifier,showPlaceholderIcon:Boolean=true,duration:(Long)->Unit={}) {
    val context=androidx.compose.ui.platform.LocalContext.current
    val networkPreviews=LocalNetworkMediaPreviews.current
    val canUseNetwork by rememberUpdatedState(networkPreviews)
    val privacy by PrivateMedia.state.collectAsState()
    val visible=remember(privacy,media.uri,version){!PrivateMedia.hidden(media.uri)}
    val updateDuration by rememberUpdatedState(duration)
    val preview by produceState(BrowserPreview(),media.uri,media.title,version,visible,networkPreviews) {
        value=BrowserPreview()
        if(visible)value=withContext(Dispatchers.IO) {
            val uri=Uri.parse(media.uri)
            val allowed={!PrivateMedia.hidden(media.uri)}
            when(uri.scheme?.lowercase(java.util.Locale.ROOT)) {
                "content","file" -> {
                    val file=libraryPreviewFile(context,uri,media.title)
                    DeviceThumbnails.preview(context,file,320,allowed)
                }
                "http","https" -> DeviceThumbnails.http(media.uri,media.title){canUseNetwork && allowed()}
                else -> BrowserPreview()
            }
        }
    }
    LaunchedEffect(preview.duration){updateDuration(preview.duration)}
    val bitmap=preview.bitmap.takeIf {visible}
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant),contentAlignment=Alignment.Center) {
        bitmap?.let {Image(it.asImageBitmap(),null,Modifier.fillMaxSize().testTag("library-thumbnail"),contentScale=ContentScale.Crop)}
        if (bitmap == null && showPlaceholderIcon) {
            Icon(Icons.Outlined.Movie,null,Modifier.size(48.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun libraryPreviewFile(context:android.content.Context,uri:Uri,title:String):DeviceFile {
    val resolver=context.contentResolver
    val sizeColumn=android.provider.OpenableColumns.SIZE
    val modifiedColumn=android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED
    var size=-1L
    var modified=0L
    if(uri.scheme=="file") uri.path?.let {path->
        val file=java.io.File(path)
        size=file.length()
        modified=file.lastModified()
    } else runCatching {
        resolver.query(uri,arrayOf(sizeColumn,modifiedColumn),null,null,null)?.use {cursor->
            if(cursor.moveToFirst()) {
                cursor.getColumnIndex(sizeColumn).takeIf {it>=0 && !cursor.isNull(it)}?.let {size=cursor.getLong(it)}
                cursor.getColumnIndex(modifiedColumn).takeIf {it>=0 && !cursor.isNull(it)}?.let {modified=cursor.getLong(it)}
            }
        }
    }
    val mime=runCatching {resolver.getType(uri)}.getOrNull().orEmpty()
    val filename=if(DeviceThumbnails.audio(uri.lastPathSegment.orEmpty()))uri.lastPathSegment ?: title else title
    return DeviceFile(uri,uri,filename,mime,size,modified,0)
}
