package app.ember.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.ember.tv.R
import app.ember.tv.ui.Focusable
import app.ember.tv.ui.TvTokens

private data class LibraryShortcut(val destination: PlayerLibraryDestination, val accent: Color, val touchFill: Color)

private val shortcutDestinations = listOf(
    LibraryShortcut(PlayerLibraryDestination.FOLDERS, Color(0xFFFF995C), Color(0xFF9C390D)),
    LibraryShortcut(PlayerLibraryDestination.NETWORK, Color(0xFF8CB9FF), Color(0xFF30578C)),
    LibraryShortcut(PlayerLibraryDestination.PLAYLISTS, Color(0xFFCFABFF), Color(0xFF684488)),
    LibraryShortcut(PlayerLibraryDestination.DOWNLOADS, Color(0xFF78DAC6), Color(0xFF24675F)),
    LibraryShortcut(PlayerLibraryDestination.PRIVATE, Color(0xFFC3C8D7), Color(0xFF484851)),
)

@Composable
internal fun LibraryShortcuts(open: (PlayerLibraryDestination) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PlayerSectionTitle(stringResource(R.string.ui_library_shortcuts))
        if (LocalPlayerTelevision.current) {
            Box(Modifier.fillMaxWidth().testTag("tv-library-shortcuts"), contentAlignment = Alignment.Center) {
                Row(Modifier.widthIn(max = 740.dp).fillMaxWidth().padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val light = MaterialTheme.colorScheme.surface.luminance() > .5f
                    shortcutDestinations.forEach { (destination, accent, darkAccent) ->
                        TvLibraryShortcut(destination, if (light) darkAccent else accent, Modifier.weight(1f)) { open(destination) }
                    }
                }
            }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(shortcutDestinations, key = { it.destination.name }) { (destination, _, fill) ->
                    Surface(
                        onClick = { open(destination) }, modifier = Modifier.width(140.dp),
                        shape = RoundedCornerShape(12.dp), color = fill,
                        contentColor = Color.White,
                    ) {
                        Column(Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 8.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                            Icon(destination.icon, contentDescription = null, modifier = Modifier.size(24.dp))
                            Text(stringResource(destination.label), style = MaterialTheme.typography.labelMedium, maxLines = 2,
                                overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvLibraryShortcut(destination: PlayerLibraryDestination, accent: Color, modifier: Modifier, open: () -> Unit) {
    val label = stringResource(destination.label)
    val scheme = MaterialTheme.colorScheme
    val base = lerp(scheme.surfaceVariant, accent, .11f)
    Focusable(open, modifier.testTag("library-shortcut-${destination.name}"), radius = TvTokens.Shape.Large,
        container = base, focusedContainer = base, focusedScale = 1.025f, card = true,
        contentColor = scheme.onSurface, focusedContent = scheme.onSurface) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = 80.dp).background(Brush.verticalGradient(
                listOf(lerp(base, accent, .17f), base))).padding(horizontal = 4.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(33.dp).background(accent.copy(alpha = .14f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center) {
                Icon(destination.icon, null, Modifier.size(21.dp), tint = accent)
            }
            Text(label, color = scheme.onSurface, textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
