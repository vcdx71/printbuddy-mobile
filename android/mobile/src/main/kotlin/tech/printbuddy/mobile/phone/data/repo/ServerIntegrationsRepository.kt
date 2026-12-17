package tech.printbuddy.mobile.phone.data.repo

import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import tech.printbuddy.mobile.phone.data.model.FirmwareUpdateInfo
import tech.printbuddy.mobile.phone.data.model.HaEntityCandidate
import tech.printbuddy.mobile.phone.data.model.LocationHaSensorReading
import tech.printbuddy.mobile.phone.data.model.NotificationLogEntry
import tech.printbuddy.mobile.phone.data.model.NotificationProvider
import tech.printbuddy.mobile.phone.data.model.NotificationTestResult
import tech.printbuddy.mobile.phone.data.model.PlateCalibrateResult
import tech.printbuddy.mobile.phone.data.model.PlateCheckResult
import tech.printbuddy.mobile.phone.data.model.PlateDetectionStatus
import tech.printbuddy.mobile.phone.data.model.PlateReference
import tech.printbuddy.mobile.phone.data.model.PrinterHaSelectConfig
import tech.printbuddy.mobile.phone.data.model.PrinterHaSelectState
import tech.printbuddy.mobile.phone.data.model.PrinterHaSensorConfig
import tech.printbuddy.mobile.phone.data.model.PrinterHaSensorReading
import tech.printbuddy.mobile.phone.data.model.PrinterLocation
import tech.printbuddy.mobile.phone.data.model.UserNotificationPreferences
import tech.printbuddy.mobile.phone.data.model.asIntOrNull
import tech.printbuddy.mobile.phone.data.model.asList
import tech.printbuddy.mobile.phone.data.model.asStringMap
import tech.printbuddy.mobile.phone.data.model.parseJsonObjectOrNull
import tech.printbuddy.mobile.phone.data.model.toMap
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.PrintbuddyApiClient

/**
 * Printbuddy REST repository for Home Assistant sensors/selects (including
 * bulk dashboard lookups and location sensors), firmware update checks,
 * empty-plate camera detection, and server/user notification preferences.
 */
class ServerIntegrationsRepository(private val api: PrintbuddyApiClient) {

    // --- Home Assistant sensors & selects ---

    /** `GET /api/v1/bulk/ha-sensor-readings?ids=1,2`. Keyed by printer ID. */
    suspend fun getBulkHaSensorReadings(printerIds: List<Int>): Map<Int, List<PrinterHaSensorReading>> {
        val ids = printerIds.distinct().filter { it > 0 }
        if (ids.isEmpty()) return emptyMap()
        val raw = api.get("$ENDPOINT_BULK/ha-sensor-readings", query = mapOf("ids" to ids.joinToString(",")))
        val obj = requireJsonObject(raw, "bulk HA sensor readings").toMap()
        val out = LinkedHashMap<Int, List<PrinterHaSensorReading>>()
        for ((k, v) in obj) {
            val pid = k.trim().toIntOrNull() ?: continue
            val items = v.asList().mapNotNull { it.asStringMap()?.let(PrinterHaSensorReading::fromMap) }
            out[pid] = items
        }
        return out
    }

    /** `GET /api/v1/bulk/ha-select-states?ids=1,2[&surface=card|camera]`. Keyed by printer ID. */
    suspend fun getBulkHaSelectStates(
        printerIds: List<Int>,
        surface: String? = null,
    ): Map<Int, List<PrinterHaSelectState>> {
        val ids = printerIds.distinct().filter { it > 0 }
        if (ids.isEmpty()) return emptyMap()
        val query = linkedMapOf<String, Any?>("ids" to ids.joinToString(","))
        surface?.trim()?.takeIf { it.isNotEmpty() }?.let { query["surface"] = it }
        val raw = api.get("$ENDPOINT_BULK/ha-select-states", query = query)
        val obj = requireJsonObject(raw, "bulk HA select states").toMap()
        val out = LinkedHashMap<Int, List<PrinterHaSelectState>>()
        for ((k, v) in obj) {
            val pid = k.trim().toIntOrNull() ?: continue
            val items = v.asList().mapNotNull { it.asStringMap()?.let(PrinterHaSelectState::fromMap) }
            out[pid] = items
        }
        return out
    }

    /** `GET /api/v1/ha-sensors/by-printer/{printerId}/readings`. */
    suspend fun getPrinterHaSensorReadings(printerId: Int): List<PrinterHaSensorReading> {
        val raw = api.get("$ENDPOINT_HA_SENSORS/by-printer/$printerId/readings")
        return parseJsonObjectList(raw, "HA sensor readings", PrinterHaSensorReading::fromMap)
    }

    /** `GET /api/v1/ha-sensors/[?printer_id=]`. */
    suspend fun listHaSensors(printerId: Int? = null): List<PrinterHaSensorConfig> {
        val query = printerId?.let { mapOf("printer_id" to it) }
        val raw = api.get("$ENDPOINT_HA_SENSORS/", query = query)
        return parseJsonObjectList(raw, "HA sensors", PrinterHaSensorConfig::fromMap)
    }

    /** `GET /api/v1/ha-sensors/entities[?search=]`. */
    suspend fun searchHaSensorEntities(search: String? = null): List<HaEntityCandidate> {
        val query = search?.trim()?.takeIf { it.isNotEmpty() }?.let { mapOf("search" to it) }
        val raw = api.get("$ENDPOINT_HA_SENSORS/entities", query = query)
        return parseJsonObjectList(raw, "HA sensor entities", HaEntityCandidate::fromMap)
    }

    /** `POST /api/v1/ha-sensors/`. */
    suspend fun createHaSensor(body: JSONObject): PrinterHaSensorConfig {
        val raw = api.post("$ENDPOINT_HA_SENSORS/", jsonBody = body.toString())
        return PrinterHaSensorConfig.fromJson(requireJsonObject(raw, "HA sensor"))
            ?: throw ApiException(ApiErrorCode.MALFORMED_RESPONSE, detail = "Malformed HA sensor response")
    }

    /** `PATCH /api/v1/ha-sensors/{sensorId}`. */
    suspend fun updateHaSensor(sensorId: Int, body: JSONObject): PrinterHaSensorConfig {
        val raw = api.patch("$ENDPOINT_HA_SENSORS/$sensorId", jsonBody = body.toString())
        return PrinterHaSensorConfig.fromJson(requireJsonObject(raw, "HA sensor"))
            ?: throw ApiException(ApiErrorCode.MALFORMED_RESPONSE, detail = "Malformed HA sensor response")
    }

    /** `DELETE /api/v1/ha-sensors/{sensorId}`. */
    suspend fun deleteHaSensor(sensorId: Int) {
        api.delete("$ENDPOINT_HA_SENSORS/$sensorId")
    }

    /** `GET /api/v1/ha-selects/[?printer_id=]`. */
    suspend fun listHaSelects(printerId: Int? = null): List<PrinterHaSelectConfig> {
        val query = printerId?.let { mapOf("printer_id" to it) }
        val raw = api.get("$ENDPOINT_HA_SELECTS/", query = query)
        return parseJsonObjectList(raw, "HA selects", PrinterHaSelectConfig::fromMap)
    }

    /** `GET /api/v1/ha-selects/entities[?search=]`. */
    suspend fun searchHaSelectEntities(search: String? = null): List<HaEntityCandidate> {
        val query = search?.trim()?.takeIf { it.isNotEmpty() }?.let { mapOf("search" to it) }
        val raw = api.get("$ENDPOINT_HA_SELECTS/entities", query = query)
        return parseJsonObjectList(raw, "HA select entities", HaEntityCandidate::fromMap)
    }

    /** `POST /api/v1/ha-selects/`. */
    suspend fun createHaSelect(body: JSONObject): PrinterHaSelectConfig {
        val raw = api.post("$ENDPOINT_HA_SELECTS/", jsonBody = body.toString())
        return PrinterHaSelectConfig.fromJson(requireJsonObject(raw, "HA select"))
            ?: throw ApiException(ApiErrorCode.MALFORMED_RESPONSE, detail = "Malformed HA select response")
    }

    /** `PATCH /api/v1/ha-selects/{selectId}`. */
    suspend fun updateHaSelect(selectId: Int, body: JSONObject): PrinterHaSelectConfig {
        val raw = api.patch("$ENDPOINT_HA_SELECTS/$selectId", jsonBody = body.toString())
        return PrinterHaSelectConfig.fromJson(requireJsonObject(raw, "HA select"))
            ?: throw ApiException(ApiErrorCode.MALFORMED_RESPONSE, detail = "Malformed HA select response")
    }

    /** `DELETE /api/v1/ha-selects/{selectId}`. */
    suspend fun deleteHaSelect(selectId: Int) {
        api.delete("$ENDPOINT_HA_SELECTS/$selectId")
    }

    /** `GET /api/v1/printer-locations/`. Returns empty on route absence/403. */
    suspend fun listPrinterLocations(): List<PrinterLocation> = catchNonAuth(emptyList(), allowForbidden = true) {
        val raw = api.get("/api/v1/printer-locations/")
        parseJsonObjectList(raw, "printer locations", PrinterLocation::fromMap)
    }

    /** `GET /api/v1/location-ha-sensors/by-location/{locationId}/readings`. */
    suspend fun getLocationHaSensorReadings(
        locationId: Int,
        showOnCard: Boolean? = null,
    ): List<LocationHaSensorReading> {
        val query = showOnCard?.let { mapOf("show_on_card" to it) }
        val raw = api.get("/api/v1/location-ha-sensors/by-location/$locationId/readings", query = query)
        return parseJsonObjectList(raw, "location HA sensor readings", LocationHaSensorReading::fromMap)
    }

    // --- Firmware updates ---

    /** `GET /api/v1/bulk/firmware-updates?ids=1,2`. Keyed by printer ID. */
    suspend fun getBulkFirmwareUpdates(printerIds: List<Int>): Map<Int, FirmwareUpdateInfo> {
        val ids = printerIds.distinct().filter { it > 0 }
        if (ids.isEmpty()) return emptyMap()
        val raw = api.get("$ENDPOINT_BULK/firmware-updates", query = mapOf("ids" to ids.joinToString(",")))
        return parseJsonObjectList(raw, "firmware updates", FirmwareUpdateInfo::fromMap)
            .associateBy { it.printerId }
    }

    /** `GET /api/v1/firmware/updates`. */
    suspend fun getFirmwareUpdates(): List<FirmwareUpdateInfo> {
        val raw = api.get("/api/v1/firmware/updates")
        val map = requireJsonObject(raw, "firmware updates").toMap()
        return map["updates"].asList().mapNotNull { it.asStringMap()?.let(FirmwareUpdateInfo::fromMap) }
    }

    /** `GET /api/v1/firmware/updates/{printerId}`. Returns `null` when absent/403. */
    suspend fun getPrinterFirmwareUpdate(printerId: Int): FirmwareUpdateInfo? = try {
        val raw = api.get("/api/v1/firmware/updates/$printerId")
        FirmwareUpdateInfo.fromJson(requireJsonObject(raw, "firmware update"))
    } catch (e: CancellationException) {
        throw e
    } catch (e: ApiException) {
        if (e.isRouteAbsent || e.statusCode == 501 || e.isForbidden) null else throw e
    }

    // --- Plate detection ---

    /** `GET /api/v1/printers/{printerId}/camera/plate-detection/status`. */
    suspend fun getPlateDetectionStatus(
        printerId: Int,
        plateType: String? = null,
    ): PlateDetectionStatus? = try {
        val query = plateType?.trim()?.takeIf { it.isNotEmpty() }?.let { mapOf("plate_type" to it) }
        val raw = api.get("/api/v1/printers/$printerId/camera/plate-detection/status", query = query)
        PlateDetectionStatus.fromMap(requireJsonObject(raw, "plate detection status").toMap())
    } catch (e: CancellationException) {
        throw e
    } catch (e: ApiException) {
        if (e.isRouteAbsent || e.statusCode in setOf(501, 503) || e.isForbidden) null else throw e
    }

    /** `GET /api/v1/printers/{printerId}/camera/check-plate`. */
    suspend fun checkPlate(
        printerId: Int,
        plateType: String? = null,
        useExternal: Boolean? = null,
    ): PlateCheckResult {
        val query = linkedMapOf<String, Any?>()
        plateType?.trim()?.takeIf { it.isNotEmpty() }?.let { query["plate_type"] = it }
        useExternal?.let { query["use_external"] = it }
        val raw = api.get(
            path = "/api/v1/printers/$printerId/camera/check-plate",
            query = query.takeIf { it.isNotEmpty() },
            readTimeoutSeconds = PLATE_OP_TIMEOUT_S,
        )
        return PlateCheckResult.fromMap(requireJsonObject(raw, "plate check").toMap())
    }

    /** `POST /api/v1/printers/{printerId}/camera/plate-detection/calibrate`. */
    suspend fun calibratePlate(
        printerId: Int,
        label: String? = null,
        useExternal: Boolean? = null,
    ): PlateCalibrateResult {
        val query = linkedMapOf<String, Any?>()
        label?.trim()?.takeIf { it.isNotEmpty() }?.let { query["label"] = it }
        useExternal?.let { query["use_external"] = it }
        val raw = api.post(
            path = "/api/v1/printers/$printerId/camera/plate-detection/calibrate",
            query = query.takeIf { it.isNotEmpty() },
            readTimeoutSeconds = PLATE_OP_TIMEOUT_S,
        )
        return PlateCalibrateResult.fromMap(requireJsonObject(raw, "plate calibration").toMap())
    }

    /** `GET /api/v1/printers/{printerId}/camera/plate-detection/references`. */
    suspend fun listPlateReferences(printerId: Int): Pair<List<PlateReference>, Int> {
        val raw = api.get("/api/v1/printers/$printerId/camera/plate-detection/references")
        val map = requireJsonObject(raw, "plate references").toMap()
        val refs = map["references"].asList().mapNotNull { it.asStringMap()?.let(PlateReference::fromMap) }
        val maxRefs = map["max_references"].asIntOrNull() ?: 5
        return refs to maxRefs
    }

    /** `PUT /api/v1/printers/{printerId}/camera/plate-detection/references/{index}?label=`. */
    suspend fun updatePlateReferenceLabel(printerId: Int, index: Int, label: String) {
        api.put(
            path = "/api/v1/printers/$printerId/camera/plate-detection/references/$index",
            query = mapOf("label" to label.trim()),
        )
    }

    /** `DELETE /api/v1/printers/{printerId}/camera/plate-detection/references/{index}`. */
    suspend fun deletePlateReference(printerId: Int, index: Int) {
        api.delete("/api/v1/printers/$printerId/camera/plate-detection/references/$index")
    }

    /** Fetches a plate-detection reference thumbnail using a camera stream token (never cached in URL keys). */
    suspend fun fetchPlateReferenceThumbnail(printerId: Int, index: Int): ByteArray =
        api.fetchCameraImage("/api/v1/printers/$printerId/camera/plate-detection/references/$index/thumbnail")

    // --- Server & per-user notifications ---

    /** `GET /api/v1/user-notifications/preferences`. Returns `null` when absent/403. */
    suspend fun getUserNotificationPreferences(): UserNotificationPreferences? = try {
        val raw = api.get("/api/v1/user-notifications/preferences")
        UserNotificationPreferences.fromMap(requireJsonObject(raw, "user notification preferences").toMap())
    } catch (e: CancellationException) {
        throw e
    } catch (e: ApiException) {
        if (e.isRouteAbsent || e.statusCode == 501 || e.isForbidden) null else throw e
    }

    /** `PUT /api/v1/user-notifications/preferences`. */
    suspend fun updateUserNotificationPreferences(
        prefs: UserNotificationPreferences,
    ): UserNotificationPreferences {
        val raw = api.put("/api/v1/user-notifications/preferences", jsonBody = prefs.toJson().toString())
        return UserNotificationPreferences.fromMap(requireJsonObject(raw, "user notification preferences").toMap())
    }

    /** `GET /api/v1/notifications/`. */
    suspend fun listNotificationProviders(): List<NotificationProvider> {
        val raw = api.get("$ENDPOINT_NOTIFICATIONS/")
        return parseJsonObjectList(raw, "notification providers", NotificationProvider::fromMap)
    }

    /** `POST /api/v1/notifications/`. */
    suspend fun createNotificationProvider(body: JSONObject): NotificationProvider {
        val raw = api.post("$ENDPOINT_NOTIFICATIONS/", jsonBody = body.toString())
        return NotificationProvider.fromJson(requireJsonObject(raw, "notification provider"))
            ?: throw ApiException(ApiErrorCode.MALFORMED_RESPONSE, detail = "Malformed notification provider response")
    }

    /** `PATCH /api/v1/notifications/{providerId}`. */
    suspend fun updateNotificationProvider(providerId: Int, patch: JSONObject): NotificationProvider {
        val raw = api.patch("$ENDPOINT_NOTIFICATIONS/$providerId", jsonBody = patch.toString())
        return NotificationProvider.fromJson(requireJsonObject(raw, "notification provider"))
            ?: throw ApiException(ApiErrorCode.MALFORMED_RESPONSE, detail = "Malformed notification provider response")
    }

    /** `DELETE /api/v1/notifications/{providerId}`. */
    suspend fun deleteNotificationProvider(providerId: Int) {
        api.delete("$ENDPOINT_NOTIFICATIONS/$providerId")
    }

    /** `POST /api/v1/notifications/{providerId}/test`. */
    suspend fun testNotificationProvider(providerId: Int): NotificationTestResult {
        val raw = api.post("$ENDPOINT_NOTIFICATIONS/$providerId/test", readTimeoutSeconds = TEST_TIMEOUT_S)
        return NotificationTestResult.fromJson(requireJsonObject(raw, "notification test"))
    }

    /** `POST /api/v1/notifications/test-all`. */
    suspend fun testAllNotifications(): List<NotificationTestResult> {
        val raw = api.post("$ENDPOINT_NOTIFICATIONS/test-all", readTimeoutSeconds = TEST_TIMEOUT_S)
        val trimmed = raw.trim()
        if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            val out = ArrayList<NotificationTestResult>()
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { out.add(NotificationTestResult.fromJson(it)) }
            }
            return out
        }
        val obj = parseJsonObjectOrNull(raw)
        if (obj != null) {
            val resultsArr = obj.optJSONArray("results")
            if (resultsArr != null) {
                val out = ArrayList<NotificationTestResult>()
                for (i in 0 until resultsArr.length()) {
                    resultsArr.optJSONObject(i)?.let { out.add(NotificationTestResult.fromJson(it)) }
                }
                return out
            }
            return listOf(NotificationTestResult.fromJson(obj))
        }
        return emptyList()
    }

    /** `GET /api/v1/notifications/logs`. */
    suspend fun listNotificationLogs(
        limit: Int = 50,
        offset: Int = 0,
    ): List<NotificationLogEntry> {
        val raw = api.get(
            path = "$ENDPOINT_NOTIFICATIONS/logs",
            query = mapOf("limit" to limit.coerceIn(1, 200), "offset" to offset.coerceAtLeast(0)),
        )
        return parseJsonObjectList(raw, "notification logs", NotificationLogEntry::fromMap)
    }

    /** `DELETE /api/v1/notifications/logs[?older_than_days=]`. */
    suspend fun clearNotificationLogs(olderThanDays: Int? = null) {
        val query = olderThanDays?.let { mapOf("older_than_days" to it) }
        api.delete("$ENDPOINT_NOTIFICATIONS/logs", query = query)
    }

    companion object {
        private const val ENDPOINT_BULK = "/api/v1/bulk"
        private const val ENDPOINT_HA_SENSORS = "/api/v1/ha-sensors"
        private const val ENDPOINT_HA_SELECTS = "/api/v1/ha-selects"
        private const val ENDPOINT_NOTIFICATIONS = "/api/v1/notifications"
        private const val PLATE_OP_TIMEOUT_S = 30L
        private const val TEST_TIMEOUT_S = 30L
    }
}
