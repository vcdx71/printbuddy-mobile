package tech.printbuddy.mobile.phone.ui.files

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.LibraryFile
import tech.printbuddy.mobile.phone.data.model.LibraryFolder
import tech.printbuddy.mobile.phone.data.model.LibraryStats
import tech.printbuddy.mobile.phone.data.model.LibraryTag
import tech.printbuddy.mobile.phone.data.model.Printer
import tech.printbuddy.mobile.phone.data.model.asIntOrNull
import tech.printbuddy.mobile.phone.data.model.asList
import tech.printbuddy.mobile.phone.data.model.asNonBlankString
import tech.printbuddy.mobile.phone.data.model.asStringMap
import tech.printbuddy.mobile.phone.data.repo.AddToQueueResult
import tech.printbuddy.mobile.phone.ui.common.ConfirmDialog
import tech.printbuddy.mobile.phone.ui.common.MetricTile
import tech.printbuddy.mobile.phone.ui.printers.PrinterAvatar
import tech.printbuddy.mobile.phone.ui.printers.providerDisplayName
import tech.printbuddy.mobile.phone.ui.webimport.openExternalUrl
import java.util.Locale

private data class ParsedVariantMember(
    val libraryFileId: Int,
    val filename: String,
    val targetModel: String?,
    val position: Int,
)

private data class ParsedVariantGroup(
    val id: Int,
    val name: String,
    val members: List<ParsedVariantMember>,
)

private fun parseVariantGroup(
    map: Map<String, Any?>,
    fallbackId: Int,
    availableById: Map<Int, LibraryFile>,
): ParsedVariantGroup {
    val members = map["members"].asList()
        .mapNotNull { entry ->
            val m = entry.asStringMap() ?: return@mapNotNull null
            val fileId = m["library_file_id"].asIntOrNull()
                ?: m["file_id"].asIntOrNull()
                ?: return@mapNotNull null
            val fallback = availableById[fileId]
            ParsedVariantMember(
                libraryFileId = fileId,
                filename = m["filename"].asNonBlankString()
                    ?: fallback?.displayName
                    ?: "File #$fileId",
                targetModel = m["target_model"].asNonBlankString()
                    ?: fallback?.slicedForModel,
                position = m["position"].asIntOrNull() ?: Int.MAX_VALUE,
            )
        }
        .sortedWith(compareBy<ParsedVariantMember> { it.position }.thenBy { it.libraryFileId })
    return ParsedVariantGroup(
        id = map["id"].asIntOrNull() ?: fallbackId,
        name = map["name"].asNonBlankString().orEmpty(),
        members = members,
    )
}

@Composable
fun ManageTagsDialog(
    session: Session,
    tags: List<LibraryTag>,
    canEdit: Boolean,
    onTagsChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var localTags by remember(tags) {
        mutableStateOf(tags.sortedBy { it.name.lowercase(Locale.US) })
    }
    var newTagName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var renamingTag by remember { mutableStateOf<LibraryTag?>(null) }
    var deletingTag by remember { mutableStateOf<LibraryTag?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Manage tags") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (canEdit) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = newTagName,
                            onValueChange = { newTagName = it },
                            label = { Text("New tag") },
                            singleLine = true,
                            enabled = !busy,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Words,
                                imeAction = ImeAction.Done,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalIconButton(
                            enabled = !busy && newTagName.trim().isNotEmpty(),
                            onClick = {
                                val trimmed = newTagName.trim()
                                scope.launch {
                                    busy = true
                                    errorMessage = null
                                    try {
                                        val created = session.files.createTag(trimmed)
                                        localTags = (localTags.filterNot { it.id == created.id } + created)
                                            .sortedBy { it.name.lowercase(Locale.US) }
                                        newTagName = ""
                                        onTagsChanged()
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        errorMessage = formatFilesError(e, "Could not create tag.")
                                    } finally {
                                        busy = false
                                    }
                                }
                            },
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Add tag")
                        }
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                if (localTags.isEmpty()) {
                    Text(
                        text = "No tags yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        localTags.forEach { tag ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 10.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Label,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = tag.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (tag.fileCount > 0) {
                                            Text(
                                                text = if (tag.fileCount == 1) "1 file" else "${tag.fileCount} files",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    if (canEdit) {
                                        IconButton(
                                            enabled = !busy,
                                            onClick = { renamingTag = tag },
                                            modifier = Modifier.size(36.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = "Rename tag",
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        IconButton(
                                            enabled = !busy,
                                            onClick = { deletingTag = tag },
                                            modifier = Modifier.size(36.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Delete,
                                                contentDescription = "Delete tag",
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
            TextButton(enabled = !busy, onClick = onDismiss) {
                Text("Done")
            }
        },
    )

    val tagToRename = renamingTag
    if (tagToRename != null) {
        var draft by remember(tagToRename.id) { mutableStateOf(tagToRename.name) }
        var renameError by remember(tagToRename.id) { mutableStateOf<String?>(null) }
        var renaming by remember(tagToRename.id) { mutableStateOf(false) }
        val trimmed = draft.trim()
        AlertDialog(
            onDismissRequest = { if (!renaming) renamingTag = null },
            title = { Text("Rename tag") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("Tag name") },
                    singleLine = true,
                    enabled = !renaming,
                    isError = renameError != null,
                    supportingText = renameError?.let { msg -> { Text(msg) } },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    enabled = !renaming && trimmed.isNotEmpty() && trimmed != tagToRename.name.trim(),
                    onClick = {
                        scope.launch {
                            renaming = true
                            renameError = null
                            try {
                                val updated = session.files.renameTag(tagToRename.id, trimmed)
                                localTags = (localTags.filterNot { it.id == updated.id } + updated)
                                    .sortedBy { it.name.lowercase(Locale.US) }
                                renamingTag = null
                                onTagsChanged()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                renameError = formatFilesError(e, "Could not rename tag.")
                            } finally {
                                renaming = false
                            }
                        }
                    },
                ) {
                    if (renaming) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text("Rename")
                }
            },
            dismissButton = {
                TextButton(enabled = !renaming, onClick = { renamingTag = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    val tagToDelete = deletingTag
    if (tagToDelete != null) {
        ConfirmDialog(
            title = "Delete tag?",
            body = "Remove tag \"${tagToDelete.name}\" from all files?",
            confirmLabel = "Delete",
            destructive = true,
            onDismiss = { deletingTag = null },
            onConfirm = {
                deletingTag = null
                scope.launch {
                    busy = true
                    errorMessage = null
                    try {
                        session.files.deleteTag(tagToDelete.id)
                        localTags = localTags.filterNot { it.id == tagToDelete.id }
                        onTagsChanged()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        errorMessage = formatFilesError(e, "Could not delete tag.")
                    } finally {
                        busy = false
                    }
                }
            },
        )
    }
}

@Composable
fun BulkAssignTagsDialog(
    session: Session,
    fileIds: List<Int>,
    tags: List<LibraryTag>,
    onDone: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val sortedTags = remember(tags) { tags.sortedBy { it.name.lowercase(Locale.US) } }
    var selectedTagIds by remember(fileIds) { mutableStateOf<Set<Int>>(emptySet()) }
    var action by remember(fileIds) { mutableStateOf("add") }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val canSubmit = !busy &&
        fileIds.isNotEmpty() &&
        (selectedTagIds.isNotEmpty() || action == "replace")

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = {
            Text(
                text = if (fileIds.size == 1) "Edit tags" else "Edit tags (${fileIds.size} files)",
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("add" to "Add", "remove" to "Remove", "replace" to "Replace").forEach { (key, label) ->
                        FilterChip(
                            selected = action == key,
                            enabled = !busy,
                            onClick = { action = key },
                            label = { Text(label) },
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

                if (sortedTags.isEmpty()) {
                    Text(
                        text = "No tags available. Create a tag first.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        sortedTags.forEach { tag ->
                            val checked = tag.id in selectedTagIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = !busy) {
                                        selectedTagIds = if (checked) {
                                            selectedTagIds - tag.id
                                        } else {
                                            selectedTagIds + tag.id
                                        }
                                    }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked,
                                    enabled = !busy,
                                    onCheckedChange = {
                                        selectedTagIds = if (it) {
                                            selectedTagIds + tag.id
                                        } else {
                                            selectedTagIds - tag.id
                                        }
                                    },
                                )
                                Text(
                                    text = tag.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                if (action == "replace" && selectedTagIds.isEmpty()) {
                    Text(
                        text = "No tags selected — all existing tags will be cleared.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = canSubmit,
                onClick = {
                    scope.launch {
                        busy = true
                        errorMessage = null
                        try {
                            session.files.bulkAssignTags(
                                fileIds = fileIds,
                                tagIds = selectedTagIds.toList(),
                                action = action,
                            )
                            onDone()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            errorMessage = formatFilesError(e, "Could not update tags.")
                        } finally {
                            busy = false
                        }
                    }
                },
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
fun VariantGroupDialog(
    session: Session,
    groupId: Int,
    availableFiles: List<LibraryFile>,
    canEdit: Boolean,
    onChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val availableById = remember(availableFiles) { availableFiles.associateBy { it.id } }

    var group by remember(groupId) { mutableStateOf<ParsedVariantGroup?>(null) }
    var nameDraft by remember(groupId) { mutableStateOf("") }
    var loading by remember(groupId) { mutableStateOf(true) }
    var notFound by remember(groupId) { mutableStateOf(false) }
    var busy by remember(groupId) { mutableStateOf(false) }
    var errorMessage by remember(groupId) { mutableStateOf<String?>(null) }
    var reloadNonce by remember(groupId) { mutableIntStateOf(0) }

    var showAddMemberPicker by remember { mutableStateOf(false) }
    var removingMember by remember { mutableStateOf<ParsedVariantMember?>(null) }
    var confirmDeleteGroup by remember { mutableStateOf(false) }

    LaunchedEffect(session, groupId, reloadNonce) {
        loading = true
        errorMessage = null
        notFound = false
        try {
            val raw = session.files.getVariantGroup(groupId)
            if (raw == null) {
                group = null
                notFound = true
            } else {
                val parsed = parseVariantGroup(raw, groupId, availableById)
                group = parsed
                nameDraft = parsed.name
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errorMessage = formatFilesError(e, "Could not load variant group.")
        } finally {
            loading = false
        }
    }

    val currentGroup = group
    val memberIds = remember(currentGroup) {
        currentGroup?.members?.map { it.libraryFileId }?.toSet().orEmpty()
    }
    val addCandidates = remember(availableFiles, memberIds) {
        availableFiles
            .filter { it.id !in memberIds && it.variantGroupId == null }
            .sortedBy { it.displayName.lowercase(Locale.US) }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Variant group") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                when {
                    loading && currentGroup == null -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        }
                    }
                    notFound -> {
                        Text(
                            text = "This variant group no longer exists.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    currentGroup == null -> {
                        TextButton(onClick = { reloadNonce++ }) {
                            Text("Retry")
                        }
                    }
                    else -> {
                        val trimmedName = nameDraft.trim()
                        val nameDirty = trimmedName != currentGroup.name.trim()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = nameDraft,
                                onValueChange = { nameDraft = it },
                                label = { Text("Group name") },
                                singleLine = true,
                                readOnly = !canEdit,
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                            )
                            if (canEdit && nameDirty) {
                                TextButton(
                                    enabled = !busy && trimmedName.isNotEmpty(),
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            errorMessage = null
                                            try {
                                                val updated = session.files.updateVariantGroup(
                                                    groupId = groupId,
                                                    name = trimmedName,
                                                )
                                                val parsed = parseVariantGroup(updated, groupId, availableById)
                                                group = parsed
                                                nameDraft = parsed.name
                                                onChanged()
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (e: Exception) {
                                                errorMessage = formatFilesError(e, "Could not rename group.")
                                            } finally {
                                                busy = false
                                            }
                                        }
                                    },
                                ) {
                                    Text("Save")
                                }
                            }
                        }

                        Text(
                            text = "Members (${currentGroup.members.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            currentGroup.members.forEach { member ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                text = member.filename,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            member.targetModel?.let { model ->
                                                SmallFileBadge(
                                                    text = model,
                                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        if (canEdit) {
                                            IconButton(
                                                enabled = !busy,
                                                onClick = { removingMember = member },
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.RemoveCircleOutline,
                                                    contentDescription = "Remove member",
                                                    tint = MaterialTheme.colorScheme.error,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (canEdit) {
                            if (currentGroup.members.size <= 2) {
                                Text(
                                    text = "Removing a file will dissolve this group.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            OutlinedButton(
                                enabled = !busy && addCandidates.isNotEmpty(),
                                onClick = { showAddMemberPicker = true },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    if (addCandidates.isEmpty()) {
                                        "No eligible files in view"
                                    } else {
                                        "Add member"
                                    },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = onDismiss) {
                Text("Close")
            }
        },
        dismissButton = {
            if (canEdit && currentGroup != null) {
                TextButton(
                    enabled = !busy,
                    onClick = { confirmDeleteGroup = true },
                ) {
                    Text("Ungroup", color = MaterialTheme.colorScheme.error)
                }
            }
        },
    )

    if (showAddMemberPicker) {
        AlertDialog(
            onDismissRequest = { if (!busy) showAddMemberPicker = false },
            title = { Text("Add variant member") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    addCandidates.forEach { file ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = !busy) {
                                    showAddMemberPicker = false
                                    scope.launch {
                                        busy = true
                                        errorMessage = null
                                        try {
                                            val updated = session.files.addVariantGroupMember(
                                                groupId = groupId,
                                                fileId = file.id,
                                            )
                                            val parsed = parseVariantGroup(updated, groupId, availableById)
                                            group = parsed
                                            onChanged()
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            errorMessage = formatFilesError(e, "Could not add member.")
                                        } finally {
                                            busy = false
                                        }
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = file.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                file.slicedForModel?.let { model ->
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
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showAddMemberPicker = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    val memberToRemove = removingMember
    if (memberToRemove != null && currentGroup != null) {
        val dissolves = currentGroup.members.size <= 2
        ConfirmDialog(
            title = "Remove from group?",
            body = if (dissolves) {
                "Remove \"${memberToRemove.filename}\"? Because fewer than two files will remain, the variant group will be dissolved. No files are deleted."
            } else {
                "Remove \"${memberToRemove.filename}\" from this variant group? The file itself stays in your library."
            },
            confirmLabel = "Remove",
            destructive = true,
            onDismiss = { removingMember = null },
            onConfirm = {
                removingMember = null
                scope.launch {
                    busy = true
                    errorMessage = null
                    try {
                        session.files.removeVariantGroupMember(groupId, memberToRemove.libraryFileId)
                        onChanged()
                        if (dissolves) {
                            onDismiss()
                        } else {
                            reloadNonce++
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        errorMessage = formatFilesError(e, "Could not remove member.")
                    } finally {
                        busy = false
                    }
                }
            },
        )
    }

    if (confirmDeleteGroup) {
        ConfirmDialog(
            title = "Ungroup variants?",
            body = "Remove this variant group? All files will remain in your library.",
            confirmLabel = "Ungroup",
            destructive = true,
            onDismiss = { confirmDeleteGroup = false },
            onConfirm = {
                confirmDeleteGroup = false
                scope.launch {
                    busy = true
                    errorMessage = null
                    try {
                        session.files.deleteVariantGroup(groupId)
                        onChanged()
                        onDismiss()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        errorMessage = formatFilesError(e, "Could not delete variant group.")
                    } finally {
                        busy = false
                    }
                }
            },
        )
    }
}

@Composable
fun CreateVariantGroupDialog(
    session: Session,
    fileIds: List<Int>,
    onCreated: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Group variants") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Group ${fileIds.size} selected files as printer-model variants of the same model.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Group name (optional)") },
                    singleLine = true,
                    enabled = !busy,
                    isError = errorMessage != null,
                    supportingText = errorMessage?.let { msg -> { Text(msg) } },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (fileIds.size < 2) {
                    Text(
                        text = "Select at least 2 files to create a variant group.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && fileIds.size >= 2,
                onClick = {
                    scope.launch {
                        busy = true
                        errorMessage = null
                        try {
                            session.files.createVariantGroup(
                                fileIds = fileIds,
                                name = name.trim().takeIf { it.isNotEmpty() },
                            )
                            onCreated()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            errorMessage = formatFilesError(e, "Could not create variant group.")
                        } finally {
                            busy = false
                        }
                    }
                },
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
fun FileDetailDialog(
    session: Session,
    fileId: Int,
    canEdit: Boolean,
    onChanged: () -> Unit,
    onDismiss: () -> Unit,
    fileName: String? = null,
    variantGroupId: Int? = null,
    variantGroupLabel: String? = null,
    onOpenVariantGroup: ((Int) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var loading by remember(fileId) { mutableStateOf(true) }
    var loaded by remember(fileId) { mutableStateOf(false) }
    var reloadNonce by remember(fileId) { mutableIntStateOf(0) }
    var errorMessage by remember(fileId) { mutableStateOf<String?>(null) }

    var initialNotes by remember(fileId) { mutableStateOf("") }
    var initialExternalUrl by remember(fileId) { mutableStateOf("") }
    var notesDraft by remember(fileId) { mutableStateOf("") }
    var externalUrlDraft by remember(fileId) { mutableStateOf("") }
    var sourceUrl by remember(fileId) { mutableStateOf<String?>(null) }
    var photos by remember(fileId) { mutableStateOf<List<String>>(emptyList()) }

    var saving by remember(fileId) { mutableStateOf(false) }
    var uploadingPhoto by remember(fileId) { mutableStateOf(false) }
    var photoUploadJob by remember(fileId) { mutableStateOf<Job?>(null) }
    var deletingPhoto by remember { mutableStateOf<String?>(null) }
    var previewPhotoUrl by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(session, fileId, reloadNonce) {
        loading = true
        errorMessage = null
        try {
            val detail = session.files.getFile(fileId)
            val notes = detail.notes.orEmpty()
            val ext = detail.externalUrl.orEmpty()
            initialNotes = notes.trim()
            initialExternalUrl = ext.trim()
            notesDraft = notes
            externalUrlDraft = ext
            sourceUrl = detail.sourceUrl
            photos = detail.photos
            loaded = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errorMessage = formatFilesError(e, "Could not load file details.")
        } finally {
            loading = false
        }
    }

    DisposableEffect(fileId) {
        onDispose { photoUploadJob?.cancel() }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null || uploadingPhoto) return@rememberLauncherForActivityResult
        photoUploadJob?.cancel()
        uploadingPhoto = true
        errorMessage = null
        photoUploadJob = scope.launch {
            try {
                val (name, size, mime) = withContext(Dispatchers.IO) {
                    val (resolvedName, resolvedSize) = resolveDocumentMeta(
                        context = context,
                        uri = uri,
                        fallbackName = "photo.jpg",
                    )
                    Triple(resolvedName, resolvedSize, context.contentResolver.getType(uri))
                }
                val updated = withContext(Dispatchers.IO) {
                    session.files.addFilePhoto(
                        fileId = fileId,
                        contentResolver = context.contentResolver,
                        uri = uri,
                        fileName = name,
                        contentType = mime ?: "image/jpeg",
                        contentLength = size,
                    )
                }
                photos = updated
                onChanged()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorMessage = formatFilesError(e, "Could not upload photo.")
            } finally {
                uploadingPhoto = false
                photoUploadJob = null
            }
        }
    }

    val trimmedNotes = notesDraft.trim()
    val trimmedUrl = externalUrlDraft.trim()
    val isDirty = loaded && (trimmedNotes != initialNotes || trimmedUrl != initialExternalUrl)
    val isBusy = saving || uploadingPhoto

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = {
            Text(
                text = fileName?.takeIf { it.isNotBlank() } ?: "File details",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                when {
                    loading && !loaded -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        }
                    }
                    !loaded -> {
                        TextButton(onClick = { reloadNonce++ }) {
                            Text("Retry")
                        }
                    }
                    else -> {
                        if (variantGroupId != null && onOpenVariantGroup != null) {
                            FilledTonalButton(
                                enabled = !isBusy,
                                onClick = { onOpenVariantGroup(variantGroupId) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Layers,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = variantGroupLabel?.takeIf { it.isNotBlank() }
                                        ?: "Manage variant group",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        OutlinedTextField(
                            value = notesDraft,
                            onValueChange = { notesDraft = it },
                            label = { Text("Notes") },
                            placeholder = { Text(if (canEdit) "Add notes…" else "No notes") },
                            readOnly = !canEdit,
                            enabled = !saving,
                            minLines = 2,
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        OutlinedTextField(
                            value = externalUrlDraft,
                            onValueChange = { externalUrlDraft = it },
                            label = { Text("External URL") },
                            placeholder = { Text("https://…") },
                            singleLine = true,
                            readOnly = !canEdit,
                            enabled = !saving,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Done,
                            ),
                            trailingIcon = if (trimmedUrl.toHttpUrlOrNull() != null) {
                                {
                                    IconButton(
                                        onClick = {
                                            openExternalUrl(context, trimmedUrl) { msg ->
                                                errorMessage = msg
                                            }
                                        },
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                            contentDescription = "Open link",
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        val cleanSource = sourceUrl?.trim()?.takeIf { it.isNotEmpty() }
                        if (cleanSource != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Source",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = cleanSource,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (cleanSource.toHttpUrlOrNull() != null) {
                                    IconButton(
                                        onClick = {
                                            openExternalUrl(context, cleanSource) { msg ->
                                                errorMessage = msg
                                            }
                                        },
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                            contentDescription = "Open source",
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (photos.isEmpty()) "Photos" else "Photos (${photos.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            if (canEdit) {
                                TextButton(
                                    enabled = !isBusy,
                                    onClick = { photoPicker.launch(arrayOf("image/*")) },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AddAPhoto,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Add photo")
                                }
                            }
                        }

                        if (uploadingPhoto) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Uploading photo…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }

                        if (photos.isEmpty() && !uploadingPhoto) {
                            Text(
                                text = "No photos attached.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else if (photos.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                photos.forEach { photoName ->
                                    val url = session.files.photoUrl(fileId, photoName)
                                    var failed by remember(url) { mutableStateOf(false) }
                                    Box(
                                        modifier = Modifier
                                            .size(96.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                            .clickable(enabled = !failed && url.isNotBlank()) {
                                                previewPhotoUrl = url
                                            },
                                    ) {
                                        if (failed || url.isBlank()) {
                                            Icon(
                                                imageVector = Icons.Rounded.BrokenImage,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier
                                                    .align(Alignment.Center)
                                                    .size(28.dp),
                                            )
                                        } else {
                                            AsyncImage(
                                                model = url,
                                                contentDescription = photoName,
                                                imageLoader = session.imageLoader,
                                                contentScale = ContentScale.Crop,
                                                onError = { failed = true },
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                        if (canEdit) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(4.dp)
                                                    .size(24.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.Black.copy(alpha = 0.6f))
                                                    .clickable(enabled = !isBusy) {
                                                        deletingPhoto = photoName
                                                    },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = "Delete photo",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(14.dp),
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
        },
        confirmButton = {
            if (canEdit && isDirty) {
                Button(
                    enabled = !isBusy,
                    onClick = {
                        val notesChanged = trimmedNotes != initialNotes
                        val urlChanged = trimmedUrl != initialExternalUrl
                        scope.launch {
                            saving = true
                            errorMessage = null
                            try {
                                session.files.updateFile(
                                    fileId = fileId,
                                    notes = if (notesChanged) trimmedNotes else null,
                                    externalUrl = if (urlChanged) trimmedUrl else null,
                                )
                                initialNotes = trimmedNotes
                                initialExternalUrl = trimmedUrl
                                onChanged()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                errorMessage = formatFilesError(e, "Could not save file details.")
                            } finally {
                                saving = false
                            }
                        }
                    },
                ) {
                    if (saving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text("Save")
                }
            } else {
                TextButton(enabled = !isBusy, onClick = onDismiss) {
                    Text("Close")
                }
            }
        },
        dismissButton = {
            if (canEdit && isDirty) {
                TextButton(enabled = !isBusy, onClick = onDismiss) {
                    Text("Close")
                }
            }
        },
    )

    val photoToDelete = deletingPhoto
    if (photoToDelete != null) {
        ConfirmDialog(
            title = "Delete photo?",
            body = "Permanently remove this photo from the file?",
            confirmLabel = "Delete",
            destructive = true,
            onDismiss = { deletingPhoto = null },
            onConfirm = {
                deletingPhoto = null
                scope.launch {
                    saving = true
                    errorMessage = null
                    try {
                        photos = session.files.deleteFilePhoto(fileId, photoToDelete)
                        onChanged()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        errorMessage = formatFilesError(e, "Could not delete photo.")
                    } finally {
                        saving = false
                    }
                }
            },
        )
    }

    val fullUrl = previewPhotoUrl
    if (fullUrl != null) {
        Dialog(onDismissRequest = { previewPhotoUrl = null }) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    AsyncImage(
                        model = fullUrl,
                        contentDescription = "File photo",
                        imageLoader = session.imageLoader,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 460.dp),
                    )
                    IconButton(
                        onClick = { previewPhotoUrl = null },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f)),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close preview",
                            tint = Color.White,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PrinterPickerDialog(
    session: Session,
    onPick: (Int, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var printers by remember(session) { mutableStateOf<List<Printer>>(emptyList()) }
    var loading by remember(session) { mutableStateOf(true) }
    var errorMessage by remember(session) { mutableStateOf<String?>(null) }
    var reloadNonce by remember(session) { mutableIntStateOf(0) }

    LaunchedEffect(session, reloadNonce) {
        loading = true
        errorMessage = null
        try {
            printers = session.printers.list()
                .sortedBy { it.name.lowercase(Locale.US) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errorMessage = formatFilesError(e, "Could not load printers.")
        } finally {
            loading = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose printer storage") },
        text = {
            when {
                loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    }
                }
                errorMessage != null -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        TextButton(onClick = { reloadNonce++ }) {
                            Text("Retry")
                        }
                    }
                }
                printers.isEmpty() -> {
                    Text(
                        text = "No printers configured.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        printers.forEach { printer ->
                            val canBrowse = printer.traits().canBrowseFiles
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = canBrowse) {
                                        onPick(printer.id, printer.name)
                                    },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    PrinterAvatar(
                                        printer = printer,
                                        session = session,
                                        size = 36.dp,
                                        cornerRadius = 8.dp,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = printer.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (canBrowse) {
                                                MaterialTheme.colorScheme.onSurface
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val subtitle = if (!canBrowse) {
                                            "Storage browsing unavailable"
                                        } else {
                                            printer.model ?: providerDisplayName(printer.provider)
                                        }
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
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

private sealed interface MoveDestination {
    data object Root : MoveDestination
    data class Folder(val id: Int) : MoveDestination
}

@Composable
fun BulkMoveDialog(
    folders: List<LibraryFolder>,
    onPickFolder: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    val destinations = remember(folders) {
        flattenFoldersWithDepth(folders).filter { (folder, _) ->
            !folder.isExternal && !folder.externalReadonly && folder.canWrite
        }
    }
    val writableFolderIds = remember(destinations) {
        destinations.mapTo(HashSet()) { it.first.id }
    }
    var selected by remember { mutableStateOf<MoveDestination?>(MoveDestination.Root) }
    var selectionInvalidated by remember { mutableStateOf(false) }

    LaunchedEffect(writableFolderIds) {
        val current = selected
        if (current is MoveDestination.Folder && current.id !in writableFolderIds) {
            selected = null
            selectionInvalidated = true
        }
    }

    val validSelection = when (val current = selected) {
        null -> null
        MoveDestination.Root -> MoveDestination.Root
        is MoveDestination.Folder -> current.takeIf { it.id in writableFolderIds }
    }
    val showInvalidatedNote = selectionInvalidated ||
        (selected is MoveDestination.Folder && validSelection == null)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move selected files") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (showInvalidatedNote) {
                    Text(
                        text = "The previously selected folder is no longer available. Pick another destination.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                DestinationRow(
                    label = "Root",
                    depth = 0,
                    isCurrent = false,
                    selected = validSelection == MoveDestination.Root,
                    enabled = true,
                    onClick = {
                        selected = MoveDestination.Root
                        selectionInvalidated = false
                    },
                )
                destinations.forEach { (folder, depth) ->
                    DestinationRow(
                        label = folder.name,
                        depth = depth + 1,
                        isCurrent = false,
                        selected = (validSelection as? MoveDestination.Folder)?.id == folder.id,
                        enabled = true,
                        onClick = {
                            selected = MoveDestination.Folder(folder.id)
                            selectionInvalidated = false
                        },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = validSelection != null,
                onClick = {
                    val target = validSelection ?: return@Button
                    onPickFolder(
                        when (target) {
                            MoveDestination.Root -> null
                            is MoveDestination.Folder -> target.id
                        },
                    )
                },
            ) {
                Text("Move")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
fun BulkQueueDialog(
    session: Session,
    fileIds: List<Int>,
    onQueued: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var printers by remember(session) { mutableStateOf<List<Printer>>(emptyList()) }
    var loadingPrinters by remember(session) { mutableStateOf(true) }
    var selectedPrinterId by remember(fileIds) { mutableStateOf<Int?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var partialResult by remember { mutableStateOf<AddToQueueResult?>(null) }

    LaunchedEffect(session) {
        loadingPrinters = true
        printers = try {
            session.printers.list().sortedBy { it.name.lowercase(Locale.US) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        } finally {
            loadingPrinters = false
        }
    }

    val result = partialResult
    if (result != null) {
        AlertDialog(
            onDismissRequest = onQueued,
            title = { Text("Added to queue") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Queued ${result.addedCount} of ${fileIds.size} file${if (fileIds.size == 1) "" else "s"}.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (result.rejections.isNotEmpty()) {
                        Text(
                            text = "Skipped:",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        result.rejections.forEach { reason ->
                            Text(
                                text = "• $reason",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = onQueued) {
                    Text("Done")
                }
            },
        )
        return
    }

    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        title = {
            Text(
                if (fileIds.size == 1) "Add 1 file to queue" else "Add ${fileIds.size} files to queue",
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Text(
                    text = "Target printer",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !submitting) { selectedPrinterId = null }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = selectedPrinterId == null,
                        onClick = { if (!submitting) selectedPrinterId = null },
                    )
                    Text("Any compatible printer (auto)", style = MaterialTheme.typography.bodyMedium)
                }
                if (loadingPrinters) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(vertical = 6.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(
                            text = "Loading printers…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    printers.forEach { printer ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = !submitting) { selectedPrinterId = printer.id }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selectedPrinterId == printer.id,
                                onClick = { if (!submitting) selectedPrinterId = printer.id },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = printer.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                printer.model?.let { model ->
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
            }
        },
        confirmButton = {
            Button(
                enabled = !submitting && fileIds.isNotEmpty(),
                onClick = {
                    scope.launch {
                        submitting = true
                        errorMessage = null
                        try {
                            val outcome = session.files.bulkAddToQueue(
                                fileIds = fileIds,
                                printerId = selectedPrinterId,
                            )
                            if (outcome.rejections.isEmpty()) {
                                onQueued()
                            } else {
                                partialResult = outcome
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            errorMessage = formatFilesError(e, "Could not add files to queue.")
                        } finally {
                            submitting = false
                        }
                    }
                },
            ) {
                if (submitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text("Add to queue")
            }
        },
        dismissButton = {
            TextButton(enabled = !submitting, onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
internal fun LibraryStatsDialog(
    session: Session,
    onDismiss: () -> Unit,
) {
    var stats by remember(session) { mutableStateOf<LibraryStats?>(null) }
    var loading by remember(session) { mutableStateOf(true) }
    var errorMessage by remember(session) { mutableStateOf<String?>(null) }
    var reloadNonce by remember(session) { mutableIntStateOf(0) }

    LaunchedEffect(session, reloadNonce) {
        loading = true
        errorMessage = null
        try {
            stats = session.files.getStats()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errorMessage = formatFilesError(e, "Could not load library stats.")
        } finally {
            loading = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Library storage") },
        text = {
            val current = stats
            when {
                loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    }
                }
                errorMessage != null -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        TextButton(onClick = { reloadNonce++ }) {
                            Text("Retry")
                        }
                    }
                }
                current != null -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MetricTile(
                                label = "Files",
                                value = current.totalFiles.toString(),
                                icon = Icons.Rounded.ViewInAr,
                                modifier = Modifier.weight(1f),
                            )
                            MetricTile(
                                label = "Folders",
                                value = current.totalFolders.toString(),
                                icon = Icons.Rounded.Folder,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MetricTile(
                                label = "Used",
                                value = formatFileSize(current.totalSizeBytes),
                                icon = Icons.Rounded.SdStorage,
                                modifier = Modifier.weight(1f),
                            )
                            current.freeBytes?.let { free ->
                                MetricTile(
                                    label = "Free",
                                    value = formatFileSize(free),
                                    icon = Icons.Rounded.SdStorage,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}
