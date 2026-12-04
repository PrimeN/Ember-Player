package app.ember.player

import android.app.Application
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.Text
import app.ember.tv.BuildConfig
import app.ember.tv.R
import app.ember.tv.ui.DialogHeading
import app.ember.tv.ui.Mute
import app.ember.tv.ui.SwitchChip
import app.ember.tv.ui.TvDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

internal class PlayerUpdatePreferences(context: Context) {
    private val prefs = context.getSharedPreferences("playerUpdates", Context.MODE_PRIVATE)
    var automatic: Boolean
        get() = prefs.getBoolean("automatic", true)
        set(value) { prefs.edit().putBoolean("automatic", value).apply() }

    var testBuilds: Boolean
        get() = prefs.getBoolean("testBuilds", false)
        set(value) { prefs.edit().putBoolean("testBuilds", value).apply() }

    private fun timestampKey(test: Boolean) = if (test) "lastTestCheck" else "lastCheck"

    fun recordCheck(test: Boolean) { prefs.edit().putLong(timestampKey(test), System.currentTimeMillis()).apply() }

    fun beginAutomaticCheck(test: Boolean): Boolean = synchronized(lock) {
        val elapsed = System.currentTimeMillis() - prefs.getLong(timestampKey(test), 0L)
        if (!automatic || elapsed in 0 until 24 * 3600_000L) return false
        recordCheck(test)
        true
    }

    private companion object { val lock = Any() }
}

internal suspend fun checkPlayerUpdateOnStart(context: Context) {
    if (!PlayerUpdater.supported(context)) return
    val prefs = PlayerUpdatePreferences(context)
    val test = prefs.testBuilds
    if (!prefs.beginAutomaticCheck(test)) return
    try {
        val release = PlayerUpdater.latest(test)
        if (release?.isNewer == true && prefs.testBuilds == test && prefs.automatic) {
            Toast.makeText(context, context.getString(R.string.player_update_available_on_start, release.version), Toast.LENGTH_LONG).show()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // An unavailable release feed should never interfere with opening the library.
    }
}

internal class PlayerUpdatesViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = PlayerUpdatePreferences(app)
    private var operation: Job? = null
    var automatic by mutableStateOf(prefs.automatic)
        private set
    var testBuilds by mutableStateOf(prefs.testBuilds)
        private set
    var release by mutableStateOf<PlayerRelease?>(null)
        private set
    var message by mutableIntStateOf(0)
        private set
    var checking by mutableStateOf(false)
        private set
    var progress by mutableStateOf<Float?>(null)
        private set

    fun toggleAutomatic() {
        automatic = !automatic
        prefs.automatic = automatic
    }

    fun toggleTestBuilds() {
        if (operation?.isActive == true || PlayerUpdateInstaller.busy) return
        testBuilds = !testBuilds
        prefs.testBuilds = testBuilds
        check()
    }

    fun check() {
        if (operation?.isActive == true || PlayerUpdateInstaller.busy) return
        PlayerUpdateInstaller.clearResult()
        val test = testBuilds
        release = null
        checking = true
        message = R.string.player_update_checking
        operation = viewModelScope.launch {
            try {
                val latest = PlayerUpdater.latest(test)
                prefs.recordCheck(test)
                release = latest?.takeIf { it.isNewer }
                message = when {
                    release != null -> 0
                    test && latest != null -> R.string.player_update_test_current
                    test -> R.string.player_update_no_test_build
                    latest != null -> R.string.player_update_current
                    else -> R.string.player_update_no_release
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = R.string.player_update_check_failed
            } finally {
                checking = false
            }
        }
    }

    fun install(context: Context) {
        val selected = release ?: return
        if (operation?.isActive == true || PlayerUpdateInstaller.busy) return
        try {
            if (!context.packageManager.canRequestPackageInstalls()) {
                message = if (PlayerUpdater.enableInstall(context)) R.string.player_update_allow_installs
                    else R.string.player_update_installer_unavailable
                return
            }
        } catch (_: SecurityException) {
            message = R.string.player_update_installer_unavailable
            return
        }
        PlayerUpdateInstaller.clearResult()
        progress = 0f
        message = R.string.player_update_downloading
        operation = viewModelScope.launch {
            try {
                val job = coroutineContext[Job]
                val apk = PlayerUpdater.download(context.applicationContext, selected) { fraction ->
                    viewModelScope.launch { if (job?.isActive == true && message == R.string.player_update_downloading) progress = fraction }
                }
                ensureActive()
                progress = null
                message = R.string.player_update_installing
                try {
                    PlayerUpdateInstaller.commit(getApplication<Application>(), apk)
                    message = 0
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    message = R.string.player_update_installer_unavailable
                }
            } catch (e: CancellationException) {
                message = R.string.player_update_cancelled
                throw e
            } catch (_: Exception) {
                message = if (selected.archiveEntry != null) R.string.player_update_beta_download_failed
                    else R.string.player_update_download_failed
            } finally {
                progress = null
            }
        }
    }

    fun cancelDownload() { if (progress != null) operation?.cancel() }
}

@Composable
internal fun PlayerUpdatesSettings(state: PlayerUpdatesViewModel) {
    val context = LocalContext.current
    val enabled = remember(context) { PlayerUpdater.supported(context) }
    var notes by remember { mutableStateOf(false) }
    val install by PlayerUpdateInstaller.state.collectAsState()
    val confirmation = install as? PlayerUpdateInstaller.State.Confirm
    var launchedConfirmation by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(-1) }
    var confirmationUnavailable by remember(confirmation?.sessionId) { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var remindersAllowed by remember { mutableStateOf(androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        remindersAllowed = androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
        state.install(context)
    }
    fun openConfirmation() {
        val intent = confirmation?.intent ?: return
        confirmationUnavailable = runCatching { context.startActivity(intent) }.isFailure
        if (!confirmationUnavailable) PlayerUpdateInstaller.dismissNotification(context)
    }
    LaunchedEffect(confirmation?.sessionId, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            remindersAllowed = androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
            if (confirmation != null && confirmation.sessionId != launchedConfirmation) {
                launchedConfirmation = confirmation.sessionId
                openConfirmation()
            }
        }
    }
    PlayerSection(stringResource(R.string.player_updates_title)) {
        Text(stringResource(R.string.player_update_version, BuildConfig.VERSION_NAME), color = Mute)
        if (!enabled) {
            Text(stringResource(if (BuildConfig.DEBUG) R.string.player_update_debug else R.string.player_update_store), color = Mute)
            return@PlayerSection
        }
        if (!remindersAllowed) Text(stringResource(R.string.player_update_reminders_disabled), color = Mute)
        val busy = state.checking || state.progress != null || install is PlayerUpdateInstaller.State.Installing || confirmation != null
        SwitchChip(stringResource(R.string.player_update_test_builds), state.testBuilds, onClick = state::toggleTestBuilds)
        Text(stringResource(if (state.testBuilds) R.string.player_update_test_builds_on else R.string.player_update_test_builds_off), color = Mute)
        SwitchChip(stringResource(R.string.player_update_automatic), state.automatic, onClick = state::toggleAutomatic)
        PlayerAction(stringResource(R.string.player_update_check), enabled = !busy, onClick = state::check)
        if (state.message != 0 && install == null) Text(stringResource(state.message), color = Mute)
        when (val session = install) {
            is PlayerUpdateInstaller.State.Installing -> {
                Text(stringResource(R.string.player_update_installing), color = Mute)
                LinearProgressIndicator(progress = { session.progress }, modifier = Modifier.fillMaxWidth())
            }
            is PlayerUpdateInstaller.State.Confirm -> {
                val prompt = if (confirmationUnavailable) R.string.player_update_installer_unavailable else R.string.player_update_confirm_install
                Text(stringResource(prompt), color = Mute)
                PlayerAction(stringResource(R.string.player_update_open_installer), onClick = ::openConfirmation)
            }
            is PlayerUpdateInstaller.State.Finished -> Text(stringResource(when {
                session.success -> R.string.player_update_installed
                session.cancelled -> R.string.player_update_install_cancelled
                else -> R.string.player_update_install_failed
            }), color = Mute)
            null -> Unit
        }
        state.release?.takeUnless { (install as? PlayerUpdateInstaller.State.Finished)?.success == true }?.let { release ->
            Text(stringResource(R.string.player_update_available, release.version), color = Mute)
            if (release.notes.isNotBlank()) PlayerAction(stringResource(R.string.player_update_notes)) { notes = true }
            PlayerAction(stringResource(R.string.player_update_install), primary = true, enabled = !busy) {
                if (android.os.Build.VERSION.SDK_INT >= 33 &&
                    context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                } else state.install(context)
            }
            if (notes) TvDialog({ notes = false }) {
                DialogHeading(stringResource(R.string.player_update_notes))
                Column(Modifier.weight(1f, fill = false).heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text(release.notes)
                }
                PlayerAction(stringResource(R.string.ui_close)) { notes = false }
            }
        }
        state.progress?.let { value ->
            LinearProgressIndicator(progress = { value }, modifier = Modifier.fillMaxWidth())
            PlayerAction(stringResource(R.string.ui_cancel), onClick = state::cancelDownload)
        }
    }
}
