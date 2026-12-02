package app.ember.tv.player

import app.ember.tv.R

import app.ember.tv.ui.TvTokens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.ember.tv.ui.Focusable
import coil.compose.AsyncImage

/**
 * Settings > Player > Player interface: Streaming. A layout in the style of streaming-service TV
 * players: plain transport icons top left (the focused one is named underneath), title and episode
 * top right, the title's logo on the left, then play, times and a thin progress bar, with the
 * Sound and Subtitles selectors and the menus underneath. Ember's accent colours the bar.
 * Every action is the same one the other layouts use.
 */
@Composable
internal fun StreamingControls(s: ControlsState, a: ControlsActions) {
    val uiResources=androidx.compose.ui.platform.LocalResources.current

    AnimatedVisibility(s.visible, enter = fadeIn(), exit = fadeOut()) {
        val play = remember { FocusRequester() }
        LaunchedEffect(s.shownAt) { runCatching { play.requestFocus() } }
        val d = s.details
        // The whole layout is drawn at 75% of the interface size; text keeps the user's text scale.
        val parent = androidx.compose.ui.platform.LocalDensity.current
        val density = remember(parent) { androidx.compose.ui.unit.Density(parent.density * SCALE, parent.fontScale) }
        CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides density) {
        Box(Modifier.fillMaxSize()
            .background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = .62f), .45f to Color.Transparent))
            .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = .55f), .25f to Color.Transparent, .62f to Color.Transparent, 1f to Color.Black.copy(alpha = .85f)))
            .onKeyEvent { a.touched(); false }) {

            // Top left: back, start over, next. The focused icon's name appears underneath.
            var label by remember { mutableStateOf<String?>(null) }
            Column(Modifier.padding(start = 56.dp, top = 40.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                    StreamingIcon(Icons.AutoMirrored.Outlined.ArrowBack, uiResources.getString(R.string.ui_back), { label = it }, onClick = a.close)
                    StreamingIcon(Icons.Outlined.Replay, uiResources.getString(R.string.ui_start_over), { label = it }) { a.seekBy(-s.position) }
                    if (s.fileQueueNext)
                        StreamingIcon(Icons.Outlined.SkipNext, if (s.fileQueueLabel != null) uiResources.getString(R.string.ui_next_file) else uiResources.getString(R.string.ui_next_episode), { label = it }, onClick = a.next)
                }
                Text(label?.uppercase() ?: "", style=androidx.tv.material3.MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, letterSpacing = 1.sp, color = Color.White,
                    modifier = Modifier.padding(top = 10.dp).height(18.dp))
            }

            // Top right: title, then season, episode and episode name.
            Column(Modifier.align(Alignment.TopEnd).padding(end = 56.dp, top = 40.dp).widthIn(max = 520.dp), horizontalAlignment = Alignment.End) {
                Text(d?.name ?: s.title, style=androidx.tv.material3.MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End)
                val episode = listOfNotNull(s.seasonEpisode, d?.episodeTitle?.let { "“$it”" }).joinToString(" ")
                if (episode.isNotBlank()) Text(episode, style=androidx.tv.material3.MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = .72f), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End)
            }

            // Left, a little below the middle: the title's logo, or its name.
            val logo = d?.logo
            var logoOk by remember(logo) { mutableStateOf(logo != null) }
            Box(Modifier.align(Alignment.CenterStart).padding(start = 56.dp, top = 40.dp).width(320.dp).height(110.dp), contentAlignment = Alignment.BottomStart) {
                if (logo != null && logoOk) AsyncImage(logo, d.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, alignment = Alignment.BottomStart, onError = { logoOk = false })
                else Text(d?.name ?: s.title, style=androidx.tv.material3.MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,)
            }

            if (s.sheet == "info") d?.let { InfoPanel(it) }

            // Bottom: play, elapsed, progress, total; then the choices and menus.
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 56.dp, end = 56.dp, bottom = 34.dp)) {
                if (s.seekPreview >= 0f && s.duration > 0) {
                    SeekPreviewFrame(s, (s.seekPreview * s.duration).toLong())
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    StreamingIcon(if (s.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, if (s.playing) uiResources.getString(R.string.ui_pause) else uiResources.getString(R.string.ui_play), null,
                        Modifier.focusRequester(play), size = 52.dp, onClick = a.playPause)
                    Text(time(if (s.seekPreview >= 0f) (s.seekPreview * s.duration).toLong() else s.position), style=androidx.tv.material3.MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings="tnum"), color = Color.White)
                    Box(Modifier.weight(1f)) { SeekBar(s, a) }
                    Text(if (s.duration > 0) time(s.duration) else "", style=androidx.tv.material3.MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings="tnum"), color = Color.White)
                }
                // The shared corner sheet returns focus to the track selector when it closes.
                val soundButton = remember { FocusRequester() }
                val subtitleButton = remember { FocusRequester() }
                var lastSheet by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(s.sheet) {
                    val closed = lastSheet
                    lastSheet = s.sheet
                    if (s.sheet == null && s.menu == null) runCatching { when (closed) { SOUND -> soundButton.requestFocus(); SUBTITLES -> subtitleButton.requestFocus() } }
                }
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (s.audioTracks.isNotEmpty()) {
                        val current = s.audioTracks.firstOrNull { it.second }?.first ?: uiResources.getString(R.string.ui_default)
                        StreamingChip(uiResources.getString(R.string.ui_label_colon_value,uiResources.getString(R.string.ui_sound),current),
                            modifier=Modifier.focusRequester(soundButton),arrow="▾") {s.sheet=SOUND}
                    }
                    if (s.subtitleOptions.isNotEmpty()) {
                        val on=s.subtitleOptions.indexOfFirst {it.second}
                        val current=if(on<=0)uiResources.getString(R.string.ui_off) else s.subtitleOptions[on].first
                        StreamingChip(uiResources.getString(R.string.ui_label_colon_value,uiResources.getString(R.string.ui_subtitles),current),
                            modifier=Modifier.focusRequester(subtitleButton),arrow="▾") {s.sheet=SUBTITLES}
                    }
                    if (s.fileQueueLabel != null) StreamingSquare(Icons.AutoMirrored.Outlined.FormatListBulleted, uiResources.getString(R.string.ui_queue), a.queue)
                    if (d != null) StreamingSquare(Icons.Outlined.Info, uiResources.getString(R.string.ui_details)) { s.sheet = if (s.sheet == "info") null else "info" }
                    StreamingSquare(Icons.Outlined.Settings, uiResources.getString(R.string.ui_player_settings)) { a.openMenu("quick", null) }
                }
            }
        }
        }
    }
}

private const val SCALE = .75f
private const val SOUND = SOUND_SHEET
private const val SUBTITLES = SUBTITLE_SHEET

/** A plain icon: no circle until focused, then a soft white disc behind it. */
@Composable
private fun StreamingIcon(icon: ImageVector, name: String, onLabel: ((String?) -> Unit)?, modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 48.dp, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Focusable(onClick = onClick, modifier = modifier.size(size).onFocusChanged {
        val was = focused
        focused = it.isFocused
        if (it.isFocused) onLabel?.invoke(name) else if (was) onLabel?.invoke(null)
    }, radius = TvTokens.Shape.Pill, container = Color.Transparent, focusedContainer = Color.White.copy(alpha = .92f), focusedContent = Color.Black,
        outline = false, focusedScale = TvTokens.Focus.Round) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Image(icon, name, colorFilter = ColorFilter.tint(if (focused) Color.Black else Color.White), modifier = Modifier.size(size * .62f))
        }
    }
}

/** A rectangular button under the progress bar, with an optional arrow after the text. */
@Composable
private fun StreamingChip(text: String, modifier: Modifier = Modifier, arrow: String? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Focusable(onClick = onClick, modifier = modifier.heightIn(min = 40.dp).widthIn(max = 420.dp).onFocusChanged { focused = it.isFocused },
        radius = TvTokens.Shape.Tight, container = Color.White.copy(alpha = .16f), focusedContainer = Color.White, focusedContent = Color.Black, outline = false, focusedScale = TvTokens.Focus.None) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text, style=androidx.tv.material3.MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = if (focused) Color.Black else Color.White, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (arrow != null) Text(arrow, style=androidx.tv.material3.MaterialTheme.typography.bodySmall, color = if (focused) Color.Black else Color.White.copy(alpha = .8f))
        }
    }
}

/** A square icon button matching the chips. */
@Composable
private fun StreamingSquare(icon: ImageVector, name: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Focusable(onClick = onClick, modifier = Modifier.size(40.dp).onFocusChanged { focused = it.isFocused }, radius = TvTokens.Shape.Tight,
        container = Color.White.copy(alpha = .16f), focusedContainer = Color.White, focusedContent = Color.Black, outline = false, focusedScale = TvTokens.Focus.None) {
        Box(Modifier.fillMaxSize().background(Color.Transparent, RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
            Image(icon, name, colorFilter = ColorFilter.tint(if (focused) Color.Black else Color.White), modifier = Modifier.size(22.dp))
        }
    }
}
