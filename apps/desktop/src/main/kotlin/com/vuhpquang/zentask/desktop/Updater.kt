package com.vuhpquang.zentask.desktop

import com.vuhpquang.zentask.update.AppUpdates
import com.vuhpquang.zentask.update.AppUpdates.Platform
import com.vuhpquang.zentask.update.AvailableUpdate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.prefs.Preferences

/** The update state the UI shows. Background checks never replace an Available/Failed the user hasn't acted on. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val update: AvailableUpdate) : UpdateState
    data class Downloading(val version: String) : UpdateState
    /** Windows: the installer is running and ZenTask closes so it can replace the files. */
    data class HandedToInstaller(val version: String) : UpdateState
    /** Linux: installed; ZenTask runs the new version after a restart. */
    data class Installed(val version: String) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/** The platform this build runs on, or null when there is no desktop updater for it. */
fun desktopPlatform(osName: String): Platform? = when {
    osName.startsWith("Windows", ignoreCase = true) -> Platform.WINDOWS
    osName.equals("Linux", ignoreCase = true) -> Platform.LINUX
    else -> null
}

/** The checksum listed for [fileName] in a `sha256sum` file ("<hex>  <name>", binary mode "*name" too), or null. */
fun checksumFor(sums: String, fileName: String): String? = sums.lineSequence()
    .map { it.trim().split(Regex("\\s+"), limit = 2) }
    .firstOrNull { it.size == 2 && it[1].removePrefix("*") == fileName }
    ?.get(0)?.lowercase()

fun sha256Hex(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

/**
 * In-app update for the Windows and Linux app. Finds the newest `desktop-vX.Y.Z` GitHub release (never Latest, so the
 * Mac and phone updaters don't see it), downloads this platform's file, checks it against the release's SHA256SUMS and
 * hands it to the system: `msiexec` on Windows, `pkexec apt-get install` on Linux (one password prompt).
 * Nothing installs by itself; a check runs 10 s after start and then every 6 h while "check automatically" is on.
 */
class DesktopUpdater(
    private val platform: Platform?,
    private val currentVersion: String,
    private val dataDir: File,
    private val prefs: Preferences,
    private val fetch: (String) -> ByteArray = ::httpGet,
    private val runInstaller: (List<String>) -> Int = ::runProcess,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Off = no background checks; a manual "Check for updates" still works. */
    var autoCheck: Boolean
        get() = prefs.getBoolean(KEY_AUTO, true)
        set(value) = prefs.putBoolean(KEY_AUTO, value)

    fun start(scope: CoroutineScope) {
        if (platform == null) return
        scope.launch {
            delay(STARTUP_DELAY)
            while (true) {
                if (autoCheck && now() - prefs.getLong(KEY_LAST_CHECK, 0) >= CHECK_EVERY) backgroundCheck()
                delay(CHECK_EVERY)
            }
        }
    }

    /** The user pressed "Check for updates": errors are shown. */
    suspend fun checkForUpdate() = checkNow(silent = false)

    private suspend fun backgroundCheck() {
        val s = _state.value
        if (s !is UpdateState.Idle && s !is UpdateState.UpToDate) return
        checkNow(silent = true)
    }

    private suspend fun checkNow(silent: Boolean) {
        val p = platform ?: return
        val s = _state.value
        if (s is UpdateState.Checking || s is UpdateState.Downloading || s is UpdateState.HandedToInstaller) return
        if (!silent) _state.value = UpdateState.Checking
        try {
            val body = withContext(Dispatchers.IO) { fetch(AppUpdates.RELEASES_URL).decodeToString() }
            prefs.putLong(KEY_LAST_CHECK, now())
            val update = AppUpdates.parseTagged(body, AppUpdates.DESKTOP_TAG_PREFIX, p, currentVersion)
            _state.value = if (update != null) UpdateState.Available(update) else UpdateState.UpToDate
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!silent) _state.value = UpdateState.Failed("Couldn't check for updates. Check the connection and try again.")
        }
    }

    /** Downloads the update, verifies it, and hands it to the system installer. */
    suspend fun install() {
        val p = platform ?: return
        val update = (_state.value as? UpdateState.Available)?.update ?: return
        _state.value = UpdateState.Downloading(update.version)
        try {
            val file = withContext(Dispatchers.IO) { download(update, p) }
            _state.value = withContext(Dispatchers.IO) { hand(update, p, file) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.value = UpdateState.Failed("The update didn't download or didn't check out. Try again.")
        }
    }

    private fun download(update: AvailableUpdate, p: Platform): File {
        val name = AppUpdates.assetName(p, update.version)
        val file = File(File(dataDir, "updates").apply { mkdirs() }, name)
        val bytes = fetch(update.downloadUrl)
        val sums = fetch(update.downloadUrl.substringBeforeLast('/') + "/" + AppUpdates.DESKTOP_CHECKSUMS_FILE).decodeToString()
        val expected = checksumFor(sums, name) ?: error("$name is not in ${AppUpdates.DESKTOP_CHECKSUMS_FILE}")
        check(sha256Hex(bytes) == expected) { "checksum mismatch for $name" }
        file.writeBytes(bytes)
        return file
    }

    private fun hand(update: AvailableUpdate, p: Platform, file: File): UpdateState = when (p) {
        Platform.WINDOWS -> {
            // Starts the installer and returns; the caller closes ZenTask so the files can be replaced.
            ProcessBuilder("msiexec", "/i", file.absolutePath, "/passive").start()
            UpdateState.HandedToInstaller(update.version)
        }
        Platform.LINUX -> {
            val code = runInstaller(listOf("pkexec", "apt-get", "install", "-y", file.absolutePath))
            if (code == 0) UpdateState.Installed(update.version)
            else UpdateState.Failed("Install it yourself: sudo apt install ${file.absolutePath}")
        }
        else -> UpdateState.Failed("No updater for this system.")
    }

    companion object {
        private const val KEY_AUTO = "updates.autoCheck"
        private const val KEY_LAST_CHECK = "updates.lastCheck"
        private const val STARTUP_DELAY = 10_000L
        private const val CHECK_EVERY = 6 * 60 * 60 * 1000L

        private fun httpGet(url: String): ByteArray {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 15_000
            c.readTimeout = 60_000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "ZenTask-Desktop")
            c.setRequestProperty("Accept", "application/vnd.github+json")
            try {
                check(c.responseCode in 200..299) { "HTTP ${c.responseCode} for $url" }
                return c.inputStream.use { it.readBytes() }
            } finally {
                c.disconnect()
            }
        }

        private fun runProcess(command: List<String>): Int = try {
            ProcessBuilder(command).inheritIO().start().waitFor()
        } catch (_: java.io.IOException) {
            -1 // pkexec missing: the message tells the user the command to run
        }
    }
}
