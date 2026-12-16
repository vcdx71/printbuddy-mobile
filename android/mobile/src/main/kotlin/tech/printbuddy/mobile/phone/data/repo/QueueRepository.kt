package tech.printbuddy.mobile.phone.data.repo

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import tech.printbuddy.mobile.phone.data.model.ArchiveItem
import tech.printbuddy.mobile.phone.data.model.FilamentRequirement
import tech.printbuddy.mobile.phone.data.model.GateBlockedModel
import tech.printbuddy.mobile.phone.data.model.GateBlockedPrinter
import tech.printbuddy.mobile.phone.data.model.PlateListResponse
import tech.printbuddy.mobile.phone.data.model.QueueCreateRequest
import tech.printbuddy.mobile.phone.data.model.QueueCreateVariant
import tech.printbuddy.mobile.phone.data.model.QueueHistoryResponse
import tech.printbuddy.mobile.phone.data.model.QueueItem
import tech.printbuddy.mobile.phone.data.model.QueueListResponse
import tech.printbuddy.mobile.phone.data.model.QueueUpdateRequest
import tech.printbuddy.mobile.phone.data.model.asIntList
import tech.printbuddy.mobile.phone.data.model.asIntOrNull
import tech.printbuddy.mobile.phone.data.model.asStringList
import tech.printbuddy.mobile.phone.data.model.gateBlockedModels
import tech.printbuddy.mobile.phone.data.model.gateBlockedPrinters
import tech.printbuddy.mobile.phone.data.model.parseJsonArrayOrNull
import tech.printbuddy.mobile.phone.data.model.parseJsonObjectOrNull
import tech.printbuddy.mobile.phone.data.model.toMap
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.PrintbuddyApiClient

/** Counts returned by `PATCH /api/v1/queue/bulk`. */
data class QueueBulkUpdateResult(
    val updatedCount: Int = 0,
    val skippedCount: Int = 0,
)

/** Result returned by `POST /api/v1/queue/duplicate` (absent on Printbuddy 0.2.5.7b1). */
data class QueueDuplicateResult(
    val createdIds: List<Int> = emptyList(),
    val skippedCount: Int = 0,
)

/** Result returned by `POST /api/v1/queue/printer/{printerId}/resume`. */
data class QueueResumeResult(
    val acknowledged: Int = 0,
    val restored: Int = 0,
)

/** Result returned by `POST /api/v1/queue/model/{model}/resume`. */
data class QueueModelResumeResult(
    val acknowledged: Int = 0,
    val printers: List<String> = emptyList(),
)

/** Counts returned by `POST /api/v1/queue/history/clear`. */
data class QueueClearHistoryResult(
    val cleared: Int = 0,
    val kept: Int = 0,
)

/** Active failure-gate resume banners for both pinned-printer and any-model queues. */
data class QueueResumeGates(
    val printers: List<GateBlockedPrinter> = emptyList(),
    val models: List<GateBlockedModel> = emptyList(),
) {
    val isEmpty: Boolean get() = printers.isEmpty() && models.isEmpty()
}

/**
 * Printbuddy REST repository for the print queue, queue history, filament
 * mapping, reordering, bulk edits, failure-gate resume banners, plate-clear,
 * and post-print outcome confirmation.
 *
 * Preserves load-bearing trailing slashes on `/api/v1/queue/`, always sends
 * both `limit` and `offset` to `/api/v1/queue/history`, sends sequential `1..N`
 * positions on reorder, and handles `404`/`405` ([ApiException.isRouteAbsent])
 * gracefully for `/queue/duplicate`, `/queue/{id}/start-now`, and `clear-plate`.
 */
class QueueRepository(private val api: PrintbuddyApiClient) {

    @Volatile
    private var hasHistoryRoute: Boolean? = null

    /**
     * `GET /api/v1/queue/` (trailing slash required).
     * Pass `printerId = -1` for unassigned rows; [status] accepts one value per call.
     */
    suspend fun list(
        printerId: Int? = null,
        status: String? = null,
        includeHistory: Boolean? = null,
    ): List<QueueItem> {
        val query = LinkedHashMap<String, Any?>()
        printerId?.let { query["printer_id"] = it }
        status?.trim()?.takeIf { it.isNotEmpty() }?.let { query["status"] = it }
        includeHistory?.let { query["include_history"] = it }
        val raw = api.get(ENDPOINT_QUEUE, query = query.takeIf { it.isNotEmpty() })
        return parseJsonObjectList(raw, "queue", QueueItem::fromMap)
    }

    /**
     * Fetches `status=pending` and `status=printing` concurrently (paused prints
     * remain `printing`), deduplicates by `id` (`printing` wins), and returns
     * items sorted via [QueueListResponse.sortActiveQueue].
     */
    suspend fun listActive(printerId: Int? = null): List<QueueItem> = coroutineScope {
        val pendingDeferred = async { list(printerId = printerId, status = "pending") }
        val printingDeferred = async { list(printerId = printerId, status = "printing") }
        val byId = LinkedHashMap<Int, QueueItem>()
        for (item in pendingDeferred.await()) byId[item.id] = item
        for (item in printingDeferred.await()) byId[item.id] = item
        QueueListResponse.sortActiveQueue(byId.values)
    }

    /**
     * `GET /api/v1/queue/history` — Printbuddy requires BOTH `limit` and `offset`.
     * Falls back to querying completed/failed/skipped/cancelled statuses on older
     * servers whose `/queue/history` route returns `404`/`405`/`422`.
     */
    suspend fun listHistory(
        limit: Int = 50,
        offset: Int = 0,
        sortBy: String = "date",
        reverse: Boolean = false,
    ): QueueHistoryResponse {
        val safeLimit = limit.coerceAtLeast(1)
        val safeOffset = offset.coerceAtLeast(0)
        if (hasHistoryRoute != false) {
            try {
                val raw = api.get(
                    path = ENDPOINT_QUEUE_HISTORY,
                    query = linkedMapOf(
                        "sort_by" to sortBy,
                        "reverse" to reverse,
                        "limit" to safeLimit,
                        "offset" to safeOffset,
                    ),
                )
                hasHistoryRoute = true
                return parseJsonObjectOrNull(raw)?.let(QueueHistoryResponse::fromJson)
                    ?: parseJsonArrayOrNull(raw)?.let(QueueHistoryResponse::fromJsonArray)
                    ?: throw ApiException(
                        code = ApiErrorCode.MALFORMED_RESPONSE,
                        detail = "Malformed queue history response",
                    )
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (hasHistoryRoute == true || !(e.isRouteAbsent || e.statusCode == 422)) {
                    throw e
                }
                hasHistoryRoute = false
            }
        }
        val combined = coroutineScope {
            HISTORY_STATUSES.map { st -> async { list(status = st) } }.awaitAll()
        }
        val byId = LinkedHashMap<Int, QueueItem>()
        for (group in combined) {
            for (item in group) byId[item.id] = item
        }
        val all = byId.values.toList()
        val page = if (safeOffset >= all.size) {
            emptyList()
        } else {
            all.subList(safeOffset, minOf(safeOffset + safeLimit, all.size))
        }
        return QueueHistoryResponse(items = page, total = all.size)
    }

    /** `GET /api/v1/queue/{id}`. */
    suspend fun getItem(itemId: Int): QueueItem {
        val raw = api.get("$ENDPOINT_QUEUE_BASE/$itemId")
        return parseRequiredQueueItem(raw, "queue item")
    }

    /**
     * `POST /api/v1/queue/` (trailing slash required). Note: for cross-model
     * jobs (`variants`), the server responds with `variants: []`; re-read with
     * [getItem] if the created variant rows are needed.
     */
    suspend fun addToQueue(request: QueueCreateRequest): QueueItem? {
        val raw = api.post(ENDPOINT_QUEUE, jsonBody = request.toJson().toString())
        return parseJsonObjectOrNull(raw)?.let(QueueItem::fromJson)
    }

    /** Enqueues an archive via `POST /api/v1/queue/` (replaces removed `/reprint`). */
    suspend fun enqueueArchive(
        archiveId: Int,
        printerId: Int? = null,
        plateId: Int? = null,
        quantity: Int = 1,
        insertAtTop: Boolean = false,
        amsMapping: List<Int>? = null,
    ): QueueItem? = addToQueue(
        QueueCreateRequest(
            archiveId = archiveId,
            printerId = printerId,
            plateId = plateId,
            quantity = quantity,
            insertAtTop = insertAtTop,
            amsMapping = amsMapping,
        ),
    )

    /** Enqueues a library file via `POST /api/v1/queue/` (replaces `410 Gone` `/library/files/{id}/print`). */
    suspend fun enqueueLibraryFile(
        libraryFileId: Int,
        printerId: Int? = null,
        plateId: Int? = null,
        quantity: Int = 1,
        insertAtTop: Boolean = false,
        amsMapping: List<Int>? = null,
    ): QueueItem? = addToQueue(
        QueueCreateRequest(
            libraryFileId = libraryFileId,
            printerId = printerId,
            plateId = plateId,
            quantity = quantity,
            insertAtTop = insertAtTop,
            amsMapping = amsMapping,
        ),
    )

    /** Enqueues a cross-model job (min 2 library files, no `printer_id`). */
    suspend fun enqueueCrossModel(
        libraryFileIds: List<Int>,
        quantity: Int = 1,
        insertAtTop: Boolean = false,
    ): QueueItem? {
        require(libraryFileIds.size >= 2) { "Cross-model queue job requires at least 2 files" }
        return addToQueue(
            QueueCreateRequest(
                quantity = quantity,
                insertAtTop = insertAtTop,
                variants = libraryFileIds.map(::QueueCreateVariant),
            ),
        )
    }

    /** `PATCH /api/v1/queue/{id}` — sparse update (explicit `null` clears). */
    suspend fun updateItem(itemId: Int, request: QueueUpdateRequest): QueueItem {
        val raw = api.patch(
            path = "$ENDPOINT_QUEUE_BASE/$itemId",
            jsonBody = request.toJson().toString(),
        )
        return parseRequiredQueueItem(raw, "updated queue item")
    }

    /**
     * Assigns [itemId] to [printerId] (sending explicit `target_model: null`
     * because setting both returns `400`), or unassigns when `printerId == null`.
     */
    suspend fun assignPrinter(itemId: Int, printerId: Int?): QueueItem {
        val body = JSONObject().apply {
            if (printerId != null) {
                put("printer_id", printerId)
                put("target_model", JSONObject.NULL)
            } else {
                put("printer_id", JSONObject.NULL)
            }
        }
        val raw = api.patch("$ENDPOINT_QUEUE_BASE/$itemId", jsonBody = body.toString())
        return parseRequiredQueueItem(raw, "assigned queue item")
    }

    /** `PATCH /api/v1/queue/{id}` updating (or clearing with `null`) `ams_mapping`. */
    suspend fun updateFilamentMapping(itemId: Int, amsMapping: List<Int>?): QueueItem {
        val body = JSONObject().apply {
            if (amsMapping != null) {
                put("ams_mapping", JSONArray().apply { amsMapping.forEach { put(it) } })
            } else {
                put("ams_mapping", JSONObject.NULL)
            }
        }
        val raw = api.patch("$ENDPOINT_QUEUE_BASE/$itemId", jsonBody = body.toString())
        return parseRequiredQueueItem(raw, "mapped queue item")
    }

    /** `POST /api/v1/queue/{id}/cancel` (`pending` items only; `400` on `printing`). */
    suspend fun cancelItem(itemId: Int) {
        api.post("$ENDPOINT_QUEUE_BASE/$itemId/cancel")
    }

    /** `POST /api/v1/queue/{id}/stop` (`printing` items only; stops print and marks `cancelled`). */
    suspend fun stopItem(itemId: Int) {
        api.post("$ENDPOINT_QUEUE_BASE/$itemId/stop")
    }

    /**
     * `DELETE /api/v1/queue/{id}` (non-`printing` items). Returns `false` when
     * the server kept the row as `cancelled` (`{"deleted": false}`).
     */
    suspend fun deleteItem(itemId: Int): Boolean {
        val raw = api.delete("$ENDPOINT_QUEUE_BASE/$itemId")
        val obj = parseJsonObjectOrNull(raw)
        if (obj != null && !obj.isNull("deleted") && obj.opt("deleted") == false) {
            return false
        }
        return true
    }

    /** Removes a single queue history row via `DELETE /api/v1/queue/{id}`. */
    suspend fun deleteHistoryItem(itemId: Int): Boolean = deleteItem(itemId)

    /** `POST /api/v1/queue/history/clear`. */
    suspend fun clearHistory(): QueueClearHistoryResult {
        val raw = api.post(ENDPOINT_QUEUE_HISTORY_CLEAR)
        val map = parseJsonObjectOrNull(raw)?.toMap()
        return QueueClearHistoryResult(
            cleared = map?.get("cleared").asIntOrNull() ?: 0,
            kept = map?.get("kept").asIntOrNull() ?: 0,
        )
    }

    /**
     * Starts a pending queue item via `POST /api/v1/queue/{id}/start`.
     * When [skipPreheat] is `true`, tries `POST /api/v1/queue/{id}/start-now`
     * first and falls back to `/start` if `/start-now` is absent (`404`/`405`,
     * as on Printbuddy 0.2.5.7b1).
     */
    suspend fun startItem(itemId: Int, skipPreheat: Boolean = false) {
        if (skipPreheat) {
            val startedNow = startNow(itemId)
            if (startedNow) return
        }
        api.post("$ENDPOINT_QUEUE_BASE/$itemId/start")
    }

    /**
     * `POST /api/v1/queue/{id}/start-now` (ends preheat/heat soak). Returns
     * `false` when the route is absent (`404`/`405`, as on Printbuddy 0.2.5.7b1)
     * and `true` when accepted.
     */
    suspend fun startNow(itemId: Int): Boolean = catchRouteAbsent(false) {
        api.post("$ENDPOINT_QUEUE_BASE/$itemId/start-now")
        true
    }

    /**
     * Starts [item] on [printerId]: for cross-model jobs (`item.isCrossModel`)
     * calls bare `/start` (since `PATCH` is `400`); otherwise assigns the printer
     * and optional [amsMapping], then starts, rolling back the original
     * `printer_id`/`target_model`/`ams_mapping` on failure (best effort).
     */
    suspend fun startOnPrinter(
        item: QueueItem,
        printerId: Int,
        amsMapping: List<Int>? = null,
    ) {
        if (item.isCrossModel) {
            startItem(item.id)
            return
        }
        val moved = item.printerId != printerId
        if (moved) assignPrinter(item.id, printerId)
        try {
            if (!amsMapping.isNullOrEmpty()) {
                updateFilamentMapping(item.id, amsMapping)
            }
            startItem(item.id)
        } catch (e: Throwable) {
            if (moved) restoreAssignmentBestEffort(item)
            throw e
        }
    }

    /**
     * `POST /api/v1/queue/duplicate` (chunked to max 500 distinct ids). Returns
     * `null` when the route is absent (`404`/`405`, as on Printbuddy 0.2.5.7b1).
     */
    suspend fun duplicateItems(itemIds: List<Int>): QueueDuplicateResult? {
        val ids = itemIds.distinct()
        if (ids.isEmpty()) return QueueDuplicateResult()
        val created = ArrayList<Int>()
        var skipped = 0
        for (start in ids.indices step DUPLICATE_BATCH_LIMIT) {
            val chunk = ids.subList(start, minOf(start + DUPLICATE_BATCH_LIMIT, ids.size))
            val body = JSONObject().put("item_ids", JSONArray().apply { chunk.forEach { put(it) } })
            val raw = try {
                api.post(ENDPOINT_QUEUE_DUPLICATE, jsonBody = body.toString())
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.isRouteAbsent) return null
                throw e
            }
            val obj = requireJsonObject(raw, "queue duplicate")
            val createdArr = obj.optJSONArray("created_ids")
            val map = obj.toMap()
            val chunkSkipped = map["skipped_count"].asIntOrNull()
            if (createdArr == null || chunkSkipped == null) {
                throw ApiException(
                    code = ApiErrorCode.BAD_RESPONSE,
                    detail = "Unexpected queue duplicate response",
                )
            }
            created.addAll(map["created_ids"].asIntList())
            skipped += chunkSkipped
        }
        return QueueDuplicateResult(createdIds = created, skippedCount = skipped)
    }

    /**
     * Duplicates a single queue row and returns the created [QueueItem], or
     * `null` when `/queue/duplicate` is absent (`404`/`405`) or the row was skipped.
     */
    suspend fun duplicateItem(itemId: Int): QueueItem? {
        val result = duplicateItems(listOf(itemId)) ?: return null
        val createdId = result.createdIds.firstOrNull() ?: return null
        return catchRouteAbsent(null) { getItem(createdId) }
    }

    /**
     * `POST /api/v1/queue/reorder` — always sends sequential `1..N` positions
     * because the server defaults new rows to `position = 1`.
     */
    suspend fun reorder(orderedItemIds: List<Int>) {
        if (orderedItemIds.isEmpty()) return
        val items = JSONArray()
        orderedItemIds.forEachIndexed { index, id ->
            items.put(JSONObject().put("id", id).put("position", index + 1))
        }
        api.post(ENDPOINT_QUEUE_REORDER, jsonBody = JSONObject().put("items", items).toString())
    }

    /**
     * `PATCH /api/v1/queue/bulk`. Strips `target_model` (rejected by the bulk
     * route) and checks both `updated_count` and `skipped_count`.
     */
    suspend fun bulkUpdate(
        itemIds: List<Int>,
        changes: QueueUpdateRequest,
    ): QueueBulkUpdateResult {
        val ids = itemIds.distinct()
        if (ids.isEmpty()) return QueueBulkUpdateResult()
        val body = changes.toJson()
        body.remove("target_model")
        if (body.length() == 0) return QueueBulkUpdateResult()
        body.put("item_ids", JSONArray().apply { ids.forEach { put(it) } })
        val raw = api.patch(ENDPOINT_QUEUE_BULK, jsonBody = body.toString())
        val map = parseJsonObjectOrNull(raw)?.toMap()
        return QueueBulkUpdateResult(
            updatedCount = map?.get("updated_count").asIntOrNull() ?: 0,
            skippedCount = map?.get("skipped_count").asIntOrNull() ?: 0,
        )
    }

    /** `POST /api/v1/queue/printer/{printerId}/resume` — clears a printer's failure gate. */
    suspend fun resumePrinterGate(printerId: Int): QueueResumeResult {
        val raw = api.post("$ENDPOINT_QUEUE_BASE/printer/$printerId/resume")
        val map = parseJsonObjectOrNull(raw)?.toMap()
        return QueueResumeResult(
            acknowledged = map?.get("acknowledged").asIntOrNull() ?: 0,
            restored = map?.get("restored").asIntOrNull() ?: 0,
        )
    }

    /** `POST /api/v1/queue/model/{urlEncodedModel}/resume` — clears an any-model failure gate. */
    suspend fun resumeModelGate(model: String): QueueModelResumeResult {
        val raw = api.post("$ENDPOINT_QUEUE_BASE/model/${encodePathSegment(model)}/resume")
        val map = parseJsonObjectOrNull(raw)?.toMap()
        return QueueModelResumeResult(
            acknowledged = map?.get("acknowledged").asIntOrNull() ?: 0,
            printers = map?.get("printers").asStringList(),
        )
    }

    /**
     * Computes resume-after-failure banners by reading `status=skipped` (plus
     * [activeItems] or `status=pending` when omitted).
     */
    suspend fun fetchResumeGates(
        activeItems: List<QueueItem>? = null,
        fallbackPrinterName: (Int) -> String = { "#$it" },
    ): QueueResumeGates = coroutineScope {
        val skippedDeferred = async {
            catchNonAuth(emptyList(), allowForbidden = true) { list(status = "skipped") }
        }
        val pending = activeItems ?: catchNonAuth(emptyList(), allowForbidden = true) {
            list(status = "pending")
        }
        QueueResumeGates(
            printers = gateBlockedPrinters(skippedDeferred.await(), fallbackPrinterName),
            models = gateBlockedModels(pending),
        )
    }

    /** `GET /api/v1/{archives|library/files}/{id}/filament-requirements`. */
    suspend fun getFilamentRequirements(
        id: Int,
        isArchive: Boolean,
        plateId: Int = 1,
        fullSlots: Boolean = true,
    ): List<FilamentRequirement> {
        val path = if (isArchive) {
            "/api/v1/archives/$id/filament-requirements"
        } else {
            "/api/v1/library/files/$id/filament-requirements"
        }
        val query = linkedMapOf<String, Any?>("plate_id" to plateId)
        if (fullSlots) query["full_slots"] = true
        return catchNonAuth(emptyList(), allowForbidden = true) {
            val raw = api.get(path, query = query)
            val obj = parseJsonObjectOrNull(raw) ?: return@catchNonAuth emptyList()
            FilamentRequirement.parseList(obj)
        }
    }

    /** `GET /api/v1/{archives|library/files}/{id}/plates`. */
    suspend fun getPlates(id: Int, isArchive: Boolean): PlateListResponse {
        val path = if (isArchive) {
            "/api/v1/archives/$id/plates"
        } else {
            "/api/v1/library/files/$id/plates"
        }
        return catchNonAuth(PlateListResponse(), allowForbidden = true) {
            val raw = api.get(path)
            parseJsonObjectOrNull(raw)?.let(PlateListResponse::fromJson) ?: PlateListResponse()
        }
    }

    /**
     * `POST /api/v1/printers/{printerId}/clear-plate`. Returns `false` when the
     * route is absent (`404`/`405`), `true` when accepted.
     */
    suspend fun clearPlate(printerId: Int): Boolean = catchRouteAbsent(false) {
        api.post("/api/v1/printers/$printerId/clear-plate")
        true
    }

    /**
     * `PATCH /api/v1/archives/{archiveId}` — records a post-print outcome
     * verdict (`"good"`, `"reject"`, or `null` to clear) in response to a
     * `print_confirm_request` prompt.
     */
    suspend fun confirmPrintOutcome(
        archiveId: Int,
        verdict: String?,
        failureReason: String? = null,
        clearFailureReason: Boolean = false,
        runId: Int? = null,
    ): ArchiveItem {
        val body = JSONObject().apply {
            runId?.let { put("run_id", it) }
            put("user_verdict", verdict ?: JSONObject.NULL)
            if (verdict != null) put("user_verdict_source", "dialog")
            when {
                clearFailureReason -> put("failure_reason", JSONObject.NULL)
                failureReason != null -> put("failure_reason", failureReason)
            }
        }
        val raw = api.patch("/api/v1/archives/$archiveId", jsonBody = body.toString())
        val obj = requireJsonObject(raw, "confirm print outcome")
        return ArchiveItem.fromJson(obj) ?: throw ApiException(
            code = ApiErrorCode.MALFORMED_RESPONSE,
            detail = "Malformed archive response",
        )
    }

    private suspend fun restoreAssignmentBestEffort(item: QueueItem) {
        val body = JSONObject().apply {
            put("printer_id", item.printerId ?: JSONObject.NULL)
            put("target_model", item.targetModel ?: JSONObject.NULL)
            if (item.amsMapping != null) {
                put("ams_mapping", JSONArray().apply { item.amsMapping.forEach { put(it) } })
            } else {
                put("ams_mapping", JSONObject.NULL)
            }
        }
        try {
            api.patch("$ENDPOINT_QUEUE_BASE/${item.id}", jsonBody = body.toString())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Preserve the original start failure for the caller.
        }
    }

    private fun parseRequiredQueueItem(raw: String, label: String): QueueItem {
        val obj = requireJsonObject(raw, label)
        return QueueItem.fromJson(obj) ?: throw ApiException(
            code = ApiErrorCode.MALFORMED_RESPONSE,
            detail = "Malformed $label response",
        )
    }

    companion object {
        const val DUPLICATE_BATCH_LIMIT = 500
        private const val ENDPOINT_QUEUE_BASE = "/api/v1/queue"
        // Trailing slash is load-bearing on FastAPI's "/" collection route.
        private const val ENDPOINT_QUEUE = "/api/v1/queue/"
        private const val ENDPOINT_QUEUE_HISTORY = "/api/v1/queue/history"
        private const val ENDPOINT_QUEUE_HISTORY_CLEAR = "/api/v1/queue/history/clear"
        private const val ENDPOINT_QUEUE_REORDER = "/api/v1/queue/reorder"
        private const val ENDPOINT_QUEUE_BULK = "/api/v1/queue/bulk"
        private const val ENDPOINT_QUEUE_DUPLICATE = "/api/v1/queue/duplicate"
        private val HISTORY_STATUSES = listOf("completed", "failed", "skipped", "cancelled")
    }
}
