package tech.printbuddy.mobile.wear.data

import kotlin.math.roundToInt

internal fun Any?.asIntOrNull(): Int? = when (this) {
    is Int -> this
    is Long -> this.toInt()
    is Number -> this.toInt()
    is String -> this.trim().toIntOrNull()
    else -> null
}

internal fun Any?.asLongOrNull(): Long? = when (this) {
    is Long -> this
    is Int -> this.toLong()
    is Number -> this.toLong()
    is String -> this.trim().toLongOrNull()
    else -> null
}

internal fun Any?.asDoubleOrNull(): Double? = when (this) {
    is Double -> if (this.isNaN() || this.isInfinite()) null else this
    is Number -> this.toDouble()
    is String -> this.trim().toDoubleOrNull()
    else -> null
}

internal fun Any?.asBoolOrNull(): Boolean? = when (this) {
    is Boolean -> this
    is Number -> this.toInt() != 0
    is String -> when (this.trim().lowercase()) {
        "true", "1", "yes" -> true
        "false", "0", "no" -> false
        else -> null
    }
    else -> null
}

internal fun Any?.asNonBlankString(): String? =
    (this as? String)?.trim()?.takeIf { it.isNotEmpty() }

internal fun Any?.asStringMap(): Map<String, Any?>? {
    if (this !is Map<*, *>) return null
    val out = HashMap<String, Any?>(size)
    for ((k, v) in this) {
        if (k != null) out[k.toString()] = v
    }
    return out
}

internal fun Any?.asList(): List<Any?> = when (this) {
    is List<*> -> this
    else -> emptyList()
}

data class Printer(
    val id: Int,
    val name: String,
    val model: String? = null,
    val requirePlateClear: Boolean? = null,
    val provider: String? = null,
    val hasExternalCamera: Boolean = false,
) {
    /** Mirrors `hasCameraOf` in `lib/core/printers/printer_traits.dart`. */
    fun hasCamera(connected: Boolean?): Boolean {
        val norm = provider?.trim()?.lowercase()
        return norm.isNullOrEmpty() ||
            norm == "bambu" ||
            hasExternalCamera ||
            (norm == "elegoo_sdcp" && connected == true)
    }

    companion object {
        fun fromMap(map: Map<String, Any?>): Printer? {
            val id = map["id"].asIntOrNull() ?: return null
            val name = map["name"].asNonBlankString() ?: "#$id"
            // Store only the boolean fact, never `external_camera_url` (may hold user:pass@).
            val extCamera = map["external_camera_enabled"].asBoolOrNull() == true &&
                map["external_camera_url"].asNonBlankString() != null
            return Printer(
                id = id,
                name = name,
                model = map["model"].asNonBlankString(),
                requirePlateClear = map["require_plate_clear"].asBoolOrNull(),
                provider = map["provider"].asNonBlankString()?.lowercase(),
                hasExternalCamera = extCamera,
            )
        }
    }
}

data class HmsError(
    val code: String? = null,
    val message: String? = null,
    val attr: Long? = null,
    val actions: List<String> = emptyList(),
    val jobId: String? = null,
    val fullCode: String? = null,
    val description: String? = null,
) {
    private val codeLong: Long?
        get() {
            val c = code?.trim() ?: return null
            if (c.isEmpty() || '_' in c || '-' in c) return null
            val hex = if (c.startsWith("0x", ignoreCase = true)) c.substring(2) else c
            return hex.toLongOrNull(16)
        }

    val isHmsChannel: Boolean
        get() {
            val full = fullCode
            if (full != null) return full.length == 16
            return (codeLong ?: 0L) > 0xFFFFL
        }

    val ecode: String?
        get() {
            val a = attr ?: return null
            val c = codeLong ?: return null
            val aHex = (a and 0xFFFFFFFFL).toString(16).padStart(8, '0')
            val cHex = (c and 0xFFFFFFFFL).toString(16).padStart(8, '0')
            return (aHex + cHex).uppercase()
        }

    val shortCode: String?
        get() {
            val a = attr ?: return null
            val c = codeLong ?: return null
            val high = (a ushr 16) and 0xFFFFL
            val module = if (high != 0L) high else (((a ushr 8) and 0xFFL) shl 8) or (a and 0xFFL)
            val err = c and 0xFFFFL
            return "${module.toString(16).padStart(4, '0')}_${err.toString(16).padStart(4, '0')}".uppercase()
        }

    val displayCode: String
        get() {
            val full = fullCode
            if (full != null && full.length == 8) {
                return "${full.substring(0, 4)}-${full.substring(4)}".uppercase()
            }
            val e = ecode
            if (e != null && e.length == 16) {
                return "${e.substring(0, 4)}-${e.substring(4, 8)}-${e.substring(8, 12)}-${e.substring(12, 16)}"
            }
            val c = code?.trim()
            if (c.isNullOrEmpty()) return "?"
            return c.replace('_', '-').replace(' ', '-').uppercase()
        }

    companion object {
        fun fromMap(map: Map<String, Any?>): HmsError {
            val rawCode = map["code"]
            val code = when (rawCode) {
                is Number -> "0x${rawCode.toLong().toString(16)}"
                is String -> rawCode.trim().takeIf { it.isNotEmpty() }
                else -> null
            }
            val actions = map["actions"].asList().mapNotNull { it.asNonBlankString() }
            return HmsError(
                code = code,
                message = map["message"].asNonBlankString(),
                attr = map["attr"].asLongOrNull(),
                actions = actions,
                jobId = map["job_id"]?.let {
                    when (it) {
                        is String -> it.trim().takeIf { s -> s.isNotEmpty() }
                        is Number -> it.toString()
                        else -> null
                    }
                },
                fullCode = map["full_code"].asNonBlankString(),
                description = map["description"].asNonBlankString(),
            )
        }
    }
}

data class AmsTray(
    val id: Int? = null,
    val trayColor: String? = null,
    val trayType: String? = null,
    val traySubBrands: String? = null,
    val remain: Int? = null,
    val trayInfoIdx: String? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): AmsTray = AmsTray(
            id = map["id"].asIntOrNull(),
            trayColor = map["tray_color"].asNonBlankString(),
            trayType = map["tray_type"].asNonBlankString(),
            traySubBrands = map["tray_sub_brands"].asNonBlankString(),
            remain = map["remain"].asIntOrNull(),
            trayInfoIdx = map["tray_info_idx"].asNonBlankString(),
        )
    }
}

data class AmsUnit(
    val id: Int? = null,
    val amsType: Int? = null,
    val isAmsHt: Boolean? = null,
    val trays: List<AmsTray> = emptyList(),
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): AmsUnit = AmsUnit(
            id = map["id"].asIntOrNull(),
            amsType = map["ams_type"].asIntOrNull(),
            isAmsHt = map["is_ams_ht"].asBoolOrNull(),
            trays = map["trays"].asList().mapNotNull { it.asStringMap()?.let(AmsTray::fromMap) },
        )
    }
}

data class PrinterStatus(
    val id: Int,
    val name: String? = null,
    val connected: Boolean = false,
    val state: String? = null,
    val currentPrint: String? = null,
    val gcodeFile: String? = null,
    val progress: Double? = null,
    val remainingTime: Int? = null,
    val layerNum: Int? = null,
    val totalLayers: Int? = null,
    val stgCurName: String? = null,
    val awaitingPlateClear: Boolean = false,
    val hmsErrors: List<HmsError> = emptyList(),
    val ams: List<AmsUnit> = emptyList(),
    val vtTray: List<AmsTray> = emptyList(),
    val nozzleTemp: Double? = null,
    val bedTemp: Double? = null,
) {
    val isPrinting: Boolean
        get() = when (state?.uppercase()) {
            "RUNNING", "PREPARE", "PAUSE", "PAUSED" -> true
            else -> false
        }

    val isPaused: Boolean
        get() = when (state?.uppercase()) {
            "PAUSE", "PAUSED" -> true
            else -> false
        }

    val isJobActive: Boolean get() = connected && isPrinting

    val progressPercent: Int get() = (progress ?: 0.0).roundToInt().coerceIn(0, 100)

    val isPreparing: Boolean get() = isPrinting && (progress ?: 0.0) <= 0.0

    val preparingStage: String?
        get() = if (isPreparing) stgCurName?.trim()?.takeIf { it.isNotEmpty() } else null

    val reportsLayers: Boolean
        get() = layerNum != null && totalLayers != null && totalLayers > 0

    /** Earliest finishing printer first; unknown/preparing ETAs sort last. */
    val etaRank: Int
        get() {
            val m = remainingTime ?: return Int.MAX_VALUE
            if (m <= 0) return if (isPreparing) Int.MAX_VALUE - 1 else 0
            return m
        }

    companion object {
        fun fromMap(map: Map<String, Any?>, fallbackId: Int = 0): PrinterStatus {
            val vtRaw = map["vt_tray"]
            val vtList = when (vtRaw) {
                is List<*> -> vtRaw.mapNotNull { it.asStringMap()?.let(AmsTray::fromMap) }
                is Map<*, *> -> listOfNotNull(vtRaw.asStringMap()?.let(AmsTray::fromMap))
                else -> emptyList()
            }
            val temps = map["temperatures"].asStringMap()
            return PrinterStatus(
                id = map["id"].asIntOrNull() ?: fallbackId,
                name = map["name"].asNonBlankString(),
                connected = map["connected"].asBoolOrNull() ?: false,
                state = map["state"].asNonBlankString(),
                currentPrint = map["current_print"].asNonBlankString(),
                gcodeFile = map["gcode_file"].asNonBlankString(),
                progress = map["progress"].asDoubleOrNull(),
                remainingTime = map["remaining_time"].asIntOrNull(),
                layerNum = map["layer_num"].asIntOrNull(),
                totalLayers = map["total_layers"].asIntOrNull(),
                stgCurName = map["stg_cur_name"].asNonBlankString(),
                awaitingPlateClear = map["awaiting_plate_clear"].asBoolOrNull() ?: false,
                hmsErrors = map["hms_errors"].asList()
                    .mapNotNull { it.asStringMap()?.let(HmsError::fromMap) },
                ams = map["ams"].asList()
                    .mapNotNull { it.asStringMap()?.let(AmsUnit::fromMap) },
                vtTray = vtList,
                nozzleTemp = temps?.get("nozzle").asDoubleOrNull(),
                bedTemp = temps?.get("bed").asDoubleOrNull(),
            )
        }
    }
}

data class PrinterWithStatus(
    val printer: Printer,
    val status: PrinterStatus? = null,
)

enum class WearState { OFFLINE, PRINTING, PAUSED, FINISHED, ERROR, IDLE }

fun classifyPrinter(
    status: PrinterStatus?,
    describe: (HmsError) -> String?,
): WearState {
    if (status == null || !status.connected) return WearState.OFFLINE
    if (firstDisplayableHmsError(status, describe) != null) return WearState.ERROR
    return when (status.state?.uppercase()) {
        "RUNNING" -> WearState.PRINTING
        "PAUSE", "PAUSED" -> WearState.PAUSED
        "FINISH", "FINISHED", "FAILED" -> WearState.FINISHED
        else -> WearState.IDLE
    }
}

fun runningByEta(statuses: Iterable<PrinterStatus>): List<PrinterStatus> =
    statuses.filter { it.isPrinting }.sortedBy { it.etaRank }

data class WearFleet(
    val printers: List<PrinterWithStatus>,
    val queuePending: Int? = null,
    val plateGate: Boolean? = null,
    val raw: Map<String, Any?>? = null,
    val stale: Boolean = false,
) {
    fun byId(printerId: Int): PrinterWithStatus? = printers.firstOrNull { it.printer.id == printerId }

    fun withPlateGateCleared(printerId: Int): WearFleet = copy(
        printers = printers.map { item ->
            if (item.printer.id == printerId && item.status != null) {
                item.copy(status = item.status.copy(awaitingPlateClear = false))
            } else {
                item
            }
        },
    )

    companion object {
        fun fromMap(data: Map<String, Any?>?, stale: Boolean = false): WearFleet {
            if (data == null) return WearFleet(emptyList(), stale = stale)
            val queuePending = data["queuePending"].asIntOrNull()
            val plateGate = data["plateGate"].asBoolOrNull()
            val list = data["printers"].asList()
            val out = ArrayList<PrinterWithStatus>(list.size)
            for (entry in list) {
                val row = entry.asStringMap() ?: continue
                val printerMap = row["printer"].asStringMap() ?: continue
                val printer = Printer.fromMap(printerMap) ?: continue
                val status = row["status"].asStringMap()?.let {
                    PrinterStatus.fromMap(it, fallbackId = printer.id)
                }
                out.add(PrinterWithStatus(printer, status))
            }
            return WearFleet(
                printers = out,
                queuePending = queuePending,
                plateGate = plateGate,
                raw = data,
                stale = stale,
            )
        }
    }
}

data class SmartPlug(
    val id: Int,
    val name: String? = null,
    val plugType: String? = null,
    val printerId: Int? = null,
    val enabled: Boolean = true,
    val showOnPrinterCard: Boolean = true,
    val controlsPrinterPower: Boolean = true,
    val lastState: String? = null,
    val haEntityId: String? = null,
) {
    val isMonitorOnly: Boolean get() = plugType == "mqtt"
    val isHaScript: Boolean get() = plugType == "homeassistant" && (haEntityId?.startsWith("script.") == true)
    val canBeSwitched: Boolean get() = !isHaScript && !isMonitorOnly
    val visibleOnCard: Boolean get() = enabled && showOnPrinterCard
    val lastIsOn: Boolean? get() = parseOnOff(lastState)

    companion object {
        fun fromMap(map: Map<String, Any?>): SmartPlug? {
            val id = map["id"].asIntOrNull() ?: return null
            return SmartPlug(
                id = id,
                name = map["name"].asNonBlankString(),
                plugType = map["plug_type"].asNonBlankString(),
                printerId = map["printer_id"].asIntOrNull(),
                enabled = map["enabled"].asBoolOrNull() ?: true,
                showOnPrinterCard = map["show_on_printer_card"].asBoolOrNull() ?: true,
                controlsPrinterPower = map["controls_printer_power"].asBoolOrNull() ?: true,
                lastState = map["last_state"].asNonBlankString(),
                haEntityId = map["ha_entity_id"].asNonBlankString(),
            )
        }

        fun forPrinterCard(plugs: Iterable<SmartPlug>, printerId: Int): SmartPlug? =
            plugs.filter { it.printerId == printerId && it.visibleOnCard }
                .minWithOrNull(
                    compareBy<SmartPlug>(
                        { !it.canBeSwitched },
                        { !it.controlsPrinterPower },
                        { !it.enabled },
                        { !it.showOnPrinterCard },
                        { it.id },
                    ),
                )
    }
}

data class SmartPlugStatus(
    val state: String? = null,
    val reachable: Boolean = true,
    val powerW: Double? = null,
) {
    val isOn: Boolean? get() = parseOnOff(state)
    val effectivePowerW: Double? get() = if (reachable) powerW else null

    companion object {
        fun fromMap(map: Map<String, Any?>): SmartPlugStatus {
            val energy = map["energy"].asStringMap()
            return SmartPlugStatus(
                state = map["state"]?.toString()?.trim()?.takeIf { it.isNotEmpty() },
                reachable = map["reachable"].asBoolOrNull() ?: true,
                powerW = energy?.get("power").asDoubleOrNull(),
            )
        }
    }
}

internal fun parseOnOff(value: String?): Boolean? = when (value?.uppercase()) {
    "ON", "TRUE", "1" -> true
    "OFF", "FALSE", "0" -> false
    else -> null
}

data class SmartPlugReading(val plug: SmartPlug, val status: SmartPlugStatus? = null) {
    companion object {
        fun fromMap(data: Map<String, Any?>?): SmartPlugReading? {
            val plugMap = data?.get("plug").asStringMap() ?: return null
            val plug = SmartPlug.fromMap(plugMap) ?: return null
            val status = data?.get("status").asStringMap()?.let(SmartPlugStatus::fromMap)
            return SmartPlugReading(plug, status)
        }
    }
}

data class WearPlug(val reading: SmartPlugReading, val wanted: Boolean? = null) {
    val isOn: Boolean get() = wanted ?: reading.status?.isOn ?: reading.plug.lastIsOn ?: false
}

/**
 * Live state and options for a Home Assistant `select.*` or `input_select.*`
 * entity configured to appear in a printer's camera viewer.
 * Preserves exact option ordering and casing.
 */
data class HaSelectState(
    val id: Int,
    val name: String,
    val entityId: String,
    val state: String? = null,
    val options: List<String> = emptyList(),
    val reachable: Boolean = false,
) {
    val activeOption: String?
        get() = state?.takeIf { reachable && it in options }

    companion object {
        fun fromMap(map: Map<String, Any?>): HaSelectState? {
            val id = map["id"].asIntOrNull() ?: return null
            val entityId = map["entity_id"].asNonBlankString() ?: return null
            val name = map["name"].asNonBlankString() ?: entityId
            val state = map["state"] as? String
            val options = map["options"].asList().filterIsInstance<String>()
            return HaSelectState(
                id = id,
                name = name,
                entityId = entityId,
                state = state,
                options = options,
                reachable = map["reachable"].asBoolOrNull() ?: false,
            )
        }
    }
}

enum class QueueItemStatusKind {
    PENDING, SCHEDULED, PRINTING, PAUSED, COMPLETED, CANCELLED, FAILED, SKIPPED, UNKNOWN;

    companion object {
        fun fromWire(value: String?): QueueItemStatusKind = when (value?.lowercase()) {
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
    val archiveDeleted: Boolean = false,
    val cleanupLibraryAfterDispatch: Boolean = false,
    val printTimeSeconds: Int? = null,
    val manualStart: Boolean = false,
    val targetModel: String? = null,
    val slicedForModel: String? = null,
    val hasVariants: Boolean = false,
    val amsMapping: List<Int>? = null,
) {
    val statusKind: QueueItemStatusKind get() = QueueItemStatusKind.fromWire(status)

    val isWaiting: Boolean
        get() = statusKind == QueueItemStatusKind.PENDING || statusKind == QueueItemStatusKind.SCHEDULED

    val isCrossModel: Boolean get() = hasVariants

    val hasSource: Boolean get() = archiveId != null || libraryFileId != null

    val canDuplicate: Boolean
        get() = when {
            archiveId != null -> !archiveDeleted
            libraryFileId != null -> !cleanupLibraryAfterDispatch
            else -> false
        }

    val displayName: String
        get() = archiveName?.takeIf { it.isNotBlank() }
            ?: libraryFileName?.takeIf { it.isNotBlank() }
            ?: "#$id"

    companion object {
        fun fromMap(map: Map<String, Any?>): QueueItem? {
            val id = map["id"].asIntOrNull() ?: return null
            val position = map["position"].asIntOrNull() ?: 0
            val status = map["status"].asNonBlankString() ?: "pending"
            val mappingRaw = map["ams_mapping"]
            val mapping = if (mappingRaw is List<*>) {
                mappingRaw.map { it.asIntOrNull() ?: -1 }
            } else null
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
                archiveDeleted = map["archive_deleted"].asBoolOrNull() ?: false,
                cleanupLibraryAfterDispatch = map["cleanup_library_after_dispatch"].asBoolOrNull() ?: false,
                printTimeSeconds = map["print_time_seconds"].asIntOrNull(),
                manualStart = map["manual_start"].asBoolOrNull() ?: false,
                targetModel = map["target_model"].asNonBlankString(),
                slicedForModel = map["sliced_for_model"].asNonBlankString(),
                hasVariants = map["variants"].asList().isNotEmpty(),
                amsMapping = mapping,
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

data class GateBlockedPrinter(val printerId: Int, val name: String, val skipped: Int)

data class GateBlockedModel(val model: String, val waiting: Int)

data class WearQueue(
    val items: List<QueueItem> = emptyList(),
    val startable: Set<Int> = emptySet(),
    val claims: Set<Int> = emptySet(),
    val mayDuplicate: Boolean = false,
    val awaitingReview: Boolean = false,
    val plateGate: Boolean = false,
    val blocked: List<GateBlockedPrinter> = emptyList(),
    val blockedModels: List<GateBlockedModel> = emptyList(),
) {
    val printing: List<QueueItem> get() = items.filter { it.statusKind == QueueItemStatusKind.PRINTING }
    val waiting: List<QueueItem> get() = items.filter { it.statusKind != QueueItemStatusKind.PRINTING }
    fun byId(id: Int): QueueItem? = items.firstOrNull { it.id == id }

    companion object {
        fun fromMap(data: Map<String, Any?>): WearQueue {
            val rawItems = data["items"].asList().mapNotNull { it.asStringMap()?.let(QueueItem::fromMap) }
            val sorted = rawItems.sortedWith(
                compareBy<QueueItem>(
                    { if (it.statusKind == QueueItemStatusKind.PRINTING) 0 else 1 },
                    { it.position },
                    { it.id },
                ),
            )
            val startable = data["startable"].asList().mapNotNull { it.asIntOrNull() }.toSet()
            val claims = data["claims"].asList().mapNotNull { it.asIntOrNull() }.toSet()
            val blocked = data["blocked"].asList().mapNotNull {
                val m = it.asStringMap() ?: return@mapNotNull null
                val pid = m["printerId"].asIntOrNull() ?: return@mapNotNull null
                GateBlockedPrinter(pid, m["name"].asNonBlankString() ?: "#$pid", m["skipped"].asIntOrNull() ?: 0)
            }
            val blockedModels = data["blockedModels"].asList().mapNotNull {
                val m = it.asStringMap() ?: return@mapNotNull null
                val model = m["model"].asNonBlankString() ?: return@mapNotNull null
                GateBlockedModel(model, m["waiting"].asIntOrNull() ?: 0)
            }
            return WearQueue(
                items = sorted,
                startable = startable,
                claims = claims,
                mayDuplicate = data["mayDuplicate"] == true,
                awaitingReview = data["awaitingReview"] == true,
                plateGate = data["plateGate"] == true,
                blocked = blocked,
                blockedModels = blockedModels,
            )
        }
    }
}

data class WearHistory(
    val items: List<QueueItem>,
    val total: Int,
    val removable: Set<Int>,
    val mayClear: Boolean,
) {
    companion object {
        fun fromMap(data: Map<String, Any?>): WearHistory {
            val items = data["items"].asList().mapNotNull { it.asStringMap()?.let(QueueItem::fromMap) }
            val removable = data["removable"].asList().mapNotNull { it.asIntOrNull() }.toSet()
            return WearHistory(
                items = items,
                total = data["total"].asIntOrNull() ?: items.size,
                removable = removable,
                mayClear = data["mayClear"] == true,
            )
        }
    }
}

data class FilamentRequirement(
    val slotId: Int,
    val type: String? = null,
    val color: String? = null,
    val usedInPlate: Boolean = true,
    val trayInfoIdx: String? = null,
    val usedGrams: Double? = null,
)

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
)

enum class FilamentMatch { MATCH, TYPE_ONLY, MISMATCH }

data class FilamentComparison(
    val requirement: FilamentRequirement,
    val loaded: LoadedFilament?,
    val status: FilamentMatch,
    val isManual: Boolean,
)

data class WearMappingData(
    val item: QueueItem?,
    val requirements: List<FilamentRequirement>,
    val status: PrinterStatus?,
    val inventoryGrams: Map<Int, Double>,
    val preferLowest: Boolean,
    val slicerMapping: List<Int>?,
    val filamentNames: Map<String, String>,
    val colorNames: Map<String, String>,
    val colorNamesByMaterial: Map<String, String>,
) {
    companion object {
        fun fromMap(data: Map<String, Any?>): WearMappingData {
            val item = data["item"].asStringMap()?.let(QueueItem::fromMap)
            val reqsBody = data["requirements"].asStringMap()
            val reqs = reqsBody?.get("filaments").asList().mapNotNull { entry ->
                val m = entry.asStringMap() ?: return@mapNotNull null
                FilamentRequirement(
                    slotId = m["slot_id"].asIntOrNull() ?: 0,
                    type = m["type"].asNonBlankString(),
                    color = m["color"].asNonBlankString(),
                    usedInPlate = m["used_in_plate"].asBoolOrNull() ?: true,
                    trayInfoIdx = m["tray_info_idx"].asNonBlankString(),
                    usedGrams = m["used_grams"].asDoubleOrNull(),
                )
            }
            val status = data["status"].asStringMap()?.let { PrinterStatus.fromMap(it) }
            val remainRaw = data["remain"].asStringMap()?.get("inventory_remain_g").asStringMap()
            val grams = buildMap {
                remainRaw?.forEach { (k, v) ->
                    val id = k.toIntOrNull()
                    val g = v.asDoubleOrNull()
                    if (id != null && g != null) put(id, g)
                }
            }
            val slicer = (data["slicerMapping"] as? List<*>)?.map { it.asIntOrNull() ?: -1 }
            val names = buildMap {
                data["filamentNames"].asStringMap()?.forEach { (k, v) ->
                    if (v != null) put(k, v.toString())
                }
            }
            val colorsObj = data["colors"].asStringMap()
            val byHex = buildMap {
                colorsObj?.get("colors").asStringMap()?.forEach { (k, v) ->
                    if (v != null) put(k.lowercase(), v.toString())
                }
            }
            val byMat = buildMap {
                colorsObj?.get("by_material").asStringMap()?.forEach { (k, v) ->
                    if (v != null) put(k.lowercase(), v.toString())
                }
            }
            return WearMappingData(
                item = item,
                requirements = reqs,
                status = status,
                inventoryGrams = grams,
                preferLowest = data["preferLowest"] == true,
                slicerMapping = slicer,
                filamentNames = names,
                colorNames = byHex,
                colorNamesByMaterial = byMat,
            )
        }
    }
}
