package tech.printbuddy.mobile.phone.data.nfc

import tech.printbuddy.mobile.phone.data.model.OfdSpoolPrefill
import tech.printbuddy.mobile.phone.data.model.normalizeTagUid
import java.util.Locale
import kotlin.math.roundToInt

const val OPENPRINTTAG_DATA_ORIGIN = "openprinttag"

/**
 * Decoded filament metadata from an OpenPrintTag NFC spool tag
 * (`application/vnd.openprinttag`), conforming to `prusa3d/OpenPrintTag`.
 */
data class OpenPrintTagData(
    val tagUid: String? = null,
    val instanceUuid: String? = null,
    val gtin: String? = null,
    val materialClass: String? = null,
    val materialType: String? = null,
    val materialName: String? = null,
    val materialAbbreviation: String? = null,
    val brandName: String? = null,
    val nominalWeightGrams: Double? = null,
    val actualWeightGrams: Double? = null,
    val emptyContainerWeightGrams: Double? = null,
    val consumedWeightGrams: Double? = null,
    val primaryColorRgba: String? = null,
    val secondaryColorsRgba: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val density: Double? = null,
    val filamentDiameterMm: Double? = null,
    val minPrintTempC: Int? = null,
    val maxPrintTempC: Int? = null,
    val minBedTempC: Int? = null,
    val maxBedTempC: Int? = null,
    val dryingTempC: Int? = null,
    val dryingTimeMin: Int? = null,
    val transmissionDistance: Double? = null,
    val storageLocation: String? = null,
) {
    /** Actual net weight when present, otherwise nominal net weight (per spec). */
    val fullWeightGrams: Double?
        get() = actualWeightGrams?.takeIf { it > 0.0 } ?: nominalWeightGrams?.takeIf { it > 0.0 }

    /** Remaining filament grams (`full - consumed`, clamped to `>= 0`). */
    val remainingWeightGrams: Double?
        get() {
            val full = fullWeightGrams ?: return null
            val consumed = consumedWeightGrams?.coerceAtLeast(0.0) ?: return full
            return (full - consumed).coerceAtLeast(0.0)
        }

    /** Coarse material identifier suitable for Printbuddy's `material` field. */
    val effectiveMaterial: String
        get() = materialType?.takeIf { it.isNotBlank() }
            ?: materialAbbreviation?.takeIf { it.isNotBlank() }
            ?: materialName?.trim()?.substringBefore(' ')?.takeIf { it.isNotBlank() }
            ?: "PLA"

    /** Display title combining brand and material name (or type). */
    val displayTitle: String
        get() = listOfNotNull(
            brandName?.takeIf { it.isNotBlank() },
            materialName?.takeIf { it.isNotBlank() } ?: effectiveMaterial,
        ).joinToString(" ").ifEmpty { effectiveMaterial }

    /**
     * Best-effort color label extracted from [materialName] by stripping a
     * leading material type token (e.g. `"PLA Galaxy Black"` -> `"Galaxy Black"`).
     */
    val derivedColorName: String?
        get() {
            val raw = materialName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val mat = effectiveMaterial.trim()
            val stripped = if (mat.isNotEmpty() &&
                raw.startsWith("$mat ", ignoreCase = true) &&
                raw.length > mat.length + 1
            ) {
                raw.substring(mat.length + 1).trim()
            } else {
                raw
            }
            return stripped.takeIf { it.isNotEmpty() && !it.equals(mat, ignoreCase = true) }
        }

    /** Prominent finish/property subtype inferred from OpenPrintTag tags. */
    val derivedSubtype: String?
        get() = tags.firstOrNull { it in SUBTYPE_TAGS }

    /** Converts this scanned OpenPrintTag into a pre-fill payload for `SpoolEditSheet`. */
    fun toSpoolPrefill(): OfdSpoolPrefill {
        val labelWeight = fullWeightGrams?.roundToInt()?.takeIf { it > 0 }
        val coreWeight = emptyContainerWeightGrams?.roundToInt()?.takeIf { it >= 0 }
        val remaining = remainingWeightGrams
        val noteParts = ArrayList<String>()
        if (minBedTempC != null || maxBedTempC != null) {
            val bed = when {
                minBedTempC != null && maxBedTempC != null && minBedTempC != maxBedTempC ->
                    "Bed $minBedTempC–$maxBedTempC °C"
                minBedTempC != null -> "Bed $minBedTempC °C"
                else -> "Bed $maxBedTempC °C"
            }
            noteParts.add(bed)
        }
        filamentDiameterMm?.let { noteParts.add(String.format(Locale.US, "%.2f mm", it)) }
        density?.let { noteParts.add(String.format(Locale.US, "%.2f g/cm³", it)) }
        if (dryingTempC != null) {
            val timePart = dryingTimeMin?.let { mins ->
                if (mins >= 60 && mins % 60 == 0) " (${mins / 60}h)" else " (${mins}m)"
            }.orEmpty()
            noteParts.add("Dry ${dryingTempC} °C$timePart")
        }
        if (tags.isNotEmpty()) {
            noteParts.add(tags.take(4).joinToString(", "))
        }
        gtin?.let { noteParts.add("GTIN $it") }

        val effectiveRgba = primaryColorRgba ?: secondaryColorsRgba.firstOrNull()
        val remainingExtraColors = if (primaryColorRgba != null) {
            secondaryColorsRgba
        } else {
            secondaryColorsRgba.drop(1)
        }
        val extraColors = remainingExtraColors.takeIf { it.isNotEmpty() }?.joinToString(",")
        return OfdSpoolPrefill(
            brand = brandName,
            material = effectiveMaterial,
            subtype = derivedSubtype,
            colorName = derivedColorName,
            rgba = effectiveRgba,
            extraColors = extraColors,
            labelWeight = labelWeight,
            remainingWeight = remaining,
            coreWeight = coreWeight,
            nozzleTempMin = minPrintTempC,
            nozzleTempMax = maxPrintTempC,
            storageLocation = storageLocation,
            note = noteParts.takeIf { it.isNotEmpty() }?.joinToString(" · "),
            tagUid = tagUid?.takeIf { it.isNotBlank() },
            dataOrigin = OPENPRINTTAG_DATA_ORIGIN,
        )
    }

    companion object {
        private val SUBTYPE_TAGS = setOf(
            "Matte",
            "Silk",
            "Glitter",
            "Translucent",
            "Transparent",
            "Pearlescent",
            "Iridescent",
            "Glow in the dark",
            "High speed",
            "High temperature",
            "Coextruded",
            "Recycled",
        )
    }
}

/**
 * Pure-Kotlin parser for OpenPrintTag NFC payloads, NDEF messages, and raw
 * ISO 15693 (NFC Forum Type 5) tag memory dumps.
 */
object OpenPrintTagParser {
    const val MIME_TYPE = "application/vnd.openprinttag"
    private const val MAX_REGION_BYTES = 512

    // Meta section keys (data/meta_fields.yaml)
    private const val META_MAIN_OFFSET = 0
    private const val META_MAIN_SIZE = 1
    private const val META_AUX_OFFSET = 2
    private const val META_AUX_SIZE = 3

    // Main section keys (data/main_fields.yaml)
    private const val MAIN_INSTANCE_UUID = 0
    private const val MAIN_GTIN = 4
    private const val MAIN_MATERIAL_CLASS = 8
    private const val MAIN_MATERIAL_TYPE = 9
    private const val MAIN_MATERIAL_NAME = 10
    private const val MAIN_BRAND_NAME = 11
    private const val MAIN_NOMINAL_WEIGHT = 16
    private const val MAIN_ACTUAL_WEIGHT = 17
    private const val MAIN_EMPTY_CONTAINER_WEIGHT = 18
    private const val MAIN_PRIMARY_COLOR = 19
    private const val MAIN_SECONDARY_COLOR_0 = 20
    private const val MAIN_SECONDARY_COLOR_4 = 24
    private const val MAIN_TRANSMISSION_DISTANCE = 27
    private const val MAIN_TAGS = 28
    private const val MAIN_DENSITY = 29
    private const val MAIN_FILAMENT_DIAMETER = 30
    private const val MAIN_MIN_PRINT_TEMP = 34
    private const val MAIN_MAX_PRINT_TEMP = 35
    private const val MAIN_MIN_BED_TEMP = 37
    private const val MAIN_MAX_BED_TEMP = 38
    private const val MAIN_MATERIAL_ABBREVIATION = 52
    private const val MAIN_DRYING_TEMP = 57
    private const val MAIN_DRYING_TIME = 58

    // Aux section keys (data/aux_fields.yaml)
    private const val AUX_CONSUMED_WEIGHT = 0
    private const val AUX_STORAGE_LOCATION = 4

    // data/material_class_enum.yaml
    private val MATERIAL_CLASSES = mapOf(
        0 to "FFF",
        1 to "SLA",
    )

    // data/material_type_enum.yaml
    private val MATERIAL_TYPES = mapOf(
        0 to "PLA",
        1 to "PETG",
        2 to "TPU",
        3 to "ABS",
        4 to "ASA",
        5 to "PC",
        6 to "PCTG",
        7 to "PP",
        8 to "PA6",
        9 to "PA11",
        10 to "PA12",
        11 to "PA66",
        12 to "CPE",
        13 to "TPE",
        14 to "HIPS",
        15 to "PHA",
        16 to "PET",
        17 to "PEI",
        18 to "PBT",
        19 to "PVB",
        20 to "PVA",
        21 to "PEKK",
        22 to "PEEK",
        23 to "BVOH",
        24 to "TPC",
        25 to "PPS",
        26 to "PPSU",
        27 to "PVC",
        28 to "PEBA",
        29 to "PVDF",
        30 to "PPA",
        31 to "PCL",
        32 to "PES",
        33 to "PMMA",
        34 to "POM",
        35 to "PPE",
        36 to "PS",
        37 to "PSU",
        38 to "TPI",
        39 to "SBS",
        40 to "OBC",
        41 to "EVA",
        42 to "PA612",
    )

    // data/tags_enum.yaml
    private val TAG_NAMES = mapOf(
        0 to "Filtration recommended",
        1 to "Biocompatible",
        2 to "Antibacterial",
        3 to "Air filtering",
        4 to "Abrasive",
        5 to "Foaming",
        6 to "Self-extinguishing",
        7 to "Paramagnetic",
        8 to "Radiation shielding",
        9 to "High temperature",
        10 to "ESD safe",
        11 to "Conductive",
        12 to "Blend",
        13 to "Water soluble",
        14 to "IPA soluble",
        15 to "Limonene soluble",
        16 to "Matte",
        17 to "Silk",
        19 to "Translucent",
        20 to "Transparent",
        21 to "Iridescent",
        22 to "Pearlescent",
        23 to "Glitter",
        24 to "Glow in the dark",
        25 to "Neon",
        26 to "UV color change",
        27 to "Temp color change",
        28 to "Gradual color change",
        29 to "Coextruded",
        30 to "Carbon",
        31 to "Carbon fiber",
        32 to "Carbon nanotubes",
        33 to "Glass",
        34 to "Glass fiber",
        35 to "Kevlar",
        36 to "Stone",
        37 to "Magnetite",
        38 to "Organic",
        39 to "Cork",
        40 to "Wax",
        41 to "Wood",
        42 to "Bamboo",
        43 to "Pine",
        44 to "Ceramic",
        45 to "Boron carbide",
        46 to "Metal",
        47 to "Bronze",
        48 to "Iron",
        49 to "Steel",
        50 to "Silver",
        51 to "Copper",
        52 to "Aluminium",
        53 to "Brass",
        54 to "Tungsten",
        55 to "Wood-like",
        56 to "Metal-like",
        57 to "Marble-like",
        58 to "Stone-like",
        59 to "Lithophane",
        60 to "Recycled",
        61 to "Home compostable",
        62 to "Industrially compostable",
        63 to "Bio-based",
        64 to "Low outgassing",
        65 to "Unpigmented",
        66 to "Algae",
        67 to "Castable",
        68 to "PTFE",
        69 to "Limited edition",
        70 to "EMI shielding",
        71 to "High speed",
        72 to "Graphene",
        73 to "UV resistant",
        74 to "Acetone soluble",
    )

    /**
     * Converts Android `Tag.id` bytes to canonical uppercase hex.
     *
     * Android returns ISO 15693 (`NfcV`) tag IDs in LSB-first transmission order
     * (so the `0xE0` manufacturer-prefix MSB lands at index 7). Per OpenPrintTag
     * spec §3.2.1, canonical NFC-V UIDs are MSB-first (`E0...`), so 8-byte NfcV
     * IDs ending in `0xE0` are reversed.
     */
    fun normalizeNfcUidBytes(id: ByteArray?, isNfcV: Boolean): String? {
        if (id == null || id.isEmpty()) return null
        val ordered = if (isNfcV && id.size == 8 && id[7] == 0xE0.toByte()) {
            id.reversedArray()
        } else {
            id
        }
        val sb = StringBuilder(ordered.size * 2)
        for (b in ordered) {
            val v = b.toInt() and 0xFF
            sb.append(HEX_CHARS[v ushr 4])
            sb.append(HEX_CHARS[v and 0x0F])
        }
        return normalizeTagUid(sb.toString()).takeIf { it.isNotEmpty() }
    }

    /**
     * Parses a raw NFC Forum Type 5 (ISO 15693) memory image starting at block 0
     * (Capability Container + TLVs + NDEF message + OpenPrintTag payload).
     */
    fun parseType5TagMemory(memory: ByteArray, tagUidHex: String? = null): OpenPrintTagData? {
        val ndefBytes = extractNdefMessageFromType5(memory) ?: return null
        val payload = extractPayloadFromNdefMessage(ndefBytes) ?: return null
        return parseNdefPayload(payload, tagUidHex = tagUidHex)
    }

    /**
     * Returns the Type 5 Capability Container length in bytes (`4` or `8`), or
     * `null` if [memory] does not start with a valid NFC Forum Type 5 CC.
     *
     * Per NFC Forum Type 5 Tag spec, magic `0xE1` always uses a 4-byte CC, while
     * `0xE2` indicates extended addressing support and uses byte 2 (`MLEN == 0`)
     * to distinguish an 8-byte CC from a 4-byte CC (`MLEN != 0`).
     */
    fun type5CapabilityContainerLength(memory: ByteArray): Int? {
        if (memory.size < 4) return null
        val ccMagic = memory[0].toInt() and 0xFF
        val mlenByte = memory[2].toInt() and 0xFF
        return when (ccMagic) {
            0xE1 -> 4
            0xE2 -> if (mlenByte == 0) 8 else 4
            else -> null
        }
    }

    /** Extracts the NDEF Message TLV (`0x03`) value bytes from a Type 5 tag memory image. */
    fun extractNdefMessageFromType5(memory: ByteArray): ByteArray? {
        val tlvStart = type5CapabilityContainerLength(memory) ?: return null
        if (memory.size < tlvStart + 2) return null
        var pos = tlvStart
        while (pos < memory.size) {
            val tag = memory[pos++].toInt() and 0xFF
            when (tag) {
                0x00 -> continue // NULL TLV (1 byte)
                0xFE -> return null // Terminator TLV
            }
            if (pos >= memory.size) return null
            val firstLen = memory[pos++].toInt() and 0xFF
            val len = if (firstLen == 0xFF) {
                if (pos + 2 > memory.size) return null
                val hi = memory[pos++].toInt() and 0xFF
                val lo = memory[pos++].toInt() and 0xFF
                (hi shl 8) or lo
            } else {
                firstLen
            }
            if (pos + len > memory.size) return null
            if (tag == 0x03) {
                return memory.copyOfRange(pos, pos + len)
            }
            pos += len
        }
        return null
    }

    /**
     * Scans a raw NDEF message byte stream and returns the payload of the first
     * non-chunked `TNF_MIME_MEDIA` record with MIME type `application/vnd.openprinttag`.
     */
    fun extractPayloadFromNdefMessage(ndefBytes: ByteArray): ByteArray? {
        var pos = 0
        while (pos < ndefBytes.size) {
            val flags = ndefBytes[pos++].toInt() and 0xFF
            val me = (flags and 0x40) != 0
            val cf = (flags and 0x20) != 0
            val sr = (flags and 0x10) != 0
            val il = (flags and 0x08) != 0
            val tnf = flags and 0x07

            if (pos >= ndefBytes.size) return null
            val typeLen = ndefBytes[pos++].toInt() and 0xFF

            val payloadLen = if (sr) {
                if (pos >= ndefBytes.size) return null
                ndefBytes[pos++].toInt() and 0xFF
            } else {
                if (pos + 4 > ndefBytes.size) return null
                val b0 = ndefBytes[pos++].toInt() and 0xFF
                val b1 = ndefBytes[pos++].toInt() and 0xFF
                val b2 = ndefBytes[pos++].toInt() and 0xFF
                val b3 = ndefBytes[pos++].toInt() and 0xFF
                val full = (b0.toLong() shl 24) or (b1.toLong() shl 16) or (b2.toLong() shl 8) or b3.toLong()
                if (full < 0L || full > ndefBytes.size - pos) return null
                full.toInt()
            }

            val idLen = if (il) {
                if (pos >= ndefBytes.size) return null
                ndefBytes[pos++].toInt() and 0xFF
            } else {
                0
            }

            if (pos + typeLen + idLen + payloadLen > ndefBytes.size) return null
            val typeBytes = ndefBytes.copyOfRange(pos, pos + typeLen)
            pos += typeLen + idLen
            val payloadStart = pos
            pos += payloadLen

            if (tnf == 0x02 && !cf) {
                val typeStr = String(typeBytes, Charsets.US_ASCII)
                if (typeStr.equals(MIME_TYPE, ignoreCase = true)) {
                    return ndefBytes.copyOfRange(payloadStart, payloadStart + payloadLen)
                }
            }
            if (me) break
        }
        return null
    }

    /**
     * Parses the raw payload bytes of an `application/vnd.openprinttag` NDEF
     * record into [OpenPrintTagData], or returns `null` if the payload is not a
     * valid OpenPrintTag CBOR structure.
     */
    fun parseNdefPayload(payload: ByteArray, tagUidHex: String? = null): OpenPrintTagData? {
        if (payload.isEmpty()) return null
        val metaDecoded = try {
            CborDecoder.decodeOne(payload, offset = 0, limit = payload.size)
        } catch (_: CborFormatException) {
            return null
        }
        val metaMap = metaDecoded.value.asMapOrNull() ?: return null

        val mainOffset = metaMap.getIntKey(META_MAIN_OFFSET)?.asIntOrNull() ?: metaDecoded.nextOffset
        val mainSizeExplicit = metaMap.getIntKey(META_MAIN_SIZE)?.asIntOrNull()
        val auxOffset = metaMap.getIntKey(META_AUX_OFFSET)?.asIntOrNull()
        val auxSizeExplicit = metaMap.getIntKey(META_AUX_SIZE)?.asIntOrNull()

        if (mainOffset < 0 || mainOffset >= payload.size) return null

        val regionStops = listOfNotNull(mainOffset, auxOffset, payload.size)
            .filter { it in 0..payload.size }
            .distinct()
            .sorted()

        fun resolveRegionEnd(offset: Int, explicitSize: Int?): Int {
            val rawSize = explicitSize ?: (regionStops.firstOrNull { it > offset }?.minus(offset) ?: 0)
            val clamped = rawSize.coerceAtLeast(0).coerceAtMost(MAX_REGION_BYTES)
            return (offset + clamped).coerceAtMost(payload.size)
        }

        val mainEnd = resolveRegionEnd(mainOffset, mainSizeExplicit)
        if (mainEnd <= mainOffset) return null

        val mainMap = try {
            CborDecoder.decodeOne(payload, offset = mainOffset, limit = mainEnd).value.asMapOrNull()
        } catch (_: CborFormatException) {
            null
        } ?: return null

        // Auxiliary section is optional and writable; corrupt aux must not prevent reading main.
        val auxMap = if (auxOffset != null && auxOffset in 0 until payload.size) {
            val auxEnd = resolveRegionEnd(auxOffset, auxSizeExplicit)
            if (auxEnd > auxOffset) {
                try {
                    CborDecoder.decodeOne(payload, offset = auxOffset, limit = auxEnd).value.asMapOrNull()
                } catch (_: CborFormatException) {
                    null
                }
            } else {
                null
            }
        } else {
            null
        }

        val materialClass = mainMap.getIntKey(MAIN_MATERIAL_CLASS)?.asIntOrNull()
            ?.let { MATERIAL_CLASSES[it] }
        val materialType = mainMap.getIntKey(MAIN_MATERIAL_TYPE)?.asIntOrNull()
            ?.let { MATERIAL_TYPES[it] }
        val materialName = mainMap.getIntKey(MAIN_MATERIAL_NAME)?.asTextOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        val materialAbbreviation = mainMap.getIntKey(MAIN_MATERIAL_ABBREVIATION)?.asTextOrNull()?.trim()
            ?.takeIf { it.isNotEmpty() }
        val brandName = mainMap.getIntKey(MAIN_BRAND_NAME)?.asTextOrNull()?.trim()?.takeIf { it.isNotEmpty() }

        val primaryColor = decodeColorRgba(mainMap.getIntKey(MAIN_PRIMARY_COLOR)?.asBytesOrNull())
        val secondaryColors = (MAIN_SECONDARY_COLOR_0..MAIN_SECONDARY_COLOR_4).mapNotNull { key ->
            decodeColorRgba(mainMap.getIntKey(key)?.asBytesOrNull())
        }

        val tags = mainMap.getIntKey(MAIN_TAGS)?.asArrayOrNull()
            ?.mapNotNull { it.asIntOrNull()?.let { id -> TAG_NAMES[id] } }
            ?.distinct()
            .orEmpty()

        val gtin = when (val raw = mainMap.getIntKey(MAIN_GTIN)) {
            is CborValue.IntValue -> raw.value.takeIf { it > 0L }?.toString()
            is CborValue.TextValue -> raw.text.trim().takeIf { it.isNotEmpty() }
            else -> null
        }

        val instanceUuid = decodeUuid(mainMap.getIntKey(MAIN_INSTANCE_UUID)?.asBytesOrNull())

        val normalizedUid = tagUidHex?.let(::normalizeTagUid)?.takeIf { it.isNotEmpty() }
        val data = OpenPrintTagData(
            tagUid = normalizedUid,
            instanceUuid = instanceUuid,
            gtin = gtin,
            materialClass = materialClass,
            materialType = materialType,
            materialName = materialName,
            materialAbbreviation = materialAbbreviation,
            brandName = brandName,
            nominalWeightGrams = mainMap.getIntKey(MAIN_NOMINAL_WEIGHT)?.asDoubleOrNull()?.takeIf { it > 0.0 },
            actualWeightGrams = mainMap.getIntKey(MAIN_ACTUAL_WEIGHT)?.asDoubleOrNull()?.takeIf { it > 0.0 },
            emptyContainerWeightGrams = mainMap.getIntKey(MAIN_EMPTY_CONTAINER_WEIGHT)?.asDoubleOrNull()
                ?.takeIf { it >= 0.0 },
            consumedWeightGrams = auxMap?.getIntKey(AUX_CONSUMED_WEIGHT)?.asDoubleOrNull()?.takeIf { it >= 0.0 },
            primaryColorRgba = primaryColor,
            secondaryColorsRgba = secondaryColors,
            tags = tags,
            density = mainMap.getIntKey(MAIN_DENSITY)?.asDoubleOrNull()?.takeIf { it > 0.0 },
            filamentDiameterMm = mainMap.getIntKey(MAIN_FILAMENT_DIAMETER)?.asDoubleOrNull()?.takeIf { it > 0.0 },
            minPrintTempC = mainMap.getIntKey(MAIN_MIN_PRINT_TEMP)?.asIntOrNull()?.takeIf { it in 0..600 },
            maxPrintTempC = mainMap.getIntKey(MAIN_MAX_PRINT_TEMP)?.asIntOrNull()?.takeIf { it in 0..600 },
            minBedTempC = mainMap.getIntKey(MAIN_MIN_BED_TEMP)?.asIntOrNull()?.takeIf { it in 0..300 },
            maxBedTempC = mainMap.getIntKey(MAIN_MAX_BED_TEMP)?.asIntOrNull()?.takeIf { it in 0..300 },
            dryingTempC = mainMap.getIntKey(MAIN_DRYING_TEMP)?.asIntOrNull()?.takeIf { it in 0..300 },
            dryingTimeMin = mainMap.getIntKey(MAIN_DRYING_TIME)?.asIntOrNull()?.takeIf { it > 0 },
            transmissionDistance = mainMap.getIntKey(MAIN_TRANSMISSION_DISTANCE)?.asDoubleOrNull()
                ?.takeIf { it > 0.0 },
            storageLocation = auxMap?.getIntKey(AUX_STORAGE_LOCATION)?.asTextOrNull()?.trim()
                ?.takeIf { it.isNotEmpty() },
        )

        val hasAnyFilamentField = data.materialClass != null ||
            data.materialType != null ||
            data.materialName != null ||
            data.brandName != null ||
            data.primaryColorRgba != null ||
            data.fullWeightGrams != null
        return if (hasAnyFilamentField) data else null
    }

    private fun decodeColorRgba(bytes: ByteArray?): String? {
        if (bytes == null || (bytes.size != 3 && bytes.size != 4)) return null
        val sb = StringBuilder(8)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(HEX_CHARS[v ushr 4])
            sb.append(HEX_CHARS[v and 0x0F])
        }
        if (bytes.size == 3) sb.append("FF")
        return sb.toString()
    }

    private fun decodeUuid(bytes: ByteArray?): String? {
        if (bytes == null || bytes.size != 16) return null
        val sb = StringBuilder(36)
        for (i in 0 until 16) {
            if (i == 4 || i == 6 || i == 8 || i == 10) sb.append('-')
            val v = bytes[i].toInt() and 0xFF
            sb.append(HEX_LOWER[v ushr 4])
            sb.append(HEX_LOWER[v and 0x0F])
        }
        return sb.toString()
    }

    private const val HEX_CHARS = "0123456789ABCDEF"
    private const val HEX_LOWER = "0123456789abcdef"
}
