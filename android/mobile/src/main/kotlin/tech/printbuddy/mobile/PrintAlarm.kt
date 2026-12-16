package tech.printbuddy.mobile

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.annotation.VisibleForTesting
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.lang.ref.WeakReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The print alarm: a notification that rings at alarm volume in a loop and,
 * when full-screen intents are granted, raises [AlarmActivity] over the lock
 * screen without exposing `MainActivity` across the keyguard.
 *
 * Uses a single shared [MediaPlayer] at [AudioAttributes.USAGE_ALARM] beside
 * [PLAYER_CHANNEL_ID] (silent channel with vibration + [Notification.FLAG_INSISTENT],
 * requiring no `VIBRATE` permission) so another app's noisy notification cannot
 * cut the loop. When Android refuses audio focus or playback fails, it falls
 * back to [SOUND_CHANNEL_ID] so the system plays the looping alarm tone instead.
 */
object PrintAlarm {
    /** Fallback channel whose alarm-usage sound is played by the system. */
    const val SOUND_CHANNEL_ID = "print_alarm"

    /** Primary channel paired with [player]: vibrates, makes no sound of its own. */
    const val PLAYER_CHANNEL_ID = "print_alarm_player"

    const val ACTION_STOP = "tech.printbuddy.mobile.ALARM_STOP"
    const val EXTRA_ID = "id"
    const val EXTRA_STOP = "stop"

    /** Return values of [ring] indicating which sound path is active. */
    const val SOUND_PLAYER = "player"
    const val SOUND_SYSTEM = "system"

    const val DEFAULT_RING_MINUTES = 10

    data class ActiveAlarm(
        val id: Int,
        val title: String,
        val body: String,
        val printer: String,
        val stopLabel: String,
    )

    private val lock = Any()
    private val main = Handler(Looper.getMainLooper())

    /** Each alarm's own timeout, so ringing an id again restarts its clock. */
    private val timeouts = mutableMapOf<Int, Runnable>()

    /** Every alarm still ringing, oldest first; exposed newest first via [activeAlarms]. */
    private val ringing = LinkedHashMap<Int, Ring>()

    private val _activeAlarms = MutableStateFlow<List<ActiveAlarm>>(emptyList())

    /** Every alarm still ringing, newest first, for [AlarmActivity] to observe. */
    val activeAlarms: StateFlow<List<ActiveAlarm>> = _activeAlarms.asStateFlow()

    /** The alarm screen currently displayed, so a stop from a notification closes it. */
    @Volatile
    var screen: WeakReference<AlarmActivity>? = null

    /** One looping player shared across active alarms; null when idle or on fallback. */
    private var player: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null

    /** Lets tests exercise the audio-focus refusal fallback path. */
    @VisibleForTesting
    @Volatile
    var refuseFocusForTest = false

    /** Moves [now] forward in tests to simulate CPU sleep outlasting a deadline. */
    @VisibleForTesting
    @Volatile
    var clockOffsetForTest = 0L

    private val alarmAttributes: AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

    /** An alarm keeps ringing through other sounds; stop and timeout end it. */
    private val ignoreFocus = AudioManager.OnAudioFocusChangeListener { }

    /** Whether at least one alarm is currently active. */
    fun isRinging(): Boolean = synchronized(lock) { ringing.isNotEmpty() }

    /** Snapshot of every alarm still ringing, newest first. */
    fun ringingNow(): List<ActiveAlarm> = synchronized(lock) { snapshotLocked() }

    /** Whether the app currently holds permission to post alarm notifications. */
    fun hasNotificationPermission(context: Context): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    /** Whether Android allows launching [AlarmActivity] as a full-screen intent. */
    fun canUseFullScreenIntent(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
            context.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() == true

    /** Opens the system settings screen to grant `USE_FULL_SCREEN_INTENT` (API 34+). */
    fun openFullScreenIntentSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        return try {
            val intent = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
                .setData(Uri.fromParts("package", context.packageName, null))
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Creates both frozen alarm notification channels on API 26+. */
    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val descriptionText = context.getString(R.string.channel_print_alarm_description)
        // Sound and usage are frozen once a channel exists; keep the two ids distinct.
        fun channel(id: String, name: String, sound: Uri?) =
            NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH).apply {
                description = descriptionText
                setSound(sound, sound?.let { alarmAttributes })
                enableVibration(true)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            }
        manager.createNotificationChannels(
            listOf(
                channel(PLAYER_CHANNEL_ID, context.getString(R.string.channel_print_alarm), null),
                channel(SOUND_CHANNEL_ID, context.getString(R.string.channel_print_alarm_system), alarmSound()),
            ),
        )
    }

    /**
     * Posts the alarm and returns [SOUND_PLAYER] or [SOUND_SYSTEM] for the active
     * sound path, or `null` when notifications or the alarm channel are disabled.
     */
    fun ring(
        context: Context,
        id: Int,
        title: String,
        body: String,
        stopLabel: String = context.getString(R.string.alarm_stop),
        minutes: Int = DEFAULT_RING_MINUTES,
        printer: String = "",
    ): String? {
        if (!hasNotificationPermission(context)) return null
        val app = context.applicationContext
        ensureChannels(app)
        // Switching the primary alarm channel off in system settings silences the alarm.
        if (blocked(app, PLAYER_CHANNEL_ID)) return null
        val ringFor = minutes.coerceIn(1, 30) * 60_000L
        val effectiveStop = stopLabel.ifBlank { app.getString(R.string.alarm_stop) }

        return synchronized(lock) {
            // An alarm already on the system sound keeps subsequent ones there to avoid double tones.
            val ownSound = (ringing.isEmpty() || player != null) && startPlayerLocked(app)
            if (!ownSound && blocked(app, SOUND_CHANNEL_ID)) return null
            val alarm = Ring(title, body, printer, effectiveStop, now() + ringFor)
            if (!post(app, id, alarm, ownSound)) {
                if (ringing.isEmpty()) stopPlayerLocked(app)
                return null
            }
            // Re-insert so ringing an existing id moves it to the newest position.
            ringing.remove(id)
            ringing[id] = alarm
            _activeAlarms.value = snapshotLocked()
            // setTimeoutAfter only removes the notification (and is a no-op below API 26);
            // the handler stops the player and screen too. Use application context so we
            // never retain an Activity.
            val timeout = Runnable { stop(app, id, "timeout") }
            timeouts.put(id, timeout)?.let(main::removeCallbacks)
            main.postDelayed(timeout, ringFor)
            alarm.sound
        }
    }

    /** Stops one alarm and closes [AlarmActivity] when it was the last. */
    fun stop(context: Context, id: Int, @Suppress("UNUSED_PARAMETER") why: String = "manual") {
        val app = context.applicationContext
        val empty = synchronized(lock) {
            timeouts.remove(id)?.let(main::removeCallbacks)
            ringing.remove(id)
            NotificationManagerCompat.from(app).cancel(id)
            val nowEmpty = ringing.isEmpty()
            if (nowEmpty) stopPlayerLocked(app)
            _activeAlarms.value = snapshotLocked()
            nowEmpty
        }
        if (empty) closeScreenIfIdle()
    }

    /**
     * Handles the notification's stop button or delete intent. Android also fires
     * the delete intent when `setTimeoutAfter` expires, usually before the handler
     * timer, so stops at or past the deadline are classified as timeouts.
     */
    fun stopFromNotification(context: Context, id: Int) {
        val expired = synchronized(lock) { ringing[id]?.let { it.deadline <= now() } ?: false }
        stop(context, id, if (expired) "timeout" else "notification")
    }

    /** Stops every currently ringing alarm and closes [AlarmActivity]. */
    fun stopAll(context: Context) {
        val app = context.applicationContext
        synchronized(lock) {
            val ids = (ringing.keys + timeouts.keys).toList()
            for (id in ids) {
                timeouts.remove(id)?.let(main::removeCallbacks)
                ringing.remove(id)
                NotificationManagerCompat.from(app).cancel(id)
            }
            stopPlayerLocked(app)
            _activeAlarms.value = emptyList()
        }
        closeScreenIfIdle()
    }

    /**
     * Stops alarms whose deadline passed while the CPU slept (handler timers
     * stall in deep sleep). Called from [AlarmActivity.onResume].
     */
    fun stopExpired(context: Context) {
        val app = context.applicationContext
        val empty = synchronized(lock) {
            val current = now()
            var removedAny = false
            for ((id, alarm) in ringing.entries.toList()) {
                if (alarm.deadline <= current) {
                    timeouts.remove(id)?.let(main::removeCallbacks)
                    ringing.remove(id)
                    NotificationManagerCompat.from(app).cancel(id)
                    removedAny = true
                }
            }
            if (!removedAny) return
            val nowEmpty = ringing.isEmpty()
            if (nowEmpty) stopPlayerLocked(app)
            _activeAlarms.value = snapshotLocked()
            nowEmpty
        }
        if (empty) closeScreenIfIdle()
    }

    private fun closeScreenIfIdle() {
        val close = Runnable {
            if (!isRinging()) screen?.get()?.finish()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) close.run() else main.post(close)
    }

    private fun snapshotLocked(): List<ActiveAlarm> =
        ringing.entries.reversed().map { (id, ring) ->
            ActiveAlarm(
                id = id,
                title = ring.title,
                body = ring.body,
                printer = ring.printer,
                stopLabel = ring.stopLabel,
            )
        }

    private fun alarmSound(): Uri? =
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

    private fun blocked(context: Context, id: String): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.getSystemService(NotificationManager::class.java)
                ?.getNotificationChannel(id)?.importance == NotificationManager.IMPORTANCE_NONE

    private fun startPlayerLocked(app: Context): Boolean {
        if (player != null) return true
        val audio = app.getSystemService(AudioManager::class.java) ?: return false
        if (refuseFocusForTest || !requestFocusLocked(audio)) return false
        val started = alarmSound()?.let { sound ->
            val candidate = MediaPlayer()
            try {
                candidate.apply {
                    setAudioAttributes(alarmAttributes)
                    setDataSource(app, sound)
                    isLooping = true
                    setOnErrorListener { failed, _, _ ->
                        recover(app, failed)
                        true
                    }
                    prepare()
                    start()
                }
            } catch (_: Exception) {
                candidate.release()
                null
            }
        }
        if (started == null) {
            abandonFocusLocked(audio)
            return false
        }
        player = started
        return true
    }

    private fun stopPlayerLocked(app: Context) {
        val playing = player ?: return
        player = null
        try {
            playing.stop()
        } catch (_: IllegalStateException) {
            // Already stopped or released.
        }
        playing.release()
        app.getSystemService(AudioManager::class.java)?.let(::abandonFocusLocked)
    }

    private fun recover(app: Context, failed: MediaPlayer) {
        synchronized(lock) {
            if (failed !== player) return
            stopPlayerLocked(app)
            if (ringing.isEmpty()) return
            if (!startPlayerLocked(app)) {
                for ((id, alarm) in ringing) {
                    post(app, id, alarm, ownSound = false)
                }
            }
        }
    }

    private fun requestFocusLocked(audio: AudioManager): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            @Suppress("DEPRECATION")
            return audio.requestAudioFocus(
                ignoreFocus,
                AudioManager.STREAM_ALARM,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT,
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(alarmAttributes)
            .setOnAudioFocusChangeListener(ignoreFocus)
            .build()
        if (audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        focus = request
        return true
    }

    private fun abandonFocusLocked(audio: AudioManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            @Suppress("DEPRECATION")
            audio.abandonAudioFocus(ignoreFocus)
            return
        }
        focus?.let(audio::abandonAudioFocusRequest)
        focus = null
    }

    @SuppressLint("MissingPermission")
    private fun post(context: Context, id: Int, alarm: Ring, ownSound: Boolean): Boolean {
        if (!hasNotificationPermission(context)) return false
        val openScreen = PendingIntent.getActivity(
            context,
            id,
            Intent(context, AlarmActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
                .putExtra(EXTRA_STOP, alarm.stopLabel),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getBroadcast(
            context,
            id,
            Intent(context, AlarmStopReceiver::class.java)
                .setAction(ACTION_STOP)
                .putExtra(EXTRA_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        alarm.sound = if (ownSound) SOUND_PLAYER else SOUND_SYSTEM
        val channelId = if (ownSound) PLAYER_CHANNEL_ID else SOUND_CHANNEL_ID
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle(alarm.title)
            .setContentText(alarm.body)
            .setSubText(alarm.printer.ifBlank { null })
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            // Below API 26 there is no notification channel to carry the sound.
            .setSound(if (ownSound) null else alarmSound(), AudioManager.STREAM_ALARM)
            .setFullScreenIntent(openScreen, true)
            .setContentIntent(openScreen)
            .setDeleteIntent(stop)
            .addAction(0, alarm.stopLabel, stop)
            .setTimeoutAfter((alarm.deadline - now()).coerceAtLeast(1))
            .setOngoing(true)
            .build()
            // Loops channel vibration, and the fallback channel's alarm sound.
            .apply { flags = flags or Notification.FLAG_INSISTENT }
        return try {
            NotificationManagerCompat.from(context).notify(id, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun now(): Long = SystemClock.elapsedRealtime() + clockOffsetForTest

    private class Ring(
        val title: String,
        val body: String,
        val printer: String,
        val stopLabel: String,
        val deadline: Long,
    ) {
        var sound: String = SOUND_PLAYER
    }
}
