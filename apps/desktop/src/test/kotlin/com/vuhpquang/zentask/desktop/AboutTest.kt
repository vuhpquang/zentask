package com.vuhpquang.zentask.desktop

import com.vuhpquang.zentask.desktop.ui.appPicture
import com.vuhpquang.zentask.desktop.ui.updateText
import com.vuhpquang.zentask.update.AppUpdates
import com.vuhpquang.zentask.update.AvailableUpdate
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.util.UUID
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AboutTest {
    private val prefs = Preferences.userRoot().node("zentask-test-${UUID.randomUUID()}")

    @AfterTest fun clean() = prefs.removeNode()

    private fun updater(fetch: (String) -> ByteArray) =
        DesktopUpdater(null, "1.1.0", Files.createTempDirectory("zentask-about").toFile(), prefs, fetch = fetch)

    /** Word for word app-shell's `Author.swift`; the hub's rule is one identity in every app. */
    @Test fun saysWhoMadeIt() {
        assertEquals("Ha Phung Quang Vu", Author.NAME)
        assertEquals("https://vuhpquang.com", Author.WEBSITE)
        assertEquals("https://github.com/vuhpquang", Author.GITHUB)
        assertEquals("https://www.linkedin.com/in/vuhpquang/", Author.LINKEDIN)
        assertEquals("© 2026–2027 Ha Phung Quang Vu", Author.copyright(2026, year = 2027))
        assertEquals("© 2026 Ha Phung Quang Vu", Author.copyright(2026, year = 2026))
    }

    @Test fun linksToTheReleaseOfThisVersion() {
        assertEquals("https://github.com/vuhpquang/zentask/releases/tag/desktop-v${DesktopBuild.VERSION}", ZenTaskApp.RELEASE)
        assertEquals("https://github.com/vuhpquang/zentask/issues/new", ZenTaskApp.NEW_ISSUE)
    }

    @Test fun carriesItsPictures() {
        assertEquals(512f, appPicture("zentask.png").intrinsicSize.width)
        assertEquals(256f, appPicture("author.png").intrinsicSize.width)
    }

    @Test fun neverSaysUpToDateBeforeItLooked() {
        assertEquals("Not checked yet", updateText(UpdateState.Idle))
        assertEquals("ZenTask is up to date", updateText(UpdateState.UpToDate))
        assertEquals("Version 1.2.0 is available", updateText(UpdateState.Available(AvailableUpdate("1.2.0", "", ""))))
    }

    @Test fun readsTheNotesOfItsOwnVersion() = runBlocking {
        val asked = mutableListOf<String>()
        val notes = updater { asked += it; """{"tag_name":"desktop-v1.1.0","body":"## Fixes\n- It starts"}""".toByteArray() }.releaseNotes()
        assertEquals("## Fixes\n- It starts", notes)
        assertEquals(listOf(AppUpdates.TAGGED_URL + "desktop-v1.1.0"), asked)
        assertFailsWith<IllegalStateException> { updater { error("offline") }.releaseNotes() }
        Unit
    }

    @Test fun whatsNewOpensOnceAfterAnUpdate() {
        assertFalse(WhatsNewTracker(prefs, "1.1.0").firstStartOfNewVersion(), "a first start has nothing new")
        assertFalse(WhatsNewTracker(prefs, "1.1.0").firstStartOfNewVersion())
        assertTrue(WhatsNewTracker(prefs, "1.2.0").firstStartOfNewVersion())
        assertFalse(WhatsNewTracker(prefs, "1.2.0").firstStartOfNewVersion())
        assertFalse(WhatsNewTracker(prefs, "1.1.0").firstStartOfNewVersion(), "going back is no news")
    }
}
