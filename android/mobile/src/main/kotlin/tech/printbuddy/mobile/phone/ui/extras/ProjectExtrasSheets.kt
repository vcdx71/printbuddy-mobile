package tech.printbuddy.mobile.phone.ui.extras

import android.net.Uri
import android.provider.DocumentsContract
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.ArchiveItem
import tech.printbuddy.mobile.phone.data.model.LibraryFile
import tech.printbuddy.mobile.phone.data.model.LibraryFolder
import tech.printbuddy.mobile.phone.data.model.Project
import tech.printbuddy.mobile.phone.data.model.ProjectDetail
import tech.printbuddy.mobile.phone.data.model.ProjectFileProgress
import tech.printbuddy.mobile.phone.data.model.ProjectTimelineEvent
import tech.printbuddy.mobile.phone.data.model.QueueItem
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.ui.common.ConfirmDialog
import tech.printbuddy.mobile.phone.ui.common.SearchField
import tech.printbuddy.mobile.phone.ui.files.resolveDocumentMeta
import java.io.IOException
import java.util.Locale

private const val ARCHIVE_SEARCH_DEBOUNCE_MS = 300L

@Composable
internal fun ProjectTemplatesDialog(
    session: Session,
    onCreated: (ProjectDetail) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var templates by remember { mutableStateOf<List<Project>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }

    var selectedTemplateId by remember { mutableStateOf<Int?>(null) }
    var projectName by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var submitError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(session, reloadKey) {
        isLoading = true
        loadError = null
        try {
            val loaded = withContext(Dispatchers.IO) {
                session.extras.listProjectTemplates()
            }.sortedBy { it.name.lowercase(Locale.US) }
            templates = loaded
            if (selectedTemplateId == null || loaded.none { it.id == selectedTemplateId }) {
                selectedTemplateId = loaded.firstOrNull()?.id
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = extrasErrorMessage(e, "Failed to load project templates.")
        } finally {
            isLoading = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(text = "New from template") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val err = loadError
                when {
                    isLoading -> {
                        DialogLoadingBox()
                    }
                    err != null -> {
                        DialogErrorBox(message = err, onRetry = { reloadKey += 1 })
                    }
                    templates.isEmpty() -> {
                        Text(
                            text = "No project templates available. Save an existing project as a template first.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp),
                        ) {
                            items(items = templates, key = { it.id }) { template ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(enabled = !isSubmitting) {
                                            selectedTemplateId = template.id
                                            submitError = null
                                        }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(
                                        selected = selectedTemplateId == template.id,
                                        onClick = {
                                            selectedTemplateId = template.id
                                            submitError = null
                                        },
                                        enabled = !isSubmitting,
                                    )
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 4.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = template.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val desc = template.description?.trim()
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
                                }
                            }
                        }

                        OutlinedTextField(
                            value = projectName,
                            onValueChange = {
                                projectName = it
                                submitError = null
                            },
                            label = { Text(text = "New project name") },
                            singleLine = true,
                            enabled = !isSubmitting,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Done,
                            ),
                            modifier = Modifier.fillMaxWidth(),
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
            if (templates.isNotEmpty() && !isLoading && loadError == null) {
                Button(
                    enabled = !isSubmitting && selectedTemplateId != null,
                    onClick = {
                        val templateId = selectedTemplateId ?: return@Button
                        val cleanName = projectName.trim()
                        if (cleanName.isEmpty()) {
                            submitError = "Project name is required."
                            return@Button
                        }
                        scope.launch {
                            isSubmitting = true
                            submitError = null
                            try {
                                val created = withContext(Dispatchers.IO) {
                                    session.extras.createProjectFromTemplate(templateId, cleanName)
                                }
                                isSubmitting = false
                                onCreated(created)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                isSubmitting = false
                                submitError = extrasErrorMessage(e, "Failed to create project from template.")
                            }
                        }
                    },
                ) {
                    if (isSubmitting) {
                        ButtonSpinner()
                    }
                    Text(text = "Create")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSubmitting) {
                Text(text = if (templates.isEmpty()) "Close" else "Cancel")
            }
        },
    )
}

@Composable
internal fun SaveAsTemplateDialog(
    session: Session,
    project: ProjectDetail,
    onSaved: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(text = "Save as template") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Create a reusable project template from \"${project.name}\"?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (project.isTemplate) {
                    Text(
                        text = "This project is already marked as a template.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
            Button(
                enabled = !isSubmitting,
                onClick = {
                    scope.launch {
                        isSubmitting = true
                        errorMessage = null
                        try {
                            withContext(Dispatchers.IO) {
                                session.extras.createTemplateFromProject(project.id)
                            }
                            isSubmitting = false
                            onSaved()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            isSubmitting = false
                            errorMessage = extrasErrorMessage(e, "Failed to save template.")
                        }
                    }
                },
            ) {
                if (isSubmitting) {
                    ButtonSpinner()
                }
                Text(text = "Save template")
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
internal fun ProjectAttachmentsDialog(
    session: Session,
    projectId: Int,
    attachments: List<String>,
    canEdit: Boolean,
    onChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var localAttachments by remember(projectId, attachments) { mutableStateOf(attachments) }
    var isUploading by remember { mutableStateOf(false) }
    var isDownloading by remember { mutableStateOf(false) }
    var deletingFilename by remember { mutableStateOf<String?>(null) }
    var isDeleting by remember { mutableStateOf(false) }
    var pendingDownloadFilename by remember { mutableStateOf<String?>(null) }
    var activeTransferLabel by remember { mutableStateOf<String?>(null) }
    val transferProgressFlow = remember { MutableStateFlow(0L to -1L) }
    val transferProgress by transferProgressFlow.collectAsStateWithLifecycle()
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val isBusy = isUploading || isDownloading || isDeleting

    suspend fun refreshAttachmentsBestEffort() {
        try {
            val fresh = withContext(Dispatchers.IO) {
                session.extras.getProject(projectId).attachments
            }
            localAttachments = fresh
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Parent reload via onChanged() will also sync when available.
        }
    }

    val uploadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isUploading = true
            errorMessage = null
            statusMessage = null
            activeTransferLabel = "Uploading..."
            transferProgressFlow.value = 0L to -1L
            try {
                val (fileName, fileSize) = withContext(Dispatchers.IO) {
                    resolveDocumentMeta(context, uri, fallbackName = "attachment")
                }
                activeTransferLabel = "Uploading $fileName..."
                transferProgressFlow.value = 0L to (fileSize ?: -1L)
                val contentType = withContext(Dispatchers.IO) {
                    context.contentResolver.getType(uri)
                }
                withContext(Dispatchers.IO) {
                    session.extras.uploadProjectAttachment(
                        projectId = projectId,
                        contentResolver = context.contentResolver,
                        uri = uri,
                        fileName = fileName,
                        contentType = contentType,
                        contentLength = fileSize,
                        onProgress = { written, total ->
                            transferProgressFlow.value = written to total
                        },
                    )
                }
                statusMessage = "Uploaded $fileName."
                onChanged()
                refreshAttachmentsBestEffort()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorMessage = extrasErrorMessage(e, "Failed to upload attachment.")
            } finally {
                isUploading = false
                activeTransferLabel = null
            }
        }
    }

    val downloadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*"),
    ) { uri: Uri? ->
        val targetFilename = pendingDownloadFilename
        pendingDownloadFilename = null
        if (uri == null || targetFilename == null) return@rememberLauncherForActivityResult
        scope.launch {
            isDownloading = true
            errorMessage = null
            statusMessage = null
            val display = targetFilename.substringAfterLast('/').ifBlank { targetFilename }
            activeTransferLabel = "Downloading $display..."
            transferProgressFlow.value = 0L to -1L
            try {
                withContext(Dispatchers.IO) {
                    val out = context.contentResolver.openOutputStream(uri)
                        ?: throw IOException("Could not open destination file.")
                    try {
                        out.use { stream ->
                            session.extras.downloadProjectAttachmentTo(
                                projectId = projectId,
                                filename = targetFilename,
                                output = stream,
                                onProgress = { read, total ->
                                    transferProgressFlow.value = read to total
                                },
                            )
                        }
                    } catch (t: Throwable) {
                        runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                        throw t
                    }
                }
                statusMessage = "Saved $display."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorMessage = extrasErrorMessage(e, "Failed to download attachment.")
            } finally {
                isDownloading = false
                activeTransferLabel = null
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = {
            Text(
                text = if (localAttachments.isEmpty()) {
                    "Attachments"
                } else {
                    "Attachments (${localAttachments.size})"
                },
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (canEdit) {
                    FilledTonalButton(
                        onClick = { uploadLauncher.launch(arrayOf("*/*")) },
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.UploadFile,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                        Text(text = "Upload attachment")
                    }
                }

                val label = activeTransferLabel
                if ((isUploading || isDownloading) && label != null) {
                    val (done, total) = transferProgress
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (total > 0L) {
                            LinearProgressIndicator(
                                progress = { (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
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
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                if (localAttachments.isEmpty()) {
                    Text(
                        text = "No attachments yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp),
                    ) {
                        itemsIndexed(
                            items = localAttachments,
                            key = { index, name -> "${index}_$name" },
                        ) { index, filename ->
                            if (index > 0) HorizontalDivider()
                            val displayName = filename.substringAfterLast('/').ifBlank { filename }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.InsertDriveFile,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = {
                                        pendingDownloadFilename = filename
                                        downloadLauncher.launch(displayName.ifBlank { "attachment" })
                                    },
                                    enabled = !isBusy,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = "Download $displayName",
                                    )
                                }
                                if (canEdit) {
                                    IconButton(
                                        onClick = { deletingFilename = filename },
                                        enabled = !isBusy,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete $displayName",
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text(text = "Close")
            }
        },
    )

    val toDelete = deletingFilename
    if (toDelete != null) {
        val display = toDelete.substringAfterLast('/').ifBlank { toDelete }
        ConfirmDialog(
            title = "Delete attachment?",
            body = "Permanently delete \"$display\" from this project?",
            confirmLabel = "Delete",
            destructive = true,
            confirmEnabled = !isDeleting,
            dismissEnabled = !isDeleting,
            onDismiss = { if (!isDeleting) deletingFilename = null },
            onConfirm = {
                if (isDeleting) return@ConfirmDialog
                isDeleting = true
                scope.launch {
                    errorMessage = null
                    statusMessage = null
                    try {
                        withContext(Dispatchers.IO) {
                            session.extras.deleteProjectAttachment(projectId, toDelete)
                        }
                        localAttachments = localAttachments.filterNot { it == toDelete }
                        deletingFilename = null
                        statusMessage = "Deleted $display."
                        onChanged()
                        refreshAttachmentsBestEffort()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        deletingFilename = null
                        errorMessage = extrasErrorMessage(e, "Failed to delete attachment.")
                    } finally {
                        isDeleting = false
                    }
                }
            },
        )
    }
}

@Composable
internal fun ProjectTimelineDialog(
    session: Session,
    projectId: Int,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }

    var events by remember { mutableStateOf<List<ProjectTimelineEvent>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(session, projectId, reloadKey) {
        isLoading = true
        errorMessage = null
        try {
            val loaded = withContext(Dispatchers.IO) {
                session.extras.getProjectTimeline(projectId)
            }
            events = loaded.withIndex()
                .sortedWith(
                    compareByDescending<IndexedValue<ProjectTimelineEvent>> {
                        DateTimeUtils.parseUtcEpochMillis(it.value.timestamp) ?: Long.MIN_VALUE
                    }.thenBy { it.index },
                )
                .map { it.value }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errorMessage = extrasErrorMessage(e, "Failed to load timeline.")
        } finally {
            isLoading = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Timeline") },
        text = {
            val err = errorMessage
            when {
                isLoading -> DialogLoadingBox()
                err != null -> DialogErrorBox(message = err, onRetry = { reloadKey += 1 })
                events.isEmpty() -> {
                    Text(
                        text = "No timeline events yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                    ) {
                        itemsIndexed(
                            items = events,
                            key = { index, ev -> "${index}_${ev.eventType}_${ev.timestamp.orEmpty()}" },
                        ) { index, event ->
                            if (index > 0) HorizontalDivider()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                val title = event.title.trim().ifEmpty {
                                    formatTimelineEventType(event.eventType)
                                }
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                val stamp = DateTimeUtils.parseUtcEpochMillis(event.timestamp)
                                    ?.let { DateTimeUtils.formatShortDateTime(it, is24Hour = is24Hour) }
                                    ?: event.timestamp
                                val meta = listOfNotNull(
                                    formatTimelineEventType(event.eventType)
                                        .takeIf { it.isNotEmpty() && !it.equals(title, ignoreCase = true) },
                                    stamp,
                                ).joinToString(" · ")
                                if (meta.isNotEmpty()) {
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                val desc = event.description?.trim()
                                if (!desc.isNullOrEmpty()) {
                                    Text(
                                        text = desc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Close")
            }
        },
    )
}

private data class ProjectFilesSnapshot(
    val progress: List<ProjectFileProgress>?,
    val progressError: String?,
    val files: List<LibraryFile>,
    val filesError: String?,
    val folders: List<LibraryFolder>,
    val foldersError: String?,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProjectFilesAndFoldersDialog(
    session: Session,
    projectId: Int,
    canEdit: Boolean,
    onChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var snapshot by remember {
        mutableStateOf(
            ProjectFilesSnapshot(
                progress = null,
                progressError = null,
                files = emptyList(),
                filesError = null,
                folders = emptyList(),
                foldersError = null,
            ),
        )
    }
    var actionError by remember { mutableStateOf<String?>(null) }
    var isMutating by remember { mutableStateOf(false) }
    var unlinkingFolder by remember { mutableStateOf<LibraryFolder?>(null) }
    var showLinkFolderPicker by remember { mutableStateOf(false) }

    LaunchedEffect(session, projectId, reloadKey) {
        isLoading = true
        try {
            val loaded = withContext(Dispatchers.IO) {
                coroutineScope {
                    val progressDef = async {
                        try {
                            session.extras.getProjectFileProgress(projectId) to null
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: ApiException) {
                            if (e.isAuthError || e.isEdgeAccessError) throw e
                            if (e.isRouteAbsent || e.isForbidden) null to null
                            else null to extrasErrorMessage(e, "Failed to load file progress.")
                        } catch (e: Exception) {
                            null to extrasErrorMessage(e, "Failed to load file progress.")
                        }
                    }
                    val filesDef = async {
                        try {
                            session.extras.getProjectFiles(projectId) to null
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: ApiException) {
                            if (e.isAuthError || e.isEdgeAccessError) throw e
                            if (e.isRouteAbsent || e.isForbidden) emptyList<LibraryFile>() to null
                            else emptyList<LibraryFile>() to extrasErrorMessage(e, "Failed to load linked files.")
                        } catch (e: Exception) {
                            emptyList<LibraryFile>() to extrasErrorMessage(e, "Failed to load linked files.")
                        }
                    }
                    val foldersDef = async {
                        try {
                            session.extras.getProjectLinkedFolders(projectId) to null
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: ApiException) {
                            if (e.isAuthError || e.isEdgeAccessError) throw e
                            if (e.isRouteAbsent || e.isForbidden) emptyList<LibraryFolder>() to null
                            else emptyList<LibraryFolder>() to extrasErrorMessage(e, "Failed to load linked folders.")
                        } catch (e: Exception) {
                            emptyList<LibraryFolder>() to extrasErrorMessage(e, "Failed to load linked folders.")
                        }
                    }
                    val (prog, progErr) = progressDef.await()
                    val (files, filesErr) = filesDef.await()
                    val (folders, foldersErr) = foldersDef.await()
                    ProjectFilesSnapshot(
                        progress = prog,
                        progressError = progErr,
                        files = files,
                        filesError = filesErr,
                        folders = folders,
                        foldersError = foldersErr,
                    )
                }
            }
            snapshot = loaded
            actionError = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = extrasErrorMessage(e, "Failed to load project files.")
            snapshot = snapshot.copy(progressError = msg, filesError = msg, foldersError = msg)
        } finally {
            isLoading = false
        }
    }

    val filesById = remember(snapshot.files) { snapshot.files.associateBy { it.id } }

    AlertDialog(
        onDismissRequest = { if (!isMutating) onDismiss() },
        title = { Text(text = "Files & folders") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PrimaryTabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = Color.Transparent,
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text(text = "Progress", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text(text = "Files", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        text = { Text(text = "Folders", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }

                if (!actionError.isNullOrBlank()) {
                    Text(
                        text = actionError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                if (isLoading) {
                    DialogLoadingBox()
                } else {
                    when (selectedTab) {
                        0 -> {
                            val err = snapshot.progressError
                            val progress = snapshot.progress
                            when {
                                err != null -> DialogErrorBox(message = err, onRetry = { reloadKey += 1 })
                                progress == null -> {
                                    Text(
                                        text = "File progress is not available on this server.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                progress.isEmpty() -> {
                                    Text(
                                        text = "No file progress recorded yet.",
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
                                            items = progress,
                                            key = { index, item -> "${index}_${item.fileId}" },
                                        ) { index, entry ->
                                            if (index > 0) HorizontalDivider()
                                            val file = filesById[entry.fileId]
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Text(
                                                    text = file?.displayName ?: "File #${entry.fileId}",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Text(
                                                    text = "${entry.completedCount} done",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        1 -> {
                            val err = snapshot.filesError
                            val files = snapshot.files
                            when {
                                err != null -> DialogErrorBox(message = err, onRetry = { reloadKey += 1 })
                                files.isEmpty() -> {
                                    Text(
                                        text = "No linked library files.",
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
                                            items = files,
                                            key = { _, file -> file.id },
                                        ) { index, file ->
                                            if (index > 0) HorizontalDivider()
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 8.dp),
                                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                            ) {
                                                Text(
                                                    text = file.displayName,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                val meta = listOfNotNull(
                                                    file.folderName?.takeIf { it.isNotBlank() },
                                                    file.slicedForModel?.takeIf { it.isNotBlank() },
                                                    file.fileSize.takeIf { it > 0L }?.let(::formatExtrasBytes),
                                                    file.printCount.takeIf { it > 0 }?.let {
                                                        if (it == 1) "1 print" else "$it prints"
                                                    },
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
                        else -> {
                            val err = snapshot.foldersError
                            val folders = snapshot.folders
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (canEdit) {
                                    FilledTonalButton(
                                        onClick = { showLinkFolderPicker = true },
                                        enabled = !isMutating,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = null,
                                            modifier = Modifier.size(ButtonDefaults.IconSize),
                                        )
                                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                        Text(text = "Link folder")
                                    }
                                }
                                when {
                                    err != null -> DialogErrorBox(message = err, onRetry = { reloadKey += 1 })
                                    folders.isEmpty() -> {
                                        Text(
                                            text = "No linked library folders.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    else -> {
                                        LazyColumn(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 260.dp),
                                        ) {
                                            itemsIndexed(
                                                items = folders,
                                                key = { _, folder -> folder.id },
                                            ) { index, folder ->
                                                if (index > 0) HorizontalDivider()
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Folder,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(20.dp),
                                                    )
                                                    Column(
                                                        modifier = Modifier.weight(1f),
                                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                                    ) {
                                                        Text(
                                                            text = folder.name,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            fontWeight = FontWeight.Medium,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                        val fileWord = if (folder.fileCount == 1) "file" else "files"
                                                        Text(
                                                            text = "${folder.fileCount} $fileWord",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                    }
                                                    if (canEdit) {
                                                        IconButton(
                                                            onClick = { unlinkingFolder = folder },
                                                            enabled = !isMutating,
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.LinkOff,
                                                                contentDescription = "Unlink ${folder.name}",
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
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = !isMutating) {
                Text(text = "Close")
            }
        },
    )

    val toUnlink = unlinkingFolder
    if (toUnlink != null) {
        ConfirmDialog(
            title = "Unlink folder?",
            body = "Unlink \"${toUnlink.name}\" from this project? The folder and its files will remain in the library.",
            confirmLabel = "Unlink",
            destructive = false,
            confirmEnabled = !isMutating,
            dismissEnabled = !isMutating,
            onDismiss = { if (!isMutating) unlinkingFolder = null },
            onConfirm = {
                if (isMutating) return@ConfirmDialog
                isMutating = true
                scope.launch {
                    actionError = null
                    try {
                        withContext(Dispatchers.IO) {
                            session.extras.setFolderProject(toUnlink.id, null)
                        }
                        unlinkingFolder = null
                        reloadKey += 1
                        onChanged()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        unlinkingFolder = null
                        actionError = extrasErrorMessage(e, "Failed to unlink folder.")
                    } finally {
                        isMutating = false
                    }
                }
            },
        )
    }

    if (showLinkFolderPicker) {
        LinkFolderPickerDialog(
            session = session,
            excludedFolderIds = remember(snapshot.folders) { snapshot.folders.map { it.id }.toSet() },
            isSubmitting = isMutating,
            onDismiss = { if (!isMutating) showLinkFolderPicker = false },
            onSelect = { folder ->
                scope.launch {
                    isMutating = true
                    actionError = null
                    try {
                        withContext(Dispatchers.IO) {
                            session.extras.setFolderProject(folder.id, projectId)
                        }
                        showLinkFolderPicker = false
                        reloadKey += 1
                        onChanged()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        showLinkFolderPicker = false
                        actionError = extrasErrorMessage(e, "Failed to link folder.")
                    } finally {
                        isMutating = false
                    }
                }
            },
        )
    }
}

@Composable
private fun LinkFolderPickerDialog(
    session: Session,
    excludedFolderIds: Set<Int>,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSelect: (LibraryFolder) -> Unit,
) {
    var folders by remember { mutableStateOf<List<Pair<LibraryFolder, String>>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var selectedFolderId by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(session, reloadKey, excludedFolderIds) {
        isLoading = true
        errorMessage = null
        try {
            val tree = withContext(Dispatchers.IO) { session.files.listFolders() }
            val flat = LibraryFolder.flatten(tree)
            val byId = flat.associateBy { it.id }
            val candidates = flat
                .filterNot { it.id in excludedFolderIds }
                .map { folder -> folder to buildFolderPath(folder, byId) }
                .sortedBy { it.second.lowercase(Locale.US) }
            folders = candidates
            if (selectedFolderId == null || candidates.none { it.first.id == selectedFolderId }) {
                selectedFolderId = candidates.firstOrNull()?.first?.id
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errorMessage = extrasErrorMessage(e, "Failed to load library folders.")
        } finally {
            isLoading = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Link library folder") },
        text = {
            val err = errorMessage
            when {
                isLoading -> DialogLoadingBox()
                err != null -> DialogErrorBox(message = err, onRetry = { reloadKey += 1 })
                folders.isEmpty() -> {
                    Text(
                        text = "No unlinked library folders available.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp),
                    ) {
                        items(items = folders, key = { it.first.id }) { (folder, path) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = !isSubmitting) {
                                        selectedFolderId = folder.id
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = selectedFolderId == folder.id,
                                    onClick = { selectedFolderId = folder.id },
                                    enabled = !isSubmitting,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = path,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val otherProject = folder.projectName?.takeIf { it.isNotBlank() }
                                    if (otherProject != null) {
                                        Text(
                                            text = "Currently linked to $otherProject",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (folders.isNotEmpty() && !isLoading && errorMessage == null) {
                Button(
                    enabled = !isSubmitting && selectedFolderId != null,
                    onClick = {
                        val chosen = folders.firstOrNull { it.first.id == selectedFolderId }?.first
                            ?: return@Button
                        onSelect(chosen)
                    },
                ) {
                    if (isSubmitting) ButtonSpinner()
                    Text(text = "Link")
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
internal fun AddProjectArchivesDialog(
    session: Session,
    projectId: Int,
    onAdded: () -> Unit,
    onDismiss: () -> Unit,
    existingArchiveIds: Set<Int> = emptySet(),
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var initialArchives by remember { mutableStateOf<List<ArchiveItem>>(emptyList()) }
    var displayedArchives by remember { mutableStateOf<List<ArchiveItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var selectedIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var isSubmitting by remember { mutableStateOf(false) }
    var submitError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(session, reloadKey, existingArchiveIds) {
        isLoading = true
        loadError = null
        try {
            val loaded = withContext(Dispatchers.IO) {
                session.archive.list(limit = 100)
            }.filterNot { it.id in existingArchiveIds }
            initialArchives = loaded
            if (query.trim().length < 2) {
                val q = query.trim().lowercase(Locale.US)
                displayedArchives = if (q.isEmpty()) {
                    loaded
                } else {
                    loaded.filter { it.displayName.lowercase(Locale.US).contains(q) }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = extrasErrorMessage(e, "Failed to load archives.")
        } finally {
            isLoading = false
        }
    }

    LaunchedEffect(session, query, existingArchiveIds, initialArchives, reloadKey) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            displayedArchives = initialArchives
            return@LaunchedEffect
        }
        if (trimmed.length < 2) {
            val lower = trimmed.lowercase(Locale.US)
            displayedArchives = initialArchives.filter {
                it.displayName.lowercase(Locale.US).contains(lower)
            }
            return@LaunchedEffect
        }
        delay(ARCHIVE_SEARCH_DEBOUNCE_MS)
        isLoading = true
        loadError = null
        try {
            val found = withContext(Dispatchers.IO) {
                session.archive.search(trimmed, limit = 50)
            }.filterNot { it.id in existingArchiveIds }
            displayedArchives = found
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = extrasErrorMessage(e, "Failed to search archives.")
        } finally {
            isLoading = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(text = "Add archives") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SearchField(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = "Search archives",
                )
                val err = loadError
                when {
                    isLoading -> DialogLoadingBox()
                    err != null -> DialogErrorBox(message = err, onRetry = { reloadKey += 1 })
                    displayedArchives.isEmpty() -> {
                        Text(
                            text = if (query.isBlank()) {
                                "No available archives to add."
                            } else {
                                "No matching archives found."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 280.dp),
                        ) {
                            items(items = displayedArchives, key = { it.id }) { archive ->
                                val checked = archive.id in selectedIds
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(enabled = !isSubmitting) {
                                            selectedIds = if (checked) {
                                                selectedIds - archive.id
                                            } else {
                                                selectedIds + archive.id
                                            }
                                        }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = {
                                            selectedIds = if (checked) {
                                                selectedIds - archive.id
                                            } else {
                                                selectedIds + archive.id
                                            }
                                        },
                                        enabled = !isSubmitting,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = archive.displayName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val meta = listOfNotNull(
                                            archive.filamentType?.takeIf { it.isNotBlank() },
                                            formatUtcShortDate(archive.completedAt ?: archive.createdAt),
                                            archive.projectName?.takeIf { it.isNotBlank() }?.let { "In $it" },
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
                enabled = !isSubmitting && selectedIds.isNotEmpty(),
                onClick = {
                    scope.launch {
                        isSubmitting = true
                        submitError = null
                        try {
                            withContext(Dispatchers.IO) {
                                session.extras.addArchives(projectId, selectedIds.toList())
                            }
                            isSubmitting = false
                            onAdded()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            isSubmitting = false
                            submitError = extrasErrorMessage(e, "Failed to add archives.")
                        }
                    }
                },
            ) {
                if (isSubmitting) ButtonSpinner()
                Text(text = if (selectedIds.isEmpty()) "Add" else "Add (${selectedIds.size})")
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
internal fun AddProjectQueueDialog(
    session: Session,
    projectId: Int,
    onAdded: () -> Unit,
    onDismiss: () -> Unit,
    existingQueueItemIds: Set<Int> = emptySet(),
) {
    val scope = rememberCoroutineScope()
    var queueItems by remember { mutableStateOf<List<QueueItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var selectedIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var isSubmitting by remember { mutableStateOf(false) }
    var submitError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(session, reloadKey, existingQueueItemIds) {
        isLoading = true
        loadError = null
        try {
            queueItems = withContext(Dispatchers.IO) {
                session.queue.listActive()
            }.filterNot { it.id in existingQueueItemIds }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = extrasErrorMessage(e, "Failed to load queue items.")
        } finally {
            isLoading = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(text = "Link queue items") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val err = loadError
                when {
                    isLoading -> DialogLoadingBox()
                    err != null -> DialogErrorBox(message = err, onRetry = { reloadKey += 1 })
                    queueItems.isEmpty() -> {
                        Text(
                            text = "No active queue items available to link to this project.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 280.dp),
                        ) {
                            items(items = queueItems, key = { it.id }) { item ->
                                val checked = item.id in selectedIds
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(enabled = !isSubmitting) {
                                            selectedIds = if (checked) {
                                                selectedIds - item.id
                                            } else {
                                                selectedIds + item.id
                                            }
                                        }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = {
                                            selectedIds = if (checked) {
                                                selectedIds - item.id
                                            } else {
                                                selectedIds + item.id
                                            }
                                        },
                                        enabled = !isSubmitting,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.displayName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val meta = listOfNotNull(
                                            item.printerName ?: item.targetModel?.let { "Any $it" },
                                            item.status.replace('_', ' ')
                                                .replaceFirstChar { it.titlecase(Locale.US) },
                                            item.projectName?.takeIf { it.isNotBlank() }?.let { "In $it" },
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
                enabled = !isSubmitting && selectedIds.isNotEmpty(),
                onClick = {
                    scope.launch {
                        isSubmitting = true
                        submitError = null
                        try {
                            withContext(Dispatchers.IO) {
                                session.extras.addProjectQueue(projectId, selectedIds.toList())
                            }
                            isSubmitting = false
                            onAdded()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            isSubmitting = false
                            submitError = extrasErrorMessage(e, "Failed to link queue items.")
                        }
                    }
                },
            ) {
                if (isSubmitting) ButtonSpinner()
                Text(text = if (selectedIds.isEmpty()) "Link" else "Link (${selectedIds.size})")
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
internal fun DialogLoadingBox() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(120.dp),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator()
    }
}

@Composable
internal fun DialogErrorBox(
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

@Composable
internal fun ButtonSpinner() {
    CircularProgressIndicator(
        modifier = Modifier.size(16.dp),
        strokeWidth = 2.dp,
        color = MaterialTheme.colorScheme.onPrimary,
    )
    Spacer(modifier = Modifier.width(8.dp))
}

private fun formatTimelineEventType(raw: String): String = raw.trim()
    .replace('_', ' ')
    .replace('-', ' ')
    .replaceFirstChar { it.titlecase(Locale.US) }

private fun buildFolderPath(folder: LibraryFolder, byId: Map<Int, LibraryFolder>): String {
    val parts = ArrayList<String>()
    val visited = HashSet<Int>()
    var current: LibraryFolder? = folder
    while (current != null && visited.add(current.id)) {
        parts.add(current.name)
        current = current.parentId?.let(byId::get)
    }
    parts.reverse()
    return parts.joinToString(" / ")
}

private fun formatExtrasBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}
