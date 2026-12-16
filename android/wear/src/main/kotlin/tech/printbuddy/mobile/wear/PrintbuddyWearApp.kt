package tech.printbuddy.mobile.wear

import android.app.Activity
import android.app.Application
import android.os.Bundle
import tech.printbuddy.mobile.wear.state.WearFleetController

/**
 * Process-scoped application hosting [controller] so background Ongoing Activity
 * polling survives swipe-to-dismiss of `MainActivity`.
 */
class PrintbuddyWearApp : Application(), Application.ActivityLifecycleCallbacks {
    lateinit var controller: WearFleetController
        private set

    private var startedActivities = 0

    override fun onCreate() {
        super.onCreate()
        controller = WearFleetController(this)
        registerActivityLifecycleCallbacks(this)
    }

    override fun onActivityStarted(activity: Activity) {
        if (startedActivities == 0) {
            controller.onForeground()
        }
        startedActivities++
    }

    override fun onActivityStopped(activity: Activity) {
        startedActivities = (startedActivities - 1).coerceAtLeast(0)
        if (startedActivities == 0 && !activity.isChangingConfigurations) {
            // Still inside the OS foreground-service launch grace period for an
            // activity that just left the screen.
            controller.onBackground()
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
