package tech.printbuddy.mobile.phone.data.store

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.json.JSONArray
import org.json.JSONObject
import tech.printbuddy.mobile.phone.ui.theme.AccentPreset

@Serializable
enum class ThemeMode(val wireName: String) {
    @SerialName("system")
    SYSTEM("system"),

    @SerialName("dark")
    DARK("dark"),

    @SerialName("light")
    LIGHT("light");

    companion object {
        fun fromWire(value: String?): ThemeMode =
            entries.firstOrNull { it.wireName.equals(value, ignoreCase = true) } ?: SYSTEM
    }
}

/**
 * Local notification and full-screen alarm preferences. Defaults match the
 * repo's actionable-only policy (`print_finished`, `print_failed`,
 * `plate_not_empty`, `printer_error`, `pause_upcoming`, `maintenance_due`,
 * `outcome_request`, `edge_session_ended` on; alarms off by default).
 */
@Serializable
data class NotificationPrefs(
    val enabled: Boolean = true,
    val onFinished: Boolean = true,
    val onFailed: Boolean = true,
    val onPaused: Boolean = true,
    val onFirstLayer: Boolean = false,
    val onMilestones: Boolean = false,
    val onHms: Boolean = true,
    val onOffline: Boolean = false,
    val onHumidity: Boolean = false,
    val onDryingEnd: Boolean = false,
    val alarmOnFinished: Boolean = false,
    val alarmOnFailed: Boolean = false,
    val alarmOnDryingEnd: Boolean = false,
    val humidityThreshold: Int = DEFAULT_HUMIDITY_THRESHOLD,
    val onStarted: Boolean = false,
    val onPlateNotEmpty: Boolean = true,
    val onLowFilament: Boolean = false,
    val onBedCooled: Boolean = false,
    val onMaintenanceDue: Boolean = true,
    val onOutcomeRequest: Boolean = true,
    val onEdgeSessionEnded: Boolean = true,
    val finishPhoto: Boolean = true,
    val bedCooledTemp: Int = DEFAULT_BED_COOLED_TEMP,
    val lowFilamentThreshold: Int = DEFAULT_LOW_FILAMENT_THRESHOLD,
    val alarmWindowEnabled: Boolean = true,
    val alarmWindowStartMinutes: Int = DEFAULT_ALARM_WINDOW_START,
    val alarmWindowEndMinutes: Int = DEFAULT_ALARM_WINDOW_END,
    val alarmRingMinutes: Int = DEFAULT_ALARM_RING_MINUTES,
) {
    val anyAlarmEnabled: Boolean
        get() = alarmOnFinished || alarmOnFailed || alarmOnDryingEnd

    fun toJson(): JSONObject = JSONObject().apply {
        put("enabled", enabled)
        put("onFinished", onFinished)
        put("onFailed", onFailed)
        put("onPaused", onPaused)
        put("onFirstLayer", onFirstLayer)
        put("onMilestones", onMilestones)
        put("onHms", onHms)
        put("onOffline", onOffline)
        put("onHumidity", onHumidity)
        put("onDryingEnd", onDryingEnd)
        put("alarmOnFinished", alarmOnFinished)
        put("alarmOnFailed", alarmOnFailed)
        put("alarmOnDryingEnd", alarmOnDryingEnd)
        put("humidityThreshold", humidityThreshold)
        put("onStarted", onStarted)
        put("onPlateNotEmpty", onPlateNotEmpty)
        put("onLowFilament", onLowFilament)
        put("onBedCooled", onBedCooled)
        put("onMaintenanceDue", onMaintenanceDue)
        put("onOutcomeRequest", onOutcomeRequest)
        put("onEdgeSessionEnded", onEdgeSessionEnded)
        put("finishPhoto", finishPhoto)
        put("bedCooledTemp", bedCooledTemp)
        put("lowFilamentThreshold", lowFilamentThreshold)
        put("alarmWindowEnabled", alarmWindowEnabled)
        put("alarmWindowStartMinutes", alarmWindowStartMinutes)
        put("alarmWindowEndMinutes", alarmWindowEndMinutes)
        put("alarmRingMinutes", alarmRingMinutes)
    }

    companion object {
        const val DEFAULT_HUMIDITY_THRESHOLD = 60
        const val DEFAULT_BED_COOLED_TEMP = 35
        const val DEFAULT_LOW_FILAMENT_THRESHOLD = 10
        const val DEFAULT_ALARM_WINDOW_START = 22 * 60
        const val DEFAULT_ALARM_WINDOW_END = 7 * 60
        const val DEFAULT_ALARM_RING_MINUTES = 10
        val ALARM_RING_MINUTE_STEPS = listOf(1, 2, 3, 5, 10, 15, 20, 30)

        private val LEGACY_KNOWN_BEFORE_MANIFEST = setOf(
            "printStarted",
            "printFinished",
            "printFailed",
            "firstLayer",
            "milestones",
            "plateNotEmpty",
            "printerOffline",
            "printerError",
            "lowFilament",
            "amsHumidity",
            "bedCooled",
            "maintenanceDue",
        )

        fun fromJson(obj: JSONObject): NotificationPrefs {
            val d = NotificationPrefs()
            return NotificationPrefs(
                enabled = obj.optBoolean("enabled", d.enabled),
                onFinished = obj.optBoolean("onFinished", d.onFinished),
                onFailed = obj.optBoolean("onFailed", d.onFailed),
                onPaused = obj.optBoolean("onPaused", d.onPaused),
                onFirstLayer = obj.optBoolean("onFirstLayer", d.onFirstLayer),
                onMilestones = obj.optBoolean("onMilestones", d.onMilestones),
                onHms = obj.optBoolean("onHms", d.onHms),
                onOffline = obj.optBoolean("onOffline", d.onOffline),
                onHumidity = obj.optBoolean("onHumidity", d.onHumidity),
                onDryingEnd = obj.optBoolean("onDryingEnd", d.onDryingEnd),
                alarmOnFinished = obj.optBoolean("alarmOnFinished", d.alarmOnFinished),
                alarmOnFailed = obj.optBoolean("alarmOnFailed", d.alarmOnFailed),
                alarmOnDryingEnd = obj.optBoolean("alarmOnDryingEnd", d.alarmOnDryingEnd),
                humidityThreshold = obj.optInt("humidityThreshold", d.humidityThreshold),
                onStarted = obj.optBoolean("onStarted", d.onStarted),
                onPlateNotEmpty = obj.optBoolean("onPlateNotEmpty", d.onPlateNotEmpty),
                onLowFilament = obj.optBoolean("onLowFilament", d.onLowFilament),
                onBedCooled = obj.optBoolean("onBedCooled", d.onBedCooled),
                onMaintenanceDue = obj.optBoolean("onMaintenanceDue", d.onMaintenanceDue),
                onOutcomeRequest = obj.optBoolean("onOutcomeRequest", d.onOutcomeRequest),
                onEdgeSessionEnded = obj.optBoolean("onEdgeSessionEnded", d.onEdgeSessionEnded),
                finishPhoto = obj.optBoolean("finishPhoto", d.finishPhoto),
                bedCooledTemp = obj.optInt("bedCooledTemp", d.bedCooledTemp),
                lowFilamentThreshold = obj.optInt("lowFilamentThreshold", d.lowFilamentThreshold),
                alarmWindowEnabled = obj.optBoolean("alarmWindowEnabled", d.alarmWindowEnabled),
                alarmWindowStartMinutes = obj.optInt(
                    "alarmWindowStartMinutes",
                    d.alarmWindowStartMinutes,
                ).takeIf { it in 0 until 24 * 60 } ?: d.alarmWindowStartMinutes,
                alarmWindowEndMinutes = obj.optInt(
                    "alarmWindowEndMinutes",
                    d.alarmWindowEndMinutes,
                ).takeIf { it in 0 until 24 * 60 } ?: d.alarmWindowEndMinutes,
                alarmRingMinutes = obj.optInt("alarmRingMinutes", d.alarmRingMinutes)
                    .takeIf { it in ALARM_RING_MINUTE_STEPS } ?: d.alarmRingMinutes,
            )
        }

        /**
         * Parses the legacy `flutter.notification_prefs` JSON written by the
         * Flutter app, honoring its `known` manifest so events unknown to the
         * writing build retain their default enabled state.
         */
        fun fromLegacyFlutterJson(raw: String): NotificationPrefs? {
            if (raw.isBlank()) return null
            val obj = try {
                JSONObject(raw)
            } catch (_: Exception) {
                return null
            }
            val enabledNames = obj.optStringSet("enabled") ?: emptySet()
            val knownNames = obj.optStringSet("known") ?: LEGACY_KNOWN_BEFORE_MANIFEST
            fun eventOn(name: String, default: Boolean): Boolean =
                if (name in knownNames) name in enabledNames else default

            val d = NotificationPrefs()
            val alarmObj = if (obj.isNull("alarm")) null else obj.optJSONObject("alarm")
            val alarmEnabled = alarmObj?.optBoolean("enabled", false) == true
            val alarmEvents = alarmObj?.optStringSet("events")
                ?: setOf("printFinished", "printBlocked", "dryingFinished")
            val ringStep = alarmObj?.optInt("ringMinutes", d.alarmRingMinutes)
                ?.takeIf { it in ALARM_RING_MINUTE_STEPS }
                ?: d.alarmRingMinutes

            return NotificationPrefs(
                enabled = obj.optBoolean("alertsEnabled", d.enabled),
                onFinished = eventOn("printFinished", d.onFinished),
                onFailed = eventOn("printFailed", d.onFailed),
                onPaused = eventOn("pauseUpcoming", d.onPaused),
                onFirstLayer = eventOn("firstLayer", d.onFirstLayer),
                onMilestones = eventOn("milestones", d.onMilestones),
                onHms = eventOn("printerError", d.onHms),
                onOffline = eventOn("printerOffline", d.onOffline),
                onHumidity = eventOn("amsHumidity", d.onHumidity),
                onDryingEnd = d.onDryingEnd,
                alarmOnFinished = alarmEnabled && "printFinished" in alarmEvents,
                alarmOnFailed = alarmEnabled && "printBlocked" in alarmEvents,
                alarmOnDryingEnd = alarmEnabled && "dryingFinished" in alarmEvents,
                humidityThreshold = obj.optTolerantInt("amsHumidityThreshold", d.humidityThreshold),
                onStarted = eventOn("printStarted", d.onStarted),
                onPlateNotEmpty = eventOn("plateNotEmpty", d.onPlateNotEmpty),
                onLowFilament = eventOn("lowFilament", d.onLowFilament),
                onBedCooled = eventOn("bedCooled", d.onBedCooled),
                onMaintenanceDue = eventOn("maintenanceDue", d.onMaintenanceDue),
                onOutcomeRequest = eventOn("outcomeRequest", d.onOutcomeRequest),
                onEdgeSessionEnded = eventOn("edgeSessionEnded", d.onEdgeSessionEnded),
                finishPhoto = obj.optBoolean("finishPhoto", d.finishPhoto),
                bedCooledTemp = obj.optTolerantInt("bedCooledTemp", d.bedCooledTemp),
                lowFilamentThreshold = obj.optTolerantInt(
                    "lowFilamentThreshold",
                    d.lowFilamentThreshold,
                ),
                alarmWindowEnabled = alarmObj?.optBoolean("windowEnabled", d.alarmWindowEnabled)
                    ?: d.alarmWindowEnabled,
                alarmWindowStartMinutes = alarmObj?.optTolerantInt(
                    "windowStart",
                    d.alarmWindowStartMinutes,
                )?.takeIf { it in 0 until 24 * 60 } ?: d.alarmWindowStartMinutes,
                alarmWindowEndMinutes = alarmObj?.optTolerantInt(
                    "windowEnd",
                    d.alarmWindowEndMinutes,
                )?.takeIf { it in 0 until 24 * 60 } ?: d.alarmWindowEndMinutes,
                alarmRingMinutes = ringStep,
            )
        }
    }
}

/**
 * Local phone app settings. When [watchAccentPreset] is `null`, the paired
 * watch inherits [accentPreset] (see [effectiveWatchAccent]).
 */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val accentPreset: AccentPreset = AccentPreset.CYAN,
    val watchThemeFollowsWatchFace: Boolean = false,
    val watchAccentPreset: AccentPreset? = null,
    val bgMonitoringEnabled: Boolean = true,
    val notifications: NotificationPrefs = NotificationPrefs(),
) {
    val effectiveWatchAccent: AccentPreset
        get() = watchAccentPreset ?: accentPreset

    fun toWatchThemeConfig(): WatchThemeConfig = WatchThemeConfig.fromSettings(this)

    fun toJson(): JSONObject = JSONObject().apply {
        put("themeMode", themeMode.wireName)
        put("dynamicColor", dynamicColor)
        put("accentPreset", accentPreset.wireName)
        put("watchThemeFollowsWatchFace", watchThemeFollowsWatchFace)
        watchAccentPreset?.let { put("watchAccentPreset", it.wireName) }
        put("bgMonitoringEnabled", bgMonitoringEnabled)
        put("notifications", notifications.toJson())
    }

    fun toJsonString(): String = toJson().toString()

    companion object {
        fun fromJson(obj: JSONObject): AppSettings {
            val d = AppSettings()
            val notifObj = if (obj.isNull("notifications")) null else obj.optJSONObject("notifications")
            val watchAccentRaw = obj.optNonBlankString("watchAccentPreset")
            return AppSettings(
                themeMode = ThemeMode.fromWire(obj.optNonBlankString("themeMode")),
                dynamicColor = obj.optBoolean("dynamicColor", d.dynamicColor),
                accentPreset = AccentPreset.fromWire(obj.optNonBlankString("accentPreset")),
                watchThemeFollowsWatchFace = obj.optBoolean(
                    "watchThemeFollowsWatchFace",
                    d.watchThemeFollowsWatchFace,
                ),
                watchAccentPreset = watchAccentRaw?.let(AccentPreset::fromWire),
                bgMonitoringEnabled = obj.optBoolean(
                    "bgMonitoringEnabled",
                    d.bgMonitoringEnabled,
                ),
                notifications = notifObj?.let(NotificationPrefs::fromJson) ?: d.notifications,
            )
        }

        fun fromJsonString(raw: String?): AppSettings {
            if (raw.isNullOrBlank()) return AppSettings()
            return try {
                fromJson(JSONObject(raw))
            } catch (_: Exception) {
                AppSettings()
            }
        }

        internal fun accentFromLegacyFlutter(value: String?): AccentPreset = when (value?.trim()?.lowercase()) {
            "blue" -> AccentPreset.BLUE
            "purple" -> AccentPreset.PURPLE
            "orange" -> AccentPreset.ORANGE
            "pink", "red" -> AccentPreset.RED
            "graphite", "monochrome" -> AccentPreset.MONOCHROME
            "green" -> AccentPreset.GREEN
            else -> AccentPreset.CYAN
        }
    }
}

private fun JSONObject.optStringSet(key: String): Set<String>? {
    if (isNull(key)) return null
    val arr = opt(key) as? JSONArray ?: return null
    val out = LinkedHashSet<String>(arr.length())
    for (i in 0 until arr.length()) {
        val value = if (arr.isNull(i)) null else arr.opt(i)?.toString()?.trim()
        if (!value.isNullOrEmpty()) out.add(value)
    }
    return out
}

private fun JSONObject.optTolerantInt(key: String, fallback: Int): Int {
    if (isNull(key)) return fallback
    val v = opt(key)
    if (v is Number) return v.toInt()
    if (v is String) return v.trim().toIntOrNull() ?: fallback
    return fallback
}
