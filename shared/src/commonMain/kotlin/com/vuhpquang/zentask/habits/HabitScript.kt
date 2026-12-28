package com.vuhpquang.zentask.habits

import com.vuhpquang.zentask.model.ZenJson
import kotlinx.serialization.Serializable

/**
 * A command a habit runs on the Mac, stored as JSON in `Habit.script`. Habits sync, so a command can come from another
 * device: the Mac only runs one that was approved on it (see the Mac's `ScriptRunner`).
 */
@Serializable
data class HabitScript(
    val cmd: String = "",
    /** [CLICK], [ASK] or [AUTO]. */
    val mode: String = ASK,
    /** Exit code 0 checks the habit in. */
    val checkIn: Boolean = true,
    val tellFail: Boolean = true,
    /** Minutes. */
    val stopAfter: Int = 10,
) {
    /** The habit's reminder asks before running. */
    val asks: Boolean get() = mode == ASK
    val isAutomatic: Boolean get() = mode == AUTO

    fun encode(): String = ZenJson.encodeToString(serializer(), this)

    companion object {
        /** Only the Run button. */
        const val CLICK = "click"
        /** The reminder asks: Run or Later. */
        const val ASK = "ask"
        /** Runs when the reminder rule fires. */
        const val AUTO = "auto"
        val STOPS = listOf(2, 5, 10, 30, 60)

        /** Null when there is no command or it can't be read. */
        fun parse(json: String?): HabitScript? {
            if (json.isNullOrBlank()) return null
            return runCatching { ZenJson.decodeFromString(serializer(), json) }.getOrNull()?.takeIf { it.cmd.isNotBlank() }
        }
    }
}
