package tech.printbuddy.mobile

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status

data class OngoingPayload(
    val title: String,
    val body: String,
    val progress: Int?,
    val chip: String?,
    val etaInMs: Long?,
    val paused: Boolean,
    val channelName: String,
)

/**
 * Play's WO-V4: keeps an [OngoingActivity] (watch-face icon + launcher Recents
 * entry + live countdown timer) active while a print is running and the app is
 * in the background.
 */
class WearOngoingService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val args = latestArgs
        if (args == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        // Always satisfy startForeground after startForegroundService, even if stop arrived first.
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            build(this, args),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
        if (state == State.STOPPING) {
            state = State.IDLE
            stopSelf()
        } else {
            state = State.FOREGROUND
        }
        return START_NOT_STICKY
    }

    private enum class State { IDLE, STARTING, STOPPING, FOREGROUND }

    companion object {
        private const val NOTIFICATION_ID = 1
        private const val CHANNEL_ID = "wear_ongoing"

        private var state = State.IDLE
        private var latestArgs: Bundle? = null

        fun notificationsAllowed(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

        fun show(context: Context, payload: OngoingPayload): Boolean {
            val args = Bundle().apply {
                putString("title", payload.title)
                putString("body", payload.body)
                putString("chip", payload.chip)
                putString("channelName", payload.channelName)
                payload.progress?.let { putInt("progress", it) }
                payload.etaInMs?.let { putLong("etaInMs", it) }
                putBoolean("paused", payload.paused)
            }
            latestArgs = args
            ensureChannel(context, payload.channelName)
            return when (state) {
                State.FOREGROUND -> {
                    if (notificationsAllowed(context)) {
                        NotificationManagerCompat.from(context)
                            .notify(NOTIFICATION_ID, build(context, args))
                    }
                    true
                }
                State.STARTING -> true
                State.STOPPING -> {
                    state = State.STARTING
                    true
                }
                State.IDLE -> try {
                    state = State.STARTING
                    ContextCompat.startForegroundService(
                        context,
                        Intent(context, WearOngoingService::class.java),
                    )
                    true
                } catch (_: IllegalStateException) {
                    state = State.IDLE
                    false
                }
            }
        }

        fun stop(context: Context) {
            when (state) {
                State.IDLE, State.STOPPING -> Unit
                State.STARTING -> state = State.STOPPING
                State.FOREGROUND -> {
                    state = State.IDLE
                    context.stopService(Intent(context, WearOngoingService::class.java))
                }
            }
        }

        private fun ensureChannel(context: Context, name: String) {
            NotificationManagerCompat.from(context).createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                    .setName(name.ifEmpty { "Printbuddy" })
                    .build(),
            )
        }

        private fun build(context: Context, args: Bundle): Notification {
            val open = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val progress = if (args.containsKey("progress")) args.getInt("progress") else null
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_notify)
                .setContentTitle(args.getString("title"))
                .setContentText(args.getString("body"))
                .setContentIntent(open)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setOngoing(true)
                .setProgress(100, progress ?: 0, progress == null)

            OngoingActivity.Builder(context, NOTIFICATION_ID, builder)
                .setStaticIcon(R.drawable.ic_stat_notify)
                .setTouchIntent(open)
                .apply { status(args)?.let(::setStatus) }
                .build()
                .apply(context)
            return builder.build()
        }

        private fun status(args: Bundle): Status? {
            val chip = args.getString("chip")?.takeIf { it.isNotEmpty() }
            val eta = if (args.containsKey("etaInMs")) args.getLong("etaInMs") else null
            if (chip == null && eta == null) return null
            val template = listOfNotNull(chip?.let { "#chip#" }, eta?.let { "#eta#" })
                .joinToString(" · ")
            val builder = Status.Builder().addTemplate(template)
            chip?.let { builder.addPart("chip", Status.TextPart(it)) }
            eta?.let {
                val now = SystemClock.elapsedRealtime()
                val end = now + it
                builder.addPart(
                    "eta",
                    if (args.getBoolean("paused")) Status.TimerPart(end, now) else Status.TimerPart(end),
                )
            }
            return builder.build()
        }
    }
}
