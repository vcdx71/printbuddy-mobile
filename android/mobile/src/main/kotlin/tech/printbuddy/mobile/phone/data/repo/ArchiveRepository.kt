package tech.printbuddy.mobile.phone.data.repo

import kotlinx.coroutines.CancellationException
import okhttp3.MultipartBody
import okhttp3.RequestBody
import org.json.JSONArray
import org.json.JSONObject
import tech.printbuddy.mobile.phone.data.model.ArchiveItem
import tech.printbuddy.mobile.phone.data.model.ArchiveReprintRequest
import tech.printbuddy.mobile.phone.data.model.ArchiveUpdateRequest
import tech.printbuddy.mobile.phone.data.model.FilamentRequirement
import tech.printbuddy.mobile.phone.data.model.PlateInfo
import tech.printbuddy.mobile.phone.data.model.PlateListResponse
import tech.printbuddy.mobile.phone.data.model.QueueItem
import tech.printbuddy.mobile.phone.data.model.TimelapseInfo
import tech.printbuddy.mobile.phone.data.model.asBoolOrNull
import tech.printbuddy.mobile.phone.data.model.asDoubleOrNull
import tech.printbuddy.mobile.phone.data.model.asIntOrNull
import tech.printbuddy.mobile.phone.data.model.asList
import tech.printbuddy.mobile.phone.data.model.asLongOrNull
import tech.printbuddy.mobile.phone.data.model.asNonBlankString
import tech.printbuddy.mobile.phone.data.model.asStringList
import tech.printbuddy.mobile.phone.data.model.asStringMap
import tech.printbuddy.mobile.phone.data.model.parseJsonObjectOrNull
import tech.printbuddy.mobile.phone.data.model.toMap
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.net.PrintbuddyApiClient
import java.util.TimeZone
import kotlin.math.abs

/**
 * Outcome of an archive verdict or filament-weight `PATCH`. [applied] is `false`
 * if an older server accepted `200` but silently dropped the unknown field.
 */
data class ArchiveUpdateResult(
    val archive: ArchiveItem,
    val applied: Boolean,
)

/** Preview returned by `GET /api/v1/archives/purge/preview`. */
data class ArchivePurgePreview(
    val count: Int = 0,
    val totalBytes: Long = 0L,
    val sampleFilenames: List<String> = emptyList(),
    val olderThanDays: Int = 0,
    val favoritesKept: Int = 0,
) {
    val isEmpty: Boolean get() = count == 0
}

/** Result returned by `POST /api/v1/archives/purge`. */
data class ArchivePurgeResult(
    val deleted: Int = 0,
    val purgeStats: Boolean = false,
)

/** Response returned by `GET /api/v1/archives/no-3mf-warning`. */
data class No3mfWarning(
    val hasFallback: Boolean = false,
    val reason: String? = null,
) {
    companion object {
        val NONE = No3mfWarning()
    }
}

/** Single run row from `GET /api/v1/archives/{id}/runs` or `GET /api/v1/archives/prints`. */
data class ArchiveRun(
    val id: Int,
    val status: String,
    val createdAt: String? = null,
    val archiveId: Int? = null,
    val printName: String? = null,
    val printerName: String? = null,
    val printerId: Int? = null,
    val startedAt: String? = null,
    val completedAt: String? = null,
    val durationSeconds: Int? = null,
    val filamentType: String? = null,
    val filamentColor: String? = null,
    val filamentUsedGrams: Double? = null,
    val cost: Double? = null,
    val energyKwh: Double? = null,
    val energyCost: Double? = null,
    val wearCost: Double? = null,
    val failureReason: String? = null,
    val thumbnailPath: String? = null,
    val plateId: Int? = null,
    val userVerdict: String? = null,
    val userVerdictSource: String? = null,
    val confirmRequested: Boolean = false,
    val notes: String? = null,
    val photos: List<String> = emptyList(),
    val timelapsePath: String? = null,
) {
    val createdAtEpochMs: Long? get() = DateTimeUtils.parseUtcEpochMillis(createdAt)
    val startedAtEpochMs: Long? get() = DateTimeUtils.parseUtcEpochMillis(startedAt)
    val completedAtEpochMs: Long? get() = DateTimeUtils.parseUtcEpochMillis(completedAt)
}

/** Response from `GET /api/v1/archives/{id}/runs`. */
data class ArchiveRunsResponse(
    val items: List<ArchiveRun> = emptyList(),
    val total: Int = 0,
)

/** Response from `GET /api/v1/archives/{id}/timelapse/thumbnails`. */
data class TimelapseThumbnails(
    val thumbnailsBase64: List<String> = emptyList(),
    val timestampsSeconds: List<Double> = emptyList(),
)

/**
 * Printbuddy REST repository for print archives, verdicts, filament weight
 * corrections, reprints (via `POST /api/v1/queue/`), purge/merge, runs,
 * timelapse metadata/processing, and token-free media URLs.
 *
 * Contract guard: `PATCH /api/v1/archives/{id}` only accepts the verified
 * [ArchiveUpdateRequest] fields (verdict and filament weight); it does NOT send
 * `notes`, `tags`, or `project_id` (link projects via `ExtrasRepository`).
 */
class ArchiveRepository(private val api: PrintbuddyApiClient) {

    /** `GET /api/v1/archives/` (trailing slash required). */
    suspend fun list(
        limit: Int = 50,
        offset: Int = 0,
        printerId: Int? = null,
    ): List<ArchiveItem> {
        val query = linkedMapOf<String, Any?>(
            "limit" to limit.coerceAtLeast(1),
            "offset" to offset.coerceAtLeast(0),
        )
        printerId?.let { query["printer_id"] = it }
        val raw = api.get(ENDPOINT_ARCHIVES, query = query)
        return parseJsonObjectList(raw, "archives", ArchiveItem::fromMap)
    }

    /**
     * `GET /api/v1/archives/search?q=&limit=&offset=`.
     * Queries shorter than 2 characters return `emptyList()` without calling the
     * server (which answers `422`). Degrades HTTP `500` (known server bug on
     * short common terms such as `"co"`, `"X2"`, `"X2D"`) to `emptyList()`.
     */
    suspend fun search(
        query: String,
        limit: Int = 50,
        offset: Int = 0,
    ): List<ArchiveItem> {
        val trimmed = query.trim()
        if (trimmed.length < 2) return emptyList()
        return try {
            val raw = api.get(
                path = "$ENDPOINT_ARCHIVE_BASE/search",
                query = linkedMapOf(
                    "q" to trimmed,
                    "limit" to limit.coerceAtLeast(1),
                    "offset" to offset.coerceAtLeast(0),
                ),
            )
            parseJsonObjectList(raw, "archive search", ArchiveItem::fromMap)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.statusCode == 500) emptyList() else throw e
        }
    }

    /** `GET /api/v1/archives/{id}[?run_id=]`. */
    suspend fun get(archiveId: Int, runId: Int? = null): ArchiveItem {
        val query = runId?.let { mapOf("run_id" to it) }
        val raw = api.get("$ENDPOINT_ARCHIVE_BASE/$archiveId", query = query)
        return parseRequiredArchive(raw, "archive")
    }

    /** `PATCH /api/v1/archives/{id}` (verdict and filament weight only). */
    suspend fun update(archiveId: Int, request: ArchiveUpdateRequest): ArchiveItem {
        val raw = api.patch(
            path = "$ENDPOINT_ARCHIVE_BASE/$archiveId",
            jsonBody = request.toJson().toString(),
        )
        return parseRequiredArchive(raw, "updated archive")
    }

    /** Records (`"good"` / `"reject"`) or clears (`null`) the archive's verdict. */
    suspend fun setVerdict(
        archiveId: Int,
        verdict: String?,
        failureReason: String? = null,
        clearFailureReason: Boolean = false,
        runId: Int? = null,
    ): ArchiveUpdateResult {
        val body = ArchiveUpdateRequest(
            userVerdict = verdict,
            clearUserVerdict = verdict == null,
            userVerdictSource = if (verdict != null) "dialog" else null,
            failureReason = if (clearFailureReason) null else failureReason,
            clearFailureReason = clearFailureReason,
            runId = runId,
        ).toJson()
        val raw = api.patch("$ENDPOINT_ARCHIVE_BASE/$archiveId", jsonBody = body.toString())
        val obj = requireJsonObject(raw, "archive verdict")
        val archive = ArchiveItem.fromJson(obj) ?: throw ApiException(
            code = ApiErrorCode.MALFORMED_RESPONSE,
            detail = "Malformed archive response",
        )
        val carriesFields = obj.has("confirm_requested")
        val applied = carriesFields && (runId != null || archive.userVerdict == verdict)
        return ArchiveUpdateResult(archive = archive, applied = applied)
    }

    /** Updates (`0..100000` g) or clears (`null`) `filament_used_grams`. */
    suspend fun setFilamentGrams(archiveId: Int, grams: Double?): ArchiveUpdateResult {
        require(grams == null || (grams >= 0.0 && grams <= MAX_FILAMENT_GRAMS)) {
            "Filament grams must be in 0..100000"
        }
        val body = ArchiveUpdateRequest(
            filamentUsedGrams = grams,
            clearFilamentUsedGrams = grams == null,
        ).toJson()
        val raw = api.patch("$ENDPOINT_ARCHIVE_BASE/$archiveId", jsonBody = body.toString())
        val archive = parseRequiredArchive(raw, "archive filament weight")
        val applied = sameFilamentGrams(archive.filamentUsedGrams, grams)
        return ArchiveUpdateResult(archive = archive, applied = applied)
    }

    /** `POST /api/v1/archives/{id}/favorite` — toggles favorite and returns updated archive. */
    suspend fun toggleFavorite(archiveId: Int): ArchiveItem {
        val raw = api.post("$ENDPOINT_ARCHIVE_BASE/$archiveId/favorite")
        return parseRequiredArchive(raw, "favorite archive")
    }

    /**
     * Reprints via `POST /api/v1/queue/` (trailing slash required; Printbuddy
     * has no separate `/reprint` endpoint). Defaults `insert_at_top = true`.
     */
    suspend fun reprint(request: ArchiveReprintRequest): QueueItem? {
        val raw = api.post("/api/v1/queue/", jsonBody = request.toJson().toString())
        return parseJsonObjectOrNull(raw)?.let(QueueItem::fromJson)
    }

    /** Convenience overload preserving `archive.plateId` and defaulting `insertAtTop = true`. */
    suspend fun reprint(
        archive: ArchiveItem,
        printerId: Int? = archive.printerId,
        insertAtTop: Boolean = true,
        quantity: Int = 1,
        amsMapping: List<Int>? = null,
    ): QueueItem? = reprint(
        ArchiveReprintRequest(
            archiveId = archive.id,
            printerId = printerId,
            plateId = archive.plateId,
            insertAtTop = insertAtTop,
            quantity = quantity,
            amsMapping = amsMapping,
        ),
    )

    /** `DELETE /api/v1/archives/{id}?purge_stats=false|true`. */
    suspend fun delete(archiveId: Int, purgeStats: Boolean = false) {
        api.delete(
            path = "$ENDPOINT_ARCHIVE_BASE/$archiveId",
            query = mapOf("purge_stats" to purgeStats),
        )
    }

    /** `GET /api/v1/archives/purge/preview?older_than_days=&purge_stats=`. */
    suspend fun purgePreview(
        olderThanDays: Int,
        purgeStats: Boolean = false,
    ): ArchivePurgePreview {
        val raw = api.get(
            path = "$ENDPOINT_ARCHIVE_BASE/purge/preview",
            query = linkedMapOf(
                "older_than_days" to olderThanDays,
                "purge_stats" to purgeStats,
            ),
        )
        val map = requireJsonObject(raw, "archive purge preview").toMap()
        return ArchivePurgePreview(
            count = map["count"].asIntOrNull() ?: 0,
            totalBytes = map["total_bytes"].asLongOrNull() ?: 0L,
            sampleFilenames = map["sample_filenames"].asStringList(),
            olderThanDays = map["older_than_days"].asIntOrNull() ?: olderThanDays,
            favoritesKept = map["favorites_kept"].asIntOrNull() ?: 0,
        )
    }

    /** `POST /api/v1/archives/purge`. */
    suspend fun purge(olderThanDays: Int, purgeStats: Boolean = false): ArchivePurgeResult {
        val body = JSONObject()
            .put("older_than_days", olderThanDays)
            .put("purge_stats", purgeStats)
        val raw = api.post("$ENDPOINT_ARCHIVE_BASE/purge", jsonBody = body.toString())
        val map = parseJsonObjectOrNull(raw)?.toMap()
        return ArchivePurgeResult(
            deleted = map?.get("deleted").asIntOrNull() ?: 0,
            purgeStats = map?.get("purge_stats").asBoolOrNull() ?: purgeStats,
        )
    }

    /** `GET /api/v1/archives/merge-count`. Returns `0` when absent (`404`/`405`/`422`). */
    suspend fun getMergeCount(): Int = try {
        val raw = api.get("$ENDPOINT_ARCHIVE_BASE/merge-count")
        parseJsonObjectOrNull(raw)?.toMap()?.get("groups").asIntOrNull() ?: 0
    } catch (e: CancellationException) {
        throw e
    } catch (e: ApiException) {
        if (e.isRouteAbsent || e.statusCode == 422) 0 else throw e
    }

    /** `GET /api/v1/archives/merge-preview`. Returns empty when absent (`404`/`405`/`422`). */
    suspend fun getMergePreview(): List<Map<String, Any?>> = try {
        val raw = api.get("$ENDPOINT_ARCHIVE_BASE/merge-preview")
        val map = parseJsonObjectOrNull(raw)?.toMap() ?: return emptyList()
        map["groups"].asList().mapNotNull { it.asStringMap() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: ApiException) {
        if (e.isRouteAbsent || e.statusCode == 422) emptyList() else throw e
    }

    /** `POST /api/v1/archives/merge` (`1..500` survivor ids). */
    suspend fun merge(survivorIds: List<Int>): Map<String, Any?> {
        require(survivorIds.size in 1..500) { "survivorIds must contain 1..500 entries" }
        val body = JSONObject().put(
            "survivor_ids",
            JSONArray().apply { survivorIds.forEach { put(it) } },
        )
        val raw = api.post("$ENDPOINT_ARCHIVE_BASE/merge", jsonBody = body.toString())
        return parseJsonObjectOrNull(raw)?.toMap().orEmpty()
    }

    /** `GET /api/v1/archives/no-3mf-warning`. Degrades to [No3mfWarning.NONE] on non-auth/403 failure. */
    suspend fun getNo3mfWarning(): No3mfWarning =
        catchNonAuth(No3mfWarning.NONE, allowForbidden = true) {
            val raw = api.get("$ENDPOINT_ARCHIVE_BASE/no-3mf-warning")
            val map = requireJsonObject(raw, "no-3mf warning").toMap()
            No3mfWarning(
                hasFallback = map["has_fallback"].asBoolOrNull() ?: false,
                reason = map["reason"].asNonBlankString(),
            )
        }

    /** `GET /api/v1/archives/{id}/runs`. */
    suspend fun getRuns(archiveId: Int): ArchiveRunsResponse {
        val raw = api.get("$ENDPOINT_ARCHIVE_BASE/$archiveId/runs")
        val map = requireJsonObject(raw, "archive runs").toMap()
        val items = map["items"].asList().mapNotNull { it.asStringMap()?.let(::parseArchiveRun) }
        return ArchiveRunsResponse(items = items, total = map["total"].asIntOrNull() ?: items.size)
    }

    /**
     * Paginates `GET /api/v1/archives/prints` for inclusive `YYYY-MM-DD` range
     * `[dateFrom, dateTo]`, attaching `tz` (IANA timezone). Returns `null` when
     * the route is absent (`404`/`405`/`422`).
     */
    suspend fun getPrintsBetween(
        dateFrom: String,
        dateTo: String,
        printerId: Int? = null,
        timeZoneId: String = TimeZone.getDefault().id,
    ): List<ArchiveRun>? {
        val out = ArrayList<ArchiveRun>()
        var offset = 0
        try {
            while (true) {
                val query = linkedMapOf<String, Any?>(
                    "limit" to PRINTS_PAGE_SIZE,
                    "offset" to offset,
                )
                putDayRangeQuery(query, dateFrom, dateTo, timeZoneId)
                printerId?.let { query["printer_id"] = it }
                val raw = api.get("$ENDPOINT_ARCHIVE_BASE/prints", query = query)
                val map = requireJsonObject(raw, "archive prints").toMap()
                val rawItems = map["items"].asList()
                rawItems.mapNotNullTo(out) { it.asStringMap()?.let(::parseArchiveRun) }
                val total = map["total"].asIntOrNull() ?: 0
                if (rawItems.size < PRINTS_PAGE_SIZE || out.size >= total) {
                    return out
                }
                offset += PRINTS_PAGE_SIZE
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.isRouteAbsent || e.statusCode == 422) return null
            throw e
        }
    }

    /** `GET /api/v1/archives/{id}/plates`. Degrades to empty on non-auth/403 failure. */
    suspend fun getPlates(archiveId: Int): PlateListResponse =
        catchNonAuth(PlateListResponse(), allowForbidden = true) {
            val raw = api.get("$ENDPOINT_ARCHIVE_BASE/$archiveId/plates")
            parseJsonObjectOrNull(raw)?.let(PlateListResponse::fromJson) ?: PlateListResponse()
        }

    /** `GET /api/v1/archives/{id}/filament-requirements`. */
    suspend fun getFilamentRequirements(
        archiveId: Int,
        plateId: Int = 1,
        fullSlots: Boolean = true,
    ): List<FilamentRequirement> {
        val query = linkedMapOf<String, Any?>("plate_id" to plateId)
        if (fullSlots) query["full_slots"] = true
        return catchNonAuth(emptyList(), allowForbidden = true) {
            val raw = api.get("$ENDPOINT_ARCHIVE_BASE/$archiveId/filament-requirements", query = query)
            val obj = parseJsonObjectOrNull(raw) ?: return@catchNonAuth emptyList()
            FilamentRequirement.parseList(obj)
        }
    }

    /**
     * `GET /api/v1/archives/{id}/printer-media` (FTP scan; 60 s read timeout).
     * Returns `null` on `404`/`405`.
     */
    suspend fun getPrinterMedia(archiveId: Int): Map<String, Any?>? = catchRouteAbsent(null) {
        val raw = api.get(
            path = "$ENDPOINT_ARCHIVE_BASE/$archiveId/printer-media",
            readTimeoutSeconds = PRINTER_MEDIA_TIMEOUT_S,
        )
        requireJsonObject(raw, "printer media").toMap()
    }

    // --- Timelapse metadata & processing (ordinary auth header) ---

    /** `GET /api/v1/archives/{id}/timelapse/info`. */
    suspend fun getTimelapseInfo(archiveId: Int): TimelapseInfo {
        val raw = api.get("$ENDPOINT_ARCHIVE_BASE/$archiveId/timelapse/info")
        return TimelapseInfo.fromJson(requireJsonObject(raw, "timelapse info"))
    }

    /** `GET /api/v1/archives/{id}/timelapse/thumbnails?count=1..30&width=80..320`. */
    suspend fun getTimelapseThumbnails(
        archiveId: Int,
        count: Int = 10,
        width: Int = 160,
    ): TimelapseThumbnails {
        val raw = api.get(
            path = "$ENDPOINT_ARCHIVE_BASE/$archiveId/timelapse/thumbnails",
            query = linkedMapOf(
                "count" to count.coerceIn(1, 30),
                "width" to width.coerceIn(80, 320),
            ),
        )
        val map = requireJsonObject(raw, "timelapse thumbnails").toMap()
        return TimelapseThumbnails(
            thumbnailsBase64 = map["thumbnails"].asStringList(),
            timestampsSeconds = map["timestamps"].asList().mapNotNull { it.asDoubleOrNull() },
        )
    }

    /**
     * `POST /api/v1/archives/{id}/timelapse/process` (multipart, no timeout).
     * Newer servers reply `202` with a job payload (`status: "running"`); poll
     * [getTimelapseJob] until a terminal status is reached.
     */
    suspend fun processTimelapse(
        archiveId: Int,
        trimStart: Double? = null,
        trimEnd: Double? = null,
        speed: Double? = null,
        saveMode: String = "replace",
        outputFilename: String? = null,
        audioBody: RequestBody? = null,
        audioFileName: String? = null,
    ): Map<String, Any?> {
        require(speed == null || (speed >= 0.25 && speed <= 4.0)) {
            "Timelapse speed must be in 0.25..4.0"
        }
        val fields = LinkedHashMap<String, String>()
        trimStart?.let { fields["trim_start"] = it.toString() }
        trimEnd?.let { fields["trim_end"] = it.toString() }
        speed?.let { fields["speed"] = it.toString() }
        fields["save_mode"] = saveMode
        outputFilename?.trim()?.takeIf { it.isNotEmpty() }?.let { fields["output_filename"] = it }
        val raw = if (audioBody != null && !audioFileName.isNullOrBlank()) {
            api.postMultipart(
                path = "$ENDPOINT_ARCHIVE_BASE/$archiveId/timelapse/process",
                fieldName = "audio",
                fileName = audioFileName,
                body = audioBody,
                extraFields = fields,
            )
        } else {
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .apply { fields.forEach { (k, v) -> addFormDataPart(k, v) } }
                .build()
            api.executeRaw(
                path = "$ENDPOINT_ARCHIVE_BASE/$archiveId/timelapse/process",
                method = "POST",
                body = multipart,
                readTimeoutSeconds = 0L,
                writeTimeoutSeconds = 0L,
                throwOnHttpError = true,
            ).body
        }
        return parseJsonObjectOrNull(raw)?.toMap().orEmpty()
    }

    /** `GET /api/v1/archives/{id}/timelapse/job` — running or last timelapse job status. */
    suspend fun getTimelapseJob(archiveId: Int): Map<String, Any?> {
        val raw = api.get("$ENDPOINT_ARCHIVE_BASE/$archiveId/timelapse/job")
        return requireJsonObject(raw, "timelapse job").toMap()
    }

    // --- Token-free media URL helpers (never embed tokens in stored URLs) ---

    /** Token-free URL for `GET /api/v1/archives/{id}/thumbnail`. */
    fun thumbnailUrl(archiveId: Int): String =
        api.mediaUrl("$ENDPOINT_ARCHIVE_BASE/$archiveId/thumbnail")

    /** Token-free URL for `GET /api/v1/archives/{id}/photos/{urlEncodedFilename}`. */
    fun photoUrl(archiveId: Int, filename: String): String =
        api.mediaUrl("$ENDPOINT_ARCHIVE_BASE/$archiveId/photos/${encodePathSegment(filename)}")

    /** Token-free URL for `GET /api/v1/archives/{id}[/runs/{runId}]/timelapse`. */
    fun timelapseUrl(archiveId: Int, runId: Int? = null): String =
        api.mediaUrl(timelapsePath(archiveId, runId))

    /** Token-free URL for a plate thumbnail; returns `null` unless path starts with single `/`. */
    fun plateThumbnailUrl(plate: PlateInfo): String? =
        plate.safeThumbnailPath?.let(api::mediaUrl)

    /** Resolves an authorized `(url, headers)` pair for external video players (e.g. ExoPlayer). */
    suspend fun authorizedTimelapseUrl(
        archiveId: Int,
        runId: Int? = null,
        forceRefresh: Boolean = false,
    ): Pair<String, Map<String, String>> =
        api.authorizedMediaUrl(timelapsePath(archiveId, runId), forceRefresh = forceRefresh)

    private fun timelapsePath(archiveId: Int, runId: Int?): String = if (runId != null) {
        "$ENDPOINT_ARCHIVE_BASE/$archiveId/runs/$runId/timelapse"
    } else {
        "$ENDPOINT_ARCHIVE_BASE/$archiveId/timelapse"
    }

    private fun parseRequiredArchive(raw: String, label: String): ArchiveItem {
        val obj = requireJsonObject(raw, label)
        return ArchiveItem.fromJson(obj) ?: throw ApiException(
            code = ApiErrorCode.MALFORMED_RESPONSE,
            detail = "Malformed $label response",
        )
    }

    private fun parseArchiveRun(map: Map<String, Any?>): ArchiveRun? {
        val id = map["id"].asIntOrNull() ?: return null
        return ArchiveRun(
            id = id,
            status = map["status"].asNonBlankString() ?: "unknown",
            createdAt = map["created_at"].asNonBlankString(),
            archiveId = map["archive_id"].asIntOrNull(),
            printName = map["print_name"].asNonBlankString(),
            printerName = map["printer_name"].asNonBlankString(),
            printerId = map["printer_id"].asIntOrNull(),
            startedAt = map["started_at"].asNonBlankString(),
            completedAt = map["completed_at"].asNonBlankString(),
            durationSeconds = map["duration_seconds"].asIntOrNull(),
            filamentType = map["filament_type"].asNonBlankString(),
            filamentColor = map["filament_color"].asNonBlankString(),
            filamentUsedGrams = map["filament_used_grams"].asDoubleOrNull(),
            cost = map["cost"].asDoubleOrNull(),
            energyKwh = map["energy_kwh"].asDoubleOrNull(),
            energyCost = map["energy_cost"].asDoubleOrNull(),
            wearCost = map["wear_cost"].asDoubleOrNull(),
            failureReason = map["failure_reason"].asNonBlankString(),
            thumbnailPath = map["thumbnail_path"].asNonBlankString(),
            plateId = map["plate_id"].asIntOrNull(),
            userVerdict = map["user_verdict"].asNonBlankString(),
            userVerdictSource = map["user_verdict_source"].asNonBlankString(),
            confirmRequested = map["confirm_requested"].asBoolOrNull() ?: false,
            notes = map["notes"].asNonBlankString(),
            photos = map["photos"].asStringList(),
            timelapsePath = map["timelapse_path"].asNonBlankString(),
        )
    }

    private fun sameFilamentGrams(stored: Double?, sent: Double?): Boolean =
        if (stored == null || sent == null) stored == sent else abs(stored - sent) < 0.001

    companion object {
        const val MAX_FILAMENT_GRAMS = 100_000.0
        private const val PRINTER_MEDIA_TIMEOUT_S = 60L
        private const val PRINTS_PAGE_SIZE = 500
        private const val ENDPOINT_ARCHIVE_BASE = "/api/v1/archives"
        // Trailing slash is load-bearing on FastAPI's "/" collection route.
        private const val ENDPOINT_ARCHIVES = "/api/v1/archives/"
    }
}
