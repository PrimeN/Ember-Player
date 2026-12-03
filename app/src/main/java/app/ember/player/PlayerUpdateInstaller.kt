package app.ember.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import app.ember.tv.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

class PlayerUpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            PlayerUpdateInstaller.installed()
            PlayerUpdateInstaller.dismissNotification(context)
        } else if (intent.action == PlayerUpdateInstaller.action(context)) {
            PlayerUpdateInstaller.onResult(intent)
            PlayerUpdateInstaller.syncConfirmationNotification(context)
        }
    }
}

internal object PlayerUpdateInstaller {
    sealed interface State {
        val sessionId: Int
        data class Installing(override val sessionId: Int, val progress: Float) : State
        data class Confirm(override val sessionId: Int, val intent: Intent) : State
        data class Finished(override val sessionId: Int, val success: Boolean, val cancelled: Boolean = false) : State
    }

    private val sessionLock = Mutex()
    private val status = MutableStateFlow<State?>(null)
    val state = status.asStateFlow()
    val busy get() = status.value is State.Installing || status.value is State.Confirm

    fun action(context: Context) = "${context.packageName}.UPDATE_INSTALL_RESULT"
    fun installed() { status.value = State.Finished(-1, success = true) }

    private const val CHANNEL = "app-updates"
    private const val NOTIFICATION_ID = 901

    fun dismissNotification(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
    }

    fun syncConfirmationNotification(context: Context) {
        val confirmation = status.value as? State.Confirm ?: return dismissNotification(context)
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(CHANNEL, context.getString(R.string.player_updates_title), NotificationManager.IMPORTANCE_DEFAULT)
            manager.createNotificationChannel(channel)
            val open = PendingIntent.getActivity(context, confirmation.sessionId, confirmation.intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notification = Notification.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(context.getString(R.string.player_update_open_installer))
                .setContentText(context.getString(R.string.player_update_confirm_install))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            manager.notify(NOTIFICATION_ID, notification)
        }
    }

    fun clearResult() { status.update { if (it is State.Finished) null else it } }

    suspend fun commit(context: Context, apk: File) = sessionLock.withLock {
        withContext(Dispatchers.IO) { stageAndCommit(context, apk) }
    }

    private suspend fun stageAndCommit(context: Context, apk: File) {
        check(!busy) { "An update is already being installed" }
        val cancellation = kotlinx.coroutines.currentCoroutineContext()
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        }
        val id = installer.createSession(params)
        val callback = object : PackageInstaller.SessionCallback() {
            override fun onCreated(sessionId: Int) = Unit
            override fun onBadgingChanged(sessionId: Int) = Unit
            override fun onActiveChanged(sessionId: Int, active: Boolean) = Unit
            override fun onFinished(sessionId: Int, success: Boolean) {
                if (sessionId == id) installer.unregisterSessionCallback(this)
            }
            override fun onProgressChanged(sessionId: Int, progress: Float) {
                if (sessionId == id) status.update {
                    if (it is State.Installing && it.sessionId == id) it.copy(progress = progress.coerceIn(0f, 1f)) else it
                }
            }
        }
        status.value = State.Installing(id, 0f)
        var committed = false
        try {
            installer.registerSessionCallback(callback, Handler(Looper.getMainLooper()))
            installer.openSession(id).use { session ->
                val size = apk.length()
                session.openWrite("base.apk", 0L, size).use { output ->
                    apk.inputStream().use { input ->
                        val buffer = ByteArray(128 * 1024)
                        var copied = 0L
                        while (true) {
                            cancellation.ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            copied += count
                            session.setStagingProgress((copied.toDouble() / size).toFloat())
                        }
                        check(copied == size) { "Incomplete APK in installation session" }
                    }
                    session.fsync(output)
                }
                val result = Intent(context, PlayerUpdateInstallReceiver::class.java)
                    .setAction(action(context)).setData(Uri.fromParts("ember-update", id.toString(), null))
                val pending = PendingIntent.getBroadcast(context, id, result, PendingIntent.FLAG_MUTABLE)
                cancellation.ensureActive()
                session.commit(pending.intentSender)
                committed = true
            }
        } finally {
            if (!committed) {
                runCatching { installer.unregisterSessionCallback(callback) }
                runCatching { installer.abandonSession(id) }
                status.update { if (it?.sessionId == id) null else it }
            }
        }
    }

    @Suppress("DEPRECATION")
    fun onResult(intent: Intent) {
        val id = intent.data?.schemeSpecificPart?.toIntOrNull() ?: return
        if (intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, id) != id) return
        val result = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val next = if (result == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            if (confirm != null) State.Confirm(id, confirm) else State.Finished(id, success = false)
        } else State.Finished(id, result == PackageInstaller.STATUS_SUCCESS, result == PackageInstaller.STATUS_FAILURE_ABORTED)
        status.update { if (it == null || it.sessionId == id) next else it }
    }
}
