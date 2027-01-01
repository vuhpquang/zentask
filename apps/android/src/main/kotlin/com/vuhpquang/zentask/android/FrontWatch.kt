package com.vuhpquang.zentask.android

import android.app.Activity
import android.app.Application
import android.os.Bundle

/** Tells when the app comes to the front ([front]) and leaves it ([away]), whichever of its activities that is: the app itself, or the add card over the home screen. */
class FrontWatch(private val front: () -> Unit, private val away: () -> Unit) : Application.ActivityLifecycleCallbacks {
    private var started = 0
    private var rebuilding = false

    override fun onActivityStarted(activity: Activity) = started()
    override fun onActivityStopped(activity: Activity) = stopped(activity.isChangingConfigurations)

    internal fun started() {
        if (started++ == 0 && !rebuilding) front()
        rebuilding = false
    }

    /** [rebuilt]: the system stops it only to build it again, for the dark colours or another language. Nobody left. */
    internal fun stopped(rebuilt: Boolean) {
        started = (started - 1).coerceAtLeast(0)
        if (started > 0) return
        rebuilding = rebuilt
        if (!rebuilt) away()
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityResumed(activity: Activity) {}
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}
}
