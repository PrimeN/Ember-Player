package app.ember.tv.player

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import app.ember.player.PlayerAction
import app.ember.player.PrivateMedia
import app.ember.tv.R
import app.ember.tv.ui.DialogHeading
import app.ember.tv.ui.Mute
import app.ember.tv.ui.TvDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext

private data class FolderLocation(val id: String, val label: String)

@Composable
internal fun LocalFolderPicker(
    context: Context,
    close: () -> Unit,
    choose: (Uri) -> Unit,
    useSystemPicker: (() -> Unit)? = null,
    includePrivate: Boolean = false,
    target: (android.view.View?) -> Unit = {},
) {
    var id by rememberSaveable { mutableStateOf<String?>(null) }
    var access by remember { mutableStateOf(UsbMedia.access(context)) }
    var locations by remember { mutableStateOf<List<FolderLocation>>(emptyList()) }
    var ready by remember { mutableStateOf(false) }
    var unavailable by remember { mutableStateOf(false) }
    var permissionRevision by remember { mutableIntStateOf(0) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (includePrivate) PrivateMedia.endPicker()
        access = UsbMedia.access(context)
        permissionRevision++
    }
    val current = id
    val label = current?.substringAfter(':')?.takeIf { it.isNotEmpty() }
        ?: current?.let { volume -> LocalMediaFolders.volumes(context).firstOrNull { it.id + ":" == volume }?.name }
    fun back() {
        ready = false
        id = when {
            current == null -> { close(); null }
            current.substringAfter(':').isEmpty() -> null
            '/' in current.substringAfter(':') -> current.substringBeforeLast('/')
            else -> current.substringBefore(':') + ":"
        }
    }
    LaunchedEffect(current, access, permissionRevision, includePrivate) {
        ready = false
        unavailable = false
        if (access == UsbMedia.Access.NONE) return@LaunchedEffect
        val signal = CancellationSignal()
        val cancel = currentCoroutineContext().job.invokeOnCompletion { signal.cancel() }
        try {
            locations = withContext(Dispatchers.IO) {
                val entries = if (current == null) LocalMediaFolders.volumes(context)
                    .map { FolderLocation(it.id + ":", it.name) } else LocalMediaFolders.entries(context, current, signal)
                    .filter { it.directory && !it.name.startsWith('.') }
                    .map { FolderLocation(it.id, it.name) }
                entries.filter { includePrivate || !PrivateMedia.hidden(LocalMediaFolders.tree(context, it.id).toString()) }
                    .sortedWith(compareBy(NaturalOrder) { it.label })
            }
            ready = true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            unavailable = true
        } finally {
            cancel.dispose()
        }
    }
    TvDialog(::back, width = 530.dp, height = 480.dp, contentPadding = 16.dp) {
        val view = androidx.compose.ui.platform.LocalView.current
        DisposableEffect(view) { target(view); onDispose { target(null) } }
        BackHandler(onBack = ::back)
        val confirm = remember { FocusRequester() }
        DialogHeading(stringResource(R.string.player_choose_media_folder))
        if (label != null) Text(label, color = Mute, maxLines = 2)
        if (access == UsbMedia.Access.NONE) {
            Text(stringResource(R.string.player_folder_permission_summary), color = Mute)
            PlayerAction(stringResource(R.string.player_folder_allow_access), primary = true) {
                if (includePrivate) PrivateMedia.beginPicker()
                permission.launch(UsbMedia.permissions(Build.VERSION.SDK_INT))
            }
        } else {
            if (access == UsbMedia.Access.SELECTED) {
                PlayerAction(stringResource(R.string.player_folder_choose_more_videos)) {
                    if (includePrivate) PrivateMedia.beginPicker()
                    permission.launch(UsbMedia.permissions(Build.VERSION.SDK_INT))
                }
            }
            val first = remember(current) { FocusRequester() }
            val listed = if (ready) locations else emptyList()
            LazyColumn(Modifier.weight(1f, fill = false).fillMaxWidth(),
                state = remember(current) { LazyListState() }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (unavailable || listed.isEmpty()) item {
                    Text(stringResource(when {
                        unavailable -> R.string.player_folder_unavailable
                        !ready -> R.string.ui_loading_folder
                        current == null -> R.string.player_no_storage_volumes
                        else -> R.string.player_no_subfolders
                    }), color = Mute)
                }
                items(listed, key = { it.id }) { location ->
                    PlayerAction(location.label, Icons.Outlined.FolderOpen, Modifier.fillMaxWidth()
                        .then(if (location == listed.first()) Modifier.focusRequester(first) else Modifier), maxLines = 1) {
                        ready = false
                        id = location.id
                    }
                }
            }
            LaunchedEffect(ready, listed.firstOrNull()) {
                if (ready && (listed.isNotEmpty() || current != null)) {
                    withFrameNanos {}
                    if (listed.isNotEmpty()) first.requestFocus() else confirm.requestFocus()
                }
            }
        }
        if (current != null) PlayerAction(stringResource(R.string.player_use_this_folder), primary = true,
            modifier = Modifier.focusRequester(confirm), enabled = ready && !unavailable) { choose(LocalMediaFolders.tree(context, current)) }
        app.ember.tv.ui.ButtonRow {
            if (useSystemPicker != null) PlayerAction(stringResource(R.string.player_browse_system_folders)) { useSystemPicker() }
            PlayerAction(stringResource(if (current == null) R.string.ui_cancel else R.string.ui_back), onClick = ::back)
        }
    }
}
