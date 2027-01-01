package com.vuhpquang.zentask.desktop

import com.vuhpquang.zentask.update.AppUpdates
import java.time.Year
import java.util.prefs.Preferences

/** Who ZenTask for Windows and Linux is. The Mac's values are in `AppShell+ZenTask.swift`; keep the tagline the same. */
object ZenTaskApp {
    const val TAGLINE = "Your tasks, habits and calendar, calm and in one place."
    const val VERSION = DesktopBuild.VERSION
    const val FIRST_YEAR = 2026
    const val SOURCE = "https://github.com/${AppUpdates.REPO}"
    const val NEW_ISSUE = "$SOURCE/issues/new"
    const val RELEASE = "$SOURCE/releases/tag/${AppUpdates.DESKTOP_TAG_PREFIX}$VERSION"
}

/**
 * Author identity shared by all of the owner's apps: copied verbatim from app-shell's `Author`
 * (github.com/vuhpquang/app-shell, Sources/AppShellCore/Author.swift), hub rule `.claude/rules/app-shell.md`.
 */
object Author {
    const val NAME = "Ha Phung Quang Vu"
    const val WEBSITE = "https://vuhpquang.com"
    const val GITHUB = "https://github.com/vuhpquang"
    const val LINKEDIN = "https://www.linkedin.com/in/vuhpquang/"

    /** "© 2026 Ha Phung Quang Vu", or "© 2025–2026 …" when the first year is older. */
    fun copyright(firstYear: Int, year: Int = Year.now().value): String = "© ${if (firstYear < year) "$firstYear–$year" else "$year"} $NAME"
}

/**
 * What's New opens once by itself in a new version (app-shell's `WhatsNewTracker`). Nothing recorded yet = a first
 * start: the version is recorded and nothing shown.
 */
class WhatsNewTracker(private val prefs: Preferences, private val current: String) {
    /** Call once at launch: whether this version's notes are to be shown. */
    fun firstStartOfNewVersion(): Boolean {
        val last = prefs.get(KEY, null)
        prefs.put(KEY, current)
        return last != null && AppUpdates.isNewer(current, last)
    }

    private companion object {
        const val KEY = "whatsNew.lastSeen"
    }
}
