package com.vuhpquang.zentask.android

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.compose.ui.graphics.toArgb
import com.vuhpquang.zentask.android.ui.HabitArt
import com.vuhpquang.zentask.android.ui.SubPage
import com.vuhpquang.zentask.android.ui.ZenColors
import com.vuhpquang.zentask.subs.SubLook
import com.vuhpquang.zentask.subs.SubReminders
import com.vuhpquang.zentask.subs.SubSummary
import com.vuhpquang.zentask.tasks.PlannedReminder

/**
 * The notifications about subscriptions. Every device plans its own ([ZenApp.subNotify]); what one of them settled, the others
 * look up before they show theirs ([arrive]) and take away when they hear of it ([tidy]). The id of the reminder is the tag
 * of its notification, so what is on screen can be asked for.
 */
object SubNotices {
    private const val CHANNEL = "subscriptions"
    private const val NOTICE = 0x5A41
    internal const val ACTION_PAID = "com.vuhpquang.zentask.SUB_PAID"
    internal const val ACTION_TOMORROW = "com.vuhpquang.zentask.SUB_TOMORROW"
    internal const val ACTION_KEEP = "com.vuhpquang.zentask.SUB_KEEP"
    /** How long the other devices are asked before one is shown; a receiver has about ten seconds. */
    private const val SYNC_MS = 5_000L

    fun isSub(kind: String?) = kind == PlannedReminder.KIND_SUB || kind == PlannedReminder.KIND_SUB_ASK || kind == PlannedReminder.KIND_SUB_SUMMARY

    fun createChannel(context: Context) = context.getSystemService(NotificationManager::class.java)
        .createNotificationChannel(NotificationChannel(CHANNEL, "Subscriptions", NotificationManager.IMPORTANCE_HIGH))

    /** The alarm rang: hears first what was settled elsewhere. */
    suspend fun arrive(context: Context, zen: ZenApp, fire: Intent) {
        zen.freshen(SYNC_MS)
        show(context, zen, fire)
    }

    /** Shows what [fire] ([Reminders.fireIntent]) says, unless it is settled by now. */
    fun show(context: Context, zen: ZenApp, fire: Intent) {
        val nm = NotificationManagerCompat.from(context)
        val id = fire.getStringExtra(Reminders.EXTRA_ID) ?: return
        if (!zen.subNotify.value || !nm.areNotificationsEnabled()) return
        val gone = zen.core.subscriptions.outdated(shown(context) + id)
        for (old in gone) cancel(context, old)
        if (id in gone) return

        val subId = fire.getStringExtra(Reminders.EXTRA_SUB).orEmpty()
        val summary = if (fire.getStringExtra(Reminders.EXTRA_KIND) == PlannedReminder.KIND_SUB_SUMMARY) zen.core.subscriptions.summary() ?: return else null
        val title = summary?.title ?: fire.getStringExtra(Reminders.EXTRA_TITLE).orEmpty()
        val body = summary?.lines?.joinToString("\n") ?: fire.getStringExtra(Reminders.EXTRA_BODY).orEmpty()
        val page = if (subId.isEmpty()) Area.Subscriptions.name else SUB_PAGE + SubPage.one(subId)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body.replace("\n", " · "))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSilent(!zen.core.notificationPrefs().sound)
            .setAutoCancel(true)
            .setContentIntent(open(context, id, page))
        val icon = icon(context, zen, subId, id)
        if (summary == null) n.setLargeIcon(icon).setStyle(NotificationCompat.BigTextStyle().bigText(body))
        else n.setStyle(NotificationCompat.DecoratedCustomViewStyle()).setCustomBigContentView(summaryView(context, summary, icon)).addAction(0, "Open", open(context, id, page))
        for (b in fire.getStringArrayExtra(Reminders.EXTRA_BUTTONS).orEmpty()) when (b) {
            SubReminders.PAID -> n.addAction(0, "Paid", button(context, id, fire, ACTION_PAID))
            SubReminders.TOMORROW -> n.addAction(0, "Tomorrow", button(context, id, fire, ACTION_TOMORROW))
            SubReminders.KEEP -> n.addAction(0, "Keep", button(context, id, fire, ACTION_KEEP))
            // Cancelling takes the service's own page and a date, so it goes on in the app.
            SubReminders.CANCEL -> n.addAction(0, "Cancel…", open(context, "$id/cancel", SUB_PAGE + SubPage.cancel(subId), dismiss = id))
        }
        try {
            nm.notify(id, NOTICE, n.build())
        } catch (_: SecurityException) {
            // Notification permission revoked between the check and the post.
        }
    }

    /** Takes away what was paid, moved, kept or cancelled since, here or on another device. */
    fun tidy(context: Context, zen: ZenApp) {
        val on = shown(context)
        if (on.isEmpty()) return
        for (id in if (zen.subNotify.value) zen.core.subscriptions.outdated(on) else on) cancel(context, id)
    }

    /** A button that needs no screen. */
    fun answer(context: Context, zen: ZenApp, intent: Intent) {
        val id = intent.getStringExtra(Reminders.EXTRA_ID) ?: return
        val subId = intent.getStringExtra(Reminders.EXTRA_SUB).orEmpty()
        val subs = zen.core.subscriptions
        try {
            when (intent.action) {
                ACTION_PAID -> subs.actions.paid(subId, intent.getIntExtra(Reminders.EXTRA_STAMP, 0))
                ACTION_KEEP -> subs.actions.keep(subId)
                // Until it is paid, the next day's is planned already.
                ACTION_TOMORROW -> if (!subs.prefs().dailyUntilPaid) zen.snooze(intent, tomorrow(subs.prefs().renewalMinutes))
            }
        } catch (e: IllegalArgumentException) {
            Log.w("ZenTask", "Nothing to do for a subscription's notification any more", e)
        }
        cancel(context, id)
    }

    private fun tomorrow(minutes: Int): Long =
        java.time.LocalDate.now().plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).plusMinutes(minutes.toLong()).toInstant().toEpochMilli()

    fun cancel(context: Context, id: String) = NotificationManagerCompat.from(context).cancel(id, NOTICE)

    private fun shown(context: Context): List<String> =
        context.getSystemService(NotificationManager::class.java).activeNotifications.mapNotNull { n -> n.tag?.takeIf { it.startsWith(SubReminders.PREFIX) } }

    private fun uri(id: String) = Uri.fromParts("zentask-sub", id, null)

    private fun open(context: Context, id: String, page: String, dismiss: String? = null): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).setData(uri(id)).putExtra(MainActivity.EXTRA_OPEN_AREA, page).putExtra(MainActivity.EXTRA_DISMISS, dismiss)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun button(context: Context, id: String, fire: Intent, action: String): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(fire).setClass(context, ReminderReceiver::class.java).setAction(action).setData(uri(id)), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** The tile of what it is about; a card's, or the calendar's for several at once. */
    private fun icon(context: Context, zen: ZenApp, subId: String, id: String): Bitmap {
        val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val side = (64 * context.resources.displayMetrics.density).toInt()
        val sub = subId.takeIf { it.isNotEmpty() }?.let(zen.core.subscriptions::sub)
        if (sub != null) return HabitArt.tileBitmap(SubLook.icon(sub.iconId, sub.name), SubLook.letter(sub.name), SubLook.tone(sub.tone, sub.name), side, dark, letter = true)
        val card = zen.core.subscriptions.cards().firstOrNull { id.startsWith("${SubReminders.PREFIX}${it.id}.") }
        return if (card != null) HabitArt.tileBitmap("card", null, SubLook.tone(card.tone, card.name), side, dark) else HabitArt.tileBitmap("calendar", null, "blue", side, dark)
    }

    // ---- The month's summary, opened up: names on the left, what about them on the right ----

    /** One line of it: a heading, a name with its value, or the money at the end. */
    internal data class Line(val text: String, val value: String? = null, val late: Boolean = false, val head: Boolean = false, val foot: Boolean = false)

    /** As much of [s] as fits in [room] lines: what needs the owner first, then what went up, then the next dates. */
    internal fun lines(s: SubSummary, room: Int): List<Line> {
        var left = room - (if (s.money != null) 1 else 0)
        fun take(count: Int, atMost: Int): Int = if (left < 2) 0 else minOf(count, atMost, left - 1).also { if (it > 0) left -= it + 1 }
        val needs = take(s.needs.size, 3)
        val rises = take(s.rises.size, 2)
        val first = take(s.first.size, 3)
        return buildList {
            if (needs > 0) { add(Line("Needs you", head = true)); s.needs.take(needs).forEach { add(Line(it.name, it.line, it.late)) } }
            if (first > 0) { add(Line("First", head = true)); s.first.take(first).forEach { add(Line(it.sub.name, it.day)) } }
            if (rises > 0) { add(Line("Went up", head = true)); s.rises.take(rises).forEach { add(Line(it.sub.name, it.text)) } }
            s.money?.let { add(Line(it, foot = true)) }
        }
    }

    private fun summaryView(context: Context, s: SubSummary, icon: Bitmap): RemoteViews {
        fun view(layout: Int) = RemoteViews(context.packageName, layout)
        // The system gives an opened notification about 350 dp, its header and button included.
        val scale = context.resources.configuration.fontScale
        val room = (ROOM_DP / (LINE_DP * scale)).toInt()
        return view(R.layout.notice_summary).apply {
            setTextViewText(R.id.notice_title, s.title)
            setImageViewBitmap(R.id.notice_icon, icon)
            removeAllViews(R.id.notice_lines)
            for (l in lines(s, room)) addView(R.id.notice_lines, when {
                l.head -> view(R.layout.notice_head).apply { setTextViewText(R.id.notice_text, l.text) }
                l.foot -> view(R.layout.notice_foot).apply { setTextViewText(R.id.notice_text, l.text) }
                // In large text both don't fit beside each other: the name is said in full.
                scale > 1.3f -> view(R.layout.notice_line).apply {
                    setTextViewText(R.id.notice_text, listOfNotNull(l.text, l.value).joinToString(" · "))
                    setViewVisibility(R.id.notice_value, View.GONE)
                }
                else -> view(R.layout.notice_line).apply {
                    setTextViewText(R.id.notice_text, l.text)
                    setTextViewText(R.id.notice_value, l.value.orEmpty())
                    setViewVisibility(R.id.notice_value, if (l.value == null) View.GONE else View.VISIBLE)
                    if (l.late) setColorInt(R.id.notice_value, "setTextColor", ZenColors.overdueLight.toArgb(), ZenColors.overdueDark.toArgb())
                }
            })
        }
    }

    private const val ROOM_DP = 230
    private const val LINE_DP = 20
}
