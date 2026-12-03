package app.ember.player

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ember.tv.R
import app.ember.tv.ui.*

internal enum class LibraryViewMode(val label: Int, val icon: ImageVector) {
    HOME(R.string.ui_library_home, Icons.Outlined.Home),
    FILES(R.string.player_library_files_mode, Icons.Outlined.VideoLibrary),
    FOLDERS(R.string.ui_folders, Icons.Outlined.Folder),
}

internal data class LibraryViewOptions(
    val mode: LibraryViewMode, val grid: Boolean, val folderGrid: Boolean, val sort: PlayerLibrarySort,
    val folderSort: String, val filter: PlayerLibraryFilter,
)

private class ViewChoice<T>(val id: T, val label: Int, val icon: ImageVector)

@Composable
internal fun PlayerLibraryViewDialog(options: LibraryViewOptions, close: () -> Unit, apply: (LibraryViewOptions) -> Unit) {
    var draft by remember { mutableStateOf(options) }
    val first = remember { FocusRequester() }
    val television = LocalPlayerTelevision.current
    val folders = draft.mode == LibraryViewMode.FOLDERS
    TvDialog(close, width = if (television) 700.dp else 600.dp, height = 470.dp, contentPadding = 18.dp, glassSurface = true) {
        DialogHeading(stringResource(R.string.player_library_view_sort))
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(if (television) 8.dp else 12.dp)) {
            ViewChoices(R.string.player_library_view_mode, LibraryViewMode.entries.map { ViewChoice(it, it.label, it.icon) },
                draft.mode, first) { draft = draft.copy(mode = it) }
            ViewChoices(R.string.player_library_layout, listOf(
                ViewChoice(false, R.string.ui_list_view, Icons.AutoMirrored.Outlined.ViewList),
                ViewChoice(true, R.string.ui_grid_view, Icons.Outlined.GridView),
            ), if (folders) draft.folderGrid else draft.grid) {
                draft = if (folders) draft.copy(folderGrid = it) else draft.copy(grid = it)
            }
            if (folders) {
                ViewChoices(R.string.player_library_sort, listOf(
                    ViewChoice("name", R.string.ui_name_a_z, Icons.Outlined.SortByAlpha),
                    ViewChoice("date", R.string.ui_date_modified, Icons.Outlined.CalendarToday),
                    ViewChoice("size", R.string.ui_largest_first, Icons.Outlined.Storage),
                ), draft.folderSort) { draft = draft.copy(folderSort = it) }
            } else {
                ViewChoices(R.string.player_library_sort, PlayerLibrarySort.entries.map { option ->
                    ViewChoice(option, option.label, when (option) {
                        PlayerLibrarySort.NAME -> Icons.Outlined.SortByAlpha
                        PlayerLibrarySort.MODIFIED -> Icons.Outlined.CalendarToday
                        PlayerLibrarySort.PLAYED -> Icons.Outlined.History
                        PlayerLibrarySort.STATUS -> Icons.Outlined.TaskAlt
                        PlayerLibrarySort.DURATION -> Icons.Outlined.Schedule
                    })
                }, draft.sort) { draft = draft.copy(sort = it) }
                ViewChoices(R.string.ui_show_media, PlayerLibraryFilter.entries.map {
                    ViewChoice(it, it.label, when (it) {
                        PlayerLibraryFilter.ALL -> Icons.Outlined.VideoLibrary
                        PlayerLibraryFilter.CONTINUING -> Icons.Outlined.PlayCircleOutline
                        PlayerLibraryFilter.UNWATCHED -> Icons.Outlined.RadioButtonUnchecked
                        PlayerLibraryFilter.WATCHED -> Icons.Outlined.CheckCircleOutline
                    })
                }, draft.filter) { draft = draft.copy(filter = it) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            PlayerAction(stringResource(R.string.ui_cancel), onClick = close)
            PlayerAction(stringResource(R.string.ui_done), primary = true) { apply(draft) }
        }
    }
    if (television) LaunchedEffect(Unit) { withFrameNanos {}; runCatching { first.requestFocus() } }
}

@Composable
private fun <T> ViewChoices(title: Int, choices: List<ViewChoice<T>>, value: T, focus: FocusRequester? = null, pick: (T) -> Unit) {
    val television = LocalPlayerTelevision.current
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.labelLarge, color = Fg,
            fontSize = if (television) TvTokens.Type.CompactBody.sp else MaterialTheme.typography.labelLarge.fontSize)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (choice in choices) {
                val selected = value == choice.id
                val target = if (selected && focus != null) Modifier.focusRequester(focus) else Modifier
                Focusable({ pick(choice.id) }, target.semantics { this.selected = selected },
                    radius = TvTokens.Shape.Control, container = if (selected) WashHi else Wash,
                    focusedContainer = PillColor, focusedContent = OnPillColor, outline = false, focusedScale = 1f) {
                    Row(Modifier.heightIn(min = if (television) 36.dp else 44.dp).padding(horizontal = 9.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(choice.icon, null, Modifier.size(17.dp), tint = androidx.tv.material3.LocalContentColor.current)
                        Text(stringResource(choice.label), color = androidx.tv.material3.LocalContentColor.current,
                            style = MaterialTheme.typography.labelMedium,
                            fontSize = if (television) TvTokens.Type.Compact.sp else MaterialTheme.typography.labelMedium.fontSize)
                        if (selected) Icon(Icons.Outlined.Check, null, Modifier.size(15.dp), tint = androidx.tv.material3.LocalContentColor.current)
                    }
                }
            }
        }
    }
}
