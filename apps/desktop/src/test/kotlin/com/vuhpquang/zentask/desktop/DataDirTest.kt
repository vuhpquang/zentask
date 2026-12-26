package com.vuhpquang.zentask.desktop

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class DataDirTest {
    @Test
    fun windowsUsesAppData() {
        assertEquals(File("C:\\Users\\me\\AppData\\Roaming", "ZenTask"), dataDir("Windows 11", "C:\\Users\\me", mapOf("APPDATA" to "C:\\Users\\me\\AppData\\Roaming")))
    }

    @Test
    fun linuxFollowsXdg() {
        assertEquals(File("/home/me/.local/share", "zentask"), dataDir("Linux", "/home/me", emptyMap()))
        assertEquals(File("/data/xdg", "zentask"), dataDir("Linux", "/home/me", mapOf("XDG_DATA_HOME" to "/data/xdg")))
    }

    @Test
    fun macUsesApplicationSupport() {
        assertEquals(File("/Users/me/Library/Application Support/ZenTask"), dataDir("Mac OS X", "/Users/me", emptyMap()))
    }
}
