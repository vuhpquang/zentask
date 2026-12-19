package com.vuhpquang.zentask.wear

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.vuhpquang.zentask.notify.Snooze
import com.vuhpquang.zentask.tasks.PlannedReminder
import com.vuhpquang.zentask.tasks.ReminderPlanner
import com.vuhpquang.zentask.tasks.isOpen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Task reminders on the watch, as exact alarms planned by the shared `NotificationPlanner` (the same reminders the
 * phone and Mac show; the watch is tasks only, so habit, countdown and summary reminders stay on those). A trimmed
 * copy of the phone app's `Reminders`: armed ids are kept in preferences, only changed alarms are set again,
 * [WearBootReceiver] re-arms everything after a reboot or an update.
 */
class WearReminders(private val context: Context) {
    private val prefs = context.getSharedPreferences("zentask.reminders", Context.MODE_PRIVATE)
    private val alarms = context.getSystemService(AlarmManager::class.java)

    @Synchronized
    fun sync(planned: List<PlannedReminder>, force: Boolean = false) {
        val armed: Map<String, Long> = prefs.getStringSet(KEY_ARMED, emptySet()).orEmpty().mapNotNull { e ->
            val cut = e.lastIndexOf('=')
            if (cut <= 0) null else e.substring(0, cut) to (e.substring(cut + 1).toLongOrNull() ?: 0L)
        }.toMap()
        val wanted = planned.associate { it.id to it.fireAt }
        for (id in armed.keys - wanted.keys) alarms.cancel(pending(id, null))
        for (r in planned) {
            if (!force && armed[r.id] == r.fireAt) continue
            arm(r.fireAt, pending(r.id, r))
        }
        // The planner looks two weeks ahead: plan again twice a day even if the app isn't opened.
        alarms.setAndAllowWhileIdle(AlarmManager.RTC, System.currentTimeMillis() + REPLAN_EVERY, replanIntent())
        prefs.edit().putStringSet(KEY_ARMED, wanted.map { (id, at) -> "$id=$at" }.toSet()).apply()
    }

    /** Shows the same notification again at [at], under its own `zs.` id so [sync] leaves it alone. */
    fun snooze(fire: Intent, at: Long) {
        val id = fire.data?.schemeSpecificPart.orEmpty().removePrefix("zs.")
        val again = Intent(fire).setClass(context, WearReminderReceiver::class.java).setAction(ACTION_FIRE).setData(Uri.parse("zentask-reminder:zs.$id"))
        arm(at, PendingIntent.getBroadcast(context, 0, again, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
    }

    private fun arm(at: Long, pi: PendingIntent) {
        if (alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    private fun pending(id: String, r: PlannedReminder?): PendingIntent {
        val intent = Intent(context, WearReminderReceiver::class.java).setAction(ACTION_FIRE).setData(Uri.parse("zentask-reminder:$id"))
        if (r != null) intent.putExtra(EXTRA_TASK, r.taskId).putExtra(EXTRA_TITLE, r.title)
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun replanIntent(): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, WearReminderReceiver::class.java).setAction(ACTION_REPLAN),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        private const val KEY_ARMED = "armed"
        private const val REPLAN_EVERY = 12 * 60 * 60 * 1000L
        const val CHANNEL = "reminders"
        const val ACTION_FIRE = "com.vuhpquang.zentask.wear.REMINDER"
        const val ACTION_DONE = "com.vuhpquang.zentask.wear.REMINDER_DONE"
        const val ACTION_SNOOZE = "com.vuhpquang.zentask.wear.REMINDER_SNOOZE"
        const val ACTION_REPLAN = "com.vuhpquang.zentask.wear.REMINDER_REPLAN"
        const val EXTRA_TASK = "taskId"
        const val EXTRA_TITLE = "title"
        const val EXTRA_SNOOZE = "snooze"

        fun createChannel(context: Context) {
            val channel = NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH)
            channel.description = "Task reminders"
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        fun notificationId(taskId: String): Int = taskId.hashCode()
    }
}

/** Shows a reminder, or handles its Done / Snooze buttons. */
class WearReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val zen = (context.applicationContext as WearApplication).zen
        val taskId = intent.getStringExtra(WearReminders.EXTRA_TASK).orEmpty()
        when (intent.action) {
            WearReminders.ACTION_REPLAN -> {
                val result = goAsync()
                CoroutineScope(Dispatchers.Default).launch { try { zen.rescheduleReminders(force = false) } finally { result.finish() } }
            }
            WearReminders.ACTION_DONE -> {
                zen.core.task(taskId)?.takeIf { it.isOpen }?.let { zen.core.actions.complete(taskId) }
                NotificationManagerCompat.from(context).cancel(WearReminders.notificationId(taskId))
            }
            WearReminders.ACTION_SNOOZE -> {
                zen.snoozeReminder(intent, intent.getStringExtra(WearReminders.EXTRA_SNOOZE) ?: Snooze.FIFTEEN_MINUTES)
                NotificationManagerCompat.from(context).cancel(WearReminders.notificationId(taskId))
            }
            WearReminders.ACTION_FIRE -> fire(context, zen, intent, taskId)
        }
    }

    private fun fire(context: Context, zen: WearZen, intent: Intent, taskId: String) {
        val task = zen.core.task(taskId) ?: return
        if (!task.isOpen || task.deleted || task.trashedAt != null) return
        if (ReminderPlanner.mutedByPlace(task, zen.core.todayStamp())) return
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        val nid = WearReminders.notificationId(taskId)
        val list = zen.today.value?.lists?.firstOrNull { it.id == task.projectId }
        val text = listOfNotNull(
            task.dueDate?.takeIf { !task.isAllDay }?.let { WearLabels.time(it, kotlinx.datetime.TimeZone.currentSystemDefault()) },
            list?.let { "${it.emoji} ${it.name}".trim() },
        ).joinToString(" · ").ifEmpty { "Task reminder" }
        val open = PendingIntent.getActivity(
            context, nid, Intent(context, WearActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        fun action(action: String, request: Int, extra: Intent.() -> Unit = {}): PendingIntent = PendingIntent.getBroadcast(
            context, request, Intent(intent).setClass(context, WearReminderReceiver::class.java).setAction(action).also(extra),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, WearReminders.CHANNEL)
            .setSmallIcon(R.drawable.ic_zen_check)
            .setContentTitle(task.title.ifBlank { intent.getStringExtra(WearReminders.EXTRA_TITLE).orEmpty() })
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSilent(!zen.core.notificationPrefs().sound)
            .setAutoCancel(true)
            .setContentIntent(open)
            .addAction(0, "Done", action(WearReminders.ACTION_DONE, nid))
            .addAction(0, "Snooze 15 min", action(WearReminders.ACTION_SNOOZE, nid + 1) { putExtra(WearReminders.EXTRA_SNOOZE, Snooze.FIFTEEN_MINUTES) })
            .addAction(0, "Snooze 1 hour", action(WearReminders.ACTION_SNOOZE, nid + 2) { putExtra(WearReminders.EXTRA_SNOOZE, Snooze.ONE_HOUR) })
            .build()
        try { nm.notify(nid, n) } catch (_: SecurityException) {}
    }
}

/** Alarms are cleared on reboot and on app update: set them again. */
class WearBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val zen = (context.applicationContext as WearApplication).zen
        val result = goAsync()
        CoroutineScope(Dispatchers.Default).launch { try { zen.rescheduleReminders(force = true) } finally { result.finish() } }
    }
}
