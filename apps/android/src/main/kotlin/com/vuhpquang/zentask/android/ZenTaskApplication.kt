package com.vuhpquang.zentask.android

import android.app.Application
import android.content.res.Configuration
import com.vuhpquang.zentask.store.AndroidPlatform

class ZenTaskApplication : Application() {
    lateinit var zen: ZenApp
        private set

    override fun onCreate() {
        super.onCreate()
        AndroidPlatform.context = this
        Telemetry.install(this)
        Reminders.createChannel(this)
        DeviceNotices.createChannel(this)
        SubNotices.createChannel(this)
        zen = ZenApp(this).also { it.start() }
        registerActivityLifecycleCallbacks(FrontWatch(zen::cameToFront, zen::leftFront))
        night = nightOf(resources.configuration)
    }

    private var night = 0
    private fun nightOf(c: Configuration) = c.uiMode and Configuration.UI_MODE_NIGHT_MASK

    /** Light or dark changed: the icons in the habit widgets are pictures of one mode. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (nightOf(newConfig) == night) return
        night = nightOf(newConfig)
        zen.refreshWidgets()
    }
}
