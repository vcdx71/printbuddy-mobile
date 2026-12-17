package tech.printbuddy.mobile.phone.data.model

import org.json.JSONArray
import org.json.JSONObject

/** One printer-scoped Home Assistant sensor reading (`GET /api/v1/ha-sensors/by-printer/{id}/readings`). */
data class PrinterHaSensorReading(
    val id: Int,
    val name: String,
    val entityId: String,
    val kind: String = "numeric",
    val deviceClass: String? = null,
    val unit: String? = null,
    val state: String? = null,
    val value: Double? = null,
    val alerting: Boolean = false,
    val blockPrint: Boolean = false,
    val reachable: Boolean = false,
    val lastChanged: String? = null,
) {
    val displayValue: String
        get() = formatHaSensorDisplayValue(reachable, state, value, unit)

    companion object {
        fun fromMap(map: Map<String, Any?>): PrinterHaSensorReading? {
            val id = map["id"].asIntOrNull() ?: return null
            val entityId = map["entity_id"].asNonBlankString() ?: return null
            val name = map["name"].asNonBlankString() ?: entityId
            return PrinterHaSensorReading(
                id = id,
                name = name,
                entityId = entityId,
                kind = map["kind"].asNonBlankString() ?: "numeric",
                deviceClass = map["device_class"].asNonBlankString(),
                unit = map["unit"].asNonBlankString(),
                state = map["state"].asNonBlankString(),
                value = map["value"].asDoubleOrNull(),
                alerting = map["alerting"].asBoolOrNull() == true,
                blockPrint = map["block_print"].asBoolOrNull() == true,
                reachable = map["reachable"].asBoolOrNull() == true,
                lastChanged = map["last_changed"].asNonBlankString(),
            )
        }
    }
}

/** Configured Home Assistant sensor bound to a printer (`GET /api/v1/ha-sensors/`). */
data class PrinterHaSensorConfig(
    val id: Int,
    val printerId: Int,
    val name: String,
    val entityId: String,
    val kind: String = "numeric",
    val deviceClass: String? = null,
    val unit: String? = null,
    val alertState: String? = null,
    val alertAbove: Double? = null,
    val alertBelow: Double? = null,
    val blockPrint: Boolean = false,
    val notifyOnAlert: Boolean = false,
    val showOnPrinterCard: Boolean = true,
    val sortOrder: Int = 0,
    val lastState: String? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): PrinterHaSensorConfig? {
            val id = map["id"].asIntOrNull() ?: return null
            val printerId = map["printer_id"].asIntOrNull() ?: return null
            val entityId = map["entity_id"].asNonBlankString() ?: return null
            val name = map["name"].asNonBlankString() ?: entityId
            return PrinterHaSensorConfig(
                id = id,
                printerId = printerId,
                name = name,
                entityId = entityId,
                kind = map["kind"].asNonBlankString() ?: "numeric",
                deviceClass = map["device_class"].asNonBlankString(),
                unit = map["unit"].asNonBlankString(),
                alertState = map["alert_state"].asNonBlankString(),
                alertAbove = map["alert_above"].asDoubleOrNull(),
                alertBelow = map["alert_below"].asDoubleOrNull(),
                blockPrint = map["block_print"].asBoolOrNull() == true,
                notifyOnAlert = map["notify_on_alert"].asBoolOrNull() == true,
                showOnPrinterCard = map["show_on_printer_card"].asBoolOrNull() != false,
                sortOrder = map["sort_order"].asIntOrNull() ?: 0,
                lastState = map["last_state"].asNonBlankString(),
            )
        }

        fun fromJson(obj: JSONObject): PrinterHaSensorConfig? = fromMap(obj.toMap())
    }
}

/** Configured Home Assistant `select.*`/`input_select.*` bound to a printer (`GET /api/v1/ha-selects/`). */
data class PrinterHaSelectConfig(
    val id: Int,
    val printerId: Int,
    val name: String,
    val entityId: String,
    val showOnPrinterCard: Boolean = true,
    val showInCameraView: Boolean = false,
    val sortOrder: Int = 0,
    val lastState: String? = null,
    val lastOptions: List<String> = emptyList(),
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): PrinterHaSelectConfig? {
            val id = map["id"].asIntOrNull() ?: return null
            val printerId = map["printer_id"].asIntOrNull() ?: return null
            val entityId = map["entity_id"].asNonBlankString() ?: return null
            val name = map["name"].asNonBlankString() ?: entityId
            return PrinterHaSelectConfig(
                id = id,
                printerId = printerId,
                name = name,
                entityId = entityId,
                showOnPrinterCard = map["show_on_printer_card"].asBoolOrNull() != false,
                showInCameraView = map["show_in_camera_view"].asBoolOrNull() == true,
                sortOrder = map["sort_order"].asIntOrNull() ?: 0,
                lastState = map["last_state"] as? String,
                lastOptions = map["last_options"].asList().filterIsInstance<String>(),
            )
        }

        fun fromJson(obj: JSONObject): PrinterHaSelectConfig? = fromMap(obj.toMap())
    }
}

/** Candidate Home Assistant entity returned by `/ha-sensors/entities` or `/ha-selects/entities`. */
data class HaEntityCandidate(
    val entityId: String,
    val friendlyName: String,
    val domain: String,
    val state: String? = null,
    val deviceClass: String? = null,
    val unitOfMeasurement: String? = null,
    val options: List<String> = emptyList(),
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): HaEntityCandidate? {
            val entityId = map["entity_id"].asNonBlankString() ?: return null
            val friendly = map["friendly_name"].asNonBlankString() ?: entityId
            val domain = map["domain"].asNonBlankString() ?: entityId.substringBefore('.', "")
            return HaEntityCandidate(
                entityId = entityId,
                friendlyName = friendly,
                domain = domain,
                state = map["state"] as? String,
                deviceClass = map["device_class"].asNonBlankString(),
                unitOfMeasurement = map["unit_of_measurement"].asNonBlankString(),
                options = map["options"].asList().filterIsInstance<String>(),
            )
        }
    }
}

/** One location entry from `GET /api/v1/printer-locations/`. */
data class PrinterLocation(
    val id: Int? = null,
    val name: String,
    val icon: String? = null,
    val color: String? = null,
    val printerCount: Int = 0,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): PrinterLocation? {
            val name = map["name"].asNonBlankString() ?: return null
            return PrinterLocation(
                id = map["id"].asIntOrNull(),
                name = name,
                icon = map["icon"].asNonBlankString(),
                color = map["color"].asNonBlankString(),
                printerCount = map["printer_count"].asIntOrNull() ?: 0,
            )
        }
    }
}

/** One location-scoped Home Assistant sensor reading. */
data class LocationHaSensorReading(
    val id: Int,
    val name: String,
    val entityId: String,
    val kind: String = "numeric",
    val deviceClass: String? = null,
    val unit: String? = null,
    val state: String? = null,
    val value: Double? = null,
    val alerting: Boolean = false,
    val reachable: Boolean = false,
    val showOnCard: Boolean = true,
) {
    val displayValue: String
        get() = formatHaSensorDisplayValue(reachable, state, value, unit)

    companion object {
        fun fromMap(map: Map<String, Any?>): LocationHaSensorReading? {
            val id = map["id"].asIntOrNull() ?: return null
            val entityId = map["entity_id"].asNonBlankString() ?: return null
            val name = map["name"].asNonBlankString() ?: entityId
            return LocationHaSensorReading(
                id = id,
                name = name,
                entityId = entityId,
                kind = map["kind"].asNonBlankString() ?: "numeric",
                deviceClass = map["device_class"].asNonBlankString(),
                unit = map["unit"].asNonBlankString(),
                state = map["state"].asNonBlankString(),
                value = map["value"].asDoubleOrNull(),
                alerting = map["alerting"].asBoolOrNull() == true,
                reachable = map["reachable"].asBoolOrNull() == true,
                showOnCard = map["show_on_card"].asBoolOrNull() != false,
            )
        }
    }
}

/** One available firmware release for a printer model. */
data class FirmwareVersionOption(
    val version: String,
    val fileAvailable: Boolean = false,
    val downloadUrl: String? = null,
    val releaseNotes: String? = null,
    val releaseTime: String? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): FirmwareVersionOption? {
            val version = map["version"].asNonBlankString() ?: return null
            return FirmwareVersionOption(
                version = version,
                fileAvailable = map["file_available"].asBoolOrNull() == true,
                downloadUrl = map["download_url"].asNonBlankString(),
                releaseNotes = map["release_notes"].asNonBlankString(),
                releaseTime = map["release_time"].asNonBlankString(),
            )
        }
    }
}

/** Firmware update status for a single printer (`GET /api/v1/firmware/updates/{id}`). */
data class FirmwareUpdateInfo(
    val printerId: Int,
    val printerName: String,
    val model: String? = null,
    val currentVersion: String? = null,
    val latestVersion: String? = null,
    val updateAvailable: Boolean = false,
    val downloadUrl: String? = null,
    val releaseNotes: String? = null,
    val availableVersions: List<FirmwareVersionOption> = emptyList(),
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): FirmwareUpdateInfo? {
            val printerId = map["printer_id"].asIntOrNull() ?: return null
            val versions = map["available_versions"].asList().mapNotNull { entry ->
                entry.asStringMap()?.let(FirmwareVersionOption::fromMap)
            }
            return FirmwareUpdateInfo(
                printerId = printerId,
                printerName = map["printer_name"].asNonBlankString() ?: "Printer #$printerId",
                model = map["model"].asNonBlankString(),
                currentVersion = map["current_version"].asNonBlankString(),
                latestVersion = map["latest_version"].asNonBlankString(),
                updateAvailable = map["update_available"].asBoolOrNull() == true,
                downloadUrl = map["download_url"].asNonBlankString(),
                releaseNotes = map["release_notes"].asNonBlankString(),
                availableVersions = versions,
            )
        }

        fun fromJson(obj: JSONObject): FirmwareUpdateInfo? = fromMap(obj.toMap())
    }
}

/** Calibration/availability state for empty-plate camera detection. */
data class PlateDetectionStatus(
    val available: Boolean = false,
    val calibrated: Boolean = false,
    val plateType: String? = null,
    val chamberLight: Boolean = false,
    val referenceCount: Int = 0,
    val maxReferences: Int = 5,
    val message: String? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): PlateDetectionStatus = PlateDetectionStatus(
            available = map["available"].asBoolOrNull() == true,
            calibrated = map["calibrated"].asBoolOrNull() == true,
            plateType = map["plate_type"].asNonBlankString(),
            chamberLight = map["chamber_light"].asBoolOrNull() == true,
            referenceCount = map["reference_count"].asIntOrNull()
                ?: map["calibration_count"].asIntOrNull()
                ?: 0,
            maxReferences = map["max_references"].asIntOrNull() ?: 5,
            message = map["message"].asNonBlankString(),
        )
    }
}

/** Outcome of `GET /api/v1/printers/{id}/camera/check-plate`. */
data class PlateCheckResult(
    val isEmpty: Boolean = false,
    val confidence: Double? = null,
    val differencePercent: Double? = null,
    val message: String? = null,
    val needsCalibration: Boolean = false,
    val failureReason: String? = null,
    val lightWarning: Boolean = false,
    val referenceCount: Int = 0,
    val maxReferences: Int = 5,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): PlateCheckResult = PlateCheckResult(
            isEmpty = map["is_empty"].asBoolOrNull() == true,
            confidence = map["confidence"].asDoubleOrNull(),
            differencePercent = map["difference_percent"].asDoubleOrNull(),
            message = map["message"].asNonBlankString(),
            needsCalibration = map["needs_calibration"].asBoolOrNull() == true,
            failureReason = map["failure_reason"].asNonBlankString(),
            lightWarning = map["light_warning"].asBoolOrNull() == true,
            referenceCount = map["reference_count"].asIntOrNull() ?: 0,
            maxReferences = map["max_references"].asIntOrNull() ?: 5,
        )
    }
}

/** One saved empty-plate calibration reference image. */
data class PlateReference(
    val index: Int,
    val label: String? = null,
    val timestamp: String? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): PlateReference? {
            val index = map["index"].asIntOrNull() ?: return null
            return PlateReference(
                index = index,
                label = map["label"].asNonBlankString(),
                timestamp = map["timestamp"].asNonBlankString()
                    ?: map["created_at"].asNonBlankString(),
            )
        }
    }
}

/** Outcome of `POST /api/v1/printers/{id}/camera/plate-detection/calibrate`. */
data class PlateCalibrateResult(
    val success: Boolean = false,
    val message: String? = null,
    val index: Int? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): PlateCalibrateResult = PlateCalibrateResult(
            success = map["success"].asBoolOrNull() == true,
            message = map["message"].asNonBlankString(),
            index = map["index"].asIntOrNull(),
        )
    }
}

/** Per-user notification preferences (`GET/PUT /api/v1/user-notifications/preferences`). */
data class UserNotificationPreferences(
    val notifyPrintStart: Boolean = false,
    val notifyPrintComplete: Boolean = false,
    val notifyPrintFailed: Boolean = false,
    val notifyPrintStopped: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("notify_print_start", notifyPrintStart)
        .put("notify_print_complete", notifyPrintComplete)
        .put("notify_print_failed", notifyPrintFailed)
        .put("notify_print_stopped", notifyPrintStopped)

    companion object {
        fun fromMap(map: Map<String, Any?>): UserNotificationPreferences = UserNotificationPreferences(
            notifyPrintStart = map["notify_print_start"].asBoolOrNull() == true,
            notifyPrintComplete = map["notify_print_complete"].asBoolOrNull() == true,
            notifyPrintFailed = map["notify_print_failed"].asBoolOrNull() == true,
            notifyPrintStopped = map["notify_print_stopped"].asBoolOrNull() == true,
        )
    }
}

/** One toggleable event flag on a server notification provider. */
data class NotificationEventField(
    val key: String,
    val label: String,
    val group: String,
)

/** Server-configured notification provider (`GET /api/v1/notifications/`). [config] is redacted in [toString]. */
data class NotificationProvider(
    val id: Int,
    val name: String,
    val providerType: String,
    val enabled: Boolean = true,
    val attachPhoto: Boolean = false,
    val config: Map<String, Any?> = emptyMap(),
    val eventFlags: Map<String, Boolean> = emptyMap(),
    val quietHoursEnabled: Boolean = false,
    val quietHoursStart: String? = null,
    val quietHoursEnd: String? = null,
    val dailyDigestEnabled: Boolean = false,
    val dailyDigestTime: String? = null,
    val printerId: Int? = null,
    val printerIds: List<Int> = emptyList(),
    val lastSuccess: String? = null,
    val lastError: String? = null,
    val lastErrorAt: String? = null,
) {
    val isAppDevice: Boolean get() = providerType.equals("printbuddy_app", ignoreCase = true)

    fun enabledEventCount(): Int = eventFlags.values.count { it }

    override fun toString(): String =
        "NotificationProvider(id=$id, name=$name, providerType=$providerType, enabled=$enabled)"

    companion object {
        val PROVIDER_TYPES: List<Pair<String, String>> = listOf(
            "ntfy" to "ntfy",
            "pushover" to "Pushover",
            "discord" to "Discord",
            "telegram" to "Telegram",
            "homeassistant" to "Home Assistant",
            "gotify" to "Gotify",
            "bark" to "Bark",
            "webhook" to "Webhook",
            "email" to "Email",
            "notify" to "Notify",
            "callmebot" to "CallMeBot",
        )

        val EVENT_FIELDS: List<NotificationEventField> = listOf(
            NotificationEventField("on_print_start", "Print started", "Prints"),
            NotificationEventField("on_print_complete", "Print completed", "Prints"),
            NotificationEventField("on_print_failed", "Print failed", "Prints"),
            NotificationEventField("on_print_stopped", "Print stopped", "Prints"),
            NotificationEventField("on_print_progress", "Print progress", "Prints"),
            NotificationEventField("on_print_almost_done", "Print almost done", "Prints"),
            NotificationEventField("on_first_layer_complete", "First layer complete", "Prints"),
            NotificationEventField("on_bed_cooled", "Bed cooled", "Prints"),
            NotificationEventField("on_print_pause_upcoming", "Pause upcoming", "Prints"),
            NotificationEventField("on_print_confirm_request", "Print confirm request", "Prints"),
            NotificationEventField("on_plate_not_empty", "Plate not empty", "Printers & safety"),
            NotificationEventField("on_plate_clear_required", "Plate clear required", "Printers & safety"),
            NotificationEventField("on_printer_offline", "Printer offline", "Printers & safety"),
            NotificationEventField("on_printer_error", "Printer error (HMS)", "Printers & safety"),
            NotificationEventField("on_ai_failure_detection", "AI failure detection", "Printers & safety"),
            NotificationEventField("on_ha_sensor_alert", "HA sensor alert", "Printers & safety"),
            NotificationEventField("on_location_ha_sensor_alert", "Location HA sensor alert", "Printers & safety"),
            NotificationEventField("on_maintenance_due", "Maintenance due", "Printers & safety"),
            NotificationEventField("on_filament_low", "Filament low", "Filament & AMS"),
            NotificationEventField("on_print_missing_spool_assignment", "Missing spool assignment", "Filament & AMS"),
            NotificationEventField("on_ams_humidity_high", "AMS humidity high", "Filament & AMS"),
            NotificationEventField("on_ams_temperature_high", "AMS temperature high", "Filament & AMS"),
            NotificationEventField("on_ams_drying_suspended", "AMS drying suspended", "Filament & AMS"),
            NotificationEventField("on_ams_ht_humidity_high", "AMS HT humidity high", "Filament & AMS"),
            NotificationEventField("on_ams_ht_temperature_high", "AMS HT temperature high", "Filament & AMS"),
            NotificationEventField("on_stock_reorder_alert", "Stock reorder alert", "Filament & AMS"),
            NotificationEventField("on_stock_break_alert", "Stock empty alert", "Filament & AMS"),
            NotificationEventField("on_queue_job_added", "Queue job added", "Queue"),
            NotificationEventField("on_queue_job_assigned", "Queue job assigned", "Queue"),
            NotificationEventField("on_queue_job_started", "Queue job started", "Queue"),
            NotificationEventField("on_queue_job_waiting", "Queue job waiting", "Queue"),
            NotificationEventField("on_queue_job_skipped", "Queue job skipped", "Queue"),
            NotificationEventField("on_queue_job_failed", "Queue job failed", "Queue"),
            NotificationEventField("on_queue_completed", "Queue completed", "Queue"),
            NotificationEventField("on_app_message", "App messages", "Other"),
        )

        fun displayType(type: String): String = when (type.lowercase()) {
            "printbuddy_app" -> "Printbuddy App"
            else -> PROVIDER_TYPES.firstOrNull { it.first.equals(type, ignoreCase = true) }?.second ?: type
        }

        fun fromMap(map: Map<String, Any?>): NotificationProvider? {
            val id = map["id"].asIntOrNull() ?: return null
            val name = map["name"].asNonBlankString() ?: "Provider #$id"
            val providerType = map["provider_type"].asNonBlankString() ?: return null
            val flags = LinkedHashMap<String, Boolean>()
            for ((k, v) in map) {
                if (k.startsWith("on_") && v is Boolean) {
                    flags[k] = v
                }
            }
            val ids = map["printer_ids"].asList().mapNotNull { it.asIntOrNull() }
            return NotificationProvider(
                id = id,
                name = name,
                providerType = providerType,
                enabled = map["enabled"].asBoolOrNull() != false,
                attachPhoto = map["attach_photo"].asBoolOrNull() == true,
                config = map["config"].asStringMap().orEmpty(),
                eventFlags = flags,
                quietHoursEnabled = map["quiet_hours_enabled"].asBoolOrNull() == true,
                quietHoursStart = map["quiet_hours_start"].asNonBlankString(),
                quietHoursEnd = map["quiet_hours_end"].asNonBlankString(),
                dailyDigestEnabled = map["daily_digest_enabled"].asBoolOrNull() == true,
                dailyDigestTime = map["daily_digest_time"].asNonBlankString(),
                printerId = map["printer_id"].asIntOrNull(),
                printerIds = ids,
                lastSuccess = map["last_success"].asNonBlankString(),
                lastError = map["last_error"].asNonBlankString(),
                lastErrorAt = map["last_error_at"].asNonBlankString(),
            )
        }

        fun fromJson(obj: JSONObject): NotificationProvider? = fromMap(obj.toMap())
    }
}

/** One entry from `GET /api/v1/notifications/logs`. */
data class NotificationLogEntry(
    val id: Int,
    val providerId: Int,
    val providerName: String? = null,
    val providerType: String? = null,
    val eventType: String,
    val title: String,
    val message: String,
    val success: Boolean = false,
    val errorMessage: String? = null,
    val printerId: Int? = null,
    val printerName: String? = null,
    val createdAt: String? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): NotificationLogEntry? {
            val id = map["id"].asIntOrNull() ?: return null
            val providerId = map["provider_id"].asIntOrNull() ?: return null
            return NotificationLogEntry(
                id = id,
                providerId = providerId,
                providerName = map["provider_name"].asNonBlankString(),
                providerType = map["provider_type"].asNonBlankString(),
                eventType = map["event_type"].asNonBlankString() ?: "",
                title = map["title"].asNonBlankString() ?: "",
                message = map["message"].asNonBlankString() ?: "",
                success = map["success"].asBoolOrNull() == true,
                errorMessage = map["error_message"].asNonBlankString(),
                printerId = map["printer_id"].asIntOrNull(),
                printerName = map["printer_name"].asNonBlankString(),
                createdAt = map["created_at"].asNonBlankString(),
            )
        }
    }
}

/** Outcome of `POST /api/v1/notifications/{id}/test` or `test-all`. */
data class NotificationTestResult(
    val success: Boolean,
    val message: String,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): NotificationTestResult = NotificationTestResult(
            success = map["success"].asBoolOrNull() == true,
            message = map["message"].asNonBlankString()
                ?: if (map["success"].asBoolOrNull() == true) "Test sent." else "Test failed.",
        )

        fun fromJson(obj: JSONObject): NotificationTestResult = fromMap(obj.toMap())
    }
}

private fun formatHaSensorDisplayValue(
    reachable: Boolean,
    state: String?,
    value: Double?,
    unit: String?,
): String {
    if (!reachable) return "Unavailable"
    val raw = state?.trim()?.takeIf { it.isNotEmpty() }
        ?: value?.takeIf { it.isFinite() }?.let(::formatHaSensorNumber)
        ?: return "—"
    val u = unit?.trim()?.takeIf { it.isNotEmpty() }
    return if (u != null && !raw.endsWith(u)) "$raw $u" else raw
}

private fun formatHaSensorNumber(value: Double): String =
    if (value % 1.0 == 0.0 && value in -1e15..1e15) {
        value.toLong().toString()
    } else {
        value.toString()
    }

/** Helper to serialize a list of ints into a JSON array. */
internal fun List<Int>.toJsonIntArray(): JSONArray = JSONArray().apply { forEach { put(it) } }
