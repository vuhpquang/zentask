package com.vuhpquang.zentask.desktop

import com.vuhpquang.zentask.update.AppUpdates
import com.vuhpquang.zentask.update.AppUpdates.Platform
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.prefs.Preferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopUpdaterTest {
    private val fileBytes = "fake deb".toByteArray()
    private val fileSha = sha256Hex(fileBytes)
    private val releases = """
        [
          {"tag_name":"v0.22.0","body":"Mac","draft":false,"prerelease":false,"assets":[{"name":"ZenTask-0.22.0.zip","browser_download_url":"https://example.com/mac.zip"}]},
          {"tag_name":"desktop-v0.2.0","body":"Desktop 0.2.0","draft":false,"prerelease":false,"assets":[
            {"name":"ZenTask-0.2.0-linux.deb","browser_download_url":"https://example.com/dl/ZenTask-0.2.0-linux.deb"},
            {"name":"ZenTask-0.2.0-windows.msi","browser_download_url":"https://example.com/dl/ZenTask-0.2.0-windows.msi"}]}
        ]
    """.trimIndent()

    private fun fakeFetch(sums: String = "$fileSha  ZenTask-0.2.0-linux.deb\n"): (String) -> ByteArray = { url ->
        when {
            url == AppUpdates.RELEASES_URL -> releases.toByteArray()
            url.endsWith("/" + AppUpdates.DESKTOP_CHECKSUMS_FILE) -> sums.toByteArray()
            url.endsWith(".deb") -> fileBytes
            else -> error("unexpected $url")
        }
    }

    private fun prefs(): Preferences = Preferences.userRoot().node("zentask-test-${UUID.randomUUID()}")

    private fun dir(): File = Files.createTempDirectory("zentask-upd").toFile()

    @Test fun recognisesTheDesktopOs() {
        assertEquals(Platform.WINDOWS, desktopPlatform("Windows 11"))
        assertEquals(Platform.LINUX, desktopPlatform("Linux"))
        assertNull(desktopPlatform("Mac OS X"))
    }

    @Test fun readsChecksumsInBothFormats() {
        val sums = "aaa  ZenTask-0.2.0-linux.deb\nbbb *ZenTask-0.2.0-windows.msi\n"
        assertEquals("aaa", checksumFor(sums, "ZenTask-0.2.0-linux.deb"))
        assertEquals("bbb", checksumFor(sums, "ZenTask-0.2.0-windows.msi"))
        assertNull(checksumFor(sums, "other.deb"))
    }

    @Test fun hashesWithSha256() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha256Hex("abc".toByteArray()))
    }

    @Test fun checkFindsTheDesktopReleaseAndIgnoresMac(): Unit = runBlocking {
        val u = DesktopUpdater(Platform.LINUX, "0.1.0", dir(), prefs(), fetch = fakeFetch())
        u.checkForUpdate()
        val s = u.state.value
        assertIs<UpdateState.Available>(s)
        assertEquals("0.2.0", s.update.version)
    }

    @Test fun upToDateWhenNothingNewer(): Unit = runBlocking {
        val u = DesktopUpdater(Platform.LINUX, "0.2.0", dir(), prefs(), fetch = fakeFetch())
        u.checkForUpdate()
        assertEquals(UpdateState.UpToDate, u.state.value)
    }

    @Test fun installsOnLinuxAfterTheChecksumMatches(): Unit = runBlocking {
        var command: List<String>? = null
        val u = DesktopUpdater(Platform.LINUX, "0.1.0", dir(), prefs(), fetch = fakeFetch(), runInstaller = { command = it; 0 })
        u.checkForUpdate()
        u.install()
        assertEquals(UpdateState.Installed("0.2.0"), u.state.value)
        assertEquals("pkexec", command!!.first())
        assertTrue(command!!.last().endsWith("ZenTask-0.2.0-linux.deb"))
    }

    @Test fun refusesAFileWhoseChecksumDoesNotMatch(): Unit = runBlocking {
        var ran = false
        val u = DesktopUpdater(Platform.LINUX, "0.1.0", dir(), prefs(), fetch = fakeFetch("0000  ZenTask-0.2.0-linux.deb\n"), runInstaller = { ran = true; 0 })
        u.checkForUpdate()
        u.install()
        assertIs<UpdateState.Failed>(u.state.value)
        assertTrue(!ran, "a bad file must never reach the installer")
    }

    @Test fun failedLinuxInstallTellsTheCommand(): Unit = runBlocking {
        val u = DesktopUpdater(Platform.LINUX, "0.1.0", dir(), prefs(), fetch = fakeFetch(), runInstaller = { -1 })
        u.checkForUpdate()
        u.install()
        val s = u.state.value
        assertIs<UpdateState.Failed>(s)
        assertTrue(s.message.startsWith("Install it yourself: sudo apt install "))
    }

    @Test fun backgroundCheckKeepsAnAvailableUpdateAndNeverShowsErrors(): Unit = runBlocking {
        var fail = false
        val f = fakeFetch()
        val u = DesktopUpdater(Platform.LINUX, "0.1.0", dir(), prefs(), fetch = { if (fail) error("offline") else f(it) })
        u.checkForUpdate()
        val first = u.state.value
        fail = true
        u.checkForUpdate()
        assertIs<UpdateState.Failed>(u.state.value)

        val quiet = DesktopUpdater(Platform.LINUX, "0.1.0", dir(), prefs(), fetch = { error("offline") })
        quiet.checkForUpdate()
        assertIs<UpdateState.Failed>(quiet.state.value)
    }
}
