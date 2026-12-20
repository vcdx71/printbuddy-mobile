package tech.printbuddy.mobile.phone.data.repo

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import tech.printbuddy.mobile.phone.data.model.BuiltinFilamentPreset
import tech.printbuddy.mobile.phone.data.model.ColorEntry
import tech.printbuddy.mobile.phone.data.model.ColorNameCatalog
import tech.printbuddy.mobile.phone.data.model.CoreWeightEntry
import tech.printbuddy.mobile.phone.data.model.FilamentCatalogEntry
import tech.printbuddy.mobile.phone.data.model.FilamentMapping
import tech.printbuddy.mobile.phone.data.model.FilamentSpool
import tech.printbuddy.mobile.phone.data.model.InventoryBackend
import tech.printbuddy.mobile.phone.data.model.LinkedSpool
import tech.printbuddy.mobile.phone.data.model.LocalPreset
import tech.printbuddy.mobile.phone.data.model.OfdBrand
import tech.printbuddy.mobile.phone.data.model.OfdBrandDetail
import tech.printbuddy.mobile.phone.data.model.OfdFilament
import tech.printbuddy.mobile.phone.data.model.OfdFilamentDetail
import tech.printbuddy.mobile.phone.data.model.OfdMaterial
import tech.printbuddy.mobile.phone.data.model.OfdSpoolPrefill
import tech.printbuddy.mobile.phone.data.model.SlotConfigOutcome
import tech.printbuddy.mobile.phone.data.model.SpoolAssignment
import tech.printbuddy.mobile.phone.data.model.SpoolCreateUpdate
import tech.printbuddy.mobile.phone.data.model.SpoolUsageEntry
import tech.printbuddy.mobile.phone.data.model.SpoolmanStatus
import tech.printbuddy.mobile.phone.data.model.StorageLocation
import tech.printbuddy.mobile.phone.data.model.normalizeTagUid
import tech.printbuddy.mobile.phone.data.model.asIntList
import tech.printbuddy.mobile.phone.data.model.asIntOrNull
import tech.printbuddy.mobile.phone.data.model.asList
import tech.printbuddy.mobile.phone.data.model.asNonBlankString
import tech.printbuddy.mobile.phone.data.model.asStringMap
import tech.printbuddy.mobile.phone.data.model.asStringOrNull
import tech.printbuddy.mobile.phone.data.model.parseJsonArrayOrNull
import tech.printbuddy.mobile.phone.data.model.parseJsonObjectOrNull
import tech.printbuddy.mobile.phone.data.model.toList
import tech.printbuddy.mobile.phone.data.model.toMap
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.PrintbuddyApiClient

/**
 * Sparse patch applied by `POST .../spools/bulk-update`.
 *
 * `weight_used` is intentionally omitted: writing it on native sets
 * `weight_locked = true` and freezes AMS auto-sync across the whole selection.
 * `rgba` is normalized to 8 uppercase hex digits without `#`.
 */
data class SpoolBulkPatch(
    val material: String? = null,
    val subtype: String? = null,
    val brand: String? = null,
    val colorName: String? = null,
    val rgba: String? = null,
    val storageLocation: String? = null,
    val slicerFilament: String? = null,
    val slicerFilamentName: String? = null,
    val costPerKg: Double? = null,
    val note: String? = null,
    val labelWeight: Int? = null,
    val coreWeight: Int? = null,
    val category: String? = null,
    val lowStockThresholdPct: Int? = null,
    val materialNumber: String? = null,
) {
    fun toJson(backend: InventoryBackend): JSONObject = JSONObject().apply {
        material?.let { put("material", it) }
        subtype?.let { put("subtype", it) }
        brand?.let { put("brand", it) }
        colorName?.let { put("color_name", it) }
        FilamentMapping.normalizeRgba8(rgba)?.let { put("rgba", it) }
        storageLocation?.let { put("storage_location", it) }
        slicerFilament?.let { put("slicer_filament", it) }
        slicerFilamentName?.let { put("slicer_filament_name", it) }
        costPerKg?.let { put("cost_per_kg", it) }
        note?.let { put("note", it) }
        labelWeight?.let { put("label_weight", it) }
        coreWeight?.let { put("core_weight", it) }
        if (backend == InventoryBackend.LOCAL) {
            category?.let { put("category", it) }
            lowStockThresholdPct?.takeIf { it in 1..99 }?.let { put("low_stock_threshold_pct", it) }
            materialNumber?.let { put("material_number", it) }
        }
    }
}

/** Normalized tally returned across chunked native/Spoolman bulk spool operations. */
data class BulkSpoolOutcome(
    val ok: Int = 0,
    val skipped: Int = 0,
    val failed: Int = 0,
    val notFound: List<Int> = emptyList(),
    val errorIds: List<Int> = emptyList(),
) {
    val isComplete: Boolean get() = failed == 0

    operator fun plus(other: BulkSpoolOutcome): BulkSpoolOutcome = BulkSpoolOutcome(
        ok = ok + other.ok,
        skipped = skipped + other.skipped,
        failed = failed + other.failed,
        notFound = notFound + other.notFound,
        errorIds = errorIds + other.errorIds,
    )

    companion object {
        val EMPTY = BulkSpoolOutcome()
    }
}

/** Result returned by `POST .../spools/bulk` (native list or Spoolman `207` summary). */
data class BulkCreateSpoolResult(
    val createdIds: List<Int> = emptyList(),
    val requestedCount: Int = createdIds.size,
    val failedCount: Int = 0,
)

/** Per-printer-model slicer preset override (`GET/PUT .../spools/{id}/filament-presets`). */
data class SpoolPresetOverride(
    val printerModel: String,
    val nozzleDiameter: String = "",
    val slicerFilament: String? = null,
    val slicerFilamentName: String? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("printer_model", printerModel)
        put("nozzle_diameter", nozzleDiameter)
        put("slicer_filament", slicerFilament ?: JSONObject.NULL)
        put("slicer_filament_name", slicerFilamentName ?: JSONObject.NULL)
    }

    companion object {
        fun fromMap(map: Map<String, Any?>): SpoolPresetOverride? {
            val model = map["printer_model"].asNonBlankString() ?: return null
            return SpoolPresetOverride(
                printerModel = model,
                nozzleDiameter = map["nozzle_diameter"].asStringOrNull().orEmpty(),
                slicerFilament = map["slicer_filament"].asNonBlankString(),
                slicerFilamentName = map["slicer_filament_name"].asNonBlankString(),
            )
        }
    }
}

/**
 * Printbuddy REST repository for filament inventory (native `/api/v1/inventory/...`
 * and Spoolman `/api/v1/spoolman/inventory/...`), AMS slot assignments, Printbuddy's
 * Open Filament Database (OFD), reference catalogs, and local slicer presets.
 *
 * Key contract rules:
 * - Backend detection ignores `connected` (offline Spoolman stays Spoolman).
 * - `rgba` is always normalized to 8 uppercase hex digits without `#`.
 * - Weight adjustments write `weight_used` via `PATCH .../spools/{id}` (no
 *   dedicated weight-adjust route exists).
 * - `bulkReset` uses body key `spool_ids` (NOT `ids`).
 * - Spoolman unassignment deletes by `spoolId`, not by `(printer, ams, tray)`.
 * - Spoolman `from-slot` sits at `/api/v1/spoolman/spools/from-slot` (outside
 *   `/inventory/`) and is denied to API keys.
 * - Preserves trailing slashes on `/api/v1/filament-catalog/` and
 *   `/api/v1/local-presets/`. No OFD or spool custom-image routes exist.
 */
class InventoryRepository(private val api: PrintbuddyApiClient) {

    private val backendMutex = Mutex()

    @Volatile
    private var cachedBackend: InventoryBackend? = null

    /** Clears the in-memory backend cache so the next call re-probes `/spoolman/status`. */
    fun clearCachedBackend() {
        cachedBackend = null
    }

    /** `GET /api/v1/spoolman/status`. Returns `null` on `403`/`404`/`405`. */
    suspend fun getSpoolmanStatus(): SpoolmanStatus? = try {
        val raw = api.get(ENDPOINT_SPOOLMAN_STATUS)
        SpoolmanStatus.fromJson(requireJsonObject(raw, "Spoolman status"))
    } catch (e: CancellationException) {
        throw e
    } catch (e: ApiException) {
        if (e.isForbidden || e.isRouteAbsent) null else throw e
    }

    /**
     * Detects whether the server uses [InventoryBackend.SPOOLMAN] or
     * [InventoryBackend.LOCAL] (native).
     *
     * Uses Spoolman when `enabled == true && url.isNotBlank()` — ignoring
     * `connected` so an unreachable Spoolman never silently falls back to the
     * native table — and confirms `/spoolman/inventory/slot-assignments/all` is
     * not `404`/`405`. `403`/`404` on `/spoolman/status` resolves to [InventoryBackend.LOCAL];
     * transport or malformed-body errors propagate so callers retry.
     */
    suspend fun detectBackend(forceRefresh: Boolean = false): InventoryBackend {
        if (!forceRefresh) {
            cachedBackend?.let { return it }
        }
        return backendMutex.withLock {
            if (!forceRefresh) {
                cachedBackend?.let { return@withLock it }
            }
            val detected = probeBackendUncached()
            cachedBackend = detected
            detected
        }
    }

    private suspend fun probeBackendUncached(): InventoryBackend {
        val raw = try {
            api.get(ENDPOINT_SPOOLMAN_STATUS)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.isForbidden || e.isRouteAbsent) return InventoryBackend.LOCAL
            throw e
        }
        val obj = parseJsonObjectOrNull(raw) ?: throw ApiException(
            code = ApiErrorCode.MALFORMED_RESPONSE,
            statusCode = 200,
            detail = "Malformed Spoolman status response",
        )
        val enabledRaw = if (obj.isNull("enabled")) null else obj.opt("enabled")
        if (enabledRaw !is Boolean) {
            throw ApiException(
                code = ApiErrorCode.MALFORMED_RESPONSE,
                statusCode = 200,
                detail = "Malformed Spoolman status response",
            )
        }
        val url = obj.optNonBlank("url").orEmpty()
        if (!enabledRaw || url.isEmpty()) return InventoryBackend.LOCAL
        try {
            api.get(ENDPOINT_SPOOLMAN_ASSIGNMENTS)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.isRouteAbsent) return InventoryBackend.LOCAL
            if (e.statusCode == null) throw e
        }
        return InventoryBackend.SPOOLMAN
    }

    private suspend fun resolveBackend(explicit: InventoryBackend?): InventoryBackend =
        explicit ?: detectBackend()

    private fun spoolsBase(backend: InventoryBackend): String = when (backend) {
        InventoryBackend.LOCAL -> ENDPOINT_NATIVE_SPOOLS
        InventoryBackend.SPOOLMAN -> ENDPOINT_SPOOLMAN_SPOOLS
    }

    private fun parseSpoolMap(map: Map<String, Any?>, backend: InventoryBackend): FilamentSpool =
        when (backend) {
            InventoryBackend.LOCAL -> FilamentSpool.fromNativeMap(map)
            InventoryBackend.SPOOLMAN -> FilamentSpool.fromSpoolmanMap(map)
        }

    private fun parseSpoolJson(raw: String, label: String, backend: InventoryBackend): FilamentSpool {
        val obj = requireJsonObject(raw, label)
        return when (backend) {
            InventoryBackend.LOCAL -> FilamentSpool.fromNativeJson(obj)
            InventoryBackend.SPOOLMAN -> FilamentSpool.fromSpoolmanJson(obj)
        }
    }

    private fun encodeSpoolRequest(request: SpoolCreateUpdate, backend: InventoryBackend): JSONObject {
        val normalizedRgba = FilamentMapping.normalizeRgba8(request.rgba)
        val body = when (backend) {
            InventoryBackend.LOCAL -> request.copy(rgba = normalizedRgba).toNativeJson()
            InventoryBackend.SPOOLMAN -> request.copy(rgba = normalizedRgba).toSpoolmanJson()
        }
        return body
    }

    // --- Spools CRUD & weight adjustments ---

    /** `GET /api/v1/{inventory|spoolman/inventory}/spools?include_archived=`. */
    suspend fun listSpools(
        includeArchived: Boolean = false,
        backend: InventoryBackend? = null,
    ): List<FilamentSpool> {
        val resolved = resolveBackend(backend)
        val raw = api.get(spoolsBase(resolved), query = mapOf("include_archived" to includeArchived))
        return parseJsonObjectList(raw, "spools") { parseSpoolMap(it, resolved) }
    }

    /** `GET /api/v1/{inventory|spoolman/inventory}/spools/{id}`. */
    suspend fun getSpool(spoolId: Int, backend: InventoryBackend? = null): FilamentSpool {
        val resolved = resolveBackend(backend)
        val raw = api.get("${spoolsBase(resolved)}/$spoolId")
        return parseSpoolJson(raw, "spool", resolved)
    }

    /** `POST /api/v1/{inventory|spoolman/inventory}/spools`. Normalizes `rgba` to 8-hex without `#`. */
    suspend fun createSpool(
        request: SpoolCreateUpdate,
        backend: InventoryBackend? = null,
    ): FilamentSpool {
        val resolved = resolveBackend(backend)
        val body = encodeSpoolRequest(request, resolved)
        val raw = api.post(spoolsBase(resolved), jsonBody = body.toString())
        return parseSpoolJson(raw, "created spool", resolved)
    }

    /** `POST .../spools/bulk` (`quantity` 1..100). Handles native array and Spoolman `207` object. */
    suspend fun bulkCreateSpools(
        request: SpoolCreateUpdate,
        quantity: Int,
        backend: InventoryBackend? = null,
    ): BulkCreateSpoolResult {
        require(quantity in 1..100) { "Bulk create quantity must be in 1..100" }
        val resolved = resolveBackend(backend)
        val payload = JSONObject()
            .put("spool", encodeSpoolRequest(request, resolved))
            .put("quantity", quantity)
        val raw = api.post("${spoolsBase(resolved)}/bulk", jsonBody = payload.toString())
        val arr = parseJsonArrayOrNull(raw)
        if (arr != null) {
            val ids = arr.toList().mapNotNull { it.asStringMap()?.get("id").asIntOrNull() }
            return BulkCreateSpoolResult(
                createdIds = ids,
                requestedCount = quantity,
                failedCount = (quantity - ids.size).coerceAtLeast(0),
            )
        }
        val map = requireJsonObject(raw, "bulk create spools").toMap()
        val ids = map["created"].asList().mapNotNull { entry ->
            entry.asIntOrNull() ?: entry.asStringMap()?.get("id").asIntOrNull()
        }
        return BulkCreateSpoolResult(
            createdIds = ids,
            requestedCount = map["requested_count"].asIntOrNull() ?: quantity,
            failedCount = map["failed_count"].asIntOrNull() ?: map["failures"].asList().size,
        )
    }

    /**
     * `PATCH /api/v1/{inventory|spoolman/inventory}/spools/{id}` — sparse update
     * following each backend's clearing dialect (`SpoolCreateUpdate.clears`).
     */
    suspend fun updateSpool(
        spoolId: Int,
        request: SpoolCreateUpdate,
        backend: InventoryBackend? = null,
    ): FilamentSpool {
        val resolved = resolveBackend(backend)
        val body = encodeSpoolRequest(request, resolved)
        val raw = api.patch("${spoolsBase(resolved)}/$spoolId", jsonBody = body.toString())
        return parseSpoolJson(raw, "updated spool", resolved)
    }

    /**
     * Adjusts a spool's weight via `PATCH .../spools/{id}` (no dedicated
     * weight-adjust route exists). Computes `weight_used = (labelWeight - remainingGrams)`
     * clamped to `0..labelWeight`. Note: on native, writing `weight_used` sets
     * `weight_locked = true`.
     */
    suspend fun adjustSpoolWeight(
        spoolId: Int,
        remainingGrams: Double,
        labelWeight: Int,
        coreWeight: Int? = null,
        lastScaleWeight: Int? = null,
        backend: InventoryBackend? = null,
    ): FilamentSpool {
        require(labelWeight > 0) { "labelWeight must be positive" }
        val resolved = resolveBackend(backend)
        val weightUsed = (labelWeight.toDouble() - remainingGrams)
            .coerceIn(0.0, labelWeight.toDouble())
        val body = JSONObject().apply {
            put("weight_used", weightUsed)
            coreWeight?.let { put("core_weight", it) }
            if (resolved == InventoryBackend.LOCAL) {
                lastScaleWeight?.let { put("last_scale_weight", it) }
            }
        }
        val raw = api.patch("${spoolsBase(resolved)}/$spoolId", jsonBody = body.toString())
        return parseSpoolJson(raw, "updated spool weight", resolved)
    }

    /** `DELETE /api/v1/{inventory|spoolman/inventory}/spools/{id}`. */
    suspend fun deleteSpool(spoolId: Int, backend: InventoryBackend? = null) {
        val resolved = resolveBackend(backend)
        api.delete("${spoolsBase(resolved)}/$spoolId")
    }

    /** `POST .../spools/{id}/archive`. */
    suspend fun archiveSpool(spoolId: Int, backend: InventoryBackend? = null) {
        val resolved = resolveBackend(backend)
        api.post("${spoolsBase(resolved)}/$spoolId/archive")
    }

    /** `POST .../spools/{id}/restore`. */
    suspend fun restoreSpool(spoolId: Int, backend: InventoryBackend? = null) {
        val resolved = resolveBackend(backend)
        api.post("${spoolsBase(resolved)}/$spoolId/restore")
    }

    /** `POST .../spools/{id}/reset-consumed-counter`. */
    suspend fun resetConsumedCounter(spoolId: Int, backend: InventoryBackend? = null) {
        val resolved = resolveBackend(backend)
        api.post("${spoolsBase(resolved)}/$spoolId/reset-consumed-counter")
    }

    /**
     * Links an NFC/RFID tag UID to an existing spool:
     * - Native: `PATCH /api/v1/inventory/spools/{id}/link-tag`
     * - Spoolman: `PATCH /api/v1/spoolman/inventory/spools/{id}/tag`
     */
    suspend fun linkSpoolTag(
        spoolId: Int,
        tagUid: String,
        tagType: String? = null,
        dataOrigin: String? = null,
        backend: InventoryBackend? = null,
    ) {
        val cleanUid = normalizeTagUid(tagUid)
        require(cleanUid.length >= 8 && cleanUid.length % 2 == 0) {
            "NFC tag UID must be at least 8 even hex characters"
        }
        val resolved = resolveBackend(backend)
        if (resolved == InventoryBackend.SPOOLMAN) {
            val body = JSONObject().put("tag_uid", cleanUid)
            api.patch("$ENDPOINT_SPOOLMAN_SPOOLS/$spoolId/tag", jsonBody = body.toString())
        } else {
            val body = JSONObject().apply {
                put("tag_uid", cleanUid)
                tagType?.trim()?.takeIf { it.isNotEmpty() }?.let { put("tag_type", it) }
                dataOrigin?.trim()?.takeIf { it.isNotEmpty() }?.let { put("data_origin", it) }
            }
            api.patch("$ENDPOINT_NATIVE_SPOOLS/$spoolId/link-tag", jsonBody = body.toString())
        }
    }

    /** `GET .../spools/{id}/usage`. Spoolman `404`/`405` returns empty. */
    suspend fun getSpoolUsage(
        spoolId: Int,
        backend: InventoryBackend? = null,
    ): List<SpoolUsageEntry> {
        val resolved = resolveBackend(backend)
        val call: suspend () -> List<SpoolUsageEntry> = {
            val raw = api.get("${spoolsBase(resolved)}/$spoolId/usage")
            parseJsonObjectList(raw, "spool usage", SpoolUsageEntry::fromMap)
        }
        return if (resolved == InventoryBackend.SPOOLMAN) {
            catchRouteAbsent(emptyList()) { call() }
        } else {
            call()
        }
    }

    /**
     * Creates a spool from a readable RFID slot:
     * - Native: `POST /api/v1/inventory/spools/from-slot` (reads `id`).
     * - Spoolman: `POST /api/v1/spoolman/spools/from-slot` (NOT under `/inventory/`;
     *   reads `spool_id`; denied to API keys).
     */
    suspend fun createSpoolFromSlot(
        printerId: Int,
        amsId: Int,
        trayId: Int,
        backend: InventoryBackend? = null,
    ): Int? {
        val resolved = resolveBackend(backend)
        if (resolved == InventoryBackend.SPOOLMAN) {
            requireNonApiKey(api, "API keys cannot create Spoolman spools from a slot")
        }
        val path = if (resolved == InventoryBackend.SPOOLMAN) {
            ENDPOINT_SPOOLMAN_FROM_SLOT
        } else {
            "$ENDPOINT_NATIVE_SPOOLS/from-slot"
        }
        val body = JSONObject()
            .put("printer_id", printerId)
            .put("ams_id", amsId)
            .put("tray_id", trayId)
        val raw = api.post(path, jsonBody = body.toString())
        val map = parseJsonObjectOrNull(raw)?.toMap() ?: return null
        return if (resolved == InventoryBackend.SPOOLMAN) {
            map["spool_id"].asIntOrNull()
        } else {
            map["id"].asIntOrNull()
        }
    }

    /** `GET /api/v1/spoolman/spools/linked` (keyed by uppercase RFID tag). */
    suspend fun getLinkedSpools(): Map<String, LinkedSpool> = catchRouteAbsent(emptyMap()) {
        val raw = api.get(ENDPOINT_SPOOLMAN_LINKED)
        val map = requireJsonObject(raw, "linked spools").toMap()
        val linked = map["linked"].asStringMap() ?: return@catchRouteAbsent emptyMap()
        val out = LinkedHashMap<String, LinkedSpool>(linked.size)
        for ((tag, value) in linked) {
            value.asStringMap()?.let { out[tag] = LinkedSpool.fromMap(it) }
        }
        out
    }

    // --- Bulk spool operations (chunked to max 500 ids) ---

    /** `POST .../spools/bulk-update` (`weight_used` never sent). */
    suspend fun bulkUpdate(
        spoolIds: List<Int>,
        patch: SpoolBulkPatch,
        backend: InventoryBackend? = null,
    ): BulkSpoolOutcome {
        val resolved = resolveBackend(backend)
        val updateJson = patch.toJson(resolved)
        if (spoolIds.isEmpty() || updateJson.length() == 0) return BulkSpoolOutcome.EMPTY
        val path = "${spoolsBase(resolved)}/bulk-update"
        return postChunked(spoolIds) { chunk ->
            val body = JSONObject()
                .put("ids", intJsonArray(chunk))
                .put("update", updateJson)
            val raw = api.post(path, jsonBody = body.toString())
            parseBulkOutcome(parseJsonObjectOrNull(raw)?.toMap(), okKey = "updated")
        }
    }

    /** `POST .../spools/bulk-delete`. */
    suspend fun bulkDelete(
        spoolIds: List<Int>,
        backend: InventoryBackend? = null,
    ): BulkSpoolOutcome {
        val resolved = resolveBackend(backend)
        return postBulkIds("${spoolsBase(resolved)}/bulk-delete", spoolIds, okKey = "deleted")
    }

    /** `POST .../spools/bulk-archive`. */
    suspend fun bulkArchive(
        spoolIds: List<Int>,
        backend: InventoryBackend? = null,
    ): BulkSpoolOutcome {
        val resolved = resolveBackend(backend)
        return postBulkIds(
            path = "${spoolsBase(resolved)}/bulk-archive",
            spoolIds = spoolIds,
            okKey = "archived",
            skippedKey = "already_archived",
        )
    }

    /** `POST .../spools/bulk-restore`. */
    suspend fun bulkRestore(
        spoolIds: List<Int>,
        backend: InventoryBackend? = null,
    ): BulkSpoolOutcome {
        val resolved = resolveBackend(backend)
        return postBulkIds(
            path = "${spoolsBase(resolved)}/bulk-restore",
            spoolIds = spoolIds,
            okKey = "restored",
            skippedKey = "already_active",
        )
    }

    /**
     * `POST .../spools/reset-consumed-counter-bulk`. Body key is `spool_ids`
     * (NOT `ids`!).
     */
    suspend fun bulkReset(
        spoolIds: List<Int>,
        backend: InventoryBackend? = null,
    ): BulkSpoolOutcome {
        val resolved = resolveBackend(backend)
        val path = "${spoolsBase(resolved)}/reset-consumed-counter-bulk"
        return postChunked(spoolIds) { chunk ->
            val body = JSONObject().put("spool_ids", intJsonArray(chunk))
            val raw = api.post(path, jsonBody = body.toString())
            val reset = parseJsonObjectOrNull(raw)?.toMap()?.get("reset").asIntOrNull() ?: 0
            BulkSpoolOutcome(ok = reset, failed = (chunk.size - reset).coerceAtLeast(0))
        }
    }

    // --- Slot assignments ---

    /**
     * Lists slot assignments:
     * - Native: `GET /api/v1/inventory/assignments[?printer_id=]`
     * - Spoolman: `GET /api/v1/spoolman/inventory/slot-assignments/all[?printer_id=]`
     */
    suspend fun listAssignments(
        printerId: Int? = null,
        backend: InventoryBackend? = null,
    ): List<SpoolAssignment> {
        val resolved = resolveBackend(backend)
        val query = printerId?.let { mapOf("printer_id" to it) }
        val path = if (resolved == InventoryBackend.SPOOLMAN) {
            ENDPOINT_SPOOLMAN_ASSIGNMENTS
        } else {
            ENDPOINT_NATIVE_ASSIGNMENTS
        }
        val raw = api.get(path, query = query)
        return parseJsonObjectList(raw, "slot assignments") { m ->
            if (resolved == InventoryBackend.SPOOLMAN) {
                SpoolAssignment.fromSpoolmanMap(m)
            } else {
                SpoolAssignment.fromNativeMap(m)
            }
        }
    }

    /**
     * Assigns [spoolId] to local `(amsId, trayId)` on [printerId]. Native uses
     * key `spool_id`; Spoolman uses key `spoolman_spool_id`. Set [move] = `true`
     * to atomically remove prior slot assignments (supported on Printbuddy).
     */
    suspend fun assignSpoolToSlot(
        spoolId: Int,
        printerId: Int,
        amsId: Int,
        trayId: Int,
        move: Boolean = false,
        backend: InventoryBackend? = null,
    ): SlotConfigOutcome {
        val resolved = resolveBackend(backend)
        val idKey = if (resolved == InventoryBackend.SPOOLMAN) "spoolman_spool_id" else "spool_id"
        val path = if (resolved == InventoryBackend.SPOOLMAN) {
            ENDPOINT_SPOOLMAN_SLOT_ASSIGNMENT
        } else {
            ENDPOINT_NATIVE_ASSIGNMENTS
        }
        val body = JSONObject().apply {
            put(idKey, spoolId)
            put("printer_id", printerId)
            put("ams_id", amsId)
            put("tray_id", trayId)
            if (move) put("move", true)
        }
        val raw = api.post(path, jsonBody = body.toString())
        return SlotConfigOutcome.fromAssignResponse(parseJsonObjectOrNull(raw)?.toMap())
    }

    /**
     * Unassigns a spool from a slot:
     * - Native: `DELETE /api/v1/inventory/assignments/{printerId}/{amsId}/{trayId}`.
     * - Spoolman: `DELETE /api/v1/spoolman/inventory/slot-assignments/{spoolId}`
     *   (deletes by `spoolId`, not by slot triple). If [spoolId] is omitted or
     *   `<= 0`, resolves it from [listAssignments] and treats an empty slot as a no-op.
     */
    suspend fun unassignSlot(
        printerId: Int,
        amsId: Int,
        trayId: Int,
        spoolId: Int? = null,
        backend: InventoryBackend? = null,
    ) {
        val resolved = resolveBackend(backend)
        if (resolved == InventoryBackend.LOCAL) {
            api.delete("$ENDPOINT_NATIVE_ASSIGNMENTS/$printerId/$amsId/$trayId")
            return
        }
        val targetSpoolId = spoolId?.takeIf { it > 0 } ?: listAssignments(
            printerId = printerId,
            backend = InventoryBackend.SPOOLMAN,
        ).firstOrNull { it.amsId == amsId && it.trayId == trayId && it.spoolId > 0 }?.spoolId
            ?: return
        unassignSpoolmanSpool(targetSpoolId)
    }

    /** Direct Spoolman unassignment by `spoolId` (`DELETE .../slot-assignments/{spoolId}`). */
    suspend fun unassignSpoolmanSpool(spoolId: Int) {
        require(spoolId > 0) { "spoolId must be positive" }
        api.delete("$ENDPOINT_SPOOLMAN_SLOT_ASSIGNMENT/$spoolId")
    }

    // --- Per-model presets, K-profiles, suppliers ---

    /** `GET .../spools/{id}/filament-presets`. */
    suspend fun getSpoolFilamentPresets(
        spoolId: Int,
        backend: InventoryBackend? = null,
    ): List<SpoolPresetOverride> {
        val resolved = resolveBackend(backend)
        return catchRouteAbsent(emptyList()) {
            val raw = api.get("${spoolsBase(resolved)}/$spoolId/filament-presets")
            parseJsonObjectList(raw, "spool filament presets", SpoolPresetOverride::fromMap)
        }
    }

    /** `PUT .../spools/{id}/filament-presets` (replaces the entire list; bare JSON array). */
    suspend fun saveSpoolFilamentPresets(
        spoolId: Int,
        presets: List<SpoolPresetOverride>,
        backend: InventoryBackend? = null,
    ) {
        val resolved = resolveBackend(backend)
        val arr = JSONArray().apply { presets.forEach { put(it.toJson()) } }
        api.put("${spoolsBase(resolved)}/$spoolId/filament-presets", jsonBody = arr.toString())
    }

    /** `GET /api/v1/inventory/spools/{id}/k-profiles` (native only). */
    suspend fun getSpoolKProfiles(spoolId: Int): List<Map<String, Any?>> =
        catchRouteAbsent(emptyList()) {
            val raw = api.get("$ENDPOINT_NATIVE_SPOOLS/$spoolId/k-profiles")
            parseJsonObjectList(raw, "spool k-profiles") { it }
        }

    /** `PUT /api/v1/inventory/spools/{id}/k-profiles` (native only; replaces entire list). */
    suspend fun saveSpoolKProfiles(spoolId: Int, profiles: List<Map<String, Any?>>) {
        val arr = JSONArray().apply { profiles.forEach { put(it.toJsonPreservingNulls()) } }
        api.put("$ENDPOINT_NATIVE_SPOOLS/$spoolId/k-profiles", jsonBody = arr.toString())
    }

    /** `GET /api/v1/inventory/suppliers`. */
    suspend fun listSuppliers(): List<Map<String, Any?>> = catchRouteAbsent(emptyList()) {
        val raw = api.get("$ENDPOINT_NATIVE_BASE/suppliers")
        parseJsonObjectList(raw, "suppliers") { it }
    }

    /** `PUT .../spools/{id}/suppliers` (replaces entire list). */
    suspend fun saveSpoolSuppliers(
        spoolId: Int,
        suppliers: List<Map<String, Any?>>,
        backend: InventoryBackend? = null,
    ) {
        val resolved = resolveBackend(backend)
        val arr = JSONArray().apply { suppliers.forEach { put(it.toJsonPreservingNulls()) } }
        api.put("${spoolsBase(resolved)}/$spoolId/suppliers", jsonBody = arr.toString())
    }

    // --- Printbuddy Open Filament Database (OFD; no custom images) ---

    /** `GET /api/v1/open-filament-database/brands`. Returns empty when absent (`404`/`405`). */
    suspend fun listOfdBrands(): List<OfdBrand> = catchRouteAbsent(emptyList()) {
        val raw = api.get("$ENDPOINT_OFD/brands")
        val map = requireJsonObject(raw, "OFD brands").toMap()
        map["brands"].asList().mapNotNull { it.asStringMap()?.let(OfdBrand::fromMap) }
    }

    /** `GET /api/v1/open-filament-database/brands/{brandSlug}`. */
    suspend fun getOfdBrand(brandSlug: String): OfdBrandDetail {
        val raw = api.get("$ENDPOINT_OFD/brands/${encodePathSegment(brandSlug)}")
        return OfdBrandDetail.fromJson(requireJsonObject(raw, "OFD brand"))
    }

    /** Convenience accessor returning materials for [brandSlug]. */
    suspend fun listOfdMaterials(brandSlug: String): List<OfdMaterial> =
        getOfdBrand(brandSlug).materials

    /** `GET /api/v1/open-filament-database/search?brand=&material=&q=`. */
    suspend fun searchOfd(
        brandSlug: String,
        material: String,
        query: String = "",
    ): List<OfdFilament> = catchRouteAbsent(emptyList()) {
        val raw = api.get(
            path = "$ENDPOINT_OFD/search",
            query = linkedMapOf(
                "brand" to brandSlug,
                "material" to material,
                "q" to query.trim(),
            ),
        )
        val map = requireJsonObject(raw, "OFD search").toMap()
        map["filaments"].asList().mapNotNull { it.asStringMap()?.let(OfdFilament::fromMap) }
    }

    /** `GET /api/v1/open-filament-database/brands/{brandSlug}/materials/{material}/filaments/{filamentSlug}`. */
    suspend fun getOfdFilament(
        brandSlug: String,
        material: String,
        filamentSlug: String,
    ): OfdFilamentDetail {
        val path = "$ENDPOINT_OFD/brands/${encodePathSegment(brandSlug)}" +
            "/materials/${encodePathSegment(material)}" +
            "/filaments/${encodePathSegment(filamentSlug)}"
        val raw = api.get(path)
        return OfdFilamentDetail.fromJson(requireJsonObject(raw, "OFD filament"))
    }

    /** `GET .../variants/{variantSlug}` -> `spool_prefill`. */
    suspend fun getOfdVariantPrefill(
        brandSlug: String,
        material: String,
        filamentSlug: String,
        variantSlug: String,
    ): OfdSpoolPrefill? {
        val path = "$ENDPOINT_OFD/brands/${encodePathSegment(brandSlug)}" +
            "/materials/${encodePathSegment(material)}" +
            "/filaments/${encodePathSegment(filamentSlug)}" +
            "/variants/${encodePathSegment(variantSlug)}"
        val raw = api.get(path)
        val map = requireJsonObject(raw, "OFD variant").toMap()
        return map["spool_prefill"].asStringMap()?.let(OfdSpoolPrefill::fromMap)
    }

    // --- Reference catalogs, color names & local presets ---

    /** `GET /api/v1/filament-catalog/` (trailing slash required). */
    suspend fun listFilamentCatalog(): List<FilamentCatalogEntry> {
        val raw = api.get(ENDPOINT_FILAMENT_CATALOG)
        return parseJsonObjectList(raw, "filament catalog", FilamentCatalogEntry::fromMap)
    }

    /** `GET /api/v1/inventory/catalog` (core weights). */
    suspend fun listCoreWeights(): List<CoreWeightEntry> {
        val raw = api.get("$ENDPOINT_NATIVE_BASE/catalog")
        return parseJsonObjectList(raw, "core weights", CoreWeightEntry::fromMap)
    }

    /** `GET /api/v1/inventory/locations`. */
    suspend fun listLocations(): List<StorageLocation> {
        val raw = api.get("$ENDPOINT_NATIVE_BASE/locations")
        return parseJsonObjectList(raw, "storage locations", StorageLocation::fromMap)
            .filter { it.name.isNotEmpty() }
    }

    /** `GET /api/v1/inventory/colors` (native only). */
    suspend fun listColors(): List<ColorEntry> {
        val raw = api.get("$ENDPOINT_NATIVE_BASE/colors")
        return parseJsonObjectList(raw, "colors", ColorEntry::fromMap)
    }

    /** `GET /api/v1/inventory/colors/map` (no inventory permission required). */
    suspend fun getColorNameCatalog(): ColorNameCatalog {
        val raw = api.get("$ENDPOINT_NATIVE_BASE/colors/map")
        return parseJsonObjectOrNull(raw)?.let(ColorNameCatalog::fromJson) ?: ColorNameCatalog.EMPTY
    }

    /** `GET /api/v1/inventory/colors/by-material?hex=[&material=]`. */
    suspend fun getColorByMaterial(hex: String, material: String? = null): String? {
        val query = linkedMapOf<String, Any?>("hex" to hex)
        material?.trim()?.takeIf { it.isNotEmpty() }?.let { query["material"] = it }
        val raw = api.get("$ENDPOINT_NATIVE_BASE/colors/by-material", query = query)
        return parseJsonObjectOrNull(raw)?.optNonBlank("color_name")
    }

    /**
     * `GET /api/v1/local-presets/` (trailing slash required; read-only in
     * contract — no local-preset CRUD routes are wired).
     */
    suspend fun listLocalPresets(): List<LocalPreset> {
        val raw = api.get(ENDPOINT_LOCAL_PRESETS)
        val rows = parseJsonObjectOrNull(raw)?.toMap()?.get("filament")?.asList()
            ?: parseJsonArrayOrNull(raw)?.toList()
            ?: throw ApiException(
                code = ApiErrorCode.MALFORMED_RESPONSE,
                detail = "Malformed local presets response",
            )
        return rows.mapNotNull { it.asStringMap()?.let(LocalPreset::fromMap) }
            .filter { it.id.isNotEmpty() }
    }

    /** `GET /api/v1/cloud/builtin-filaments` (no cloud login needed). */
    suspend fun listBuiltinFilaments(): List<BuiltinFilamentPreset> {
        val raw = api.get(ENDPOINT_CLOUD_BUILTIN_FILAMENTS)
        return parseJsonObjectList(raw, "builtin filaments", BuiltinFilamentPreset::fromMap)
            .filter { it.filamentId.isNotEmpty() }
    }

    /**
     * `POST /api/v1/cloud/filament-info` — bare JSON array with explicit
     * `application/json`. Swallows [ApiException] (including `401` on ownerless
     * API keys) returning empty, since names only decorate UI rows.
     */
    suspend fun getCloudFilamentNames(trayInfoIds: Iterable<String>): Map<String, String> {
        val wanted = trayInfoIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
        if (wanted.isEmpty()) return emptyMap()
        val payload = JSONArray().apply { wanted.forEach { put(it) } }.toString()
        return try {
            val raw = api.post(ENDPOINT_CLOUD_FILAMENT_INFO, jsonBody = payload)
            val map = parseJsonObjectOrNull(raw)?.toMap() ?: return emptyMap()
            val out = LinkedHashMap<String, String>(map.size)
            for ((k, v) in map) {
                val name = v.asStringMap()?.get("name").asNonBlankString()
                if (name != null) out[k] = name
            }
            out
        } catch (e: CancellationException) {
            throw e
        } catch (_: ApiException) {
            emptyMap()
        }
    }

    /**
     * `GET /api/v1/inventory/preset-nozzle-range?slicer_filament=`.
     * Returns `null` when absent (`404`/`405`, as on Printbuddy 0.2.5.7b1).
     */
    suspend fun getPresetNozzleRange(slicerFilament: String): Pair<Int, Int>? =
        catchRouteAbsent(null) {
            val raw = api.get(
                path = "$ENDPOINT_NATIVE_BASE/preset-nozzle-range",
                query = mapOf("slicer_filament" to slicerFilament),
            )
            val map = parseJsonObjectOrNull(raw)?.toMap() ?: return@catchRouteAbsent null
            val min = map["nozzle_temp_min"].asIntOrNull() ?: return@catchRouteAbsent null
            val max = map["nozzle_temp_max"].asIntOrNull() ?: return@catchRouteAbsent null
            min to max
        }

    // --- Bulk helpers ---

    private suspend fun postBulkIds(
        path: String,
        spoolIds: List<Int>,
        okKey: String,
        skippedKey: String? = null,
    ): BulkSpoolOutcome = postChunked(spoolIds) { chunk ->
        val body = JSONObject().put("ids", intJsonArray(chunk))
        val raw = api.post(path, jsonBody = body.toString())
        parseBulkOutcome(parseJsonObjectOrNull(raw)?.toMap(), okKey = okKey, skippedKey = skippedKey)
    }

    private suspend fun postChunked(
        ids: List<Int>,
        send: suspend (List<Int>) -> BulkSpoolOutcome,
    ): BulkSpoolOutcome {
        if (ids.isEmpty()) return BulkSpoolOutcome.EMPTY
        var total = BulkSpoolOutcome.EMPTY
        var done = 0
        for (start in ids.indices step BULK_ID_LIMIT) {
            val chunk = ids.subList(start, minOf(start + BULK_ID_LIMIT, ids.size))
            try {
                total += send(chunk)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (done == 0) throw e
                val rest = ids.subList(done, ids.size)
                return total + BulkSpoolOutcome(failed = rest.size, errorIds = rest)
            }
            done += chunk.size
        }
        return total
    }

    private fun parseBulkOutcome(
        map: Map<String, Any?>?,
        okKey: String,
        skippedKey: String? = null,
    ): BulkSpoolOutcome {
        if (map == null) return BulkSpoolOutcome.EMPTY
        val notFound = map["not_found"].asIntList()
        val errors = map["errors"].asList()
        val errorIds = errors.mapNotNull { it.asStringMap()?.get("id").asIntOrNull() }
        val skipped = if (skippedKey == null) {
            0
        } else {
            when (val rawSkipped = map[skippedKey]) {
                is Iterable<*> -> rawSkipped.count()
                else -> rawSkipped.asIntOrNull() ?: 0
            }
        }
        return BulkSpoolOutcome(
            ok = map[okKey].asIntOrNull() ?: 0,
            skipped = skipped,
            failed = notFound.size + errors.size,
            notFound = notFound,
            errorIds = errorIds,
        )
    }

    private fun intJsonArray(ids: List<Int>): JSONArray =
        JSONArray().apply { ids.forEach { put(it) } }

    companion object {
        const val BULK_ID_LIMIT = 500
        private const val ENDPOINT_SPOOLMAN_STATUS = "/api/v1/spoolman/status"
        private const val ENDPOINT_SPOOLMAN_SPOOLS = "/api/v1/spoolman/inventory/spools"
        private const val ENDPOINT_SPOOLMAN_ASSIGNMENTS =
            "/api/v1/spoolman/inventory/slot-assignments/all"
        private const val ENDPOINT_SPOOLMAN_SLOT_ASSIGNMENT =
            "/api/v1/spoolman/inventory/slot-assignments"
        private const val ENDPOINT_SPOOLMAN_FROM_SLOT = "/api/v1/spoolman/spools/from-slot"
        private const val ENDPOINT_SPOOLMAN_LINKED = "/api/v1/spoolman/spools/linked"
        private const val ENDPOINT_NATIVE_BASE = "/api/v1/inventory"
        private const val ENDPOINT_NATIVE_SPOOLS = "/api/v1/inventory/spools"
        private const val ENDPOINT_NATIVE_ASSIGNMENTS = "/api/v1/inventory/assignments"
        private const val ENDPOINT_OFD = "/api/v1/open-filament-database"
        // Trailing slashes are load-bearing on FastAPI "/" collection routes.
        private const val ENDPOINT_FILAMENT_CATALOG = "/api/v1/filament-catalog/"
        private const val ENDPOINT_LOCAL_PRESETS = "/api/v1/local-presets/"
        private const val ENDPOINT_CLOUD_FILAMENT_INFO = "/api/v1/cloud/filament-info"
        private const val ENDPOINT_CLOUD_BUILTIN_FILAMENTS = "/api/v1/cloud/builtin-filaments"
    }
}
