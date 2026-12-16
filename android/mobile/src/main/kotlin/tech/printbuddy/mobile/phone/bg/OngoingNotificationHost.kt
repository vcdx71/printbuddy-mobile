package tech.printbuddy.mobile.phone.bg

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import tech.printbuddy.mobile.PrintAlarm
import tech.printbuddy.mobile.PrintbuddyWidgetProvider
import tech.printbuddy.mobile.R

/**
 * Builds and posts the foreground-service ongoing notification (ID `1` on
 * [CHANNEL_ID]), including Android 16 Live Update promotion (`POST_PROMOTED_NOTIFICATIONS`
 * + [EXTRA_REQUEST_PROMOTED_ONGOING]).
 *
 * Every visual branch (idle, preparing/indeterminate, determinate progress)
 * explicitly assigns progress, style, short critical text, and promotion extra
 * so stale state never leaks when a print starts or ends.
 */
class OngoingNotificationHost(context: Context) {
    private val app: Context = context.applicationContext

    @Volatile
    private var lastPosted: Notification? = null

    fun ensureChannel() = ensureChannel(app)

    fun buildIdle(
        title: String = app.getString(R.string.notif_ongoing_idle_title),
        body: String = app.getString(R.string.notif_ongoing_idle_body),
        deleteIntent: PendingIntent? = null,
    ): Notification = build(
        title = title,
        body = body,
        progress = null,
        printing = false,
        deleteIntent = deleteIntent,
    )

    fun build(
        summary: OngoingSummary?,
        deleteIntent: PendingIntent? = null,
    ): Notification = if (summary == null) {
        buildIdle(deleteIntent = deleteIntent)
    } else {
        build(
            title = summary.title,
            body = summary.body,
            progress = summary.progress,
            printing = true,
            deleteIntent = deleteIntent,
        )
    }

    fun build(
        title: String,
        body: String,
        progress: Int?,
        printing: Boolean,
        deleteIntent: PendingIntent? = null,
    ): Notification {
        ensureChannel()
        val contentIntent = PrintbuddyWidgetProvider.launchMainActivityIntent(app)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            buildApi26(title, body, progress, printing, contentIntent, deleteIntent)
        } else {
            buildLegacy(title, body, progress, printing, contentIntent, deleteIntent)
        }
    }

    fun show(
        summary: OngoingSummary?,
        deleteIntent: PendingIntent? = null,
    ): Notification {
        val notification = build(summary, deleteIntent)
        post(notification)
        return notification
    }

    fun show(
        title: String,
        body: String,
        progress: Int?,
        printing: Boolean,
        deleteIntent: PendingIntent? = null,
    ): Notification {
        val notification = build(title, body, progress, printing, deleteIntent)
        post(notification)
        return notification
    }

    /** Re-posts the last ongoing notification after an Android 14+ swipe-dismiss. */
    fun repostLast(): Boolean {
        val notification = lastPosted ?: return false
        return post(notification)
    }

    fun clear() {
        lastPosted = null
        NotificationManagerCompat.from(app).cancel(NOTIFICATION_ID)
    }

    fun resetCache() {
        lastPosted = null
    }

    @SuppressLint("MissingPermission")
    private fun post(notification: Notification): Boolean {
        lastPosted = notification
        if (!PrintAlarm.hasNotificationPermission(app)) return false
        return try {
            NotificationManagerCompat.from(app).notify(NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun buildApi26(
        title: String,
        body: String,
        progress: Int?,
        printing: Boolean,
        contentIntent: PendingIntent,
        deleteIntent: PendingIntent?,
    ): Notification {
        val builder = Notification.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)

        if (deleteIntent != null) builder.setDeleteIntent(deleteIntent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }

        // Set every field in all three branches so SystemUI never retains a stale bar, chip,
        // or Live Update promotion request across transitions.
        when {
            !printing -> {
                builder.setCategory(Notification.CATEGORY_SERVICE)
                builder.setProgress(0, 0, false)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                    builder.setStyle(Notification.BigTextStyle().bigText(body))
                    builder.setShortCriticalText(null)
                    builder.addExtras(promotionRequest(false))
                }
            }
            progress == null -> {
                builder.setCategory(Notification.CATEGORY_PROGRESS)
                builder.setProgress(0, 0, true)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                    builder.setStyle(Notification.ProgressStyle().setProgressIndeterminate(true))
                    builder.setShortCriticalText(null)
                    builder.addExtras(promotionRequest(true))
                }
            }
            else -> {
                val clamped = progress.coerceIn(0, 100)
                builder.setCategory(Notification.CATEGORY_PROGRESS)
                builder.setProgress(100, clamped, false)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                    builder.setStyle(Notification.ProgressStyle().setProgress(clamped))
                    builder.setShortCriticalText("$clamped%")
                    builder.addExtras(promotionRequest(true))
                }
            }
        }
        return builder.build()
    }

    private fun buildLegacy(
        title: String,
        body: String,
        progress: Int?,
        printing: Boolean,
        contentIntent: PendingIntent,
        deleteIntent: PendingIntent?,
    ): Notification {
        val builder = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        if (deleteIntent != null) builder.setDeleteIntent(deleteIntent)
        when {
            !printing -> {
                builder.setCategory(NotificationCompat.CATEGORY_SERVICE)
                builder.setProgress(0, 0, false)
            }
            progress == null -> {
                builder.setCategory(NotificationCompat.CATEGORY_PROGRESS)
                builder.setProgress(0, 0, true)
            }
            else -> {
                builder.setCategory(NotificationCompat.CATEGORY_PROGRESS)
                builder.setProgress(100, progress.coerceIn(0, 100), false)
            }
        }
        return builder.build()
    }

    private fun promotionRequest(requested: Boolean): Bundle =
        Bundle().apply { putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, requested) }

    companion object {
        const val CHANNEL_ID = "bg_monitoring"
        const val NOTIFICATION_ID = PrintMonitor.ONGOING_NOTIFICATION_ID

        /**
         * Extra written by `NotificationCompat.Builder.setRequestPromotedOngoing` (API 36.1+
         * typed API); writing the boolean extra directly works on both API 36.0 and 36.1+
         * without risking `NoSuchMethodError` on 36.0 devices.
         */
        const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.channel_bg_monitoring),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.channel_bg_monitoring_description)
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(channel)
        }
    }
}
