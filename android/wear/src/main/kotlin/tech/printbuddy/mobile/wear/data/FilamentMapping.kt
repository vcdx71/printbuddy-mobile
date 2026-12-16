package tech.printbuddy.mobile.wear.data

import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * AMS slot addressing, filament matching, and printer G-code compatibility
 * matching `lib/core/ams/slot_addressing.dart`, `filament_mapping.dart`, and
 * `lib/core/printers/gcode_compat.dart`.
 */
object FilamentMapping {
    private const val AMS_TYPE_N3S = 4 // AMS-HT
    private const val AMS_TYPE_LITE_MIXED = 5
    private const val AMS_TYPE_ZMULTI_A = 6 // AMS 3H
    private const val AMS_TYPE_ZMULTI_B = 7 // AMS 3P
    private const val EXTERNAL_BASE = 254

    private val COMPAT_FAMILIES = listOf(
        setOf("X1", "X1C", "X1E", "P1P", "P1S"),
    )

    private val MODEL_CODES = mapOf(
        "BL-P001" to "X1C",
        "BL-P002" to "X1",
        "C11" to "P1P",
        "C12" to "P1S",
        "C13" to "X1E",
        "N1" to "A1MINI",
        "N2S" to "A1",
        "O1D" to "H2D",
        "O1S" to "H2S",
        "O1C2" to "H2C",
        "N7" to "P2S",
    )

    private val BRAND_PREFIX = Regex("^bambu\\s+lab\\s+", RegexOption.IGNORE_CASE)

    fun globalTrayId(amsId: Int, trayId: Int, amsType: Int? = null, isHt: Boolean = false): Int {
        if (amsId == 254 || amsId == 255) return EXTERNAL_BASE + trayId
        if (amsType == AMS_TYPE_N3S || isHt && amsId >= 128) return amsId
        if (amsType == AMS_TYPE_LITE_MIXED) return 24 + trayId
        if (amsType == AMS_TYPE_ZMULTI_A) return 28 + trayId
        if (amsType == AMS_TYPE_ZMULTI_B) return 37 + trayId
        return amsId * 4 + trayId
    }

    fun slotLabel(f: LoadedFilament): String {
        if (f.isExternal) {
            return when (f.globalTrayId) {
                254 -> "Ext-L"
                255 -> "Ext-R"
                else -> "Ext-${f.globalTrayId}"
            }
        }
        if (f.isHt) {
            val idx = if (f.amsId >= 128) f.amsId - 128 else f.amsId
            return "HT-${'A' + idx}"
        }
        val letter = 'A' + (f.amsId % 26)
        return "$letter${f.trayId + 1}"
    }

    fun buildLoadedFilaments(status: PrinterStatus?): List<LoadedFilament> {
        if (status == null) return emptyList()
        val out = ArrayList<LoadedFilament>()
        status.ams.forEachIndexed { uIndex, unit ->
            val amsId = unit.id ?: uIndex
            val isHt = unit.isAmsHt == true || unit.trays.size == 1
            unit.trays.forEachIndexed { tIndex, tray ->
                val type = tray.trayType?.trim() ?: return@forEachIndexed
                if (type.isEmpty()) return@forEachIndexed
                val trayId = tray.id ?: tIndex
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
                    ),
                )
            }
        }
        status.vtTray.forEach { ext ->
            val type = ext.trayType?.trim() ?: return@forEach
            if (type.isEmpty()) return@forEach
            val id = ext.id ?: EXTERNAL_BASE
            out.add(
                LoadedFilament(
                    type = type,
                    color = normalizeHex(ext.trayColor),
                    amsId = id,
                    trayId = 0,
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
                val match = matchKind(req, manualPick)
                return@map FilamentComparison(req, manualPick, match, isManual = true)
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

    fun normalizeHex(raw: String?): String {
        val clean = raw?.trim()?.removePrefix("#") ?: return ""
        if (clean.length < 6) return ""
        val rgb = clean.substring(0, 6).uppercase()
        return if (rgb.all { it in '0'..'9' || it in 'A'..'F' }) "#$rgb" else ""
    }

    fun colorsEqual(a: String?, b: String?): Boolean {
        val na = normalizeHex(a)
        val nb = normalizeHex(b)
        return na.isNotEmpty() && na == nb
    }

    fun colorName(data: WearMappingData, hex: String?, material: String? = null): String {
        val norm = normalizeHex(hex).removePrefix("#").lowercase()
        if (norm.isEmpty()) return "—"
        if (!material.isNullOrBlank()) {
            data.colorNamesByMaterial["${material.lowercase()}|$norm"]?.let { return it }
        }
        return data.colorNames[norm] ?: "#${norm.uppercase()}"
    }

    fun colorArgbOrNull(raw: String?): Long? {
        val norm = normalizeHex(raw).removePrefix("#")
        if (norm.length != 6) return null
        val rgb = norm.toLongOrNull(16) ?: return null
        return 0xFF000000L or rgb
    }

    private fun normalizeModel(model: String): String {
        val bare = model.replace(BRAND_PREFIX, "").trim()
        val upper = bare.uppercase().replace(" ", "")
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

    fun formatPercent(progress: Double?): Int = max(0, ((progress ?: 0.0) + 0.5).toInt()).coerceAtMost(100)
}
