package tech.printbuddy.mobile.phone.data.repo

import android.content.ContentResolver
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import okhttp3.RequestBody
import org.json.JSONArray
import org.json.JSONObject
import tech.printbuddy.mobile.phone.data.model.ArchivePreview
import tech.printbuddy.mobile.phone.data.model.ArchiveStats
import tech.printbuddy.mobile.phone.data.model.FailureAnalysis
import tech.printbuddy.mobile.phone.data.model.LibraryFile
import tech.printbuddy.mobile.phone.data.model.LibraryFolder
import tech.printbuddy.mobile.phone.data.model.MaintenanceHistoryEntry
import tech.printbuddy.mobile.phone.data.model.MaintenanceInterval
import tech.printbuddy.mobile.phone.data.model.MaintenanceOverview
import tech.printbuddy.mobile.phone.data.model.MaintenanceType
import tech.printbuddy.mobile.phone.data.model.PrinterHaSelectState
import tech.printbuddy.mobile.phone.data.model.Project
import tech.printbuddy.mobile.phone.data.model.ProjectBomItem
import tech.printbuddy.mobile.phone.data.model.ProjectBomItemInput
import tech.printbuddy.mobile.phone.data.model.ProjectCreateUpdate
import tech.printbuddy.mobile.phone.data.model.ProjectDetail
import tech.printbuddy.mobile.phone.data.model.ProjectFileProgress
import tech.printbuddy.mobile.phone.data.model.ProjectTimelineEvent
import tech.printbuddy.mobile.phone.data.model.QueueItem
import tech.printbuddy.mobile.phone.data.model.ServerSettings
import tech.printbuddy.mobile.phone.data.model.ServerStats
import tech.printbuddy.mobile.phone.data.model.SmartPlug
import tech.printbuddy.mobile.phone.data.model.SmartPlugReading
import tech.printbuddy.mobile.phone.data.model.SmartPlugStatus
import tech.printbuddy.mobile.phone.data.model.UserSummary
import tech.printbuddy.mobile.phone.data.model.asDoubleOrNull
import tech.printbuddy.mobile.phone.data.model.asIntOrNull
import tech.printbuddy.mobile.phone.data.model.asNonBlankString
import tech.printbuddy.mobile.phone.data.model.parseJsonObjectOrNull
import tech.printbuddy.mobile.phone.data.model.toMap
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.net.PrintbuddyApiClient
import java.io.OutputStream
import java.util.Locale
import java.util.TimeZone

/** Create/update payload for `/api/v1/maintenance/types` (active Printbuddy units: `hours`/`days`). */
data class MaintenanceTypeInput(
    val name: String,
    val description: String? = null,
    val defaultIntervalHours: Double? = null,
    val interval: MaintenanceInterval? = null,
    val icon: String? = null,
    val wikiUrl: String? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        description?.let { put("description", it) }
        defaultIntervalHours?.let { put("default_interval_hours", it) }
        interval?.let { put("interval_type", it.wireName) }
        icon?.let { put("icon", it) }
        wikiUrl?.let { put("wiki_url", it) }
    }
}

/** Lightweight archive row from `GET /api/v1/archives/slim`. */
data class ArchiveSlim(
    val status: String,
    val createdAt: String? = null,
    val printerId: Int? = null,
    val printName: String? = null,
    val printTimeSeconds: Int? = null,
    val actualTimeSeconds: Int? = null,
    val filamentUsedGrams: Double? = null,
    val filamentType: String? = null,
    val filamentColor: String? = null,
    val startedAt: String? = null,
    val completedAt: String? = null,
    val cost: Double? = null,
    val energyKwh: Double? = null,
    val energyCost: Double? = null,
    val wearCost: Double? = null,
    val quantity: Int = 1,
) {
    val createdAtEpochMs: Long? get() = DateTimeUtils.parseUtcEpochMillis(createdAt)
    val startedAtEpochMs: Long? get() = DateTimeUtils.parseUtcEpochMillis(startedAt)
    val completedAtEpochMs: Long? get() = DateTimeUtils.parseUtcEpochMillis(completedAt)
}

/** Row from `GET /api/v1/inventory/stats/suppliers` (native inventory only). */
data class SupplierStats(
    val supplierId: Int? = null,
    val supplierName: String = "",
    val spoolCount: Int = 0,
    val remainingGrams: Double = 0.0,
    val consumedGrams: Double = 0.0,
    val cost: Double = 0.0,
)

/** Row from `GET /api/v1/inventory/stats/material-numbers` (native inventory only). */
data class MaterialNumberStats(
    val materialNumber: String = "",
    val spoolCount: Int = 0,
    val remainingGrams: Double = 0.0,
    val consumedGrams: Double = 0.0,
    val cost: Double = 0.0,
)

/** Wire action for `POST /api/v1/smart-plugs/{id}/control`. */
enum class SmartPlugAction(val wireName: String) {
    ON("on"),
    OFF("off"),
    TOGGLE("toggle"),
}

/**
 * Printbuddy REST repository covering Projects, Maintenance, Statistics, Server
 * Settings, and Smart Plugs.
 *
 * Key contract rules:
 * - Preserves load-bearing trailing slashes on `/api/v1/projects/`,
 *   `/api/v1/smart-plugs/`, `/api/v1/users/`, and **`PUT /api/v1/settings/`**.
 * - Omits absent Printbuddy 0.2.5.7b1 maintenance log routes (`/maintenance/.../log`)
 *   and counted `prints`/`grams` interval units.
 * - Unlinking a project folder sends `project_id: 0` (NOT `null`).
 * - Calendar-day statistics queries (`date_from`/`date_to`) always attach
 *   `tz=<IANA timezone>`.
 * - `PUT /api/v1/settings/` fails closed with `403` in `API_KEY` mode and
 *   `GET /api/v1/settings` preserves explicit `null` keys so [ServerSettings.hasKey]
 *   distinguishes unsupported keys from present `null` values.
 * - Smart plugs only wire `GET /smart-plugs/`, `GET /smart-plugs/{id}/status`,
 *   and `POST /smart-plugs/{id}/control` (no CRUD routes exist in the contract).
 */
class ExtrasRepository(private val api: PrintbuddyApiClient) {

    @Volatile
    private var hasSlimUsers: Boolean? = null

    // ==================== Projects ====================

    /** `GET /api/v1/projects/[?status=]` (trailing slash required). */
    suspend fun listProjects(status: String? = null): List<Project> {
        val query = status?.trim()?.takeIf { it.isNotEmpty() }?.let { mapOf("status" to it) }
        val raw = api.get(ENDPOINT_PROJECTS, query = query)
        return parseJsonObjectList(raw, "projects", Project::fromMap)
    }

    /** `GET /api/v1/projects/templates`. */
    suspend fun listProjectTemplates(): List<Project> {
        val raw = api.get("$ENDPOINT_PROJECT_BASE/templates")
        return parseJsonObjectList(raw, "project templates", Project::fromMap)
    }

    /** `GET /api/v1/projects/{id}`. */
    suspend fun getProject(projectId: Int): ProjectDetail {
        val raw = api.get("$ENDPOINT_PROJECT_BASE/$projectId")
        return parseRequiredProjectDetail(raw, "project")
    }

    /** `POST /api/v1/projects/` (trailing slash required). */
    suspend fun createProject(request: ProjectCreateUpdate): ProjectDetail {
        val raw = api.post(ENDPOINT_PROJECTS, jsonBody = request.toCreateJson().toString())
        return parseRequiredProjectDetail(raw, "created project")
    }

    /** `PATCH /api/v1/projects/{id}`. */
    suspend fun updateProject(projectId: Int, request: ProjectCreateUpdate): ProjectDetail {
        val raw = api.patch(
            path = "$ENDPOINT_PROJECT_BASE/$projectId",
            jsonBody = request.toUpdateJson().toString(),
        )
        return parseRequiredProjectDetail(raw, "updated project")
    }

    /** `DELETE /api/v1/projects/{id}`. */
    suspend fun deleteProject(projectId: Int) {
        api.delete("$ENDPOINT_PROJECT_BASE/$projectId")
    }

    /** `POST /api/v1/projects/from-template/{templateId}?name=`. */
    suspend fun createProjectFromTemplate(templateId: Int, name: String): ProjectDetail {
        val raw = api.post(
            path = "$ENDPOINT_PROJECT_BASE/from-template/$templateId",
            query = mapOf("name" to name),
        )
        return parseRequiredProjectDetail(raw, "project from template")
    }

    /** `POST /api/v1/projects/{id}/create-template`. */
    suspend fun createTemplateFromProject(projectId: Int) {
        api.post("$ENDPOINT_PROJECT_BASE/$projectId/create-template")
    }

    /** `POST /api/v1/projects/import/file` (streaming multipart `file`). */
    suspend fun importProjectFile(
        contentResolver: ContentResolver,
        uri: Uri,
        fileName: String,
        contentType: String? = null,
        contentLength: Long? = null,
        onProgress: ((bytesWritten: Long, totalBytes: Long) -> Unit)? = null,
    ): ProjectDetail = importProjectFile(
        body = contentUriRequestBody(contentResolver, uri, contentType, contentLength, onProgress),
        fileName = fileName,
    )

    /** Pure [RequestBody] overload of [importProjectFile]. */
    suspend fun importProjectFile(body: RequestBody, fileName: String): ProjectDetail {
        val raw = api.postMultipart(
            path = "$ENDPOINT_PROJECT_BASE/import/file",
            fieldName = "file",
            fileName = fileName,
            body = body,
        )
        return parseRequiredProjectDetail(raw, "imported project")
    }

    /** Streams `GET /api/v1/projects/{id}/export?format=zip` into [output]. */
    suspend fun exportProjectTo(
        projectId: Int,
        output: OutputStream,
        format: String = "zip",
        maxBytes: Long = Long.MAX_VALUE,
        onProgress: ((bytesRead: Long, totalBytes: Long) -> Unit)? = null,
    ) {
        api.downloadTo(
            path = "$ENDPOINT_PROJECT_BASE/$projectId/export",
            output = output,
            query = mapOf("format" to format),
            maxBytes = maxBytes,
            onProgress = onProgress,
        )
    }

    /** `GET /api/v1/projects/{id}/archives?limit=50&offset=0`. */
    suspend fun getProjectArchives(
        projectId: Int,
        limit: Int = 50,
        offset: Int = 0,
    ): List<ArchivePreview> {
        val raw = api.get(
            path = "$ENDPOINT_PROJECT_BASE/$projectId/archives",
            query = linkedMapOf(
                "limit" to limit.coerceAtLeast(1),
                "offset" to offset.coerceAtLeast(0),
            ),
        )
        return parseJsonObjectList(raw, "project archives", ArchivePreview::fromMap)
    }

    /** `POST /api/v1/projects/{id}/add-archives`. */
    suspend fun addArchives(projectId: Int, archiveIds: List<Int>) {
        if (archiveIds.isEmpty()) return
        val body = JSONObject().put("archive_ids", intArray(archiveIds))
        api.post("$ENDPOINT_PROJECT_BASE/$projectId/add-archives", jsonBody = body.toString())
    }

    /** `POST /api/v1/projects/{id}/remove-archives`. */
    suspend fun removeArchives(projectId: Int, archiveIds: List<Int>) {
        if (archiveIds.isEmpty()) return
        val body = JSONObject().put("archive_ids", intArray(archiveIds))
        api.post("$ENDPOINT_PROJECT_BASE/$projectId/remove-archives", jsonBody = body.toString())
    }

    /** `GET /api/v1/projects/{id}/queue`. */
    suspend fun getProjectQueue(projectId: Int): List<QueueItem> {
        val raw = api.get("$ENDPOINT_PROJECT_BASE/$projectId/queue")
        return parseJsonObjectList(raw, "project queue", QueueItem::fromMap)
    }

    /** `POST /api/v1/projects/{id}/add-queue`. */
    suspend fun addProjectQueue(projectId: Int, queueItemIds: List<Int>) {
        if (queueItemIds.isEmpty()) return
        val body = JSONObject().put("queue_item_ids", intArray(queueItemIds))
        api.post("$ENDPOINT_PROJECT_BASE/$projectId/add-queue", jsonBody = body.toString())
    }

    /**
     * `GET /api/v1/projects/{id}/file-progress`. Returns `null` when absent
     * (`404`/`405`). Printbuddy 0.2.5.7b1 reports `file_id` and `completed_count`
     * only (no `projectFileStatus` queued/printing/failed/rejected counters).
     */
    suspend fun getProjectFileProgress(projectId: Int): List<ProjectFileProgress>? =
        catchRouteAbsent(null) {
            val raw = api.get("$ENDPOINT_PROJECT_BASE/$projectId/file-progress")
            parseJsonObjectList(raw, "project file progress", ProjectFileProgress::fromMap)
        }

    // --- Project BOM CRUD ---

    /** `GET /api/v1/projects/{id}/bom`. */
    suspend fun getProjectBom(projectId: Int): List<ProjectBomItem> {
        val raw = api.get("$ENDPOINT_PROJECT_BASE/$projectId/bom")
        return parseJsonObjectList(raw, "project BOM", ProjectBomItem::fromMap)
    }

    /** `POST /api/v1/projects/{id}/bom`. */
    suspend fun addProjectBomItem(
        projectId: Int,
        input: ProjectBomItemInput,
    ): ProjectBomItem? {
        val raw = api.post(
            path = "$ENDPOINT_PROJECT_BASE/$projectId/bom",
            jsonBody = input.toJson().toString(),
        )
        return parseJsonObjectOrNull(raw)?.toMap()?.let(ProjectBomItem::fromMap)
    }

    /** `PATCH /api/v1/projects/{id}/bom/{itemId}`. */
    suspend fun updateProjectBomItem(
        projectId: Int,
        itemId: Int,
        input: ProjectBomItemInput,
    ): ProjectBomItem? {
        val raw = api.patch(
            path = "$ENDPOINT_PROJECT_BASE/$projectId/bom/$itemId",
            jsonBody = input.toJson().toString(),
        )
        return parseJsonObjectOrNull(raw)?.toMap()?.let(ProjectBomItem::fromMap)
    }

    /** `DELETE /api/v1/projects/{id}/bom/{itemId}`. */
    suspend fun deleteProjectBomItem(projectId: Int, itemId: Int) {
        api.delete("$ENDPOINT_PROJECT_BASE/$projectId/bom/$itemId")
    }

    // --- Project attachments, cover, timeline & linked folders ---

    /** `POST /api/v1/projects/{id}/attachments` (streaming multipart `file`). */
    suspend fun uploadProjectAttachment(
        projectId: Int,
        contentResolver: ContentResolver,
        uri: Uri,
        fileName: String,
        contentType: String? = null,
        contentLength: Long? = null,
        onProgress: ((bytesWritten: Long, totalBytes: Long) -> Unit)? = null,
    ) {
        api.postMultipart(
            path = "$ENDPOINT_PROJECT_BASE/$projectId/attachments",
            fieldName = "file",
            fileName = fileName,
            body = contentUriRequestBody(contentResolver, uri, contentType, contentLength, onProgress),
        )
    }

    /** Streams `GET /api/v1/projects/{id}/attachments/{encFilename}` into [output]. */
    suspend fun downloadProjectAttachmentTo(
        projectId: Int,
        filename: String,
        output: OutputStream,
        maxBytes: Long = Long.MAX_VALUE,
        onProgress: ((bytesRead: Long, totalBytes: Long) -> Unit)? = null,
    ) {
        api.downloadTo(
            path = "$ENDPOINT_PROJECT_BASE/$projectId/attachments/${encodePathSegment(filename)}",
            output = output,
            maxBytes = maxBytes,
            onProgress = onProgress,
        )
    }

    /** `DELETE /api/v1/projects/{id}/attachments/{encFilename}`. */
    suspend fun deleteProjectAttachment(projectId: Int, filename: String) {
        api.delete("$ENDPOINT_PROJECT_BASE/$projectId/attachments/${encodePathSegment(filename)}")
    }

    /** Token-free media URL for `GET /api/v1/projects/{id}/cover-image[?v=<filename>]`. */
    fun projectCoverUrl(projectId: Int, version: String? = null): String {
        val base = "$ENDPOINT_PROJECT_BASE/$projectId/cover-image"
        val clean = version?.trim()?.takeIf { it.isNotEmpty() }
        return if (clean != null) {
            api.mediaUrl("$base?v=${encodeQueryComponent(clean)}")
        } else {
            api.mediaUrl(base)
        }
    }

    /** `POST /api/v1/projects/{id}/cover-image` (streaming multipart `file`). */
    suspend fun uploadProjectCoverImage(
        projectId: Int,
        contentResolver: ContentResolver,
        uri: Uri,
        fileName: String,
        contentType: String? = null,
        contentLength: Long? = null,
        onProgress: ((bytesWritten: Long, totalBytes: Long) -> Unit)? = null,
    ) {
        api.postMultipart(
            path = "$ENDPOINT_PROJECT_BASE/$projectId/cover-image",
            fieldName = "file",
            fileName = fileName,
            body = contentUriRequestBody(contentResolver, uri, contentType, contentLength, onProgress),
        )
    }

    /** `DELETE /api/v1/projects/{id}/cover-image`. */
    suspend fun deleteProjectCoverImage(projectId: Int) {
        api.delete("$ENDPOINT_PROJECT_BASE/$projectId/cover-image")
    }

    /** `GET /api/v1/projects/{id}/timeline[?limit=]`. Degrades non-auth errors (incl. 500) to empty. */
    suspend fun getProjectTimeline(
        projectId: Int,
        limit: Int? = null,
    ): List<ProjectTimelineEvent> = catchNonAuth(emptyList()) {
        val query = limit?.let { mapOf("limit" to it.coerceAtLeast(1)) }
        val raw = api.get("$ENDPOINT_PROJECT_BASE/$projectId/timeline", query = query)
        parseJsonObjectList(raw, "project timeline", ProjectTimelineEvent::fromMap)
    }

    /** `GET /api/v1/library/folders/by-project/{id}`. */
    suspend fun getProjectLinkedFolders(projectId: Int): List<LibraryFolder> {
        val raw = api.get("/api/v1/library/folders/by-project/$projectId")
        return parseJsonObjectList(raw, "project linked folders", LibraryFolder::fromMap)
    }

    /** Links a library folder to [projectId], sending `project_id: 0` (NOT `null`) to unlink. */
    suspend fun setFolderProject(folderId: Int, projectId: Int?) {
        val body = JSONObject().put("project_id", projectId ?: 0)
        api.put("/api/v1/library/folders/$folderId", jsonBody = body.toString())
    }

    /** `GET /api/v1/library/files?project_id={id}&include_root=false&with_variant_members=true`. */
    suspend fun getProjectFiles(projectId: Int): List<LibraryFile> {
        val raw = api.get(
            path = "/api/v1/library/files",
            query = linkedMapOf(
                "project_id" to projectId,
                "include_root" to false,
                "with_variant_members" to true,
            ),
        )
        return parseJsonObjectList(raw, "project files", LibraryFile::fromMap)
    }

    // ==================== Maintenance ====================
    // Note: `/maintenance/.../log` and counted `prints`/`grams` intervals are
    // absent on Printbuddy 0.2.5.7b1 and intentionally not exposed here.

    /** `GET /api/v1/maintenance/overview`. */
    suspend fun getMaintenanceOverview(): List<MaintenanceOverview> {
        val raw = api.get("$ENDPOINT_MAINTENANCE/overview")
        return parseJsonObjectList(raw, "maintenance overview", MaintenanceOverview::fromMap)
    }

    /** `GET /api/v1/maintenance/printers/{printerId}`. Degrades non-auth errors to `null`. */
    suspend fun getPrinterMaintenance(printerId: Int): MaintenanceOverview? =
        catchNonAuth(null) {
            val raw = api.get("$ENDPOINT_MAINTENANCE/printers/$printerId")
            MaintenanceOverview.fromJson(requireJsonObject(raw, "printer maintenance"))
        }

    /** `GET /api/v1/maintenance/types`. */
    suspend fun listMaintenanceTypes(): List<MaintenanceType> {
        val raw = api.get("$ENDPOINT_MAINTENANCE/types")
        return parseJsonObjectList(raw, "maintenance types", MaintenanceType::fromMap)
    }

    /** `POST /api/v1/maintenance/types`. */
    suspend fun createMaintenanceType(input: MaintenanceTypeInput): MaintenanceType {
        val raw = api.post("$ENDPOINT_MAINTENANCE/types", jsonBody = input.toJson().toString())
        return MaintenanceType.fromMap(requireJsonObject(raw, "maintenance type").toMap())
            ?: throw ApiException(
                code = ApiErrorCode.MALFORMED_RESPONSE,
                detail = "Malformed maintenance type response",
            )
    }

    /** `PATCH /api/v1/maintenance/types/{typeId}`. */
    suspend fun updateMaintenanceType(typeId: Int, input: MaintenanceTypeInput) {
        api.patch("$ENDPOINT_MAINTENANCE/types/$typeId", jsonBody = input.toJson().toString())
    }

    /** `DELETE /api/v1/maintenance/types/{typeId}` (system types are soft-hidden). */
    suspend fun deleteMaintenanceType(typeId: Int) {
        api.delete("$ENDPOINT_MAINTENANCE/types/$typeId")
    }

    /** `POST /api/v1/maintenance/types/restore-defaults`. */
    suspend fun restoreDefaultMaintenanceTypes() {
        api.post("$ENDPOINT_MAINTENANCE/types/restore-defaults")
    }

    /** `POST /api/v1/maintenance/printers/{printerId}/assign/{typeId}`. */
    suspend fun assignMaintenanceType(printerId: Int, typeId: Int) {
        api.post("$ENDPOINT_MAINTENANCE/printers/$printerId/assign/$typeId")
    }

    /**
     * `PATCH /api/v1/maintenance/items/{itemId}`. Setting [clearInterval] = `true`
     * sends explicit `null` for BOTH `custom_interval_hours` and `custom_interval_type`.
     */
    suspend fun updateMaintenanceItem(
        itemId: Int,
        enabled: Boolean? = null,
        customIntervalHours: Double? = null,
        customInterval: MaintenanceInterval? = null,
        clearInterval: Boolean = false,
    ) {
        val body = JSONObject().apply {
            enabled?.let { put("enabled", it) }
            if (clearInterval) {
                put("custom_interval_hours", JSONObject.NULL)
                put("custom_interval_type", JSONObject.NULL)
            } else {
                customIntervalHours?.let { put("custom_interval_hours", it) }
                customInterval?.let { put("custom_interval_type", it.wireName) }
            }
        }
        api.patch("$ENDPOINT_MAINTENANCE/items/$itemId", jsonBody = body.toString())
    }

    /** `DELETE /api/v1/maintenance/items/{itemId}` (unassign custom type). */
    suspend fun deleteMaintenanceItem(itemId: Int) {
        api.delete("$ENDPOINT_MAINTENANCE/items/$itemId")
    }

    /** `POST /api/v1/maintenance/items/{itemId}/perform`. */
    suspend fun completeMaintenanceItem(itemId: Int, notes: String? = null) {
        val body = JSONObject().put("notes", notes ?: JSONObject.NULL)
        api.post("$ENDPOINT_MAINTENANCE/items/$itemId/perform", jsonBody = body.toString())
    }

    /** `GET /api/v1/maintenance/items/{itemId}/history`. */
    suspend fun getMaintenanceItemHistory(itemId: Int): List<MaintenanceHistoryEntry> {
        val raw = api.get("$ENDPOINT_MAINTENANCE/items/$itemId/history")
        return parseJsonObjectList(raw, "maintenance history", MaintenanceHistoryEntry::fromMap)
    }

    // ==================== Statistics ====================

    /** `GET /api/v1/archives/stats` (`dateFrom`/`dateTo` are inclusive `YYYY-MM-DD`). */
    suspend fun getArchiveStats(
        dateFrom: String? = null,
        dateTo: String? = null,
        createdById: Int? = null,
        timeZoneId: String = TimeZone.getDefault().id,
    ): ArchiveStats {
        val query = LinkedHashMap<String, Any?>()
        putDayRangeQuery(query, dateFrom, dateTo, timeZoneId)
        createdById?.let { query["created_by_id"] = it }
        val raw = api.get(ENDPOINT_ARCHIVE_STATS, query = query.takeIf { it.isNotEmpty() })
        return ArchiveStats.fromJson(requireJsonObject(raw, "archive stats"))
    }

    /**
     * Paginates `GET /api/v1/archives/slim` (500/page, hard cap [MAX_SLIM_ARCHIVES] = 10,000)
     * for client-side trends/heatmaps.
     */
    suspend fun getArchiveSlim(
        dateFrom: String? = null,
        dateTo: String? = null,
        createdById: Int? = null,
        timeZoneId: String = TimeZone.getDefault().id,
        maxItems: Int = MAX_SLIM_ARCHIVES,
    ): List<ArchiveSlim> {
        val cap = maxItems.coerceIn(1, MAX_SLIM_ARCHIVES)
        val out = ArrayList<ArchiveSlim>()
        var offset = 0
        while (offset < cap) {
            val query = linkedMapOf<String, Any?>(
                "limit" to SLIM_PAGE_SIZE,
                "offset" to offset,
            )
            putDayRangeQuery(query, dateFrom, dateTo, timeZoneId)
            createdById?.let { query["created_by_id"] = it }
            val raw = api.get(ENDPOINT_ARCHIVE_SLIM, query = query)
            val arr = requireJsonArray(raw, "archive slim")
            val pageSize = arr.length()
            for (i in 0 until pageSize) {
                val obj = arr.optJSONObject(i) ?: continue
                out.add(parseArchiveSlim(obj.toMap()))
                if (out.size >= cap) return out
            }
            if (pageSize < SLIM_PAGE_SIZE) break
            offset += SLIM_PAGE_SIZE
        }
        return out
    }

    /** `GET /api/v1/archives/analysis/failures` (provide [days] or [dateFrom]/[dateTo]). */
    suspend fun getFailureAnalysis(
        days: Int? = null,
        dateFrom: String? = null,
        dateTo: String? = null,
        createdById: Int? = null,
        printerId: Int? = null,
        projectId: Int? = null,
        timeZoneId: String = TimeZone.getDefault().id,
    ): FailureAnalysis {
        val query = LinkedHashMap<String, Any?>()
        days?.let { query["days"] = it }
        putDayRangeQuery(query, dateFrom, dateTo, timeZoneId)
        createdById?.let { query["created_by_id"] = it }
        printerId?.let { query["printer_id"] = it }
        projectId?.let { query["project_id"] = it }
        val raw = api.get(ENDPOINT_ARCHIVE_FAILURES, query = query.takeIf { it.isNotEmpty() })
        return FailureAnalysis.fromJson(requireJsonObject(raw, "failure analysis"))
    }

    /** Fetches [ArchiveStats] and [FailureAnalysis] concurrently (failure analysis degrades to `null`). */
    suspend fun getServerStats(
        days: Int? = null,
        dateFrom: String? = null,
        dateTo: String? = null,
        createdById: Int? = null,
        timeZoneId: String = TimeZone.getDefault().id,
    ): ServerStats = coroutineScope {
        val statsDeferred = async {
            getArchiveStats(dateFrom = dateFrom, dateTo = dateTo, createdById = createdById, timeZoneId = timeZoneId)
        }
        val failuresDeferred = async {
            catchNonAuth(null, allowForbidden = true) {
                getFailureAnalysis(
                    days = days,
                    dateFrom = dateFrom,
                    dateTo = dateTo,
                    createdById = createdById,
                    timeZoneId = timeZoneId,
                )
            }
        }
        ServerStats(
            archiveStats = statsDeferred.await(),
            failureAnalysis = failuresDeferred.await(),
        )
    }

    /**
     * Lists users for the statistics filter picker: tries `GET /api/v1/users/slim`
     * first (works with API keys), falling back to `GET /api/v1/users/` (trailing
     * slash) on `403`/`404`/`405`/`422`. Returns `null` when both return `403`.
     */
    suspend fun listUsersForFilter(): List<UserSummary>? {
        if (hasSlimUsers != false) {
            try {
                val raw = api.get(ENDPOINT_USERS_SLIM)
                hasSlimUsers = true
                return parseJsonObjectList(raw, "users", UserSummary::fromMap)
                    .sortedBy { it.username.lowercase(Locale.US) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (hasSlimUsers == true ||
                    !(e.isForbidden || e.isRouteAbsent || e.statusCode == 422)
                ) {
                    throw e
                }
                hasSlimUsers = false
            }
        }
        return try {
            val raw = api.get(ENDPOINT_USERS)
            parseJsonObjectList(raw, "users", UserSummary::fromMap)
                .sortedBy { it.username.lowercase(Locale.US) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.isForbidden) null else throw e
        }
    }

    /** `GET /api/v1/inventory/stats/suppliers` (native inventory only). */
    suspend fun getSupplierStats(
        dateFrom: String? = null,
        dateTo: String? = null,
        timeZoneId: String = TimeZone.getDefault().id,
    ): List<SupplierStats>? = catchRouteAbsent(null) {
        val query = LinkedHashMap<String, Any?>()
        putDayRangeQuery(query, dateFrom, dateTo, timeZoneId)
        val raw = api.get(ENDPOINT_SUPPLIER_STATS, query = query.takeIf { it.isNotEmpty() })
        parseJsonObjectList(raw, "supplier stats") { m ->
            SupplierStats(
                supplierId = m["supplier_id"].asIntOrNull(),
                supplierName = m["supplier_name"].asNonBlankString().orEmpty(),
                spoolCount = m["spool_count"].asIntOrNull() ?: 0,
                remainingGrams = m["remaining_g"].asDoubleOrNull() ?: 0.0,
                consumedGrams = m["consumed_g"].asDoubleOrNull() ?: 0.0,
                cost = m["cost"].asDoubleOrNull() ?: 0.0,
            )
        }
    }

    /** `GET /api/v1/inventory/stats/material-numbers` (native inventory only). */
    suspend fun getMaterialNumberStats(
        dateFrom: String? = null,
        dateTo: String? = null,
        timeZoneId: String = TimeZone.getDefault().id,
    ): List<MaterialNumberStats>? = catchRouteAbsent(null) {
        val query = LinkedHashMap<String, Any?>()
        putDayRangeQuery(query, dateFrom, dateTo, timeZoneId)
        val raw = api.get(ENDPOINT_MATERIAL_NUMBER_STATS, query = query.takeIf { it.isNotEmpty() })
        parseJsonObjectList(raw, "material number stats") { m ->
            MaterialNumberStats(
                materialNumber = m["material_number"].asNonBlankString().orEmpty(),
                spoolCount = m["spool_count"].asIntOrNull() ?: 0,
                remainingGrams = m["remaining_g"].asDoubleOrNull() ?: 0.0,
                consumedGrams = m["consumed_g"].asDoubleOrNull() ?: 0.0,
                cost = m["cost"].asDoubleOrNull() ?: 0.0,
            )
        }
    }

    // ==================== Server Settings ====================

    /**
     * `GET /api/v1/settings` (no trailing slash on GET). Preserves explicit
     * JSON `null` entries so [ServerSettings.hasKey] reports supported keys.
     */
    suspend fun getSettings(): ServerSettings {
        val raw = api.get(ENDPOINT_SETTINGS_GET)
        return ServerSettings.fromMap(requireJsonObject(raw, "server settings").toMapPreservingNulls())
    }

    /** `GET /api/v1/settings/ui-flags` (any signed-in user/key; carries `low_stock_threshold`). */
    suspend fun getUiFlags(): ServerSettings = catchNonAuth(ServerSettings(), allowForbidden = true) {
        val raw = api.get("$ENDPOINT_SETTINGS_GET/ui-flags")
        ServerSettings.fromMap(requireJsonObject(raw, "ui flags").toMapPreservingNulls())
    }

    /** `GET /api/v1/settings/ui-preferences` (any signed-in user/key; carries `require_plate_clear`). */
    suspend fun getUiPreferences(): ServerSettings =
        catchNonAuth(ServerSettings(), allowForbidden = true) {
            val raw = api.get("$ENDPOINT_SETTINGS_GET/ui-preferences")
            ServerSettings.fromMap(requireJsonObject(raw, "ui preferences").toMapPreservingNulls())
        }

    /**
     * `PUT /api/v1/settings/` (**trailing slash is load-bearing** — without it
     * FastAPI redirects and HTTP clients may replay as GET, dropping the write).
     * Requires `settings:update` (denied to API keys). When [knownKeys] is
     * provided, filters [changes] to keys previously seen in [getSettings].
     */
    suspend fun updateSettings(
        changes: Map<String, Any?>,
        knownKeys: Set<String>? = null,
    ): ServerSettings {
        requireNonApiKey(api, "API keys cannot modify server settings")
        val filtered = if (knownKeys != null) {
            changes.filterKeys { it in knownKeys }
        } else {
            changes
        }
        val raw = api.put(
            path = ENDPOINT_SETTINGS_PUT,
            jsonBody = filtered.toJsonPreservingNulls().toString(),
        )
        return ServerSettings.fromMap(requireJsonObject(raw, "server settings").toMapPreservingNulls())
    }

    // ==================== Smart Plugs ====================
    // Note: Only list, status, and control are wired in the Printbuddy contract
    // (no smart-plug create/update/delete routes).

    /** `GET /api/v1/smart-plugs/` (trailing slash required). */
    suspend fun listSmartPlugs(): List<SmartPlug> {
        val raw = api.get(ENDPOINT_SMART_PLUGS)
        return parseJsonObjectList(raw, "smart plugs", SmartPlug::fromMap)
    }

    /** Returns the [SmartPlug] matching [plugId] from [listSmartPlugs], or `null`. */
    suspend fun getSmartPlug(plugId: Int): SmartPlug? =
        listSmartPlugs().firstOrNull { it.id == plugId }

    /** `GET /api/v1/smart-plugs/{id}/status`. Degrades non-auth errors to `null`. */
    suspend fun getSmartPlugStatus(plugId: Int): SmartPlugStatus? = catchNonAuth(null) {
        val raw = api.get("$ENDPOINT_SMART_PLUG_BASE/$plugId/status")
        SmartPlugStatus.fromJson(requireJsonObject(raw, "smart plug status"))
    }

    /** Resolves a printer's primary card plug via [SmartPlug.forPrinterCard] and fetches its status. */
    suspend fun getSmartPlugForPrinter(printerId: Int): SmartPlugReading? {
        val plug = SmartPlug.forPrinterCard(listSmartPlugs(), printerId) ?: return null
        return SmartPlugReading(plug = plug, status = getSmartPlugStatus(plug.id))
    }

    /** `POST /api/v1/smart-plugs/{id}/control` (`{"action": "on"|"off"|"toggle"}`). */
    suspend fun controlSmartPlug(plugId: Int, action: SmartPlugAction) {
        val body = JSONObject().put("action", action.wireName)
        api.post("$ENDPOINT_SMART_PLUG_BASE/$plugId/control", jsonBody = body.toString())
    }

    /** Toggles [plugId] via [controlSmartPlug]. */
    suspend fun toggleSmartPlug(plugId: Int) = controlSmartPlug(plugId, SmartPlugAction.TOGGLE)

    /** Switches [plugId] on or off via [controlSmartPlug]. */
    suspend fun setSmartPlugPower(plugId: Int, on: Boolean) =
        controlSmartPlug(plugId, if (on) SmartPlugAction.ON else SmartPlugAction.OFF)

    // ==================== Home Assistant Selects ====================

    /**
     * `GET /api/v1/ha-selects/by-printer/{printerId}/states[?surface=card|camera]`.
     *
     * Callers distinguish absent routes (`404`/`405`) and `403` from transient
     * errors so older servers without HA selects stop being polled.
     */
    suspend fun getHaSelectStates(
        printerId: Int,
        surface: String? = null,
    ): List<PrinterHaSelectState> {
        val query = surface?.trim()?.takeIf { it.isNotEmpty() }?.let { mapOf("surface" to it) }
        val raw = api.get("$ENDPOINT_HA_SELECT_BASE/by-printer/$printerId/states", query = query)
        return parseJsonObjectList(raw, "HA select states", PrinterHaSelectState::fromMap)
    }

    /**
     * `POST /api/v1/ha-selects/{selectId}/select` (`{"option": "<exact>"}`).
     * Preserves exact option casing for Home Assistant's `select_option` service.
     */
    suspend fun chooseHaSelectOption(selectId: Int, option: String): PrinterHaSelectState {
        val body = JSONObject().put("option", option)
        val raw = api.post("$ENDPOINT_HA_SELECT_BASE/$selectId/select", jsonBody = body.toString())
        val obj = requireJsonObject(raw, "HA select state")
        return PrinterHaSelectState.fromJson(obj) ?: throw ApiException(
            code = ApiErrorCode.MALFORMED_RESPONSE,
            detail = "Malformed HA select state response",
        )
    }

    // --- Private helpers ---

    private fun parseRequiredProjectDetail(raw: String, label: String): ProjectDetail {
        val obj = requireJsonObject(raw, label)
        return ProjectDetail.fromJson(obj) ?: throw ApiException(
            code = ApiErrorCode.MALFORMED_RESPONSE,
            detail = "Malformed $label response",
        )
    }

    private fun parseArchiveSlim(map: Map<String, Any?>): ArchiveSlim = ArchiveSlim(
        status = map["status"].asNonBlankString() ?: "unknown",
        createdAt = map["created_at"].asNonBlankString(),
        printerId = map["printer_id"].asIntOrNull(),
        printName = map["print_name"].asNonBlankString(),
        printTimeSeconds = map["print_time_seconds"].asIntOrNull(),
        actualTimeSeconds = map["actual_time_seconds"].asIntOrNull(),
        filamentUsedGrams = map["filament_used_grams"].asDoubleOrNull(),
        filamentType = map["filament_type"].asNonBlankString(),
        filamentColor = map["filament_color"].asNonBlankString(),
        startedAt = map["started_at"].asNonBlankString(),
        completedAt = map["completed_at"].asNonBlankString(),
        cost = map["cost"].asDoubleOrNull(),
        energyKwh = map["energy_kwh"].asDoubleOrNull(),
        energyCost = map["energy_cost"].asDoubleOrNull(),
        wearCost = map["wear_cost"].asDoubleOrNull(),
        quantity = map["quantity"].asIntOrNull() ?: 1,
    )

    private fun intArray(ids: List<Int>): JSONArray =
        JSONArray().apply { ids.forEach { put(it) } }

    companion object {
        const val SLIM_PAGE_SIZE = 500
        const val MAX_SLIM_ARCHIVES = 10_000
        private const val ENDPOINT_PROJECT_BASE = "/api/v1/projects"
        // Trailing slashes are load-bearing on FastAPI "/" routes.
        private const val ENDPOINT_PROJECTS = "/api/v1/projects/"
        private const val ENDPOINT_MAINTENANCE = "/api/v1/maintenance"
        private const val ENDPOINT_ARCHIVE_STATS = "/api/v1/archives/stats"
        private const val ENDPOINT_ARCHIVE_SLIM = "/api/v1/archives/slim"
        private const val ENDPOINT_ARCHIVE_FAILURES = "/api/v1/archives/analysis/failures"
        private const val ENDPOINT_USERS_SLIM = "/api/v1/users/slim"
        private const val ENDPOINT_USERS = "/api/v1/users/"
        private const val ENDPOINT_SUPPLIER_STATS = "/api/v1/inventory/stats/suppliers"
        private const val ENDPOINT_MATERIAL_NUMBER_STATS =
            "/api/v1/inventory/stats/material-numbers"
        private const val ENDPOINT_SETTINGS_GET = "/api/v1/settings"
        private const val ENDPOINT_SETTINGS_PUT = "/api/v1/settings/"
        private const val ENDPOINT_SMART_PLUG_BASE = "/api/v1/smart-plugs"
        private const val ENDPOINT_SMART_PLUGS = "/api/v1/smart-plugs/"
        private const val ENDPOINT_HA_SELECT_BASE = "/api/v1/ha-selects"
    }
}
