package tech.printbuddy.mobile

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Handles the print alarm notification's stop action and delete intent (where
 * the system lets the user swipe an ongoing notification away).
 */
class AlarmStopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != null && intent.action != PrintAlarm.ACTION_STOP) return
        PrintAlarm.stopFromNotification(context, intent.getIntExtra(PrintAlarm.EXTRA_ID, 0))
    }
}
