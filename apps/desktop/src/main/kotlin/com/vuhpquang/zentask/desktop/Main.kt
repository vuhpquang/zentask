package com.vuhpquang.zentask.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.vuhpquang.zentask.ZenTaskCore
import com.vuhpquang.zentask.lists.ViewOptions
import com.vuhpquang.zentask.sync.SyncStatus
import com.vuhpquang.zentask.tasks.SmartList
import com.vuhpquang.zentask.tasks.TaskFilter
import com.vuhpquang.zentask.tasks.TaskIndex
import com.vuhpquang.zentask.tasks.TaskRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File
import java.net.InetAddress
import java.util.prefs.Preferences

fun main() = application {
    val state = remember { DesktopState.open() }
    Window(
        onCloseRequest = {
            state.core.stopSync()
            exitApplication()
        },
        title = "ZenTask",
        state = rememberWindowState(width = 960.dp, height = 680.dp),
    ) {
        MaterialTheme {
            Surface(Modifier.fillMaxSize()) {
                if (state.signedIn) TodayScreen(state) else LoginScreen(state)
            }
        }
    }
}

/** The app's one core and its device token. The token lives in the user's preferences (never in the database). */
class DesktopState(val core: ZenTaskCore, private val prefs: Preferences) {
    var signedIn by mutableStateOf(false)
        private set

    init {
        prefs.get(TOKEN_KEY, null)?.let { token ->
            core.token = token
            signedIn = true
            core.startSync()
        }
    }

    /** Returns null when signed in, else the message to show. */
    suspend fun signIn(password: String): String? = try {
        val token = core.login(password, deviceName())
        prefs.put(TOKEN_KEY, token)
        signedIn = true
        core.startSync()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e.message?.contains("401") == true) "Wrong password" else "Couldn't reach the ZenTask server (${e.message ?: e::class.simpleName})"
    }

    fun signOut() {
        core.stopSync()
        core.token = null
        prefs.remove(TOKEN_KEY)
        signedIn = false
    }

    companion object {
        private const val TOKEN_KEY = "server.token"

        fun open(): DesktopState {
            val dir = dataDir(System.getProperty("os.name"), System.getProperty("user.home"), System.getenv())
            dir.mkdirs()
            val core = ZenTaskCore(dbPath = File(dir, "zentask.db").absolutePath)
            return DesktopState(core, Preferences.userRoot().node("com/vuhpquang/zentask"))
        }

        private fun deviceName(): String = try {
            "Desktop · " + InetAddress.getLocalHost().hostName
        } catch (_: Exception) {
            "Desktop"
        }
    }
}

@Composable
private fun LoginScreen(state: DesktopState) {
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("ZenTask", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text("Sign in with your server password", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it; error = null },
            label = { Text("Password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.width(320.dp),
        )
        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(16.dp))
        Button(
            enabled = password.isNotBlank() && !busy,
            onClick = {
                busy = true
                scope.launch {
                    error = state.signIn(password)
                    busy = false
                }
            },
        ) { Text(if (busy) "Signing in…" else "Sign in") }
    }
}

@Composable
private fun TodayScreen(state: DesktopState) {
    val core = state.core
    val scope = rememberCoroutineScope()
    var index by remember { mutableStateOf<TaskIndex?>(null) }
    var draft by remember { mutableStateOf("") }
    val sync by core.syncStatus.collectAsState()
    val filter = TaskFilter.Smart(SmartList.TODAY)

    // Reload on every local or synced change (the core emits after each write).
    LaunchedEffect(Unit) {
        core.recordChanges.collect { index = core.loadIndex() }
    }
    LaunchedEffect(Unit) { index = core.loadIndex() }

    val rows: List<TaskRow> = index?.let { idx -> core.sections(idx, filter, ViewOptions()).flatMap { it.rows } }.orEmpty()

    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Today", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            Text(syncLabel(sync), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.width(12.dp))
            OutlinedButton(onClick = { core.requestSync() }) { Text("Sync now") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = { state.signOut() }) { Text("Sign out") }
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text("Add a task for today") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Button(
                enabled = draft.isNotBlank(),
                onClick = {
                    val idx = index ?: return@Button
                    core.quickAdd(draft, filter, idx.projects, emptySet())
                    draft = ""
                },
            ) { Text("Add") }
        }
        Spacer(Modifier.height(16.dp))
        if (rows.isEmpty()) {
            Text("Nothing planned for today.", style = MaterialTheme.typography.bodyMedium)
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(rows, key = { it.task.id }) { row ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = false, onCheckedChange = { core.actions.complete(row.task.id) })
                        Text(row.task.title, modifier = Modifier.weight(1f))
                        Text(row.projectName, style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

private fun syncLabel(status: SyncStatus): String = when (status) {
    SyncStatus.Idle -> "Not synced yet"
    SyncStatus.Syncing -> "Syncing…"
    is SyncStatus.Synced -> "Synced"
    is SyncStatus.Failed -> "Sync failed: ${status.message}"
}
