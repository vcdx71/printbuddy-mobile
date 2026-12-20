package tech.printbuddy.mobile.phone.data.model

import kotlinx.serialization.Serializable
import org.json.JSONArray
import org.json.JSONObject

const val OFDB_DATA_ORIGIN = "openfilamentdatabase"

enum class InventoryBackend { LOCAL, SPOOLMAN }

@Serializable
data class SpoolmanStatus(
    val enabled: Boolean = false,
    val connected: Boolean = false,
    val url: String? = null,
) {
    /** Offline Spoolman stays Spoolman: ignore [connected]. */
    val isActive: Boolean get() = enabled && !url.isNullOrBlank()

    companion object {
        fun fromMap(map: Map<String, Any?>): SpoolmanStatus = SpoolmanStatus(
            enabled = map["enabled"].asBoolOrNull() ?: false,
            connected = map["connected"].asBoolOrNull() ?: false,
            url = map["url"].asNonBlankString(),
        )

        fun fromJson(obj: JSONObject): SpoolmanStatus = fromMap(obj.toMap())
    }
}

fun normalizeTagHex(value: String?): String {
    if (value == null) return ""
    val sb = StringBuilder(value.length)
    for (ch in value.trim()) {
        when (ch) {
            in '0'..'9', in 'A'..'F' -> sb.append(ch)
            in 'a'..'f' -> sb.append(ch.uppercaseChar())
        }
    }
    return sb.toString()
}

/** Server `tag_uid`: uppercase hex, keeping the last 16 characters. */
fun normalizeTagUid(value: String?): String {
    val hex = normalizeTagHex(value)
    return if (hex.length > 16) hex.substring(hex.length - 16) else hex
}

/** Server `tray_uuid`: uppercase hex, keeping the first 32 characters. */
fun normalizeTrayUuid(value: String?): String {
    val hex = normalizeTagHex(value)
    return if (hex.length >= 32) hex.substring(0, 32) else hex
}

/**
 * Domain-normalized filament spool (grams) shared across native
 * `/api/v1/inventory/spools` and `/api/v1/spoolman/inventory/spools`.
 */
@Serializable
data class FilamentSpool(
    val id: Int,
    val material: String,
    val subtype: String? = null,
    val colorName: String? = null,
    val rgba: String? = null,
    val extraColors: String? = null,
    val effectType: String? = null,
    val brand: String? = null,
    val labelWeight: Int = 0,
    val weightUsed: Double = 0.0,
    val weightUsedBaseline: Double = 0.0,
    val coreWeight: Int = 250,
    val coreWeightCatalogId: Int? = null,
    val lastScaleWeight: Int? = null,
    val costPerKg: Double? = null,
    val lowStockThresholdPct: Int? = null,
    val storageLocation: String? = null,
    val category: String? = null,
    val note: String? = null,
    val nozzleTempMin: Int? = null,
    val nozzleTempMax: Int? = null,
    val tagUid: String? = null,
    val trayUuid: String? = null,
    val archivedAt: String? = null,
    val lastUsed: String? = null,
    val createdAt: String? = null,
    val slicerFilament: String? = null,
    val slicerFilamentName: String? = null,
    val materialNumber: String? = null,
    val materialNumberReported: Boolean = false,
    val lastDriedAt: String? = null,
    val lastDriedTemp: Int? = null,
    val lastDriedHours: Double? = null,
    val lastDriedReported: Boolean = false,
    val dataOrigin: String? = null,
) {
    val remainingWeight: Double get() = (labelWeight - weightUsed).coerceAtLeast(0.0)

    val consumedWeight: Double get() = (weightUsed - weightUsedBaseline).coerceAtLeast(0.0)

    val remainingPercent: Double
        get() = if (labelWeight <= 0) 0.0 else (remainingWeight / labelWeight.toDouble()) * 100.0

    val isArchived: Boolean get() = !archivedAt.isNullOrBlank()

    fun isLowStock(globalThresholdPct: Double = 20.0): Boolean {
        if (labelWeight <= 0) return false
        val threshold = lowStockThresholdPct?.takeIf { it in 1..99 }?.toDouble()
            ?: globalThresholdPct
        return (remainingWeight / labelWeight.toDouble()) * 100.0 < threshold
    }

    companion object {
        fun fromNativeMap(map: Map<String, Any?>): FilamentSpool = FilamentSpool(
            id = map["id"].asIntOrNull() ?: -1,
            material = map["material"].asNonBlankString() ?: "Unknown",
            subtype = map["subtype"].asNonBlankString(),
            colorName = map["color_name"].asNonBlankString(),
            rgba = map["rgba"].asNonBlankString(),
            extraColors = map["extra_colors"].asNonBlankString(),
            effectType = map["effect_type"].asNonBlankString(),
            brand = map["brand"].asNonBlankString(),
            labelWeight = map["label_weight"].asIntOrNull() ?: 0,
            weightUsed = map["weight_used"].asDoubleOrNull() ?: 0.0,
            weightUsedBaseline = map["weight_used_baseline"].asDoubleOrNull() ?: 0.0,
            coreWeight = map["core_weight"].asIntOrNull() ?: 250,
            coreWeightCatalogId = map["core_weight_catalog_id"].asIntOrNull(),
            lastScaleWeight = map["last_scale_weight"].asIntOrNull(),
            costPerKg = map["cost_per_kg"].asDoubleOrNull(),
            lowStockThresholdPct = map["low_stock_threshold_pct"].asIntOrNull(),
            storageLocation = map["storage_location"].asNonBlankString(),
            category = map["category"].asNonBlankString(),
            note = map["note"].asNonBlankString(),
            nozzleTempMin = map["nozzle_temp_min"].asIntOrNull(),
            nozzleTempMax = map["nozzle_temp_max"].asIntOrNull(),
            tagUid = map["tag_uid"].asNonBlankString(),
            trayUuid = map["tray_uuid"].asNonBlankString(),
            archivedAt = map["archived_at"].asNonBlankString(),
            lastUsed = map["last_used"].asNonBlankString(),
            createdAt = map["created_at"].asNonBlankString(),
            slicerFilament = map["slicer_filament"].asNonBlankString(),
            slicerFilamentName = map["slicer_filament_name"].asNonBlankString(),
            materialNumber = map["material_number"].asNonBlankString(),
            materialNumberReported = map.containsKey("material_number"),
            lastDriedAt = map["last_dried_at"].asNonBlankString(),
            lastDriedTemp = map["last_dried_temp"].asIntOrNull(),
            lastDriedHours = map["last_dried_hours"].asDoubleOrNull(),
            lastDriedReported = map.containsKey("last_dried_at"),
            dataOrigin = map["data_origin"].asNonBlankString(),
        )

        fun fromNativeJson(obj: JSONObject): FilamentSpool = fromNativeMap(obj.toMap())

        fun fromSpoolmanMap(map: Map<String, Any?>): FilamentSpool {
            val fil = map["filament"].asStringMap().orEmpty()
            val vendor = fil["vendor"].asStringMap()
            return FilamentSpool(
                id = map["id"].asIntOrNull() ?: -1,
                material = map["material"].asNonBlankString()
                    ?: fil["material"].asNonBlankString()
                    ?: map["filament_type"].asNonBlankString()
                    ?: "Unknown",
                subtype = map["subtype"].asNonBlankString(),
                colorName = map["color_name"].asNonBlankString() ?: fil["name"].asNonBlankString(),
                rgba = map["rgba"].asNonBlankString() ?: fil["color_hex"].asNonBlankString(),
                brand = map["brand"].asNonBlankString() ?: vendor?.get("name").asNonBlankString(),
                labelWeight = map["label_weight"].asIntOrNull()
                    ?: map["initial_weight"].asIntOrNull()
                    ?: fil["weight"].asIntOrNull()
                    ?: 0,
                weightUsed = map["weight_used"].asDoubleOrNull()
                    ?: map["used_weight"].asDoubleOrNull()
                    ?: 0.0,
                weightUsedBaseline = map["weight_used_baseline"].asDoubleOrNull() ?: 0.0,
                costPerKg = map["cost_per_kg"].asDoubleOrNull() ?: fil["price"].asDoubleOrNull(),
                lowStockThresholdPct = map["low_stock_threshold_pct"].asIntOrNull(),
                storageLocation = map["storage_location"].asNonBlankString()
                    ?: map["location"].asNonBlankString(),
                category = map["category"].asNonBlankString(),
                note = map["note"].asNonBlankString() ?: map["comment"].asNonBlankString(),
                tagUid = map["tag_uid"].asNonBlankString(),
                trayUuid = map["tray_uuid"].asNonBlankString(),
                archivedAt = map["archived_at"].asNonBlankString()
                    ?: map["archived"].asStringOrNull()?.takeIf { it != "false" },
                lastUsed = map["last_used"].asNonBlankString(),
                createdAt = map["created_at"].asNonBlankString(),
                materialNumber = map["material_number"].asNonBlankString(),
                materialNumberReported = map.containsKey("material_number"),
                lastDriedAt = map["last_dried_at"].asNonBlankString(),
                lastDriedTemp = map["last_dried_temp"].asIntOrNull(),
                lastDriedHours = map["last_dried_hours"].asDoubleOrNull(),
                lastDriedReported = map.containsKey("last_dried_at"),
                dataOrigin = "spoolman",
            )
        }

        fun fromSpoolmanJson(obj: JSONObject): FilamentSpool = fromSpoolmanMap(obj.toMap())
    }
}

/** Alias preserving backend-agnostic interop between native and Spoolman spools. */
typealias SpoolmanSpool = FilamentSpool

/**
 * Create/update request DTO for native and Spoolman spool routes.
 *
 * Normalizes [rgba] to 8 uppercase hex digits without `#` (server returns `422`
 * on `#RRGGBB`). [clears] names native wire keys to explicitly clear:
 * - Native clears with JSON `null`.
 * - Spoolman clears `subtype`, `note`, `slicer_filament`, `slicer_filament_name`
 *   with `""`, clears `storage_location`, `color_name`, `last_dried_at` with
 *   JSON `null`, and drops unsupported clears (`brand`, `cost_per_kg`, etc.).
 */
data class SpoolCreateUpdate(
    val material: String,
    val subtype: String? = null,
    val brand: String? = null,
    val colorName: String? = null,
    val rgba: String? = null,
    val extraColors: String? = null,
    val effectType: String? = null,
    val labelWeight: Int? = null,
    val weightUsed: Double? = null,
    val coreWeight: Int? = null,
    val coreWeightCatalogId: Int? = null,
    val lastScaleWeight: Int? = null,
    val costPerKg: Double? = null,
    val lowStockThresholdPct: Int? = null,
    val storageLocation: String? = null,
    val category: String? = null,
    val nozzleTempMin: Int? = null,
    val nozzleTempMax: Int? = null,
    val slicerFilament: String? = null,
    val slicerFilamentName: String? = null,
    val note: String? = null,
    val materialNumber: String? = null,
    /** Full UTC ISO-8601 instant with trailing `Z`. */
    val lastDriedAtIso: String? = null,
    /** Set only on fresh create (e.g. [OFDB_DATA_ORIGIN]); omit on edit. */
    val dataOrigin: String? = null,
    val clears: Set<String> = emptySet(),
) {
    fun toNativeJson(): JSONObject = JSONObject().apply {
        put("material", material)
        subtype?.let { put("subtype", it) }
        brand?.let { put("brand", it) }
        colorName?.let { put("color_name", it) }
        FilamentMapping.normalizeRgba8(rgba)?.let { put("rgba", it) }
        extraColors?.let { put("extra_colors", it) }
        effectType?.let { put("effect_type", it) }
        labelWeight?.let { put("label_weight", it) }
        weightUsed?.let { put("weight_used", it) }
        coreWeight?.let { put("core_weight", it) }
        coreWeightCatalogId?.let { put("core_weight_catalog_id", it) }
        lastScaleWeight?.let { put("last_scale_weight", it) }
        costPerKg?.let { put("cost_per_kg", it) }
        lowStockThresholdPct?.takeIf { it in 1..99 }?.let { put("low_stock_threshold_pct", it) }
        storageLocation?.let { put("storage_location", it) }
        category?.let { put("category", it) }
        nozzleTempMin?.let { put("nozzle_temp_min", it) }
        nozzleTempMax?.let { put("nozzle_temp_max", it) }
        slicerFilament?.let { put("slicer_filament", it) }
        slicerFilamentName?.let { put("slicer_filament_name", it) }
        note?.let { put("note", it) }
        materialNumber?.let { put("material_number", it) }
        lastDriedAtIso?.let { put("last_dried_at", it) }
        dataOrigin?.let { put("data_origin", it) }
        for (key in clears) put(key, JSONObject.NULL)
    }

    fun toSpoolmanJson(): JSONObject = JSONObject().apply {
        if (material.isNotEmpty()) put("material", material)
        subtype?.let { put("subtype", it) }
        brand?.let { put("brand", it) }
        colorName?.let { put("color_name", it) }
        FilamentMapping.normalizeRgba8(rgba)?.let { put("rgba", it) }
        labelWeight?.let { put("label_weight", it) }
        weightUsed?.let { put("weight_used", it) }
        coreWeight?.let { put("core_weight", it) }
        costPerKg?.let { put("cost_per_kg", it) }
        storageLocation?.let { put("storage_location", it) }
        note?.let { put("note", it) }
        lastDriedAtIso?.let { put("last_dried_at", it) }
        if ("subtype" in clears) put("subtype", "")
        if ("note" in clears) put("note", "")
        if ("storage_location" in clears) put("storage_location", JSONObject.NULL)
        if ("color_name" in clears) put("color_name", JSONObject.NULL)
        if ("slicer_filament" in clears) put("slicer_filament", "")
        if ("slicer_filament_name" in clears) put("slicer_filament_name", "")
        if ("last_dried_at" in clears) put("last_dried_at", JSONObject.NULL)
    }
}

@Serializable
data class SpoolUsageEntry(
    val id: Int,
    /** Do NOT URL-decode: server returns raw print name. */
    val printName: String = "",
    val weightUsed: Double = 0.0,
    val percentUsed: Double? = null,
    val status: String? = null,
    val cost: Double? = null,
    val createdAt: String? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): SpoolUsageEntry = SpoolUsageEntry(
            id = map["id"].asIntOrNull() ?: -1,
            printName = (map["print_name"] as? String).orEmpty(),
            weightUsed = map["weight_used"].asDoubleOrNull() ?: 0.0,
            percentUsed = map["percent_used"].asDoubleOrNull(),
            status = map["status"].asNonBlankString(),
            cost = map["cost"].asDoubleOrNull(),
            createdAt = map["created_at"].asNonBlankString(),
        )
    }
}

@Serializable
data class LinkedSpool(
    val id: Int,
    val remainingWeight: Double? = null,
    val filamentWeight: Double? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): LinkedSpool = LinkedSpool(
            id = map["id"].asIntOrNull() ?: -1,
            remainingWeight = map["remaining_weight"].asDoubleOrNull(),
            filamentWeight = map["filament_weight"].asDoubleOrNull(),
        )
    }
}

@Serializable
data class SpoolAssignment(
    val spoolId: Int,
    val printerId: Int,
    val amsId: Int,
    val trayId: Int,
    val printerName: String? = null,
    val amsLabel: String? = null,
    val printerModel: String? = null,
    val spool: FilamentSpool? = null,
) {
    val isExternalSpool: Boolean get() = isExternalHolder(amsId)

    val isRackExternal: Boolean
        get() = isExternalSpool && trayId >= 0 && (trayId >= 2 || isRackPrinterModel(printerModel))

    val extruder: Int?
        get() = if (isExternalSpool && !isRackExternal) extruderForExternalSide(trayId) else null

    val slotLabel: String
        get() = amsSlotName(amsId, trayId, unit = amsLabel)

    companion object {
        fun fromNativeMap(map: Map<String, Any?>): SpoolAssignment = SpoolAssignment(
            spoolId = map["spool_id"].asIntOrNull() ?: -1,
            printerId = map["printer_id"].asIntOrNull() ?: -1,
            amsId = map["ams_id"].asIntOrNull() ?: -1,
            trayId = map["tray_id"].asIntOrNull() ?: -1,
            printerName = map["printer_name"].asNonBlankString(),
            amsLabel = map["ams_label"].asNonBlankString(),
            printerModel = map["printer_model"].asNonBlankString(),
            spool = map["spool"].asStringMap()?.let(FilamentSpool::fromNativeMap),
        )

        fun fromSpoolmanMap(map: Map<String, Any?>): SpoolAssignment = SpoolAssignment(
            spoolId = map["spoolman_spool_id"].asIntOrNull() ?: -1,
            printerId = map["printer_id"].asIntOrNull() ?: -1,
            amsId = map["ams_id"].asIntOrNull() ?: -1,
            trayId = map["tray_id"].asIntOrNull() ?: -1,
            printerName = map["printer_name"].asNonBlankString(),
            amsLabel = map["ams_label"].asNonBlankString(),
            printerModel = map["printer_model"].asNonBlankString(),
        )
    }
}

/**
 * Spoolman slot-assignment row (`GET /api/v1/spoolman/inventory/slot-assignments/all`).
 * Note: unassigning on Spoolman deletes by [spoolmanSpoolId], not by slot triple.
 */
@Serializable
data class SpoolmanSlotAssignment(
    val spoolmanSpoolId: Int,
    val printerId: Int,
    val amsId: Int,
    val trayId: Int,
    val printerName: String? = null,
    val amsLabel: String? = null,
    val printerModel: String? = null,
) {
    fun toAssignment(): SpoolAssignment = SpoolAssignment(
        spoolId = spoolmanSpoolId,
        printerId = printerId,
        amsId = amsId,
        trayId = trayId,
        printerName = printerName,
        amsLabel = amsLabel,
        printerModel = printerModel,
    )

    companion object {
        fun fromMap(map: Map<String, Any?>): SpoolmanSlotAssignment = SpoolmanSlotAssignment(
            spoolmanSpoolId = map["spoolman_spool_id"].asIntOrNull()
                ?: map["spool_id"].asIntOrNull()
                ?: -1,
            printerId = map["printer_id"].asIntOrNull() ?: -1,
            amsId = map["ams_id"].asIntOrNull() ?: -1,
            trayId = map["tray_id"].asIntOrNull() ?: -1,
            printerName = map["printer_name"].asNonBlankString(),
            amsLabel = map["ams_label"].asNonBlankString(),
            printerModel = map["printer_model"].asNonBlankString(),
        )

        fun fromJson(obj: JSONObject): SpoolmanSlotAssignment = fromMap(obj.toMap())
    }
}

enum class SlotConfigOutcome {
    CONFIGURED,
    WAITS_FOR_SPOOL,
    WAITS_FOR_PRINTER;

    companion object {
        fun fromAssignResponse(map: Map<String, Any?>?): SlotConfigOutcome = when {
            map == null -> CONFIGURED
            map["printer_offline"].asBoolOrNull() == true -> WAITS_FOR_PRINTER
            map["pending_config"].asBoolOrNull() == true -> WAITS_FOR_SPOOL
            else -> CONFIGURED
        }
    }
}

// --- Printbuddy Open Filament Database (/api/v1/open-filament-database/*) ---

@Serializable
data class OfdBrand(
    val id: String,
    val name: String,
    val slug: String,
    val origin: String? = null,
    val materialCount: Int = 0,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): OfdBrand = OfdBrand(
            id = map["id"].asStringOrNull().orEmpty(),
            name = map["name"].asNonBlankString().orEmpty(),
            slug = map["slug"].asNonBlankString().orEmpty(),
            origin = map["origin"].asNonBlankString(),
            materialCount = map["material_count"].asIntOrNull() ?: 0,
        )
    }
}

@Serializable
data class OfdMaterial(
    val id: String,
    val material: String,
    val slug: String,
    val filamentCount: Int = 0,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): OfdMaterial = OfdMaterial(
            id = map["id"].asStringOrNull().orEmpty(),
            material = map["material"].asNonBlankString().orEmpty(),
            slug = map["slug"].asNonBlankString().orEmpty(),
            filamentCount = map["filament_count"].asIntOrNull() ?: 0,
        )
    }
}

@Serializable
data class OfdBrandDetail(
    val id: String? = null,
    val name: String? = null,
    val slug: String,
    val origin: String? = null,
    val website: String? = null,
    val materials: List<OfdMaterial> = emptyList(),
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): OfdBrandDetail = OfdBrandDetail(
            id = map["id"].asStringOrNull(),
            name = map["name"].asNonBlankString(),
            slug = map["slug"].asNonBlankString().orEmpty(),
            origin = map["origin"].asNonBlankString(),
            website = map["website"].asNonBlankString(),
            materials = map["materials"].asList().mapNotNull { it.asStringMap()?.let(OfdMaterial::fromMap) },
        )

        fun fromJson(obj: JSONObject): OfdBrandDetail = fromMap(obj.toMap())
    }
}

/** Filament summary from `/api/v1/open-filament-database/search` or `.../filaments`. */
@Serializable
data class OfdFilament(
    val id: String,
    val name: String,
    val slug: String,
    val variantCount: Int = 0,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): OfdFilament = OfdFilament(
            id = map["id"].asStringOrNull().orEmpty(),
            name = map["name"].asNonBlankString().orEmpty(),
            slug = map["slug"].asNonBlankString().orEmpty(),
            variantCount = map["variant_count"].asIntOrNull() ?: 0,
        )
    }
}

@Serializable
data class OfdVariant(
    val id: String,
    val name: String,
    val slug: String,
    val colorHex: String? = null,
    val sizeCount: Int = 0,
) {
    val rgba: String? get() = FilamentMapping.normalizeRgba8(colorHex)

    companion object {
        fun fromMap(map: Map<String, Any?>): OfdVariant = OfdVariant(
            id = map["id"].asStringOrNull().orEmpty(),
            name = map["name"].asNonBlankString().orEmpty(),
            slug = map["slug"].asNonBlankString().orEmpty(),
            colorHex = map["color_hex"].asNonBlankString(),
            sizeCount = map["size_count"].asIntOrNull() ?: 0,
        )
    }
}

@Serializable
data class OfdSpoolPrefill(
    val brand: String? = null,
    val material: String? = null,
    val subtype: String? = null,
    val colorName: String? = null,
    val rgba: String? = null,
    val extraColors: String? = null,
    val labelWeight: Int? = null,
    val remainingWeight: Double? = null,
    val coreWeight: Int? = null,
    val nozzleTempMin: Int? = null,
    val nozzleTempMax: Int? = null,
    val storageLocation: String? = null,
    val note: String? = null,
    val tagUid: String? = null,
    val slicerFilament: String? = null,
    val slicerFilamentName: String? = null,
    val dataOrigin: String = OFDB_DATA_ORIGIN,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): OfdSpoolPrefill = OfdSpoolPrefill(
            brand = map["brand"].asNonBlankString(),
            material = map["material"].asNonBlankString(),
            subtype = map["subtype"].asNonBlankString(),
            colorName = map["color_name"].asNonBlankString(),
            rgba = map["rgba"].asNonBlankString()?.let(FilamentMapping::normalizeRgba8)
                ?: map["rgba"].asNonBlankString(),
            labelWeight = map["label_weight"].asIntOrNull(),
            nozzleTempMin = map["nozzle_temp_min"].asIntOrNull(),
            nozzleTempMax = map["nozzle_temp_max"].asIntOrNull(),
            slicerFilament = map["slicer_filament"].asNonBlankString(),
            slicerFilamentName = map["slicer_filament_name"].asNonBlankString(),
            dataOrigin = map["data_origin"].asNonBlankString() ?: OFDB_DATA_ORIGIN,
        )

        fun fromJson(obj: JSONObject): OfdSpoolPrefill = fromMap(obj.toMap())
    }
}

@Serializable
data class OfdFilamentDetail(
    val brandSlug: String,
    val material: String,
    val name: String,
    val slug: String,
    val minPrintTemp: Int? = null,
    val maxPrintTemp: Int? = null,
    val variants: List<OfdVariant> = emptyList(),
    val spoolPrefill: OfdSpoolPrefill? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): OfdFilamentDetail = OfdFilamentDetail(
            brandSlug = map["brand_slug"].asNonBlankString().orEmpty(),
            material = map["material"].asNonBlankString().orEmpty(),
            name = map["name"].asNonBlankString().orEmpty(),
            slug = map["slug"].asNonBlankString().orEmpty(),
            minPrintTemp = map["min_print_temperature"].asIntOrNull(),
            maxPrintTemp = map["max_print_temperature"].asIntOrNull(),
            variants = map["variants"].asList().mapNotNull { it.asStringMap()?.let(OfdVariant::fromMap) },
            spoolPrefill = map["spool_prefill"].asStringMap()?.let(OfdSpoolPrefill::fromMap),
        )

        fun fromJson(obj: JSONObject): OfdFilamentDetail = fromMap(obj.toMap())
    }
}

// --- Reference catalogs & presets ---

/** Entry from `GET /api/v1/filament-catalog/`. */
@Serializable
data class FilamentCatalogEntry(
    val id: Int,
    val name: String,
    val type: String,
    val brand: String? = null,
    val colorHex: String? = null,
    val costPerKg: Double? = null,
    val spoolWeightG: Double? = null,
    val printTempMin: Int? = null,
    val printTempMax: Int? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): FilamentCatalogEntry = FilamentCatalogEntry(
            id = map["id"].asIntOrNull() ?: -1,
            name = map["name"].asNonBlankString().orEmpty(),
            type = map["type"].asNonBlankString().orEmpty(),
            brand = map["brand"].asNonBlankString(),
            colorHex = map["color_hex"].asNonBlankString(),
            costPerKg = map["cost_per_kg"].asDoubleOrNull(),
            spoolWeightG = map["spool_weight_g"].asDoubleOrNull(),
            printTempMin = map["print_temp_min"].asIntOrNull(),
            printTempMax = map["print_temp_max"].asIntOrNull(),
        )
    }
}

@Serializable
data class CoreWeightEntry(
    val id: Int,
    val name: String,
    val weight: Int,
    val isDefault: Boolean = false,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): CoreWeightEntry = CoreWeightEntry(
            id = map["id"].asIntOrNull() ?: -1,
            name = map["name"].asNonBlankString() ?: "?",
            weight = map["weight"].asIntOrNull() ?: 0,
            isDefault = map["is_default"].asBoolOrNull() ?: false,
        )
    }
}

@Serializable
data class StorageLocation(
    val id: Int,
    val name: String,
    val spoolCount: Int = 0,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): StorageLocation = StorageLocation(
            id = map["id"].asIntOrNull() ?: -1,
            name = map["name"].asNonBlankString().orEmpty(),
            spoolCount = map["spool_count"].asIntOrNull() ?: 0,
        )
    }
}

@Serializable
data class ColorEntry(
    val id: Int,
    val manufacturer: String = "",
    val colorName: String = "",
    val hexColor: String = "",
    val material: String? = null,
    val isDefault: Boolean = false,
    val extraColors: String? = null,
    val effectType: String? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): ColorEntry = ColorEntry(
            id = map["id"].asIntOrNull() ?: -1,
            manufacturer = map["manufacturer"].asNonBlankString().orEmpty(),
            colorName = map["color_name"].asNonBlankString().orEmpty(),
            hexColor = map["hex_color"].asNonBlankString().orEmpty(),
            material = map["material"].asNonBlankString(),
            isDefault = map["is_default"].asBoolOrNull() ?: false,
            extraColors = map["extra_colors"].asNonBlankString(),
            effectType = map["effect_type"].asNonBlankString(),
        )
    }
}

/** Local filament preset from `GET /api/v1/local-presets/` -> `filament`. */
@Serializable
data class LocalPreset(
    val id: String,
    val name: String,
    val filamentType: String? = null,
    val nozzleTempMin: Int? = null,
    val nozzleTempMax: Int? = null,
    val compatiblePrinters: List<String>? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): LocalPreset {
            val compat = when (val raw = map["compatible_printers"]) {
                is Iterable<*> -> raw.asStringList().takeIf { it.isNotEmpty() }
                is String -> decodePrinterList(raw)
                else -> null
            }
            return LocalPreset(
                id = map["id"].asStringOrNull().orEmpty(),
                name = map["name"].asNonBlankString().orEmpty(),
                filamentType = map["filament_type"].asNonBlankString(),
                nozzleTempMin = map["nozzle_temp_min"].asIntOrNull(),
                nozzleTempMax = map["nozzle_temp_max"].asIntOrNull(),
                compatiblePrinters = compat,
            )
        }

        private fun decodePrinterList(raw: String): List<String>? {
            val arr: JSONArray = parseJsonArrayOrNull(raw) ?: return null
            val out = arr.toList().mapNotNull { it.asNonBlankString() }
            return out.takeIf { it.isNotEmpty() }
        }
    }
}

@Serializable
data class BuiltinFilamentPreset(
    val filamentId: String,
    val name: String,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): BuiltinFilamentPreset = BuiltinFilamentPreset(
            filamentId = map["filament_id"].asStringOrNull().orEmpty(),
            name = map["name"].asNonBlankString().orEmpty(),
        )
    }
}

@Serializable
data class KProfile(
    val slotId: Int,
    val name: String,
    val kValue: String,
    val extruderId: Int = 0,
    val nozzleDiameter: String = "",
    val filamentId: String = "",
    val settingId: String? = null,
    val nozzlePos: Int? = null,
) {
    val k: Double get() = kValue.toDoubleOrNull() ?: 0.0

    companion object {
        fun fromMap(map: Map<String, Any?>): KProfile = KProfile(
            slotId = map["slot_id"].asIntOrNull() ?: 0,
            name = map["name"].asNonBlankString().orEmpty(),
            kValue = map["k_value"].asStringOrNull() ?: "0",
            extruderId = map["extruder_id"].asIntOrNull() ?: 0,
            nozzleDiameter = map["nozzle_diameter"].asStringOrNull().orEmpty(),
            filamentId = map["filament_id"].asStringOrNull().orEmpty(),
            settingId = map["setting_id"].asNonBlankString(),
            nozzlePos = map["nozzle_pos"].asIntOrNull(),
        )
    }
}

@Serializable
data class SlotPreset(
    val amsId: Int,
    val trayId: Int,
    val presetId: String,
    val presetName: String,
    val presetSource: String? = null,
    val trayInfoIdx: String? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): SlotPreset = SlotPreset(
            amsId = map["ams_id"].asIntOrNull() ?: 0,
            trayId = map["tray_id"].asIntOrNull() ?: 0,
            presetId = map["preset_id"].asStringOrNull().orEmpty(),
            presetName = map["preset_name"].asNonBlankString().orEmpty(),
            presetSource = map["preset_source"].asNonBlankString(),
            trayInfoIdx = map["tray_info_idx"].asNonBlankString(),
        )
    }
}

/**
 * Server color-name lookup from `GET /api/v1/inventory/colors/map`.
 * Splits `by_material` keys on `lastIndexOf('|')` because material text itself
 * may contain `|`.
 */
@Serializable
data class ColorNameCatalog(
    val byHex: Map<String, String> = emptyMap(),
    val byMaterial: Map<String, String> = emptyMap(),
) {
    fun nameOf(hex: String?, material: String? = null): String? {
        if (hex.isNullOrBlank()) return null
        val clean = hex.trim().removePrefix("#").lowercase()
        if (clean.length == 8 && clean.endsWith("00")) return null
        if (clean.length < 6) return null
        val key = clean.substring(0, 6)
        val mat = material?.trim()?.lowercase()
        if (!mat.isNullOrEmpty()) {
            byMaterial["$mat|$key"]?.let { return it }
        }
        return byHex[key]
    }

    companion object {
        val EMPTY = ColorNameCatalog()

        fun fromMap(map: Map<String, Any?>): ColorNameCatalog {
            val byHex = LinkedHashMap<String, String>()
            map["colors"].asStringMap()?.forEach { (k, v) ->
                val name = v.asNonBlankString() ?: return@forEach
                val clean = k.trim().removePrefix("#").lowercase()
                if (clean.length >= 6) byHex[clean.substring(0, 6)] = name
            }
            val byMaterial = LinkedHashMap<String, String>()
            map["by_material"].asStringMap()?.forEach { (k, v) ->
                val name = v.asNonBlankString() ?: return@forEach
                val cut = k.lastIndexOf('|')
                if (cut <= 0) return@forEach
                val mat = k.substring(0, cut).trim().lowercase()
                val clean = k.substring(cut + 1).trim().removePrefix("#").lowercase()
                if (mat.isNotEmpty() && clean.length >= 6) {
                    byMaterial["$mat|${clean.substring(0, 6)}"] = name
                }
            }
            return ColorNameCatalog(byHex = byHex, byMaterial = byMaterial)
        }

        fun fromJson(obj: JSONObject): ColorNameCatalog = fromMap(obj.toMap())
    }
}
