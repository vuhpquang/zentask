package com.vuhpquang.zentask.wear

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.Settings
import android.util.Log
import com.vuhpquang.zentask.update.AppUpdates
import com.vuhpquang.zentask.update.AvailableUpdate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * In-app update on the watch: finds the newest `wear-vX.Y.Z` GitHub release, downloads `ZenTask-Wear-X.Y.Z.apk` and installs
 * it with [PackageInstaller]. The first time Wear OS asks to allow ZenTask to install apps; the install itself is silent
 * (`UPDATE_PACKAGES_WITHOUT_USER_ACTION`) unless the watch insists on confirming, see [State.NeedsConfirm]; the APK must be signed with the same key as the installed app (the Mac's debug key).
 * Ported from the phone app's `AppUpdater`; App Depot doesn't run on the watch, so this one always works.
 */
class WearUpdater(private val context: Context) {
    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val update: AvailableUpdate) : State
        data class Downloading(val percent: Int) : State
        data object Installing : State
        /** The system wants a tap on its own screen, which is lost when the watch goes to sleep: [install] opens it again. */
        data object NeedsConfirm : State
        /** Android needs "Install unknown apps" allowed for ZenTask first. */
        data object NeedsPermission : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()
    private val prefs = context.getSharedPreferences("zentask.updates", Context.MODE_PRIVATE)

    private val _keepOn = MutableStateFlow(prefs.getBoolean(KEY_KEEP_ON, false))
    /** The owner asked for the screen to stay on while an update downloads and installs (remembered). */
    val keepOn: StateFlow<Boolean> = _keepOn.asStateFlow()

    fun toggleKeepOn() {
        _keepOn.value = !_keepOn.value
        prefs.edit().putBoolean(KEY_KEEP_ON, _keepOn.value).apply()
    }

    /** Debug (`.dev`) builds can pretend to be older (`zentask.updates` key `pretendVersion`, set by the debug seed) to show the Update button. */
    val currentVersion: String =
        prefs.getString("pretendVersion", null)?.takeIf { it.isNotBlank() && context.packageName.endsWith(".dev") }
            ?: context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"

    /** Debug builds (`.dev`) are a different app: the release APK would install next to them. */
    private val isRelease = context.packageName == RELEASE_PACKAGE

    /** Checks at most every 6 hours (on app start/resume). */
    suspend fun checkIfDue() {
        if (System.currentTimeMillis() - prefs.getLong(KEY_LAST_CHECK, 0) < CHECK_EVERY) return
        if (_state.value !is State.Idle && _state.value !is State.UpToDate && _state.value !is State.Failed) return
        check()
    }

    suspend fun check() {
        val s = _state.value
        if (s is State.Checking || s is State.Downloading || s is State.Installing || s is State.NeedsConfirm) return
        _state.value = State.Checking
        _state.value = try {
            val body = withContext(Dispatchers.IO) { get(AppUpdates.RELEASES_URL) }
            prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
            AppUpdates.parseTagged(body, AppUpdates.WEAR_TAG_PREFIX, AppUpdates.Platform.WEAR, currentVersion)?.let { State.Available(it) } ?: State.UpToDate
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Update check failed", e)
            State.Failed("Couldn't check for updates. Check the connection and try again.")
        }
    }

    /** Downloads and hands the APK to the system installer. */
    suspend fun install() {
        if (_state.value is State.NeedsConfirm) return openConfirm()
        val update = (_state.value as? State.Available)?.update
            ?: pending.takeIf { _state.value is State.NeedsPermission } ?: return
        pending = update
        if (!isRelease) {
            _state.value = State.Failed("Updates install on the release build only")
            return
        }
        if (!context.packageManager.canRequestPackageInstalls()) {
            _state.value = State.NeedsPermission
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        // If the app is killed before the update is in, the next start checks again and offers it at once.
        prefs.edit().remove(KEY_LAST_CHECK).apply()
        _state.value = State.Downloading(0)
        try {
            val apk = withContext(Dispatchers.IO) { download(update) }
            _state.value = State.Installing
            withContext(Dispatchers.IO) { commit(apk) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Update install failed", e)
            _state.value = State.Failed("The update didn't download. Try again.")
        }
    }

    /** Back from the "Install unknown apps" screen: carry on if it was allowed. */
    suspend fun resumeAfterPermission() {
        if (_state.value is State.NeedsPermission && context.packageManager.canRequestPackageInstalls()) install()
    }

    private var pending: AvailableUpdate? = null
    private var confirm: Intent? = null
    private var confirmSession = -1

    /** The system asks to confirm. Opening its screen is refused while the watch sleeps, so the state keeps a way back to it. */
    internal fun confirmNeeded(sessionId: Int, intent: Intent) {
        confirm = intent
        confirmSession = sessionId
        _state.value = State.NeedsConfirm
        openConfirm()
    }

    private fun openConfirm() {
        val intent = confirm
        if (intent == null || context.packageManager.packageInstaller.getSessionInfo(confirmSession) == null) {
            _state.value = pending?.let { State.Available(it) } ?: State.Idle
            return
        }
        try {
            // CLEAR_TASK: a confirmation still open for an older try would come to the front instead of this one.
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't open the install confirmation", e)
        }
    }

    internal fun installerResult(status: Int, message: String?) {
        confirm = null
        if (status != PackageInstaller.STATUS_FAILURE_ABORTED) updatesDir.deleteRecursively()
        _state.value = when (status) {
            PackageInstaller.STATUS_SUCCESS -> State.UpToDate
            PackageInstaller.STATUS_FAILURE_ABORTED -> pending?.let { State.Available(it) } ?: State.Idle
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                State.Failed("The watch refused the update: it isn't signed like the installed app. Install it once with adb.")
            else -> State.Failed("The watch couldn't install the update${message?.let { ": $it" } ?: ""}")
        }
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "ZenTask-Wear/$currentVersion")
        c.connectTimeout = 20_000
        c.readTimeout = 20_000
        try {
            if (c.responseCode != 200) error("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private val updatesDir get() = File(context.cacheDir, "updates")

    private fun download(update: AvailableUpdate): File {
        // Only a complete download gets this name: after a cancelled install the next try starts from it.
        val file = File(updatesDir, "zentask-${update.version}.apk")
        if (file.exists()) return file
        updatesDir.deleteRecursively()
        updatesDir.mkdirs()
        val part = File(updatesDir, "zentask.part")
        // GitHub answers with a redirect to its download host; HttpURLConnection follows it (both https).
        val c = URL(update.downloadUrl).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", "ZenTask-Wear/$currentVersion")
        c.connectTimeout = 20_000
        c.readTimeout = 60_000
        try {
            if (c.responseCode != 200) error("HTTP ${c.responseCode}")
            val total = c.contentLengthLong
            var done = 0L
            c.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) _state.value = State.Downloading((done * 100 / total).toInt())
                    }
                }
            }
            if (total > 0 && done != total) error("Got $done of $total bytes")
        } finally {
            c.disconnect()
        }
        check(part.renameTo(file)) { "Couldn't keep the download" }
        return file
    }

    private fun commit(apk: File) {
        val installer = context.packageManager.packageInstaller
        // Sessions left behind by an install nobody confirmed.
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            // No confirmation: an app may update itself silently (Android 12+, with UPDATE_PACKAGES_WITHOUT_USER_ACTION).
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("zentask.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val status = PendingIntent.getBroadcast(
                context, id, Intent(context, WearUpdateInstallReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(status.intentSender)
        }
    }

    companion object {
        private const val TAG = "ZenTaskWearUpdater"
        private const val RELEASE_PACKAGE = "com.vuhpquang.zentask"
        private const val KEY_LAST_CHECK = "lastCheck"
        private const val KEY_KEEP_ON = "keepOn"
        private const val CHECK_EVERY = 6 * 60 * 60 * 1000L
    }
}

/** PackageInstaller's answers: show its confirmation screen, or report the result. */
class WearUpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val updater = (context.applicationContext as WearApplication).zen.updater
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) ?: return
            updater.confirmNeeded(intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1), confirm)
            return
        }
        updater.installerResult(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
    }
}
