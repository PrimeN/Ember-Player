package app.ember.player

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.ember.tv.R
import app.ember.tv.ui.TvDialog

@Composable
internal fun DeviceMediaAccessDialog(dismiss: () -> Unit, request: () -> Unit) {
    val allow = remember { FocusRequester() }
    val television = LocalPlayerTelevision.current
    TvDialog(dismiss, width = 470.dp, contentPadding = 20.dp, scrollContent = true, glassSurface = true,
        horizontalAlignment = Alignment.CenterHorizontally) {
        LibrarySourceEmpty(stringResource(R.string.player_device_access_title), stringResource(R.string.player_device_access_detail),
            Icons.Outlined.FolderOpen)
        PlayerAction(stringResource(R.string.player_device_access_allow), modifier = Modifier.fillMaxWidth().focusRequester(allow),
            primary = true, onClick = request)
        PlayerAction(stringResource(R.string.player_device_access_later), onClick = dismiss)
    }
    if (television) LaunchedEffect(Unit) {
        withFrameNanos {}
        runCatching { allow.requestFocus() }
    }
}
