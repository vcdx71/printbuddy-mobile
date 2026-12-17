package tech.printbuddy.mobile.phone.ui.queue

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.ArchiveItem
import tech.printbuddy.mobile.phone.data.model.LibraryFile
import tech.printbuddy.mobile.phone.data.model.Printer
import tech.printbuddy.mobile.phone.data.model.QueueUpdateRequest
import tech.printbuddy.mobile.phone.ui.common.SearchField
import java.util.Locale

internal data class PendingOutcomeConfirm(
    val archiveId: Int,
    val printName: String,
    val printerId: Int? = null,
    val createdById: Int? = null,
    val runId: Int? = null,
)

@Composable
internal fun OutcomeConfirmBanner(
    request: PendingOutcomeConfirm,
    printerName: String?,
    busy: Boolean,
    onConfirmGood: () -> Unit,
    onRequestReject: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colorScheme.primaryContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Confirm outcome: ${request.printName}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!printerName.isNullOrBlank()) {
                        Text(
                            text = printerName,
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            OutcomeConfirmButtons(
                busy = busy,
                onConfirmGood = onConfirmGood,
                onRequestReject = onRequestReject,
            )
        }
    }
}

@Composable
internal fun OutcomeConfirmButtons(
    busy: Boolean,
    onConfirmGood: () -> Unit,
    onRequestReject: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
            )
            Text(
                text = "Saving outcome...",
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
            )
        } else {
            FilledTonalButton(
                onClick = onConfirmGood,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = QUEUE_COLOR_SUCCESS.copy(alpha = 0.18f),
                    contentColor = colorScheme.onSurface,
                ),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = QUEUE_COLOR_SUCCESS,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(text = "Succeeded", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
                onClick = onRequestReject,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.error),
                border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.5f)),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(text = "Failed", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun RejectOutcomeDialog(
    printName: String,
    isSubmitting: Boolean,
    errorMessage: String?,
    onConfirm: (failureReason: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var reason by remember(printName) { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(text = "Confirm failed print") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Mark \"$printName\" as failed?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text(text = "Failure reason (optional)") },
                    minLines = 2,
                    maxLines = 4,
                    enabled = !isSubmitting,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                onClick = { onConfirm(reason.trim().takeIf { it.isNotEmpty() }) },
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onError,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(text = "Mark failed")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSubmitting) {
                Text(text = "Cancel")
            }
        },
    )
}

private sealed interface BulkPrinterChoice {
    data object Unchanged : BulkPrinterChoice
    data object Unassigned : BulkPrinterChoice
    data class Specific(val printerId: Int) : BulkPrinterChoice
}

@Composable
internal fun BulkUpdateQueueDialog(
    selectedCount: Int,
    printers: List<Printer>,
    isSubmitting: Boolean,
    errorMessage: String?,
    onConfirm: (QueueUpdateRequest) -> Unit,
    onDismiss: () -> Unit,
) {
    var printerChoice by remember { mutableStateOf<BulkPrinterChoice>(BulkPrinterChoice.Unchanged) }
    var manualStart by remember { mutableStateOf<Boolean?>(null) }
    var requirePreviousSuccess by remember { mutableStateOf<Boolean?>(null) }
    var useAms by remember { mutableStateOf<Boolean?>(null) }
    var timelapse by remember { mutableStateOf<Boolean?>(null) }
    var autoOffAfter by remember { mutableStateOf<Boolean?>(null) }
    var confirmOutcome by remember { mutableStateOf<Boolean?>(null) }
    var bedLevelling by remember { mutableStateOf<String?>(null) }
    var flowCali by remember { mutableStateOf<String?>(null) }

    val hasChanges = printerChoice != BulkPrinterChoice.Unchanged ||
        manualStart != null ||
        requirePreviousSuccess != null ||
        useAms != null ||
        timelapse != null ||
        autoOffAfter != null ||
        confirmOutcome != null ||
        bedLevelling != null ||
        flowCali != null

    val itemWord = if (selectedCount == 1) "item" else "items"

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(text = "Bulk update ($selectedCount $itemWord)") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Only changed fields are applied. Target model cannot be changed in bulk.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Text(
                    text = "Printer",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column {
                    BulkRadioRow(
                        label = "Keep unchanged",
                        subtitle = null,
                        selected = printerChoice == BulkPrinterChoice.Unchanged,
                        enabled = !isSubmitting,
                        onClick = { printerChoice = BulkPrinterChoice.Unchanged },
                    )
                    BulkRadioRow(
                        label = "Unassigned",
                        subtitle = null,
                        selected = printerChoice == BulkPrinterChoice.Unassigned,
                        enabled = !isSubmitting,
                        onClick = { printerChoice = BulkPrinterChoice.Unassigned },
                    )
                    for (printer in printers) {
                        BulkRadioRow(
                            label = printer.name,
                            subtitle = printer.model?.takeIf { it.isNotBlank() },
                            selected = printerChoice == BulkPrinterChoice.Specific(printer.id),
                            enabled = !isSubmitting,
                            onClick = { printerChoice = BulkPrinterChoice.Specific(printer.id) },
                        )
                    }
                }

                HorizontalDivider()

                Text(
                    text = "Options",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TriStateBoolRow("Manual start", manualStart, !isSubmitting) { manualStart = it }
                TriStateBoolRow(
                    "Require previous success",
                    requirePreviousSuccess,
                    !isSubmitting,
                ) { requirePreviousSuccess = it }
                TriStateBoolRow("Use AMS", useAms, !isSubmitting) { useAms = it }
                TriStateBoolRow("Timelapse", timelapse, !isSubmitting) { timelapse = it }
                TriStateBoolRow("Auto power off after", autoOffAfter, !isSubmitting) { autoOffAfter = it }
                TriStateBoolRow("Confirm outcome", confirmOutcome, !isSubmitting) { confirmOutcome = it }
                BulkCalibrationRow("Bed levelling", bedLevelling, !isSubmitting) { bedLevelling = it }
                BulkCalibrationRow("Flow calibration", flowCali, !isSubmitting) { flowCali = it }

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting && hasChanges,
                onClick = {
                    val choice = printerChoice
                    onConfirm(
                        QueueUpdateRequest(
                            printerId = (choice as? BulkPrinterChoice.Specific)?.printerId,
                            clearPrinterId = choice == BulkPrinterChoice.Unassigned,
                            manualStart = manualStart,
                            requirePreviousSuccess = requirePreviousSuccess,
                            autoOffAfter = autoOffAfter,
                            useAms = useAms,
                            timelapse = timelapse,
                            confirmOutcome = confirmOutcome,
                            bedLevelling = bedLevelling,
                            flowCali = flowCali,
                        ),
                    )
                },
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(text = "Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSubmitting) {
                Text(text = "Cancel")
            }
        },
    )
}

@Composable
internal fun CrossModelEnqueueDialog(
    session: Session,
    onEnqueued: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf<List<LibraryFile>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }

    var query by remember { mutableStateOf("") }
    var printableOnly by remember { mutableStateOf(true) }
    var selectedIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var quantityText by remember { mutableStateOf("1") }
    var insertAtTop by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var submitError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(session, reloadKey) {
        isLoading = true
        loadError = null
        try {
            files = withContext(Dispatchers.IO) {
                session.files.listAllFiles()
            }.sortedBy { it.displayName.lowercase(Locale.US) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = queueFormatError(e, "Failed to load library files")
        } finally {
            isLoading = false
        }
    }

    val filtered = remember(files, query, printableOnly) {
        val q = query.trim().lowercase(Locale.US)
        files.filter { file ->
            (!printableOnly || file.isPrintable) &&
                (q.isEmpty() ||
                    file.displayName.lowercase(Locale.US).contains(q) ||
                    file.filename.lowercase(Locale.US).contains(q) ||
                    file.slicedForModel?.lowercase(Locale.US)?.contains(q) == true)
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(text = "Cross-model job") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Select at least 2 library files sliced for different printer models. The server dispatches whichever variant matches the next free printer.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SearchField(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = "Filter library files",
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = printableOnly,
                        onClick = { printableOnly = !printableOnly },
                        label = { Text(text = "Printable only") },
                        enabled = !isSubmitting,
                    )
                    if (selectedIds.isNotEmpty()) {
                        Text(
                            text = "${selectedIds.size} selected",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                val err = loadError
                when {
                    isLoading -> QueueDialogLoadingBox()
                    err != null -> QueueDialogErrorBox(message = err, onRetry = { reloadKey += 1 })
                    filtered.isEmpty() -> {
                        Text(
                            text = "No matching library files.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp),
                        ) {
                            items(items = filtered, key = { it.id }) { file ->
                                val checked = file.id in selectedIds
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(enabled = !isSubmitting) {
                                            selectedIds = if (checked) {
                                                selectedIds - file.id
                                            } else {
                                                selectedIds + file.id
                                            }
                                            submitError = null
                                        }
                                        .padding(vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = {
                                            selectedIds = if (checked) {
                                                selectedIds - file.id
                                            } else {
                                                selectedIds + file.id
                                            }
                                            submitError = null
                                        },
                                        enabled = !isSubmitting,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = file.displayName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val meta = listOfNotNull(
                                            file.slicedForModel?.takeIf { it.isNotBlank() },
                                            file.folderName?.takeIf { it.isNotBlank() },
                                        ).joinToString(" · ")
                                        if (meta.isNotEmpty()) {
                                            Text(
                                                text = meta,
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
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(
                        value = quantityText,
                        onValueChange = {
                            quantityText = it.filter { ch -> ch.isDigit() }
                            submitError = null
                        },
                        label = { Text(text = "Qty") },
                        singleLine = true,
                        enabled = !isSubmitting,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier.width(88.dp),
                    )
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !isSubmitting) { insertAtTop = !insertAtTop },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Insert at top",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = insertAtTop,
                            onCheckedChange = { insertAtTop = it },
                            enabled = !isSubmitting,
                        )
                    }
                }

                if (!submitError.isNullOrBlank()) {
                    Text(
                        text = submitError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting && selectedIds.size >= 2,
                onClick = {
                    val qty = quantityText.trim().toIntOrNull()?.takeIf { it >= 1 } ?: run {
                        submitError = "Quantity must be at least 1."
                        return@Button
                    }
                    scope.launch {
                        isSubmitting = true
                        submitError = null
                        try {
                            withContext(Dispatchers.IO) {
                                session.queue.enqueueCrossModel(
                                    libraryFileIds = selectedIds.toList(),
                                    quantity = qty,
                                    insertAtTop = insertAtTop,
                                )
                            }
                            isSubmitting = false
                            onEnqueued()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            isSubmitting = false
                            submitError = queueFormatError(e, "Failed to enqueue cross-model job")
                        }
                    }
                },
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(text = "Enqueue")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSubmitting) {
                Text(text = "Cancel")
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EnqueueItemDialog(
    session: Session,
    printers: List<Printer>,
    onEnqueued: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }

    var files by remember { mutableStateOf<List<LibraryFile>>(emptyList()) }
    var filesLoading by remember { mutableStateOf(true) }
    var filesError by remember { mutableStateOf<String?>(null) }
    var filesReloadKey by remember { mutableIntStateOf(0) }

    var archives by remember { mutableStateOf<List<ArchiveItem>>(emptyList()) }
    var archivesLoading by remember { mutableStateOf(false) }
    var archivesLoaded by remember { mutableStateOf(false) }
    var archivesError by remember { mutableStateOf<String?>(null) }
    var archivesReloadKey by remember { mutableIntStateOf(0) }

    var selectedFileId by remember { mutableStateOf<Int?>(null) }
    var selectedArchive by remember { mutableStateOf<ArchiveItem?>(null) }
    var selectedPrinterId by remember { mutableStateOf<Int?>(null) }
    var quantityText by remember { mutableStateOf("1") }
    var insertAtTop by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var submitError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(session, filesReloadKey) {
        filesLoading = true
        filesError = null
        try {
            files = withContext(Dispatchers.IO) {
                session.files.listAllFiles()
            }.filter { it.isPrintable }.sortedBy { it.displayName.lowercase(Locale.US) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            filesError = queueFormatError(e, "Failed to load library files")
        } finally {
            filesLoading = false
        }
    }

    LaunchedEffect(session, selectedTab, archivesReloadKey) {
        if (selectedTab != 1 || (archivesLoaded && archivesReloadKey == 0)) return@LaunchedEffect
        archivesLoading = true
        archivesError = null
        try {
            archives = withContext(Dispatchers.IO) {
                session.archive.list(limit = 100)
            }
            archivesLoaded = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            archivesError = queueFormatError(e, "Failed to load archives")
        } finally {
            archivesLoading = false
        }
    }

    val filteredFiles = remember(files, query) {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) files else files.filter {
            it.displayName.lowercase(Locale.US).contains(q) ||
                it.filename.lowercase(Locale.US).contains(q)
        }
    }
    val filteredArchives = remember(archives, query) {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) archives else archives.filter {
            it.displayName.lowercase(Locale.US).contains(q) ||
                it.filename.lowercase(Locale.US).contains(q)
        }
    }

    val hasSelection = if (selectedTab == 0) selectedFileId != null else selectedArchive != null

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(text = "Add to queue") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PrimaryTabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = Color.Transparent,
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = {
                            selectedTab = 0
                            submitError = null
                        },
                        text = { Text(text = "Library", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = {
                            selectedTab = 1
                            submitError = null
                        },
                        text = { Text(text = "Archive", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }

                SearchField(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = if (selectedTab == 0) "Filter library files" else "Filter archives",
                )

                if (selectedTab == 0) {
                    val err = filesError
                    when {
                        filesLoading -> QueueDialogLoadingBox()
                        err != null -> QueueDialogErrorBox(message = err, onRetry = { filesReloadKey += 1 })
                        filteredFiles.isEmpty() -> {
                            Text(
                                text = "No printable library files found.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                        else -> {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 180.dp),
                            ) {
                                items(items = filteredFiles, key = { it.id }) { file ->
                                    BulkRadioRow(
                                        label = file.displayName,
                                        subtitle = listOfNotNull(
                                            file.slicedForModel?.takeIf { it.isNotBlank() },
                                            file.folderName?.takeIf { it.isNotBlank() },
                                        ).joinToString(" · ").takeIf { it.isNotEmpty() },
                                        selected = selectedFileId == file.id,
                                        enabled = !isSubmitting,
                                        onClick = {
                                            selectedFileId = file.id
                                            submitError = null
                                        },
                                    )
                                }
                            }
                        }
                    }
                } else {
                    val err = archivesError
                    when {
                        archivesLoading -> QueueDialogLoadingBox()
                        err != null -> QueueDialogErrorBox(message = err, onRetry = { archivesReloadKey += 1 })
                        filteredArchives.isEmpty() -> {
                            Text(
                                text = "No archives found.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                        else -> {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 180.dp),
                            ) {
                                items(items = filteredArchives, key = { it.id }) { archive ->
                                    BulkRadioRow(
                                        label = archive.displayName,
                                        subtitle = listOfNotNull(
                                            archive.slicedForModel?.takeIf { it.isNotBlank() },
                                            archive.filamentType?.takeIf { it.isNotBlank() },
                                        ).joinToString(" · ").takeIf { it.isNotEmpty() },
                                        selected = selectedArchive?.id == archive.id,
                                        enabled = !isSubmitting,
                                        onClick = {
                                            selectedArchive = archive
                                            submitError = null
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                if (printers.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Printer",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilterChip(
                                selected = selectedPrinterId == null,
                                onClick = { selectedPrinterId = null },
                                label = { Text(text = "Unassigned") },
                                enabled = !isSubmitting,
                            )
                            for (printer in printers) {
                                FilterChip(
                                    selected = selectedPrinterId == printer.id,
                                    onClick = { selectedPrinterId = printer.id },
                                    label = { Text(text = printer.name, maxLines = 1) },
                                    enabled = !isSubmitting,
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(
                        value = quantityText,
                        onValueChange = {
                            quantityText = it.filter { ch -> ch.isDigit() }
                            submitError = null
                        },
                        label = { Text(text = "Qty") },
                        singleLine = true,
                        enabled = !isSubmitting,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier.width(88.dp),
                    )
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !isSubmitting) { insertAtTop = !insertAtTop },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Insert at top",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = insertAtTop,
                            onCheckedChange = { insertAtTop = it },
                            enabled = !isSubmitting,
                        )
                    }
                }

                if (!submitError.isNullOrBlank()) {
                    Text(
                        text = submitError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting && hasSelection,
                onClick = {
                    val qty = quantityText.trim().toIntOrNull()?.takeIf { it >= 1 } ?: run {
                        submitError = "Quantity must be at least 1."
                        return@Button
                    }
                    val tab = selectedTab
                    val fileId = if (tab == 0) selectedFileId ?: return@Button else null
                    val archive = if (tab != 0) selectedArchive ?: return@Button else null
                    scope.launch {
                        isSubmitting = true
                        submitError = null
                        try {
                            withContext(Dispatchers.IO) {
                                if (fileId != null) {
                                    session.queue.enqueueLibraryFile(
                                        libraryFileId = fileId,
                                        printerId = selectedPrinterId,
                                        quantity = qty,
                                        insertAtTop = insertAtTop,
                                    )
                                } else if (archive != null) {
                                    session.queue.enqueueArchive(
                                        archiveId = archive.id,
                                        printerId = selectedPrinterId,
                                        plateId = archive.plateId,
                                        quantity = qty,
                                        insertAtTop = insertAtTop,
                                    )
                                }
                            }
                            isSubmitting = false
                            onEnqueued()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            isSubmitting = false
                            submitError = queueFormatError(e, "Failed to add item to queue")
                        }
                    }
                },
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(text = "Enqueue")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSubmitting) {
                Text(text = "Cancel")
            }
        },
    )
}

@Composable
private fun BulkRadioRow(
    label: String,
    subtitle: String?,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick, enabled = enabled)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun TriStateBoolRow(
    label: String,
    value: Boolean?,
    enabled: Boolean,
    onChange: (Boolean?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(
                selected = value == null,
                onClick = { onChange(null) },
                label = { Text(text = "Keep") },
                enabled = enabled,
            )
            FilterChip(
                selected = value == true,
                onClick = { onChange(true) },
                label = { Text(text = "On") },
                enabled = enabled,
            )
            FilterChip(
                selected = value == false,
                onClick = { onChange(false) },
                label = { Text(text = "Off") },
                enabled = enabled,
            )
        }
    }
}

@Composable
private fun BulkCalibrationRow(
    label: String,
    value: String?,
    enabled: Boolean,
    onChange: (String?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(null to "Keep", "auto" to "Auto", "on" to "On", "off" to "Off").forEach { (wire, caption) ->
                FilterChip(
                    selected = value == wire,
                    onClick = { onChange(wire) },
                    label = { Text(text = caption) },
                    enabled = enabled,
                )
            }
        }
    }
}

@Composable
private fun QueueDialogLoadingBox() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(100.dp),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun QueueDialogErrorBox(
    message: String,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        FilledTonalButton(onClick = onRetry) {
            Text(text = "Retry")
        }
    }
}
