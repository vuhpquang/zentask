package com.vuhpquang.zentask.android

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.vuhpquang.zentask.habits.Stamp
import com.vuhpquang.zentask.notify.Snooze
import com.vuhpquang.zentask.tasks.PlannedReminder
import com.vuhpquang.zentask.tasks.isOpen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Notifications as exact alarms, planned by the shared `NotificationPlanner` (the same ones the Mac shows): task
 * and habit reminders, countdowns and the morning summary.
 * [sync] is called after every index reload: alarms for reminders that are gone are cancelled, the rest are
 * (re)set. The set of scheduled ids is kept in preferences, because AlarmManager can't list its alarms.
 * Alarms don't survive a reboot or an update; [BootReceiver] sets them all again.
 */
class Reminders(private val context: Context) {
    private val prefs = context.getSharedPreferences("zentask.reminders", Context.MODE_PRIVATE)
    private val alarms = context.getSystemService(AlarmManager::class.java)

    /**
     * Arms [planned] and cancels alarms for reminders that are gone. Only alarms whose time changed are set again,
     * unless [force] (after a reboot or an app update, when the system has dropped every alarm).
     */
    @Synchronized
    fun sync(planned: List<PlannedReminder>, force: Boolean = false) {
        val armed: Map<String, String> = prefs.getStringSet(KEY_ARMED, emptySet()).orEmpty().mapNotNull { e ->
            val cut = e.lastIndexOf('=')
            if (cut <= 0) null else e.substring(0, cut) to e.substring(cut + 1)
        }.toMap()
        val wanted = planned.associate { it.id to armedAs(it) }
        for (id in armed.keys - wanted.keys) alarms.cancel(pending(id, null))
        for (r in planned) {
            if (!force && armed[r.id] == wanted[r.id]) continue
            val pi = pending(r.id, r)
            if (alarms.canScheduleExactAlarms()) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.fireAt, pi)
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.fireAt, pi)
            }
        }
        // The planner looks two weeks ahead: wake twice a day to plan again even if the app isn't opened.
        alarms.setAndAllowWhileIdle(AlarmManager.RTC, System.currentTimeMillis() + REPLAN_EVERY, replanIntent())
        prefs.edit().putStringSet(KEY_ARMED, wanted.map { (id, at) -> "$id=$at" }.toSet()).remove(KEY_OLD_IDS).apply()
    }

    /** What was armed: its time, and for a subscription its words too, which a new price changes. */
    private fun armedAs(r: PlannedReminder): String = if (SubNotices.isSub(r.kind)) "${r.fireAt}#${"${r.title}|${r.body}".hashCode()}" else "${r.fireAt}"

    private fun pending(id: String, r: PlannedReminder?): PendingIntent {
        val intent = if (r != null) fireIntent(context, r) else Intent(context, ReminderReceiver::class.java).setAction(ACTION_FIRE).setData(uri(id))
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** Shows the same notification again at [at]. Snoozes use their own `zs.` ids, so [sync] leaves them alone. */
    fun snooze(fire: Intent, at: Long) {
        val id = fire.data?.schemeSpecificPart.orEmpty().removePrefix("zs.")
        val again = Intent(fire).setAction(ACTION_FIRE).setData(android.net.Uri.parse("zentask-reminder:zs.$id"))
        val pi = PendingIntent.getBroadcast(context, 0, again, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    /** The end of a pomo: saves it and says so, even when the app isn't open. */
    fun armFocusEnd(at: Long) {
        if (alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, focusIntent())
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, focusIntent())
    }

    fun cancelFocusEnd() = alarms.cancel(focusIntent())

    private fun focusIntent(): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, ReminderReceiver::class.java).setAction(ACTION_FOCUS_END),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun replanIntent(): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, ReminderReceiver::class.java).setAction(ACTION_REPLAN),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        private const val KEY_ARMED = "armed"
        private const val KEY_OLD_IDS = "scheduled"
        private const val REPLAN_EVERY = 12 * 60 * 60 * 1000L
        const val ACTION_REPLAN = "com.vuhpquang.zentask.REMINDER_REPLAN"
        const val ACTION_FOCUS_END = "com.vuhpquang.zentask.FOCUS_END"
        /** Task notifications use the task id's hash; this one is fixed. */
        const val FOCUS_NOTIFICATION_ID = 0x5A3E
        const val CHANNEL = "reminders"
        /** "Like an alarm": the phone's alarm sound, which Do Not Disturb lets through by default. */
        const val CHANNEL_LOUD = "reminders.loud"
        const val ACTION_FIRE = "com.vuhpquang.zentask.REMINDER"
        const val ACTION_DONE = "com.vuhpquang.zentask.REMINDER_DONE"
        const val ACTION_CHECK_IN = "com.vuhpquang.zentask.REMINDER_CHECK_IN"
        const val ACTION_SNOOZE = "com.vuhpquang.zentask.REMINDER_SNOOZE"
        /** An answer to "Clean today?" / "How long today?" ([EXTRA_ANSWER]: [ANSWER_CLEAN], [ANSWER_SLIP] or the amount). */
        const val ACTION_ANSWER = "com.vuhpquang.zentask.REMINDER_ANSWER"
        const val EXTRA_ANSWER = "answer"
        const val ANSWER_CLEAN = "clean"
        const val ANSWER_SLIP = "slip"
        const val EXTRA_TASK = "taskId"
        const val EXTRA_TITLE = "title"
        const val EXTRA_KIND = "kind"
        const val EXTRA_BODY = "body"
        const val EXTRA_HABIT = "habitId"
        const val EXTRA_STAMP = "stamp"
        const val EXTRA_COUNTDOWN = "countdownId"
        const val EXTRA_PLACE = "placeId"
        const val EXTRA_SUB = "subId"
        /** The names of its buttons (`SubReminders.PAID`, …). */
        const val EXTRA_BUTTONS = "buttons"
        const val EXTRA_SNOOZE = "snooze"
        const val EXTRA_LOUD = "loud"
        /** The notification's own id (`zt.…`), carried to the snooze so it can be shown again. */
        const val EXTRA_ID = "id"

        fun createChannel(context: Context) {
            val channel = NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH)
            channel.description = "Task and habit reminders, countdowns and the daily summary"
            val loud = NotificationChannel(CHANNEL_LOUD, "Like an alarm", NotificationManager.IMPORTANCE_HIGH)
            loud.description = "Reminders set to sound like an alarm"
            loud.setSound(android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM),
                android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            loud.enableVibration(true)
            context.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(channel, loud))
        }

        private fun uri(id: String) = android.net.Uri.parse("zentask-reminder:$id")

        /** What [r]'s alarm sends, also to show it right away. */
        fun fireIntent(context: Context, r: PlannedReminder): Intent =
            putReminder(Intent(context, ReminderReceiver::class.java).setAction(ACTION_FIRE).setData(uri(r.id)), r)

        fun putReminder(intent: Intent, r: PlannedReminder): Intent = intent
            .putExtra(EXTRA_ID, r.id).putExtra(EXTRA_KIND, r.kind).putExtra(EXTRA_TASK, r.taskId).putExtra(EXTRA_TITLE, r.title)
            .putExtra(EXTRA_BODY, r.body).putExtra(EXTRA_HABIT, r.habitId).putExtra(EXTRA_STAMP, r.stamp).putExtra(EXTRA_COUNTDOWN, r.countdownId)
            .putExtra(EXTRA_PLACE, r.placeId).putExtra(EXTRA_LOUD, r.loud).putExtra(EXTRA_SUB, r.subId).putExtra(EXTRA_BUTTONS, r.buttons.toTypedArray())

        /** Stable per task, so a second reminder for the same task replaces the first notification. */
        fun notificationId(taskId: String): Int = taskId.hashCode()

        /** Stable per item: a habit's reminders replace each other, as do a countdown's and the summary. */
        fun notificationId(intent: Intent): Int = when (intent.getStringExtra(EXTRA_KIND) ?: PlannedReminder.KIND_TASK) {
            PlannedReminder.KIND_HABIT -> ("habit:" + intent.getStringExtra(EXTRA_HABIT)).hashCode()
            PlannedReminder.KIND_ASK -> ("ask:" + intent.getStringExtra(EXTRA_HABIT)).hashCode()
            PlannedReminder.KIND_COUNTDOWN -> ("countdown:" + intent.getStringExtra(EXTRA_COUNTDOWN)).hashCode()
            PlannedReminder.KIND_SUMMARY -> SUMMARY_NOTIFICATION_ID
            else -> notificationId(intent.getStringExtra(EXTRA_TASK).orEmpty())
        }

        const val SUMMARY_NOTIFICATION_ID = 0x5A40
    }
}

/** Shows the reminder, or handles its "Done" button. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val zen = (context.applicationContext as ZenTaskApplication).zen
        if (intent.action == Reminders.ACTION_REPLAN) {
            val result = goAsync()
            CoroutineScope(Dispatchers.Default).launch {
                try { zen.rescheduleReminders(force = false) } finally { result.finish() }
            }
            return
        }
        if (intent.action == Reminders.ACTION_FOCUS_END) {
            if (zen.finishPomoIfDue()) showFocusDone(context)
            return
        }
        when (intent.action) {
            Reminders.ACTION_DONE -> {
                val taskId = intent.getStringExtra(Reminders.EXTRA_TASK) ?: return
                zen.core.task(taskId)?.takeIf { it.isOpen }?.let { zen.core.actions.complete(taskId) }
                NotificationManagerCompat.from(context).cancel(Reminders.notificationId(intent))
            }
            Reminders.ACTION_CHECK_IN -> {
                val habitId = intent.getStringExtra(Reminders.EXTRA_HABIT) ?: return
                zen.markDone(habitId, intent.getIntExtra(Reminders.EXTRA_STAMP, 0))
                NotificationManagerCompat.from(context).cancel(Reminders.notificationId(intent))
            }
            Reminders.ACTION_ANSWER -> {
                val habitId = intent.getStringExtra(Reminders.EXTRA_HABIT) ?: return
                HabitNotices.answer(zen, habitId, intent.getIntExtra(Reminders.EXTRA_STAMP, 0), intent.getStringExtra(Reminders.EXTRA_ANSWER).orEmpty())
                NotificationManagerCompat.from(context).cancel(Reminders.notificationId(intent))
            }
            Reminders.ACTION_SNOOZE -> {
                val option = intent.getStringExtra(Reminders.EXTRA_SNOOZE) ?: Snooze.FIFTEEN_MINUTES
                zen.snooze(intent, zen.core.snoozeUntil(option))
                NotificationManagerCompat.from(context).cancel(Reminders.notificationId(intent))
            }
            SubNotices.ACTION_PAID, SubNotices.ACTION_TOMORROW, SubNotices.ACTION_KEEP -> SubNotices.answer(context, zen, intent)
            Reminders.ACTION_FIRE -> if (!SubNotices.isSub(intent.getStringExtra(Reminders.EXTRA_KIND))) fire(context, zen, intent) else {
                val result = goAsync()
                CoroutineScope(Dispatchers.Default).launch {
                    try { SubNotices.arrive(context, zen, intent) } finally { result.finish() }
                }
            }
        }
    }

    private fun showFocusDone(context: Context) {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, Reminders.CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Focus session done")
            .setContentText("Time for a break")
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try { nm.notify(Reminders.FOCUS_NOTIFICATION_ID, n) } catch (_: SecurityException) {}
    }

    companion object {
        /** Shows what [intent] ([Reminders.fireIntent]) is about, unless it is settled by now. */
        fun fire(context: Context, zen: ZenApp, intent: Intent) {
            val prefs = zen.core.notificationPrefs()
            val title = intent.getStringExtra(Reminders.EXTRA_TITLE).orEmpty()
            val body = intent.getStringExtra(Reminders.EXTRA_BODY).orEmpty()
            when (intent.getStringExtra(Reminders.EXTRA_KIND) ?: PlannedReminder.KIND_TASK) {
                PlannedReminder.KIND_HABIT -> HabitNotices.fire(context, zen, intent, ask = false)
                PlannedReminder.KIND_ASK -> HabitNotices.fire(context, zen, intent, ask = true)
                HabitNotices.KIND_LIVE -> HabitNotices.liveTime(context, zen, intent.getStringExtra(Reminders.EXTRA_ID).orEmpty())
                PlannedReminder.KIND_COUNTDOWN -> Notices.post(context, intent, title, body, prefs.sound, Notices.SNOOZES)
                PlannedReminder.KIND_SUMMARY -> Notices.post(context, intent, title, body, prefs.sound)
                PlannedReminder.KIND_SUB, PlannedReminder.KIND_SUB_ASK, PlannedReminder.KIND_SUB_SUMMARY -> SubNotices.show(context, zen, intent)
                // An "at the place, between" window opens: remind only if the phone is already there.
                PlannedReminder.KIND_PLACE_WINDOW ->
                    LocationReminders.windowOpened(context, intent.getStringExtra(Reminders.EXTRA_PLACE).orEmpty())
                else -> {
                    val taskId = intent.getStringExtra(Reminders.EXTRA_TASK) ?: return
                    val task = zen.core.task(taskId)
                    if (task == null || !task.isOpen || task.deleted || task.trashedAt != null) return
                    // A rule says itself when a place silences a time.
                    if (task.remindWhen == null && com.vuhpquang.zentask.tasks.ReminderPlanner.mutedByPlace(task, zen.core.todayStamp())) return
                    Notices.post(context, intent, task.title.ifBlank { title }, "Task reminder", prefs.sound, listOf(Notices.Button("Done", Reminders.ACTION_DONE)) + Notices.SNOOZES,
                        loud = intent.getBooleanExtra(Reminders.EXTRA_LOUD, false))
                }
            }
        }
    }
}

/** Posting a reminder: tapping opens the task, the page or the app; up to three buttons. */
object Notices {
    /** [action] goes back to [ReminderReceiver] with everything the notification carried, plus [extras]. */
    class Button(val label: String, val action: String, val extras: Intent.() -> Unit = {})

    private fun snooze(label: String, option: String) = Button(label, Reminders.ACTION_SNOOZE) { putExtra(Reminders.EXTRA_SNOOZE, option) }
    val SNOOZES = listOf(snooze("15 min", Snooze.FIFTEEN_MINUTES), snooze("1 hour", Snooze.ONE_HOUR))
    val IN_AN_HOUR = snooze("In 1 hour", Snooze.ONE_HOUR)

    /** [page] = a page behind Habits to open; [loud] = like an alarm, even when notifications are quiet. */
    fun post(
        context: Context, fire: Intent, title: String, text: String, sound: Boolean, buttons: List<Button> = emptyList(),
        page: String? = null, icon: android.graphics.Bitmap? = null, loud: Boolean = false,
    ) {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        val nid = Reminders.notificationId(fire)
        val taskId = fire.getStringExtra(Reminders.EXTRA_TASK).orEmpty()
        val launch = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (taskId.isNotEmpty()) launch.setData(android.net.Uri.parse("zentask-task:$taskId")).putExtra(MainActivity.EXTRA_OPEN_TASK, taskId)
        else if (page != null) launch.setData(android.net.Uri.parse("zentask-habit:$page")).putExtra(MainActivity.EXTRA_OPEN_AREA, HABIT_PAGE + page)
        val open = PendingIntent.getActivity(context, nid, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, if (loud) Reminders.CHANNEL_LOUD else Reminders.CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(if (loud) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSilent(!sound && !loud)
            .setAutoCancel(true)
            .setContentIntent(open)
        icon?.let(n::setLargeIcon)
        buttons.forEachIndexed { i, b ->
            n.addAction(0, b.label, PendingIntent.getBroadcast(
                context, nid + i, Intent(fire).setClass(context, ReminderReceiver::class.java).setAction(b.action).also(b.extras),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ))
        }
        try {
            nm.notify(nid, n.build())
        } catch (_: SecurityException) {
            // Notification permission revoked between the check and the post.
        }
    }
}

/** Alarms are cleared on reboot (and on app update): set them again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val zen = (context.applicationContext as ZenTaskApplication).zen
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) showUpdated(context, zen.updater.currentVersion)
        val result = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try { zen.rescheduleReminders(force = true) } finally { result.finish() }
        }
    }

    /** An in-app update quits the app; say it worked and offer to open it again. */
    private fun showUpdated(context: Context, version: String) {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, Reminders.CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("ZenTask updated to $version")
            .setContentText("Tap to open")
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try { nm.notify(UPDATED_NOTIFICATION_ID, n) } catch (_: SecurityException) {}
    }

    private companion object {
        const val UPDATED_NOTIFICATION_ID = 0x5A3F
    }
}
