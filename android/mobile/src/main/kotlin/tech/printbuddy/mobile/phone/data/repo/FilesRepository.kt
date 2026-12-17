package tech.printbuddy.mobile.phone.data.repo

import android.content.ContentResolver
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import okhttp3.RequestBody
import org.json.JSONArray
import org.json.JSONObject
import tech.printbuddy.mobile.phone.data.model.FilamentRequirement
import tech.printbuddy.mobile.phone.data.model.FolderCreateUpdate
import tech.printbuddy.mobile.phone.data.model.LibraryFile
import tech.printbuddy.mobile.phone.data.model.LibraryFileDetail
import tech.printbuddy.mobile.phone.data.model.LibraryFolder
import tech.printbuddy.mobile.phone.data.model.LibraryListing
import tech.printbuddy.mobile.phone.data.model.LibraryMoveResult
import tech.printbuddy.mobile.phone.data.model.LibraryStats
import tech.printbuddy.mobile.phone.data.model.LibraryTag
import tech.printbuddy.mobile.phone.data.model.PlateListResponse
import tech.printbuddy.mobile.phone.data.model.PrinterFileListing
import tech.printbuddy.mobile.phone.data.model.PrinterStorage
import tech.printbuddy.mobile.phone.data.model.QueueCreateRequest
import tech.printbuddy.mobile.phone.data.model.QueueItem
import tech.printbuddy.mobile.phone.data.model.ZipExtractResponse
import tech.printbuddy.mobile.phone.data.model.asBoolOrNull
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
import java.io.OutputStream

/** Outcome of `POST /api/v1/library/bulk-delete`. */
data class BulkDeleteResult(
    val deletedFiles: Int = 0,
    val deletedFolders: Int = 0,
)

/** Outcome of `POST /api/v1/library/files/add-to-queue`. */
data class AddToQueueResult(
    val addedCount: Int = 0,
    val rejections: List<String> = emptyList(),
)

/** Outcome of `POST /api/v1/library/tags/bulk-assign`. */
data class TagBulkAssignResult(
    val filesUpdated: Int = 0,
    val associationsAdded: Int = 0,
    val associationsRemoved: Int = 0,
)

/** Entry inside `GET /api/v1/library/trash`. */
data class TrashFile(
    val id: Int,
    val filename: String,
    val fileSize: Long = 0L,
    val thumbnailPath: String? = null,
    val folderName: String? = null,
    val createdByUsername: String? = null,
    val deletedAt: String? = null,
    val autoPurgeAt: String? = null,
) {
    val deletedAtEpochMs: Long? get() = DateTimeUtils.parseUtcEpochMillis(deletedAt)
    val autoPurgeAtEpochMs: Long? get() = DateTimeUtils.parseUtcEpochMillis(autoPurgeAt)
}

/** Response from `GET /api/v1/library/trash`. */
data class TrashListing(
    val items: List<TrashFile> = emptyList(),
    val total: Int = 0,
    val retentionDays: Int? = null,
)

/** Result from `POST /api/v1/printers/{id}/files/upload`. */
data class UploadedPrinterFile(
    val path: String,
    val renamed: Boolean = false,
)

/** State of an async printer-file download job (`POST .../files/download-job`). */
enum class PrinterDownloadJobState {
    QUEUED,
    PREPARING,
    READY,
    FAILED,
    CANCELLED,
    UNKNOWN;

    val isTerminal: Boolean
        get() = this == READY || this == FAILED || this == CANCELLED

    companion object {
        fun fromWire(raw: String?): PrinterDownloadJobState = when (raw?.trim()?.lowercase()) {
            "queued" -> QUEUED
            "preparing" -> PREPARING
            "ready" -> READY
            "failed" -> FAILED
            "cancelled", "canceled" -> CANCELLED
            else -> UNKNOWN
        }
    }
}

/** Async server-side printer-file download preparation job. */
data class PrinterDownloadJob(
    val jobId: String,
    val printerId: Int,
    val state: PrinterDownloadJobState,
    val requested: Int = 0,
    val successful: Int = 0,
    val failed: Int = 0,
    val token: String? = null,
    val filename: String? = null,
    val message: String? = null,
) {
    val isComplete: Boolean get() = failed == 0 && successful >= requested
}

/**
 * Printbuddy REST repository for the file library (folders, files, streaming
 * uploads, photos, tags, variant groups, stats, trash) and printer on-device
 * storage (`/api/v1/printers/{id}/files*`).
 *
 * Key contract rules:
 * - `PUT /api/v1/library/folders/{id}` MUST send `0` (NOT `null`) to move a
 *   folder to root (`parent_id: 0`) or unlink a project (`project_id: 0`).
 * - Tag filtering repeats `tag_ids=1&tag_ids=2` and omits `folder_id`/`include_root`.
 * - Uploads stream directly from `ContentResolver` + `Uri` (or [RequestBody])
 *   with progress reporting; payloads are never buffered whole in RAM.
 * - Single-file printing enqueues via `POST /api/v1/queue/` (trailing slash;
 *   `POST /library/files/{id}/print` is `410 Gone`).
 * - No `GET /api/v1/library/files/{id}/download` route exists in the contract.
 */
class FilesRepository(private val api: PrintbuddyApiClient) {

    // --- Folders ---

    /** `GET /api/v1/library/folders` (nested tree). */
    suspend fun listFolders(): List<LibraryFolder> {
        val raw = api.get(ENDPOINT_FOLDERS)
        return parseJsonObjectList(raw, "library folders", LibraryFolder::fromMap)
    }

    /** `GET /api/v1/library/folders/by-project/{projectId}`. */
    suspend fun listFoldersByProject(projectId: Int): List<LibraryFolder> {
        val raw = api.get("$ENDPOINT_FOLDERS/by-project/$projectId")
        return parseJsonObjectList(raw, "project library folders", LibraryFolder::fromMap)
    }

    /** `POST /api/v1/library/folders`. */
    suspend fun createFolder(name: String, parentId: Int? = null): LibraryFolder? {
        val body = FolderCreateUpdate(name = name, parentId = parentId).toCreateJson()
        val raw = api.post(ENDPOINT_FOLDERS, jsonBody = body.toString())
        return parseJsonObjectOrNull(raw)?.let(LibraryFolder::fromJson)
    }

    /** `PUT /api/v1/library/folders/{id}` — rename only. */
    suspend fun renameFolder(folderId: Int, name: String): LibraryFolder? =
        updateFolder(folderId, FolderCreateUpdate(name = name))

    /**
     * `PUT /api/v1/library/folders/{id}`. Sends `0` (NOT `null`) when
     * `moveToRoot` or `unlinkProject` is `true`; `null` leaves the field unchanged.
     */
    suspend fun updateFolder(folderId: Int, update: FolderCreateUpdate): LibraryFolder? {
        val raw = api.put("$ENDPOINT_FOLDERS/$folderId", jsonBody = update.toUpdateJson().toString())
        return parseJsonObjectOrNull(raw)?.let(LibraryFolder::fromJson)
    }

    /** Moves [folderId] under [parentId], sending `parent_id: 0` (NOT `null`) for root. */
    suspend fun moveFolder(folderId: Int, parentId: Int?): LibraryFolder? {
        val body = JSONObject().put("parent_id", parentId ?: 0)
        val raw = api.put("$ENDPOINT_FOLDERS/$folderId", jsonBody = body.toString())
        return parseJsonObjectOrNull(raw)?.let(LibraryFolder::fromJson)
    }

    /** Links [folderId] to [projectId], sending `project_id: 0` (NOT `null`) to unlink. */
    suspend fun setFolderProject(folderId: Int, projectId: Int?): LibraryFolder? {
        val body = JSONObject().put("project_id", projectId ?: 0)
        val raw = api.put("$ENDPOINT_FOLDERS/$folderId", jsonBody = body.toString())
        return parseJsonObjectOrNull(raw)?.let(LibraryFolder::fromJson)
    }

    /** `DELETE /api/v1/library/folders/{id}` (deletes folder and contents). */
    suspend fun deleteFolder(folderId: Int) {
        api.delete("$ENDPOINT_FOLDERS/$folderId")
    }

    // --- Library files ---

    /** `GET /api/v1/library/files` for one folder (`folderId = null` lists root). */
    suspend fun listFiles(folderId: Int? = null): List<LibraryFile> {
        val query = linkedMapOf<String, Any?>(
            "include_root" to (folderId == null),
            "with_variant_members" to true,
        )
        folderId?.let { query["folder_id"] = it }
        val raw = api.get(ENDPOINT_FILES, query = query)
        return parseJsonObjectList(raw, "library files", LibraryFile::fromMap)
    }

    /** `GET /api/v1/library/files?include_root=false&with_variant_members=true` (all folders). */
    suspend fun listAllFiles(): List<LibraryFile> {
        val raw = api.get(
            path = ENDPOINT_FILES,
            query = linkedMapOf("include_root" to false, "with_variant_members" to true),
        )
        return parseJsonObjectList(raw, "library files", LibraryFile::fromMap)
    }

    /** `GET /api/v1/library/files?project_id={projectId}&include_root=false`. */
    suspend fun listFilesByProject(projectId: Int): List<LibraryFile> {
        val raw = api.get(
            path = ENDPOINT_FILES,
            query = linkedMapOf(
                "project_id" to projectId,
                "include_root" to false,
                "with_variant_members" to true,
            ),
        )
        return parseJsonObjectList(raw, "project files", LibraryFile::fromMap)
    }

    /**
     * `GET /api/v1/library/files?tag_ids=1&tag_ids=2` (repeated `tag_ids=` keys).
     * Omits `folder_id`/`include_root` because tag filtering is library-wide and
     * matches ALL provided tags.
     */
    suspend fun listFilesByTags(tagIds: List<Int>): List<LibraryFile> {
        val ids = tagIds.distinct()
        if (ids.isEmpty()) return emptyList()
        val raw = api.get(
            path = ENDPOINT_FILES,
            query = linkedMapOf("tag_ids" to ids, "with_variant_members" to true),
        )
        return parseJsonObjectList(raw, "tagged library files", LibraryFile::fromMap)
    }

    /** Fetches the folder tree and the files in [folderId] concurrently. */
    suspend fun listFolder(folderId: Int? = null): LibraryListing = coroutineScope {
        val foldersDeferred = async { listFolders() }
        val filesDeferred = async { listFiles(folderId) }
        LibraryListing(
            folders = foldersDeferred.await(),
            files = filesDeferred.await(),
            folderId = folderId,
        )
    }

    /** `GET /api/v1/library/files/{id}` (`notes`, `external_url`, `source_url`, `photos`). */
    suspend fun getFile(fileId: Int): LibraryFileDetail {
        val raw = api.get("$ENDPOINT_FILES/$fileId")
        return LibraryFileDetail.fromJson(requireJsonObject(raw, "library file detail"))
    }

    /**
     * `PUT /api/v1/library/files/{id}`. Pass `""` to clear `notes` or
     * `externalUrl`; `null` leaves the field unchanged.
     */
    suspend fun updateFile(
        fileId: Int,
        filename: String? = null,
        folderId: Int? = null,
        notes: String? = null,
        externalUrl: String? = null,
    ): LibraryFile? {
        val body = JSONObject().apply {
            filename?.let { put("filename", it) }
            folderId?.let { put("folder_id", it) }
            notes?.let { put("notes", it) }
            externalUrl?.let { put("external_url", it) }
        }
        val raw = api.put("$ENDPOINT_FILES/$fileId", jsonBody = body.toString())
        return parseJsonObjectOrNull(raw)?.let(LibraryFile::fromJson)
    }

    /** Convenience rename calling [updateFile]. */
    suspend fun renameFile(fileId: Int, filename: String): LibraryFile? =
        updateFile(fileId, filename = filename)

    /**
     * `POST /api/v1/library/files` — streams multipart upload directly from
     * [contentResolver] + [uri] with read/write timeouts disabled (no RAM buffering).
     */
    suspend fun uploadFile(
        contentResolver: ContentResolver,
        uri: Uri,
        fileName: String,
        folderId: Int? = null,
        targetPrinterId: Int? = null,
        generateStlThumbnails: Boolean = true,
        contentType: String? = null,
        contentLength: Long? = null,
        onProgress: ((bytesWritten: Long, totalBytes: Long) -> Unit)? = null,
    ): LibraryFile? = uploadFile(
        body = contentUriRequestBody(contentResolver, uri, contentType, contentLength, onProgress),
        fileName = fileName,
        folderId = folderId,
        targetPrinterId = targetPrinterId,
        generateStlThumbnails = generateStlThumbnails,
    )

    /** Pure [RequestBody] overload of [uploadFile] for tests and streaming callers. */
    suspend fun uploadFile(
        body: RequestBody,
        fileName: String,
        folderId: Int? = null,
        targetPrinterId: Int? = null,
        generateStlThumbnails: Boolean = true,
    ): LibraryFile? {
        val query = linkedMapOf<String, Any?>(
            "generate_stl_thumbnails" to generateStlThumbnails,
        )
        folderId?.let { query["folder_id"] = it }
        targetPrinterId?.let { query["target_printer_id"] = it }
        val raw = api.postMultipart(
            path = ENDPOINT_FILES,
            fieldName = "file",
            fileName = fileName,
            body = body,
            query = query,
        )
        return parseJsonObjectOrNull(raw)?.let(LibraryFile::fromJson)
    }

    /**
     * `POST /api/v1/library/files/extract-zip` — streams a ZIP upload directly
     * from [contentResolver] + [uri] and extracts its contents on the server.
     */
    suspend fun extractZip(
        contentResolver: ContentResolver,
        uri: Uri,
        fileName: String,
        folderId: Int? = null,
        preserveStructure: Boolean = true,
        createFolderFromZip: Boolean = true,
        generateStlThumbnails: Boolean = true,
        contentType: String? = "application/zip",
        contentLength: Long? = null,
        onProgress: ((bytesWritten: Long, totalBytes: Long) -> Unit)? = null,
    ): ZipExtractResponse = extractZip(
        body = contentUriRequestBody(contentResolver, uri, contentType, contentLength, onProgress),
        fileName = fileName,
        folderId = folderId,
        preserveStructure = preserveStructure,
        createFolderFromZip = createFolderFromZip,
        generateStlThumbnails = generateStlThumbnails,
    )

    /**
     * Pure [RequestBody] overload of [extractZip] for tests and streaming callers.
     */
    suspend fun extractZip(
        body: RequestBody,
        fileName: String,
        folderId: Int? = null,
        preserveStructure: Boolean = true,
        createFolderFromZip: Boolean = true,
        generateStlThumbnails: Boolean = true,
    ): ZipExtractResponse {
        val query = linkedMapOf<String, Any?>(
            "preserve_structure" to preserveStructure,
            "create_folder_from_zip" to createFolderFromZip,
            "generate_stl_thumbnails" to generateStlThumbnails,
        )
        folderId?.let { query["folder_id"] = it }
        val raw = api.postMultipart(
            path = "$ENDPOINT_FILES/extract-zip",
            fieldName = "file",
            fileName = fileName,
            body = body,
            query = query,
        )
        return ZipExtractResponse.fromJson(requireJsonObject(raw, "ZIP extraction"))
    }

    /** `DELETE /api/v1/library/files/{id}` (moves file to trash). */
    suspend fun deleteFile(fileId: Int) {
        api.delete("$ENDPOINT_FILES/$fileId")
    }

    /** `POST /api/v1/library/bulk-delete` (moves files and folders to trash). */
    suspend fun bulkDelete(
        fileIds: List<Int> = emptyList(),
        folderIds: List<Int> = emptyList(),
    ): BulkDeleteResult {
        if (fileIds.isEmpty() && folderIds.isEmpty()) return BulkDeleteResult()
        val body = JSONObject()
            .put("file_ids", JSONArray().apply { fileIds.forEach { put(it) } })
            .put("folder_ids", JSONArray().apply { folderIds.forEach { put(it) } })
        val raw = api.post("$ENDPOINT_LIBRARY/bulk-delete", jsonBody = body.toString())
        val map = parseJsonObjectOrNull(raw)?.toMap()
        return BulkDeleteResult(
            deletedFiles = map?.get("deleted_files").asIntOrNull() ?: fileIds.size,
            deletedFolders = map?.get("deleted_folders").asIntOrNull() ?: folderIds.size,
        )
    }

    /** `POST /api/v1/library/files/move` (`folderId = null` moves to root). */
    suspend fun moveFiles(fileIds: List<Int>, folderId: Int?): LibraryMoveResult {
        if (fileIds.isEmpty()) return LibraryMoveResult()
        val body = JSONObject()
            .put("file_ids", JSONArray().apply { fileIds.forEach { put(it) } })
            .put("folder_id", folderId ?: JSONObject.NULL)
        val raw = api.post("$ENDPOINT_FILES/move", jsonBody = body.toString())
        val obj = parseJsonObjectOrNull(raw) ?: return LibraryMoveResult(moved = fileIds.size)
        val parsed = LibraryMoveResult.fromJson(obj)
        val map = obj.toMap()
        return if (map["moved"] == null && parsed.skipped == 0) {
            parsed.copy(moved = fileIds.size)
        } else {
            parsed
        }
    }

    /** Convenience overload moving a single file to [folderId] (`null` = root). */
    suspend fun moveFile(fileId: Int, folderId: Int?): LibraryMoveResult =
        moveFiles(listOf(fileId), folderId)

    // --- Library file photos, G-code, plates & filament requirements ---

    /** `POST /api/v1/library/files/{id}/photos` (streaming multipart `file`, max 10 MB). */
    suspend fun addFilePhoto(
        fileId: Int,
        contentResolver: ContentResolver,
        uri: Uri,
        fileName: String,
        contentType: String? = null,
        contentLength: Long? = null,
        onProgress: ((bytesWritten: Long, totalBytes: Long) -> Unit)? = null,
    ): List<String> {
        val raw = api.postMultipart(
            path = "$ENDPOINT_FILES/$fileId/photos",
            fieldName = "file",
            fileName = fileName,
            body = contentUriRequestBody(contentResolver, uri, contentType, contentLength, onProgress),
        )
        return parseJsonObjectOrNull(raw)?.toMap()?.get("photos").asStringList()
    }

    /** `DELETE /api/v1/library/files/{id}/photos/{encFilename}`. */
    suspend fun deleteFilePhoto(fileId: Int, filename: String): List<String> {
        val raw = api.delete("$ENDPOINT_FILES/$fileId/photos/${encodePathSegment(filename)}")
        return parseJsonObjectOrNull(raw)?.toMap()?.get("photos").asStringList()
    }

    /** `GET /api/v1/library/files/{id}/plates`. Degrades to empty on non-auth/403 failure. */
    suspend fun getPlates(fileId: Int): PlateListResponse =
        catchNonAuth(PlateListResponse(), allowForbidden = true) {
            val raw = api.get("$ENDPOINT_FILES/$fileId/plates")
            parseJsonObjectOrNull(raw)?.let(PlateListResponse::fromJson) ?: PlateListResponse()
        }

    /** `GET /api/v1/library/files/{id}/filament-requirements`. */
    suspend fun getFilamentRequirements(
        fileId: Int,
        plateId: Int = 1,
        fullSlots: Boolean = true,
    ): List<FilamentRequirement> {
        val query = linkedMapOf<String, Any?>("plate_id" to plateId)
        if (fullSlots) query["full_slots"] = true
        return catchNonAuth(emptyList(), allowForbidden = true) {
            val raw = api.get("$ENDPOINT_FILES/$fileId/filament-requirements", query = query)
            val obj = parseJsonObjectOrNull(raw) ?: return@catchNonAuth emptyList()
            FilamentRequirement.parseList(obj)
        }
    }

    /** Token-free media URL for `GET /api/v1/library/files/{id}/thumbnail`. */
    fun thumbnailUrl(fileId: Int): String = api.mediaUrl("$ENDPOINT_FILES/$fileId/thumbnail")

    /** Token-free media URL for `GET /api/v1/library/files/{id}/photos/{encFilename}`. */
    fun photoUrl(fileId: Int, filename: String): String =
        api.mediaUrl("$ENDPOINT_FILES/$fileId/photos/${encodePathSegment(filename)}")

    // --- Print / queue ---

    /**
     * Queues a library file via `POST /api/v1/queue/` (trailing slash required;
     * `POST /library/files/{id}/print` is `410 Gone`).
     */
    suspend fun queueFile(
        fileId: Int,
        printerId: Int? = null,
        quantity: Int = 1,
        insertAtTop: Boolean = false,
        plateId: Int? = null,
        targetModel: String? = null,
        amsMapping: List<Int>? = null,
    ): QueueItem? {
        val req = QueueCreateRequest(
            libraryFileId = fileId,
            printerId = printerId,
            quantity = quantity,
            insertAtTop = insertAtTop,
            plateId = plateId,
            targetModel = targetModel,
            amsMapping = amsMapping,
        )
        val raw = api.post("/api/v1/queue/", jsonBody = req.toJson().toString())
        return parseJsonObjectOrNull(raw)?.let(QueueItem::fromJson)
    }

    /** Convenience helper enqueuing [fileId] with `insertAtTop = true`. */
    suspend fun printFile(
        fileId: Int,
        printerId: Int? = null,
        plateId: Int? = null,
        amsMapping: List<Int>? = null,
    ): QueueItem? = queueFile(
        fileId = fileId,
        printerId = printerId,
        insertAtTop = true,
        plateId = plateId,
        amsMapping = amsMapping,
    )

    /**
     * `POST /api/v1/library/files/add-to-queue`. At most one of [printerId] or
     * [targetModel] may be supplied. Throws `400` [ApiException] when nothing
     * was queued and rejection reasons were reported.
     */
    suspend fun bulkAddToQueue(
        fileIds: List<Int>,
        printerId: Int? = null,
        targetModel: String? = null,
    ): AddToQueueResult {
        require(printerId == null || targetModel == null) {
            "Specify at most one of printerId or targetModel"
        }
        if (fileIds.isEmpty()) return AddToQueueResult()
        val body = JSONObject().apply {
            put("file_ids", JSONArray().apply { fileIds.forEach { put(it) } })
            printerId?.let { put("printer_id", it) }
            targetModel?.trim()?.takeIf { it.isNotEmpty() }?.let { put("target_model", it) }
        }
        val raw = try {
            api.post("$ENDPOINT_FILES/add-to-queue", jsonBody = body.toString())
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.statusCode == 400) {
                val detailMap = parseJsonObjectOrNull(e.rawDetail)?.toMap()
                if (detailMap != null) {
                    val outcome = parseAddToQueue(detailMap)
                    val first = outcome.rejections.firstOrNull()
                        ?: detailMap["message"].asNonBlankString()
                        ?: e.detail
                    throw ApiException(ApiErrorCode.BAD_REQUEST, statusCode = 400, detail = first)
                }
            }
            throw e
        }
        val outcome = parseAddToQueue(parseJsonObjectOrNull(raw)?.toMap())
        if (outcome.addedCount == 0 && outcome.rejections.isNotEmpty()) {
            throw ApiException(
                code = ApiErrorCode.BAD_REQUEST,
                statusCode = 400,
                detail = outcome.rejections.first(),
            )
        }
        return outcome
    }

    // --- Tags ---

    /** `GET /api/v1/library/tags`. Returns `null` when absent (`404`/`405`). */
    suspend fun listTags(): List<LibraryTag>? = catchRouteAbsent(null) {
        val raw = api.get(ENDPOINT_TAGS)
        parseJsonObjectList(raw, "library tags", LibraryTag::fromMap)
    }

    /** `POST /api/v1/library/tags` (`409` on duplicate). */
    suspend fun createTag(name: String): LibraryTag {
        val raw = api.post(ENDPOINT_TAGS, jsonBody = JSONObject().put("name", name).toString())
        return LibraryTag.fromMap(requireJsonObject(raw, "library tag").toMap())
            ?: throw ApiException(ApiErrorCode.MALFORMED_RESPONSE, detail = "Malformed tag response")
    }

    /** `PATCH /api/v1/library/tags/{id}` (`409` on duplicate). */
    suspend fun renameTag(tagId: Int, name: String): LibraryTag {
        val raw = api.patch(
            path = "$ENDPOINT_TAGS/$tagId",
            jsonBody = JSONObject().put("name", name).toString(),
        )
        return LibraryTag.fromMap(requireJsonObject(raw, "library tag").toMap())
            ?: throw ApiException(ApiErrorCode.MALFORMED_RESPONSE, detail = "Malformed tag response")
    }

    /** `DELETE /api/v1/library/tags/{id}`. */
    suspend fun deleteTag(tagId: Int) {
        api.delete("$ENDPOINT_TAGS/$tagId")
    }

    /** `POST /api/v1/library/tags/bulk-assign` (`action`: `"add"`, `"remove"`, or `"replace"`). */
    suspend fun bulkAssignTags(
        fileIds: List<Int>,
        tagIds: List<Int>,
        action: String,
    ): TagBulkAssignResult {
        require(action in TAG_ACTIONS) { "Unsupported tag action: $action" }
        val body = JSONObject()
            .put("file_ids", JSONArray().apply { fileIds.forEach { put(it) } })
            .put("tag_ids", JSONArray().apply { tagIds.forEach { put(it) } })
            .put("action", action)
        val raw = api.post("$ENDPOINT_TAGS/bulk-assign", jsonBody = body.toString())
        val map = parseJsonObjectOrNull(raw)?.toMap()
        return TagBulkAssignResult(
            filesUpdated = map?.get("files_updated").asIntOrNull() ?: 0,
            associationsAdded = map?.get("associations_added").asIntOrNull() ?: 0,
            associationsRemoved = map?.get("associations_removed").asIntOrNull() ?: 0,
        )
    }

    // --- Variant groups ---

    /** `GET /api/v1/library/variant-groups/{id}`. Returns `null` on `404`/`405`. */
    suspend fun getVariantGroup(groupId: Int): Map<String, Any?>? = catchRouteAbsent(null) {
        val raw = api.get("$ENDPOINT_VARIANT_GROUPS/$groupId")
        requireJsonObject(raw, "variant group").toMap()
    }

    /** `POST /api/v1/library/variant-groups` (min 2 files). */
    suspend fun createVariantGroup(fileIds: List<Int>, name: String? = null): Map<String, Any?> {
        require(fileIds.size >= 2) { "Variant group requires at least 2 files" }
        val members = JSONArray().apply {
            fileIds.forEach { put(JSONObject().put("library_file_id", it)) }
        }
        val body = JSONObject().apply {
            put("members", members)
            name?.trim()?.takeIf { it.isNotEmpty() }?.let { put("name", it) }
        }
        val raw = api.post(ENDPOINT_VARIANT_GROUPS, jsonBody = body.toString())
        return requireJsonObject(raw, "variant group").toMap()
    }

    /** `PATCH /api/v1/library/variant-groups/{id}` (`memberFileIds` must be full membership). */
    suspend fun updateVariantGroup(
        groupId: Int,
        name: String? = null,
        memberFileIds: List<Int>? = null,
    ): Map<String, Any?> {
        val body = JSONObject().apply {
            name?.let { put("name", it) }
            memberFileIds?.let { ids ->
                put("member_file_ids", JSONArray().apply { ids.forEach { put(it) } })
            }
        }
        val raw = api.patch("$ENDPOINT_VARIANT_GROUPS/$groupId", jsonBody = body.toString())
        return requireJsonObject(raw, "variant group").toMap()
    }

    /** `POST /api/v1/library/variant-groups/{id}/members`. */
    suspend fun addVariantGroupMember(groupId: Int, fileId: Int): Map<String, Any?> {
        val body = JSONObject().put("library_file_id", fileId)
        val raw = api.post("$ENDPOINT_VARIANT_GROUPS/$groupId/members", jsonBody = body.toString())
        return requireJsonObject(raw, "variant group").toMap()
    }

    /** `DELETE /api/v1/library/variant-groups/{id}/members/{fileId}` (dissolves at < 2 members). */
    suspend fun removeVariantGroupMember(groupId: Int, fileId: Int) {
        api.delete("$ENDPOINT_VARIANT_GROUPS/$groupId/members/$fileId")
    }

    /** `DELETE /api/v1/library/variant-groups/{id}`. */
    suspend fun deleteVariantGroup(groupId: Int) {
        api.delete("$ENDPOINT_VARIANT_GROUPS/$groupId")
    }

    // --- Stats & Trash ---

    /** `GET /api/v1/library/stats`. */
    suspend fun getStats(): LibraryStats {
        val raw = api.get("$ENDPOINT_LIBRARY/stats")
        return LibraryStats.fromJson(requireJsonObject(raw, "library stats"))
    }

    /** `GET /api/v1/library/trash?limit=100&offset=0`. */
    suspend fun listTrash(
        limit: Int = 100,
        offset: Int = 0,
    ): TrashListing {
        val raw = api.get(
            path = ENDPOINT_TRASH,
            query = linkedMapOf(
                "limit" to limit.coerceIn(1, 500),
                "offset" to offset.coerceAtLeast(0),
            ),
        )
        val map = requireJsonObject(raw, "library trash").toMap()
        val items = map["items"].asList().mapNotNull { entry ->
            val m = entry.asStringMap() ?: return@mapNotNull null
            val id = m["id"].asIntOrNull() ?: return@mapNotNull null
            TrashFile(
                id = id,
                filename = m["filename"].asNonBlankString().orEmpty(),
                fileSize = m["file_size"].asLongOrNull() ?: 0L,
                thumbnailPath = m["thumbnail_path"].asNonBlankString(),
                folderName = m["folder_name"].asNonBlankString(),
                createdByUsername = m["created_by_username"].asNonBlankString(),
                deletedAt = m["deleted_at"].asNonBlankString(),
                autoPurgeAt = m["auto_purge_at"].asNonBlankString(),
            )
        }
        return TrashListing(
            items = items,
            total = map["total"].asIntOrNull() ?: items.size,
            retentionDays = map["retention_days"].asIntOrNull(),
        )
    }

    /** `POST /api/v1/library/trash/{id}/restore`. */
    suspend fun restoreFromTrash(fileId: Int) {
        api.post("$ENDPOINT_TRASH/$fileId/restore")
    }

    /** `DELETE /api/v1/library/trash/{id}` (permanent). */
    suspend fun deleteFromTrash(fileId: Int) {
        api.delete("$ENDPOINT_TRASH/$fileId")
    }

    /** `DELETE /api/v1/library/trash` (empty trash permanently). */
    suspend fun emptyTrash() {
        api.delete(ENDPOINT_TRASH)
    }

    // --- Printer on-device storage (SD / FTP / Moonraker / OctoPrint) ---

    /** `GET /api/v1/printers/{id}/files?path=/`. */
    suspend fun listPrinterFiles(printerId: Int, path: String = "/"): PrinterFileListing {
        val raw = api.get("/api/v1/printers/$printerId/files", query = mapOf("path" to path))
        return PrinterFileListing.fromJson(requireJsonObject(raw, "printer files"))
    }

    /** `GET /api/v1/printers/{id}/storage`. Degrades to empty on non-auth failure. */
    suspend fun getPrinterStorage(printerId: Int): PrinterStorage =
        catchNonAuth(PrinterStorage()) {
            val raw = api.get("/api/v1/printers/$printerId/storage")
            PrinterStorage.fromJson(requireJsonObject(raw, "printer storage"))
        }

    /** Streams `GET /api/v1/printers/{id}/files/download?path=` into [output] (no read timeout). */
    suspend fun downloadPrinterFileTo(
        printerId: Int,
        path: String,
        output: OutputStream,
        maxBytes: Long = Long.MAX_VALUE,
        onProgress: ((bytesRead: Long, totalBytes: Long) -> Unit)? = null,
    ) {
        api.downloadTo(
            path = "/api/v1/printers/$printerId/files/download",
            output = output,
            query = mapOf("path" to path),
            maxBytes = maxBytes,
            onProgress = onProgress,
        )
    }

    /** Token-free download URL for `GET /api/v1/printers/{id}/files/download?path=`. */
    fun printerFileDownloadUrl(printerId: Int, path: String): String =
        api.mediaUrl("/api/v1/printers/$printerId/files/download?path=${encodeQueryComponent(path)}")

    /**
     * `POST /api/v1/printers/{id}/files/download-job`. Includes `sizes` only
     * when it covers every path in [paths] with strictly positive values.
     * Returns `null` when absent (`404`/`405`).
     */
    suspend fun startPrinterDownloadJob(
        printerId: Int,
        paths: List<String>,
        filename: String,
        sizes: Map<String, Long>? = null,
        asZip: Boolean = true,
    ): PrinterDownloadJob? = catchRouteAbsent(null) {
        val body = JSONObject().apply {
            put("paths", JSONArray().apply { paths.forEach { put(it) } })
            put("filename", filename)
            put("as_zip", asZip)
            if (sizes != null &&
                sizes.size == paths.size &&
                paths.all { (sizes[it] ?: 0L) > 0L }
            ) {
                put("sizes", JSONObject().apply { sizes.forEach { (k, v) -> put(k, v) } })
            }
        }
        val raw = api.post(
            path = "/api/v1/printers/$printerId/files/download-job",
            jsonBody = body.toString(),
        )
        parseDownloadJob(requireJsonObject(raw, "download job").toMap(), printerId)
    }

    /** `GET /api/v1/printers/{id}/files/download-jobs/{jobId}`. Returns `null` on `404`/`405`. */
    suspend fun getPrinterDownloadJob(printerId: Int, jobId: String): PrinterDownloadJob? =
        catchRouteAbsent(null) {
            val raw = api.get(
                "/api/v1/printers/$printerId/files/download-jobs/${encodePathSegment(jobId)}",
            )
            parseDownloadJob(requireJsonObject(raw, "download job").toMap(), printerId)
        }

    /** `DELETE /api/v1/printers/{id}/files/download-jobs/{jobId}` (ignores `404`/`405`). */
    suspend fun cancelPrinterDownloadJob(printerId: Int, jobId: String) {
        catchRouteAbsent(Unit) {
            api.delete(
                "/api/v1/printers/$printerId/files/download-jobs/${encodePathSegment(jobId)}",
            )
        }
    }

    /** Streams a ready download job from `/api/v1/printers/{id}/files/dl/{token}/{filename}`. */
    suspend fun downloadPreparedPrinterFileTo(
        printerId: Int,
        token: String,
        filename: String,
        output: OutputStream,
        maxBytes: Long = Long.MAX_VALUE,
        onProgress: ((bytesRead: Long, totalBytes: Long) -> Unit)? = null,
    ) {
        val path = "/api/v1/printers/$printerId/files/dl/" +
            "${encodePathSegment(token)}/${encodePathSegment(filename)}"
        api.downloadTo(
            path = path,
            output = output,
            maxBytes = maxBytes,
            onProgress = onProgress,
        )
    }

    /**
     * `POST /api/v1/printers/{id}/files/upload?path=<dir>[&conflict_strategy=rename|delete_replace]`.
     * Streams directly from [contentResolver] + [uri] without buffering into RAM.
     */
    suspend fun uploadPrinterFile(
        printerId: Int,
        directory: String,
        contentResolver: ContentResolver,
        uri: Uri,
        fileName: String,
        conflictStrategy: String? = null,
        contentType: String? = null,
        contentLength: Long? = null,
        onProgress: ((bytesWritten: Long, totalBytes: Long) -> Unit)? = null,
    ): UploadedPrinterFile = uploadPrinterFile(
        printerId = printerId,
        directory = directory,
        body = contentUriRequestBody(contentResolver, uri, contentType, contentLength, onProgress),
        fileName = fileName,
        conflictStrategy = conflictStrategy,
    )

    /** Pure [RequestBody] overload of [uploadPrinterFile] for tests and streaming callers. */
    suspend fun uploadPrinterFile(
        printerId: Int,
        directory: String,
        body: RequestBody,
        fileName: String,
        conflictStrategy: String? = null,
    ): UploadedPrinterFile {
        val query = linkedMapOf<String, Any?>("path" to directory)
        conflictStrategy?.trim()?.takeIf { it.isNotEmpty() }?.let {
            query["conflict_strategy"] = it
        }
        val raw = api.postMultipart(
            path = "/api/v1/printers/$printerId/files/upload",
            fieldName = "file",
            fileName = fileName,
            body = body,
            query = query,
        )
        val map = parseJsonObjectOrNull(raw)?.toMap()
        return UploadedPrinterFile(
            path = map?.get("path").asNonBlankString() ?: "$directory/$fileName",
            renamed = map?.get("renamed").asBoolOrNull() ?: false,
        )
    }

    /** `POST /api/v1/printers/{id}/files/start?path=` (Printbuddy). */
    suspend fun startPrinterFile(printerId: Int, path: String) {
        api.post("/api/v1/printers/$printerId/files/start", query = mapOf("path" to path))
    }

    /** `DELETE /api/v1/printers/{id}/files?path=` (caller must gate: bare 500 on Moonraker). */
    suspend fun deletePrinterFile(printerId: Int, path: String) {
        api.delete("/api/v1/printers/$printerId/files", query = mapOf("path" to path))
    }

    private fun parseAddToQueue(map: Map<String, Any?>?): AddToQueueResult {
        if (map == null) return AddToQueueResult()
        val added = map["added"].asList().size
        val rejections = map["errors"].asList().mapNotNull { entry ->
            entry.asStringMap()?.get("error").asNonBlankString()
        }
        return AddToQueueResult(addedCount = added, rejections = rejections)
    }

    private fun parseDownloadJob(map: Map<String, Any?>, fallbackPrinterId: Int): PrinterDownloadJob =
        PrinterDownloadJob(
            jobId = map["job_id"].asNonBlankString().orEmpty(),
            printerId = map["printer_id"].asIntOrNull() ?: fallbackPrinterId,
            state = PrinterDownloadJobState.fromWire(map["state"].asNonBlankString()),
            requested = map["requested"].asIntOrNull() ?: 0,
            successful = map["successful"].asIntOrNull() ?: 0,
            failed = map["failed"].asIntOrNull() ?: 0,
            token = map["token"].asNonBlankString(),
            filename = map["filename"].asNonBlankString(),
            message = map["message"].asNonBlankString(),
        )

    companion object {
        private const val ENDPOINT_LIBRARY = "/api/v1/library"
        private const val ENDPOINT_FILES = "/api/v1/library/files"
        private const val ENDPOINT_FOLDERS = "/api/v1/library/folders"
        private const val ENDPOINT_TAGS = "/api/v1/library/tags"
        private const val ENDPOINT_VARIANT_GROUPS = "/api/v1/library/variant-groups"
        private const val ENDPOINT_TRASH = "/api/v1/library/trash"
        private val TAG_ACTIONS = setOf("add", "remove", "replace")
    }
}
