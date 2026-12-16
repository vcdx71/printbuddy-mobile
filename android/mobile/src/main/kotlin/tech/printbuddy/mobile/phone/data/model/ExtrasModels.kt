package tech.printbuddy.mobile.phone.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.json.JSONObject
import tech.printbuddy.mobile.phone.data.store.CurrentUser

// --- Projects (/api/v1/projects/*) ---

@Serializable
data class ArchivePreview(
    val id: Int,
    val printName: String? = null,
    val thumbnailPath: String? = null,
    val status: String? = null,
    val filamentType: String? = null,
    val filamentColor: String? = null,
) {
    val hasThumbnail: Boolean get() = !thumbnailPath.isNullOrBlank()

    companion object {
        fun fromMap(map: Map<String, Any?>): ArchivePreview? {
            val id = map["id"].asIntOrNull() ?: return null
            return ArchivePreview(
                id = id,
                printName = map["print_name"].asNonBlankString(),
                thumbnailPath = map["thumbnail_path"].asNonBlankString(),
                status = map["status"].asNonBlankString(),
                filamentType = map["filament_type"].asNonBlankString(),
                filamentColor = map["filament_color"].asNonBlankString(),
            )
        }
    }
}

@Serializable
data class ProjectChildPreview(
    val id: Int,
    val name: String,
    val color: String? = null,
    val status: String = "active",
    val progressPercent: Double? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): ProjectChildPreview? {
            val id = map["id"].asIntOrNull() ?: return null
            return ProjectChildPreview(
                id = id,
                name = map["name"].asNonBlankString().orEmpty(),
                color = map["color"].asNonBlankString(),
                status = map["status"].asNonBlankString() ?: "active",
                progressPercent = map["progress_percent"].asDoubleOrNull(),
            )
        }
    }
}

@Serializable
data class ProjectStats(
    val totalArchives: Int = 0,
    val totalItems: Int = 0,
    val completedPrints: Int = 0,
    val failedPrints: Int = 0,
    val queuedPrints: Int = 0,
    val inProgressPrints: Int = 0,
    val totalPrintTimeHours: Double = 0.0,
    val totalFilamentGrams: Double = 0.0,
    val progressPercent: Double? = null,
    val partsProgressPercent: Double? = null,
    val estimatedCost: Double = 0.0,
    val totalEnergyKwh: Double = 0.0,
    val totalEnergyCost: Double = 0.0,
    val totalWearCost: Double = 0.0,
    val remainingPrints: Int? = null,
    val remainingParts: Int? = null,
    val bomTotalItems: Int = 0,
    val bomCompletedItems: Int = 0,
    val bomCost: Double = 0.0,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): ProjectStats = ProjectStats(
            totalArchives = map["total_archives"].asIntOrNull() ?: 0,
            totalItems = map["total_items"].asIntOrNull() ?: 0,
            completedPrints = map["completed_prints"].asIntOrNull() ?: 0,
            failedPrints = map["failed_prints"].asIntOrNull() ?: 0,
            queuedPrints = map["queued_prints"].asIntOrNull() ?: 0,
            inProgressPrints = map["in_progress_prints"].asIntOrNull() ?: 0,
            totalPrintTimeHours = map["total_print_time_hours"].asDoubleOrNull() ?: 0.0,
            totalFilamentGrams = map["total_filament_grams"].asDoubleOrNull() ?: 0.0,
            progressPercent = map["progress_percent"].asDoubleOrNull(),
            partsProgressPercent = map["parts_progress_percent"].asDoubleOrNull(),
            estimatedCost = map["estimated_cost"].asDoubleOrNull() ?: 0.0,
            totalEnergyKwh = map["total_energy_kwh"].asDoubleOrNull() ?: 0.0,
            totalEnergyCost = map["total_energy_cost"].asDoubleOrNull() ?: 0.0,
            totalWearCost = map["total_wear_cost"].asDoubleOrNull() ?: 0.0,
            remainingPrints = map["remaining_prints"].asIntOrNull(),
            remainingParts = map["remaining_parts"].asIntOrNull(),
            bomTotalItems = map["bom_total_items"].asIntOrNull() ?: 0,
            bomCompletedItems = map["bom_completed_items"].asIntOrNull() ?: 0,
            bomCost = map["bom_cost"].asDoubleOrNull() ?: 0.0,
        )
    }
}

/** `GET /api/v1/projects/` list item (`ProjectListResponse`). */
@Serializable
data class Project(
    val id: Int,
    val name: String,
    val description: String? = null,
    val color: String? = null,
    val status: String = "active",
    val targetCount: Int? = null,
    val targetPartsCount: Int? = null,
    val targetSets: Int? = null,
    val budget: Double? = null,
    val createdAt: String? = null,
    val archiveCount: Int = 0,
    val totalItems: Int = 0,
    val completedCount: Int = 0,
    val failedCount: Int = 0,
    val queueCount: Int = 0,
    val progressPercent: Double? = null,
    val url: String? = null,
    val coverImageFilename: String? = null,
    val archives: List<ArchivePreview> = emptyList(),
) {
    val hasCover: Boolean get() = !coverImageFilename.isNullOrBlank()

    companion object {
        fun fromMap(map: Map<String, Any?>): Project? {
            val id = map["id"].asIntOrNull() ?: return null
            return Project(
                id = id,
                name = map["name"].asNonBlankString() ?: "#$id",
                description = map["description"].asNonBlankString(),
                color = map["color"].asNonBlankString(),
                status = map["status"].asNonBlankString() ?: "active",
                targetCount = map["target_count"].asIntOrNull(),
                targetPartsCount = map["target_parts_count"].asIntOrNull(),
                targetSets = map["target_sets"].asIntOrNull(),
                budget = map["budget"].asDoubleOrNull(),
                createdAt = map["created_at"].asNonBlankString(),
                archiveCount = map["archive_count"].asIntOrNull() ?: 0,
                totalItems = map["total_items"].asIntOrNull() ?: 0,
                completedCount = map["completed_count"].asIntOrNull() ?: 0,
                failedCount = map["failed_count"].asIntOrNull() ?: 0,
                queueCount = map["queue_count"].asIntOrNull() ?: 0,
                progressPercent = map["progress_percent"].asDoubleOrNull(),
                url = map["url"].asNonBlankString(),
                coverImageFilename = map["cover_image_filename"].asNonBlankString(),
                archives = map["archives"].asList()
                    .mapNotNull { it.asStringMap()?.let(ArchivePreview::fromMap) },
            )
        }

        fun fromJson(obj: JSONObject): Project? = fromMap(obj.toMap())
    }
}

/** `GET /api/v1/projects/{id}` (`ProjectResponse`). */
@Serializable
data class ProjectDetail(
    val id: Int,
    val name: String,
    val description: String? = null,
    val color: String? = null,
    val status: String = "active",
    val targetCount: Int? = null,
    val targetPartsCount: Int? = null,
    val targetSets: Int? = null,
    val notes: String? = null,
    val attachments: List<String> = emptyList(),
    /** Comma-separated tags string on the wire. */
    val tags: String? = null,
    /** Bare calendar date `YYYY-MM-DD`; do not apply timezone shifts. */
    val dueDate: String? = null,
    val priority: String = "normal",
    val budget: Double? = null,
    val isTemplate: Boolean = false,
    val templateSourceId: Int? = null,
    val parentId: Int? = null,
    val parentName: String? = null,
    val children: List<ProjectChildPreview> = emptyList(),
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val stats: ProjectStats? = null,
    val url: String? = null,
    val coverImageFilename: String? = null,
    val wastePercent: Double? = null,
) {
    val hasCover: Boolean get() = !coverImageFilename.isNullOrBlank()

    val tagList: List<String>
        get() = tags.orEmpty()
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    companion object {
        fun fromMap(map: Map<String, Any?>): ProjectDetail? {
            val id = map["id"].asIntOrNull() ?: return null
            val attachments = map["attachments"].asList().mapNotNull { entry ->
                when (entry) {
                    is String -> entry.trim().takeIf { it.isNotEmpty() }
                    is Map<*, *> -> {
                        val m = entry.asStringMap()
                        m?.get("filename").asNonBlankString()
                            ?: m?.get("name").asNonBlankString()
                            ?: m?.get("path").asNonBlankString()
                    }
                    else -> null
                }
            }
            return ProjectDetail(
                id = id,
                name = map["name"].asNonBlankString() ?: "#$id",
                description = map["description"].asNonBlankString(),
                color = map["color"].asNonBlankString(),
                status = map["status"].asNonBlankString() ?: "active",
                targetCount = map["target_count"].asIntOrNull(),
                targetPartsCount = map["target_parts_count"].asIntOrNull(),
                targetSets = map["target_sets"].asIntOrNull(),
                notes = map["notes"].asNonBlankString(),
                attachments = attachments,
                tags = map["tags"].asNonBlankString(),
                dueDate = map["due_date"].asNonBlankString(),
                priority = map["priority"].asNonBlankString() ?: "normal",
                budget = map["budget"].asDoubleOrNull(),
                isTemplate = map["is_template"].asBoolOrNull() ?: false,
                templateSourceId = map["template_source_id"].asIntOrNull(),
                parentId = map["parent_id"].asIntOrNull(),
                parentName = map["parent_name"].asNonBlankString(),
                children = map["children"].asList()
                    .mapNotNull { it.asStringMap()?.let(ProjectChildPreview::fromMap) },
                createdAt = map["created_at"].asNonBlankString(),
                updatedAt = map["updated_at"].asNonBlankString(),
                stats = map["stats"].asStringMap()?.let(ProjectStats::fromMap),
                url = map["url"].asNonBlankString(),
                coverImageFilename = map["cover_image_filename"].asNonBlankString(),
                wastePercent = map["waste_percent"].asDoubleOrNull(),
            )
        }

        fun fromJson(obj: JSONObject): ProjectDetail? = fromMap(obj.toMap())
    }
}

/** Bill-of-materials line item (`BOMItemResponse`). */
@Serializable
data class ProjectBomItem(
    val id: Int,
    val projectId: Int,
    val name: String,
    val quantityNeeded: Int = 1,
    val quantityAcquired: Int = 0,
    val unitPrice: Double? = null,
    val sourcingUrl: String? = null,
    val archiveId: Int? = null,
    val archiveName: String? = null,
    val stlFilename: String? = null,
    val remarks: String? = null,
    val sortOrder: Int = 0,
    val isComplete: Boolean = false,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): ProjectBomItem? {
            val id = map["id"].asIntOrNull() ?: return null
            return ProjectBomItem(
                id = id,
                projectId = map["project_id"].asIntOrNull() ?: 0,
                name = map["name"].asNonBlankString().orEmpty(),
                quantityNeeded = map["quantity_needed"].asIntOrNull() ?: 1,
                quantityAcquired = map["quantity_acquired"].asIntOrNull() ?: 0,
                unitPrice = map["unit_price"].asDoubleOrNull(),
                sourcingUrl = map["sourcing_url"].asNonBlankString(),
                archiveId = map["archive_id"].asIntOrNull(),
                archiveName = map["archive_name"].asNonBlankString(),
                stlFilename = map["stl_filename"].asNonBlankString(),
                remarks = map["remarks"].asNonBlankString(),
                sortOrder = map["sort_order"].asIntOrNull() ?: 0,
                isComplete = map["is_complete"].asBoolOrNull() ?: false,
            )
        }
    }
}

typealias ProjectPart = ProjectBomItem

/**
 * Create/update body for `/api/v1/projects/{id}/bom`. There is no `is_complete`
 * write field: set [quantityAcquired] to [quantityNeeded] (done) or `0` (undone).
 * Clearing [unitPrice]/[sourcingUrl]/[remarks] requires `0` / `""` (not `null`).
 */
data class ProjectBomItemInput(
    val name: String,
    val quantityNeeded: Int? = null,
    val quantityAcquired: Int? = null,
    val unitPrice: Double? = null,
    val clearUnitPrice: Boolean = false,
    val sourcingUrl: String? = null,
    val clearSourcingUrl: Boolean = false,
    val archiveId: Int? = null,
    val stlFilename: String? = null,
    val remarks: String? = null,
    val clearRemarks: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        quantityNeeded?.let { put("quantity_needed", it) }
        quantityAcquired?.let { put("quantity_acquired", it) }
        archiveId?.let { put("archive_id", it) }
        stlFilename?.let { put("stl_filename", it) }
        when {
            clearUnitPrice -> put("unit_price", 0)
            unitPrice != null -> put("unit_price", unitPrice)
        }
        when {
            clearSourcingUrl -> put("sourcing_url", "")
            sourcingUrl != null -> put("sourcing_url", sourcingUrl)
        }
        when {
            clearRemarks -> put("remarks", "")
            remarks != null -> put("remarks", remarks)
        }
    }
}

data class ProjectCreateUpdate(
    val name: String? = null,
    val description: String? = null,
    val color: String? = null,
    val status: String? = null,
    val targetCount: Int? = null,
    val targetPartsCount: Int? = null,
    val targetSets: Int? = null,
    val notes: String? = null,
    val tags: String? = null,
    val dueDate: String? = null,
    val priority: String? = null,
    val budget: Double? = null,
    val parentId: Int? = null,
    val url: String? = null,
) {
    fun toCreateJson(): JSONObject = JSONObject().apply {
        name?.let { put("name", it) }
        description?.let { put("description", it) }
        color?.let { put("color", it) }
        targetCount?.let { put("target_count", it) }
        targetPartsCount?.let { put("target_parts_count", it) }
        targetSets?.let { put("target_sets", it) }
        notes?.let { put("notes", it) }
        tags?.let { put("tags", it) }
        dueDate?.let { put("due_date", it) }
        put("priority", priority ?: "normal")
        budget?.let { put("budget", it) }
        parentId?.let { put("parent_id", it) }
        url?.let { put("url", it) }
    }

    fun toUpdateJson(): JSONObject = JSONObject().apply {
        name?.let { put("name", it) }
        description?.let { put("description", it) }
        color?.let { put("color", it) }
        status?.let { put("status", it) }
        targetCount?.let { put("target_count", it) }
        targetPartsCount?.let { put("target_parts_count", it) }
        targetSets?.let { put("target_sets", it) }
        notes?.let { put("notes", it) }
        tags?.let { put("tags", it) }
        dueDate?.let { put("due_date", it) }
        priority?.let { put("priority", it) }
        budget?.let { put("budget", it) }
        parentId?.let { put("parent_id", it) }
        url?.let { put("url", it) }
    }
}

@Serializable
data class ProjectFileProgress(
    val fileId: Int,
    val completedCount: Int = 0,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): ProjectFileProgress = ProjectFileProgress(
            fileId = map["file_id"].asIntOrNull() ?: 0,
            completedCount = map["completed_count"].asIntOrNull() ?: 0,
        )
    }
}

@Serializable
data class ProjectTimelineEvent(
    val eventType: String = "",
    val timestamp: String? = null,
    val title: String = "",
    val description: String? = null,
    @Transient
    val metadata: Map<String, Any?>? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): ProjectTimelineEvent = ProjectTimelineEvent(
            eventType = map["event_type"].asNonBlankString().orEmpty(),
            timestamp = map["timestamp"].asNonBlankString(),
            title = map["title"].asNonBlankString().orEmpty(),
            description = map["description"].asNonBlankString(),
            metadata = map["metadata"].asStringMap(),
        )
    }
}

// --- Maintenance (/api/v1/maintenance/*) ---

enum class MaintenanceSeverity { OK, WARNING, DUE }

/** Active Printbuddy maintenance interval units (`hours` and `days`). */
enum class MaintenanceInterval(val wireName: String, val suggested: Int) {
    HOURS("hours", 100),
    DAYS("days", 30);

    companion object {
        fun fromWire(value: String?): MaintenanceInterval =
            entries.firstOrNull { it.wireName.equals(value, ignoreCase = true) } ?: HOURS
    }
}

/** Single printer maintenance task (`MaintenanceStatus`). */
@Serializable
data class MaintenanceItem(
    val id: Int,
    val printerId: Int,
    val printerName: String? = null,
    val printerModel: String? = null,
    val maintenanceTypeId: Int,
    val maintenanceTypeName: String,
    val maintenanceTypeIcon: String? = null,
    val maintenanceTypeWikiUrl: String? = null,
    val enabled: Boolean = true,
    val intervalHours: Double = 0.0,
    val intervalType: String = "hours",
    val currentHours: Double = 0.0,
    val hoursSinceMaintenance: Double = 0.0,
    val hoursUntilDue: Double = 0.0,
    val daysSinceMaintenance: Double? = null,
    val daysUntilDue: Double? = null,
    val isDue: Boolean = false,
    val isWarning: Boolean = false,
    val lastPerformedAt: String? = null,
) {
    val severity: MaintenanceSeverity
        get() = when {
            isDue -> MaintenanceSeverity.DUE
            isWarning -> MaintenanceSeverity.WARNING
            else -> MaintenanceSeverity.OK
        }

    val interval: MaintenanceInterval get() = MaintenanceInterval.fromWire(intervalType)

    /** On `interval_type == "days"`, `hours_until_due` is `0`; use `daysUntilDue`. */
    val remaining: Double
        get() = when (interval) {
            MaintenanceInterval.HOURS -> hoursUntilDue
            MaintenanceInterval.DAYS -> daysUntilDue ?: 0.0
        }

    val progress: Double
        get() {
            if (intervalHours <= 0.0) return 0.0
            val done = when (interval) {
                MaintenanceInterval.HOURS -> hoursSinceMaintenance
                MaintenanceInterval.DAYS -> daysSinceMaintenance ?: 0.0
            }
            return (done / intervalHours).coerceIn(0.0, 1.0)
        }

    companion object {
        fun fromMap(map: Map<String, Any?>): MaintenanceItem? {
            val id = map["id"].asIntOrNull() ?: return null
            return MaintenanceItem(
                id = id,
                printerId = map["printer_id"].asIntOrNull() ?: 0,
                printerName = map["printer_name"].asNonBlankString(),
                printerModel = map["printer_model"].asNonBlankString(),
                maintenanceTypeId = map["maintenance_type_id"].asIntOrNull() ?: 0,
                maintenanceTypeName = map["maintenance_type_name"].asNonBlankString().orEmpty(),
                maintenanceTypeIcon = map["maintenance_type_icon"].asNonBlankString(),
                maintenanceTypeWikiUrl = map["maintenance_type_wiki_url"].asNonBlankString(),
                enabled = map["enabled"].asBoolOrNull() ?: true,
                intervalHours = map["interval_hours"].asDoubleOrNull() ?: 0.0,
                intervalType = map["interval_type"].asNonBlankString() ?: "hours",
                currentHours = map["current_hours"].asDoubleOrNull() ?: 0.0,
                hoursSinceMaintenance = map["hours_since_maintenance"].asDoubleOrNull() ?: 0.0,
                hoursUntilDue = map["hours_until_due"].asDoubleOrNull() ?: 0.0,
                daysSinceMaintenance = map["days_since_maintenance"].asDoubleOrNull(),
                daysUntilDue = map["days_until_due"].asDoubleOrNull(),
                isDue = map["is_due"].asBoolOrNull() ?: false,
                isWarning = map["is_warning"].asBoolOrNull() ?: false,
                lastPerformedAt = map["last_performed_at"].asNonBlankString(),
            )
        }
    }
}

/** `GET /api/v1/maintenance/overview` / `/printers/{id}` (`PrinterMaintenanceOverview`). */
@Serializable
data class MaintenanceOverview(
    val printerId: Int,
    val printerName: String,
    val printerModel: String? = null,
    val totalPrintHours: Double = 0.0,
    val maintenanceItems: List<MaintenanceItem> = emptyList(),
    val dueCount: Int = 0,
    val warningCount: Int = 0,
) {
    val dueItems: List<MaintenanceItem>
        get() = maintenanceItems.filter { it.enabled && it.isDue }

    companion object {
        fun fromMap(map: Map<String, Any?>): MaintenanceOverview? {
            val pid = map["printer_id"].asIntOrNull() ?: return null
            return MaintenanceOverview(
                printerId = pid,
                printerName = map["printer_name"].asNonBlankString() ?: "#$pid",
                printerModel = map["printer_model"].asNonBlankString(),
                totalPrintHours = map["total_print_hours"].asDoubleOrNull() ?: 0.0,
                maintenanceItems = map["maintenance_items"].asList()
                    .mapNotNull { it.asStringMap()?.let(MaintenanceItem::fromMap) },
                dueCount = map["due_count"].asIntOrNull() ?: 0,
                warningCount = map["warning_count"].asIntOrNull() ?: 0,
            )
        }

        fun fromJson(obj: JSONObject): MaintenanceOverview? = fromMap(obj.toMap())
    }
}

@Serializable
data class MaintenanceType(
    val id: Int,
    val name: String,
    val description: String? = null,
    val defaultIntervalHours: Double = 100.0,
    val intervalType: String = "hours",
    val icon: String? = null,
    val wikiUrl: String? = null,
    val isSystem: Boolean = false,
) {
    val interval: MaintenanceInterval get() = MaintenanceInterval.fromWire(intervalType)

    companion object {
        fun fromMap(map: Map<String, Any?>): MaintenanceType? {
            val id = map["id"].asIntOrNull() ?: return null
            return MaintenanceType(
                id = id,
                name = map["name"].asNonBlankString().orEmpty(),
                description = map["description"].asNonBlankString(),
                defaultIntervalHours = map["default_interval_hours"].asDoubleOrNull() ?: 100.0,
                intervalType = map["interval_type"].asNonBlankString() ?: "hours",
                icon = map["icon"].asNonBlankString(),
                wikiUrl = map["wiki_url"].asNonBlankString(),
                isSystem = map["is_system"].asBoolOrNull() ?: false,
            )
        }
    }
}

@Serializable
data class MaintenanceHistoryEntry(
    val id: Int,
    val printerMaintenanceId: Int,
    val performedAt: String? = null,
    val hoursAtMaintenance: Double = 0.0,
    val notes: String? = null,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): MaintenanceHistoryEntry? {
            val id = map["id"].asIntOrNull() ?: return null
            return MaintenanceHistoryEntry(
                id = id,
                printerMaintenanceId = map["printer_maintenance_id"].asIntOrNull() ?: 0,
                performedAt = map["performed_at"].asNonBlankString(),
                hoursAtMaintenance = map["hours_at_maintenance"].asDoubleOrNull() ?: 0.0,
                notes = map["notes"].asNonBlankString(),
            )
        }
    }
}

// --- Statistics ---

@Serializable
data class FailureAnalysis(
    val periodDays: Int = 0,
    val totalPrints: Int = 0,
    val failedPrints: Int = 0,
    val failureRate: Double = 0.0,
    val failuresByReason: Map<String, Int> = emptyMap(),
    val failuresByFilament: Map<String, Int> = emptyMap(),
    val failuresByPrinter: Map<String, Int> = emptyMap(),
    val failuresByHour: Map<String, Int> = emptyMap(),
) {
    val isEmpty: Boolean get() = failedPrints == 0 && totalPrints == 0

    companion object {
        fun fromMap(map: Map<String, Any?>): FailureAnalysis = FailureAnalysis(
            periodDays = map["period_days"].asIntOrNull() ?: 0,
            totalPrints = map["total_prints"].asIntOrNull() ?: 0,
            failedPrints = map["failed_prints"].asIntOrNull() ?: 0,
            failureRate = map["failure_rate"].asDoubleOrNull() ?: 0.0,
            failuresByReason = map["failures_by_reason"].asStringIntMap(),
            failuresByFilament = map["failures_by_filament"].asStringIntMap(),
            failuresByPrinter = map["failures_by_printer"].asStringIntMap(),
            failuresByHour = map["failures_by_hour"].asStringIntMap(),
        )

        fun fromJson(obj: JSONObject): FailureAnalysis = fromMap(obj.toMap())
    }
}

@Serializable
data class UserSummary(
    val id: Int,
    val username: String,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): UserSummary? {
            val id = map["id"].asIntOrNull() ?: return null
            return UserSummary(id = id, username = map["username"].asNonBlankString() ?: "?")
        }
    }
}

@Serializable
data class ServerStats(
    val archiveStats: ArchiveStats = ArchiveStats(),
    val failureAnalysis: FailureAnalysis? = null,
) {
    val totalPrints: Int get() = archiveStats.totalPrints
    val successfulPrints: Int get() = archiveStats.successfulPrints
    val failedPrints: Int get() = archiveStats.failedPrints
    val cancelledPrints: Int get() = archiveStats.cancelledPrints
    val totalPrintTimeHours: Double get() = archiveStats.totalPrintTimeHours
    val totalFilamentGrams: Double get() = archiveStats.totalFilamentGrams
    val totalCost: Double get() = archiveStats.totalCost
    val successRate: Double get() = archiveStats.successRate
}

// --- Server Settings (/api/v1/settings) ---

/**
 * Wrapper around the server's `GET /api/v1/settings` object.
 * Use [hasKey] before writing back via `PUT /api/v1/settings/` (trailing slash
 * required) so unknown keys are not sent.
 */
data class ServerSettings(
    val raw: Map<String, Any?> = emptyMap(),
) {
    val currency: String? get() = string("currency")
    val lowStockThreshold: Double get() = double("low_stock_threshold", 20.0)
    val spoolmanEnabled: Boolean get() = bool("spoolman_enabled")
    val spoolmanSyncLocation: Boolean get() = bool("spoolman_sync_location")
    val openFilamentDatabaseEnabled: Boolean get() = bool("open_filament_database_enabled")
    val gyroidvaultEnabled: Boolean get() = bool("gyroidvault_enabled")
    val requirePlateClear: Boolean? get() = raw["require_plate_clear"].asBoolOrNull()
    val preferLowestFilament: Boolean get() = bool("prefer_lowest_filament")
    val queueShortestFirst: Boolean get() = bool("queue_shortest_first")
    val queueRereadUnidentifiedSpools: Boolean get() = bool("queue_reread_unidentified_spools")
    val queueMaxConcurrentUploads: Int get() = int("queue_max_concurrent_uploads", 4)
    val preheatEnabled: Boolean get() = bool("preheat_enabled")
    val preheatMaxWaitSeconds: Int get() = int("preheat_max_wait_seconds", 900)
    val preheatSoakSeconds: Int get() = int("preheat_soak_seconds", 300)
    val queueKeepBedWarm: Boolean get() = bool("queue_keep_bed_warm")
    val queueKeepWarmBedTemp: Int get() = int("queue_keep_warm_bed_temp", 90)
    val queueKeepWarmMaxMinutes: Int get() = int("queue_keep_warm_max_minutes", 120)
    val defaultConfirmOutcome: Boolean get() = bool("default_confirm_outcome")
    val confirmOutcomeExternalPrints: Boolean get() = bool("confirm_outcome_external_prints")
    val confirmDefaultGoodOnPlateClear: Boolean get() = bool("confirm_default_good_on_plate_clear")
    val pauseWarningMinutes: Int get() = int("pause_warning_minutes", 5)
    val modelDispatchOrder: String? get() = string("model_dispatch_order")
    val queueDryingEnabled: Boolean get() = bool("queue_drying_enabled")
    val ambientDryingEnabled: Boolean get() = bool("ambient_drying_enabled")
    val printDryingEnabled: Boolean get() = bool("print_drying_enabled")
    val amsHumidityGood: Int? get() = raw["ams_humidity_good"].asIntOrNull()
    val amsHumidityFair: Int? get() = raw["ams_humidity_fair"].asIntOrNull()
    val amsTempGood: Double? get() = raw["ams_temp_good"].asDoubleOrNull()
    val amsTempFair: Double? get() = raw["ams_temp_fair"].asDoubleOrNull()

    fun hasKey(key: String): Boolean = raw.containsKey(key)

    fun bool(key: String, fallback: Boolean = false): Boolean {
        val value = raw[key] ?: return fallback
        return value.asBoolOrNull() ?: false
    }

    fun int(key: String, fallback: Int): Int = raw[key].asIntOrNull() ?: fallback

    fun double(key: String, fallback: Double): Double = raw[key].asDoubleOrNull() ?: fallback

    fun string(key: String): String? = raw[key].asNonBlankString()

    /** Parses a setting that may arrive either as a JSON-encoded string or as a map. */
    fun blob(key: String): Map<String, Any?>? {
        val value = raw[key] ?: return null
        val map = when (value) {
            is Map<*, *> -> value.asStringMap()
            is String -> parseJsonObjectOrNull(value)?.toMap()
            else -> null
        }
        return map?.takeIf { it.isNotEmpty() }
    }

    companion object {
        fun fromMap(map: Map<String, Any?>): ServerSettings = ServerSettings(map)

        fun fromJson(obj: JSONObject): ServerSettings = ServerSettings(obj.toMap())
    }
}

// --- Auth, OIDC, Server Identity & Bed-Jog Safety ---

@Serializable
data class OidcProvider(
    val id: Int,
    val name: String,
    val hasIcon: Boolean = false,
    val isAutologin: Boolean = false,
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): OidcProvider? {
            val id = map["id"].asIntOrNull() ?: return null
            val name = map["name"].asNonBlankString() ?: return null
            return OidcProvider(
                id = id,
                name = name,
                hasIcon = map["has_icon"].asBoolOrNull() ?: false,
                isAutologin = map["is_autologin"].asBoolOrNull() ?: false,
            )
        }
    }
}

/** `GET /api/v1/auth/status`. Reject as incompatible if `auth_enabled` is not a boolean. */
@Serializable
data class AuthStatus(
    val authEnabled: Boolean,
    val requiresSetup: Boolean = false,
) {
    /** Restored DBs may keep `requires_setup = true` while `auth_enabled = true`. */
    val blocksForSetup: Boolean get() = requiresSetup && !authEnabled

    companion object {
        fun fromMap(map: Map<String, Any?>): AuthStatus? {
            val authEnabled = map["auth_enabled"] as? Boolean ?: return null
            return AuthStatus(
                authEnabled = authEnabled,
                requiresSetup = map["requires_setup"].asBoolOrNull() ?: false,
            )
        }

        fun fromJson(obj: JSONObject): AuthStatus? = fromMap(obj.toMap())
    }
}

enum class TwoFactorMethod(
    val wireName: String,
    val codeLength: Int,
    val isNumeric: Boolean,
) {
    TOTP("totp", 6, true),
    EMAIL("email", 6, true),
    BACKUP("backup", 8, false);

    companion object {
        const val CHALLENGE_COOKIE_NAME = "2fa_challenge"
        const val PRE_AUTH_TTL_MS = 5 * 60 * 1000L

        fun fromWire(value: Any?): TwoFactorMethod? {
            val raw = value as? String ?: return null
            return entries.firstOrNull { it.wireName == raw }
        }

        fun parseList(raw: Any?): List<TwoFactorMethod> {
            val parsed = raw.asList().mapNotNull(::fromWire)
            return parsed.ifEmpty { listOf(TOTP) }
        }

        /** Extracts `2fa_challenge=<val>` from `Set-Cookie` headers (drops attributes after `;`). */
        fun readChallengeCookie(setCookieHeaders: Iterable<String>): String? {
            for (header in setCookieHeaders) {
                for (part in header.split(';')) {
                    val pair = part.trim()
                    if (!pair.startsWith("$CHALLENGE_COOKIE_NAME=")) continue
                    val value = pair.substring(CHALLENGE_COOKIE_NAME.length + 1).trim()
                    if (value.isNotEmpty()) return value
                }
            }
            return null
        }
    }
}

/**
 * Outcome of `POST /api/v1/auth/login` or `POST /api/v1/auth/oidc/exchange`.
 * Always inspect `requires_2fa == true` BEFORE `access_token`.
 */
sealed interface LoginResult {
    data class Success(
        val token: String,
        val user: CurrentUser? = null,
    ) : LoginResult {
        override fun toString(): String =
            "LoginResult.Success(username=${user?.username}, hasToken=${token.isNotEmpty()})"
    }

    /** In-memory only: [challengeCookie] (`2fa_challenge`) must NEVER be persisted. */
    data class Requires2fa(
        val preAuthToken: String,
        val methods: List<TwoFactorMethod>,
        val challengeCookie: String? = null,
    ) : LoginResult {
        val methodNames: List<String> get() = methods.map { it.wireName }

        override fun toString(): String =
            "LoginResult.Requires2fa(methods=$methodNames, hasCookie=${!challengeCookie.isNullOrEmpty()})"
    }

    companion object {
        fun fromResponse(
            map: Map<String, Any?>,
            setCookieHeaders: Iterable<String> = emptyList(),
        ): LoginResult? {
            if (map["requires_2fa"] == true) {
                val preAuth = map["pre_auth_token"].asNonBlankString() ?: return null
                return Requires2fa(
                    preAuthToken = preAuth,
                    methods = TwoFactorMethod.parseList(map["two_fa_methods"]),
                    challengeCookie = TwoFactorMethod.readChallengeCookie(setCookieHeaders),
                )
            }
            val token = map["access_token"].asNonBlankString() ?: return null
            val user = map["user"].asStringMap()?.let(CurrentUser::fromMap)
            return Success(token = token, user = user)
        }

        fun fromJson(
            obj: JSONObject,
            setCookieHeaders: Iterable<String> = emptyList(),
        ): LoginResult? = fromResponse(obj.toMap(), setCookieHeaders)
    }
}

@Serializable
enum class ServerFlavor(val id: String, val trustsVersionNumber: Boolean) {
    PRINTBUDDY("printbuddy", trustsVersionNumber = false),
    BAMBUDDY("bambuddy", trustsVersionNumber = true),
    OTHER("other", trustsVersionNumber = false);

    companion object {
        fun fromRepo(repo: String?): ServerFlavor {
            val slug = repo?.substringAfterLast('/')?.trim()?.lowercase() ?: return OTHER
            return when (slug) {
                "printbuddy" -> PRINTBUDDY
                "bambuddy", "bambusy" -> BAMBUDDY
                else -> OTHER
            }
        }
    }
}

/**
 * Server identity from `GET /api/v1/updates/version`. Structurally accepted
 * only when both non-empty `version` and non-empty `repo` strings are present.
 */
@Serializable
data class ServerInfo(
    val version: String,
    val displayVersion: String? = null,
    val sourceRef: String? = null,
    val repo: String,
    val flavor: ServerFlavor = ServerFlavor.fromRepo(repo),
) {
    companion object {
        fun fromMap(map: Map<String, Any?>): ServerInfo? {
            val version = map["version"].asNonBlankString() ?: return null
            val repo = map["repo"].asNonBlankString() ?: return null
            return ServerInfo(
                version = version,
                displayVersion = map["display_version"].asNonBlankString(),
                sourceRef = map["source_ref"].asNonBlankString(),
                repo = repo,
                flavor = ServerFlavor.fromRepo(repo),
            )
        }

        fun fromJson(obj: JSONObject): ServerInfo? = fromMap(obj.toMap())
    }
}

/**
 * Safety-critical Z bed-jog sign convention resolved fresh from
 * `GET /openapi.json` (never cached across restarts, never inferred from
 * Printbuddy's version number). Fail closed ([UNKNOWN] -> disable Z jog).
 */
enum class BedJogSupport {
    DIRECT,
    FLIPPED_ON_A1,
    UNKNOWN;

    companion object {
        const val DIRECT_SENTENCE = "no per-model sign translation exists"
        const val FLIP_SENTENCE = "translates this into the right G-code Z sign"
        private const val BED_JOG_PATH_SUFFIX = "/printers/{printer_id}/bed-jog"

        private val LEGACY_FLIPPED_MODELS = setOf(
            "A1",
            "A1 MINI",
            "A1-MINI",
            "A1MINI",
            "N1",
            "N2S",
        )

        fun dependsOnServer(model: String?): Boolean =
            model != null && model.trim().uppercase() in LEGACY_FLIPPED_MODELS

        fun fromOpenApi(
            document: JSONObject?,
            flavor: ServerFlavor = ServerFlavor.OTHER,
        ): BedJogSupport {
            val paths = document?.optJSONObject("paths") ?: return UNKNOWN
            val keys = paths.keys()
            while (keys.hasNext()) {
                val path = keys.next()
                if (!path.endsWith(BED_JOG_PATH_SUFFIX)) continue
                val text = paths.opt(path)?.toString().orEmpty()
                return classifyPathText(text, flavor)
            }
            return UNKNOWN
        }

        fun fromOpenApiMap(
            document: Map<String, Any?>?,
            flavor: ServerFlavor = ServerFlavor.OTHER,
        ): BedJogSupport {
            val paths = document?.get("paths").asStringMap() ?: return UNKNOWN
            for ((path, value) in paths) {
                if (!path.endsWith(BED_JOG_PATH_SUFFIX)) continue
                val text = (value as? Map<*, *>)?.asStringMap()?.toJsonObject()?.toString()
                    ?: value?.toString().orEmpty()
                return classifyPathText(text, flavor)
            }
            return UNKNOWN
        }

        private fun classifyPathText(text: String, flavor: ServerFlavor): BedJogSupport {
            val flips = text.contains(FLIP_SENTENCE)
            if (flavor == ServerFlavor.BAMBUDDY) {
                return if (flips) FLIPPED_ON_A1 else DIRECT
            }
            val direct = text.contains(DIRECT_SENTENCE)
            if (direct == flips) return UNKNOWN
            return if (direct) DIRECT else FLIPPED_ON_A1
        }

        /**
         * Returns the signed `distance` to pass to `POST /printers/{id}/bed-jog`,
         * or `null` when Z jog must be disabled (unknown Bambu model or
         * unresolved A1-family sign convention).
         */
        fun distance(
            up: Boolean,
            step: Double,
            model: String?,
            support: BedJogSupport,
            isBambu: Boolean = true,
        ): Double? {
            if (!isBambu) return if (up) step else -step
            if (model.isNullOrBlank()) return null
            val opensGap = if (isBedSlinger(model)) up else !up
            val gap = if (opensGap) step else -step
            if (!dependsOnServer(model)) return gap
            return when (support) {
                DIRECT -> gap
                FLIPPED_ON_A1 -> -gap
                UNKNOWN -> null
            }
        }
    }
}
