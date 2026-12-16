package tech.printbuddy.mobile.phone.data.net

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/**
 * API 24+ safe, thread-safe UTC ISO-8601 parsing and concise duration/relative
 * time formatting matching Printbuddy's server contract (`lib/core/models/json_utils.dart`).
 *
 * Uses strict `GregorianCalendar` instead of `java.time` so `minSdk = 24` stays
 * free of core-library desugaring, and normalizes fractional seconds to
 * milliseconds so microsecond timestamps (e.g. `.451817`) parse accurately.
 */
object DateTimeUtils {
    private val utcZone: TimeZone = TimeZone.getTimeZone("UTC")
    private val offsetThenZ = Regex("""[+-]\d{2}:?\d{2}[Zz]$""")
    private val isoPattern = Regex(
        """^(\d{4})-(\d{2})-(\d{2})(?:[T ](\d{2}):(\d{2})(?::(\d{2})(?:\.(\d+))?)?(?:([Zz])|([+-])(\d{2})(?::?(\d{2}))?)?)?$""",
    )
    private val calendarDatePattern = Regex("""^(\d{4})-(\d{2})-(\d{2})$""")

    /**
     * Parses a server ISO-8601 timestamp into UTC epoch milliseconds, or `null`
     * when blank/malformed.
     *
     * Handles Printbuddy's two quirks:
     * - Zoneless timestamps (e.g. `2026-07-30T06:15:10.233878`) are treated as UTC.
     * - A stray trailing `Z` after an explicit offset (e.g. `...+00:00Z`) is stripped.
     */
    fun parseUtcEpochMillis(value: String?): Long? {
        if (value == null) return null
        var raw = value.trim()
        if (raw.isEmpty()) return null
        if (offsetThenZ.containsMatchIn(raw)) {
            raw = raw.dropLast(1)
        }
        val match = isoPattern.matchEntire(raw) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        val hour = match.groupValues[4].ifEmpty { "0" }.toIntOrNull() ?: return null
        val minute = match.groupValues[5].ifEmpty { "0" }.toIntOrNull() ?: return null
        val second = match.groupValues[6].ifEmpty { "0" }.toIntOrNull() ?: return null
        val fracRaw = match.groupValues[7]
        val millis = if (fracRaw.isEmpty()) {
            0
        } else {
            fracRaw.take(3).padEnd(3, '0').toIntOrNull() ?: return null
        }

        val offsetSign = match.groupValues[9]
        val offsetMillis = if (offsetSign.isNotEmpty()) {
            val offH = match.groupValues[10].toIntOrNull() ?: return null
            val offM = match.groupValues[11].ifEmpty { "0" }.toIntOrNull() ?: return null
            if (offH > 23 || offM > 59) return null
            val total = (offH * 60L + offM) * 60_000L
            if (offsetSign == "-") -total else total
        } else {
            0L
        }

        return try {
            val cal = GregorianCalendar(utcZone, Locale.US).apply {
                isLenient = false
                clear()
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month - 1)
                set(Calendar.DAY_OF_MONTH, day)
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, second)
                set(Calendar.MILLISECOND, millis)
            }
            cal.timeInMillis - offsetMillis
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /**
     * Parses a bare `YYYY-MM-DD` calendar date at midnight in [timeZone] (device
     * local by default) without shifting across UTC boundaries.
     */
    fun parseCalendarDateMillis(
        value: String?,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Long? {
        if (value == null) return null
        val match = calendarDatePattern.matchEntire(value.trim()) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        return try {
            GregorianCalendar(timeZone, Locale.US).apply {
                isLenient = false
                clear()
                set(year, month - 1, day, 0, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** Formats [epochMillis] as naive UTC `YYYY-MM-DDTHH:mm:ss` (no `Z`) for server filters. */
    fun formatNaiveUtcIso(epochMillis: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = utcZone
        }
        return fmt.format(Date(epochMillis))
    }

    /** Formats a duration concisely (e.g. `45s`, `12m`, `1h 23m`, `2d 4h`). */
    fun formatDurationSeconds(totalSeconds: Long): String {
        val clamped = totalSeconds.coerceAtLeast(0L)
        if (clamped < 60L) return "${clamped}s"
        val totalMinutes = clamped / 60L
        if (totalMinutes < 60L) return "${totalMinutes}m"
        val totalHours = totalMinutes / 60L
        val remMinutes = totalMinutes % 60L
        if (totalHours < 24L) {
            return if (remMinutes == 0L) "${totalHours}h" else "${totalHours}h ${remMinutes}m"
        }
        val days = totalHours / 24L
        val remHours = totalHours % 24L
        return if (remHours == 0L) "${days}d" else "${days}d ${remHours}h"
    }

    fun formatDurationMillis(totalMillis: Long): String =
        formatDurationSeconds(totalMillis.coerceAtLeast(0L) / 1_000L)

    /** Formats [epochMillis] relative to [nowMillis] (e.g. `just now`, `5m ago`, `in 2h`). */
    fun formatRelativeTime(
        epochMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
    ): String {
        val diffSeconds = (nowMillis - epochMillis) / 1_000L
        val absSeconds = abs(diffSeconds)
        if (absSeconds < 60L) return "just now"
        val unit = when {
            absSeconds < 3_600L -> "${absSeconds / 60L}m"
            absSeconds < 86_400L -> "${absSeconds / 3_600L}h"
            absSeconds < 30L * 86_400L -> "${absSeconds / 86_400L}d"
            absSeconds < 365L * 86_400L -> "${absSeconds / (30L * 86_400L)}mo"
            else -> "${absSeconds / (365L * 86_400L)}y"
        }
        return if (diffSeconds >= 0L) "$unit ago" else "in $unit"
    }

    /** Formats local completion clock time for [remainingSeconds] from [nowMillis]. */
    fun formatEtaClock(
        remainingSeconds: Long,
        is24Hour: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.getDefault(),
    ): String {
        val target = nowMillis + remainingSeconds.coerceAtLeast(0L) * 1_000L
        val pattern = if (is24Hour) "HH:mm" else "h:mm a"
        val fmt = SimpleDateFormat(pattern, locale).apply { this.timeZone = timeZone }
        return fmt.format(Date(target))
    }

    fun formatShortDateTime(
        epochMillis: Long,
        is24Hour: Boolean = true,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.getDefault(),
    ): String {
        val pattern = if (is24Hour) "MMM d, HH:mm" else "MMM d, h:mm a"
        val fmt = SimpleDateFormat(pattern, locale).apply { this.timeZone = timeZone }
        return fmt.format(Date(epochMillis))
    }

    fun formatShortDate(
        epochMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.getDefault(),
    ): String {
        val fmt = SimpleDateFormat("MMM d, yyyy", locale).apply { this.timeZone = timeZone }
        return fmt.format(Date(epochMillis))
    }
}
