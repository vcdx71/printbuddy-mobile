package tech.printbuddy.mobile.phone.data.repo

import android.content.ContentResolver
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import tech.printbuddy.mobile.phone.data.model.BedJogSupport
import tech.printbuddy.mobile.phone.data.model.FilamentMapping
import tech.printbuddy.mobile.phone.data.model.HmsActions
import tech.printbuddy.mobile.phone.data.model.KProfile
import tech.printbuddy.mobile.phone.data.model.Printer
import tech.printbuddy.mobile.phone.data.model.PrinterCreateUpdate
import tech.printbuddy.mobile.phone.data.model.PrinterStatus
import tech.printbuddy.mobile.phone.data.model.PrinterWithStatus
import tech.printbuddy.mobile.phone.data.model.ServerFlavor
import tech.printbuddy.mobile.phone.data.model.SlotPreset
import tech.printbuddy.mobile.phone.data.model.asBoolOrNull
import tech.printbuddy.mobile.phone.data.model.asDoubleOrNull
import tech.printbuddy.mobile.phone.data.model.asIntOrNull
import tech.printbuddy.mobile.phone.data.model.asList
import tech.printbuddy.mobile.phone.data.model.asNonBlankString
import tech.printbuddy.mobile.phone.data.model.asStringList
import tech.printbuddy.mobile.phone.data.model.asStringMap
import tech.printbuddy.mobile.phone.data.model.parseJsonArrayOrNull
import tech.printbuddy.mobile.phone.data.model.parseJsonObjectOrNull
import tech.printbuddy.mobile.phone.data.model.toList
import tech.printbuddy.mobile.phone.data.model.toMap
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.net.PrintbuddyApiClient
import tech.printbuddy.mobile.phone.data.store.AuthMode
import java.io.IOException
import java.io.InputStream
import java.net.URLEncoder
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/** Classified failure reason for `POST /api/v1/printers/`. */
enum class CreatePrinterFailure {
    CONNECTION_FAILED,
    OCTOPRINT_KEY_REJECTED,
    OCTOPRINT_PERMISSIONS_MISSING,
    DUPLICATE_SERIAL,
    FORBIDDEN,
    OTHER,
}

/** Parsed `POST /api/v1/printers/` error classification. */
data class CreatePrinterError(
    val failure: CreatePrinterFailure,
    val missingPermissions: List<String> = emptyList(),
)

/** Single check row from `POST /api/v1/printers/diagnostic`. */
data class PrinterDiagnosticCheck(
    val id: String,
    val status: String,
)

/** Result of `POST /api/v1/printers/diagnostic` (Bambu printers only). */
data class PrinterDiagnosticResult(
    val ipAddress: String,
    val overall: String,
    val checks: List<PrinterDiagnosticCheck> = emptyList(),
)

/** Bound spool label for a single global tray id (`GET /printers/{id}/inventory-remain`). */
data class SlotSpool(
    val name: String? = null,
    val colorName: String? = null,
)

/** Remaining grams and bound spool labels keyed by global tray id. */
data class SlotInventory(
    val grams: Map<Int, Double> = emptyMap(),
    val spools: Map<Int, SlotSpool> = emptyMap(),
) {
    companion object {
        val EMPTY = SlotInventory()
    }
}

/** Filament loaded on active printers of a target model (`GET /printers/available-filaments`). */
data class AvailableFilament(
    val type: String,
    val color: String,
    val traySubBrands: String? = null,
    val trayInfoIdx: String? = null,
    val extruderId: Int? = null,
) {
    val label: String get() = traySubBrands?.takeIf { it.isNotEmpty() } ?: type
}

/** Inventory filament summary (`GET /printers/inventory-filaments`; absent on Printbuddy 0.2.5.7b1). */
data class InventoryFilament(
    val type: String,
    val color: String,
    val trayInfoIdx: String = "",
    val subtype: String? = null,
    val colorName: String? = null,
    val rgba: String? = null,
    val extraColors: String? = null,
    val effectType: String? = null,
    val spoolCount: Int = 0,
    val remainingGrams: Double = 0.0,
)

/** Query parameters for `POST /api/v1/printers/{id}/slots/{amsId}/{trayId}/configure`. */
data class SlotConfiguration(
    val trayInfoIdx: String,
    val trayType: String,
    val traySubBrands: String,
    val trayColor: String,
    val nozzleTempMin: Int,
    val nozzleTempMax: Int,
    val caliIdx: Int = -1,
    val nozzleDiameter: String = "0.4",
    val settingId: String = "",
    val kprofileFilamentId: String = "",
    val kprofileSettingId: String = "",
    val kValue: Double = 0.0,
) {
    fun toQuery(): Map<String, Any?> {
        val hex6 = FilamentMapping.normalizeHex(trayColor).removePrefix("#")
        val opaqueColor = if (hex6.length == 6) {
            "${hex6}FF"
        } else {
            FilamentMapping.normalizeRgba8(trayColor) ?: "FFFFFFFF"
        }
        return linkedMapOf(
            "tray_info_idx" to trayInfoIdx,
            "tray_type" to trayType,
            "tray_sub_brands" to traySubBrands,
            "tray_color" to opaqueColor,
            "nozzle_temp_min" to nozzleTempMin,
            "nozzle_temp_max" to nozzleTempMax,
            "cali_idx" to caliIdx,
            "nozzle_diameter" to nozzleDiameter,
            "setting_id" to settingId,
            "kprofile_filament_id" to kprofileFilamentId,
            "kprofile_setting_id" to kprofileSettingId,
            "k_value" to kValue,
        )
    }
}

/** Single printable object from `GET /api/v1/printers/{id}/print/objects`. */
data class PrintableObject(
    val id: Int,
    val name: String,
    val x: Double? = null,
    val y: Double? = null,
    val skipped: Boolean = false,
)

/** Response from `GET /api/v1/printers/{id}/print/objects` (Bambu only). */
data class SkipObjectsResponse(
    val objects: List<PrintableObject> = emptyList(),
    val total: Int = 0,
    val skippedCount: Int = 0,
    val isPrinting: Boolean = false,
    val bboxAll: List<Double>? = null,
)

/** Single sample from `GET /api/v1/ams-history/{printerId}/{amsId}`. */
data class AmsHistoryPoint(
    val recordedAt: String,
    val humidity: Double? = null,
    val temperature: Double? = null,
) {
    val recordedAtEpochMs: Long? get() = DateTimeUtils.parseUtcEpochMillis(recordedAt)
}

/** Response from `GET /api/v1/ams-history/{printerId}/{amsId}`. */
data class AmsHistory(
    val printerId: Int,
    val amsId: Int,
    val data: List<AmsHistoryPoint> = emptyList(),
    val minHumidity: Double? = null,
    val maxHumidity: Double? = null,
    val avgHumidity: Double? = null,
    val minTemperature: Double? = null,
    val maxTemperature: Double? = null,
    val avgTemperature: Double? = null,
)

/** Single sample from `GET /api/v1/printer-sensor-history/{printerId}`. */
data class SensorHistoryPoint(
    val recordedAt: String,
    val value: Double? = null,
    val target: Double? = null,
) {
    val recordedAtEpochMs: Long? get() = DateTimeUtils.parseUtcEpochMillis(recordedAt)
}

/** One sensor series inside [PrinterSensorHistory]. */
data class SensorHistorySeries(
    val sensorKind: String,
    val data: List<SensorHistoryPoint> = emptyList(),
    val minValue: Double? = null,
    val maxValue: Double? = null,
    val avgValue: Double? = null,
)

/** Response from `GET /api/v1/printer-sensor-history/{printerId}`. */
data class PrinterSensorHistory(
    val printerId: Int,
    val series: List<SensorHistorySeries> = emptyList(),
)

/** Scheduled AMS drying row from `/api/v1/scheduled-dryings`. */
data class ScheduledDrying(
    val id: Int,
    val printerId: Int? = null,
    val amsId: Int? = null,
    val temp: Int? = null,
    val durationHours: Int? = null,
    val scheduledAt: String? = null,
    val status: String? = null,
    val filament: String? = null,
    val raw: Map<String, Any?> = emptyMap(),
) {
    val scheduledAtEpochMs: Long? get() = DateTimeUtils.parseUtcEpochMillis(scheduledAt)
}

/** Server-side discovery capability info (`GET /api/v1/discovery/info`). */
data class DiscoveryInfo(
    val isDocker: Boolean = false,
    val ssdpRunning: Boolean = false,
    val scanRunning: Boolean = false,
    val subnets: List<String> = emptyList(),
)

/** Subnet scan kind for `/api/v1/discovery/...`. */
enum class DiscoveryScanKind(internal val scanSegment: String, internal val printersSegment: String) {
    BAMBU("scan", "printers"),
    MOONRAKER("moonraker/scan", "moonraker/printers"),
    OCTOPRINT("octoprint/scan", "octoprint/printers"),
}

/** Progress returned by `/api/v1/discovery/.../scan` and `.../scan/status`. */
data class DiscoveryScanStatus(
    val running: Boolean = false,
    val scanned: Int = 0,
    val total: Int = 0,
)

/** Candidate printer found by server-side LAN discovery. */
data class DiscoveredPrinter(
    val serial: String? = null,
    val name: String? = null,
    val ipAddress: String? = null,
    val model: String? = null,
    val apiUrl: String? = null,
)

/**
 * Printbuddy REST repository for printers, live telemetry, print/plate/axis
 * controls, bed-jog safety inspection, HMS remediation, AMS/K-profiles, custom
 * printer images, sensor history, and server-side LAN discovery.
 *
 * Security invariants:
 * - Write-only `accessCode`, `authToken`, and `externalCameraUrl` are sent only
 *   when non-blank and are never logged or persisted.
 * - `fetchBedJogSupport` ALWAYS reads `GET /openapi.json` fresh (never cached
 *   across restarts or inferred from Printbuddy's version) and fails closed to
 *   [BedJogSupport.UNKNOWN].
 * - `DELETE /api/v1/printers/{id}` and `klipper/...` are intentionally absent
 *   (not wired in the Printbuddy contract).
 */
class PrintersRepository(private val api: PrintbuddyApiClient) {

    /** `GET /api/v1/printers/` (trailing slash required). */
    suspend fun list(): List<Printer> {
        val raw = api.get(ENDPOINT_PRINTERS)
        return parseJsonObjectList(raw, "printers", Printer::fromMap)
    }

    /** `GET /api/v1/printers/{id}`. */
    suspend fun get(printerId: Int): Printer {
        val raw = api.get("$ENDPOINT_PRINTER_BASE/$printerId")
        return parseRequiredPrinter(raw, "printer")
    }

    /** `GET /api/v1/printers/{id}/status`. */
    suspend fun getStatus(printerId: Int): PrinterStatus {
        val raw = api.get("$ENDPOINT_PRINTER_BASE/$printerId/status")
        val obj = requireJsonObject(raw, "printer status")
        return PrinterStatus.fromJson(obj, fallbackId = printerId).clearedIfOffline()
    }

    /** Like [getStatus], returning `null` on non-auth/non-edge [ApiException]. */
    suspend fun getStatusOrNull(printerId: Int): PrinterStatus? =
        catchNonAuth(null) { getStatus(printerId) }

    /** Fetches the printer roster and every printer's live status concurrently. */
    suspend fun listWithStatus(): List<PrinterWithStatus> = coroutineScope {
        val printers = list()
        printers.map { printer ->
            async { PrinterWithStatus(printer = printer, status = getStatusOrNull(printer.id)) }
        }.awaitAll()
    }

    /** `POST /api/v1/printers/{id}/refresh-status` — triggers `pushall` over WS. */
    suspend fun refreshStatus(printerId: Int) {
        api.post("$ENDPOINT_PRINTER_BASE/$printerId/refresh-status")
    }

    /**
     * `POST /api/v1/printers/` (trailing slash required). Tests live connection
     * before persisting. Blank `accessCode`/`authToken`/`externalCameraUrl` are
     * stripped so write-only secrets are transmitted only when non-blank.
     */
    suspend fun create(request: PrinterCreateUpdate): Printer {
        val sanitized = sanitizeWriteRequest(request)
        val body = sanitized.toCreateJson()
        if (sanitized.accessCode == null) {
            body.remove("access_code")
        }
        val raw = api.post(ENDPOINT_PRINTERS, jsonBody = body.toString())
        return parseRequiredPrinter(raw, "created printer")
    }

    /**
     * `PATCH /api/v1/printers/{id}` — requires `printers:update` (denied to API keys).
     * Blank `accessCode`/`authToken`/`externalCameraUrl` are omitted so existing
     * server-side secrets remain untouched.
     */
    suspend fun update(printerId: Int, request: PrinterCreateUpdate): Printer {
        requireNonApiKey(api, "API keys cannot modify printer configuration")
        val sanitized = sanitizeWriteRequest(request)
        val raw = api.patch(
            path = "$ENDPOINT_PRINTER_BASE/$printerId",
            jsonBody = sanitized.toUpdateJson().toString(),
        )
        return parseRequiredPrinter(raw, "updated printer")
    }

    /**
     * `POST /api/v1/printers/diagnostic` (Bambu only). `accessCode` is included
     * only when non-blank and never logged.
     */
    suspend fun diagnose(
        ipAddress: String,
        serialNumber: String? = null,
        accessCode: String? = null,
    ): PrinterDiagnosticResult {
        val body = JSONObject().apply {
            put("ip_address", ipAddress.trim())
            serialNumber?.trim()?.takeIf { it.isNotEmpty() }?.let { put("serial_number", it) }
            accessCode?.takeIf { it.isNotBlank() }?.let { put("access_code", it) }
        }
        val raw = api.post("$ENDPOINT_PRINTER_BASE/diagnostic", jsonBody = body.toString())
        val map = requireJsonObject(raw, "printer diagnostic").toMap()
        val checks = map["checks"].asList().mapNotNull { entry ->
            val m = entry.asStringMap() ?: return@mapNotNull null
            val id = m["id"].asNonBlankString() ?: return@mapNotNull null
            PrinterDiagnosticCheck(id = id, status = m["status"].asNonBlankString().orEmpty())
        }
        return PrinterDiagnosticResult(
            ipAddress = map["ip_address"].asNonBlankString() ?: ipAddress.trim(),
            overall = map["overall"].asNonBlankString().orEmpty(),
            checks = checks,
        )
    }

    /**
     * `GET /api/v1/printers/{id}/camera/access`. Returns `null` when the route
     * is absent (`404`/`405`, as on Printbuddy 0.2.5.7b1).
     */
    suspend fun checkCameraAccess(printerId: Int): Boolean? = catchRouteAbsent(null) {
        val raw = api.get("$ENDPOINT_PRINTER_BASE/$printerId/camera/access")
        requireJsonObject(raw, "camera access").toMap()["allowed"].asBoolOrNull() == true
    }

    /**
     * `GET /api/v1/printers/inventory-filaments`. Returns `null` when the route
     * is absent (`404`/`405`, as on Printbuddy 0.2.5.7b1).
     */
    suspend fun getInventoryFilaments(): List<InventoryFilament>? = catchRouteAbsent(null) {
        val raw = api.get("$ENDPOINT_PRINTER_BASE/inventory-filaments")
        val map = requireJsonObject(raw, "inventory filaments").toMap()
        map["filaments"].asList().mapNotNull { entry ->
            val m = entry.asStringMap() ?: return@mapNotNull null
            InventoryFilament(
                type = m["type"].asNonBlankString().orEmpty(),
                color = m["color"].asNonBlankString().orEmpty(),
                trayInfoIdx = m["tray_info_idx"].asNonBlankString().orEmpty(),
                subtype = m["subtype"].asNonBlankString(),
                colorName = m["color_name"].asNonBlankString(),
                rgba = m["rgba"].asNonBlankString(),
                extraColors = m["extra_colors"].asNonBlankString(),
                effectType = m["effect_type"].asNonBlankString(),
                spoolCount = m["spool_count"].asIntOrNull() ?: 0,
                remainingGrams = m["remaining_grams"].asDoubleOrNull() ?: 0.0,
            )
        }
    }

    /** `GET /api/v1/printers/{id}/inventory-remain`. Returns [SlotInventory.EMPTY] on non-auth/403 failure. */
    suspend fun getInventoryRemain(printerId: Int): SlotInventory =
        catchNonAuth(SlotInventory.EMPTY, allowForbidden = true) {
            val raw = api.get("$ENDPOINT_PRINTER_BASE/$printerId/inventory-remain")
            val map = requireJsonObject(raw, "inventory remain").toMap()
            val grams = LinkedHashMap<Int, Double>()
            map["inventory_remain_g"].asStringMap()?.forEach { (k, v) ->
                val id = k.trim().toIntOrNull()
                val g = v.asDoubleOrNull()
                if (id != null && g != null) grams[id] = g
            }
            val spools = LinkedHashMap<Int, SlotSpool>()
            map["slot_materials"].asList().forEach { entry ->
                val row = entry.asStringMap() ?: return@forEach
                val id = row["global_tray_id"].asIntOrNull() ?: return@forEach
                val spool = row["spool"].asStringMap() ?: return@forEach
                val name = listOf("brand", "material", "subtype")
                    .mapNotNull { spool[it].asNonBlankString() }
                    .joinToString(" ")
                    .takeIf { it.isNotEmpty() }
                spools[id] = SlotSpool(
                    name = name,
                    colorName = spool["color_name"].asNonBlankString(),
                )
            }
            SlotInventory(grams = grams, spools = spools)
        }

    /** `GET /api/v1/printers/available-filaments?model=...[&location=...]`. */
    suspend fun getAvailableFilaments(
        model: String,
        location: String? = null,
    ): List<AvailableFilament> = catchRouteAbsent(emptyList()) {
        val query = linkedMapOf<String, Any?>("model" to model)
        location?.trim()?.takeIf { it.isNotEmpty() }?.let { query["location"] = it }
        val raw = api.get("$ENDPOINT_PRINTER_BASE/available-filaments", query = query)
        parseJsonObjectList(raw, "available filaments") { m ->
            val type = m["type"].asNonBlankString() ?: return@parseJsonObjectList null
            AvailableFilament(
                type = type,
                color = m["color"].asNonBlankString().orEmpty(),
                traySubBrands = m["tray_sub_brands"].asNonBlankString(),
                trayInfoIdx = m["tray_info_idx"].asNonBlankString(),
                extruderId = m["extruder_id"].asIntOrNull(),
            )
        }
    }

    // --- Custom printer image & cover (printer-only; no token embedded) ---

    /** Token-free media URL for `GET /api/v1/printers/{id}/image[?v=<filename>]`. */
    fun imageUrl(printerId: Int, version: String? = null): String {
        val base = "$ENDPOINT_PRINTER_BASE/$printerId/image"
        val clean = version?.trim()?.takeIf { it.isNotEmpty() }
        return if (clean != null) {
            api.mediaUrl("$base?v=${encodeQueryComponent(clean)}")
        } else {
            api.mediaUrl(base)
        }
    }

    /** Token-free media URL for `GET /api/v1/printers/{id}/cover[?view=top|pick]`. */
    fun coverUrl(printerId: Int, view: String? = null): String {
        val base = "$ENDPOINT_PRINTER_BASE/$printerId/cover"
        val clean = view?.trim()?.takeIf { it.isNotEmpty() }
        return if (clean != null) {
            api.mediaUrl("$base?view=${encodeQueryComponent(clean)}")
        } else {
            api.mediaUrl(base)
        }
    }

    /**
     * `POST /api/v1/printers/{id}/image` (Printbuddy; `printers:update`, no API key).
     * Streams directly from [contentResolver] + [uri] without buffering into RAM.
     */
    suspend fun uploadPrinterImage(
        printerId: Int,
        contentResolver: ContentResolver,
        uri: Uri,
        fileName: String,
        contentType: String? = null,
        contentLength: Long? = null,
        onProgress: ((bytesWritten: Long, totalBytes: Long) -> Unit)? = null,
    ): Printer = uploadPrinterImage(
        printerId = printerId,
        body = contentUriRequestBody(contentResolver, uri, contentType, contentLength, onProgress),
        fileName = fileName,
    )

    /** Pure [RequestBody] overload of [uploadPrinterImage] for tests and streaming callers. */
    suspend fun uploadPrinterImage(
        printerId: Int,
        body: RequestBody,
        fileName: String,
    ): Printer {
        requireNonApiKey(api, "API keys cannot upload printer images")
        val raw = api.postMultipart(
            path = "$ENDPOINT_PRINTER_BASE/$printerId/image",
            fieldName = "file",
            fileName = fileName,
            body = body,
        )
        return parseRequiredPrinter(raw, "printer image upload")
    }

    /** `DELETE /api/v1/printers/{id}/image` (Printbuddy; `printers:update`, no API key). */
    suspend fun deletePrinterImage(printerId: Int): Printer {
        requireNonApiKey(api, "API keys cannot delete printer images")
        val raw = api.delete("$ENDPOINT_PRINTER_BASE/$printerId/image")
        return parseRequiredPrinter(raw, "printer image delete")
    }

    // --- Print & plate controls ---

    suspend fun pause(printerId: Int) {
        api.post("$ENDPOINT_PRINTER_BASE/$printerId/print/pause")
    }

    suspend fun resume(printerId: Int) {
        api.post("$ENDPOINT_PRINTER_BASE/$printerId/print/resume")
    }

    suspend fun stop(printerId: Int) {
        api.post("$ENDPOINT_PRINTER_BASE/$printerId/print/stop")
    }

    /**
     * `POST /api/v1/printers/{id}/clear-plate`. Returns `false` when the route
     * is absent (`404`/`405`), `true` when accepted, and rethrows other errors.
     */
    suspend fun clearPlate(printerId: Int): Boolean = catchRouteAbsent(false) {
        api.post("$ENDPOINT_PRINTER_BASE/$printerId/clear-plate")
        true
    }

    // --- Speed, light, temperatures, airduct, fans, extruder ---

    /** `POST /api/v1/printers/{id}/print-speed?mode=1..4` (Bambu only). */
    suspend fun setSpeed(printerId: Int, mode: Int) {
        require(mode in 1..4) { "Speed mode must be in 1..4" }
        api.post("$ENDPOINT_PRINTER_BASE/$printerId/print-speed", query = mapOf("mode" to mode))
    }

    /** `POST /api/v1/printers/{id}/chamber-light?on=true|false`. */
    suspend fun setLight(printerId: Int, on: Boolean) {
        api.post("$ENDPOINT_PRINTER_BASE/$printerId/chamber-light", query = mapOf("on" to on))
    }

    /** `POST /api/v1/printers/{id}/temperature/nozzle?target=0..320&nozzle=0|1`. */
    suspend fun setNozzleTemperature(printerId: Int, target: Int, nozzle: Int = 0) {
        require(target in 0..320) { "Nozzle target must be in 0..320" }
        require(nozzle == 0 || nozzle == 1) { "Nozzle index must be 0 or 1" }
        api.post(
            path = "$ENDPOINT_PRINTER_BASE/$printerId/temperature/nozzle",
            query = linkedMapOf("target" to target, "nozzle" to nozzle),
        )
    }

    /** `POST /api/v1/printers/{id}/temperature/bed?target=0..140`. */
    suspend fun setBedTemperature(printerId: Int, target: Int) {
        require(target in 0..140) { "Bed target must be in 0..140" }
        api.post("$ENDPOINT_PRINTER_BASE/$printerId/temperature/bed", query = mapOf("target" to target))
    }

    /** `POST /api/v1/printers/{id}/temperature/chamber?target=0..65` (hard ceiling 65 C). */
    suspend fun setChamberTemperature(printerId: Int, target: Int) {
        require(target in 0..MAX_CHAMBER_TEMP_C) { "Chamber target must be in 0..$MAX_CHAMBER_TEMP_C" }
        api.post(
            path = "$ENDPOINT_PRINTER_BASE/$printerId/temperature/chamber",
            query = mapOf("target" to target),
        )
    }

    /** Convenience setter applying each non-null target temperature in sequence. */
    suspend fun setTemperatures(
        printerId: Int,
        nozzle: Int? = null,
        nozzle2: Int? = null,
        bed: Int? = null,
        chamber: Int? = null,
    ) {
        nozzle?.let { setNozzleTemperature(printerId, it, nozzle = 0) }
        nozzle2?.let { setNozzleTemperature(printerId, it, nozzle = 1) }
        bed?.let { setBedTemperature(printerId, it) }
        chamber?.let { setChamberTemperature(printerId, it) }
    }

    /** `POST /api/v1/printers/{id}/airduct-mode?mode=cooling|heating`. */
    suspend fun setAirductMode(printerId: Int, heating: Boolean) {
        val mode = if (heating) "heating" else "cooling"
        api.post("$ENDPOINT_PRINTER_BASE/$printerId/airduct-mode", query = mapOf("mode" to mode))
    }

    /** `POST /api/v1/printers/{id}/fan-speed?fan=part|aux|aux2|chamber&speed=0..100`. */
    suspend fun setFanSpeed(printerId: Int, fan: String, speed: Int) {
        require(fan in ALLOWED_FANS) { "Unsupported fan: $fan" }
        require(speed in 0..100) { "Fan speed must be in 0..100" }
        api.post(
            path = "$ENDPOINT_PRINTER_BASE/$printerId/fan-speed",
            query = linkedMapOf("fan" to fan, "speed" to speed),
        )
    }

    /** Convenience setter applying each non-null fan percentage (`0..100`) in sequence. */
    suspend fun setFans(
        printerId: Int,
        part: Int? = null,
        aux: Int? = null,
        aux2: Int? = null,
        chamber: Int? = null,
    ) {
        part?.let { setFanSpeed(printerId, "part", it) }
        aux?.let { setFanSpeed(printerId, "aux", it) }
        aux2?.let { setFanSpeed(printerId, "aux2", it) }
        chamber?.let { setFanSpeed(printerId, "chamber", it) }
    }

    /** `POST /api/v1/printers/{id}/select-extruder?extruder=0|1` (0 right, 1 left). */
    suspend fun selectExtruder(printerId: Int, extruder: Int) {
        require(extruder == 0 || extruder == 1) { "Extruder must be 0 or 1" }
        api.post(
            path = "$ENDPOINT_PRINTER_BASE/$printerId/select-extruder",
            query = mapOf("extruder" to extruder),
        )
    }

    // --- Movement, jog & safety-critical bed-jog resolution ---

    /** `POST /api/v1/printers/{id}/home-axes?axes=all`. */
    suspend fun home(printerId: Int) {
        api.post("$ENDPOINT_PRINTER_BASE/$printerId/home-axes", query = mapOf("axes" to "all"))
    }

    /** `POST /api/v1/printers/{id}/xy-jog?x=&y=` (`|x|,|y| <= 200`, at least one non-zero). */
    suspend fun xyJog(printerId: Int, x: Double = 0.0, y: Double = 0.0) {
        require((x != 0.0 || y != 0.0) && abs(x) <= 200.0 && abs(y) <= 200.0) {
            "XY jog distance out of range"
        }
        api.post("$ENDPOINT_PRINTER_BASE/$printerId/xy-jog", query = linkedMapOf("x" to x, "y" to y))
    }

    /**
     * `POST /api/v1/printers/{id}/bed-jog?distance=&force=` (`0 < |distance| <= 200`).
     * Callers moving Z on a Bambu printer should compute the signed [distance]
     * via [BedJogSupport.distance] using a fresh [fetchBedJogSupport] result.
     */
    suspend fun bedJog(printerId: Int, distance: Double, force: Boolean = false) {
        require(distance != 0.0 && abs(distance) <= 200.0) { "Bed jog distance out of range" }
        api.post(
            path = "$ENDPOINT_PRINTER_BASE/$printerId/bed-jog",
            query = linkedMapOf("distance" to distance, "force" to force),
        )
    }

    /**
     * Computes the safety-checked Z distance via [BedJogSupport.distance] and
     * dispatches [bedJog]. Returns `false` without sending when Z jog must stay
     * disabled (unknown Bambu model or [BedJogSupport.UNKNOWN] on A1-family).
     */
    suspend fun bedJogStep(
        printerId: Int,
        up: Boolean,
        step: Double,
        model: String?,
        support: BedJogSupport,
        isBambu: Boolean = true,
        force: Boolean = false,
    ): Boolean {
        val distance = BedJogSupport.distance(
            up = up,
            step = step,
            model = model,
            support = support,
            isBambu = isBambu,
        ) ?: return false
        bedJog(printerId, distance, force = force)
        return true
    }

    /** `POST /api/v1/printers/{id}/extruder-jog?distance=` (`0 < |distance| <= 100`). */
    suspend fun extruderJog(printerId: Int, distance: Double) {
        require(distance != 0.0 && abs(distance) <= 100.0) { "Extruder jog distance out of range" }
        api.post(
            path = "$ENDPOINT_PRINTER_BASE/$printerId/extruder-jog",
            query = mapOf("distance" to distance),
        )
    }

    /**
     * ALWAYS fetches `GET /openapi.json` fresh from the server root and parses
     * via [BedJogSupport.fromOpenApi]. Never cached in memory or disk and never
     * inferred from Printbuddy's version number; fails closed to
     * [BedJogSupport.UNKNOWN] on any non-auth error or missing/ambiguous text.
     */
    suspend fun fetchBedJogSupport(
        flavor: ServerFlavor = ServerFlavor.PRINTBUDDY,
    ): BedJogSupport = catchNonAuth(BedJogSupport.UNKNOWN, allowForbidden = true) {
        val raw = api.get(ENDPOINT_OPENAPI)
        BedJogSupport.fromOpenApi(parseJsonObjectOrNull(raw), flavor = flavor)
    }

    // --- Drying & scheduled dryings ---

    /** `POST /api/v1/printers/{id}/drying/start` (`temp` 45..85 C, `durationHours` 1..24). */
    suspend fun startDrying(
        printerId: Int,
        amsId: Int,
        temp: Int,
        durationHours: Int,
        filament: String? = null,
        rotateTray: Boolean? = null,
    ) {
        require(temp in 45..85) { "Drying temperature must be in 45..85" }
        require(durationHours in 1..24) { "Drying duration must be in 1..24 hours" }
        val query = linkedMapOf<String, Any?>(
            "ams_id" to amsId,
            "temp" to temp,
            "duration" to durationHours,
        )
        filament?.trim()?.takeIf { it.isNotEmpty() }?.let { query["filament"] = it }
        rotateTray?.let { query["rotate_tray"] = it }
        api.post("$ENDPOINT_PRINTER_BASE/$printerId/drying/start", query = query)
    }

    /** `POST /api/v1/printers/{id}/drying/stop?ams_id=`. */
    suspend fun stopDrying(printerId: Int, amsId: Int) {
        api.post("$ENDPOINT_PRINTER_BASE/$printerId/drying/stop", query = mapOf("ams_id" to amsId))
    }

    /** `GET /api/v1/scheduled-dryings[?printer_id=]`. */
    suspend fun listScheduledDryings(printerId: Int? = null): List<ScheduledDrying> =
        catchRouteAbsent(emptyList()) {
            val query = printerId?.let { mapOf("printer_id" to it) }
            val raw = api.get(ENDPOINT_SCHEDULED_DRYINGS, query = query)
            parseJsonObjectList(raw, "scheduled dryings", ::parseScheduledDrying)
        }

    /** `POST /api/v1/scheduled-dryings`. */
    suspend fun createScheduledDrying(payload: Map<String, Any?>): ScheduledDrying? {
        val raw = api.post(
            path = ENDPOINT_SCHEDULED_DRYINGS,
            jsonBody = payload.toJsonPreservingNulls().toString(),
        )
        return parseJsonObjectOrNull(raw)?.toMap()?.let(::parseScheduledDrying)
    }

    /** `DELETE /api/v1/scheduled-dryings/{id}`. */
    suspend fun deleteScheduledDrying(dryingId: Int) {
        api.delete("$ENDPOINT_SCHEDULED_DRYINGS/$dryingId")
    }

    // --- HMS errors ---

    /**
     * `POST /api/v1/printers/{id}/hms/clear` (printer-wide). Immediately nudges
     * `refresh-status` (best-effort) so standing 16-char `hms[]` faults can be
     * read back via [getStatus].
     */
    suspend fun dismissHms(printerId: Int) {
        api.post("$ENDPOINT_PRINTER_BASE/$printerId/hms/clear")
        try {
            refreshStatus(printerId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: ApiException) {
            // Best-effort republish hint; clear itself already succeeded.
        }
    }

    /**
     * Calls [dismissHms] then polls `GET /api/v1/printers/{id}/status` up to
     * [attempts] times [intervalMs] apart (default 3 x 1500 ms) so callers can
     * confirm whether standing `hms[]` faults returned.
     */
    suspend fun dismissHmsAndPoll(
        printerId: Int,
        attempts: Int = HMS_READBACK_ATTEMPTS,
        intervalMs: Long = HMS_READBACK_INTERVAL_MS,
    ): PrinterStatus? {
        dismissHms(printerId)
        var latest: PrinterStatus? = null
        val tries = attempts.coerceAtLeast(1)
        for (i in 0 until tries) {
            delay(intervalMs)
            val status = getStatusOrNull(printerId)
            if (status != null) {
                latest = status
                if (status.hmsErrors.isEmpty()) return status
            }
        }
        return latest
    }

    /**
     * `POST /api/v1/printers/{id}/hms/execute-action`. [printErrorFullCode]
     * MUST be the fault's `full_code` verbatim (8 or 16 hex chars, never rebuilt
     * from `attr`/`code`). [action] must belong to [HmsActions.effective].
     */
    suspend fun hmsAction(
        printerId: Int,
        printErrorFullCode: String,
        action: String,
        jobId: String? = null,
    ) {
        val code = printErrorFullCode.trim()
        require(code.isNotEmpty()) { "HMS full_code is required" }
        require(action in HmsActions.effective) { "HMS action is not whitelisted: $action" }
        val body = JSONObject().apply {
            put("print_error", code)
            put("action", action)
            jobId?.takeIf { it.isNotEmpty() }?.let { put("job_id", it) }
        }
        api.post("$ENDPOINT_PRINTER_BASE/$printerId/hms/execute-action", jsonBody = body.toString())
    }

    // --- AMS, slot presets & K-profiles ---

    /** `POST /api/v1/printers/{id}/ams/load?tray_id=<global>[&extruder_id=0|1]`. */
    suspend fun amsLoad(printerId: Int, globalTrayId: Int, extruderId: Int? = null) {
        require(extruderId == null || extruderId == 0 || extruderId == 1) {
            "Extruder id must be 0 or 1"
        }
        val query = linkedMapOf<String, Any?>("tray_id" to globalTrayId)
        extruderId?.let { query["extruder_id"] = it }
        api.post("$ENDPOINT_PRINTER_BASE/$printerId/ams/load", query = query)
    }

    /** `POST /api/v1/printers/{id}/ams/unload[?tray_id=<global>]`. */
    suspend fun amsUnload(printerId: Int, globalTrayId: Int? = null) {
        val query = globalTrayId?.let { mapOf("tray_id" to it) }
        api.post("$ENDPOINT_PRINTER_BASE/$printerId/ams/unload", query = query)
    }

    /** `POST /api/v1/printers/{id}/ams/{amsId}/slot/{slotId}/refresh` (local ids). */
    suspend fun rereadAms(printerId: Int, amsId: Int, slotId: Int) {
        api.post("$ENDPOINT_PRINTER_BASE/$printerId/ams/$amsId/slot/$slotId/refresh")
    }

    /**
     * `POST /api/v1/printers/{id}/slots/{amsId}/{trayId}/configure` (local ids).
     * Returns the resulting `tray_info_idx` when reported by the server.
     */
    suspend fun configureSlot(
        printerId: Int,
        amsId: Int,
        trayId: Int,
        config: SlotConfiguration,
    ): String? {
        val raw = api.post(
            path = "$ENDPOINT_PRINTER_BASE/$printerId/slots/$amsId/$trayId/configure",
            query = config.toQuery(),
        )
        return parseJsonObjectOrNull(raw)?.optNonBlank("tray_info_idx")
    }

    /** `POST /api/v1/printers/{id}/ams/{amsId}/tray/{trayId}/reset` (local ids). */
    suspend fun resetSlot(printerId: Int, amsId: Int, trayId: Int) {
        api.post("$ENDPOINT_PRINTER_BASE/$printerId/ams/$amsId/tray/$trayId/reset")
    }

    /**
     * `GET /api/v1/printers/{id}/slot-presets`. Keyed by `(amsId, trayId)` read
     * from inside each entry (not the outer map key). Degrades to empty on
     * non-auth/403 errors.
     */
    suspend fun getSlotPresets(printerId: Int): Map<Pair<Int, Int>, SlotPreset> =
        catchNonAuth(emptyMap(), allowForbidden = true) {
            val raw = api.get("$ENDPOINT_PRINTER_BASE/$printerId/slot-presets")
            val obj = parseJsonObjectOrNull(raw) ?: return@catchNonAuth emptyMap()
            val out = LinkedHashMap<Pair<Int, Int>, SlotPreset>()
            val map = obj.toMap()
            for (value in map.values) {
                val entry = value.asStringMap() ?: continue
                val preset = SlotPreset.fromMap(entry)
                val amsId = entry["ams_id"].asIntOrNull() ?: -1
                val trayId = entry["tray_id"].asIntOrNull() ?: -1
                out[amsId to trayId] = preset
            }
            out
        }

    /** `GET /api/v1/printers/{id}/slot-presets/{amsId}/{trayId}`. */
    suspend fun getSlotPreset(printerId: Int, amsId: Int, trayId: Int): SlotPreset? =
        catchRouteAbsent(null) {
            val raw = api.get("$ENDPOINT_PRINTER_BASE/$printerId/slot-presets/$amsId/$trayId")
            parseJsonObjectOrNull(raw)?.toMap()?.let(SlotPreset::fromMap)
        }

    /**
     * `PUT /api/v1/printers/{id}/slot-presets/{amsId}/{trayId}`. Requires
     * `printers:update`; skipped (returns `false`) when [AuthMode.API_KEY] is active.
     */
    suspend fun saveSlotPreset(
        printerId: Int,
        amsId: Int,
        trayId: Int,
        presetId: String,
        presetName: String,
        presetSource: String,
        trayInfoIdx: String? = null,
    ): Boolean {
        if (api.authMode == AuthMode.API_KEY) return false
        val query = linkedMapOf<String, Any?>(
            "preset_id" to presetId,
            "preset_name" to presetName,
            "preset_source" to presetSource,
        )
        trayInfoIdx?.takeIf { it.isNotEmpty() }?.let { query["tray_info_idx"] = it }
        api.put(
            path = "$ENDPOINT_PRINTER_BASE/$printerId/slot-presets/$amsId/$trayId",
            query = query,
        )
        return true
    }

    /** `GET /api/v1/printers/{id}/kprofiles/?nozzle_diameter=...` (trailing slash required). */
    suspend fun getKProfiles(printerId: Int, nozzleDiameter: String): List<KProfile> {
        val raw = api.get(
            path = "$ENDPOINT_PRINTER_BASE/$printerId/kprofiles/",
            query = mapOf("nozzle_diameter" to nozzleDiameter),
        )
        val map = requireJsonObject(raw, "k-profiles").toMap()
        return map["profiles"].asList().mapNotNull { it.asStringMap()?.let(KProfile::fromMap) }
    }

    // --- Skip objects (Bambu only) ---

    /** `GET /api/v1/printers/{id}/print/objects[?reload=true]`. */
    suspend fun getPrintObjects(printerId: Int, reload: Boolean = false): SkipObjectsResponse {
        val query = if (reload) mapOf("reload" to true) else null
        val raw = api.get("$ENDPOINT_PRINTER_BASE/$printerId/print/objects", query = query)
        val map = requireJsonObject(raw, "print objects").toMap()
        val objects = map["objects"].asList().mapNotNull { entry ->
            val m = entry.asStringMap() ?: return@mapNotNull null
            val id = m["id"].asIntOrNull() ?: return@mapNotNull null
            PrintableObject(
                id = id,
                name = m["name"].asNonBlankString() ?: "#$id",
                x = m["x"].asDoubleOrNull(),
                y = m["y"].asDoubleOrNull(),
                skipped = m["skipped"].asBoolOrNull() ?: false,
            )
        }
        val bbox = map["bbox_all"].asList().mapNotNull { it.asDoubleOrNull() }.takeIf { it.isNotEmpty() }
        return SkipObjectsResponse(
            objects = objects,
            total = map["total"].asIntOrNull() ?: objects.size,
            skippedCount = map["skipped_count"].asIntOrNull() ?: objects.count { it.skipped },
            isPrinting = map["is_printing"].asBoolOrNull() ?: false,
            bboxAll = bbox,
        )
    }

    /** `POST /api/v1/printers/{id}/print/skip-objects` — bare JSON array with `application/json`. */
    suspend fun skipObjects(printerId: Int, objectIds: List<Int>) {
        if (objectIds.isEmpty()) return
        val payload = JSONArray().apply { objectIds.forEach { put(it) } }.toString()
        api.post("$ENDPOINT_PRINTER_BASE/$printerId/print/skip-objects", jsonBody = payload)
    }

    // --- Sensor history ---

    /** `GET /api/v1/ams-history/{printerId}/{amsId}?hours=1..168`. */
    suspend fun getAmsHistory(printerId: Int, amsId: Int, hours: Int = 24): AmsHistory {
        val clamped = hours.coerceIn(1, 168)
        val raw = api.get(
            path = "$ENDPOINT_AMS_HISTORY/$printerId/$amsId",
            query = mapOf("hours" to clamped),
        )
        val map = requireJsonObject(raw, "AMS history").toMap()
        val points = map["data"].asList().mapNotNull { entry ->
            val m = entry.asStringMap() ?: return@mapNotNull null
            val ts = m["recorded_at"].asNonBlankString() ?: return@mapNotNull null
            AmsHistoryPoint(
                recordedAt = ts,
                humidity = m["humidity"].asDoubleOrNull(),
                temperature = m["temperature"].asDoubleOrNull(),
            )
        }
        return AmsHistory(
            printerId = map["printer_id"].asIntOrNull() ?: printerId,
            amsId = map["ams_id"].asIntOrNull() ?: amsId,
            data = points,
            minHumidity = map["min_humidity"].asDoubleOrNull(),
            maxHumidity = map["max_humidity"].asDoubleOrNull(),
            avgHumidity = map["avg_humidity"].asDoubleOrNull(),
            minTemperature = map["min_temperature"].asDoubleOrNull(),
            maxTemperature = map["max_temperature"].asDoubleOrNull(),
            avgTemperature = map["avg_temperature"].asDoubleOrNull(),
        )
    }

    /** `GET /api/v1/printer-sensor-history/{printerId}?hours=1..168[&kinds=nozzle,bed]`. */
    suspend fun getSensorHistory(
        printerId: Int,
        hours: Int = 24,
        kinds: List<String>? = null,
    ): PrinterSensorHistory {
        val query = linkedMapOf<String, Any?>("hours" to hours.coerceIn(1, 168))
        val joined = kinds?.map { it.trim() }?.filter { it.isNotEmpty() }?.joinToString(",")
        if (!joined.isNullOrEmpty()) query["kinds"] = joined
        val raw = api.get("$ENDPOINT_SENSOR_HISTORY/$printerId", query = query)
        val map = requireJsonObject(raw, "sensor history").toMap()
        val series = map["series"].asList().mapNotNull { entry ->
            val m = entry.asStringMap() ?: return@mapNotNull null
            val kind = m["sensor_kind"].asNonBlankString() ?: return@mapNotNull null
            val points = m["data"].asList().mapNotNull { pt ->
                val pm = pt.asStringMap() ?: return@mapNotNull null
                val ts = pm["recorded_at"].asNonBlankString() ?: return@mapNotNull null
                SensorHistoryPoint(
                    recordedAt = ts,
                    value = pm["value"].asDoubleOrNull(),
                    target = pm["target"].asDoubleOrNull(),
                )
            }
            SensorHistorySeries(
                sensorKind = kind,
                data = points,
                minValue = m["min_value"].asDoubleOrNull(),
                maxValue = m["max_value"].asDoubleOrNull(),
                avgValue = m["avg_value"].asDoubleOrNull(),
            )
        }
        return PrinterSensorHistory(
            printerId = map["printer_id"].asIntOrNull() ?: printerId,
            series = series,
        )
    }

    // --- Server-side LAN discovery ---

    /** `GET /api/v1/discovery/info`. */
    suspend fun getDiscoveryInfo(): DiscoveryInfo {
        val raw = api.get("$ENDPOINT_DISCOVERY/info")
        val map = requireJsonObject(raw, "discovery info").toMap()
        return DiscoveryInfo(
            isDocker = map["is_docker"].asBoolOrNull() ?: false,
            ssdpRunning = map["ssdp_running"].asBoolOrNull() ?: false,
            scanRunning = map["scan_running"].asBoolOrNull() ?: false,
            subnets = map["subnets"].asStringList(),
        )
    }

    /** `POST /api/v1/discovery/{scan|moonraker/scan|octoprint/scan}`. */
    suspend fun startSubnetScan(
        subnet: String,
        timeoutSeconds: Double = 5.0,
        kind: DiscoveryScanKind = DiscoveryScanKind.BAMBU,
    ): DiscoveryScanStatus {
        val body = JSONObject().put("subnet", subnet).put("timeout", timeoutSeconds)
        val raw = api.post("$ENDPOINT_DISCOVERY/${kind.scanSegment}", jsonBody = body.toString())
        return parseScanStatus(requireJsonObject(raw, "scan status").toMap())
    }

    /** `GET /api/v1/discovery/{scan|moonraker/scan|octoprint/scan}/status`. */
    suspend fun getSubnetScanStatus(
        kind: DiscoveryScanKind = DiscoveryScanKind.BAMBU,
    ): DiscoveryScanStatus {
        val raw = api.get("$ENDPOINT_DISCOVERY/${kind.scanSegment}/status")
        return parseScanStatus(requireJsonObject(raw, "scan status").toMap())
    }

    /** `GET /api/v1/discovery/{printers|moonraker/printers|octoprint/printers}`. */
    suspend fun listDiscoveredPrinters(
        kind: DiscoveryScanKind = DiscoveryScanKind.BAMBU,
    ): List<DiscoveredPrinter> {
        val raw = api.get("$ENDPOINT_DISCOVERY/${kind.printersSegment}")
        return parseJsonObjectList(raw, "discovered printers") { m ->
            DiscoveredPrinter(
                serial = m["serial"].asNonBlankString(),
                name = m["name"].asNonBlankString(),
                ipAddress = m["ip_address"].asNonBlankString(),
                model = m["model"].asNonBlankString(),
                apiUrl = m["api_url"].asNonBlankString(),
            )
        }
    }

    /** `POST /api/v1/discovery/start?duration=10` (Bambu SSDP). */
    suspend fun startSsdpDiscovery(durationSeconds: Int = 10) {
        api.post("$ENDPOINT_DISCOVERY/start", query = mapOf("duration" to durationSeconds))
    }

    /** `POST /api/v1/discovery/stop` (Bambu SSDP). */
    suspend fun stopSsdpDiscovery() {
        api.post("$ENDPOINT_DISCOVERY/stop")
    }

    private fun parseRequiredPrinter(raw: String, label: String): Printer {
        val obj = requireJsonObject(raw, label)
        return Printer.fromJson(obj) ?: throw ApiException(
            code = ApiErrorCode.MALFORMED_RESPONSE,
            detail = "Malformed $label response",
        )
    }

    private fun parseScheduledDrying(map: Map<String, Any?>): ScheduledDrying? {
        val id = map["id"].asIntOrNull() ?: return null
        return ScheduledDrying(
            id = id,
            printerId = map["printer_id"].asIntOrNull(),
            amsId = map["ams_id"].asIntOrNull(),
            temp = map["temp"].asIntOrNull(),
            durationHours = map["duration"].asIntOrNull() ?: map["duration_hours"].asIntOrNull(),
            scheduledAt = map["scheduled_at"].asNonBlankString()
                ?: map["start_time"].asNonBlankString(),
            status = map["status"].asNonBlankString(),
            filament = map["filament"].asNonBlankString(),
            raw = map,
        )
    }

    private fun parseScanStatus(map: Map<String, Any?>): DiscoveryScanStatus = DiscoveryScanStatus(
        running = map["running"].asBoolOrNull() ?: false,
        scanned = map["scanned"].asIntOrNull() ?: 0,
        total = map["total"].asIntOrNull() ?: 0,
    )

    private fun sanitizeWriteRequest(request: PrinterCreateUpdate): PrinterCreateUpdate =
        request.copy(
            accessCode = request.accessCode?.takeIf { it.isNotBlank() },
            authToken = request.authToken?.takeIf { it.isNotBlank() },
            externalCameraUrl = request.externalCameraUrl?.trim()?.takeIf { it.isNotEmpty() },
            apiUrl = request.apiUrl?.trim()?.takeIf { it.isNotEmpty() },
        )

    companion object {
        const val MAX_CHAMBER_TEMP_C = 65
        const val MAX_PRINTER_IMAGE_BYTES = 10L * 1024L * 1024L
        private const val HMS_READBACK_ATTEMPTS = 3
        private const val HMS_READBACK_INTERVAL_MS = 1_500L
        private const val ENDPOINT_OPENAPI = "/openapi.json"
        private const val ENDPOINT_PRINTER_BASE = "/api/v1/printers"
        // Trailing slash is load-bearing on FastAPI's "/" collection route.
        private const val ENDPOINT_PRINTERS = "/api/v1/printers/"
        private const val ENDPOINT_SCHEDULED_DRYINGS = "/api/v1/scheduled-dryings"
        private const val ENDPOINT_AMS_HISTORY = "/api/v1/ams-history"
        private const val ENDPOINT_SENSOR_HISTORY = "/api/v1/printer-sensor-history"
        private const val ENDPOINT_DISCOVERY = "/api/v1/discovery"
        private val ALLOWED_FANS = setOf("part", "aux", "aux2", "chamber")

        /** Classifies a `POST /api/v1/printers/` [ApiException] into [CreatePrinterError]. */
        fun classifyCreateError(error: ApiException): CreatePrinterError {
            if (error.isForbidden) return CreatePrinterError(CreatePrinterFailure.FORBIDDEN)
            if (error.statusCode != 400) return CreatePrinterError(CreatePrinterFailure.OTHER)
            return when (error.detailCode) {
                "octoprint_api_key_invalid" ->
                    CreatePrinterError(CreatePrinterFailure.OCTOPRINT_KEY_REJECTED)
                "octoprint_permissions_missing" -> {
                    val missing = parseJsonObjectOrNull(error.rawDetail)
                        ?.toMap()
                        ?.get("missing_permissions")
                        ?.asStringList()
                        .orEmpty()
                    CreatePrinterError(CreatePrinterFailure.OCTOPRINT_PERMISSIONS_MISSING, missing)
                }
                "printer_connection_failed" ->
                    CreatePrinterError(CreatePrinterFailure.CONNECTION_FAILED)
                else -> {
                    val msg = error.detail?.lowercase(Locale.US).orEmpty()
                    if (msg.contains("serial number")) {
                        CreatePrinterError(CreatePrinterFailure.DUPLICATE_SERIAL)
                    } else {
                        CreatePrinterError(CreatePrinterFailure.OTHER)
                    }
                }
            }
        }
    }
}

// --- Shared internal helpers for `tech.printbuddy.mobile.phone.data.repo` ---

private val REPO_OCTET_STREAM: MediaType = "application/octet-stream".toMediaType()
private const val UPLOAD_BUFFER_BYTES = 32 * 1024
private const val UPLOAD_PROGRESS_STEP_BYTES = 64 * 1024L
private const val LENGTH_UNRESOLVED = -2L

/** Encodes a single URL path segment (API 24+ safe; spaces become `%20`, not `+`). */
internal fun encodePathSegment(segment: String): String =
    URLEncoder.encode(segment, "UTF-8").replace("+", "%20")

/** Encodes a single URL query parameter value (API 24+ safe). */
internal fun encodeQueryComponent(value: String): String =
    URLEncoder.encode(value, "UTF-8")

internal fun requireJsonObject(raw: String, label: String): JSONObject =
    parseJsonObjectOrNull(raw) ?: throw ApiException(
        code = ApiErrorCode.MALFORMED_RESPONSE,
        detail = "Malformed $label response",
    )

internal fun requireJsonArray(raw: String, label: String): JSONArray =
    parseJsonArrayOrNull(raw) ?: throw ApiException(
        code = ApiErrorCode.MALFORMED_RESPONSE,
        detail = "Malformed $label response",
    )

internal inline fun <T : Any> parseJsonObjectList(
    raw: String,
    label: String,
    parse: (Map<String, Any?>) -> T?,
): List<T> = requireJsonArray(raw, label)
    .toList()
    .mapNotNull { it.asStringMap()?.let(parse) }

internal fun JSONObject.optNonBlank(key: String): String? {
    if (isNull(key)) return null
    return (opt(key) as? String)?.trim()?.takeIf { it.isNotEmpty() }
}

/**
 * Converts a Kotlin map into a [JSONObject], preserving explicit `null` entries
 * as [JSONObject.NULL] (required by FastAPI `exclude_unset` PATCH routes).
 */
internal fun Map<String, Any?>.toJsonPreservingNulls(): JSONObject {
    val obj = JSONObject()
    for ((k, v) in this) {
        obj.put(k, anyToJsonValue(v))
    }
    return obj
}

private fun anyToJsonValue(value: Any?): Any = when (value) {
    null -> JSONObject.NULL
    JSONObject.NULL, is JSONObject, is JSONArray -> value
    is Map<*, *> -> {
        val obj = JSONObject()
        for ((k, v) in value) {
            if (k != null) obj.put(k.toString(), anyToJsonValue(v))
        }
        obj
    }
    is Iterable<*> -> {
        val arr = JSONArray()
        for (item in value) arr.put(anyToJsonValue(item))
        arr
    }
    is Int, is Long, is Double, is Boolean, is String -> value
    is Float -> value.toDouble()
    else -> value.toString()
}

/**
 * Converts a [JSONObject] to a [Map] while keeping keys whose value is JSON
 * `null` (so `ServerSettings.hasKey` distinguishes omitted from `null`).
 */
internal fun JSONObject.toMapPreservingNulls(): Map<String, Any?> {
    val out = LinkedHashMap<String, Any?>(length())
    val iter = keys()
    while (iter.hasNext()) {
        val k = iter.next()
        out[k] = if (isNull(k)) null else jsonValueToAny(opt(k))
    }
    return out
}

internal fun JSONArray.toListPreservingNulls(): List<Any?> {
    val out = ArrayList<Any?>(length())
    for (i in 0 until length()) {
        out.add(if (isNull(i)) null else jsonValueToAny(opt(i)))
    }
    return out
}

private fun jsonValueToAny(value: Any?): Any? = when (value) {
    null, JSONObject.NULL -> null
    is JSONObject -> value.toMapPreservingNulls()
    is JSONArray -> value.toListPreservingNulls()
    else -> value
}

/**
 * Streams a `content://` or `file://` [uri] directly into OkHttp's [BufferedSink]
 * without buffering the payload into RAM. One-shot (never retried automatically).
 */
internal fun contentUriRequestBody(
    contentResolver: ContentResolver,
    uri: Uri,
    contentType: String? = null,
    contentLength: Long? = null,
    onProgress: ((bytesWritten: Long, totalBytes: Long) -> Unit)? = null,
): RequestBody {
    val resolvedType = (contentType?.trim()?.takeIf { it.isNotEmpty() }
        ?: try {
            contentResolver.getType(uri)
        } catch (_: Exception) {
            null
        })
        ?.toMediaTypeOrNull()
        ?: REPO_OCTET_STREAM
    val initialLength: Long = when {
        contentLength == null -> LENGTH_UNRESOLVED
        contentLength >= 0L -> contentLength
        else -> -1L
    }
    return object : RequestBody() {
        @Volatile
        private var cachedLength: Long = initialLength

        private fun resolveLength(): Long {
            val current = cachedLength
            if (current != LENGTH_UNRESOLVED) return current
            val resolved = try {
                contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    if (afd.length >= 0L) afd.length else -1L
                } ?: -1L
            } catch (_: Exception) {
                -1L
            }
            cachedLength = resolved
            return resolved
        }

        override fun contentType(): MediaType = resolvedType
        override fun contentLength(): Long = resolveLength()
        override fun isOneShot(): Boolean = true
        override fun writeTo(sink: BufferedSink) {
            val stream = contentResolver.openInputStream(uri)
                ?: throw IOException("Unable to open upload stream")
            copyStreamToSink(stream, sink, resolveLength(), onProgress)
        }
    }
}

/** Streams [inputStream] into OkHttp's [BufferedSink] without full-file buffering. */
internal fun streamRequestBody(
    inputStream: InputStream,
    contentType: String? = null,
    contentLength: Long = -1L,
    onProgress: ((bytesWritten: Long, totalBytes: Long) -> Unit)? = null,
): RequestBody {
    val resolvedType = contentType?.trim()?.takeIf { it.isNotEmpty() }
        ?.toMediaTypeOrNull()
        ?: REPO_OCTET_STREAM
    val total = if (contentLength >= 0L) contentLength else -1L
    return object : RequestBody() {
        override fun contentType(): MediaType = resolvedType
        override fun contentLength(): Long = total
        override fun isOneShot(): Boolean = true
        override fun writeTo(sink: BufferedSink) {
            copyStreamToSink(inputStream, sink, total, onProgress)
        }
    }
}

private fun copyStreamToSink(
    stream: InputStream,
    sink: BufferedSink,
    totalBytes: Long,
    onProgress: ((bytesWritten: Long, totalBytes: Long) -> Unit)?,
) {
    stream.use { input ->
        val buffer = ByteArray(UPLOAD_BUFFER_BYTES)
        var written = 0L
        var lastReported = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            sink.write(buffer, 0, read)
            written += read
            if (onProgress != null &&
                (written - lastReported >= UPLOAD_PROGRESS_STEP_BYTES ||
                    (totalBytes > 0L && written >= totalBytes))
            ) {
                lastReported = written
                onProgress(written, totalBytes)
            }
        }
        if (onProgress != null && (written != lastReported || written == 0L)) {
            onProgress(written, totalBytes)
        }
    }
}

internal fun requireNonApiKey(api: PrintbuddyApiClient, detail: String) {
    if (api.authMode == AuthMode.API_KEY) {
        throw ApiException(code = ApiErrorCode.FORBIDDEN, statusCode = 403, detail = detail)
    }
}

internal fun putDayRangeQuery(
    query: MutableMap<String, Any?>,
    dateFrom: String?,
    dateTo: String?,
    timeZoneId: String?,
) {
    val from = dateFrom?.trim()?.takeIf { it.isNotEmpty() }
    val to = dateTo?.trim()?.takeIf { it.isNotEmpty() }
    if (from != null) query["date_from"] = from
    if (to != null) query["date_to"] = to
    if (from != null || to != null) {
        val tz = timeZoneId?.trim()?.takeIf { it.isNotEmpty() } ?: TimeZone.getDefault().id
        query["tz"] = tz
    }
}

internal inline fun <T> catchRouteAbsent(defaultValue: T, block: () -> T): T = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: ApiException) {
    if (e.isRouteAbsent) defaultValue else throw e
}

internal inline fun <T> catchNonAuth(
    defaultValue: T,
    allowForbidden: Boolean = false,
    block: () -> T,
): T = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: ApiException) {
    if (e.isUnauthorized || e.isEdgeAccessError || (!allowForbidden && e.isForbidden)) {
        throw e
    }
    defaultValue
}
