package app.ember.tv.player

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.ember.tv.R
import app.ember.tv.ui.*
import java.util.Date

private val Ivory=Color(0xFFF8F3ED)
private val Coal=Color(0xFF101012)
private val ControlIds=listOf("back","rewind","play","forward","next","audio","subtitles","episodes","queue","settings","info")

/** Saved Basic/Modern choices share transport behavior; only their presentation differs. */
@Composable
internal fun PlaybackOverlay(s:ControlsState,a:ControlsActions) {
    val uiResources=androidx.compose.ui.platform.LocalResources.current

    val glass=s.design!=PlayerInterfaces.EMBER
    val render=LocalRenderOptions.current
    val motion=render.animationMillis(TvTokens.Motion.Panel,LocalReduceMotion.current)
    AnimatedVisibility(s.visible,enter=fadeIn(tween(motion)),exit=fadeOut(tween(motion))) {
        val requesters=remember {ControlIds.associateWith {FocusRequester()}}
        val modal=s.sheet!=null || s.menu!=null
        LaunchedEffect(s.shownAt,s.sheet,s.menu) {
            if(!modal) {
                val target=s.returnControl ?: "play"
                withFrameNanos {}
                val restored=runCatching {requesters[target]?.requestFocus()}.getOrNull()==true
                val fallback=if(restored)false else runCatching {requesters.getValue("play").requestFocus()}.getOrDefault(false)
                if(restored || fallback)s.returnControl=null
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().testTag(if(glass)"player_glass" else "player_cinema")
            .onPreviewKeyEvent {a.touched();false}) {
            val density=LocalDensity.current
            val narrow=maxWidth<680.dp || density.fontScale>1.3f
            val inset=if(maxWidth<680.dp)20.dp else 32.dp
            val button=if(maxHeight<420.dp)36.dp else 40.dp
            val palette=androidx.tv.material3.MaterialTheme.colorScheme
            var dockHeight by remember {mutableStateOf(140.dp)}
            fun rememberOrigin(id:String) {s.returnControl=id}
            @Composable fun control(id:String,icon:ImageVector,label:String,enabled:Boolean=true,large:Boolean=false,action:()->Unit) {
                PlaybackControl(icon,label,glass,modifier=Modifier.focusRequester(requesters.getValue(id))
                    .focusProperties {canFocus=!modal}.testTag("player_$id"),enabled=enabled,
                    size=if(large)button+4.dp else button,onClick=action)
            }
            if(!glass)Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(.34f)
                .background(Brush.verticalGradient(listOf(Color.Transparent,Coal.copy(alpha=.84f)))))
            Row(
                Modifier.fillMaxWidth().padding(horizontal=inset,vertical=20.dp),
                verticalAlignment=Alignment.CenterVertically,
            ) {
                control("back",Icons.AutoMirrored.Outlined.ArrowBack,stringResource(R.string.player_back),action=a.close)
                if(!glass) {
                    Spacer(Modifier.weight(1f))
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        app.ember.player.PlayerBrandMark(22.dp)
                        Image(painterResource(R.drawable.ic_ember_wordmark),stringResource(R.string.ui_ember_player),
                            Modifier.height(10.dp),colorFilter=ColorFilter.tint(Ivory))
                    }
                }
            }
            val dock=Modifier.align(Alignment.BottomCenter).padding(start=inset,end=inset,bottom=20.dp)
                .fillMaxWidth().onSizeChanged {dockHeight=with(density){it.height.toDp()};s.overlayHeightDp=dockHeight.value}
            val material=if(glass)Modifier.clip(RoundedCornerShape(TvTokens.Shape.NativePill.dp))
                .background(Brush.verticalGradient(listOf(palette.surfaceVariant.copy(alpha=.80f),palette.surface.copy(alpha=.94f))))
                .border(.7.dp,palette.border,RoundedCornerShape(TvTokens.Shape.NativePill.dp)) else Modifier
            val typography=androidx.tv.material3.MaterialTheme.typography
            val titleStyle=if(glass)typography.titleMedium else typography.titleMedium.copy(fontSize=18.sp)
            val detailStyle=if(glass)typography.bodySmall else typography.bodySmall.copy(fontSize=12.sp)
            Column(dock.then(material).padding(horizontal=if(glass)18.dp else 0.dp,vertical=if(glass)12.dp else 0.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
                        Text(s.details?.name ?: s.title,color=Ivory,style=titleStyle,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
                        val episode=listOfNotNull(s.seasonEpisode,s.details?.episodeTitle).filter(String::isNotBlank).joinToString(" · ")
                        if(episode.isNotEmpty())Text(episode,color=Soft,style=detailStyle,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                    if(s.buffering)Text(stringResource(R.string.pl_buffering),color=Ivory,style=detailStyle)
                    else if(!narrow)PlaybackEndTime(s)
                }
                val positionLabel=stringResource(R.string.player_position)
                SeekBar(s,a,cinematic=true,modifier=Modifier.testTag("player_timeline").focusProperties {canFocus=!modal && s.duration>0}
                    .semantics {
                        contentDescription=positionLabel
                        if(s.duration>0) {
                            progressBarRangeInfo=ProgressBarRangeInfo((s.position.toFloat()/s.duration).coerceIn(0f,1f),0f..1f)
                            setProgress {fraction->
                                if(!fraction.isFinite())false else {a.seekBy((fraction.coerceIn(0f,1f)*s.duration).toLong()-s.position);true}
                            }
                        }
                    })
                Row(Modifier.fillMaxWidth()) {
                    Text(time(if(s.seekPreview>=0f)(s.seekPreview*s.duration).toLong() else s.position),color=Soft,style=detailStyle.copy(fontFeatureSettings="tnum"))
                    Spacer(Modifier.weight(1f))
                    Text(if(s.duration>0)time(s.duration) else "—:—",color=Soft,style=detailStyle.copy(fontFeatureSettings="tnum"))
                }
                @Composable fun transport() {
                    Row(horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
                        control("rewind",Icons.Outlined.Replay,uiResources.getQuantityString(R.plurals.ui_seek_backward_seconds,(a.seekStep()/1000).toInt(),a.seekStep()/1000),enabled=s.duration>0){a.seekBy(-a.seekStep())}
                        control("play",if(s.playing)Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            stringResource(if(s.playing)R.string.player_pause else R.string.player_play),large=true,action=a.playPause)
                        control("forward",Icons.Outlined.FastForward,uiResources.getQuantityString(R.plurals.ui_seek_forward_seconds,(a.seekStep()/1000).toInt(),a.seekStep()/1000),enabled=s.duration>0){a.seekBy(a.seekStep())}
                        if(s.fileQueueNext)control("next",Icons.Outlined.SkipNext,
                            stringResource(if(s.fileQueueLabel!=null)R.string.player_next_file else R.string.ui_next_episode),action=a.next)
                    }
                }
                @Composable fun utilities() {
                    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        if(s.audioTracks.isNotEmpty())control("audio",Icons.AutoMirrored.Outlined.VolumeUp,stringResource(R.string.player_audio)) {
                            rememberOrigin("audio");s.sheet=SOUND_SHEET
                        }
                        if(s.subtitleOptions.isNotEmpty())control("subtitles",Icons.Outlined.Subtitles,stringResource(R.string.settings_subtitles)) {
                            rememberOrigin("subtitles");s.sheet=SUBTITLE_SHEET
                        }
                        if(s.fileQueueLabel!=null)control("queue",Icons.AutoMirrored.Outlined.FormatListBulleted,stringResource(R.string.player_queue),action=a.queue)

                        control("settings",Icons.Outlined.Settings,stringResource(R.string.player_settings)) {
                            rememberOrigin("settings");a.openMenu("quick",null)
                        }
                    }
                }
                if(narrow) {
                    Row(Modifier.fillMaxWidth().padding(top=6.dp),horizontalArrangement=Arrangement.Center) {transport()}
                    Row(Modifier.fillMaxWidth().padding(top=6.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                        if(s.details!=null)control("info",Icons.Outlined.Info,stringResource(R.string.player_details)){rememberOrigin("info");s.sheet="info"}
                        else Spacer(Modifier.width(button))
                        utilities()
                    }
                } else Box(Modifier.fillMaxWidth().padding(top=6.dp)) {
                    if(s.details!=null)Box(Modifier.align(Alignment.CenterStart)) {
                        control("info",Icons.Outlined.Info,stringResource(R.string.player_details)){rememberOrigin("info");s.sheet="info"}
                    }
                    Box(Modifier.align(Alignment.Center)) {transport()}
                    Box(Modifier.align(Alignment.CenterEnd)) {utilities()}
                }
            }
            if(s.seekPreview>=0f && s.duration>0) {
                BoxWithConstraints(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start=inset,end=inset,bottom=dockHeight+30.dp)) {
                    val x=(maxWidth*s.seekPreview-120.dp).coerceIn(0.dp,(maxWidth-240.dp).coerceAtLeast(0.dp))
                    Box(Modifier.offset(x=x)) {
                        SeekPreviewFrame(s, (s.seekPreview * s.duration).toLong())
                    }
                }
            }
            when(s.sheet) {
                "info"->s.details?.let {details->
                    Box(Modifier.fillMaxSize().focusProperties {onExit={cancelFocusChange()}}.focusGroup().background(Coal.copy(alpha=.92f))) {
                        InfoPanel(details)
                        val close=remember {FocusRequester()}
                        LaunchedEffect(Unit){close.requestFocus()}
                        PlaybackControl(Icons.AutoMirrored.Outlined.ArrowBack,stringResource(R.string.player_back),glass,
                            Modifier.padding(inset).focusRequester(close)) {s.sheet=null}
                    }
                }
            }
        }
    }
}

/** One surface owns the focus geometry. Cinema leaves unfocused icons unboxed. */
@Composable
private fun PlaybackControl(icon:ImageVector,label:String,glass:Boolean,modifier:Modifier=Modifier,enabled:Boolean=true,size:Dp=40.dp,onClick:()->Unit) {
    var focused by remember {mutableStateOf(false)}
    val focusInk=OnPillColor
    Focusable(onClick,modifier.size(size).onFocusChanged {focused=it.isFocused},radius=TvTokens.Shape.Pill,
        container=if(glass)Color.White.copy(alpha=.07f) else Color.Transparent,
        focusedContainer=PillColor,focusedContent=focusInk,outline=false,focusedScale=TvTokens.Focus.None,enabled=enabled) {
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
            Image(icon,label,Modifier.size(22.dp),colorFilter=ColorFilter.tint(when { !enabled->Ivory.copy(alpha=.32f);focused->focusInk;else->Ivory }))
        }
    }
}

@Composable
internal fun CinematicTimeline(played:Float,buffered:Float,focused:Boolean,accent:Color) {
    Canvas(Modifier.fillMaxWidth().height(24.dp)) {
        val line=if(focused)4.dp.toPx() else 2.5.dp.toPx()
        val radius=if(focused)6.dp.toPx() else 4.dp.toPx()
        val start=Offset(radius,center.y);val width=(size.width-2*radius).coerceAtLeast(0f)
        drawLine(Color.White.copy(alpha=.21f),start,Offset(start.x+width,center.y),line,StrokeCap.Round)
        drawLine(Color.White.copy(alpha=.23f),start,Offset(start.x+width*buffered.coerceIn(0f,1f),center.y),line,StrokeCap.Round)
        val end=Offset(start.x+width*played.coerceIn(0f,1f),center.y)
        drawLine(Brush.horizontalGradient(listOf(accent,lerp(accent,Ivory,.3f))),start,end,line,StrokeCap.Round)
        drawCircle(Ivory,radius,end)
    }
}

internal fun playbackEndTime(now:Long,position:Long,duration:Long,speed:Float):Long? {
    if(duration<=0 || !speed.isFinite() || speed<=0)return null
    val remaining=((duration-position.coerceAtLeast(0)).coerceAtLeast(0)/speed.toDouble()).toLong()
    return now+minOf(remaining,Long.MAX_VALUE-now)
}

@Composable
private fun PlaybackEndTime(s:ControlsState) {
    if(!s.playing || s.duration<=0)return
    val context=LocalContext.current
    val format=remember(context){DateFormat.getTimeFormat(context)}
    // Position already updates with playback; sample the clock at the same time so the end
    // estimate does not drift between timer ticks, and only format when its minute changes.
    playbackEndTime(System.currentTimeMillis(),s.position,s.duration,s.playbackSpeed)?.let {end->
        val label=remember(end/60_000,format){format.format(Date(end))}
        Text(stringResource(R.string.player_ends_at,label),color=Soft,style=androidx.tv.material3.MaterialTheme.typography.bodySmall,maxLines=1)
    }
}

/** Audio and subtitle choices share the same panel and focus behavior across control layouts. */
@Composable
internal fun PlaybackTrackSheet(s:ControlsState,a:ControlsActions) {
    val audio=s.sheet==SOUND_SHEET
    val title=stringResource(if(audio)R.string.ui_sound else R.string.settings_subtitles)
    val choices=if(audio)s.audioTracks else s.subtitleOptions
    val more=stringResource(if(audio)R.string.player_more_audio else R.string.player_more_subtitles)
    val chosen=choices.indexOfFirst {it.second}.coerceAtLeast(0)
    BoxWithConstraints(
        Modifier.fillMaxSize().guardOpeningPress().background(Color(0x40000000)),
        contentAlignment=Alignment.BottomEnd,
    ) {
        val gutter=if(maxWidth<500.dp || maxHeight<350.dp)12.dp else 28.dp
        val shape=RoundedCornerShape(TvTokens.Shape.Panel.dp)
        Box(Modifier.matchParentSize().focusProperties {canFocus=false}
            .clickable(interactionSource=null,indication=null){s.sheet=null}.clearAndSetSemantics {})
        Column(Modifier.padding(end=gutter,bottom=gutter).width(if(audio)300.dp else 290.dp)
            .heightIn(max=(maxHeight*.8f).coerceAtLeast(0.dp)).clip(shape).background(Color(0xF21D1E22))
            .testTag("player_track_sheet").focusProperties {onExit={cancelFocusChange()}}.focusGroup().padding(10.dp)) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Text(title,color=Ivory,fontSize=15.sp,fontWeight=FontWeight.SemiBold,
                    modifier=Modifier.weight(1f).padding(start=12.dp))
                PlaybackControl(Icons.AutoMirrored.Outlined.ArrowBack,stringResource(R.string.player_back),false,
                    size=36.dp){s.sheet=null}
            }
            LazyColumn(state=rememberLazyListState(initialFirstVisibleItemIndex=(chosen-1).coerceAtLeast(0))) {
                itemsIndexed(choices,key={i,_->i}) {index,(label,selected)->
                    PlaybackChoice(label,selected,index==chosen) {
                        s.sheet=null
                        if(!selected){if(audio)a.pickAudio(index) else a.pickSubtitle(index)}
                    }
                }
                item("more") { PlaybackChoice(more,false,choices.isEmpty()) {
                    s.sheet=null
                    a.openMenu("options",if(audio)"audio" else "subtitles")
                } }
            }
        }
    }
}

@Composable
private fun PlaybackChoice(label:String,selected:Boolean,first:Boolean,onClick:()->Unit) {
    val focus=remember {FocusRequester()}
    var focused by remember {mutableStateOf(false)}
    val focusInk=OnPillColor
    val useTvSurface=!app.ember.player.LocalPlayerDesign.current || app.ember.player.LocalPlayerTelevision.current
    val choose by rememberUpdatedState(onClick)
    // TV Material's surface handles the remote. Give it a pointer action as well.
    val touch=if(useTvSurface)Modifier.pointerInput(Unit) {detectTapGestures {choose()}} else Modifier
    if(first)LaunchedEffect(Unit) {withFrameNanos {};focus.requestFocus()}
    Focusable(
        onClick,Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged {focused=it.isFocused}
            .semantics {this.selected=selected}.then(touch),
        radius=TvTokens.Shape.Card,container=Color.Transparent,focusedContainer=PillColor,
        focusedContent=focusInk,outline=false,focusedScale=TvTokens.Focus.None,
    ) {
        Row(Modifier.padding(horizontal=10.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(label,color=if(focused)focusInk else Ivory,
                fontSize=if(app.ember.player.LocalPlayerTelevision.current)13.sp else 15.sp,
                maxLines=2,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f))
            if(selected)Box(Modifier.size(6.dp).clip(CircleShape).background(if(focused)focusInk else LocalPlayerAccent.current))
        }
    }
}
