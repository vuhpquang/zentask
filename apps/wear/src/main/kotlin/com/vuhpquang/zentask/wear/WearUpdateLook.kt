package com.vuhpquang.zentask.wear

/** What the green update button says and what a tap does. Texts must fit a 40 mm watch at its largest font: one short line each. */
data class UpdateLook(val title: String, val lines: List<String>, val tap: Tap) {
    enum class Tap { INSTALL, KEEP_ON }

    companion object {
        /** Null: no button (nothing to update). */
        fun of(s: WearUpdater.State, keepOn: Boolean): UpdateLook? {
            val screen = if (keepOn) "Screen stays on" else "Tap to keep on"
            return when (s) {
                is WearUpdater.State.Available -> UpdateLook("Update", listOf("${s.update.version} is ready"), Tap.INSTALL)
                is WearUpdater.State.Downloading -> UpdateLook("Downloading", listOf("${s.percent}%", screen), Tap.KEEP_ON)
                WearUpdater.State.Installing -> UpdateLook("Installing…", listOf("App will close", screen), Tap.KEEP_ON)
                WearUpdater.State.NeedsConfirm -> UpdateLook("Confirm", listOf("Tap to install"), Tap.INSTALL)
                WearUpdater.State.NeedsPermission -> UpdateLook("Allow installs", listOf("Then tap again"), Tap.INSTALL)
                else -> null
            }
        }

        fun keepsScreenOn(s: WearUpdater.State, keepOn: Boolean): Boolean =
            keepOn && (s is WearUpdater.State.Downloading || s is WearUpdater.State.Installing)
    }
}
