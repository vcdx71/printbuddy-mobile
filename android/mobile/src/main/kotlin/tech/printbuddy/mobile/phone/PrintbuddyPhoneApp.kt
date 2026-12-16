package tech.printbuddy.mobile.phone

import android.app.Application
import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import tech.printbuddy.mobile.phone.wear.WearRelayHost
import tech.printbuddy.mobile.phone.wear.WearRpcDispatcher

/** Process-scoped application entry point for the native Printbuddy phone app. */
class PrintbuddyPhoneApp : Application(), WearRelayHost {
    lateinit var container: PrintbuddyContainer
        private set

    private val lifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) {
            container.onForeground()
        }

        override fun onStop(owner: LifecycleOwner) {
            container.onBackground()
        }
    }

    override fun onCreate() {
        super.onCreate()
        container = PrintbuddyContainer(this)
        container.notificationHelper.ensureChannels()
        container.initialize()
        ProcessLifecycleOwner.get().lifecycle.addObserver(lifecycleObserver)
    }

    override fun wearRpcDispatcher(): WearRpcDispatcher? =
        if (::container.isInitialized) container.wearRpcDispatcher else null

    companion object {
        fun from(context: Context): PrintbuddyPhoneApp =
            context.applicationContext as PrintbuddyPhoneApp
    }
}
