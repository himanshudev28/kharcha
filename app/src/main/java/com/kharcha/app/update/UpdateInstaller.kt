package com.kharcha.app.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.kharcha.app.KharchaApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

sealed interface InstallState {
    data object Idle : InstallState
    data class Downloading(val pct: Int) : InstallState
    /** [confirm] is Android's own "Update?" prompt, kept so it can be reopened if it was missed. */
    data class Installing(val confirm: Intent? = null) : InstallState
    data class Failed(val msg: String) : InstallState
}

/**
 * Streams the APK straight into a [PackageInstaller] session. Installing over the existing app keeps
 * its data; nothing here ever deletes or uninstalls anything.
 */
object UpdateInstaller {
    private val _state = MutableStateFlow<InstallState>(InstallState.Idle)
    val state: StateFlow<InstallState> = _state

    /** The only session whose callbacks count. Null after a restart until restored. */
    @Volatile private var activeSession: Int? = null

    /** Android's "Install unknown apps" screen for this app. */
    fun permissionIntent(context: Context) =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

    /** Call from the main thread, and only once canRequestPackageInstalls() is true. */
    fun start(context: Context, info: UpdateInfo) {
        if (_state.value is InstallState.Downloading || _state.value is InstallState.Installing) return
        activeSession = null
        _state.value = InstallState.Downloading(0)
        val app = context.applicationContext
        val c = (app as KharchaApp).container
        c.appScope.launch(Dispatchers.IO) {
            val installer = app.packageManager.packageInstaller
            var sessionId: Int? = null
            try {
                // A finished download still waiting for the user's OK: reuse it instead of replacing it.
                val pending = c.prefs.installSession()
                if (pending?.second != null && installer.getSessionInfo(pending.first) != null) {
                    activeSession = pending.first
                    _state.value = InstallState.Installing(parseConfirm(pending.second!!))
                    return@launch
                }
                // Leftovers from an interrupted attempt. Forget them first so their callbacks are ignored.
                c.prefs.setInstallSession(null)
                installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                params.setAppPackageName(app.packageName)
                if (info.size > 0) params.setSize(info.size)
                if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                val id = installer.createSession(params)
                sessionId = id
                activeSession = id
                installer.openSession(id).use { session ->
                    val digest = MessageDigest.getInstance("SHA-256")
                    var total = 0L
                    val conn = URL(info.url).openConnection() as HttpURLConnection
                    try {
                        conn.connectTimeout = UpdateChecker.TIMEOUT_MS
                        conn.readTimeout = UpdateChecker.TIMEOUT_MS
                        conn.setRequestProperty("User-Agent", UpdateChecker.USER_AGENT)
                        check(conn.responseCode == 200) { "Download failed (error ${conn.responseCode})" }
                        conn.inputStream.use { input ->
                            session.openWrite("base.apk", 0, if (info.size > 0) info.size else -1).use { out ->
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    ensureActive()
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    out.write(buf, 0, n)
                                    digest.update(buf, 0, n)
                                    total += n
                                    if (info.size > 0) _state.value = InstallState.Downloading((total * 100 / info.size).toInt().coerceIn(0, 100))
                                }
                                session.fsync(out)
                            }
                        }
                    } finally {
                        conn.disconnect()
                    }
                    check(info.size <= 0 || total == info.size) { "The download was incomplete. Please try again." }
                    val hex = digest.digest().joinToString("") { "%02x".format(it) }
                    check(hex == info.sha256) { "The download didn't match the published file, so it wasn't installed." }
                    c.prefs.setInstallSession(id)
                    _state.value = InstallState.Installing()
                    val result = PendingIntent.getBroadcast(
                        app, id, Intent(app, UpdateInstallReceiver::class.java),
                        // The system adds the status extras, so it has to be mutable.
                        PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0),
                    )
                    session.commit(result.intentSender)
                }
            } catch (e: Exception) {
                sessionId?.let { runCatching { installer.abandonSession(it) } }
                activeSession = null
                if (e is CancellationException) {
                    _state.value = InstallState.Idle
                    throw e
                }
                _state.value = InstallState.Failed(
                    (e as? IllegalStateException)?.message ?: "Couldn't download the update. Check your connection and free space.",
                )
            }
        }
    }

    /** Brings back "Continue installing" after a process restart, or clears it once the session is gone. */
    suspend fun restore(context: Context) = withContext(Dispatchers.Main.immediate) {
        val app = context.applicationContext as KharchaApp
        val pending = app.container.prefs.installSession() ?: return@withContext
        if (_state.value is InstallState.Downloading) return@withContext
        val (id, confirm) = pending
        if (app.packageManager.packageInstaller.getSessionInfo(id) == null) {
            finish(app, InstallState.Idle)
        } else if (confirm != null) {
            activeSession = id
            _state.value = InstallState.Installing(parseConfirm(confirm))
        }
    }

    private fun parseConfirm(uri: String): Intent = Intent.parseUri(uri, Intent.URI_INTENT_SCHEME)

    private suspend fun finish(app: KharchaApp, state: InstallState) {
        // Clear the saved session before the state allows a new attempt, so the two can't cross over.
        app.container.prefs.setInstallSession(null)
        app.container.notifier.cancelUpdateReady()
        activeSession = null
        _state.value = state
    }

    /** Runs on the main thread, like [start] and [restore]. */
    suspend fun onStatus(context: Context, intent: Intent) {
        val app = context.applicationContext as KharchaApp
        val id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        // After a process restart only the saved id says which session is ours.
        val saved = if (activeSession == null) app.container.prefs.installSession()?.first else null
        // Read the live id again: a new attempt may have started while the saved one was loading.
        val current = activeSession ?: saved
        // Late callbacks from abandoned sessions must not touch a newer attempt.
        if (id != current || (_state.value is InstallState.Downloading && id != activeSession)) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
            confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            activeSession = id
            // Saved first, as a URI (it only carries the session id), so it survives the process being killed.
            app.container.prefs.setInstallSession(id, confirm.toUri(Intent.URI_INTENT_SCHEME))
            _state.value = InstallState.Installing(confirm)
            // Android blocks activity launches from the background, so there the notification tap launches it.
            if (ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                runCatching { context.startActivity(confirm) }
            } else {
                app.container.notifier.updateReady(confirm)
            }
            return
        }
        finish(
            app,
            when (status) {
                PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> InstallState.Idle
                PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                    InstallState.Failed("This update is signed differently — your data is safe, nothing was changed.")
                PackageInstaller.STATUS_FAILURE_STORAGE ->
                    InstallState.Failed("Not enough free space to install. Your data is safe.")
                else -> InstallState.Failed("Android couldn't install the update. Your data is safe, nothing was changed.")
            },
        )
    }
}

class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        (context.applicationContext as KharchaApp).container.appScope.launch(Dispatchers.Main.immediate) {
            try {
                UpdateInstaller.onStatus(context, intent)
            } finally {
                pending.finish()
            }
        }
    }
}
