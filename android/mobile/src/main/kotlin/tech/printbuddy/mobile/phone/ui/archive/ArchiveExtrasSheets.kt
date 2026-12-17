package tech.printbuddy.mobile.phone.ui.archive

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PermMedia
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.decodeBase64
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.ArchiveItem
import tech.printbuddy.mobile.phone.data.model.TimelapseInfo
import tech.printbuddy.mobile.phone.data.model.asBoolOrNull
import tech.printbuddy.mobile.phone.data.model.asDoubleOrNull
import tech.printbuddy.mobile.phone.data.model.asIntList
import tech.printbuddy.mobile.phone.data.model.asIntOrNull
import tech.printbuddy.mobile.phone.data.model.asList
import tech.printbuddy.mobile.phone.data.model.asLongOrNull
import tech.printbuddy.mobile.phone.data.model.asNonBlankString
import tech.printbuddy.mobile.phone.data.model.asStringList
import tech.printbuddy.mobile.phone.data.model.asStringMap
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.net.WebImportUrl
import tech.printbuddy.mobile.phone.data.repo.ArchivePurgePreview
import tech.printbuddy.mobile.phone.data.repo.ArchivePurgeResult
import tech.printbuddy.mobile.phone.data.repo.ArchiveRun
import tech.printbuddy.mobile.phone.data.repo.ArchiveRunsResponse
import tech.printbuddy.mobile.phone.data.repo.No3mfWarning
import tech.printbuddy.mobile.phone.data.repo.contentUriRequestBody
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.Permissions
import tech.printbuddy.mobile.phone.ui.common.ConfirmDialog
import tech.printbuddy.mobile.phone.ui.common.EmptyState
import tech.printbuddy.mobile.phone.ui.common.ErrorState
import tech.printbuddy.mobile.phone.ui.common.FilamentSwatch
import tech.printbuddy.mobile.phone.ui.common.LoadingState
import tech.printbuddy.mobile.phone.ui.common.MetricTile
import tech.printbuddy.mobile.phone.ui.common.StatusChip
import tech.printbuddy.mobile.phone.ui.common.parseFilamentColor

private val PURGE_DAY_PRESETS = listOf(7, 30, 90, 180, 365)
private const val MIN_PURGE_DAYS = 1
private const val MAX_PURGE_DAYS = 36_500
private const val PURGE_PREVIEW_DEBOUNCE_MS = 200L
private const val PURGE_SAMPLE_LIMIT = 6
private const val MERGE_BATCH_LIMIT = 500

private const val TAB_RUNS = 0
private const val TAB_PRINTS_BETWEEN = 1
private const val TAB_PRINTER_MEDIA = 2

private val TIMELAPSE_SPEED_PRESETS = listOf(0.25, 0.5, 0.75, 1.0, 1.5, 2.0, 3.0, 4.0)
private const val TIMELAPSE_MIN_CLIP_SECONDS = 1.0
private const val TIMELAPSE_THUMB_COUNT = 12
private const val TIMELAPSE_THUMB_WIDTH = 160
private const val TIMELAPSE_THUMB_MAX_PX = 320
private const val TIMELAPSE_SAVE_REPLACE = "replace"
private const val TIMELAPSE_SAVE_NEW = "new"
private val TIMELAPSE_JOB_ACTIVE_STATUSES = setOf(
    "running",
    "pending",
    "queued",
    "processing",
    "started",
    "accepted",
)
private val TIMELAPSE_JOB_SUCCESS_STATUSES = setOf(
    "completed",
    "done",
    "succeeded",
    "success",
    "ok",
)
private val TIMELAPSE_JOB_FAILED_STATUSES = setOf(
    "failed",
    "error",
    "cancelled",
    "canceled",
)
private val TIMELAPSE_JOB_IDLE_STATUSES = setOf("idle", "none")
private const val TIMELAPSE_POLL_INTERVAL_MS = 1_500L
private const val TIMELAPSE_POLL_MAX_WAIT_MS = 10L * 60L * 1_000L
private const val TIMELAPSE_POLL_MAX_TRANSIENT_ERRORS = 3
private const val TIMELAPSE_PROCESSING_DEFAULT_MESSAGE =
    "Processing timelapse…\nThe server is re-encoding the video; this may take a few minutes."

/** Outcome reported by [ArchiveMergeDialog] after `POST /api/v1/archives/merge`. */
data class ArchiveMergeOutcome(
    val mergedGroupCount: Int,
    val skippedGroupCount: Int,
    val absorbedArchiveIds: Set<Int> = emptySet(),
)

internal fun archiveHasPermission(
    currentUser: CurrentUser?,
    authMode: AuthMode,
    permission: String,
): Boolean {
    if (authMode == AuthMode.API_KEY && Permissions.isDeniedForApiKey(permission)) {
        return false
    }
    if (authMode == AuthMode.NONE) return true
    return currentUser?.can(permission, authMode) ?: true
}

/** Merge endpoints require both `archives:update_all` and `archives:delete_all`. */
internal fun archiveCanMerge(currentUser: CurrentUser?, authMode: AuthMode): Boolean =
    archiveHasPermission(currentUser, authMode, Permissions.ARCHIVES_UPDATE_ALL) &&
        archiveHasPermission(currentUser, authMode, Permissions.ARCHIVES_DELETE_ALL)

internal fun archiveCanPurge(currentUser: CurrentUser?, authMode: AuthMode): Boolean =
    archiveHasPermission(currentUser, authMode, Permissions.ARCHIVES_PURGE)

internal fun archiveFormatBytes(bytes: Long): String =
    WebImportUrl.formatBytes(bytes.coerceAtLeast(0L)).ifEmpty { "0 B" }

private fun pluralize(count: Int, singular: String, plural: String = "${singular}s"): String =
    "$count ${if (count == 1) singular else plural}"

/** Dismissible tonal banner explaining the server's `GET /api/v1/archives/no-3mf-warning` status. */
@Composable
internal fun No3mfWarningBanner(
    warning: No3mfWarning,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!warning.hasFallback) return
    val (title, body) = when (warning.reason) {
        "internal_storage" -> Pair(
            "Recent prints stayed on internal storage",
            "Bambu Studio saved recent sliced files to internal storage instead of the card, " +
                "so Printbuddy could not fetch thumbnails or slicer metadata over FTP. " +
                "Start prints from Printbuddy or slice in OrcaSlicer with external storage inserted for full archives.",
        )
        "no_external_storage" -> Pair(
            "No external storage in printer",
            "The printer reported no SD card or USB drive for recent prints, so the .gcode.3mf " +
                "could not be archived. Insert storage and future prints will archive in full.",
        )
        else -> Pair(
            "Recent prints archived without thumbnails",
            "The slicer did not leave the .gcode.3mf on the printer's card, so thumbnails or " +
                "slicer metadata are missing. Check that \"Store sent files on external storage\" " +
                "is enabled in the slicer's Device tab.",
        )
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = ARCHIVE_COLOR_WARNING.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, ARCHIVE_COLOR_WARNING.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 10.dp, end = 4.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = ARCHIVE_COLOR_WARNING,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dismiss notice",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/**
 * Bulk archive purge dialog backed by `purgePreview(olderThanDays, purgeStats)`
 * and `purge(olderThanDays, purgeStats)`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArchivePurgeDialog(
    session: Session,
    onPurged: (ArchivePurgeResult) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var daysText by remember { mutableStateOf("90") }
    var purgeStats by remember { mutableStateOf(false) }

    var preview by remember { mutableStateOf<ArchivePurgePreview?>(null) }
    var previewKey by remember { mutableStateOf<Pair<Int, Boolean>?>(null) }
    var previewLoading by remember { mutableStateOf(true) }
    var previewError by remember { mutableStateOf<String?>(null) }
    var previewReloadNonce by remember { mutableIntStateOf(0) }

    var isPurging by remember { mutableStateOf(false) }
    var purgeError by remember { mutableStateOf<String?>(null) }
    var showConfirm by remember { mutableStateOf(false) }

    val selectedDays = daysText.trim().toIntOrNull()?.takeIf { it in MIN_PURGE_DAYS..MAX_PURGE_DAYS }
    val currentKey = selectedDays?.let { it to purgeStats }
    val previewFresh = currentKey != null && previewKey == currentKey && preview != null

    LaunchedEffect(session, selectedDays, purgeStats, previewReloadNonce) {
        if (selectedDays == null) {
            preview = null
            previewKey = null
            previewLoading = false
            previewError = null
            return@LaunchedEffect
        }
        previewLoading = true
        previewError = null
        purgeError = null
        delay(PURGE_PREVIEW_DEBOUNCE_MS)
        try {
            val fetched = withContext(Dispatchers.IO) {
                session.archive.purgePreview(
                    olderThanDays = selectedDays,
                    purgeStats = purgeStats,
                )
            }
            preview = fetched
            previewKey = selectedDays to purgeStats
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            preview = null
            previewKey = null
            previewError = archiveFormatError(e, "Could not load purge preview.")
        } finally {
            previewLoading = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isPurging) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !isPurging,
            dismissOnClickOutside = !isPurging,
        ),
        title = { Text(text = "Purge old archives") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Older than",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    PURGE_DAY_PRESETS.forEach { preset ->
                        FilterChip(
                            selected = selectedDays == preset,
                            onClick = { if (!isPurging) daysText = preset.toString() },
                            enabled = !isPurging,
                            label = { Text(text = "${preset}d") },
                        )
                    }
                }
                OutlinedTextField(
                    value = daysText,
                    onValueChange = { raw ->
                        if (!isPurging) daysText = raw.filter { it.isDigit() }.take(5)
                    },
                    enabled = !isPurging,
                    label = { Text("Days") },
                    isError = daysText.isNotBlank() && selectedDays == null,
                    supportingText = if (daysText.isNotBlank() && selectedDays == null) {
                        { Text("Enter $MIN_PURGE_DAYS–$MAX_PURGE_DAYS days") }
                    } else {
                        null
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !isPurging) { purgeStats = !purgeStats }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Also remove from statistics",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = "Irreversible. Removes purged prints from aggregate stats.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = purgeStats,
                        onCheckedChange = { if (!isPurging) purgeStats = it },
                        enabled = !isPurging,
                    )
                }

                HorizontalDivider()

                when {
                    selectedDays == null -> {
                        Text(
                            text = "Choose an age cutoff to preview matching archives.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    previewLoading -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 4.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                            Text(
                                text = "Checking matching archives…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    previewError != null -> {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = previewError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                            TextButton(
                                onClick = { previewReloadNonce++ },
                                contentPadding = PaddingValues(horizontal = 0.dp),
                            ) {
                                Text("Retry")
                            }
                        }
                    }
                    previewFresh -> {
                        val active = preview ?: return@Column
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (active.isEmpty) {
                                    Text(
                                        text = "No prints older than ${pluralize(selectedDays, "day")}.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    Text(
                                        text = "${pluralize(active.count, "print")} · ${archiveFormatBytes(active.totalBytes)}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                if (active.favoritesKept > 0) {
                                    Text(
                                        text = "${pluralize(active.favoritesKept, "favorite")} will be kept.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (active.sampleFilenames.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Examples",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    val shown = active.sampleFilenames.take(PURGE_SAMPLE_LIMIT)
                                    shown.forEach { filename ->
                                        Text(
                                            text = "• $filename",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    val remaining = active.count - shown.size
                                    if (remaining > 0) {
                                        Text(
                                            text = "+ $remaining more",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (!purgeError.isNullOrBlank()) {
                    Text(
                        text = purgeError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            val active = if (previewFresh) preview else null
            val canPurgeNow = !isPurging && !previewLoading && active != null && !active.isEmpty
            Button(
                onClick = { showConfirm = true },
                enabled = canPurgeNow,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                if (isPurging) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onError,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Purging…")
                } else {
                    val label = if (active != null && !active.isEmpty) {
                        "Purge ${active.count}"
                    } else {
                        "Purge"
                    }
                    Text(label)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isPurging,
            ) {
                Text("Cancel")
            }
        },
    )

    val confirmPreview = if (previewFresh) preview else null
    if (showConfirm && selectedDays != null && confirmPreview != null && !confirmPreview.isEmpty) {
        val body = buildString {
            append(
                "Permanently delete ${pluralize(confirmPreview.count, "archived print")} " +
                    "(${archiveFormatBytes(confirmPreview.totalBytes)}) older than " +
                    "${pluralize(selectedDays, "day")}?",
            )
            if (confirmPreview.favoritesKept > 0) {
                append(" ${pluralize(confirmPreview.favoritesKept, "favorite")} will be kept.")
            }
            if (purgeStats) {
                append("\n\nTheir history will also be permanently removed from statistics.")
            }
            append(
                "\n\nNote: Printbuddy evaluates the age cutoff on the server at execution time " +
                    "without a preview lock, so archives that age past it or change right before " +
                    "the purge runs may affect the exact set deleted.",
            )
        }
        ConfirmDialog(
            title = "Purge ${pluralize(confirmPreview.count, "archive")}?",
            body = body,
            confirmLabel = "Purge",
            destructive = true,
            onDismiss = { showConfirm = false },
            onConfirm = {
                showConfirm = false
                if (isPurging) return@ConfirmDialog
                val targetDays = selectedDays
                val targetPurgeStats = purgeStats
                val expected = confirmPreview
                scope.launch {
                    isPurging = true
                    purgeError = null
                    try {
                        val latest = withContext(Dispatchers.IO) {
                            session.archive.purgePreview(
                                olderThanDays = targetDays,
                                purgeStats = targetPurgeStats,
                            )
                        }
                        if (latest.count != expected.count || latest.totalBytes != expected.totalBytes) {
                            preview = latest
                            previewKey = targetDays to targetPurgeStats
                            previewError = null
                            purgeError = if (latest.isEmpty) {
                                "Matching archives changed and none now match this cutoff. " +
                                    "Review the updated preview."
                            } else {
                                "Matching archives changed from ${pluralize(expected.count, "print")} " +
                                    "(${archiveFormatBytes(expected.totalBytes)}) to " +
                                    "${pluralize(latest.count, "print")} " +
                                    "(${archiveFormatBytes(latest.totalBytes)}). " +
                                    "Review the updated preview and confirm again."
                            }
                            isPurging = false
                            return@launch
                        }
                        val result = withContext(Dispatchers.IO) {
                            session.archive.purge(
                                olderThanDays = targetDays,
                                purgeStats = targetPurgeStats,
                            )
                        }
                        onPurged(result)
                        onDismiss()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        purgeError = archiveFormatError(e, "Failed to purge archives.")
                        isPurging = false
                    }
                }
            },
        )
    }
}

private data class MergeMemberUi(
    val id: Int,
    val name: String,
    val createdAt: String?,
    val runCount: Int,
)

private data class MergeGroupUi(
    val survivor: MergeMemberUi,
    val merged: List<MergeMemberUi>,
    val skipped: String?,
) {
    val isMergeable: Boolean get() = skipped == null
    val allIds: Set<Int> get() = buildSet(1 + merged.size) {
        add(survivor.id)
        merged.forEach { add(it.id) }
    }
    val totalRuns: Int get() = survivor.runCount + merged.sumOf { it.runCount }
}

private data class MergeSkippedUi(
    val survivorId: Int,
    val reason: String?,
)

private fun parseMergeMember(raw: Any?): MergeMemberUi? {
    val map = raw.asStringMap() ?: return null
    val id = map["id"].asIntOrNull() ?: return null
    val name = map["print_name"].asNonBlankString()
        ?: map["filename"].asNonBlankString()
        ?: "#$id"
    return MergeMemberUi(
        id = id,
        name = name,
        createdAt = map["created_at"].asNonBlankString(),
        runCount = map["run_count"].asIntOrNull() ?: 0,
    )
}

private fun parseMergeGroup(map: Map<String, Any?>): MergeGroupUi? {
    val survivor = parseMergeMember(map["survivor"]) ?: return null
    val merged = map["merged"].asList().mapNotNull(::parseMergeMember)
    return MergeGroupUi(
        survivor = survivor,
        merged = merged,
        skipped = map["skipped"].asNonBlankString(),
    )
}

private fun orderMergeGroups(
    groups: List<MergeGroupUi>,
    focusIds: Set<Int>,
): List<MergeGroupUi> {
    if (focusIds.isEmpty()) return groups
    val matching = groups.filter { g -> g.allIds.any(focusIds::contains) }
    val rest = groups.filterNot { g -> g.allIds.any(focusIds::contains) }
    return matching + rest
}

private fun mergeSkipReasonLabel(reason: String?): String = when (reason?.trim()?.lowercase(Locale.US)) {
    "busy" -> "In use: printing, queued, or just printed. Try again later."
    "conflicting_files" -> "Archives carry different source/design files or videos. Keep one manually first."
    "not_a_group" -> "No longer a duplicate group."
    "failed", null, "" -> "Could not be merged."
    else -> "Could not be merged ($reason)."
}

/**
 * Server-detected duplicate archive merge dialog backed by `getMergePreview()`
 * and `merge(survivorIds)`. When [sourceArchiveId] or [initialCandidates] are
 * given, matching groups are ordered first and pre-selected.
 */
@Composable
fun ArchiveMergeDialog(
    session: Session,
    sourceArchiveId: Int? = null,
    initialCandidates: List<Int> = emptyList(),
    onMerged: (ArchiveMergeOutcome) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    val scope = rememberCoroutineScope()
    val focusIds = remember(sourceArchiveId, initialCandidates) {
        buildSet {
            sourceArchiveId?.let(::add)
            addAll(initialCandidates)
        }
    }

    var groups by remember { mutableStateOf<List<MergeGroupUi>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    var selectedSurvivors by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var isMerging by remember { mutableStateOf(false) }
    var mergeError by remember { mutableStateOf<String?>(null) }
    var confirmSnapshot by remember { mutableStateOf<Map<Int, Set<Int>>?>(null) }
    var leftOut by remember { mutableStateOf<List<MergeSkippedUi>?>(null) }
    var lastMergedCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(session, focusIds, reloadNonce) {
        isLoading = true
        loadError = null
        mergeError = null
        confirmSnapshot = null
        try {
            val raw = withContext(Dispatchers.IO) { session.archive.getMergePreview() }
            val ordered = orderMergeGroups(raw.mapNotNull(::parseMergeGroup), focusIds)
            groups = ordered
            val mergeable = ordered.filter { it.isMergeable }
            selectedSurvivors = if (focusIds.isNotEmpty()) {
                mergeable.filter { g -> g.allIds.any(focusIds::contains) }
                    .map { it.survivor.id }
                    .toSet()
            } else {
                mergeable.map { it.survivor.id }.toSet()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = archiveFormatError(e, "Failed to load duplicate groups.")
        } finally {
            isLoading = false
        }
    }

    val mergeable = remember(groups) { groups.filter { it.isMergeable } }
    val waiting = remember(groups) { groups.filterNot { it.isMergeable } }
    val namesById = remember(groups) { groups.associate { it.survivor.id to it.survivor.name } }

    ArchiveSheetDialog(
        title = "Merge duplicate archives",
        icon = Icons.AutoMirrored.Rounded.MergeType,
        dismissEnabled = !isMerging,
        onDismiss = onDismiss,
        footer = {
            val doneWithSkips = leftOut != null
            TextButton(
                onClick = onDismiss,
                enabled = !isMerging,
            ) {
                Text(if (doneWithSkips || mergeable.isEmpty()) "Close" else "Cancel")
            }
            if (!doneWithSkips && !isLoading && loadError == null && mergeable.isNotEmpty()) {
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        val snapshot = mergeable
                            .filter { it.survivor.id in selectedSurvivors }
                            .associate { it.survivor.id to it.allIds }
                        if (snapshot.isNotEmpty()) {
                            confirmSnapshot = snapshot
                        }
                    },
                    enabled = !isMerging && selectedSurvivors.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    if (isMerging) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onError,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Merging…")
                    } else {
                        Text("Merge ${pluralize(selectedSurvivors.size, "group")}")
                    }
                }
            }
        },
    ) {
        val currentLeftOut = leftOut
        when {
            isLoading -> DialogStateBox {
                LoadingState(message = "Checking duplicate archives…")
            }
            loadError != null -> DialogStateBox {
                ErrorState(
                    message = loadError.orEmpty(),
                    onRetry = { reloadNonce++ },
                )
            }
            currentLeftOut != null -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "left-out-summary") {
                        Text(
                            text = "Merged ${pluralize(lastMergedCount, "group")}. " +
                                "${pluralize(currentLeftOut.size, "group")} left out:",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    itemsIndexed(
                        items = currentLeftOut,
                        key = { index, skip -> "skip-$index-${skip.survivorId}" },
                    ) { _, skip ->
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = namesById[skip.survivorId] ?: "#${skip.survivorId}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = mergeSkipReasonLabel(skip.reason),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            groups.isEmpty() -> DialogStateBox {
                EmptyState(
                    icon = Icons.AutoMirrored.Rounded.MergeType,
                    title = "No duplicates to merge",
                    subtitle = mergeError
                        ?: "Archives sharing the same file, owner, and project will appear here when eligible.",
                )
            }
            else -> {
                val hasFocusMatch = focusIds.isEmpty() || groups.any { g -> g.allIds.any(focusIds::contains) }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "merge-intro") {
                        Text(
                            text = "The oldest archive in each group stays and absorbs every run, " +
                                "photo, video, and file from the duplicates. The duplicate entries " +
                                "are removed from the list.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (!hasFocusMatch) {
                        item(key = "merge-no-focus-match") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = if (sourceArchiveId != null) {
                                            "This archive has no detected duplicates. Other eligible groups are listed below."
                                        } else {
                                            "Selected archives are not in a detected duplicate group. Only server-matched groups can be merged."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                            }
                        }
                    }

                    if (!mergeError.isNullOrBlank()) {
                        item(key = "merge-error") {
                            Text(
                                text = mergeError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }

                    if (mergeable.size > 1) {
                        item(key = "merge-select-controls") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${selectedSurvivors.size} of ${mergeable.size} selected",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                val allSelected = selectedSurvivors.size == mergeable.size
                                TextButton(
                                    onClick = {
                                        selectedSurvivors = if (allSelected) {
                                            emptySet()
                                        } else {
                                            mergeable.map { it.survivor.id }.toSet()
                                        }
                                    },
                                    enabled = !isMerging,
                                ) {
                                    Text(if (allSelected) "Clear" else "Select all")
                                }
                            }
                        }
                    }

                    itemsIndexed(
                        items = mergeable,
                        key = { index, group -> "merge-group-$index-${group.survivor.id}" },
                    ) { _, group ->
                        val checked = group.survivor.id in selectedSurvivors
                        MergeGroupCard(
                            group = group,
                            is24Hour = is24Hour,
                            focusIds = focusIds,
                            checked = checked,
                            enabled = !isMerging,
                            onToggle = {
                                selectedSurvivors = if (checked) {
                                    selectedSurvivors - group.survivor.id
                                } else {
                                    selectedSurvivors + group.survivor.id
                                }
                            },
                        )
                    }

                    if (waiting.isNotEmpty()) {
                        item(key = "merge-waiting-header") {
                            Text(
                                text = "Left out for now (${waiting.size})",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        itemsIndexed(
                            items = waiting,
                            key = { index, group -> "merge-wait-$index-${group.survivor.id}" },
                        ) { _, group ->
                            MergeGroupCard(
                                group = group,
                                is24Hour = is24Hour,
                                focusIds = focusIds,
                                checked = null,
                                enabled = false,
                                onToggle = null,
                            )
                        }
                    }
                }
            }
        }
    }

    val pendingSnapshot = confirmSnapshot
    if (pendingSnapshot != null && pendingSnapshot.isNotEmpty()) {
        val count = pendingSnapshot.size
        ConfirmDialog(
            title = "Merge ${pluralize(count, "group")}?",
            body = "The oldest archive in each selected group will keep all runs, photos, and " +
                "files, and the duplicate entries will be removed. This cannot be undone in the app." +
                "\n\nNote: Printbuddy resolves each group's duplicates on the server when the merge runs.",
            confirmLabel = "Merge",
            destructive = true,
            onDismiss = { confirmSnapshot = null },
            onConfirm = {
                confirmSnapshot = null
                if (isMerging) return@ConfirmDialog
                val snapshot = pendingSnapshot
                val ids = snapshot.keys.toList()
                scope.launch {
                    isMerging = true
                    mergeError = null
                    var totalMerged = 0
                    val absorbed = LinkedHashSet<Int>()
                    val skipped = ArrayList<MergeSkippedUi>()
                    try {
                        val latestRaw = withContext(Dispatchers.IO) {
                            session.archive.getMergePreview()
                        }
                        val latestOrdered = orderMergeGroups(
                            latestRaw.mapNotNull(::parseMergeGroup),
                            focusIds,
                        )
                        val latestMergeable = latestOrdered.filter { it.isMergeable }
                        val latestBySurvivor = latestMergeable.groupBy { it.survivor.id }
                        val membershipChanged = snapshot.any { (survivorId, expectedMembers) ->
                            latestBySurvivor[survivorId]?.singleOrNull()?.allIds != expectedMembers
                        }
                        if (membershipChanged) {
                            groups = latestOrdered
                            selectedSurvivors = snapshot.keys.intersect(latestBySurvivor.keys)
                            mergeError = when {
                                latestOrdered.isEmpty() ->
                                    "Duplicate groups changed and there are no remaining groups to merge."
                                latestMergeable.isEmpty() ->
                                    "Duplicate groups changed and none are currently eligible to merge. " +
                                        "Review the updated list below."
                                else ->
                                    "Duplicate groups changed since this preview was loaded. " +
                                        "Review the updated merge groups and confirm again."
                            }
                            isMerging = false
                            return@launch
                        }
                        for (batch in ids.chunked(MERGE_BATCH_LIMIT)) {
                            val response = withContext(Dispatchers.IO) {
                                session.archive.merge(batch)
                            }
                            response["merged"].asList().forEach { entry ->
                                val m = entry.asStringMap() ?: return@forEach
                                totalMerged++
                                absorbed.addAll(m["merged_ids"].asIntList())
                            }
                            response["skipped"].asList().forEach { entry ->
                                val m = entry.asStringMap() ?: return@forEach
                                val sid = m["survivor_id"].asIntOrNull() ?: return@forEach
                                skipped.add(MergeSkippedUi(sid, m["reason"].asNonBlankString()))
                            }
                        }
                        val outcome = ArchiveMergeOutcome(
                            mergedGroupCount = totalMerged,
                            skippedGroupCount = skipped.size,
                            absorbedArchiveIds = absorbed,
                        )
                        onMerged(outcome)
                        if (skipped.isEmpty()) {
                            onDismiss()
                        } else {
                            lastMergedCount = totalMerged
                            leftOut = skipped
                            isMerging = false
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (totalMerged > 0) {
                            onMerged(
                                ArchiveMergeOutcome(
                                    mergedGroupCount = totalMerged,
                                    skippedGroupCount = skipped.size,
                                    absorbedArchiveIds = absorbed,
                                ),
                            )
                        }
                        mergeError = archiveFormatError(e, "Failed to merge duplicate archives.")
                        isMerging = false
                    }
                }
            },
        )
    }
}

@Composable
private fun MergeGroupCard(
    group: MergeGroupUi,
    is24Hour: Boolean,
    focusIds: Set<Int>,
    checked: Boolean?,
    enabled: Boolean,
    onToggle: (() -> Unit)?,
) {
    val isHighlighted = group.allIds.any(focusIds::contains)
    val borderColor = when {
        checked == true -> MaterialTheme.colorScheme.primary
        isHighlighted -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    OutlinedCard(
        onClick = { onToggle?.invoke() },
        enabled = enabled && onToggle != null,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(if (checked == true) 1.5.dp else 1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (checked != null) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = null,
                    enabled = enabled,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = group.survivor.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isHighlighted && focusIds.isNotEmpty()) {
                        SmallPillTag(
                            label = "Selected",
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
                val summary = buildList {
                    add(pluralize(1 + group.merged.size, "archive"))
                    if (group.totalRuns > 0) add(pluralize(group.totalRuns, "run"))
                }.joinToString(" · ")
                Text(
                    text = summary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!group.isMergeable) {
                    Text(
                        text = mergeSkipReasonLabel(group.skipped),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Text(
                    text = "Stays: ${formatMergeMemberLine(group.survivor, is24Hour)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                group.merged.forEach { member ->
                    Text(
                        text = "+ ${formatMergeMemberLine(member, is24Hour)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun formatMergeMemberLine(member: MergeMemberUi, is24Hour: Boolean): String = buildList {
    add(member.name)
    archiveFormatTimestamp(member.createdAt, is24Hour)?.let(::add)
    if (member.runCount > 0) add(pluralize(member.runCount, "run"))
}.joinToString(" · ")

private data class PrinterMediaFileUi(
    val name: String,
    val path: String,
    val size: Long,
    val isTimelapse: Boolean,
    val recordedAtMs: Long?,
    val safeApiThumbnailPath: String?,
)

private data class ParsedPrinterMedia(
    val localTimelapseName: String?,
    val localTimelapseSize: Long,
    val remoteFiles: List<PrinterMediaFileUi>,
    val warningMessages: List<String>,
)

private fun parsePrinterMedia(map: Map<String, Any?>): ParsedPrinterMedia {
    val localMap = map["local_timelapse"].asStringMap()
    val localName = localMap?.get("name").asNonBlankString()
    val localSize = localMap?.get("size").asLongOrNull()?.coerceAtLeast(0L) ?: 0L

    val remote = map["remote_files"].asList().mapNotNull { entry ->
        val m = entry.asStringMap() ?: return@mapNotNull null
        val path = m["path"].asNonBlankString() ?: return@mapNotNull null
        val name = m["name"].asNonBlankString() ?: path.substringAfterLast('/').ifBlank { path }
        val kind = m["kind"].asNonBlankString()?.lowercase(Locale.US)
        val rawThumb = m["thumbnail_url"].asNonBlankString()
            ?: m["preview_url"].asNonBlankString()
            ?: m["thumbnail_path"].asNonBlankString()
        val safeThumb = rawThumb?.takeIf { it.startsWith("/api/") && !it.startsWith("//") }
        PrinterMediaFileUi(
            name = name,
            path = path,
            size = m["size"].asLongOrNull()?.coerceAtLeast(0L) ?: 0L,
            isTimelapse = kind == "timelapse",
            recordedAtMs = parseFlexibleTimestampMs(m["mtime"]),
            safeApiThumbnailPath = safeThumb,
        )
    }

    val warnings = map["warnings"].asStringList().mapNotNull { slug ->
        when (slug.trim().lowercase(Locale.US)) {
            "printer_files_forbidden" -> "No permission to inspect the printer's files."
            "printer_missing" -> "This archive's printer is no longer configured."
            "timelapse_unavailable" -> "Timelapses: no response from the printer."
            "ipcam_unavailable" -> "Camera clips: no response from the printer."
            else -> null
        }
    }.distinct()

    return ParsedPrinterMedia(
        localTimelapseName = localName,
        localTimelapseSize = localSize,
        remoteFiles = remote,
        warningMessages = warnings,
    )
}

private fun parseFlexibleTimestampMs(raw: Any?): Long? = when (raw) {
    is Number -> {
        val v = raw.toDouble()
        if (!v.isFinite() || v <= 0.0) null
        else if (v > 10_000_000_000.0) v.roundToLong() else (v * 1000.0).roundToLong()
    }
    is String -> {
        val trimmed = raw.trim().takeIf { it.isNotEmpty() } ?: return null
        val asNum = trimmed.toDoubleOrNull()
        if (asNum != null && asNum.isFinite() && asNum > 0.0) {
            if (asNum > 10_000_000_000.0) asNum.roundToLong() else (asNum * 1000.0).roundToLong()
        } else {
            DateTimeUtils.parseUtcEpochMillis(trimmed)
        }
    }
    else -> null
}

private fun formatCalendarDay(epochMs: Long, offsetDays: Int = 0): String {
    val tz = TimeZone.getDefault()
    val cal = GregorianCalendar(tz, Locale.US).apply {
        timeInMillis = epochMs
        if (offsetDays != 0) add(Calendar.DAY_OF_MONTH, offsetDays)
    }
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = tz
    }.format(Date(cal.timeInMillis))
}

/**
 * Tabbed dialog displaying an archive's runs (`getRuns`), prints in a date range
 * (`getPrintsBetween`), and server/printer recordings (`getPrinterMedia`).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ArchiveRunsAndMediaDialog(
    session: Session,
    archive: ArchiveItem,
    onDismiss: () -> Unit,
    currency: String? = null,
    onOpenRunTimelapse: ((Int) -> Unit)? = null,
) {
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    var selectedTab by remember(archive.id) { mutableIntStateOf(TAB_RUNS) }

    // Runs tab state
    var runsResponse by remember(archive.id) { mutableStateOf<ArchiveRunsResponse?>(null) }
    var runsLoading by remember(archive.id) { mutableStateOf(true) }
    var runsError by remember(archive.id) { mutableStateOf<String?>(null) }
    var runsUnsupported by remember(archive.id) { mutableStateOf(false) }
    var runsReloadNonce by remember(archive.id) { mutableIntStateOf(0) }

    // Prints-between tab state (lazy-loaded)
    val anchorMs = remember(archive.completedAt, archive.createdAt) {
        DateTimeUtils.parseUtcEpochMillis(archive.completedAt ?: archive.createdAt)
            ?: System.currentTimeMillis()
    }
    var fromText by remember(archive.id) { mutableStateOf(formatCalendarDay(anchorMs, -3)) }
    var toText by remember(archive.id) { mutableStateOf(formatCalendarDay(anchorMs, 3)) }
    var appliedFrom by remember(archive.id) { mutableStateOf(formatCalendarDay(anchorMs, -3)) }
    var appliedTo by remember(archive.id) { mutableStateOf(formatCalendarDay(anchorMs, 3)) }
    var filterThisPrinter by remember(archive.id) { mutableStateOf(archive.printerId != null) }
    var printsLoadedOnce by remember(archive.id) { mutableStateOf(false) }
    var printsLoading by remember(archive.id) { mutableStateOf(false) }
    var printsError by remember(archive.id) { mutableStateOf<String?>(null) }
    var printsItems by remember(archive.id) { mutableStateOf<List<ArchiveRun>?>(null) }
    var printsReloadNonce by remember(archive.id) { mutableIntStateOf(0) }
    var lastLoadedPrintsKey by remember(archive.id) { mutableStateOf<String?>(null) }

    // Printer-media tab state (lazy-loaded; 60s FTP scan)
    var mediaLoadedOnce by remember(archive.id) { mutableStateOf(false) }
    var mediaLoading by remember(archive.id) { mutableStateOf(false) }
    var mediaError by remember(archive.id) { mutableStateOf<String?>(null) }
    var mediaUnsupported by remember(archive.id) { mutableStateOf(false) }
    var parsedMedia by remember(archive.id) { mutableStateOf<ParsedPrinterMedia?>(null) }
    var mediaReloadNonce by remember(archive.id) { mutableIntStateOf(0) }
    var lastLoadedMediaNonce by remember(archive.id) { mutableIntStateOf(-1) }

    LaunchedEffect(session, archive.id, runsReloadNonce) {
        runsLoading = true
        runsError = null
        runsUnsupported = false
        try {
            runsResponse = withContext(Dispatchers.IO) { session.archive.getRuns(archive.id) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.isRouteAbsent) {
                runsUnsupported = true
            } else {
                runsError = archiveFormatError(e, "Failed to load archive runs.")
            }
        } catch (e: Exception) {
            runsError = archiveFormatError(e, "Failed to load archive runs.")
        } finally {
            runsLoading = false
        }
    }

    LaunchedEffect(
        session,
        archive.id,
        selectedTab,
        appliedFrom,
        appliedTo,
        filterThisPrinter,
        printsReloadNonce,
    ) {
        if (selectedTab != TAB_PRINTS_BETWEEN) return@LaunchedEffect
        val requestKey = "$appliedFrom|$appliedTo|$filterThisPrinter|$printsReloadNonce"
        if (lastLoadedPrintsKey == requestKey) return@LaunchedEffect
        printsLoading = true
        printsError = null
        try {
            val result = withContext(Dispatchers.IO) {
                session.archive.getPrintsBetween(
                    dateFrom = appliedFrom,
                    dateTo = appliedTo,
                    printerId = if (filterThisPrinter) archive.printerId else null,
                )
            }
            printsItems = result
            printsLoadedOnce = true
            lastLoadedPrintsKey = requestKey
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            printsError = archiveFormatError(e, "Failed to load prints.")
        } finally {
            printsLoading = false
        }
    }

    LaunchedEffect(session, archive.id, selectedTab, mediaReloadNonce) {
        if (selectedTab != TAB_PRINTER_MEDIA || lastLoadedMediaNonce == mediaReloadNonce) {
            return@LaunchedEffect
        }
        mediaLoading = true
        mediaError = null
        mediaUnsupported = false
        try {
            val raw = withContext(Dispatchers.IO) { session.archive.getPrinterMedia(archive.id) }
            if (raw == null) {
                mediaUnsupported = true
                parsedMedia = null
            } else {
                parsedMedia = parsePrinterMedia(raw)
            }
            mediaLoadedOnce = true
            lastLoadedMediaNonce = mediaReloadNonce
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mediaError = archiveFormatError(e, "Failed to scan printer media.")
        } finally {
            mediaLoading = false
        }
    }

    ArchiveSheetDialog(
        title = "Runs & media",
        subtitle = archive.displayName,
        icon = Icons.Rounded.History,
        onDismiss = onDismiss,
        topContent = {
            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color.Transparent,
            ) {
                Tab(
                    selected = selectedTab == TAB_RUNS,
                    onClick = { selectedTab = TAB_RUNS },
                    text = { Text("Runs", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
                Tab(
                    selected = selectedTab == TAB_PRINTS_BETWEEN,
                    onClick = { selectedTab = TAB_PRINTS_BETWEEN },
                    text = { Text("Prints", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
                Tab(
                    selected = selectedTab == TAB_PRINTER_MEDIA,
                    onClick = { selectedTab = TAB_PRINTER_MEDIA },
                    text = { Text("Media", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        },
        footer = {
            val canRefresh = when (selectedTab) {
                TAB_RUNS -> !runsLoading
                TAB_PRINTS_BETWEEN -> !printsLoading
                else -> !mediaLoading
            }
            TextButton(
                onClick = {
                    when (selectedTab) {
                        TAB_RUNS -> runsReloadNonce++
                        TAB_PRINTS_BETWEEN -> {
                            val fromMs = DateTimeUtils.parseCalendarDateMillis(fromText)
                            val toMs = DateTimeUtils.parseCalendarDateMillis(toText)
                            if (fromMs != null && toMs != null && fromMs <= toMs) {
                                appliedFrom = fromText.trim()
                                appliedTo = toText.trim()
                                printsReloadNonce++
                            }
                        }
                        TAB_PRINTER_MEDIA -> mediaReloadNonce++
                    }
                },
                enabled = canRefresh,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(if (selectedTab == TAB_PRINTER_MEDIA) "Rescan" else "Refresh")
            }
            Spacer(modifier = Modifier.weight(1f))
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    ) {
        when (selectedTab) {
            TAB_RUNS -> when {
                runsLoading -> DialogStateBox { LoadingState(message = "Loading runs…") }
                runsUnsupported -> DialogStateBox {
                    EmptyState(
                        icon = Icons.Rounded.History,
                        title = "Runs unavailable",
                        subtitle = "This server does not support per-run archive history.",
                    )
                }
                runsError != null -> DialogStateBox {
                    ErrorState(
                        message = runsError.orEmpty(),
                        onRetry = { runsReloadNonce++ },
                    )
                }
                runsResponse?.items.isNullOrEmpty() -> DialogStateBox {
                    EmptyState(
                        icon = Icons.Rounded.History,
                        title = "No runs recorded",
                        subtitle = "Individual print runs for this archive will appear here.",
                    )
                }
                else -> {
                    val data = runsResponse ?: return@ArchiveSheetDialog
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item(key = "runs-count") {
                            Text(
                                text = pluralize(data.total.coerceAtLeast(data.items.size), "run"),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        itemsIndexed(
                            items = data.items,
                            key = { index, run -> "run-$index-${run.id}" },
                        ) { _, run ->
                            ArchiveRunCard(
                                session = session,
                                run = run,
                                fallbackArchiveId = archive.id,
                                showTitle = false,
                                isCurrentArchive = false,
                                currency = currency,
                                is24Hour = is24Hour,
                                onOpenTimelapse = if (!run.timelapsePath.isNullOrBlank() && onOpenRunTimelapse != null) {
                                    { onOpenRunTimelapse(run.id) }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }
            }

            TAB_PRINTS_BETWEEN -> {
                val fromMs = DateTimeUtils.parseCalendarDateMillis(fromText)
                val toMs = DateTimeUtils.parseCalendarDateMillis(toText)
                val rangeValid = fromMs != null && toMs != null && fromMs <= toMs

                fun applyRange(from: String, to: String) {
                    fromText = from
                    toText = to
                    appliedFrom = from
                    appliedTo = to
                    printsReloadNonce++
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val sameDay = remember(anchorMs) { formatCalendarDay(anchorMs) }
                        val f3 = remember(anchorMs) { formatCalendarDay(anchorMs, -3) }
                        val t3 = remember(anchorMs) { formatCalendarDay(anchorMs, 3) }
                        val f7 = remember(anchorMs) { formatCalendarDay(anchorMs, -7) }
                        val t7 = remember(anchorMs) { formatCalendarDay(anchorMs, 7) }
                        val (today, last30) = remember {
                            val now = System.currentTimeMillis()
                            formatCalendarDay(now) to formatCalendarDay(now, -29)
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            FilterChip(
                                selected = appliedFrom == sameDay && appliedTo == sameDay,
                                onClick = { applyRange(sameDay, sameDay) },
                                label = { Text("Same day") },
                            )
                            FilterChip(
                                selected = appliedFrom == f3 && appliedTo == t3,
                                onClick = { applyRange(f3, t3) },
                                label = { Text("±3d") },
                            )
                            FilterChip(
                                selected = appliedFrom == f7 && appliedTo == t7,
                                onClick = { applyRange(f7, t7) },
                                label = { Text("±7d") },
                            )
                            FilterChip(
                                selected = appliedFrom == last30 && appliedTo == today,
                                onClick = { applyRange(last30, today) },
                                label = { Text("Last 30d") },
                            )
                            if (archive.printerId != null) {
                                FilterChip(
                                    selected = filterThisPrinter,
                                    onClick = { filterThisPrinter = !filterThisPrinter },
                                    label = { Text("This printer") },
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = fromText,
                                onValueChange = { fromText = it.take(10) },
                                label = { Text("From") },
                                placeholder = { Text("YYYY-MM-DD") },
                                isError = fromMs == null,
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = toText,
                                onValueChange = { toText = it.take(10) },
                                label = { Text("To") },
                                placeholder = { Text("YYYY-MM-DD") },
                                isError = toMs == null || (fromMs != null && toMs < fromMs),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            FilledTonalButton(
                                onClick = { applyRange(fromText.trim(), toText.trim()) },
                                enabled = rangeValid && !printsLoading,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Text("Go")
                            }
                        }
                        if (!rangeValid) {
                            Text(
                                text = "Use YYYY-MM-DD with From on or before To.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }

                    HorizontalDivider()

                    val rows = printsItems
                    when {
                        printsLoading || (!printsLoadedOnce && printsError == null) -> DialogStateBox(
                            modifier = Modifier.weight(1f, fill = false),
                        ) { LoadingState(message = "Loading prints…") }
                        printsError != null -> DialogStateBox(
                            modifier = Modifier.weight(1f, fill = false),
                        ) {
                            ErrorState(
                                message = printsError.orEmpty(),
                                onRetry = { printsReloadNonce++ },
                            )
                        }
                        rows == null -> DialogStateBox(
                            modifier = Modifier.weight(1f, fill = false),
                        ) {
                            EmptyState(
                                icon = Icons.Rounded.Event,
                                title = "Not supported",
                                subtitle = "Print history by date range is unavailable on this server.",
                            )
                        }
                        rows.isEmpty() -> DialogStateBox(
                            modifier = Modifier.weight(1f, fill = false),
                        ) {
                            EmptyState(
                                icon = Icons.Rounded.SearchOff,
                                title = "No prints found",
                                subtitle = "No prints recorded between $appliedFrom and $appliedTo.",
                            )
                        }
                        else -> LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .heightIn(max = 300.dp),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            item(key = "prints-count") {
                                Text(
                                    text = "${pluralize(rows.size, "print")} ($appliedFrom – $appliedTo)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            itemsIndexed(
                                items = rows,
                                key = { index, run -> "print-$index-${run.id}" },
                            ) { _, run ->
                                ArchiveRunCard(
                                    session = session,
                                    run = run,
                                    fallbackArchiveId = run.archiveId,
                                    showTitle = true,
                                    isCurrentArchive = run.archiveId == archive.id,
                                    currency = currency,
                                    is24Hour = is24Hour,
                                    onOpenTimelapse = null,
                                )
                            }
                        }
                    }
                }
            }

            TAB_PRINTER_MEDIA -> when {
                mediaLoading || (!mediaLoadedOnce && mediaError == null) -> DialogStateBox {
                    LoadingState(message = "Scanning printer storage…\nThis may take up to a minute.")
                }
                mediaError != null -> DialogStateBox {
                    ErrorState(
                        message = mediaError.orEmpty(),
                        onRetry = { mediaReloadNonce++ },
                    )
                }
                mediaUnsupported && archive.photos.isEmpty() -> DialogStateBox {
                    EmptyState(
                        icon = Icons.Rounded.PermMedia,
                        title = "Printer media unavailable",
                        subtitle = "This server does not support scanning printer storage for this archive.",
                    )
                }
                else -> {
                    val media = parsedMedia
                    val hasLocalTimelapse = media?.localTimelapseName != null
                    val hasRemote = !media?.remoteFiles.isNullOrEmpty()
                    val hasWarnings = !media?.warningMessages.isNullOrEmpty()
                    val hasPhotos = archive.photos.isNotEmpty()
                    if (!hasLocalTimelapse && !hasRemote && !hasWarnings && !hasPhotos && !mediaUnsupported) {
                        DialogStateBox {
                            EmptyState(
                                icon = Icons.Rounded.PermMedia,
                                title = "No media found",
                                subtitle = "No recordings were found on the server or printer.",
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 420.dp),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (mediaUnsupported) {
                                item(key = "media-unsupported-note") {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    ) {
                                        Text(
                                            text = "Printer storage scanning is unavailable on this server.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(12.dp),
                                        )
                                    }
                                }
                            }

                            if (hasLocalTimelapse || hasPhotos) {
                                item(key = "media-server-header") {
                                    Text(
                                        text = "On server",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (media != null && hasLocalTimelapse) {
                                    item(key = "media-local-tl") {
                                        val tlName = media.localTimelapseName.orEmpty()
                                        val tlSize = media.localTimelapseSize
                                        OutlinedCard(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(12.dp),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Movie,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = tlName,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    val meta = buildList {
                                                        add("Timelapse")
                                                        if (tlSize > 0L) add(archiveFormatBytes(tlSize))
                                                    }.joinToString(" · ")
                                                    Text(
                                                        text = meta,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                if (hasPhotos) {
                                    item(key = "media-server-photos") {
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PhotoLibrary,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                                Text(
                                                    text = pluralize(archive.photos.size, "photo"),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            LazyRow(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                itemsIndexed(
                                                    items = archive.photos,
                                                    key = { index, filename -> "server-photo-$index-$filename" },
                                                ) { _, filename ->
                                                    val url = remember(session, archive.id, filename) {
                                                        session.archive.photoUrl(archive.id, filename)
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .size(72.dp)
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(MaterialTheme.colorScheme.surfaceContainerLow),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        AsyncImage(
                                                            model = url,
                                                            contentDescription = filename,
                                                            imageLoader = session.imageLoader,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize(),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (media != null && hasWarnings) {
                                items(
                                    items = media.warningMessages,
                                    key = { "media-warn-$it" },
                                ) { warningText ->
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp),
                                        color = ARCHIVE_COLOR_WARNING.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, ARCHIVE_COLOR_WARNING.copy(alpha = 0.4f)),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.WarningAmber,
                                                contentDescription = null,
                                                tint = ARCHIVE_COLOR_WARNING,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Text(
                                                text = warningText,
                                                style = MaterialTheme.typography.bodySmall,
                                            )
                                        }
                                    }
                                }
                            }

                            if (media != null) {
                                item(key = "media-printer-header") {
                                    Text(
                                        text = if (media.remoteFiles.isEmpty()) {
                                            "On printer"
                                        } else {
                                            "On printer (${media.remoteFiles.size})"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (media.remoteFiles.isEmpty()) {
                                    item(key = "media-printer-empty") {
                                        Text(
                                            text = "No matching recordings found on the printer.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                } else {
                                    itemsIndexed(
                                        items = media.remoteFiles,
                                        key = { index, file -> "remote-$index-${file.path}" },
                                    ) { _, file ->
                                        RemoteMediaCard(
                                            session = session,
                                            file = file,
                                            is24Hour = is24Hour,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteMediaCard(
    session: Session,
    file: PrinterMediaFileUi,
    is24Hour: Boolean,
) {
    val thumbUrl = remember(session, file.safeApiThumbnailPath) {
        file.safeApiThumbnailPath?.let(session.api::mediaUrl)?.takeIf { it.isNotBlank() }
    }
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (file.isTimelapse) Icons.Rounded.Movie else Icons.Rounded.Videocam,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
                if (thumbUrl != null) {
                    AsyncImage(
                        model = thumbUrl,
                        contentDescription = file.name,
                        imageLoader = session.imageLoader,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = buildList {
                    add(if (file.isTimelapse) "Timelapse" else "Camera")
                    if (file.size > 0L) add(archiveFormatBytes(file.size))
                    file.recordedAtMs?.let { add(DateTimeUtils.formatShortDateTime(it, is24Hour)) }
                }.joinToString(" · ")
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (file.path != file.name) {
                    Text(
                        text = file.path,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArchiveRunCard(
    session: Session,
    run: ArchiveRun,
    fallbackArchiveId: Int?,
    showTitle: Boolean,
    isCurrentArchive: Boolean,
    currency: String?,
    is24Hour: Boolean,
    onOpenTimelapse: (() -> Unit)?,
) {
    val colorScheme = MaterialTheme.colorScheme
    val thumbUrl = remember(session, showTitle, run.archiveId, run.thumbnailPath) {
        val aid = run.archiveId
        if (showTitle && aid != null && !run.thumbnailPath.isNullOrBlank()) {
            session.archive.thumbnailUrl(aid)
        } else {
            null
        }
    }
    val swatches = remember(run.filamentColor) {
        run.filamentColor.orEmpty()
            .split(',')
            .map { it.trim() }
            .filter { parseFilamentColor(it) != null }
            .take(4)
    }
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = if (isCurrentArchive) 1.5.dp else 1.dp,
            color = if (isCurrentArchive) colorScheme.primary else colorScheme.outlineVariant,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (showTitle) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colorScheme.surfaceContainerLow),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Print,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(20.dp),
                    )
                    if (!thumbUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = thumbUrl,
                            contentDescription = run.printName,
                            imageLoader = session.imageLoader,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (showTitle) {
                    Text(
                        text = run.printName ?: "Archive #${run.archiveId ?: run.id}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    StatusChip(
                        label = archiveStatusLabel(run.status),
                        color = archiveStatusColor(run.status, colorScheme),
                    )
                    run.userVerdict?.takeIf { it.isNotBlank() }?.let { verdict ->
                        VerdictBadge(verdict = verdict)
                    }
                    run.plateId?.let { plate ->
                        SmallPillTag(label = "Plate $plate")
                    }
                    if (isCurrentArchive) {
                        SmallPillTag(
                            label = "This archive",
                            containerColor = colorScheme.primaryContainer,
                            contentColor = colorScheme.onPrimaryContainer,
                        )
                    }
                }
                val timestamp = archiveFormatTimestamp(
                    run.completedAt ?: run.startedAt ?: run.createdAt,
                    is24Hour,
                )
                val meta = buildList {
                    timestamp?.let(::add)
                    run.printerName?.takeIf { it.isNotBlank() }?.let(::add)
                    run.durationSeconds?.takeIf { it > 0 }?.let {
                        add(DateTimeUtils.formatDurationSeconds(it.toLong()))
                    }
                    run.filamentType?.takeIf { it.isNotBlank() }?.let(::add)
                    run.filamentUsedGrams?.takeIf { it > 0.0 }?.let { add(archiveFormatGrams(it)) }
                    run.cost?.takeIf { it > 0.0 }?.let { cost ->
                        val formatted = String.format(Locale.US, "%.2f", cost)
                        add(if (currency.isNullOrBlank()) formatted else "$currency $formatted")
                    }
                }.joinToString(" · ")
                if (meta.isNotEmpty() || swatches.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (swatches.isNotEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                swatches.forEach { FilamentSwatch(hex = it, size = 11.dp) }
                            }
                        }
                        if (meta.isNotEmpty()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                run.failureReason?.takeIf { it.isNotBlank() }?.let { reason ->
                    Text(
                        text = reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.error,
                    )
                }
                run.notes?.takeIf { it.isNotBlank() }?.let { note ->
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val photoArchiveId = run.archiveId ?: fallbackArchiveId
                if (run.photos.isNotEmpty() && photoArchiveId != null) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        itemsIndexed(
                            items = run.photos,
                            key = { index, filename -> "run-${run.id}-photo-$index-$filename" },
                        ) { _, filename ->
                            val url = remember(session, photoArchiveId, filename) {
                                session.archive.photoUrl(photoArchiveId, filename)
                            }
                            AsyncImage(
                                model = url,
                                contentDescription = filename,
                                imageLoader = session.imageLoader,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(colorScheme.surfaceContainerLow),
                            )
                        }
                    }
                }
                if (onOpenTimelapse != null) {
                    TextButton(
                        onClick = onOpenTimelapse,
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Movie,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Open run timelapse")
                    }
                } else if (!run.timelapsePath.isNullOrBlank()) {
                    Text(
                        text = "Has timelapse",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private data class TimelapseFrameUi(
    val bitmap: ImageBitmap,
    val timestampSeconds: Double?,
)

private fun decodeTimelapseThumbnail(encoded: String): ImageBitmap? {
    val clean = encoded.substringAfter("base64,", encoded).trim()
    if (clean.isEmpty()) return null
    val bytes = clean.decodeBase64()?.toByteArray() ?: return null
    if (bytes.isEmpty()) return null
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return null
        var sample = 1
        while ((w / (sample * 2)) >= TIMELAPSE_THUMB_MAX_PX &&
            (h / (sample * 2)) >= TIMELAPSE_THUMB_MAX_PX
        ) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
    } catch (_: Exception) {
        null
    }
}

private fun formatTimelapseClock(seconds: Double): String {
    if (!seconds.isFinite() || seconds < 0.0) return "0:00"
    val totalTenths = (seconds * 10.0).roundToLong()
    val totalSeconds = totalTenths / 10L
    val tenths = (totalTenths % 10L).toInt()
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val secs = totalSeconds % 60L
    return when {
        hours > 0L -> String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
        totalSeconds < 60L && tenths != 0 -> String.format(Locale.US, "0:%02d.%d", secs, tenths)
        else -> String.format(Locale.US, "%d:%02d", minutes, secs)
    }
}

private fun formatCompactDecimal(value: Double): String {
    if (!value.isFinite()) return "—"
    if (floor(value) == value) return value.roundToInt().toString()
    return String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
}

private fun roundHundredths(value: Double): Double = (value * 100.0).roundToLong() / 100.0

private fun parseOptionalDecimal(raw: String): Double? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val normalized = if ('.' !in trimmed) trimmed.replace(',', '.') else trimmed
    return normalized.toDoubleOrNull()?.takeIf { it.isFinite() }
}

private fun resolveAudioMeta(context: Context, uri: Uri): Pair<String, Long?> {
    var name: String? = null
    var size: Long? = null
    try {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                    name = cursor.getString(nameIdx)?.trim()?.takeIf { it.isNotEmpty() }
                }
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    val raw = cursor.getLong(sizeIdx)
                    if (raw >= 0L) size = raw
                }
            }
        }
    } catch (_: Exception) {
        // Fall back to URI segment when the provider omits OpenableColumns.
    }
    val resolvedName = name
        ?: uri.lastPathSegment?.substringAfterLast('/')?.trim()?.takeIf { it.isNotEmpty() }
        ?: "audio"
    return resolvedName to size
}

private sealed interface TimelapsePollOutcome {
    data class Completed(val message: String) : TimelapsePollOutcome
    data class Failed(val message: String) : TimelapsePollOutcome
    data class Unknown(val message: String) : TimelapsePollOutcome
}

private fun formatTimelapseProgressMessage(payload: Map<String, Any?>): String {
    // Printbuddy's TimelapseJobResponse reports `progress` as a 0.0..1.0 share.
    val rawProgress = payload["progress"].asDoubleOrNull()
    val rawPercent = (payload["progress_percent"] ?: payload["percent"]).asDoubleOrNull()
    val percent = when {
        rawProgress != null && rawProgress in 0.0..1.0 -> (rawProgress * 100.0).roundToInt()
        rawProgress != null && rawProgress > 1.0 && rawProgress <= 100.0 -> rawProgress.roundToInt()
        rawPercent != null && rawPercent in 0.0..100.0 -> rawPercent.roundToInt()
        else -> null
    }
    val detail = payload["message"].asNonBlankString()
        ?: payload["stage"].asNonBlankString()
        ?: payload["step"].asNonBlankString()
    val headline = if (percent != null) {
        "Processing timelapse… $percent%"
    } else {
        "Processing timelapse…"
    }
    val subline = detail ?: "The server is re-encoding the video; this may take a few minutes."
    return "$headline\n$subline"
}

private fun extractTimelapseSuccessMessage(payload: Map<String, Any?>): String {
    val result = payload["result"].asStringMap()
    return payload["message"].asNonBlankString()
        ?: result?.get("message").asNonBlankString()
        ?: payload["output_filename"].asNonBlankString()?.let { "Saved timelapse as $it." }
        ?: result?.get("output_filename").asNonBlankString()?.let { "Saved timelapse as $it." }
        ?: "Timelapse processed."
}

private fun extractTimelapseErrorMessage(payload: Map<String, Any?>, fallback: String): String {
    val result = payload["result"].asStringMap()
    return payload["error"].asNonBlankString()
        ?: result?.get("error").asNonBlankString()
        ?: payload["message"].asNonBlankString()
        ?: result?.get("message").asNonBlankString()
        ?: payload["detail"].asNonBlankString()
        ?: result?.get("detail").asNonBlankString()
        ?: fallback
}

private fun isTransientTimelapsePollError(error: Exception): Boolean {
    if (error !is ApiException) return false
    if (error.isRouteAbsent || error.isAuthError || error.isEdgeAccessError) return false
    val status = error.statusCode
    return when (error.code) {
        ApiErrorCode.NETWORK,
        ApiErrorCode.TOO_MANY_ATTEMPTS,
        -> true
        ApiErrorCode.BAD_RESPONSE -> status == null || status in 500..599
        else -> false
    }
}

private suspend fun pollTimelapseJob(
    session: Session,
    archiveId: Int,
    initialResponse: Map<String, Any?>,
    initialDelayMs: Long = TIMELAPSE_POLL_INTERVAL_MS,
    onStatusMessage: (String) -> Unit,
): TimelapsePollOutcome {
    if (initialResponse.isNotEmpty()) {
        onStatusMessage(formatTimelapseProgressMessage(initialResponse))
    }
    val deadlineMs = SystemClock.elapsedRealtime() + TIMELAPSE_POLL_MAX_WAIT_MS
    var consecutiveErrors = 0
    var firstPoll = true
    while (true) {
        if (SystemClock.elapsedRealtime() >= deadlineMs) {
            return TimelapsePollOutcome.Unknown(
                "Timelapse processing is still running on the server after 10 minutes. " +
                    "Check status or close and refresh the archive before starting another edit.",
            )
        }
        val waitMs = if (firstPoll) initialDelayMs else TIMELAPSE_POLL_INTERVAL_MS
        firstPoll = false
        if (waitMs > 0L) delay(waitMs)
        val job = try {
            withContext(Dispatchers.IO) {
                session.archive.getTimelapseJob(archiveId)
            }.also { consecutiveErrors = 0 }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isTransientTimelapsePollError(e) &&
                consecutiveErrors < TIMELAPSE_POLL_MAX_TRANSIENT_ERRORS
            ) {
                consecutiveErrors++
                continue
            }
            val msg = if (e is ApiException && e.isRouteAbsent) {
                "Timelapse job status is unavailable on this server. " +
                    "Close and refresh the archive to verify whether the accepted edit finished before trying again."
            } else {
                archiveFormatError(
                    e,
                    "Lost contact while checking timelapse job status. Check status before starting another edit.",
                )
            }
            return TimelapsePollOutcome.Unknown(msg)
        }
        val status = job["status"].asNonBlankString()?.lowercase(Locale.US)
            ?: return TimelapsePollOutcome.Unknown(
                extractTimelapseErrorMessage(
                    job,
                    "Timelapse job returned an unexpected status. Check status or refresh the archive.",
                ),
            )
        when (status) {
            in TIMELAPSE_JOB_ACTIVE_STATUSES -> {
                onStatusMessage(formatTimelapseProgressMessage(job))
            }
            in TIMELAPSE_JOB_SUCCESS_STATUSES -> {
                return TimelapsePollOutcome.Completed(extractTimelapseSuccessMessage(job))
            }
            "cancelled", "canceled" -> {
                return TimelapsePollOutcome.Failed(
                    extractTimelapseErrorMessage(job, "Timelapse processing was cancelled."),
                )
            }
            in TIMELAPSE_JOB_FAILED_STATUSES -> {
                return TimelapsePollOutcome.Failed(
                    extractTimelapseErrorMessage(job, "Timelapse processing failed."),
                )
            }
            in TIMELAPSE_JOB_IDLE_STATUSES -> {
                return TimelapsePollOutcome.Unknown(
                    "Timelapse job status is no longer reported by the server. " +
                        "Close and refresh the archive to check whether the edit finished.",
                )
            }
            else -> {
                return TimelapsePollOutcome.Unknown(
                    extractTimelapseErrorMessage(
                        job,
                        "Timelapse job returned an unexpected status. Check status or refresh the archive.",
                    ),
                )
            }
        }
    }
}

/**
 * Inspects an archive's timelapse metadata (`getTimelapseInfo`) and base64
 * filmstrip (`getTimelapseThumbnails`), and lets editors run `processTimelapse`
 * (trim, speed, save mode, optional audio track) behind an explicit confirmation.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TimelapseToolsDialog(
    session: Session,
    archiveId: Int,
    canEdit: Boolean,
    onProcessed: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var info by remember(archiveId) { mutableStateOf<TimelapseInfo?>(null) }
    var infoLoading by remember(archiveId) { mutableStateOf(true) }
    var infoError by remember(archiveId) { mutableStateOf<String?>(null) }
    var reloadNonce by remember(archiveId) { mutableIntStateOf(0) }

    var frames by remember(archiveId) { mutableStateOf<List<TimelapseFrameUi>>(emptyList()) }
    var thumbsLoading by remember(archiveId) { mutableStateOf(true) }
    var thumbsFailed by remember(archiveId) { mutableStateOf(false) }

    var trimStart by remember(archiveId) { mutableDoubleStateOf(0.0) }
    var trimEnd by remember(archiveId) { mutableStateOf<Double?>(null) }
    var trimEdited by remember(archiveId) { mutableStateOf(false) }
    var manualStartText by remember(archiveId) { mutableStateOf("") }
    var manualEndText by remember(archiveId) { mutableStateOf("") }
    var speed by remember(archiveId) { mutableDoubleStateOf(1.0) }
    var saveMode by remember(archiveId) { mutableStateOf(TIMELAPSE_SAVE_REPLACE) }
    var outputFilename by remember(archiveId) { mutableStateOf("") }
    var audioUri by remember(archiveId) { mutableStateOf<Uri?>(null) }
    var audioName by remember(archiveId) { mutableStateOf<String?>(null) }
    var audioSize by remember(archiveId) { mutableStateOf<Long?>(null) }

    var isProcessing by remember(archiveId) { mutableStateOf(false) }
    var processStatusMessage by remember(archiveId) {
        mutableStateOf(TIMELAPSE_PROCESSING_DEFAULT_MESSAGE)
    }
    var processError by remember(archiveId) { mutableStateOf<String?>(null) }
    var unresolvedJobMessage by remember(archiveId) { mutableStateOf<String?>(null) }
    var showConfirm by remember(archiveId) { mutableStateOf(false) }

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        audioUri = uri
        audioName = "Selected audio"
        audioSize = null
        scope.launch {
            val (name, size) = withContext(Dispatchers.IO) { resolveAudioMeta(context, uri) }
            if (audioUri == uri) {
                audioName = name
                audioSize = size
            }
        }
    }

    LaunchedEffect(session, archiveId, reloadNonce) {
        infoLoading = true
        infoError = null
        thumbsLoading = true
        thumbsFailed = false
        frames = emptyList()
        coroutineScope {
            launch {
                try {
                    val loaded = withContext(Dispatchers.IO) {
                        session.archive.getTimelapseInfo(archiveId)
                    }
                    info = loaded
                    val dur = loaded.duration?.takeIf { it.isFinite() && it > 0.0 }
                    if (dur != null) {
                        if (!trimEdited) {
                            trimStart = 0.0
                            trimEnd = dur
                        } else {
                            val clampedStart = trimStart.coerceIn(0.0, dur)
                            trimStart = clampedStart
                            trimEnd = (trimEnd ?: dur).coerceIn(clampedStart, dur)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    infoError = archiveFormatError(e, "Failed to load timelapse info.")
                } finally {
                    infoLoading = false
                }
            }
            launch {
                try {
                    val strip = withContext(Dispatchers.IO) {
                        session.archive.getTimelapseThumbnails(
                            archiveId = archiveId,
                            count = TIMELAPSE_THUMB_COUNT,
                            width = TIMELAPSE_THUMB_WIDTH,
                        )
                    }
                    val decoded = withContext(Dispatchers.Default) {
                        strip.thumbnailsBase64.mapIndexedNotNull { idx, b64 ->
                            val bmp = decodeTimelapseThumbnail(b64) ?: return@mapIndexedNotNull null
                            TimelapseFrameUi(
                                bitmap = bmp,
                                timestampSeconds = strip.timestampsSeconds.getOrNull(idx),
                            )
                        }
                    }
                    frames = decoded
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    thumbsFailed = true
                } finally {
                    thumbsLoading = false
                }
            }
        }
    }

    val duration = info?.duration?.takeIf { it.isFinite() && it > 0.0 }
    val effectiveStart: Double?
    val effectiveEnd: Double?
    val trimValid: Boolean
    if (duration != null) {
        val clampedStart = trimStart.coerceIn(0.0, duration)
        val clampedEnd = (trimEnd ?: duration).coerceIn(clampedStart, duration)
        effectiveStart = clampedStart
        effectiveEnd = clampedEnd
        trimValid = if (duration > TIMELAPSE_MIN_CLIP_SECONDS) {
            (clampedEnd - clampedStart) >= TIMELAPSE_MIN_CLIP_SECONDS
        } else {
            clampedEnd > clampedStart
        }
    } else {
        val parsedStart = parseOptionalDecimal(manualStartText)
            ?.takeIf { it >= 0.0 }
        val parsedEnd = parseOptionalDecimal(manualEndText)
            ?.takeIf { it > 0.0 }
        val startOk = manualStartText.isBlank() || parsedStart != null
        val endOk = manualEndText.isBlank() || parsedEnd != null
        val orderOk = parsedEnd == null || parsedEnd > (parsedStart ?: 0.0)
        effectiveStart = parsedStart
        effectiveEnd = parsedEnd
        trimValid = startOk && endOk && orderOk
    }

    val hasTrimChange = if (duration != null && effectiveStart != null && effectiveEnd != null) {
        effectiveStart > 0.05 || effectiveEnd < duration - 0.05
    } else {
        effectiveStart != null || effectiveEnd != null
    }
    val hasSpeedChange = abs(speed - 1.0) > 0.001
    val hasChanges = hasTrimChange || hasSpeedChange || audioUri != null || saveMode == TIMELAPSE_SAVE_NEW

    fun applyPollOutcome(outcome: TimelapsePollOutcome) {
        when (outcome) {
            is TimelapsePollOutcome.Completed -> {
                unresolvedJobMessage = null
                onProcessed(outcome.message)
                onDismiss()
            }
            is TimelapsePollOutcome.Failed -> {
                unresolvedJobMessage = null
                processError = outcome.message
                isProcessing = false
                reloadNonce++
            }
            is TimelapsePollOutcome.Unknown -> {
                unresolvedJobMessage = outcome.message
                processError = null
                isProcessing = false
            }
        }
    }

    fun checkAcceptedJobStatus() {
        if (isProcessing) return
        scope.launch {
            isProcessing = true
            processError = null
            processStatusMessage = "Checking timelapse job status…"
            try {
                val outcome = pollTimelapseJob(
                    session = session,
                    archiveId = archiveId,
                    initialResponse = emptyMap(),
                    initialDelayMs = 0L,
                    onStatusMessage = { processStatusMessage = it },
                )
                applyPollOutcome(outcome)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                unresolvedJobMessage = archiveFormatError(
                    e,
                    "Failed to check timelapse job status. Check status before starting another edit.",
                )
                isProcessing = false
            }
        }
    }

    val pendingJobMsg = unresolvedJobMessage
    ArchiveSheetDialog(
        title = "Timelapse tools",
        icon = Icons.Rounded.Tune,
        dismissEnabled = !isProcessing,
        onDismiss = onDismiss,
        footer = {
            TextButton(
                onClick = onDismiss,
                enabled = !isProcessing,
            ) {
                Text(if (canEdit && pendingJobMsg == null) "Cancel" else "Close")
            }
            if (canEdit && pendingJobMsg != null) {
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = ::checkAcceptedJobStatus,
                    enabled = !isProcessing,
                ) {
                    Text("Check status")
                }
            } else if (canEdit && info != null) {
                Spacer(modifier = Modifier.width(8.dp))
                val isReplace = saveMode == TIMELAPSE_SAVE_REPLACE
                Button(
                    onClick = { showConfirm = true },
                    enabled = !isProcessing && trimValid && hasChanges,
                    colors = if (isReplace) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        )
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                ) {
                    Text(if (isReplace) "Replace" else "Process")
                }
            }
        },
    ) {
        when {
            isProcessing -> DialogStateBox {
                LoadingState(message = processStatusMessage)
            }
            pendingJobMsg != null -> DialogStateBox {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Timelapse edit in progress or unconfirmed",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = pendingJobMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            infoLoading && info == null -> DialogStateBox {
                LoadingState(message = "Loading timelapse info…")
            }
            infoError != null && info == null -> DialogStateBox {
                ErrorState(
                    message = infoError.orEmpty(),
                    onRetry = { reloadNonce++ },
                )
            }
            else -> {
                val activeInfo = info
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (activeInfo != null) {
                        val resolution = if (activeInfo.width != null && activeInfo.height != null) {
                            "${activeInfo.width}×${activeInfo.height}"
                        } else {
                            "—"
                        }
                        val tiles = listOf(
                            "Duration" to (duration?.let(::formatTimelapseClock) ?: "—"),
                            "Resolution" to resolution,
                            "Frame rate" to (activeInfo.fps?.takeIf { it.isFinite() && it > 0.0 }
                                ?.let { "${formatCompactDecimal(it)} fps" } ?: "—"),
                            "Codec" to (activeInfo.codec?.uppercase(Locale.US) ?: "—"),
                            "File size" to (activeInfo.fileSize?.let(::archiveFormatBytes) ?: "—"),
                            "Audio" to if (activeInfo.hasAudio) "Yes" else "No",
                        )
                        tiles.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                pair.forEach { (label, value) ->
                                    MetricTile(
                                        label = label,
                                        value = value,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }

                    when {
                        thumbsLoading -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                            Text(
                                text = "Loading preview frames…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        frames.isNotEmpty() -> {
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                itemsIndexed(
                                    items = frames,
                                    key = { index, _ -> "tl-frame-$index" },
                                ) { _, frame ->
                                    val ts = frame.timestampSeconds
                                    val inRange = !canEdit || ts == null || (
                                        (effectiveStart == null || ts >= effectiveStart - 0.05) &&
                                            (effectiveEnd == null || ts <= effectiveEnd + 0.05)
                                        )
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(width = 88.dp, height = 50.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .border(
                                                    width = if (canEdit && inRange && hasTrimChange) 1.5.dp else 0.5.dp,
                                                    color = if (canEdit && inRange && hasTrimChange) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.outlineVariant
                                                    },
                                                    shape = RoundedCornerShape(6.dp),
                                                ),
                                        ) {
                                            Image(
                                                bitmap = frame.bitmap,
                                                contentDescription = ts?.let { "Frame at ${formatTimelapseClock(it)}" },
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                            if (!inRange) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .background(Color.Black.copy(alpha = 0.6f)),
                                                )
                                            }
                                        }
                                        if (ts != null) {
                                            Text(
                                                text = formatTimelapseClock(ts),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        thumbsFailed -> Text(
                            text = "Preview thumbnails unavailable.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (canEdit) {
                        HorizontalDivider()

                        if (duration != null && effectiveStart != null && effectiveEnd != null) {
                            val clipSeconds = (effectiveEnd - effectiveStart).coerceAtLeast(0.0)
                            val durFloat = duration.toFloat().coerceAtLeast(0.01f)
                            val startFloat = effectiveStart.toFloat().coerceIn(0f, durFloat)
                            val endFloat = effectiveEnd.toFloat().coerceIn(startFloat, durFloat)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Trim",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "${formatTimelapseClock(effectiveStart)} – " +
                                        "${formatTimelapseClock(effectiveEnd)} " +
                                        "(${formatTimelapseClock(clipSeconds)})",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            RangeSlider(
                                value = startFloat..endFloat,
                                onValueChange = { range ->
                                    var nextStart = range.start.toDouble().coerceIn(0.0, duration)
                                    var nextEnd = range.endInclusive.toDouble().coerceIn(nextStart, duration)
                                    if (duration > TIMELAPSE_MIN_CLIP_SECONDS &&
                                        (nextEnd - nextStart) < TIMELAPSE_MIN_CLIP_SECONDS
                                    ) {
                                        if (nextStart + TIMELAPSE_MIN_CLIP_SECONDS <= duration) {
                                            nextEnd = nextStart + TIMELAPSE_MIN_CLIP_SECONDS
                                        } else {
                                            nextStart = (duration - TIMELAPSE_MIN_CLIP_SECONDS).coerceAtLeast(0.0)
                                            nextEnd = duration
                                        }
                                    }
                                    trimStart = nextStart
                                    trimEnd = nextEnd
                                    trimEdited = nextStart > 0.0 || nextEnd < duration
                                },
                                valueRange = 0f..durFloat,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            Text(
                                text = "Trim (seconds, optional)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = manualStartText,
                                    onValueChange = { manualStartText = it },
                                    label = { Text("Start (s)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = manualEndText,
                                    onValueChange = { manualEndText = it },
                                    label = { Text("End (s)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (!trimValid) {
                                Text(
                                    text = "Enter valid non-negative times with End after Start.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Speed",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            if (duration != null && effectiveStart != null && effectiveEnd != null) {
                                val outputSeconds = ((effectiveEnd - effectiveStart).coerceAtLeast(0.0)) / speed
                                Text(
                                    text = "Output: ${formatTimelapseClock(outputSeconds)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            TIMELAPSE_SPEED_PRESETS.forEach { preset ->
                                FilterChip(
                                    selected = abs(speed - preset) < 0.001,
                                    onClick = { speed = preset },
                                    label = { Text("${formatCompactDecimal(preset)}×") },
                                )
                            }
                        }

                        Text(
                            text = "Audio track (optional)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (audioUri == null) {
                            OutlinedButton(
                                onClick = { audioPicker.launch(arrayOf("audio/*")) },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AudioFile,
                                    contentDescription = null,
                                    modifier = Modifier.size(ButtonDefaults.IconSize),
                                )
                                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                Text("Attach audio file")
                            }
                        } else {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, top = 6.dp, end = 4.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AudioFile,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = audioName ?: "Selected audio",
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        audioSize?.let { bytes ->
                                            Text(
                                                text = archiveFormatBytes(bytes),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            audioUri = null
                                            audioName = null
                                            audioSize = null
                                        },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Remove audio",
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }

                        Text(
                            text = "Save mode",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = saveMode == TIMELAPSE_SAVE_REPLACE,
                                onClick = { saveMode = TIMELAPSE_SAVE_REPLACE },
                                label = { Text("Replace original") },
                            )
                            FilterChip(
                                selected = saveMode == TIMELAPSE_SAVE_NEW,
                                onClick = { saveMode = TIMELAPSE_SAVE_NEW },
                                label = { Text("Save as new") },
                            )
                        }
                        if (saveMode == TIMELAPSE_SAVE_NEW) {
                            OutlinedTextField(
                                value = outputFilename,
                                onValueChange = { outputFilename = it },
                                label = { Text("Output filename (optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                text = "The archive keeps linking to the original timelapse. Leave blank to " +
                                    "let the server name the file; reusing an existing edited filename " +
                                    "overwrites that saved file on the server.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (outputFilename.isNotBlank()) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = ARCHIVE_COLOR_WARNING,
                                        modifier = Modifier
                                            .padding(top = 1.dp)
                                            .size(16.dp),
                                    )
                                    Text(
                                        text = "If a saved edited file with this name already exists on the " +
                                            "server, it will be overwritten without prompting.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }

                        if (!processError.isNullOrBlank()) {
                            Text(
                                text = processError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showConfirm && canEdit) {
        val isReplace = saveMode == TIMELAPSE_SAVE_REPLACE
        val trimmedFilename = if (isReplace) {
            null
        } else {
            outputFilename.trim().takeIf { it.isNotEmpty() }
        }
        ConfirmDialog(
            title = if (isReplace) "Replace timelapse?" else "Process timelapse?",
            body = when {
                isReplace -> {
                    "This overwrites the archive's timelapse with the processed video and cannot be undone."
                }
                trimmedFilename != null -> {
                    "This renders the processed timelapse as \"$trimmedFilename\" (normalized by the server). " +
                        "Any existing edited file at the resulting server filename will be overwritten."
                }
                else -> {
                    "This renders a processed timelapse file on the server (typically named *_edited.mp4). " +
                        "The archive keeps linking to the original timelapse, but any existing file with that default name will be overwritten."
                }
            },
            confirmLabel = if (isReplace) "Replace" else "Process",
            destructive = isReplace,
            onDismiss = { showConfirm = false },
            onConfirm = {
                showConfirm = false
                if (isProcessing) return@ConfirmDialog
                val sendStart = effectiveStart?.let(::roundHundredths)
                val sendEnd = effectiveEnd?.let(::roundHundredths)
                val sendSpeed = speed.coerceIn(0.25, 4.0)
                val sendMode = saveMode
                val sendFilename = trimmedFilename
                val chosenAudioUri = audioUri
                val chosenAudioName = audioName
                val chosenAudioSize = audioSize
                scope.launch {
                    isProcessing = true
                    processStatusMessage = TIMELAPSE_PROCESSING_DEFAULT_MESSAGE
                    processError = null
                    try {
                        val audioBody = chosenAudioUri?.let { uri ->
                            contentUriRequestBody(
                                contentResolver = context.contentResolver,
                                uri = uri,
                                contentLength = chosenAudioSize,
                            )
                        }
                        val response = withContext(Dispatchers.IO) {
                            session.archive.processTimelapse(
                                archiveId = archiveId,
                                trimStart = sendStart,
                                trimEnd = sendEnd,
                                speed = sendSpeed,
                                saveMode = sendMode,
                                outputFilename = sendFilename,
                                audioBody = audioBody,
                                audioFileName = if (audioBody != null) {
                                    chosenAudioName ?: "audio"
                                } else {
                                    null
                                },
                            )
                        }
                        val initialStatus = response["status"].asNonBlankString()?.lowercase(Locale.US)
                        val outcome = when {
                            initialStatus != null && initialStatus in TIMELAPSE_JOB_ACTIVE_STATUSES -> {
                                pollTimelapseJob(
                                    session = session,
                                    archiveId = archiveId,
                                    initialResponse = response,
                                    onStatusMessage = { processStatusMessage = it },
                                )
                            }
                            initialStatus != null && initialStatus in TIMELAPSE_JOB_SUCCESS_STATUSES -> {
                                TimelapsePollOutcome.Completed(extractTimelapseSuccessMessage(response))
                            }
                            initialStatus == "cancelled" || initialStatus == "canceled" -> {
                                TimelapsePollOutcome.Failed(
                                    extractTimelapseErrorMessage(response, "Timelapse processing was cancelled."),
                                )
                            }
                            initialStatus != null && initialStatus in TIMELAPSE_JOB_FAILED_STATUSES -> {
                                TimelapsePollOutcome.Failed(
                                    extractTimelapseErrorMessage(response, "Timelapse processing failed."),
                                )
                            }
                            initialStatus != null && initialStatus in TIMELAPSE_JOB_IDLE_STATUSES -> {
                                TimelapsePollOutcome.Unknown(
                                    "Timelapse job status is not yet reported by the server. " +
                                        "Check status or refresh the archive before starting another edit.",
                                )
                            }
                            initialStatus != null -> {
                                TimelapsePollOutcome.Unknown(
                                    extractTimelapseErrorMessage(
                                        response,
                                        "Timelapse job returned an unexpected status. Check status or refresh the archive.",
                                    ),
                                )
                            }
                            response["error"].asNonBlankString() != null ||
                                response["success"].asBoolOrNull() == false -> {
                                TimelapsePollOutcome.Failed(
                                    extractTimelapseErrorMessage(response, "Timelapse processing failed."),
                                )
                            }
                            else -> {
                                TimelapsePollOutcome.Completed(extractTimelapseSuccessMessage(response))
                            }
                        }
                        applyPollOutcome(outcome)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        processError = archiveFormatError(e, "Failed to process timelapse.")
                        isProcessing = false
                    }
                }
            },
        )
    }
}

@Composable
private fun ArchiveSheetDialog(
    title: String,
    icon: ImageVector,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    dismissEnabled: Boolean = true,
    topContent: (@Composable () -> Unit)? = null,
    footer: @Composable RowScope.() -> Unit,
    content: @Composable () -> Unit,
) {
    Dialog(
        onDismissRequest = { if (dismissEnabled) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = dismissEnabled,
            dismissOnClickOutside = dismissEnabled,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, top = 14.dp, end = 8.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        enabled = dismissEnabled,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                        )
                    }
                }
                if (topContent != null) {
                    topContent()
                }
                HorizontalDivider()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                ) {
                    content()
                }
                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    footer()
                }
            }
        }
    }
}

@Composable
private fun DialogStateBox(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 260.dp),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun SmallPillTag(
    label: String,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}
