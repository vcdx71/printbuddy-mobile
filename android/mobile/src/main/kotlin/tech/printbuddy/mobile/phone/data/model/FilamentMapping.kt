package tech.printbuddy.mobile.phone.data.model

import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/** Server `ams_type` values (`DevAmsType`). */
object AmsType {
    const val AMS = 1
    const val AMS_LITE = 2
    const val N3F = 3 // AMS 2 Pro
    const val N3S = 4 // AMS-HT
    const val AMS_LITE_MIXED = 5 // A2L AMS Lite
    const val ZMULTI_A = 6 // AMS 3H (9 slots)
    const val ZMULTI_B = 7 // AMS 3P (7 slots)
}

const val EXTERNAL_HOLDER_UNIT = 255
const val EXTERNAL_TRAY_ID_BASE = 254
const val RACK_EXTERNAL_FIRST = 247
const val AMS_HT_UNIT_BASE = 128
const val AMS_LITE_UNIT = 6
const val AMS_3H_UNIT = 32
const val AMS_3P_UNIT = 33
const val AMS_3H_TRAY_IN_HOTEND = 27
const val MAX_RACK_SLOT_COUNT = 9

fun isAmsHtId(amsId: Int): Boolean = amsId in AMS_HT_UNIT_BASE..135

fun isRackAms(amsType: Int): Boolean = amsType == AmsType.ZMULTI_A || amsType == AmsType.ZMULTI_B

fun rackSlotCount(amsType: Int): Int = when (amsType) {
    AmsType.ZMULTI_A -> MAX_RACK_SLOT_COUNT
    AmsType.ZMULTI_B -> 7
    else -> 0
}

fun isExternalHolder(amsId: Int): Boolean = amsId >= EXTERNAL_TRAY_ID_BASE

fun isExternalTray(global: Int?, rack: Boolean = false): Boolean {
    if (global == EXTERNAL_TRAY_ID_BASE || global == EXTERNAL_TRAY_ID_BASE + 1) return true
    return rack && global != null && global in RACK_EXTERNAL_FIRST until 256
}

/** Hotend (0..8) fed by a rack printer's external input [global] (255 -> 0). */
fun externalHotend(global: Int): Int = 255 - global

/** Local tray index for an external input: 254 -> 0, 255 -> 1, 247..253 -> 2..8. */
fun externalSlotIndex(global: Int): Int =
    if (global == EXTERNAL_TRAY_ID_BASE || global == EXTERNAL_TRAY_ID_BASE + 1) {
        global - EXTERNAL_TRAY_ID_BASE
    } else {
        global - RACK_EXTERNAL_FIRST + 2
    }

/** Inverse of [externalSlotIndex]. */
fun externalTrayId(slotIndex: Int): Int =
    if (slotIndex == 0 || slotIndex == 1) {
        EXTERNAL_TRAY_ID_BASE + slotIndex
    } else {
        RACK_EXTERNAL_FIRST + slotIndex - 2
    }

/** Holder side (0 = Ext-L, 1 = Ext-R) for a global tray id. */
fun externalSideOf(global: Int?): Int? {
    val side = if (global == null) null else global - EXTERNAL_TRAY_ID_BASE
    return if (side == 0 || side == 1) side else null
}

/**
 * Extruder fed by a dual-nozzle external holder side:
 * Ext-L (side 0, global 254) -> extruder 1 (left);
 * Ext-R (side 1, global 255) -> extruder 0 (right).
 */
fun extruderForExternalSide(side: Int?): Int? =
    if (side == 0 || side == 1) 1 - side else null

fun rackExternalLabel(global: Int): String = "Ext-${externalHotend(global) + 1}"

fun unitAmsType(amsId: Int, explicit: Int? = null): Int {
    if (isAmsHtId(amsId)) return AmsType.N3S
    if (explicit != null && explicit in 1..AmsType.ZMULTI_B) return explicit
    if (amsId >= AMS_HT_UNIT_BASE) return AmsType.N3S
    if (amsId == AMS_3H_UNIT) return AmsType.ZMULTI_A
    if (amsId == AMS_3P_UNIT) return AmsType.ZMULTI_B
    return AmsType.AMS
}

fun amsUnitName(amsId: Int, amsType: Int? = null): String {
    if (amsId == AMS_LITE_UNIT) return "AMS Lite"
    return when (unitAmsType(amsId, amsType)) {
        AmsType.ZMULTI_A -> "AMS 3H"
        AmsType.ZMULTI_B -> "AMS 3P"
        else -> {
            val ht = amsId >= AMS_HT_UNIT_BASE
            val idx = ((if (ht) amsId - AMS_HT_UNIT_BASE else amsId).coerceAtLeast(0)) % 26
            val letter = 'A' + idx
            if (ht) "HT-$letter" else "AMS-$letter"
        }
    }
}

fun amsSlotName(amsId: Int, trayId: Int, unit: String? = null, amsType: Int? = null): String {
    val unitName = unit?.trim()?.takeIf { it.isNotEmpty() } ?: amsUnitName(amsId, amsType)
    return if (amsId >= AMS_HT_UNIT_BASE) unitName else "$unitName · ${trayId + 1}"
}

fun formatSlotLabel(
    amsId: Int,
    trayId: Int,
    isHt: Boolean,
    amsType: Int? = null,
): String {
    if (!isHt) {
        when (unitAmsType(amsId, amsType)) {
            AmsType.ZMULTI_A -> return "3H-${trayId + 1}"
            AmsType.ZMULTI_B -> return "3P-${trayId + 1}"
        }
    }
    val idx = ((if (amsId >= AMS_HT_UNIT_BASE) amsId - AMS_HT_UNIT_BASE else amsId).coerceAtLeast(0)) % 26
    val letter = 'A' + idx
    return if (isHt) "HT-$letter" else "$letter${trayId + 1}"
}

/**
 * 32-bit FNV-1a fallback spool tag for non-RFID spools in Spoolman's `extra.tag`,
 * matching `spoolman_tracking.py::get_fallback_spool_tag_for_slot`.
 */
fun fallbackSpoolTag(serial: String?, amsId: Int, trayId: Int): String? {
    val input = serial?.trim()?.uppercase().orEmpty()
    if (input.isEmpty()) return null
    var hash = 0x811c9dc5L
    for (ch in input) {
        hash = ((hash xor ch.code.toLong()) * 0x01000193L) and 0xffffffffL
    }
    val hHex = hash.toString(16).uppercase().padStart(8, '0')
    val aHex = (amsId and 0xffff).toString(16).uppercase().padStart(4, '0')
    val tHex = (trayId and 0xffff).toString(16).uppercase().padStart(4, '0')
    return "$hHex$aHex$tHex"
}

/**
 * AMS/HT/Lite/3H/3P/External slot addressing, filament matching, printer G-code
 * compatibility, and color helpers ported from `:wear`'s `FilamentMapping` and
 * `lib/core/ams/slot_addressing.dart`.
 */
object FilamentMapping {
    private val COMPAT_FAMILIES = listOf(
        setOf("X1", "X1C", "X1E", "P1P", "P1S"),
    )

    private val MODEL_CODES = mapOf(
        "BL-P001" to "X1C",
        "BL-P002" to "X1",
        "BL-P003" to "X1E",
        "X1CARBON" to "X1C",
        "C11" to "P1P",
        "C12" to "P1S",
        "C13" to "X1E",
        "N1" to "A1MINI",
        "A12" to "A1MINI",
        "A04" to "A1MINI",
        "A1M" to "A1MINI",
        "N2S" to "A1",
        "A11" to "A1",
        "N9" to "A2L",
        "O1D" to "H2D",
        "O1E" to "H2DPRO",
        "O2D" to "H2DPRO",
        "O1S" to "H2S",
        "O1C" to "H2C",
        "O1C2" to "H2C",
        "N6" to "X2D",
        "N7" to "P2S",
        "N10" to "H3C",
        "N11" to "P3C",
    )

    private val BRAND_PREFIX = Regex("^bambu\\s+lab\\s+", RegexOption.IGNORE_CASE)

    fun globalTrayId(
        amsId: Int,
        trayId: Int,
        amsType: Int? = null,
        isHt: Boolean = false,
    ): Int {
        if (isExternalHolder(amsId)) return externalTrayId(trayId)
        val kind = if (isHt && amsId >= AMS_HT_UNIT_BASE) AmsType.N3S else unitAmsType(amsId, amsType)
        return when (kind) {
            AmsType.N3S -> amsId
            AmsType.AMS_LITE_MIXED -> 24 + trayId
            AmsType.ZMULTI_A -> 28 + trayId
            AmsType.ZMULTI_B -> 37 + trayId
            else -> amsId * 4 + trayId
        }
    }

    fun slotLabel(f: LoadedFilament, isRackPrinter: Boolean = false): String {
        if (f.isExternal) {
            if (isRackPrinter && f.globalTrayId in RACK_EXTERNAL_FIRST..255) {
                return rackExternalLabel(f.globalTrayId)
            }
            return when (f.globalTrayId) {
                EXTERNAL_TRAY_ID_BASE -> "Ext-L"
                EXTERNAL_TRAY_ID_BASE + 1 -> "Ext-R"
                else -> if (f.globalTrayId in RACK_EXTERNAL_FIRST until EXTERNAL_TRAY_ID_BASE) {
                    rackExternalLabel(f.globalTrayId)
                } else {
                    "Ext-${f.globalTrayId}"
                }
            }
        }
        return formatSlotLabel(f.amsId, f.trayId, isHt = f.isHt, amsType = f.amsType)
    }

    fun buildLoadedFilaments(status: PrinterStatus?): List<LoadedFilament> {
        if (status == null) return emptyList()
        val out = ArrayList<LoadedFilament>()
        status.ams.forEachIndexed { uIndex, unit ->
            val amsId = unit.id ?: uIndex
            val resolvedType = unitAmsType(amsId, unit.amsType)
            val isHt = unit.isAmsHt == true || resolvedType == AmsType.N3S || unit.trays.size == 1
            val trayIds = unit.trays.map { it.id }
            val distinctIds = trayIds.toSet()
            val usableIds = null !in distinctIds && distinctIds.size == trayIds.size
            unit.trays.forEachIndexed { tIndex, tray ->
                val type = tray.trayType?.trim() ?: return@forEachIndexed
                if (type.isEmpty()) return@forEachIndexed
                val trayId = if (usableIds) tray.id ?: tIndex else tIndex
                out.add(
                    LoadedFilament(
                        type = type,
                        color = normalizeHex(tray.trayColor),
                        amsId = amsId,
                        trayId = trayId,
                        isHt = isHt,
                        isExternal = false,
                        globalTrayId = globalTrayId(amsId, trayId, unit.amsType, isHt),
                        trayInfoIdx = tray.trayInfoIdx.orEmpty(),
                        traySubBrands = tray.traySubBrands.orEmpty(),
                        remain = tray.remain ?: -1,
                        amsType = unit.amsType,
                    ),
                )
            }
        }
        status.vtTray.forEach { ext ->
            val type = ext.trayType?.trim() ?: return@forEach
            if (type.isEmpty()) return@forEach
            val id = ext.id ?: EXTERNAL_TRAY_ID_BASE
            out.add(
                LoadedFilament(
                    type = type,
                    color = normalizeHex(ext.trayColor),
                    amsId = EXTERNAL_HOLDER_UNIT,
                    trayId = externalSlotIndex(id),
                    isHt = false,
                    isExternal = true,
                    globalTrayId = id,
                    trayInfoIdx = ext.trayInfoIdx.orEmpty(),
                    traySubBrands = ext.traySubBrands.orEmpty(),
                    remain = ext.remain ?: -1,
                ),
            )
        }
        return out
    }

    fun manualPicksFrom(mapping: List<Int>?): MutableMap<Int, Int> {
        val out = LinkedHashMap<Int, Int>()
        mapping?.forEachIndexed { i, global ->
            if (global != -1) out[i + 1] = global
        }
        return out
    }

    fun compare(
        requirements: List<FilamentRequirement>,
        loaded: List<LoadedFilament>,
        manual: Map<Int, Int>,
        inventoryGrams: Map<Int, Double>,
        preferLowest: Boolean,
    ): List<FilamentComparison> {
        val active = requirements.filter { it.usedInPlate }
        val byGlobal = loaded.associateBy { it.globalTrayId }
        return active.map { req ->
            val manualId = manual[req.slotId]
            val manualPick = if (manualId != null) byGlobal[manualId] else null
            if (manualPick != null) {
                return@map FilamentComparison(
                    requirement = req,
                    loaded = manualPick,
                    status = matchKind(req, manualPick),
                    isManual = true,
                )
            }
            val eligible = loaded.filter { !it.blocked }
            val sameType = eligible.filter { it.type.equals(req.type, ignoreCase = true) }
            val wantedRgb = parseRgb(req.color)
            val exact = sameType.filter { colorsEqual(it.color, req.color) }
            val pick = when {
                exact.isNotEmpty() -> pickBest(exact, inventoryGrams, preferLowest)
                sameType.isNotEmpty() -> {
                    if (wantedRgb != null) {
                        sameType.minWithOrNull(
                            compareBy<LoadedFilament>(
                                { colorDistance(parseRgb(it.color), wantedRgb) },
                                { remainingRank(it, inventoryGrams, preferLowest) },
                            ),
                        )
                    } else {
                        pickBest(sameType, inventoryGrams, preferLowest)
                    }
                }
                else -> null
            }
            val status = when {
                pick == null -> FilamentMatch.MISMATCH
                colorsEqual(pick.color, req.color) -> FilamentMatch.MATCH
                else -> FilamentMatch.TYPE_ONLY
            }
            FilamentComparison(req, pick, status, isManual = false)
        }
    }

    fun buildAmsMapping(comparisons: List<FilamentComparison>): List<Int>? {
        if (comparisons.isEmpty()) return null
        val maxSlot = comparisons.maxOfOrNull { it.requirement.slotId } ?: 0
        if (maxSlot <= 0) return null
        val out = MutableList(maxSlot) { -1 }
        for (c in comparisons) {
            if (c.requirement.slotId > 0) {
                out[c.requirement.slotId - 1] = c.loaded?.globalTrayId ?: -1
            }
        }
        return out
    }

    fun isGcodeCompatible(slicedFor: String?, printerModel: String?): Boolean {
        val aRaw = slicedFor?.trim()
        val bRaw = printerModel?.trim()
        if (aRaw.isNullOrEmpty() || bRaw.isNullOrEmpty()) return true
        val a = normalizeModel(aRaw)
        val b = normalizeModel(bRaw)
        return a == b || COMPAT_FAMILIES.any { a in it && b in it }
    }

    /** Normalizes `#RRGGBB`, `RRGGBB`, or `RRGGBBAA` to `#RRGGBB` (or `""`). */
    fun normalizeHex(raw: String?): String {
        val clean = raw?.trim()?.removePrefix("#") ?: return ""
        if (clean.length < 6) return ""
        val rgb = clean.substring(0, 6).uppercase()
        return if (rgb.all { it in '0'..'9' || it in 'A'..'F' }) "#$rgb" else ""
    }

    /** Normalizes hex color to 8 uppercase hex digits `RRGGBBAA` (no `#`), or `null`. */
    fun normalizeRgba8(raw: String?): String? {
        val clean = raw?.trim()?.removePrefix("#") ?: return null
        if (clean.length == 6 && clean.all(::isHexDigit)) return "${clean.uppercase()}FF"
        if (clean.length == 8 && clean.all(::isHexDigit)) return clean.uppercase()
        return null
    }

    fun colorsEqual(a: String?, b: String?): Boolean {
        val na = normalizeHex(a)
        val nb = normalizeHex(b)
        return na.isNotEmpty() && na == nb
    }

    fun colorName(data: QueueMappingData, hex: String?, material: String? = null): String {
        val norm = normalizeHex(hex).removePrefix("#").lowercase()
        if (norm.isEmpty()) return "—"
        if (!material.isNullOrBlank()) {
            data.colorNamesByMaterial["${material.trim().lowercase()}|$norm"]?.let { return it }
        }
        return data.colorNames[norm] ?: "#${norm.uppercase()}"
    }

    fun colorArgbOrNull(raw: String?): Long? {
        val norm = normalizeHex(raw).removePrefix("#")
        if (norm.length != 6) return null
        val rgb = norm.toLongOrNull(16) ?: return null
        return 0xFF000000L or rgb
    }

    fun formatPercent(progress: Double?): Int =
        max(0, ((progress ?: 0.0) + 0.5).toInt()).coerceAtMost(100)

    private fun isHexDigit(c: Char): Boolean =
        c in '0'..'9' || c in 'A'..'F' || c in 'a'..'f'

    private fun normalizeModel(model: String): String {
        val bare = model.replace(BRAND_PREFIX, "").trim()
        val upper = bare.uppercase().replace(" ", "").replace("-", "").replace("_", "")
        return MODEL_CODES[bare.uppercase()] ?: MODEL_CODES[upper] ?: upper
    }

    private fun matchKind(req: FilamentRequirement, f: LoadedFilament): FilamentMatch = when {
        !f.type.equals(req.type, ignoreCase = true) -> FilamentMatch.MISMATCH
        colorsEqual(f.color, req.color) -> FilamentMatch.MATCH
        else -> FilamentMatch.TYPE_ONLY
    }

    private fun pickBest(
        candidates: List<LoadedFilament>,
        inventoryGrams: Map<Int, Double>,
        preferLowest: Boolean,
    ): LoadedFilament = candidates.minBy { remainingRank(it, inventoryGrams, preferLowest) }

    private fun remainingRank(
        f: LoadedFilament,
        inventoryGrams: Map<Int, Double>,
        preferLowest: Boolean,
    ): Double {
        if (!preferLowest) return f.globalTrayId.toDouble()
        val g = inventoryGrams[f.globalTrayId]
        return when {
            g != null -> g
            f.remain >= 0 -> 10_000.0 + f.remain
            else -> Double.MAX_VALUE
        }
    }

    private fun parseRgb(hex: String?): Triple<Int, Int, Int>? {
        val clean = normalizeHex(hex).removePrefix("#")
        if (clean.length != 6) return null
        val r = clean.substring(0, 2).toIntOrNull(16) ?: return null
        val g = clean.substring(2, 4).toIntOrNull(16) ?: return null
        val b = clean.substring(4, 6).toIntOrNull(16) ?: return null
        return Triple(r, g, b)
    }

    private fun colorDistance(a: Triple<Int, Int, Int>?, b: Triple<Int, Int, Int>): Double {
        if (a == null) return Double.MAX_VALUE
        val dr = (a.first - b.first).toDouble()
        val dg = (a.second - b.second).toDouble()
        val db = (a.third - b.third).toDouble()
        return sqrt(dr.pow(2) + dg.pow(2) + db.pow(2))
    }
}
