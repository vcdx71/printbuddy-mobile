package tech.printbuddy.mobile

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import tech.printbuddy.mobile.phone.PrintbuddyPhoneApp
import tech.printbuddy.mobile.phone.bg.PrintMonitorService

/**
 * Restores [PrintMonitorService] after an in-place app update (e.g. Google Play).
 *
 * Android terminates running services on package replacement without redelivering
 * `START_STICKY`, and exempts `ACTION_MY_PACKAGE_REPLACED` from background
 * foreground-service start restrictions without requiring any manifest permission.
 */
class PackageReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val container = PrintbuddyPhoneApp.from(context).container
        container.initialize()
        if (container.session.value != null && container.settings.value.bgMonitoringEnabled) {
            PrintMonitorService.sync(context, shouldRun = true)
        }
    }
}
