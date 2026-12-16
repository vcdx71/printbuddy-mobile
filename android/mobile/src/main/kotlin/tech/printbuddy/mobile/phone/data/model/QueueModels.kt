package tech.printbuddy.mobile.phone.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.json.JSONArray
import org.json.JSONObject

const val PREVIOUS_FAILURE_GATE = "Previous print failed or was aborted"
const val MODEL_GATE_WAIT_REASON = "The last print failed on every free matching printer"

@Serializable
enum class QueueItemStatusKind {
    PENDING,
    SCHEDULED,
    PRINTING,
    PAUSED,
    COMPLETED,
    CANCELLED,
    FAILED,
    SKIPPED,
    UNKNOWN;

    companion object {
        fun fromWire(value: String?): QueueItemStatusKind = when (value?.trim()?.lowercase()) {
            "pending" -> PENDING
            "scheduled" -> SCHEDULED
            "printing" -> PRINTING
            "paused" -> PAUSED
            "completed" -> COMPLETED
            "cancelled", "canceled" -> CANCELLED
            "failed" -> FAILED
            "skipped" -> SKIPPED
            else -> UNKNOWN
        }
    }
}

@Serializable
data class QueueItemVariant(
    val id: Int? = null,
    val libraryFileId: Int? = null,
    val archiveId: Int? = null,
    val targetModel: String? = null,
    val slicedForModel: String? = null,
    val filename: String? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): QueueItemVariant = QueueItemVariant(
            id = map["id"].asIntOrNull(),
            libraryFileId = map["library_file_id"].asIntOrNull(),
            archiveId = map["archive_id"].asIntOrNull(),
            targetModel = map["target_model"].asNonBlankString(),
            slicedForModel = map["sliced_for_model"].asNonBlankString(),
            filename = map["filename"].asNonBlankString(),
        )
    }
}

@Serializable
data class QueueFilamentOverride(
    val slotId: Int,
    val type: String? = null,
    val color: String? = null,
    val forceColorMatch: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("slot_id", slotId)
        type?.let { put("type", it) }
        color?.let { put("color", it) }
        put("force_color_match", forceColorMatch)
    }
}

/**
 * Print queue row from `PrintQueueItemResponse` (Printbuddy shape).
 *
 * Tri-state calibration options ([bedLevelling], [flowCali], [nozzleOffsetCali])
 * are stored as `"off"`, `"on"`, or `"auto"` and accept both strings and legacy
 * booleans on parse.
 */
@Serializable
data class QueueItem(
    val id: Int,
    val position: Int,
    val status: String,
    val printerId: Int? = null,
    val printerName: String? = null,
    val archiveId: Int? = null,
    val libraryFileId: Int? = null,
    val archiveName: String? = null,
    val libraryFileName: String? = null,
    val archiveThumbnail: String? = null,
    val libraryFileThumbnail: String? = null,
    val archiveDeleted: Boolean = false,
    val cleanupLibraryAfterDispatch: Boolean = false,
    val printTimeSeconds: Int? = null,
    val filamentUsedGrams: Double? = null,
    val filamentType: String? = null,
    val filamentColor: String? = null,
    val amsMapping: List<Int>? = null,
    val beenJumped: Boolean = false,
    val hasVariants: Boolean = false,
    val variants: List<QueueItemVariant> = emptyList(),
    val errorMessage: String? = null,
    val waitingReason: String? = null,
    val createdAt: String? = null,
    val startedAt: String? = null,
    val completedAt: String? = null,
    val scheduledTime: String? = null,
    val targetModel: String? = null,
    val plateId: Int? = null,
    val requirePreviousSuccess: Boolean = false,
    val autoOffAfter: Boolean = false,
    val manualStart: Boolean = false,
    val useAms: Boolean = true,
    val bedLevelling: String? = null,
    val flowCali: String? = null,
    val nozzleOffsetCali: String? = null,
    val vibrationCali: Boolean? = null,
    val layerInspect: Boolean? = null,
    val timelapse: Boolean = false,
    val gcodeInjection: Boolean = false,
    val confirmOutcome: Boolean = false,
    val preheatOverride: String? = null,
    val preheatChamberTargetOverride: Int? = null,
    val nozzleRackChoice: Map<String, Int>? = null,
    val slicedForModel: String? = null,
    val createdById: Int? = null,
    val createdByUsername: String? = null,
    val planItemId: Int? = null,
    val printPlatformType: String? = null,
    val projectId: Int? = null,
    val projectName: String? = null,
    val estimatedCost: Double? = null,
    @Transient
    val rawMap: Map<String, Any?>? = null,
) {
    val statusKind: QueueItemStatusKind get() = QueueItemStatusKind.fromWire(status)

    val isWaiting: Boolean
        get() = statusKind == QueueItemStatusKind.PENDING ||
            statusKind == QueueItemStatusKind.SCHEDULED

    val isActive: Boolean
        get() = isWaiting ||
            statusKind == QueueItemStatusKind.PRINTING ||
            statusKind == QueueItemStatusKind.PAUSED

    val isCrossModel: Boolean get() = hasVariants || variants.isNotEmpty()

    val hasSource: Boolean get() = archiveId != null || libraryFileId != null

    val displayName: String
        get() = archiveName?.takeIf { it.isNotBlank() }
            ?: libraryFileName?.takeIf { it.isNotBlank() }
            ?: "#$id"

    /** Exact 22-key trimmed map for Wear Data Layer `list` / `mapping` responses. */
    fun trimForWatchList(): Map<String, Any?> = buildMap {
        val src = rawMap
        if (src != null) {
            for (key in WATCH_LIST_KEYS) {
                val value = src[key]
                if (value != null) put(key, value)
            }
        } else {
            put("id", id)
            put("position", position)
            put("status", status)
            printerId?.let { put("printer_id", it) }
            printerName?.let { put("printer_name", it) }
            archiveId?.let { put("archive_id", it) }
            libraryFileId?.let { put("library_file_id", it) }
            archiveName?.let { put("archive_name", it) }
            libraryFileName?.let { put("library_file_name", it) }
            put("archive_deleted", archiveDeleted)
            put("cleanup_library_after_dispatch", cleanupLibraryAfterDispatch)
            printTimeSeconds?.let { put("print_time_seconds", it) }
            put("manual_start", manualStart)
            createdById?.let { put("created_by_id", it) }
            plateId?.let { put("plate_id", it) }
            targetModel?.let { put("target_model", it) }
            slicedForModel?.let { put("sliced_for_model", it) }
            if (isCrossModel) put("variants", variants.map { it.libraryFileId ?: it.archiveId ?: it.id ?: 0 })
            amsMapping?.let { put("ams_mapping", it) }
            nozzleRackChoice?.let { put("nozzle_rack_choice", it) }
            completedAt?.let { put("completed_at", it) }
            createdAt?.let { put("created_at", it) }
        }
    }

    /** Exact 6-key trimmed map for Wear Data Layer `history` responses. */
    fun trimForWatchHistory(): Map<String, Any?> = buildMap {
        put("id", id)
        put("position", position)
        put("status", status)
        printerName?.let { put("printer_name", it) }
        archiveName?.let { put("archive_name", it) }
        libraryFileName?.let { put("library_file_name", it) }
    }

    companion object {
        val WATCH_LIST_KEYS: List<String> = listOf(
            "id",
            "position",
            "status",
            "printer_id",
            "printer_name",
            "archive_id",
            "library_file_id",
            "archive_name",
            "library_file_name",
            "archive_deleted",
            "cleanup_library_after_dispatch",
            "print_time_seconds",
            "manual_start",
            "created_by_id",
            "plate_id",
            "target_model",
            "sliced_for_model",
            "variants",
            "ams_mapping",
            "nozzle_rack_choice",
            "completed_at",
            "created_at",
        )

        val WATCH_HISTORY_KEYS: List<String> = listOf(
            "id",
            "position",
            "status",
            "printer_name",
            "archive_name",
            "library_file_name",
        )

        fun fromMap(map: Map<String, Any?>): QueueItem? {
            val id = map["id"].asIntOrNull() ?: return null
            val position = map["position"].asIntOrNull() ?: 0
            val status = map["status"].asNonBlankString() ?: "pending"
            val mappingRaw = map["ams_mapping"]
            val mapping = if (mappingRaw is Iterable<*>) {
                mappingRaw.map { it.asIntOrNull() ?: -1 }
            } else {
                null
            }
            val rawVariants = map["variants"].asList()
            val parsedVariants = rawVariants.mapNotNull { it.asStringMap()?.let(QueueItemVariant::fromMap) }
            val rackChoice = map["nozzle_rack_choice"].asStringMap()?.let { m ->
                buildMap {
                    for ((k, v) in m) {
                        v.asIntOrNull()?.let { put(k, it) }
                    }
                }
            }
            return QueueItem(
                id = id,
                position = position,
                status = status,
                printerId = map["printer_id"].asIntOrNull(),
                printerName = map["printer_name"].asNonBlankString(),
                archiveId = map["archive_id"].asIntOrNull(),
                libraryFileId = map["library_file_id"].asIntOrNull(),
                archiveName = map["archive_name"].asNonBlankString(),
                libraryFileName = map["library_file_name"].asNonBlankString(),
                archiveThumbnail = map["archive_thumbnail"].asNonBlankString(),
                libraryFileThumbnail = map["library_file_thumbnail"].asNonBlankString(),
                archiveDeleted = map["archive_deleted"].asBoolOrNull() ?: false,
                cleanupLibraryAfterDispatch = map["cleanup_library_after_dispatch"].asBoolOrNull() ?: false,
                printTimeSeconds = map["print_time_seconds"].asIntOrNull(),
                filamentUsedGrams = map["filament_used_grams"].asDoubleOrNull(),
                filamentType = map["filament_type"].asNonBlankString(),
                filamentColor = map["filament_color"].asNonBlankString(),
                amsMapping = mapping,
                beenJumped = map["been_jumped"].asBoolOrNull() ?: false,
                hasVariants = rawVariants.isNotEmpty(),
                variants = parsedVariants,
                errorMessage = map["error_message"].asNonBlankString(),
                waitingReason = map["waiting_reason"].asNonBlankString(),
                createdAt = map["created_at"].asNonBlankString(),
                startedAt = map["started_at"].asNonBlankString(),
                completedAt = map["completed_at"].asNonBlankString(),
                scheduledTime = map["scheduled_time"].asNonBlankString(),
                targetModel = map["target_model"].asNonBlankString(),
                plateId = map["plate_id"].asIntOrNull(),
                requirePreviousSuccess = map["require_previous_success"].asBoolOrNull() ?: false,
                autoOffAfter = map["auto_off_after"].asBoolOrNull() ?: false,
                manualStart = map["manual_start"].asBoolOrNull() ?: false,
                useAms = map["use_ams"].asBoolOrNull() ?: true,
                bedLevelling = parseTriStateCalibration(map["bed_levelling"]),
                flowCali = parseTriStateCalibration(map["flow_cali"]),
                nozzleOffsetCali = parseTriStateCalibration(map["nozzle_offset_cali"]),
                vibrationCali = map["vibration_cali"].asBoolOrNull(),
                layerInspect = map["layer_inspect"].asBoolOrNull(),
                timelapse = map["timelapse"].asBoolOrNull() ?: false,
                gcodeInjection = map["gcode_injection"].asBoolOrNull() ?: false,
                confirmOutcome = map["confirm_outcome"].asBoolOrNull() ?: false,
                preheatOverride = map["preheat_override"].asNonBlankString(),
                preheatChamberTargetOverride = map["preheat_chamber_target_override"].asIntOrNull(),
                nozzleRackChoice = rackChoice,
                slicedForModel = map["sliced_for_model"].asNonBlankString(),
                createdById = map["created_by_id"].asIntOrNull(),
                createdByUsername = map["created_by_username"].asNonBlankString(),
                planItemId = map["plan_item_id"].asIntOrNull(),
                printPlatformType = map["print_platform_type"].asNonBlankString(),
                projectId = map["project_id"].asIntOrNull(),
                projectName = map["project_name"].asNonBlankString(),
                estimatedCost = map["estimated_cost"].asDoubleOrNull(),
                rawMap = map,
            )
        }

        fun fromJson(obj: JSONObject): QueueItem? = fromMap(obj.toMap())

        private fun parseTriStateCalibration(raw: Any?): String? = when (raw) {
            null -> null
            is Boolean -> if (raw) "on" else "off"
            is String -> raw.trim().lowercase().takeIf { it.isNotEmpty() }
            else -> null
        }
    }
}

@Serializable
data class QueueListResponse(
    val items: List<QueueItem> = emptyList(),
    val total: Int = items.size,
) {
    val printing: List<QueueItem>
        get() = items.filter { it.statusKind == QueueItemStatusKind.PRINTING }

    val waiting: List<QueueItem>
        get() = items.filter { it.statusKind != QueueItemStatusKind.PRINTING }

    companion object {
        fun fromJsonArray(array: JSONArray): QueueListResponse {
            val items = array.toList().mapNotNull { it.asStringMap()?.let(QueueItem::fromMap) }
            return QueueListResponse(items = sortActiveQueue(items), total = items.size)
        }

        fun fromMap(map: Map<String, Any?>): QueueListResponse {
            val items = map["items"].asList().mapNotNull { it.asStringMap()?.let(QueueItem::fromMap) }
            return QueueListResponse(items = items, total = map["total"].asIntOrNull() ?: items.size)
        }

        /** Printing rows first, then ascending `position`, then ascending `id`. */
        fun sortActiveQueue(items: Iterable<QueueItem>): List<QueueItem> =
            items.sortedWith(
                compareBy<QueueItem>(
                    { if (it.statusKind == QueueItemStatusKind.PRINTING) 0 else 1 },
                    { it.position },
                    { it.id },
                ),
            )
    }
}

@Serializable
data class QueueHistoryResponse(
    val items: List<QueueItem> = emptyList(),
    val total: Int = items.size,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): QueueHistoryResponse {
            val items = map["items"].asList().mapNotNull { it.asStringMap()?.let(QueueItem::fromMap) }
            return QueueHistoryResponse(
                items = items,
                total = map["total"].asIntOrNull() ?: items.size,
            )
        }

        fun fromJson(obj: JSONObject): QueueHistoryResponse = fromMap(obj.toMap())

        fun fromJsonArray(array: JSONArray): QueueHistoryResponse {
            val items = array.toList().mapNotNull { it.asStringMap()?.let(QueueItem::fromMap) }
            return QueueHistoryResponse(items = items, total = items.size)
        }
    }
}

@Serializable
data class QueueCreateVariant(
    val libraryFileId: Int,
) {
    fun toJson(): JSONObject = JSONObject().apply { put("library_file_id", libraryFileId) }
}

/** Request body for `POST /api/v1/queue/`. */
data class QueueCreateRequest(
    val archiveId: Int? = null,
    val libraryFileId: Int? = null,
    val printerId: Int? = null,
    val quantity: Int = 1,
    val insertAtTop: Boolean? = null,
    val plateId: Int? = null,
    val targetModel: String? = null,
    val amsMapping: List<Int>? = null,
    val filamentOverrides: List<QueueFilamentOverride>? = null,
    val scheduledTime: String? = null,
    val requirePreviousSuccess: Boolean? = null,
    val autoOffAfter: Boolean? = null,
    val manualStart: Boolean? = null,
    val bedLevelling: String? = null,
    val flowCali: String? = null,
    val nozzleOffsetCali: String? = null,
    val vibrationCali: Boolean? = null,
    val layerInspect: Boolean? = null,
    val timelapse: Boolean? = null,
    val gcodeInjection: Boolean? = null,
    val confirmOutcome: Boolean? = null,
    val preheatOverride: String? = null,
    val preheatChamberTargetOverride: Int? = null,
    val nozzleRackChoice: Map<String, Int>? = null,
    val variants: List<QueueCreateVariant>? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        archiveId?.let { put("archive_id", it) }
        libraryFileId?.let { put("library_file_id", it) }
        if (variants.isNullOrEmpty()) {
            printerId?.let { put("printer_id", it) }
        } else {
            put("variants", JSONArray().apply { variants.forEach { put(it.toJson()) } })
        }
        put("quantity", quantity.coerceAtLeast(1))
        if (insertAtTop == true) put("insert_at_top", true)
        plateId?.let { put("plate_id", it) }
        targetModel?.trim()?.takeIf { it.isNotEmpty() }?.let { put("target_model", it) }
        amsMapping?.let { put("ams_mapping", JSONArray(it)) }
        filamentOverrides?.takeIf { it.isNotEmpty() }?.let { list ->
            put("filament_overrides", JSONArray().apply { list.forEach { put(it.toJson()) } })
        }
        scheduledTime?.let { put("scheduled_time", it) }
        requirePreviousSuccess?.let { put("require_previous_success", it) }
        autoOffAfter?.let { put("auto_off_after", it) }
        manualStart?.let { put("manual_start", it) }
        bedLevelling?.let { put("bed_levelling", it) }
        flowCali?.let { put("flow_cali", it) }
        nozzleOffsetCali?.let { put("nozzle_offset_cali", it) }
        vibrationCali?.let { put("vibration_cali", it) }
        layerInspect?.let { put("layer_inspect", it) }
        timelapse?.let { put("timelapse", it) }
        gcodeInjection?.let { put("gcode_injection", it) }
        confirmOutcome?.let { put("confirm_outcome", it) }
        preheatOverride?.let { put("preheat_override", it) }
        preheatChamberTargetOverride?.let { put("preheat_chamber_target_override", it) }
        nozzleRackChoice?.let { map ->
            put("nozzle_rack_choice", JSONObject().apply { map.forEach { (k, v) -> put(k, v) } })
        }
    }
}

/**
 * Sparse request body for `PATCH /api/v1/queue/{id}`. Omitted fields remain
 * unchanged; explicit `clear*` flags emit JSON `null` to clear them.
 * Assigning `printer_id` clears `target_model` automatically when [clearTargetModel]
 * is set (sending both returns `400`).
 */
data class QueueUpdateRequest(
    val printerId: Int? = null,
    val clearPrinterId: Boolean = false,
    val targetModel: String? = null,
    val clearTargetModel: Boolean = false,
    val amsMapping: List<Int>? = null,
    val clearAmsMapping: Boolean = false,
    val plateId: Int? = null,
    val scheduledTime: String? = null,
    val clearScheduledTime: Boolean = false,
    val requirePreviousSuccess: Boolean? = null,
    val autoOffAfter: Boolean? = null,
    val manualStart: Boolean? = null,
    val useAms: Boolean? = null,
    val bedLevelling: String? = null,
    val flowCali: String? = null,
    val nozzleOffsetCali: String? = null,
    val vibrationCali: Boolean? = null,
    val layerInspect: Boolean? = null,
    val timelapse: Boolean? = null,
    val gcodeInjection: Boolean? = null,
    val confirmOutcome: Boolean? = null,
    val preheatOverride: String? = null,
    val preheatChamberTargetOverride: Int? = null,
    val clearPreheatChamberTargetOverride: Boolean = false,
    val nozzleRackChoice: Map<String, Int>? = null,
    val clearNozzleRackChoice: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        if (clearPrinterId) put("printer_id", JSONObject.NULL) else printerId?.let { put("printer_id", it) }
        if (clearTargetModel) put("target_model", JSONObject.NULL) else targetModel?.let { put("target_model", it) }
        if (clearAmsMapping) put("ams_mapping", JSONObject.NULL) else amsMapping?.let { put("ams_mapping", JSONArray(it)) }
        plateId?.let { put("plate_id", it) }
        if (clearScheduledTime) put("scheduled_time", JSONObject.NULL) else scheduledTime?.let { put("scheduled_time", it) }
        requirePreviousSuccess?.let { put("require_previous_success", it) }
        autoOffAfter?.let { put("auto_off_after", it) }
        manualStart?.let { put("manual_start", it) }
        useAms?.let { put("use_ams", it) }
        bedLevelling?.let { put("bed_levelling", it) }
        flowCali?.let { put("flow_cali", it) }
        nozzleOffsetCali?.let { put("nozzle_offset_cali", it) }
        vibrationCali?.let { put("vibration_cali", it) }
        layerInspect?.let { put("layer_inspect", it) }
        timelapse?.let { put("timelapse", it) }
        gcodeInjection?.let { put("gcode_injection", it) }
        confirmOutcome?.let { put("confirm_outcome", it) }
        preheatOverride?.let { put("preheat_override", it) }
        if (clearPreheatChamberTargetOverride) {
            put("preheat_chamber_target_override", JSONObject.NULL)
        } else {
            preheatChamberTargetOverride?.let { put("preheat_chamber_target_override", it) }
        }
        if (clearNozzleRackChoice) {
            put("nozzle_rack_choice", JSONObject.NULL)
        } else {
            nozzleRackChoice?.let { map ->
                put("nozzle_rack_choice", JSONObject().apply { map.forEach { (k, v) -> put(k, v) } })
            }
        }
    }
}

@Serializable
data class RackGroup(
    val onRack: Boolean = false,
    val nozzleDiameter: String = "",
    val volumeType: String = "",
    val filamentColor: String = "",
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): RackGroup = RackGroup(
            onRack = map["on_rack"].asBoolOrNull() ?: false,
            nozzleDiameter = map["nozzle_diameter"].asStringOrNull().orEmpty(),
            volumeType = map["volume_type"].asNonBlankString().orEmpty(),
            filamentColor = map["filament_color"].asNonBlankString().orEmpty(),
        )
    }
}

@Serializable
data class FilamentRequirement(
    val slotId: Int,
    val type: String? = null,
    val color: String? = null,
    val usedInPlate: Boolean = true,
    val trayInfoIdx: String? = null,
    val usedGrams: Double? = null,
    val usedMeters: Double? = null,
    val nozzleId: Int? = null,
    val groupId: Int? = null,
    val group: RackGroup? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): FilamentRequirement = FilamentRequirement(
            slotId = map["slot_id"].asIntOrNull() ?: 0,
            type = map["type"].asNonBlankString(),
            color = map["color"].asNonBlankString(),
            usedInPlate = map["used_in_plate"].asBoolOrNull() ?: true,
            trayInfoIdx = map["tray_info_idx"].asNonBlankString(),
            usedGrams = map["used_grams"].asDoubleOrNull(),
            usedMeters = map["used_meters"].asDoubleOrNull(),
            nozzleId = map["nozzle_id"].asIntOrNull(),
            groupId = map["group_id"].asIntOrNull(),
            group = map["group"].asStringMap()?.let(RackGroup::fromMap),
        )

        fun parseList(map: Map<String, Any?>?): List<FilamentRequirement> =
            map?.get("filaments").asList().mapNotNull { it.asStringMap()?.let(::fromMap) }

        fun parseList(obj: JSONObject): List<FilamentRequirement> = parseList(obj.toMap())
    }
}

@Serializable
data class LoadedFilament(
    val type: String,
    val color: String,
    val amsId: Int,
    val trayId: Int,
    val isHt: Boolean,
    val isExternal: Boolean,
    val globalTrayId: Int,
    val trayInfoIdx: String = "",
    val traySubBrands: String = "",
    val remain: Int = -1,
    val blocked: Boolean = false,
    val amsType: Int? = null,
)

@Serializable
enum class FilamentMatch { MATCH, TYPE_ONLY, MISMATCH }

@Serializable
data class FilamentComparison(
    val requirement: FilamentRequirement,
    val loaded: LoadedFilament?,
    val status: FilamentMatch,
    val isManual: Boolean,
)

@Serializable
data class QueueMappingData(
    val item: QueueItem?,
    val requirements: List<FilamentRequirement>,
    val status: PrinterStatus?,
    val inventoryGrams: Map<Int, Double> = emptyMap(),
    val preferLowest: Boolean = false,
    val slicerMapping: List<Int>? = null,
    val filamentNames: Map<String, String> = emptyMap(),
    val colorNames: Map<String, String> = emptyMap(),
    val colorNamesByMaterial: Map<String, String> = emptyMap(),
) {
    companion object {
        fun fromMap(data: Map<String, Any?>): QueueMappingData {
            val item = data["item"].asStringMap()?.let(QueueItem::fromMap)
            val reqs = FilamentRequirement.parseList(data["requirements"].asStringMap())
            val status = data["status"].asStringMap()?.let { PrinterStatus.fromMap(it) }
            val remainRaw = data["remain"].asStringMap()?.get("inventory_remain_g").asStringMap()
            val grams = buildMap {
                remainRaw?.forEach { (k, v) ->
                    val id = k.trim().toIntOrNull()
                    val g = v.asDoubleOrNull()
                    if (id != null && g != null) put(id, g)
                }
            }
            val slicer = (data["slicerMapping"] as? Iterable<*>)?.map { it.asIntOrNull() ?: -1 }
            val names = data["filamentNames"].asStringStringMap()
            val colorsObj = data["colors"].asStringMap()
            val byHex = buildMap {
                colorsObj?.get("colors").asStringMap()?.forEach { (k, v) ->
                    val name = v.asNonBlankString() ?: return@forEach
                    val clean = k.trim().removePrefix("#").lowercase()
                    if (clean.length >= 6) put(clean.substring(0, 6), name)
                }
            }
            val byMat = buildMap {
                colorsObj?.get("by_material").asStringMap()?.forEach { (k, v) ->
                    val name = v.asNonBlankString() ?: return@forEach
                    val cut = k.lastIndexOf('|')
                    if (cut <= 0) return@forEach
                    val mat = k.substring(0, cut).trim().lowercase()
                    val hex = k.substring(cut + 1).trim().removePrefix("#").lowercase()
                    if (mat.isNotEmpty() && hex.length >= 6) put("$mat|${hex.substring(0, 6)}", name)
                }
            }
            return QueueMappingData(
                item = item,
                requirements = reqs,
                status = status,
                inventoryGrams = grams,
                preferLowest = data["preferLowest"].asBoolOrNull() ?: false,
                slicerMapping = slicer,
                filamentNames = names,
                colorNames = byHex,
                colorNamesByMaterial = byMat,
            )
        }
    }
}

enum class QueueRemoval { CANCEL, STOP_PRINT, STOP_ABANDONED, DELETE }

fun queueRemovalFor(status: QueueItemStatusKind, printerBusy: Boolean): QueueRemoval = when (status) {
    QueueItemStatusKind.PENDING, QueueItemStatusKind.SCHEDULED -> QueueRemoval.CANCEL
    QueueItemStatusKind.PRINTING, QueueItemStatusKind.PAUSED ->
        if (printerBusy) QueueRemoval.STOP_PRINT else QueueRemoval.STOP_ABANDONED
    else -> QueueRemoval.DELETE
}

@Serializable
data class GateBlockedPrinter(
    val printerId: Int,
    val name: String,
    val skipped: Int,
)

@Serializable
data class GateBlockedModel(
    val model: String,
    val waiting: Int,
)

fun gateBlockedPrinters(
    items: Iterable<QueueItem>,
    fallbackName: (Int) -> String = { "#$it" },
): List<GateBlockedPrinter> {
    val byPrinter = LinkedHashMap<Int, Pair<String, Int>>()
    for (item in items) {
        val pid = item.printerId ?: continue
        if (item.statusKind != QueueItemStatusKind.SKIPPED) continue
        if (item.errorMessage != PREVIOUS_FAILURE_GATE) continue
        val prev = byPrinter[pid]
        val label = prev?.first ?: item.printerName ?: fallbackName(pid)
        byPrinter[pid] = label to ((prev?.second ?: 0) + 1)
    }
    return byPrinter.entries
        .map { (pid, pair) -> GateBlockedPrinter(pid, pair.first, pair.second) }
        .sortedBy { it.name.lowercase() }
}

fun gateBlockedModels(items: Iterable<QueueItem>): List<GateBlockedModel> {
    val counts = LinkedHashMap<String, Int>()
    for (item in items) {
        val model = item.targetModel?.takeIf { it.isNotEmpty() } ?: continue
        if (item.statusKind != QueueItemStatusKind.PENDING) continue
        if (item.printerId != null) continue
        if (item.waitingReason != MODEL_GATE_WAIT_REASON) continue
        counts[model] = (counts[model] ?: 0) + 1
    }
    return counts.entries
        .map { (model, waiting) -> GateBlockedModel(model, waiting) }
        .sortedBy { it.model.lowercase() }
}

@Serializable
data class PlateInfo(
    val index: Int,
    val name: String? = null,
    val objectCount: Int = 0,
    val hasThumbnail: Boolean = false,
    val thumbnailUrl: String? = null,
    val printTimeSeconds: Int? = null,
    val filamentUsedGrams: Double? = null,
    val bedType: String? = null,
    val filaments: List<FilamentRequirement> = emptyList(),
) {
    /**
     * Same-origin relative path only: rejects protocol-relative (`//...`) and
     * absolute URLs so a media token is never appended to a foreign host.
     */
    val safeThumbnailPath: String?
        get() = thumbnailUrl?.takeIf { it.startsWith("/") && !it.startsWith("//") }

    companion object {
        fun fromMap(map: Map<String, Any?>): PlateInfo? {
            val index = map["index"].asIntOrNull() ?: return null
            return PlateInfo(
                index = index,
                name = map["name"].asNonBlankString(),
                objectCount = map["object_count"].asIntOrNull() ?: 0,
                hasThumbnail = map["has_thumbnail"].asBoolOrNull() ?: false,
                thumbnailUrl = map["thumbnail_url"].asNonBlankString(),
                printTimeSeconds = map["print_time_seconds"].asIntOrNull(),
                filamentUsedGrams = map["filament_used_grams"].asDoubleOrNull(),
                bedType = map["bed_type"].asNonBlankString(),
                filaments = map["filaments"].asList()
                    .mapNotNull { it.asStringMap()?.let(FilamentRequirement::fromMap) },
            )
        }
    }
}

@Serializable
data class PlateListResponse(
    val plates: List<PlateInfo> = emptyList(),
    val hasGcode: Boolean = false,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): PlateListResponse = PlateListResponse(
            plates = map["plates"].asList().mapNotNull { it.asStringMap()?.let(PlateInfo::fromMap) },
            hasGcode = map["has_gcode"].asBoolOrNull() ?: false,
        )

        fun fromJson(obj: JSONObject): PlateListResponse = fromMap(obj.toMap())
    }
}
