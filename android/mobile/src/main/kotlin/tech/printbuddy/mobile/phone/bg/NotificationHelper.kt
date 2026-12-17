package tech.printbuddy.mobile.phone.bg

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import tech.printbuddy.mobile.MainActivity
import tech.printbuddy.mobile.PrintAlarm
import tech.printbuddy.mobile.R
import tech.printbuddy.mobile.phone.data.store.NotificationPrefs

/**
 * Manages notification channels (`bg_monitoring`, print status, HMS errors,
 * AMS humidity/drying, and the alarm channels) and dispatches [MonitorEvent]s
 * from [PrintMonitor] with `POST_NOTIFICATIONS` checks and [PrintAlarm] support.
 */
class NotificationHelper(context: Context) {
    private val app: Context = context.applicationContext

    /** Creates all notification channels on API 26+. Safe to call repeatedly. */
    fun ensureChannels() {
        OngoingNotificationHost.ensureChannel(app)
        PrintAlarm.ensureChannels(app)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = app.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(
                    CHANNEL_PRINT_ALERTS,
                    app.getString(R.string.channel_print_alerts),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = app.getString(R.string.channel_print_alerts_description)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
                NotificationChannel(
                    CHANNEL_HMS_ERRORS,
                    app.getString(R.string.channel_hms_errors),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = app.getString(R.string.channel_hms_errors_description)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
                NotificationChannel(
                    CHANNEL_AMS_ALERTS,
                    app.getString(R.string.channel_ams_alerts),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = app.getString(R.string.channel_ams_alerts_description)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
            ),
        )
    }

    fun hasPermission(): Boolean = PrintAlarm.hasNotificationPermission(app)

    fun isChannelBlocked(channelId: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        ensureChannels()
        val manager = app.getSystemService(NotificationManager::class.java) ?: return false
        val channel = manager.getNotificationChannel(channelId) ?: return false
        return channel.importance == NotificationManager.IMPORTANCE_NONE
    }

    fun postTestAlert(): Boolean = postAlert(
        MonitorEvent.Alert(
            notificationId = PrintMonitor.BAND_TEST,
            printerId = 0,
            printerName = "",
            kind = AlertKind.TEST,
            title = "Test notification",
            body = "Printbuddy alerts are working.",
        ),
    )

    fun channelIdFor(kind: AlertKind): String = when (kind) {
        AlertKind.HMS_ERROR -> CHANNEL_HMS_ERRORS
        AlertKind.AMS_HUMIDITY, AlertKind.DRYING_FINISHED -> CHANNEL_AMS_ALERTS
        else -> CHANNEL_PRINT_ALERTS
    }

    /**
     * Dispatches a batch of [MonitorEvent]s in order. If an [MonitorEvent.AlarmTrigger]
     * is refused (e.g. alarm channel muted), subsequent alerts for the same printer in
     * this batch are posted audibly instead of silently and [onAlarmRefused] is invoked.
     */
    fun dispatchAll(
        events: List<MonitorEvent>,
        prefs: NotificationPrefs,
        onAlarmRefused: ((printerId: Int) -> Unit)? = null,
    ) {
        if (events.isEmpty()) return
        val refusedPrinters = HashSet<Int>()
        for (event in events) {
            when (event) {
                is MonitorEvent.AlarmTrigger -> {
                    if (PrintMonitor.alarmEnabledFor(prefs, event.kind) &&
                        !triggerAlarm(event, prefs)
                    ) {
                        refusedPrinters.add(event.printerId)
                        onAlarmRefused?.invoke(event.printerId)
                    }
                }
                is MonitorEvent.Alert -> {
                    val silent = if (event.printerId in refusedPrinters) false else event.silent
                    postAlert(event, prefs, silentOverride = silent)
                }
            }
        }
    }

    fun dispatch(
        event: MonitorEvent,
        prefs: NotificationPrefs,
        finishThumbnail: Bitmap? = null,
    ): Boolean = when (event) {
        is MonitorEvent.AlarmTrigger -> triggerAlarm(event, prefs)
        is MonitorEvent.Alert -> postAlert(event, prefs, finishThumbnail = finishThumbnail)
    }

    @SuppressLint("MissingPermission")
    fun postAlert(
        event: MonitorEvent.Alert,
        prefs: NotificationPrefs = NotificationPrefs(),
        finishThumbnail: Bitmap? = null,
        onlyAlertOnce: Boolean = false,
        silentOverride: Boolean? = null,
    ): Boolean {
        if (!hasPermission()) return false
        ensureChannels()
        val channelId = channelIdFor(event.kind)
        val priority = when (channelId) {
            CHANNEL_AMS_ALERTS -> NotificationCompat.PRIORITY_DEFAULT
            else -> NotificationCompat.PRIORITY_HIGH
        }
        val category = when (event.kind) {
            AlertKind.HMS_ERROR, AlertKind.PRINT_FAILED, AlertKind.PRINTER_OFFLINE ->
                NotificationCompat.CATEGORY_ERROR
            else -> NotificationCompat.CATEGORY_STATUS
        }
        val silent = silentOverride ?: event.silent
        val photo = finishThumbnail?.takeIf {
            prefs.finishPhoto &&
                (event.kind == AlertKind.PRINT_FINISHED || event.kind == AlertKind.PRINT_FAILED)
        }

        val builder = NotificationCompat.Builder(app, channelId)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle(event.title)
            .setContentText(event.body)
            .setSubText(event.printerName.ifBlank { null })
            .setAutoCancel(true)
            .setCategory(category)
            .setPriority(priority)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(launchPrinterIntent(event.notificationId, event.printerId))
            .setOnlyAlertOnce(onlyAlertOnce)
            .setSilent(silent)

        when {
            photo != null -> {
                builder.setLargeIcon(photo)
                builder.setStyle(
                    NotificationCompat.BigPictureStyle()
                        .bigPicture(photo)
                        .bigLargeIcon(null as Bitmap?)
                        .setBigContentTitle(event.title)
                        .setSummaryText(event.body),
                )
            }
            event.body.length > BIG_TEXT_THRESHOLD -> {
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(event.body))
            }
        }

        return try {
            NotificationManagerCompat.from(app).notify(event.notificationId, builder.build())
            true
        } catch (_: SecurityException) {
            false
        }
    }

    /**
     * Updates an already-posted finish/fail alert with its downloaded thumbnail without
     * re-alerting or resurrecting a notification the user already swiped away.
     */
    fun attachFinishThumbnail(
        event: MonitorEvent.Alert,
        thumbnail: Bitmap,
        prefs: NotificationPrefs = NotificationPrefs(),
    ): Boolean {
        if (!prefs.finishPhoto || !isAlertActive(event.notificationId)) return false
        return postAlert(
            event = event,
            prefs = prefs,
            finishThumbnail = thumbnail,
            onlyAlertOnce = true,
            silentOverride = true,
        )
    }

    /** Rings [PrintAlarm] when [prefs] enables the alarm for [event]. */
    fun triggerAlarm(event: MonitorEvent.AlarmTrigger, prefs: NotificationPrefs): Boolean {
        if (!PrintMonitor.alarmEnabledFor(prefs, event.kind)) return false
        return PrintAlarm.ring(
            context = app,
            id = event.notificationId,
            title = event.title,
            body = event.body,
            minutes = event.ringMinutes,
            printer = event.printerName,
        ) != null
    }

    /** Whether [notificationId] is currently visible in the status bar. */
    fun isAlertActive(notificationId: Int): Boolean {
        val manager = app.getSystemService(NotificationManager::class.java) ?: return false
        return try {
            manager.activeNotifications.any { it.id == notificationId }
        } catch (_: Exception) {
            false
        }
    }

    fun cancel(notificationId: Int) {
        NotificationManagerCompat.from(app).cancel(notificationId)
    }

    private fun launchPrinterIntent(requestCode: Int, printerId: Int): PendingIntent {
        val intent = Intent(app, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            if (printerId > 0) putExtra(EXTRA_PRINTER_ID, printerId)
        }
        return PendingIntent.getActivity(
            app,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val CHANNEL_PRINT_ALERTS = "print_alerts"
        const val CHANNEL_HMS_ERRORS = "hms_errors"
        const val CHANNEL_AMS_ALERTS = "ams_alerts"
        const val EXTRA_PRINTER_ID = "printer_id"

        private const val BIG_TEXT_THRESHOLD = 60
    }
}
