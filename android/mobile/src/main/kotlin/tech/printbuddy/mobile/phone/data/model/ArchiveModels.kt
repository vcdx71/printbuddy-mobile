package tech.printbuddy.mobile.phone.data.model

import kotlinx.serialization.Serializable
import org.json.JSONArray
import org.json.JSONObject

@Serializable
data class ArchiveFilamentSlot(
    val slotId: Int,
    val type: String? = null,
    val color: String? = null,
    val usedGrams: Double? = null,
)

@Serializable
data class SlicerAmsMapping(
    val printerId: Int? = null,
    val mapping: List<Int> = emptyList(),
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): SlicerAmsMapping? {
            val raw = map["mapping"] as? Iterable<*> ?: return null
            return SlicerAmsMapping(
                printerId = map["printer_id"].asIntOrNull(),
                mapping = raw.map { it.asIntOrNull() ?: -1 },
            )
        }
    }
}

/**
 * Archive entry from `GET /api/v1/archives/` and `GET /api/v1/archives/{id}`.
 *
 * [completedAt] is refreshed on reprint; prefer it over [createdAt] when
 * displaying the latest run. [thumbnailPath] and [timelapsePath] are presence
 * flags only — media is fetched via `/api/v1/archives/{id}/{thumbnail,timelapse}`
 * using media auth.
 */
@Serializable
data class ArchiveItem(
    val id: Int,
    val filename: String,
    val status: String,
    val printerId: Int? = null,
    val createdById: Int? = null,
    val createdByUsername: String? = null,
    val printName: String? = null,
    val plateId: Int? = null,
    val thumbnailPath: String? = null,
    val timelapsePath: String? = null,
    val photos: List<String> = emptyList(),
    val printTimeSeconds: Int? = null,
    val actualTimeSeconds: Int? = null,
    val timeAccuracy: Double? = null,
    val filamentUsedGrams: Double? = null,
    val totalFilamentActualGrams: Double? = null,
    val runCount: Int = 0,
    val successfulRunCount: Int = 0,
    val failedRunCount: Int = 0,
    val filamentType: String? = null,
    val filamentColor: String? = null,
    val cost: Double? = null,
    val energyKwh: Double? = null,
    val energyCost: Double? = null,
    val wearCost: Double? = null,
    val totalCost: Double? = null,
    val totalEnergyKwh: Double? = null,
    val totalEnergyCost: Double? = null,
    val totalWearCost: Double? = null,
    val isFavorite: Boolean = false,
    val createdAt: String? = null,
    val completedAt: String? = null,
    val designer: String? = null,
    val totalLayers: Int? = null,
    val layerHeight: Double? = null,
    val nozzleDiameter: Double? = null,
    val slicedForModel: String? = null,
    val quantity: Int? = null,
    val fileSize: Long? = null,
    val duplicateCount: Int = 0,
    val duplicateSequence: Int = 0,
    val userVerdict: String? = null,
    val userVerdictSource: String? = null,
    val userVerdictAt: String? = null,
    val confirmRequested: Boolean = false,
    val failureReason: String? = null,
    val objectCount: Int? = null,
    val projectName: String? = null,
    val tags: String? = null,
    val notes: String? = null,
    val externalUrl: String? = null,
    val slicerAmsMapping: SlicerAmsMapping? = null,
    val filamentSlots: List<ArchiveFilamentSlot> = emptyList(),
) {
    val displayName: String
        get() = printName?.trim()?.takeIf { it.isNotEmpty() } ?: filename.ifBlank { "#$id" }

    val hasThumbnail: Boolean get() = !thumbnailPath.isNullOrBlank()
    val hasTimelapse: Boolean get() = !timelapsePath.isNullOrBlank()
    val hasPhotos: Boolean get() = photos.isNotEmpty()

    val tagList: List<String>
        get() = tags.orEmpty()
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    companion object {
        fun fromMap(map: Map<String, Any?>): ArchiveItem? {
            val id = map["id"].asIntOrNull() ?: return null
            val extra = map["extra_data"].asStringMap()
            val slicerMapping = extra?.get("slicer_ams_mapping")
                ?.asStringMap()
                ?.let(SlicerAmsMapping::fromMap)
            val slots = parseAndSumFilamentSlots(extra?.get("filament_slots"))
            return ArchiveItem(
                id = id,
                filename = map["filename"].asNonBlankString().orEmpty(),
                status = map["status"].asNonBlankString() ?: "completed",
                printerId = map["printer_id"].asIntOrNull(),
                createdById = map["created_by_id"].asIntOrNull(),
                createdByUsername = map["created_by_username"].asNonBlankString(),
                printName = map["print_name"].asNonBlankString(),
                plateId = map["plate_id"].asIntOrNull(),
                thumbnailPath = map["thumbnail_path"].asNonBlankString(),
                timelapsePath = map["timelapse_path"].asNonBlankString(),
                photos = map["photos"].asStringList(),
                printTimeSeconds = map["print_time_seconds"].asIntOrNull(),
                actualTimeSeconds = map["actual_time_seconds"].asIntOrNull(),
                timeAccuracy = map["time_accuracy"].asDoubleOrNull(),
                filamentUsedGrams = map["filament_used_grams"].asDoubleOrNull(),
                totalFilamentActualGrams = map["total_filament_actual_grams"].asDoubleOrNull(),
                runCount = map["run_count"].asIntOrNull() ?: 0,
                successfulRunCount = map["successful_run_count"].asIntOrNull() ?: 0,
                failedRunCount = map["failed_run_count"].asIntOrNull() ?: 0,
                filamentType = map["filament_type"].asNonBlankString(),
                filamentColor = map["filament_color"].asNonBlankString(),
                cost = map["cost"].asDoubleOrNull(),
                energyKwh = map["energy_kwh"].asDoubleOrNull(),
                energyCost = map["energy_cost"].asDoubleOrNull(),
                wearCost = map["wear_cost"].asDoubleOrNull(),
                totalCost = map["total_cost"].asDoubleOrNull(),
                totalEnergyKwh = map["total_energy_kwh"].asDoubleOrNull(),
                totalEnergyCost = map["total_energy_cost"].asDoubleOrNull(),
                totalWearCost = map["total_wear_cost"].asDoubleOrNull(),
                isFavorite = map["is_favorite"].asBoolOrNull() ?: false,
                createdAt = map["created_at"].asNonBlankString(),
                completedAt = map["completed_at"].asNonBlankString(),
                designer = map["designer"].asNonBlankString(),
                totalLayers = map["total_layers"].asIntOrNull(),
                layerHeight = map["layer_height"].asDoubleOrNull(),
                nozzleDiameter = map["nozzle_diameter"].asDoubleOrNull(),
                slicedForModel = map["sliced_for_model"].asNonBlankString(),
                quantity = map["quantity"].asIntOrNull(),
                fileSize = map["file_size"].asLongOrNull(),
                duplicateCount = map["duplicate_count"].asIntOrNull() ?: 0,
                duplicateSequence = map["duplicate_sequence"].asIntOrNull() ?: 0,
                userVerdict = map["user_verdict"].asNonBlankString(),
                userVerdictSource = map["user_verdict_source"].asNonBlankString(),
                userVerdictAt = map["user_verdict_at"].asNonBlankString(),
                confirmRequested = map["confirm_requested"].asBoolOrNull() ?: false,
                failureReason = map["failure_reason"].asNonBlankString(),
                objectCount = map["object_count"].asIntOrNull(),
                projectName = map["project_name"].asNonBlankString(),
                tags = map["tags"].asNonBlankString(),
                notes = map["notes"].asNonBlankString(),
                externalUrl = map["external_url"].asNonBlankString(),
                slicerAmsMapping = slicerMapping,
                filamentSlots = slots,
            )
        }

        fun fromJson(obj: JSONObject): ArchiveItem? = fromMap(obj.toMap())

        /** Sums duplicate `slot_id` rows across plates, matching the API contract. */
        private fun parseAndSumFilamentSlots(raw: Any?): List<ArchiveFilamentSlot> {
            val bySlot = LinkedHashMap<Int, ArchiveFilamentSlot>()
            for (entry in raw.asList()) {
                val m = entry.asStringMap() ?: continue
                val slotId = m["slot_id"].asIntOrNull() ?: continue
                val type = m["type"].asNonBlankString()
                val color = m["color"].asNonBlankString()
                val used = m["used_g"].asDoubleOrNull() ?: m["used_grams"].asDoubleOrNull()
                val prev = bySlot[slotId]
                bySlot[slotId] = if (prev == null) {
                    ArchiveFilamentSlot(slotId = slotId, type = type, color = color, usedGrams = used)
                } else {
                    val summed = when {
                        prev.usedGrams != null && used != null -> prev.usedGrams + used
                        else -> prev.usedGrams ?: used
                    }
                    prev.copy(
                        type = prev.type ?: type,
                        color = prev.color ?: color,
                        usedGrams = summed,
                    )
                }
            }
            return bySlot.values.toList()
        }
    }
}

@Serializable
data class ArchiveListResponse(
    val items: List<ArchiveItem> = emptyList(),
    val total: Int = items.size,
) {
    companion object {
        fun fromJsonArray(array: JSONArray): ArchiveListResponse {
            val items = array.toList().mapNotNull { it.asStringMap()?.let(ArchiveItem::fromMap) }
            return ArchiveListResponse(items = items, total = items.size)
        }

        fun fromMap(map: Map<String, Any?>): ArchiveListResponse {
            val items = map["items"].asList().mapNotNull { it.asStringMap()?.let(ArchiveItem::fromMap) }
            return ArchiveListResponse(
                items = items,
                total = map["total"].asIntOrNull() ?: items.size,
            )
        }

        fun fromJson(obj: JSONObject): ArchiveListResponse = fromMap(obj.toMap())
    }
}

/**
 * Aggregate archive statistics from `GET /api/v1/archives/stats`.
 * [successRate] excludes cancelled prints from its denominator.
 */
@Serializable
data class ArchiveStats(
    val totalPrints: Int = 0,
    val successfulPrints: Int = 0,
    val failedPrints: Int = 0,
    val cancelledPrints: Int = 0,
    val totalPrintTimeHours: Double = 0.0,
    val totalFilamentGrams: Double = 0.0,
    val totalCost: Double = 0.0,
    val printsByFilamentType: Map<String, Int> = emptyMap(),
    val printsByPrinter: Map<String, Int> = emptyMap(),
    val printerNames: Map<String, String> = emptyMap(),
    val averageTimeAccuracy: Double = 0.0,
    val timeAccuracyByPrinter: Map<String, Double> = emptyMap(),
    val totalEnergyKwh: Double = 0.0,
    val totalEnergyCost: Double = 0.0,
    val totalWearCost: Double = 0.0,
    val energyDataWarmingUp: Boolean = false,
) {
    val successRate: Double
        get() {
            val decided = successfulPrints + failedPrints
            return if (decided <= 0) 0.0 else (successfulPrints.toDouble() / decided.toDouble()) * 100.0
        }

    val isEmpty: Boolean get() = totalPrints == 0

    companion object {
        fun fromMap(map: Map<String, Any?>): ArchiveStats = ArchiveStats(
            totalPrints = map["total_prints"].asIntOrNull() ?: 0,
            successfulPrints = map["successful_prints"].asIntOrNull() ?: 0,
            failedPrints = map["failed_prints"].asIntOrNull() ?: 0,
            cancelledPrints = map["cancelled_prints"].asIntOrNull() ?: 0,
            totalPrintTimeHours = map["total_print_time_hours"].asDoubleOrNull() ?: 0.0,
            totalFilamentGrams = map["total_filament_grams"].asDoubleOrNull() ?: 0.0,
            totalCost = map["total_cost"].asDoubleOrNull() ?: 0.0,
            printsByFilamentType = map["prints_by_filament_type"].asStringIntMap(),
            printsByPrinter = map["prints_by_printer"].asStringIntMap(),
            printerNames = map["printer_names"].asStringStringMap(),
            averageTimeAccuracy = map["average_time_accuracy"].asDoubleOrNull() ?: 0.0,
            timeAccuracyByPrinter = map["time_accuracy_by_printer"].asStringDoubleMap(),
            totalEnergyKwh = map["total_energy_kwh"].asDoubleOrNull() ?: 0.0,
            totalEnergyCost = map["total_energy_cost"].asDoubleOrNull() ?: 0.0,
            totalWearCost = map["total_wear_cost"].asDoubleOrNull() ?: 0.0,
            energyDataWarmingUp = map["energy_data_warming_up"].asBoolOrNull() ?: false,
        )

        fun fromJson(obj: JSONObject): ArchiveStats = fromMap(obj.toMap())
    }
}

/**
 * Sparse request body for `PATCH /api/v1/archives/{id}` covering the verified
 * outcome verdict and filament weight correction fields (`exclude_unset`;
 * explicit `clear*` flags emit JSON `null`).
 */
data class ArchiveUpdateRequest(
    val userVerdict: String? = null,
    val clearUserVerdict: Boolean = false,
    val userVerdictSource: String? = null,
    val failureReason: String? = null,
    val clearFailureReason: Boolean = false,
    val runId: Int? = null,
    val filamentUsedGrams: Double? = null,
    val clearFilamentUsedGrams: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        if (clearUserVerdict) put("user_verdict", JSONObject.NULL)
        else userVerdict?.let { put("user_verdict", it) }
        userVerdictSource?.let { put("user_verdict_source", it) }
        if (clearFailureReason) put("failure_reason", JSONObject.NULL)
        else failureReason?.let { put("failure_reason", it) }
        runId?.let { put("run_id", it) }
        if (clearFilamentUsedGrams) put("filament_used_grams", JSONObject.NULL)
        else filamentUsedGrams?.let { put("filament_used_grams", it) }
    }
}

/**
 * Reprint helper targeting `POST /api/v1/queue/` (Printbuddy has no separate
 * `/reprint` endpoint). Preserves [plateId] and defaults [insertAtTop] to `true`.
 */
data class ArchiveReprintRequest(
    val archiveId: Int,
    val printerId: Int? = null,
    val plateId: Int? = null,
    val insertAtTop: Boolean = true,
    val quantity: Int = 1,
    val amsMapping: List<Int>? = null,
    val manualStart: Boolean? = null,
    val autoOffAfter: Boolean? = null,
    val timelapse: Boolean? = null,
    val bedLevelling: String? = null,
    val flowCali: String? = null,
    val nozzleOffsetCali: String? = null,
    val vibrationCali: Boolean? = null,
    val layerInspect: Boolean? = null,
    val confirmOutcome: Boolean? = null,
) {
    fun toQueueCreateRequest(): QueueCreateRequest = QueueCreateRequest(
        archiveId = archiveId,
        printerId = printerId,
        plateId = plateId,
        insertAtTop = insertAtTop,
        quantity = quantity,
        amsMapping = amsMapping,
        manualStart = manualStart,
        autoOffAfter = autoOffAfter,
        timelapse = timelapse,
        bedLevelling = bedLevelling,
        flowCali = flowCali,
        nozzleOffsetCali = nozzleOffsetCali,
        vibrationCali = vibrationCali,
        layerInspect = layerInspect,
        confirmOutcome = confirmOutcome,
    )

    fun toJson(): JSONObject = toQueueCreateRequest().toJson()
}

@Serializable
data class TimelapseInfo(
    val duration: Double? = null,
    val width: Int? = null,
    val height: Int? = null,
    val fps: Double? = null,
    val codec: String? = null,
    val fileSize: Long? = null,
    val hasAudio: Boolean = false,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): TimelapseInfo = TimelapseInfo(
            duration = map["duration"].asDoubleOrNull(),
            width = map["width"].asIntOrNull(),
            height = map["height"].asIntOrNull(),
            fps = map["fps"].asDoubleOrNull(),
            codec = map["codec"].asNonBlankString(),
            fileSize = map["file_size"].asLongOrNull(),
            hasAudio = map["has_audio"].asBoolOrNull() ?: false,
        )

        fun fromJson(obj: JSONObject): TimelapseInfo = fromMap(obj.toMap())
    }
}
