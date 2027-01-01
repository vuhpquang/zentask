package com.vuhpquang.zentask.android

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Bundle
import android.util.Log
import com.vuhpquang.zentask.subs.SubUsage
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Pulse on the phone (rules in `Pulse.kt`): `install` once from [ZenTaskApplication]; `track` / [feature] from anywhere.
 *
 * - `app_launched` (and `app_updated` after an update) when the first activity of a process opens, so a process started
 *   only for a reminder, a widget or a boot doesn't count as a launch.
 * - Sends ~10 s after that, then hourly while the process runs, and whenever the app goes to the background
 *   (no activity started); retries back off 1 min → 6 h. All work runs on one background thread: nothing blocks the
 *   UI and nothing is ever shown to the user.
 * - Settings → About & updates → "Share anonymous usage data" (prefs `zentask.pulse` key `enabled`, on by default).
 * - Debug (`.dev`) builds log the payloads (tag `ZenTaskPulse`) instead of sending them. To send for real:
 *   `adb shell am broadcast -n com.vuhpquang.zentask.dev/com.vuhpquang.zentask.android.DebugPulseReceiver --es delivery send`
 *   (`log` / `off` switch back).
 */
object Telemetry {
    const val SOURCE = "zentask-android"
    const val PREFS = "zentask.pulse"
    /** Debug builds only: "send", "log" (default) or "off". */
    const val KEY_DEBUG_DELIVERY = "debug.delivery"
    private const val TAG = "ZenTaskPulse"

    private val worker = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "pulse").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }
    }
    /** Only touched on [worker]. */
    private lateinit var client: PulseClient
    private var store: PulseStore? = null
    private var retry: ScheduledFuture<*>? = null
    private var launched = false
    private var startedActivities = 0

    fun install(app: Application) {
        if (store != null) return
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val s = PrefsStore(prefs)
        store = s
        val info = app.packageManager.getPackageInfo(app.packageName, 0)
        val version = info.versionName ?: "0.0.0"
        val build = info.longVersionCode.toString()
        val debug = app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        val delivery = {
            if (!debug) PulseDelivery.SEND
            else when (prefs.getString(KEY_DEBUG_DELIVERY, null)) {
                "send" -> PulseDelivery.SEND
                "off" -> PulseDelivery.DISCARD
                else -> PulseDelivery.LOG
            }
        }
        val userAgent = "ZenTask/$version (Android ${Build.VERSION.RELEASE}; ${Build.MODEL}) Pulse/1"
        worker.execute {
            client = PulseClient(
                source = SOURCE, version = version, store = s,
                queueFile = File(app.filesDir, "pulse-queue.json"),
                transport = HttpTransport(PulseClient.ENDPOINT),
                delivery = delivery,
                clientInfo = { id -> clientInfo(app, id, version, build) },
                userAgent = userAgent,
                log = { Log.d(TAG, it) },
            )
        }
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                if (launched) return
                launched = true
                onWorker { client.recordLaunch() }
                worker.schedule({ flushNow() }, PulseClient.FIRST_FLUSH_DELAY_MS, TimeUnit.MILLISECONDS)
                worker.scheduleWithFixedDelay({ flushNow() }, PulseClient.FLUSH_INTERVAL_MS, PulseClient.FLUSH_INTERVAL_MS, TimeUnit.MILLISECONDS)
            }
            override fun onActivityStarted(activity: Activity) { startedActivities++ }
            override fun onActivityStopped(activity: Activity) {
                startedActivities = (startedActivities - 1).coerceAtLeast(0)
                if (startedActivities == 0 && !activity.isChangingConfigurations) onWorker { flushNow() }
            }
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    /** Queues one event (Pulse rules: snake_case name, flat props of strings, numbers or booleans). */
    fun track(name: String, props: Map<String, Any?> = emptyMap()) = onWorker { client.track(name, props) }

    /** `feature_opened {feature}`: a short, stable snake_case id, never user content. */
    fun feature(id: String) = track("feature_opened", mapOf("feature" to id))

    /** "Share anonymous usage data". */
    val isEnabled: Boolean get() = store?.let { PulseClient.enabled(it) } ?: true

    fun setEnabled(on: Boolean) {
        val s = store ?: return
        PulseClient.setEnabled(s, on)
        onWorker { client.enabledChanged() }
    }

    /** Runs on the worker; any error is logged, never thrown. */
    private fun onWorker(block: () -> Unit) {
        if (store == null) return
        worker.execute {
            try { block() } catch (e: Exception) { Log.w(TAG, "Pulse failed", e) }
        }
    }

    /** On the worker: send now (the client skips it when sent < 60 s ago or backing off) and arm a retry if needed. */
    private fun flushNow() {
        try {
            val delay = client.flush() ?: return
            retry?.cancel(false)
            retry = worker.schedule({ flushNow() }, delay + 1_000, TimeUnit.MILLISECONDS)
        } catch (e: Exception) {
            Log.w(TAG, "Pulse flush failed", e)
        }
    }

    private fun clientInfo(context: Context, id: String, version: String, build: String): PulseClientInfo {
        val dm = context.resources.displayMetrics
        val w = (dm.widthPixels / dm.density).roundToInt()
        val h = (dm.heightPixels / dm.density).roundToInt()
        val locale = Locale.getDefault().let { if (it.country.isEmpty()) it.language else "${it.language}_${it.country}" }
        return PulseClientInfo(
            id = id, version = version, build = build, os = "Android", osVersion = Build.VERSION.RELEASE,
            model = Build.MODEL.take(60), arch = abi(Build.SUPPORTED_ABIS.firstOrNull()), locale = locale,
            tz = ZoneId.systemDefault().id, screen = if (w > 0 && h > 0) "${minOf(w, h)}x${maxOf(w, h)}" else null,
        )
    }

    /** Same words as the Mac client ("arm64"). */
    private fun abi(abi: String?): String? = when (abi) {
        null -> null
        "arm64-v8a" -> "arm64"
        "armeabi-v7a" -> "arm"
        else -> abi.take(20)
    }

    private class PrefsStore(private val prefs: SharedPreferences) : PulseStore {
        override fun get(key: String): String? = prefs.getString(key, null)
        override fun set(key: String, value: String?) { prefs.edit().putString(key, value).apply() }
    }

    private class HttpTransport(private val endpoint: String) : PulseTransport {
        override fun post(body: String, userAgent: String): Int {
            val c = URL(endpoint).openConnection() as HttpURLConnection
            try {
                c.requestMethod = "POST"
                c.doOutput = true
                c.useCaches = false
                c.connectTimeout = 20_000
                c.readTimeout = 20_000
                c.setRequestProperty("Content-Type", "application/json")
                c.setRequestProperty("User-Agent", userAgent)
                val bytes = body.toByteArray(Charsets.UTF_8)
                c.setFixedLengthStreamingMode(bytes.size)
                c.outputStream.use { it.write(bytes) }
                val code = c.responseCode
                runCatching { (if (code >= 400) c.errorStream else c.inputStream)?.use { it.readBytes() } }
                return code
            } finally {
                c.disconnect()
            }
        }
    }
}

/** Pulse feature id of a bottom tab (`Area` name): "today", "calendar", "habits", "lists". */
internal fun areaFeature(area: String): String = area.lowercase()

/**
 * Pulse feature id of a page in `ZenTaskRoot` ("settings", "search", "task:<id>", "tool:<Tool>", …). Never carries the
 * task id or any other content; null for a page not listed here.
 */
internal fun pageFeature(page: String): String? = when {
    page.startsWith("task:") -> "task_detail"
    page.startsWith(LET_IN_PAGE) -> "qr_sign_in"
    page.startsWith("tool:") -> page.removePrefix("tool:").lowercase().takeIf { it in setOf("rewards", "countdown", "focus", "matrix") }
    page in setOf("settings", "search", "stats", "progress", "places", "summary") -> page
    else -> null
}

/** Pulse feature id of a page behind the Habits tab (`HabitPage`: "wait:<id>", "review", …), never with the habit's id. */
internal fun habitFeature(page: String): String? = when (page.substringBefore(':')) {
    "wait" -> "habit_wait"
    "review" -> "habit_review"
    else -> null
}

/** The same for a page behind the Subs tab, by its `SubPage` name; its tab is [SubUsage.PAGE], by [areaFeature]. */
internal fun subFeature(page: String): String? = when (page.substringBefore(':')) {
    "one" -> SubUsage.DETAIL
    "edit" -> SubUsage.EDITOR
    else -> null
}
