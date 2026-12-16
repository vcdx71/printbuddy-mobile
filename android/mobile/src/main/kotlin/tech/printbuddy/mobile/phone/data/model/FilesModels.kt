package tech.printbuddy.mobile.phone.data.model

import kotlinx.serialization.Serializable
import org.json.JSONObject
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import kotlin.math.roundToLong

@Serializable
data class LibraryTag(
    val id: Int,
    val name: String,
    val fileCount: Int = 0,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): LibraryTag? {
            val id = map["id"].asIntOrNull() ?: return null
            return LibraryTag(
                id = id,
                name = map["name"].asNonBlankString().orEmpty(),
                fileCount = map["file_count"].asIntOrNull() ?: 0,
            )
        }
    }
}

@Serializable
data class LibraryFolder(
    val id: Int,
    val name: String,
    val parentId: Int? = null,
    val projectId: Int? = null,
    val archiveId: Int? = null,
    val projectName: String? = null,
    val archiveName: String? = null,
    val isExternal: Boolean = false,
    val externalPath: String? = null,
    val externalReadonly: Boolean = false,
    val fileCount: Int = 0,
    val canWrite: Boolean = true,
    val canRename: Boolean? = null,
    val canDelete: Boolean? = null,
    val children: List<LibraryFolder> = emptyList(),
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): LibraryFolder? {
            val id = map["id"].asIntOrNull() ?: return null
            return LibraryFolder(
                id = id,
                name = map["name"].asNonBlankString() ?: "#$id",
                parentId = map["parent_id"].asIntOrNull(),
                projectId = map["project_id"].asIntOrNull(),
                archiveId = map["archive_id"].asIntOrNull(),
                projectName = map["project_name"].asNonBlankString(),
                archiveName = map["archive_name"].asNonBlankString(),
                isExternal = map["is_external"].asBoolOrNull() ?: false,
                externalPath = map["external_path"].asNonBlankString(),
                externalReadonly = map["external_readonly"].asBoolOrNull() ?: false,
                fileCount = map["file_count"].asIntOrNull() ?: 0,
                canWrite = map["can_write"].asBoolOrNull() ?: true,
                canRename = map["can_rename"].asBoolOrNull(),
                canDelete = map["can_delete"].asBoolOrNull(),
                children = map["children"].asList()
                    .mapNotNull { it.asStringMap()?.let(::fromMap) },
            )
        }

        fun fromJson(obj: JSONObject): LibraryFolder? = fromMap(obj.toMap())

        fun flatten(tree: Iterable<LibraryFolder>): List<LibraryFolder> {
            val out = ArrayList<LibraryFolder>()
            fun visit(nodes: Iterable<LibraryFolder>) {
                for (node in nodes) {
                    out.add(node)
                    if (node.children.isNotEmpty()) visit(node.children)
                }
            }
            visit(tree)
            return out
        }
    }
}

@Serializable
data class LibraryFile(
    val id: Int,
    val filename: String,
    val fileType: String = "",
    val fileSize: Long = 0L,
    val printCount: Int = 0,
    val folderId: Int? = null,
    val isExternal: Boolean = false,
    val thumbnailPath: String? = null,
    val duplicateCount: Int = 0,
    val createdById: Int? = null,
    val createdByUsername: String? = null,
    val createdAt: String? = null,
    val printName: String? = null,
    val printTimeSeconds: Int? = null,
    val filamentUsedGrams: Double? = null,
    val slicedForModel: String? = null,
    val tags: List<LibraryTag> = emptyList(),
    val variantGroupId: Int? = null,
    val variantCount: Int = 0,
    val variantGroupName: String? = null,
    val variantPosition: Int? = null,
    val variantGroupEditable: Boolean? = null,
    val variantElsewhere: Boolean = false,
    val folderName: String? = null,
    val externalUrl: String? = null,
    val hasNotes: Boolean = false,
    val photoCount: Int = 0,
) {
    val displayName: String
        get() = printName?.trim()?.takeIf { it.isNotEmpty() } ?: filename

    val hasThumbnail: Boolean get() = !thumbnailPath.isNullOrBlank()

    val hasVariants: Boolean get() = variantCount > 1

    val isPrintable: Boolean
        get() {
            val ft = fileType.trim().lowercase()
            if (ft == "gcode" || ft == "gcode.3mf") return true
            val lower = filename.lowercase()
            return lower.endsWith(".gcode") || lower.endsWith(".gcode.3mf")
        }

    companion object {
        fun fromMap(map: Map<String, Any?>): LibraryFile? {
            val id = map["id"].asIntOrNull() ?: return null
            return LibraryFile(
                id = id,
                filename = map["filename"].asNonBlankString().orEmpty(),
                fileType = map["file_type"].asNonBlankString().orEmpty(),
                fileSize = map["file_size"].asLongOrNull() ?: 0L,
                printCount = map["print_count"].asIntOrNull() ?: 0,
                folderId = map["folder_id"].asIntOrNull(),
                isExternal = map["is_external"].asBoolOrNull() ?: false,
                thumbnailPath = map["thumbnail_path"].asNonBlankString(),
                duplicateCount = map["duplicate_count"].asIntOrNull() ?: 0,
                createdById = map["created_by_id"].asIntOrNull(),
                createdByUsername = map["created_by_username"].asNonBlankString(),
                createdAt = map["created_at"].asNonBlankString(),
                printName = map["print_name"].asNonBlankString(),
                printTimeSeconds = map["print_time_seconds"].asIntOrNull(),
                filamentUsedGrams = map["filament_used_grams"].asDoubleOrNull(),
                slicedForModel = map["sliced_for_model"].asNonBlankString(),
                tags = map["tags"].asList().mapNotNull { it.asStringMap()?.let(LibraryTag::fromMap) },
                variantGroupId = map["variant_group_id"].asIntOrNull(),
                variantCount = map["variant_count"].asIntOrNull() ?: 0,
                variantGroupName = map["variant_group_name"].asNonBlankString(),
                variantPosition = map["variant_position"].asIntOrNull(),
                variantGroupEditable = map["variant_group_editable"].asBoolOrNull(),
                variantElsewhere = map["variant_elsewhere"].asBoolOrNull() ?: false,
                folderName = map["folder_name"].asNonBlankString(),
                externalUrl = map["external_url"].asNonBlankString(),
                hasNotes = map["has_notes"].asBoolOrNull() ?: false,
                photoCount = map["photo_count"].asIntOrNull() ?: 0,
            )
        }

        fun fromJson(obj: JSONObject): LibraryFile? = fromMap(obj.toMap())
    }
}

@Serializable
data class LibraryFileDetail(
    val notes: String? = null,
    val externalUrl: String? = null,
    val sourceUrl: String? = null,
    val photos: List<String> = emptyList(),
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): LibraryFileDetail = LibraryFileDetail(
            notes = map["notes"].asNonBlankString(),
            externalUrl = map["external_url"].asNonBlankString(),
            sourceUrl = map["source_url"].asNonBlankString(),
            photos = map["photos"].asStringList(),
        )

        fun fromJson(obj: JSONObject): LibraryFileDetail = fromMap(obj.toMap())
    }
}

@Serializable
data class LibraryListing(
    val folders: List<LibraryFolder> = emptyList(),
    val files: List<LibraryFile> = emptyList(),
    val folderId: Int? = null,
)

@Serializable
data class LibraryStats(
    val totalFiles: Int = 0,
    val totalFolders: Int = 0,
    val totalSizeBytes: Long = 0L,
    val freeBytes: Long? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): LibraryStats = LibraryStats(
            totalFiles = map["total_files"].asIntOrNull()
                ?: map["file_count"].asIntOrNull()
                ?: map["files"].asIntOrNull()
                ?: 0,
            totalFolders = map["total_folders"].asIntOrNull()
                ?: map["folder_count"].asIntOrNull()
                ?: map["folders"].asIntOrNull()
                ?: 0,
            totalSizeBytes = map["total_size"].asLongOrNull()
                ?: map["total_size_bytes"].asLongOrNull()
                ?: map["size_bytes"].asLongOrNull()
                ?: map["size"].asLongOrNull()
                ?: 0L,
            freeBytes = map["free_bytes"].asLongOrNull()
                ?: map["free_space"].asLongOrNull()
                ?: map["free_space_bytes"].asLongOrNull()
                ?: map["disk_free"].asLongOrNull()
                ?: map["disk_free_bytes"].asLongOrNull()
                ?: map["free"].asLongOrNull(),
        )

        fun fromJson(obj: JSONObject): LibraryStats = fromMap(obj.toMap())
    }
}

@Serializable
data class LibrarySkipReason(
    val code: String? = null,
    val reason: String? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): LibrarySkipReason = LibrarySkipReason(
            code = map["code"].asNonBlankString(),
            reason = map["reason"].asNonBlankString(),
        )
    }
}

@Serializable
data class LibraryMoveResult(
    val moved: Int = 0,
    val skipped: Int = 0,
    val skippedReasons: List<LibrarySkipReason> = emptyList(),
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): LibraryMoveResult = LibraryMoveResult(
            moved = map["moved"].asIntOrNull() ?: 0,
            skipped = map["skipped"].asIntOrNull() ?: 0,
            skippedReasons = map["skipped_reasons"].asList()
                .mapNotNull { it.asStringMap()?.let(LibrarySkipReason::fromMap) },
        )

        fun fromJson(obj: JSONObject): LibraryMoveResult = fromMap(obj.toMap())
    }
}

/**
 * Create/update request DTO for `POST /api/v1/library/folders` and
 * `PUT /api/v1/library/folders/{id}`.
 *
 * Per the server contract, `PUT /library/folders/{id}` interprets `0` (NOT
 * `null`) as "move to root" (`parent_id: 0`) and "unlink project"
 * (`project_id: 0`); `null` / omitted leaves the field unchanged.
 */
data class FolderCreateUpdate(
    val name: String? = null,
    val parentId: Int? = null,
    val moveToRoot: Boolean = false,
    val projectId: Int? = null,
    val unlinkProject: Boolean = false,
) {
    fun toCreateJson(): JSONObject = JSONObject().apply {
        name?.let { put("name", it) }
        parentId?.let { put("parent_id", it) }
    }

    fun toUpdateJson(): JSONObject = JSONObject().apply {
        name?.let { put("name", it) }
        when {
            moveToRoot -> put("parent_id", 0)
            parentId != null -> put("parent_id", parentId)
        }
        when {
            unlinkProject -> put("project_id", 0)
            projectId != null -> put("project_id", projectId)
        }
    }
}

/**
 * Single file or directory entry on a printer's on-device storage
 * (`GET /api/v1/printers/{id}/files`).
 *
 * `mtime` arrives as ISO-8601 on Bambu/Klipper or Unix epoch seconds on OctoPrint.
 */
@Serializable
data class PrinterFileEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean = false,
    val size: Long = 0L,
    val modifiedAtRaw: String? = null,
    val modifiedAtEpochMs: Long? = null,
) {
    val isPrintable: Boolean
        get() {
            if (isDirectory) return false
            val lower = name.lowercase()
            return PRINTABLE_EXTENSIONS.any { lower.endsWith(it) } || ".gcode." in lower
        }

    companion object {
        private val PRINTABLE_EXTENSIONS = listOf(".gcode", ".gco", ".g", ".bgcode", ".3mf")

        fun fromMap(map: Map<String, Any?>): PrinterFileEntry {
            val rawMtime = map["mtime"]
            val (mtimeRaw, mtimeMs) = when (rawMtime) {
                is Number -> rawMtime.toString() to (rawMtime.toDouble() * 1000.0).roundToLong()
                is String -> {
                    val trimmed = rawMtime.trim().takeIf { it.isNotEmpty() }
                    val epoch = trimmed?.toDoubleOrNull()?.let { (it * 1000.0).roundToLong() }
                        ?: DateTimeUtils.parseUtcEpochMillis(trimmed)
                    trimmed to epoch
                }
                else -> null to null
            }
            return PrinterFileEntry(
                name = map["name"].asNonBlankString().orEmpty(),
                path = map["path"].asNonBlankString().orEmpty(),
                isDirectory = map["is_directory"].asBoolOrNull() ?: false,
                size = map["size"].asLongOrNull() ?: 0L,
                modifiedAtRaw = mtimeRaw,
                modifiedAtEpochMs = mtimeMs,
            )
        }
    }
}

@Serializable
data class PrinterFileListing(
    val path: String = "/",
    val files: List<PrinterFileEntry> = emptyList(),
    val printerUnavailable: Boolean = false,
    val supportedPrintExtensions: List<String> = emptyList(),
) {
    companion object {
        private const val UNAVAILABLE_WARNING = "printer_unavailable"

        fun fromMap(map: Map<String, Any?>): PrinterFileListing = PrinterFileListing(
            path = map["path"].asNonBlankString() ?: "/",
            files = map["files"].asList().mapNotNull { it.asStringMap()?.let(PrinterFileEntry::fromMap) },
            printerUnavailable = UNAVAILABLE_WARNING in map["warnings"].asStringList(),
            supportedPrintExtensions = map["supported_print_extensions"].asStringList(),
        )

        fun fromJson(obj: JSONObject): PrinterFileListing = fromMap(obj.toMap())
    }
}

@Serializable
data class PrinterStorage(
    val usedBytes: Long? = null,
    val freeBytes: Long? = null,
) {
    val hasData: Boolean get() = usedBytes != null || freeBytes != null

    companion object {
        fun fromMap(map: Map<String, Any?>): PrinterStorage = PrinterStorage(
            usedBytes = map["used_bytes"].asLongOrNull(),
            freeBytes = map["free_bytes"].asLongOrNull(),
        )

        fun fromJson(obj: JSONObject): PrinterStorage = fromMap(obj.toMap())
    }
}
