package tech.printbuddy.mobile.phone.ui.extras

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.Project
import tech.printbuddy.mobile.phone.data.model.ProjectCreateUpdate
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.Permissions
import tech.printbuddy.mobile.phone.ui.common.EmptyState
import tech.printbuddy.mobile.phone.ui.common.ErrorState
import tech.printbuddy.mobile.phone.ui.common.LoadingState
import tech.printbuddy.mobile.phone.ui.common.StatusChip
import tech.printbuddy.mobile.phone.ui.common.parseFilamentColor
import tech.printbuddy.mobile.phone.ui.files.resolveDocumentMeta
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private enum class ProjectFilter(val label: String, val wireStatus: String?) {
    ALL("All", null),
    ACTIVE("Active", "active"),
    COMPLETED("Completed", "completed"),
    ARCHIVED("Archived", "archived"),
}

private val ISO_CALENDAR_DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")

internal val PROJECT_STATUS_VALUES: List<String> = listOf(
    "active",
    "planning",
    "on_hold",
    "completed",
    "archived",
)

@Composable
fun ProjectsScreen(
    session: Session,
    currentUser: CurrentUser?,
    onBack: () -> Unit,
    onOpenProject: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val canCreate = remember(session.profile.authMode, currentUser) {
        allowsProjectCreate(session, currentUser)
    }

    var selectedFilter by remember { mutableStateOf(ProjectFilter.ALL) }
    var projects by remember { mutableStateOf<List<Project>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var hasLoaded by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var activeRequestId by remember { mutableIntStateOf(0) }

    var showCreateDialog by remember { mutableStateOf(false) }
    var isCreating by remember { mutableStateOf(false) }
    var createError by remember { mutableStateOf<String?>(null) }
    var overflowExpanded by remember { mutableStateOf(false) }
    var showTemplatesDialog by remember { mutableStateOf(false) }
    var isImporting by remember { mutableStateOf(false) }

    suspend fun loadProjects(filter: ProjectFilter, refreshing: Boolean, reset: Boolean) {
        val reqId = ++activeRequestId
        if (reset) {
            projects = emptyList()
            hasLoaded = false
            isLoading = true
            isRefreshing = false
        } else if (refreshing) {
            isRefreshing = true
        } else if (!hasLoaded) {
            isLoading = true
        }
        errorMessage = null

        var snackbarError: String? = null
        try {
            val loaded = session.extras.listProjects(status = filter.wireStatus)
            if (reqId != activeRequestId) return
            projects = loaded
            hasLoaded = true
            errorMessage = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (reqId != activeRequestId) return
            val message = extrasErrorMessage(e, "Failed to load projects.")
            if (hasLoaded) {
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

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null || isImporting) return@rememberLauncherForActivityResult
        scope.launch {
            isImporting = true
            try {
                val (fileName, fileSize, contentType) = withContext(Dispatchers.IO) {
                    val mime = context.contentResolver.getType(uri)
                    val (resolvedName, size) = resolveDocumentMeta(context, uri, fallbackName = "")
                    val finalName = resolvedName.ifEmpty {
                        resolveProjectImportFallbackName(context, uri, mime)
                    }
                    Triple(finalName, size, mime)
                }
                val imported = withContext(Dispatchers.IO) {
                    session.extras.importProjectFile(
                        contentResolver = context.contentResolver,
                        uri = uri,
                        fileName = fileName,
                        contentType = contentType,
                        contentLength = fileSize,
                    )
                }
                isImporting = false
                loadProjects(filter = selectedFilter, refreshing = false, reset = false)
                snackbarHostState.showSnackbar("Imported \"${imported.name}\".")
                onOpenProject(imported.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                isImporting = false
                snackbarHostState.showSnackbar(extrasErrorMessage(e, "Failed to import project."))
            }
        }
    }

    LaunchedEffect(session, currentUser?.id, selectedFilter) {
        loadProjects(filter = selectedFilter, refreshing = false, reset = true)
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Projects",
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
                            scope.launch {
                                loadProjects(
                                    filter = selectedFilter,
                                    refreshing = true,
                                    reset = false,
                                )
                            }
                        },
                        enabled = !isLoading && !isRefreshing && !isImporting,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh",
                        )
                    }
                    if (canCreate) {
                        Box {
                            IconButton(
                                onClick = { overflowExpanded = true },
                                enabled = !isImporting,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "More actions",
                                )
                            }
                            DropdownMenu(
                                expanded = overflowExpanded,
                                onDismissRequest = { overflowExpanded = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(text = "New from template") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        overflowExpanded = false
                                        showTemplatesDialog = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(text = "Import project") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.UploadFile,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        overflowExpanded = false
                                        importLauncher.launch(
                                            arrayOf("application/zip", "application/json", "*/*"),
                                        )
                                    },
                                )
                            }
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (canCreate) {
                ExtendedFloatingActionButton(
                    onClick = {
                        createError = null
                        showCreateDialog = true
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                        )
                    },
                    text = { Text(text = "New project") },
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (isImporting) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (filter in ProjectFilter.entries) {
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = {
                            if (selectedFilter != filter) {
                                selectedFilter = filter
                            }
                        },
                        label = { Text(text = filter.label) },
                    )
                }
            }

            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    scope.launch {
                        loadProjects(
                            filter = selectedFilter,
                            refreshing = true,
                            reset = false,
                        )
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val err = errorMessage
                when {
                    isLoading && !hasLoaded -> {
                        LoadingState(message = "Loading projects...")
                    }
                    err != null && !hasLoaded -> {
                        PullRefreshPlaceholder {
                            ErrorState(
                                message = err,
                                onRetry = {
                                    scope.launch {
                                        loadProjects(
                                            filter = selectedFilter,
                                            refreshing = false,
                                            reset = true,
                                        )
                                    }
                                },
                                modifier = it,
                            )
                        }
                    }
                    projects.isEmpty() -> {
                        val subtitle = if (selectedFilter == ProjectFilter.ALL) {
                            "Group related prints, parts, and queue items together."
                        } else {
                            "No ${selectedFilter.label.lowercase(Locale.US)} projects found."
                        }
                        PullRefreshPlaceholder {
                            EmptyState(
                                icon = Icons.Rounded.FolderOpen,
                                title = "No projects",
                                subtitle = subtitle,
                                actionLabel = if (canCreate && selectedFilter == ProjectFilter.ALL) {
                                    "New project"
                                } else {
                                    null
                                },
                                onAction = if (canCreate && selectedFilter == ProjectFilter.ALL) {
                                    {
                                        createError = null
                                        showCreateDialog = true
                                    }
                                } else {
                                    null
                                },
                                modifier = it,
                            )
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 4.dp,
                                bottom = if (canCreate) 92.dp else 20.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(items = projects, key = { it.id }) { project ->
                                ProjectCard(
                                    project = project,
                                    session = session,
                                    onClick = { onOpenProject(project.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTemplatesDialog) {
        ProjectTemplatesDialog(
            session = session,
            onDismiss = { showTemplatesDialog = false },
            onCreated = { created ->
                showTemplatesDialog = false
                scope.launch {
                    loadProjects(filter = selectedFilter, refreshing = false, reset = false)
                    snackbarHostState.showSnackbar("Created \"${created.name}\".")
                }
                onOpenProject(created.id)
            },
        )
    }

    if (showCreateDialog) {
        ProjectFormDialog(
            title = "New project",
            confirmLabel = "Create",
            showStatus = false,
            isSubmitting = isCreating,
            errorMessage = createError,
            onDismiss = {
                if (!isCreating) showCreateDialog = false
            },
            onConfirm = { request ->
                scope.launch {
                    isCreating = true
                    createError = null
                    try {
                        session.extras.createProject(request)
                        isCreating = false
                        showCreateDialog = false
                        loadProjects(
                            filter = selectedFilter,
                            refreshing = false,
                            reset = false,
                        )
                        snackbarHostState.showSnackbar("Project created.")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        isCreating = false
                        createError = extrasErrorMessage(e, "Failed to create project.")
                    }
                }
            },
        )
    }
}

@Composable
private fun ProjectCard(
    project: Project,
    session: Session,
    onClick: () -> Unit,
) {
    val accentDot = remember(project.color) { parseFilamentColor(project.color) }
    val dateLabel = remember(project.createdAt) { formatUtcShortDate(project.createdAt) }
    val progressPct = project.progressPercent?.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0)
    val countParts = remember(project) {
        buildList {
            val archWord = if (project.archiveCount == 1) "archive" else "archives"
            add("${project.archiveCount} $archWord")
            val target = project.targetCount
            when {
                target != null && target > 0 -> add("${project.completedCount}/$target done")
                project.totalItems > 0 -> add("${project.completedCount}/${project.totalItems} done")
            }
            if (project.queueCount > 0) {
                add("${project.queueCount} queued")
            }
        }
    }

    OutlinedCard(
        onClick = onClick,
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
                    .height(140.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            )
        }
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (accentDot != null) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(accentDot),
                    )
                }
                Text(
                    text = project.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    label = projectStatusLabel(project.status),
                    color = projectStatusColor(project.status),
                )
            }

            val description = project.description?.trim()
            if (!description.isNullOrEmpty()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (progressPct != null) {
                val fraction = (progressPct / 100.0).toFloat().coerceIn(0f, 1f)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        strokeCap = StrokeCap.Round,
                        drawStopIndicator = {},
                    )
                    Text(
                        text = formatPercent(progressPct),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = countParts.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (dateLabel != null) {
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ProjectFormDialog(
    title: String,
    confirmLabel: String,
    initialName: String = "",
    initialDescription: String = "",
    initialStatus: String = "active",
    initialDueDate: String = "",
    initialTargetCount: Int? = null,
    initialNotes: String = "",
    showStatus: Boolean = false,
    isSubmitting: Boolean = false,
    errorMessage: String? = null,
    onDismiss: () -> Unit,
    onConfirm: (ProjectCreateUpdate) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var description by remember { mutableStateOf(initialDescription) }
    var status by remember { mutableStateOf(initialStatus.ifBlank { "active" }) }
    var dueDate by remember { mutableStateOf(initialDueDate) }
    var targetCountText by remember { mutableStateOf(initialTargetCount?.toString().orEmpty()) }
    var notes by remember { mutableStateOf(initialNotes) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val statusChoices = remember(initialStatus) {
        if (initialStatus.isNotBlank() && initialStatus !in PROJECT_STATUS_VALUES) {
            PROJECT_STATUS_VALUES + initialStatus
        } else {
            PROJECT_STATUS_VALUES
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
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
                    label = { Text(text = "Description") },
                    minLines = 2,
                    maxLines = 3,
                    enabled = !isSubmitting,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (showStatus) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Status",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (option in statusChoices) {
                                FilterChip(
                                    selected = status == option,
                                    onClick = { if (!isSubmitting) status = option },
                                    label = { Text(text = projectStatusLabel(option)) },
                                    enabled = !isSubmitting,
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = dueDate,
                    onValueChange = {
                        dueDate = it
                        validationError = null
                    },
                    label = { Text(text = "Due date (optional)") },
                    placeholder = { Text(text = "YYYY-MM-DD") },
                    singleLine = true,
                    enabled = !isSubmitting,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = targetCountText,
                    onValueChange = {
                        targetCountText = it.filter { ch -> ch.isDigit() }
                        validationError = null
                    },
                    label = { Text(text = "Target prints (optional)") },
                    singleLine = true,
                    enabled = !isSubmitting,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(text = "Notes") },
                    minLines = 2,
                    maxLines = 3,
                    enabled = !isSubmitting,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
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
                        validationError = "Project name is required."
                        return@Button
                    }
                    val cleanDue = dueDate.trim()
                    if (cleanDue.isNotEmpty() &&
                        (!ISO_CALENDAR_DATE_REGEX.matches(cleanDue) ||
                            DateTimeUtils.parseCalendarDateMillis(cleanDue) == null)
                    ) {
                        validationError = "Due date must be a valid YYYY-MM-DD date."
                        return@Button
                    }
                    val cleanTarget = targetCountText.trim()
                    val parsedTarget = if (cleanTarget.isEmpty()) {
                        null
                    } else {
                        cleanTarget.toIntOrNull()?.takeIf { it > 0 } ?: run {
                            validationError = "Target prints must be a positive whole number."
                            return@Button
                        }
                    }
                    val cleanDesc = description.trim()
                    val cleanNotes = notes.trim()
                    val request = if (showStatus) {
                        ProjectCreateUpdate(
                            name = cleanName,
                            description = if (cleanDesc != initialDescription.trim()) cleanDesc else null,
                            status = status,
                            dueDate = cleanDue.takeIf { it.isNotEmpty() && it != initialDueDate.trim() },
                            targetCount = parsedTarget?.takeIf { it != initialTargetCount },
                            notes = if (cleanNotes != initialNotes.trim()) cleanNotes else null,
                        )
                    } else {
                        ProjectCreateUpdate(
                            name = cleanName,
                            description = cleanDesc.takeIf { it.isNotEmpty() },
                            dueDate = cleanDue.takeIf { it.isNotEmpty() },
                            targetCount = parsedTarget,
                            notes = cleanNotes.takeIf { it.isNotEmpty() },
                        )
                    }
                    onConfirm(request)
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
                Text(text = confirmLabel)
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
internal fun PullRefreshPlaceholder(
    content: @Composable (Modifier) -> Unit,
) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item(key = "placeholder") {
            content(Modifier.fillParentMaxSize())
        }
    }
}

internal fun allowsProjectUpdate(session: Session, currentUser: CurrentUser?): Boolean {
    val mode = session.profile.authMode
    if (mode == AuthMode.NONE || currentUser == null || !currentUser.permissionsKnown) return true
    return currentUser.can(Permissions.PROJECTS_UPDATE, mode)
}

internal fun allowsProjectCreate(session: Session, currentUser: CurrentUser?): Boolean {
    val mode = session.profile.authMode
    if (mode == AuthMode.NONE || currentUser == null || !currentUser.permissionsKnown) return true
    return currentUser.can(Permissions.PROJECTS_CREATE, mode)
}

private fun resolveProjectImportFallbackName(
    context: Context,
    uri: Uri,
    contentType: String?,
): String {
    val mime = contentType?.substringBefore(';')?.trim()?.lowercase(Locale.US)
    if (mime == "application/json" || mime == "text/json" || mime?.endsWith("+json") == true) {
        return "project.json"
    }
    if (mime == "application/zip" || mime == "application/x-zip-compressed") {
        return "project.zip"
    }
    val detected = try {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val maxProbeBytes = 65_536
            val prefix = ByteArray(4)
            var prefixLen = 0
            while (prefixLen < 4) {
                val read = stream.read(prefix, prefixLen, 4 - prefixLen)
                if (read <= 0) break
                prefixLen += read
            }
            if (prefixLen == 4 &&
                prefix[0] == 0x50.toByte() && prefix[1] == 0x4B.toByte() &&
                ((prefix[2] == 0x03.toByte() && prefix[3] == 0x04.toByte()) ||
                    (prefix[2] == 0x05.toByte() && prefix[3] == 0x06.toByte()))
            ) {
                return@use "project.zip"
            }
            fun isAsciiWs(b: Int): Boolean =
                b == ' '.code || b == '\t'.code || b == '\r'.code || b == '\n'.code
            val startIdx = if (prefixLen >= 3 &&
                prefix[0] == 0xEF.toByte() && prefix[1] == 0xBB.toByte() && prefix[2] == 0xBF.toByte()
            ) {
                3
            } else {
                0
            }
            for (i in startIdx until prefixLen) {
                val b = prefix[i].toInt() and 0xFF
                if (!isAsciiWs(b)) return@use if (b == '{'.code) "project.json" else null
            }
            val buf = ByteArray(4_096)
            var probed = prefixLen
            while (probed < maxProbeBytes) {
                val read = stream.read(buf, 0, minOf(buf.size, maxProbeBytes - probed))
                if (read <= 0) break
                for (i in 0 until read) {
                    val b = buf[i].toInt() and 0xFF
                    if (!isAsciiWs(b)) return@use if (b == '{'.code) "project.json" else null
                }
                probed += read
            }
            null
        }
    } catch (_: Exception) {
        null
    }
    return detected ?: "project"
}

internal fun extrasErrorMessage(error: Throwable, fallback: String): String = when (error) {
    is ApiException -> when {
        error.isUnauthorized -> error.detail ?: "Session expired. Please sign in again."
        error.isForbidden -> error.detail ?: "You do not have permission to perform this action."
        error.isRouteAbsent -> error.detail ?: "This feature is not available on this server."
        error.code == ApiErrorCode.NETWORK ->
            error.detail ?: "Network error. Check your server connection."
        else -> error.detail ?: fallback
    }
    else -> error.message?.trim()?.takeIf { it.isNotEmpty() } ?: fallback
}

internal fun projectStatusLabel(status: String): String = when (status.trim().lowercase(Locale.US)) {
    "planning" -> "Planning"
    "active" -> "Active"
    "on_hold" -> "On hold"
    "completed" -> "Completed"
    "archived" -> "Archived"
    else -> status.trim()
        .ifEmpty { "Active" }
        .replace('_', ' ')
        .replaceFirstChar { it.titlecase(Locale.US) }
}

@Composable
internal fun projectStatusColor(status: String): Color = when (status.trim().lowercase(Locale.US)) {
    "active" -> MaterialTheme.colorScheme.primary
    "completed" -> MaterialTheme.colorScheme.tertiary
    "on_hold", "planning" -> MaterialTheme.colorScheme.secondary
    else -> MaterialTheme.colorScheme.outline
}

internal fun formatUtcShortDate(raw: String?): String? {
    val millis = DateTimeUtils.parseUtcEpochMillis(raw) ?: return null
    return DateTimeUtils.formatShortDate(millis)
}

internal fun formatCalendarOrUtcShortDate(raw: String?): String? {
    val millis = DateTimeUtils.parseCalendarDateMillis(raw)
        ?: DateTimeUtils.parseUtcEpochMillis(raw)
        ?: return null
    return DateTimeUtils.formatShortDate(millis)
}

internal fun formatIsoCalendarDate(calendar: Calendar): String = String.format(
    Locale.US,
    "%04d-%02d-%02d",
    calendar.get(Calendar.YEAR),
    calendar.get(Calendar.MONTH) + 1,
    calendar.get(Calendar.DAY_OF_MONTH),
)

internal fun formatFilamentGrams(grams: Double): String {
    val safe = if (grams.isFinite() && grams > 0.0) grams else 0.0
    if (safe >= 1000.0) {
        val kg = safe / 1000.0
        return when {
            kg >= 100.0 -> String.format(Locale.US, "%.0f kg", kg)
            kg >= 10.0 -> String.format(Locale.US, "%.1f kg", kg)
            else -> String.format(Locale.US, "%.2f kg", kg)
        }
    }
    return String.format(Locale.US, "%.0f g", safe)
}

internal fun formatPrintHours(hours: Double): String {
    val safe = if (hours.isFinite() && hours > 0.0) hours else 0.0
    if (safe <= 0.0) return "0m"
    return DateTimeUtils.formatDurationSeconds((safe * 3600.0).roundToLong())
}

internal fun formatPercent(value: Double): String {
    val clamped = if (value.isFinite()) value.coerceIn(0.0, 100.0) else 0.0
    val rounded = clamped.roundToInt()
    return if (abs(clamped - rounded.toDouble()) < 0.05) {
        "$rounded%"
    } else {
        String.format(Locale.US, "%.1f%%", clamped)
    }
}
