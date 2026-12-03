package app.ember.player

import app.ember.tv.R

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.ember.tv.data.Prefs
import app.ember.tv.player.*
import app.ember.tv.ui.*
import kotlinx.coroutines.*

internal enum class PlayerLibraryDestination(@androidx.annotation.StringRes val label:Int,val icon:ImageVector) {
    VIDEOS(PlayerUiLabels.VIDEOS,Icons.Outlined.PlayArrow),FOLDERS(PlayerUiLabels.FOLDERS,Icons.Outlined.Folder),NETWORK(R.string.ui_network,Icons.Outlined.Wifi),
    PLAYLISTS(R.string.ui_playlists,Icons.AutoMirrored.Outlined.ViewList),DOWNLOADS(R.string.ui_downloads,Icons.Outlined.Download),PRIVATE(PlayerUiLabels.PRIVATE_MEDIA,Icons.Outlined.Lock)
}

@Composable
internal fun PlayerLibraryScreen(activity:MediaFilesActivity,version:Int,preparing:Boolean,chooseMoreVideos: (() -> Unit)? = null, openFiles:()->Unit) {
    val uiResources=androidx.compose.ui.platform.LocalResources.current

    val prefs=remember {Prefs(activity)}
    var destinationName by rememberSaveable {mutableStateOf(if(activity.intent.hasExtra("network.account"))"NETWORK" else "VIDEOS")}
    val destination=PlayerLibraryDestination.entries.firstOrNull {it.name==destinationName} ?: PlayerLibraryDestination.VIDEOS
    val television=LocalPlayerTelevision.current
    val viewFocus = remember { FocusRequester() }
    var restoreViewFocus by remember { mutableStateOf(false) }
    var browseMenu by remember { mutableStateOf(false) }
    var viewMenu by rememberSaveable { mutableStateOf(false) }
    var folderUri by rememberSaveable {mutableStateOf<String?>(null)}
    var query by rememberSaveable {mutableStateOf("")}
    var search by rememberSaveable {mutableStateOf(false)}
    fun go(value:PlayerLibraryDestination,restoreFocus:Boolean=false) {
        destinationName=value.name;search=false;query=""
        if (restoreFocus && television) restoreViewFocus = true
    }
    LaunchedEffect(restoreViewFocus) {
        if (restoreViewFocus) {
            withFrameNanos {}
            runCatching { viewFocus.requestFocus() }
            restoreViewFocus = false
        }
    }
    if (television) RestoreToolbarFocus(viewMenu, viewFocus)
    val moreFocus = remember { FocusRequester() }
    var menu by remember {mutableStateOf(false)}
    var stream by remember {mutableStateOf(false)}
    var clearingRecent by remember {mutableStateOf(false)}
    if (television) RestoreToolbarFocus(menu || browseMenu || stream || clearingRecent, moreFocus)
    var notice by remember {mutableStateOf<String?>(null)}
    var localRevision by rememberSaveable {mutableIntStateOf(0)}
    var filesMode by remember { mutableStateOf(prefs.playerLibraryFiles) }
    var grid by remember { mutableStateOf(prefs.playerLibraryGrid) }
    var folderGrid by remember { mutableStateOf(prefs.playerFolderGrid) }
    var folderSort by remember { mutableStateOf(prefs.playerFolderSort) }
    var filter by remember {mutableStateOf(PlayerLibraryFilter.from(prefs.playerLibraryFilter))}
    var sort by remember {mutableStateOf(PlayerLibrarySort.from(prefs.playerLibrarySort))}
    val scope=rememberCoroutineScope()
    val searchFocus=remember {FocusRequester()}
    val background by BackgroundAudioService.nowPlaying.collectAsState()
    val casting by CastPlaybackService.state.collectAsState()
    val stateHolder=androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var opening by remember {mutableStateOf(false)}
    var openingJob by remember {mutableStateOf<Job?>(null)}
    fun settings(){activity.startActivity(Intent(activity,PlayerSettingsActivity::class.java))}
    fun toggleSearch(inFolders: Boolean = false) {
        if (!inFolders) destinationName = PlayerLibraryDestination.VIDEOS.name
        search = !search
        if (!search) query = ""
    }
    fun home() {
        filesMode = false
        prefs.playerLibraryFiles = false
        go(PlayerLibraryDestination.VIDEOS, restoreFocus = true)
    }
    fun play(media:QueueMedia) {
        if(opening||PrivateMedia.hidden(media.uri))return
        opening=true;notice=null
        openingJob=scope.launch {
            try {
                val available = withContext(Dispatchers.IO) {
                    when (activity.library.playbackAvailability(activity, media.uri, MediaLibraryScanner.state.value.revision)) {
                        MediaAvailability.AVAILABLE -> {
                            MediaHistory(activity).add(listOf(media))
                            true
                        }
                        MediaAvailability.MISSING -> {
                            MediaAvailability.discardMissing(activity, setOf(media.uri))
                            MediaLibraryScanner.request(activity, onOpen = true)
                            false
                        }
                        MediaAvailability.UNAVAILABLE -> false
                    }
                }
                ensureActive()
                if (available) MediaFiles.launch(activity, listOf(media))
                else {
                    notice = uiResources.getString(R.string.ui_this_file_is_unavailable_renew_folder_access_or_select)
                    localRevision++
                }
            }catch(e:CancellationException){throw e}
             catch(_:Exception){notice=uiResources.getString(R.string.ui_this_file_is_unavailable_renew_folder_access_or_select)}
            finally {opening=false}
        }
    }
    BackHandler(enabled=opening||search||filesMode||destination!=PlayerLibraryDestination.VIDEOS) {
        if(opening){openingJob?.cancel();opening=false}
        else if(search){search=false;query="";if (television) restoreViewFocus = true}
        else if (destination != PlayerLibraryDestination.VIDEOS) go(PlayerLibraryDestination.VIDEOS, restoreFocus = true)
        else home()
    }
    val tablet = !television && isPlayerTablet()
    val phone = !television && !tablet
    val videos = destination == PlayerLibraryDestination.VIDEOS
    val canOpenFiles = !preparing && !opening
    val title = uiResources.getString(when {
        search && videos -> R.string.ui_search
        videos && filesMode -> R.string.player_library_files_mode
        videos -> R.string.ui_library_home
        television -> destination.label
        else -> R.string.ui_library_files
    })
    val tools: @Composable RowScope.() -> Unit = {
        if (television) {
            if (videos || destination == PlayerLibraryDestination.FOLDERS) {
                LibraryToolbarAction(uiResources.getString(R.string.ui_search_media), Icons.Outlined.Search,
                    Modifier.semantics { selected = search }) { toggleSearch(destination == PlayerLibraryDestination.FOLDERS) }
            }
        } else {
            LibraryToolbarAction(uiResources.getString(if (canOpenFiles) R.string.ui_open_file else R.string.ui_preparing_files),
                Icons.AutoMirrored.Outlined.InsertDriveFile, enabled = canOpenFiles, onClick = openFiles)
        }
        if (videos || destination == PlayerLibraryDestination.FOLDERS) {
            LibraryToolbarAction(uiResources.getString(R.string.player_library_view_sort), Icons.Outlined.Tune,
                Modifier.focusRequester(viewFocus)) { viewMenu = true }
        }
        LibraryToolbarAction(uiResources.getString(R.string.ui_more_options), Icons.Outlined.MoreVert,
            Modifier.focusRequester(moreFocus)) { menu = true }
    }
    val scheme = MaterialTheme.colorScheme
    val backgroundColor = if (television && LocalNight.current && scheme.background != Color.Black) {
        Modifier.background(Brush.linearGradient(listOf(scheme.surface, scheme.background)))
    } else Modifier.background(scheme.background)
    val horizontal = when {
        television -> TvTokens.Space.XL.dp
        tablet -> 20.dp
        else -> 16.dp
    }
    val tvToolbarInset = TvTokens.Space.Page.dp - horizontal
    Scaffold(
        modifier = Modifier.fillMaxSize().then(backgroundColor).safeDrawingPadding().padding(horizontal = horizontal),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (!television) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TouchLibraryDock(
                    modifier = if (tablet) Modifier.widthIn(max = 380.dp) else Modifier,
                    homeSelected = videos && !search,
                    filesSelected = !search && !videos,
                    searchSelected = search,
                    home = ::home,
                    files = {
                        if (destination != PlayerLibraryDestination.FOLDERS) {
                            folderUri = null
                            go(PlayerLibraryDestination.FOLDERS)
                        }
                    },
                    settings = ::settings,
                    search = { toggleSearch() },
                )
            }
        },
    ) { padding ->
        val dockPadding = padding.calculateBottomPadding()
        Column(Modifier.fillMaxSize()) {
            if (television) TvLibraryHeading(title, back = when {
                !videos -> ({ go(PlayerLibraryDestination.VIDEOS, restoreFocus = true) })
                filesMode -> ::home
                else -> null
            }, modifier = Modifier.padding(horizontal = tvToolbarInset), tools = tools)
            else TouchLibraryHeading(title, tools)
            if (!television && !videos) {
                LibraryFilesNavigation(destination, Modifier.padding(bottom = 8.dp)) {
                    folderUri = null
                    go(it)
                }
            }
            if(search) {
                val placeholder = if (videos) R.string.ui_search_videos else R.string.ui_search_this_folder
                Box(Modifier.fillMaxWidth().padding(horizontal = if (television) tvToolbarInset else 0.dp)) {
                    PlayerSearchField(query,{query=it.take(120)},uiResources.getString(placeholder),searchFocus)
                }
                LaunchedEffect(Unit){withFrameNanos {};runCatching {searchFocus.requestFocus()}}
                Spacer(Modifier.height(8.dp))
            }
            Row(Modifier.weight(1f).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                stateHolder.SaveableStateProvider(destination.name) {
                    if(destination==PlayerLibraryDestination.VIDEOS)PlayerVideos(activity,version,query,search,grid,filter,sort,::play,
                        background?.takeUnless {BackgroundAudioService.currentIsPrivate()},casting?.takeIf {it.ready&&it.error==null},notice,
                        {uri->folderUri=uri;go(PlayerLibraryDestination.FOLDERS, restoreFocus=television)},catalogRevision=localRevision,
                        addFiles=openFiles.takeIf { canOpenFiles }, phone=phone, bottomPadding=dockPadding, flatFiles=filesMode,
                        shortcuts={ target -> folderUri=null;go(target, restoreFocus=television) })
                    else if (destination == PlayerLibraryDestination.NETWORK) {
                        NetworkFilesPanel(activity, version, Modifier.weight(1f).fillMaxHeight().padding(bottom = dockPadding))
                    } else Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(androidx.compose.foundation.rememberScrollState())
                        .padding(top=8.dp,bottom=20.dp+dockPadding),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                        when(destination) {
                            PlayerLibraryDestination.FOLDERS -> DeviceFilesPanel(activity, version, folderUri, folderGrid, folderSort,
                                externalSearch = query.takeIf { search }) {
                                var storageTools by rememberSaveable { mutableStateOf(false) }
                                PlayerAction(uiResources.getString(R.string.player_folder_storage_tools),
                                    if (storageTools) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore) {
                                    storageTools = !storageTools
                                }
                                if (storageTools) {
                                    UsbFilesPanel(activity,version)
                                    DirectUsbPanel(activity,version)
                                    PlayerSection(uiResources.getString(R.string.ui_saved_folder_library)) { MediaLibraryPanel(activity,version,showTitle=false) }
                                }
                            }
                            PlayerLibraryDestination.PLAYLISTS->PlaylistsPanel(activity,version+localRevision)
                            PlayerLibraryDestination.DOWNLOADS->DownloadsPanel(activity)
                            PlayerLibraryDestination.PRIVATE->PrivateMediaPanel(activity)
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        if (television && videos) {
            withFrameNanos {}
            runCatching { viewFocus.requestFocus() }
        }
    }
    if (browseMenu) OptionMenu(uiResources.getString(R.string.ui_browse_library),
        PlayerLibraryDestination.entries.map { target ->
            val label = if (target == PlayerLibraryDestination.VIDEOS) R.string.ui_library_home else target.label
            MenuOption(uiResources.getString(label), !search && destination == target, target.icon) {
                folderUri = null
                go(target)
            }
        }, { browseMenu = false })
    if (viewMenu) {
        val mode = when {
            destination == PlayerLibraryDestination.FOLDERS -> LibraryViewMode.FOLDERS
            filesMode -> LibraryViewMode.FILES
            else -> LibraryViewMode.HOME
        }
        PlayerLibraryViewDialog(LibraryViewOptions(mode, grid, folderGrid, sort, folderSort, filter), { viewMenu = false }) { next ->
            grid = next.grid; prefs.playerLibraryGrid = next.grid
            folderGrid = next.folderGrid; prefs.playerFolderGrid = next.folderGrid
            sort = next.sort; prefs.playerLibrarySort = next.sort.id
            folderSort = next.folderSort; prefs.playerFolderSort = next.folderSort
            filter = next.filter; prefs.playerLibraryFilter = next.filter.id
            if (next.mode == LibraryViewMode.FOLDERS) {
                if (destination != PlayerLibraryDestination.FOLDERS) {
                    folderUri = null
                    go(PlayerLibraryDestination.FOLDERS)
                }
            } else {
                filesMode = next.mode == LibraryViewMode.FILES
                prefs.playerLibraryFiles = filesMode
                if (!videos) go(PlayerLibraryDestination.VIDEOS)
            }
            viewMenu = false
        }
    }
    if (menu) {
        val options = buildList {
            if (television && canOpenFiles) {
                add(MenuOption(uiResources.getString(R.string.ui_open_file), icon = Icons.AutoMirrored.Outlined.InsertDriveFile, onPick = openFiles))
            }
            if (television) add(MenuOption(uiResources.getString(R.string.ui_browse_library), icon = Icons.Outlined.FolderOpen) { browseMenu = true })
            if (television) add(MenuOption(uiResources.getString(R.string.ui_settings), icon = Icons.Outlined.Settings, onPick = ::settings))
            chooseMoreVideos?.let {
                add(MenuOption(uiResources.getString(R.string.player_folder_choose_more_videos), icon = Icons.Outlined.VideoLibrary, onPick = it))
            }
            add(MenuOption(uiResources.getString(R.string.ui_open_stream_url), icon = Icons.Outlined.Link) { stream = true })
            add(MenuOption(uiResources.getString(R.string.ui_refresh_library_view), icon = Icons.Outlined.Refresh) {
                MediaLibraryScanner.request(activity, onOpen = true)
                localRevision++
            })
            add(MenuOption(uiResources.getString(R.string.ui_clear_recent_media), icon = Icons.Outlined.History) { clearingRecent = true })
        }
        OptionMenu(uiResources.getString(R.string.ui_more_options), options) { menu = false }
    }
    if(clearingRecent)PlayerConfirmationDialog(uiResources.getString(R.string.ui_clear_recent_media_6abe06),uiResources.getString(R.string.ui_clear_the_recent_media_list_resume_positions_playlists_and),uiResources.getString(R.string.ui_clear_recent_media),{clearingRecent=false}) {
        clearingRecent=false
        scope.launch {val ok=withContext(Dispatchers.IO){MediaHistory(activity).clear()};if(ok)localRevision++ else notice=uiResources.getString(R.string.ui_could_not_clear_saved_history)}
    }
    if(stream)PlayerStreamDialog(activity,{stream=false}){notice=it}
}

@Composable
internal fun LibraryFilesNavigation(destination:PlayerLibraryDestination,modifier:Modifier=Modifier,go:(PlayerLibraryDestination)->Unit) {
    val resources=androidx.compose.ui.platform.LocalResources.current
    var expanded by remember {mutableStateOf(false)}
    Box(modifier) {
        LibraryUtility(resources.getString(destination.label),destination.icon){expanded=true}
        DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}) {
            for(section in PlayerLibraryDestination.entries) {
                if(section==PlayerLibraryDestination.VIDEOS)continue
                DropdownMenuItem(
                    text={Text(resources.getString(section.label))},
                    leadingIcon={Icon(section.icon,null)},
                    modifier=Modifier.semantics {selected=section==destination},
                    onClick={
                        expanded=false
                        if(section!=destination)go(section)
                    }
                )
            }
        }
    }
}

@Composable
internal fun LibraryUtility(label:String,icon:ImageVector,modifier:Modifier=Modifier,expanded:Boolean=false,click:()->Unit) {
    val scheme=MaterialTheme.colorScheme
    Focusable(click,modifier.heightIn(min=48.dp),radius=TvTokens.Shape.Control,container=scheme.surfaceVariant.copy(alpha=.65f),
        focusedContainer=scheme.primary,focusedContent=scheme.onPrimary,outline=false,focusedScale=1f) {
        Row((if(expanded)Modifier.fillMaxWidth() else Modifier).padding(horizontal=12.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            if(LocalPlayerTelevision.current)Icon(icon,null,Modifier.size(18.dp))
            Text(label,Modifier.weight(1f,fill=expanded),style=MaterialTheme.typography.labelLarge,maxLines=if(expanded)2 else 1,overflow=TextOverflow.Ellipsis)
            Icon(Icons.Outlined.ExpandMore,null,Modifier.size(16.dp))
        }
    }
}

@Composable
private fun PlayerStreamDialog(activity:MediaFilesActivity,close:()->Unit,notice:(String)->Unit) {
    val uiResources=androidx.compose.ui.platform.LocalResources.current

    var url by rememberSaveable {mutableStateOf("")};var error by remember {mutableStateOf<String?>(null)};var busy by remember {mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    TvDialog({if(!busy)close()},width=560.dp,resizeForKeyboard=true,scrollContent=true) {
        DialogHeading(uiResources.getString(R.string.ui_open_stream_url))
        TvTextField(url,{url=it.take(16384)},Modifier.fillMaxWidth(),placeholder=uiResources.getString(R.string.ui_https_or_rtsp),keyboardType=androidx.compose.ui.text.input.KeyboardType.Uri)
        error?.let {PlayerErrorText(it)}
        ButtonRow {
            PlayerAction(if(busy)uiResources.getString(R.string.ui_opening) else uiResources.getString(R.string.ui_play),Icons.Outlined.PlayArrow,primary=true,enabled=!busy) {
                val value=url.trim()
                if(!ExternalMedia.allowed(value)||value.startsWith("content:",true))error=uiResources.getString(R.string.ui_enter_a_supported_network_stream_url)
                else {busy=true;scope.launch {
                    try {
                        val name=runCatching {java.net.URI(value).path?.substringAfterLast('/')?.takeIf(String::isNotBlank)?.take(120)}.getOrNull() ?: uiResources.getString(R.string.ui_stream)
                        val queue=listOf(QueueMedia(value,name));withContext(Dispatchers.IO){MediaHistory(activity).add(queue)}
                        MediaFiles.launch(activity,queue);close()
                    } catch(e:CancellationException){throw e}
                      catch(_:Exception){error=uiResources.getString(R.string.ui_could_not_open_this_stream)}
                    finally {busy=false}
                }}
            }
            PlayerAction(uiResources.getString(R.string.ui_cancel),enabled=!busy,onClick=close)
        }
    }
}
