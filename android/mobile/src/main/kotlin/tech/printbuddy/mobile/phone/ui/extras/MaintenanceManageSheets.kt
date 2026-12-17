package tech.printbuddy.mobile.phone.ui.extras

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import tech.printbuddy.mobile.phone.data.model.MaintenanceInterval
import tech.printbuddy.mobile.phone.data.model.MaintenanceItem
import tech.printbuddy.mobile.phone.data.model.MaintenanceType
import tech.printbuddy.mobile.phone.data.model.Printer
import tech.printbuddy.mobile.phone.data.repo.MaintenanceTypeInput
import tech.printbuddy.mobile.phone.ui.common.ConfirmDialog
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

private enum class ItemIntervalMode(val label: String) {
    KEEP("Keep"),
    CUSTOM("Custom"),
    DEFAULT("Default"),
}

@Composable
internal fun MaintenanceTypesDialog(
    session: Session,
    canCreate: Boolean,
    canUpdate: Boolean,
    canDelete: Boolean,
    onChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var types by remember { mutableStateOf<List<MaintenanceType>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }

    var showCreateForm by remember { mutableStateOf(false) }
    var editingType by remember { mutableStateOf<MaintenanceType?>(null) }
    var deletingType by remember { mutableStateOf<MaintenanceType?>(null) }
    var showRestoreConfirm by remember { mutableStateOf(false) }
    var isMutating by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(session, reloadKey) {
        isLoading = true
        loadError = null
        try {
            types = withContext(Dispatchers.IO) {
                session.extras.listMaintenanceTypes()
            }.sortedBy { it.name.lowercase(Locale.US) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = extrasErrorMessage(e, "Failed to load maintenance types.")
        } finally {
            isLoading = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isMutating) onDismiss() },
        title = { Text(text = "Maintenance types") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (canCreate || canUpdate) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (canCreate) {
                            FilledTonalButton(
                                onClick = {
                                    formError = null
                                    showCreateForm = true
                                },
                                enabled = !isMutating,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(ButtonDefaults.IconSize),
                                )
                                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                Text(text = "New type")
                            }
                        }
                        TextButton(
                            onClick = { showRestoreConfirm = true },
                            enabled = !isMutating,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Replay,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                            Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                            Text(text = "Restore defaults")
                        }
                    }
                }

                if (!statusMessage.isNullOrBlank()) {
                    Text(
                        text = statusMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (!actionError.isNullOrBlank()) {
                    Text(
                        text = actionError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                val err = loadError
                when {
                    isLoading -> DialogLoadingBox()
                    err != null -> DialogErrorBox(message = err, onRetry = { reloadKey += 1 })
                    types.isEmpty() -> {
                        Text(
                            text = "No maintenance types found.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 300.dp),
                        ) {
                            itemsIndexed(
                                items = types,
                                key = { _, type -> type.id },
                            ) { index, type ->
                                if (index > 0) HorizontalDivider()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = type.name.ifBlank { "Type #${type.id}" },
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            if (type.isSystem) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                                ) {
                                                    Text(
                                                        text = "System",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = "Every ${formatIntervalSpan(type.interval, type.defaultIntervalHours)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        val desc = type.description?.trim()
                                        if (!desc.isNullOrEmpty()) {
                                            Text(
                                                text = desc,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    if (canUpdate) {
                                        IconButton(
                                            onClick = {
                                                formError = null
                                                editingType = type
                                            },
                                            enabled = !isMutating,
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = "Edit ${type.name}",
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    if (canDelete) {
                                        IconButton(
                                            onClick = { deletingType = type },
                                            enabled = !isMutating,
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Delete ${type.name}",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = !isMutating) {
                Text(text = "Close")
            }
        },
    )

    if (showCreateForm || editingType != null) {
        val target = editingType
        MaintenanceTypeFormDialog(
            existing = target,
            isSubmitting = isMutating,
            errorMessage = formError,
            onDismiss = {
                if (!isMutating) {
                    showCreateForm = false
                    editingType = null
                }
            },
            onConfirm = { input ->
                if (isMutating) return@MaintenanceTypeFormDialog
                isMutating = true
                scope.launch {
                    formError = null
                    actionError = null
                    statusMessage = null
                    try {
                        withContext(Dispatchers.IO) {
                            if (target == null) {
                                session.extras.createMaintenanceType(input)
                            } else {
                                session.extras.updateMaintenanceType(target.id, input)
                            }
                        }
                        showCreateForm = false
                        editingType = null
                        statusMessage = if (target == null) "Type created." else "Type updated."
                        reloadKey += 1
                        onChanged()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        formError = extrasErrorMessage(e, "Failed to save maintenance type.")
                    } finally {
                        isMutating = false
                    }
                }
            },
        )
    }

    val toDelete = deletingType
    if (toDelete != null) {
        val body = if (toDelete.isSystem) {
            "Hide system maintenance type \"${toDelete.name}\"? You can restore it later with Restore defaults."
        } else {
            "Delete maintenance type \"${toDelete.name}\"?"
        }
        ConfirmDialog(
            title = if (toDelete.isSystem) "Hide maintenance type?" else "Delete maintenance type?",
            body = body,
            confirmLabel = if (toDelete.isSystem) "Hide" else "Delete",
            destructive = true,
            confirmEnabled = !isMutating,
            dismissEnabled = !isMutating,
            onDismiss = { if (!isMutating) deletingType = null },
            onConfirm = {
                if (isMutating) return@ConfirmDialog
                isMutating = true
                scope.launch {
                    actionError = null
                    statusMessage = null
                    try {
                        withContext(Dispatchers.IO) {
                            session.extras.deleteMaintenanceType(toDelete.id)
                        }
                        deletingType = null
                        statusMessage = if (toDelete.isSystem) "Type hidden." else "Type deleted."
                        reloadKey += 1
                        onChanged()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        deletingType = null
                        actionError = extrasErrorMessage(e, "Failed to delete maintenance type.")
                    } finally {
                        isMutating = false
                    }
                }
            },
        )
    }

    if (showRestoreConfirm) {
        ConfirmDialog(
            title = "Restore default types?",
            body = "Restore all built-in system maintenance types? Custom types will be kept.",
            confirmLabel = "Restore",
            destructive = false,
            confirmEnabled = !isMutating,
            dismissEnabled = !isMutating,
            onDismiss = { if (!isMutating) showRestoreConfirm = false },
            onConfirm = {
                if (isMutating) return@ConfirmDialog
                isMutating = true
                scope.launch {
                    actionError = null
                    statusMessage = null
                    try {
                        withContext(Dispatchers.IO) {
                            session.extras.restoreDefaultMaintenanceTypes()
                        }
                        showRestoreConfirm = false
                        statusMessage = "Default types restored."
                        reloadKey += 1
                        onChanged()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        showRestoreConfirm = false
                        actionError = extrasErrorMessage(e, "Failed to restore default types.")
                    } finally {
                        isMutating = false
                    }
                }
            },
        )
    }
}

@Composable
private fun MaintenanceTypeFormDialog(
    existing: MaintenanceType?,
    isSubmitting: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onConfirm: (MaintenanceTypeInput) -> Unit,
) {
    var name by remember(existing) { mutableStateOf(existing?.name.orEmpty()) }
    var description by remember(existing) { mutableStateOf(existing?.description.orEmpty()) }
    var interval by remember(existing) {
        mutableStateOf(existing?.interval ?: MaintenanceInterval.HOURS)
    }
    var intervalText by remember(existing) {
        mutableStateOf(
            existing?.defaultIntervalHours?.let(::formatIntervalInput)
                ?: MaintenanceInterval.HOURS.suggested.toString(),
        )
    }
    var icon by remember(existing) { mutableStateOf(existing?.icon.orEmpty()) }
    var wikiUrl by remember(existing) { mutableStateOf(existing?.wikiUrl.orEmpty()) }
    var validationError by remember { mutableStateOf<String?>(null) }
    val parsedInterval = parseIntervalInput(intervalText)
    val intervalError = when {
        intervalText.trim().isEmpty() -> "Interval is required (at least 1)."
        parsedInterval == null -> "Enter a positive number (e.g. 100 or 1.5)."
        parsedInterval < 1.0 -> "Interval must be at least 1."
        else -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = if (existing == null) "New maintenance type" else "Edit maintenance type") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        validationError = null
                    },
                    label = { Text(text = "Name") },
                    singleLine = true,
                    enabled = !isSubmitting,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(text = "Description (optional)") },
                    minLines = 2,
                    maxLines = 3,
                    enabled = !isSubmitting,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Interval unit",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (unit in MaintenanceInterval.entries) {
                            FilterChip(
                                selected = interval == unit,
                                onClick = {
                                    if (existing == null &&
                                        intervalText.trim() == interval.suggested.toString()
                                    ) {
                                        intervalText = unit.suggested.toString()
                                    }
                                    interval = unit
                                    validationError = null
                                },
                                label = { Text(text = maintenanceUnitLabel(unit)) },
                                enabled = !isSubmitting,
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = intervalText,
                    onValueChange = {
                        intervalText = it
                        validationError = null
                    },
                    label = {
                        Text(
                            text = if (interval == MaintenanceInterval.DAYS) {
                                "Default interval (days)"
                            } else {
                                "Default interval (hours)"
                            },
                        )
                    },
                    isError = intervalError != null,
                    supportingText = if (intervalError != null) {
                        { Text(text = intervalError) }
                    } else {
                        null
                    },
                    singleLine = true,
                    enabled = !isSubmitting,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = wikiUrl,
                    onValueChange = { wikiUrl = it },
                    label = { Text(text = "Guide / wiki URL (optional)") },
                    singleLine = true,
                    enabled = !isSubmitting,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = icon,
                    onValueChange = { icon = it },
                    label = { Text(text = "Icon name (optional)") },
                    singleLine = true,
                    enabled = !isSubmitting,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                val shownError = validationError ?: errorMessage
                if (!shownError.isNullOrBlank()) {
                    Text(
                        text = shownError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting && intervalError == null,
                onClick = {
                    if (isSubmitting) return@Button
                    val cleanName = name.trim()
                    if (cleanName.isEmpty()) {
                        validationError = "Name is required."
                        return@Button
                    }
                    val parsed = parsedInterval?.takeIf { it >= 1.0 } ?: return@Button
                    onConfirm(
                        MaintenanceTypeInput(
                            name = cleanName,
                            description = description.trim().takeIf { it.isNotEmpty() },
                            defaultIntervalHours = parsed,
                            interval = interval,
                            icon = icon.trim().takeIf { it.isNotEmpty() },
                            wikiUrl = wikiUrl.trim().takeIf { it.isNotEmpty() },
                        ),
                    )
                },
            ) {
                if (isSubmitting) ButtonSpinner()
                Text(text = if (existing == null) "Create" else "Save")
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
internal fun AssignMaintenanceDialog(
    session: Session,
    types: List<MaintenanceType>,
    printers: List<Printer>,
    initialPrinterId: Int?,
    onAssigned: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val sortedPrinters = remember(printers) {
        printers.sortedBy { it.name.lowercase(Locale.US) }
    }
    val sortedTypes = remember(types) {
        types.sortedBy { it.name.lowercase(Locale.US) }
    }

    var selectedPrinterId by remember(initialPrinterId) {
        mutableStateOf(
            initialPrinterId?.takeIf { id -> sortedPrinters.any { it.id == id } }
                ?: sortedPrinters.firstOrNull()?.id,
        )
    }
    var hasInitializedPrinter by remember(initialPrinterId) {
        mutableStateOf(sortedPrinters.isNotEmpty())
    }
    LaunchedEffect(sortedPrinters, initialPrinterId) {
        val current = selectedPrinterId
        if (!hasInitializedPrinter && sortedPrinters.isNotEmpty()) {
            selectedPrinterId = initialPrinterId?.takeIf { id -> sortedPrinters.any { it.id == id } }
                ?: sortedPrinters.firstOrNull()?.id
            hasInitializedPrinter = true
        } else if (current != null && sortedPrinters.none { it.id == current }) {
            selectedPrinterId = null
        }
    }
    var selectedTypeId by remember(sortedTypes) {
        mutableStateOf(sortedTypes.firstOrNull()?.id)
    }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(text = "Assign to printer") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when {
                    sortedPrinters.isEmpty() -> {
                        Text(
                            text = "No printers available.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    sortedTypes.isEmpty() -> {
                        Text(
                            text = "No maintenance types available. Create or restore types first.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> {
                        Text(
                            text = "Printer",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Column {
                            for (printer in sortedPrinters) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(enabled = !isSubmitting) {
                                            selectedPrinterId = printer.id
                                            errorMessage = null
                                        }
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(
                                        selected = selectedPrinterId == printer.id,
                                        onClick = {
                                            selectedPrinterId = printer.id
                                            errorMessage = null
                                        },
                                        enabled = !isSubmitting,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = printer.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val model = printer.model?.takeIf { it.isNotBlank() }
                                        if (model != null) {
                                            Text(
                                                text = model,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider()

                        Text(
                            text = "Maintenance type",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Column {
                            for (type in sortedTypes) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(enabled = !isSubmitting) {
                                            selectedTypeId = type.id
                                            errorMessage = null
                                        }
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(
                                        selected = selectedTypeId == type.id,
                                        onClick = {
                                            selectedTypeId = type.id
                                            errorMessage = null
                                        },
                                        enabled = !isSubmitting,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = type.name.ifBlank { "Type #${type.id}" },
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "Every ${formatIntervalSpan(type.interval, type.defaultIntervalHours)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }

                        Text(
                            text = "Uses the type's default interval. You can customize the interval after assigning.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            if (sortedPrinters.isNotEmpty() && sortedTypes.isNotEmpty()) {
                val hasValidPrinter = selectedPrinterId != null &&
                    sortedPrinters.any { it.id == selectedPrinterId }
                Button(
                    enabled = !isSubmitting && hasValidPrinter && selectedTypeId != null,
                    onClick = {
                        if (isSubmitting) return@Button
                        val pid = selectedPrinterId
                            ?.takeIf { id -> sortedPrinters.any { it.id == id } }
                            ?: return@Button
                        val tid = selectedTypeId ?: return@Button
                        isSubmitting = true
                        scope.launch {
                            errorMessage = null
                            try {
                                withContext(Dispatchers.IO) {
                                    session.extras.assignMaintenanceType(pid, tid)
                                }
                                onAssigned()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                errorMessage = extrasErrorMessage(e, "Failed to assign maintenance type.")
                            } finally {
                                isSubmitting = false
                            }
                        }
                    },
                ) {
                    if (isSubmitting) ButtonSpinner()
                    Text(text = "Assign")
                }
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
internal fun EditMaintenanceItemDialog(
    session: Session,
    item: MaintenanceItem,
    canDelete: Boolean,
    onChanged: () -> Unit,
    onDismiss: () -> Unit,
    canUpdate: Boolean = true,
) {
    val scope = rememberCoroutineScope()
    var enabled by remember(item.id) { mutableStateOf(item.enabled) }
    var intervalMode by remember(item.id) { mutableStateOf(ItemIntervalMode.KEEP) }
    var customUnit by remember(item.id) { mutableStateOf(item.interval) }
    var customValueText by remember(item.id) {
        mutableStateOf(
            if (item.intervalHours > 0.0) {
                formatIntervalInput(item.intervalHours)
            } else {
                item.interval.suggested.toString()
            },
        )
    }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val titleName = item.maintenanceTypeName.ifBlank { "Task #${item.maintenanceTypeId}" }
    val parsedCustomInterval = if (intervalMode == ItemIntervalMode.CUSTOM) {
        parseIntervalInput(customValueText)
    } else {
        null
    }
    val customIntervalError = if (intervalMode == ItemIntervalMode.CUSTOM) {
        when {
            customValueText.trim().isEmpty() -> "Custom interval is required."
            parsedCustomInterval == null -> "Enter a number greater than 0 (e.g. 50 or 1.5)."
            else -> null
        }
    } else {
        null
    }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(text = "Edit task") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = titleName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val meta = listOfNotNull(
                        item.printerName?.takeIf { it.isNotBlank() },
                        item.intervalHours.takeIf { it > 0.0 }?.let {
                            "Current: Every ${formatIntervalSpan(item.interval, it)}"
                        },
                    ).joinToString(" · ")
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (canUpdate) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !isSubmitting) { enabled = !enabled }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Enabled",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = enabled,
                            onCheckedChange = { enabled = it },
                            enabled = !isSubmitting,
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Interval",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (mode in ItemIntervalMode.entries) {
                                FilterChip(
                                    selected = intervalMode == mode,
                                    onClick = {
                                        intervalMode = mode
                                        errorMessage = null
                                    },
                                    label = { Text(text = mode.label) },
                                    enabled = !isSubmitting,
                                )
                            }
                        }

                        when (intervalMode) {
                            ItemIntervalMode.KEEP -> Unit
                            ItemIntervalMode.DEFAULT -> {
                                Text(
                                    text = "Clears any custom interval and uses the type's default.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            ItemIntervalMode.CUSTOM -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    for (unit in MaintenanceInterval.entries) {
                                        FilterChip(
                                            selected = customUnit == unit,
                                            onClick = {
                                                customUnit = unit
                                                errorMessage = null
                                            },
                                            label = { Text(text = maintenanceUnitLabel(unit)) },
                                            enabled = !isSubmitting,
                                        )
                                    }
                                }
                                OutlinedTextField(
                                    value = customValueText,
                                    onValueChange = {
                                        customValueText = it
                                        errorMessage = null
                                    },
                                    label = {
                                        Text(
                                            text = if (customUnit == MaintenanceInterval.DAYS) {
                                                "Custom interval (days)"
                                            } else {
                                                "Custom interval (hours)"
                                            },
                                        )
                                    },
                                    isError = customIntervalError != null,
                                    supportingText = if (customIntervalError != null) {
                                        { Text(text = customIntervalError) }
                                    } else {
                                        null
                                    },
                                    singleLine = true,
                                    enabled = !isSubmitting,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Decimal,
                                        imeAction = ImeAction.Done,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }

                if (canDelete) {
                    HorizontalDivider()
                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        enabled = !isSubmitting,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                        Text(text = "Remove from printer")
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            if (canUpdate) {
                Button(
                    enabled = !isSubmitting && customIntervalError == null,
                    onClick = {
                        if (isSubmitting) return@Button
                        val enabledChanged = enabled != item.enabled
                        val parsedCustom = if (intervalMode == ItemIntervalMode.CUSTOM) {
                            parsedCustomInterval ?: return@Button
                        } else {
                            null
                        }
                        if (!enabledChanged && intervalMode == ItemIntervalMode.KEEP) {
                            onDismiss()
                            return@Button
                        }
                        isSubmitting = true
                        scope.launch {
                            errorMessage = null
                            try {
                                withContext(Dispatchers.IO) {
                                    session.extras.updateMaintenanceItem(
                                        itemId = item.id,
                                        enabled = enabled.takeIf { enabledChanged },
                                        customIntervalHours = parsedCustom,
                                        customInterval = if (intervalMode == ItemIntervalMode.CUSTOM) {
                                            customUnit
                                        } else {
                                            null
                                        },
                                        clearInterval = intervalMode == ItemIntervalMode.DEFAULT,
                                    )
                                }
                                isSubmitting = false
                                onChanged()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                isSubmitting = false
                                errorMessage = extrasErrorMessage(e, "Failed to update task.")
                            }
                        }
                    },
                ) {
                    if (isSubmitting) ButtonSpinner()
                    Text(text = "Save")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSubmitting) {
                Text(text = if (canUpdate) "Cancel" else "Close")
            }
        },
    )

    if (showDeleteConfirm) {
        ConfirmDialog(
            title = "Remove maintenance task?",
            body = "Remove \"$titleName\" from ${item.printerName ?: "this printer"}?",
            confirmLabel = "Remove",
            destructive = true,
            confirmEnabled = !isSubmitting,
            dismissEnabled = !isSubmitting,
            onDismiss = { if (!isSubmitting) showDeleteConfirm = false },
            onConfirm = {
                if (isSubmitting) return@ConfirmDialog
                isSubmitting = true
                scope.launch {
                    errorMessage = null
                    try {
                        withContext(Dispatchers.IO) {
                            session.extras.deleteMaintenanceItem(item.id)
                        }
                        showDeleteConfirm = false
                        onChanged()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        showDeleteConfirm = false
                        errorMessage = extrasErrorMessage(e, "Failed to remove task.")
                    } finally {
                        isSubmitting = false
                    }
                }
            },
        )
    }
}

private fun maintenanceUnitLabel(unit: MaintenanceInterval): String = when (unit) {
    MaintenanceInterval.HOURS -> "Hours"
    MaintenanceInterval.DAYS -> "Days"
}

private fun parseIntervalInput(raw: String): Double? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    if (!trimmed.all { it in '0'..'9' || it == '.' || it == ',' }) return null
    val dots = trimmed.count { it == '.' }
    val commas = trimmed.count { it == ',' }
    if (dots + commas > 1) return null
    if (trimmed.none { it in '0'..'9' } || trimmed.endsWith('.') || trimmed.endsWith(',')) {
        return null
    }
    val normalized = if (commas == 1) trimmed.replace(',', '.') else trimmed
    return normalized.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
}

private fun formatIntervalInput(value: Double): String {
    if (!value.isFinite() || value <= 0.0) return ""
    val rounded = value.roundToLong()
    return if (abs(value - rounded.toDouble()) < 0.0001) {
        rounded.toString()
    } else {
        String.format(Locale.US, "%.1f", value)
    }
}
