package com.vuhpquang.zentask.desktop

import java.io.File

/**
 * Where the desktop app keeps its database. Windows: %APPDATA%\ZenTask, Linux: ~/.local/share/zentask
 * (or $XDG_DATA_HOME), macOS: ~/Library/Application Support/ZenTask. Pure: the OS, home and env are arguments.
 */
fun dataDir(osName: String, home: String, env: Map<String, String>): File = when {
    osName.startsWith("Windows", ignoreCase = true) ->
        File(env["APPDATA"]?.takeIf { it.isNotBlank() } ?: "$home\\AppData\\Roaming", "ZenTask")
    osName.startsWith("Mac", ignoreCase = true) ->
        File(home, "Library/Application Support/ZenTask")
    else -> File(env["XDG_DATA_HOME"]?.takeIf { it.isNotBlank() } ?: "$home/.local/share", "zentask")
}
