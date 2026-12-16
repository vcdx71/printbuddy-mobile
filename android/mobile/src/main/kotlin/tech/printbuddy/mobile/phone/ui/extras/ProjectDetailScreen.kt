package tech.printbuddy.mobile.phone.ui.extras

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.ArchivePreview
import tech.printbuddy.mobile.phone.data.model.ProjectBomItem
import tech.printbuddy.mobile.phone.data.model.ProjectBomItemInput
import tech.printbuddy.mobile.phone.data.model.ProjectDetail
import tech.printbuddy.mobile.phone.data.model.QueueItem
import tech.printbuddy.mobile.phone.data.model.QueueItemStatusKind
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.ui.common.ConfirmDialog
import tech.printbuddy.mobile.phone.ui.common.ErrorState
import tech.printbuddy.mobile.phone.ui.common.FilamentSwatch
import tech.printbuddy.mobile.phone.ui.common.LoadingState
import tech.printbuddy.mobile.phone.ui.common.MetricTile
import tech.printbuddy.mobile.phone.ui.common.SectionHeader
import tech.printbuddy.mobile.phone.ui.common.StatusChip
import java.util.Locale

private sealed interface OptionalListResult<out T> {
    data class Loaded<T>(val items: List<T>) : OptionalListResult<T>
    data object Unavailable : OptionalListResult<Nothing>
    data class Failed(val message: String) : OptionalListResult<Nothing>
}

private suspend fun <T> loadOptionalList(
    fallbackError: String,
    block: suspend () -> List<T>,
): OptionalListResult<T> = try {
    OptionalListResult.Loaded(block())
} catch (e: CancellationException) {
    throw e
} catch (e: ApiException) {
    if (e.isRouteAbsent || e.isForbidden) {
        OptionalListResult.Unavailable
    } else {
        OptionalListResult.Failed(extrasErrorMessage(e, fallbackError))
    }
} catch (e: Exception) {
    OptionalListResult.Failed(extrasErrorMessage(e, fallbackError))
}

@Composable
fun ProjectDetailScreen(
    session: Session,
    projectId: Int,
    currentUser: CurrentUser?,
    onBack: () -> Unit,
    onOpenArchive: (Int) -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val canEdit = remember(session.profile.authMode, currentUser) {
        allowsProjectUpdate(session, currentUser)
    }

    var project by remember { mutableStateOf<ProjectDetail?>(null) }
    var bomItems by remember { mutableStateOf<List<ProjectBomItem>>(emptyList()) }
    var bomUnavailable by remember { mutableStateOf(false) }
    var archives by remember { mutableStateOf<List<ArchivePreview>>(emptyList()) }
    var queueItems by remember { mutableStateOf<List<QueueItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var activeRequestId by remember { mutableIntStateOf(0) }
    var busyBomIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var isMutating by remember { mutableStateOf(false) }

    var showEditDialog by remember { mutableStateOf(false) }
    var editError by remember { mutableStateOf<String?>(null) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showAddBomDialog by remember { mutableStateOf(false) }
    var editingBomItem by remember { mutableStateOf<ProjectBomItem?>(null) }
    var bomDialogError by remember { mutableStateOf<String?>(null) }
    var deletingBomItem by remember { mutableStateOf<ProjectBomItem?>(null) }
    var unlinkingArchive by remember { mutableStateOf<ArchivePreview?>(null) }

    suspend fun loadDetail(refreshing: Boolean, reset: Boolean) {
        val reqId = ++activeRequestId
        if (reset) {
            project = null
            bomItems = emptyList()
            bomUnavailable = false
            archives = emptyList()
            queueItems = emptyList()
            isLoading = true
            isRefreshing = false
        } else if (refreshing) {
            isRefreshing = true
        } else if (project == null) {
            isLoading = true
        }
        errorMessage = null

        var snackbarError: String? = null
        try {
            val loaded = coroutineScope {
                val detailDef = async { session.extras.getProject(projectId) }
                val bomDef = async {
                    loadOptionalList("Failed to load BOM.") {
                        session.extras.getProjectBom(projectId)
                    }
                }
                val archivesDef = async {
                    loadOptionalList("Failed to load linked archives.") {
                        session.extras.getProjectArchives(projectId)
                    }
                }
                val queueDef = async {
                    loadOptionalList("Failed to load linked queue.") {
                        session.extras.getProjectQueue(projectId)
                    }
                }
                val detail = detailDef.await()
                val bomRes = bomDef.await()
                val archRes = archivesDef.await()
                val queueRes = queueDef.await()
                ProjectBundle(detail, bomRes, archRes, queueRes)
            }
            if (reqId != activeRequestId) return
            project = loaded.detail
            when (val r = loaded.bom) {
                is OptionalListResult.Loaded -> {
                    bomItems = r.items.sortedWith(compareBy({ it.sortOrder }, { it.id }))
                    bomUnavailable = false
                }
                OptionalListResult.Unavailable -> {
                    bomItems = emptyList()
                    bomUnavailable = true
                }
                is OptionalListResult.Failed -> {
                    snackbarError = snackbarError ?: r.message
                }
            }
            when (val r = loaded.archives) {
                is OptionalListResult.Loaded -> archives = r.items
                OptionalListResult.Unavailable -> archives = emptyList()
                is OptionalListResult.Failed -> snackbarError = snackbarError ?: r.message
            }
            when (val r = loaded.queue) {
                is OptionalListResult.Loaded -> queueItems = r.items
                OptionalListResult.Unavailable -> queueItems = emptyList()
                is OptionalListResult.Failed -> snackbarError = snackbarError ?: r.message
            }
            errorMessage = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (reqId != activeRequestId) return
            val message = extrasErrorMessage(e, "Failed to load project.")
            if (project != null) {
                snackbarError = message
            } else {
                errorMessage = message
            }
        } finally {
            if (reqId == activeRequestId) {
                isLoading = false
                isRefreshing = false
            }
        }
        snackbarError?.let { snackbarHostState.showSnackbar(it) }
    }

    fun updateBomQuantity(item: ProjectBomItem, nextAcquired: Int) {
        val clamped = nextAcquired.coerceAtLeast(0)
        if (clamped == item.quantityAcquired || item.id in busyBomIds) return
        scope.launch {
            busyBomIds = busyBomIds + item.id
            var errText: String? = null
            try {
                // The server has no is_complete write field; quantity_acquired determines completion.
                val updated = session.extras.updateProjectBomItem(
                    projectId = projectId,
                    itemId = item.id,
                    input = ProjectBomItemInput(
                        name = item.name,
                        quantityNeeded = item.quantityNeeded,
                        quantityAcquired = clamped,
                    ),
                )
                if (updated != null) {
                    bomItems = bomItems.map { if (it.id == item.id) updated else it }
                } else {
                    loadDetail(refreshing = false, reset = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errText = extrasErrorMessage(e, "Failed to update BOM item.")
            } finally {
                busyBomIds = busyBomIds - item.id
            }
            errText?.let { snackbarHostState.showSnackbar(it) }
        }
    }

    LaunchedEffect(session, projectId, currentUser?.id) {
        loadDetail(refreshing = false, reset = true)
    }

    val currentProject = project
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = currentProject?.name ?: "Project",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            scope.launch { loadDetail(refreshing = true, reset = false) }
                        },
                        enabled = !isLoading && !isRefreshing && !isMutating,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh",
                        )
                    }
                    if (currentProject != null && canEdit) {
                        IconButton(
                            onClick = {
                                editError = null
                                showEditDialog = true
                            },
                            enabled = !isMutating,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Edit project",
                            )
                        }
                        IconButton(
                            onClick = { showDeleteDialog = true },
                            enabled = !isMutating,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete project",
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                scope.launch { loadDetail(refreshing = true, reset = false) }
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val err = errorMessage
            when {
                isLoading && currentProject == null -> {
                    LoadingState(message = "Loading project...")
                }
                err != null && currentProject == null -> {
                    PullRefreshPlaceholder {
                        ErrorState(
                            message = err,
                            onRetry = {
                                scope.launch { loadDetail(refreshing = false, reset = true) }
                            },
                            modifier = it,
                        )
                    }
                }
                currentProject == null -> {
                    PullRefreshPlaceholder {
                        ErrorState(
                            message = "Project not found.",
                            onRetry = {
                                scope.launch { loadDetail(refreshing = false, reset = true) }
                            },
                            modifier = it,
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        item(key = "header") {
                            ProjectHeaderCard(
                                project = currentProject,
                                session = session,
                                bomItems = bomItems,
                                archiveCount = currentProject.stats?.totalArchives ?: archives.size,
                            )
                        }

                        if (!bomUnavailable) {
                            item(key = "bom_header") {
                                SectionHeader(
                                    title = if (bomItems.isEmpty()) {
                                        "Bill of materials"
                                    } else {
                                        "Bill of materials (${bomItems.size})"
                                    },
                                    trailing = if (canEdit) {
                                        {
                                            TextButton(
                                                onClick = {
                                                    bomDialogError = null
                                                    showAddBomDialog = true
                                                },
                                                enabled = !isMutating,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Add,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(text = "Add BOM item")
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                )
                            }
                            if (bomItems.isEmpty()) {
                                item(key = "bom_empty") {
                                    MutedCardMessage(
                                        text = "No BOM items yet.",
                                        actionLabel = if (canEdit) "Add BOM item" else null,
                                        onAction = if (canEdit) {
                                            {
                                                bomDialogError = null
                                                showAddBomDialog = true
                                            }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            } else {
                                item(key = "bom_list") {
                                    OutlinedCard(
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        bomItems.forEachIndexed { index, item ->
                                            if (index > 0) HorizontalDivider()
                                            BomItemRow(
                                                item = item,
                                                canEdit = canEdit,
                                                isBusy = item.id in busyBomIds || isMutating,
                                                onToggleComplete = {
                                                    val done = isBomItemComplete(item)
                                                    val next = if (done) 0 else item.quantityNeeded.coerceAtLeast(1)
                                                    updateBomQuantity(item, next)
                                                },
                                                onDecrement = {
                                                    updateBomQuantity(item, item.quantityAcquired - 1)
                                                },
                                                onIncrement = {
                                                    updateBomQuantity(item, item.quantityAcquired + 1)
                                                },
                                                onEdit = {
                                                    bomDialogError = null
                                                    editingBomItem = item
                                                },
                                                onDelete = { deletingBomItem = item },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "archives_header") {
                            SectionHeader(
                                title = if (archives.isEmpty()) {
                                    "Linked archives"
                                } else {
                                    "Linked archives (${archives.size})"
                                },
                            )
                        }
                        if (archives.isEmpty()) {
                            item(key = "archives_empty") {
                                MutedCardMessage(text = "No linked archives.")
                            }
                        } else {
                            item(key = "archives_list") {
                                OutlinedCard(
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    archives.forEachIndexed { index, archive ->
                                        if (index > 0) HorizontalDivider()
                                        LinkedArchiveRow(
                                            archive = archive,
                                            session = session,
                                            canEdit = canEdit && !isMutating,
                                            onOpen = { onOpenArchive(archive.id) },
                                            onRemove = { unlinkingArchive = archive },
                                        )
                                    }
                                }
                            }
                        }

                        if (queueItems.isNotEmpty()) {
                            item(key = "queue_header") {
                                SectionHeader(
                                    title = "Linked queue (${queueItems.size})",
                                    trailing = {
                                        TextButton(onClick = onOpenQueue) {
                                            Text(text = "Open queue")
                                        }
                                    },
                                )
                            }
                            item(key = "queue_list") {
                                OutlinedCard(
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    queueItems.forEachIndexed { index, queueItem ->
                                        if (index > 0) HorizontalDivider()
                                        LinkedQueueRow(
                                            item = queueItem,
                                            onClick = onOpenQueue,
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

    if (showEditDialog && currentProject != null) {
        ProjectFormDialog(
            title = "Edit project",
            confirmLabel = "Save",
            initialName = currentProject.name,
            initialDescription = currentProject.description.orEmpty(),
            initialStatus = currentProject.status,
            initialDueDate = currentProject.dueDate.orEmpty(),
            initialTargetCount = currentProject.targetCount,
            initialNotes = currentProject.notes.orEmpty(),
            showStatus = true,
            isSubmitting = isMutating,
            errorMessage = editError,
            onDismiss = { if (!isMutating) showEditDialog = false },
            onConfirm = { request ->
                scope.launch {
                    isMutating = true
                    editError = null
                    try {
                        val updated = session.extras.updateProject(projectId, request)
                        project = updated.copy(stats = updated.stats ?: currentProject.stats)
                        isMutating = false
                        showEditDialog = false
                        snackbarHostState.showSnackbar("Project updated.")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        isMutating = false
                        editError = extrasErrorMessage(e, "Failed to update project.")
                    }
                }
            },
        )
    }

    if (showDeleteDialog && currentProject != null) {
        ConfirmDialog(
            title = "Delete project?",
            body = "Delete \"${currentProject.name}\"? Linked archives and queue items will remain on the server.",
            confirmLabel = "Delete",
            destructive = true,
            onDismiss = { if (!isMutating) showDeleteDialog = false },
            onConfirm = {
                scope.launch {
                    isMutating = true
                    var errText: String? = null
                    var deleted = false
                    try {
                        session.extras.deleteProject(projectId)
                        deleted = true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        errText = extrasErrorMessage(e, "Failed to delete project.")
                    } finally {
                        isMutating = false
                        showDeleteDialog = false
                    }
                    if (deleted) {
                        onBack()
                    } else if (errText != null) {
                        snackbarHostState.showSnackbar(errText)
                    }
                }
            },
        )
    }

    if (showAddBomDialog || editingBomItem != null) {
        val target = editingBomItem
        BomItemDialog(
            existing = target,
            isSubmitting = isMutating,
            errorMessage = bomDialogError,
            onDismiss = {
                if (!isMutating) {
                    showAddBomDialog = false
                    editingBomItem = null
                }
            },
            onConfirm = { input ->
                scope.launch {
                    isMutating = true
                    bomDialogError = null
                    try {
                        if (target == null) {
                            session.extras.addProjectBomItem(projectId, input)
                        } else {
                            session.extras.updateProjectBomItem(projectId, target.id, input)
                        }
                        isMutating = false
                        showAddBomDialog = false
                        editingBomItem = null
                        loadDetail(refreshing = false, reset = false)
                        snackbarHostState.showSnackbar(
                            if (target == null) "BOM item added." else "BOM item updated.",
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        isMutating = false
                        bomDialogError = extrasErrorMessage(e, "Failed to save BOM item.")
                    }
                }
            },
        )
    }

    val bomToDelete = deletingBomItem
    if (bomToDelete != null) {
        ConfirmDialog(
            title = "Delete BOM item?",
            body = "Remove \"${bomToDelete.name.ifBlank { "this item" }}\" from the bill of materials?",
            confirmLabel = "Delete",
            destructive = true,
            onDismiss = { if (!isMutating) deletingBomItem = null },
            onConfirm = {
                scope.launch {
                    isMutating = true
                    var errText: String? = null
                    var removed = false
                    try {
                        session.extras.deleteProjectBomItem(projectId, bomToDelete.id)
                        removed = true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        errText = extrasErrorMessage(e, "Failed to delete BOM item.")
                    } finally {
                        isMutating = false
                        deletingBomItem = null
                    }
                    if (removed) {
                        bomItems = bomItems.filterNot { it.id == bomToDelete.id }
                        snackbarHostState.showSnackbar("BOM item deleted.")
                    } else if (errText != null) {
                        snackbarHostState.showSnackbar(errText)
                    }
                }
            },
        )
    }

    val archiveToUnlink = unlinkingArchive
    if (archiveToUnlink != null) {
        ConfirmDialog(
            title = "Remove archive?",
            body = "Unlink \"${archiveToUnlink.printName ?: "Archive #${archiveToUnlink.id}"}\" from this project? The archive itself is kept.",
            confirmLabel = "Remove",
            destructive = false,
            onDismiss = { if (!isMutating) unlinkingArchive = null },
            onConfirm = {
                scope.launch {
                    isMutating = true
                    var errText: String? = null
                    var removed = false
                    try {
                        session.extras.removeArchives(projectId, listOf(archiveToUnlink.id))
                        removed = true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        errText = extrasErrorMessage(e, "Failed to remove archive.")
                    } finally {
                        isMutating = false
                        unlinkingArchive = null
                    }
                    if (removed) {
                        archives = archives.filterNot { it.id == archiveToUnlink.id }
                        loadDetail(refreshing = false, reset = false)
                        snackbarHostState.showSnackbar("Archive removed from project.")
                    } else if (errText != null) {
                        snackbarHostState.showSnackbar(errText)
                    }
                }
            },
        )
    }
}

private data class ProjectBundle(
    val detail: ProjectDetail,
    val bom: OptionalListResult<ProjectBomItem>,
    val archives: OptionalListResult<ArchivePreview>,
    val queue: OptionalListResult<QueueItem>,
)

@Composable
private fun ProjectHeaderCard(
    project: ProjectDetail,
    session: Session,
    bomItems: List<ProjectBomItem>,
    archiveCount: Int,
) {
    val stats = project.stats
    val progressPct = stats?.progressPercent?.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0)
    val bomTotal = if (bomItems.isNotEmpty()) bomItems.size else (stats?.bomTotalItems ?: 0)
    val bomDone = if (bomItems.isNotEmpty()) {
        bomItems.count(::isBomItemComplete)
    } else {
        stats?.bomCompletedItems ?: 0
    }
    val dueText = remember(project.dueDate) { formatCalendarOrUtcShortDate(project.dueDate) }
    val updatedText = remember(project.updatedAt, project.createdAt) {
        formatUtcShortDate(project.updatedAt ?: project.createdAt)
    }
    val tags = project.tagList

    OutlinedCard(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (project.hasCover) {
            AsyncImage(
                model = session.extras.projectCoverUrl(
                    projectId = project.id,
                    version = project.coverImageFilename,
                ),
                contentDescription = project.name,
                imageLoader = session.imageLoader,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            )
        }
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusChip(
                    label = projectStatusLabel(project.status),
                    color = projectStatusColor(project.status),
                )
                val priority = project.priority.trim().lowercase(Locale.US)
                if (priority.isNotEmpty() && priority != "normal") {
                    StatusChip(
                        label = priority.replaceFirstChar { it.titlecase(Locale.US) },
                        color = when (priority) {
                            "urgent" -> MaterialTheme.colorScheme.error
                            "high" -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.outline
                        },
                    )
                }
                if (dueText != null) {
                    Text(
                        text = "Due $dueText",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (updatedText != null) {
                    Text(
                        text = "Updated $updatedText",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (dueText != null && updatedText != null) {
                Text(
                    text = "Updated $updatedText",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            val description = project.description?.trim()
            if (!description.isNullOrEmpty()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            val notes = project.notes?.trim()
            if (!notes.isNullOrEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            if (tags.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (tag in tags) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = tag,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            if (progressPct != null) {
                val fraction = (progressPct / 100.0).toFloat().coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    strokeCap = StrokeCap.Round,
                    drawStopIndicator = {},
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricTile(
                    label = "Archives",
                    value = archiveCount.toString(),
                    icon = Icons.Rounded.FolderOpen,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "BOM",
                    value = if (bomTotal > 0) "$bomDone/$bomTotal" else "0",
                    icon = Icons.Rounded.Checklist,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "Progress",
                    value = progressPct?.let(::formatPercent) ?: "—",
                    icon = Icons.Rounded.Schedule,
                    modifier = Modifier.weight(1f),
                )
            }

            if (stats != null) {
                val summaryParts = buildList {
                    if (stats.totalPrintTimeHours > 0.0) {
                        add(formatPrintHours(stats.totalPrintTimeHours))
                    }
                    if (stats.totalFilamentGrams > 0.0) {
                        add(formatFilamentGrams(stats.totalFilamentGrams))
                    }
                    if (stats.completedPrints + stats.failedPrints > 0) {
                        add("${stats.completedPrints} ok, ${stats.failedPrints} failed")
                    }
                }
                if (summaryParts.isNotEmpty()) {
                    Text(
                        text = summaryParts.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun BomItemRow(
    item: ProjectBomItem,
    canEdit: Boolean,
    isBusy: Boolean,
    onToggleComplete: () -> Unit,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val isDone = isBomItemComplete(item)
    val subtitle = remember(item.remarks, item.stlFilename, item.archiveName) {
        listOfNotNull(
            item.remarks?.trim()?.takeIf { it.isNotEmpty() },
            item.stlFilename?.trim()?.takeIf { it.isNotEmpty() },
            item.archiveName?.trim()?.takeIf { it.isNotEmpty() },
        ).joinToString(" · ").takeIf { it.isNotEmpty() }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = isDone,
                onCheckedChange = { onToggleComplete() },
                enabled = canEdit && !isBusy,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = item.name.ifBlank { "Item #${item.id}" },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (isDone) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    textDecoration = if (isDone) TextDecoration.LineThrough else TextDecoration.None,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (canEdit) {
                IconButton(onClick = onEdit, enabled = !isBusy) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit BOM item",
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onDelete, enabled = !isBusy) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete BOM item",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 48.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (canEdit) {
                FilledTonalIconButton(
                    onClick = onDecrement,
                    enabled = !isBusy && item.quantityAcquired > 0,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Remove,
                        contentDescription = "Decrease quantity",
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Text(
                text = "${item.quantityAcquired} / ${item.quantityNeeded} acquired",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (canEdit) {
                FilledTonalIconButton(
                    onClick = onIncrement,
                    enabled = !isBusy,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Increase quantity",
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LinkedArchiveRow(
    archive: ArchivePreview,
    session: Session,
    canEdit: Boolean,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
) {
    val metaParts = remember(archive.filamentType, archive.status) {
        listOfNotNull(
            archive.filamentType?.trim()?.takeIf { it.isNotEmpty() },
            archive.status?.trim()?.takeIf { it.isNotEmpty() }?.let(::formatStatusWord),
        ).joinToString(" · ")
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (archive.hasThumbnail) {
            AsyncImage(
                model = session.archive.thumbnailUrl(archive.id),
                contentDescription = null,
                imageLoader = session.imageLoader,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Description,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = archive.printName ?: "Archive #${archive.id}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (metaParts.isNotEmpty() || !archive.filamentColor.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (!archive.filamentColor.isNullOrBlank()) {
                        FilamentSwatch(hex = archive.filamentColor, size = 12.dp)
                    }
                    if (metaParts.isNotEmpty()) {
                        Text(
                            text = metaParts,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (canEdit) {
            TextButton(onClick = onRemove) {
                Text(text = "Remove")
            }
        }
    }
}

@Composable
private fun LinkedQueueRow(
    item: QueueItem,
    onClick: () -> Unit,
) {
    val subtitle = remember(item) {
        listOfNotNull(
            item.position.takeIf { it > 0 }?.let { "#$it" },
            item.printerName ?: item.targetModel,
            item.filamentType,
        ).joinToString(" · ")
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = item.displayName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        StatusChip(
            label = formatStatusWord(item.status),
            color = queueStatusColor(item.statusKind),
        )
    }
}

@Composable
private fun MutedCardMessage(
    text: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (actionLabel != null && onAction != null) {
                FilledTonalButton(onClick = onAction) {
                    Text(text = actionLabel)
                }
            }
        }
    }
}

@Composable
private fun BomItemDialog(
    existing: ProjectBomItem?,
    isSubmitting: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onConfirm: (ProjectBomItemInput) -> Unit,
) {
    var name by remember(existing) { mutableStateOf(existing?.name.orEmpty()) }
    var neededText by remember(existing) {
        mutableStateOf((existing?.quantityNeeded ?: 1).coerceAtLeast(1).toString())
    }
    var acquiredText by remember(existing) {
        mutableStateOf((existing?.quantityAcquired ?: 0).coerceAtLeast(0).toString())
    }
    var remarks by remember(existing) { mutableStateOf(existing?.remarks.orEmpty()) }
    var sourcingUrl by remember(existing) { mutableStateOf(existing?.sourcingUrl.orEmpty()) }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = if (existing == null) "Add BOM item" else "Edit BOM item") },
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
                    label = { Text(text = "Item name") },
                    singleLine = true,
                    enabled = !isSubmitting,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = acquiredText,
                        onValueChange = {
                            acquiredText = it.filter { ch -> ch.isDigit() }
                            validationError = null
                        },
                        label = { Text(text = "Acquired") },
                        singleLine = true,
                        enabled = !isSubmitting,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = neededText,
                        onValueChange = {
                            neededText = it.filter { ch -> ch.isDigit() }
                            validationError = null
                        },
                        label = { Text(text = "Needed") },
                        singleLine = true,
                        enabled = !isSubmitting,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = remarks,
                    onValueChange = { remarks = it },
                    label = { Text(text = "Notes (optional)") },
                    minLines = 2,
                    maxLines = 3,
                    enabled = !isSubmitting,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = sourcingUrl,
                    onValueChange = { sourcingUrl = it },
                    label = { Text(text = "Sourcing URL (optional)") },
                    singleLine = true,
                    enabled = !isSubmitting,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                    ),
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
                enabled = !isSubmitting,
                onClick = {
                    val cleanName = name.trim()
                    if (cleanName.isEmpty()) {
                        validationError = "Item name is required."
                        return@Button
                    }
                    val needed = neededText.trim().toIntOrNull()?.takeIf { it >= 1 } ?: run {
                        validationError = "Quantity needed must be at least 1."
                        return@Button
                    }
                    val acquired = if (acquiredText.isBlank()) {
                        0
                    } else {
                        acquiredText.trim().toIntOrNull()?.takeIf { it >= 0 } ?: run {
                            validationError = "Quantity acquired must be 0 or greater."
                            return@Button
                        }
                    }
                    val cleanRemarks = remarks.trim()
                    val cleanUrl = sourcingUrl.trim()
                    onConfirm(
                        ProjectBomItemInput(
                            name = cleanName,
                            quantityNeeded = needed,
                            quantityAcquired = acquired,
                            remarks = cleanRemarks.takeIf { it.isNotEmpty() },
                            clearRemarks = !existing?.remarks.isNullOrBlank() && cleanRemarks.isEmpty(),
                            sourcingUrl = cleanUrl.takeIf { it.isNotEmpty() },
                            clearSourcingUrl = !existing?.sourcingUrl.isNullOrBlank() && cleanUrl.isEmpty(),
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
                Text(text = if (existing == null) "Add" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSubmitting) {
                Text(text = "Cancel")
            }
        },
    )
}

private fun isBomItemComplete(item: ProjectBomItem): Boolean =
    item.isComplete || (item.quantityNeeded > 0 && item.quantityAcquired >= item.quantityNeeded)

private fun formatStatusWord(raw: String): String = raw.trim()
    .ifEmpty { "Unknown" }
    .replace('_', ' ')
    .replaceFirstChar { it.titlecase(Locale.US) }

@Composable
private fun queueStatusColor(kind: QueueItemStatusKind): Color = when (kind) {
    QueueItemStatusKind.PRINTING -> MaterialTheme.colorScheme.primary
    QueueItemStatusKind.PAUSED -> MaterialTheme.colorScheme.tertiary
    QueueItemStatusKind.FAILED -> MaterialTheme.colorScheme.error
    QueueItemStatusKind.PENDING, QueueItemStatusKind.SCHEDULED -> MaterialTheme.colorScheme.secondary
    else -> MaterialTheme.colorScheme.outline
}
