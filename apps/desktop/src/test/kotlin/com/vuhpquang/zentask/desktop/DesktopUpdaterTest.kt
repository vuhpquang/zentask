package com.vuhpquang.zentask.desktop

import com.vuhpquang.zentask.update.AppUpdates
import com.vuhpquang.zentask.update.AppUpdates.Platform
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64
import java.util.UUID
import java.util.prefs.Preferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopUpdaterTest {
    private val fileBytes = "fake deb".toByteArray()
    private val fileSha = sha256Hex(fileBytes)

    /** A throwaway signing key: the app is built with the owner's real public key, the tests sign with this one. */
    private val keyPair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    private val publicB64: String = Base64.getEncoder().encodeToString(keyPair.public.encoded.takeLast(32).toByteArray())

    private fun sign(bytes: ByteArray): ByteArray = Signature.getInstance("Ed25519").run {
        initSign(keyPair.private)
        update(bytes)
        sign()
    }

    private val releases = """
        [
          {"tag_name":"v0.22.0","body":"Mac","draft":false,"prerelease":false,"assets":[{"name":"ZenTask-0.22.0.zip","browser_download_url":"https://example.com/mac.zip"}]},
          {"tag_name":"desktop-v0.2.0","body":"Desktop 0.2.0","draft":false,"prerelease":false,"assets":[
            {"name":"ZenTask-0.2.0-linux.deb","browser_download_url":"https://example.com/dl/ZenTask-0.2.0-linux.deb"},
            {"name":"ZenTask-0.2.0-windows.msi","browser_download_url":"https://example.com/dl/ZenTask-0.2.0-windows.msi"}]}
        ]
    """.trimIndent()

    /** Serves the release list, a signed (or not) checksum file, and the bundle. */
    private fun fakeFetch(sums: String = "$fileSha  ZenTask-0.2.0-linux.deb\n", signWith: (ByteArray) -> ByteArray = ::sign): (String) -> ByteArray {
        val sumsBytes = sums.toByteArray()
        val sig = signWith(sumsBytes)
        return { url ->
            when {
                url == AppUpdates.RELEASES_URL -> releases.toByteArray()
                url.endsWith("/" + AppUpdates.DESKTOP_CHECKSUMS_FILE) -> sumsBytes
                url.endsWith("/" + AppUpdates.DESKTOP_CHECKSUMS_SIGNATURE) -> sig
                url.endsWith(".deb") -> fileBytes
                else -> error("unexpected $url")
            }
        }
    }

    private fun prefs(): Preferences = Preferences.userRoot().node("zentask-test-${UUID.randomUUID()}")

    private fun dir(): File = Files.createTempDirectory("zentask-upd").toFile()

    private fun updater(
        platform: Platform? = Platform.LINUX,
        fetch: (String) -> ByteArray = fakeFetch(),
        runInstaller: (List<String>) -> Int = { 0 },
    ) = DesktopUpdater(platform, "0.1.0", dir(), prefs(), publicKeyB64 = publicB64, fetch = fetch, runInstaller = runInstaller)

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

    @Test fun verifiesEd25519SignaturesOnly() {
        val msg = "hello".toByteArray()
        val sig = sign(msg)
        assertTrue(verifyEd25519(publicB64, msg, sig))
        assertFalse(verifyEd25519(publicB64, "hellO".toByteArray(), sig))
        assertFalse(verifyEd25519(publicB64, msg, sig.copyOf().also { it[0] = (it[0] + 1).toByte() }))
    }

    @Test fun theShippedKeyIsAn32ByteEd25519Key() {
        assertEquals(32, Base64.getDecoder().decode(DESKTOP_PUBLIC_KEY_B64).size)
    }

    @Test fun checkFindsTheDesktopReleaseAndIgnoresMac(): Unit = runBlocking {
        val u = updater()
        u.checkForUpdate()
        val s = u.state.value
        assertIs<UpdateState.Available>(s)
        assertEquals("0.2.0", s.update.version)
    }

    @Test fun upToDateWhenNothingNewer(): Unit = runBlocking {
        val u = DesktopUpdater(Platform.LINUX, "0.2.0", dir(), prefs(), publicKeyB64 = publicB64, fetch = fakeFetch())
        u.checkForUpdate()
        assertEquals(UpdateState.UpToDate, u.state.value)
    }

    @Test fun installsOnLinuxAfterTheSignatureAndChecksumMatch(): Unit = runBlocking {
        var command: List<String>? = null
        val u = updater(runInstaller = { command = it; 0 })
        u.checkForUpdate()
        u.install()
        assertEquals(UpdateState.Installed("0.2.0"), u.state.value)
        val c = command!!
        assertEquals(listOf("pkexec", "sh", "-c"), c.take(3))
        assertEquals(fileSha, c.last())
        assertTrue(c[c.size - 2].endsWith("ZenTask-0.2.0-linux.deb"))
    }

    @Test fun refusesChecksumsThatAreNotSigned(): Unit = runBlocking {
        var ran = false
        val forged = fakeFetch(sums = "0000  ZenTask-0.2.0-linux.deb\n", signWith = { bytes ->
            // Signed by someone else's key: the signature must not verify with ZenTask's key.
            val other = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
            Signature.getInstance("Ed25519").run { initSign(other.private); update(bytes); sign() }
        })
        val u = updater(fetch = forged, runInstaller = { ran = true; 0 })
        u.checkForUpdate()
        u.install()
        assertIs<UpdateState.Failed>(u.state.value)
        assertFalse(ran, "unsigned checksums must never reach the installer")
    }

    @Test fun refusesABundleThatDoesNotMatchTheSignedChecksum(): Unit = runBlocking {
        var ran = false
        val u = updater(fetch = fakeFetch(sums = "0000  ZenTask-0.2.0-linux.deb\n"), runInstaller = { ran = true; 0 })
        u.checkForUpdate()
        u.install()
        assertIs<UpdateState.Failed>(u.state.value)
        assertFalse(ran, "a bundle that fails its checksum must never reach the installer")
    }

    @Test fun failedLinuxInstallSaysToTryAgain(): Unit = runBlocking {
        val u = updater(runInstaller = { -1 })
        u.checkForUpdate()
        u.install()
        val s = u.state.value
        assertIs<UpdateState.Failed>(s)
        assertTrue(s.message.contains("Try again"))
    }

    @Test fun rootStepChecksItsOwnCopyBeforeInstalling() {
        // The installer runs as root on a copy in a directory only root can write; the hash is checked on that copy.
        assertTrue(ROOT_INSTALL_SCRIPT.contains("mktemp -d"))
        assertTrue(ROOT_INSTALL_SCRIPT.indexOf("sha256sum -c") < ROOT_INSTALL_SCRIPT.indexOf("apt-get install"))
        assertTrue(ROOT_INSTALL_SCRIPT.contains("cp -- \"\$1\""))
    }

    @Test fun aManualCheckShowsTheError(): Unit = runBlocking {
        val u = DesktopUpdater(Platform.LINUX, "0.1.0", dir(), prefs(), publicKeyB64 = publicB64, fetch = { error("offline") })
        u.checkForUpdate()
        assertIs<UpdateState.Failed>(u.state.value)
    }
}
