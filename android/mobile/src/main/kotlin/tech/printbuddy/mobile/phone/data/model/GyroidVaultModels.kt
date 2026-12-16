package tech.printbuddy.mobile.phone.data.model

import kotlinx.serialization.Serializable
import org.json.JSONArray
import org.json.JSONObject

/** `GET /api/v1/gyroidvault/status`. */
@Serializable
data class GyroidVaultStatus(
    val enabled: Boolean = false,
    val configured: Boolean = false,
    val connected: Boolean = false,
    val version: String? = null,
    val supportedVersion: Boolean = true,
    val error: String? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): GyroidVaultStatus = GyroidVaultStatus(
            enabled = map["enabled"].asBoolOrNull() ?: false,
            configured = map["configured"].asBoolOrNull() ?: false,
            connected = map["connected"].asBoolOrNull() ?: false,
            version = map["version"].asNonBlankString(),
            supportedVersion = map["supported_version"].asBoolOrNull() ?: true,
            error = map["error"].asNonBlankString(),
        )

        fun fromJson(obj: JSONObject): GyroidVaultStatus = fromMap(obj.toMap())
    }
}

/** `GET /api/v1/gyroidvault/settings` and `PUT` response. */
@Serializable
data class GyroidVaultConfig(
    val enabled: Boolean = false,
    val url: String = "",
    val hasApiKey: Boolean = false,
    val reportPrints: Boolean = false,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): GyroidVaultConfig = GyroidVaultConfig(
            enabled = map["enabled"].asBoolOrNull() ?: false,
            url = map["url"].asNonBlankString().orEmpty(),
            hasApiKey = map["has_api_key"].asBoolOrNull() ?: false,
            reportPrints = map["report_prints"].asBoolOrNull() ?: false,
        )

        fun fromJson(obj: JSONObject): GyroidVaultConfig = fromMap(obj.toMap())
    }
}

/**
 * Write-only request body for `PUT /api/v1/gyroidvault/settings` and
 * `POST /api/v1/gyroidvault/test`. Omit [apiKey] to keep the stored key; set
 * [clearApiKey] = `true` to send `""` and clear it.
 */
data class GyroidVaultConfigUpdate(
    val enabled: Boolean? = null,
    val reportPrints: Boolean? = null,
    val url: String? = null,
    val apiKey: String? = null,
    val clearApiKey: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        enabled?.let { put("enabled", it) }
        reportPrints?.let { put("report_prints", it) }
        url?.let { put("url", it) }
        when {
            clearApiKey -> put("api_key", "")
            !apiKey.isNullOrEmpty() -> put("api_key", apiKey)
        }
    }

    override fun toString(): String =
        "GyroidVaultConfigUpdate(enabled=$enabled, reportPrints=$reportPrints, " +
            "url=$url, hasApiKey=${!apiKey.isNullOrEmpty()}, clearApiKey=$clearApiKey)"
}

/** `POST /api/v1/gyroidvault/test`. */
@Serializable
data class GyroidVaultTestResult(
    val ok: Boolean,
    val version: String? = null,
    val username: String? = null,
    val role: String? = null,
    val supportedVersion: Boolean = true,
    val warning: String? = null,
    val error: String? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): GyroidVaultTestResult = GyroidVaultTestResult(
            ok = map["ok"].asBoolOrNull() ?: false,
            version = map["version"].asNonBlankString(),
            username = map["username"].asNonBlankString(),
            role = map["role"].asNonBlankString(),
            supportedVersion = map["supported_version"].asBoolOrNull() ?: true,
            warning = map["warning"].asNonBlankString(),
            error = map["error"].asNonBlankString(),
        )

        fun fromJson(obj: JSONObject): GyroidVaultTestResult = fromMap(obj.toMap())
    }
}

@Serializable
data class GyroidVaultTag(
    val id: Int,
    val name: String,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): GyroidVaultTag = GyroidVaultTag(
            id = map["id"].asIntOrNull() ?: 0,
            name = map["name"].asNonBlankString().orEmpty(),
        )
    }
}

@Serializable
data class GyroidVaultCategory(
    val id: Int,
    val name: String,
    val color: String? = null,
    val modelCount: Int = 0,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): GyroidVaultCategory = GyroidVaultCategory(
            id = map["id"].asIntOrNull() ?: 0,
            name = map["name"].asNonBlankString().orEmpty(),
            color = map["color"].asNonBlankString(),
            modelCount = map["model_count"].asIntOrNull() ?: 0,
        )
    }
}

@Serializable
data class GyroidVaultFile(
    val id: Int,
    val filename: String,
    val fileType: String = "",
    val fileSize: Long = 0L,
    val importable: Boolean = false,
    val importedLibraryFileId: Int? = null,
) {
    val isImported: Boolean get() = importedLibraryFileId != null

    companion object {
        fun fromMap(map: Map<String, Any?>): GyroidVaultFile = GyroidVaultFile(
            id = map["id"].asIntOrNull() ?: 0,
            filename = map["filename"].asNonBlankString().orEmpty(),
            fileType = map["file_type"].asNonBlankString().orEmpty(),
            fileSize = map["file_size"].asLongOrNull() ?: 0L,
            importable = map["importable"].asBoolOrNull() ?: false,
            importedLibraryFileId = map["imported_library_file_id"].asIntOrNull(),
        )
    }
}

/**
 * GyroidVault model summary (`GET /api/v1/gyroidvault/models`) and detail
 * (`GET /api/v1/gyroidvault/models/{id}`). Detail-only fields ([printTips],
 * [sourceUrl], [webUrl], [files]) default empty/null in list responses.
 */
@Serializable
data class GyroidVaultModel(
    val id: Int,
    val name: String,
    val description: String = "",
    val printTips: String = "",
    val categoryId: Int? = null,
    val categoryName: String? = null,
    val categoryColor: String? = null,
    val thumbnailPath: String? = null,
    val fileCount: Int = 0,
    val fileTypes: List<String> = emptyList(),
    val printCount: Int = 0,
    val tags: List<GyroidVaultTag> = emptyList(),
    val updatedAt: String? = null,
    val sourceUrl: String? = null,
    val webUrl: String? = null,
    val files: List<GyroidVaultFile> = emptyList(),
) {
    val hasThumbnail: Boolean get() = !thumbnailPath.isNullOrBlank()

    /** Omits non-3D helper types (`document`, `image`) matching the web badge. */
    val visibleFileTypes: List<String>
        get() = fileTypes.filter { it != "document" && it != "image" }

    val importCandidates: List<GyroidVaultFile>
        get() = files.filter { it.importable && !it.isImported }

    companion object {
        fun fromMap(map: Map<String, Any?>): GyroidVaultModel = GyroidVaultModel(
            id = map["id"].asIntOrNull() ?: 0,
            name = map["name"].asNonBlankString().orEmpty(),
            description = map["description"].asNonBlankString().orEmpty(),
            printTips = map["print_tips"].asNonBlankString().orEmpty(),
            categoryId = map["category_id"].asIntOrNull(),
            categoryName = map["category_name"].asNonBlankString(),
            categoryColor = map["category_color"].asNonBlankString(),
            thumbnailPath = map["thumbnail_path"].asNonBlankString(),
            fileCount = map["file_count"].asIntOrNull() ?: 0,
            fileTypes = map["file_types"].asStringList(),
            printCount = map["print_count"].asIntOrNull() ?: 0,
            tags = map["tags"].asList().mapNotNull { it.asStringMap()?.let(GyroidVaultTag::fromMap) },
            updatedAt = map["updated_at"].asNonBlankString(),
            sourceUrl = map["source_url"].asNonBlankString(),
            webUrl = map["web_url"].asNonBlankString(),
            files = map["files"].asList().mapNotNull { it.asStringMap()?.let(GyroidVaultFile::fromMap) },
        )

        fun fromJson(obj: JSONObject): GyroidVaultModel = fromMap(obj.toMap())
    }
}

/** `GET /api/v1/gyroidvault/models` paginated response. */
@Serializable
data class GyroidVaultSearchResponse(
    val models: List<GyroidVaultModel> = emptyList(),
    val totalItems: Int = 0,
    val totalPages: Int = 1,
    val page: Int = 1,
    val limit: Int = 24,
) {
    val hasPrevious: Boolean get() = page > 1
    val hasNext: Boolean get() = page < totalPages

    companion object {
        fun fromMap(map: Map<String, Any?>): GyroidVaultSearchResponse = GyroidVaultSearchResponse(
            models = map["models"].asList().mapNotNull { it.asStringMap()?.let(GyroidVaultModel::fromMap) },
            totalItems = map["total_items"].asIntOrNull() ?: 0,
            totalPages = map["total_pages"].asIntOrNull() ?: 1,
            page = map["page"].asIntOrNull() ?: 1,
            limit = map["limit"].asIntOrNull() ?: 24,
        )

        fun fromJson(obj: JSONObject): GyroidVaultSearchResponse = fromMap(obj.toMap())
    }
}

/**
 * `POST /api/v1/gyroidvault/import`. Passing [folderId] = `null` tells
 * Printbuddy to create/reuse the top-level `"GyroidVault"` folder.
 */
data class GyroidVaultImportRequest(
    val modelId: Int,
    val fileIds: List<Int>,
    val folderId: Int? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("model_id", modelId)
        put("file_ids", JSONArray(fileIds))
        put("folder_id", folderId ?: JSONObject.NULL)
    }
}

@Serializable
data class GyroidVaultImportedFile(
    val gyroidvaultFileId: Int,
    val libraryFileId: Int? = null,
    val filename: String = "",
    val wasExisting: Boolean = false,
    val error: String? = null,
) {
    val ok: Boolean get() = error == null && libraryFileId != null

    companion object {
        fun fromMap(map: Map<String, Any?>): GyroidVaultImportedFile = GyroidVaultImportedFile(
            gyroidvaultFileId = map["gyroidvault_file_id"].asIntOrNull() ?: 0,
            libraryFileId = map["library_file_id"].asIntOrNull(),
            filename = map["filename"].asNonBlankString().orEmpty(),
            wasExisting = map["was_existing"].asBoolOrNull() ?: false,
            error = map["error"].asNonBlankString(),
        )
    }
}

@Serializable
data class GyroidVaultImportResponse(
    val folderId: Int,
    val files: List<GyroidVaultImportedFile> = emptyList(),
) {
    val importedCount: Int get() = files.count { it.ok && !it.wasExisting }
    val existingCount: Int get() = files.count { it.ok && it.wasExisting }
    val failedCount: Int get() = files.count { it.error != null }

    companion object {
        fun fromMap(map: Map<String, Any?>): GyroidVaultImportResponse = GyroidVaultImportResponse(
            folderId = map["folder_id"].asIntOrNull() ?: 0,
            files = map["files"].asList()
                .mapNotNull { it.asStringMap()?.let(GyroidVaultImportedFile::fromMap) },
        )

        fun fromJson(obj: JSONObject): GyroidVaultImportResponse = fromMap(obj.toMap())
    }
}

@Serializable
data class GyroidVaultRecentImport(
    val libraryFileId: Int,
    val filename: String,
    val folderId: Int? = null,
    val thumbnailPath: String? = null,
    val sourceUrl: String? = null,
    val createdAt: String? = null,
) {
    val hasThumbnail: Boolean get() = !thumbnailPath.isNullOrBlank()

    companion object {
        fun fromMap(map: Map<String, Any?>): GyroidVaultRecentImport = GyroidVaultRecentImport(
            libraryFileId = map["library_file_id"].asIntOrNull() ?: 0,
            filename = map["filename"].asNonBlankString().orEmpty(),
            folderId = map["folder_id"].asIntOrNull(),
            thumbnailPath = map["thumbnail_path"].asNonBlankString(),
            sourceUrl = map["source_url"].asNonBlankString(),
            createdAt = map["created_at"].asNonBlankString(),
        )
    }
}
