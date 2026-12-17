package tech.printbuddy.mobile.phone.data.model

import kotlinx.serialization.Serializable
import org.json.JSONObject

/**
 * Integration health and Bambu Cloud download status from
 * `GET /api/v1/makerworld/status`.
 */
@Serializable
data class MakerWorldStatus(
    val hasCloudToken: Boolean = false,
    val canDownload: Boolean = false,
    val signInExpired: Boolean = false,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): MakerWorldStatus = MakerWorldStatus(
            hasCloudToken = map["has_cloud_token"].asBoolOrNull() ?: false,
            canDownload = map["can_download"].asBoolOrNull() ?: false,
            signInExpired = map["sign_in_expired"].asBoolOrNull() ?: false,
        )

        fun fromJson(obj: JSONObject): MakerWorldStatus = fromMap(obj.toMap())
    }
}

/**
 * Opaque MakerWorld `design` metadata passed through verbatim by Printbuddy.
 * Keys vary across MakerWorld API versions, so candidate names are checked in order.
 */
@Serializable
data class MakerWorldDesign(
    val title: String? = null,
    val coverUrl: String? = null,
    val creatorName: String? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): MakerWorldDesign {
            val creator = map["designCreator"].asStringMap()
                ?: map["design_creator"].asStringMap()
            return MakerWorldDesign(
                title = pickString(map, "title", "name", "designTitle"),
                coverUrl = pickString(map, "cover", "coverUrl", "cover_url", "coverImage", "cover_image"),
                creatorName = creator?.get("name").asNonBlankString(),
            )
        }
    }
}

/**
 * One MakerWorld print profile / plate instance.
 *
 * [profileId] is forwarded as `profile_id` on `POST /api/v1/makerworld/import`,
 * while [instanceId] (`json["id"]`) matches the URL's `#profileId-` fragment.
 */
@Serializable
data class MakerWorldInstance(
    val instanceId: Int? = null,
    val profileId: Int? = null,
    val name: String,
    val coverUrl: String? = null,
) {
    val stableKey: Int get() = profileId ?: instanceId ?: -1

    companion object {
        fun fromMap(map: Map<String, Any?>): MakerWorldInstance {
            val instanceId = map["id"].asIntOrNull()
            val profileId = pickInt(map, "profileId", "profile_id", "id")
            val name = pickString(map, "name", "title", "profileName")
                ?: profileId?.let { "Plate $it" }
                ?: "Plate"
            return MakerWorldInstance(
                instanceId = instanceId,
                profileId = profileId,
                name = name,
                coverUrl = pickString(map, "cover", "coverUrl", "cover_url", "coverImage", "cover_image"),
            )
        }
    }
}

/** Result of `POST /api/v1/makerworld/resolve`. */
@Serializable
data class MakerWorldResolvedModel(
    val modelId: Int,
    val profileId: Int? = null,
    val design: MakerWorldDesign = MakerWorldDesign(),
    val instances: List<MakerWorldInstance> = emptyList(),
    val alreadyImportedLibraryIds: Set<Int> = emptySet(),
) {
    /**
     * Instance matching the URL's `#profileId-` fragment, if present.
     * On MakerWorld the fragment names an instance's `id` ([MakerWorldInstance.instanceId]);
     * fall back to [MakerWorldInstance.profileId] if no `instanceId` matched.
     */
    val selectedInstance: MakerWorldInstance?
        get() {
            val wanted = profileId ?: return null
            return instances.firstOrNull { it.instanceId == wanted }
                ?: instances.firstOrNull { it.profileId == wanted }
        }

    companion object {
        fun fromMap(map: Map<String, Any?>): MakerWorldResolvedModel {
            val design = map["design"].asStringMap()?.let(MakerWorldDesign::fromMap)
                ?: MakerWorldDesign()
            val instances = map["instances"].asList().mapNotNull { entry ->
                entry.asStringMap()?.let { runCatching { MakerWorldInstance.fromMap(it) }.getOrNull() }
            }
            val imported = map["already_imported_library_ids"].asIntList().toSet()
            return MakerWorldResolvedModel(
                modelId = pickInt(map, "model_id", "modelId") ?: 0,
                profileId = pickInt(map, "profile_id", "profileId"),
                design = design,
                instances = instances,
                alreadyImportedLibraryIds = imported,
            )
        }

        fun fromJson(obj: JSONObject): MakerWorldResolvedModel = fromMap(obj.toMap())
    }
}

/** Body for `POST /api/v1/makerworld/import`. */
@Serializable
data class MakerWorldImportRequest(
    val modelId: Int,
    val sourceType: String = "makerworld",
    val profileId: Int? = null,
    val folderId: Int? = null,
    val archiveDetails: Boolean = false,
    val archiveImageCount: Int = 1,
    val useCoverAsThumbnail: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("model_id", modelId)
        put("source_type", sourceType)
        profileId?.let { put("profile_id", it) }
        folderId?.let { put("folder_id", it) }
        if (archiveDetails) {
            put("archive_details", true)
            put("archive_image_count", archiveImageCount.coerceIn(0, 3))
            if (useCoverAsThumbnail) put("use_cover_as_thumbnail", true)
        }
    }
}

/** Optional archival outcome nested inside [MakerWorldImportResponse]. */
@Serializable
data class MakerWorldSourceArchiveResult(
    val saved: Boolean = false,
    val imageCount: Int = 0,
    val warning: String? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): MakerWorldSourceArchiveResult =
            MakerWorldSourceArchiveResult(
                saved = map["saved"].asBoolOrNull() ?: false,
                imageCount = map["image_count"].asIntOrNull() ?: 0,
                warning = map["warning"].asNonBlankString(),
            )
    }
}

/** Result of `POST /api/v1/makerworld/import`. */
@Serializable
data class MakerWorldImportResponse(
    val libraryFileId: Int,
    val filename: String,
    val folderId: Int? = null,
    val profileId: Int? = null,
    val wasExisting: Boolean = false,
    val sourceArchive: MakerWorldSourceArchiveResult? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): MakerWorldImportResponse = MakerWorldImportResponse(
            libraryFileId = pickInt(map, "library_file_id", "libraryFileId") ?: 0,
            filename = pickString(map, "filename", "name").orEmpty(),
            folderId = pickInt(map, "folder_id", "folderId"),
            profileId = pickInt(map, "profile_id", "profileId"),
            wasExisting = map["was_existing"].asBoolOrNull() ?: false,
            sourceArchive = map["source_archive"].asStringMap()?.let(MakerWorldSourceArchiveResult::fromMap),
        )

        fun fromJson(obj: JSONObject): MakerWorldImportResponse = fromMap(obj.toMap())
    }
}

/** Entry from `GET /api/v1/makerworld/recent-imports`. */
@Serializable
data class MakerWorldRecentImport(
    val libraryFileId: Int,
    val filename: String,
    val folderId: Int? = null,
    val thumbnailPath: String? = null,
    val sourceUrl: String? = null,
    val createdAt: String? = null,
) {
    val hasThumbnail: Boolean get() = !thumbnailPath.isNullOrBlank()

    companion object {
        fun fromMap(map: Map<String, Any?>): MakerWorldRecentImport? {
            val id = pickInt(map, "library_file_id", "libraryFileId") ?: return null
            return MakerWorldRecentImport(
                libraryFileId = id,
                filename = pickString(map, "filename", "name") ?: "#$id",
                folderId = pickInt(map, "folder_id", "folderId"),
                thumbnailPath = pickString(map, "thumbnail_path", "thumbnailPath"),
                sourceUrl = pickString(map, "source_url", "sourceUrl"),
                createdAt = pickString(map, "created_at", "createdAt"),
            )
        }
    }
}

/** Outcome of `POST /api/v1/library/files/extract-zip`. */
@Serializable
data class ZipExtractResponse(
    val extracted: Int = 0,
    val foldersCreated: Int = 0,
    val fileIds: List<Int> = emptyList(),
    val errors: List<String> = emptyList(),
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): ZipExtractResponse {
            val ids = map["files"].asList().mapNotNull { entry ->
                entry.asStringMap()?.let { pickInt(it, "id", "file_id") }
            }
            val errs = map["errors"].asList().mapNotNull { entry ->
                when (entry) {
                    is String -> entry.trim().takeIf { it.isNotEmpty() }
                    is Map<*, *> -> {
                        val m = entry.asStringMap()
                        val file = m?.get("filename").asNonBlankString()
                        val msg = m?.get("error").asNonBlankString() ?: m?.get("message").asNonBlankString()
                        when {
                            file != null && msg != null -> "$file: $msg"
                            msg != null -> msg
                            else -> file
                        }
                    }
                    else -> null
                }
            }
            return ZipExtractResponse(
                extracted = map["extracted"].asIntOrNull() ?: ids.size,
                foldersCreated = map["folders_created"].asIntOrNull() ?: 0,
                fileIds = ids,
                errors = errs,
            )
        }

        fun fromJson(obj: JSONObject): ZipExtractResponse = fromMap(obj.toMap())
    }
}

private fun pickString(map: Map<String, Any?>, vararg keys: String): String? {
    for (k in keys) {
        val v = map[k].asNonBlankString()
        if (v != null) return v
    }
    return null
}

private fun pickInt(map: Map<String, Any?>, vararg keys: String): Int? {
    for (k in keys) {
        val v = map[k].asIntOrNull()
        if (v != null) return v
    }
    return null
}
