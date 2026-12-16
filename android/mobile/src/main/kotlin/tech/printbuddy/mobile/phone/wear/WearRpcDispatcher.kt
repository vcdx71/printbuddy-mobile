package tech.printbuddy.mobile.phone.wear

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import tech.printbuddy.mobile.phone.data.model.PrinterStatus
import tech.printbuddy.mobile.phone.data.model.SmartPlug
import tech.printbuddy.mobile.phone.data.model.asBoolOrNull
import tech.printbuddy.mobile.phone.data.model.asIntOrNull
import tech.printbuddy.mobile.phone.data.model.asNonBlankString
import tech.printbuddy.mobile.phone.data.model.asStringMap
import tech.printbuddy.mobile.phone.data.model.parseJsonArrayOrNull
import tech.printbuddy.mobile.phone.data.model.parseJsonObjectOrNull
import tech.printbuddy.mobile.phone.data.model.toList
import tech.printbuddy.mobile.phone.data.model.toMap
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.PrintbuddyApiClient
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.PhoneStore
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Implemented by `PrintbuddyPhoneApp` so [PhoneWearRelayListenerService] can
 * obtain the process-scoped [WearRpcDispatcher] without coupling to the full
 * DI container.
 */
interface WearRelayHost {
    fun wearRpcDispatcher(): WearRpcDispatcher?
}

/**
 * Executes all 15 [WearRpcAction] requests received from the paired Wear OS app
 * using the phone's single-process [PrintbuddyApiClient] and optional live
 * WebSocket status map.
 *
 * Security & compatibility guarantees:
 * - Preserves the sender's `v` field via [WearRpcRequest.decode] (absent
 *   defaults to `1`) and drops non-repeat-safe actions (`startNext`,
 *   `queueDuplicate`) when [dispatch] is called with `wokeFromBackground = true`
 *   for a sender with `v < 2` (returning `emptyMap()` so no reply is sent).
 * - Strips secret fields (`access_code`, `auth_token`, `external_camera_url`,
 *   `api_url`, `2fa_challenge`, tokens, passwords) from outbound replies and
 *   redacts credentials from forwarded error reasons.
 * - Normalizes `ams[*].tray` to `ams[*].trays` so the shipped `:wear` app's
 *   `AmsUnit.fromMap` reads loaded trays over the relay.
 */
class WearRpcDispatcher internal constructor(
    private val apiProvider: () -> PrintbuddyApiClient?,
    private val queueGatewayProvider: () -> WatchQueueGateway?,
    private val wsStatusesProvider: () -> Map<Int, PrinterStatus>,
    private val onStateMutated: (() -> Unit)?,
    private val serverVersionSaver: (String?) -> Unit,
    private val authModeProvider: () -> AuthMode,
    private val cachedUserSaver: (CurrentUser?) -> Unit,
) {
    constructor(
        store: PhoneStore,
        apiProvider: () -> PrintbuddyApiClient?,
        queueGatewayProvider: () -> WatchQueueGateway?,
        wsStatusesProvider: () -> Map<Int, PrinterStatus> = { emptyMap() },
        onStateMutated: (() -> Unit)? = null,
    ) : this(
        apiProvider = apiProvider,
        queueGatewayProvider = queueGatewayProvider,
        wsStatusesProvider = wsStatusesProvider,
        onStateMutated = onStateMutated,
        serverVersionSaver = store::saveServerVersion,
        authModeProvider = {
            store.loadProfile()?.authMode ?: apiProvider()?.authMode ?: AuthMode.NONE
        },
        cachedUserSaver = store::saveCurrentUser,
    )

    private val clientStateLock = Any()
    private val versionLock = Mutex()
    private val clearedPlatePrinters = ConcurrentHashMap.newKeySet<Int>()

    private var trackedApi: PrintbuddyApiClient? = null
    private var fallbackGateway: WatchQueueGateway? = null
    private var cachedVersion: String? = null

    /**
     * Dispatches a decoded request map and returns an encoded
     * [WearRpcResponse] map, or `emptyMap()` when the message should be ignored
     * silently (not a `req`, blank `id`, unknown action, or a destructive
     * action from a v1 watch on a cold wake).
     */
    suspend fun dispatch(
        request: Map<String, Any?>,
        wokeFromBackground: Boolean = false,
    ): Map<String, Any?> {
        val req = WearRpcRequest.decode(request) ?: return emptyMap()
        if (req.id.isBlank()) return emptyMap()
        if (wokeFromBackground && !req.mayRunOnWake) return emptyMap()

        val response = try {
            execute(req)
        } catch (e: CancellationException) {
            throw e
        } catch (_: BadWearRequestException) {
            WearRpcResponse.failure(req.id, ERR_BAD_REQUEST)
        } catch (_: EmptyWearQueueException) {
            WearRpcResponse.failure(req.id, ERR_EMPTY_QUEUE)
        } catch (e: ApiException) {
            val reason = e.detail
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let(::sanitizeErrorReason)
            WearRpcResponse.failure(req.id, e.toWearErrorCode(), reason = reason)
        } catch (_: Exception) {
            WearRpcResponse.failure(req.id, ERR_PHONE_ERROR)
        }
        return response.encode()
    }

    private suspend fun execute(req: WearRpcRequest): WearRpcResponse {
        val api = apiProvider() ?: return WearRpcResponse.failure(req.id, ERR_PHONE_UNCONFIGURED)
        syncTrackedApi(api)

        return when (req.action) {
            WearRpcAction.GET_FLEET -> WearRpcResponse.ok(req.id, getFleet(api))
            WearRpcAction.GET_SERVER_VERSION -> WearRpcResponse.ok(req.id, getServerVersion(api))
            WearRpcAction.QUEUE_READ,
            WearRpcAction.QUEUE_WRITE,
            WearRpcAction.QUEUE_DUPLICATE,
            -> runQueue(req, api)
            WearRpcAction.GET_PLUG -> {
                val printerId = req.printerId ?: throw BadWearRequestException()
                WearRpcResponse.ok(req.id, getPlug(api, printerId))
            }
            WearRpcAction.PAUSE -> {
                val printerId = req.printerId ?: throw BadWearRequestException()
                api.post("/api/v1/printers/$printerId/print/pause")
                notifyMutated()
                WearRpcResponse.ok(req.id)
            }
            WearRpcAction.RESUME -> {
                val printerId = req.printerId ?: throw BadWearRequestException()
                api.post("/api/v1/printers/$printerId/print/resume")
                notifyMutated()
                WearRpcResponse.ok(req.id)
            }
            WearRpcAction.STOP -> {
                val printerId = req.printerId ?: throw BadWearRequestException()
                api.post("/api/v1/printers/$printerId/print/stop")
                notifyMutated()
                WearRpcResponse.ok(req.id)
            }
            WearRpcAction.CLEAR_PLATE -> {
                val printerId = req.printerId ?: throw BadWearRequestException()
                api.post("/api/v1/printers/$printerId/clear-plate")
                clearedPlatePrinters.add(printerId)
                notifyMutated()
                WearRpcResponse.ok(req.id)
            }
            WearRpcAction.START_NEXT -> {
                val printerId = req.printerId ?: throw BadWearRequestException()
                gatewayFor(api).startNextPending(printerId)
                notifyMutated()
                WearRpcResponse.ok(req.id)
            }
            WearRpcAction.HMS_CLEAR -> {
                val printerId = req.printerId ?: throw BadWearRequestException()
                api.post("/api/v1/printers/$printerId/hms/clear")
                notifyMutated()
                WearRpcResponse.ok(req.id)
            }
            WearRpcAction.HMS_ACTION -> {
                val printerId = req.printerId ?: throw BadWearRequestException()
                val printError = req.printError ?: throw BadWearRequestException()
                val hmsAction = req.hmsAction ?: throw BadWearRequestException()
                val body = JSONObject()
                    .put("print_error", printError)
                    .put("action", hmsAction)
                    .apply {
                        req.jobId?.let { put("job_id", it) }
                    }
                api.post("/api/v1/printers/$printerId/hms/execute-action", body.toString())
                notifyMutated()
                WearRpcResponse.ok(req.id)
            }
            WearRpcAction.PLUG_ON,
            WearRpcAction.PLUG_OFF,
            -> {
                req.printerId ?: throw BadWearRequestException()
                val plugId = req.plugId ?: throw BadWearRequestException()
                val action = if (req.action == WearRpcAction.PLUG_ON) "on" else "off"
                val body = JSONObject().put("action", action).toString()
                api.post("/api/v1/smart-plugs/$plugId/control", body)
                notifyMutated()
                WearRpcResponse.ok(req.id)
            }
        }
    }

    private suspend fun getFleet(api: PrintbuddyApiClient): Map<String, Any?> = coroutineScope {
        val rawPrintersBody = api.get("/api/v1/printers/")
        val printersArray = parseJsonArrayOrNull(rawPrintersBody)
            ?: throw ApiException(ApiErrorCode.MALFORMED_RESPONSE, detail = "Expected printer list")
        val rawPrinters = printersArray.toList().mapNotNull { it.asStringMap() }
        val wsStatuses = wsStatusesProvider()

        val pendingDeferred = async {
            try {
                val raw = api.get("/api/v1/queue/", query = mapOf("status" to "pending"))
                val arr = parseJsonArrayOrNull(raw) ?: return@async null
                // Re-filter client-side in case a server ignores `?status=`.
                arr.toList().count { entry ->
                    entry.asStringMap()?.get("status").asNonBlankString()
                        .equals("pending", ignoreCase = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }

        val statuses = rawPrinters.map { printerMap ->
            async {
                val id = printerMap["id"].asIntOrNull() ?: return@async null
                val cached = wsStatuses[id]
                if (cached != null) {
                    applyPlateClearOverride(id, wsStatusToWatchMap(cached, id))
                } else {
                    try {
                        val raw = api.get("/api/v1/printers/$id/status")
                        val map = parseJsonObjectOrNull(raw)?.toMap() ?: return@async null
                        val normalized = normalizeStatusForWatch(map, id)
                        if (normalized["awaiting_plate_clear"].asBoolOrNull() != true) {
                            clearedPlatePrinters.remove(id)
                        }
                        normalized
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }
            }
        }.awaitAll()

        val anyAwaiting = statuses.any { it?.get("awaiting_plate_clear").asBoolOrNull() == true }
        val plateGateDeferred = async {
            if (anyAwaiting) gatewayFor(api).plateGate() else null
        }

        val rows = rawPrinters.mapIndexed { index, printerMap ->
            buildMap<String, Any?> {
                put("printer", sanitizePrinterForWatch(printerMap))
                statuses[index]?.let { put("status", it) }
            }
        }
        val queuePending = pendingDeferred.await()
        val plateGate = plateGateDeferred.await()

        buildMap<String, Any?> {
            put("printers", rows)
            queuePending?.let { put("queuePending", it) }
            plateGate?.let { put("plateGate", it) }
        }
    }

    private suspend fun getServerVersion(api: PrintbuddyApiClient): Map<String, Any?> {
        val existing = synchronized(clientStateLock) {
            if (trackedApi === api) cachedVersion else null
        }
        if (existing != null) return mapOf("version" to existing)

        val fetched = versionLock.withLock {
            val rechecked = synchronized(clientStateLock) {
                if (trackedApi === api) cachedVersion else null
            }
            if (rechecked != null) return@withLock rechecked
            try {
                val raw = api.get("/api/v1/updates/version")
                val obj = parseJsonObjectOrNull(raw) ?: return@withLock null
                val version = if (obj.isNull("version")) {
                    null
                } else {
                    obj.opt("version").asNonBlankString()
                }
                if (version != null) {
                    synchronized(clientStateLock) {
                        if (trackedApi === api) cachedVersion = version
                    }
                    serverVersionSaver(version)
                }
                version
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        return if (fetched != null) mapOf("version" to fetched) else emptyMap()
    }

    private suspend fun getPlug(api: PrintbuddyApiClient, printerId: Int): Map<String, Any?> {
        val raw = api.get("/api/v1/smart-plugs/")
        val arr = parseJsonArrayOrNull(raw)
            ?: throw ApiException(ApiErrorCode.MALFORMED_RESPONSE, detail = "Expected smart plug list")
        val rawById = LinkedHashMap<Int, Map<String, Any?>>()
        val plugs = ArrayList<SmartPlug>()
        for (entry in arr.toList()) {
            val map = entry.asStringMap() ?: continue
            val plug = SmartPlug.fromMap(map) ?: continue
            rawById[plug.id] = stripSecrets(map)
            plugs.add(plug)
        }
        // Matches `:wear`'s `SmartPlug.forPrinterCard` ordering exactly.
        val best = plugs.filter { it.printerId == printerId && it.visibleOnCard }
            .minWithOrNull(
                compareBy<SmartPlug>(
                    { !it.canBeSwitched },
                    { !it.controlsPrinterPower },
                    { !it.enabled },
                    { !it.showOnPrinterCard },
                    { it.id },
                ),
            )
            ?: return emptyMap()

        val status = try {
            val statusRaw = api.get("/api/v1/smart-plugs/${best.id}/status")
            parseJsonObjectOrNull(statusRaw)?.toMap()?.let(::stripSecrets)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.isAuthError || e.isEdgeAccessError) throw e
            null
        } catch (_: Exception) {
            null
        }
        val plugMap = rawById[best.id] ?: return emptyMap()
        return buildMap<String, Any?> {
            put("plug", plugMap)
            status?.let { put("status", it) }
        }
    }

    private suspend fun runQueue(req: WearRpcRequest, api: PrintbuddyApiClient): WearRpcResponse {
        val args = req.args.orEmpty()
        val opWire = args["op"] as? String ?: throw BadWearRequestException()
        val op = WearQueueOp.fromWire(opWire) ?: throw BadWearRequestException()
        // The enclosing action governs watch retry and cold-wake rules, so an op
        // sent under the wrong action must be rejected.
        if (op.rpcAction() != req.action) throw BadWearRequestException()
        val data = gatewayFor(api).run(op, args)
        if (req.action != WearRpcAction.QUEUE_READ) {
            notifyMutated()
        }
        return WearRpcResponse.ok(req.id, stripSecrets(data))
    }

    private fun syncTrackedApi(api: PrintbuddyApiClient) {
        synchronized(clientStateLock) {
            if (trackedApi !== api) {
                trackedApi = api
                fallbackGateway = null
                cachedVersion = null
                clearedPlatePrinters.clear()
            }
        }
    }

    private fun gatewayFor(api: PrintbuddyApiClient): WatchQueueGateway {
        queueGatewayProvider()?.let { return it }
        return synchronized(clientStateLock) {
            if (trackedApi !== api) {
                trackedApi = api
                fallbackGateway = null
                cachedVersion = null
                clearedPlatePrinters.clear()
            }
            fallbackGateway ?: WatchQueueGateway(
                api = api,
                authModeProvider = authModeProvider,
                cachedUserSaver = cachedUserSaver,
            ).also { fallbackGateway = it }
        }
    }

    private fun notifyMutated() {
        try {
            onStateMutated?.invoke()
        } catch (_: Exception) {
            // Best-effort refresh hook; never turn a succeeded command into an RPC error.
        }
    }

    private fun applyPlateClearOverride(
        printerId: Int,
        status: Map<String, Any?>,
    ): Map<String, Any?> {
        if (!clearedPlatePrinters.contains(printerId)) return status
        val awaiting = status["awaiting_plate_clear"].asBoolOrNull() == true
        val state = status["state"].asNonBlankString()?.uppercase()
        val active = status["connected"].asBoolOrNull() == true &&
            state != null &&
            state in ACTIVE_PRINT_STATES
        if (!awaiting || active) {
            clearedPlatePrinters.remove(printerId)
            return status
        }
        return LinkedHashMap(status).apply {
            put("awaiting_plate_clear", false)
        }
    }

    companion object {
        const val ERR_PHONE_UNCONFIGURED = "phone-unconfigured"
        const val ERR_EMPTY_QUEUE = "empty-queue"
        const val ERR_BAD_REQUEST = "bad-request"
        const val ERR_PHONE_ERROR = "phone-error"

        private const val MAX_ERROR_REASON_CHARS = 512

        private val ACTIVE_PRINT_STATES = setOf("RUNNING", "PREPARE", "PAUSE", "PAUSED")

        private val EXTRA_SECRET_KV = Regex(
            """(?i)(access_code|auth_token|external_camera_url|api_url|client_secret|refresh_token|mqtt_password|ha_token)"?\s*[=:]\s*"?[^\s,;}"']+""",
        )
        private val AUTH_HEADER_SECRET = Regex(
            """(?i)\b(Bearer|X-API-Key)\s+[A-Za-z0-9._\-+/=]+""",
        )
        private val URL_USERINFO = Regex("""([A-Za-z][A-Za-z0-9+.\-]*://)[^/\s]+@""")

        internal fun sanitizeErrorReason(detail: String): String {
            var clean = ApiException.redactSecrets(detail)
            clean = EXTRA_SECRET_KV.replace(clean, "$1=[redacted]")
            clean = AUTH_HEADER_SECRET.replace(clean, "$1 [redacted]")
            clean = URL_USERINFO.replace(clean, "$1[redacted]@")
            return if (clean.length > MAX_ERROR_REASON_CHARS) {
                clean.substring(0, MAX_ERROR_REASON_CHARS)
            } else {
                clean
            }
        }
    }
}

private val SECRET_WIRE_KEYS = setOf(
    "access_code",
    "auth_token",
    "external_camera_url",
    "api_url",
    "2fa_challenge",
    "password",
    "api_key",
    "jwt",
    "access_token",
    "refresh_token",
    "client_secret",
    "ha_token",
    "mqtt_password",
    "bearer_token",
)

private val OFFLINE_CLEARED_STATUS_KEYS = setOf(
    "state",
    "current_print",
    "gcode_file",
    "progress",
    "remaining_time",
    "layer_num",
    "total_layers",
    "temperatures",
    "cover_url",
    "stg_cur",
    "stg_cur_name",
    "cooling_fan_speed",
    "big_fan1_speed",
    "big_fan2_speed",
    "left_aux_fan_speed",
    "heatbreak_fan_speed",
    "chamber_light",
    "airduct_mode",
    "speed_level",
    "wifi_signal",
    "door_open",
    "position",
    "z_offset",
    "connection_details",
    "next_pause",
    "drying_state",
)

internal fun stripSecrets(map: Map<String, Any?>): LinkedHashMap<String, Any?> {
    val out = LinkedHashMap<String, Any?>(map.size)
    for ((k, v) in map) {
        if (k.lowercase(Locale.ROOT) in SECRET_WIRE_KEYS || v == null) continue
        out[k] = stripSecretsValue(v)
    }
    return out
}

private fun stripSecretsValue(value: Any?): Any? = when (value) {
    null -> null
    is Map<*, *> -> {
        val out = LinkedHashMap<String, Any?>(value.size)
        for ((k, v) in value) {
            val key = k?.toString() ?: continue
            if (key.lowercase(Locale.ROOT) in SECRET_WIRE_KEYS || v == null) continue
            out[key] = stripSecretsValue(v)
        }
        out
    }
    is Iterable<*> -> value.mapNotNull(::stripSecretsValue)
    else -> value
}

internal fun sanitizePrinterForWatch(raw: Map<String, Any?>): Map<String, Any?> {
    val hasExtCamera = raw["external_camera_enabled"].asBoolOrNull() == true &&
        raw["external_camera_url"].asNonBlankString() != null
    val out = stripSecrets(raw)
    if (hasExtCamera) {
        out["has_external_camera"] = true
    }
    return out
}

/**
 * Strips secrets and renames Printbuddy's `ams[*].tray` key to `trays` when
 * `trays` is absent so the shipped `:wear` app's `AmsUnit.fromMap` reads trays.
 */
internal fun normalizeStatusForWatch(
    raw: Map<String, Any?>,
    fallbackId: Int,
): LinkedHashMap<String, Any?> {
    val out = stripSecrets(raw)
    if (!out.containsKey("id")) {
        out["id"] = fallbackId
    }
    val amsRaw = out["ams"]
    if (amsRaw is Iterable<*>) {
        out["ams"] = amsRaw.map { entry ->
            val unit = entry.asStringMap() ?: return@map entry
            if (!unit.containsKey("trays") && unit.containsKey("tray")) {
                LinkedHashMap(unit).apply {
                    val trays = remove("tray")
                    if (trays != null) put("trays", trays)
                }
            } else {
                unit
            }
        }
    }
    return out
}

internal fun wsStatusToWatchMap(
    status: PrinterStatus,
    fallbackId: Int,
): Map<String, Any?> {
    val raw = status.rawMap
    if (raw != null) {
        val out = normalizeStatusForWatch(raw, fallbackId)
        if (!status.awaitingPlateClear && status.awaitingPlateClearReported == false) {
            out["awaiting_plate_clear"] = false
        }
        // `PrinterStatus.clearedIfOffline()` clears Kotlin fields while keeping `rawMap`.
        if (!status.connected && status.connectedReported == false) {
            out["connected"] = false
            for (key in OFFLINE_CLEARED_STATUS_KEYS) {
                out.remove(key)
            }
        }
        return out
    }
    return buildMap<String, Any?> {
        put("id", if (status.id != 0) status.id else fallbackId)
        status.name?.let { put("name", it) }
        put("connected", status.connected)
        status.state?.let { put("state", it) }
        status.currentPrint?.let { put("current_print", it) }
        status.gcodeFile?.let { put("gcode_file", it) }
        status.progress?.let { put("progress", it) }
        status.remainingTime?.let { put("remaining_time", it) }
        status.layerNum?.let { put("layer_num", it) }
        status.totalLayers?.let { put("total_layers", it) }
        status.stgCurName?.let { put("stg_cur_name", it) }
        put("awaiting_plate_clear", status.awaitingPlateClear)
        if (status.temperatures.isNotEmpty()) {
            put("temperatures", status.temperatures)
        }
        if (status.hmsErrors.isNotEmpty()) {
            put(
                "hms_errors",
                status.hmsErrors.map { err ->
                    buildMap<String, Any?> {
                        err.code?.let { put("code", it) }
                        err.message?.let { put("message", it) }
                        err.attr?.let { put("attr", it) }
                        if (err.actions.isNotEmpty()) put("actions", err.actions)
                        err.jobId?.let { put("job_id", it) }
                        err.fullCode?.let { put("full_code", it) }
                        err.description?.let { put("description", it) }
                    }
                },
            )
        }
        if (status.ams.isNotEmpty()) {
            put(
                "ams",
                status.ams.map { unit ->
                    buildMap<String, Any?> {
                        unit.id?.let { put("id", it) }
                        unit.amsType?.let { put("ams_type", it) }
                        unit.isAmsHt?.let { put("is_ams_ht", it) }
                        put(
                            "trays",
                            unit.trays.map { tray ->
                                buildMap<String, Any?> {
                                    tray.id?.let { put("id", it) }
                                    tray.trayColor?.let { put("tray_color", it) }
                                    tray.trayType?.let { put("tray_type", it) }
                                    tray.traySubBrands?.let { put("tray_sub_brands", it) }
                                    tray.remain?.let { put("remain", it) }
                                    tray.trayInfoIdx?.let { put("tray_info_idx", it) }
                                }
                            },
                        )
                    }
                },
            )
        }
        if (status.vtTray.isNotEmpty()) {
            put(
                "vt_tray",
                status.vtTray.map { tray ->
                    buildMap<String, Any?> {
                        tray.id?.let { put("id", it) }
                        tray.trayColor?.let { put("tray_color", it) }
                        tray.trayType?.let { put("tray_type", it) }
                        tray.traySubBrands?.let { put("tray_sub_brands", it) }
                        tray.remain?.let { put("remain", it) }
                        tray.trayInfoIdx?.let { put("tray_info_idx", it) }
                    }
                },
            )
        }
    }
}
