package app.ember.tv.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import app.ember.tv.ui.TvTokens

import androidx.compose.ui.res.stringResource
import app.ember.tv.R
import app.ember.tv.ui.isEmberX
import app.ember.tv.ui.EmberXColors
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import app.ember.tv.ui.navigationGlass
import app.ember.tv.ui.Focusable
import app.ember.tv.ui.Wash
import app.ember.tv.ui.PillColor
import app.ember.tv.ui.OnPillColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import java.util.Locale

/**
 * State of the advanced player controls (Settings > Player > Player look: Advanced). Kept up to
 * date by PlayerActivity; read by [AdvancedControls].
 */
class ControlsState(private val navigationChanged:()->Unit={}) {
    var fileQueueLabel by mutableStateOf<String?>(null)
    var fileQueueNext by mutableStateOf(false)
    var localUri by mutableStateOf<String?>(null)
    internal var streamThumbs by mutableStateOf<StreamSeekThumbs?>(null)
    private var visibleState by mutableStateOf(false)
    var visible:Boolean
        get()=visibleState
        set(value){visibleState=value;navigationChanged()}
    var playing by mutableStateOf(false)
    var buffering by mutableStateOf(false)
    var playbackSpeed by mutableFloatStateOf(1f)
    /** Control to restore after closing a modal player menu. */
    var returnControl by mutableStateOf<String?>(null)
    var overlayHeightDp by mutableFloatStateOf(140f)
    var position by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)
    var buffered by mutableLongStateOf(0L)
    var title by mutableStateOf("")
    var details by mutableStateOf<PlayerDetails?>(null)
    var seasonEpisode by mutableStateOf<String?>(null)
    /** Which side sheet is open: null, "info", "audio", "episodes". */
    private var sheetState by mutableStateOf<String?>(null)
    var sheet:String?
        get()=sheetState
        set(value){sheetState=value;navigationChanged()}
    var audioTracks by mutableStateOf<List<Pair<String, Boolean>>>(emptyList())
    /** Changes whenever the controls are shown again, so focus returns to Play. */
    var shownAt by mutableLongStateOf(0L)
    var seekPreview by mutableFloatStateOf(-1f)
    /** Subtitle choices for the Subtitles sheet: label and whether it is the one in use. */
    var subtitleOptions by mutableStateOf<List<Pair<String, Boolean>>>(emptyList())
    /** Current subtitle timing shift, in ms. */
    var subtitleShift by mutableLongStateOf(0L)
    /** "Skip intro" / "Skip recap" / "Skip credits" while one is on screen, else null. */
    var skipLabel by mutableStateOf<String?>(null)
    /** Open menu: null, "quick" (the small menu) or "options" (the full page with tabs). */
    private var menuState by mutableStateOf<String?>(null)
    var menu:String?
        get()=menuState
        set(value){menuState=value;navigationChanged()}
    /** Tab of the options page: "video", "audio", "subtitles". */
    var menuTab by mutableStateOf("playback")
    /** Title of the option whose choices are open, or null for the list. */
    var menuRow by mutableStateOf<String?>(null)
    /** Row to focus in a menu: "" the first, a row's title, or null to leave focus where it is. */
    var menuFocus by mutableStateOf<String?>("")
    internal fun closeMenuSession() {
        menu=null
        menuRow=null
        menuFocus=""
        menuTab="playback"
    }
    /** Bumped whenever an option's value may have changed, so menus read them again. */
    var optionsTick by mutableIntStateOf(0)
    /** Playback stats (HUD): label and value lines; empty when off. */
    internal var stats by mutableStateOf<List<StatsRow>>(emptyList())
    /** The accent colour (Settings > Appearance), for the progress bar and the menus. */
    var accent by mutableStateOf(Color(0xFFFF7A2F))
    /** Settings > Player > Player interface (PlayerInterfaces), for the layouts sharing these controls. */
    var design by mutableStateOf(PlayerInterfaces.EMBER)
    /** Seek thumbnails from Plex or Jellyfin, when the server has them. */
}

/** What the buttons do; PlayerActivity provides them. */
class ControlsActions(
    val playPause: () -> Unit,
    val seekBy: (Long) -> Unit,
    val skip: () -> Unit,
    /** Opens a menu: "quick", or "options" on a tab ("video", "audio", "subtitles"). */
    val openMenu: (String, String?) -> Unit,
    /** The rows of a menu: "quick", "video", "audio" or "subtitles". */
    val options: (String) -> List<OptionRow>,
    val next: () -> Unit,
    /** Any key on the controls: keeps them from hiding. */
    val touched: () -> Unit,
    val queue: () -> Unit = {},
    val close: () -> Unit = {},
    /** Quick choices outside the menus: an index into [ControlsState.audioTracks] / [ControlsState.subtitleOptions]. */
    val pickAudio: (Int) -> Unit = {},
    val pickSubtitle: (Int) -> Unit = {},
    val seekStep: () -> Long = {10_000L},
)

private val Scrim = Color(0xCC000000)
internal val Soft = Color(0xFFB9BDC4)
internal val PillFocus:Color
    @Composable get()=app.ember.tv.ui.PillColor

@Composable
fun AdvancedControls(s: ControlsState, a: ControlsActions) {
    androidx.compose.runtime.CompositionLocalProvider(LocalPlayerAccent provides s.accent) {
    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        StatsHud(s)
        // Hidden under a menu, which sits in the same corner.
        if (s.menu == null && s.sheet == null) SkipPill(s, a)
        if(isEmberX)EmberXControls(s,a) else if(s.design==PlayerInterfaces.STREAMING)StreamingControls(s,a) else PlaybackOverlay(s,a)
        when (s.menu) {
            "quick" -> QuickMenu(s, a)
            "options" -> OptionsPage(s, a)
        }
    }
    }
}

/** The accent colour inside the player's controls and menus. */
internal val LocalPlayerAccent = androidx.compose.runtime.staticCompositionLocalOf { Color(0xFFFF7A2F) }

/** "Skip intro" pill, bottom right; shown with or without the controls. OK skips. */
@Composable
private fun SkipPill(s: ControlsState, a: ControlsActions) {
    val label = s.skipLabel ?: return
    var focused by remember { mutableStateOf(false) }
    val bottom = if (!s.visible)56.dp else if(s.design in listOf(PlayerInterfaces.GLASS,PlayerInterfaces.EMBER))s.overlayHeightDp.dp+30.dp else 190.dp
    Box(Modifier.fillMaxSize().padding(end = 56.dp, bottom = bottom), contentAlignment = Alignment.BottomEnd) {
        Box(
            Modifier.clip(RoundedCornerShape(50))
                .background(if (focused) PillFocus else Color(0xCC1D1E22))
                .border(1.dp, Color(0x66FFFFFF), RoundedCornerShape(50))
                .onFocusChanged { focused = it.isFocused }
                .onKeyEvent { e ->
                    val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                    if (ok && e.type == KeyEventType.KeyUp) a.skip()
                    ok
                }
                .focusable()
                .padding(horizontal = 26.dp, vertical = 12.dp),
        ) {
            Text(label, style=androidx.tv.material3.MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = if (focused) Color(0xFF1F1F1F) else Color.White)
        }
    }
}

internal fun time(ms: Long): String {
    val t = (ms / 1000).coerceAtLeast(0)
    val h = t / 3600
    val m = (t % 3600) / 60
    val sec = t % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec) else String.format(Locale.US, "%d:%02d", m, sec)
}

/** A round icon button: outlined, filled white with a dark icon when focused. */
@Suppress("ModifierParameter") // big is the common option; modifier is always passed by name.
@Composable
private fun IconButton(icon: ImageVector, label: String, big: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val size = if(big && isEmberX)56.dp else if (big) 48.dp else 40.dp
    Focusable(onClick=onClick,modifier=modifier.size(size).onFocusChanged {focused=it.isFocused},
        radius=TvTokens.Shape.Pill,container=Wash,focusedContainer=PillColor,focusedContent=OnPillColor,outline=false,focusedScale=TvTokens.Focus.Round) {
        // Focused: the white focus fill shows as designed; the glass returns when focus leaves (#39).
        Box(Modifier.fillMaxSize().navigationGlass(CircleShape,focused=focused),contentAlignment=Alignment.Center) {
            Image(icon,contentDescription=label,colorFilter=ColorFilter.tint(if(focused)OnPillColor else Color.White),modifier=Modifier.size(if(big)26.dp else 21.dp))
        }
    }
}

/** The progress bar. Focused, Left and Right move a preview point; OK jumps there. */
@Composable
internal fun SeekBar(s: ControlsState, a: ControlsActions, modifier:Modifier=Modifier, cinematic:Boolean=false) {
    var focused by remember { mutableStateOf(false) }
    val dur = s.duration.coerceAtLeast(1)
    val played = if (s.seekPreview >= 0f) s.seekPreview else s.position.toFloat() / dur
    Box(
        modifier.fillMaxWidth().height(if(cinematic)24.dp else 18.dp)
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) s.seekPreview = -1f
            }
            .onKeyEvent { e ->
                if(cinematic && s.duration<=0)return@onKeyEvent false
                if (e.type != KeyEventType.KeyDown) {
                    if (e.type == KeyEventType.KeyUp && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter) && !e.nativeKeyEvent.isCanceled && s.seekPreview >= 0f) {
                        a.seekBy((s.seekPreview * dur).toLong() - s.position)
                        s.seekPreview = -1f
                        return@onKeyEvent true
                    }
                    return@onKeyEvent false
                }
                val step = when {
                    e.nativeKeyEvent.repeatCount > 20 -> 120_000L
                    e.nativeKeyEvent.repeatCount > 6 -> 30_000L
                    else -> 10_000L
                }
                when (e.key) {
                    Key.DirectionLeft, Key.DirectionRight -> {
                        val base = if (s.seekPreview >= 0f) s.seekPreview * dur else s.position.toFloat()
                        val delta = if (e.key == Key.DirectionRight) step else -step
                        s.seekPreview = ((base + delta) / dur).coerceIn(0f, 1f)
                        true
                    }
                    else -> false
                }
            }
            .focusable(enabled=!cinematic || s.duration>0)
            .pointerInput(s.duration) {
                detectTapGestures { point ->
                    if (s.duration > 0 && size.width > 0) {
                        a.touched()
                        a.seekBy((point.x / size.width).coerceIn(0f, 1f).times(s.duration).toLong() - s.position)
                    }
                }
            }
            .pointerInput(s.duration) {
                detectHorizontalDragGestures(
                    onDragStart = { point -> if (s.duration > 0 && size.width > 0) { a.touched(); s.seekPreview = (point.x / size.width).coerceIn(0f, 1f) } },
                    onHorizontalDrag = { change, _ ->
                        if (s.duration > 0 && size.width > 0) { change.consume(); a.touched(); s.seekPreview = (change.position.x / size.width).coerceIn(0f, 1f) }
                    },
                    onDragEnd = {
                        if (s.duration > 0 && s.seekPreview >= 0) a.seekBy((s.seekPreview * s.duration).toLong() - s.position)
                        s.seekPreview = -1f
                    },
                    onDragCancel = { s.seekPreview = -1f },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        if(cinematic) {
            CinematicTimeline(played,(s.buffered.toFloat()/dur).coerceIn(0f,1f),focused,s.accent)
            return@Box
        }
        val h = if (focused) 6.dp else 4.dp
        Box(Modifier.fillMaxWidth().height(h).clip(RoundedCornerShape(50)).background(Color(0x40FFFFFF)))
        Box(Modifier.fillMaxWidth((s.buffered.toFloat() / dur).coerceIn(0f, 1f)).height(h).clip(RoundedCornerShape(50)).background(Color(0x66FFFFFF)))
        Box(Modifier.fillMaxWidth(played.coerceIn(0f, 1f)).height(h).clip(RoundedCornerShape(50)).background(s.accent))
        if (focused) {
            Row(Modifier.fillMaxWidth(played.coerceIn(0.001f, 1f)), horizontalArrangement = Arrangement.End) {
                Box(Modifier.size(16.dp).clip(CircleShape).background(s.accent).border(2.dp, Color.White, CircleShape))
            }
        }
    }
}

/** Synopsis on the left, cast and crew on the right (with photos), as on the reference player. */
@Composable
internal fun InfoPanel(d: PlayerDetails) {
    Row(Modifier.fillMaxSize().padding(start = 56.dp, end = 56.dp, top = 120.dp, bottom = 190.dp), horizontalArrangement = Arrangement.spacedBy(48.dp)) {
        Column(Modifier.weight(1f)) {
            if (!d.synopsis.isNullOrBlank()) {
                Text(stringResource(R.string.ui_synopsis), style=androidx.tv.material3.MaterialTheme.typography.bodySmall, color = Soft, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                Text(d.synopsis, style=androidx.tv.material3.MaterialTheme.typography.bodyLarge, color = Color.White, maxLines = 7, overflow = TextOverflow.Ellipsis)
            }
        }
        if (d.cast.isNotEmpty()) {
            Column(Modifier.width(260.dp).fillMaxHeight()) {
                Text(stringResource(R.string.ui_cast_crew_2), style=androidx.tv.material3.MaterialTheme.typography.bodySmall, color = Soft, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(d.cast) { p ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF3A3B40)), contentAlignment = Alignment.Center) {
                                Text(p.name.take(1), style=androidx.tv.material3.MaterialTheme.typography.bodyLarge, color = Color.White)
                                if (!p.photo.isNullOrBlank()) AsyncImage(model = p.photo, contentDescription = p.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            }
                            Column {
                                Text(p.name, style=androidx.tv.material3.MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
                                p.role?.takeIf { it.isNotBlank() }?.let { Text(it, style=androidx.tv.material3.MaterialTheme.typography.bodySmall, color = Soft, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A panel on the right for choosing a sound track or an episode. */
@Composable
internal fun SideSheet(title: String, start: Int = 0, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
        Column(
            Modifier.padding(18.dp).width(300.dp).fillMaxHeight(.72f).clip(RoundedCornerShape(24.dp)).background(Color(0xF21D1E22)).padding(vertical = 10.dp),
        ) {
            Text(title, style=androidx.tv.material3.MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.padding(start = 24.dp, bottom = 10.dp))
            // Opens scrolled near [start], so the row that takes focus is already on screen.
            LazyColumn(state = androidx.compose.foundation.lazy.rememberLazyListState((start - 3).coerceAtLeast(0)), content = content)
        }
    }
}

@Composable
internal fun SheetRow(label: String, first: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val fr = remember { FocusRequester() }
    if (first) LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    Box(
        Modifier.focusRequester(fr).fillMaxWidth().padding(horizontal = 10.dp).clip(RoundedCornerShape(14.dp))
            .background(if (focused) PillFocus else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e ->
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (ok && e.type == KeyEventType.KeyUp) onClick()
                ok
            }
            .focusable()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Text(label, style=androidx.tv.material3.MaterialTheme.typography.bodySmall, color = if (focused) Color(0xFF1F1F1F) else Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Cinema transport matches the TV reference while keeping all existing player actions/engines. */
@Composable
private fun EmberXControls(s:ControlsState,a:ControlsActions) {
    val uiResources=androidx.compose.ui.platform.LocalResources.current

    AnimatedVisibility(s.visible,enter=fadeIn(),exit=fadeOut()) {
        val play=remember {FocusRequester()}
        LaunchedEffect(s.shownAt){runCatching {play.requestFocus()}}
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha=.88f),.22f to Color.Transparent,.70f to Color.Transparent,1f to Color.Black.copy(alpha=.96f)))
            .onKeyEvent {a.touched();false}) {
            Row(Modifier.fillMaxWidth().padding(horizontal=32.dp,vertical=24.dp),horizontalArrangement=Arrangement.spacedBy(16.dp),verticalAlignment=Alignment.CenterVertically) {
                IconButton(Icons.AutoMirrored.Outlined.ArrowBack,uiResources.getString(R.string.ui_back),onClick=a.close)
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                    Text(s.details?.name ?: s.title,style=androidx.tv.material3.MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold,color=Color.White,maxLines=1,overflow=TextOverflow.Ellipsis)
                    val episode=listOfNotNull(s.seasonEpisode,s.details?.episodeTitle).joinToString(" · ")
                    if(episode.isNotBlank())Text(episode,color=EmberXColors.Secondary,style=androidx.tv.material3.MaterialTheme.typography.bodyMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
                }
                IconButton(Icons.Outlined.Info,uiResources.getString(R.string.ui_details)){s.sheet=if(s.sheet=="info")null else "info"}
            }
            Row(Modifier.align(Alignment.Center),horizontalArrangement=Arrangement.spacedBy(28.dp),verticalAlignment=Alignment.CenterVertically) {
                IconButton(Icons.Outlined.Replay,uiResources.getQuantityString(R.plurals.ui_seek_backward_seconds,(a.seekStep()/1000).toInt(),a.seekStep()/1000)){a.seekBy(-a.seekStep())}
                IconButton(if(s.playing)Icons.Outlined.Pause else Icons.Outlined.PlayArrow,if(s.playing)uiResources.getString(R.string.ui_pause) else uiResources.getString(R.string.ui_play),big=true,
                    modifier=Modifier.focusRequester(play),onClick=a.playPause)
                IconButton(Icons.Outlined.FastForward,uiResources.getQuantityString(R.plurals.ui_seek_forward_seconds,(a.seekStep()/1000).toInt(),a.seekStep()/1000)){a.seekBy(a.seekStep())}
            }
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal=32.dp,vertical=18.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                if(s.seekPreview>=0f && s.duration>0) {
                    SeekPreviewFrame(s, (s.seekPreview * s.duration).toLong())
                }
                SeekBar(s,a)
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    Text(time(if(s.seekPreview>=0f)(s.seekPreview*s.duration).toLong() else s.position)+"  ·  "+time(s.duration),
                        style=androidx.tv.material3.MaterialTheme.typography.bodySmall.copy(fontFeatureSettings="tnum"),color=Color.White,fontWeight=FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    if(s.fileQueueNext)IconButton(Icons.Outlined.SkipNext,if(s.fileQueueLabel!=null)uiResources.getString(R.string.ui_next_file) else uiResources.getString(R.string.ui_next_episode),onClick=a.next)
                    if(s.fileQueueLabel!=null)IconButton(Icons.AutoMirrored.Outlined.FormatListBulleted,uiResources.getString(R.string.ui_queue),onClick=a.queue)
                    TrackButtons(s)
                    IconButton(Icons.Outlined.Settings,uiResources.getString(R.string.ui_player_settings)){a.openMenu("quick",null)}
                }
            }
            if(s.sheet=="info")s.details?.let {InfoPanel(it)}

            TrackSheet(s,a)
        }
    }
}

internal const val SOUND_SHEET = "sound"
internal const val SUBTITLE_SHEET = "subtitles"

/**
 * Subtitles and Sound open a short list on the right instead of the full Options page: the current
 * choice is ticked and focused, picking applies it and closes the list, and Back closes it. Focus
 * returns to the button that opened it. The last line opens the full settings for that tab.
 */
@Composable
private fun TrackButtons(s: ControlsState) {
    val uiResources=androidx.compose.ui.platform.LocalResources.current

    val subtitles = remember { FocusRequester() }
    val sound = remember { FocusRequester() }
    var last by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(s.sheet) {
        val closed = last
        last = s.sheet
        if (s.sheet == null && s.menu == null) runCatching { when (closed) { SUBTITLE_SHEET -> subtitles.requestFocus(); SOUND_SHEET -> sound.requestFocus() } }
    }
    IconButton(Icons.Outlined.Subtitles, uiResources.getString(R.string.ui_subtitles), modifier = Modifier.focusRequester(subtitles)) { s.sheet = if (s.sheet == SUBTITLE_SHEET) null else SUBTITLE_SHEET }
    IconButton(Icons.AutoMirrored.Outlined.VolumeUp, uiResources.getString(R.string.ui_sound), modifier = Modifier.focusRequester(sound)) { s.sheet = if (s.sheet == SOUND_SHEET) null else SOUND_SHEET }
}

@Composable
private fun TrackSheet(s: ControlsState, a: ControlsActions) {
    val uiResources=androidx.compose.ui.platform.LocalResources.current

    when (s.sheet) {
        SOUND_SHEET -> {
            val tracks = s.audioTracks
            val on = tracks.indexOfFirst { it.second }.coerceAtLeast(0)
            SideSheet(uiResources.getString(R.string.ui_sound), start = on) {
                if (tracks.isEmpty()) item("none") { SheetRow(uiResources.getString(R.string.ui_no_other_sound_tracks), first = true) { s.sheet = null } }
                itemsIndexed(tracks, key = { i, t -> "a$i:${t.first}" }) { i, (label, chosen) ->
                    SheetRow(tick(label, chosen), first = i == on) { s.sheet = null; if (!chosen) a.pickAudio(i) }
                }
                item("more") { SheetRow(uiResources.getString(R.string.ui_sound_settings)) { s.sheet = null; a.openMenu("options", "audio") } }
            }
        }
        SUBTITLE_SHEET -> {
            val options = s.subtitleOptions
            val on = options.indexOfFirst { it.second }.coerceAtLeast(0)
            SideSheet(uiResources.getString(R.string.ui_subtitles), start = on) {
                itemsIndexed(options, key = { i, t -> "s$i:${t.first}" }) { i, (label, chosen) ->
                    SheetRow(tick(if (i == 0) uiResources.getString(R.string.ui_off) else label, chosen), first = i == on) { s.sheet = null; if (!chosen) a.pickSubtitle(i) }
                }
                item("more") { SheetRow(uiResources.getString(R.string.ui_subtitle_settings_fdfc57), first = options.isEmpty()) { s.sheet = null; a.openMenu("options", "subtitles") } }
            }
        }
    }
}

private fun tick(label: String, chosen: Boolean) = if (chosen) "✓  $label" else "     $label"
