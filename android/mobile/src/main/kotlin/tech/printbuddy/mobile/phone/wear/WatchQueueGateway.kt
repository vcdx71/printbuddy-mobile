package tech.printbuddy.mobile.phone.wear

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import org.json.JSONArray
import org.json.JSONObject
import tech.printbuddy.mobile.phone.data.model.ArchiveItem
import tech.printbuddy.mobile.phone.data.model.ColorNameCatalog
import tech.printbuddy.mobile.phone.data.model.FilamentMapping
import tech.printbuddy.mobile.phone.data.model.FilamentRequirement
import tech.printbuddy.mobile.phone.data.model.PrinterStatus
import tech.printbuddy.mobile.phone.data.model.QueueItem
import tech.printbuddy.mobile.phone.data.model.QueueItemStatusKind
import tech.printbuddy.mobile.phone.data.model.QueueListResponse
import tech.printbuddy.mobile.phone.data.model.QueueUpdateRequest
import tech.printbuddy.mobile.phone.data.model.asBoolOrNull
import tech.printbuddy.mobile.phone.data.model.asIntOrNull
import tech.printbuddy.mobile.phone.data.model.asList
import tech.printbuddy.mobile.phone.data.model.asNonBlankString
import tech.printbuddy.mobile.phone.data.model.asStringMap
import tech.printbuddy.mobile.phone.data.model.gateBlockedModels
import tech.printbuddy.mobile.phone.data.model.gateBlockedPrinters
import tech.printbuddy.mobile.phone.data.model.parseJsonArrayOrNull
import tech.printbuddy.mobile.phone.data.model.parseJsonObjectOrNull
import tech.printbuddy.mobile.phone.data.model.toList
import tech.printbuddy.mobile.phone.data.model.toMap
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.net.PrintbuddyApiClient
import tech.printbuddy.mobile.phone.data.net.WatchWireCodec
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.Permissions
import tech.printbuddy.mobile.phone.data.store.PhoneStore

/**
 * Thrown when a watch RPC omits a required argument or pairs a queue operation
 * with an incompatible enclosing [WearRpcAction]. Mapped to `"bad-request"`.
 */
internal class BadWearRequestException(message: String = "bad-request") :
    IllegalArgumentException(message)

/**
 * Thrown when `startNext` finds no eligible pending job for the target printer.
 * Mapped to `"empty-queue"`, which `:wear` turns into `EmptyQueueException`.
 */
internal class EmptyWearQueueException : IllegalStateException("empty-queue")

/**
 * Serves all 14 [WearQueueOp] operations for the phone-side Wear relay by
 * talking directly to [PrintbuddyApiClient].
 *
 * Rows are trimmed via [QueueItem.trimForWatchList] (<= 22 keys) and
 * [QueueItem.trimForWatchHistory] (<= 6 keys), and encoded `list` / `history`
 * payloads are capped strictly below 90 KB (including response envelope
 * headroom) so responses stay comfortably inside the Wear OS `MessageClient`
 * 100 KB limit even with 150+ queued jobs.
 */
class WatchQueueGateway internal constructor(
    private val api: PrintbuddyApiClient,
    private val authModeProvider: () -> AuthMode,
    private val cachedUserSaver: (CurrentUser?) -> Unit,
    private val maxEncodedResponseBytes: Int = MAX_WATCH_RESPONSE_BYTES,
) {
    constructor(api: PrintbuddyApiClient, store: PhoneStore) : this(
        api = api,
        authModeProvider = { store.loadProfile()?.authMode ?: api.authMode },
        cachedUserSaver = store::saveCurrentUser,
    )

    private val meLock = Mutex()
    private val probeLock = Mutex()

    @Volatile
    private var cachedMe: CurrentUser? = null

    @Volatile
    private var cachedFilamentPolicies: List<Any?>? = null

    @Volatile
    private var lastPlateGate: Boolean? = null

    @Volatile
    private var reviewGateObserved: Boolean? = null

    @Volatile
    private var hasHistoryRoute: Boolean? = null

    @Volatile
    private var duplicateRouteAbsent: Boolean = false

    /** Dispatches a raw wire [op] string and its parameter map. */
    suspend fun handle(op: String, params: Map<String, Any?> = emptyMap()): Map<String, Any?> {
        val parsed = WearQueueOp.fromWire(op) ?: throw BadWearRequestException()
        return run(parsed, params)
    }

    /** Dispatches a validated [WearQueueOp] and its parameter map. */
    suspend fun run(op: WearQueueOp, params: Map<String, Any?> = emptyMap()): Map<String, Any?> {
        return when (op) {
            WearQueueOp.LIST -> list()
            WearQueueOp.HISTORY -> {
                val limit = requireInt(params, "limit")
                if (limit <= 0) throw BadWearRequestException()
                history(limit.coerceAtMost(MAX_HISTORY_LIMIT))
            }
            WearQueueOp.MAPPING -> mapping(
                itemId = requireInt(params, "itemId"),
                printerId = requireInt(params, "printerId"),
            )
            WearQueueOp.REORDER -> {
                val ids = requireIntList(params, "ids", allowCoerce = false)
                reorder(ids)
                emptyMap()
            }
            WearQueueOp.START -> {
                val itemId = requireInt(params, "itemId")
                val printerId = optionalInt(params, "printerId")
                val mapping = if (params.containsKey("mapping") && params["mapping"] != null) {
                    requireIntList(params, "mapping", allowCoerce = true)
                } else {
                    null
                }
                start(itemId, printerId, mapping)
                emptyMap()
            }
            WearQueueOp.SAVE_MAPPING -> {
                val itemId = requireInt(params, "itemId")
                val mapping = requireIntList(params, "mapping", allowCoerce = true)
                saveMapping(itemId, mapping)
                emptyMap()
            }
            WearQueueOp.CANCEL -> {
                cancel(requireInt(params, "itemId"))
                emptyMap()
            }
            WearQueueOp.STOP -> {
                stop(requireInt(params, "itemId"))
                emptyMap()
            }
            WearQueueOp.DELETE -> mapOf("deleted" to delete(requireInt(params, "itemId")))
            WearQueueOp.DUPLICATE -> duplicate(requireInt(params, "itemId"))
            WearQueueOp.RESUME_PRINTER -> mapOf(
                "restored" to resumePrinter(requireInt(params, "printerId")),
            )
            WearQueueOp.RESUME_MODEL -> {
                val model = (params["model"] as? String)?.takeIf { it.isNotBlank() }
                    ?: throw BadWearRequestException()
                resumeModel(model)
                emptyMap()
            }
            WearQueueOp.CLEAR_HISTORY -> clearHistory()
            WearQueueOp.REREAD_AMS -> {
                rereadAms(requireInt(params, "printerId"))
                emptyMap()
            }
        }
    }

    /**
     * Reads `require_plate_clear` from `GET /api/v1/settings/`, falling back to
     * `GET /api/v1/settings/ui-preferences` when a session lacks `settings:read`.
     * Keeps the last known value on failure and returns `null` while still unknown.
     */
    internal suspend fun plateGate(): Boolean? {
        var settings = fetchSettings()
        if (!settings.containsKey(K_REQUIRE_PLATE_CLEAR)) {
            settings = fetchUiPreferences()
        }
        if (settings.containsKey(K_REQUIRE_PLATE_CLEAR)) {
            lastPlateGate = settings[K_REQUIRE_PLATE_CLEAR].asBoolOrNull() ?: false
        }
        return lastPlateGate
    }

    /**
     * Starts the next eligible pending job for [printerId] (the watch's
     * `startNext` shortcut). Prefers jobs already targeted to [printerId] over
     * unassigned jobs, ordered by ascending `position` then `id`, skipping
     * cross-model variants. Throws [EmptyWearQueueException] if none match.
     */
    internal suspend fun startNextPending(printerId: Int) {
        val pendingRows = fetchRows("pending")
        val candidate = pendingRows.mapNotNull(QueueItem::fromMap)
            .filter {
                it.statusKind == QueueItemStatusKind.PENDING &&
                    !it.isCrossModel &&
                    (it.printerId == printerId || it.printerId == null)
            }
            .minWithOrNull(
                compareBy<QueueItem>(
                    { if (it.printerId == printerId) 0 else 1 },
                    { it.position },
                    { it.id },
                ),
            )
            ?: throw EmptyWearQueueException()
        if (candidate.printerId == null) {
            startOnPrinter(candidate, printerId, mapping = null)
        } else {
            api.post("/api/v1/queue/${candidate.id}/start")
        }
    }

    private suspend fun list(): Map<String, Any?> = coroutineScope {
        val pendingDeferred = async { fetchRows("pending") }
        val printingDeferred = async { fetchRows("printing") }
        val pending = pendingDeferred.await()
        val printing = printingDeferred.await()

        // A job starting between the two calls appears in both; `printing` wins.
        val byId = LinkedHashMap<Int, Map<String, Any?>>(pending.size + printing.size)
        for (row in pending) {
            row["id"].asIntOrNull()?.let { byId[it] = row }
        }
        for (row in printing) {
            row["id"].asIntOrNull()?.let { byId[it] = row }
        }
        val items = QueueListResponse.sortActiveQueue(byId.values.mapNotNull(QueueItem::fromMap))

        val me = currentUser()
        val authMode = authModeProvider()
        val awaiting = queueAwaitingReview(reviewGate = true, me = me, authMode = authMode) &&
            reviewGate()
        val mayResume = me?.can(Permissions.QUEUE_UPDATE_ALL, authMode) ?: true

        val blockedDeferred = async {
            if (!mayResume) {
                emptyList()
            } else {
                try {
                    val skipped = fetchRows("skipped").mapNotNull(QueueItem::fromMap)
                    gateBlockedPrinters(skipped) { id -> "#$id" }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: ApiException) {
                    emptyList()
                }
            }
        }
        val plateDeferred = async { plateGate() }

        val blocked = blockedDeferred.await()
        val blockedModels = if (mayResume) gateBlockedModels(items) else emptyList()
        val mayDuplicate = (me?.can(Permissions.QUEUE_CREATE, authMode) ?: true) &&
            !duplicateRouteAbsent
        val plate = plateDeferred.await() ?: false

        val startable = items.filter {
            mayStartQueuedJob(
                createdById = it.createdById,
                printerId = it.printerId,
                awaitingReview = awaiting,
                authMode = authMode,
                me = me,
            )
        }.map { it.id }

        val claims = items.filter {
            queueStartClaims(
                createdById = it.createdById,
                authMode = authMode,
                me = me,
            )
        }.map { it.id }

        val blockedMaps = blocked.map { p ->
            mapOf("printerId" to p.printerId, "name" to p.name, "skipped" to p.skipped)
        }
        val blockedModelMaps = blockedModels.map { m ->
            mapOf("model" to m.model, "waiting" to m.waiting)
        }
        val trimmed = items.map { it.trimForWatchList() }

        capListPayload(
            trimmedItems = trimmed,
            startable = startable,
            claims = claims,
            mayDuplicate = mayDuplicate,
            awaitingReview = awaiting,
            plateGate = plate,
            blocked = blockedMaps,
            blockedModels = blockedModelMaps,
        )
    }

    private suspend fun history(limit: Int): Map<String, Any?> {
        val page = fetchHistoryPage(limit)
        var items = page.items
        if (!page.serverOrdered) {
            items = items.sortedByDescending { item ->
                DateTimeUtils.parseUtcEpochMillis(item.completedAt ?: item.createdAt) ?: 0L
            }
        }
        val me = currentUser()
        val authMode = authModeProvider()
        val shown = items.take(limit)
        val trimmed = shown.map { it.trimForWatchHistory() }
        val removable = shown.filter {
            canModifyOwned(
                me = me,
                all = Permissions.QUEUE_DELETE_ALL,
                own = Permissions.QUEUE_DELETE_OWN,
                createdById = it.createdById,
                authMode = authMode,
            )
        }.map { it.id }
        val mayClear = me?.can(Permissions.QUEUE_DELETE_ALL, authMode) ?: true

        return capHistoryPayload(
            trimmedItems = trimmed,
            total = page.total,
            removable = removable,
            mayClear = mayClear,
        )
    }

    private suspend fun mapping(itemId: Int, printerId: Int): Map<String, Any?> = coroutineScope {
        val row = fetchItemRow(itemId)
        val item = QueueItem.fromMap(row)
            ?: throw ApiException(ApiErrorCode.BAD_RESPONSE, detail = "Invalid queue item")
        val plateId = item.plateId ?: 1

        val reqsDeferred = async {
            val path = when {
                item.archiveId != null -> "/api/v1/archives/${item.archiveId}/filament-requirements"
                item.libraryFileId != null ->
                    "/api/v1/library/files/${item.libraryFileId}/filament-requirements"
                else -> return@async emptyMap<String, Any?>()
            }
            try {
                val raw = api.get(path, query = mapOf("plate_id" to plateId))
                parseJsonObjectOrNull(raw)?.toMap().orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.isAuthError || e.isEdgeAccessError) throw e
                emptyMap()
            }
        }
        val statusDeferred = async {
            try {
                val raw = api.get("/api/v1/printers/$printerId/status")
                parseJsonObjectOrNull(raw)?.toMap()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.isAuthError || e.isEdgeAccessError) throw e
                null
            }
        }
        val remainDeferred = async {
            try {
                val raw = api.get("/api/v1/printers/$printerId/inventory-remain")
                parseJsonObjectOrNull(raw)?.toMap()
            } catch (e: CancellationException) {
                throw e
            } catch (_: ApiException) {
                null
            }
        }
        val settingsDeferred = async { fetchSettings() }
        val slicerDeferred = async { fetchSlicerMapping(item.archiveId, printerId) }
        val meDeferred = async { currentUser() }

        val requirementsBody = reqsDeferred.await()
        val rawStatus = statusDeferred.await()
        val parsedStatus = rawStatus?.let { PrinterStatus.fromMap(it, fallbackId = printerId) }
        val statusForWatch = rawStatus?.let { normalizeStatusForWatch(it, printerId) }
        val requirements = FilamentRequirement.parseList(requirementsBody)
        val loaded = FilamentMapping.buildLoadedFilaments(parsedStatus)

        val wantedIds = requirements.mapNotNull { it.trayInfoIdx }.toSet()
        val wantedHexes = buildSet<String> {
            for (req in requirements) {
                sixHexLower(req.color)?.let(::add)
            }
            for (f in loaded) {
                sixHexLower(f.color)?.let(::add)
            }
        }

        val namesDeferred = async { fetchFilamentNames(wantedIds) }
        val colorsDeferred = async { fetchColorNames(wantedHexes) }

        val remain = remainDeferred.await()
        val settings = settingsDeferred.await()
        val slicerMapping = slicerDeferred.await()
        meDeferred.await()
        val filamentPolicies = cachedFilamentPolicies
        val filamentNames = namesDeferred.await()
        val colors = colorsDeferred.await()

        buildMap<String, Any?> {
            put("item", item.trimForWatchList())
            put("requirements", requirementsBody)
            statusForWatch?.let { put("status", it) }
            remain?.let { put("remain", it) }
            put("preferLowest", settings["prefer_lowest_filament"].asBoolOrNull() ?: false)
            filamentPolicies?.let { put("filamentPolicies", it) }
            slicerMapping?.let { put("slicerMapping", it) }
            put("filamentNames", filamentNames)
            put("colors", colors)
        }
    }

    private suspend fun reorder(ids: List<Int>) {
        val items = JSONArray().apply {
            ids.forEachIndexed { index, id ->
                put(JSONObject().put("id", id).put("position", index + 1))
            }
        }
        api.post("/api/v1/queue/reorder", JSONObject().put("items", items).toString())
    }

    private suspend fun start(itemId: Int, printerId: Int?, mapping: List<Int>?) {
        val item = QueueItem.fromMap(fetchItemRow(itemId))
            ?: throw ApiException(ApiErrorCode.BAD_RESPONSE, detail = "Invalid queue item")
        val asItStands = item.isCrossModel ||
            printerId == null ||
            queueStartClaims(
                createdById = item.createdById,
                authMode = authModeProvider(),
                me = currentUser(),
            )
        if (asItStands) {
            api.post("/api/v1/queue/$itemId/start")
            return
        }
        startOnPrinter(item, printerId, mapping)
    }

    private suspend fun startOnPrinter(item: QueueItem, printerId: Int, mapping: List<Int>?) {
        val moved = item.printerId != printerId
        if (moved) {
            // Clear target_model alongside printer_id because Printbuddy rejects holding both (400).
            val body = QueueUpdateRequest(
                printerId = printerId,
                clearTargetModel = true,
            ).toJson().toString()
            api.patch("/api/v1/queue/${item.id}", body)
        }
        try {
            if (!mapping.isNullOrEmpty()) {
                saveMapping(item.id, mapping)
            }
            api.post("/api/v1/queue/${item.id}/start")
        } catch (e: Throwable) {
            if (moved) {
                restoreAssignment(item)
            }
            throw e
        }
    }

    private suspend fun restoreAssignment(item: QueueItem) {
        try {
            withContext(NonCancellable) {
                val body = JSONObject().apply {
                    put("printer_id", item.printerId ?: JSONObject.NULL)
                    put("target_model", item.targetModel ?: JSONObject.NULL)
                    put("ams_mapping", item.amsMapping?.let(::JSONArray) ?: JSONObject.NULL)
                }
                api.patch("/api/v1/queue/${item.id}", body.toString())
            }
        } catch (_: Exception) {
            // Best-effort rollback: the caller must see the original start failure.
        }
    }

    private suspend fun saveMapping(itemId: Int, mapping: List<Int>) {
        val body = JSONObject().put("ams_mapping", JSONArray(mapping)).toString()
        api.patch("/api/v1/queue/$itemId", body)
    }

    private suspend fun cancel(itemId: Int) {
        api.post("/api/v1/queue/$itemId/cancel")
    }

    private suspend fun stop(itemId: Int) {
        api.post("/api/v1/queue/$itemId/stop")
    }

    private suspend fun delete(itemId: Int): Boolean {
        val raw = api.delete("/api/v1/queue/$itemId")
        val obj = parseJsonObjectOrNull(raw)
        return obj == null || obj.opt("deleted") != false
    }

    private suspend fun duplicate(itemId: Int): Map<String, Any?> {
        val body = JSONObject().put("item_ids", JSONArray().put(itemId)).toString()
        val raw = try {
            api.post("/api/v1/queue/duplicate", body)
        } catch (e: ApiException) {
            if (e.isRouteAbsent) duplicateRouteAbsent = true
            throw e
        }
        val obj = parseJsonObjectOrNull(raw)
            ?: throw ApiException(ApiErrorCode.BAD_RESPONSE, detail = "Invalid duplicate response")
        val createdRaw = if (obj.isNull("created_ids")) null else obj.opt("created_ids") as? JSONArray
        val skippedRaw = if (obj.isNull("skipped_count")) null else obj.opt("skipped_count").asIntOrNull()
        if (createdRaw == null || skippedRaw == null) {
            throw ApiException(ApiErrorCode.BAD_RESPONSE, detail = "Invalid duplicate response")
        }
        return mapOf("created" to createdRaw.length(), "skipped" to skippedRaw)
    }

    private suspend fun resumePrinter(printerId: Int): Int {
        val raw = api.post("/api/v1/queue/printer/$printerId/resume")
        val obj = parseJsonObjectOrNull(raw)
        return obj?.takeIf { !it.isNull("restored") }?.opt("restored").asIntOrNull() ?: 0
    }

    private suspend fun resumeModel(model: String) {
        val encoded = encodePathSegment(model)
        api.post("/api/v1/queue/model/$encoded/resume")
    }

    private suspend fun clearHistory(): Map<String, Any?> {
        if (hasHistoryRoute != false) {
            try {
                val raw = api.post("/api/v1/queue/history/clear")
                hasHistoryRoute = true
                val obj = parseJsonObjectOrNull(raw)
                val cleared = obj?.takeIf { !it.isNull("cleared") }?.opt("cleared").asIntOrNull() ?: 0
                val kept = obj?.takeIf { !it.isNull("kept") }?.opt("kept").asIntOrNull() ?: 0
                return mapOf("cleared" to cleared, "kept" to kept)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                val status = e.statusCode
                if (hasHistoryRoute == true || status == null || status !in HISTORY_ROUTE_MISSING_STATUSES) {
                    throw e
                }
                hasHistoryRoute = false
            }
        }
        val legacy = fetchLegacyHistory()
        var cleared = 0
        var kept = 0
        for (item in legacy) {
            if (delete(item.id)) cleared++ else kept++
        }
        return mapOf("cleared" to cleared, "kept" to kept)
    }

    private suspend fun rereadAms(printerId: Int) {
        api.post("/api/v1/printers/$printerId/refresh-status")
    }

    private data class HistoryPage(
        val items: List<QueueItem>,
        val total: Int,
        val serverOrdered: Boolean,
    )

    private suspend fun fetchHistoryPage(limit: Int): HistoryPage {
        if (hasHistoryRoute != false) {
            try {
                // Printbuddy requires both `limit` and `offset` on `/queue/history`.
                val raw = api.get(
                    "/api/v1/queue/history",
                    query = mapOf(
                        "sort_by" to "date",
                        "reverse" to false,
                        "limit" to limit,
                        "offset" to 0,
                    ),
                )
                hasHistoryRoute = true
                val trimmed = raw.trimStart()
                if (trimmed.startsWith('[')) {
                    val arr = parseJsonArrayOrNull(trimmed)
                        ?: throw ApiException(ApiErrorCode.MALFORMED_RESPONSE)
                    val items = arr.toList().mapNotNull { it.asStringMap()?.let(QueueItem::fromMap) }
                    return HistoryPage(items = items, total = items.size, serverOrdered = false)
                }
                val obj = parseJsonObjectOrNull(trimmed)
                    ?: throw ApiException(ApiErrorCode.MALFORMED_RESPONSE)
                val map = obj.toMap()
                val items = map["items"].asList().mapNotNull { it.asStringMap()?.let(QueueItem::fromMap) }
                val total = map["total"].asIntOrNull() ?: items.size
                return HistoryPage(items = items, total = total, serverOrdered = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                val status = e.statusCode
                if (hasHistoryRoute == true || status == null || status !in HISTORY_ROUTE_MISSING_STATUSES) {
                    throw e
                }
                hasHistoryRoute = false
            }
        }
        val items = fetchLegacyHistory()
        return HistoryPage(items = items, total = items.size, serverOrdered = false)
    }

    private suspend fun fetchLegacyHistory(): List<QueueItem> = coroutineScope {
        LEGACY_HISTORY_STATUSES.map { status ->
            async { fetchRows(status).mapNotNull(QueueItem::fromMap) }
        }.awaitAll().flatten()
    }

    private suspend fun fetchRows(status: String): List<Map<String, Any?>> {
        val raw = api.get("/api/v1/queue/", query = mapOf("status" to status))
        val arr = parseJsonArrayOrNull(raw)
            ?: throw ApiException(ApiErrorCode.MALFORMED_RESPONSE, detail = "Expected queue list")
        return arr.toList().mapNotNull { it.asStringMap() }
    }

    private suspend fun fetchItemRow(itemId: Int): Map<String, Any?> {
        val raw = api.get("/api/v1/queue/$itemId")
        val obj = parseJsonObjectOrNull(raw)
            ?: throw ApiException(ApiErrorCode.BAD_RESPONSE, detail = "Invalid queue item")
        return obj.toMap()
    }

    private suspend fun currentUser(): CurrentUser? {
        cachedMe?.let { return it }
        if (authModeProvider() == AuthMode.NONE) return null
        return meLock.withLock {
            cachedMe?.let { return@withLock it }
            if (authModeProvider() == AuthMode.NONE) return@withLock null
            try {
                val raw = api.get("/api/v1/auth/me")
                val obj = parseJsonObjectOrNull(raw) ?: return@withLock null
                val map = obj.toMap()
                val user = CurrentUser.fromMap(map) ?: return@withLock null
                val policies = (map["filament_policies"] as? Iterable<*>)?.toList()
                cachedFilamentPolicies = policies
                cachedMe = user
                cachedUserSaver(user)
                user
            } catch (e: CancellationException) {
                throw e
            } catch (_: ApiException) {
                // Unknown identity permits actions and leaves enforcement to the server.
                null
            }
        }
    }

    private suspend fun reviewGate(): Boolean {
        reviewGateObserved?.let { return it }
        return probeLock.withLock {
            reviewGateObserved?.let { return@withLock it }
            try {
                val raw = api.get("/api/v1/printers/")
                val first = parseJsonArrayOrNull(raw)?.optJSONObject(0)
                if (first != null) {
                    val present = first.has("wear_cost_per_hour")
                    reviewGateObserved = present
                    present
                } else {
                    false
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: ApiException) {
                false
            }
        }
    }

    private suspend fun fetchSettings(): Map<String, Any?> = try {
        val raw = api.get("/api/v1/settings/")
        parseJsonObjectOrNull(raw)?.toMap().orEmpty()
    } catch (e: CancellationException) {
        throw e
    } catch (_: ApiException) {
        emptyMap()
    }

    private suspend fun fetchUiPreferences(): Map<String, Any?> = try {
        val raw = api.get("/api/v1/settings/ui-preferences")
        parseJsonObjectOrNull(raw)?.toMap().orEmpty()
    } catch (e: CancellationException) {
        throw e
    } catch (_: ApiException) {
        emptyMap()
    }

    private suspend fun fetchSlicerMapping(archiveId: Int?, printerId: Int): List<Int>? {
        if (archiveId == null) return null
        return try {
            val raw = api.get("/api/v1/archives/$archiveId")
            val obj = parseJsonObjectOrNull(raw) ?: return null
            val saved = ArchiveItem.fromMap(obj.toMap())?.slicerAmsMapping ?: return null
            if (saved.printerId == printerId && saved.mapping.isNotEmpty()) saved.mapping else null
        } catch (e: CancellationException) {
            throw e
        } catch (_: ApiException) {
            null
        }
    }

    private suspend fun fetchFilamentNames(ids: Set<String>): Map<String, String> = coroutineScope {
        if (ids.isEmpty()) return@coroutineScope emptyMap()
        val builtinDeferred = async {
            try {
                val raw = api.get("/api/v1/cloud/builtin-filaments")
                val arr = parseJsonArrayOrNull(raw) ?: return@async emptyMap<String, String>()
                buildMap<String, String> {
                    for (entry in arr.toList()) {
                        val m = entry.asStringMap() ?: continue
                        val id = m["filament_id"].asNonBlankString() ?: continue
                        val name = m["name"].asNonBlankString() ?: continue
                        put(id, name)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: ApiException) {
                emptyMap()
            }
        }
        val cloudDeferred = async {
            try {
                val raw = api.get("/api/v1/cloud/filament-id-map")
                val obj = parseJsonObjectOrNull(raw) ?: return@async emptyMap<String, String>()
                buildMap<String, String> {
                    for ((k, v) in obj.toMap()) {
                        val name = v.asNonBlankString() ?: continue
                        put(k, name)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: ApiException) {
                emptyMap()
            }
        }
        val merged = LinkedHashMap<String, String>(builtinDeferred.await())
        merged.putAll(cloudDeferred.await())
        buildMap<String, String> {
            for (id in ids) {
                merged[id]?.let { put(id, it) }
            }
        }
    }

    private suspend fun fetchColorNames(wantedHexes: Set<String>): Map<String, Any?> {
        if (wantedHexes.isEmpty()) {
            return mapOf(
                "colors" to emptyMap<String, String>(),
                "by_material" to emptyMap<String, String>(),
            )
        }
        val catalog = try {
            val raw = api.get("/api/v1/inventory/colors/map")
            parseJsonObjectOrNull(raw)?.let(ColorNameCatalog::fromJson) ?: ColorNameCatalog.EMPTY
        } catch (e: CancellationException) {
            throw e
        } catch (_: ApiException) {
            ColorNameCatalog.EMPTY
        }
        val byHex = catalog.byHex.filterKeys { it in wantedHexes }
        val byMaterial = catalog.byMaterial.filterKeys { key ->
            val cut = key.lastIndexOf('|')
            cut > 0 && key.substring(cut + 1) in wantedHexes
        }
        return mapOf("colors" to byHex, "by_material" to byMaterial)
    }

    /**
     * Ensures the encoded `list` response fits strictly under
     * [maxEncodedResponseBytes] (including envelope overhead):
     * 1. Returns the full 22-key trimmed list when it already fits.
     * 2. Shrinks non-essential per-row fields `:wear` does not read in `list`
     *    (compacting `variants` to a 1-element marker, truncating long names,
     *    and dropping unused metadata keys while keeping every row).
     * 3. Drops `ams_mapping` (fetched fresh on `mapping`) if still over.
     * 4. Binary-searches the longest prefix if still over, keeping printing and
     *    lowest-position jobs first.
     */
    private fun capListPayload(
        trimmedItems: List<Map<String, Any?>>,
        startable: List<Int>,
        claims: List<Int>,
        mayDuplicate: Boolean,
        awaitingReview: Boolean,
        plateGate: Boolean,
        blocked: List<Map<String, Any?>>,
        blockedModels: List<Map<String, Any?>>,
    ): Map<String, Any?> {
        fun assemble(rows: List<Map<String, Any?>>, filterIds: Boolean): Map<String, Any?> {
            val keptIds = if (filterIds) {
                rows.mapNotNullTo(HashSet(rows.size)) { it["id"].asIntOrNull() }
            } else {
                null
            }
            return mapOf(
                "items" to rows,
                "startable" to if (keptIds == null) startable else startable.filter { it in keptIds },
                "claims" to if (keptIds == null) claims else claims.filter { it in keptIds },
                "mayDuplicate" to mayDuplicate,
                "awaitingReview" to awaitingReview,
                "plateGate" to plateGate,
                "blocked" to blocked,
                "blockedModels" to blockedModels,
            )
        }

        val initial = assemble(trimmedItems, filterIds = false)
        if (fitsResponseBudget(initial)) return initial

        val compact = trimmedItems.map { compactWatchListRow(it, dropAmsMapping = false) }
        val compactPayload = assemble(compact, filterIds = false)
        if (fitsResponseBudget(compactPayload)) return compactPayload

        val slimmer = compact.map { compactWatchListRow(it, dropAmsMapping = true) }
        val slimmerPayload = assemble(slimmer, filterIds = false)
        if (fitsResponseBudget(slimmerPayload)) return slimmerPayload

        var low = 0
        var high = slimmer.size
        var best = assemble(emptyList(), filterIds = true)
        while (low <= high) {
            val mid = (low + high) ushr 1
            val candidate = assemble(slimmer.subList(0, mid), filterIds = true)
            if (fitsResponseBudget(candidate)) {
                best = candidate
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return best
    }

    private fun capHistoryPayload(
        trimmedItems: List<Map<String, Any?>>,
        total: Int,
        removable: List<Int>,
        mayClear: Boolean,
    ): Map<String, Any?> {
        fun assemble(rows: List<Map<String, Any?>>, filterIds: Boolean): Map<String, Any?> {
            val keptIds = if (filterIds) {
                rows.mapNotNullTo(HashSet(rows.size)) { it["id"].asIntOrNull() }
            } else {
                null
            }
            return mapOf(
                "items" to rows,
                "total" to total,
                "removable" to if (keptIds == null) removable else removable.filter { it in keptIds },
                "mayClear" to mayClear,
            )
        }

        val initial = assemble(trimmedItems, filterIds = false)
        if (fitsResponseBudget(initial)) return initial

        val truncated = trimmedItems.map { row ->
            LinkedHashMap(row).apply {
                truncateStringEntry(this, "archive_name", MAX_COMPACT_NAME_CHARS)
                truncateStringEntry(this, "library_file_name", MAX_COMPACT_NAME_CHARS)
                truncateStringEntry(this, "printer_name", MAX_COMPACT_NAME_CHARS)
            }
        }
        val truncatedPayload = assemble(truncated, filterIds = false)
        if (fitsResponseBudget(truncatedPayload)) return truncatedPayload

        var low = 0
        var high = truncated.size
        var best = assemble(emptyList(), filterIds = true)
        while (low <= high) {
            val mid = (low + high) ushr 1
            val candidate = assemble(truncated.subList(0, mid), filterIds = true)
            if (fitsResponseBudget(candidate)) {
                best = candidate
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return best
    }

    private fun fitsResponseBudget(data: Map<String, Any?>): Boolean {
        val envelope = WearRpcResponse.ok(ENVELOPE_PROBE_ID, data).encode()
        return WatchWireCodec.encodeMap(envelope).size + ENVELOPE_HEADROOM_BYTES <
            maxEncodedResponseBytes
    }

    companion object {
        // Strictly under 90 KB so the full reply stays well below Wear's 100 KB MessageClient cap.
        const val MAX_WATCH_RESPONSE_BYTES = 90_000

        private const val ENVELOPE_HEADROOM_BYTES = 512

        private const val MAX_HISTORY_LIMIT = 500
        private const val MAX_COMPACT_NAME_CHARS = 72
        private const val K_REQUIRE_PLATE_CLEAR = "require_plate_clear"
        private const val ENVELOPE_PROBE_ID = "0000000000000000-0000000000000000"

        private val HISTORY_ROUTE_MISSING_STATUSES = setOf(404, 405, 422)
        private val LEGACY_HISTORY_STATUSES = listOf("completed", "failed", "skipped", "cancelled")

        // Keys kept in the 22-key trim that `:wear`'s `QueueItem.fromMap` does not inspect in `list`.
        private val LIST_DROPPABLE_KEYS = setOf(
            "created_by_id",
            "plate_id",
            "nozzle_rack_choice",
            "completed_at",
            "created_at",
        )

        private fun compactWatchListRow(
            row: Map<String, Any?>,
            dropAmsMapping: Boolean,
        ): Map<String, Any?> {
            val out = LinkedHashMap<String, Any?>(row.size)
            for ((k, v) in row) {
                if (v == null || k in LIST_DROPPABLE_KEYS) continue
                if (dropAmsMapping && k == "ams_mapping") continue
                when (k) {
                    "variants" -> {
                        if (v is Iterable<*> && v.iterator().hasNext()) {
                            // `:wear` only checks `variants.isNotEmpty()` to detect cross-model jobs.
                            out[k] = listOf(1)
                        }
                    }
                    "archive_name", "library_file_name", "printer_name" -> {
                        val s = v.toString()
                        out[k] = if (s.length > MAX_COMPACT_NAME_CHARS) {
                            s.substring(0, MAX_COMPACT_NAME_CHARS)
                        } else {
                            s
                        }
                    }
                    else -> out[k] = v
                }
            }
            if (dropAmsMapping && out.containsKey("archive_name")) {
                out.remove("library_file_name")
            }
            return out
        }

        private fun truncateStringEntry(
            map: MutableMap<String, Any?>,
            key: String,
            maxChars: Int,
        ) {
            val s = map[key] as? String ?: return
            if (s.length > maxChars) {
                map[key] = s.substring(0, maxChars)
            }
        }

        internal fun queueAwaitingReview(
            reviewGate: Boolean,
            me: CurrentUser?,
            authMode: AuthMode,
        ): Boolean = reviewGate &&
            me != null &&
            !me.can(Permissions.QUEUE_START_UNREVIEWED, authMode) &&
            !me.can(Permissions.QUEUE_UPDATE_ALL, authMode)

        internal fun queueStartClaims(
            createdById: Int?,
            authMode: AuthMode,
            me: CurrentUser?,
        ): Boolean {
            if (createdById != null || authMode == AuthMode.API_KEY) return false
            return me != null && !me.can(Permissions.QUEUE_UPDATE_ALL, authMode)
        }

        internal fun mayStartQueuedJob(
            createdById: Int?,
            printerId: Int?,
            awaitingReview: Boolean,
            authMode: AuthMode,
            me: CurrentUser?,
        ): Boolean {
            if (awaitingReview) return false
            if (authMode == AuthMode.API_KEY) {
                return me?.can(Permissions.QUEUE_UPDATE_ALL, authMode) ?: true
            }
            if (me == null || me.can(Permissions.QUEUE_UPDATE_ALL, authMode)) return true
            if (!me.can(Permissions.QUEUE_UPDATE_OWN, authMode)) return false
            return createdById == me.id || (createdById == null && printerId != null)
        }

        internal fun canModifyOwned(
            me: CurrentUser?,
            all: String,
            own: String,
            createdById: Int?,
            authMode: AuthMode,
        ): Boolean {
            if (me == null || me.can(all, authMode)) return true
            if (!me.can(own, authMode)) return false
            return createdById != null && createdById == me.id
        }

        private fun requireInt(params: Map<String, Any?>, key: String): Int =
            params[key].asStrictIntOrNull() ?: throw BadWearRequestException()

        private fun optionalInt(params: Map<String, Any?>, key: String): Int? {
            if (!params.containsKey(key) || params[key] == null) return null
            return params[key].asStrictIntOrNull() ?: throw BadWearRequestException()
        }

        private fun requireIntList(
            params: Map<String, Any?>,
            key: String,
            allowCoerce: Boolean,
        ): List<Int> {
            val raw = params[key] as? Iterable<*> ?: throw BadWearRequestException()
            val out = ArrayList<Int>()
            for (entry in raw) {
                val parsed = entry.asStrictIntOrNull()
                    ?: if (allowCoerce) (entry.asIntOrNull() ?: -1) else null
                out.add(parsed ?: throw BadWearRequestException())
            }
            return out
        }

        private fun Any?.asStrictIntOrNull(): Int? = when (this) {
            is Int -> this
            is Long -> toInt().takeIf { it.toLong() == this }
            is Short -> toInt()
            is Byte -> toInt()
            else -> null
        }

        private fun sixHexLower(raw: String?): String? {
            val norm = FilamentMapping.normalizeHex(raw).removePrefix("#").lowercase()
            return norm.takeIf { it.length == 6 }
        }

        private fun encodePathSegment(segment: String): String =
            HttpUrl.Builder()
                .scheme("http")
                .host("localhost")
                .addPathSegment(segment)
                .build()
                .encodedPathSegments[0]
    }
}
