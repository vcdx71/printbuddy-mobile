package tech.printbuddy.mobile.phone.data.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * Open printer provider registry matching Printbuddy's `provider` wire values.
 * Absent/blank reads as [BAMBU]; unknown strings are preserved trimmed and
 * lowercased so future providers never crash and offer only measured controls.
 */
@Serializable(with = PrinterProviderSerializer::class)
class PrinterProvider private constructor(
    val id: String,
    val known: Boolean,
) {
    val isBambu: Boolean get() = id == BAMBU.id

    val isMoonraker: Boolean
        get() = id == KLIPPER.id || id == MAINSAIL.id || id == FLUIDD.id

    override fun equals(other: Any?): Boolean = other is PrinterProvider && other.id == id

    override fun hashCode(): Int = id.hashCode()

    override fun toString(): String = "PrinterProvider($id)"

    companion object {
        val BAMBU = PrinterProvider("bambu", known = true)
        val KLIPPER = PrinterProvider("klipper", known = true)
        val MAINSAIL = PrinterProvider("mainsail", known = true)
        val FLUIDD = PrinterProvider("fluidd", known = true)
        val OCTOPRINT = PrinterProvider("octoprint", known = true)
        val PRUSALINK = PrinterProvider("prusalink", known = true)
        val PRUSACONNECT = PrinterProvider("prusaconnect", known = true)
        val ELEGOO_SDCP = PrinterProvider("elegoo_sdcp", known = true)

        val REGISTRY: List<PrinterProvider> = listOf(
            BAMBU,
            KLIPPER,
            MAINSAIL,
            FLUIDD,
            OCTOPRINT,
            PRUSALINK,
            PRUSACONNECT,
            ELEGOO_SDCP,
        )

        fun fromWire(raw: Any?): PrinterProvider {
            val str = raw as? String ?: return BAMBU
            val normalized = str.trim().lowercase()
            if (normalized.isEmpty()) return BAMBU
            return REGISTRY.firstOrNull { it.id == normalized }
                ?: PrinterProvider(normalized, known = false)
        }
    }
}

object PrinterProviderSerializer : KSerializer<PrinterProvider> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor(
        "tech.printbuddy.mobile.phone.data.model.PrinterProvider",
        PrimitiveKind.STRING,
    )

    override fun serialize(encoder: Encoder, value: PrinterProvider) {
        encoder.encodeString(value.id)
    }

    override fun deserialize(decoder: Decoder): PrinterProvider =
        PrinterProvider.fromWire(decoder.decodeString())
}

private val URL_SCHEME_PREFIX = Regex("^[A-Za-z][A-Za-z0-9+.\\-]*://")
private val URL_PATH_BOUNDARY = Regex("[/?#]")

/**
 * Returns `host[:port]` of [url] without scheme, embedded `user:pass@` login
 * (up to the last `@` before the first `/`, `?`, or `#`), or path.
 */
fun addressOfUrl(url: String?): String? {
    var rest = url?.trim().orEmpty()
    if (rest.isEmpty()) return null
    rest = URL_SCHEME_PREFIX.replaceFirst(rest, "")
    val end = URL_PATH_BOUNDARY.find(rest)?.range?.first
    if (end != null) rest = rest.substring(0, end)
    val at = rest.lastIndexOf('@')
    if (at >= 0) rest = rest.substring(at + 1)
    return rest.takeIf { it.isNotEmpty() }
}

/** Reads a single string key from a JSON-encoded `provider_options` blob. */
fun providerOption(raw: String?, key: String): String? {
    val obj = parseJsonObjectOrNull(raw) ?: return null
    if (obj.isNull(key)) return null
    return (obj.opt(key) as? String)?.trim()?.takeIf { it.isNotEmpty() }
}

/**
 * Returns [raw] with [key] updated to [value] (or removed when blank), leaving
 * every other key intact. Returns `null` if [raw] is non-blank invalid JSON.
 */
fun withProviderOption(raw: String?, key: String, value: String?): String? {
    val obj = if (raw.isNullOrBlank()) JSONObject() else parseJsonObjectOrNull(raw) ?: return null
    val text = value?.trim().orEmpty()
    if (text.isEmpty()) {
        obj.remove(key)
    } else {
        obj.put(key, text)
    }
    return obj.toString()
}

/**
 * Printer configuration from `GET /api/v1/printers/`.
 *
 * Security: `access_code`, `auth_token`, raw `api_url`, and `external_camera_url`
 * are intentionally NEVER modeled, cached, or logged here. Only
 * [hasExternalCamera] and the login-stripped [apiUrlDisplay] are retained.
 */
@Serializable
data class Printer(
    val id: Int,
    val name: String,
    val serialNumber: String? = null,
    val ipAddress: String? = null,
    val model: String? = null,
    val provider: PrinterProvider = PrinterProvider.BAMBU,
    val enabled: Boolean = true,
    val active: Boolean = true,
    val autoArchive: Boolean? = null,
    val requirePlateClear: Boolean? = null,
    val noCloud: Boolean? = null,
    val hasExternalCamera: Boolean = false,
    val hasCustomImage: Boolean = false,
    val customImageFilename: String? = null,
    val apiUrlDisplay: String? = null,
    val notes: String? = null,
    val powerWatts: Double? = null,
    val printHoursOffset: Double? = null,
    val nozzleCount: Int? = null,
    val providerOptions: String? = null,
    val wearCostPerHour: Double? = null,
    val location: String? = null,
    val plateDetectionEnabled: Boolean? = null,
    val servedKeys: Set<String> = emptySet(),
) {
    fun hasCamera(connected: Boolean?): Boolean =
        hasCameraOf(provider, hasExternalCamera, connected)

    fun traits(status: PrinterStatus? = null): PrinterTraits = PrinterTraits.of(this, status)

    companion object {
        const val KEY_WEAR_COST_PER_HOUR = "wear_cost_per_hour"
        const val KEY_REQUIRE_PLATE_CLEAR = "require_plate_clear"
        const val KEY_POWER_WATTS = "power_watts"
        const val KEY_CUSTOM_IMAGE_FILENAME = "custom_image_filename"

        fun fromMap(map: Map<String, Any?>): Printer? {
            val id = map["id"].asIntOrNull() ?: return null
            val name = map["name"].asNonBlankString() ?: "#$id"
            val isActive = map["is_active"].asBoolOrNull() ?: true
            val enabled = map["enabled"].asBoolOrNull() ?: isActive
            val extCam = map["external_camera_enabled"].asBoolOrNull() == true &&
                map["external_camera_url"].asNonBlankString() != null
            val customImage = map["custom_image_filename"].asNonBlankString()
            return Printer(
                id = id,
                name = name,
                serialNumber = map["serial_number"].asNonBlankString(),
                ipAddress = map["ip_address"].asNonBlankString(),
                model = map["model"].asNonBlankString(),
                provider = PrinterProvider.fromWire(map["provider"]),
                enabled = enabled,
                active = isActive,
                autoArchive = map["auto_archive"].asBoolOrNull(),
                requirePlateClear = map["require_plate_clear"].asBoolOrNull(),
                noCloud = map["no_cloud"].asBoolOrNull(),
                hasExternalCamera = extCam,
                hasCustomImage = customImage != null,
                customImageFilename = customImage,
                apiUrlDisplay = addressOfUrl(map["api_url"].asNonBlankString()),
                notes = map["notes"].asNonBlankString(),
                powerWatts = map["power_watts"].asDoubleOrNull(),
                printHoursOffset = map["print_hours_offset"].asDoubleOrNull(),
                nozzleCount = map["nozzle_count"].asIntOrNull(),
                providerOptions = map["provider_options"].asNonBlankString(),
                wearCostPerHour = map["wear_cost_per_hour"].asDoubleOrNull(),
                location = map["location"].asNonBlankString(),
                plateDetectionEnabled = map["plate_detection_enabled"].asBoolOrNull(),
                servedKeys = map.keys
                    .filterNot { it in SECRET_RESPONSE_KEYS }
                    .toSet(),
            )
        }

        fun fromJson(obj: JSONObject): Printer? = fromMap(obj.toMap())

        private val SECRET_RESPONSE_KEYS = setOf(
            "access_code",
            "auth_token",
            "external_camera_url",
        )
    }
}

/**
 * Write-only request DTO for `POST /api/v1/printers/` and
 * `PATCH /api/v1/printers/{id}`. Secret fields ([accessCode], [authToken],
 * [externalCameraUrl], [apiUrl]) exist strictly on this outbound DTO and are
 * redacted in [toString].
 */
data class PrinterCreateUpdate(
    val name: String? = null,
    val ipAddress: String? = null,
    val serialNumber: String? = null,
    val accessCode: String? = null,
    val model: String? = null,
    val provider: PrinterProvider? = null,
    val apiUrl: String? = null,
    val clearApiUrl: Boolean = false,
    val authToken: String? = null,
    val providerOptions: String? = null,
    val autoArchive: Boolean? = null,
    val isActive: Boolean? = null,
    val requirePlateClear: Boolean? = null,
    val noCloud: Boolean? = null,
    val powerWatts: Double? = null,
    val wearCostPerHour: Double? = null,
    val printHoursOffset: Double? = null,
    val notes: String? = null,
    val externalCameraUrl: String? = null,
    val externalCameraEnabled: Boolean? = null,
    val servedKeys: Set<String> = emptySet(),
) {
    fun toCreateJson(): JSONObject {
        val resolvedProvider = provider ?: PrinterProvider.BAMBU
        return JSONObject().apply {
            name?.let { put("name", it) }
            val ip = ipAddress?.trim().orEmpty()
            if (ip.isNotEmpty() || resolvedProvider.isBambu) {
                put("ip_address", ip)
            }
            put("auto_archive", autoArchive ?: true)
            if (resolvedProvider.isBambu) {
                put("serial_number", serialNumber?.trim().orEmpty())
                put("access_code", accessCode.orEmpty())
            } else {
                put("provider", resolvedProvider.id)
            }
            apiUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { put("api_url", it) }
            authToken?.trim()?.takeIf { it.isNotEmpty() }?.let { put("auth_token", authToken) }
            providerOptions?.trim()?.takeIf { it.isNotEmpty() }?.let { put("provider_options", it) }
            powerWatts?.let { put("power_watts", it) }
            model?.takeIf { it.isNotEmpty() }?.let { put("model", it) }
            notes?.takeIf { it.isNotEmpty() }?.let { put("notes", it) }
            noCloud?.let { put("no_cloud", it) }
            externalCameraEnabled?.let { put("external_camera_enabled", it) }
            externalCameraUrl?.trim()?.takeIf { it.isNotEmpty() }?.let {
                put("external_camera_url", it)
            }
        }
    }

    fun toUpdateJson(): JSONObject = JSONObject().apply {
        name?.let { put("name", it) }
        ipAddress?.let { put("ip_address", it) }
        autoArchive?.let { put("auto_archive", it) }
        isActive?.let { put("is_active", it) }
        model?.let { put("model", it.ifEmpty { JSONObject.NULL }) }
        accessCode?.takeIf { it.isNotEmpty() }?.let { put("access_code", it) }
        if (clearApiUrl) {
            put("api_url", JSONObject.NULL)
        } else {
            apiUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { put("api_url", it) }
        }
        authToken?.trim()?.takeIf { it.isNotEmpty() }?.let { put("auth_token", authToken) }
        providerOptions?.trim()?.takeIf { it.isNotEmpty() }?.let { put("provider_options", it) }
        if (Printer.KEY_POWER_WATTS in servedKeys) {
            put(Printer.KEY_POWER_WATTS, powerWatts ?: JSONObject.NULL)
        } else if (powerWatts != null) {
            put(Printer.KEY_POWER_WATTS, powerWatts)
        }
        if (Printer.KEY_WEAR_COST_PER_HOUR in servedKeys) {
            put(
                Printer.KEY_WEAR_COST_PER_HOUR,
                wearCostPerHour?.takeIf { it > 0.0 } ?: JSONObject.NULL,
            )
        } else if (wearCostPerHour != null) {
            put(Printer.KEY_WEAR_COST_PER_HOUR, wearCostPerHour.takeIf { it > 0.0 } ?: JSONObject.NULL)
        }
        if (Printer.KEY_REQUIRE_PLATE_CLEAR in servedKeys) {
            put(Printer.KEY_REQUIRE_PLATE_CLEAR, requirePlateClear ?: JSONObject.NULL)
        } else if (requirePlateClear != null) {
            put(Printer.KEY_REQUIRE_PLATE_CLEAR, requirePlateClear)
        }
        noCloud?.let { put("no_cloud", it) }
        printHoursOffset?.let { put("print_hours_offset", it) }
        notes?.let { put("notes", it) }
        externalCameraEnabled?.let { put("external_camera_enabled", it) }
        externalCameraUrl?.trim()?.takeIf { it.isNotEmpty() }?.let {
            put("external_camera_url", it)
        }
    }

    override fun toString(): String =
        "PrinterCreateUpdate(name=$name, provider=${provider?.id}, " +
            "hasAccessCode=${!accessCode.isNullOrEmpty()}, hasAuthToken=${!authToken.isNullOrBlank()}, " +
            "hasApiUrl=${!apiUrl.isNullOrBlank()}, hasExternalCameraUrl=${!externalCameraUrl.isNullOrBlank()})"
}

internal data class BambuModelSpec(
    val name: String,
    val codes: List<String> = emptyList(),
    val aliases: List<String> = emptyList(),
    val airduct: Boolean = false,
    val dualNozzle: Boolean = false,
    val bedSlinger: Boolean = false,
    val rackAms: Int? = null,
)

internal object BambuModelRegistry {
    private val NON_ALNUM = Regex("[\\s\\-_]")

    private val specs = listOf(
        BambuModelSpec("X1", codes = listOf("BL-P002")),
        BambuModelSpec("X1C", codes = listOf("BL-P001"), aliases = listOf("X1 Carbon")),
        BambuModelSpec("X1E", codes = listOf("C13", "BL-P003")),
        BambuModelSpec("P1P", codes = listOf("C11")),
        BambuModelSpec("P1S", codes = listOf("C12")),
        BambuModelSpec("P2S", codes = listOf("N7"), airduct = true),
        BambuModelSpec("P3C", codes = listOf("N11"), airduct = true, rackAms = AmsType.ZMULTI_B),
        BambuModelSpec("A1", codes = listOf("N2S", "A11"), bedSlinger = true),
        BambuModelSpec("A1 Mini", codes = listOf("N1", "A12", "A04"), aliases = listOf("A1M"), bedSlinger = true),
        BambuModelSpec("A2L", codes = listOf("N9"), bedSlinger = true),
        BambuModelSpec("H2D", codes = listOf("O1D"), airduct = true, dualNozzle = true),
        BambuModelSpec("H2D Pro", codes = listOf("O1E", "O2D"), airduct = true, dualNozzle = true),
        BambuModelSpec("H2C", codes = listOf("O1C", "O1C2"), airduct = true, dualNozzle = true),
        BambuModelSpec("H2S", codes = listOf("O1S"), airduct = true),
        BambuModelSpec("H3C", codes = listOf("N10"), airduct = true, rackAms = AmsType.ZMULTI_A),
        BambuModelSpec("X2D", codes = listOf("N6"), airduct = true, dualNozzle = true),
    )

    private val byCode: Map<String, BambuModelSpec> = buildMap {
        for (spec in specs) {
            for (code in spec.codes) put(code, spec)
        }
    }

    private val byName: Map<String, BambuModelSpec> = buildMap {
        for (spec in specs) {
            put(key(spec.name), spec)
            for (alias in spec.aliases) put(key(alias), spec)
        }
    }

    fun key(model: String): String = NON_ALNUM.replace(model.uppercase(), "")

    fun of(model: String?): BambuModelSpec? {
        if (model == null) return null
        return byCode[model.trim().uppercase()] ?: byName[key(model)]
    }
}

fun supportsAirduct(model: String?): Boolean = BambuModelRegistry.of(model)?.airduct == true

fun hasDualNozzle(model: String?): Boolean = BambuModelRegistry.of(model)?.dualNozzle == true

fun isBedSlinger(model: String?): Boolean = BambuModelRegistry.of(model)?.bedSlinger == true

fun rackAmsOfModel(model: String?): Int? = BambuModelRegistry.of(model)?.rackAms

fun isRackPrinterModel(model: String?): Boolean = rackAmsOfModel(model) != null

fun hasCameraOf(
    provider: PrinterProvider,
    externalCamera: Boolean,
    connected: Boolean? = null,
): Boolean = provider.isBambu ||
    externalCamera ||
    (provider == PrinterProvider.ELEGOO_SDCP && connected == true)

/**
 * Capability matrix derived from live telemetry first, then [PrinterProvider],
 * and only for Bambu printers from the Bambu model table (`printer_traits.dart`).
 * Unlisted providers fail with bare `500` on unsupported routes.
 */
data class PrinterTraits(
    val provider: PrinterProvider,
    val bambuModel: String?,
    val hasExternalCamera: Boolean,
    val hasAms: Boolean,
    val hasHms: Boolean,
    val hasAirduct: Boolean,
    val dualNozzle: Boolean,
    val bedSlinger: Boolean,
    val hasChamberHeater: Boolean,
    val hasChamberLight: Boolean,
    val hasDoorSensor: Boolean,
    val usesToolSlots: Boolean,
    val hasZOffset: Boolean,
    val canSetSpeed: Boolean,
    val canSkipObjects: Boolean,
    val canSendGcode: Boolean,
    val canSetNozzleTemp: Boolean,
    val canSetBedTemp: Boolean,
    val canSetFan: Boolean,
    val hasCamera: Boolean,
    val canBrowseFiles: Boolean,
    val canDownloadFiles: Boolean,
    val canDeleteFiles: Boolean,
    val canUploadFiles: Boolean,
    val canStartFromStorage: Boolean,
) {
    val isBambu: Boolean get() = provider.isBambu
    val isMoonraker: Boolean get() = provider.isMoonraker
    val canControlChamberLight: Boolean get() = hasChamberLight
    val canJogBed: Boolean get() = canSendGcode
    val canSetFans: Boolean get() = canSetFan

    fun hasCamera(connected: Boolean?): Boolean =
        hasCameraOf(provider, hasExternalCamera, connected)

    /** Non-Bambu providers support `fan = "part"` only; `aux2` returns `400`. */
    fun canSetFanOf(fan: String): Boolean = canSetFan && (provider.isBambu || fan == "part")

    companion object {
        private val GCODE_PROVIDERS = setOf(
            "bambu", "klipper", "mainsail", "fluidd", "octoprint", "prusalink", "prusaconnect",
        )
        private val DOWNLOAD_PROVIDERS = setOf(
            "bambu", "klipper", "mainsail", "fluidd", "octoprint", "prusalink",
        )
        private val UPLOAD_PROVIDERS = DOWNLOAD_PROVIDERS
        private val START_PROVIDERS = setOf(
            "bambu", "klipper", "mainsail", "fluidd", "octoprint", "prusalink", "elegoo_sdcp",
        )
        // Moonraker is excluded: Printbuddy posts to a route Moonraker does not implement (bare 500).
        private val DELETE_PROVIDERS = setOf("bambu", "octoprint", "prusalink")
        private val FAN_PROVIDERS = setOf(
            "bambu", "klipper", "mainsail", "fluidd", "octoprint", "elegoo_sdcp",
        )
        private val TEMPERATURE_PROVIDERS = GCODE_PROVIDERS

        fun of(printer: Printer?, status: PrinterStatus? = null): PrinterTraits {
            val provider = printer?.provider ?: PrinterProvider.BAMBU
            val bambuModel = if (provider.isBambu) {
                printer?.model?.takeIf { it.isNotBlank() }
                    ?: status?.model?.takeIf { it.isNotBlank() }
            } else {
                null
            }
            val externalCamera = printer?.hasExternalCamera == true
            val canGcode = provider.id in GCODE_PROVIDERS
            return PrinterTraits(
                provider = provider,
                bambuModel = bambuModel,
                hasExternalCamera = externalCamera,
                hasAms = status?.ams.orEmpty().isNotEmpty(),
                hasHms = provider.isBambu || status?.hmsErrors.orEmpty().isNotEmpty(),
                hasAirduct = supportsAirduct(bambuModel),
                dualNozzle = hasDualNozzle(bambuModel),
                bedSlinger = isBedSlinger(bambuModel),
                hasChamberHeater = status?.supportsChamberHeater == true ||
                    status?.chamberHeaterSupported == true,
                hasChamberLight = status?.chamberLightSupported ?: provider.isBambu,
                hasDoorSensor = provider.isBambu,
                usesToolSlots = status?.toolSlots.orEmpty().isNotEmpty(),
                hasZOffset = status?.zOffset != null,
                canSetSpeed = provider.isBambu,
                canSkipObjects = provider.isBambu,
                canSendGcode = canGcode,
                canSetNozzleTemp = provider.id in TEMPERATURE_PROVIDERS,
                canSetBedTemp = provider.id in TEMPERATURE_PROVIDERS,
                canSetFan = provider.id in FAN_PROVIDERS,
                hasCamera = hasCameraOf(provider, externalCamera, status?.connectedReported ?: status?.connected),
                canBrowseFiles = provider.id != PrinterProvider.PRUSACONNECT.id,
                canDownloadFiles = provider.id in DOWNLOAD_PROVIDERS,
                canDeleteFiles = provider.id in DELETE_PROVIDERS,
                canUploadFiles = provider.id in UPLOAD_PROVIDERS,
                canStartFromStorage = provider.id in START_PROVIDERS,
            )
        }
    }
}

/**
 * Printer HMS / `print_error` fault entry.
 *
 * [level] is ALWAYS derived from [code] (never from the untrusted server
 * `severity` string): `1` error/stop, `2` warning/pause, `3` notification,
 * `4` info.
 */
@Serializable
data class HmsError(
    val code: String? = null,
    val message: String? = null,
    val attr: Long? = null,
    val module: String? = null,
    val actions: List<String> = emptyList(),
    val jobId: String? = null,
    val fullCode: String? = null,
    val description: String? = null,
) {
    val codeLong: Long?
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

    val level: Int?
        get() {
            val c = codeLong ?: return null
            val raw = if (isHmsChannel) {
                ((c ushr 16) and 0xFFFFL).toInt()
            } else {
                when (((c ushr 12) and 0xFL).toInt()) {
                    0x4 -> 1
                    0x8 -> 2
                    0xC -> 3
                    else -> 0
                }
            }
            return raw.takeIf { it in 1..4 }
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
            val mod = if (high != 0L) high else (((a ushr 8) and 0xFFL) shl 8) or (a and 0xFFL)
            val err = c and 0xFFFFL
            return "${mod.toString(16).padStart(4, '0')}_${err.toString(16).padStart(4, '0')}".uppercase()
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

    val isUserActionEcho: Boolean
        get() {
            val ec = ecode ?: return false
            if (ec.length != 16) return false
            val tag = "${ec.substring(0, 4)}_${ec.substring(12, 16)}"
            return tag in USER_ACTION_ECHO_CODES
        }

    val dedupKey: String
        get() = fullCode ?: ecode ?: code ?: displayCode

    companion object {
        private val USER_ACTION_ECHO_CODES = setOf("0300_400C", "0500_400E")

        fun fromMap(map: Map<String, Any?>): HmsError {
            val code = when (val rawCode = map["code"]) {
                // Prefix numeric codes with 0x so they are not re-read as hex digits.
                is Number -> "0x${rawCode.toLong().toString(16)}"
                is String -> rawCode.trim().takeIf { it.isNotEmpty() }
                else -> null
            }
            return HmsError(
                code = code,
                message = map["message"].asNonBlankString(),
                attr = map["attr"].asLongOrNull(),
                module = map["module"].asStringOrNull(),
                actions = map["actions"].asStringList(),
                jobId = map["job_id"].asStringOrNull(),
                fullCode = map["full_code"].asNonBlankString(),
                description = map["description"].asNonBlankString(),
            )
        }

        fun fromJson(obj: JSONObject): HmsError = fromMap(obj.toMap())
    }
}

enum class EmptySlotKind { EMPTY, UNCONFIGURED }

@Serializable
data class AmsTray(
    val id: Int? = null,
    val trayColor: String? = null,
    val trayType: String? = null,
    val traySubBrands: String? = null,
    val remain: Int? = null,
    val trayInfoIdx: String? = null,
    val caliIdx: Int? = null,
    val k: Double? = null,
    val tagUid: String? = null,
    val trayUuid: String? = null,
    val state: Int? = null,
    val exists: Boolean? = null,
    val inHotend: Boolean? = null,
) {
    val emptyKind: EmptySlotKind?
        get() {
            if (!trayType.isNullOrBlank()) return null
            if (exists != null) {
                return if (exists) EmptySlotKind.UNCONFIGURED else EmptySlotKind.EMPTY
            }
            return if (state == 9 || state == 10) EmptySlotKind.EMPTY else EmptySlotKind.UNCONFIGURED
        }

    val isEmpty: Boolean
        get() {
            if (trayType.isNullOrBlank()) return true
            val color = trayColor?.trim()?.removePrefix("#") ?: return false
            return color.length == 8 && color.endsWith("00")
        }

    val materialLabel: String?
        get() = traySubBrands?.trim()?.takeIf { it.isNotEmpty() }
            ?: trayType?.trim()?.takeIf { it.isNotEmpty() }

    companion object {
        fun fromMap(map: Map<String, Any?>): AmsTray = AmsTray(
            id = map["id"].asIntOrNull(),
            trayColor = map["tray_color"].asNonBlankString(),
            trayType = map["tray_type"].asNonBlankString(),
            traySubBrands = map["tray_sub_brands"].asNonBlankString(),
            remain = map["remain"].asIntOrNull(),
            trayInfoIdx = map["tray_info_idx"].asNonBlankString(),
            caliIdx = map["cali_idx"].asIntOrNull(),
            k = map["k"].asDoubleOrNull(),
            tagUid = map["tag_uid"].asNonBlankString(),
            trayUuid = map["tray_uuid"].asNonBlankString(),
            state = map["state"].asIntOrNull(),
            exists = map["exists"].asBoolOrNull(),
            inHotend = map["in_hotend"].asBoolOrNull(),
        )

        fun fromJson(obj: JSONObject): AmsTray = fromMap(obj.toMap())
    }
}

@Serializable
data class AmsUnit(
    val id: Int? = null,
    val name: String? = null,
    val amsType: Int? = null,
    val isAmsHt: Boolean? = null,
    val humidity: Int? = null,
    val temp: Double? = null,
    val trays: List<AmsTray> = emptyList(),
    val dryTime: Int? = null,
    val dryStatus: Int? = null,
    val dryCountdownStalled: Boolean = false,
    val dryerSlots: List<Int> = emptyList(),
    val dryerHumidity: Int? = null,
    val dryerTemp: Double? = null,
    val moduleType: String? = null,
) {
    val isAms3h: Boolean get() = unitAmsType(id ?: -1, amsType) == AmsType.ZMULTI_A
    val isAms3p: Boolean get() = unitAmsType(id ?: -1, amsType) == AmsType.ZMULTI_B
    val hasDryer: Boolean get() = dryerSlots.isNotEmpty()
    val isDrying: Boolean
        get() = (!dryCountdownStalled && (dryTime ?: 0) > 0) || (dryStatus != null && dryStatus in 1..4)

    val dryStatusLabel: String?
        get() = when (dryStatus) {
            0 -> "Off"
            1 -> "Checking"
            2 -> "Drying"
            3 -> "Cooling"
            4 -> "Stopping"
            5 -> "Error"
            else -> null
        }

    fun nameAt(position: Int): String =
        name?.trim()?.takeIf { it.isNotEmpty() } ?: amsUnitName(id ?: position, amsType = amsType)

    companion object {
        fun fromMap(map: Map<String, Any?>): AmsUnit {
            // Printbuddy REST sends `tray`; Wear-normalized payloads may send `trays`.
            val rawTrays = map["tray"] ?: map["trays"]
            // Printbuddy names dryer slots `dry_zone_slots`; prefer `dryer_slots` when present.
            val rawDryerSlots = map["dryer_slots"] ?: map["dry_zone_slots"]
            return AmsUnit(
                id = map["id"].asIntOrNull(),
                name = map["name"].asNonBlankString(),
                amsType = map["ams_type"].asIntOrNull(),
                isAmsHt = map["is_ams_ht"].asBoolOrNull(),
                humidity = map["humidity"].asIntOrNull(),
                temp = map["temp"].asDoubleOrNull(),
                trays = rawTrays.asList().mapNotNull { it.asStringMap()?.let(AmsTray::fromMap) },
                dryTime = map["dry_time"].asIntOrNull(),
                dryStatus = map["dry_status"].asIntOrNull(),
                dryCountdownStalled = map["dry_countdown_stalled"].asBoolOrNull() ?: false,
                dryerSlots = rawDryerSlots.asIntList(),
                dryerHumidity = map["dryer_humidity"].asIntOrNull(),
                dryerTemp = map["dryer_temp"].asDoubleOrNull(),
                moduleType = map["module_type"].asNonBlankString(),
            )
        }

        fun fromJson(obj: JSONObject): AmsUnit = fromMap(obj.toMap())
    }
}

@Serializable
data class PrinterFanSpeeds(
    val part: Int? = null,
    val aux: Int? = null,
    val aux2: Int? = null,
    val chamber: Int? = null,
    val heatbreak: Int? = null,
) {
    fun mergedWith(previous: PrinterFanSpeeds): PrinterFanSpeeds = PrinterFanSpeeds(
        part = part ?: previous.part,
        aux = aux ?: previous.aux,
        aux2 = aux2 ?: previous.aux2,
        chamber = chamber ?: previous.chamber,
        heatbreak = heatbreak ?: previous.heatbreak,
    )
}

@Serializable
data class NextPause(
    val layer: Int,
    val minutes: Int? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): NextPause? {
            val layer = map["layer"].asIntOrNull() ?: return null
            return NextPause(layer = layer, minutes = map["minutes"].asIntOrNull())
        }
    }
}

@Serializable
data class ToolSlot(
    val id: Int? = null,
    val extruder: Int? = null,
    val nozzleDiameter: String? = null,
    val active: Boolean = false,
    val filamentPresent: Boolean = false,
    val docked: Boolean = false,
    val pathPresent: Boolean = false,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): ToolSlot = ToolSlot(
            id = map["id"].asIntOrNull(),
            extruder = map["extruder"].asIntOrNull(),
            nozzleDiameter = map["nozzle_diameter"].asStringOrNull(),
            active = map["active"].asBoolOrNull() ?: false,
            filamentPresent = map["filament_present"].asBoolOrNull() ?: false,
            docked = map["docked"].asBoolOrNull() ?: false,
            pathPresent = map["path_present"].asBoolOrNull() ?: false,
        )
    }
}

@Serializable
data class NozzleInfo(
    val nozzleType: String? = null,
    val nozzleDiameter: String? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): NozzleInfo = NozzleInfo(
            nozzleType = map["nozzle_type"].asNonBlankString(),
            nozzleDiameter = map["nozzle_diameter"].asStringOrNull(),
        )
    }
}

@Serializable
data class ToolheadPosition(
    val x: Double,
    val y: Double,
    val z: Double,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): ToolheadPosition? {
            val x = map["x"].asDoubleOrNull() ?: return null
            val y = map["y"].asDoubleOrNull() ?: return null
            val z = map["z"].asDoubleOrNull() ?: return null
            return ToolheadPosition(x, y, z)
        }
    }
}

@Serializable
data class ExtruderSlot(
    val amsId: Int? = null,
    val slotId: Int? = null,
    val hasFilament: Boolean = false,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): ExtruderSlot = ExtruderSlot(
            amsId = map["ams_id"].asIntOrNull(),
            slotId = map["slot_id"].asIntOrNull(),
            hasFilament = map["has_filament"].asBoolOrNull() ?: false,
        )
    }
}

@Serializable
data class FilaSwitch(
    val installed: Boolean = false,
    val ready: Boolean = false,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): FilaSwitch = FilaSwitch(
            installed = map["installed"].asBoolOrNull() ?: false,
            ready = map["ready"].asBoolOrNull() ?: false,
        )
    }
}

/**
 * Live printer telemetry from `GET /api/v1/printers/{id}/status` or WebSocket
 * `printer_status` frames. [rawMap] retains the underlying map for Wear relay
 * pass-through (marked [Transient] so `kotlinx.serialization` skips it).
 */
@Serializable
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
    val stgCur: Int? = null,
    val stgCurName: String? = null,
    val awaitingPlateClear: Boolean = false,
    val chamberLightOn: Boolean? = null,
    val speedLevel: Int? = null,
    val temperatures: Map<String, Double> = emptyMap(),
    val targets: Map<String, Double> = emptyMap(),
    val fanSpeeds: PrinterFanSpeeds = PrinterFanSpeeds(),
    val hmsErrors: List<HmsError> = emptyList(),
    val ams: List<AmsUnit> = emptyList(),
    val vtTray: List<AmsTray> = emptyList(),
    val wifiSignal: Int? = null,
    val activeNozzle: Int? = null,
    val dryingState: Int? = null,
    val humidity: Int? = null,
    val model: String? = null,
    val coverUrl: String? = null,
    val airductMode: Int? = null,
    val exhaustFanPresent: Boolean? = null,
    val doorOpen: Boolean? = null,
    val trayNow: Int? = null,
    val amsExtruderMap: Map<Int, Int> = emptyMap(),
    val amsSwitchInlet: Map<Int, String> = emptyMap(),
    val extruderSlots: Map<Int, ExtruderSlot> = emptyMap(),
    val supportsDrying: Boolean? = null,
    val supportsChamberHeater: Boolean? = null,
    val chamberHeaterSupported: Boolean? = null,
    val chamberLightSupported: Boolean? = null,
    val chamberTempMax: Double? = null,
    val nozzles: List<NozzleInfo> = emptyList(),
    val filaSwitch: FilaSwitch? = null,
    val amsFilamentBackup: Boolean? = null,
    val nextPause: NextPause? = null,
    val toolSlots: List<ToolSlot> = emptyList(),
    val position: ToolheadPosition? = null,
    val zOffset: Double? = null,
    val connectedReported: Boolean? = connected,
    val awaitingPlateClearReported: Boolean? = awaitingPlateClear,
    val hmsReported: Boolean = hmsErrors.isNotEmpty(),
    val amsReported: Boolean = ams.isNotEmpty(),
    val vtTrayReported: Boolean = vtTray.isNotEmpty(),
    @Transient
    val rawMap: Map<String, Any?>? = null,
) {
    val nozzleTemp: Double? get() = temperatures["nozzle"]
    val nozzleTarget: Double? get() = targets["nozzle"]
    val nozzle2Temp: Double? get() = temperatures["nozzle_2"]
    val nozzle2Target: Double? get() = targets["nozzle_2"]
    val bedTemp: Double? get() = temperatures["bed"]
    val bedTarget: Double? get() = targets["bed"]
    val chamberTemp: Double? get() = temperatures["chamber"]
    val chamberTarget: Double? get() = targets["chamber"]

    val isPrinting: Boolean
        get() = when (state?.uppercase()) {
            "RUNNING", "PREPARE", "PAUSE", "PAUSED" -> true
            "IDLE", "FINISH", "FINISHED", "FAILED" -> false
            else -> (progress ?: 0.0) > 0.0 && (remainingTime ?: 0) > 0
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

    val inNamedStage: Boolean get() = stgCur != null && stgCur in 1..254

    val jobUnderway: Boolean get() = (layerNum ?: 1) >= 1 && !inNamedStage

    val firstLayerPassed: Boolean get() = (layerNum ?: 0) >= 2

    val firstLayerInWindow: Boolean get() = layerNum != null && layerNum in 2..10

    val reportsLayers: Boolean
        get() = layerNum != null && totalLayers != null && totalLayers > 0

    val etaRank: Int
        get() {
            val m = remainingTime ?: return Int.MAX_VALUE
            if (m <= 0) return if (isPreparing) Int.MAX_VALUE else 0
            return m
        }

    /**
     * Merges this incoming frame onto [previous] (non-null overwrites, null
     * inherits). Never inherits [nextPause]; drops [coverUrl] when the active
     * job changed; merges [temperatures] and [targets] per key; and blanks live
     * telemetry whenever `connected == false`.
     */
    fun mergedWith(previous: PrinterStatus?): PrinterStatus {
        if (previous == null) return clearedIfOffline()
        val job = gcodeFile ?: currentPrint
        val prevJob = previous.gcodeFile ?: previous.currentPrint
        val jobChanged = job != null && prevJob != null && job != prevJob
        val inheritedCover = if (jobChanged) null else previous.coverUrl

        val nextConnectedReported = connectedReported ?: previous.connectedReported
        val nextAwaitingReported = awaitingPlateClearReported ?: previous.awaitingPlateClearReported
        val nextAms = if (amsReported) ams else previous.ams
        val nextVt = if (vtTrayReported) vtTray else previous.vtTray
        val nextHms = if (hmsReported) hmsErrors else previous.hmsErrors
        val mergedRaw = mergeRawMaps(previous.rawMap, rawMap)

        return PrinterStatus(
            id = id,
            name = name ?: previous.name,
            connected = nextConnectedReported ?: false,
            state = state ?: previous.state,
            currentPrint = currentPrint ?: previous.currentPrint,
            gcodeFile = gcodeFile ?: previous.gcodeFile,
            progress = progress ?: previous.progress,
            remainingTime = remainingTime ?: previous.remainingTime,
            layerNum = layerNum ?: previous.layerNum,
            totalLayers = totalLayers ?: previous.totalLayers,
            stgCur = stgCur ?: previous.stgCur,
            stgCurName = stgCurName ?: previous.stgCurName,
            awaitingPlateClear = nextAwaitingReported ?: false,
            chamberLightOn = chamberLightOn ?: previous.chamberLightOn,
            speedLevel = speedLevel ?: previous.speedLevel,
            temperatures = previous.temperatures + temperatures,
            targets = previous.targets + targets,
            fanSpeeds = fanSpeeds.mergedWith(previous.fanSpeeds),
            hmsErrors = nextHms,
            ams = nextAms,
            vtTray = nextVt,
            wifiSignal = wifiSignal ?: previous.wifiSignal,
            activeNozzle = activeNozzle ?: previous.activeNozzle,
            dryingState = dryingState ?: nextAms.firstOrNull { it.isDrying }?.dryStatus
                ?: previous.dryingState,
            humidity = humidity ?: nextAms.mapNotNull { it.humidity }.maxOrNull()
                ?: previous.humidity,
            model = model ?: previous.model,
            coverUrl = coverUrl ?: inheritedCover,
            airductMode = airductMode ?: previous.airductMode,
            exhaustFanPresent = exhaustFanPresent ?: previous.exhaustFanPresent,
            doorOpen = doorOpen ?: previous.doorOpen,
            trayNow = trayNow ?: previous.trayNow,
            amsExtruderMap = amsExtruderMap.ifEmpty { previous.amsExtruderMap },
            amsSwitchInlet = amsSwitchInlet.ifEmpty { previous.amsSwitchInlet },
            extruderSlots = extruderSlots.ifEmpty { previous.extruderSlots },
            supportsDrying = supportsDrying ?: previous.supportsDrying,
            supportsChamberHeater = supportsChamberHeater ?: previous.supportsChamberHeater,
            chamberHeaterSupported = chamberHeaterSupported ?: previous.chamberHeaterSupported,
            chamberLightSupported = chamberLightSupported ?: previous.chamberLightSupported,
            chamberTempMax = chamberTempMax ?: previous.chamberTempMax,
            nozzles = nozzles.ifEmpty { previous.nozzles },
            filaSwitch = filaSwitch ?: previous.filaSwitch,
            amsFilamentBackup = amsFilamentBackup ?: previous.amsFilamentBackup,
            nextPause = nextPause,
            toolSlots = toolSlots.ifEmpty { previous.toolSlots },
            position = position ?: previous.position,
            zOffset = zOffset ?: previous.zOffset,
            connectedReported = nextConnectedReported,
            awaitingPlateClearReported = nextAwaitingReported,
            hmsReported = hmsReported || previous.hmsReported,
            amsReported = amsReported || previous.amsReported,
            vtTrayReported = vtTrayReported || previous.vtTrayReported,
            rawMap = mergedRaw,
        ).clearedIfOffline()
    }

    /**
     * Blanks stale live telemetry when `connected == false`, while preserving
     * hardware identity, AMS inventory, [hmsErrors], and DB-backed
     * [awaitingPlateClear].
     */
    fun clearedIfOffline(): PrinterStatus {
        if (connectedReported != false) return this
        return copy(
            connected = false,
            state = null,
            currentPrint = null,
            gcodeFile = null,
            progress = null,
            remainingTime = null,
            layerNum = null,
            totalLayers = null,
            temperatures = emptyMap(),
            targets = emptyMap(),
            coverUrl = null,
            stgCur = null,
            stgCurName = null,
            fanSpeeds = PrinterFanSpeeds(),
            chamberLightOn = null,
            airductMode = null,
            speedLevel = null,
            wifiSignal = null,
            doorOpen = null,
            position = null,
            zOffset = null,
            nextPause = null,
            dryingState = null,
        )
    }

    fun plateGateCleared(): PrinterStatus {
        val nextRaw = rawMap?.let {
            LinkedHashMap(it).apply { put("awaiting_plate_clear", false) }
        }
        return copy(
            awaitingPlateClear = false,
            awaitingPlateClearReported = false,
            rawMap = nextRaw,
        )
    }

    companion object {
        fun fromMap(map: Map<String, Any?>, fallbackId: Int = 0): PrinterStatus {
            val hasConnected = map.containsKey("connected") && map["connected"] != null
            val connectedReported = if (hasConnected) map["connected"].asBoolOrNull() else null
            val hasAwaiting = map.containsKey("awaiting_plate_clear") && map["awaiting_plate_clear"] != null
            val awaitingReported = if (hasAwaiting) map["awaiting_plate_clear"].asBoolOrNull() else null

            val rawTemps = map["temperatures"].asStringMap()
            val temps = LinkedHashMap<String, Double>()
            val targets = LinkedHashMap<String, Double>()
            if (rawTemps != null) {
                for ((key, value) in rawTemps) {
                    if (key.endsWith("_time")) continue
                    val numeric = value.asDoubleOrNull() ?: continue
                    if (key.endsWith("_target")) {
                        targets[key.removeSuffix("_target")] = numeric
                    } else {
                        temps[key] = numeric
                    }
                }
            }

            val amsReported = map["ams"] is Iterable<*>
            val amsList = if (amsReported) {
                map["ams"].asList().mapNotNull { it.asStringMap()?.let(AmsUnit::fromMap) }
            } else {
                emptyList()
            }

            val vtRaw = map["vt_tray"]
            val vtReported = vtRaw is Iterable<*> || vtRaw is Map<*, *>
            val vtList = when (vtRaw) {
                is Iterable<*> -> vtRaw.mapNotNull { it.asStringMap()?.let(AmsTray::fromMap) }
                is Map<*, *> -> listOfNotNull(vtRaw.asStringMap()?.let(AmsTray::fromMap))
                else -> emptyList()
            }

            val hmsReported = map["hms_errors"] is Iterable<*>
            val hmsList = if (hmsReported) {
                map["hms_errors"].asList().mapNotNull { it.asStringMap()?.let(HmsError::fromMap) }
            } else {
                emptyList()
            }

            val extruderSlots = buildMap {
                map["extruder_slots"].asStringMap()?.forEach { (k, v) ->
                    val idx = k.trim().toIntOrNull()
                    val slot = v.asStringMap()?.let(ExtruderSlot::fromMap)
                    if (idx != null && slot != null) put(idx, slot)
                }
            }

            val dryingState = map["drying_state"].asIntOrNull()
                ?: amsList.firstOrNull { it.isDrying }?.dryStatus
                ?: amsList.firstOrNull { (it.dryStatus ?: 0) != 0 }?.dryStatus
            val humidity = map["humidity"].asIntOrNull()
                ?: amsList.mapNotNull { it.humidity }.maxOrNull()

            return PrinterStatus(
                id = map["id"].asIntOrNull() ?: fallbackId,
                name = map["name"].asNonBlankString(),
                connected = connectedReported ?: false,
                state = map["state"].asNonBlankString(),
                currentPrint = map["current_print"].asNonBlankString(),
                gcodeFile = map["gcode_file"].asNonBlankString(),
                progress = map["progress"].asDoubleOrNull(),
                remainingTime = map["remaining_time"].asIntOrNull(),
                layerNum = map["layer_num"].asIntOrNull(),
                totalLayers = map["total_layers"].asIntOrNull(),
                stgCur = map["stg_cur"].asIntOrNull(),
                stgCurName = map["stg_cur_name"].asNonBlankString(),
                awaitingPlateClear = awaitingReported ?: false,
                chamberLightOn = map["chamber_light"].asBoolOrNull(),
                speedLevel = map["speed_level"].asIntOrNull(),
                temperatures = temps,
                targets = targets,
                fanSpeeds = PrinterFanSpeeds(
                    part = map["cooling_fan_speed"].asIntOrNull(),
                    aux = map["big_fan1_speed"].asIntOrNull(),
                    aux2 = map["left_aux_fan_speed"].asIntOrNull(),
                    chamber = map["big_fan2_speed"].asIntOrNull(),
                    heatbreak = map["heatbreak_fan_speed"].asIntOrNull(),
                ),
                hmsErrors = hmsList,
                ams = amsList,
                vtTray = vtList,
                wifiSignal = map["wifi_signal"].asIntOrNull(),
                activeNozzle = map["active_extruder"].asIntOrNull(),
                dryingState = dryingState,
                humidity = humidity,
                model = map["model"].asNonBlankString(),
                coverUrl = map["cover_url"].asNonBlankString(),
                airductMode = map["airduct_mode"].asIntOrNull(),
                exhaustFanPresent = map["exhaust_fan_present"].asBoolOrNull(),
                doorOpen = map["door_open"].asBoolOrNull(),
                trayNow = map["tray_now"].asIntOrNull(),
                amsExtruderMap = map["ams_extruder_map"].asIntIntMap(),
                amsSwitchInlet = map["ams_switch_inlet"].asIntStringMap(),
                extruderSlots = extruderSlots,
                supportsDrying = map["supports_drying"].asBoolOrNull(),
                supportsChamberHeater = map["supports_chamber_heater"].asBoolOrNull(),
                chamberHeaterSupported = map["chamber_heater_supported"].asBoolOrNull(),
                chamberLightSupported = map["chamber_light_supported"].asBoolOrNull(),
                chamberTempMax = map["chamber_temp_max"].asDoubleOrNull(),
                nozzles = map["nozzles"].asList().mapNotNull { it.asStringMap()?.let(NozzleInfo::fromMap) },
                filaSwitch = map["fila_switch"].asStringMap()?.let(FilaSwitch::fromMap),
                amsFilamentBackup = map["ams_filament_backup"].asBoolOrNull(),
                nextPause = map["next_pause"].asStringMap()?.let(NextPause::fromMap),
                toolSlots = map["tool_slots"].asList().mapNotNull { it.asStringMap()?.let(ToolSlot::fromMap) },
                position = map["position"].asStringMap()?.let(ToolheadPosition::fromMap),
                zOffset = map["z_offset"].asDoubleOrNull(),
                connectedReported = connectedReported,
                awaitingPlateClearReported = awaitingReported,
                hmsReported = hmsReported,
                amsReported = amsReported,
                vtTrayReported = vtReported,
                rawMap = map,
            )
        }

        fun fromJson(obj: JSONObject, fallbackId: Int = 0): PrinterStatus =
            fromMap(obj.toMap(), fallbackId)

        private fun mergeRawMaps(
            previous: Map<String, Any?>?,
            incoming: Map<String, Any?>?,
        ): Map<String, Any?>? {
            if (previous == null) return incoming
            if (incoming == null) return previous
            val out = LinkedHashMap<String, Any?>(previous)
            for ((k, v) in incoming) {
                if (v == null && k != "next_pause") continue
                if (k == "temperatures" && v is Map<*, *> && out[k] is Map<*, *>) {
                    val prevTemps = out[k].asStringMap().orEmpty()
                    val nextTemps = v.asStringMap().orEmpty()
                    out[k] = LinkedHashMap(prevTemps).apply { putAll(nextTemps) }
                } else if (v != null) {
                    out[k] = v
                } else {
                    out.remove(k)
                }
            }
            return out
        }
    }
}

@Serializable
data class PrinterWithStatus(
    val printer: Printer,
    val status: PrinterStatus? = null,
)

enum class PrinterBucket { OFFLINE, PRINTING, PAUSED, FINISHED, ERROR, IDLE }

fun classifyPrinter(
    status: PrinterStatus?,
    describe: (HmsError) -> String? = { it.description },
): PrinterBucket {
    if (status == null || !status.connected) return PrinterBucket.OFFLINE
    if (firstDisplayableHmsError(status, describe) != null) return PrinterBucket.ERROR
    return when (status.state?.uppercase()) {
        "RUNNING", "PREPARE" -> PrinterBucket.PRINTING
        "PAUSE", "PAUSED" -> PrinterBucket.PAUSED
        "FINISH", "FINISHED", "FAILED" -> PrinterBucket.FINISHED
        else -> if (status.isPrinting) PrinterBucket.PRINTING else PrinterBucket.IDLE
    }
}

internal fun parseOnOff(value: String?): Boolean? = when (value?.trim()?.uppercase()) {
    "ON", "TRUE", "1" -> true
    "OFF", "FALSE", "0" -> false
    else -> null
}

@Serializable
data class SmartPlug(
    val id: Int,
    val name: String? = null,
    val plugType: String? = null,
    val printerId: Int? = null,
    val enabled: Boolean = true,
    val showOnPrinterCard: Boolean = true,
    val showInSwitchbar: Boolean = false,
    val controlsPrinterPower: Boolean = true,
    val lastState: String? = null,
    val haEntityId: String? = null,
    val haPowerEntity: String? = null,
    val mqttTopic: String? = null,
    val mqttPowerTopic: String? = null,
    val restPowerPath: String? = null,
) {
    val isMonitorOnly: Boolean get() = plugType == "mqtt"
    val isHaScript: Boolean
        get() = plugType == "homeassistant" && haEntityId?.startsWith("script.") == true
    val canBeSwitched: Boolean get() = !isHaScript && !isMonitorOnly
    val visibleOnCard: Boolean get() = enabled && showOnPrinterCard
    val reportsPower: Boolean
        get() = !haPowerEntity.isNullOrBlank() ||
            !mqttPowerTopic.isNullOrBlank() ||
            !restPowerPath.isNullOrBlank() ||
            plugType == "tasmota"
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
                showInSwitchbar = map["show_in_switchbar"].asBoolOrNull() ?: false,
                controlsPrinterPower = map["controls_printer_power"].asBoolOrNull() ?: true,
                lastState = map["last_state"].asStringOrNull(),
                haEntityId = map["ha_entity_id"].asNonBlankString(),
                haPowerEntity = map["ha_power_entity"].asNonBlankString(),
                mqttTopic = map["mqtt_topic"].asNonBlankString(),
                mqttPowerTopic = map["mqtt_power_topic"].asNonBlankString(),
                restPowerPath = map["rest_power_path"].asNonBlankString(),
            )
        }

        fun fromJson(obj: JSONObject): SmartPlug? = fromMap(obj.toMap())

        fun forPrinterCard(plugs: Iterable<SmartPlug>, printerId: Int): SmartPlug? =
            plugs.filter { it.printerId == printerId && it.visibleOnCard }
                .minWithOrNull(
                    compareBy<SmartPlug>(
                        { !it.canBeSwitched },
                        { !it.controlsPrinterPower },
                        { !it.enabled },
                        { !it.showOnPrinterCard },
                        { !it.reportsPower },
                        { it.id },
                    ),
                )
    }
}

@Serializable
data class SmartPlugEnergy(
    val power: Double? = null,
    val voltage: Double? = null,
    val current: Double? = null,
    val today: Double? = null,
    val yesterday: Double? = null,
    val total: Double? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): SmartPlugEnergy = SmartPlugEnergy(
            power = map["power"].asDoubleOrNull(),
            voltage = map["voltage"].asDoubleOrNull(),
            current = map["current"].asDoubleOrNull(),
            today = map["today"].asDoubleOrNull(),
            yesterday = map["yesterday"].asDoubleOrNull(),
            total = map["total"].asDoubleOrNull(),
        )
    }
}

@Serializable
data class SmartPlugStatus(
    val state: String? = null,
    val reachable: Boolean = true,
    val deviceName: String? = null,
    val powerW: Double? = null,
    val energy: SmartPlugEnergy? = null,
) {
    val isOn: Boolean? get() = parseOnOff(state)
    val effectivePowerW: Double? get() = if (reachable) powerW ?: energy?.power else null

    companion object {
        fun fromMap(map: Map<String, Any?>): SmartPlugStatus {
            val energy = map["energy"].asStringMap()?.let(SmartPlugEnergy::fromMap)
            return SmartPlugStatus(
                state = map["state"].asStringOrNull(),
                reachable = map["reachable"].asBoolOrNull() ?: true,
                deviceName = map["device_name"].asNonBlankString(),
                powerW = energy?.power,
                energy = energy,
            )
        }

        fun fromJson(obj: JSONObject): SmartPlugStatus = fromMap(obj.toMap())
    }
}

@Serializable
data class SmartPlugReading(
    val plug: SmartPlug,
    val status: SmartPlugStatus? = null,
) {
    val isOn: Boolean? get() = status?.isOn ?: plug.lastIsOn

    companion object {
        fun fromMap(data: Map<String, Any?>?): SmartPlugReading? {
            if (data == null) return null
            val plugMap = data["plug"].asStringMap() ?: return null
            val plug = SmartPlug.fromMap(plugMap) ?: return null
            val status = data["status"].asStringMap()?.let(SmartPlugStatus::fromMap)
            return SmartPlugReading(plug, status)
        }
    }
}

/**
 * Live state and options for a Home Assistant `select.*` or `input_select.*`
 * entity bound to a printer (`PrinterHASelectState`).
 *
 * Exact option ordering and casing (and [state] casing) are preserved because
 * Home Assistant's `select_option` service is case-sensitive.
 */
@Serializable
data class PrinterHaSelectState(
    val id: Int,
    val name: String,
    val entityId: String,
    val state: String? = null,
    val options: List<String> = emptyList(),
    val reachable: Boolean = false,
    val showOnPrinterCard: Boolean = true,
    val showInCameraView: Boolean = false,
    val lastChanged: String? = null,
) {
    /** Current [state] when reachable and present in [options] (exact match), else `null`. */
    val activeOption: String?
        get() = state?.takeIf { reachable && it in options }

    companion object {
        fun fromMap(map: Map<String, Any?>): PrinterHaSelectState? {
            val id = map["id"].asIntOrNull() ?: return null
            val entityId = map["entity_id"].asNonBlankString() ?: return null
            val name = map["name"].asNonBlankString() ?: entityId
            val state = map["state"] as? String
            val options = map["options"].asList().filterIsInstance<String>()
            return PrinterHaSelectState(
                id = id,
                name = name,
                entityId = entityId,
                state = state,
                options = options,
                reachable = map["reachable"].asBoolOrNull() ?: false,
                showOnPrinterCard = map["show_on_printer_card"].asBoolOrNull() ?: true,
                showInCameraView = map["show_in_camera_view"].asBoolOrNull() ?: false,
                lastChanged = map["last_changed"].asNonBlankString(),
            )
        }

        fun fromJson(obj: JSONObject): PrinterHaSelectState? = fromMap(obj.toMap())
    }
}
