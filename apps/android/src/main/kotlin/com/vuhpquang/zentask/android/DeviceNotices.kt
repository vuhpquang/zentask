package com.vuhpquang.zentask.android

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.vuhpquang.zentask.account.DeviceText
import com.vuhpquang.zentask.sync.DeviceInfo
import com.vuhpquang.zentask.sync.SyncException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/** "MacBook signed in": another phone let a device in, and this one says so. */
object DeviceNotices {
    private const val CHANNEL = "devices"
    private const val TAG = "device"
    internal const val ACTION_KNOWN = "com.vuhpquang.zentask.DEVICE_KNOWN"
    internal const val ACTION_SIGN_OUT = "com.vuhpquang.zentask.DEVICE_SIGN_OUT"
    internal const val EXTRA_ID = "deviceId"
    internal const val EXTRA_NAME = "deviceName"

    fun createChannel(context: Context) = context.getSystemService(NotificationManager::class.java)
        .createNotificationChannel(NotificationChannel(CHANNEL, "New devices", NotificationManager.IMPORTANCE_HIGH))

    /** True once it was handed to the system; false when notifications are off, so the owner still has to be told. */
    fun post(context: Context, device: DeviceInfo): Boolean = post(context, device.id, device.name, DeviceText.arrival(device))

    internal fun post(context: Context, id: String, name: String, text: String): Boolean {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled() || nm.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return false
        val uri = Uri.fromParts("zentask-device", id, null)
        fun button(action: String) = PendingIntent.getBroadcast(
            context, 0, Intent(context, DeviceNoticeReceiver::class.java).setAction(action).setData(uri).putExtra(EXTRA_ID, id).putExtra(EXTRA_NAME, name),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).setData(uri).putExtra(MainActivity.EXTRA_OPEN_AREA, ACCOUNT_PAGE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("$name signed in")
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
            .addAction(0, "It was me", button(ACTION_KNOWN))
            // Over the lock screen too, but only for whoever can unlock the phone.
            .addAction(NotificationCompat.Action.Builder(0, "Sign it out", button(ACTION_SIGN_OUT)).setAuthenticationRequired(true).build())
            .build()
        return try {
            nm.notify(TAG, id.hashCode(), n)
            true
        } catch (_: SecurityException) {
            false // The permission went away between the check and the post.
        }
    }

    fun cancel(context: Context, id: String) = NotificationManagerCompat.from(context).cancel(TAG, id.hashCode())
}

/** The two buttons. "Sign it out" also signs out what the device let in meanwhile. */
class DeviceNoticeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(DeviceNotices.EXTRA_ID) ?: return
        if (intent.action != DeviceNotices.ACTION_SIGN_OUT) { DeviceNotices.cancel(context, id); return }
        val zen = (context.applicationContext as ZenTaskApplication).zen
        val result = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                withTimeout(LIMIT_MS) { zen.core.account.signOut(id, withLetIn = true) }
                DeviceNotices.cancel(context, id)
            } catch (_: SyncException) {
                again(context, id, intent)
            } catch (_: TimeoutCancellationException) {
                again(context, id, intent)
            } finally {
                result.finish()
            }
        }
    }

    /** It stays until it worked: a button that did nothing would look like it did. */
    private fun again(context: Context, id: String, intent: Intent) {
        DeviceNotices.post(context, id, intent.getStringExtra(DeviceNotices.EXTRA_NAME).orEmpty(), "Still signed in. Check your connection and try again")
    }

    private companion object {
        /** A receiver has about ten seconds. */
        const val LIMIT_MS = 8_000L
    }
}
